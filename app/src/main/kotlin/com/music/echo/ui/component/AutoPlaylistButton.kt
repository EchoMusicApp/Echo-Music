package echo.music.iad1tya.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.ui.theme.CyberpunkTextStyles
import echo.music.iad1tya.ui.theme.NothingTextStyles
import echo.music.iad1tya.ui.theme.cyberpunk
import echo.music.iad1tya.ui.theme.isCyberpunkTheme
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing

@Composable
fun AutoPlaylistButton(
  title: String,
  icon: Int,
  iconTint: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  val isCyberpunk = MaterialTheme.isCyberpunkTheme
  val cyber = MaterialTheme.cyberpunk
  val buttonShape = if (isCyberpunk) cyber.pillShape else CircleShape
  Surface(
    shape = buttonShape,
    color =
      when {
        isCyberpunk -> cyber.surface1
        isNothing -> tokens.surface1
        else -> MaterialTheme.colorScheme.surfaceContainer
      },
    border =
      BorderStroke(
        1.dp,
        when {
          isCyberpunk -> cyber.glowBorder
          isNothing -> tokens.border
          else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        },
      ),
    modifier =
      modifier
        .defaultMinSize(minHeight = 48.dp)
        .then(if (isCyberpunk) Modifier.cyberpunkNeonBorder(buttonShape) else Modifier)
        .clip(buttonShape)
        .clickable(onClick = onClick),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
      Icon(
        painter = painterResource(id = icon),
        contentDescription = null,
        tint = if (isCyberpunk) cyber.accentCyan else iconTint,
        modifier = Modifier.size(20.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = if (isNothing || isCyberpunk) title.uppercase() else title,
        style =
          when {
            isCyberpunk -> CyberpunkTextStyles.monoBadge
            isNothing -> NothingTextStyles.monoBadge
            else -> MaterialTheme.typography.bodyMedium
          },
        fontWeight = FontWeight.SemiBold,
        color =
          when {
            isCyberpunk -> cyber.textPrimary
            isNothing -> tokens.textPrimary
            else -> MaterialTheme.colorScheme.onSurface
          },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
    }
  }
}
