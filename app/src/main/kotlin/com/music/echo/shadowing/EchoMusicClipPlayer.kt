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
 * Adds gentle audio fade-in / fade-out volume ramps and tiny lead-in/tail padding so sentence
 * cuts feel smooth and natural instead of harsh chops. Always captures and restores both
 * [PlaybackParameters] and `player.volume`.
 */
class EchoMusicClipPlayer(
  private val playerConnection: PlayerConnection,
  private val isRestricted: () -> Boolean = { false },
) : AudioClipPlayer {

  companion object {
    private const val LEAD_IN_PAD_MS = 70L
    private const val TAIL_PAD_MS = 120L
    private const val FADE_IN_MS = 140L
    private const val FADE_OUT_MS = 220L
    private const val TICK_MS = 25L
  }

  private var savedPlaybackParameters: PlaybackParameters? = null
  private var savedVolume: Float? = null

  override suspend fun playClip(
    startMs: Long,
    endMs: Long,
    speed: Float,
    onProgress: (Float) -> Unit,
  ) {
    if (isRestricted()) {
      throw IllegalStateException("Shadowing Mode is unavailable during Cast or guest listening.")
    }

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
        savedVolume = player.volume.coerceIn(0f, 1f)
      }
      val baseVolume = savedVolume ?: 1f

      try {
        player.playbackParameters = PlaybackParameters(safeSpeed, 1.0f)
        player.volume = 0f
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

          // Smooth micro volume envelope: gentle fade-in at start, smooth fade-out at tail
          val elapsedClipMs = (position - safeStart).coerceAtLeast(0L)
          val remainingClipMs = (safeEnd - position).coerceAtLeast(0L)
          val fadeInGain =
            if (FADE_IN_MS > 0L) (elapsedClipMs.toFloat() / FADE_IN_MS.toFloat()).coerceIn(0f, 1f) else 1f
          val fadeOutGain =
            if (FADE_OUT_MS > 0L) (remainingClipMs.toFloat() / FADE_OUT_MS.toFloat()).coerceIn(0f, 1f) else 1f
          val envelope = minOf(fadeInGain, fadeOutGain).coerceIn(0f, 1f)
          player.volume = baseVolume * envelope

          if (position >= safeEnd || elapsedMs > maxWaitMs) {
            // Brief soft tail fade before pausing so cuts never click or pop
            val steps = 4
            for (i in steps - 1 downTo 0) {
              player.volume = baseVolume * (i.toFloat() / steps.toFloat())
              delay(22L)
            }
            onProgress(1f)
            break
          }

          delay(TICK_MS)
          elapsedMs += TICK_MS
        }
      } finally {
        player.pause()
        savedVolume?.let { vol ->
          try {
            player.volume = vol
          } catch (_: Exception) {}
        }
      }
    }
  }

  override fun pause() {
    try {
      playerConnection.player.pause()
      savedVolume?.let { vol ->
        playerConnection.player.volume = vol
      }
    } catch (_: Exception) {}
  }

  fun restorePlaybackSpeed() {
    val previousParams = savedPlaybackParameters
    val previousVolume = savedVolume
    savedPlaybackParameters = null
    savedVolume = null
    try {
      if (previousParams != null) playerConnection.player.playbackParameters = previousParams
      if (previousVolume != null) playerConnection.player.volume = previousVolume
    } catch (_: Exception) {}
  }
}
