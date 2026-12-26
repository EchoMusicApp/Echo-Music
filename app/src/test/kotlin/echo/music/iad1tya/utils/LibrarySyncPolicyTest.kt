package echo.music.iad1tya.utils

import com.music.echo.utils.LibrarySyncPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
