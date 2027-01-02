package echo.music.iad1tya.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
  val cardShape = if (isCyberpunk) cyber.pillShape else RoundedCornerShape(18.dp)
  val badgeShape = RoundedCornerShape(11.dp)

  val isAccent = iconTint == MaterialTheme.colorScheme.primary
  val badgeBg =
    when {
      isCyberpunk -> cyber.accentCyan.copy(alpha = 0.14f)
      isNothing -> tokens.surface2
      isAccent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
      else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
    }
  val resolvedIconTint =
    when {
      isCyberpunk -> cyber.accentCyan
      isNothing -> if (isAccent) tokens.accentRed else tokens.textPrimary
      isAccent -> MaterialTheme.colorScheme.primary
      else -> MaterialTheme.colorScheme.onSurface
    }

  Surface(
    shape = cardShape,
    color =
      when {
        isCyberpunk -> cyber.surface1
        isNothing -> tokens.surface1
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f)
      },
    border =
      when {
        isCyberpunk -> BorderStroke(1.dp, cyber.glowBorder)
        isNothing -> BorderStroke(1.dp, tokens.border)
        else -> null
      },
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier =
      modifier
        .defaultMinSize(minHeight = 56.dp)
        .then(if (isCyberpunk) Modifier.cyberpunkNeonBorder(cardShape) else Modifier)
        .clip(cardShape)
        .clickable(onClick = onClick),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.fillMaxSize().padding(horizontal = 11.dp, vertical = 10.dp),
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(34.dp).clip(badgeShape).background(badgeBg),
      ) {
        Icon(
          painter = painterResource(id = icon),
          contentDescription = null,
          tint = resolvedIconTint,
          modifier = Modifier.size(18.dp),
        )
      }
      Spacer(modifier = Modifier.width(10.dp))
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
