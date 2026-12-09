package echo.music.iad1tya.data.sources.extra

import echo.music.iad1tya.data.sources.extra.ExtraSourceMatcher.Candidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExtraSourceMatcherTest {

  private fun candidate(
    title: String,
    artists: List<String> = emptyList(),
    variant: Boolean = false,
    id: String = title,
  ) = Candidate(title, artists, variant, id)

  @Test
  fun `skips instrumental ranked above the original`() {
    val candidates =
      listOf(
        candidate("...Baby One More Time", listOf("between."), variant = true),
        candidate("...Baby One More Time", listOf("Britney Spears")),
      )

    assertEquals(
      "...Baby One More Time",
      ExtraSourceMatcher.pick("...Baby One More Time", "Britney Spears", candidates),
    )
  }

  @Test
  fun `returns nothing when only a karaoke version exists`() {
    val candidates =
      listOf(
        candidate("Baby One More Time", listOf("ZZang KARAOKE"), variant = true),
        candidate("Baby One More Time", listOf("between.")),
      )

    assertNull(ExtraSourceMatcher.pick("...Baby One More Time", "Britney Spears", candidates))
  }

  @Test
  fun `prefers the candidate by the requested artist`() {
    val candidates =
      listOf(
        candidate("Kesariya", listOf("Some Cover Band")),
        candidate("Kesariya", listOf("Pritam", "Arijit Singh", "Amitabh Bhattacharya")),
      )

    assertEquals(
      "Kesariya",
      ExtraSourceMatcher.pick("Kesariya", "Arijit Singh", candidates),
    )
  }

  @Test
  fun `ignores remix and lofi variants unless requested`() {
    val candidates =
      listOf(
        candidate("Kesariya - Lost Frequencies Remix", listOf("Arijit Singh")),
        candidate("Kesariya (Lofi Flip)", listOf("Arijit Singh")),
      )

    assertNull(ExtraSourceMatcher.pick("Kesariya", "Arijit Singh", candidates))
  }

  @Test
  fun `accepts a remix when the title asks for it`() {
    val candidates =
      listOf(
        candidate("Kesariya", listOf("Arijit Singh")),
        candidate("Kesariya - Lost Frequencies Remix", listOf("Arijit Singh")),
      )

    assertEquals(
      "Kesariya - Lost Frequencies Remix",
      ExtraSourceMatcher.pick("Kesariya - Lost Frequencies Remix", "Arijit Singh", candidates),
    )
  }

  @Test
  fun `matches title after stripping parenthetical and dash suffixes`() {
    val candidates = listOf(candidate("Kesariya (From \"Brahmastra\")", listOf("Arijit Singh")))

    assertEquals(
      "Kesariya (From \"Brahmastra\")",
      ExtraSourceMatcher.pick("Kesariya - Remastered", "Arijit Singh", candidates),
    )
  }

  @Test
  fun `falls back to title match when the artist is unknown`() {
    val candidates = listOf(candidate("Kesariya", listOf("Pritam", "Arijit Singh")))

    assertEquals("Kesariya", ExtraSourceMatcher.pick("Kesariya", "", candidates))
  }
}
