package echo.music.iad1tya.spinn

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.LocalDownloadUtil
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.queues.YouTubeQueue
import echo.music.iad1tya.ui.component.LocalMenuState
import echo.music.iad1tya.ui.menu.SongMenu
import echo.music.iad1tya.ui.screens.SpinnTrackRow

/** Four collection cards and the recently played songs. */
@Composable
fun SpinnLibraryDashboard(
  navController: NavController,
  onPlaylists: () -> Unit,
  onArtists: () -> Unit,
  onAlbums: () -> Unit,
  onSongs: () -> Unit,
  onLocalFiles: () -> Unit,
) {
  val database = LocalDatabase.current
  val menuState = LocalMenuState.current
  val playerConnection = LocalPlayerConnection.current
  val downloads by LocalDownloadUtil.current.downloads.collectAsState()
  val liked by database.likedSongsCount().collectAsState(initial = 0)
  val playlists by
    remember { database.playlistsByCreateDateAsc() }.collectAsState(initial = emptyList())
  val artists by remember { database.artistsByCreateDateAsc() }.collectAsState(initial = emptyList())
  val recent by remember { database.recentlyPlayedSongs(20) }.collectAsState(initial = emptyList())
  val offline =
    downloads.values.count {
      it.state == androidx.media3.exoplayer.offline.Download.STATE_COMPLETED
    }
  val insets = LocalPlayerAwareWindowInsets.current.asPaddingValues()

  LazyColumn(
    contentPadding =
      PaddingValues(
        top = insets.calculateTopPadding() + 4.dp,
        bottom = insets.calculateBottomPadding(),
      ),
    modifier = Modifier.fillMaxSize(),
  ) {
    item(key = "cards") {
      Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(horizontal = 20.dp),
      ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
          CollectionCard(Icons.Rounded.Favorite, "Liked Songs", "$liked tracks", Modifier.weight(1f)) {
            navController.navigate("auto_playlist/liked")
          }
          CollectionCard(
            Icons.Rounded.QueueMusic,
            "Playlists",
            "${playlists.size} playlists",
            Modifier.weight(1f),
            onPlaylists,
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
          CollectionCard(Icons.Rounded.Download, "Downloads", "$offline tracks offline", Modifier.weight(1f)) {
            navController.navigate("auto_playlist/downloaded")
          }
          CollectionCard(Icons.Rounded.Mic, "Artists", "${artists.size} artists", Modifier.weight(1f), onArtists)
        }
      }
    }
    item(key = "more") {
      Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier =
          Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
      ) {
        Pill("Songs", onSongs)
        Pill("Albums", onAlbums)
        Pill("Local files", onLocalFiles)
        Pill("History") { navController.navigate("history") }
        Pill("Stats") { navController.navigate("stats") }
      }
    }
    item(key = "recent_title") {
      Text(
        "Recently Played",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, top = 6.dp, bottom = 8.dp),
      )
    }
    if (recent.isEmpty()) {
      item(key = "recent_empty") {
        Text(
          "Songs you play will show up here.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 20.dp),
        )
      }
    }
    items(recent, key = { it.id }) { song ->
      val play = { playerConnection?.playQueue(YouTubeQueue.radio(song.toMediaMetadata())) ?: Unit }
      SpinnTrackRow(
        title = song.song.title,
        subtitle = song.artists.joinToString { it.name },
        thumbnail = song.song.thumbnailUrl,
        onClick = play,
        onPlay = play,
        onLongClick = {
          menuState.show {
            SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss)
          }
        },
      )
    }
  }
}

@Composable
private fun CollectionCard(
  icon: ImageVector,
  title: String,
  detail: String,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  Column(modifier.spinnCard().clickable(onClick = onClick).padding(18.dp)) {
    Icon(
      icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.primary,
      modifier = Modifier.size(34.dp),
    )
    Spacer(Modifier.height(34.dp))
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
    Text(
      detail,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
    )
  }
}

@Composable
private fun Pill(label: String, onClick: () -> Unit) {
  Text(
    label,
    style = MaterialTheme.typography.labelLarge,
    modifier =
      Modifier.spinnCard(CircleShape, 4.dp)
        .clickable(onClick = onClick)
        .padding(horizontal = 18.dp, vertical = 10.dp),
  )
}
