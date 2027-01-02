package echo.music.iad1tya.playback.mix

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BeatStretchTest {
  private val rate = 44_100

  /** A held bass and a voice's note, with a click on each beat. */
  private fun song(beat: Int, beats: Int, clicks: Boolean = true) = FloatArray(beat * beats * 2) { i ->
    val t = i / 2
    val tone = 0.4 * sin(2 * PI * 47 * t / rate) + 0.2 * sin(2 * PI * 440 * t / rate)
    val c = t % beat
    (tone + if (clicks && c < 40) 0.5 * (if (c % 2 == 0) 1 else -1) else 0.0).toFloat()
  }

  private fun stretched(faster: Double, clicks: Boolean): Pair<BeatStretch.Result, Int> {
    val beat = 22_050
    val out = (beat / faster).toInt()
    val pre = 600L
    val from = LongArray(17) { it * beat - (if (it == 0) 0 else pre) }
    val to = LongArray(17) { it * out - (if (it == 0) 0 else pre) }
    return BeatStretch.render(song(beat, 18, clicks), rate, from, to) to out
  }

  @Test
  fun `every beat falls where it is asked for`() {
    for (faster in listOf(1.05, 0.95, 1.2, 0.85)) {
      val (r, out) = stretched(faster, true)
      for (k in 1..14) {
        val at = (k * out - 900 until k * out + 900).first { abs(r.pcm[it * 2] - r.pcm[(it - 1) * 2]) > 0.4f }
        assertEquals("beat $k at x$faster", 0.0, (at - k * out) * 1000.0 / rate, 9.5)
      }
    }
  }

  @Test
  fun `a held bass goes on unbroken and at its pitch`() {
    for (faster in listOf(1.05, 0.95)) {
      val (r, _) = stretched(faster, false)
      val n = r.pcm.size / 2
      // no step larger than the two tones make by themselves
      val most = (1 until n).maxOf { abs(r.pcm[it * 2] - r.pcm[(it - 1) * 2]) }
      assertTrue("step $most", most < 0.02f)
      var low = 0.0
      var turns = 0
      val y = DoubleArray(n) { low += (r.pcm[it * 2] - low) * 0.012; low }
      for (i in 1 until n) if (y[i - 1] < 0 && y[i] >= 0) turns++
      assertEquals("pitch at x$faster", 47.0, turns * rate.toDouble() / n, 1.2)
      assertTrue(r.likeness.min() > 0.9f)
    }
  }
}
