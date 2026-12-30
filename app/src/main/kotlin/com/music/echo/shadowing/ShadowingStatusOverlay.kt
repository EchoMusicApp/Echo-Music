package echo.music.iad1tya.shadowing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Compact floating bottom status pill showing what Shadowing Practice is doing in the background
 * (e.g. Deep Fetch progress with Cancel button, or preloading upcoming songs in queue).
 * Controlled by Settings → Shadowing Practice → Show bottom status overlay.
 */
@Composable
fun ShadowingStatusOverlay(
  modifier: Modifier = Modifier,
) {
  val enabled by ShadowingSessionManager.showStatusOverlayEnabled.collectAsState()
  val statusText by ShadowingSessionManager.backgroundStatusText.collectAsState()
  val isDeepFetching by ShadowingSessionManager.isDeepFetching.collectAsState()

  val visible = enabled && !statusText.isNullOrBlank()
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn() + slideInVertically { it / 2 },
    exit = fadeOut() + slideOutVertically { it / 2 },
    modifier = modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
  ) {
    val label = statusText.orEmpty()
    val scheme = MaterialTheme.colorScheme
    Row(
      modifier =
        Modifier.shadow(6.dp, CircleShape)
          .clip(CircleShape)
          .background(scheme.inverseSurface.copy(alpha = 0.94f))
          .padding(horizontal = 14.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      if (isDeepFetching || label.startsWith("Preloading") || label.startsWith("Loading")) {
        CircularProgressIndicator(
          modifier = Modifier.size(13.dp),
          strokeWidth = 1.8.dp,
          color = scheme.inversePrimary,
        )
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = scheme.inverseOnSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false),
      )
      if (isDeepFetching) {
        Text(
          text = "Cancel",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
          color = scheme.inversePrimary,
          modifier =
            Modifier.clip(CircleShape)
              .clickable { ShadowingSessionManager.cancelDeepFetch() }
              .padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
    }
  }
}
