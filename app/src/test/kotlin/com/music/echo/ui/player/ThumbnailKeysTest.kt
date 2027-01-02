package echo.music.iad1tya.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ThumbnailKeysTest {
  @Test
  fun sameSongTwiceInARowGetsDifferentKeys() {
    val keys = uniqueThumbnailKeys(listOf("RFIpskhn5XM", "RFIpskhn5XM", "other"))
    assertEquals(3, keys.toSet().size)
  }

  @Test
  fun emptyIdsGetDifferentKeys() {
    assertEquals(3, uniqueThumbnailKeys(listOf("", "", "")).toSet().size)
  }

  @Test
  fun differentSongsKeepTheirKeyWhenTheyMove() {
    val before = uniqueThumbnailKeys(listOf("a", "b", "c"))
    val after = uniqueThumbnailKeys(listOf("b", "c", "d"))
    assertEquals(before[1], after[0])
    assertEquals(before[2], after[1])
  }
}
