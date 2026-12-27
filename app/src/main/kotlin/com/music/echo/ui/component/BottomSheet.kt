package echo.music.iad1tya.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.constants.NavigationBarAnimationSpec
import kotlin.math.pow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun BottomSheet(
  state: BottomSheetState,
  modifier: Modifier = Modifier,
  background: @Composable (BoxScope.() -> Unit) = {},
  onDismiss: (() -> Unit)? = null,
  collapsedContent: @Composable BoxScope.() -> Unit,
  isExpandable: Boolean = true,
  content: @Composable BoxScope.() -> Unit,
) {
  val density = LocalDensity.current

  Box(
    modifier =
      modifier
        .graphicsLayer {
          alpha = (1.4f * (state.progress.coerceAtLeast(0.1f) - 0.1f).pow(0.5f)).coerceIn(0f, 1f)
        }
        .fillMaxSize(),
    content = background,
  )
  Box(
    modifier =
      modifier
        .fillMaxSize()
        .graphicsLayer {
          val heightPx = if (size.height > 0f) size.height else state.expandedBound.toPx()
          val y = (heightPx - state.value.toPx()).coerceAtLeast(0f)
          translationY = y
        }
        .pointerInput(state, isExpandable) {
          if (!isExpandable) return@pointerInput
          val velocityTracker = VelocityTracker()

          detectVerticalDragGestures(
            onVerticalDrag = { change, dragAmount ->
              velocityTracker.addPointerInputChange(change)
              state.dispatchRawDelta(dragAmount)
            },
            onDragCancel = {
              velocityTracker.resetTracking()
              state.snapTo(state.collapsedBound)
            },
            onDragEnd = {
              val velocity = -velocityTracker.calculateVelocity().y
              velocityTracker.resetTracking()
              state.performFling(velocity, onDismiss)
            },
          )
        }
        .graphicsLayer {
          val cornerRadius = if (!state.isExpanded) 16.dp.toPx() else 0f
          shape = RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius)
          clip = true
        },
  ) {
    if (!state.isCollapsed && !state.isDismissed) {
      BackHandler(onBack = state::collapseSoft)
    }

    if (!state.isCollapsed) {
      BoxWithConstraints(
        modifier =
          Modifier.fillMaxSize().graphicsLayer {
            alpha = ((state.progress - 0.15f) * 4).coerceIn(0f, 1f)
          },
        content = content,
      )
    }

    if (!state.isExpanded && (onDismiss == null || !state.isDismissed)) {
      Box(
        modifier =
          Modifier.graphicsLayer { alpha = 1f - (state.progress * 4).coerceAtMost(1f) }
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              onClick = { if (isExpandable) state.expandSoft() },
            )
            .fillMaxWidth()
            .height(state.collapsedBound),
        content = collapsedContent,
      )
    }
  }
}

@Stable
class BottomSheetState(
  draggableState: DraggableState,
  private val coroutineScope: CoroutineScope,
  private val animatable: Animatable<Dp, AnimationVector1D>,
  private val anchor: () -> Int,
  private val onAnchorChanged: (Int) -> Unit,
  initialDismissedBound: Dp,
  initialExpandedBound: Dp,
  initialCollapsedBound: Dp,
) : DraggableState by draggableState {
  var dismissedBound: Dp by mutableStateOf(initialDismissedBound)
    internal set

  var expandedBound: Dp by mutableStateOf(initialExpandedBound)
    internal set

  var collapsedBound: Dp by mutableStateOf(initialCollapsedBound)
    internal set

  val value by animatable.asState()

  val isDismissed by derivedStateOf { value == dismissedBound }

  /** Dismissed, or on its way there: [isDismissed] is only true once the animation is over. */
  val isDismissedOrDismissing: Boolean
    get() = isDismissed || anchor() == dismissedAnchor

  val isCollapsed by derivedStateOf { value == collapsedBound }

  val isExpanded by derivedStateOf { value == expandedBound }

  val progress by derivedStateOf {
    val range = expandedBound - collapsedBound
    if (range <= 0.dp) 0f else 1f - (expandedBound - animatable.value) / range
  }

  fun collapse(animationSpec: AnimationSpec<Dp>) {
    onAnchorChanged(collapsedAnchor)
    coroutineScope.launch { animatable.animateTo(collapsedBound, animationSpec) }
  }

  fun expand(animationSpec: AnimationSpec<Dp>) {
    onAnchorChanged(expandedAnchor)
    coroutineScope.launch { animatable.animateTo(animatable.upperBound!!, animationSpec) }
  }

  private fun collapse() {
    collapse(SpringSpec())
  }

  private fun expand() {
    expand(SpringSpec())
  }

  fun collapseSoft() {
    collapse(spring(stiffness = Spring.StiffnessMediumLow))
  }

  suspend fun collapseSoftAndWait() {
    onAnchorChanged(collapsedAnchor)
    animatable.animateTo(collapsedBound, spring(stiffness = Spring.StiffnessMediumLow))
  }

  fun expandSoft() {
    expand(spring(stiffness = Spring.StiffnessMediumLow))
  }

  fun dismiss() {
    onAnchorChanged(dismissedAnchor)
    coroutineScope.launch { animatable.animateTo(animatable.lowerBound!!) }
  }

  suspend fun dismissAndWait() {
    onAnchorChanged(dismissedAnchor)
    animatable.animateTo(animatable.lowerBound!!)
  }

  fun snapTo(value: Dp) {
    coroutineScope.launch { animatable.snapTo(value) }
  }

  fun performFling(velocity: Float, onDismiss: (() -> Unit)?) {
    if (velocity > 250) {
      expand()
    } else if (velocity < -250) {
      if (value < collapsedBound && onDismiss != null) {
        dismiss()
        onDismiss.invoke()
      } else {
        collapse()
      }
    } else {
      val l0 = dismissedBound
      val l1 = (collapsedBound - dismissedBound) / 2
      val l2 = (expandedBound - collapsedBound) / 2
      val l3 = expandedBound

      when (value) {
        in l0..l1 -> {
          if (onDismiss != null) {
            dismiss()
            onDismiss.invoke()
          } else {
            collapse()
          }
        }
        in l1..l2 -> collapse()
        in l2..l3 -> expand()
        else -> Unit
      }
    }
  }

  val preUpPostDownNestedScrollConnection
    get() =
      object : NestedScrollConnection {
        var isTopReached = false

        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
          if (isExpanded && available.y < 0) {
            isTopReached = false
          }

          return if (isTopReached && available.y < 0 && source == NestedScrollSource.UserInput) {
            dispatchRawDelta(available.y)
            available
          } else {
            Offset.Zero
          }
        }

        override fun onPostScroll(
          consumed: Offset,
          available: Offset,
          source: NestedScrollSource,
        ): Offset {
          if (!isTopReached) {
            isTopReached = consumed.y == 0f && available.y > 0
          }

          return if (isTopReached && source == NestedScrollSource.UserInput) {
            dispatchRawDelta(available.y)
            available
          } else {
            Offset.Zero
          }
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
          return if (isTopReached) {
            val velocity = -available.y
            performFling(velocity, null)

            available
          } else {
            Velocity.Zero
          }
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
          isTopReached = false
          return Velocity.Zero
        }
      }
}

const val expandedAnchor = 2
const val collapsedAnchor = 1
const val dismissedAnchor = 0

@Composable
fun rememberBottomSheetState(
  dismissedBound: Dp,
  expandedBound: Dp,
  collapsedBound: Dp = dismissedBound,
  initialAnchor: Int = dismissedAnchor,
  collapsedBoundAnimationSpec: AnimationSpec<Dp> = NavigationBarAnimationSpec,
): BottomSheetState {
  val density = LocalDensity.current
  val coroutineScope = rememberCoroutineScope()

  var previousAnchor by rememberSaveable { mutableIntStateOf(initialAnchor) }
  val animatable = remember { Animatable(0.dp, Dp.VectorConverter) }

  val state =
    remember(coroutineScope) {
      animatable.updateBounds(dismissedBound.coerceAtMost(expandedBound), expandedBound)
      BottomSheetState(
        draggableState =
          DraggableState { delta ->
            coroutineScope.launch {
              animatable.snapTo(animatable.value - with(density) { delta.toDp() })
            }
          },
        anchor = { previousAnchor },
        onAnchorChanged = { previousAnchor = it },
        coroutineScope = coroutineScope,
        animatable = animatable,
        initialDismissedBound = dismissedBound,
        initialExpandedBound = expandedBound,
        initialCollapsedBound = collapsedBound,
      )
    }

  var hasInitializedBounds by remember { mutableStateOf(false) }
  var lastExpandedBound by remember { mutableStateOf(expandedBound) }

  LaunchedEffect(dismissedBound, expandedBound, collapsedBound) {
    val lowerBound = dismissedBound.coerceAtMost(expandedBound)
    val expandedBoundChanged = lastExpandedBound != expandedBound
    lastExpandedBound = expandedBound

    state.dismissedBound = lowerBound
    state.expandedBound = expandedBound
    state.collapsedBound = collapsedBound

    val targetValue =
      when (previousAnchor) {
        expandedAnchor -> expandedBound
        collapsedAnchor -> collapsedBound
        dismissedAnchor -> dismissedBound
        else -> error("Unknown BottomSheet anchor")
      }.coerceIn(lowerBound, expandedBound)

    animatable.updateBounds(lowerBound, expandedBound)
    if (!hasInitializedBounds || expandedBoundChanged) {
      hasInitializedBounds = true
      animatable.snapTo(targetValue)
    } else {
      animatable.animateTo(targetValue, collapsedBoundAnimationSpec)
    }
  }

  return state
}
