package echo.music.iad1tya.ui.component

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.music.innertube.YouTube
import com.music.innertube.utils.parseCookieString
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.InnerTubeCookieKey
import echo.music.iad1tya.db.PlaylistMergeUtils
import echo.music.iad1tya.extensions.isSyncEnabled
import echo.music.iad1tya.utils.listItemShape
import echo.music.iad1tya.utils.rememberPreference
import echo.music.iad1tya.viewmodels.PlaylistsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MergePlaylistsDialog(
  onDismiss: () -> Unit,
  onPlaylistMerged: (String) -> Unit,
  preselectedPlaylistId: String? = null,
  viewModel: PlaylistsViewModel = hiltViewModel(),
) {
  val database = LocalDatabase.current
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()

  val allPlaylists by viewModel.allPlaylists.collectAsState()
  val (innerTubeCookie) = rememberPreference(InnerTubeCookieKey, "")
  val isSignedIn = remember(innerTubeCookie) { "SAPISID" in parseCookieString(innerTubeCookie) }

  val selectedPlaylistIds = remember {
    mutableStateListOf<String>().apply {
      if (!preselectedPlaylistId.isNullOrBlank()) {
        add(preselectedPlaylistId)
      }
    }
  }
  var searchQuery by rememberSaveable { mutableStateOf("") }
  var isConfigureStep by rememberSaveable { mutableStateOf(false) }
  var playlistName by rememberSaveable { mutableStateOf("") }
  var hasEditedName by rememberSaveable { mutableStateOf(false) }
  var skipDuplicates by rememberSaveable { mutableStateOf(true) }
  var syncWithYouTube by rememberSaveable { mutableStateOf(false) }
  var isMerging by remember { mutableStateOf(false) }

  val playlistMap = remember(allPlaylists) { allPlaylists.associateBy { it.id } }
  val selectedPlaylists =
    remember(selectedPlaylistIds.toList(), playlistMap) {
      selectedPlaylistIds.mapNotNull { playlistMap[it] }
    }
  val totalSelectedSongs = remember(selectedPlaylists) { selectedPlaylists.sumOf { it.songCount } }

  val filteredPlaylists =
    remember(allPlaylists, searchQuery) {
      if (searchQuery.isBlank()) {
        allPlaylists
      } else {
        allPlaylists.filter { it.playlist.name.contains(searchQuery, ignoreCase = true) }
      }
    }

  DefaultDialog(
    onDismiss = {
      if (!isMerging) onDismiss()
    },
    title = {
      Text(
        text =
          if (isConfigureStep) {
            stringResource(R.string.merge_playlists_new_title)
          } else {
            stringResource(R.string.merge_playlists)
          },
      )
    },
    buttons = {
      if (isConfigureStep) {
        TextButton(
          enabled = !isMerging,
          onClick = { isConfigureStep = false },
        ) {
          Text(stringResource(R.string.merge_playlists_back))
        }
        Button(
          enabled = !isMerging && playlistName.isNotBlank() && selectedPlaylists.size >= 2,
          onClick = {
            val targetName = playlistName.trim()
            val sourceIds = selectedPlaylists.map { it.id }
            isMerging = true
            coroutineScope.launch {
              try {
                val (mergedIds, _) =
                  withContext(Dispatchers.IO) {
                    database.collectMergedSongs(sourceIds, skipDuplicates = skipDuplicates)
                  }
                if (mergedIds.isEmpty()) {
                  isMerging = false
                  Toast.makeText(
                      context,
                      context.getString(R.string.merge_playlists_empty_songs),
                      Toast.LENGTH_SHORT,
                    )
                    .show()
                  return@launch
                }

                val browseId =
                  withContext(Dispatchers.IO) {
                    if (syncWithYouTube && isSignedIn) {
                      val remoteResult = runCatching { YouTube.createPlaylist(targetName) }
                      if (remoteResult.isFailure) {
                        withContext(Dispatchers.Main) {
                          Toast.makeText(context, R.string.sync_failed, Toast.LENGTH_SHORT).show()
                        }
                      }
                      remoteResult.getOrNull()
                    } else {
                      null
                    }
                  }

                val mergeResult =
                  withContext(Dispatchers.IO) {
                    database.mergePlaylistsToNew(
                      sourcePlaylistIds = sourceIds,
                      targetName = targetName,
                      skipDuplicates = skipDuplicates,
                      browseId = browseId,
                    )
                  }

                if (browseId != null && mergeResult.syncableSongIds.isNotEmpty()) {
                  withContext(Dispatchers.IO) {
                    mergeResult.syncableSongIds.forEach { songId ->
                      runCatching { YouTube.addToPlaylist(browseId, songId) }
                    }
                  }
                }

                Toast.makeText(
                    context,
                    context.getString(
                      R.string.merge_playlists_success,
                      mergeResult.songIds.size,
                      targetName,
                    ),
                    Toast.LENGTH_SHORT,
                  )
                  .show()
                isMerging = false
                onDismiss()
                onPlaylistMerged(mergeResult.playlistId)
              } catch (e: Exception) {
                isMerging = false
                Toast.makeText(
                    context,
                    e.message ?: context.getString(R.string.sync_failed),
                    Toast.LENGTH_SHORT,
                  )
                  .show()
              }
            }
          },
        ) {
          if (isMerging) {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(modifier = Modifier.width(8.dp))
          }
          Text(stringResource(R.string.merge_playlists_action))
        }
      } else {
        TextButton(onClick = onDismiss) {
          Text(stringResource(android.R.string.cancel))
        }
        Button(
          enabled = selectedPlaylists.size >= 2,
          onClick = {
            if (!hasEditedName || playlistName.isBlank()) {
              playlistName =
                PlaylistMergeUtils.defaultMergedName(selectedPlaylists.map { it.playlist.name })
            }
            isConfigureStep = true
          },
        ) {
          Text(stringResource(R.string.merge_playlists_next))
        }
      }
    },
  ) {
    if (!isConfigureStep) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Text(
          text =
            if (allPlaylists.size < 2) {
              stringResource(R.string.merge_playlists_need_two)
            } else if (selectedPlaylists.isEmpty()) {
              stringResource(R.string.merge_playlists_select_hint)
            } else {
              stringResource(
                R.string.merge_playlists_selected_summary,
                selectedPlaylists.size,
                totalSelectedSongs,
              )
            },
          style = MaterialTheme.typography.bodySmall,
          color =
            if (selectedPlaylists.size >= 2) {
              MaterialTheme.colorScheme.primary
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
          modifier = Modifier.padding(bottom = 12.dp),
        )

        if (allPlaylists.size >= 2) {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = {
              Text(
                text = stringResource(R.string.search),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
              )
            },
            leadingIcon = {
              Icon(
                painter = painterResource(R.drawable.search),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
            },
            trailingIcon = {
              if (searchQuery.isNotEmpty()) {
                IconButton(onClick = { searchQuery = "" }) {
                  Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            },
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            colors =
              OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor =
                  MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
              ),
            textStyle = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
          )

          LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            if (filteredPlaylists.isEmpty()) {
              item {
                Text(
                  text = stringResource(R.string.no_results_found),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(vertical = 16.dp),
                )
              }
            } else {
              itemsIndexed(filteredPlaylists, key = { _, item -> item.id }) { index, playlist ->
                val selectionIndex = selectedPlaylistIds.indexOf(playlist.id)
                val isSelected = selectionIndex >= 0
                val shape = listItemShape(index = index, count = filteredPlaylists.size)

                PlaylistListItem(
                  playlist = playlist,
                  shape = shape,
                  color =
                    if (isSelected) {
                      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    } else {
                      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                    },
                  modifier =
                    Modifier.clickable {
                      if (isSelected) {
                        selectedPlaylistIds.remove(playlist.id)
                      } else {
                        selectedPlaylistIds.add(playlist.id)
                      }
                    },
                  trailingContent = {
                    if (isSelected) {
                      Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                          Modifier.size(28.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                      ) {
                        Text(
                          text = "${selectionIndex + 1}",
                          style = MaterialTheme.typography.labelMedium,
                          fontWeight = FontWeight.Bold,
                          color = MaterialTheme.colorScheme.onPrimary,
                        )
                      }
                    } else {
                      Box(
                        modifier =
                          Modifier.size(28.dp)
                            .clip(CircleShape)
                            .background(
                              MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            ),
                      )
                    }
                  },
                )
              }
            }
          }
        }
      }
    } else {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(24.dp),
          tonalElevation = 0.dp,
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
              text =
                stringResource(
                  R.string.merge_playlists_selected_summary,
                  selectedPlaylists.size,
                  totalSelectedSongs,
                ),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = selectedPlaylists.joinToString(" → ") { it.playlist.name },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        OutlinedTextField(
          value = playlistName,
          onValueChange = {
            playlistName = it
            hasEditedName = true
          },
          enabled = !isMerging,
          singleLine = true,
          label = { Text(stringResource(R.string.merge_playlists_name_label)) },
          shape = RoundedCornerShape(24.dp),
          colors = OutlinedTextFieldDefaults.colors(),
          modifier = Modifier.fillMaxWidth(),
        )

        Surface(
          shape = RoundedCornerShape(24.dp),
          tonalElevation = 0.dp,
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clickable(enabled = !isMerging) { skipDuplicates = !skipDuplicates }
                  .padding(vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                  text = stringResource(R.string.merge_playlists_skip_duplicates),
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = stringResource(R.string.merge_playlists_skip_duplicates_desc),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = skipDuplicates,
                enabled = !isMerging,
                onCheckedChange = { skipDuplicates = it },
              )
            }

            val onToggleSync = {
              val isYtmSyncEnabled = context.isSyncEnabled()
              if (!isSignedIn && !syncWithYouTube) {
                Toast.makeText(
                    context,
                    context.getString(R.string.not_logged_in_youtube),
                    Toast.LENGTH_SHORT,
                  )
                  .show()
              } else if (!isYtmSyncEnabled) {
                Toast.makeText(
                    context,
                    context.getString(R.string.sync_disabled),
                    Toast.LENGTH_SHORT,
                  )
                  .show()
              } else {
                syncWithYouTube = !syncWithYouTube
              }
            }

            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clickable(enabled = !isMerging, onClick = onToggleSync)
                  .padding(vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                  text = stringResource(R.string.sync_playlist),
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = stringResource(R.string.allows_for_sync_witch_youtube),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = syncWithYouTube,
                enabled = !isMerging,
                onCheckedChange = { onToggleSync() },
              )
            }
          }
        }
      }
    }
  }
}
