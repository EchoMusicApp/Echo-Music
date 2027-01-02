package echo.music.iad1tya.lyrics.shadowing

interface AudioClipPlayer {
  suspend fun playClip(
    startMs: Long,
    endMs: Long,
    speed: Float,
    onProgress: (Float) -> Unit,
  )

  fun pause()
}

interface SpeechSpeaker {
  suspend fun speak(
    text: String,
    rate: Float,
    voiceName: String?,
  )

  fun stop()
}
