package echo.music.iad1tya.playback.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToLong
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RetimedTest {
  private val rate = 22_050
  private val seconds = 188
  private val beat = 60_000 / 130.0
  private val firstHit = 250.0

  /** A kick on every beat, 130 a minute, a hat on some half beats. */
  private fun song(complete: Boolean = true): BeatAnalyzer.Listened {
    val x = FloatArray(seconds * rate) { (0.05 * sin(2 * PI * 220 * it / rate)).toFloat() }
    fun hit(t: Double, hz: Int, level: Double) {
      val from = (t * rate / 1000).toInt()
      for (i in 0 until rate / 20) if (from + i < x.size) x[from + i] += (level * exp(-i / 250.0) * sin(2 * PI * hz * i / rate)).toFloat()
    }
    for (b in 0 until 405) {
      hit(firstHit + b * beat, 90, 0.7)
      if (b % 3 == 0) hit(firstHit + (b + 0.5) * beat, 3_000, 0.2)
    }
    val s = BeatAnalyzer.Listened(SongPulse(rate), SongStructure.Features(rate), seconds * 1000L, complete)
    for (i in x.indices step 4_096) x.copyOfRange(i, minOf(x.size, i + 4_096)).let { s.pulse.add(it); s.features.add(it) }
    return s
  }

  /** How far [t] is from the nearest hit, in ms. */
  private fun off(t: Long, every: Double = beat) = ((t - firstHit) / every).let { (it - it.roundToLong()) * every }

  @Test
  fun anAnalysisAtAWrongTempoIsPutOnTheSong() {
    // As the phone had it: 129.29, each window's beats up to 50 ms off its own way.
    val was = 60_000 / 129.29
    val heardFrom = seconds * 500.0 - 9_000
    val mid = firstHit + 184 * beat + 45
    val first = ((mid - ((mid / was).toInt()) * was)).roundToLong()
    val head = (firstHit + 40).roundToLong()
    val tail = (firstHit + 344 * beat - 25).roundToLong()
    assertTrue(mid >= heardFrom)
    val r = BeatAnalyzer.retimed(129.29f, first, first, head, tail, "I:0:1000:5#90000;91000-92000", song())
    assertNotNull(r)
    assertEquals(130.0, r!!.bpm.toDouble(), 0.02)
    for (t in listOf(r.headAnchorMs!!, r.tailAnchorMs!!, r.firstBeatOffsetMs)) assertEquals("$t", 13.0, off(t), 9.0)
    // The same beats as before, only put where they are.
    assertTrue(abs(r.headAnchorMs!! - head) < 60)
    assertTrue(abs(r.tailAnchorMs!! - tail) < 60)
    assertNotNull("the voices heard at the end are kept", SongStructure.decodeVoices(r.sections))
  }

  @Test
  fun anAnalysisAtTheSongsTempoStaysAsItIs() {
    assertNull(BeatAnalyzer.retimed(130f, 250, 250, 250, 160_000, null, song()))
  }
}
