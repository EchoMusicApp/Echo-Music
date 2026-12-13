package echo.music.iad1tya.data.sources.extra

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Monochrome answers, as its server gives them. */
class ExtraAudioSourcesTest {
  @Test
  fun searchAnswer_keepsPlayableSongsWithTheirCreditsAndSeconds() {
    val tracks =
      ExtraAudioSources.monochromeTracks(
        """{"artists":[],"tracks":[
          {"artistNames":["A"],"duration":1000,"playable":false,"title":"Gone","trackId":"1"},
          {"artistNames":["Daft Punk","Pharrell Williams"],"duration":369626,"playable":true,
           "title":"Get Lucky","trackId":"155142501534011392"}]}""",
      )
    val track = tracks.single()
    assertEquals("155142501534011392", track.id)
    assertEquals("Daft Punk, Pharrell Williams", track.artist)
    assertEquals(369, track.duration)
  }

  @Test
  fun errorAnswer_hasNoSongs() {
    assertTrue(ExtraAudioSources.monochromeTracks("""{"error":"SESSION_REQUIRED"}""").isEmpty())
  }

  @Test
  fun onlyAMissingSession_countsAsTheServerRefusing() {
    assertTrue(ExtraAudioSources.isRefusal(401))
    assertFalse(ExtraAudioSources.isRefusal(404))
    assertFalse(ExtraAudioSources.isRefusal(503))
  }
}
