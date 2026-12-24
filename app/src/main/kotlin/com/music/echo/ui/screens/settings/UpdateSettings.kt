package echo.music.iad1tya.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.BuildConfig
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.echomusic.component.UpdateInfoDialog
import echo.music.iad1tya.echomusic.updater.autoClearOldApks
import echo.music.iad1tya.echomusic.updater.getAutoUpdateCheckSetting
import echo.music.iad1tya.echomusic.updater.getBetaUpdatesSetting
import echo.music.iad1tya.echomusic.updater.getDownloadedApkCount
import echo.music.iad1tya.echomusic.updater.getUpdateAvailableState
import echo.music.iad1tya.echomusic.updater.getUpdateNotificationsSetting
import echo.music.iad1tya.ui.component.IconButton
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.ui.utils.backToMain
import echo.music.iad1tya.ui.utils.parseMarkdownToSections
import echo.music.iad1tya.ui.utils.parseSimpleMarkdown
import echo.music.iad1tya.ui.utils.safeOpenUri
import org.json.JSONObject

/**
 * Settings screen for managing app updates, checking for new releases, and displaying the latest
 * release notes ("What's New").
 *
 * @param navController Navigation controller for screen transitions.
 * @param scrollBehavior Top app bar scroll behavior.
 * @param highlightKey Optional key to highlight a specific settings item.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSettings(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
  highlightKey: String? = null,
) {
  val scrollState = androidx.compose.foundation.rememberScrollState()

  val context = LocalContext.current
  var autoUpdateEnabled by remember { mutableStateOf(getAutoUpdateCheckSetting(context)) }
  var updateNotificationsEnabled by remember {
    mutableStateOf(getUpdateNotificationsSetting(context))
  }
  var betaUpdatesEnabled by remember { mutableStateOf(getBetaUpdatesSetting(context)) }
  val isUpdateAvailable = getUpdateAvailableState(context) && autoUpdateEnabled
  var apkCount by remember { mutableStateOf(getDownloadedApkCount(context)) }
  var showInfoDialog by remember { mutableStateOf(false) }
  var releaseNotes by remember {
    mutableStateOf(
      context
        .getSharedPreferences("update_settings_cache", android.content.Context.MODE_PRIVATE)
        .getString("latest_release_notes", null),
    )
  }

  LaunchedEffect(Unit) {
    autoClearOldApks(context)
    apkCount = getDownloadedApkCount(context)

    val fetchedNotes =
      kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
          val connection =
            (java.net.URL("https://api.github.com/repos/EchoMusicApp/Echo-Music/releases/latest")
                .openConnection() as java.net.HttpURLConnection)
              .apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "EchoMusic-App/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", "application/vnd.github+json")
              }
          try {
            if (connection.responseCode in 200..299) {
              val json = connection.inputStream.bufferedReader().use { it.readText() }
              val targetRelease = JSONObject(json)
              targetRelease.optString("body").takeIf { it.isNotBlank() }
            } else {
              null
            }
          } finally {
            connection.disconnect()
          }
        } catch (e: Exception) {
          e.printStackTrace()
          null
        }
      }

    if (!fetchedNotes.isNullOrBlank()) {
      releaseNotes = fetchedNotes
      context
        .getSharedPreferences("update_settings_cache", android.content.Context.MODE_PRIVATE)
        .edit()
        .putString("latest_release_notes", fetchedNotes)
        .apply()
    }
  }

  if (showInfoDialog) {
    UpdateInfoDialog(onDismiss = { showInfoDialog = false })
  }

  Column(
    Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
      )
      .verticalScroll(scrollState)
      .padding(horizontal = 16.dp),
  ) {
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top),
      ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      scrollState = scrollState,
      title = stringResource(R.string.app_updates_title),
      items =
        listOf(
          Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.system_update)),
            icon = painterResource(R.drawable.update),
            title = { Text(stringResource(R.string.system_update)) },
            description = {
              if (isUpdateAvailable) {
                Text(
                  text = "New update is available",
                  color = androidx.compose.ui.graphics.Color.Red,
                )
              } else {
                Text(stringResource(R.string.version, BuildConfig.VERSION_NAME))
              }
            },
            onClick = {
              context.safeOpenUri("https://echomusic.fun")
            },
          ),
        ),
    )

    Text(
      text =
        "To download updates, you will be redirected to our official site containing ads. This helps fund the app's development. Thank you for your support!",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
    )

    releaseNotes?.let { notes ->
      echo.music.iad1tya.ui.component.PreferenceGroupTitle(title = "What's New")
      androidx.compose.material3.Card(
        modifier = Modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
        colors =
          androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
          ),
        elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp),
      ) {
        Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
          val (imageUrls, cleanedNotes) =
            remember(notes) { extractChangelogImages(notes) }
          val (effectiveDescription, effectiveSections) =
            remember(cleanedNotes) { parseMarkdownToSections(cleanedNotes) }

          imageUrls.forEach { imageUrl ->
            coil3.compose.AsyncImage(
              model = imageUrl,
              contentDescription = null,
              contentScale = ContentScale.FillWidth,
              modifier =
                Modifier.fillMaxWidth()
                  .padding(bottom = 14.dp)
                  .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)),
            )
          }

          if (!effectiveDescription.isNullOrBlank()) {
            Text(
              text = parseSimpleMarkdown(effectiveDescription, MaterialTheme.colorScheme.primary),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(bottom = 8.dp),
            )
          }

          if (effectiveSections.isNotEmpty()) {
            effectiveSections.forEachIndexed { sectionIndex, section ->
              if (section.title.isNotBlank()) {
                Text(
                  text = parseSimpleMarkdown(section.title, MaterialTheme.colorScheme.primary),
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.primary,
                  modifier =
                    Modifier.padding(
                      top =
                        if (sectionIndex == 0 && effectiveDescription.isNullOrBlank()) 0.dp
                        else 10.dp,
                      bottom = 4.dp,
                    ),
                )
              }
              section.items.forEach { item ->
                if (item.isNotBlank()) {
                  Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Text(
                      text = "•",
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.primary,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = parseSimpleMarkdown(item.trim(), MaterialTheme.colorScheme.primary),
                      style = MaterialTheme.typography.bodyMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.weight(1f),
                    )
                  }
                }
              }
            }
          } else if (effectiveDescription.isNullOrBlank()) {
            Text(
              text = parseSimpleMarkdown(notes, MaterialTheme.colorScheme.primary),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
      Spacer(modifier = Modifier.height(16.dp))
    }

    Spacer(modifier = Modifier.height(16.dp))

    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
      ),
    )
  }

  TopAppBar(
    title = { Text(stringResource(R.string.update_settings_title)) },
    navigationIcon = {
      IconButton(onClick = navController::navigateUp, onLongClick = navController::backToMain) {
        Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
      }
    },
  )
}

private val HTML_IMG_REGEX =
  Regex("""<img\b[^>]*?\bsrc\s*=\s*["']([^"']+)["'][^>]*/?>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val MD_IMG_REGEX = Regex("""!\[[^\]]*]\((https?://[^)\s]+)\)""")

private fun extractChangelogImages(markdown: String): Pair<List<String>, String> {
  val urls = mutableListOf<String>()
  var cleaned =
    HTML_IMG_REGEX.replace(markdown) { match ->
      urls.add(match.groupValues[1])
      ""
    }
  cleaned =
    MD_IMG_REGEX.replace(cleaned) { match ->
      urls.add(match.groupValues[1])
      ""
    }
  return urls.distinct() to cleaned.replace(Regex("""\n{3,}"""), "\n\n").trim()
}
