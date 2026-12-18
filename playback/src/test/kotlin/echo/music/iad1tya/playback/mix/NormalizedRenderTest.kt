package echo.music.iad1tya.playback.mix

import echo.music.iad1tya.playback.crossfade.AutomixPlanner
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A song raised by its normalization is bent sample by sample in the render exactly as the mix sink
 * bends the player's own audio, so neither join changes the level.
 */
class NormalizedRenderTest {
  private val rate = 48_000

  private fun plan() =
    AutomixPlanner.Plan(
      style = AutomixPlanner.Style.BEAT_MATCH,
      triggerMs = 100_000,
      incomingStartMs = 2_000,
      overlapMs = 27_000,
      beatFraction = 1f / 64,
      club = false,
      sung = false,
    )

  @Test
  fun aRaisedSongKeepsTheSinksGainLawOnTheSoloSideOfEachJoin() {
    val p = plan()
    val outFrom = p.triggerMs - BlendRenderer.preMs(p)
    val incFrom = p.incomingStartMs - BlendRenderer.INCOMING_LEAD_MS
    val out = FloatArray((((BlendRenderer.outLengthMs(p) / 1000).toInt()) + 2) * rate * 2) { 0.6f }
    val inc = FloatArray((((BlendRenderer.incLengthMs(p) / 1000).toInt()) + 2) * rate * 2) { 0.5f }
    // Both songs raised above unity: the lead at 2x, the next at 3x (incLevel = 1.5 against 2x).
    val outLevel = 2f
    val incLevel = 1.5f
    val src = BlendSources(out, outFrom * rate / 1000, inc, incFrom * rate / 1000, rate, incLevel, outLevel)
    val r = BlendRenderer.render(src, p, null, 400_000)
    assertNotNull("the blend should render", r)
    r!!
    assertEquals(outLevel, r.outLevel, 0f)
    assertEquals(outLevel * incLevel, r.nextLevel, 1e-6f)
    // The lead before the blend: the outgoing song through the sink's bend (not the old ceiling).
    val lead = amplifiedSample(0.6f, outLevel)
    assertTrue("the bend is above the limiter ceiling", lead > 0.99f)
    assertEquals(lead, r.pcm[0], 1e-4f)
    assertEquals(lead, r.pcm[(r.triggerIndex - 1) * 2 + 1], 1e-4f)
    // The tail after the blend: the next song at its own raised level, same bend.
    val next = amplifiedSample(0.5f, outLevel * incLevel)
    assertTrue("the raised next song is bent, not clipped", next > 0.99f && next < 1f)
    val tail = r.blendEndIndex + rate
    assertTrue("the render has a tail past the blend", tail < r.frames)
    assertEquals(next, r.pcm[tail * 2], 1e-3f)
    assertEquals(next, r.pcm[tail * 2 + 1], 1e-3f)
  }

  @Test
  fun aCutOutgoingSongLeavesTheRaisedNextSongBentLikeThePlayers() {
    // Outgoing cut to 0.5, next raised to 1.5: the render's next song must be bent at 1.5 exactly as
    // the player's own audio of it is, not scaled linearly against the outgoing's cut level.
    val p = plan()
    val outFrom = p.triggerMs - BlendRenderer.preMs(p)
    val incFrom = p.incomingStartMs - BlendRenderer.INCOMING_LEAD_MS
    val out = FloatArray((((BlendRenderer.outLengthMs(p) / 1000).toInt()) + 2) * rate * 2) { 0.6f }
    val inc = FloatArray((((BlendRenderer.incLengthMs(p) / 1000).toInt()) + 2) * rate * 2) { 0.7f }
    val outLevel = 0.5f
    val nextLevel = 1.5f
    val src = BlendSources(out, outFrom * rate / 1000, inc, incFrom * rate / 1000, rate, nextLevel / outLevel, outLevel)
    val r = BlendRenderer.render(src, p, null, 400_000)
    assertNotNull(r)
    r!!
    assertEquals(nextLevel, r.nextLevel, 1e-6f)
    assertEquals(amplifiedSample(0.6f, outLevel), r.pcm[0], 1e-4f)
    val tail = r.blendEndIndex + rate
    assertTrue(tail < r.frames)
    val next = amplifiedSample(0.7f, nextLevel)
    // Bent below full scale (a linear 1.05 would clip), not left at 1.05 and not bent at 0.5.
    assertEquals(next, r.pcm[tail * 2], 1e-3f)
    assertTrue(next < 1f)
  }

  @Test
  fun theGainLawIsContinuousAcrossUnity() {
    // A gain ramp crossing 1.0 must not step a loud sample: at unity the bent and linear branches meet.
    var prev = amplifiedSample(0.95f, 0.999f)
    var g = 0.999f
    while (g < 1.06f) {
      g += 0.0005f
      val cur = amplifiedSample(0.95f, g)
      assertTrue("step at gain $g: $prev -> $cur", abs(cur - prev) < 0.01f)
      prev = cur
    }
    assertEquals(amplifiedSample(0.95f, 1f), amplifiedSample(0.95f, 1.00001f), 1e-3f)
    // Well past the window the bend is the full one again: the same curve the sink bends with.
    val full = 0.85f + 0.15f * kotlin.math.tanh(((0.95f * 1.2f - 0.85f) / 0.15f))
    assertEquals(full, amplifiedSample(0.95f, 1.2f), 1e-6f)
  }

  @Test
  fun theUnityCrossingStaysBelowFullScale() {
    // A loud sample raised by a gain just over unity must not exceed full scale while the knee
    // moves down: the old mixed output overshot to ~1.0016 here.
    val v = 32767f / 32768f
    for (g in listOf(1.001f, 1.01f, 1.02f, 1.04f, 1.05f, 1.2f, 3f)) {
      val y = amplifiedSample(v, g)
      assertTrue("overshoot at gain $g: $y", y <= 1f)
      assertEquals("negative sign at gain $g", -y, amplifiedSample(-v, g), 0f)
    }
    // Quiet samples under the moving knee stay exactly linear.
    assertEquals(0.5f * 1.01f, amplifiedSample(0.5f, 1.01f), 0f)
    // A float decoder's overshoot is clamped at unity too, so a sub-unity gain stays under full
    // scale and the law is continuous across unity for it.
    assertEquals(0.9f, amplifiedSample(1.05f, 0.9f), 0f)
    assertEquals(1f, amplifiedSample(1.05f, 1f), 0f)
    assertEquals(amplifiedSample(1.05f, 1f), amplifiedSample(1.05f, 1.00001f), 1e-3f)
  }

  @Test
  fun aCutSongIsLinearOnBothSides() {
    // A normalization cut (gain below unity) is plain linear gain, never bent.
    val p = plan()
    val outFrom = p.triggerMs - BlendRenderer.preMs(p)
    val incFrom = p.incomingStartMs - BlendRenderer.INCOMING_LEAD_MS
    val out = FloatArray((((BlendRenderer.outLengthMs(p) / 1000).toInt()) + 2) * rate * 2) { 0.6f }
    val inc = FloatArray((((BlendRenderer.incLengthMs(p) / 1000).toInt()) + 2) * rate * 2) { 0.6f }
    val src = BlendSources(out, outFrom * rate / 1000, inc, incFrom * rate / 1000, rate, 0.5f, 0.5f)
    val r = BlendRenderer.render(src, p, null, 400_000)
    assertNotNull(r)
    r!!
    assertEquals(0.3f, r.pcm[0], 1e-4f)
    val tail = r.blendEndIndex + rate
    assertTrue(tail < r.frames)
    assertEquals(0.15f, r.pcm[tail * 2], 1e-4f)
    assertTrue(abs(r.pcm[tail * 2] - amplifiedSample(0.6f * 0.5f, 0.5f)) < 1e-4f)
  }
}
