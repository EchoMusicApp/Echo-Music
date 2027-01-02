package echo.music.iad1tya.ui.component.musicflow

import android.os.Build
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Size as CoilSize
import com.music.echo.playback.ChunkedDataSource
import com.music.innertube.YouTube
import echo.music.iad1tya.R
import echo.music.iad1tya.lyrics.LyricsUtils.parseLyrics
import echo.music.iad1tya.musicflow.MusicFlowItem
import echo.music.iad1tya.podcast.VideoTrackOption
import echo.music.iad1tya.ui.component.shimmer.ShimmerHost
import echo.music.iad1tya.ui.component.shimmer.TextPlaceholder
import echo.music.iad1tya.ui.screens.ambient.AmbientCanvasBackground
import echo.music.iad1tya.ui.theme.NothingRed
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.utils.resize
import echo.music.iad1tya.utils.InnerTubeXResolver
import echo.music.iad1tya.utils.PlayerClient
import echo.music.iad1tya.utils.makeTimeString
import echo.music.iad1tya.viewmodels.MusicFlowVideoState
import kotlin.math.abs
import okhttp3.OkHttpClient

data class MusicFlowPageActions(
  val onTogglePlay: () -> Unit,
  val onLike: () -> Unit,
  val onAddToPlaylist: () -> Unit,
  val onLyrics: () -> Unit,
  val onShare: () -> Unit,
  val onDownload: () -> Unit,
  val onMore: () -> Unit,
  val onArtist: (String) -> Unit,
  val onSeek: (Float) -> Unit,
  val onPrevious: () -> Unit = {},
  val onNext: () -> Unit = {},
  val onToggleVideoMode: (Boolean) -> Unit = {},
)

@Composable
fun MusicFlowPage(
  item: MusicFlowItem,
  isCurrentPlayback: Boolean,
  isActivePage: Boolean,
  isPlaying: Boolean,
  isBuffering: Boolean,
  isLiked: Boolean,
  canGoPrevious: Boolean,
  canGoNext: Boolean,
  downloadState: Int?,
  showCanvas: Boolean,
  videoMode: Boolean,
  videoState: MusicFlowVideoState?,
  lyricsAvailable: Boolean,
  showLyrics: Boolean,
  lyricsText: String?,
  backgroundBlurDp: Int = 80,
  showActionPanel: Boolean = true,
  showModeToggle: Boolean = true,
  showAlbumInfo: Boolean = true,
  showTransportControls: Boolean = true,
  doubleTapLike: Boolean = true,
  hapticsEnabled: Boolean = true,
  onVideoError: () -> Unit = {},
  progress: () -> Float,
  position: () -> Long,
  duration: () -> Long,
  actions: MusicFlowPageActions,
  modifier: Modifier = Modifier,
) {
  val song = item.song
  val artistName = remember(song) { song.artists.joinToString(", ") { it.name } }
  val albumName = song.album?.name?.takeIf { it.isNotBlank() }
  val primaryArtistId = song.artists.firstOrNull { it.id != null }?.id
  val currentActions by rememberUpdatedState(actions)
  val isNothing = MaterialTheme.isNothingTheme
  val likeAccentColor = if (isNothing) NothingRed else MaterialTheme.colorScheme.error
  val activeAccentColor = if (isNothing) NothingRed else Color.White

  var showLikeFeedback by remember { mutableStateOf(false) }
  var lastFeedbackLiked by remember { mutableStateOf(true) }
  val heartScale by
    animateFloatAsState(
      targetValue = if (showLikeFeedback) 1.25f else 0f,
      animationSpec =
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
      finishedListener = { if (it > 0f) showLikeFeedback = false },
      label = "LikeBurstScale",
    )

  val currentIsLiked by rememberUpdatedState(isLiked)
  val currentDoubleTapLike by rememberUpdatedState(doubleTapLike)
  val currentHaptics by rememberUpdatedState(hapticsEnabled)
  val haptics = LocalHapticFeedback.current
  val context = LocalContext.current
  val playPauseLabel = stringResource(if (isPlaying) R.string.pause else R.string.play)
  val hdThumbnailUrl = remember(song.thumbnail) { song.thumbnail.resize(1200, 1200) }
  val metadataEndPadding = if (showActionPanel) 74.dp else 20.dp
  val readyVideoTrack = (videoState as? MusicFlowVideoState.Ready)?.track
  var isVideoFirstFrameReady by
    remember(item.songId, readyVideoTrack?.videoUrl) { mutableStateOf(false) }

  Box(
    modifier =
      modifier.fillMaxSize().clipToBounds().background(Color.Black).pointerInput(item.songId) {
        detectTapGestures(
          onTap = { currentActions.onTogglePlay() },
          onDoubleTap = {
            if (!currentDoubleTapLike) return@detectTapGestures
            if (currentHaptics) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            lastFeedbackLiked = !currentIsLiked
            currentActions.onLike()
            showLikeFeedback = true
          },
          onLongPress = { currentActions.onMore() },
        )
      },
  ) {
    // 1. Apple Music / Player-style full-bleed HD artwork melting smoothly into blurred backdrop
    Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
      // Soft full-screen dominant-color blur backdrop (no hard edges or grey split line)
      if (backgroundBlurDp > 0) {
        AsyncImage(
          model =
            ImageRequest.Builder(context)
              .data(hdThumbnailUrl)
              .size(128, 128)
              .allowHardware(false)
              .build(),
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier =
            Modifier.fillMaxSize()
              .then(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                  Modifier.blur(backgroundBlurDp.dp)
                } else {
                  Modifier
                },
              ),
        )
        // Ensure soft darkened backdrop on Android versions without RenderEffect blur
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
          Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)))
        }
      }

      // Full-bleed crisp HD artwork across the top 72% with smooth DstIn alpha melt
      Box(
        modifier =
          Modifier.align(Alignment.TopCenter)
            .fillMaxWidth()
            .fillMaxHeight(0.72f)
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
              drawContent()
              drawRect(
                brush =
                  Brush.verticalGradient(
                    colorStops =
                      arrayOf(
                        0.00f to Color.Black,
                        0.68f to Color.Black,
                        0.88f to Color.Black.copy(alpha = 0.40f),
                        1.00f to Color.Transparent,
                      ),
                  ),
                blendMode = BlendMode.DstIn,
              )
            },
      ) {
        AsyncImage(
          model =
            ImageRequest.Builder(context).data(hdThumbnailUrl).size(CoilSize.ORIGINAL).build(),
          contentDescription = song.title,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )

        // Optional Canvas video loop inside the same softly faded artwork frame
        if (showCanvas && isCurrentPlayback && !videoMode) {
          AmbientCanvasBackground(modifier = Modifier.fillMaxSize())
        }
      }
    }

    // 1b. Full-screen vertical Video Reel layer when Video mode is enabled
    if (videoMode && isActivePage && readyVideoTrack != null) {
      MusicFlowVideoReelBackground(
        track = readyVideoTrack,
        isPlaying = isCurrentPlayback && isPlaying,
        playbackPosition = position,
        onFirstFrame = { isVideoFirstFrameReady = true },
        onVideoError = onVideoError,
        modifier = Modifier.fillMaxSize().clipToBounds(),
      )
    }

    // 2. Subtle atmospheric gradient scrims (matching Player's clean HD look while keeping controls
    // legible)
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(
            if (videoMode && isVideoFirstFrameReady) {
              Brush.verticalGradient(
                0.00f to Color.Black.copy(alpha = 0.32f),
                0.16f to Color.Transparent,
                0.48f to Color.Transparent,
                0.68f to Color.Black.copy(alpha = 0.42f),
                0.84f to Color.Black.copy(alpha = 0.68f),
                1.00f to Color.Black.copy(alpha = 0.84f),
              )
            } else {
              Brush.verticalGradient(
                0.00f to Color.Black.copy(alpha = 0.24f),
                0.14f to Color.Transparent,
                0.55f to Color.Transparent,
                0.72f to Color.Black.copy(alpha = 0.28f),
                0.86f to Color.Black.copy(alpha = 0.48f),
                1.00f to Color.Black.copy(alpha = 0.62f),
              )
            },
          ),
    )

    // 3. Top lyric preview capsule floating right under the Discover header
    Box(
      modifier =
        Modifier.align(Alignment.TopCenter)
          .fillMaxWidth()
          .windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
          )
          .padding(top = TOP_BAR_HEIGHT + 4.dp),
      contentAlignment = Alignment.Center,
    ) {
      if (showLyrics && lyricsAvailable && !lyricsText.isNullOrBlank()) {
        LyricPreviewCapsule(
          lyricsText = lyricsText,
          position = position,
          onClick = actions.onLyrics,
        )
      }
    }

    // 4. Center play/pause or video loading indicator over the full-bleed artwork
    Box(
      modifier = Modifier.align(Alignment.Center).padding(bottom = 140.dp),
      contentAlignment = Alignment.Center,
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.animation.AnimatedVisibility(
          visible = isCurrentPlayback && (!isPlaying || (isBuffering && !showTransportControls)),
          enter = fadeIn() + scaleIn(initialScale = 0.85f),
          exit = fadeOut() + scaleOut(targetScale = 0.85f),
        ) {
          CenterPlayPauseIndicator(
            isBuffering = isCurrentPlayback && isBuffering,
            playPauseLabel = playPauseLabel,
            onClick = { currentActions.onTogglePlay() },
          )
        }

        if (videoMode && !(isVideoFirstFrameReady && isActivePage)) {
          Spacer(Modifier.height(10.dp))
          val statusText =
            when (videoState) {
              is MusicFlowVideoState.Unavailable ->
                stringResource(R.string.music_flow_video_unavailable)
              else -> stringResource(R.string.music_flow_video_loading)
            }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier =
              Modifier.clip(RoundedCornerShape(16.dp))
                .background(Color.Black.copy(alpha = 0.55f))
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 5.dp),
          ) {
            if (videoState !is MusicFlowVideoState.Unavailable) {
              CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 1.8.dp,
                modifier = Modifier.size(12.dp),
              )
            }
            Text(
              text = statusText,
              style = MaterialTheme.typography.labelSmall,
              color = Color.White.copy(alpha = 0.90f),
            )
          }
        }
      }
    }

    // 5. Bottom controls stack (matching reference layout: Song/Video pills -> Title/Artist ->
    // Slider -> Big transport icons)
    Column(
      modifier =
        Modifier.align(Alignment.BottomCenter)
          .fillMaxWidth()
          .windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
          )
          .padding(bottom = 22.dp),
    ) {
      if (showModeToggle) {
        MediaModeTogglePill(
          videoMode = videoMode,
          onSelectVideoMode = { enable ->
            if (currentHaptics) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            actions.onToggleVideoMode(enable)
          },
          modifier = Modifier.padding(start = 20.dp, bottom = 12.dp),
        )
      }

      // Metadata (bottom-left) leaving clear room for the right-side Instagram action panel
      MetadataSection(
        title = song.title,
        artistName = artistName,
        albumName = if (showAlbumInfo) albumName else null,
        primaryArtistId = if (showAlbumInfo) primaryArtistId else null,
        onArtist = actions.onArtist,
        modifier = Modifier.padding(start = 20.dp, end = metadataEndPadding),
      )

      Spacer(Modifier.height(14.dp))

      // Progress scrubber + timestamps + spacious Prev/Play-Pause/Next icons
      PlaybackControlsSection(
        isCurrentPlayback = isCurrentPlayback,
        isPlaying = isPlaying,
        isBuffering = isBuffering,
        canGoPrevious = canGoPrevious,
        canGoNext = canGoNext,
        showTransportControls = showTransportControls,
        accentColor = activeAccentColor,
        progress = progress,
        position = position,
        duration = duration,
        onSeek = actions.onSeek,
        onPrevious = actions.onPrevious,
        onTogglePlay = actions.onTogglePlay,
        onNext = actions.onNext,
        modifier = Modifier.padding(horizontal = 20.dp),
      )
    }

    // 6. Right-side vertical Instagram-style action panel
    if (showActionPanel) {
      RightActionPanel(
        isLiked = isLiked,
        likeAccentColor = likeAccentColor,
        lyricsAvailable = lyricsAvailable,
        downloadState = downloadState,
        actions = actions,
        modifier =
          Modifier.align(Alignment.BottomEnd)
            .windowInsetsPadding(
              WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.End),
            )
            .padding(end = 14.dp, bottom = if (showTransportControls) 168.dp else 94.dp),
      )
    }

    // 4. Center double-tap like/unlike feedback burst
    if (showLikeFeedback || heartScale > 0.05f) {
      Icon(
        painter =
          painterResource(
            if (lastFeedbackLiked) R.drawable.favorite else R.drawable.favorite_border,
          ),
        contentDescription = null,
        tint = if (lastFeedbackLiked) likeAccentColor else Color.White,
        modifier =
          Modifier.align(Alignment.Center).size(92.dp).graphicsLayer {
            scaleX = heartScale
            scaleY = heartScale
            alpha = (heartScale / 1.25f).coerceIn(0f, 1f)
          },
      )
    }
  }
}

private val TOP_BAR_HEIGHT = 60.dp

@Composable
private fun CenterPlayPauseIndicator(
  isBuffering: Boolean,
  playPauseLabel: String,
  onClick: () -> Unit,
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier.size(72.dp)
        .clip(CircleShape)
        .background(Color.Black.copy(alpha = 0.50f))
        .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          role = Role.Button,
          onClickLabel = playPauseLabel,
          onClick = onClick,
        ),
  ) {
    if (isBuffering) {
      CircularProgressIndicator(
        color = Color.White,
        strokeWidth = 2.5.dp,
        modifier = Modifier.size(30.dp),
      )
    } else {
      Icon(
        painter = painterResource(R.drawable.play),
        contentDescription = playPauseLabel,
        tint = Color.White.copy(alpha = 0.90f),
        modifier = Modifier.size(36.dp).offset(x = 2.dp),
      )
    }
  }
}

@Composable
private fun MediaModeTogglePill(
  videoMode: Boolean,
  onSelectVideoMode: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      modifier
        .clip(RoundedCornerShape(22.dp))
        .background(Color.Black.copy(alpha = 0.45f))
        .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(22.dp))
        .padding(3.dp),
  ) {
    MediaModeSegment(
      label = stringResource(R.string.music_flow_mode_song),
      iconRes = R.drawable.music_note,
      selected = !videoMode,
      onClick = { if (videoMode) onSelectVideoMode(false) },
    )
    MediaModeSegment(
      label = stringResource(R.string.music_flow_mode_video),
      iconRes = R.drawable.ic_smart_display,
      selected = videoMode,
      onClick = { if (!videoMode) onSelectVideoMode(true) },
    )
  }
}

@Composable
private fun MediaModeSegment(
  label: String,
  iconRes: Int,
  selected: Boolean,
  onClick: () -> Unit,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
    modifier =
      Modifier.clip(RoundedCornerShape(19.dp))
        .background(if (selected) Color.White else Color.Transparent)
        .clickable(role = Role.Tab, onClickLabel = label, onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 6.dp),
  ) {
    Icon(
      painter = painterResource(iconRes),
      contentDescription = null,
      tint = if (selected) Color.Black else Color.White.copy(alpha = 0.85f),
      modifier = Modifier.size(15.dp),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      color = if (selected) Color.Black else Color.White.copy(alpha = 0.85f),
    )
  }
}

private fun hostMatches(host: String, domain: String): Boolean =
  host.equals(domain, ignoreCase = true) || host.endsWith(".$domain", ignoreCase = true)

private val YOUTUBE_MEDIA_HOSTS =
  listOf(
    "googlevideo.com",
    "googleusercontent.com",
    "youtube.com",
    "youtube-nocookie.com",
    "ytimg.com",
  )

private val YOUTUBE_COOKIE_HOSTS = listOf("youtube.com", "googlevideo.com", "youtube-nocookie.com")

private const val MAX_VIDEO_RETRIES = 1

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun MusicFlowVideoReelBackground(
  track: VideoTrackOption,
  isPlaying: Boolean,
  playbackPosition: () -> Long,
  onFirstFrame: () -> Unit,
  onVideoError: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val currentOnFirstFrame by rememberUpdatedState(onFirstFrame)
  val currentOnVideoError by rememberUpdatedState(onVideoError)
  val currentIsPlaying by rememberUpdatedState(isPlaying)
  var isScreenVisible by remember { mutableStateOf(true) }
  val currentIsScreenVisible by rememberUpdatedState(isScreenVisible)

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> isScreenVisible = true
        Lifecycle.Event.ON_PAUSE,
        Lifecycle.Event.ON_STOP -> isScreenVisible = false
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    isScreenVisible = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val okHttpClient = remember {
    OkHttpClient.Builder()
      .proxy(YouTube.proxy)
      .addInterceptor { chain ->
        val request = chain.request()
        val host = request.url.host
        val isYouTubeMediaHost = YOUTUBE_MEDIA_HOSTS.any { hostMatches(host, it) }
        if (!isYouTubeMediaHost) return@addInterceptor chain.proceed(request)

        val url = request.url.toString()
        val extraHeaders =
          InnerTubeXResolver.headersFor(url) ?: PlayerClient.forStreamUrl(url).mediaHeaders()
        val builder = request.newBuilder()
        for ((k, v) in extraHeaders) {
          builder.header(k, v)
        }
        if (YOUTUBE_COOKIE_HOSTS.any { hostMatches(host, it) }) {
          YouTube.cookie?.let { cookie -> builder.header("Cookie", cookie) }
        }
        chain.proceed(builder.build())
      }
      .build()
  }

  val exoPlayer =
    remember(context) {
      ExoPlayer.Builder(context).build().apply {
        volume = 0f
        repeatMode = Player.REPEAT_MODE_ONE
      }
    }
  val retryCount = remember(exoPlayer) { mutableIntStateOf(0) }

  DisposableEffect(exoPlayer) {
    val listener =
      object : Player.Listener {
        override fun onRenderedFirstFrame() {
          currentOnFirstFrame()
        }

        override fun onPlayerError(error: PlaybackException) {
          if (retryCount.intValue < MAX_VIDEO_RETRIES) {
            retryCount.intValue++
            exoPlayer.prepare()
            exoPlayer.playWhenReady = currentIsPlaying && currentIsScreenVisible
          } else {
            currentOnVideoError()
          }
        }
      }
    exoPlayer.addListener(listener)
    onDispose {
      exoPlayer.removeListener(listener)
      exoPlayer.release()
    }
  }

  LaunchedEffect(exoPlayer, track.videoUrl) {
    retryCount.intValue = 0
    val okHttpFactory = OkHttpDataSource.Factory(okHttpClient)
    val chunkedFactory = ChunkedDataSource.Factory(okHttpFactory, 1024 * 1024L)
    val upstreamFactory = DefaultDataSource.Factory(context, chunkedFactory)
    val mediaSourceFactory = DefaultMediaSourceFactory(upstreamFactory)
    val videoMime =
      when {
        track.videoUrl.contains("mp4", ignoreCase = true) ||
          track.videoUrl.contains("googlevideo", ignoreCase = true) -> MimeTypes.VIDEO_MP4
        track.videoUrl.contains("webm", ignoreCase = true) -> MimeTypes.VIDEO_WEBM
        else -> MimeTypes.APPLICATION_M3U8
      }
    val mediaItem = MediaItem.Builder().setUri(track.videoUrl).setMimeType(videoMime).build()
    exoPlayer.setMediaSource(mediaSourceFactory.createMediaSource(mediaItem))
    val initialPos = playbackPosition().coerceAtLeast(0L)
    if (initialPos > 1000L) {
      exoPlayer.seekTo(initialPos)
    }
    exoPlayer.playWhenReady = isPlaying && isScreenVisible
    exoPlayer.prepare()
  }

  LaunchedEffect(exoPlayer, isPlaying, isScreenVisible) {
    exoPlayer.playWhenReady = isPlaying && isScreenVisible
  }

  val targetPos = playbackPosition()
  LaunchedEffect(exoPlayer, targetPos / 1000L) {
    val videoDur = exoPlayer.duration
    if (videoDur > 0L && targetPos in 0L until videoDur) {
      if (abs(exoPlayer.currentPosition - targetPos) > 2500L) {
        exoPlayer.seekTo(targetPos)
      }
    }
  }

  AndroidView(
    factory = { viewContext ->
      PlayerView(viewContext).apply {
        useController = false
        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        player = exoPlayer
        keepScreenOn = true
      }
    },
    update = { view ->
      if (view.player !== exoPlayer) {
        view.player = exoPlayer
      }
    },
    modifier = modifier,
  )
}

@Composable
private fun LyricPreviewCapsule(
  lyricsText: String?,
  position: () -> Long,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val parsedLines =
    remember(lyricsText) {
      if (lyricsText?.startsWith("[") == true) {
        parseLyrics(lyricsText).filter { it.text.isNotBlank() }
      } else {
        emptyList()
      }
    }

  val currentPosition = position()
  val activeLine =
    remember(currentPosition, parsedLines, lyricsText) {
      if (parsedLines.isNotEmpty()) {
        val idx = parsedLines.indexOfLast { it.time <= currentPosition }
        parsedLines.getOrNull(if (idx >= 0) idx else 0)?.text.orEmpty()
      } else {
        lyricsText?.lines()?.firstOrNull { it.isNotBlank() }.orEmpty()
      }
    }

  AnimatedVisibility(
    visible = activeLine.isNotBlank(),
    enter = fadeIn() + slideInVertically { -it / 2 },
    exit = fadeOut() + slideOutVertically { -it / 2 },
    modifier = modifier,
  ) {
    Box(
      modifier =
        Modifier.padding(horizontal = 24.dp)
          .clip(RoundedCornerShape(22.dp))
          .background(Color.Black.copy(alpha = 0.45f))
          .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
          .clickable(
            role = Role.Button,
            onClickLabel = stringResource(R.string.lyrics),
            onClick = onClick,
          )
          .padding(horizontal = 14.dp, vertical = 7.dp),
      contentAlignment = Alignment.Center,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          painter = painterResource(R.drawable.lyrics),
          contentDescription = null,
          tint = Color.White.copy(alpha = 0.88f),
          modifier = Modifier.size(16.dp),
        )
        AnimatedContent(
          targetState = activeLine,
          transitionSpec = {
            (fadeIn() + slideInVertically { it / 2 })
              .togetherWith(fadeOut() + slideOutVertically { -it / 2 })
              .using(SizeTransform(clip = false))
          },
          label = "LyricPreviewText",
        ) { line ->
          Text(
            text = line,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun MetadataSection(
  title: String,
  artistName: String,
  albumName: String?,
  primaryArtistId: String?,
  onArtist: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth()) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.Bold,
      color = Color.White,
      maxLines = 1,
      modifier = Modifier.fillMaxWidth().basicMarquee(initialDelayMillis = 1500, velocity = 30.dp),
    )
    Spacer(Modifier.height(3.dp))
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text(
        text = artistName,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium,
        color = Color.White.copy(alpha = 0.80f),
        maxLines = 1,
        modifier =
          Modifier.weight(1f, fill = false)
            .basicMarquee(initialDelayMillis = 1500, velocity = 30.dp),
      )
      if (primaryArtistId != null) {
        Spacer(Modifier.width(8.dp))
        Box(
          modifier =
            Modifier.clip(RoundedCornerShape(16.dp))
              .background(Color.White.copy(alpha = 0.10f))
              .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
              .clickable(role = Role.Button) { onArtist(primaryArtistId) }
              .padding(horizontal = 10.dp, vertical = 3.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = stringResource(R.string.view_artist),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.95f),
          )
        }
      }
    }
    if (!albumName.isNullOrBlank()) {
      Spacer(Modifier.height(2.dp))
      Text(
        text = albumName,
        style = MaterialTheme.typography.bodySmall,
        color = Color.White.copy(alpha = 0.60f),
        maxLines = 1,
        modifier =
          Modifier.fillMaxWidth().basicMarquee(initialDelayMillis = 2000, velocity = 25.dp),
      )
    }
  }
}

@Composable
private fun RightActionPanel(
  isLiked: Boolean,
  likeAccentColor: Color,
  lyricsAvailable: Boolean,
  downloadState: Int?,
  actions: MusicFlowPageActions,
  modifier: Modifier = Modifier,
) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp),
    modifier = modifier,
  ) {
    // 1. Like / Favorite
    FlowGlassIconButton(
      icon = if (isLiked) R.drawable.favorite else R.drawable.favorite_border,
      label = stringResource(if (isLiked) R.string.music_flow_unlike else R.string.action_like),
      tint = if (isLiked) likeAccentColor else Color.White,
      active = isLiked,
      onClick = actions.onLike,
    )
    // 2. Add to Playlist
    FlowGlassIconButton(
      icon = R.drawable.playlist_add,
      label = stringResource(R.string.add_to_playlist),
      onClick = actions.onAddToPlaylist,
    )
    // 3. Lyrics
    FlowGlassIconButton(
      icon = R.drawable.lyrics,
      label = stringResource(R.string.lyrics),
      tint = if (lyricsAvailable) Color.White else Color.White.copy(alpha = 0.45f),
      enabled = lyricsAvailable,
      onClick = actions.onLyrics,
    )
    // 4. Download
    DownloadGlassButton(
      downloadState = downloadState,
      onClick = actions.onDownload,
    )
    // 5. Share
    FlowGlassIconButton(
      icon = R.drawable.share,
      label = stringResource(R.string.share),
      onClick = actions.onShare,
    )
    // 6. More Options
    FlowGlassIconButton(
      icon = R.drawable.more_vert,
      label = stringResource(R.string.more_options),
      onClick = actions.onMore,
    )
  }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaybackControlsSection(
  isCurrentPlayback: Boolean,
  isPlaying: Boolean,
  isBuffering: Boolean,
  canGoPrevious: Boolean,
  canGoNext: Boolean,
  showTransportControls: Boolean = true,
  accentColor: Color,
  progress: () -> Float,
  position: () -> Long,
  duration: () -> Long,
  onSeek: (Float) -> Unit,
  onPrevious: () -> Unit,
  onTogglePlay: () -> Unit,
  onNext: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var isDragging by remember { mutableStateOf(false) }
  var dragProgress by remember { mutableFloatStateOf(0f) }

  val currentProgress = if (isDragging) dragProgress else if (isCurrentPlayback) progress() else 0f
  val currentDuration = duration().coerceAtLeast(0L)
  val displayedPosition =
    if (isDragging) (currentDuration * dragProgress).toLong() else position().coerceAtLeast(0L)

  Column(modifier = modifier.fillMaxWidth()) {
    Slider(
      value = currentProgress.coerceIn(0f, 1f),
      onValueChange = { fraction ->
        if (isCurrentPlayback) {
          isDragging = true
          dragProgress = fraction
        }
      },
      onValueChangeFinished = {
        if (isCurrentPlayback && isDragging) {
          onSeek(dragProgress)
          isDragging = false
        }
      },
      enabled = isCurrentPlayback && currentDuration > 0L,
      colors =
        SliderDefaults.colors(
          thumbColor = accentColor,
          activeTrackColor = accentColor,
          inactiveTrackColor = Color.White.copy(alpha = 0.25f),
          disabledThumbColor = Color.White.copy(alpha = 0.4f),
          disabledActiveTrackColor = Color.White.copy(alpha = 0.4f),
          disabledInactiveTrackColor = Color.White.copy(alpha = 0.16f),
        ),
      modifier = Modifier.fillMaxWidth().height(24.dp),
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = makeTimeString(displayedPosition),
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
        color = Color.White.copy(alpha = 0.72f),
      )
      Text(
        text = if (currentDuration > 0L) makeTimeString(currentDuration) else "--:--",
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
        color = Color.White.copy(alpha = 0.72f),
      )
    }

    if (showTransportControls) {
      Spacer(Modifier.height(18.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // Previous button (spacious borderless style matching reference layout)
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier.size(56.dp)
              .clip(CircleShape)
              .clickable(
                enabled = canGoPrevious,
                role = Role.Button,
                onClickLabel = stringResource(R.string.music_flow_previous),
                onClick = onPrevious,
              ),
        ) {
          Icon(
            painter = painterResource(R.drawable.skip_previous),
            contentDescription = stringResource(R.string.music_flow_previous),
            tint = Color.White.copy(alpha = if (canGoPrevious) 0.96f else 0.35f),
            modifier = Modifier.size(38.dp),
          )
        }

        // Primary Play / Pause button
        val playPauseLabel =
          stringResource(if (isCurrentPlayback && isPlaying) R.string.pause else R.string.play)
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier.size(68.dp)
              .clip(CircleShape)
              .clickable(
                role = Role.Button,
                onClickLabel = playPauseLabel,
                onClick = onTogglePlay,
              )
              .semantics { contentDescription = playPauseLabel },
        ) {
          if (isCurrentPlayback && isBuffering) {
            CircularProgressIndicator(
              color = Color.White,
              strokeWidth = 3.dp,
              modifier = Modifier.size(34.dp),
            )
          } else {
            val showPause = isCurrentPlayback && isPlaying
            Icon(
              painter = painterResource(if (showPause) R.drawable.pause else R.drawable.play),
              contentDescription = null,
              tint = Color.White,
              modifier =
                Modifier.size(48.dp).then(if (!showPause) Modifier.offset(x = 2.dp) else Modifier),
            )
          }
        }

        // Next button
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier.size(56.dp)
              .clip(CircleShape)
              .clickable(
                enabled = canGoNext,
                role = Role.Button,
                onClickLabel = stringResource(R.string.music_flow_next),
                onClick = onNext,
              ),
        ) {
          Icon(
            painter = painterResource(R.drawable.skip_next),
            contentDescription = stringResource(R.string.music_flow_next),
            tint = Color.White.copy(alpha = if (canGoNext) 0.96f else 0.35f),
            modifier = Modifier.size(38.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun FlowGlassIconButton(
  icon: Int,
  label: String,
  tint: Color = Color.White,
  enabled: Boolean = true,
  active: Boolean = false,
  onClick: () -> Unit,
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      Modifier.size(40.dp)
        .clip(CircleShape)
        .background(if (active) tint.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.48f))
        .border(
          1.dp,
          if (active) tint.copy(alpha = 0.48f) else Color.White.copy(alpha = 0.22f),
          CircleShape,
        )
        .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
        .semantics { contentDescription = label },
  ) {
    Icon(
      painter = painterResource(icon),
      contentDescription = null,
      tint = if (enabled) tint else tint.copy(alpha = 0.35f),
      modifier = Modifier.size(20.dp),
    )
  }
}

@Composable
private fun DownloadGlassButton(
  downloadState: Int?,
  onClick: () -> Unit,
) {
  when (downloadState) {
    Download.STATE_COMPLETED -> {
      FlowGlassIconButton(
        icon = R.drawable.offline,
        label = stringResource(R.string.remove_download),
        active = true,
        onClick = onClick,
      )
    }
    Download.STATE_QUEUED,
    Download.STATE_DOWNLOADING -> {
      val label = stringResource(R.string.downloading)
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier.size(40.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.48f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label },
      ) {
        CircularProgressIndicator(
          modifier = Modifier.size(18.dp),
          strokeWidth = 2.dp,
          color = Color.White,
        )
      }
    }
    else -> {
      FlowGlassIconButton(
        icon = R.drawable.download,
        label = stringResource(R.string.action_download),
        onClick = onClick,
      )
    }
  }
}

@Composable
fun MusicFlowPagePlaceholder(modifier: Modifier = Modifier) {
  Box(
    modifier = modifier.fillMaxSize().background(Color.Black),
  ) {
    ShimmerHost(modifier = Modifier.fillMaxSize()) {
      Column(
        modifier =
          Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = TOP_BAR_HEIGHT + 48.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Box(
          modifier =
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 62.dp, vertical = 10.dp),
          contentAlignment = Alignment.Center,
        ) {
          Box(
            modifier =
              Modifier.widthIn(max = 310.dp)
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)),
          )
        }

        Column(
          modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 76.dp),
        ) {
          TextPlaceholder(
            height = 24.dp,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(0.70f),
          )
          Spacer(Modifier.height(8.dp))
          TextPlaceholder(
            height = 16.dp,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth(0.45f),
          )
        }

        Spacer(Modifier.height(18.dp))

        TextPlaceholder(
          height = 4.dp,
          shape = RoundedCornerShape(2.dp),
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )

        Spacer(Modifier.height(18.dp))

        Row(
          horizontalArrangement = Arrangement.spacedBy(24.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier.size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)),
          )
          Box(
            modifier =
              Modifier.size(54.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)),
          )
          Box(
            modifier =
              Modifier.size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)),
          )
        }
      }
    }
  }
}
