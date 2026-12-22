package echo.music.iad1tya.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.innertube.models.YTItem
import echo.music.iad1tya.R
import echo.music.iad1tya.ui.theme.NothingRed
import echo.music.iad1tya.ui.theme.NothingTextStyles
import echo.music.iad1tya.ui.theme.cyberpunk
import echo.music.iad1tya.ui.theme.isCyberpunkTheme
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.ui.utils.resize

/** Compact tile for the shortcut grid at the top of Home: cover on the left, title on the right. */
@Composable
fun HomeShortcutTile(
  item: YTItem,
  isPinned: Boolean,
  isActive: Boolean,
  isPlaying: Boolean,
  modifier: Modifier = Modifier,
) {
  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  val isCyberpunk = MaterialTheme.isCyberpunkTheme
  val cyber = MaterialTheme.cyberpunk
  val tileShape =
    when {
      isCyberpunk -> cyber.cardShape
      isNothing -> RoundedCornerShape(16.dp)
      else -> RoundedCornerShape(8.dp)
    }
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    modifier =
      modifier
        .height(56.dp)
        .clip(tileShape)
        .background(
          when {
            isCyberpunk && isActive -> cyber.surface2
            isCyberpunk -> cyber.surface1
            isNothing && isActive -> tokens.surface2
            isNothing -> tokens.surface1
            isActive -> MaterialTheme.colorScheme.secondaryContainer
            else -> Color.Transparent
          },
        )
        .then(
          when {
            isCyberpunk ->
              Modifier.border(
                1.dp,
                if (isActive) cyber.accentCyan else cyber.border,
                tileShape,
              )
            isNothing ->
              Modifier.border(
                1.dp,
                if (isActive) tokens.textPrimary.copy(alpha = 0.55f) else tokens.border,
                tileShape,
              )
            else -> Modifier
          },
        ),
  ) {
    AsyncImage(
      model = item.thumbnail?.resize(226, 226),
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier =
        Modifier.size(56.dp)
          .clip(
            when {
              isCyberpunk -> androidx.compose.foundation.shape.CutCornerShape(topStart = 10.dp)
              isNothing -> RoundedCornerShape(14.dp)
              else -> RoundedCornerShape(8.dp)
            }
          )
          .background(
            when {
              isCyberpunk -> cyber.surface2
              isNothing -> tokens.surface2
              else -> MaterialTheme.colorScheme.surfaceVariant
            }
          ),
    )
    Text(
      text = item.title,
      style =
        if (isNothing || isCyberpunk) NothingTextStyles.trackTitle.copy(fontSize = 13.sp)
        else MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.Bold,
      color =
        when {
          isCyberpunk && isActive -> cyber.accentCyan
          isCyberpunk -> cyber.textPrimary
          isNothing -> tokens.textPrimary
          isActive -> MaterialTheme.colorScheme.onSecondaryContainer
          else -> MaterialTheme.colorScheme.onSurface
        },
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    Box(
      modifier = Modifier.fillMaxHeight().padding(end = 8.dp),
      contentAlignment = Alignment.Center,
    ) {
      when {
        isActive && isPlaying ->
          if (isNothing) {
            NothingDotEqualizer(
              isPlaying = true,
              columns = 3,
              rows = 4,
              dotSize = 2.5.dp,
              dotSpacing = 1.5.dp,
            )
          } else {
            Icon(
              painter = painterResource(R.drawable.volume_up),
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(16.dp),
            )
          }
        isPinned ->
          Icon(
            painter = painterResource(R.drawable.ic_push_pin),
            contentDescription = null,
            tint = if (isNothing) NothingRed else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
          )
      }
    }
  }
}
