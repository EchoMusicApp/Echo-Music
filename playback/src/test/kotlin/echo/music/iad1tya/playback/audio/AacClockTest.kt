package echo.music.iad1tya.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lengths and headers are those of real files of YouTube's, and of what the phone stored for them. */
class AacClockTest {
  @Test
  fun aFileOfWholeFramesIsLate() {
    assertEquals(AacClock.HE_LATE_MS, AacClock.lateMs(202_478_005, 44_100, high = true))
    assertEquals(AacClock.HE_LATE_MS, AacClock.lateMs(188_592_472, 44_100, high = true))
    assertEquals(AacClock.LC_LATE_MS, AacClock.lateMs(8_925_184L * 1_000_000 / 44_100, 44_100, high = false))
  }

  @Test
  fun aFileWithItsSilenceCutIsNot() {
    assertEquals(0, AacClock.lateMs(272_893_000, 44_100, high = true))
    assertEquals(0, AacClock.lateMs(110_860_000, 44_100, high = true))
  }

  @Test
  fun theHeaderSaysWhichAac() {
    assertTrue(AacClock.isHighEfficiency(byteArrayOf(0x2b, 0x92.toByte(), 0x08, 0)))
    assertFalse(AacClock.isHighEfficiency(byteArrayOf(0x12, 0x10)))
    assertTrue("a core at 22.05 kHz", AacClock.isHighEfficiency(byteArrayOf(0x13, 0x90.toByte())))
    assertFalse(AacClock.isHighEfficiency(null))
  }

  @Test
  fun aStoredLengthTellsTheFile() {
    for (ms in listOf(188_592L, 202_478L, 170_202L)) assertEquals("$ms", AacClock.StoredFrom.LATE_AAC, AacClock.storedFrom(ms))
    for (ms in listOf(188_501L, 202_361L, 170_101L, 122_121L)) assertEquals("$ms", AacClock.StoredFrom.OPUS, AacClock.storedFrom(ms))
    for (ms in listOf(272_893L, 269_093L, 211_333L, 0L)) assertEquals("$ms", AacClock.StoredFrom.UNKNOWN, AacClock.storedFrom(ms))
  }

  @Test
  fun aStoredAnalysisIsPutOnTheSongsClockOnce() {
    assertEquals(74L, BeatAnalyzer.onSongClock(22, 0.3f, 188_592, local = false))
    assertEquals(74L, BeatAnalyzer.onSongClock(18, 0.9f, 188_592, local = false))
    assertEquals(0L, BeatAnalyzer.onSongClock(22, 0.9f, 188_501, local = false))
    assertEquals(0L, BeatAnalyzer.onSongClock(22, 0.9f, 211_333, local = true))
    assertNull("cannot be told", BeatAnalyzer.onSongClock(22, 0.9f, 211_333, local = false))
    assertNull("its beats did not hold", BeatAnalyzer.onSongClock(18, 0.3f, 188_592, local = false))
    assertNull("already on it", BeatAnalyzer.onSongClock(BeatAnalyzer.TRACKED_VERSION, 0.9f, 188_592, local = false))
    assertNull("cut short, now", BeatAnalyzer.onSongClock(BeatAnalyzer.TRACKED_VERSION - 2, 0.9f, 188_592, local = false))
    assertNull("failed, now", BeatAnalyzer.onSongClock(BeatAnalyzer.VERSION - 1, 0f, 188_592, local = false))
  }

  @Test
  fun aKeptAnalysisCountsAndIsMovedOnce() {
    assertTrue("ready", BeatAnalyzer.isCurrent(BeatAnalyzer.KEPT_VERSION, BeatAnalyzer.TRACKED_VERSION))
    assertNull("moved once", BeatAnalyzer.onSongClock(BeatAnalyzer.KEPT_VERSION, 0.88f, 188_592, local = false))
    assertFalse("a grid without the model is measured again", BeatAnalyzer.isCurrent(BeatAnalyzer.VERSION, BeatAnalyzer.TRACKED_VERSION))
  }

  @Test
  fun everyTimeOfTheSectionsMoves() {
    val s = "I:0:43517:39;D:43517:57952:99;M:16451|0:14647:65;14647:30886:59#112478;113342-116254;b113566"
    assertEquals("I:0:43443:39;D:43443:57878:99;M:16377|0:14573:65;14573:30812:59#112404;113268-116180;b113492", SongStructure.earlier(s, 74))
    val moved = SongStructure.earlier(s, 74)
    assertEquals(16_377L, SongStructure.decodeDrumsIn(moved))
    assertEquals(65, SongStructure.decodeParts(moved)!![0].repeat)
    assertEquals(99, SongStructure.decode(moved)!![1].energy)
    assertEquals(listOf(113_492L), SongStructure.decodeVoices(moved)!!.breaths)
    assertEquals(null, SongStructure.earlier(null, 74))
    assertEquals("I:0:9:1", SongStructure.earlier("I:0:9:1", 0))
  }
}
