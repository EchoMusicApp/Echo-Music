package echo.music.iad1tya.ui.component

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.ui.theme.cyberpunk
import echo.music.iad1tya.ui.theme.isCyberpunkTheme
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.ui.utils.scrollToOnHighlight

@Composable
fun Material3SettingsGroup(
  title: String? = null,
  compact: Boolean = false,
  scrollState: ScrollState? = null,
  items: List<Material3SettingsItem>,
) {
  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  val isCyberpunk = MaterialTheme.isCyberpunkTheme
  val cyber = MaterialTheme.cyberpunk
  Column(modifier = Modifier.fillMaxWidth()) {
    title?.let {
      if (isCyberpunk) {
        CyberpunkSectionHeader(
          title = it,
          modifier =
            Modifier.padding(
              bottom = if (compact) 6.dp else 10.dp,
              top = if (compact) 4.dp else 8.dp,
              start = 4.dp,
              end = 4.dp,
            ),
        )
      } else if (isNothing) {
        NothingSectionHeader(
          title = it,
          modifier =
            Modifier.padding(
              bottom = if (compact) 6.dp else 10.dp,
              top = if (compact) 4.dp else 8.dp,
              start = 4.dp,
              end = 4.dp,
            ),
        )
      } else {
        Text(
          text = it.uppercase(),
          style =
            MaterialTheme.typography.labelLarge.copy(
              fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            ),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier =
            Modifier.padding(
              bottom = if (compact) 4.dp else 8.dp,
              top = if (compact) 4.dp else 8.dp,
              start = 8.dp,
            ),
        )
      }
    }

    if (isCyberpunk) {
      Card(
        modifier = Modifier.fillMaxWidth().cyberpunkNeonBorder(cyber.cardShape).animateContentSize(),
        shape = cyber.cardShape,
        colors = CardDefaults.cardColors(containerColor = cyber.surface1),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          items.forEachIndexed { index, item ->
            Material3SettingsItemRow(item = item, compact = compact, scrollState = scrollState)
            if (index < items.lastIndex) {
              CyberpunkDivider(color = cyber.border, modifier = Modifier.padding(horizontal = 16.dp))
            }
          }
        }
      }
    } else if (isNothing) {
      Card(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(tokens.cardRadius),
        colors = CardDefaults.cardColors(containerColor = tokens.surface1),
        border = BorderStroke(tokens.borderWidth, tokens.border),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          items.forEachIndexed { index, item ->
            Material3SettingsItemRow(item = item, compact = compact, scrollState = scrollState)
            if (index < items.lastIndex) {
              NothingDottedDivider(
                color = tokens.border,
                modifier = Modifier.padding(horizontal = if (compact) 14.dp else 20.dp),
              )
            }
          }
        }
      }
    } else {
      Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEachIndexed { index, item ->
          val shape =
            when {
              items.size == 1 -> RoundedCornerShape(24.dp)
              index == 0 ->
                RoundedCornerShape(
                  topStart = 24.dp,
                  topEnd = 24.dp,
                  bottomStart = 4.dp,
                  bottomEnd = 4.dp,
                )
              index == items.size - 1 ->
                RoundedCornerShape(
                  topStart = 4.dp,
                  topEnd = 4.dp,
                  bottomStart = 24.dp,
                  bottomEnd = 24.dp,
                )
              else -> RoundedCornerShape(4.dp)
            }

          Card(
            modifier = Modifier.fillMaxWidth().animateContentSize(),
            shape = shape,
            colors =
              CardDefaults.cardColors(
                containerColor =
                  if (item.isHighlighted) MaterialTheme.colorScheme.surfaceVariant
                  else MaterialTheme.colorScheme.surfaceContainerHigh,
              ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
          ) {
            Material3SettingsItemRow(item = item, compact = compact, scrollState = scrollState)
          }
        }
      }
    }
  }
}

@Composable
private fun Material3SettingsItemRow(
  item: Material3SettingsItem,
  compact: Boolean = false,
  scrollState: ScrollState? = null,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clickable(
          enabled = item.enabled && item.onClick != null,
          onClick = { item.onClick?.invoke() },
        )
        .then(
          if (scrollState != null) Modifier.scrollToOnHighlight(scrollState, item.isHighlighted)
          else Modifier,
        )
        .padding(
          horizontal = if (compact) 14.dp else 20.dp,
          vertical = if (compact) 10.dp else 16.dp,
        ),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (item.customIcon != null) {
      Box(
        modifier =
          Modifier.size(if (compact) 34.dp else 40.dp)
            .clip(item.iconShape ?: RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
      ) {
        item.customIcon.invoke()
      }
      Spacer(modifier = Modifier.width(if (compact) 14.dp else 20.dp))
    } else
      item.icon?.let { icon ->
        Box(
          modifier =
            Modifier.size(if (compact) 34.dp else 40.dp)
              .clip(item.iconShape ?: RoundedCornerShape(12.dp)),
          contentAlignment = Alignment.Center,
        ) {
          if (item.showBadge) {
            BadgedBox(badge = { Badge(containerColor = MaterialTheme.colorScheme.error) }) {
              if (item.tintIcon) {
                Icon(
                  painter = icon,
                  contentDescription = null,
                  tint =
                    if (!item.enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    else if (item.isHighlighted) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                  modifier = Modifier.size(if (compact) 20.dp else 24.dp),
                )
              } else {
                Image(
                  painter = icon,
                  contentDescription = null,
                  modifier = Modifier.size(if (compact) 34.dp else 40.dp),
                  contentScale = ContentScale.Crop,
                )
              }
            }
          } else {
            if (item.tintIcon) {
              Icon(
                painter = icon,
                contentDescription = null,
                tint =
                  if (!item.enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                  else if (item.isHighlighted) MaterialTheme.colorScheme.onSurface
                  else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                modifier = Modifier.size(if (compact) 20.dp else 24.dp),
              )
            } else {
              Image(
                painter = icon,
                contentDescription = null,
                modifier = Modifier.size(if (compact) 34.dp else 40.dp),
                contentScale = ContentScale.Crop,
              )
            }
          }
        }

        Spacer(modifier = Modifier.width(if (compact) 12.dp else 16.dp))
      }

    Column(modifier = Modifier.weight(1f)) {
      ProvideTextStyle(
        MaterialTheme.typography.titleMedium.copy(
          color =
            if (!item.enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            else MaterialTheme.colorScheme.onSurface,
        ),
      ) {
        item.title()
      }

      item.description?.let { desc ->
        Spacer(modifier = Modifier.height(2.dp))
        ProvideTextStyle(
          MaterialTheme.typography.bodyMedium.copy(
            color =
              if (!item.enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
              else MaterialTheme.colorScheme.onSurfaceVariant,
          ),
        ) {
          desc()
        }
      }
    }

    item.trailingContent?.let { trailing ->
      Spacer(modifier = Modifier.width(8.dp))
      trailing()
    }
  }
}

data class Material3SettingsItem(
  val icon: Painter? = null,
  val customIcon: (@Composable () -> Unit)? = null,
  val title: @Composable () -> Unit,
  val description: (@Composable () -> Unit)? = null,
  val trailingContent: (@Composable () -> Unit)? = null,
  val showBadge: Boolean = false,
  val isHighlighted: Boolean = false,
  val tintIcon: Boolean = true,
  val iconShape: Shape? = null,
  val enabled: Boolean = true,
  val onClick: (() -> Unit)? = null,
)
