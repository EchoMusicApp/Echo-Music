package echo.music.iad1tya.spinn

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.navigation.NavController
import echo.music.iad1tya.BuildConfig
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.constants.SpinnAutoUpdateKey
import echo.music.iad1tya.constants.SpinnUpdateDismissedKey
import echo.music.iad1tya.utils.dataStore
import echo.music.iad1tya.utils.get
import echo.music.iad1tya.utils.rememberPreference
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val LatestReleaseApi = "https://api.github.com/repos/iamhk10/spinn/releases/latest"
const val SpinnApkUrl = "https://github.com/iamhk10/spinn/releases/latest/download/Spinn.apk"

/** The newest published build: its number, what changed and when it came out. */
data class SpinnRelease(val build: Int, val notes: String, val published: String) {
  val isNewer: Boolean
    get() = build > BuildConfig.SPINN_BUILD
}

/**
 * Reads the "latest" GitHub release. Its text starts with a line `build:<number>`, and the rest is
 * the list of changes (RELEASE_NOTES.md). Returns null when offline or when GitHub does not answer.
 */
suspend fun fetchLatestSpinnRelease(): SpinnRelease? =
  withContext(Dispatchers.IO) {
    runCatching {
        val connection = URL(LatestReleaseApi).openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        try {
          if (connection.responseCode != 200) return@runCatching null
          val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
          val body = json.optString("body")
          val build = Regex("""build:\s*(\d+)""").find(body)?.groupValues?.get(1)?.toIntOrNull() ?: 0
          val notes = body.lines().filterNot { it.trim().startsWith("build:") }.joinToString("\n").trim()
          SpinnRelease(build, notes, json.optString("published_at").take(10))
        } finally {
          connection.disconnect()
        }
      }
      .getOrNull()
  }

fun openSpinnDownload(context: Context) {
  context.startActivity(
    Intent(Intent.ACTION_VIEW, Uri.parse(SpinnApkUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
  )
}

/** Looks for an update when the app opens and pops up what is new. Place it once, near the root. */
@Composable
fun SpinnUpdatePrompt() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var release by remember { mutableStateOf<SpinnRelease?>(null) }

  LaunchedEffect(Unit) {
    if (!context.dataStore.get(SpinnAutoUpdateKey, true)) return@LaunchedEffect
    val latest = fetchLatestSpinnRelease() ?: return@LaunchedEffect
    val dismissed = context.dataStore.get(SpinnUpdateDismissedKey, 0)
    if (latest.isNewer && latest.build > dismissed) release = latest
  }

  release?.let { latest ->
    fun dismiss() {
      release = null
      scope.launch { context.dataStore.edit { it[SpinnUpdateDismissedKey] = latest.build } }
    }
    AlertDialog(
      onDismissRequest = { dismiss() },
      title = { Text("Update available") },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("A new version of Spinn is ready (build ${latest.build}).", style = MaterialTheme.typography.bodyMedium)
          if (latest.notes.isNotBlank()) {
            Text("What's new", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(latest.notes, style = MaterialTheme.typography.bodyMedium)
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            openSpinnDownload(context)
            dismiss()
          },
        ) {
          Text("Update now")
        }
      },
      dismissButton = { TextButton(onClick = { dismiss() }) { Text("Later") } },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpinnUpdateScreen(navController: NavController) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val (autoCheck, setAutoCheck) = rememberPreference(SpinnAutoUpdateKey, defaultValue = true)
  var checking by remember { mutableStateOf(false) }
  var checked by remember { mutableStateOf(false) }
  var failed by remember { mutableStateOf(false) }
  var release by remember { mutableStateOf<SpinnRelease?>(null) }

  fun check() {
    scope.launch {
      checking = true
      failed = false
      release = fetchLatestSpinnRelease()
      failed = release == null
      checked = true
      checking = false
    }
  }
  LaunchedEffect(Unit) { check() }

  Column(
    Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal)),
  ) {
    TopAppBar(
      title = { Text("Updates") },
      navigationIcon = {
        IconButton(onClick = navController::navigateUp) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
      },
      windowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
    )
    Column(
      Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("Spinn ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
          Text(
            "Build ${BuildConfig.SPINN_BUILD}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          val latest = release
          when {
            checking ->
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp)
                Text("Checking for updates…")
              }
            failed -> Text("Could not reach the update server. Check your internet and try again.")
            latest != null && latest.isNewer ->
              Text("Update available: build ${latest.build}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            checked -> Text("You are on the latest version.")
          }
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
            if (latest != null && latest.isNewer) {
              Button(onClick = { openSpinnDownload(context) }) { Text("Download update") }
            }
            OutlinedButton(onClick = { check() }, enabled = !checking) { Text("Check again") }
          }
        }
      }

      val latest = release
      if (latest != null && latest.notes.isNotBlank()) {
        Surface(
          shape = RoundedCornerShape(24.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              if (latest.isNewer) "What's new in this update" else "What's new in the latest version",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
            if (latest.published.isNotEmpty()) {
              Text(
                latest.published,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(latest.notes, style = MaterialTheme.typography.bodyMedium)
          }
        }
      }

      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text("Check automatically", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
              "Show a pop-up when a new version is out",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(checked = autoCheck, onCheckedChange = setAutoCheck)
        }
      }
    }
  }
}
