package echo.music.iad1tya.playback.mix

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The kill EQ. */
class KillEqTest {

  private val rate = 48_000

  private fun rms(x: FloatArray, from: Int, to: Int): Double {
    var s = 0.0
    for (i in from until to) s += x[i].toDouble() * x[i]
    return sqrt(s / (to - from))
  }

  private fun through(strip: ChannelStrip, hz: Double): Pair<Double, Double> {
    val n = rate
    val x = FloatArray(n) { (0.5 * sin(2 * PI * hz * it / rate)).toFloat() }
    val y = FloatArray(n)
    strip.processAdd(x, 0, y, 0, n)
    return rms(x, n / 2, n) to rms(y, n / 2, n)
  }

  @Test
  fun theKillEqTakesTheBassAwayAndLeavesTheRest() {
    fun strip(cut: Float) = ChannelStrip(rate, 1).apply { gain = 1f; bassCut = cut; snap() }
    val (inLow, outLow) = through(strip(1f), 50.0)
    assertTrue("50 Hz: $outLow of $inLow", outLow < inLow * 0.05)
    val (inMid, outMid) = through(strip(1f), 1_000.0)
    assertTrue("1 kHz: $outMid of $inMid", abs(outMid / inMid - 1) < 0.1)
    val (inHi, outHi) = through(strip(1f), 8_000.0)
    assertTrue("8 kHz: $outHi of $inHi", abs(outHi / inHi - 1) < 0.1)
  }

  @Test
  fun anOpenEqIsTheSongItself() {
    val strip = ChannelStrip(rate, 1).apply { gain = 1f; snap() }
    val x = FloatArray(4_800) { (0.5 * sin(2 * PI * 97 * it / rate) + 0.2 * sin(2 * PI * 3_100 * it / rate)).toFloat() }
    val y = FloatArray(x.size)
    strip.processAdd(x, 0, y, 0, x.size)
    for (i in x.indices) assertEquals(x[i], y[i], 1e-6f)
  }
}
