package echo.music.iad1tya.ui.screens.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.LocalDownloadUtil
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.constants.SongSortType
import echo.music.iad1tya.constants.SpinnAvatarKey
import echo.music.iad1tya.constants.SpinnUserNameKey
import echo.music.iad1tya.extensions.toMediaItem
import echo.music.iad1tya.playback.queues.ListQueue
import echo.music.iad1tya.spinn.EarCare
import echo.music.iad1tya.spinn.SpinnAvatar
import echo.music.iad1tya.spinn.saveSpinnAvatar
import echo.music.iad1tya.spinn.SpinnTool
import echo.music.iad1tya.utils.rememberPreference
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private class Entry(
  val icon: ImageVector,
  val tint: Color,
  val title: String,
  val subtitle: String,
  val toggle: Boolean? = null,
  val onClick: () -> Unit,
)

private val Orange = Color(0xFFFF9F43)
private val Pink = Color(0xFFFF5C8A)
private val Purple = Color(0xFFA66CFF)
private val Blue = Color(0xFF4D96FF)
private val Green = Color(0xFF3DDC97)
private val Yellow = Color(0xFFFFD166)

@Composable
@Suppress("UNUSED_PARAMETER")
fun SettingsScreen(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
  highlightKey: String? = null,
) {
  val context = LocalContext.current
  val database = LocalDatabase.current
  val playerConnection = LocalPlayerConnection.current
  val downloads by LocalDownloadUtil.current.downloads.collectAsState()
  val likedCount by database.likedSongsCount().collectAsState(initial = 0)
  val playTime by
    remember { database.getTotalPlayTimeInRange(0L, System.currentTimeMillis() + 86_400_000L) }
      .collectAsState(initial = 0L)
  val offlineCount =
    downloads.values.count {
      it.state == androidx.media3.exoplayer.offline.Download.STATE_COMPLETED
    }
  val (userName, onUserNameChange) = rememberPreference(SpinnUserNameKey, defaultValue = "")
  val scope = rememberCoroutineScope()
  val (avatarPath, onAvatarPathChange) = rememberPreference(SpinnAvatarKey, defaultValue = "")
  val pickPhoto =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) {
        scope.launch {
          val saved = saveSpinnAvatar(context, uri)
          if (saved != null) onAvatarPathChange(saved)
          else Toast.makeText(context, "Could not use that photo", Toast.LENGTH_SHORT).show()
        }
      }
    }
  var editingName by rememberSaveable { mutableStateOf(false) }
  var earCare by remember { mutableStateOf(EarCare.isEnabled(context)) }

  fun open(route: String): () -> Unit = { navController.navigate(route) }

  fun shuffleOffline() {
    scope.launch {
      val songs = database.downloadedSongs(SongSortType.CREATE_DATE, true).first()
      if (songs.isEmpty()) {
        Toast.makeText(context, "Download some songs first", Toast.LENGTH_SHORT).show()
      } else {
        playerConnection?.playQueue(
          ListQueue(title = "Offline shuffle", items = songs.shuffled().map { it.toMediaItem() }),
        )
      }
    }
  }

  if (editingName) {
    var draft by remember { mutableStateOf(userName) }
    AlertDialog(
      onDismissRequest = { editingName = false },
      title = { Text("Your name") },
      text = {
        OutlinedTextField(
          value = draft,
          onValueChange = { draft = it.take(30) },
          singleLine = true,
          placeholder = { Text("Type your name") },
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            onUserNameChange(draft.trim())
            editingName = false
          },
        ) {
          Text("Save")
        }
      },
      dismissButton = { TextButton(onClick = { editingName = false }) { Text("Cancel") } },
    )
  }

  Column(
    Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
      )
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp),
  ) {
    Spacer(Modifier.windowInsetsPadding(WindowInsets.statusBars))
    Text(
      text = "Settings",
      style = MaterialTheme.typography.headlineMedium,
      fontFamily = FontFamily.Serif,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 16.dp),
    )

    ProfileCard(
      name = userName,
      summary =
        "$likedCount liked • $offlineCount offline • ${(playTime ?: 0L) / 3_600_000L} h listened",
      hasPhoto = avatarPath.isNotEmpty(),
      onPickPhoto = {
        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
      },
      onRemovePhoto = {
        runCatching { java.io.File(avatarPath).delete() }
        onAvatarPathChange("")
      },
      onEditName = { editingName = true },
      onShuffle = { shuffleOffline() },
      onStats = open("stats"),
    )

    Section(
      title = "Music",
      entries =
        listOf(
          Entry(Icons.Rounded.Palette, Pink, "Appearance", "Theme, font and player look", onClick = open("settings/appearance")),
          Entry(Icons.Rounded.PlayArrow, Purple, "Player and audio", "Quality, queue and playback", onClick = open("settings/player")),
          Entry(Icons.Rounded.GraphicEq, Blue, "Equalizer", "Tune the sound", onClick = open("settings/equalizer")),
          Entry(Icons.Rounded.Language, Green, "Content", "Music country, language and lyrics", onClick = open("settings/content")),
        ),
    )

    Section(
      title = "Track",
      entries =
        listOf(
          Entry(Icons.Rounded.History, Yellow, "History", "Recently played songs", onClick = open("history")),
          Entry(Icons.Rounded.BarChart, Orange, "Listening stats", "Top songs and artists", onClick = open("stats")),
          Entry(Icons.Rounded.BarChart, Blue, "Listening summary", "Weekly, monthly and yearly recap", onClick = open("settings/spinn_summary")),
          Entry(Icons.Rounded.Shuffle, Pink, "Shuffle offline", "Play downloads without internet") { shuffleOffline() },
        ),
    )

    Section(
      title = "Tools",
      entries =
        SpinnTool.entries.map { tool ->
          Entry(
            tool.icon,
            when (tool) {
              SpinnTool.STUDY -> Blue
              SpinnTool.ALARM -> Yellow
              SpinnTool.SHAKE -> Purple
            },
            tool.title,
            tool.description,
            onClick = open(tool.route),
          )
        } +
          Entry(Icons.Rounded.Hearing, Green, "Ear break reminder", "A nudge after an hour of listening", toggle = earCare) {
            earCare = !earCare
            EarCare.setEnabled(context, earCare)
          },
    )

    Section(
      title = "App",
      entries =
        listOf(
          Entry(Icons.Rounded.Storage, Blue, "Storage", "Downloads and cache", onClick = open("settings/storage")),
          Entry(Icons.Rounded.Restore, Green, "Backup and restore", "Keep your library safe", onClick = open("settings/backup_restore")),
          Entry(Icons.Rounded.Security, Purple, "Privacy", "History and screenshots", onClick = open("settings/privacy")),
          Entry(Icons.Rounded.SystemUpdate, Blue, "Updates", "Check for a new version and see what changed", onClick = open("settings/spinn_update")),
          Entry(Icons.Rounded.Info, Pink, "About", "ΣTΣЯПITY", onClick = open("settings/about")),
        ),
    )

    Spacer(Modifier.height(24.dp))
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
      ),
    )
  }
}

@Composable
private fun ProfileCard(
  name: String,
  summary: String,
  hasPhoto: Boolean,
  onPickPhoto: () -> Unit,
  onRemovePhoto: () -> Unit,
  onEditName: () -> Unit,
  onShuffle: () -> Unit,
  onStats: () -> Unit,
) {
  Box(
    Modifier.fillMaxWidth()
      .clip(RoundedCornerShape(32.dp))
      .background(Brush.linearGradient(listOf(Orange, Pink, Purple))),
  ) {
    Canvas(Modifier.matchParentSize()) {
      val soft = Color.White.copy(alpha = 0.14f)
      drawCircle(soft, radius = size.height * 0.55f, center = Offset(size.width * 0.92f, 0f))
      drawCircle(soft, radius = size.height * 0.35f, center = Offset(size.width * 0.72f, size.height))
    }
    Column(
      Modifier.align(Alignment.TopEnd).padding(top = 20.dp, end = 20.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      SpinnAvatar(size = 72.dp, onClick = onPickPhoto)
      Text(
        text = if (hasPhoto) "Remove" else "Add photo",
        style = MaterialTheme.typography.labelMedium,
        color = Color.White,
        modifier =
          Modifier.padding(top = 6.dp)
            .clip(CircleShape)
            .clickable(onClick = if (hasPhoto) onRemovePhoto else onPickPhoto)
            .padding(horizontal = 8.dp, vertical = 2.dp),
      )
    }
    Column(Modifier.padding(start = 24.dp, top = 24.dp, bottom = 24.dp, end = 108.dp)) {
      Text(
        "Hello,",
        style = MaterialTheme.typography.titleLarge,
        fontFamily = FontFamily.Serif,
        color = Color.White.copy(alpha = 0.9f),
      )
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable(onClick = onEditName),
      ) {
        Text(
          text = name.ifBlank { "Add your name" },
          style = MaterialTheme.typography.headlineLarge,
          fontFamily = FontFamily.Serif,
          fontWeight = FontWeight.Bold,
          color = Color.White,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        Icon(
          Icons.Rounded.Edit,
          contentDescription = "Edit name",
          tint = Color.White.copy(alpha = 0.9f),
          modifier = Modifier.padding(start = 10.dp).size(20.dp),
        )
      }
      Text(
        summary,
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.9f),
        modifier = Modifier.padding(top = 4.dp),
      )
      Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.padding(top = 18.dp),
      ) {
        Chip("Shuffle offline", onShuffle)
        Chip("My stats", onStats)
      }
    }
  }
}

@Composable
private fun Chip(label: String, onClick: () -> Unit) {
  Text(
    text = label,
    style = MaterialTheme.typography.labelLarge,
    color = Color.White,
    modifier =
      Modifier.clip(CircleShape)
        .background(Color.White.copy(alpha = 0.22f))
        .clickable(onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 9.dp),
  )
}

@Composable
private fun Section(title: String, entries: List<Entry>) {
  Text(
    text = title,
    style = MaterialTheme.typography.titleMedium,
    fontFamily = FontFamily.Serif,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 8.dp, top = 22.dp, bottom = 10.dp),
  )
  Column(
    Modifier.fillMaxWidth()
      .clip(RoundedCornerShape(28.dp))
      .background(MaterialTheme.colorScheme.surfaceContainerHigh),
  ) {
    entries.forEachIndexed { index, entry ->
      if (index > 0) {
        HorizontalDivider(
          modifier = Modifier.padding(start = 76.dp, end = 20.dp),
          color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
      }
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
          Modifier.fillMaxWidth()
            .clickable(onClick = entry.onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier.size(44.dp).clip(CircleShape).background(entry.tint.copy(alpha = 0.18f)),
        ) {
          Icon(entry.icon, contentDescription = null, tint = entry.tint)
        }
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
          Text(
            entry.title,
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
          )
          Text(
            entry.subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (entry.toggle != null) {
          Switch(checked = entry.toggle, onCheckedChange = { entry.onClick() })
        } else {
          Icon(
            Icons.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}
