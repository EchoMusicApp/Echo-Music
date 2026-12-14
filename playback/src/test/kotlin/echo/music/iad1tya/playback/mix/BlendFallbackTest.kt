package echo.music.iad1tya.playback.mix

import echo.music.iad1tya.playback.crossfade.AutomixPlanner
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a render does when the beats cannot be locked. */
class BlendFallbackTest {
  private val rate = 48_000

  private fun noise(seconds: Int, seed: Int): FloatArray {
    val r = java.util.Random(seed.toLong())
    return FloatArray(seconds * rate * 2) { (r.nextFloat() - 0.5f) * 0.2f }
  }

  private fun plan(club: Boolean, sung: Boolean = false) =
    AutomixPlanner.Plan(
      style = AutomixPlanner.Style.BEAT_MATCH,
      triggerMs = 100_000,
      incomingStartMs = 2_000,
      overlapMs = 27_000,
      beatFraction = 1f / 64,
      club = club,
      sung = sung,
    )

  private fun render(club: Boolean, sung: Boolean = false): RenderedBlend? {
    val p = plan(club, sung)
    val outFrom = p.triggerMs - BlendRenderer.preMs(p)
    val incFrom = p.incomingStartMs - BlendRenderer.INCOMING_LEAD_MS
    val src =
      BlendSources(
        noise((BlendRenderer.outLengthMs(p) / 1000).toInt() + 1, 1), outFrom * rate / 1000,
        noise((BlendRenderer.incLengthMs(p) / 1000).toInt() + 1, 2), incFrom * rate / 1000,
        rate,
      )
    // No beat tracker: no beat on the decoded audio.
    return BlendRenderer.render(src, p, null, 400_000)
  }

  @Test
  fun aClubBlendWithNoBeatToLockFadesLong() {
    val r = render(club = true)
    assertNotNull(r)
    assertTrue(r!!.report, r.report.contains("long fade"))
    val lenS = (r.blendEndIndex - r.triggerIndex).toDouble() / rate
    assertTrue("fade of $lenS s", lenS >= 15.0 && lenS <= 16.5)
  }

  @Test
  fun aSungSongThatCannotBeLockedGoesUnderwaterOverItsWholeLength() {
    val r = render(club = false, sung = true)
    assertNotNull(r)
    assertTrue(r!!.report, r.report.contains("underwater") && !r.report.contains("echo cut"))
    val lenS = (r.blendEndIndex - r.triggerIndex).toDouble() / rate
    assertTrue("hand-over of $lenS s", lenS in 26.5..27.5)
  }

  @Test
  fun anotherBeatMatchStillEchoesOut() {
    val r = render(club = false)
    assertNotNull(r)
    assertTrue(r!!.report, r.report.contains("echo cut"))
  }
}
