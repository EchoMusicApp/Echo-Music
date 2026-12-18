package echo.music.iad1tya.playback.mix

import echo.music.iad1tya.playback.audio.BeatTracker
import echo.music.iad1tya.playback.audio.TrackedBeats
import echo.music.iad1tya.playback.crossfade.AutomixPlanner
import echo.music.iad1tya.playback.mix.styles.CrossmixStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

  private fun power(p: DoubleArray, t: BlendRenderer.ToneTrims): Double {
    val db = doubleArrayOf(t.lowDb.toDouble(), t.midDb.toDouble(), t.highDb.toDouble())
    return (0..2).sumOf { p[it] * Math.pow(10.0, db[it] / 10.0) }
  }

  @Test
  fun clampedToneTrimsKeepEachSongsPowerExactly() {
    // Opposed tilts far beyond the 2.5 dB cap: the trims must stay capped while still summing to
    // each song's original broadband power (the old cap + normalize + cap broke the level).
    val pOut = doubleArrayOf(0.9, 0.05, 0.05)
    val pIn = doubleArrayOf(0.05, 0.05, 0.9)
    val (out, inc) = BlendRenderer.tonalTrims(pOut, pIn)!!
    assertEquals(1.0, power(pOut, out), 1e-4)
    assertEquals(1.0, power(pIn, inc), 1e-4)
    for (t in listOf(out, inc)) {
      assertTrue(abs(t.lowDb) <= 2.5f && abs(t.midDb) <= 2.5f && abs(t.highDb) <= 2.5f)
    }
    // An asymmetric pair whose loudest band hits the cap.
    val qOut = doubleArrayOf(0.8, 0.12, 0.08)
    val qIn = doubleArrayOf(0.2, 0.1, 0.7)
    val (out2, inc2) = BlendRenderer.tonalTrims(qOut, qIn)!!
    assertEquals(1.0, power(qOut, out2), 1e-4)
    assertEquals(1.0, power(qIn, inc2), 1e-4)
    for (t in listOf(out2, inc2)) {
      assertTrue(abs(t.lowDb) <= 2.5f && abs(t.midDb) <= 2.5f && abs(t.highDb) <= 2.5f)
    }
  }

  @Test
  fun aCrossmixStyleSkipsTheToneAndLoudnessMatch() {
    val p = AutomixPlanner.Plan(
      style = AutomixPlanner.Style.SMOOTH,
      triggerMs = 10_000,
      incomingStartMs = 2_000,
      overlapMs = 8_000,
      bassSwapAt = 0.5f,
      beatFraction = 1f / 16f,
      crossmix = CrossmixStyle.EchoOut,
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
    assertFalse(r.report, r.report.contains("tone matched"))
    assertFalse(r.report, r.report.contains("loudness matched"))
  }

  private fun noise(frames: Int): FloatArray {
    var s = 7L
    return FloatArray(frames * 2) {
      s = s * 6364136223846793005L + 1442695040888963407L
      ((s ushr 40).toInt() % 2001 - 1000) / 4000f
    }
  }

  @Test
  fun outgoingSourceAtMatchesTheRampedAndUnwarpedTimelines() {
    val out = noise(rate * 6)
    val inc = noise(rate * 2)
    val src = BlendSources(out, 0, inc, 0, rate)
    val kT = 4_000
    val rampIn = 2_000
    val r = 1.05
    val after = 500
    val (tl, rampOut) = BlendRenderer.rampedTimeline(src, kT, r, after, rampIn)
    assertTrue("rampOut $rampOut", rampOut > 0)
    val rideStart = kT - rampOut
    val expected = FloatArray(2)
    for (j in listOf(0, rideStart - 1, rideStart, rideStart + 1, kT - 1, kT, kT + 1, kT + after - 1)) {
      if (j < 0 || j >= kT + after) continue
      val pos = BlendRenderer.outgoingSourceAt(j.toDouble(), kT, r, rampIn)
      if (j < rideStart) {
        val s = j + (rampOut - rampIn)
        assertEquals(pos, s.toDouble(), 1e-9)
        if (s < 0 || s >= out.size / 2) {
          assertEquals("silent frame $j", 0f, tl[j * 2], 0f)
          assertEquals("silent frame $j", 0f, tl[j * 2 + 1], 0f)
        } else {
          assertEquals(out[s * 2], tl[j * 2], 0f)
          assertEquals(out[s * 2 + 1], tl[j * 2 + 1], 0f)
        }
      } else {
        Varispeed.frame(out, pos, expected, 0)
        assertEquals("frame $j", expected[0], tl[j * 2], 1e-6f)
        assertEquals("frame $j", expected[1], tl[j * 2 + 1], 1e-6f)
      }
    }
    // Continuous across the ride's start (up to the rounded ramp length, under a frame).
    assertEquals(
      BlendRenderer.outgoingSourceAt(rideStart - 1e-6, kT, r, rampIn),
      BlendRenderer.outgoingSourceAt(rideStart.toDouble(), kT, r, rampIn),
      1.0,
    )
    assertEquals(kT.toDouble(), BlendRenderer.outgoingSourceAt(kT.toDouble(), kT, r, rampIn), 1e-9)
    assertEquals(kT + 123.0 * r, BlendRenderer.outgoingSourceAt(kT + 123.0, kT, r, rampIn), 1e-9)
    // No ride (and stretch 1): the plain timeline, untouched before the trigger.
    assertEquals(kT - 10.0, BlendRenderer.outgoingSourceAt(kT - 10.0, kT, r, 0), 1e-9)
    assertEquals(kT + 100.0 * r, BlendRenderer.outgoingSourceAt(kT + 100.0, kT, r, 0), 1e-9)
    assertEquals(1_234.0, BlendRenderer.outgoingSourceAt(1_234.0, kT, 1.0, 1_000), 1e-9)
    assertEquals(kT + 10.0, BlendRenderer.outgoingSourceAt(kT + 10.0, kT, 1.0, 1_000), 1e-9)
    // rampedTimeline with no ride delegates to the plain timeline.
    val (plain, noRide) = BlendRenderer.rampedTimeline(src, kT, r, after, 0)
    assertEquals(0, noRide)
    Varispeed.frame(out, kT + 50.0 * r, expected, 0)
    assertEquals(expected[0], plain[(kT + 50) * 2], 1e-6f)
  }

  @Test
  fun phaseWarpSlewsAtTheRateLimitAndLeavesThePreTriggerUntouched() {
    val out = noise(rate * 7)
    val src = BlendSources(out, 0, noise(rate * 2), 0, rate)
    val kT = 2_000
    val total = kT + 4 * rate
    // A 4 ms warp reached over the first 100 ms (a line the old code jumped to at once).
    val warp = BlendRenderer.buildPhaseWarp(listOf(100.0 to 4.0, 3_000.0 to 4.0), 4_000.0)!!
    val tl = FloatArray(total * 2) { -999f }
    BlendRenderer.applyPhaseWarp(src, kT, 1.0, tl, total, 0, rate, warp)
    for (i in 0 until kT * 2) assertEquals(-999f, tl[i], 0f)
    val expected = FloatArray(2)
    // At the trigger the shift is still 0.
    Varispeed.frame(out, kT.toDouble(), expected, 0)
    assertEquals(expected[0], tl[kT * 2], 1e-6f)
    // 10 ms in the slew has moved only 4 ms/s * 10 ms = 0.04 ms (1.92 frames), not the 0.4 ms
    // the unconstrained warp would read.
    val at = kT + 480
    val maxStepMs = BlendRenderer.MAX_WARP_RATE * 1000.0 / rate
    val stepShift = 480 * maxStepMs
    assertEquals(0.04, stepShift, 1e-9)
    Varispeed.frame(out, BlendRenderer.outgoingSourceAt(at - stepShift * rate / 1000.0, kT, 1.0, 0), expected, 0)
    assertEquals(expected[0], tl[at * 2], 1e-6f)
    // By 2 s it has converged on the 4 ms anchor.
    val late = kT + 2 * rate
    Varispeed.frame(out, BlendRenderer.outgoingSourceAt(late - 4.0 * rate / 1000.0, kT, 1.0, 0), expected, 0)
    assertEquals(expected[0], tl[late * 2], 1e-6f)
  }
}
