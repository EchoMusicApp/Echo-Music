package com.music.innertube.pages

import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchRankingTest {
  private fun playlist(title: String, author: String = "YouTube Music") =
    PlaylistItem(title, title, Artist(author, null), null, null, null, null, null)

  private fun song(title: String, vararg artists: String) =
    SongItem(id = title, title = title, artists = artists.map { Artist(it, null) }, thumbnail = "")

  private fun artist(name: String) = ArtistItem(name, name, null, shuffleEndpoint = null, radioEndpoint = null)

  private fun first(query: String, vararg items: YTItem) =
    SearchRanking.bestFirst(query, items.toList()).map { it.title }

  @Test
  fun thePlaylistNamedByTheQueryComesBeforeYouTubesRadio() {
    assertEquals(
      listOf("Techno 2026", "Radio 2026 • Techno", "TECHNO MIX 2026 (RUMBLE EDITION)"),
      first(
        "techno 2026",
        playlist("Radio 2026 • Techno"),
        playlist("Techno 2026"),
        song("TECHNO MIX 2026 (RUMBLE EDITION)", "BASS TECHNO"),
      ),
    )
  }

  @Test
  fun titleAndArtistNameTheSong() {
    assertEquals("PIOVE", first("piove lazza", song("ABITUDINE", "Lazza"), song("PIOVE", "Lazza", "Sfera Ebbasta")).first())
    assertEquals("PIOVE", first("Lazza piove", artist("Lazza"), song("PIOVE", "Lazza")).first())
  }

  @Test
  fun accentsAndCaseDoNotMatter() {
    assertEquals("Non sei più tu", first("non sei piu TU", song("Altro", "X"), song("Non sei più tu", "Geolier")).first())
  }

  @Test
  fun withNothingNamedYouTubesOrderIsKept() {
    val items = arrayOf<YTItem>(song("HD", "Paky"), artist("Paky"), song("Tirana", "Finem"))
    assertEquals(listOf("HD", "Paky", "Tirana"), first("canzoni tristi paky", *items))
  }

  @Test
  fun aNamesakeFarDownIsNotPulledUp() {
    val items = List(12) { song("Song $it", "A") } + song("lazza", "Nobody")
    assertEquals("Song 0", SearchRanking.bestFirst("lazza", items).first().title)
  }

  @Test
  fun featuredAndOfficialTagsDoNotHideExactSongMatches() {
    assertEquals(
      "Follow You (Official Audio)",
      first(
          "follow you",
          song("Follow You Remix Pack", "Other"),
          song("Follow You (Official Audio)", "Nozi"),
        )
        .first(),
    )
    assertEquals(
      "PIOVE (feat. Sfera Ebbasta)",
      first(
          "piove lazza",
          song("Unrelated", "Lazza"),
          song("PIOVE (feat. Sfera Ebbasta)", "Lazza"),
        )
        .first(),
    )
  }
}
