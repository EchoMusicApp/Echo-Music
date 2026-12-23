package com.music.echo.playback

import androidx.media3.common.C
import echo.music.iad1tya.models.MediaMetadata
import echo.music.iad1tya.playback.CutoffDecision
import echo.music.iad1tya.playback.PlaybackCutoffGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackCutoffProtectionTest {

  @Test
  fun testCutoffGuardInterceptionDecision() {
    val guard = PlaybackCutoffGuard(thresholdMs = 3000L, maxRetriesPerTrack = 2)
    val mediaId = "track_123"
    guard.onTrackChanged(mediaId)

    val canonicalDurationSeconds = 210 // 210s = 210,000ms
    val canonicalDurationMs = canonicalDurationSeconds * 1000L

    // Case 1: Premature cutoff at 150,000ms (discrepancy = 60,000ms > 3000ms)
    val cutoffDecision =
      guard.verifyTrackCompletion(
        currentPositionMs = 150000L,
        canonicalDurationMs = canonicalDurationMs,
      )
    assertTrue(
      "Should be RecoverPrematureCutoff",
      cutoffDecision is CutoffDecision.RecoverPrematureCutoff,
    )
    val recovery = cutoffDecision as CutoffDecision.RecoverPrematureCutoff
    assertEquals(150000L, recovery.resumePositionMs)
    assertEquals(1, recovery.retryAttempt)

    // Case 2: Genuine end at 208,500ms (discrepancy = 1500ms <= 3000ms)
    val genuineDecision =
      guard.verifyTrackCompletion(
        currentPositionMs = 208500L,
        canonicalDurationMs = canonicalDurationMs,
      )
    assertEquals(CutoffDecision.AllowEnd, genuineDecision)
  }

  @Test
  fun testCanonicalDurationPrecedence() {
    val metadata =
      MediaMetadata(
        id = "test_song",
        title = "Test Song",
        artists = emptyList(),
        duration = 245, // 245 seconds
      )

    // When player decoder reports C.TIME_UNSET (-1), canonical metadata provides 245,000ms
    assertEquals(
      245000L,
      PlaybackCutoffGuard.computeEffectiveDuration(metadata.duration, C.TIME_UNSET),
    )

    // When player decoder reports truncated 15,000ms during initial buffer, canonical duration is
    // preserved
    assertEquals(245000L, PlaybackCutoffGuard.computeEffectiveDuration(metadata.duration, 15000L))

    // When metadata has duration 0 (e.g. live stream), player duration is used
    val liveMetadata = metadata.copy(duration = 0)
    assertEquals(
      180000L,
      PlaybackCutoffGuard.computeEffectiveDuration(liveMetadata.duration, 180000L),
    )

    // When the stream is genuinely longer than the catalog entry (metadata says 2:43, the audio is
    // 3:27), the real stream length is shown instead of the shorter metadata value.
    val shortMetadata = metadata.copy(duration = 163)
    assertEquals(
      207000L,
      PlaybackCutoffGuard.computeEffectiveDuration(shortMetadata.duration, 207000L),
    )
  }

  /**
   * The bar must show the length of what the player decoded once it knows it: the song's metadata
   * used to win over it, which is how a song showed another one's length (or the length of an edit
   * that is not playing) while its position ran on.
   */
  @Test
  fun testDisplayedDurationFollowsThePlayer() {
    val songSeconds = 245
    // The player reports the length of the item it decoded: that is what will be heard.
    assertEquals(200000L, PlaybackCutoffGuard.computeDisplayDuration(songSeconds, 200000L))
    // Nothing decoded yet: the song's own length fills in.
    assertEquals(245000L, PlaybackCutoffGuard.computeDisplayDuration(songSeconds, C.TIME_UNSET))
    assertEquals(245000L, PlaybackCutoffGuard.computeDisplayDuration(songSeconds, 0L))
    // A search item without a length (-1): the player's.
    assertEquals(180000L, PlaybackCutoffGuard.computeDisplayDuration(-1, 180000L))
    // A stream the player cannot measure (a FLAC without a sample count): the metadata's.
    assertEquals(245000L, PlaybackCutoffGuard.computeDisplayDuration(songSeconds, C.TIME_UNSET))
    // Neither known.
    assertEquals(0L, PlaybackCutoffGuard.computeDisplayDuration(0, C.TIME_UNSET))
  }
}
