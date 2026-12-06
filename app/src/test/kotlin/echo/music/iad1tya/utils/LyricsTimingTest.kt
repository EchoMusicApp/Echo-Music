package echo.music.iad1tya.utils

import echo.music.iad1tya.lyrics.LyricsUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTimingTest {
  @Test
  fun zeroTimestampLyricsRemainReadableWithoutFollowingPlayback() {
    val lyrics = "[00:00.00]First line\n[00:00.00]Second line"

    assertFalse(LyricsUtils.hasSyncedLyrics(lyrics))
    assertEquals(
      listOf("First line", "Second line"),
      LyricsUtils.parseLyrics(lyrics).map { it.text },
    )
  }

  @Test
  fun metadataTagsDoNotTurnPlainLyricsIntoSyncedLyrics() {
    assertFalse(LyricsUtils.hasSyncedLyrics("[ar:Artist]\nFirst line\nSecond line"))
  }

  @Test
  fun realTimingIsRecognizedAfterWhitespaceAndMetadata() {
    assertTrue(
      LyricsUtils.hasSyncedLyrics("\n[ar:Artist]\n[00:00.00]First line\n[00:12.50]Second line"),
    )
  }

  @Test
  fun betterLyricsLineSyncedAgentsAreExtractedAndStripped() {
    val lyrics =
      """
      [00:10.00]{agent:v1}First vocalist line
      [00:15.50]{agent:v2}Second vocalist line
      [00:20.00]{bg}Background vocal line
      """
        .trimIndent()

    val parsed = LyricsUtils.parseLyrics(lyrics)
    assertEquals(3, parsed.size)
    assertEquals("First vocalist line", parsed[0].text)
    assertEquals("v1", parsed[0].agent)
    assertFalse(parsed[0].isBackground)

    assertEquals("Second vocalist line", parsed[1].text)
    assertEquals("v2", parsed[1].agent)
    assertFalse(parsed[1].isBackground)

    assertEquals("Background vocal line", parsed[2].text)
    assertTrue(parsed[2].isBackground)
  }

  @Test
  fun youLyPlusWordSyncedLyricsPreserveOrderAndWordTimings() {
    val lyrics =
      """
      [00:05.100]<00:05.100>Jai <00:05.500>Jai <00:05.900>Ram
      [00:08.250]{bg}<00:08.250>Siya <00:08.700>Ram
      """
        .trimIndent()

    val parsed = LyricsUtils.parseLyrics(lyrics)
    assertEquals(2, parsed.size)
    assertEquals("Jai Jai Ram", parsed[0].text)
    assertEquals(5100L, parsed[0].time)
    assertEquals(listOf("Jai", "Jai", "Ram"), parsed[0].words?.map { it.text })
    assertFalse(parsed[0].isBackground)

    assertEquals("Siya Ram", parsed[1].text)
    assertEquals(8250L, parsed[1].time)
    assertEquals(listOf("Siya", "Ram"), parsed[1].words?.map { it.text })
    assertTrue(parsed[1].isBackground)
  }
}
