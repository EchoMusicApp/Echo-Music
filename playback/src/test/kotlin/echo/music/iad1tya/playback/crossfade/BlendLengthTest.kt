package echo.music.iad1tya.playback.crossfade

import echo.music.iad1tya.playback.audio.SongStructure.Kind
import echo.music.iad1tya.playback.audio.SongStructure.Section
import echo.music.iad1tya.playback.crossfade.AutomixPlanner.Length
import echo.music.iad1tya.playback.crossfade.AutomixPlanner.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import echo.music.iad1tya.playback.mix.styles.CrossmixStyle
import echo.music.iad1tya.playback.mix.styles.StyleUse
import org.junit.Test

/** Short / Medium / Long in the automatic mix, and the slow filter of a long club blend. */
class BlendLengthTest {
  // A club track at 120 bpm (500 ms beats) with a long outro: room for 64 beats.
  private val sections =
    listOf(
      Section(0, 16_250, Kind.INTRO, 40),
      Section(16_250, 48_250, Kind.DROP, 95),
      Section(48_250, 112_250, Kind.BODY, 85),
      Section(112_250, 144_250, Kind.DROP, 95),
      Section(144_250, 240_250, Kind.OUTRO, 50),
    )

  private fun track(durationMs: Long = 260_000) =
    Track(
      bpm = 120f,
      confidence = 0.95f,
      firstBeatOffsetMs = 250,
      durationMs = durationMs,
      downbeatOffsetMs = 250,
      headAnchorMs = 250,
      tailAnchorMs = 250,
      mixInMs = 16_250,
      mixOutMs = 144_250,
      firstSoundMs = 0,
      lastSoundMs = 250_000,
      sections = sections,
    )

  private fun plan(length: Length) =
    AutomixPlanner.plan(track(), track(), positionMs = 60_000, fadeMs = 8_000, tailRoomMs = 7_000, length = length)!!

  @Test
  fun longerPresetsNeverGiveShorterClubBlends() {
    val short = plan(Length.SHORT)
    val medium = plan(Length.MEDIUM)
    val long = plan(Length.LONG)
    assertTrue(medium.reason, medium.club)
    assertTrue("${short.overlapMs} ${medium.overlapMs}", short.overlapMs <= medium.overlapMs)
    assertTrue("${medium.overlapMs} ${long.overlapMs}", medium.overlapMs <= long.overlapMs)
    assertTrue("${short.overlapMs}", short.overlapMs <= 16 * 500L)
    assertTrue("${long.overlapMs}", long.overlapMs <= 64 * 500L)
  }

  @Test
  fun theSlowFilterStartsOpenAndLeavesTheNextSongCleanAfterTheSwap() {
    try {
      for (v in 1..6) {
        AutomixPlanner.clubSweep = v
        val p = plan(Length.LONG)
        assertEquals(v, p.sweep)
        assertEquals(0f, AutomixPlanner.mixAt(p, 0f).outLowPass, 1e-4f)
        assertEquals(0f, AutomixPlanner.mixAt(p, 0f).outHighPass, 1e-4f)
        for (i in 0..100) {
          val m = AutomixPlanner.mixAt(p, i / 100f)
          assertTrue("v$v at $i: ${m.outLowPass}", m.outLowPass in 0f..0.45f)
          assertTrue("v$v at $i: ${m.outHighPass}", m.outHighPass in 0f..0.7f)
          if (i / 100f >= p.bassSwapAt) assertEquals("v$v at $i", 0f, m.inHighPass, 1e-4f)
        }
      }
      AutomixPlanner.clubSweep = 0
      val off = plan(Length.LONG)
      assertEquals(0, off.sweep)
      for (i in 0..100) assertEquals(0f, AutomixPlanner.mixAt(off, i / 100f).outLowPass, 0f)
    } finally {
      AutomixPlanner.clubSweep = -1
    }
  }

  @Test
  fun withTheSpecialEffectsOffOnlyPlainStylesAreDrawn() {
    val plain = setOf(CrossmixStyle.BassSwap, CrossmixStyle.SilkBlend, CrossmixStyle.FilterSweep, CrossmixStyle.HarmonicGlide)
    val styles = HashSet<CrossmixStyle>()
    for (length in Length.entries) for (k in 0 until 120) {
      val p = AutomixPlanner.plan(track(250_000L + k * 500L), track(), positionMs = 60_000, fadeMs = 8_000, tailRoomMs = 7_000, length = length)!!
      p.crossmix?.let { styles += it }
    }
    assertTrue("$styles", styles.isNotEmpty() && plain.containsAll(styles))
  }

  @Test
  fun withTheSpecialEffectsOnTheRecipeChangesFromPairToPairAndFitsTheBlend() {
    try {
      AutomixPlanner.specialEffects = true
      recipesChangeAndFit()
    } finally {
      AutomixPlanner.specialEffects = false
    }
  }

  private fun recipesChangeAndFit() {
    val swaps = HashSet<Float>()
    val styles = HashSet<CrossmixStyle>()
    val lengths = HashSet<Long>()
    var ours = 0
    for (k in 0 until 120) {
      val out = track(250_000L + k * 500L)
      val p = AutomixPlanner.plan(out, track(), positionMs = 60_000, fadeMs = 8_000, tailRoomMs = 7_000, length = Length.LONG)!!
      assertTrue(p.reason, p.club)
      val beats = Math.round(1f / p.beatFraction)
      lengths += AutomixPlanner.plan(out, track(), positionMs = 60_000, fadeMs = 8_000, tailRoomMs = 7_000, length = Length.MEDIUM)!!.overlapMs
      val style = p.crossmix
      if (style != null) {
        styles += style
        // A lift or a fall only marks a sharp change in energy: none between these two alike songs.
        assertTrue("$style", style.use != StyleUse.Lift && style.use != StyleUse.Fall)
        assertEquals(0, p.sweep)
        assertEquals(AutomixPlanner.Fx.NONE, p.fx)
        if (style.entersAtEnd) assertTrue("$style", p.crossmixBeats in style.lengths) else assertTrue("$style $beats", beats in style.lengths.min()..style.lengths.max() * 2)
        continue
      }
      ours++
      // Ours is the plain bass swap now: the filters and echoes come with Yuma's styles.
      assertEquals(0, p.sweep)
      assertEquals(AutomixPlanner.Fx.NONE, p.fx)
      // The swap never longer than half the blend.
      assertTrue("${p.swapBeats} in $beats", p.swapBeats * 2 <= beats / 2)
      swaps += p.swapBeats
    }
    assertTrue("$styles", styles.size >= 8)
    assertTrue("$ours", ours in 10..60)
    assertTrue("$swaps", swaps.size >= 2)
    assertTrue("$lengths", lengths.size >= 2)
  }

  @Test
  fun aStuntEndsTheOutgoingSongWhereTheBlendWouldHaveHandedOver() {
    try {
      for (style in CrossmixStyle.entries.filter { it.entersAtEnd }) {
        // our own blend (no style drawn): where it hands over
        AutomixPlanner.forcedStyle = null
        AutomixPlanner.clubSweep = 0
        val base = plan(Length.LONG)
        AutomixPlanner.clubSweep = -1
        AutomixPlanner.forcedStyle = style
        val p = plan(Length.LONG)
        assertEquals(style, p.crossmix)
        // The blend keeps its length and place (put in time over all of it); the stunt fits before the hand-over.
        assertEquals("$style", base.triggerMs, p.triggerMs)
        assertEquals("$style", base.overlapMs, p.overlapMs)
        // The next song lands on full power (a drop or a full section), never in its intro.
        val land = p.incomingStartMs + Math.round(1f / p.beatFraction) * p.bassSwapAt * 500.0
        assertTrue("$style lands at $land", sections.any { (it.kind == Kind.DROP || it.kind == Kind.BODY) && kotlin.math.abs(it.startMs - land) < 2.0 })
        assertEquals("$style", base.bassSwapAt, p.bassSwapAt, 0f)
        assertTrue("$style ${p.crossmixBeats}", p.crossmixBeats in style.lengths)
        assertTrue("$style ${p.crossmixBeats}", p.crossmixBeats <= Math.round(1f / p.beatFraction) * p.bassSwapAt)
      }
    } finally {
      AutomixPlanner.forcedStyle = null
      AutomixPlanner.clubSweep = -1
    }
  }

  @Test
  fun anEchoOutRingsOnTheOutgoingSongsLastBeatsOnly() {
    for (k in 0 until 60) {
      val p = AutomixPlanner.plan(track(250_000L + k * 500L), track(), positionMs = 60_000, fadeMs = 8_000, tailRoomMs = 7_000, length = Length.LONG)!!
      for (i in 0..100) {
        val m = AutomixPlanner.mixAt(p, i / 100f)
        if (p.fx != AutomixPlanner.Fx.ECHO || i / 100f < 1f - 2 * p.beatFraction - 1e-4f) assertEquals(0f, m.outEcho, 0f)
      }
    }
  }

  @Test
  fun aNextSongSingingInTheClubBlendSwapsTheMidsWithTheBasses() {
    val plain = plan(Length.MEDIUM)
    assertTrue(plain.reason, plain.club && !plain.midSwap)
    val sung = AutomixPlanner.plan(track(), track().copy(firstVocalMs = 6_000), positionMs = 60_000, fadeMs = 8_000, tailRoomMs = 7_000, length = Length.MEDIUM)!!
    assertTrue(sung.reason, sung.club && sung.midSwap)
    // Its voice held back until the swap, then the outgoing song's.
    val before = AutomixPlanner.mixAt(sung, 0.1f)
    val after = AutomixPlanner.mixAt(sung, 0.9f)
    assertTrue("${before.inMidCut}", before.inMidCut > 0.45f)
    assertEquals(0f, before.outMidCut, 1e-3f)
    assertTrue("${after.outMidCut}", after.outMidCut > 0.45f)
    assertEquals(0f, after.inMidCut, 1e-3f)
  }
}
