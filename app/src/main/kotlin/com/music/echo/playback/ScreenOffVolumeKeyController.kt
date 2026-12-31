package echo.music.iad1tya.playback

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.media.VolumeProvider
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.view.InputDevice
import android.view.KeyEvent
import android.view.ViewConfiguration
import androidx.core.content.IntentCompat
import androidx.media3.common.Player
import timber.log.Timber

/**
 * Routes screen-off volume-key presses to track navigation while preserving
 * ordinary volume adjustment for short presses.
 *
 * Android routes volume keys to an active remote-playback MediaSession while
 * the display is off. A short press is applied to the music stream on release;
 * a hold navigates tracks without changing the volume.
 *
 * Taking over volume routing has a cost: Android drops the mute key
 * (ADJUST_TOGGLE_MUTE) for remote-playback sessions before it reaches the
 * VolumeProvider, so it can't be handled here, and activating a remote-playback
 * session without metadata takes over Bluetooth AVRCP / car head-unit routing.
 * Interception is therefore skipped while an external device with a mute key or
 * a Bluetooth/car audio output is connected, and users can turn the feature off
 * entirely with [setUserEnabled].
 */
internal class ScreenOffVolumeKeyController(
  context: Context,
  private val audioManager: AudioManager,
  private val isPlaybackRequested: () -> Boolean,
  private val onPlayRequested: () -> Unit,
  private val onPauseRequested: () -> Unit,
  private val onNextTrack: () -> Unit,
  private val onPreviousTrack: () -> Unit,
  private val onLongPressPreviousTrack: () -> Unit = onPreviousTrack,
  private val onFastForwardRequested: () -> Unit = {},
  private val onRewindRequested: () -> Unit = {},
  private val onStopRequested: () -> Unit = {},
  private val isShadowingActive: () -> Boolean = { false },
  private val onDoubleTapVolumeUp: () -> Unit = {},
  private val onDoubleTapVolumeDown: () -> Unit = {},
) {
  companion object {
    private const val TAG = "ScreenOffVolumeKeys"
    private const val LONG_PRESS_TIMEOUT_MS = 500L
    private const val DOUBLE_TAP_VOLUME_TIMEOUT_MS = 550L

    /**
     * A VolumeProvider only receives directions, not key events, so an adjustment that is not
     * followed by a release (e.g. one issued by another app or an accessory) would otherwise
     * leave [pressedDirection] set and swallow every later press. Clear such stale presses.
     */
    private const val STALE_PRESS_TIMEOUT_MS = 5_000L
    private val PLAY_PAUSE_DOUBLE_TAP_TIMEOUT_MS =
      ViewConfiguration.getDoubleTapTimeout().toLong()
  }

  private val appContext = context.applicationContext
  private val powerManager = requireNotNull(appContext.getSystemService(PowerManager::class.java))
  private val handler = Handler(Looper.getMainLooper())
  private val inputManager = appContext.getSystemService(InputManager::class.java)
  private val uiModeManager = appContext.getSystemService(UiModeManager::class.java)

  private var enabled = false
  private var pressedDirection = 0
  private var longPressTriggered = false
  private var longPressRunnable: Runnable? = null
  private var stalePressRunnable: Runnable? = null
  private var pendingVolumeTapDirection = 0
  private var pendingVolumeTapRunnable: Runnable? = null
  private var currentPlaybackState = PlaybackState.STATE_NONE
  private var playPauseToggleGestureConsumed = false
  private var pendingPlayPauseToggle: Runnable? = null
  private var userEnabled = false
  private var lastPlayWhenReady = false
  private var lastPlaybackState = Player.STATE_IDLE

  /** Re-evaluates interception when a keyboard or headset with a mute key connects or leaves. */
  private val inputDeviceListener =
    object : InputManager.InputDeviceListener {
      override fun onInputDeviceAdded(deviceId: Int) = reevaluate()

      override fun onInputDeviceRemoved(deviceId: Int) = reevaluate()

      override fun onInputDeviceChanged(deviceId: Int) = reevaluate()
    }

  /** Re-evaluates interception when a Bluetooth or car audio route connects or disconnects. */
  private val audioDeviceCallback =
    object : AudioDeviceCallback() {
      override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = reevaluate()

      override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = reevaluate()
    }

  init {
    inputManager?.registerInputDeviceListener(inputDeviceListener, handler)
    audioManager.registerAudioDeviceCallback(audioDeviceCallback, handler)
  }

  private val volumeProvider =
    object : VolumeProvider(VolumeProvider.VOLUME_CONTROL_RELATIVE, 100, 50) {
      // MediaSession delivers this on the callback handler (the main looper), so handle it
      // inline: re-posting could let an overdue long-press timer run before the release.
      override fun onAdjustVolume(direction: Int) =
        handleVolumeAdjustment(direction, isFromHardwareVolumeKey())
    }

  private val mediaSession =
    MediaSession(appContext, "EchoMusicScreenOffVolumeKeys").apply {
      setCallback(
        object : MediaSession.Callback() {
          override fun onPlay() {
            cancelPendingPlayPauseToggle()
            onPlayRequested()
          }

          override fun onPause() {
            cancelPendingPlayPauseToggle()
            onPauseRequested()
          }

          override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
            val keyEvent =
              IntentCompat.getParcelableExtra(
                mediaButtonIntent,
                Intent.EXTRA_KEY_EVENT,
                KeyEvent::class.java,
              )
            val isPlayPauseToggle =
              keyEvent?.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
                keyEvent?.keyCode == KeyEvent.KEYCODE_HEADSETHOOK

            if (!isPlayPauseToggle) {
              return super.onMediaButtonEvent(mediaButtonIntent)
            }

            if (keyEvent.action == KeyEvent.ACTION_UP && playPauseToggleGestureConsumed) {
              playPauseToggleGestureConsumed = false
              return true
            }

            if (keyEvent.action == KeyEvent.ACTION_DOWN && playPauseToggleGestureConsumed) {
              // Repeats of the held press stay consumed. A fresh press (repeatCount 0) means the
              // previous ACTION_UP was lost, so clear the stale flag and handle it normally.
              if (keyEvent.repeatCount > 0) return true
              playPauseToggleGestureConsumed = false
            }

            if (
              currentPlaybackState == PlaybackState.STATE_BUFFERING ||
                currentPlaybackState == PlaybackState.STATE_PLAYING
            ) {
              if (keyEvent.action == KeyEvent.ACTION_DOWN) {
                playPauseToggleGestureConsumed = true
                if (keyEvent.repeatCount == 0) {
                  if (pendingPlayPauseToggle != null) {
                    cancelPendingPlayPauseToggle()
                    onNextTrack()
                  } else {
                    schedulePlayPauseToggle()
                  }
                }
                return true
              }
            }

            return super.onMediaButtonEvent(mediaButtonIntent)
          }

          override fun onSkipToNext() = onNextTrack()

          override fun onSkipToPrevious() = onPreviousTrack()

          // While active this session receives media buttons, so forward the remaining
          // transport commands to the player instead of swallowing them.
          override fun onFastForward() = onFastForwardRequested()

          override fun onRewind() = onRewindRequested()

          override fun onStop() {
            cancelPendingPlayPauseToggle()
            onStopRequested()
          }
        },
        handler
      )
    }

  /** User setting; when off, volume routing is never taken over, so the mute key keeps working. */
  fun setUserEnabled(value: Boolean) {
    if (userEnabled == value) return
    userEnabled = value
    reevaluate()
  }

  private fun reevaluate() = update(lastPlayWhenReady, lastPlaybackState)

  /**
   * True while an external input device (USB/Bluetooth keyboard, headset, remote) that reports a
   * mute key is connected. Built-in devices are ignored because their generic key layouts often
   * claim a mute key the hardware doesn't have. Before API 29 external devices can't be told apart.
   */
  private fun hasExternalMuteKey(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val manager = inputManager ?: return false
    return runCatching {
      manager.inputDeviceIds.any { id ->
        val device: InputDevice = manager.getInputDevice(id) ?: return@any false
        device.isExternal && device.hasKeys(KeyEvent.KEYCODE_VOLUME_MUTE).firstOrNull() == true
      }
    }.getOrDefault(false)
  }

  private fun hasBluetoothOrCarAudioRoute(): Boolean {
    if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_CAR) return true
    return runCatching {
      audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { device ->
        device.isSink && isBluetoothAudioDeviceType(device.type)
      }
    }.getOrDefault(false)
  }

  fun update(
    playWhenReady: Boolean,
    playbackState: Int,
    refreshPriority: Boolean = false,
  ) {
    lastPlayWhenReady = playWhenReady
    lastPlaybackState = playbackState
    val shadowingActive = isShadowingActive()
    val playbackActive =
      shadowingActive ||
        (playWhenReady &&
          (playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_READY))
    if (!playWhenReady && !shadowingActive) cancelPendingPress(flushSingleTap = true)
    // Independent of `enabled`: a tap accepted before the screen turned on must still be
    // dropped if playback then pauses, ends or goes idle; READY/BUFFERING updates keep it.
    if (!playbackActive) cancelPendingPlayPauseToggle()

    val isCarMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_CAR
    val skipForAudioRoute = if (shadowingActive) isCarMode else hasBluetoothOrCarAudioRoute()
    // Remote playback drops the mute key and hijacks car head-unit displays; keep main session
    // in charge there, while allowing Bluetooth earbuds during active Shadowing Practice.
    val shouldIntercept =
      shouldInterceptScreenOffVolumeKeys(
        playbackActive = playbackActive,
        isInteractive = powerManager.isInteractive,
        userEnabled = userEnabled || shadowingActive,
        hasExternalMuteKey = hasExternalMuteKey(),
        hasBluetoothOrCarAudio = skipForAudioRoute,
      )
    if (shouldIntercept) {
      currentPlaybackState =
        if (!shadowingActive && playbackState == Player.STATE_BUFFERING) {
          PlaybackState.STATE_BUFFERING
        } else {
          PlaybackState.STATE_PLAYING
        }
      if (!enabled) {
        enabled = true
        mediaSession.setPlaybackToRemote(volumeProvider)
        mediaSession.setPlaybackState(buildPlaybackState(currentPlaybackState))
        mediaSession.setActive(true)
        Timber.tag(TAG).d("Screen-off volume-key controls enabled")
      } else {
        if (refreshPriority) {
          refreshSessionPriority()
        } else {
          mediaSession.setPlaybackState(buildPlaybackState(currentPlaybackState))
        }
      }
    } else if (enabled) {
      enabled = false
      currentPlaybackState = PlaybackState.STATE_NONE
      cancelPendingPress(flushSingleTap = true)
      playPauseToggleGestureConsumed = false
      mediaSession.setActive(false)
      mediaSession.setPlaybackToLocal(
        AudioAttributes.Builder()
          .setLegacyStreamType(AudioManager.STREAM_MUSIC)
          .build()
      )
      mediaSession.setPlaybackState(
        buildPlaybackState(PlaybackState.STATE_NONE)
      )
      Timber.tag(TAG).d("Screen-off volume-key controls disabled")
    }
  }

  /**
   * Volume keys pressed while the screen is off are dispatched to this session by the system
   * (system UID), and only those come as a key-down/release pair. Volume commands sent by other
   * apps or controllers carry their own identity and have no release, so they must never be
   * treated as a hold. Before API 28 the caller can't be identified; assume a key press.
   */
  private fun isFromHardwareVolumeKey(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return true
    return runCatching { mediaSession.currentControllerInfo.uid == Process.SYSTEM_UID }
      .getOrDefault(true)
  }

  private fun handleVolumeAdjustment(direction: Int, fromHardwareKey: Boolean) {
    if (!enabled) return

    if (direction == 0) {
      finishPress()
      return
    }

    if (direction != AudioManager.ADJUST_RAISE &&
      direction != AudioManager.ADJUST_LOWER
    ) {
      return
    }

    if (!fromHardwareKey) {
      // Standalone volume command: apply it as volume only, outside hold detection.
      audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
      return
    }

    // Ignore repeated adjustment callbacks generated while a key is held, but keep the
    // stale-press watchdog alive while they keep arriving.
    if (pressedDirection != 0) {
      if (direction == pressedDirection) scheduleStalePressReset()
      return
    }

    if (isShadowingActive() && pendingVolumeTapDirection == direction && pendingVolumeTapRunnable != null) {
      pendingVolumeTapRunnable?.let(handler::removeCallbacks)
      pendingVolumeTapRunnable = null
      pendingVolumeTapDirection = 0
      pressedDirection = direction
      longPressTriggered = true
      if (direction == AudioManager.ADJUST_RAISE) {
        Timber.tag(TAG).d("Double tap volume up (on press): next shadowing sentence")
        onDoubleTapVolumeUp()
        refreshSessionPriority(PlaybackState.STATE_SKIPPING_TO_NEXT)
      } else {
        Timber.tag(TAG).d("Double tap volume down (on press): previous shadowing sentence")
        onDoubleTapVolumeDown()
        refreshSessionPriority(PlaybackState.STATE_SKIPPING_TO_PREVIOUS)
      }
      scheduleStalePressReset()
      return
    }

    pressedDirection = direction
    longPressTriggered = false
    val runnable =
      Runnable {
        if (enabled && pressedDirection == direction && !longPressTriggered) {
          longPressTriggered = true
          if (direction == AudioManager.ADJUST_RAISE) {
            Timber.tag(TAG).d("Long press volume up: next track")
            onNextTrack()
            refreshSessionPriority(PlaybackState.STATE_SKIPPING_TO_NEXT)
          } else {
            Timber.tag(TAG).d("Long press volume down: previous track")
            onLongPressPreviousTrack()
            refreshSessionPriority(PlaybackState.STATE_SKIPPING_TO_PREVIOUS)
          }
        }
      }
    longPressRunnable = runnable
    handler.postDelayed(runnable, LONG_PRESS_TIMEOUT_MS)
    scheduleStalePressReset()
  }

  private fun scheduleStalePressReset() {
    stalePressRunnable?.let(handler::removeCallbacks)
    val runnable =
      Runnable {
        stalePressRunnable = null
        if (pressedDirection != 0) {
          Timber.tag(TAG).d("No release for volume adjustment; clearing stale press")
          cancelPendingPress()
        }
      }
    stalePressRunnable = runnable
    handler.postDelayed(runnable, STALE_PRESS_TIMEOUT_MS)
  }

  private fun finishPress() {
    if (pressedDirection == 0) return
    longPressRunnable?.let(handler::removeCallbacks)
    longPressRunnable = null
    stalePressRunnable?.let(handler::removeCallbacks)
    stalePressRunnable = null

    if (!longPressTriggered) {
      val dir = pressedDirection
      if (isShadowingActive()) {
        if (pendingVolumeTapDirection == dir && pendingVolumeTapRunnable != null) {
          // Rapid double press detected! Skip to next/previous sentence without changing volume.
          pendingVolumeTapRunnable?.let(handler::removeCallbacks)
          pendingVolumeTapRunnable = null
          pendingVolumeTapDirection = 0
          if (dir == AudioManager.ADJUST_RAISE) {
            Timber.tag(TAG).d("Double tap volume up: next shadowing sentence")
            onDoubleTapVolumeUp()
            refreshSessionPriority(PlaybackState.STATE_SKIPPING_TO_NEXT)
          } else {
            Timber.tag(TAG).d("Double tap volume down: previous shadowing sentence")
            onDoubleTapVolumeDown()
            refreshSessionPriority(PlaybackState.STATE_SKIPPING_TO_PREVIOUS)
          }
        } else {
          // Flush any opposite pending tap first, then wait briefly to see if a second press arrives.
          flushPendingVolumeTap()
          pendingVolumeTapDirection = dir
          val runnable =
            Runnable {
              val pendingDir = pendingVolumeTapDirection
              pendingVolumeTapDirection = 0
              pendingVolumeTapRunnable = null
              if (pendingDir != 0) {
                audioManager.adjustStreamVolume(
                  AudioManager.STREAM_MUSIC,
                  pendingDir,
                  AudioManager.FLAG_SHOW_UI,
                )
              }
            }
          pendingVolumeTapRunnable = runnable
          handler.postDelayed(runnable, DOUBLE_TAP_VOLUME_TIMEOUT_MS)
        }
      } else {
        // A tap remains a normal volume adjustment; only a hold is remapped.
        audioManager.adjustStreamVolume(
          AudioManager.STREAM_MUSIC,
          dir,
          AudioManager.FLAG_SHOW_UI,
        )
      }
    }

    pressedDirection = 0
    longPressTriggered = false
  }

  private fun flushPendingVolumeTap() {
    val runnable = pendingVolumeTapRunnable ?: return
    val pendingDir = pendingVolumeTapDirection
    handler.removeCallbacks(runnable)
    pendingVolumeTapRunnable = null
    pendingVolumeTapDirection = 0
    if (pendingDir != 0) {
      audioManager.adjustStreamVolume(
        AudioManager.STREAM_MUSIC,
        pendingDir,
        AudioManager.FLAG_SHOW_UI,
      )
    }
  }

  private fun cancelPendingPress(flushSingleTap: Boolean = false) {
    longPressRunnable?.let(handler::removeCallbacks)
    longPressRunnable = null
    stalePressRunnable?.let(handler::removeCallbacks)
    stalePressRunnable = null
    if (flushSingleTap) {
      flushPendingVolumeTap()
    } else {
      pendingVolumeTapRunnable?.let(handler::removeCallbacks)
      pendingVolumeTapRunnable = null
      pendingVolumeTapDirection = 0
    }
    pressedDirection = 0
    longPressTriggered = false
  }

  private fun schedulePlayPauseToggle() {
    val runnable =
      Runnable {
        pendingPlayPauseToggle = null
        // Not gated on `enabled`: the tap was accepted while intercepting, and turning the
        // screen on before the double-tap timeout must not drop it.
        if (isPlaybackRequested()) {
          onPauseRequested()
        } else {
          onPlayRequested()
        }
      }
    pendingPlayPauseToggle = runnable
    handler.postDelayed(runnable, PLAY_PAUSE_DOUBLE_TAP_TIMEOUT_MS)
  }

  private fun cancelPendingPlayPauseToggle() {
    pendingPlayPauseToggle?.let(handler::removeCallbacks)
    pendingPlayPauseToggle = null
  }

  private fun buildPlaybackState(state: Int): PlaybackState =
    PlaybackState.Builder()
      .setActions(
        PlaybackState.ACTION_PLAY or
          PlaybackState.ACTION_PAUSE or
          PlaybackState.ACTION_SKIP_TO_NEXT or
          PlaybackState.ACTION_SKIP_TO_PREVIOUS or
          PlaybackState.ACTION_FAST_FORWARD or
          PlaybackState.ACTION_REWIND or
          PlaybackState.ACTION_STOP
      )
      .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
      .build()

  private fun refreshSessionPriority(
    transitionState: Int = PlaybackState.STATE_SKIPPING_TO_NEXT
  ) {
    if (!enabled) return
    mediaSession.setPlaybackState(buildPlaybackState(transitionState))
    handler.postDelayed(
      {
        if (enabled) {
          mediaSession.setPlaybackState(buildPlaybackState(currentPlaybackState))
          mediaSession.setActive(true)
        }
      },
      200L
    )
  }

  fun release() {
    runCatching { inputManager?.unregisterInputDeviceListener(inputDeviceListener) }
    runCatching { audioManager.unregisterAudioDeviceCallback(audioDeviceCallback) }
    enabled = false
    cancelPendingPress()
    cancelPendingPlayPauseToggle()
    playPauseToggleGestureConsumed = false
    handler.removeCallbacksAndMessages(null)
    runCatching {
      mediaSession.setActive(false)
      mediaSession.release()
    }.onFailure {
      Timber.tag(TAG).w(it, "Failed to release screen-off volume-key session")
    }
  }
}

internal fun isBluetoothAudioDeviceType(
  type: Int,
  sdkInt: Int = Build.VERSION.SDK_INT,
): Boolean {
  if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
    return true
  }
  if (sdkInt >= Build.VERSION_CODES.P && type == AudioDeviceInfo.TYPE_HEARING_AID) {
    return true
  }
  if (
    sdkInt >= Build.VERSION_CODES.S &&
      (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
  ) {
    return true
  }
  if (sdkInt >= Build.VERSION_CODES.TIRAMISU && type == AudioDeviceInfo.TYPE_BLE_BROADCAST) {
    return true
  }
  return false
}

internal fun shouldInterceptScreenOffVolumeKeys(
  playbackActive: Boolean,
  isInteractive: Boolean,
  userEnabled: Boolean,
  hasExternalMuteKey: Boolean,
  hasBluetoothOrCarAudio: Boolean,
): Boolean =
  playbackActive &&
    !isInteractive &&
    userEnabled &&
    !hasExternalMuteKey &&
    !hasBluetoothOrCarAudio
