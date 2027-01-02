package echo.music.iad1tya.ui.screens.playlist

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastForEachIndexed
import androidx.compose.ui.util.fastForEachReversed
import androidx.compose.ui.util.fastSumBy
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.utils.completed
import com.yalantis.ucrop.UCrop
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.LocalDownloadUtil
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.LocalSyncUtils
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.DarkModeKey
import echo.music.iad1tya.constants.PlaylistEditLockKey
import echo.music.iad1tya.constants.PlaylistSongSortDescendingKey
import echo.music.iad1tya.constants.PlaylistSongSortType
import echo.music.iad1tya.constants.PlaylistSongSortTypeKey
import echo.music.iad1tya.constants.SwipeToRemoveSongKey
import echo.music.iad1tya.db.entities.Playlist
import echo.music.iad1tya.db.entities.PlaylistSong
import echo.music.iad1tya.db.entities.PlaylistSongMap
import echo.music.iad1tya.extensions.move
import echo.music.iad1tya.extensions.toMediaItem
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.DownloadUtil
import echo.music.iad1tya.playback.ExoDownloadService
import echo.music.iad1tya.playback.queues.ListQueue
import echo.music.iad1tya.ui.component.ActionPromptDialog
import echo.music.iad1tya.ui.component.DefaultDialog
import echo.music.iad1tya.ui.component.DraggableScrollbar
import echo.music.iad1tya.ui.component.EmptyPlaceholder
import echo.music.iad1tya.ui.component.ExpandableText
import echo.music.iad1tya.ui.component.IconButton
import echo.music.iad1tya.ui.component.LocalMenuState
import echo.music.iad1tya.ui.component.OverlayEditButton
import echo.music.iad1tya.ui.component.SongListItem
import echo.music.iad1tya.ui.component.SortHeader
import echo.music.iad1tya.ui.component.TextFieldDialog
import echo.music.iad1tya.ui.menu.CustomThumbnailMenu
import echo.music.iad1tya.ui.menu.LocalPlaylistMenu
import echo.music.iad1tya.ui.menu.SelectionSongMenu
import echo.music.iad1tya.ui.menu.SongMenu
import echo.music.iad1tya.ui.screens.settings.DarkMode
import echo.music.iad1tya.ui.theme.NothingTextStyles
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.ui.utils.backToMain
import echo.music.iad1tya.utils.launchSafely
import echo.music.iad1tya.utils.listItemShape
import echo.music.iad1tya.utils.makeTimeString
import echo.music.iad1tya.utils.rememberEnumPreference
import echo.music.iad1tya.utils.rememberPreference
import echo.music.iad1tya.utils.reportException
import echo.music.iad1tya.viewmodels.LocalPlaylistViewModel
import io.ktor.client.plugins.ClientRequestException
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@SuppressLint("RememberReturnType")
@OptIn(
  ExperimentalFoundationApi::class,
  ExperimentalMaterial3Api::class,
  ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
fun LocalPlaylistScreen(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
  viewModel: LocalPlaylistViewModel = hiltViewModel(),
) {
  val context = LocalContext.current
  val menuState = LocalMenuState.current
  val database = LocalDatabase.current
  val haptic = LocalHapticFeedback.current
  val isNothing = MaterialTheme.isNothingTheme
  val nothingTokens = MaterialTheme.nothing
  val playerConnection = LocalPlayerConnection.current ?: return
  val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
  val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

  val playlist by viewModel.playlist.collectAsState()
  val songs by viewModel.playlistSongs.collectAsState()

  val mutableSongs = remember { mutableStateListOf<PlaylistSong>() }
  val playlistLength = remember(songs) { songs.fastSumBy { it.song.song.duration } }
  val (sortType, onSortTypeChange) =
    rememberEnumPreference(PlaylistSongSortTypeKey, PlaylistSongSortType.CUSTOM)
  val (sortDescending, onSortDescendingChange) =
    rememberPreference(PlaylistSongSortDescendingKey, true)
  var locked by rememberPreference(PlaylistEditLockKey, defaultValue = true)

  val coroutineScope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }

  var isSearching by rememberSaveable { mutableStateOf(false) }
  var showSongPicker by rememberSaveable { mutableStateOf(false) }

  var query by
    rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }

  val filteredSongs =
    remember(songs, query) {
      if (query.text.isEmpty()) {
        songs
      } else {
        songs.filter { song ->
          song.song.song.title.contains(query.text, ignoreCase = true) ||
            song.song.artists.fastAny { it.name.contains(query.text, ignoreCase = true) }
        }
      }
    }

  val focusRequester = remember { FocusRequester() }
  LaunchedEffect(isSearching) {
    if (isSearching) {
      focusRequester.requestFocus()
    }
  }

  LaunchedEffect(songs) {
    if (songs.isNotEmpty()) {
      viewModel.fetchSuggestions()
    }
  }

  var inSelectMode by rememberSaveable { mutableStateOf(false) }
  val selection =
    rememberSaveable(
      saver =
        listSaver<MutableList<Int>, Int>(
          save = { it.toList() },
          restore = { it.toMutableStateList() },
        ),
    ) {
      mutableStateListOf()
    }
  val onExitSelectionMode = {
    inSelectMode = false
    selection.clear()
  }

  val exportSuccessMsg = stringResource(R.string.export_successful)
  val exportCsvLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
      if (uri != null) {
        coroutineScope.launch(Dispatchers.IO) {
          try {
            context.contentResolver.openOutputStream(uri)?.use { outputStream ->
              outputStream.bufferedWriter().use { writer ->
                writer.write("Title,Artist,Album,Duration,URL\n")
                songs.forEach { playlistSong ->
                  val song = playlistSong.song
                  val title = song.song.title.replace("\"", "\"\"")
                  val artist = song.artists.joinToString(", ") { it.name }.replace("\"", "\"\"")
                  val album = song.album?.title?.replace("\"", "\"\"") ?: ""
                  val duration = song.song.duration
                  val url = "https://music.youtube.com/watch?v=${song.song.id}"
                  writer.write("\"$title\",\"$artist\",\"$album\",$duration,$url\n")
                }
              }
            }
            withContext(Dispatchers.Main) { snackbarHostState.showSnackbar(exportSuccessMsg) }
          } catch (e: Exception) {
            reportException(e)
            withContext(Dispatchers.Main) {
              Toast.makeText(context, "Export failed", Toast.LENGTH_SHORT).show()
            }
          }
        }
      }
    }

  if (isSearching) {
    BackHandler {
      isSearching = false
      query = TextFieldValue()
    }
  } else if (inSelectMode) {
    BackHandler(onBack = onExitSelectionMode)
  }

  val downloadUtil = LocalDownloadUtil.current
  var downloadState by remember { mutableIntStateOf(Download.STATE_STOPPED) }

  val editable: Boolean = playlist?.playlist?.isEditable == true

  LaunchedEffect(songs) {
    selection.fastForEachReversed { mapId ->
      if (songs.find { it.map.id == mapId } == null) {
        selection.remove(Integer.valueOf(mapId))
      }
    }
  }

  LaunchedEffect(songs) {
    mutableSongs.apply {
      clear()
      addAll(songs)
    }
    if (songs.isEmpty()) {
      downloadState = Download.STATE_STOPPED
      return@LaunchedEffect
    }
    downloadUtil.downloads.collect { downloads ->
      downloadState = DownloadUtil.computeDownloadState(songs.map { it.song.id }, downloads)
    }
  }

  var showEditDialog by remember { mutableStateOf(false) }

  if (showEditDialog) {
    playlist?.playlist?.let { playlistEntity ->
      TextFieldDialog(
        icon = { Icon(painter = painterResource(R.drawable.edit), contentDescription = null) },
        title = { Text(text = stringResource(R.string.edit_playlist)) },
        onDismiss = { showEditDialog = false },
        initialTextFieldValue =
          TextFieldValue(playlistEntity.name, TextRange(playlistEntity.name.length)),
        onDone = { name ->
          database.query {
            update(playlistEntity.copy(name = name, lastUpdateTime = LocalDateTime.now()))
          }
          viewModel.viewModelScope.launch(Dispatchers.IO) {
            playlistEntity.browseId?.let { YouTube.renamePlaylist(it, name) }
          }
        },
      )
    }
  }

  var showRemoveDownloadDialog by remember { mutableStateOf(false) }

  if (showRemoveDownloadDialog) {
    DefaultDialog(
      onDismiss = { showRemoveDownloadDialog = false },
      content = {
        Text(
          text =
            stringResource(R.string.remove_download_playlist_confirm, playlist?.playlist!!.name),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(horizontal = 18.dp),
        )
      },
      buttons = {
        TextButton(
          onClick = { showRemoveDownloadDialog = false },
        ) {
          Text(text = stringResource(android.R.string.cancel))
        }

        TextButton(
          onClick = {
            showRemoveDownloadDialog = false
            if (!editable) {
              database.transaction { playlist?.id?.let { clearPlaylist(it) } }
            }
            songs.forEach { song ->
              DownloadService.sendRemoveDownload(
                context,
                ExoDownloadService::class.java,
                song.song.id,
                false,
              )
            }
          },
        ) {
          Text(text = stringResource(android.R.string.ok))
        }
      },
    )
  }

  var showDeletePlaylistDialog by remember { mutableStateOf(false) }
  if (showDeletePlaylistDialog) {
    DefaultDialog(
      onDismiss = { showDeletePlaylistDialog = false },
      content = {
        Text(
          text =
            stringResource(R.string.delete_playlist_confirm_youtube, playlist?.playlist!!.name),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(horizontal = 18.dp),
        )
      },
      buttons = {
        TextButton(onClick = { showDeletePlaylistDialog = false }) {
          Text(text = stringResource(android.R.string.cancel))
        }
        TextButton(
          onClick = {
            showDeletePlaylistDialog = false
            // Out of the library, not deleted: the unlike leaves the playlist on YouTube, and the
            // next sync does not recreate it because it is gone from the library as well.
            database.query {
              playlist?.let {
                if (it.playlist.bookmarkedAt != null) update(it.playlist.toggleLike())
                delete(it.playlist)
              }
            }
            navController.popBackStack()
          },
        ) {
          Text(text = stringResource(R.string.remove_from_library))
        }
        TextButton(
          onClick = {
            showDeletePlaylistDialog = false
            database.query { playlist?.let { delete(it.playlist) } }
            viewModel.viewModelScope.launch(Dispatchers.IO) {
              playlist?.playlist?.browseId?.let { YouTube.deletePlaylist(it) }
            }
            navController.popBackStack()
          },
        ) {
          Text(text = stringResource(R.string.delete))
        }
      },
    )
  }

  val headerItems = 2
  val lazyListState = rememberLazyListState()
  var dragInfo by remember { mutableStateOf<Pair<Int, Int>?>(null) }
  val reorderableState =
    rememberReorderableLazyListState(
      lazyListState = lazyListState,
      scrollThresholdPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
    ) { from, to ->
      if (to.index >= headerItems && from.index >= headerItems) {
        val currentDragInfo = dragInfo
        dragInfo =
          if (currentDragInfo == null) {
            (from.index - headerItems) to (to.index - headerItems)
          } else {
            currentDragInfo.first to (to.index - headerItems)
          }

        mutableSongs.move(from.index - headerItems, to.index - headerItems)
      }
    }

  LaunchedEffect(reorderableState.isAnyItemDragging) {
    if (!reorderableState.isAnyItemDragging) {
      dragInfo?.let { (from, to) ->
        database.transaction { move(viewModel.playlistId, from, to) }

        if (viewModel.playlist.value?.playlist?.browseId != null) {
          viewModel.viewModelScope.launch(Dispatchers.IO) {
            val playlistSongMap = database.playlistSongMaps(viewModel.playlistId, 0)
            val successorIndex = if (from > to) to else to + 1
            val successorSetVideoId = playlistSongMap.getOrNull(successorIndex)?.setVideoId

            playlistSongMap.getOrNull(from)?.setVideoId?.let { setVideoId ->
              YouTube.moveSongPlaylist(
                viewModel.playlist.value?.playlist?.browseId!!,
                setVideoId,
                successorSetVideoId,
              )
            }
          }
        }

        dragInfo = null
      }
    }
  }

  val showTopBarTitle by remember { derivedStateOf { lazyListState.firstVisibleItemIndex > 0 } }

  Box(
    modifier = Modifier.fillMaxSize(),
  ) {
    LazyColumn(
      state = lazyListState,
      contentPadding =
        LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime).asPaddingValues(),
    ) {
      playlist?.let { playlist ->
        if (playlist.songCount == 0 && (playlist.playlist.remoteSongCount ?: 0) == 0) {
          item(key = "empty_placeholder") {
            EmptyPlaceholder(
              icon = R.drawable.music_note,
              text = stringResource(R.string.playlist_is_empty),
              modifier = Modifier.animateItem(),
            )
          }
        } else {
          if (!isSearching) {
            item(key = "playlist_header") {
              LocalPlaylistHeader(
                playlist = playlist,
                songs = songs,
                onShowEditDialog = { showEditDialog = true },
                onShowRemoveDownloadDialog = { showRemoveDownloadDialog = true },
                onshowDeletePlaylistDialog = { showDeletePlaylistDialog = true },
                onStartSearch = { isSearching = true },
                onExport = {
                  exportCsvLauncher.launchSafely("${playlist.playlist.name}_export.csv", context)
                },
                snackbarHostState = snackbarHostState,
                modifier = Modifier.animateItem(),
              )
            }
          }

          item(key = "controls_row") {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(start = 16.dp).animateItem(),
            ) {
              SortHeader(
                sortType = sortType,
                sortDescending = sortDescending,
                onSortTypeChange = onSortTypeChange,
                onSortDescendingChange = onSortDescendingChange,
                sortTypeText = { sortType ->
                  when (sortType) {
                    PlaylistSongSortType.CUSTOM -> R.string.sort_by_custom
                    PlaylistSongSortType.CREATE_DATE -> R.string.sort_by_create_date
                    PlaylistSongSortType.NAME -> R.string.sort_by_name
                    PlaylistSongSortType.ARTIST -> R.string.sort_by_artist
                    PlaylistSongSortType.PLAY_TIME -> R.string.sort_by_play_time
                  }
                },
                modifier = Modifier.weight(1f),
              )
              if (editable) {
                val description = if (locked) "Unlock playlist" else "Lock playlist"
                TooltipBox(
                  positionProvider =
                    TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                  tooltip = { PlainTooltip { Text(description) } },
                  state = rememberTooltipState(),
                ) {
                  FilledIconToggleButton(
                    checked = locked,
                    onCheckedChange = { locked = it },
                    modifier = Modifier.padding(horizontal = 6.dp),
                  ) {
                    if (locked) {
                      Icon(
                        painter = painterResource(R.drawable.lock),
                        contentDescription = description,
                      )
                    } else {
                      Icon(
                        painter = painterResource(R.drawable.lock_open),
                        contentDescription = description,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      itemsIndexed(
        items = if (isSearching) filteredSongs else mutableSongs,
        key = { _, song -> song.map.id },
      ) { index, song ->
        ReorderableItem(
          state = reorderableState,
          key = song.map.id,
        ) {
          val currentItem by rememberUpdatedState(song)

          fun deleteFromPlaylist() {
            database.transaction {
              coroutineScope.launch {
                playlist?.playlist?.browseId?.let { browseId ->
                  val setVideoId = getSetVideoId(currentItem.map.songId)
                  setVideoId?.setVideoId?.let { setVideoIdValue ->
                    YouTube.removeFromPlaylist(browseId, currentItem.map.songId, setVideoIdValue)
                  }
                }
              }
              move(currentItem.map.playlistId, currentItem.map.position, Int.MAX_VALUE)
              delete(currentItem.map.copy(position = Int.MAX_VALUE))
            }
          }

          val swipeRemoveEnabled by rememberPreference(SwipeToRemoveSongKey, defaultValue = false)
          val dismissBoxState =
            rememberSwipeToDismissBoxState(positionalThreshold = { totalDistance -> totalDistance })
          var processedDismiss by remember { mutableStateOf(false) }
          LaunchedEffect(dismissBoxState.currentValue) {
            val dv = dismissBoxState.currentValue
            if (
              swipeRemoveEnabled &&
                !processedDismiss &&
                (dv == SwipeToDismissBoxValue.StartToEnd || dv == SwipeToDismissBoxValue.EndToStart)
            ) {
              processedDismiss = true
              deleteFromPlaylist()
            }
            if (dv == SwipeToDismissBoxValue.Settled) {
              processedDismiss = false
            }
          }

          val onCheckedChange: (Boolean) -> Unit = {
            if (it) {
              selection.add(song.map.id)
            } else {
              selection.remove(Integer.valueOf(song.map.id))
            }
          }

          val content: @Composable () -> Unit = {
            val isNothing = MaterialTheme.isNothingTheme
            SongListItem(
              song = song.song,
              albumIndex = if (isNothing && !isSearching) index + 1 else null,
              isActive = song.song.id == mediaMetadata?.id,
              isPlaying = isPlaying,
              showInLibraryIcon = true,
              shape =
                listItemShape(
                  index = index,
                  count = if (isSearching) filteredSongs.size else mutableSongs.size,
                ),
              trailingContent = {
                if (inSelectMode) {
                  Checkbox(
                    checked = selection.contains(song.map.id),
                    onCheckedChange = onCheckedChange,
                  )
                } else {
                  IconButton(
                    onClick = {
                      menuState.show {
                        SongMenu(
                          originalSong = song.song,
                          playlistSong = song,
                          playlistBrowseId = playlist?.playlist?.browseId,
                          navController = navController,
                          onDismiss = menuState::dismiss,
                        )
                      }
                    },
                  ) {
                    Icon(
                      painter = painterResource(R.drawable.more_vert),
                      contentDescription = null,
                    )
                  }

                  if (
                    sortType == PlaylistSongSortType.CUSTOM &&
                      !locked &&
                      !inSelectMode &&
                      !isSearching &&
                      editable
                  ) {
                    Icon(
                      painter = painterResource(R.drawable.drag_handle),
                      contentDescription = null,
                      modifier = Modifier.draggableHandle().padding(12.dp),
                    )
                  }
                }
              },
              modifier =
                Modifier.fillMaxWidth()
                  .combinedClickable(
                    onClick = {
                      if (inSelectMode) {
                        onCheckedChange(!selection.contains(song.map.id))
                      } else if (song.song.id == mediaMetadata?.id) {
                        playerConnection.togglePlayPause()
                      } else {
                        playerConnection.playQueue(
                          ListQueue(
                            title = playlist!!.playlist.name,
                            sourceKey = "local-playlist:${playlist!!.playlist.id}",
                            items = songs.map { it.song.toMediaItem() },
                            startIndex = songs.indexOfFirst { it.map.id == song.map.id },
                          ),
                        )
                      }
                    },
                    onLongClick = {
                      if (!inSelectMode) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        inSelectMode = true
                        onCheckedChange(true)
                      }
                    },
                  ),
            )
          }

          if (locked || inSelectMode || !swipeRemoveEnabled) {
            Box(modifier = Modifier.animateItem()) { content() }
          } else {
            SwipeToDismissBox(
              state = dismissBoxState,
              backgroundContent = {},
              modifier = Modifier.animateItem(),
            ) {
              content()
            }
          }
        }
      }

      item(key = "bottom_spacer") { Spacer(Modifier.height(50.dp)) }
    }

    DraggableScrollbar(
      modifier =
        Modifier.padding(
            LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime).asPaddingValues(),
          )
          .align(Alignment.CenterEnd),
      scrollState = lazyListState,
      headerItems = 2,
    )

    TopAppBar(
      title = {
        if (inSelectMode) {
          Text(pluralStringResource(R.plurals.n_selected, selection.size, selection.size))
        } else if (isSearching) {
          TextField(
            value = query,
            onValueChange = { query = it },
            placeholder = {
              Text(
                text = stringResource(R.string.search),
                style = MaterialTheme.typography.titleLarge,
              )
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleLarge,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            colors =
              TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
              ),
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
          )
        } else if (showTopBarTitle) {
          val isNothing = MaterialTheme.isNothingTheme
          Text(
            text =
              if (isNothing) playlist?.playlist?.name.orEmpty().uppercase()
              else playlist?.playlist?.name.orEmpty(),
            style =
              if (isNothing) NothingTextStyles.screenTitle
              else androidx.compose.material3.LocalTextStyle.current,
          )
        }
      },
      navigationIcon = {
        if (inSelectMode) {
          IconButton(onClick = onExitSelectionMode) {
            Icon(
              painter = painterResource(R.drawable.close),
              contentDescription = null,
            )
          }
        } else {
          IconButton(
            onClick = {
              if (isSearching) {
                isSearching = false
                query = TextFieldValue()
              } else {
                navController.navigateUp()
              }
            },
            onLongClick = {
              if (!isSearching) {
                navController.backToMain()
              }
            },
          ) {
            Icon(painter = painterResource(R.drawable.arrow_back), contentDescription = null)
          }
        }
      },
      actions = {
        if (inSelectMode) {
          Checkbox(
            checked = selection.size == songs.size && selection.isNotEmpty(),
            onCheckedChange = {
              if (selection.size == songs.size) {
                selection.clear()
              } else {
                selection.clear()
                selection.addAll(songs.map { it.map.id })
              }
            },
          )
          IconButton(
            enabled = selection.isNotEmpty(),
            onClick = {
              menuState.show {
                SelectionSongMenu(
                  songSelection =
                    selection.mapNotNull { mapId -> songs.find { it.map.id == mapId }?.song },
                  songPosition =
                    selection.mapNotNull { mapId -> songs.find { it.map.id == mapId }?.map },
                  onDismiss = menuState::dismiss,
                  clearAction = onExitSelectionMode,
                )
              }
            },
          ) {
            Icon(painter = painterResource(R.drawable.more_vert), contentDescription = null)
          }
        } else if (!isSearching) {

          if (
            playlist?.playlist?.id?.startsWith("SPOTIFY_PLAYLIST_") == true ||
              playlist?.playlist?.id == "SPOTIFY_LIKED_SONGS"
          ) {
            var isSyncing by rememberSaveable { mutableStateOf(false) }
            IconButton(
              onClick = {
                isSyncing = true
                coroutineScope.launch {
                  val success = viewModel.syncWithSpotify()
                  isSyncing = false
                  if (success) {
                    android.widget.Toast.makeText(
                        context,
                        "Synced with Spotify successfully!",
                        android.widget.Toast.LENGTH_SHORT,
                      )
                      .show()
                  } else {
                    android.widget.Toast.makeText(
                        context,
                        "Failed to sync with Spotify.",
                        android.widget.Toast.LENGTH_SHORT,
                      )
                      .show()
                  }
                }
              },
              modifier =
                Modifier.background(
                  androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                  CircleShape,
                ),
            ) {
              if (isSyncing) {
                androidx.compose.material3.CircularProgressIndicator(
                  modifier = Modifier.padding(12.dp),
                  strokeWidth = 2.dp,
                )
              } else {
                Icon(
                  painter = painterResource(R.drawable.sync),
                  contentDescription = "Sync with Spotify",
                )
              }
            }
          }
          IconButton(
            onClick = { isSearching = true },
            modifier =
              Modifier.background(
                androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                CircleShape,
              ),
          ) {
            Icon(painter = painterResource(R.drawable.search), contentDescription = null)
          }
        }
      },
    )

    SnackbarHost(
      hostState = snackbarHostState,
      modifier =
        Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime))
          .align(Alignment.BottomCenter),
    )
  }
}

@Composable
fun LocalPlaylistHeader(
  playlist: Playlist,
  songs: List<PlaylistSong>,
  onShowEditDialog: () -> Unit,
  onShowRemoveDownloadDialog: () -> Unit,
  onshowDeletePlaylistDialog: () -> Unit,
  onStartSearch: () -> Unit,
  onExport: () -> Unit,
  snackbarHostState: SnackbarHostState,
  modifier: Modifier,
) {
  val isNothing = MaterialTheme.isNothingTheme
  val nothingTokens = MaterialTheme.nothing
  val playerConnection = LocalPlayerConnection.current ?: return
  val context = LocalContext.current
  val database = LocalDatabase.current
  val menuState = LocalMenuState.current
  val syncUtils = LocalSyncUtils.current
  val scope = rememberCoroutineScope()
  var showAiModifyDialog by rememberSaveable { mutableStateOf(false) }

  val playlistLength = remember(songs) { songs.fastSumBy { it.song.song.duration } }

  val downloadUtil = LocalDownloadUtil.current
  var downloadState by remember { mutableIntStateOf(Download.STATE_STOPPED) }

  val liked = playlist.playlist.bookmarkedAt != null
  val editable: Boolean = playlist.playlist.isEditable

  val overrideThumbnail = remember { mutableStateOf<String?>(null) }
  var isCustomThumbnail: Boolean =
    playlist.thumbnails.firstOrNull()?.let {
      it.contains("studio_square_thumbnail") || it.contains("content://com.echomusic.music")
    } ?: false

  val result = remember { mutableStateOf<Uri?>(null) }
  var pendingCropDestUri by remember { mutableStateOf<Uri?>(null) }
  var showEditNoteDialog by remember { mutableStateOf(false) }

  val cropLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
      if (res.resultCode == android.app.Activity.RESULT_OK) {
        val output = res.data?.let { UCrop.getOutput(it) } ?: pendingCropDestUri
        if (output != null) result.value = output
      }
    }

  val (darkMode, _) = rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)

  val cropColor = MaterialTheme.colorScheme
  val darkTheme = darkMode == DarkMode.ON || (darkMode == DarkMode.AUTO && isSystemInDarkTheme())

  val editCoverTitle = stringResource(R.string.edit_playlist_cover)
  val playlistSyncedMsg = stringResource(R.string.playlist_synced)
  val pickLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      uri?.let { sourceUri ->
        val destFile =
          java.io.File(context.cacheDir, "playlist_cover_crop_${System.currentTimeMillis()}.jpg")
        val destUri =
          FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", destFile)
        pendingCropDestUri = destUri

        val options =
          UCrop.Options().apply {
            setCompressionFormat(Bitmap.CompressFormat.JPEG)
            setCompressionQuality(90)
            setHideBottomControls(true)
            setToolbarTitle(editCoverTitle)

            setStatusBarLight(!darkTheme)

            setToolbarColor(cropColor.surface.toArgb())
            setToolbarWidgetColor(cropColor.inverseSurface.toArgb())
            setRootViewBackgroundColor(cropColor.surface.toArgb())
            setLogoColor(cropColor.surface.toArgb())
          }

        val intent =
          UCrop.of(sourceUri, destUri)
            .withAspectRatio(1f, 1f)
            .withOptions(options)
            .getIntent(context)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        cropLauncher.launch(intent)
      }
    }

  LaunchedEffect(result.value) {
    val uri = result.value ?: return@LaunchedEffect
    withContext(Dispatchers.IO) {
      when {
        playlist.playlist.browseId == null -> {
          overrideThumbnail.value = uri.toString()
          isCustomThumbnail = true

          database.query { update(playlist.playlist.copy(thumbnailUrl = uri.toString())) }
        }
        else -> {
          val bytes = uriToByteArray(context, uri)
          YouTube.uploadCustomThumbnailLink(playlist.playlist.browseId!!, bytes!!)
            .onSuccess { newThumbnailUrl ->
              overrideThumbnail.value = newThumbnailUrl
              isCustomThumbnail = true

              database.query { update(playlist.playlist.copy(thumbnailUrl = newThumbnailUrl)) }
            }
            .onFailure {
              if (it is ClientRequestException) {
                snackbarHostState.showSnackbar(
                  "Applied locally (${it.response.status.value} ${it.response.status.description})",
                )
              }
              reportException(it)

              overrideThumbnail.value = uri.toString()
              isCustomThumbnail = true
              database.query { update(playlist.playlist.copy(thumbnailUrl = uri.toString())) }
            }
        }
      }
    }
  }

  LaunchedEffect(songs) {
    if (songs.isEmpty()) {
      downloadState = Download.STATE_STOPPED
      return@LaunchedEffect
    }
    downloadUtil.downloads.collect { downloads ->
      downloadState = DownloadUtil.computeDownloadState(songs.map { it.song.id }, downloads)
    }
  }

  Column(
    modifier = modifier.fillMaxWidth().padding(top = 8.dp, bottom = 20.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    if (showEditNoteDialog) {
      ActionPromptDialog(
        title = stringResource(R.string.edit_playlist_cover),
        onDismiss = { showEditNoteDialog = false },
        onConfirm = {
          showEditNoteDialog = false
          pickLauncher.launchSafely(
            PickVisualMediaRequest(mediaType = ActivityResultContracts.PickVisualMedia.ImageOnly),
            context,
          )
        },
        onCancel = { showEditNoteDialog = false },
      ) {
        if (playlist.playlist.browseId != null) {
          Text(
            text = stringResource(R.string.edit_playlist_cover_note),
            style = MaterialTheme.typography.bodyMedium,
          )
          Spacer(Modifier.height(8.dp))
        }
        Text(
          text = stringResource(R.string.edit_playlist_cover_note_wait),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        )
      }
    }

    Box(
      modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
      contentAlignment = Alignment.Center,
    ) {
      val coverShape = RoundedCornerShape(if (isNothing) 20.dp else 8.dp)
      Box(
        modifier =
          Modifier.then(
              if (LocalConfiguration.current.screenWidthDp > 600) Modifier.size(300.dp)
              else Modifier.fillMaxWidth().padding(horizontal = 48.dp).aspectRatio(1f),
            )
            .clip(coverShape)
            .then(
              if (isNothing) Modifier.border(1.dp, nothingTokens.border, coverShape) else Modifier,
            ),
      ) {
        when (playlist.thumbnails.size) {
          0 ->
            Surface(
              modifier = Modifier.fillMaxSize(),
              color =
                if (isNothing) nothingTokens.surface1 else MaterialTheme.colorScheme.surfaceVariant,
            ) {
              Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                  painter = painterResource(R.drawable.queue_music),
                  contentDescription = null,
                  modifier = Modifier.size(80.dp),
                  tint =
                    if (isNothing) nothingTokens.textMuted
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          1 -> {
            AsyncImage(
              model = overrideThumbnail.value ?: playlist.thumbnails[0],
              contentDescription = null,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
            if (editable) {
              OverlayEditButton(
                visible = true,
                alignment = Alignment.BottomEnd,
                onClick = {
                  if (isCustomThumbnail) {
                    menuState.show(
                      {
                        CustomThumbnailMenu(
                          onEdit = {
                            pickLauncher.launchSafely(
                              PickVisualMediaRequest(
                                mediaType = ActivityResultContracts.PickVisualMedia.ImageOnly,
                              ),
                              context,
                            )
                          },
                          onRemove = {
                            when {
                              playlist.playlist.browseId == null -> {
                                overrideThumbnail.value = null
                                database.query {
                                  update(playlist.playlist.copy(thumbnailUrl = null))
                                }
                              }
                              else -> {
                                scope.launch(Dispatchers.IO) {
                                  YouTube.removeThumbnailPlaylist(playlist.playlist.browseId!!)
                                    .onSuccess { newThumbnailUrl ->
                                      overrideThumbnail.value = newThumbnailUrl
                                      database.query {
                                        update(
                                          playlist.playlist.copy(thumbnailUrl = newThumbnailUrl),
                                        )
                                      }
                                    }
                                    .onFailure {
                                      overrideThumbnail.value = null
                                      database.query {
                                        update(playlist.playlist.copy(thumbnailUrl = null))
                                      }
                                    }
                                }
                              }
                            }
                            isCustomThumbnail = false
                          },
                          onDismiss = menuState::dismiss,
                        )
                      },
                    )
                  } else {
                    showEditNoteDialog = true
                  }
                },
              )
            }
          }
          else -> {
            Box(modifier = Modifier.fillMaxSize()) {
              listOf(
                  Alignment.TopStart,
                  Alignment.TopEnd,
                  Alignment.BottomStart,
                  Alignment.BottomEnd,
                )
                .fastForEachIndexed { index, alignment ->
                  AsyncImage(
                    model = playlist.thumbnails.getOrNull(index),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.align(alignment).fillMaxSize(0.5f),
                  )
                }
            }
            if (editable) {
              OverlayEditButton(
                visible = true,
                alignment = Alignment.BottomEnd,
                onClick = {
                  if (isCustomThumbnail) {
                    menuState.show(
                      {
                        CustomThumbnailMenu(
                          onEdit = {
                            pickLauncher.launchSafely(
                              PickVisualMediaRequest(
                                mediaType = ActivityResultContracts.PickVisualMedia.ImageOnly,
                              ),
                              context,
                            )
                          },
                          onRemove = {
                            when {
                              playlist.playlist.browseId == null -> {
                                overrideThumbnail.value = null
                                database.query {
                                  update(playlist.playlist.copy(thumbnailUrl = null))
                                }
                              }
                              else -> {
                                scope.launch(Dispatchers.IO) {
                                  YouTube.removeThumbnailPlaylist(playlist.playlist.browseId!!)
                                    .onSuccess { newThumbnailUrl ->
                                      overrideThumbnail.value = newThumbnailUrl
                                      database.query {
                                        update(
                                          playlist.playlist.copy(thumbnailUrl = newThumbnailUrl),
                                        )
                                      }
                                    }
                                    .onFailure {
                                      overrideThumbnail.value = null
                                      database.query {
                                        update(playlist.playlist.copy(thumbnailUrl = null))
                                      }
                                    }
                                }
                              }
                            }
                            isCustomThumbnail = false
                          },
                          onDismiss = menuState::dismiss,
                        )
                      },
                    )
                  } else {
                    showEditNoteDialog = true
                  }
                },
              )
            }
          }
        }
      }
    }

    Text(
      text = if (isNothing) playlist.playlist.name.uppercase() else playlist.playlist.name,
      style =
        if (isNothing) NothingTextStyles.screenTitle.copy(fontSize = 24.sp)
        else MaterialTheme.typography.headlineSmall,
      color = if (isNothing) nothingTokens.textPrimary else MaterialTheme.colorScheme.onSurface,
      fontWeight = FontWeight.Bold,
      textAlign = TextAlign.Center,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 32.dp),
    )

    Spacer(modifier = Modifier.height(12.dp))

    val songCount =
      if (playlist.songCount == 0 && (playlist.playlist.remoteSongCount ?: 0) != null) {
        (playlist.playlist.remoteSongCount ?: 0)
      } else {
        playlist.songCount
      }
    val statsText = buildString {
      append(pluralStringResource(R.plurals.n_song, songCount, songCount))
      if (playlistLength > 0) {
        append(" • ")
        append(makeTimeString(playlistLength * 1000L))
      }
    }
    Text(
      text = if (isNothing) statsText.uppercase() else statsText,
      style = if (isNothing) NothingTextStyles.monoIndex else MaterialTheme.typography.bodyMedium,
      color =
        if (isNothing) nothingTokens.textSecondary
        else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TextButton(
        onClick = {
          playerConnection.playQueue(
            ListQueue(
              title = playlist.playlist.name,
              sourceKey = "local-playlist:${playlist.playlist.id}",
              items = songs.map { it.song.toMediaItem() },
            ),
          )
        },
        modifier = Modifier.weight(1f).height(48.dp),
        shape = CircleShape,
        colors =
          androidx.compose.material3.ButtonDefaults.textButtonColors(
            containerColor =
              if (isNothing) nothingTokens.textPrimary else MaterialTheme.colorScheme.primary,
            contentColor =
              if (isNothing) nothingTokens.canvas else MaterialTheme.colorScheme.onPrimary,
          ),
      ) {
        Icon(
          painter = painterResource(R.drawable.play),
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
          text =
            if (isNothing) stringResource(R.string.play).uppercase()
            else stringResource(R.string.play),
          style =
            if (isNothing) NothingTextStyles.monoBadge else MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
        )
      }

      echo.music.iad1tya.ui.component.MixPlayButton {
        playerConnection.playQueue(
          ListQueue(
            title = playlist.playlist.name,
            sourceKey = "local-playlist:${playlist.playlist.id}",
            items =
              songs.map { it.song.toMediaItem() }.let { all ->
                val at = if (all.isEmpty()) 0 else kotlin.random.Random.nextInt(all.size)
                all.drop(at) + all.take(at)
              },
          ),
        )
      }

      TextButton(
        onClick = {
          playerConnection.playQueue(
            ListQueue(
              title = playlist.playlist.name,
              sourceKey = "local-playlist:${playlist.playlist.id}",
              items = songs.shuffled().map { it.song.toMediaItem() },
            ),
          )
        },
        modifier = Modifier.weight(1f).height(48.dp),
        shape = CircleShape,
        border = if (isNothing) BorderStroke(1.dp, nothingTokens.border) else null,
        colors =
          androidx.compose.material3.ButtonDefaults.textButtonColors(
            containerColor =
              if (isNothing) nothingTokens.surface2 else MaterialTheme.colorScheme.surfaceVariant,
            contentColor =
              if (isNothing) nothingTokens.textPrimary
              else MaterialTheme.colorScheme.onSurfaceVariant,
          ),
      ) {
        Icon(
          painter = painterResource(R.drawable.shuffle),
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
          text =
            if (isNothing) stringResource(R.string.shuffle).uppercase()
            else stringResource(R.string.shuffle),
          style =
            if (isNothing) NothingTextStyles.monoBadge else MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Surface(
        onClick = {
          menuState.show {
            LocalPlaylistMenu(
              playlist = playlist,
              songs = songs,
              context = context,
              downloadState = downloadState,
              onEdit = onShowEditDialog,
              onSync = {
                scope.launch(Dispatchers.IO) {
                  val playlistPage =
                    YouTube.playlist(playlist.playlist.browseId!!).completed().getOrNull()
                      ?: return@launch
                  // An empty page is a failed fetch, not an empty playlist: clearing here would
                  // wipe everything the user has.
                  if (playlistPage.songs.isEmpty()) return@launch
                  database.transaction {
                    clearPlaylist(playlist.id)
                    playlistPage.songs
                      .map(SongItem::toMediaMetadata)
                      .onEach(::insert)
                      .mapIndexed { position, song ->
                        PlaylistSongMap(
                          songId = song.id,
                          playlistId = playlist.id,
                          position = position,
                          setVideoId = song.setVideoId,
                        )
                      }
                      .forEach(::insert)
                  }
                }
                scope.launch(Dispatchers.Main) { snackbarHostState.showSnackbar(playlistSyncedMsg) }
              },
              onDelete = onshowDeletePlaylistDialog,
              onModifyWithAi = { showAiModifyDialog = true },
              onDownload = {
                val downloads = downloadUtil.downloads.value
                val missingSongs = songs.filter { song ->
                  !DownloadUtil.hasDownload(song.song.id, downloads)
                }
                if (missingSongs.isNotEmpty()) {
                  missingSongs.forEach { song ->
                    val downloadRequest =
                      DownloadRequest.Builder(song.song.id, song.song.id.toUri())
                        .setCustomCacheKey(song.song.id)
                        .setData(song.song.song.title.toByteArray())
                        .build()
                    DownloadService.sendAddDownload(
                      context,
                      ExoDownloadService::class.java,
                      downloadRequest,
                      false,
                    )
                  }
                } else if (downloadState == Download.STATE_COMPLETED) {
                  onShowRemoveDownloadDialog()
                } else {
                  songs.forEach { song ->
                    DownloadService.sendRemoveDownload(
                      context,
                      ExoDownloadService::class.java,
                      song.song.id,
                      false,
                    )
                  }
                }
              },
              onExport = { onExport() },
              onQueue = {
                playerConnection.addToQueue(items = songs.map { it.song.toMediaItem() })
              },
              onDismiss = { menuState.dismiss() },
            )
          }
        },
        shape = CircleShape,
        color = if (isNothing) nothingTokens.surface1 else MaterialTheme.colorScheme.surfaceVariant,
        border = if (isNothing) BorderStroke(1.dp, nothingTokens.border) else null,
        modifier = Modifier.size(48.dp),
      ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Icon(
            painter = painterResource(R.drawable.more_vert),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint =
              if (isNothing) nothingTokens.textPrimary
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    Spacer(Modifier.height(24.dp))

    val staticDescription =
      remember(songCount, playlistLength) {
        val name = playlist.playlist.name
        val trackCountText =
          context.resources.getQuantityString(R.plurals.n_song, songCount, songCount)
        "$name is a custom playlist featuring $trackCountText.${
                if (playlistLength > 0) " Combined duration is ${makeTimeString(playlistLength * 1000L)}." else ""
            }"
      }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
      Text(
        text =
          if (isNothing) stringResource(R.string.about_playlist).uppercase()
          else stringResource(R.string.about_playlist),
        style =
          if (isNothing) NothingTextStyles.sectionHeader else MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = if (isNothing) nothingTokens.textPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = 8.dp),
      )

      ExpandableText(text = staticDescription, runs = null, collapsedMaxLines = 3)
    }

    if (isNothing) {
      Spacer(Modifier.height(16.dp))
      echo.music.iad1tya.ui.component.NothingDottedDivider(
        modifier = Modifier.padding(horizontal = 24.dp),
      )
    }
  }

  if (showAiModifyDialog) {
    AiModifyPlaylistDialog(
      playlistId = playlist.id,
      currentSongs = songs,
      onDismiss = { showAiModifyDialog = false },
    )
  }
}

@Composable
private fun MetadataChip(icon: Int, text: String, modifier: Modifier = Modifier) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        painter = painterResource(icon),
        contentDescription = null,
        modifier = Modifier.size(16.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
    }
  }
}

fun uriToByteArray(context: Context, uri: Uri): ByteArray? {
  return try {
    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
  } catch (_: SecurityException) {
    null
  }
}
