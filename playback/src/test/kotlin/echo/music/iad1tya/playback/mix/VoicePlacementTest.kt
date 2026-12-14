package echo.music.iad1tya.playback.mix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoicePlacementTest {
  private val beat = 645.0
  private val bar = 4 * beat

  @Test
  fun anExitInsideAVerseRappedWithoutAPauseMovesToItsEnd() {
    // "Emme I": one voice from 116 s to 168 s, the exit planned at 147.11 s.
    val v = listOf(116_410L..167_940L)
    val t = BlendRenderer.exitOffLine(v, 147_110.0, beat, 126_700.0, 170_850.0)
    assertEquals(147_110.0 + 8 * bar, t!!, 1.0)
  }

  @Test
  fun anExitBetweenTwoLinesStays() {
    val v = listOf(130_000L..146_900L, 147_500L..160_000L)
    assertNull(BlendRenderer.exitOffLine(v, 147_110.0, beat, 120_000.0, 170_000.0))
  }

  @Test
  fun anEntryInALongIntroMovesToTheBarOfItsFirstLine() {
    // First line at 20.4 s, the entry planned at 5.13 s: whole bars on, the bar at or just after a pickup.
    val v = listOf(20_400L..26_000L)
    val t = BlendRenderer.entryOnLine(v, 5_130.0, beat, 40_000.0)!!
    assertEquals(0.0, (t - 5_130.0) % bar, 1.0)
    assert(t >= 20_400 - 0.75 * beat && t < 20_400 + bar)
  }

  @Test
  fun anEntryWithALineRightAfterItStays() {
    assertNull(BlendRenderer.entryOnLine(listOf(5_500L..9_000L), 5_130.0, beat, 40_000.0))
  }
}

class VerseStartTest {
  private val beat = 642.0
  private val bar = 4 * beat

  @Test
  fun anEntryOnTheSecondLineMovesBackToTheFirst() {
    // "Lifestyle": lines from 1.80 s, the entry planned at 4.03 s.
    val v = listOf(1_800L..3_710L, 3_940L..7_360L)
    val t = BlendRenderer.entryAtVerseStart(v, 4_030.0, beat, 0.0)!!
    assertEquals(4_030.0 - bar, t, 1.0)
  }

  @Test
  fun anEntryAfterAnInstrumentalBarStays() {
    assertNull(BlendRenderer.entryAtVerseStart(listOf(0L..900L, 3_940L..7_360L), 4_030.0, beat, 0.0))
  }
}
