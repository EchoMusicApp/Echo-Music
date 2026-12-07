package com.music.echo.ui.screens.wrapped

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.palette.graphics.Palette
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.music.innertube.models.WatchEndpoint
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.queues.YouTubeQueue
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SLIDES = WrappedSlideKind.entries
private val SLIDE_COUNT = SLIDES.size
private const val SLIDE_DURATION_MS = 9500L
private val LAST_SLIDE = SLIDE_COUNT - 1

private val EaseOutQuint = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Composable
fun WrappedScreen(navController: NavController, viewModel: EchoWrappedViewModel = hiltViewModel()) {
  val uiState by viewModel.uiState.collectAsState()

  when (val state = uiState) {
    is WrappedUiState.Loading -> WrappedLoading()
    is WrappedUiState.InsufficientData ->
      InsufficientDataView(state = state, onBack = { navController.navigateUp() })
    is WrappedUiState.Ready -> WrappedStory(state.data, viewModel, navController)
  }
}

@Composable
private fun WrappedStory(
  data: WrappedData,
  viewModel: EchoWrappedViewModel,
  navController: NavController,
) {
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val reduceMotion = remember { context.isWrappedReducedMotion() }
  val playerConnection = LocalPlayerConnection.current

  val selectedRange by viewModel.selectedRange.collectAsState()
  val isSavingPlaylist by viewModel.isPlaylistSaving.collectAsState()
  val playlistSaved by viewModel.playlistSaved.collectAsState()
  val savedPlaylistId by viewModel.savedPlaylistId.collectAsState()
  val samplingGenre by viewModel.samplingGenre.collectAsState()
  val samplingTrackLabel by viewModel.samplingTrackLabel.collectAsState()
  val guessEvaluation by viewModel.listeningAgeGuessEvaluation.collectAsState()
  val isPlaying by (playerConnection?.isPlaying ?: MutableStateFlow(false)).collectAsState()

  var currentSlide by remember { mutableIntStateOf(0) }
  var held by remember { mutableStateOf(false) }
  var editorOpen by remember { mutableStateOf(false) }
  var editorSlideKind by remember { mutableStateOf<WrappedSlideKind?>(null) }
  var editorTradingCardIndex by remember { mutableIntStateOf(0) }
  var editorReceiptCategory by remember { mutableStateOf(ReceiptCategory.SONGS) }
  var activeTradingCardIndex by remember { mutableIntStateOf(0) }
  var activeReceiptSlideCategory by remember { mutableStateOf(ReceiptCategory.SONGS) }
  var activeReceiptCategory by remember { mutableStateOf<ReceiptCategory?>(null) }
  var listeningAgeRevealed by remember { mutableStateOf(false) }
  var isMuted by remember { mutableStateOf(false) }
  var slideProgress by remember { mutableFloatStateOf(0f) }
  var posterTheme by remember { mutableStateOf(WrappedPosterTheme.VIOLET_MINT) }
  val dragX = remember { Animatable(0f) }
  val dragDownY = remember { Animatable(0f) }
  val pullRawY = remember { mutableFloatStateOf(0f) }
  val density = LocalDensity.current
  val dismissThresholdPx = remember(density) { with(density) { 120.dp.toPx() } }
  val dragSlopPx = remember(density) { with(density) { 24.dp.toPx() } }
  val extractedColors = remember { mutableStateMapOf<String, Color>() }

  val activeKind = SLIDES[currentSlide]

  fun goTo(index: Int) {
    val target = index.coerceIn(0, LAST_SLIDE)
    if (target == currentSlide) return
    currentSlide = target
    slideProgress = 0f
    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
  }

  fun openShareForSlide(
    kind: WrappedSlideKind? = activeKind,
    tradingCardIndex: Int = activeTradingCardIndex,
    receiptCategory: ReceiptCategory = activeReceiptSlideCategory,
  ) {
    editorSlideKind = kind
    editorTradingCardIndex = tradingCardIndex
    editorReceiptCategory = receiptCategory
    editorOpen = true
  }

  fun applyVerticalDismissDelta(dragAmount: Float): Boolean {
    if (dragAmount > 0f || pullRawY.floatValue > 0f) {
      pullRawY.floatValue = (pullRawY.floatValue + dragAmount).coerceAtLeast(0f)
      if (pullRawY.floatValue > dragSlopPx) {
        scope.launch { dragDownY.snapTo((pullRawY.floatValue - dragSlopPx) * 0.45f) }
        return true
      }
      scope.launch { dragDownY.snapTo(0f) }
    }
    return false
  }

  fun finishVerticalDismiss() {
    val pulled = pullRawY.floatValue
    pullRawY.floatValue = 0f
    if (pulled > dismissThresholdPx) {
      navController.navigateUp()
    } else {
      scope.launch { dragDownY.animateTo(0f, spring(dampingRatio = 0.75f)) }
    }
  }

  fun handleSaveOrOpenPlaylist() {
    val existingId = savedPlaylistId
    if (playlistSaved && existingId != null) {
      navController.navigate("local_playlist/$existingId")
      return
    }
    viewModel.createWrappedPlaylist(data) { success ->
      Toast.makeText(
          context,
          if (success) "Saved 'My Top Songs ${data.yearLabel}' to your library"
          else "Couldn't create the playlist",
          Toast.LENGTH_SHORT,
        )
        .show()
    }
  }

  BackHandler {
    when {
      editorOpen -> editorOpen = false
      activeReceiptCategory != null -> activeReceiptCategory = null
      else -> navController.navigateUp()
    }
  }

  // Extract artwork tint dynamically per slide hero artwork
  val heroImageUrl =
    when (activeKind) {
      WrappedSlideKind.INTRO_TRACK -> data.introTrack?.thumbnailUrl ?: data.topSong?.thumbnailUrl
      WrappedSlideKind.TOP_SONG_JOURNEY,
      WrappedSlideKind.SONG_STATS -> data.topSong?.thumbnailUrl
      WrappedSlideKind.ALBUM_STATS -> data.topAlbum?.thumbnailUrl
      WrappedSlideKind.ARTIST_STATS,
      WrappedSlideKind.ARTIST_TRADING_CARDS,
      WrappedSlideKind.THANK_YOU -> data.topArtist?.let { data.imageFor(it) }
      WrappedSlideKind.PODCAST_STATS -> data.topPodcasts.firstOrNull()?.thumbnailUrl
      WrappedSlideKind.TOP_PLAYLISTS -> data.top5Playlists.firstOrNull()?.thumbnailUrl
      else -> null
    }

  LaunchedEffect(heroImageUrl) {
    val url = heroImageUrl ?: return@LaunchedEffect
    if (extractedColors.containsKey(url)) return@LaunchedEffect
    withContext(Dispatchers.IO) {
      runCatching {
        val loader = ImageLoader(context)
        val req = ImageRequest.Builder(context).data(url).allowHardware(false).build()
        val result = loader.execute(req) as? SuccessResult ?: return@runCatching
        val bmp: Bitmap = result.image.toBitmap()
        val p = Palette.from(bmp).generate()
        val pickedInt = p.vibrantSwatch?.rgb ?: p.lightVibrantSwatch?.rgb ?: p.dominantSwatch?.rgb
        if (pickedInt != null) {
          extractedColors[url] = Color(pickedInt)
        }
      }
    }
  }

  // Audio playback synchronization per slide unless muted or sampling a specific genre
  val targetTrackForSlide =
    when (activeKind) {
      WrappedSlideKind.INTRO_TRACK -> data.introTrack ?: data.topSong
      WrappedSlideKind.SONG_STATS,
      WrappedSlideKind.TOP_SONG_JOURNEY -> data.topSong
      WrappedSlideKind.ARTIST_STATS,
      WrappedSlideKind.THANK_YOU ->
        data.top5ArtistEntries.firstOrNull()?.topSongForArtist ?: data.topSong
      else -> null
    }

  LaunchedEffect(data.yearLabel, activeKind, isMuted) {
    if (isMuted) {
      playerConnection?.pause()
      return@LaunchedEffect
    }
    if (samplingGenre != null && activeKind == WrappedSlideKind.GENRE_STATS) return@LaunchedEffect
    val song = targetTrackForSlide ?: return@LaunchedEffect
    if (playerConnection != null && playerConnection.mediaMetadata.value?.id != song.id) {
      playerConnection.playQueue(
        YouTubeQueue(
          endpoint = WatchEndpoint(song.id),
          preloadItem = song.toMediaMetadata(),
        ),
      )
    } else if (playerConnection != null && !playerConnection.isPlaying.value && currentSlide == 0) {
      playerConnection.play()
    }
  }
  DisposableEffect(Unit) { onDispose { playerConnection?.pause() } }

  // Pause auto-advance when user interacts, reads receipts, guesses listening age, or reaches
  // finale
  val awaitingGuess =
    activeKind == WrappedSlideKind.LISTENING_AGE &&
      data.listeningAge.previousAge != null &&
      !listeningAgeRevealed &&
      guessEvaluation == null
  val paused =
    held ||
      editorOpen ||
      activeReceiptCategory != null ||
      awaitingGuess ||
      (activeKind == WrappedSlideKind.GENRE_STATS && samplingGenre != null) ||
      currentSlide == LAST_SLIDE

  LaunchedEffect(currentSlide, paused) {
    if (paused) return@LaunchedEffect
    val startProgress = slideProgress
    var startFrame = -1L
    while (true) {
      val frame = withFrameMillis { it }
      if (startFrame < 0) startFrame = frame
      val p = (startProgress + (frame - startFrame).toFloat() / SLIDE_DURATION_MS).coerceIn(0f, 1f)
      slideProgress = p
      if (p >= 1f) {
        goTo(currentSlide + 1)
        break
      }
    }
  }

  val targetPalette =
    if (currentSlide < LAST_SLIDE) {
      paletteForSlide(currentSlide, heroImageUrl?.let { extractedColors[it] })
    } else {
      posterTheme.stagePalette()
    }
  val palette = animatePalette(targetPalette)

  val canNavigateStory = !editorOpen && activeReceiptCategory == null && !awaitingGuess

  LaunchedEffect(editorOpen, activeReceiptCategory, currentSlide) {
    pullRawY.floatValue = 0f
    dragDownY.snapTo(0f)
  }

  val dismissNestedScroll =
    remember(editorOpen, activeReceiptCategory, dismissThresholdPx, dragSlopPx) {
      object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
          if (
            editorOpen || activeReceiptCategory != null || source != NestedScrollSource.UserInput
          ) {
            return Offset.Zero
          }
          if (available.y < 0f && pullRawY.floatValue > 0f) {
            val prev = pullRawY.floatValue
            applyVerticalDismissDelta(available.y)
            val delta = pullRawY.floatValue - prev
            return Offset(0f, delta)
          }
          return Offset.Zero
        }

        override fun onPostScroll(
          consumed: Offset,
          available: Offset,
          source: NestedScrollSource,
        ): Offset {
          if (
            editorOpen || activeReceiptCategory != null || source != NestedScrollSource.UserInput
          ) {
            return Offset.Zero
          }
          if (available.y > 0f && consumed.y == 0f) {
            applyVerticalDismissDelta(available.y)
            return Offset(0f, available.y)
          }
          return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
          if (pullRawY.floatValue > 0f) {
            val consumed = pullRawY.floatValue > dragSlopPx
            finishVerticalDismiss()
            return if (consumed) available else Velocity.Zero
          }
          return Velocity.Zero
        }
      }
    }

  Box(
    Modifier.fillMaxSize().background(palette.base).graphicsLayer {
      translationY = dragDownY.value.coerceAtLeast(0f)
    },
  ) {
    AuroraBackground(palette, reduceMotion = reduceMotion)

    Column(
      Modifier.fillMaxSize()
        .systemBarsPadding()
        .nestedScroll(dismissNestedScroll)
        .semantics {
          if (canNavigateStory) {
            customActions = buildList {
              if (currentSlide > 0) {
                add(
                  CustomAccessibilityAction("Previous story") {
                    goTo(currentSlide - 1)
                    true
                  },
                )
              }
              if (currentSlide < LAST_SLIDE) {
                add(
                  CustomAccessibilityAction("Next story") {
                    goTo(currentSlide + 1)
                    true
                  },
                )
              }
            }
          }
        }
        .pointerInput(editorOpen, activeReceiptCategory, awaitingGuess) {
          if (editorOpen || activeReceiptCategory != null || awaitingGuess) return@pointerInput
          detectTapGestures(
            onPress = {
              held = true
              tryAwaitRelease()
              held = false
            },
            onTap = { offset ->
              if (offset.x < size.width * 0.3f) goTo(currentSlide - 1) else goTo(currentSlide + 1)
            },
          )
        }
        .pointerInput(editorOpen, activeReceiptCategory, activeKind) {
          if (
            editorOpen ||
              activeReceiptCategory != null ||
              activeKind == WrappedSlideKind.ARTIST_TRADING_CARDS
          ) {
            return@pointerInput
          }
          var totalX = 0f
          detectHorizontalDragGestures(
            onDragStart = { totalX = 0f },
            onDragEnd = {
              val threshold = 68.dp.toPx()
              when {
                totalX < -threshold -> goTo(currentSlide + 1)
                totalX > threshold -> goTo(currentSlide - 1)
              }
              scope.launch { dragX.animateTo(0f, spring(dampingRatio = 0.72f)) }
            },
            onDragCancel = { scope.launch { dragX.animateTo(0f, spring()) } },
            onHorizontalDrag = { change, amount ->
              change.consume()
              totalX += amount
              scope.launch { dragX.snapTo(totalX) }
            },
          )
        }
        .pointerInput(editorOpen, activeReceiptCategory) {
          if (editorOpen || activeReceiptCategory != null) return@pointerInput
          detectVerticalDragGestures(
            onDragStart = { pullRawY.floatValue = 0f },
            onDragEnd = { finishVerticalDismiss() },
            onDragCancel = {
              pullRawY.floatValue = 0f
              scope.launch { dragDownY.animateTo(0f, spring(dampingRatio = 0.75f)) }
            },
            onVerticalDrag = { change, dragAmount ->
              if (applyVerticalDismissDelta(dragAmount)) {
                change.consume()
              }
            },
          )
        },
    ) {
      StoryProgress(
        current = currentSlide,
        progress = slideProgress,
        tint = palette.ink,
        canNavigate = canNavigateStory,
        onPrevious = { goTo(currentSlide - 1) },
        onNext = { goTo(currentSlide + 1) },
      )
      StoryHeader(
        data = data,
        selectedRange = selectedRange,
        isMuted = isMuted,
        isPlaying = isPlaying,
        showShareButton = !awaitingGuess,
        tint = palette.ink,
        onCycleRange = {
          val next =
            when (selectedRange) {
              WrappedTimeRange.THIS_YEAR -> WrappedTimeRange.LAST_YEAR
              WrappedTimeRange.LAST_YEAR -> WrappedTimeRange.ALL_TIME
              WrappedTimeRange.ALL_TIME -> WrappedTimeRange.THIS_YEAR
            }
          viewModel.setTimeRange(next)
          currentSlide = 0
          slideProgress = 0f
          listeningAgeRevealed = false
          activeTradingCardIndex = 0
        },
        onShareSlide = { openShareForSlide(activeKind) },
        onToggleSound = {
          val nextMute = !isMuted
          isMuted = nextMute
          if (nextMute) {
            viewModel.cancelPendingSamples()
            playerConnection?.pause()
          } else {
            playerConnection?.play()
          }
        },
        onClose = { navController.navigateUp() },
      )

      Box(
        Modifier.weight(1f).fillMaxWidth().padding(top = 6.dp).graphicsLayer {
          translationX = dragX.value * 0.35f
          rotationZ = if (reduceMotion) 0f else dragX.value / size.width * 3.5f
        },
      ) {
        AnimatedContent(
          targetState = currentSlide,
          transitionSpec = {
            if (reduceMotion) {
              fadeIn(tween(150)) togetherWith fadeOut(tween(120))
            } else {
              val forward = targetState > initialState
              val enter =
                fadeIn(tween(340, delayMillis = 60)) +
                  scaleIn(
                    tween(620, easing = EaseOutQuint),
                    initialScale = if (forward) 1.08f else 0.92f,
                  )
              val exit =
                fadeOut(tween(220)) +
                  scaleOut(
                    tween(380, easing = EaseOutQuint),
                    targetScale = if (forward) 0.92f else 1.08f,
                  ) +
                  slideOutVertically(tween(380)) { if (forward) -it / 14 else it / 14 }
              (enter togetherWith exit).using(SizeTransform(clip = false))
            }
          },
          label = "wrappedSlide",
        ) { slide ->
          when (SLIDES[slide]) {
            WrappedSlideKind.INTRO_TRACK ->
              IntroTrackSlide(
                data = data,
                palette = palette,
                isPlaying = isPlaying && !isMuted,
                reduceMotion = reduceMotion,
                onPlayIntroTrack = {
                  (data.introTrack ?: data.topSong)?.let { s ->
                    isMuted = false
                    viewModel.sampleSong(s, playerConnection)
                  }
                },
                onStart = { goTo(1) },
              )

            WrappedSlideKind.TOTAL_MINUTES ->
              MinutesSlide(data = data, palette = palette, reduceMotion = reduceMotion)

            WrappedSlideKind.LISTENING_AGE ->
              ListeningAgeSlide(
                data = data,
                palette = palette,
                guessEvaluation = guessEvaluation,
                revealed = listeningAgeRevealed,
                reduceMotion = reduceMotion,
                onSubmitGuess = { guess ->
                  viewModel.submitListeningAgeGuess(guess)
                  listeningAgeRevealed = true
                },
                onSkipGuessReveal = { listeningAgeRevealed = true },
              )

            WrappedSlideKind.SOUND_STATUS ->
              SoundStatusSlide(data = data, palette = palette, reduceMotion = reduceMotion)

            WrappedSlideKind.GENRE_STATS ->
              GenreStatsSlide(
                data = data,
                palette = palette,
                samplingGenre = samplingGenre,
                samplingTrackLabel = samplingTrackLabel,
                isPlaying = isPlaying && !isMuted,
                reduceMotion = reduceMotion,
                onSampleGenre = { genre ->
                  isMuted = false
                  viewModel.sampleGenre(genre, playerConnection)
                },
              )

            WrappedSlideKind.SONG_STATS ->
              SongStatsSlide(
                data = data,
                palette = palette,
                isSaving = isSavingPlaylist,
                isSaved = playlistSaved,
                reduceMotion = reduceMotion,
                onSampleSong = { song ->
                  isMuted = false
                  viewModel.sampleSong(song, playerConnection)
                },
                onSaveOrOpenPlaylist = ::handleSaveOrOpenPlaylist,
                onOpenReceipt = { activeReceiptCategory = ReceiptCategory.SONGS },
              )

            WrappedSlideKind.TOP_SONG_JOURNEY ->
              TopSongJourneySlide(
                data = data,
                palette = palette,
                isPlaying = isPlaying && !isMuted,
                reduceMotion = reduceMotion,
                onSampleSong = { song ->
                  isMuted = false
                  viewModel.sampleSong(song, playerConnection)
                },
              )

            WrappedSlideKind.ALBUM_STATS ->
              AlbumStatsSlide(
                data = data,
                palette = palette,
                reduceMotion = reduceMotion,
                onOpenReceipt = { activeReceiptCategory = ReceiptCategory.ALBUMS },
              )

            WrappedSlideKind.TOP_PLAYLISTS ->
              TopPlaylistsSlide(
                data = data,
                palette = palette,
                reduceMotion = reduceMotion,
                onOpenPlaylist = { pl ->
                  val sampleId = pl.sampleSongId
                  if (sampleId != null) {
                    isMuted = false
                    viewModel.sampleSongById(sampleId, pl.name, playerConnection)
                  } else if (pl.isUserMix) {
                    navController.navigate("local_playlist/${pl.id}")
                  } else if (!pl.browseId.isNullOrBlank()) {
                    navController.navigate("online_playlist/${pl.browseId}")
                  }
                },
                onOpenReceipt = { activeReceiptCategory = ReceiptCategory.PLAYLISTS },
              )

            WrappedSlideKind.PODCAST_STATS ->
              PodcastStatsSlide(
                data = data,
                palette = palette,
                reduceMotion = reduceMotion,
                onOpenShow = { pod ->
                  if (!pod.showBrowseId.isNullOrBlank()) {
                    navController.navigate("online_playlist/${pod.showBrowseId}")
                  } else {
                    isMuted = false
                    viewModel.sampleSongById(pod.id, pod.title, playerConnection)
                  }
                },
                onOpenReceipt = { activeReceiptCategory = ReceiptCategory.PODCASTS },
              )

            WrappedSlideKind.ARTIST_STATS ->
              ArtistStatsSlide(
                data = data,
                palette = palette,
                reduceMotion = reduceMotion,
                onOpenReceipt = { activeReceiptCategory = ReceiptCategory.ARTISTS },
              )

            WrappedSlideKind.ARTIST_TRADING_CARDS ->
              ArtistTradingCardsSlide(
                data = data,
                palette = palette,
                reduceMotion = reduceMotion,
                onShareTradingCard = { index ->
                  activeTradingCardIndex = index
                  openShareForSlide(WrappedSlideKind.ARTIST_TRADING_CARDS, tradingCardIndex = index)
                },
                onActiveCardChanged = { activeTradingCardIndex = it },
                onSampleSignatureSong = { id, title ->
                  isMuted = false
                  viewModel.sampleSongById(id, title, playerConnection)
                },
              )

            WrappedSlideKind.LISTENING_PLACE ->
              ListeningPlaceSlide(data = data, palette = palette, reduceMotion = reduceMotion)

            WrappedSlideKind.YEAR_AS_BOOK ->
              YearAsBookSlide(data = data, palette = palette, reduceMotion = reduceMotion)

            WrappedSlideKind.TIME_MACHINE ->
              TimeMachineSlide(data = data, palette = palette, reduceMotion = reduceMotion)

            WrappedSlideKind.LISTENING_RECEIPTS ->
              ListeningReceiptsSlide(
                data = data,
                palette = palette,
                reduceMotion = reduceMotion,
                selectedCategory = activeReceiptSlideCategory,
                onCategoryChange = { activeReceiptSlideCategory = it },
                onShareReceiptSlide = { category ->
                  activeReceiptSlideCategory = category
                  openShareForSlide(
                    WrappedSlideKind.LISTENING_RECEIPTS,
                    receiptCategory = category,
                  )
                },
              )

            WrappedSlideKind.THANK_YOU ->
              ThankYouSlide(
                data = data,
                palette = palette,
                reduceMotion = reduceMotion,
                onContinueToPoster = { goTo(LAST_SLIDE) },
              )

            WrappedSlideKind.SUMMARY_POSTER ->
              RecapSlide(
                data = data,
                palette = palette,
                posterTheme = posterTheme,
                isSaving = isSavingPlaylist,
                isSaved = playlistSaved,
                reduceMotion = reduceMotion,
                onOpenEditor = { openShareForSlide(WrappedSlideKind.SUMMARY_POSTER) },
                onSaveOrOpenPlaylist = ::handleSaveOrOpenPlaylist,
                onReplay = {
                  listeningAgeRevealed = false
                  goTo(0)
                },
              )
          }
        }
      }
    }

    val openCategory = activeReceiptCategory
    AnimatedVisibility(
      visible = openCategory != null,
      enter = slideInVertically(tween(340, easing = EaseOutQuint)) { it } + fadeIn(tween(220)),
      exit = slideOutVertically(tween(260, easing = EaseOutQuint)) { it } + fadeOut(tween(180)),
    ) {
      if (openCategory != null) {
        ListeningReceiptSheet(
          data = data,
          initialCategory = openCategory,
          palette = palette,
          onClose = { activeReceiptCategory = null },
        )
      }
    }

    AnimatedVisibility(
      visible = editorOpen,
      enter = slideInVertically(tween(520, easing = EaseOutQuint)) { it } + fadeIn(tween(300)),
      exit = slideOutVertically(tween(380, easing = EaseOutQuint)) { it } + fadeOut(tween(250)),
    ) {
      WrappedShareEditor(
        data = data,
        theme = posterTheme,
        initialSlideKind = editorSlideKind,
        initialTradingCardIndex = editorTradingCardIndex,
        initialReceiptCategory = editorReceiptCategory,
        onThemeChange = { posterTheme = it },
        onClose = { editorOpen = false },
      )
    }
  }
}

@Composable
private fun StoryProgress(
  current: Int,
  progress: Float,
  tint: Color,
  canNavigate: Boolean,
  onPrevious: () -> Unit,
  onNext: () -> Unit,
) {
  Row(
    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).semantics {
      contentDescription = "Story progress, slide ${current + 1} of $SLIDE_COUNT"
      if (canNavigate) {
        customActions = buildList {
          if (current > 0) {
            add(
              CustomAccessibilityAction("Previous story") {
                onPrevious()
                true
              },
            )
          }
          if (current < LAST_SLIDE) {
            add(
              CustomAccessibilityAction("Next story") {
                onNext()
                true
              },
            )
          }
        }
      }
    },
    horizontalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    for (i in 0 until SLIDE_COUNT) {
      val fill =
        when {
          i < current -> 1f
          i == current -> if (current == LAST_SLIDE) 1f else progress
          else -> 0f
        }
      Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(tint.copy(alpha = 0.22f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fill).clip(CircleShape).background(tint))
      }
    }
  }
}

@Composable
private fun StoryHeader(
  data: WrappedData,
  selectedRange: WrappedTimeRange,
  isMuted: Boolean,
  isPlaying: Boolean,
  showShareButton: Boolean,
  tint: Color,
  onCycleRange: () -> Unit,
  onShareSlide: () -> Unit,
  onToggleSound: () -> Unit,
  onClose: () -> Unit,
) {
  Row(
    Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Image(
      painter = painterResource(R.drawable.ic_launcher_nobg),
      contentDescription = "Echo Music",
      colorFilter = ColorFilter.tint(tint),
      modifier = Modifier.size(22.dp),
    )
    Spacer(Modifier.width(8.dp))
    Text("Echo Music", style = displayStyle(16.sp, 700, -0.02f), color = tint)
    Spacer(Modifier.width(8.dp))
    Row(
      Modifier.clip(CircleShape)
        .background(tint.copy(alpha = 0.14f))
        .clickable(role = Role.Button, onClick = onCycleRange)
        .semantics { contentDescription = "Switch Wrapped year range, currently ${data.yearLabel}" }
        .padding(horizontal = 10.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      AnimatedContent(
        targetState = selectedRange to data.yearLabel,
        transitionSpec = {
          (fadeIn() + slideInVertically { it }) togetherWith
            (fadeOut() + slideOutVertically { -it })
        },
        label = "range",
      ) { (_, label) ->
        Text(label, style = labelStyle(10.sp, 800), color = tint)
      }
    }
    Spacer(Modifier.weight(1f))
    if (showShareButton) {
      RoundIconButton(
        R.drawable.share,
        "Share this slide",
        onShareSlide,
        tint,
      )
      Spacer(Modifier.width(6.dp))
    }
    RoundIconButton(
      if (!isMuted && isPlaying) R.drawable.volume_up else R.drawable.volume_off,
      if (!isMuted && isPlaying) "Mute preview audio" else "Unmute preview audio",
      onToggleSound,
      tint,
    )
    Spacer(Modifier.width(6.dp))
    RoundIconButton(R.drawable.close, "Close Wrapped", onClose, tint)
  }
}

@Composable
private fun WrappedLoading() {
  val palette = SlidePalettes[0]
  val t = rememberInfiniteTransition(label = "loading")
  val phase by
    t.animateFloat(
      0f,
      (2 * Math.PI).toFloat(),
      infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
      label = "p",
    )
  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    AuroraBackground(palette, energy = 0.8f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Row(
        Modifier.height(40.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        repeat(5) { i ->
          val h = 0.35f + 0.65f * ((sin(phase + i * 0.9f) + 1f) / 2f)
          Box(Modifier.width(6.dp).fillMaxHeight(h).clip(CircleShape).background(palette.accent))
        }
      }
      Spacer(Modifier.height(22.dp))
      Text("Tuning up", style = displayStyle(26.sp, 800), color = Color.White)
      Text("your year in music", style = accentStyle(22.sp), color = palette.accent)
    }
  }
}

@Composable
private fun InsufficientDataView(
  state: WrappedUiState.InsufficientData,
  onBack: () -> Unit,
) {
  val palette = SlidePalettes[0]
  Box(Modifier.fillMaxSize()) {
    AuroraBackground(palette, energy = 0.7f)
    Column(
      Modifier.fillMaxSize().systemBarsPadding().padding(28.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Image(
        painter = painterResource(R.drawable.ic_launcher_nobg),
        contentDescription = "Echo Music",
        colorFilter = ColorFilter.tint(palette.accent),
        modifier = Modifier.size(64.dp),
      )
      Spacer(Modifier.height(22.dp))
      Text("MORE MUSIC NEEDED", style = labelStyle(12.sp), color = palette.accent)
      Spacer(Modifier.height(8.dp))
      Text("Keep", style = displayStyle(40.sp, 800), color = Color.White)
      Text("listening", style = accentStyle(40.sp), color = palette.accent)
      Spacer(Modifier.height(14.dp))
      Text(
        "You've played ${state.songsPlayed} songs so far. Play at least ${state.minSongsRequired} to unlock your Echo Wrapped.",
        style = bodyStyle(15.sp),
        color = Color.White.copy(alpha = 0.72f),
        textAlign = TextAlign.Center,
      )
      Spacer(Modifier.height(28.dp))
      Box(
        Modifier.fillMaxWidth()
          .height(52.dp)
          .clip(CircleShape)
          .background(palette.accent)
          .clickable(onClick = onBack),
        contentAlignment = Alignment.Center,
      ) {
        Text("Go back and listen", style = bodyStyle(15.sp, 800), color = palette.base)
      }
    }
  }
}
