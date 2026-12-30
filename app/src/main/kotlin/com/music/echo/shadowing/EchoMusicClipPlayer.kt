package echo.music.iad1tya.shadowing

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import echo.music.iad1tya.lyrics.shadowing.AudioClipPlayer
import echo.music.iad1tya.playback.PlayerConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Adapts Echo Music's live Media3 ExoPlayer (owned by [PlayerConnection]) to [AudioClipPlayer].
 *
 * Uses configurable fade-in / fade-out volume ramps (`fadeProvider`) so sentence cuts feel smooth
 * and natural. Exposes [isDrivingPlayer] + [lastDriveEndElapsedMs] so [ShadowingSessionManager]
 * can immediately yield control whenever the user presses Play normally in Echo Music or switches
 * songs manually. Always restores both [PlaybackParameters] and `player.volume`.
 */
class EchoMusicClipPlayer(
  private val playerConnection: PlayerConnection,
  private val isRestricted: () -> Boolean = { false },
  private val fadeProvider: () -> Pair<Long, Long> = { 140L to 220L },
  private val suppressPauseProvider: () -> Boolean = { false },
) : AudioClipPlayer {

  companion object {
    private const val LEAD_IN_PAD_MS = 70L
    private const val TAIL_PAD_MS = 120L
    private const val TICK_MS = 25L
  }

  private var savedPlaybackParameters: PlaybackParameters? = null
  private var savedVolume: Float? = null

  @Volatile var isDrivingPlayer: Boolean = false
    private set

  @Volatile var lastDriveEndElapsedMs: Long = 0L
    private set

  @Volatile private var skipPauseForTakeover: Boolean = false

  fun markYieldingToNormalPlayback() {
    skipPauseForTakeover = true
  }

  override suspend fun playClip(
    startMs: Long,
    endMs: Long,
    speed: Float,
    onProgress: (Float) -> Unit,
  ) {
    if (isRestricted()) {
      throw IllegalStateException("Shadowing Mode is unavailable during Cast or guest listening.")
    }

    val (rawFadeIn, rawFadeOut) = fadeProvider()
    val fadeInMs = rawFadeIn.coerceIn(0L, 600L)
    val fadeOutMs = rawFadeOut.coerceIn(0L, 800L)

    val safeStart = (startMs - LEAD_IN_PAD_MS).coerceAtLeast(0L)
    val safeEnd = (endMs + TAIL_PAD_MS).coerceAtLeast(safeStart + 500L)
    val clipDuration = (safeEnd - safeStart).coerceAtLeast(1L)
    val safeSpeed = speed.coerceIn(0.5f, 1.5f)
    val targetMediaId =
      withContext(Dispatchers.Main) {
        playerConnection.player.currentMediaItem?.mediaId
      }

    withContext(Dispatchers.Main) {
      val player = playerConnection.player
      if (savedPlaybackParameters == null) {
        savedPlaybackParameters = player.playbackParameters
      }
      if (savedVolume == null) {
        savedVolume = player.volume.coerceIn(0.05f, 1f)
      }
      val baseVolume = savedVolume ?: 1f

      skipPauseForTakeover = false
      isDrivingPlayer = true
      try {
        player.playbackParameters = PlaybackParameters(safeSpeed, 1.0f)
        player.volume = if (fadeInMs > 0L) 0f else baseVolume
        player.seekTo(safeStart)
        player.play()

        delay(35L)

        val maxWaitMs = clipDuration * 4 + 8_000L
        var elapsedMs = 0L

        while (true) {
          val activeMediaId = player.currentMediaItem?.mediaId
          if (targetMediaId != null && activeMediaId != null && activeMediaId != targetMediaId) {
            throw IllegalStateException("Track changed — shadowing paused.")
          }

          if (player.playbackState == Player.STATE_ENDED) {
            onProgress(1f)
            break
          }

          val position = player.currentPosition
          val progress = ((position - safeStart).toFloat() / clipDuration.toFloat()).coerceIn(0f, 1f)
          onProgress(progress)

          val elapsedClipMs = (position - safeStart).coerceAtLeast(0L)
          val remainingClipMs = (safeEnd - position).coerceAtLeast(0L)
          val fadeInGain =
            if (fadeInMs > 0L) (elapsedClipMs.toFloat() / fadeInMs.toFloat()).coerceIn(0f, 1f) else 1f
          val fadeOutGain =
            if (fadeOutMs > 0L) (remainingClipMs.toFloat() / fadeOutMs.toFloat()).coerceIn(0f, 1f) else 1f
          val envelope = minOf(fadeInGain, fadeOutGain).coerceIn(0f, 1f)
          player.volume = baseVolume * envelope

          if (position >= safeEnd || elapsedMs > maxWaitMs) {
            if (fadeOutMs > 0L) {
              val steps = 4
              val stepDelay = (fadeOutMs / 10L).coerceIn(12L, 35L)
              for (i in steps - 1 downTo 0) {
                player.volume = baseVolume * (i.toFloat() / steps.toFloat())
                delay(stepDelay)
              }
            }
            onProgress(1f)
            break
          }

          delay(TICK_MS)
          elapsedMs += TICK_MS
        }
      } finally {
        if (!skipPauseForTakeover && !suppressPauseProvider()) {
          try {
            player.pause()
          } catch (_: Exception) {}
        }
        savedVolume?.let { vol ->
          try {
            player.volume = vol
          } catch (_: Exception) {}
        }
        lastDriveEndElapsedMs = android.os.SystemClock.elapsedRealtime()
        isDrivingPlayer = false
      }
    }
  }

  override fun pause() {
    isDrivingPlayer = false
    lastDriveEndElapsedMs = android.os.SystemClock.elapsedRealtime()
    try {
      if (!skipPauseForTakeover && !suppressPauseProvider()) {
        playerConnection.player.pause()
      }
      savedVolume?.let { vol ->
        playerConnection.player.volume = vol
      }
    } catch (_: Exception) {}
  }

  fun restorePlaybackSpeed() {
    isDrivingPlayer = false
    val previousParams = savedPlaybackParameters ?: PlaybackParameters(1.0f, 1.0f)
    val previousVolume = savedVolume ?: 1.0f
    savedPlaybackParameters = null
    savedVolume = null
    try {
      playerConnection.player.playbackParameters = previousParams
      playerConnection.player.volume = previousVolume
    } catch (_: Exception) {}
  }
}
