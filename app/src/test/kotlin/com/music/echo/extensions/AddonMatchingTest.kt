package com.music.echo.extensions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Which addon track replaces a YouTube song, on titles seen in real searches. */
@RunWith(RobolectricTestRunner::class)
class AddonMatchingTest {
  private val manager = ExtensionManager(RuntimeEnvironment.getApplication())

  private fun track(title: String, artist: String, duration: Int? = null) =
    AddonTrack(id = "$title|$artist", title = title, artist = artist, duration = duration)

  @Test
  fun videoTitleWithArtistAndLabels_matchesTheSongNotAShorterTitle() {
    val match =
      manager.selectBestMatch(
        listOf(
          track("Conta Su Di Me (feat. Caprice)", "Guè, Caprice", 221),
          track("Pequeno", "Guè", 157),
          track("Fattore Wow", "Marracash, J-AX, Guè", 196),
        ),
        title = "GUE' PEQUENO   CONTA SU DI ME OFFICIAL VIDEO",
        artist = "Guè",
        durationMs = 228_000L,
      )
    assertEquals("Conta Su Di Me (feat. Caprice)", match?.title)
  }

  @Test
  fun oneSharedWord_isAnotherSong() {
    val match =
      manager.selectBestMatch(
        listOf(track("Pequeno", "Guè", 157)),
        title = "GUE' PEQUENO   CONTA SU DI ME OFFICIAL VIDEO",
        artist = "Guè",
        durationMs = 228_000L,
      )
    assertNull(match)
  }

  @Test
  fun titleOnlySearch_needsTheWholeTitle() {
    val tracks = listOf(track("Stay", "Sam Smith"))
    assertNull(
      manager.selectBestMatch(
        tracks,
        "Stay With Me",
        "Sam Smith",
        null,
        requiredTitle = "Stay With Me",
      ),
    )
    assertEquals(
      "Stay With Me",
      manager
        .selectBestMatch(
          listOf(track("Stay With Me", "Sam Smith")),
          "Stay With Me",
          "Sam Smith",
          null,
          requiredTitle = "Stay With Me",
        )
        ?.title,
    )
  }

  @Test
  fun guestInTheRequest_isNotPartOfTheTitle() {
    val match =
      manager.selectBestMatch(
        listOf(track("Nel Back", "Rasty Kilo, Night Skinny, Guè")),
        title = "Nel Back (con Guè)",
        artist = "Rasty Kilo",
        durationMs = null,
      )
    assertEquals("Nel Back", match?.title)
  }

  @Test
  fun exactTitle_winsOverARemaster() {
    val match =
      manager.selectBestMatch(
        listOf(track("Time - 2023 Remaster", "Pink Floyd"), track("Time", "Pink Floyd")),
        title = "Time",
        artist = "Pink Floyd",
        durationMs = null,
      )
    assertEquals("Time", match?.title)
  }

  @Test
  fun liveTake_isNotServedForTheStudioSong() {
    val match =
      manager.selectBestMatch(
        listOf(track("Che Fantastica Storia E' La Vita - live", "Antonello Venditti")),
        title = "Che fantastica storia è la vita",
        artist = "Antonello Venditti",
        durationMs = null,
      )
    assertNull(match)
  }

  @Test
  fun sameTitle_matches() {
    val match =
      manager.selectBestMatch(
        listOf(track("Piccola stella senza cielo", "Ligabue")),
        title = "Piccola stella senza cielo",
        artist = "Ligabue",
        durationMs = null,
      )
    assertEquals("Piccola stella senza cielo", match?.title)
  }

  @Test
  fun renditionAfterAGuest_isKept() {
    val match =
      manager.selectBestMatch(
        listOf(track("Night Drive", "Artist")),
        title = "Night Drive feat. Guest - Live",
        artist = "Artist",
        durationMs = null,
      )
    assertNull(match)
  }

  @Test
  fun titleOnlySearch_ignoresTheGuest() {
    val match =
      manager.selectBestMatch(
        listOf(track("Night Drive", "Artist")),
        title = "Night Drive feat. Guest",
        artist = "Artist",
        durationMs = null,
        requiredTitle = "Night Drive feat. Guest",
      )
    assertEquals("Night Drive", match?.title)
  }

  @Test
  fun guests_tellVersionsOfATitleApart() {
    val tracks =
      listOf(
        track("Immortale (feat. Sfera Ebbasta)", "Guè, Sfera Ebbasta"),
        track("Immortale (feat. Nex Cassel)", "Guè, Nex Cassel"),
      )
    val match =
      manager.selectBestMatch(tracks, "Immortale (feat. Nex Cassel)", "Guè", durationMs = null)
    assertEquals("Immortale (feat. Nex Cassel)", match?.title)
  }

  @Test
  fun anotherGuest_isAnotherSong() {
    val match =
      manager.selectBestMatch(
        listOf(track("Immortale (feat. Sfera Ebbasta)", "Guè, Sfera Ebbasta")),
        title = "Immortale",
        artist = "Guè, Nex Cassel",
        durationMs = null,
      )
    assertNull(match)
  }

  @Test
  fun guestListedFirst_isStillTheSameSong() {
    val tracks =
      listOf(
        track("Immortale (feat. Nex Cassel)", "Guè, Nex Cassel"),
        track("Immortale (feat. Sfera Ebbasta)", "Guè, Sfera Ebbasta"),
      )
    val match =
      manager.selectBestMatch(tracks, "Immortale", "Sfera Ebbasta, Guè", durationMs = null)
    assertEquals("Immortale (feat. Sfera Ebbasta)", match?.title)
  }

  @Test
  fun namesakeByAnotherArtist_isNotServed() {
    val match =
      manager.selectBestMatch(
        listOf(track("Altum", "Immørtale", 399)),
        title = "Immortale",
        artist = "Guè",
        durationMs = 200_000L,
      )
    assertNull(match)
  }

  @Test
  fun songAmongNamesakes_isPicked() {
    val match =
      manager.selectBestMatch(
        listOf(
          track("Immortal Rites", "Morbid Angel", 243),
          track("Immortale", "Julia Wolf", 90),
          track("Immortale (feat. Sfera Ebbasta)", "Guè, Sfera Ebbasta", 200),
        ),
        title = "Immortale",
        artist = "Guè",
        durationMs = 200_000L,
      )
    assertEquals("Immortale (feat. Sfera Ebbasta)", match?.title)
  }

  @Test
  fun sameTitleByAnotherArtist_isRefused() {
    val tracks =
      listOf(track("Follow You", "Noizy", 164), track("Follow You", "Imagine Dragons", 176))
    assertNull(manager.selectBestMatch(tracks, "Follow You", "Nozi", 180_000L))
  }

  @Test
  fun remix_isServedOnlyWhenAskedFor() {
    val original = track("Follow You", "Nozi", 180)
    val remix = track("Follow You (Remix)", "Nozi", 200)
    assertEquals(
      remix,
      manager.selectBestMatch(listOf(original, remix), "Follow You (Remix)", "Nozi", 200_000L),
    )
    assertNull(manager.selectBestMatch(listOf(original), "Follow You (Remix)", "Nozi", 200_000L))
    assertEquals(
      original,
      manager.selectBestMatch(listOf(remix, original), "Follow You", "Nozi", 180_000L),
    )
  }

  @Test
  fun recordingNamedAfterTheGuest_isStillAskedFor() {
    val original = track("Follow You", "Nozi", 180)
    val remix = track("Follow You (Remix)", "Nozi, Guest", 180)
    val title = "Follow You (feat. Guest - Remix)"
    assertNull(manager.selectBestMatch(listOf(original), title, "Nozi", 180_000L))
    assertEquals(remix, manager.selectBestMatch(listOf(original, remix), title, "Nozi", 180_000L))
    // A guest with a dash in the name is no recording label.
    assertEquals(
      original,
      manager.selectBestMatch(listOf(original), "Follow You (feat. Jay-Z)", "Nozi", 180_000L),
    )
  }

  @Test
  fun trackCalledLikeTheSubtitle_isAnotherSong() {
    val subtitle = track("Spider-Man: Across the Spider-Verse", "Metro Boomin, Swae Lee, NAV", 219)
    val song = track("Calling (Spider-Man: Across the Spider-Verse)", "Metro Boomin, Swae Lee, NAV", 219)
    val title = "Calling (Spider-Man: Across the Spider-Verse) (feat. A Boogie wit da Hoodie)"
    val artist = "Metro Boomin, Swae Lee, NAV"
    assertNull(manager.selectBestMatch(listOf(subtitle), title, artist, 220_000L))
    assertEquals(song, manager.selectBestMatch(listOf(subtitle, song), title, artist, 220_000L))
    // The song without its subtitle is still the song.
    val plain = track("Calling", "Metro Boomin, Swae Lee, NAV", 219)
    assertEquals(plain, manager.selectBestMatch(listOf(plain), title, artist, 220_000L))
  }
}
