package echo.music.iad1tya.lansync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Test

class PlaybackHandoffTest {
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
