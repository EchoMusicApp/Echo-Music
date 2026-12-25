package echo.music.iad1tya.playback

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A download's failed metadata lookup is not taken as done: the song's next stream request looks
 * again, even while its stream URL is cached, so it does not stay "Unknown 0:00".
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MetadataLookupsTest {
  private var clock = 0L
  private val lookups = MetadataLookups(retryAfterMs = RETRY_AFTER_MS, now = { clock })

  @Test
  fun aSongThatWasNeverLookedUpIsNotDue() {
    assertFalse(lookups.isDue("v1"))
  }

  @Test
  fun aFailedLookupIsDueAgainOnceItsWaitIsOver() = runTest {
    lookups.launch(this, "v1") { false }
    advanceUntilIdle()

    assertFalse(lookups.isDue("v1"))
    clock += RETRY_AFTER_MS - 1
    assertFalse(lookups.isDue("v1"))
    clock += 1
    assertTrue(lookups.isDue("v1"))
  }

  @Test
  fun aSuccessfulLookupIsNeverDue() = runTest {
    lookups.launch(this, "v1") { true }
    advanceUntilIdle()

    clock += RETRY_AFTER_MS * 10
    assertFalse(lookups.isDue("v1"))
  }

  @Test
  fun aRetryThatSucceedsEndsTheRetries() = runTest {
    lookups.launch(this, "v1") { false }
    advanceUntilIdle()
    clock += RETRY_AFTER_MS

    lookups.launch(this, "v1") { true }
    advanceUntilIdle()

    clock += RETRY_AFTER_MS
    assertFalse(lookups.isDue("v1"))
  }

  @Test
  fun aRetryThatFailsAgainWaitsAgain() = runTest {
    lookups.launch(this, "v1") { false }
    advanceUntilIdle()
    clock += RETRY_AFTER_MS

    lookups.launch(this, "v1") { false }
    advanceUntilIdle()

    assertFalse(lookups.isDue("v1"))
    clock += RETRY_AFTER_MS
    assertTrue(lookups.isDue("v1"))
  }

  @Test
  fun aSongIsLookedUpOnceAtATime() = runTest {
    val answer = CompletableDeferred<Boolean>()
    var calls = 0

    lookups.launch(this, "v1") {
      calls++
      answer.await()
    }
    // Further stream requests while the lookup runs start no second one.
    lookups.launch(this, "v1") {
      calls++
      true
    }
    runCurrent()
    assertEquals(1, calls)

    answer.complete(false)
    advanceUntilIdle()
    clock += RETRY_AFTER_MS
    lookups.launch(this, "v1") {
      calls++
      true
    }
    advanceUntilIdle()

    assertEquals(2, calls)
    assertFalse(lookups.isDue("v1"))
  }

  @Test
  fun eachSongIsTrackedOnItsOwn() = runTest {
    lookups.launch(this, "failed") { false }
    lookups.launch(this, "found") { true }
    advanceUntilIdle()
    clock += RETRY_AFTER_MS

    assertTrue(lookups.isDue("failed"))
    assertFalse(lookups.isDue("found"))
  }

  @Test
  fun theDownloaderWaitsHalfAMinuteBetweenRetries() {
    assertEquals(30_000L, DownloadUtil.METADATA_RETRY_AFTER_MS)
  }

  private companion object {
    const val RETRY_AFTER_MS = 30_000L
  }
}
