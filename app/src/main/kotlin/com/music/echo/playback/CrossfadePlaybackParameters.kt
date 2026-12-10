package echo.music.iad1tya.playback

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player

/**
 * Loads [outgoing]'s playlist into the crossfade [incoming] player and prepares it, muted, at
 * [targetIndex]. [automixStartMs] is the automix plan's beat-aligned start, or null for a plain
 * crossfade (starts at 0). The user's speed and pitch are carried over in both cases. Leaves
 * `playWhenReady` untouched.
 */
internal fun prepareIncomingCrossfadePlayer(
  outgoing: Player,
  incoming: Player,
  targetIndex: Int,
  automixStartMs: Long?,
  repeatMode: Int,
  shuffleModeEnabled: Boolean,
) {
  incoming.setMediaItems(List(outgoing.mediaItemCount) { outgoing.getMediaItemAt(it) })
  incoming.seekTo(targetIndex, automixStartMs ?: 0)
  syncCrossfadePlaybackParameters(outgoing, incoming)
  incoming.volume = 0f
  incoming.repeatMode = repeatMode
  incoming.shuffleModeEnabled = shuffleModeEnabled
  incoming.prepare()
}

/**
 * Copies [outgoing]'s speed and pitch to [incoming] so they survive every crossfade or automix
 * swap. Falls back to the defaults when [outgoing]'s parameters cannot be read.
 */
internal fun syncCrossfadePlaybackParameters(outgoing: Player, incoming: Player) {
  incoming.playbackParameters =
    try {
      outgoing.playbackParameters
    } catch (e: Exception) {
      PlaybackParameters.DEFAULT
    }
}
