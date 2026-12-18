package echo.music.iad1tya.playback.mix

import echo.music.iad1tya.playback.audio.BeatTracker
import echo.music.iad1tya.playback.audio.TrackedBeats
import echo.music.iad1tya.playback.crossfade.AutomixPlanner
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Spectral/loudness matching across a blend, the phase warp, and the vocal stretch cap. */
class TransitionMatchTest {
  private val rate = 48_000

  private fun gain(db: Float): Double = Math.pow(10.0, db / 20.0)

  @Test
  fun toneTrimsBringBothSongsToTheSameSpectralTiltAndKeepTheirPower() {
    val pOut = doubleArrayOf(0.5, 0.3, 0.2)
    val pIn = doubleArrayOf(0.3, 0.35, 0.35)
    val (out, inc) = BlendRenderer.tonalTrims(pOut, pIn)!!
    val outGain = doubleArrayOf(gain(out.lowDb), gain(out.midDb), gain(out.highDb))
    val inGain = doubleArrayOf(gain(inc.lowDb), gain(inc.midDb), gain(inc.highDb))
    val outAfter = DoubleArray(3) { pOut[it] * outGain[it] * outGain[it] }
    val inAfter = DoubleArray(3) { pIn[it] * inGain[it] * inGain[it] }
    // Each song keeps its broadband power: the trims move tone, not level.
    assertEquals(1.0, outAfter.sum(), 1e-3)
    assertEquals(1.0, inAfter.sum(), 1e-3)
    // Both now share the same band shares (the geometric mean tilt).
    val outShare = outAfter.map { it / outAfter.sum() }
    val inShare = inAfter.map { it / inAfter.sum() }
    for (b in 0..2) assertEquals("band $b", outShare[b], inShare[b], 1e-3)
    // The bass-heavy song loses lows and gains highs; the bright song the opposite.
    assertTrue(out.lowDb < 0f && out.highDb > 0f)
    assertTrue(inc.lowDb > 0f && inc.highDb < 0f)
  }

  @Test
  fun toneTrimsAreCappedAndSkipSongsThatAlreadyMatch() {
    val (out, inc) = BlendRenderer.tonalTrims(doubleArrayOf(0.9, 0.05, 0.05), doubleArrayOf(0.05, 0.05, 0.9))!!
    for (t in listOf(out, inc)) {
      assertTrue(abs(t.lowDb) <= 2.5f && abs(t.midDb) <= 2.5f && abs(t.highDb) <= 2.5f)
    }
    assertNull(BlendRenderer.tonalTrims(doubleArrayOf(0.4, 0.35, 0.25), doubleArrayOf(0.4, 0.35, 0.25)))
    assertNull(BlendRenderer.tonalTrims(doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.2, 0.4, 0.4)))
    assertNull(BlendRenderer.tonalTrims(doubleArrayOf(0.0, 0.0, 0.0), doubleArrayOf(0.2, 0.4, 0.4)))
  }

  @Test
  fun loudnessTrimsSplitTheDifferenceAndLeaveMatchedSongsAlone() {
    // 4x the power is 6 dB: capped at 3 dB total, split 1.5 dB each.
    val l = BlendRenderer.loudnessTrims(4.0, 1.0)!!
    assertEquals(-1.5f, l.outDb, 1e-4f)
    assertEquals(1.5f, l.inDb, 1e-4f)
    // Twice the power is 3.01 dB: half to each side, the louder one down and the quieter up.
    val m = BlendRenderer.loudnessTrims(2.0, 1.0)!!
    assertTrue(m.outDb < 0f && m.inDb > 0f)
    assertEquals(-m.outDb, m.inDb, 1e-4f)
    assertEquals(1.505f, m.inDb, 0.01f)
    // A few tenths of a dB down: the reverse direction.
    val r = BlendRenderer.loudnessTrims(0.5, 1.0)!!
    assertTrue(r.outDb > 0f && r.inDb < 0f)
    assertNull(BlendRenderer.loudnessTrims(1.0, 1.01))
    assertNull(BlendRenderer.loudnessTrims(0.0, 1.0))
  }

  @Test
  fun phaseWarpInterpolatesFromZeroAtTheTriggerAndClampsLargeOffsets() {
    val w = BlendRenderer.buildPhaseWarp(listOf(1_000.0 to 4.0, 3_000.0 to -6.0), 5_000.0)!!
    assertEquals(0.0, w.shiftMsAt(0.0), 1e-9)
    assertEquals(4.0, w.shiftMsAt(1_000.0), 1e-9)
    assertEquals(-1.0, w.shiftMsAt(2_000.0), 1e-9)
    assertEquals(-6.0, w.shiftMsAt(4_000.0), 1e-9)
    assertEquals(6.0, w.maxShiftMs, 1e-9)
    // Under a few ms the beats already line up; no extra resampling pass is worth it.
    assertNull(BlendRenderer.buildPhaseWarp(listOf(1_000.0 to 1.0, 2_000.0 to -2.0), 5_000.0))
    assertNull(BlendRenderer.buildPhaseWarp(listOf(1_000.0 to 5.0), 5_000.0))
    val huge = BlendRenderer.buildPhaseWarp(listOf(1_000.0 to 40.0, 3_000.0 to -40.0), 5_000.0)!!
    assertEquals(12.0, huge.maxShiftMs, 1e-9)
    assertEquals(12.0, huge.shiftMsAt(1_000.0), 1e-9)
    assertEquals(-12.0, huge.shiftMsAt(3_000.0), 1e-9)
  }

  private fun sine(hz: Double, frames: Int): FloatArray =
    FloatArray(frames * 2) { i -> (0.4 * sin(2 * PI * hz * (i / 2) / rate)).toFloat() }

  private fun rms(x: FloatArray, from: Int, to: Int): Double {
    var e = 0.0
    for (f in from until to) for (c in 0..1) {
      val v = x[f * 2 + c]
      e += v * v
    }
    return Math.sqrt(e / ((to - from) * 2))
  }

  private data class Band(val hz: Double, val low: Float, val mid: Float, val high: Float, val name: String)

  @Test
  fun channelStripTrimsABandByTheRequestedDecibelsAndStaysDryWhenZero() {
    val frames = rate
    for (band in listOf(
      Band(100.0, 2.5f, 0f, 0f, "low"),
      Band(1_000.0, 0f, -2f, 0f, "mid"),
      Band(6_000.0, 0f, 0f, 2.5f, "high"),
    )) {
      val x = sine(band.hz, frames)
      val strip = ChannelStrip(rate, 2)
      strip.gain = 1f
      strip.lowTrimDb = band.low
      strip.midTrimDb = band.mid
      strip.highTrimDb = band.high
      strip.snap()
      val out = FloatArray(x.size)
      strip.processAdd(x, 0, out, 0, frames)
      // Skip the filter warm-up and the EQ fade-in.
      val before = rms(x, rate / 2, frames)
      val after = rms(out, rate / 2, frames)
      val db = 20 * kotlin.math.log10(after / before)
      val want = when (band.name) { "low" -> band.low; "mid" -> band.mid; else -> band.high }.toDouble()
      assertEquals("${band.name} trim", want, db, 0.35)
    }
    // No trim and no cut: the channel is untouched sample for sample, not run through the isolator.
    val x = sine(440.0, 2_048)
    val dry = ChannelStrip(rate, 2)
    dry.gain = 1f
    dry.snap()
    val y = FloatArray(x.size)
    dry.processAdd(x, 0, y, 0, 2_048)
    for (i in x.indices) assertEquals(0f, y[i] - x[i])
  }

  /** An impulse kick every [bpm] beat, for the synthetic sync/cap test. */
  private fun kicks(bpm: Float, startMs: Long, lengthMs: Long, phaseMs: Double): FloatArray {
    val frames = (lengthMs * rate / 1000).toInt()
    val x = FloatArray(frames * 2)
    val period = 60_000.0 / bpm
    val decay = exp(-1.0 / (rate * 0.05))
    val kickLen = (rate * 0.12).toInt()
    var t = phaseMs
    while (t < startMs + lengthMs) {
      if (t >= startMs) {
        val at = ((t - startMs) * rate / 1000.0).toInt()
        var env = 0.7
        for (j in 0 until kickLen) {
          val f = at + j
          if (f >= frames) break
          val v = (0.9 * env * sin(2 * PI * 60 * j / rate)).toFloat()
          x[f * 2] += v
          x[f * 2 + 1] += v
          env *= decay
        }
      }
      t += period
    }
    return x
  }

  /** Finds the threshold crossings of the synthetic kicks in a 22.05 kHz piece. */
  private val fakeTracker = BeatTracker { pcm ->
    val x = pcm.samples
    val beats = ArrayList<Double>()
    var i = 0
    while (i < x.size) {
      if (abs(x[i]) > 0.25f) {
        val at = i * 1000.0 / pcm.sampleRate
        if (beats.isEmpty() || at - beats.last() > 150.0) beats += at
        while (i < x.size && abs(x[i]) > 0.05f) i++
      } else i++
    }
    TrackedBeats(beats.toDoubleArray(), DoubleArray(0))
  }

  @Test
  fun aRenderMatchesTheTwoSongsToneAndLoudnessInsideTheBlendOnly() {
    val p = AutomixPlanner.Plan(
      style = AutomixPlanner.Style.SMOOTH,
      triggerMs = 10_000,
      incomingStartMs = 2_000,
      overlapMs = 8_000,
      beatFraction = 0.1f,
      fade = true,
      filters = false,
    )
    val outFrom = p.triggerMs - BlendRenderer.preMs(p)
    val incFrom = p.incomingStartMs - BlendRenderer.INCOMING_LEAD_MS
    val outFrames = ((BlendRenderer.outLengthMs(p) + 2_000) / 1000).toInt() * rate
    val incFrames = ((BlendRenderer.incLengthMs(p) + 2_000) / 1000).toInt() * rate
    fun tone(frames: Int, low: Double, mid: Double, high: Double) =
      FloatArray(frames * 2) { i ->
        val t = (i / 2).toDouble() / rate
        (low * sin(2 * PI * 80 * t) + mid * sin(2 * PI * 1_000 * t) + high * sin(2 * PI * 8_000 * t)).toFloat()
      }
    val src = BlendSources(
      tone(outFrames, 0.3, 0.2, 0.05), outFrom * rate / 1000,
      tone(incFrames, 0.08, 0.18, 0.25), incFrom * rate / 1000,
      rate,
    )
    val r = BlendRenderer.render(src, p, null, 400_000)!!
    assertTrue(r.report, r.report.contains("tone matched out -"))
    assertTrue(r.report, r.report.contains("loudness matched"))
  }

  private fun syncPlan(vocal: Boolean) =
    AutomixPlanner.Plan(
      style = AutomixPlanner.Style.BEAT_MATCH,
      triggerMs = 100_000,
      incomingStartMs = 2_000,
      overlapMs = 8_000,
      beatFraction = 1f / 16,
      club = false,
      sung = false,
      vocalBlend = vocal,
    )

  private fun render(vocal: Boolean): RenderedBlend? {
    val p = syncPlan(vocal)
    val outFrom = p.triggerMs - BlendRenderer.preMs(p)
    val incFrom = p.incomingStartMs - BlendRenderer.INCOMING_LEAD_MS
    val out = kicks(120f, outFrom, BlendRenderer.outLengthMs(p) + 2_000, 50.0)
    // 125 bpm against 120 bpm: 4.17 % apart, within 6 % but over the 3.5 % vocal cap.
    val inc = kicks(125f, incFrom, BlendRenderer.incLengthMs(p) + 2_000, 20.0)
    val src = BlendSources(out, outFrom * rate / 1000, inc, incFrom * rate / 1000, rate)
    return BlendRenderer.render(src, p, fakeTracker, 200_000)
  }

  @Test
  fun aVocalBlendCapsTheStretchAtThreePointFivePercent() {
    val instrumental = render(vocal = false)
    assertNotNull(instrumental)
    assertTrue("instrumental should sync at 4.2 %: ${instrumental!!.report}", instrumental.synced)
    val vocal = render(vocal = true)
    assertNotNull(vocal)
    assertTrue("vocal should refuse 4.2 %: ${vocal!!.report}", !vocal.synced)
    assertTrue(vocal.report, vocal.report.contains("voice in the blend"))
  }
}
