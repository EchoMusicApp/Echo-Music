package echo.music.iad1tya.playback

import androidx.media3.common.PlaybackParameters

/**
 * Playback parameters the incoming crossfade player must use, so a user's custom speed and pitch
 * survive every crossfade or automix swap. Falls back to the defaults when the outgoing player's
 * parameters cannot be read.
 */
internal fun incomingCrossfadePlaybackParameters(
  outgoing: () -> PlaybackParameters,
): PlaybackParameters =
  try {
    outgoing()
  } catch (e: Exception) {
    PlaybackParameters.DEFAULT
  }
