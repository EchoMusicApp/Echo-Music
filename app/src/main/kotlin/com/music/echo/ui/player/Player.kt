/** echomusic Project (C) 2026 Licensed under GPL-3.0 | See git history for contributors */
package echo.music.iad1tya.ui.player

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioManager
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.media3.common.Player
import androidx.media3.common.Player.STATE_BUFFERING
import androidx.media3.common.Player.STATE_ENDED
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import dagger.hilt.android.EntryPointAccessors
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.KeepScreenOn
import echo.music.iad1tya.constants.QueuePeekHeight
import echo.music.iad1tya.db.entities.LyricsEntity
import echo.music.iad1tya.extensions.toggleRepeatMode
import echo.music.iad1tya.models.MediaMetadata
import echo.music.iad1tya.spinn.spinnIsDark
import echo.music.iad1tya.ui.component.BottomSheet
import echo.music.iad1tya.ui.component.BottomSheetState
import echo.music.iad1tya.ui.component.LocalBottomSheetPageState
import echo.music.iad1tya.ui.component.LocalMenuState
import echo.music.iad1tya.ui.component.Lyrics
import echo.music.iad1tya.ui.component.rememberBottomSheetState
import echo.music.iad1tya.ui.menu.PlayerMenu
import echo.music.iad1tya.ui.utils.ShowMediaInfo
import echo.music.iad1tya.utils.makeTimeString
import echo.music.iad1tya.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val AUTOMIX_APPEND_GRACE_MS = 3_000L

@Composable
@Suppress("UNUSED_PARAMETER")
fun BottomSheetPlayer(
  state: BottomSheetState,
  navController: NavController,
  modifier: Modifier = Modifier,
  pureBlack: Boolean,
  expandQueueRequested: Boolean = false,
  onQueueExpanded: () -> Unit = {},
  showPlayerMenuRequested: Boolean = false,
  onPlayerMenuShown: () -> Unit = {},
  showLyricsRequested: Boolean = false,
  onLyricsShown: () -> Unit = {},
  isInlineWithNav: Boolean = false,
) {
  val context = LocalContext.current
  val menuState = LocalMenuState.current
  val bottomSheetPageState = LocalBottomSheetPageState.current
  val playerConnection = LocalPlayerConnection.current ?: return

  val localMetadata by playerConnection.mediaMetadata.collectAsState()
  val lanSync = playerConnection.lanSync
  val isLanRemote by lanSync.isRemoteControlling.collectAsState()
  val lanMetadata by lanSync.remoteMediaMetadata.collectAsState()
  val lanPlaying by lanSync.remotePlaying.collectAsState()
  val lanPosition by lanSync.remotePositionMs.collectAsState()
  val lanDuration by lanSync.remoteDurationMs.collectAsState()
  val mediaMetadata = if (isLanRemote) (lanMetadata ?: localMetadata) else localMetadata

  val castHandler =
    remember(playerConnection) {
      runCatching { playerConnection.service.castConnectionHandler }.getOrNull()
    }
  val isCasting by castHandler?.isCasting?.collectAsState() ?: remember { mutableStateOf(false) }
  val castDeviceName by
    castHandler?.castDeviceName?.collectAsState() ?: remember { mutableStateOf<String?>(null) }
  val castPosition by
    castHandler?.castPosition?.collectAsState() ?: remember { mutableLongStateOf(0L) }
  val castDuration by
    castHandler?.castDuration?.collectAsState() ?: remember { mutableLongStateOf(0L) }
  val castIsPlaying by
    castHandler?.castIsPlaying?.collectAsState() ?: remember { mutableStateOf(false) }

  val isPlaying by playerConnection.isPlaying.collectAsState()
  val isCrossfading by playerConnection.isCrossfading.collectAsState()
  val playbackState by playerConnection.playbackState.collectAsState()
  val currentSong by playerConnection.currentSong.collectAsState(initial = null)
  val repeatMode by playerConnection.repeatMode.collectAsState()
  val shuffle by playerConnection.shuffleModeEnabled.collectAsState()
  val canSkipNext by playerConnection.canSkipNext.collectAsState()
  val automix by playerConnection.service.automixItems.collectAsState()
  val effectiveIsPlaying =
    when {
      isCasting -> castIsPlaying
      isLanRemote -> lanPlaying
      else -> isPlaying
    }

  val positionState = remember { mutableLongStateOf(0L) }
  val durationState = remember { mutableLongStateOf(0L) }
  var position by positionState
  var duration by durationState
  var sliderPosition by remember { mutableStateOf<Long?>(null) }
  var lastManualSeek by remember { mutableLongStateOf(0L) }

  var showLyrics by rememberSaveable { mutableStateOf(false) }

  // The polling loop restarts only on play/pause, so it must read the latest metadata.
  val latestMetadata by rememberUpdatedState(mediaMetadata)

  fun readLocalPosition() {
    position = playerConnection.player.currentPosition
    duration =
      echo.music.iad1tya.playback.PlaybackCutoffGuard.computeEffectiveDuration(
        latestMetadata?.takeIf { it.id == playerConnection.player.currentMediaItem?.mediaId }?.duration,
        playerConnection.player.duration,
      )
  }

  LaunchedEffect(isPlaying, isCasting, isLanRemote, isCrossfading) {
    if (!isCasting && !isLanRemote && isPlaying) {
      while (isActive) {
        delay(200)
        if (sliderPosition == null) readLocalPosition()
      }
    }
  }
  LaunchedEffect(playbackState, mediaMetadata?.id, isLanRemote) {
    if (!isCasting && !isLanRemote) readLocalPosition()
  }
  LaunchedEffect(isLanRemote, lanPosition, lanDuration) {
    if (isLanRemote && sliderPosition == null && System.currentTimeMillis() - lastManualSeek > 1200) {
      position = lanPosition
      if (lanDuration > 0) duration = lanDuration
    }
  }
  LaunchedEffect(isCasting, castPosition, castDuration) {
    if (isCasting && sliderPosition == null && System.currentTimeMillis() - lastManualSeek > 1500) {
      position = castPosition
      if (castDuration > 0) duration = castDuration
    }
  }

  // An automix pick is only a last resort to keep playback going when nothing follows. The delay
  // lets a queue that has just started deliver its first page before it counts as empty.
  LaunchedEffect(canSkipNext, automix.firstOrNull()?.mediaId) {
    if (canSkipNext || automix.isEmpty()) return@LaunchedEffect
    delay(AUTOMIX_APPEND_GRACE_MS)
    if (playerConnection.player.hasNextMediaItem()) return@LaunchedEffect
    playerConnection.service.addToQueueAutomix(automix[0], 0)
  }

  val dark = spinnIsDark()
  val keepScreenOnPref by rememberPreference(KeepScreenOn, false)
  val keepScreenOn = keepScreenOnPref && isPlaying
  DisposableEffect(state.isExpanded, keepScreenOn, dark) {
    val window = (context as? android.app.Activity)?.window
    if (window != null) {
      WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !dark
      if (keepScreenOn && state.isExpanded)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
  }

  val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
  val dismissedBound =
    QueuePeekHeight + WindowInsets.systemBars.asPaddingValues().calculateBottomPadding()
  val queueSheetState =
    rememberBottomSheetState(
      dismissedBound = dismissedBound,
      expandedBound = state.expandedBound,
      collapsedBound = dismissedBound + 1.dp,
      initialAnchor = 1,
    )

  fun openMenu() {
    val metadata = mediaMetadata ?: return
    menuState.show {
      PlayerMenu(
        mediaMetadata = metadata,
        navController = navController,
        playerBottomSheetState = state,
        onShowDetailsDialog = { bottomSheetPageState.show { ShowMediaInfo(metadata.id) } },
        onDismiss = menuState::dismiss,
      )
    }
  }

  LaunchedEffect(expandQueueRequested) {
    if (expandQueueRequested) {
      state.expandSoft()
      queueSheetState.expandSoft()
      onQueueExpanded()
    }
  }
  LaunchedEffect(showPlayerMenuRequested, mediaMetadata) {
    if (showPlayerMenuRequested && mediaMetadata != null) {
      state.expandSoft()
      openMenu()
      onPlayerMenuShown()
    }
  }
  LaunchedEffect(showLyricsRequested) {
    if (showLyricsRequested) {
      state.expandSoft()
      showLyrics = true
      onLyricsShown()
    }
  }

  val page = MaterialTheme.colorScheme.surface

  BottomSheet(
    state = state,
    modifier = modifier,
    background = { Box(Modifier.fillMaxSize().background(page)) },
    onDismiss = {
      playerConnection.service.clearAutomix()
      playerConnection.player.stop()
      playerConnection.player.clearMediaItems()
      playerConnection.service.clearPersistedQueueFiles()
    },
    collapsedContent = {
      MiniPlayer(
        positionState = positionState,
        durationState = durationState,
        onClick = { state.expandSoft() },
      )
    },
  ) {
    val metadata = mediaMetadata

    val artwork: @Composable (Modifier) -> Unit = { artModifier ->
      AnimatedContent(
        targetState = showLyrics,
        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
        label = "lyrics",
        modifier = artModifier,
      ) { lyrics ->
        if (lyrics) {
          InlineLyricsView(
            mediaMetadata = metadata,
            showLyrics = true,
            positionProvider = { sliderPosition ?: position },
          )
        } else {
          Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Artwork(
              url = metadata?.thumbnailUrl,
              modifier = Modifier.nestedScroll(state.preUpPostDownNestedScrollConnection),
            )
          }
        }
      }
    }

    val header: @Composable () -> Unit = {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        LiveCapsule(
          playing = effectiveIsPlaying,
          position = makeTimeString(sliderPosition ?: position),
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        ) {
          IconButton(onClick = { state.collapseSoft() }) {
            Icon(Icons.Rounded.ArrowBackIosNew, contentDescription = "Back", modifier = Modifier.size(22.dp))
          }
          Text(
            text =
              if (isCasting && castDeviceName != null) "Casting to $castDeviceName" else "Now Playing",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.weight(1f).basicMarquee(),
          )
          IconButton(
            enabled = metadata != null,
            onClick = { metadata?.let { shareSong(context, it) } },
          ) {
            Icon(Icons.Rounded.IosShare, contentDescription = "Share")
          }
        }
      }
    }

    val controls: @Composable () -> Unit = {
      Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          val liked = currentSong?.song?.liked == true
          IconButton(onClick = { playerConnection.toggleLike() }) {
            Icon(
              if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
              contentDescription = "Like",
              tint =
                if (liked) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
              metadata?.title.orEmpty(),
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              textAlign = TextAlign.Center,
              modifier =
                Modifier.basicMarquee().clickable(enabled = metadata?.album != null) {
                  metadata?.album?.let {
                    navController.navigate("album/${it.id}")
                    state.collapseSoft()
                  }
                },
            )
            Text(
              metadata?.artists?.joinToString { it.name }.orEmpty(),
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              textAlign = TextAlign.Center,
              modifier =
                Modifier.basicMarquee().clickable {
                  metadata?.artists?.firstOrNull { it.id != null }?.id?.let {
                    navController.navigate("artist/$it")
                    state.collapseSoft()
                  }
                },
            )
          }
          IconButton(onClick = { openMenu() }) {
            Icon(
              Icons.Rounded.MoreVert,
              contentDescription = "More",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        SeekBar(
          position = sliderPosition ?: position,
          duration = duration,
          onSeeking = { sliderPosition = it },
          onSeekDone = {
            sliderPosition?.let {
              playerConnection.seekTo(it)
              position = it
              lastManualSeek = System.currentTimeMillis()
            }
            sliderPosition = null
          },
        )

        Row(
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        ) {
          ControlButton(Icons.Rounded.Shuffle, "Shuffle", active = shuffle) {
            playerConnection.player.shuffleModeEnabled = !playerConnection.player.shuffleModeEnabled
          }
          ControlButton(Icons.Rounded.SkipPrevious, "Previous", size = 40) {
            playerConnection.seekToPrevious()
          }
          Box(contentAlignment = Alignment.Center, modifier = Modifier.size(80.dp)) {
            Box(
              contentAlignment = Alignment.Center,
              modifier =
                Modifier.size(72.dp)
                  .shadow(12.dp, CircleShape, spotColor = MaterialTheme.colorScheme.primary)
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.primary)
                  .clickable {
                    if (playbackState == STATE_ENDED && !isCasting && !isLanRemote) {
                      playerConnection.player.seekTo(0, 0)
                      playerConnection.player.playWhenReady = true
                    } else {
                      playerConnection.togglePlayPause()
                    }
                  },
            ) {
              Icon(
                if (effectiveIsPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (effectiveIsPlaying) "Pause" else "Play",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(40.dp),
              )
            }
            if (playbackState == STATE_BUFFERING) {
              CircularProgressIndicator(Modifier.size(80.dp), strokeWidth = 2.dp)
            }
          }
          ControlButton(Icons.Rounded.SkipNext, "Next", size = 40) { playerConnection.seekToNext() }
          ControlButton(
            if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            "Repeat",
            active = repeatMode != Player.REPEAT_MODE_OFF,
          ) {
            playerConnection.player.toggleRepeatMode()
          }
        }
      }
    }

    Box(Modifier.fillMaxSize()) {
      if (landscape) {
        Row(
          Modifier.windowInsetsPadding(
              WindowInsets.systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
            )
            .fillMaxSize()
            .padding(bottom = queueSheetState.collapsedBound),
        ) {
          artwork(Modifier.weight(1f).fillMaxSize().padding(16.dp))
          Column(
            Modifier.weight(1f).fillMaxSize(),
            verticalArrangement = Arrangement.Center,
          ) {
            header()
            controls()
          }
        }
      } else {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier =
            Modifier.windowInsetsPadding(
                WindowInsets.systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
              )
              .fillMaxSize()
              .padding(bottom = queueSheetState.collapsedBound),
        ) {
          header()
          artwork(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 28.dp, vertical = 8.dp))
          controls()
          Spacer(Modifier.height(4.dp))
        }
      }

      Queue(
        state = queueSheetState,
        playerBottomSheetState = state,
        navController = navController,
        background = page,
        onBackgroundColor = MaterialTheme.colorScheme.onSurface,
        TextBackgroundColor = MaterialTheme.colorScheme.onSurface,
        textButtonColor = MaterialTheme.colorScheme.primary,
        iconButtonColor = MaterialTheme.colorScheme.onPrimary,
        pureBlack = pureBlack,
        showInlineLyrics = showLyrics,
        onToggleLyrics = { showLyrics = !showLyrics },
      )
    }
  }
}

private fun shareSong(context: Context, metadata: MediaMetadata) {
  val link =
    if (metadata.id.length == 11) "https://music.youtube.com/watch?v=${metadata.id}" else ""
  val text = "${metadata.title} - ${metadata.artists.joinToString { it.name }} $link".trim()
  val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
  context.startActivity(Intent.createChooser(send, null))
}

/** The dark capsule at the top: "Spinn • Now Playing • 01:42". */
@Composable
private fun LiveCapsule(playing: Boolean, position: String) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      Modifier.padding(top = 4.dp, bottom = 2.dp)
        .clip(CircleShape)
        .background(Color(0xFF0B0C0F))
        .padding(horizontal = 14.dp, vertical = 6.dp),
  ) {
    Icon(
      Icons.Rounded.GraphicEq,
      contentDescription = null,
      tint = Color(0xFF9DBBFF),
      modifier = Modifier.size(16.dp),
    )
    Text(
      text = "  Spinn • ${if (playing) "Now Playing" else "Paused"} • $position",
      color = Color.White,
      fontSize = 12.sp,
      maxLines = 1,
    )
  }
}

/** Square cover with rounded corners over a soft blue-to-pink glow. */
@Composable
private fun Artwork(url: String?, modifier: Modifier = Modifier) {
  BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    val side = minOf(maxWidth, maxHeight)
    Box(
      Modifier.size(side)
        .background(
          Brush.radialGradient(listOf(Color(0x446C8BFF), Color(0x22F08BC8), Color.Transparent)),
        ),
    )
    Box(
      Modifier.size(side * 0.94f)
        .aspectRatio(1f)
        .shadow(18.dp, RoundedCornerShape(28.dp), spotColor = Color(0xAA5B6CE0))
        .clip(RoundedCornerShape(28.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
      AsyncImage(
        model = url?.replace(Regex("=w\\d+-h\\d+"), "=w1080-h1080"),
        placeholder = null,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

@Composable
private fun SeekBar(
  position: Long,
  duration: Long,
  onSeeking: (Long) -> Unit,
  onSeekDone: () -> Unit,
) {
  val max = if (duration > 0) duration.toFloat() else 1f
  Slider(
    value = position.toFloat().coerceIn(0f, max),
    onValueChange = { onSeeking(it.toLong()) },
    onValueChangeFinished = onSeekDone,
    enabled = duration > 0,
    valueRange = 0f..max,
    thumb = {
      Box(Modifier.size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
    },
    track = { sliderState ->
      SliderDefaults.Track(
        sliderState = sliderState,
        thumbTrackGapSize = 0.dp,
        drawStopIndicator = null,
        colors =
          SliderDefaults.colors(
            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
          ),
        modifier = Modifier.height(10.dp),
      )
    },
  )
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    val small = MaterialTheme.typography.labelMedium
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    Text(makeTimeString(position), style = small, color = grey)
    Text(if (duration > 0) makeTimeString(duration) else "--:--", style = small, color = grey)
  }
}

@Composable
private fun ControlButton(
  icon: ImageVector,
  label: String,
  size: Int = 28,
  active: Boolean = false,
  onClick: () -> Unit,
) {
  IconButton(onClick = onClick, modifier = Modifier.size(56.dp)) {
    Icon(
      icon,
      contentDescription = label,
      tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.size(size.dp),
    )
  }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InlineLyricsView(
  mediaMetadata: MediaMetadata?,
  showLyrics: Boolean,
  modifier: Modifier = Modifier,
  positionProvider: () -> Long,
) {
  val playerConnection = LocalPlayerConnection.current ?: return
  val currentLyrics by playerConnection.currentLyrics.collectAsState(initial = null)
  val lyrics = remember(currentLyrics) { currentLyrics?.lyrics?.trim() }
  val context = LocalContext.current
  val database = LocalDatabase.current
  val coroutineScope = rememberCoroutineScope()

  LaunchedEffect(mediaMetadata?.id, currentLyrics) {
    if (mediaMetadata != null && currentLyrics == null) {
      delay(500)
      coroutineScope.launch(Dispatchers.IO) {
        try {
          val existing = database.lyrics(mediaMetadata.id).firstOrNull()
          if (existing != null) return@launch
          val entryPoint =
            EntryPointAccessors.fromApplication(
              context.applicationContext,
              echo.music.iad1tya.di.LyricsHelperEntryPoint::class.java,
            )
          val fetched = entryPoint.lyricsHelper().getLyrics(mediaMetadata)
          database.query {
            upsert(
              LyricsEntity(mediaMetadata.id, fetched.lyrics ?: "", fetched.providerName),
            )
          }
        } catch (e: Exception) {}
      }
    }
  }

  Box(
    modifier = modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)),
    contentAlignment = Alignment.Center,
  ) {
    when {
      lyrics == null -> ContainedLoadingIndicator()
      lyrics == LyricsEntity.LYRICS_NOT_FOUND ->
        Text(
          text = stringResource(R.string.lyrics_not_found),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
          textAlign = TextAlign.Center,
        )
      else ->
        ProvideTextStyle(
          value =
            MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, textAlign = TextAlign.Center),
        ) {
          Lyrics(
            sliderPositionProvider = positionProvider,
            modifier = Modifier.padding(horizontal = 24.dp),
            showLyrics = showLyrics,
          )
        }
    }
  }
}
