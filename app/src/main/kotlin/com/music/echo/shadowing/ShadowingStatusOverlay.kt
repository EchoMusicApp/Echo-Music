package echo.music.iad1tya.shadowing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Compact inline status banner rendered ONLY inside the Shadowing Practice sheet so it never
 * overlaps or blocks Echo Music's main Player controls.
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
    enter = fadeIn(),
    exit = fadeOut(),
    modifier = modifier.fillMaxWidth(),
  ) {
    val label = statusText.orEmpty()
    val scheme = MaterialTheme.colorScheme
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .padding(top = 8.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(scheme.surfaceContainerHighest.copy(alpha = 0.85f))
          .padding(start = 12.dp, end = if (isDeepFetching) 12.dp else 0.dp, top = 2.dp, bottom = 2.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (isDeepFetching || label.startsWith("Preloading") || label.startsWith("Loading")) {
        CircularProgressIndicator(
          modifier = Modifier.size(12.dp),
          strokeWidth = 1.6.dp,
          color = scheme.primary,
        )
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = scheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
      )
      // Header pill holds the single Cancel action during Deep Fetch so controls aren't duplicated
      if (!isDeepFetching) {
        IconButton(
          onClick = { ShadowingSessionManager.clearBackgroundStatus() },
          modifier = Modifier.size(48.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = "Dismiss status banner",
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }
  }
}
