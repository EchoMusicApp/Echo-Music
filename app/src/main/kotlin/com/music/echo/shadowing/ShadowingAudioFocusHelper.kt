package echo.music.iad1tya.shadowing

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

/**
 * Coordinates transient speech audio focus for Shadowing TTS speakers so incoming calls,
 * VoIP apps, or other media interruptions stop dictation cleanly instead of talking over them.
 */
internal class ShadowingAudioFocusHelper(
  context: Context,
  private val onFocusLost: () -> Unit,
) {
  private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
  private var focusRequest: AudioFocusRequest? = null
  @Volatile private var hasFocus: Boolean = false

  private val focusListener =
    AudioManager.OnAudioFocusChangeListener { change ->
      if (
        change == AudioManager.AUDIOFOCUS_LOSS ||
          change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
          change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
      ) {
        hasFocus = false
        onFocusLost()
      }
    }

  /**
   * Returns `true` when safe to speak aloud. Returns `false` if a phone/VoIP call is active
   * or the system denies transient focus.
   */
  fun requestFocus(): Boolean {
    val am = audioManager ?: return true
    if (am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION || am.mode == AudioManager.MODE_RINGTONE) {
      return false
    }
    if (hasFocus) return true
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val req =
        focusRequest
          ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
              AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
            )
            .setOnAudioFocusChangeListener(focusListener)
            .build()
            .also { focusRequest = it }
      val result = runCatching { am.requestAudioFocus(req) }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
      hasFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
      hasFocus
    } else {
      @Suppress("DEPRECATION")
      val result =
        runCatching {
          am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
      hasFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
      hasFocus
    }
  }

  fun abandonFocus() {
    val am = audioManager ?: return
    if (!hasFocus) return
    hasFocus = false
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        focusRequest?.let { am.abandonAudioFocusRequest(it) }
      } else {
        @Suppress("DEPRECATION")
        am.abandonAudioFocus(focusListener)
      }
    }
  }
}
