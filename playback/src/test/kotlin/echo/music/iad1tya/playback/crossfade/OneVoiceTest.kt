package echo.music.iad1tya.playback.crossfade

import echo.music.iad1tya.playback.mix.styles.CrossmixRole
import echo.music.iad1tya.playback.mix.styles.CrossmixStyle
import echo.music.iad1tya.playback.mix.styles.FxParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A next song that sings from its first bars: one voice at a time in a club blend, whatever its look. */
class OneVoiceTest {
  private fun plan(sings: Boolean, sweep: Int = 0) =
    AutomixPlanner.Plan(
      style = AutomixPlanner.Style.BEAT_MATCH, triggerMs = 0, incomingStartMs = 0, overlapMs = 29_538, incomingSpeed = 1f, restoreMs = 0,
      bassSwapAt = 0.5f, beatFraction = 1f / 64, filters = true, club = true, midSwap = sings, sweep = sweep, reason = "test",
    )

  private fun at(beat: Float, sings: Boolean = true, sweep: Int = 0) = AutomixPlanner.clubMix(plan(sings, sweep), beat / 64)

  @Test
  fun theNextVoiceWaitsForTheSwitchAndTheOutgoingOneIsGoneAfterIt() {
    for (sweep in 0..6) {
      for (beat in listOf(4f, 16f, 28f)) {
        assertEquals("sweep $sweep beat $beat", 1f, at(beat, sweep = sweep).inHighPass, 0.01f)
        assertTrue(at(beat, sweep = sweep).inMidCut >= 0.8f)
        // The outgoing one is untouched up to its last word.
        assertEquals(0f, at(beat, sweep = sweep).outMidCut, 0.01f)
      }
      assertEquals(0f, at(32f, sweep = sweep).outMidCut, 0.01f)
      assertEquals(0f, at(32f, sweep = sweep).inHighPass, 0.01f)
      assertTrue(at(34f, sweep = sweep).outMidCut >= 0.8f)
    }
  }

  @Test
  fun songsThatDoNotSingInTheBlendAreNotFiltered() {
    assertEquals(0f, at(16f, sings = false).inHighPass, 0f)
    assertEquals(0f, at(16f, sings = false).inMidCut, 0f)
    assertEquals(0f, at(40f, sings = false).outMidCut, 0f)
  }

  @Test
  fun everyLookKeepsOneVoiceAtATime() {
    for (style in CrossmixStyle.entries.filter { !it.entersAtEnd }) {
      val swap = style.swapAt(32).toFloat()
      fun fx(role: CrossmixRole, beat: Float) = FxParams().also {
        style.evaluate(role, beat, 32f, swap, 1, it)
        style.yieldVocals(role, beat, 32f, swap, 0.6f, it)
      }
      for (beat in listOf(4f, swap / 2, swap - 4)) assertTrue("$style in at $beat", fx(CrossmixRole.Incoming, beat).let { it.midBand <= 0.2f && it.lowCutHz > 700f })
      assertTrue("$style out", fx(CrossmixRole.Outgoing, swap + 2.1f).midBand <= 0.2f)
    }
  }
}
