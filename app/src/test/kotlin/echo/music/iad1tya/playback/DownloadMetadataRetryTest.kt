package echo.music.iad1tya.playback

import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The metadata lookup of a download is retried a few times, so a brief request failure does not
 * leave a downloaded song showing "Unknown 0:00".
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadMetadataRetryTest {

  @Test
  fun aFailedLookupIsRetriedUntilItSucceeds() = runTest {
    var calls = 0

    val result =
      DownloadUtil.retryOnFailure(attempts = 3, firstDelayMs = 2_000L) {
        calls++
        if (calls < 3) Result.failure(IOException("offline")) else Result.success("metadata")
      }

    assertEquals("metadata", result.getOrNull())
    assertEquals(3, calls)
    // 2 s before the second try, 4 s before the third.
    assertEquals(6_000L, currentTime)
  }

  @Test
  fun itGivesUpAfterTheLastAttemptWithTheLastError() = runTest {
    var calls = 0

    val result =
      DownloadUtil.retryOnFailure(attempts = 3, firstDelayMs = 2_000L) {
        calls++
        Result.failure<String>(IOException("offline $calls"))
      }

    assertTrue(result.isFailure)
    assertEquals("offline 3", result.exceptionOrNull()?.message)
    assertEquals(3, calls)
    assertEquals(6_000L, currentTime)
  }

  @Test
  fun anAnswerIsNotRetriedEvenWhenItIsEmpty() = runTest {
    var calls = 0

    val result =
      DownloadUtil.retryOnFailure(attempts = 3, firstDelayMs = 2_000L) {
        calls++
        Result.success(emptyList<String>())
      }

    assertEquals(emptyList<String>(), result.getOrNull())
    assertEquals(1, calls)
    assertEquals(0L, currentTime)
  }

  @Test
  fun theLookupIsBounded() {
    assertEquals(3, DownloadUtil.METADATA_LOOKUP_ATTEMPTS)
    assertEquals(2_000L, DownloadUtil.METADATA_RETRY_DELAY_MS)
  }
}
