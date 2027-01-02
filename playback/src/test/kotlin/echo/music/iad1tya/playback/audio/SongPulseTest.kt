package echo.music.iad1tya.playback.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SongPulseTest {
  private val rate = 22_050

  /** Hits at [at] (ms) under a held note, [seconds] long. */
  private fun song(seconds: Int, at: List<Double>): SongPulse {
    val x = FloatArray(seconds * rate) { (0.1 * sin(2 * PI * 220 * it / rate)).toFloat() }
    for (t in at) {
      val from = (t * rate / 1000).toInt()
      for (i in 0 until rate / 20) if (from + i < x.size) x[from + i] += (0.6 * exp(-i / 250.0) * sin(2 * PI * (if ((t / 100).toInt() % 2 == 0) 90 else 2_500) * i / rate)).toFloat()
    }
    return SongPulse(rate).also { p -> x.toList().chunked(4_096).forEach { p.add(it.toFloatArray()) } }
  }

  @Test
  fun aTempoALittleOffIsPutRight() {
    // As the phone had it: 130.60 for a song at 131, its hits on beats and off-beat quarters.
    val beat = 60_000 / 131.0
    val hits = (0 until 380).flatMap { b -> listOf(b * beat) + (if (b % 4 == 1) listOf((b + 0.75) * beat) else if (b % 3 == 0) listOf((b + 0.5) * beat) else emptyList()) }
    val p = song(172, hits).periodMs(60_000 / 130.60)
    assertNotNull(p)
    assertEquals(131.0, 60_000 / p!!, 0.02)
  }

  @Test
  fun aSongPlayedByHandKeepsItsOwn() {
    val random = java.util.Random(7)
    var t = 0.0
    val hits = generateSequence { t += 460 + 45 * random.nextGaussian(); t }.takeWhile { it < 170_000 }.toList()
    assertNull(song(172, hits).periodMs(460.0))
  }

  @Test
  fun aShortPieceSaysNothing() {
    assertNull(song(30, (0 until 60).map { it * 458.0 }).periodMs(459.0))
  }
}
