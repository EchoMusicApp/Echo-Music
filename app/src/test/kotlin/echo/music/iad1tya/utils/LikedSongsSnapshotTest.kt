package echo.music.iad1tya.utils

import echo.music.iad1tya.db.entities.SongEntity
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LikedSongsSnapshotTest {
  private val capturedAt = LocalDateTime.of(2026, 12, 1, 12, 0)
  private val capturedAtMillis = capturedAt.toInstant(ZoneOffset.UTC).toEpochMilli()
  private val localLike =
    SongEntity(id = "local-like", title = "Song", liked = true, likedDate = capturedAt.minusDays(1))

  @Test
  fun emptyResponseDoesNotConfirmOldLocalLikes() {
    assertNull(
      LikedSongsSnapshot.capture(emptySet(), capturedAtMillis, capturedAt, hasLocalLikes = true),
    )
    val laterSnapshot =
      requireNotNull(
        LikedSongsSnapshot.capture(setOf("another-like"), capturedAtMillis, capturedAt, true),
      )
    assertFalse(laterSnapshot.confirms(localLike))
  }

  @Test
  fun onlyPreviouslySeenLikesCanBeCleared() {
    val previousSnapshot =
      requireNotNull(LikedSongsSnapshot.capture(setOf(localLike.id), capturedAtMillis, capturedAt, true))
    assertTrue(previousSnapshot.confirms(localLike))
    assertFalse(
      previousSnapshot.confirms(localLike.copy(likedDate = capturedAt.plusNanos(1_000_000))),
    )
    assertFalse(previousSnapshot.confirms(localLike.copy(likedDate = null)))
  }

  @Test
  fun remoteImportPreservesLocalChangesMadeDuringFetch() {
    val snapshot =
      requireNotNull(LikedSongsSnapshot.capture(setOf(localLike.id), capturedAtMillis, capturedAt, true))
    val unliked = localLike.copy(liked = false, likedDate = null)
    assertFalse(snapshot.canImport(unliked, likedAtStart = true))
    assertTrue(snapshot.canImport(unliked, likedAtStart = false))
    assertFalse(
      snapshot.canImport(
        unliked.copy(likedEditTimeMs = capturedAtMillis + 1000L),
        likedAtStart = false,
      ),
    )
    assertFalse(snapshot.canImport(localLike.copy(likedDate = capturedAt.plusSeconds(1)), true))
    assertFalse(snapshot.canImport(localLike.copy(isLocal = true), false))
  }

  @Test
  fun utcEditTimeProtectsNewLikeEvenWhenWallTimeWentBack() {
    val snapshot =
      requireNotNull(LikedSongsSnapshot.capture(setOf(localLike.id), capturedAtMillis, capturedAt, true))
    val newerLike =
      localLike.copy(
        likedDate = capturedAt.minusHours(4),
        likedEditTimeMs = capturedAtMillis + 1000L,
      )
    assertFalse(snapshot.canImport(newerLike, likedAtStart = false))
    assertFalse(snapshot.confirms(newerLike))
  }

  @Test
  fun acknowledgedWriteOnlyConfirmsTheSameLocalLike() {
    val edited = localLike.copy(likedEditTimeMs = capturedAtMillis - 1000L)
    val key = edited.likeWriteKey()
    assertEquals(key, edited.copy(likedDate = capturedAt.minusHours(3)).likeWriteKey())
    assertNotEquals(
      key,
      edited.copy(likedEditTimeMs = capturedAtMillis + 1000L).likeWriteKey(),
    )
    assertNull(edited.copy(liked = false).likeWriteKey())
  }

  @Test
  fun queuedUnlikeSurvivesRemoteImportWithoutOverwritingNewerEdit() {
    val unlike = localLike.copy(liked = false, likedDate = null, likedEditTimeMs = capturedAtMillis)
    val reimported = unlike.copy(liked = true, likedDate = capturedAt.plusSeconds(1))

    assertTrue(reimported.wasReimportedAfter(unlike))
    assertFalse(reimported.copy(likedEditTimeMs = capturedAtMillis + 1000L).wasReimportedAfter(unlike))
    assertFalse(unlike.wasReimportedAfter(unlike))
    assertFalse(localLike.wasReimportedAfter(unlike.copy(likedEditTimeMs = null)))
  }
}
