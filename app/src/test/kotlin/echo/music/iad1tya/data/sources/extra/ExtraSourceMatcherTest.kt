package echo.music.iad1tya.data.sources.extra

import echo.music.iad1tya.data.sources.extra.ExtraSourceMatcher.Candidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExtraSourceMatcherTest {

  private fun candidate(
    title: String,
    artists: List<String> = emptyList(),
    variantWords: Set<String> = emptySet(),
    id: String,
  ) = Candidate(title, artists, variantWords, id)

  @Test
  fun `skips instrumental ranked above the original`() {
    val candidates =
      listOf(
        candidate(
          "...Baby One More Time",
          listOf("between."),
          variantWords = setOf("instrumental"),
          id = "instrumental",
        ),
        candidate("...Baby One More Time", listOf("Britney Spears"), id = "original"),
      )

    assertEquals(
      "original",
      ExtraSourceMatcher.pick("...Baby One More Time", "Britney Spears", candidates),
    )
  }

  @Test
  fun `returns nothing when only a karaoke version exists`() {
    val candidates =
      listOf(
        candidate(
          "Baby One More Time",
          listOf("ZZang KARAOKE"),
          variantWords = setOf("karaoke"),
          id = "karaoke",
        ),
        candidate("Baby One More Time", listOf("between."), id = "instrumental-remake"),
      )

    assertNull(ExtraSourceMatcher.pick("...Baby One More Time", "Britney Spears", candidates))
  }

  @Test
  fun `prefers the candidate by the requested artist`() {
    val candidates =
      listOf(
        candidate("Kesariya", listOf("Some Cover Band"), id = "cover"),
        candidate(
          "Kesariya",
          listOf("Pritam", "Arijit Singh", "Amitabh Bhattacharya"),
          id = "original",
        ),
      )

    assertEquals("original", ExtraSourceMatcher.pick("Kesariya", "Arijit Singh", candidates))
  }

  @Test
  fun `does not accept an artist through a substring`() {
    val candidates =
      listOf(
        candidate("Bohemian Rhapsody", listOf("Queen Tribute Band"), id = "tribute"),
        candidate("Bohemian Rhapsody", listOf("Queen"), id = "queen"),
      )

    assertEquals("queen", ExtraSourceMatcher.pick("Bohemian Rhapsody", "Queen", candidates))
  }

  @Test
  fun `ignores remix and lofi variants unless requested`() {
    val candidates =
      listOf(
        candidate("Kesariya - Lost Frequencies Remix", listOf("Arijit Singh"), id = "remix"),
        candidate("Kesariya (Lofi Flip)", listOf("Arijit Singh"), id = "lofi"),
      )

    assertNull(ExtraSourceMatcher.pick("Kesariya", "Arijit Singh", candidates))
  }

  @Test
  fun `accepts the requested remix and rejects other variants`() {
    val candidates =
      listOf(
        candidate("Kesariya (Live)", listOf("Arijit Singh"), id = "live"),
        candidate("Kesariya - Lost Frequencies Remix", listOf("Arijit Singh"), id = "remix"),
      )

    assertEquals(
      "remix",
      ExtraSourceMatcher.pick("Kesariya - Lost Frequencies Remix", "Arijit Singh", candidates),
    )
  }

  @Test
  fun `rejects a remix by a different remixer`() {
    val candidates =
      listOf(
        candidate("Kesariya - Another Artist Remix", listOf("Arijit Singh"), id = "other-remix")
      )

    assertNull(
      ExtraSourceMatcher.pick("Kesariya - Lost Frequencies Remix", "Arijit Singh", candidates),
    )
  }

  @Test
  fun `does not read variant words from a film credit`() {
    val candidates =
      listOf(
        candidate("Song (Live)", listOf("Artist"), id = "live"),
        candidate("Song", listOf("Artist"), id = "studio"),
      )

    assertEquals(
      "studio",
      ExtraSourceMatcher.pick("Song (From \"Live Forever\")", "Artist", candidates),
    )
  }

  @Test
  fun `ignores film credit when matching a remix`() {
    val candidates =
      listOf(candidate("Kesariya - Lost Frequencies Remix", listOf("Arijit Singh"), id = "remix"))

    assertEquals(
      "remix",
      ExtraSourceMatcher.pick(
        "Kesariya (From \"Brahmastra\") - Lost Frequencies Remix",
        "Arijit Singh",
        candidates,
      ),
    )
  }

  @Test
  fun `does not treat a song-title word as a version qualifier`() {
    val candidates =
      listOf(
        candidate("Live Your Life (Live)", listOf("T.I."), id = "live-version"),
        candidate("Live Your Life", listOf("T.I."), id = "studio"),
      )

    assertEquals("studio", ExtraSourceMatcher.pick("Live Your Life", "T.I.", candidates))
  }

  @Test
  fun `matches title after stripping parenthetical and dash suffixes`() {
    val candidates =
      listOf(candidate("Kesariya (From \"Brahmastra\")", listOf("Arijit Singh"), id = "original"))

    assertEquals(
      "original",
      ExtraSourceMatcher.pick("Kesariya - Remastered", "Arijit Singh", candidates),
    )
  }

  @Test
  fun `falls back to title match when the artist is unknown`() {
    val candidates =
      listOf(candidate("Kesariya", listOf("Pritam", "Arijit Singh"), id = "original"))

    assertEquals("original", ExtraSourceMatcher.pick("Kesariya", "", candidates))
  }
}
