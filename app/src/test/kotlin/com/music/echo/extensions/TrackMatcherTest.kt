package com.music.echo.extensions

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
}
