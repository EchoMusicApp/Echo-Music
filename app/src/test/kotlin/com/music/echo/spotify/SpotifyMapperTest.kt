package com.music.echo.spotify

import echo.music.iad1tya.spotify.SpotifyMapper
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyMapperTest {

  @Test
  fun `isCandidateMatch rejects same-title track by unrelated artist`() {
    assertFalse(
      SpotifyMapper.isCandidateMatch(
        spotifyTitle = "52 Bars",
        spotifyArtist = "Karan Aujla",
        candidateTitle = "52 Bars",
        candidateArtist = "Other Artist",
      )
    )
    assertFalse(
      SpotifyMapper.isCandidateMatch(
        spotifyTitle = "Falling Apart",
        spotifyArtist = "Karan Aujla",
        candidateTitle = "Falling Apart",
        candidateArtist = "Imagine Dragons",
      )
    )
  }

  @Test
  fun `isCandidateMatch accepts matching title and artist including collaborations`() {
    assertTrue(
      SpotifyMapper.isCandidateMatch(
        spotifyTitle = "52 Bars",
        spotifyArtist = "Karan Aujla Ikky",
        candidateTitle = "52 Bars",
        candidateArtist = "Karan Aujla",
      )
    )
    assertTrue(
      SpotifyMapper.isCandidateMatch(
        spotifyTitle = "Falling Apart",
        spotifyArtist = "Karan Aujla",
        candidateTitle = "Falling Apart (Official Audio)",
        candidateArtist = "Karan Aujla",
      )
    )
  }

  @Test
  fun `matchScore is normalized between 0 and 1`() {
    val score =
      SpotifyMapper.matchScore(
        spotifyTitle = "52 Bars",
        spotifyArtist = "Karan Aujla",
        spotifyDurationMs = 214_000,
        candidateTitle = "52 Bars",
        candidateArtist = "Karan Aujla",
        candidateDurationSec = 214,
      )
    assertTrue("Expected score in [0.80, 1.0], got $score", score in 0.80..1.0)
  }
}
