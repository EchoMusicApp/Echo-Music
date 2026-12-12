package echo.music.iad1tya.ui.utils

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Window y (px) of the bottom edge of something pinned over the top of a settings list, such as a
 * live preview. When set, a highlighted row is centred in the space between that edge and the
 * bottom insets instead of at the middle of the screen. Null keeps the default behaviour.
 */
val LocalHighlightVisibleTop = compositionLocalOf<Float?> { null }

/**
 * Identity of the current highlight request. Pages that highlight rows on demand (for example a tap
 * on a live preview) provide a new value per request so the same row scrolls into view again.
 */
val LocalHighlightRequest = compositionLocalOf<Any?> { null }

@Composable
fun Modifier.scrollToOnHighlight(
  scrollState: ScrollState,
  isHighlighted: Boolean,
  delayMs: Long = 300L,
): Modifier {
  val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }

  val density = LocalDensity.current
  val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
  val visibleTop = LocalHighlightVisibleTop.current
  val bottomInsetPx =
    if (visibleTop != null) {
      LocalPlayerAwareWindowInsets.current.getBottom(density).toFloat()
    } else {
      0f
    }
  val request = LocalHighlightRequest.current

  // The target is worked out from the row's current position each time, so every new request and
  // every viewport change (rotation, window resize) scrolls to a fresh offset.
  LaunchedEffect(isHighlighted, request, screenHeightPx, visibleTop) {
    if (!isHighlighted) return@LaunchedEffect
    delay(delayMs) // Wait for layout/animations
    val row = coordinates[0]?.takeIf { it.isAttached } ?: return@LaunchedEffect

    val targetScreenY =
      if (visibleTop == null) {
        // By default the row is moved to roughly the middle of the screen.
        screenHeightPx / 2f
      } else {
        val visibleHeight = screenHeightPx - bottomInsetPx - visibleTop
        visibleTop + ((visibleHeight - row.size.height) / 2f).coerceAtLeast(0f)
      }
    val scrollDelta = row.positionInWindow().y - targetScreenY
    val newScroll = (scrollState.value + scrollDelta).roundToInt().coerceAtLeast(0)
    scrollState.animateScrollTo(newScroll)
  }

  return if (isHighlighted) {
    this.onGloballyPositioned { coordinates[0] = it }
  } else {
    this
  }
}
