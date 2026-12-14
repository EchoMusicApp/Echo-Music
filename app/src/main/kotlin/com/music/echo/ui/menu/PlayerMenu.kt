package echo.music.iad1tya.ui.menu

import android.content.Context
import android.content.res.Configuration
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import com.music.echo.ui.component.SongDnaBottomSheet
import com.music.innertube.models.PODCAST_BROWSE_PREFIX
import com.music.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.LocalDownloadUtil
import echo.music.iad1tya.LocalListenTogetherManager
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.EnableExportAsMp3Key
import echo.music.iad1tya.constants.ExportDirectoryUriKey
import echo.music.iad1tya.constants.ExportedSongIdsKey
import echo.music.iad1tya.constants.ExportingSongIdsKey
import echo.music.iad1tya.constants.ListItemHeight
import echo.music.iad1tya.constants.QueueEditLockKey
import echo.music.iad1tya.constants.ShowLyricsOnPlayerKey
import echo.music.iad1tya.constants.VarispeedKey
import echo.music.iad1tya.listentogether.ConnectionState
import echo.music.iad1tya.listentogether.ListenTogetherEvent
import echo.music.iad1tya.models.MediaMetadata
import echo.music.iad1tya.playback.ExoDownloadService
import echo.music.iad1tya.ui.component.BottomSheetState
import echo.music.iad1tya.ui.component.DefaultDialog
import echo.music.iad1tya.ui.component.ListDialog
import echo.music.iad1tya.ui.component.Material3MenuGroup
import echo.music.iad1tya.ui.component.Material3MenuItemData
import echo.music.iad1tya.ui.component.NewAction
import echo.music.iad1tya.ui.component.NewActionGrid
import echo.music.iad1tya.utils.PodcastProgress
import echo.music.iad1tya.utils.rememberPreference
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.round

@Composable
fun PlayerMenu(
  mediaMetadata: MediaMetadata?,
  navController: NavController,
  playerBottomSheetState: BottomSheetState,
  isQueueTrigger: Boolean? = false,
  isQueueLocked: Boolean? = null,
  inSelectMode: Boolean = false,
  onShowDetailsDialog: () -> Unit,
  onClearQueue: (() -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  mediaMetadata ?: return
  val context = LocalContext.current
  val database = LocalDatabase.current
  val playerConnection = LocalPlayerConnection.current ?: return

  val audioManager = remember {
    context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
  }
  var systemVolume by remember {
    androidx.compose.runtime.mutableFloatStateOf(
      audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat(),
    )
  }
  var maxSystemVolume by remember {
    androidx.compose.runtime.mutableFloatStateOf(
      audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).toFloat(),
    )
  }

  androidx.compose.runtime.DisposableEffect(context) {
    val volumeChangeReceiver =
      object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: android.content.Intent) {
          if (intent.action == "android.media.VOLUME_CHANGED_ACTION") {
            val streamType = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
            if (streamType == android.media.AudioManager.STREAM_MUSIC) {
              systemVolume =
                audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC).toFloat()
              maxSystemVolume =
                audioManager.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).toFloat()
            }
          }
        }
      }
    context.registerReceiver(
      volumeChangeReceiver,
      android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
    )
    onDispose { context.unregisterReceiver(volumeChangeReceiver) }
  }

  val castHandler =
    remember(playerConnection) {
      try {
        playerConnection.service.castConnectionHandler
      } catch (e: Exception) {
        null
      }
    }
  val varispeedMode by rememberPreference(VarispeedKey, defaultValue = false)
  var showSpeedDialog by rememberSaveable { mutableStateOf(false) }

  val isCasting by castHandler?.isCasting?.collectAsState() ?: remember { mutableStateOf(false) }
  val castVolume by
    castHandler?.castVolume?.collectAsState() ?: remember { mutableFloatStateOf(1f) }
  val castDeviceName by
    castHandler?.castDeviceName?.collectAsState() ?: remember { mutableStateOf<String?>(null) }

  val isEpisode = mediaMetadata.let { metadata ->
    val durationMs = maxOf(playerConnection.player.duration, metadata.duration * 1000L)
    PodcastProgress.get(metadata.id) != null ||
      PodcastProgress.isEpisode(metadata, durationMs) ||
      metadata.musicVideoType == MUSIC_VIDEO_TYPE_PODCAST_EPISODE ||
      metadata.artists.any { it.id?.startsWith(PODCAST_BROWSE_PREFIX) == true }
  }

  val librarySong by database.song(mediaMetadata.id).collectAsState(initial = null)
  val coroutineScope = rememberCoroutineScope()

  val download by
    LocalDownloadUtil.current.getDownload(mediaMetadata.id).collectAsState(initial = null)

  val artists = remember(mediaMetadata.artists) { mediaMetadata.artists.filter { it.id != null } }

  var showChoosePlaylistDialog by rememberSaveable { mutableStateOf(false) }

  val (enableExportAsMp3) = rememberPreference(key = EnableExportAsMp3Key, defaultValue = false)
  val (exportDirectoryUri) = rememberPreference(key = ExportDirectoryUriKey, defaultValue = "")
  val (exportingSongIds) = rememberPreference(key = ExportingSongIdsKey, defaultValue = "")
  val (exportedSongIds) = rememberPreference(key = ExportedSongIdsKey, defaultValue = "")
  val (showLyricsOnPlayer, onShowLyricsOnPlayerChange) =
    rememberPreference(key = ShowLyricsOnPlayerKey, defaultValue = false)

  val (exportProgressString) =
    rememberPreference(key = echo.music.iad1tya.constants.ExportProgressKey, defaultValue = "")
  val exportProgress =
    remember(exportProgressString, mediaMetadata.id) {
      exportProgressString
        .split(',')
        .find { it.startsWith("${mediaMetadata.id}:") }
        ?.split(':')
        ?.getOrNull(1)
        ?.toIntOrNull() ?: 0
    }

  val isExporting =
    remember(exportingSongIds, mediaMetadata.id) {
      exportingSongIds.split(",").contains(mediaMetadata.id)
    }
  val isExported =
    remember(exportedSongIds, mediaMetadata.id) {
      exportedSongIds.split(",").contains(mediaMetadata.id)
    }

  var showReExportDialog by
    androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
  if (showReExportDialog) {
    androidx.compose.material3.AlertDialog(
      onDismissRequest = { showReExportDialog = false },
      title = { androidx.compose.material3.Text("Re-export") },
      text = { androidx.compose.material3.Text("Wanna re-export it again?") },
      confirmButton = {
        androidx.compose.material3.Button(
          onClick = {
            showReExportDialog = false
            if (exportDirectoryUri.isBlank()) {
              android.widget.Toast.makeText(
                  context,
                  context.getString(R.string.export_directory_not_set),
                  android.widget.Toast.LENGTH_SHORT,
                )
                .show()
              onDismiss()
            } else {
              onDismiss()
              echo.music.iad1tya.playback.AudioExportService.start(
                context = context,
                songId = mediaMetadata.id,
                songTitle = mediaMetadata.title,
                songArtist = artists.joinToString(", ") { it.name },
                songAlbum = mediaMetadata.album?.title ?: "",
                artworkUrl = mediaMetadata.thumbnailUrl ?: "",
                targetDirectoryUri = exportDirectoryUri,
              )
            }
          },
        ) {
          androidx.compose.material3.Text("Yes")
        }
      },
      dismissButton = {
        androidx.compose.material3.OutlinedButton(onClick = { showReExportDialog = false }) {
          androidx.compose.material3.Text("No")
        }
      },
    )
  }

  var showAudioDeviceBottomSheet by rememberSaveable { mutableStateOf(false) }
  if (showAudioDeviceBottomSheet) {
    echo.music.iad1tya.echomusic.AudioDeviceBottomSheet(
      onDismiss = { showAudioDeviceBottomSheet = false },
    )
  }

  var showClearQueueDialog by rememberSaveable { mutableStateOf(false) }
  if (showClearQueueDialog) {
    DefaultDialog(
      onDismiss = { showClearQueueDialog = false },
      icon = {
        Icon(
          painter = painterResource(R.drawable.clear_all),
          contentDescription = null,
          modifier = Modifier.size(24.dp),
        )
      },
      title = { Text(stringResource(R.string.clear_queue)) },
      buttons = {
        TextButton(onClick = { showClearQueueDialog = false }) {
          Text(stringResource(R.string.cancel))
        }
        Spacer(Modifier.width(8.dp))
        Button(
          onClick = {
            showClearQueueDialog = false
            onDismiss()
            playerConnection.clearQueue()
          },
        ) {
          Text(stringResource(R.string.clear))
        }
      },
    ) {
      Text(
        text = stringResource(R.string.clear_queue_confirm),
        style = MaterialTheme.typography.bodyMedium,
      )
    }
  }


  val listenTogetherManager = LocalListenTogetherManager.current
  val ringtoneViewModel = echo.music.iad1tya.LocalRingtoneViewModel.current
  val isListenTogetherGuest by
    listenTogetherManager?.guestPlaybackRestricted?.collectAsState(initial = false)
      ?: remember { mutableStateOf(false) }
  val pendingSuggestions by
    listenTogetherManager?.pendingSuggestions?.collectAsState(initial = emptyList())
      ?: remember { mutableStateOf(emptyList()) }

  AddToPlaylistDialog(
    isVisible = showChoosePlaylistDialog,
    onGetSong = {
      database.transaction { insert(mediaMetadata) }
      listOf(mediaMetadata.id)
    },
    onDismiss = { showChoosePlaylistDialog = false },
  )

  var showSelectArtistDialog by rememberSaveable { mutableStateOf(false) }

  if (showSelectArtistDialog) {
    ListDialog(
      onDismiss = { showSelectArtistDialog = false },
    ) {
      items(artists) { artist ->
        Box(
          contentAlignment = Alignment.CenterStart,
          modifier =
            Modifier.fillParentMaxWidth()
              .height(ListItemHeight)
              .clickable {
                navController.navigate("artist/${artist.id}")
                showSelectArtistDialog = false
                playerBottomSheetState.collapseSoft()
                onDismiss()
              }
              .padding(horizontal = 24.dp),
        ) {
          Text(
            text = artist.name,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }

  var showSongDnaDialog by rememberSaveable { mutableStateOf(false) }

  if (showSongDnaDialog) {
    SongDnaBottomSheet(
      mediaMetadata = mediaMetadata,
      navController = navController,
      onDismiss = { showSongDnaDialog = false },
    )
  }

  var showPitchTempoDialog by rememberSaveable { mutableStateOf(false) }

  if (showSpeedDialog) {
    SpeedDialog(
      onDismiss = { showSpeedDialog = false },
    )
  }

  if (showPitchTempoDialog) {
    TempoPitchDialog(
      onDismiss = { showPitchTempoDialog = false },
    )
  }

  if (isQueueTrigger != true) {
    if (isCasting && castDeviceName != null) {
      Column(
        modifier =
          Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 24.dp, bottom = 6.dp),
      ) {
        Row(
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        ) {
          Icon(
            painter = painterResource(R.drawable.cast),
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.primary,
          )
          Spacer(modifier = Modifier.width(10.dp))
          Text(
            text = stringResource(R.string.casting_to, castDeviceName ?: ""),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
    }
  }

  val configuration = LocalConfiguration.current
  val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT

  LazyColumn(
    contentPadding =
      PaddingValues(
        start = 0.dp,
        top = 0.dp,
        end = 0.dp,
        bottom = 8.dp + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding(),
      ),
  ) {
    item {
      val startingRadioText = stringResource(R.string.starting_radio)
      NewActionGrid(
        actions =
          listOfNotNull(
            if (!isListenTogetherGuest) {
              NewAction(
                icon = {
                  Icon(
                    painter = painterResource(R.drawable.radio),
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                },
                text = stringResource(R.string.start_an_radio),
                onClick = {
                  Toast.makeText(context, startingRadioText, Toast.LENGTH_SHORT).show()
                  playerConnection.startRadioSeamlessly()
                  onDismiss()
                },
              )
            } else null,
            NewAction(
              icon = {
                Icon(
                  painter = painterResource(R.drawable.playlist_add),
                  contentDescription = null,
                  modifier = Modifier.size(32.dp),
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              },
              text = stringResource(R.string.add_to_an_playlist),
              onClick = { showChoosePlaylistDialog = true },
            ),
            NewAction(
              icon = {
                Icon(
                  painter = painterResource(R.drawable.share),
                  contentDescription = null,
                  modifier = Modifier.size(32.dp),
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              },
              text = stringResource(R.string.share),
              onClick = {
                val intent =
                  android.content.Intent().apply {
                    action = android.content.Intent.ACTION_SEND
                    type = "text/plain"
                    putExtra(
                      android.content.Intent.EXTRA_TEXT,
                      "https://share.echomusic.fun/watch?v=${mediaMetadata.id}",
                    )
                  }
                context.startActivity(android.content.Intent.createChooser(intent, null))
                onDismiss()
              },
            ),
          ),
        columns = if (isListenTogetherGuest) 2 else 3,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 16.dp),
      )
    }

    item {
      Material3MenuGroup(
        items =
          buildList {
            if (artists.isNotEmpty()) {
              add(
                Material3MenuItemData(
                  title = { Text(text = stringResource(R.string.view_artist)) },
                  description = {
                    Text(
                      text = mediaMetadata.artists.joinToString { it.name },
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  icon = {
                    Icon(
                      painter = painterResource(R.drawable.artist),
                      contentDescription = null,
                      modifier = Modifier.size(24.dp),
                    )
                  },
                  onClick = {
                    if (mediaMetadata.artists.size == 1) {
                      navController.navigate("artist/${mediaMetadata.artists[0].id}")
                      playerBottomSheetState.collapseSoft()
                      onDismiss()
                    } else {
                      showSelectArtistDialog = true
                    }
                  },
                ),
              )
            }
            if (mediaMetadata.album != null) {
              add(
                Material3MenuItemData(
                  title = { Text(text = stringResource(R.string.view_album)) },
                  description = {
                    Text(
                      text = mediaMetadata.album!!.title,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  icon = {
                    Icon(
                      painter = painterResource(R.drawable.album),
                      contentDescription = null,
                      modifier = Modifier.size(24.dp),
                    )
                  },
                  onClick = {
                    navController.navigate("album/${mediaMetadata.album!!.id}")
                    playerBottomSheetState.collapseSoft()
                    onDismiss()
                  },
                ),
              )
            }

            val isInLibrary = librarySong?.song?.inLibrary != null
            val infiniteTransition = rememberInfiniteTransition()
            val animatedColor by
              infiniteTransition.animateColor(
                initialValue = MaterialTheme.colorScheme.primary,
                targetValue = MaterialTheme.colorScheme.tertiary,
                animationSpec =
                  infiniteRepeatable(
                    animation = tween(400, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse,
                  ),
                label = "dnaColor",
              )

            add(
              Material3MenuItemData(
                title = {
                  Text(text = "Song DNA", color = animatedColor, fontWeight = FontWeight.Bold)
                },
                icon = {
                  androidx.compose.foundation.Image(
                    painter = painterResource(R.drawable.songdna),
                    contentDescription = null,
                    modifier =
                      Modifier.size(24.dp).clip(androidx.compose.foundation.shape.CircleShape),
                  )
                },
                onClick = {
                  showSongDnaDialog = true
                },
              ),
            )
            add(
              Material3MenuItemData(
                title = { Text(text = "Spinn Connect") },
                icon = {
                  Icon(
                    painter = painterResource(R.drawable.ic_echo_connect),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                  )
                },
                onClick = { showAudioDeviceBottomSheet = true },
              ),
            )
            add(
              Material3MenuItemData(
                title = {
                  Text(
                    text =
                      stringResource(
                        if (isInLibrary) R.string.remove_from_library else R.string.add_to_library,
                      ),
                  )
                },
                icon = {
                  Icon(
                    painter =
                      painterResource(
                        if (isInLibrary) R.drawable.library_add_check else R.drawable.library_add,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                  )
                },
                onClick = {
                  playerConnection.toggleLibrary()
                  onDismiss()
                },
              ),
            )
            add(
              Material3MenuItemData(
                customComposable = {
                  echo.music.iad1tya.ui.component.CastButton(asMenuItem = true)
                },
              ),
            )

            add(
              Material3MenuItemData(
                title = { Text(text = "Ambient Mode") },
                icon = {
                  Icon(
                    painter = painterResource(R.drawable.fullscreen),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                  )
                },
                onClick = {
                  navController.navigate("ambient_mode")
                  playerBottomSheetState.collapseSoft()
                  onDismiss()
                },
              ),
            )
            if (!isEpisode) {
              add(
                Material3MenuItemData(
                  title = { Text(text = if (showLyricsOnPlayer) "Hide Lyrics" else "Show Lyrics") },
                  icon = {
                    Icon(
                      painter = painterResource(R.drawable.lyrics),
                      contentDescription = null,
                      modifier = Modifier.size(24.dp),
                    )
                  },
                  onClick = {
                    onShowLyricsOnPlayerChange(!showLyricsOnPlayer)
                    onDismiss()
                  },
                ),
              )
            }

            val (queueLockedPref) = rememberPreference(QueueEditLockKey, defaultValue = false)
            val effectiveQueueLocked = isQueueLocked ?: queueLockedPref

            val timeline = playerConnection.player.currentTimeline
            val currentIdx = playerConnection.player.currentMediaItemIndex
            val hasUpcomingSongs =
              !timeline.isEmpty &&
                currentIdx != C.INDEX_UNSET &&
                timeline.getNextWindowIndex(
                  currentIdx,
                  Player.REPEAT_MODE_OFF,
                  playerConnection.player.shuffleModeEnabled,
                ) != C.INDEX_UNSET
            if (
              !isListenTogetherGuest && !effectiveQueueLocked && !inSelectMode && hasUpcomingSongs
            ) {
              add(
                Material3MenuItemData(
                  title = { Text(text = stringResource(R.string.clear_queue)) },
                  icon = {
                    Icon(
                      painter = painterResource(R.drawable.clear_all),
                      contentDescription = null,
                      modifier = Modifier.size(24.dp),
                    )
                  },
                  onClick = {
                    if (onClearQueue != null) {
                      onClearQueue()
                      onDismiss()
                    } else {
                      showClearQueueDialog = true
                    }
                  },
                ),
              )
            }
          },
      )
    }

    item { Spacer(modifier = Modifier.height(12.dp)) }

    item {
      Material3MenuGroup(
        items =
          listOf(
            when (download?.state) {
              Download.STATE_COMPLETED -> {
                Material3MenuItemData(
                  title = { Text(text = stringResource(R.string.remove_download)) },
                  icon = {
                    Icon(
                      painter = painterResource(R.drawable.offline),
                      contentDescription = null,
                      modifier = Modifier.size(24.dp),
                    )
                  },
                  onClick = {
                    DownloadService.sendRemoveDownload(
                      context,
                      ExoDownloadService::class.java,
                      mediaMetadata.id,
                      false,
                    )
                  },
                )
              }
              Download.STATE_QUEUED,
              Download.STATE_DOWNLOADING -> {
                Material3MenuItemData(
                  title = { Text(text = stringResource(R.string.downloading)) },
                  icon = {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                  },
                  onClick = {
                    DownloadService.sendRemoveDownload(
                      context,
                      ExoDownloadService::class.java,
                      mediaMetadata.id,
                      false,
                    )
                  },
                )
              }
              else -> {
                Material3MenuItemData(
                  title = { Text(text = stringResource(R.string.action_download)) },
                  icon = {
                    Icon(
                      painter = painterResource(R.drawable.download),
                      contentDescription = null,
                      modifier = Modifier.size(24.dp),
                    )
                  },
                  onClick = {
                    database.transaction { insert(mediaMetadata) }
                    val downloadRequest =
                      DownloadRequest.Builder(mediaMetadata.id, mediaMetadata.id.toUri())
                        .setCustomCacheKey(mediaMetadata.id)
                        .setData(mediaMetadata.title.toByteArray())
                        .build()
                    DownloadService.sendAddDownload(
                      context,
                      ExoDownloadService::class.java,
                      downloadRequest,
                      false,
                    )
                  },
                )
              }
            },
          ),
      )
    }

    if (enableExportAsMp3) {
      item { Spacer(modifier = Modifier.height(12.dp)) }
      item {
        Material3MenuGroup(
          items =
            listOf(
              when {
                isExported ->
                  Material3MenuItemData(
                    title = { Text(text = stringResource(R.string.action_exported)) },
                    icon = {
                      Icon(
                        painter = painterResource(R.drawable.folder_managed),
                        contentDescription = null,
                      )
                    },
                    onClick = { showReExportDialog = true },
                  )
                isExporting ->
                  Material3MenuItemData(
                    title = {
                      Text(text = "${stringResource(R.string.exporting)} $exportProgress%")
                    },
                    icon = {
                      CircularProgressIndicator(
                        progress = { exportProgress / 100f },
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.dp,
                        trackColor =
                          androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant,
                      )
                    },
                    onClick = {},
                  )
                else ->
                  Material3MenuItemData(
                    title = { Text(text = stringResource(R.string.action_export)) },
                    description = { Text(text = stringResource(R.string.export_desc)) },
                    icon = {
                      Icon(
                        painter = painterResource(R.drawable.file_export),
                        contentDescription = null,
                      )
                    },
                    onClick = {
                      if (exportDirectoryUri.isBlank()) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.export_directory_not_set),
                            android.widget.Toast.LENGTH_SHORT,
                          )
                          .show()
                        onDismiss()
                      } else {
                        onDismiss()
                        echo.music.iad1tya.playback.AudioExportService.start(
                          context = context,
                          songId = mediaMetadata.id,
                          songTitle = mediaMetadata.title,
                          songArtist = artists.joinToString(", ") { it.name },
                          songAlbum = mediaMetadata.album?.title ?: "",
                          artworkUrl = mediaMetadata.thumbnailUrl ?: "",
                          targetDirectoryUri = exportDirectoryUri,
                        )
                      }
                    },
                  )
              },
            ),
        )
      }
    }

    item { Spacer(modifier = Modifier.height(12.dp)) }

    item {
      Material3MenuGroup(
        items =
          listOf(
            Material3MenuItemData(
              title = { Text(text = "Set as Ringtone") },
              icon = {
                Icon(
                  painter = painterResource(R.drawable.notification),
                  contentDescription = null,
                  modifier = Modifier.size(24.dp),
                )
              },
              onClick = {
                if (ringtoneViewModel.hasSettingsPermission(context)) {
                  ringtoneViewModel.showTrimmer(
                    mediaMetadata.id,
                    mediaMetadata.title,
                    mediaMetadata.artists.joinToString { it.name },
                    mediaMetadata.duration,
                  )
                } else {
                  ringtoneViewModel.requestSettingsPermission(context)
                }
                onDismiss()
              },
            ),
          ),
      )
    }

    item { Spacer(modifier = Modifier.height(12.dp)) }

    item {
      Material3MenuGroup(
        items =
          buildList {
            if (isListenTogetherGuest) {
              add(
                Material3MenuItemData(
                  title = { Text(text = stringResource(R.string.resync)) },
                  icon = {
                    Icon(
                      painter = painterResource(R.drawable.replay),
                      contentDescription = null,
                      modifier = Modifier.size(24.dp),
                    )
                  },
                  onClick = {
                    listenTogetherManager?.requestSync()
                    onDismiss()
                  },
                ),
              )
            }
          },
      )
    }

    item { Spacer(modifier = Modifier.height(12.dp)) }

    item {
      Material3MenuGroup(
        items =
          buildList {
            add(
              Material3MenuItemData(
                title = { Text(text = stringResource(R.string.details)) },
                description = { Text(text = stringResource(R.string.details_desc)) },
                icon = {
                  Icon(
                    painter = painterResource(R.drawable.info),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                  )
                },
                onClick = {
                  onShowDetailsDialog()
                  onDismiss()
                },
              ),
            )

            if (isQueueTrigger != true) {
              add(
                Material3MenuItemData(
                  title = { Text(text = stringResource(R.string.equalizer)) },
                  description = { Text(text = stringResource(R.string.equalizer_desc)) },
                  icon = {
                    Icon(
                      painter = painterResource(R.drawable.equalizer),
                      contentDescription = null,
                      modifier = Modifier.size(24.dp),
                    )
                  },
                  onClick = {
                    navController.navigate("equalizer")
                    onDismiss()
                  },
                ),
              )
              add(
                Material3MenuItemData(
                  title = { Text(text = stringResource(R.string.advanced)) },
                  description = { Text(text = stringResource(R.string.advanced_desc)) },
                  icon = {
                    Icon(
                      painter = painterResource(R.drawable.tune),
                      contentDescription = null,
                      modifier = Modifier.size(24.dp),
                    )
                  },
                  onClick = {
                    if (!varispeedMode) showPitchTempoDialog = true else showSpeedDialog = true
                  },
                ),
              )
            }
          },
      )
    }
  }
}

@Composable
fun TempoPitchDialog(onDismiss: () -> Unit) {
  val playerConnection = LocalPlayerConnection.current ?: return
  var tempo by remember { mutableFloatStateOf(playerConnection.player.playbackParameters.speed) }
  var transposeValue by remember {
    mutableIntStateOf(round(12 * log2(playerConnection.player.playbackParameters.pitch)).toInt())
  }
  val updatePlaybackParameters = {
    playerConnection.player.playbackParameters =
      PlaybackParameters(tempo, 2f.pow(transposeValue.toFloat() / 12))
  }
  val listenTogetherManager = echo.music.iad1tya.LocalListenTogetherManager.current
  val isInRoom = listenTogetherManager?.isInRoom ?: false

  androidx.compose.ui.window.Dialog(
    properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    onDismissRequest = onDismiss,
  ) {
    androidx.compose.material3.Card(
      modifier = Modifier.fillMaxWidth().padding(24.dp),
      shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
      colors =
        androidx.compose.material3.CardDefaults.cardColors(
          containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface,
        ),
      elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 8.dp),
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
      ) {
        Text(
          text = stringResource(R.string.tempo_and_pitch),
          style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
          fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
          color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.padding(bottom = 24.dp),
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (!isInRoom) {
            androidx.compose.material3.Card(
              shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
              colors =
                androidx.compose.material3.CardDefaults.cardColors(
                  containerColor =
                    androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
              elevation =
                androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Box(modifier = Modifier.padding(vertical = 12.dp)) {
                ValueAdjuster(
                  icon = R.drawable.speed,
                  currentValue = tempo,
                  values = (0..35).map { round((0.25f + it * 0.05f) * 100) / 100 },
                  onValueUpdate = {
                    tempo = it
                    updatePlaybackParameters()
                  },
                  valueText = { "x$it" },
                )
              }
            }
          }
          androidx.compose.material3.Card(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
            colors =
              androidx.compose.material3.CardDefaults.cardColors(
                containerColor =
                  androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh,
              ),
            elevation =
              androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Box(modifier = Modifier.padding(vertical = 12.dp)) {
              ValueAdjuster(
                icon = R.drawable.discover_tune,
                currentValue = transposeValue,
                values = (-12..12).toList(),
                onValueUpdate = {
                  transposeValue = it
                  updatePlaybackParameters()
                },
                valueText = { "${if (it > 0) "+" else ""}$it" },
              )
            }
          }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
        ) {
          TextButton(
            onClick = {
              tempo = 1f
              transposeValue = 0
              updatePlaybackParameters()
            },
          ) {
            Text(stringResource(R.string.reset))
          }
          Spacer(modifier = Modifier.width(8.dp))
          TextButton(onClick = onDismiss) {
            Text(stringResource(android.R.string.ok))
          }
        }
      }
    }
  }
}

@Composable
fun <T> ValueAdjuster(
  @DrawableRes icon: Int,
  currentValue: T,
  values: List<T>,
  onValueUpdate: (T) -> Unit,
  valueText: (T) -> String,
  modifier: Modifier = Modifier,
) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp),
  ) {
    Icon(
      painter = painterResource(icon),
      contentDescription = null,
      modifier = Modifier.size(28.dp),
    )

    Spacer(modifier = Modifier.weight(1f))

    IconButton(
      enabled = currentValue != values.first(),
      onClick = { onValueUpdate(values[values.indexOf(currentValue) - 1]) },
    ) {
      Icon(
        painter = painterResource(R.drawable.remove),
        contentDescription = null,
      )
    }

    Text(
      text = valueText(currentValue),
      style = MaterialTheme.typography.titleMedium,
      textAlign = TextAlign.Center,
      modifier = Modifier.width(80.dp),
    )

    IconButton(
      enabled = currentValue != values.last(),
      onClick = { onValueUpdate(values[values.indexOf(currentValue) + 1]) },
    ) {
      Icon(
        painter = painterResource(R.drawable.add),
        contentDescription = null,
      )
    }
  }
}

@Composable
fun SpeedDialog(onDismiss: () -> Unit) {
  val playerConnection = LocalPlayerConnection.current ?: return
  var speed by remember { mutableFloatStateOf(playerConnection.player.playbackParameters.speed) }
  val updatePlaybackParameters = {
    playerConnection.player.playbackParameters = PlaybackParameters(speed, speed)
  }
  val listenTogetherManager = echo.music.iad1tya.LocalListenTogetherManager.current
  val isInRoom = listenTogetherManager?.isInRoom ?: false

  androidx.compose.ui.window.Dialog(
    properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    onDismissRequest = onDismiss,
  ) {
    androidx.compose.material3.Card(
      modifier = Modifier.fillMaxWidth().padding(24.dp),
      shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
      colors =
        androidx.compose.material3.CardDefaults.cardColors(
          containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface,
        ),
      elevation = androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 8.dp),
    ) {
      Column(
        modifier = Modifier.padding(24.dp),
      ) {
        Text(
          text = stringResource(R.string.speed),
          style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
          fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
          color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.padding(bottom = 24.dp),
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (!isInRoom) {
            androidx.compose.material3.Card(
              shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
              colors =
                androidx.compose.material3.CardDefaults.cardColors(
                  containerColor =
                    androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
              elevation =
                androidx.compose.material3.CardDefaults.cardElevation(defaultElevation = 0.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Box(modifier = Modifier.padding(vertical = 12.dp)) {
                ValueAdjuster(
                  icon = R.drawable.speed,
                  currentValue = speed,
                  values = (0..35).map { round((0.25f + it * 0.05f) * 100) / 100 },
                  onValueUpdate = {
                    speed = it
                    updatePlaybackParameters()
                  },
                  valueText = { "x$it" },
                )
              }
            }
          }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
        ) {
          TextButton(
            onClick = {
              speed = 1f
              updatePlaybackParameters()
            },
          ) {
            Text(stringResource(R.string.reset))
          }
          TextButton(onClick = onDismiss) {
            Text(stringResource(android.R.string.ok))
          }
        }
      }
    }
  }
}
