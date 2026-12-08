package echo.music.iad1tya.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetMetadataFallbackTest {

  @Test
  fun fallsBackToActiveMetadataWhenDbSongNotYetAvailable() {
    val result =
      resolveWidgetTrackDisplay(
        songTitle = null,
        songArtist = null,
        songThumbnailUrl = null,
        metadataTitle = "Midnight City",
        metadataArtist = "M83",
        metadataThumbnailUrl = "https://example.com/art.jpg",
        fallbackTitle = "No song playing",
        fallbackArtist = "Tap to open",
      )

    assertEquals("Midnight City", result.title)
    assertEquals("M83", result.artist)
    assertEquals("https://example.com/art.jpg", result.artworkUri)
  }

  @Test
  fun prefersDatabaseSongWhenPresentAndFallsBackToDefaultsWhenEmpty() {
    val withDb =
      resolveWidgetTrackDisplay(
        songTitle = "DB Title",
        songArtist = "DB Artist",
        songThumbnailUrl = "https://example.com/db.jpg",
        metadataTitle = "Meta Title",
        metadataArtist = "Meta Artist",
        metadataThumbnailUrl = "https://example.com/meta.jpg",
        fallbackTitle = "No song playing",
        fallbackArtist = "Tap to open",
      )

    assertEquals("DB Title", withDb.title)
    assertEquals("DB Artist", withDb.artist)
    assertEquals("https://example.com/db.jpg", withDb.artworkUri)

    val empty =
      resolveWidgetTrackDisplay(
        songTitle = "",
        songArtist = null,
        songThumbnailUrl = "",
        metadataTitle = null,
        metadataArtist = "",
        metadataThumbnailUrl = null,
        fallbackTitle = "No song playing",
        fallbackArtist = "Tap to open",
      )

    assertEquals("No song playing", empty.title)
    assertEquals("Tap to open", empty.artist)
    assertNull(empty.artworkUri)
  }
}
