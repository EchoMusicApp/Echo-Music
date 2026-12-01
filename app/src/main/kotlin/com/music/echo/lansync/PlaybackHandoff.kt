package echo.music.iad1tya.lansync

internal suspend fun <T> sendHandoffAfterPause(
  pauseLocalPlayback: () -> Unit,
  send: suspend () -> T,
): T {
  // The receiver may start playback even when unpairing prevents its reply from arriving.
  pauseLocalPlayback()
  return send()
}
