package echo.music.iad1tya.playback.mix

import echo.music.iad1tya.playback.audio.MonoPcm
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fine beat alignment used when Beat This! is off: the two songs' kicks, cross-correlated over a
 * window narrow enough to find only the small offset the beat grids leave behind.
 */
class MonoKickAlignTest {
  private val rate = 48_000

  /** A kick drum every [periodMs] from [firstKickMs] (in this window's own time), decaying 60 Hz. */
  private fun kicks(lengthMs: Long, firstKickMs: Long, periodMs: Long, loud: Boolean = true): MonoPcm {
    val n = (lengthMs * rate / 1000).toInt()
    val out = FloatArray(n)
    var at = firstKickMs
    while (at < lengthMs) {
      val from = (at * rate / 1000).toInt()
      val len = rate * 150 / 1000
      for (j in 0 until len) {
        val i = from + j
        if (i >= n) break
        val t = j.toDouble() / rate
        // A 60 Hz thump that dies in about 100 ms, the way a kick's body does.
        out[i] += (0.9 * sin(2 * PI * 60 * t) * exp(-t * 30)).toFloat()
      }
      at += periodMs
    }
    if (!loud) {
      for (i in out.indices) out[i] = 0f
    }
    return MonoPcm(out, rate)
  }

  @Test
  fun theKicksOfTheNextSongLateByTwentyMsAreMeasured() {
    // The outgoing song's kicks on the grid, the next song's 20 ms late (a grid measured elsewhere,
    // a decoder's first frame: the drift that made a blend sound a little off).
    val out = kicks(lengthMs = 14_000, firstKickMs = 100, periodMs = 500)
    val inc = kicks(lengthMs = 12_000, firstKickMs = 120, periodMs = 500)
    val lag =
      MonoKickAlign.lagMs(
        out = out,
        outWindowMs = 1_000.0,
        outFromMs = 3_000.0,
        inc = inc,
        incWindowMs = 5_000.0,
        incFromMs = 5_000.0,
        speed = 1.0,
        overlapMs = 8_000.0,
      )
    assertTrue("measured $lag", lag != null && kotlin.math.abs(lag - 20.0) <= 5.0)
  }

  @Test
  fun kicksAlreadyInLineMeasureNoLag() {
    val out = kicks(lengthMs = 14_000, firstKickMs = 100, periodMs = 500)
    val inc = kicks(lengthMs = 12_000, firstKickMs = 100, periodMs = 500)
    val lag =
      MonoKickAlign.lagMs(
        out, 1_000.0, 3_000.0,
        inc, 5_000.0, 5_000.0,
        speed = 1.0, overlapMs = 8_000.0,
      )
    assertTrue("measured $lag", lag != null && kotlin.math.abs(lag) <= 5.0)
  }

  @Test
  fun aSongWithNoDrumsMeasuresNothing() {
    // Silence, or a song whose drums are not there (a ballad): no alignment is invented.
    val out = kicks(lengthMs = 14_000, firstKickMs = 100, periodMs = 500, loud = false)
    val inc = kicks(lengthMs = 12_000, firstKickMs = 120, periodMs = 500, loud = false)
    assertNull(
      MonoKickAlign.lagMs(
        out, 1_000.0, 3_000.0,
        inc, 5_000.0, 5_000.0,
        speed = 1.0, overlapMs = 8_000.0,
      ),
    )
  }
}
