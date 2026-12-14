package com.music.echo.extensions

import echo.music.iad1tya.data.sources.extra.ExtraAudioSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackMatcherTest {
  @Test
  fun rejectsDifferentArtistWithSameTitle() {
    val candidates =
      listOf(
        TrackMatcher.MatchCandidate("noizy", "Follow You", "Noizy", 164),
        TrackMatcher.MatchCandidate("imagine", "Follow You", "Imagine Dragons", 176),
      )

    val match = TrackMatcher.selectBestMatch(candidates, "Follow You", "Nozi", 180_000L)
    assertNull(match)
  }

  @Test
  fun rejectsRemixWhenOriginalRequested() {
    val candidates =
      listOf(
        TrackMatcher.MatchCandidate("orig", "Follow You", "Nozi", 180),
        TrackMatcher.MatchCandidate("remix", "Follow You (Remix)", "Nozi", 200),
      )

    assertEquals(
      "remix",
      TrackMatcher.selectBestMatch(candidates, "Follow You (Remix)", "Nozi", 200_000L),
    )
    assertNull(
      TrackMatcher.selectBestMatch(
        listOf(TrackMatcher.MatchCandidate("orig", "Follow You", "Nozi", 180)),
        "Follow You (Remix)",
        "Nozi",
        200_000L,
      ),
    )
  }

  @Test
  fun selectsMatchingArtistAndCloserDuration() {
    val candidates =
      listOf(
        TrackMatcher.MatchCandidate("other", "Follow You", "Noizy", 164),
        TrackMatcher.MatchCandidate("live", "Follow You (Live)", "Nozi", 190),
        TrackMatcher.MatchCandidate("exact", "Follow You", "Nozi", 181),
      )

    val match = TrackMatcher.selectBestMatch(candidates, "Follow You", "Nozi", 180_000L)
    assertEquals("exact", match)
  }

  @Test
  fun rejectsInstrumentalAndKaraokeWhenOriginalRequested() {
    val candidates =
      listOf(
        TrackMatcher.MatchCandidate("inst", "Blinding Lights (Instrumental)", "The Weeknd", 200),
        TrackMatcher.MatchCandidate("kar", "Blinding Lights (Karaoke)", "The Weeknd", 200),
      )

    assertNull(
      TrackMatcher.selectBestMatch(candidates, "Blinding Lights", "The Weeknd", 200_000L),
    )
    assertEquals(
      "inst",
      TrackMatcher.selectBestMatch(
        candidates,
        "Blinding Lights (Instrumental)",
        "The Weeknd",
        200_000L,
      ),
    )
  }

  @Test
  fun selectsCallingOverAnnihilateOrSubtitleOrInstrumentalRemake() {
    val jiosaavnRanked =
      listOf(
        TrackMatcher.MatchCandidate(
          "annihilate",
          "Annihilate (Spider-Man: Across the Spider-Verse)",
          "Metro Boomin, Swae Lee, Lil Wayne, Offset",
          231,
        ),
        TrackMatcher.MatchCandidate(
          "subtitle",
          "Spider-Man: Across the Spider-Verse",
          "Metro Boomin, Swae Lee",
          219,
        ),
        TrackMatcher.MatchCandidate(
          "instrumental",
          "Calling - Spider-Man: Across the Spider-Verse - Instrumental",
          "Metro Boomin, Swae Lee, NAV",
          219,
        ),
        TrackMatcher.MatchCandidate(
          "calling",
          "Calling (Spider-Man: Across the Spider-Verse)",
          "Metro Boomin, Swae Lee, NAV",
          219,
        ),
      )

    assertEquals(
      "calling",
      TrackMatcher.selectBestMatch(
        jiosaavnRanked,
        "Calling (Spider-Man: Across the Spider-Verse) (feat. A Boogie wit da Hoodie)",
        "Metro Boomin, Swae Lee, NAV",
        220_000L,
      ),
    )

    assertNull(
      TrackMatcher.selectBestMatch(
        listOf(
          TrackMatcher.MatchCandidate(
            "subtitle-only",
            "Spider-Man: Across the Spider-Verse",
            "Metro Boomin, Swae Lee, NAV",
            219,
          ),
          TrackMatcher.MatchCandidate(
            "inst-only",
            "Calling (Spider-Man: Across the Spider-Verse) - Instrumental",
            "Metro Boomin, Swae Lee, NAV",
            219,
          ),
        ),
        "Calling (Spider-Man: Across the Spider-Verse) (feat. A Boogie wit da Hoodie)",
        "Metro Boomin, Swae Lee, NAV",
        220_000L,
      ),
    )

    assertNull(
      TrackMatcher.selectBestMatch(
        listOf(TrackMatcher.MatchCandidate("love", "Love", "Taylor Swift", 190)),
        "Love Story (Taylor's Version)",
        "Taylor Swift",
        235_000L,
      ),
    )

    assertNull(
      TrackMatcher.selectBestMatch(
        listOf(
          TrackMatcher.MatchCandidate(
            "wrong-paren",
            "Welcome to New York (Live in Paris)",
            "Taylor Swift",
            210,
          ),
        ),
        "Paris",
        "Taylor Swift",
        196_000L,
      ),
    )

    assertEquals(
      "calling-paren",
      TrackMatcher.selectBestMatch(
        listOf(
          TrackMatcher.MatchCandidate(
            "annihilate",
            "Annihilate (Spider-Man: Across the Spider-Verse)",
            "Metro Boomin, Swae Lee",
            231,
          ),
          TrackMatcher.MatchCandidate(
            "calling-paren",
            "Calling (Spider-Man: Across the Spider-Verse)",
            "Metro Boomin, Swae Lee, NAV",
            219,
          ),
        ),
        "Calling - Spider-Man: Across the Spider-Verse",
        "Metro Boomin, Swae Lee, NAV",
        220_000L,
      ),
    )

    assertNull(
      TrackMatcher.selectBestMatch(
        listOf(TrackMatcher.MatchCandidate("plain", "Follow You", "Nozi", 180)),
        "Follow You (feat. Guest - Remix)",
        "Nozi",
        180_000L,
      ),
    )
  }

  @Test
  fun parsesMonochromeArtistNamesAndMillisecondDuration() {
    val payload =
      """
      {
        "tracks": [
          {
            "id": "ann-id",
            "trackId": "ann-id",
            "title": "Annihilate (Spider-Man: Across the Spider-Verse) (Metro Boomin & Swae Lee, Lil Wayne, Offset)",
            "artistNames": ["Metro Boomin", "Swae Lee", "Lil Wayne", "Offset"],
            "duration": 231746,
            "playable": true
          },
          {
            "id": "call-id",
            "trackId": "call-id",
            "title": "Calling (Spider-Man: Across the Spider-Verse) (Metro Boomin & Swae Lee, NAV, feat. A Boogie Wit da Hoodie)",
            "artistNames": ["Metro Boomin", "Swae Lee", "NAV", "A Boogie Wit da Hoodie"],
            "duration": 219453,
            "playable": true
          }
        ]
      }
      """
        .trimIndent()

    val candidates =
      ExtraAudioSources.monochromeTracks(payload).map {
        TrackMatcher.MatchCandidate(it.id, it.title, it.artist, it.duration)
      }
    assertEquals(2, candidates.size)
    assertEquals(219, candidates[1].durationSec)

    val matched =
      TrackMatcher.selectBestMatch(
        candidates = candidates,
        title = "Calling (Spider-Man: Across the Spider-Verse) (feat. A Boogie wit da Hoodie)",
        artist = "Metro Boomin, Swae Lee, NAV",
        durationMs = 220_000L,
      )
    assertEquals("call-id", matched)
  }
}
