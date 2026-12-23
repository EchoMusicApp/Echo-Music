package echo.music.iad1tya.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.R
import echo.music.iad1tya.ui.theme.CyberpunkTextStyles
import echo.music.iad1tya.ui.theme.NothingTextStyles
import echo.music.iad1tya.ui.theme.cyberpunk
import echo.music.iad1tya.ui.theme.isCyberpunkTheme
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing

@Composable
fun NavigationTitle(
  title: String,
  modifier: Modifier = Modifier,
  label: String? = null,
  thumbnail: (@Composable () -> Unit)? = null,
  onClick: (() -> Unit)? = null,
  onPlayAllClick: (() -> Unit)? = null,
) {
  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  val isCyberpunk = MaterialTheme.isCyberpunkTheme
  val cyber = MaterialTheme.cyberpunk
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    modifier =
      modifier
        .fillMaxWidth()
        .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
        .clickable(enabled = onClick != null) { onClick?.invoke() }
        .padding(horizontal = if (isNothing || isCyberpunk) 16.dp else 12.dp, vertical = 12.dp),
  ) {
    thumbnail?.invoke()

    Column(verticalArrangement = Arrangement.Center, modifier = Modifier.weight(1f)) {
      label?.let { label ->
        Text(
          text = if (isNothing || isCyberpunk) label.uppercase() else label,
          style =
            when {
              isCyberpunk -> CyberpunkTextStyles.monoBadge
              isNothing -> NothingTextStyles.monoBadge
              else -> MaterialTheme.typography.labelMedium
            },
          color =
            when {
              isCyberpunk -> cyber.accentCyan
              isNothing -> tokens.textSecondary
              else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
          overflow = TextOverflow.Ellipsis,
          maxLines = 1,
        )
      }

      if (isCyberpunk) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "// ${title.uppercase()}",
            style = CyberpunkTextStyles.screenTitle,
            color = cyber.textPrimary,
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
          )
          Box(modifier = Modifier.weight(1f)) {
            CyberpunkDivider(color = cyber.border)
          }
        }
      } else if (isNothing) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = title.uppercase(),
            style = NothingTextStyles.screenTitle,
            color = tokens.textPrimary,
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
          )
          Box(modifier = Modifier.weight(1f)) {
            NothingDottedDivider(color = tokens.border)
          }
        }
      } else {
        Text(
          text = title,
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          overflow = TextOverflow.Ellipsis,
          maxLines = 1,
        )
      }
    }

    // A round play button instead of a "Play all" pill on every section: the titles stay light.
    onPlayAllClick?.let { playAllClick ->
      if (isNothing) {
        Surface(
          onClick = playAllClick,
          shape = CircleShape,
          color = tokens.surface2,
          contentColor = tokens.textPrimary,
          border = BorderStroke(1.dp, tokens.border),
          tonalElevation = 0.dp,
          shadowElevation = 0.dp,
          modifier = Modifier.size(36.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              painter = painterResource(R.drawable.play),
              contentDescription = stringResource(R.string.play_all),
              modifier = Modifier.size(18.dp),
            )
          }
        }
      } else {
        androidx.compose.material3.FilledIconButton(
          onClick = playAllClick,
          colors =
            androidx.compose.material3.IconButtonDefaults.filledIconButtonColors(
              containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
              contentColor = MaterialTheme.colorScheme.onSurface,
            ),
          modifier = Modifier.size(36.dp),
        ) {
          Icon(
            painter = painterResource(R.drawable.play),
            contentDescription = stringResource(R.string.play_all),
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }

    if (onClick != null) {
      Icon(
        painter = painterResource(R.drawable.arrow_forward),
        contentDescription = null,
        tint = if (isNothing) tokens.textSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
