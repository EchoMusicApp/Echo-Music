package echo.music.iad1tya.lansync

import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackHandoffTest {
  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun cancellingReplacementBeforeItStartsStillWaitsForEarlierCleanup() = runTest {
    val allowRestore = CompletableDeferred<Unit>()
    var restored = false
    val earlier = launch {
      try {
        awaitCancellation()
      } finally {
        withContext(NonCancellable) {
          allowRestore.await()
          restored = true
        }
      }
    }
    runCurrent()
    earlier.cancel()
    var cancelledBlockRan = false
    val middle = launchAfterHandoffCleanup(EmptyCoroutineContext, earlier) {
      cancelledBlockRan = true
    }
    middle.cancel()
    var lastBlockRan = false
    val last = launchAfterHandoffCleanup(EmptyCoroutineContext, middle) {
      assertTrue(restored)
      lastBlockRan = true
    }

    try {
      runCurrent()
      assertFalse(lastBlockRan)
      assertFalse(middle.isCompleted)
    } finally {
      allowRestore.complete(Unit)
    }
    last.join()
    assertFalse(cancelledBlockRan)
    assertTrue(lastBlockRan)
  }

  @Test
  fun cancellingBeforeWriteDisallowsLateDelivery() {
    val delivery = PeerRequestDelivery()

    assertTrue(delivery.cancelBeforeWrite())
    assertFalse(delivery.beginWrite())
    assertTrue(delivery.cancelBeforeWrite())
    assertFalse(delivery.mayHaveReachedPeer)
  }

  @Test
  fun cancellingAfterWriteKeepsDeliveryUncertain() {
    val delivery = PeerRequestDelivery()

    assertTrue(delivery.beginWrite())
    assertFalse(delivery.cancelBeforeWrite())
    assertTrue(delivery.mayHaveReachedPeer)
  }

  @Test
  fun unpairAfterReceiverStartsLeavesSourcePaused() = runTest {
    var sourcePlaying = true
    val receiverStarted = CompletableDeferred<Unit>()
    val handoff = launch {
      sendHandoffAfterPause({ sourcePlaying = false }) {
        assertFalse("The source must pause before the receiver starts", sourcePlaying)
        receiverStarted.complete(Unit)
        awaitCancellation()
      }
    }

    receiverStarted.await()
    handoff.cancelAndJoin()

    assertFalse("Cancelling the handoff must leave the source paused", sourcePlaying)
  }
}
