package echo.music.iad1tya.podcast

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whose video it is: a title alone is shared by many songs. */
class MusicVideoArtistTest {
  private fun by(title: String, listed: List<String>, artist: String) =
    PodcastVideoProvider.isByArtist(title, listed, artist)

  @Test
  fun anotherArtistsVideoOfTheSameTitle_isRefused() {
    assertFalse(by("Hello", listOf("Lionel Richie"), "Adele"))
    assertFalse(by("Hello (Official Video)", emptyList(), "Adele"))
  }

  @Test
  fun theArtistsOwnVideo_isAccepted() {
    assertTrue(by("Hello", listOf("Adele"), "Adele"))
    assertTrue(by("Conta su di me", listOf("Gué"), "Guè, Caprice"))
    assertTrue(by("Conta su di me", listOf("Caprice"), "Guè & Caprice"))
    assertTrue(by("Conta su di me", listOf("Guè"), "Guè Pequeno"))
  }

  @Test
  fun aLabelsUpload_isAcceptedByTheArtistInItsTitle() {
    assertTrue(by("Adele - Hello", listOf("Some Label"), "Adele"))
    assertFalse(by("Lionel Richie - Hello", listOf("Some Label"), "Adele"))
  }

  @Test
  fun aSharedWordIsNotTheSameArtist() {
    assertFalse(by("Home", listOf("The Band"), "The Fray"))
  }

  @Test
  fun withNoArtistKnown_theTitleDecides() {
    assertTrue(by("Hello", listOf("Adele"), ""))
  }
}
