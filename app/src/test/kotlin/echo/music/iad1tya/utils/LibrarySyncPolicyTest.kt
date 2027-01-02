package echo.music.iad1tya.utils

import com.music.echo.utils.LibrarySyncHistory
import com.music.echo.utils.likedDateAfterPass
import com.music.echo.utils.PendingLikeAction
import com.music.echo.utils.likedSongsPassCompleted
import com.music.echo.utils.pendingLikeAction
import com.music.echo.utils.LibrarySyncPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The library sync un-marks every stored entry a fetch did not return, so a fetch that is empty,
 * short, or stopped early has to be refused before it can empty a library that is still intact on
 * YouTube (#1208).
 */
class LibrarySyncPolicyTest {
  @Test
  fun aCompleteFetchThatKeepsMostOfTheLibraryMayRemove() {
    val decision = LibrarySyncPolicy.decide(fetched = 980, truncated = false, local = 1000, previousFetched = null)

    assertEquals(LibrarySyncPolicy.Decision.Allow, decision)
    assertTrue(LibrarySyncPolicy.mayRemove(decision))
  }

  @Test
  fun anEmptyFetchNeverRemoves() {
    val decision = LibrarySyncPolicy.decide(fetched = 0, truncated = false, local = 1000, previousFetched = 980)

    assertEquals(LibrarySyncPolicy.Decision.EmptyFetch, decision)
    assertFalse(LibrarySyncPolicy.mayRemove(decision))
  }

  @Test
  fun aFetchThatStoppedEarlyNeverRemoves() {
    val decision = LibrarySyncPolicy.decide(fetched = 300, truncated = true, local = 1000, previousFetched = 980)

    assertEquals(LibrarySyncPolicy.Decision.TruncatedFetch, decision)
    assertFalse(LibrarySyncPolicy.mayRemove(decision))
  }

  @Test
  fun aShortFetchNeedsASecondPassBeforeItRemoves() {
    val first = LibrarySyncPolicy.decide(fetched = 300, truncated = false, local = 1000, previousFetched = 980)
    assertEquals(LibrarySyncPolicy.Decision.NeedsConfirmation, first)
    assertFalse(LibrarySyncPolicy.mayRemove(first))

    val second = LibrarySyncPolicy.decide(fetched = 300, truncated = false, local = 1000, previousFetched = 300)
    assertEquals(LibrarySyncPolicy.Decision.Confirmed, second)
    assertTrue(LibrarySyncPolicy.mayRemove(second))
  }

  @Test
  fun aShortFetchThatKeepsShrinkingIsNotConfirmed() {
    val decision = LibrarySyncPolicy.decide(fetched = 200, truncated = false, local = 1000, previousFetched = 300)

    assertEquals(LibrarySyncPolicy.Decision.NeedsConfirmation, decision)
    assertFalse(LibrarySyncPolicy.mayRemove(decision))
  }

  @Test
  fun aSmallLibraryIsNotJudgedByFractions() {
    val decision = LibrarySyncPolicy.decide(fetched = 1, truncated = false, local = 3, previousFetched = 3)

    assertEquals(LibrarySyncPolicy.Decision.Allow, decision)
  }

  @Test
  fun aBulkPruneOnYouTubeLandsOnTheSecondPass() {
    val first = LibrarySyncPolicy.decide(fetched = 300, truncated = false, local = 1000, previousFetched = 1000)
    assertEquals(LibrarySyncPolicy.Decision.NeedsConfirmation, first)
    assertFalse(LibrarySyncPolicy.mayRemove(first))

    val second = LibrarySyncPolicy.decide(fetched = 300, truncated = false, local = 1000, previousFetched = 300)
    assertEquals(LibrarySyncPolicy.Decision.Confirmed, second)
    assertTrue(LibrarySyncPolicy.mayRemove(second))
  }

  @Test
  fun everyRefusalExplainsItself() {
    val refusals =
      listOf(
        LibrarySyncPolicy.Decision.EmptyFetch,
        LibrarySyncPolicy.Decision.TruncatedFetch,
        LibrarySyncPolicy.Decision.NeedsConfirmation,
      )

    for (decision in refusals) {
      val reason = LibrarySyncPolicy.reason(decision, fetched = 300, local = 1000)
      assertTrue(reason.contains("1000"))
      assertTrue(reason.contains("keeping"))
    }
  }

  @Test
  fun anEmptyFetchClearsTheConfirmationHistory() {
    val history = LibrarySyncHistory()
    val short = LibrarySyncPolicy.decide(300, false, 1000, history.previous("liked songs"))
    history.record("liked songs", short, 300)
    assertNotNull(history.previous("liked songs"))

    val empty = LibrarySyncPolicy.decide(0, false, 1000, history.previous("liked songs"))
    history.record("liked songs", empty, 0)
    assertNull(history.previous("liked songs"))

    val afterEmpty = LibrarySyncPolicy.decide(100, false, 1000, history.previous("liked songs"))
    assertEquals(LibrarySyncPolicy.Decision.NeedsConfirmation, afterEmpty)
    assertFalse(LibrarySyncPolicy.mayRemove(afterEmpty))
  }

  @Test
  fun aTruncatedFetchClearsTheConfirmationHistory() {
    val history = LibrarySyncHistory()
    val short = LibrarySyncPolicy.decide(300, false, 1000, history.previous("liked albums"))
    history.record("liked albums", short, 300)

    val truncated = LibrarySyncPolicy.decide(200, true, 1000, history.previous("liked albums"))
    history.record("liked albums", truncated, 200)
    assertNull(history.previous("liked albums"))

    val afterTruncated = LibrarySyncPolicy.decide(200, false, 1000, history.previous("liked albums"))
    assertEquals(LibrarySyncPolicy.Decision.NeedsConfirmation, afterTruncated)
  }

  @Test
  fun aConfirmedFetchIsRemembered() {
    val history = LibrarySyncHistory()
    val allowed = LibrarySyncPolicy.decide(980, false, 1000, history.previous("liked songs"))
    history.record("liked songs", allowed, 980)

    assertEquals(980, history.previous("liked songs") ?: 0)
  }

  @Test
  fun aRefusedPassStillUploadsALikeThatHasNotReachedYouTube() {
    assertEquals(
      PendingLikeAction.Upload,
      pendingLikeAction(pendingUpload = true, mayRemove = false),
    )
  }

  @Test
  fun aRefusedPassKeepsAnOldLikeInsteadOfRemovingIt() {
    assertEquals(
      PendingLikeAction.Keep,
      pendingLikeAction(pendingUpload = false, mayRemove = false),
    )
  }

  @Test
  fun aTrustedFetchRemovesAnOldLikeYouTubeNoLongerHas() {
    assertEquals(
      PendingLikeAction.Remove,
      pendingLikeAction(pendingUpload = false, mayRemove = true),
    )
  }

  @Test
  fun aRefusedPassThenAnAcceptedFetchKeepsTheLikeItCouldNotUpload() {
    // Pass 1: the fetch is refused, so nothing may be removed, and the upload of the like fails
    // because the phone is offline.
    val likedAt = 1_500L
    val previousWatermark = 1_000L
    val mayRemoveOnRefusedPass = false

    assertEquals(
      PendingLikeAction.Upload,
      pendingLikeAction(pendingUpload = likedAt > previousWatermark, mayRemove = mayRemoveOnRefusedPass),
    )

    // The watermark may not move, because the like never reached the account.
    val watermarkAfterRefusedPass =
      if (likedSongsPassCompleted(passTrusted = false, allLikesPushed = false)) 2_000L
      else previousWatermark
    assertEquals(previousWatermark, watermarkAfterRefusedPass)

    // Pass 2: a trusted, complete fetch that cannot contain the like, because it never uploaded.
    // It is still pending, so it is uploaded rather than removed.
    val stillPending = likedAt > watermarkAfterRefusedPass
    assertEquals(
      PendingLikeAction.Upload,
      pendingLikeAction(pendingUpload = stillPending, mayRemove = true),
    )

    // What the old code did instead: a refused pass reported every like pushed, the watermark moved
    // to 2_000, the like read as old, and the accepted fetch removed it locally.
    val watermarkIfRefusedPassMovedIt = 2_000L
    assertEquals(
      PendingLikeAction.Remove,
      pendingLikeAction(pendingUpload = likedAt > watermarkIfRefusedPassMovedIt, mayRemove = true),
    )
  }

  @Test
  fun onlyATrustedPassThatUploadedItsLikesMayMoveTheWatermark() {
    assertFalse(likedSongsPassCompleted(passTrusted = false, allLikesPushed = true))
    assertFalse(likedSongsPassCompleted(passTrusted = true, allLikesPushed = false))
    assertTrue(likedSongsPassCompleted(passTrusted = true, allLikesPushed = true))
  }

  @Test
  fun anEmptyLibraryOnBothSidesIsATrustedPass() {
    val decision = LibrarySyncPolicy.decide(0, false, 0, null)

    assertEquals(LibrarySyncPolicy.Decision.NothingStored, decision)
    assertTrue(LibrarySyncPolicy.mayRemove(decision))
    // Nothing to upload and nothing to remove, so the pass may move the watermark and the
    // auto-sync cooldown keeps working on an account with no liked songs.
    assertTrue(likedSongsPassCompleted(passTrusted = true, allLikesPushed = true))
  }

  @Test
  fun aRefusedPassDoesNotRestampLikedDates() {
    val stored = LocalDateTime.of(2026, 12, 1, 9, 0)
    val fetchStamp = LocalDateTime.of(2026, 12, 20, 9, 0)

    assertEquals(stored, likedDateAfterPass(stored, fetchStamp, passTrusted = false))
    assertEquals(fetchStamp, likedDateAfterPass(stored, fetchStamp, passTrusted = true))
  }

  @Test
  fun aLikeRemovedOnYouTubeAfterARefusedPassIsNotPutBack() {
    val storedLike = LocalDateTime.of(2026, 12, 1, 9, 0)
    val fetchStamp = LocalDateTime.of(2026, 12, 20, 9, 0)
    val watermark = storedLike.toEpochSecond(java.time.ZoneOffset.UTC) + 60L

    // A refused pass keeps the stored date, so the song still reads as an old like.
    val afterRefusedPass = likedDateAfterPass(storedLike, fetchStamp, passTrusted = false)
    val pendingAfterRefusedPass =
      afterRefusedPass!!.toEpochSecond(java.time.ZoneOffset.UTC) > watermark
    assertEquals(
      PendingLikeAction.Remove,
      pendingLikeAction(pendingUpload = pendingAfterRefusedPass, mayRemove = true),
    )

    // Restamping it, which is what a trusted pass does and what a refused pass used to do, would
    // make it look like a like made on the phone and upload it again.
    val afterRestamp = likedDateAfterPass(storedLike, fetchStamp, passTrusted = true)
    val pendingAfterRestamp = afterRestamp!!.toEpochSecond(java.time.ZoneOffset.UTC) > watermark
    assertEquals(
      PendingLikeAction.Upload,
      pendingLikeAction(pendingUpload = pendingAfterRestamp, mayRemove = true),
    )
  }

  @Test
  fun aSongFirstSeenOnARefusedPassIsStampedWithTheWatermark() {
    val fetchStamp = LocalDateTime.of(2027, 1, 2, 12, 0)
    val watermark = LocalDateTime.of(2027, 1, 1, 9, 0)

    val date =
      likedDateAfterPass(
        current = null,
        fetchOrderStamp = fetchStamp,
        passTrusted = false,
        watermark = watermark,
      )

    assertEquals(watermark, date)
  }

  @Test
  fun aSongFirstSeenOnATrustedPassTakesTheFetchOrderStamp() {
    val fetchStamp = LocalDateTime.of(2027, 1, 2, 12, 0)
    val watermark = LocalDateTime.of(2027, 1, 1, 9, 0)

    val date =
      likedDateAfterPass(
        current = null,
        fetchOrderStamp = fetchStamp,
        passTrusted = true,
        watermark = watermark,
      )

    assertEquals(fetchStamp, date)
  }

  @Test
  fun aStoredDateIsStillKeptOnARefusedPassWhenAWatermarkIsGiven() {
    val stored = LocalDateTime.of(2026, 12, 20, 8, 0)
    val fetchStamp = LocalDateTime.of(2027, 1, 2, 12, 0)
    val watermark = LocalDateTime.of(2027, 1, 1, 9, 0)

    assertEquals(
      stored,
      likedDateAfterPass(
        current = stored,
        fetchOrderStamp = fetchStamp,
        passTrusted = false,
        watermark = watermark,
      ),
    )
  }

  /**
   * The sequence he described: a refused pass sees a song, the user unlikes it on YouTube, and the
   * next accepted pass must remove the like rather than read the fresh date as a like made on the
   * phone and upload it back.
   */
  @Test
  fun aLikeSeenOnlyOnARefusedPassIsRemovedWhenYouTubeStopsReturningIt() {
    val fetchStamp = LocalDateTime.of(2027, 1, 2, 12, 0)
    val watermark = LocalDateTime.of(2027, 1, 1, 9, 0)
    val lastSync = watermark.toEpochSecond(ZoneOffset.UTC)

    val date =
      likedDateAfterPass(
        current = null,
        fetchOrderStamp = fetchStamp,
        passTrusted = false,
        watermark = watermark,
      )
    val pendingUpload = date!!.toEpochSecond(ZoneOffset.UTC) > lastSync

    assertFalse(pendingUpload)
    assertEquals(
      PendingLikeAction.Remove,
      pendingLikeAction(pendingUpload = pendingUpload, mayRemove = true),
    )
  }
}
