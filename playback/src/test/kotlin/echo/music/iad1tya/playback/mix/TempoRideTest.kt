package echo.music.iad1tya.playback.mix

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The outgoing song brought to the next one's tempo before and during a blend. */
class TempoRideTest {
  private val rate = 48_000

  /** How much the level of a [hz] tone moves (highest over lowest, 2 ms windows) over [from, to). */
  private fun ripple(x: FloatArray, hz: Double, from: Int, to: Int): Double {
    val w = rate / 500
    val levels = (from until to - w step w).map { s ->
      var re = 0.0
      var im = 0.0
      for (i in 0 until w) {
        val g = 0.5 - 0.5 * cos(2 * PI * i / w)
        re += g * x[(s + i) * 2] * cos(2 * PI * hz * i / rate)
        im += g * x[(s + i) * 2] * sin(2 * PI * hz * i / rate)
      }
      hypot(re, im)
    }
    return levels.max() / levels.min()
  }

  /** "DOPE BOY" on the phone: the voice crackled from the ride to the end of the blend. */
  @Test
  fun aHeldBassDoesNotMakeWhatIsOverItTremble() {
    val x = FloatArray(rate * 24 * 2) { i ->
      val t = (i / 2).toDouble() / rate
      (0.6 * sin(2 * PI * 49 * t) + 0.1 * sin(2 * PI * 3_000 * t)).toFloat()
    }
    val src = BlendSources(x, 0, FloatArray(2), 0, rate)
    val kT = 14 * rate
    for (r in listOf(0.94, 0.9899, 1.0307, 1.06)) {
      val (tl, _) = BlendRenderer.rampedTimeline(src, kT, r, 6 * rate, 8 * rate)
      val moved = ripple(tl, 3_000.0, 5 * rate, 19 * rate)
      assertTrue("at x$r the tone over the bass moves by $moved", moved < 1.15)
    }
  }

  @Test
  fun theBeatsFallWhereTheTempoPutsThemAndTheTriggerStays() {
    val period = 24_000
    val x = FloatArray(rate * 24 * 2)
    for (b in 1 until 47) for (c in 0..1) x[b * period * 2 + c] = 1f
    val src = BlendSources(x, 0, FloatArray(2), 0, rate)
    val kT = 14 * rate
    for (r in listOf(0.95, 1.03)) {
      val (tl, ride) = BlendRenderer.rampedTimeline(src, kT, r, 6 * rate, 8 * rate)
      // The trigger's beat on the trigger, the ones after it evenly at the new tempo.
      for (b in 0..8) {
        val at = kT + (b * period / r).toInt()
        val peak = (at - 200..at + 200).maxBy { abs(tl[it * 2]) }
        assertEquals("x$r, beat $b", at.toFloat(), peak.toFloat(), 1.5f)
      }
      // The ride starts from the untouched song, on the same sample.
      val start = kT - ride
      val into = kT - 8 * rate
      assertEquals(abs(x[(into - period) * 2]), abs(tl[(start - period) * 2]), 1e-3f)
    }
  }
}
