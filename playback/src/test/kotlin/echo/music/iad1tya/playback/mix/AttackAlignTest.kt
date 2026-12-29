package echo.music.iad1tya.playback.mix

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The last few ms of the lock: two songs' attacks laid on each other, whatever the beat tracker made of them. */
class AttackAlignTest {
  private val rate = 22_050

  /** A drum every [period] ms from [first]: a kick with its click, over a steady tone and some noise. */
  private fun drums(first: Double, period: Double, kickHz: Double, seed: Int, loud: Double = 0.7): FloatArray {
    val rnd = java.util.Random(seed.toLong())
    val x = FloatArray(20 * rate) { (0.05 * sin(2 * PI * 220 * it / rate) + 0.01 * rnd.nextGaussian()).toFloat() }
    var at = first
    while (at < 19_800) {
      val from = (at * rate / 1000).toInt()
      for (j in 0 until rate / 6) {
        val t = j.toDouble() / rate
        x[from + j] += (loud * sin(2 * PI * kickHz * t) * exp(-t * 25) + loud / 4 * rnd.nextGaussian() * exp(-t * 300)).toFloat()
      }
      at += period
    }
    return x
  }

  private fun beats(first: Double, period: Double) = generateSequence(first) { it + period }.takeWhile { it < 19_000 }.toList()

  @Test
  fun aBeatHeardOffItsKickIsPutRight() {
    for (off in listOf(-18.0, -6.0, 0.0, 9.0, 21.0)) {
      // The next song's kicks [off] ms after where its beats were heard, at another tempo and with another drum.
      val (late, alike) = BlendRenderer.attacksApart(drums(400.0, 480.0, 55.0, 1), 0.0, beats(400.0, 480.0).take(38), drums(700.0 + off, 492.0, 62.0, 2, 0.4), 0.0, beats(700.0, 492.0).take(38))!!
      assertEquals("alike $alike", off, late, 2.0)
      assertTrue("alike $alike", alike > 0.6)
    }
  }

  @Test
  fun withoutDrumsNothingIsBelieved() {
    val rnd = java.util.Random(7)
    val pad = FloatArray(20 * rate) { (0.3 * sin(2 * PI * 110 * it / rate) + 0.05 * rnd.nextGaussian()).toFloat() }
    val r = BlendRenderer.attacksApart(drums(400.0, 480.0, 55.0, 1), 0.0, beats(400.0, 480.0), pad, 0.0, beats(400.0, 480.0))
    assertTrue("$r", r == null || r.second < 0.25)
    assertNull(BlendRenderer.attacksApart(pad, 0.0, listOf(500.0, 1_000.0), pad, 0.0, listOf(500.0, 1_000.0)))
  }
}
