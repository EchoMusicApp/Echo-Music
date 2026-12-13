package echo.music.iad1tya.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.music.innertube.utils.parseCookieString
import echo.music.iad1tya.BuildConfig
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.AccountEmailKey
import echo.music.iad1tya.constants.AudioQuality
import echo.music.iad1tya.constants.AudioQualityKey
import echo.music.iad1tya.constants.InnerTubeCookieKey
import echo.music.iad1tya.constants.UseLoginForBrowse
import echo.music.iad1tya.constants.YtmSyncKey
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.utils.rememberEnumPreference
import echo.music.iad1tya.utils.rememberPreference
import echo.music.iad1tya.viewmodels.HomeViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingDialoge(
  onDismissRequest: () -> Unit,
  onNavigate: (String) -> Unit,
  homeViewModel: HomeViewModel,
) {
  val uriHandler = LocalUriHandler.current
  val (audioQuality) = rememberEnumPreference(AudioQualityKey, defaultValue = AudioQuality.OPUS)
  val (innerTubeCookie, _) = rememberPreference(InnerTubeCookieKey, "")
  val isLoggedIn =
    remember(innerTubeCookie) {
      innerTubeCookie.isNotEmpty() && "SAPISID" in parseCookieString(innerTubeCookie)
    }

  val (accountEmail, _) = rememberPreference(AccountEmailKey, "")
  val accountName by homeViewModel.accountName.collectAsState()
  val accountImageUrl by homeViewModel.accountImageUrl.collectAsState()

  val (useLoginForBrowse, onUseLoginForBrowseChange) = rememberPreference(UseLoginForBrowse, true)
  val (ytmSync, onYtmSyncChange) = rememberPreference(YtmSyncKey, true)

  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  ModalBottomSheet(
    onDismissRequest = onDismissRequest,
    sheetState = sheetState,
    dragHandle = { BottomSheetDefaults.DragHandle() },
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    val primaryColor = MaterialTheme.colorScheme.onSurface
    val onSecondaryColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
      modifier =
        Modifier.fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(bottom = 32.dp, start = 16.dp, end = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {

      // Spinn tools
      Material3SettingsGroup(
        title = "Spinn Tools",
        compact = true,
        items =
          echo.music.iad1tya.spinn.SpinnTool.entries.map { tool ->
            Material3SettingsItem(
              title = { Text(tool.title) },
              icon = androidx.compose.ui.graphics.vector.rememberVectorPainter(tool.icon),
              onClick = {
                onDismissRequest()
                onNavigate(tool.route)
              },
            )
          },
      )

      // Account Group
      Material3SettingsGroup(
        title = "Account",
        compact = true,
        items =
          buildList {
            add(
              Material3SettingsItem(
                title = { Text(if (isLoggedIn) accountName else "Anonymous") },
                description = {
                  Text(if (isLoggedIn) accountEmail.ifEmpty { "Logged In" } else "Not Logged In")
                },
                icon = painterResource(R.drawable.account),
                trailingContent =
                  if (isLoggedIn && !accountImageUrl.isNullOrBlank()) {
                    {
                      AsyncImage(
                        model = accountImageUrl,
                        contentDescription = "Profile Photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(40.dp).clip(CircleShape),
                      )
                    }
                  } else null,
                onClick = {
                  onDismissRequest()
                  if (isLoggedIn) onNavigate("settings/account") else onNavigate("login")
                },
              ),
            )
            add(
              Material3SettingsItem(
                title = { Text("Extensions") },
                description = { Text("Manage third-party content plugins") },
                icon =
                  androidx.compose.ui.res.painterResource(echo.music.iad1tya.R.drawable.extension),
                onClick = {
                  onDismissRequest()
                  onNavigate("settings/extensions")
                },
              ),
            )
            add(
              Material3SettingsItem(
                title = {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Spinn Wrapped")
                    Spacer(Modifier.width(8.dp))
                    Surface(
                      color = MaterialTheme.colorScheme.primaryContainer,
                      shape = RoundedCornerShape(6.dp),
                    ) {
                      Text(
                        text = "2026",
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        style =
                          MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                          ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                      )
                    }
                  }
                },
                description = { Text("Your year in sound & personal music recap") },
                icon = painterResource(R.drawable.ic_echo_wrapped),
                onClick = {
                  onDismissRequest()
                  onNavigate("wrapped")
                },
              ),
            )
          },
      )

      if (isLoggedIn) {
        Material3SettingsGroup(
          title = "Preferences",
          compact = true,
          items =
            listOf(
              Material3SettingsItem(
                title = { Text("Use Account for Browsing") },
                icon = painterResource(R.drawable.add_circle),
                trailingContent = {
                  Switch(
                    checked = useLoginForBrowse,
                    onCheckedChange = {
                      com.music.innertube.YouTube.useLoginForBrowse = it
                      onUseLoginForBrowseChange(it)
                    },
                    modifier = Modifier.scale(0.8f),
                    colors =
                      SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.surface,
                        checkedTrackColor = MaterialTheme.colorScheme.onSurface,
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                      ),
                  )
                },
                onClick = {
                  val newVal = !useLoginForBrowse
                  com.music.innertube.YouTube.useLoginForBrowse = newVal
                  onUseLoginForBrowseChange(newVal)
                },
              ),
              Material3SettingsItem(
                title = { Text("YouTube Music Sync") },
                icon = painterResource(R.drawable.cached),
                trailingContent = {
                  Switch(
                    checked = ytmSync,
                    onCheckedChange = onYtmSyncChange,
                    modifier = Modifier.scale(0.8f),
                    colors =
                      SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.surface,
                        checkedTrackColor = MaterialTheme.colorScheme.onSurface,
                        uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                      ),
                  )
                },
                onClick = { onYtmSyncChange(!ytmSync) },
              ),
            ),
        )
      }

      Material3SettingsGroup(
        title = "App",
        compact = true,
        items =
          listOf(
            Material3SettingsItem(
              title = { Text(androidx.compose.ui.res.stringResource(R.string.settings)) },
              description = {
                Text(androidx.compose.ui.res.stringResource(R.string.setting_desc_settings_main))
              },
              icon = painterResource(R.drawable.settings),
              onClick = {
                onDismissRequest()
                onNavigate("settings")
              },
            ),
            Material3SettingsItem(
              title = { Text("About") },
              icon = painterResource(R.drawable.info),
              trailingContent = {
                Text(
                  BuildConfig.VERSION_NAME,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              },
              onClick = {
                onDismissRequest()
                onNavigate("settings/about")
              },
            ),
          ),
      )

      // Footer Links
      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        Text(
          text = "Just vibe to the music — the dev's got the rest handled.",
          style = MaterialTheme.typography.bodySmall,
          color = onSecondaryColor,
          modifier = Modifier.padding(4.dp),
          textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
      }
    }
  }
}
