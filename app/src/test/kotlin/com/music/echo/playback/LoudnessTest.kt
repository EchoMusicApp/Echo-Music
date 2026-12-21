package echo.music.iad1tya.playback

import echo.music.iad1tya.db.entities.FormatEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class LoudnessTest {
  private fun format(relative: Double?, absolute: Double?) =
    FormatEntity("id", 251, "audio/webm", "opus", 128_000, 48_000, 1L, relative, absolute, null)

  /** YouTube's two figures for one song (a loud one: 6.89 dB over its reference, -7.11 LKFS). */
  @Test
  fun bothFiguresGiveTheSameLoudness() {
    assertEquals(6.89, format(6.89, -7.11).relativeLoudnessDb!!, 1e-6)
    assertEquals(6.89, format(null, -7.11).relativeLoudnessDb!!, 1e-6)
    assertEquals(null, format(null, null).relativeLoudnessDb)
  }
}
