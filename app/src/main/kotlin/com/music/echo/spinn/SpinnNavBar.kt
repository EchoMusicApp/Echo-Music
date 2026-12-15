package echo.music.iad1tya.spinn

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.ui.screens.Screens

/** The floating white pill with four icons; the current tab is filled with the accent colour. */
@Composable
fun SpinnNavPill(
  items: List<Screens>,
  currentRoute: String?,
  onItemClick: (Screens, Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    horizontalArrangement = Arrangement.SpaceEvenly,
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      modifier
        .padding(horizontal = 28.dp)
        .widthIn(max = 440.dp)
        .fillMaxWidth()
        .height(60.dp)
        .spinnCard(CircleShape, 16.dp),
  ) {
    items.forEach { screen ->
      val selected =
        currentRoute == screen.route || currentRoute?.startsWith("${screen.route}/") == true
      val label = if (screen == Screens.Settings) "Profile" else stringResource(screen.titleId)
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier.weight(1f)
            .fillMaxHeight()
            .clickable(
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              role = Role.Tab,
            ) {
              onItemClick(screen, selected)
            },
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier.size(width = 56.dp, height = 40.dp)
              .clip(CircleShape)
              .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else androidx.compose.ui.graphics.Color.Transparent,
              ),
        ) {
          Icon(
            imageVector =
              when (screen) {
                Screens.Search -> Icons.Rounded.Search
                Screens.Library -> Icons.Rounded.LibraryMusic
                Screens.Settings -> Icons.Rounded.Person
                else -> Icons.Rounded.Home
              },
            contentDescription = label,
            tint =
              if (selected) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(27.dp),
          )
        }
      }
    }
  }
}

/** The nav pill placed at the bottom of the app window. */
@Composable
fun SpinnNavBar(
  items: List<Screens>,
  currentRoute: String?,
  onItemClick: (Screens, Boolean) -> Unit,
  bottomPadding: Dp,
  modifier: Modifier = Modifier,
) {
  Box(contentAlignment = Alignment.Center, modifier = modifier) {
    SpinnNavPill(
      items,
      currentRoute,
      onItemClick,
      Modifier.align(Alignment.Center).padding(bottom = bottomPadding),
    )
  }
}
