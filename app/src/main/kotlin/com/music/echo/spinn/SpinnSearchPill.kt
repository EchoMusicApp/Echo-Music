package echo.music.iad1tya.spinn

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.constants.SpinnUserNameKey
import echo.music.iad1tya.utils.rememberPreference

/** The Google-style search pill shown at the top of Home and Library. */
@Composable
fun SpinnSearchPill(
  onSearch: () -> Unit,
  onHistory: (() -> Unit)?,
  onProfile: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val userName by rememberPreference(SpinnUserNameKey, defaultValue = "")
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      modifier
        .fillMaxWidth()
        .height(50.dp)
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .clickable(onClick = onSearch)
        .padding(start = 16.dp, end = 6.dp),
  ) {
    Icon(
      imageVector = Icons.Rounded.Search,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = "Search songs, artists",
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f).padding(start = 12.dp),
    )
    if (onHistory != null) {
      IconButton(onClick = onHistory) {
        Icon(
          imageVector = Icons.Rounded.History,
          contentDescription = "History",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    Box(
      contentAlignment = Alignment.Center,
      modifier =
        Modifier.size(38.dp)
          .clip(CircleShape)
          .background(MaterialTheme.colorScheme.primary)
          .clickable(onClick = onProfile),
    ) {
      Text(
        text = userName.trim().take(1).uppercase().ifEmpty { "S" },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onPrimary,
      )
    }
  }
}
