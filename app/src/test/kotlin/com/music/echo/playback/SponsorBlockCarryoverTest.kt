package echo.music.iad1tya.playback

import echo.music.iad1tya.models.SponsorBlockSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SponsorBlockCarryoverTest {

  private fun introSegment(startSec: Float = 0f, endSec: Float = 40f) =
    SponsorBlockSegment(
      segment = listOf(startSec, endSec),
      UUID = "seg-1",
      category = "intro",
      actionType = "skip",
      locked = 0,
      votes = 10,
      description = "",
    )

  @Test
  fun ignoresSegmentsBelongingToPreviousTrackDuringTransition() {
    val staleTrackASegments =
      TrackSponsorBlockSegments(videoId = "track_a", segments = listOf(introSegment(0f, 40f)))

    val target =
      findSponsorBlockSkipTargetMs(
        trackSegments = staleTrackASegments,
        currentMediaId = "track_b",
        currentPositionMs = 200L,
      )

    assertNull("Segments from track_a must not seek track_b", target)
  }

  @Test
  fun ignoresClearedOrNullTrackIdSegments() {
    val cleared = TrackSponsorBlockSegments(videoId = null, segments = listOf(introSegment(0f, 40f)))

    assertNull(
      findSponsorBlockSkipTargetMs(
        trackSegments = cleared,
        currentMediaId = "track_b",
        currentPositionMs = 200L,
      ),
    )
  }

  @Test
  fun skipsMatchingTrackSegmentOnlyInsideBounds() {
    val trackBSegments =
      TrackSponsorBlockSegments(videoId = "track_b", segments = listOf(introSegment(5f, 25f)))

    assertNull(
      findSponsorBlockSkipTargetMs(
        trackSegments = trackBSegments,
        currentMediaId = "track_b",
        currentPositionMs = 2000L,
      ),
    )

    assertEquals(
      25000L,
      findSponsorBlockSkipTargetMs(
        trackSegments = trackBSegments,
        currentMediaId = "track_b",
        currentPositionMs = 10000L,
      ),
    )

    assertNull(
      findSponsorBlockSkipTargetMs(
        trackSegments = trackBSegments,
        currentMediaId = "track_b",
        currentPositionMs = 26000L,
      ),
    )
  }

  @Test
  fun transitionRetainsSegmentsForRepeatedTrackAndClearsForDifferentTrack() {
    val trackASegments =
      TrackSponsorBlockSegments(videoId = "track_a", segments = listOf(introSegment(0f, 30f)))

    assertEquals(
      trackASegments,
      resolveSponsorBlockSegmentsForTransition(trackASegments, nextMediaId = "track_a"),
    )

    val clearedOnDifferentTrack =
      resolveSponsorBlockSegmentsForTransition(trackASegments, nextMediaId = "track_b")
    assertNull(clearedOnDifferentTrack.videoId)
    assertEquals(emptyList<SponsorBlockSegment>(), clearedOnDifferentTrack.segments)

    val clearedOnNullTrack =
      resolveSponsorBlockSegmentsForTransition(trackASegments, nextMediaId = null)
    assertNull(clearedOnNullTrack.videoId)
    assertEquals(emptyList<SponsorBlockSegment>(), clearedOnNullTrack.segments)
  }
}
