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
 * Captures the user's normal [PlaybackParameters] before the first clip and restores them via
 * [restorePlaybackSpeed] whenever Shadowing Mode stops, completes, or closes.
 */
class EchoMusicClipPlayer(
  private val playerConnection: PlayerConnection,
  private val isRestricted: () -> Boolean = { false },
) : AudioClipPlayer {

  private var savedPlaybackParameters: PlaybackParameters? = null

  override suspend fun playClip(
    startMs: Long,
    endMs: Long,
    speed: Float,
    onProgress: (Float) -> Unit,
  ) {
    if (isRestricted()) {
      throw IllegalStateException("Shadowing Mode is unavailable during Cast or guest listening.")
    }

    val safeStart = startMs.coerceAtLeast(0L)
    val safeEnd = endMs.coerceAtLeast(safeStart + 500L)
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

      try {
        player.playbackParameters = PlaybackParameters(safeSpeed, 1.0f)
        player.seekTo(safeStart)
        player.play()

        // Allow ExoPlayer to settle after seeking
        delay(45L)

        val maxWaitMs = clipDuration * 4 + 8_000L
        var elapsedMs = 0L

        while (true) {
          val activeMediaId = player.currentMediaItem?.mediaId
          if (targetMediaId != null && activeMediaId != targetMediaId) {
            throw IllegalStateException("Track changed — shadowing paused.")
          }

          if (player.playbackState == Player.STATE_ENDED) {
            onProgress(1f)
            break
          }

          val position = player.currentPosition
          val progress = ((position - safeStart).toFloat() / clipDuration.toFloat()).coerceIn(0f, 1f)
          onProgress(progress)

          if (position >= safeEnd || elapsedMs > maxWaitMs) {
            onProgress(1f)
            break
          }

          delay(30L)
          elapsedMs += 30L
        }
      } finally {
        player.pause()
      }
    }
  }

  override fun pause() {
    try {
      playerConnection.player.pause()
    } catch (_: Exception) {}
  }

  fun restorePlaybackSpeed() {
    val previous = savedPlaybackParameters ?: return
    savedPlaybackParameters = null
    try {
      playerConnection.player.playbackParameters = previous
    } catch (_: Exception) {}
  }
}
