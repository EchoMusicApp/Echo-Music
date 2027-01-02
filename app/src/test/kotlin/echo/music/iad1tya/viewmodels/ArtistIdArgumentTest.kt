package echo.music.iad1tya.viewmodels

import org.junit.Assert.assertEquals
import org.junit.Test

/** A numeric artist browse id reaches the saved state as a number, not a String. */
class ArtistIdArgumentTest {
  @Test
  fun numericArtistId_isKeptAsItsDigits() {
    assertEquals("1234567890123", artistIdArgument(1234567890123L))
    assertEquals("12345", artistIdArgument(12345))
  }

  @Test
  fun channelArtistId_isUnchanged() {
    assertEquals("UC1234567890abcdefghijkl", artistIdArgument("UC1234567890abcdefghijkl"))
  }
}
