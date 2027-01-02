package echo.music.iad1tya.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class BottomSheetStateTest {
  private val clock = BroadcastFrameClock()
  private var frame = 0L

  private fun TestScope.frames(count: Int) {
    repeat(count) {
      runCurrent()
      frame += 16_000_000L
      clock.sendFrame(frame)
      runCurrent()
    }
  }

  private suspend fun open(scope: CoroutineScope): BottomSheetState {
    var anchor = collapsedAnchor
    val animatable = Animatable(0.dp, Dp.VectorConverter)
    animatable.updateBounds(0.dp, 800.dp)
    animatable.snapTo(140.dp)
    return BottomSheetState(
      draggableState = DraggableState {},
      coroutineScope = scope,
      animatable = animatable,
      anchor = { anchor },
      onAnchorChanged = { anchor = it },
      initialDismissedBound = 0.dp,
      initialExpandedBound = 800.dp,
      initialCollapsedBound = 140.dp,
    )
  }

  @Test
  fun aSongArrivingWhileThePlayerIsBeingDismissedBringsItBack() = runTest {
    val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + clock)
    val state = open(scope)
    assertFalse(state.isDismissedOrDismissing)

    state.dismiss()
    frames(4)
    assertTrue("still moving: ${state.value}", state.value > 0.dp && state.value < 140.dp)
    assertFalse(state.isDismissed)
    assertTrue(state.isDismissedOrDismissing)

    state.collapseSoft()
    frames(200)
    assertEquals(140.dp, state.value)
    assertFalse(state.isDismissedOrDismissing)
    scope.cancel()
  }

  @Test
  fun aDismissedPlayerStaysDismissed() = runTest {
    val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + clock)
    val state = open(scope)
    state.dismiss()
    frames(200)
    assertEquals(0.dp, state.value)
    assertTrue(state.isDismissed && state.isDismissedOrDismissing)
    scope.cancel()
  }

  @Test
  fun collapseSoftAndWaitReturnsAfterThePlayerIsCollapsed() = runTest {
    val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + clock)
    val state = open(scope)
    state.expandSoft()
    frames(200)
    assertEquals(800.dp, state.value)

    var completed = false
    val collapse = scope.launch {
      state.collapseSoftAndWait()
      completed = true
    }

    frames(4)
    assertFalse(completed)
    assertTrue(state.value > 140.dp)

    frames(200)
    collapse.join()
    assertTrue(completed)
    assertEquals(140.dp, state.value)
    scope.cancel()
  }
}
