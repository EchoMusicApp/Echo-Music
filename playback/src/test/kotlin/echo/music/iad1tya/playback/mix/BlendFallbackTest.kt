package echo.music.iad1tya.playback.mix

import echo.music.iad1tya.playback.crossfade.AutomixPlanner
import echo.music.iad1tya.playback.mix.styles.CrossmixStyle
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
    val incFrom = p.incomingStartMs - BlendRenderer.incLeadMs(p)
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
  fun whatCannotBeLockedGoesUnderwaterOverItsWholeLength() {
    for ((club, sung) in listOf(false to true, true to false, false to false)) {
      val r = render(club, sung)
      assertNotNull(r)
      assertTrue(r!!.report, r.report.contains("underwater"))
      val lenS = (r.blendEndIndex - r.triggerIndex).toDouble() / rate
      assertTrue("hand-over of $lenS s", lenS in 26.5..27.5)
    }
  }

  /**
   * A stunt over the last beats of a hand-over that goes on after the song's end: it is rendered whole
   * with a second of the song left, and nothing of the stunt is louder than the song before it.
   */
  @Test
  fun aStuntIsNoLouderThanTheSongAndTheBlendMayOutliveIt() {
    for (style in listOf(CrossmixStyle.RewindWash, CrossmixStyle.Backspin, CrossmixStyle.EchoOut, CrossmixStyle.VocalHandoff)) {
      val p = AutomixPlanner.Plan(
        style = AutomixPlanner.Style.SMOOTH, triggerMs = 100_000, incomingStartMs = 2_000, overlapMs = 16_000,
        bassSwapAt = 0.5f, beatFraction = 500f / 16_000, underwater = true, sung = true, pastEnd = true,
        crossmix = style, crossmixBeats = 8,
      )
      val outFrom = p.triggerMs - BlendRenderer.preMs(p)
      val incFrom = p.incomingStartMs - BlendRenderer.incLeadMs(p)
      // The next song hardly heard: what is measured is the outgoing side.
      val quiet = noise((BlendRenderer.incLengthMs(p) / 1000).toInt() + 1, 2).also { for (i in it.indices) it[i] *= 0.01f }
      val out = noise(((109_000 - outFrom) / 1000).toInt(), 1)
      val r = BlendRenderer.render(BlendSources(out, outFrom * rate / 1000, quiet, incFrom * rate / 1000, rate), p, null, 109_000)
      assertNotNull(style.label, r)
      val lenS = (r!!.blendEndIndex - r.triggerIndex).toDouble() / rate
      assertTrue("$style: $lenS s", lenS in 15.9..16.1)
      fun db(from: Double, to: Double): Double {
        val a = r.triggerIndex + (from * rate).toInt()
        val z = r.triggerIndex + (to * rate).toInt()
        var e = 0.0
        for (i in a * 2 until z * 2) e += r.pcm[i] * r.pcm[i]
        return 10 * kotlin.math.log10(e / ((z - a) * 2) + 1e-12)
      }
      val song = db(-6.0, -1.0)
      val loudest = (0..30).maxOf { db(4.0 + it * 0.2, 4.4 + it * 0.2) }
      assertTrue("$style: $loudest dB over a song at $song dB", loudest <= song + 2.3)
      if (style == CrossmixStyle.RewindWash) {
        val rewind = (0..6).maxOf { db(7.2 + it * 0.1, 7.5 + it * 0.1) }
        assertTrue("$style: $rewind dB over a song at $song dB", rewind <= song - 1.5)
      }
    }
  }

  /** The bass stops for two beats and comes back 1.3 s before the planned switch: the switch goes there; with no break, nowhere. */
  @Test
  fun theSwitchMovesToWhereTheOutgoingBeatComesBack() {
    val back = 128_700.0
    fun moved(withBreak: Boolean): Double {
      val p = AutomixPlanner.Plan(
        style = AutomixPlanner.Style.SMOOTH, triggerMs = 118_000, incomingStartMs = 2_000, overlapMs = 16_000,
        bassSwapAt = 0.75f, beatFraction = 500f / 16_000, underwater = true, sung = true, snapMs = 2_200,
      )
      val from = p.triggerMs - BlendRenderer.preMs(p)
      val frames = (BlendRenderer.outLengthMs(p) * rate / 1000).toInt()
      val pcm = FloatArray(frames * 2) { i ->
        val ms = from + (i / 2) * 1000.0 / rate
        if (withBreak && ms > back - 1_000 && ms < back) 0f else (0.3 * kotlin.math.sin(2 * Math.PI * 60 * ms / 1000)).toFloat()
      }
      val q = BlendRenderer.onTheReturn(BlendSources(pcm, from * rate / 1000, FloatArray(2), 0, rate), p, 400_000)
      return q.triggerMs + q.bassSwapAt.toDouble() * q.overlapMs
    }
    org.junit.Assert.assertEquals(back, moved(true), 60.0)
    org.junit.Assert.assertEquals(130_000.0, moved(false), 1.0)
  }

  /** A hit on every beat for one bar past the switch, then a held note: the switch waits for that bar; a song that plays on is left where planned. */
  @Test
  fun theSwitchWaitsForTheSongsLastBar() {
    fun moved(until: Double): AutomixPlanner.Plan {
      val p = AutomixPlanner.Plan(
        style = AutomixPlanner.Style.SMOOTH, triggerMs = 118_000, incomingStartMs = 2_000, overlapMs = 16_000,
        bassSwapAt = 0.75f, beatFraction = 500f / 16_000, underwater = true, sung = true, snapMs = 600,
      )
      val from = p.triggerMs - BlendRenderer.preMs(p)
      val pcm = FloatArray((BlendRenderer.outLengthMs(p) * rate / 1000).toInt() * 2) { i ->
        val ms = from + (i / 2) * 1000.0 / rate
        val hit = if (ms < until) 0.3 * kotlin.math.exp(-(ms % 500) / 60) else 0.02
        (hit * kotlin.math.sin(2 * Math.PI * 4_000 * ms / 1000)).toFloat()
      }
      return BlendRenderer.afterTheLastBar(BlendSources(pcm, from * rate / 1000, FloatArray(2), 0, rate), p, 138_000)
    }
    val q = moved(132_000.0)
    org.junit.Assert.assertEquals(132_000.0, q.triggerMs + q.bassSwapAt.toDouble() * q.overlapMs, 2.0)
    org.junit.Assert.assertEquals(134_000L, q.triggerMs + q.overlapMs)
    org.junit.Assert.assertEquals(118_000L, moved(200_000.0).triggerMs)
    org.junit.Assert.assertEquals(118_000L, moved(130_000.0).triggerMs)
  }

  /** Its closing words read a second short of its last hit: the switch waits for the song's very end, unless its music goes on. */
  @Test
  fun theSongIsPlayedToItsVeryEnd() {
    val rate = 48_000
    fun moved(stopsAt: Double): Long {
      val p = AutomixPlanner.Plan(
        style = AutomixPlanner.Style.SMOOTH, triggerMs = 20_000, incomingStartMs = 0, overlapMs = 6_000, bassSwapAt = 4f / 6, beatFraction = 1f / 12, underwater = true, pastEnd = true,
      )
      val pcm = FloatArray(40 * rate * 2) { i -> if (i / 2 < stopsAt * rate) (0.3 * kotlin.math.sin(2 * Math.PI * 500 * (i / 2) / rate)).toFloat() else 0f }
      return BlendRenderer.toItsEnd(BlendSources(pcm, 0, FloatArray(2), 0, rate), p).triggerMs - 20_000
    }
    assertTrue("${moved(25.5)}", moved(25.5) in 1_400L..1_600L)
    assertTrue("${moved(32.0)}", moved(32.0) == 0L)
    assertTrue("${moved(24.1)}", moved(24.1) == 0L)
  }

  /** A club blend whose beats do not lock becomes the hand-over planned for the pair, whole and at the songs' own tempos. */
  @Test
  fun aClubBlendThatDoesNotLockIsHandedOver() {
    val club = plan(club = true)
    val other = plan(club = false, sung = true).copy(style = AutomixPlanner.Style.SMOOTH, underwater = true, incomingSpeed = 1f)
    val p = club.copy(instead = other)
    val outFrom = p.triggerMs - BlendRenderer.preMs(p)
    val incFrom = p.incomingStartMs - BlendRenderer.incLeadMs(p)
    val src =
      BlendSources(
        noise((BlendRenderer.outLengthMs(p) / 1000).toInt() + 1, 1), outFrom * rate / 1000,
        noise((BlendRenderer.incLengthMs(p) / 1000).toInt() + 1, 2), incFrom * rate / 1000,
        rate,
      )
    val r = BlendRenderer.render(src, p, null, 400_000)
    assertNotNull(r)
    assertTrue(r!!.report, !r.synced && r.report.contains("handed over"))
  }

  /** Meant to be in time and not: the outgoing kick is not kept under the next song's beat. */
  @Test
  fun aBeatThatDidNotLockIsNotKeptUnderTheNextSong() {
    val r = render(club = false, sung = true)
    assertNotNull(r)
    assertTrue(r!!.report, !r.synced && r.played!!.clashes)
    assertTrue(r.report, "its bass kept" !in r.report)
  }
}
