package echo.music.iad1tya.utils

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class RingtoneTrimCommandTest {
  @Test
  fun `dialog seconds become the selected millisecond interval passed to ffmpeg`() {
    val sliderDurationSec = RingtoneTrimSelection.sliderDurationSeconds(200_000L)
    val selectedRangeMs = RingtoneTrimSelection.toMilliseconds(100f, 120f)

    assertEquals(200f, sliderDurationSec, 0f)
    assertEquals(100_000L, selectedRangeMs.first)
    assertEquals(120_000L, selectedRangeMs.second)
    assertEquals(
      "100.000",
      RingtoneTrimCommand.arguments(
        "source.webm",
        "ringtone.m4a",
        selectedRangeMs.first,
        selectedRangeMs.second,
      )[2],
    )
  }

  @Test
  fun `trims selected interval and encodes ringtone as AAC`() {
    assertArrayEquals(
      arrayOf(
        "-y",
        "-ss",
        "12.500",
        "-i",
        "source.webm",
        "-t",
        "7.500",
        "-vn",
        "-c:a",
        "aac",
        "-b:a",
        "192k",
        "ringtone.m4a",
      ),
      RingtoneTrimCommand.arguments("source.webm", "ringtone.m4a", 12_500, 20_000),
    )
  }

  @Test(expected = IllegalArgumentException::class)
  fun `rejects an empty selected interval`() {
    RingtoneTrimCommand.arguments("source.webm", "ringtone.m4a", 20_000, 20_000)
  }
}
