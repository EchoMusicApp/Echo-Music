package echo.music.iad1tya.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WindowCollectorTest {
  private val rate = 1_000

  /** A "song" whose every sample is its own frame index: windows show where they came from. */
  private fun feed(c: WindowCollector, frames: Int, block: Int) {
    var at = 0
    while (at < frames) {
      val n = minOf(block, frames - at)
      c.add(FloatArray(n) { (at + it).toFloat() }, rate)
      at += n
    }
  }

  @Test
  fun theWindowsAreCutWhereTheSeparateDecodesReadThem() {
    val c = WindowCollector(durationMs = 100_000, headMs = 20_000, middleMs = 18_000, tailMs = 30_000)
    feed(c, 100_000, 777)
    val head = c.head()!!
    assertEquals(20_000, head.samples.size)
    assertEquals(0f, head.samples[0])
    assertEquals(19_999f, head.samples.last())
    val (middle, middleStart) = c.middle()!!
    assertEquals(41_000L, middleStart)
    assertEquals(41_000f, middle.samples[0])
    assertEquals(58_999f, middle.samples.last())
    val (tail, tailStart) = c.tail()!!
    assertEquals(70_000L, tailStart)
    assertEquals(70_000f, tail.samples[0])
    assertEquals(99_999f, tail.samples.last())
    assertEquals(100_000L, c.decodedMs)
  }

  @Test
  fun aDecodeCutShortHasNoMiddleAndItsTailEndsWhereItStopped() {
    val c = WindowCollector(durationMs = 200_000, headMs = 20_000, middleMs = 18_000, tailMs = 30_000)
    feed(c, 60_000, 1_024)
    assertNotNull(c.head())
    assertNull(c.middle())
    // The caller checks the tail reaches the stated end; here it stops at 60 s.
    assertEquals(30_000L, c.tail()!!.second)
    assertEquals(60_000L, c.decodedMs)
  }

  @Test
  fun windowsStartWhereTheDecoderSaysTheirSamplesPlay() {
    // A decoder that drops 312 ms of priming: its blocks play 312 ms later than their frame count says.
    val c = WindowCollector(durationMs = 100_000, headMs = 20_000, middleMs = 18_000, tailMs = 30_000)
    var at = 0
    while (at < 99_688) {
      val n = minOf(1_000, 99_688 - at)
      c.add(FloatArray(n) { (at + it).toFloat() }, rate, ptsUs = (at + 312) * 1_000L)
      at += n
    }
    assertEquals(41_312L, c.middle()!!.second)
    assertEquals(70_000L, c.tail()!!.second)
    assertEquals(100_000L, c.endedAtMs)
  }

  @Test
  fun theVoiceWindowsAreLongerAndAtAboutSixteenKilohertz() {
    val r = 48_000
    val c = WindowCollector(durationMs = 200_000, headMs = 20_000, middleMs = 18_000, tailMs = 30_000, voiceHeadMs = 45_000, voiceTailMs = 90_000)
    var at = 0
    val frames = 200 * r
    while (at < frames) {
      val n = minOf(4_800, frames - at)
      c.add(FloatArray(n) { ((at + it) / r).toFloat() }, r) // each sample: the second it plays in
      at += n
    }
    val head = c.voiceHead()!!
    assertEquals(16_000, head.sampleRate)
    assertEquals(45 * 16_000, head.samples.size)
    assertEquals(44f, head.samples.last())
    val (tail, start) = c.voiceTail()!!
    assertEquals(90 * 16_000, tail.samples.size)
    assertEquals(110_000L, start)
    assertEquals(110f, tail.samples[0])
    assertEquals(199f, tail.samples.last())
  }

  @Test
  fun nothingDecodedGivesNothing() {
    val c = WindowCollector(durationMs = 200_000, headMs = 20_000, middleMs = 18_000, tailMs = 30_000)
    assertNull(c.head())
    assertNull(c.middle())
    assertNull(c.tail())
  }
}
