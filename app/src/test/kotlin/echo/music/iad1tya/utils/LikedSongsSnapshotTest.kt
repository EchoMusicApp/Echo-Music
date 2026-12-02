package echo.music.iad1tya.utils

import echo.music.iad1tya.db.entities.SongEntity
import java.time.LocalDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LikedSongsSnapshotTest {
  private val capturedAt = LocalDateTime.of(2026, 12, 1, 12, 0)
  private val localLike =
    SongEntity(id = "local-like", title = "Song", liked = true, likedDate = capturedAt.minusDays(1))

  @Test
  fun emptyResponseDoesNotConfirmOldLocalLikes() {
    assertNull(LikedSongsSnapshot.capture(emptySet(), capturedAt, hasLocalLikes = true))
    val laterSnapshot =
      requireNotNull(
        LikedSongsSnapshot.capture(setOf("another-like"), capturedAt.plusDays(1), true),
      )
    assertFalse(laterSnapshot.confirms(localLike))
  }

  @Test
  fun onlyPreviouslySeenLikesCanBeCleared() {
    val previousSnapshot =
      requireNotNull(LikedSongsSnapshot.capture(setOf(localLike.id), capturedAt, true))
    assertTrue(previousSnapshot.confirms(localLike))
    assertFalse(
      previousSnapshot.confirms(localLike.copy(likedDate = capturedAt.plusNanos(1_000_000))),
    )
    assertFalse(previousSnapshot.confirms(localLike.copy(likedDate = null)))
  }

  @Test
  fun remoteImportPreservesLocalChangesMadeDuringFetch() {
    val snapshot = requireNotNull(LikedSongsSnapshot.capture(setOf(localLike.id), capturedAt, true))
    val unliked = localLike.copy(liked = false, likedDate = null)
    assertFalse(snapshot.canImport(unliked, likedAtStart = true))
    assertTrue(snapshot.canImport(unliked, likedAtStart = false))
    assertFalse(
      snapshot.canImport(
        unliked.copy(likedEditedAt = capturedAt.plusSeconds(1)),
        likedAtStart = false,
      ),
    )
    assertFalse(snapshot.canImport(localLike.copy(likedDate = capturedAt.plusSeconds(1)), true))
    assertFalse(snapshot.canImport(localLike.copy(isLocal = true), false))
  }

  @Test
  fun acknowledgedWriteOnlyConfirmsTheSameLocalLike() {
    val acknowledged = setOf(requireNotNull(localLike.likeWriteKey()))
    assertTrue(localLike.likeWriteKey() in acknowledged)
    assertNotEquals(
      localLike.likeWriteKey(),
      localLike.copy(likedEditedAt = capturedAt.plusSeconds(1)).likeWriteKey(),
    )
    assertNull(localLike.copy(liked = false).likeWriteKey())
  }
}
