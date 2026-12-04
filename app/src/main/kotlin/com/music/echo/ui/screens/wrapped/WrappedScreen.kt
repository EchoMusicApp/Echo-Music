package com.music.echo.ui.screens.wrapped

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.models.WatchEndpoint
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.queues.YouTubeQueue
import kotlin.math.sin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

private const val SLIDE_COUNT = 9
private const val SLIDE_DURATION_MS = 8500L
private const val LAST_SLIDE = SLIDE_COUNT - 1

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
  val playerConnection = LocalPlayerConnection.current
  val selectedRange by viewModel.selectedRange.collectAsState()
  val isSavingPlaylist by viewModel.isPlaylistSaving.collectAsState()
  val playlistSaved by viewModel.playlistSaved.collectAsState()
  val isPlaying by (playerConnection?.isPlaying ?: MutableStateFlow(false)).collectAsState()

  var currentSlide by remember { mutableIntStateOf(0) }
  var held by remember { mutableStateOf(false) }
  var editorOpen by remember { mutableStateOf(false) }
  var slideProgress by remember { mutableFloatStateOf(0f) }
  var posterTheme by remember { mutableStateOf(WrappedPosterTheme.VIOLET_MINT) }
  val dragX = remember { Animatable(0f) }

  fun goTo(index: Int) {
    val target = index.coerceIn(0, LAST_SLIDE)
    if (target == currentSlide) return
    currentSlide = target
    slideProgress = 0f
    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
  }

  BackHandler {
    if (editorOpen) editorOpen = false else navController.navigateUp()
  }

  LaunchedEffect(data.topSong) {
    val topSong = data.topSong
    if (topSong != null && playerConnection != null) {
      if (playerConnection.mediaMetadata.value?.id != topSong.id) {
        playerConnection.playQueue(
          YouTubeQueue(
            endpoint = WatchEndpoint(topSong.id),
            preloadItem = topSong.toMediaMetadata(),
          ),
        )
      } else if (!playerConnection.isPlaying.value) {
        playerConnection.play()
      }
    }
  }
  DisposableEffect(Unit) { onDispose { playerConnection?.pause() } }

  val paused = held || editorOpen || currentSlide == LAST_SLIDE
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

  val palette =
    animatePalette(
      if (currentSlide < LAST_SLIDE) SlidePalettes[currentSlide] else posterTheme.stagePalette(),
    )

  Box(Modifier.fillMaxSize().background(palette.base)) {
    AuroraBackground(palette)

    Column(
      Modifier.fillMaxSize()
        .systemBarsPadding()
        .pointerInput(editorOpen) {
          if (editorOpen) return@pointerInput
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
        .pointerInput(editorOpen) {
          if (editorOpen) return@pointerInput
          var total = 0f
          detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = {
              val threshold = 72.dp.toPx()
              when {
                total < -threshold -> goTo(currentSlide + 1)
                total > threshold -> goTo(currentSlide - 1)
              }
              scope.launch { dragX.animateTo(0f, spring(dampingRatio = 0.7f)) }
            },
            onDragCancel = { scope.launch { dragX.animateTo(0f, spring()) } },
            onHorizontalDrag = { change, amount ->
              change.consume()
              total += amount
              scope.launch { dragX.snapTo(total) }
            },
          )
        },
    ) {
      StoryProgress(currentSlide, slideProgress, palette.ink)
      StoryHeader(
        data = data,
        selectedRange = selectedRange,
        isPlaying = isPlaying,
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
        },
        onToggleSound = { if (isPlaying) playerConnection?.pause() else playerConnection?.play() },
        onClose = { navController.navigateUp() },
      )

      Box(
        Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp).graphicsLayer {
          translationX = dragX.value * 0.35f
          rotationZ = dragX.value / size.width * 4f
        },
      ) {
        AnimatedContent(
          targetState = currentSlide,
          transitionSpec = {
            val forward = targetState > initialState
            val enter =
              fadeIn(tween(380, delayMillis = 80)) +
                scaleIn(
                  tween(700, easing = EaseOutQuint),
                  initialScale = if (forward) 1.14f else 0.86f,
                )
            val exit =
              fadeOut(tween(240)) +
                scaleOut(
                  tween(420, easing = EaseOutQuint),
                  targetScale = if (forward) 0.86f else 1.14f,
                ) +
                slideOutVertically(tween(420)) { if (forward) -it / 12 else it / 12 }
            (enter togetherWith exit).using(SizeTransform(clip = false))
          },
          label = "wrappedSlide",
        ) { slide ->
          when (slide) {
            0 -> IntroSlide(data, palette) { goTo(1) }
            1 -> MinutesSlide(data, palette)
            2 -> ExplorationSlide(data, palette)
            3 ->
              TopSongSlide(data, palette, isPlaying) {
                if (isPlaying) playerConnection?.pause() else playerConnection?.play()
              }
            4 -> TopSongsSlide(data, palette)
            5 -> TopArtistSlide(data, palette)
            6 -> TopArtistsSlide(data, palette)
            7 -> PersonaSlide(data, palette)
            else ->
              RecapSlide(
                data = data,
                palette = palette,
                posterTheme = posterTheme,
                isSaving = isSavingPlaylist,
                isSaved = playlistSaved,
                onOpenEditor = { editorOpen = true },
                onSavePlaylist = {
                  viewModel.createWrappedPlaylist(data) { success ->
                    Toast.makeText(
                        context,
                        if (success) "Saved 'Your ${data.yearLabel} Wrapped' to your library"
                        else "Couldn't create the playlist",
                        Toast.LENGTH_SHORT,
                      )
                      .show()
                  }
                },
                onReplay = { goTo(0) },
              )
          }
        }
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
        onThemeChange = { posterTheme = it },
        onClose = { editorOpen = false },
      )
    }
  }
}

@Composable
private fun StoryProgress(current: Int, progress: Float, tint: Color) {
  Row(
    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp),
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
  isPlaying: Boolean,
  tint: Color,
  onCycleRange: () -> Unit,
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
      modifier = Modifier.size(24.dp),
    )
    Spacer(Modifier.width(8.dp))
    Text("Echo Music", style = displayStyle(18.sp, 700, -0.02f), color = tint)
    Spacer(Modifier.width(10.dp))
    Row(
      Modifier.clip(CircleShape)
        .background(tint.copy(alpha = 0.14f))
        .clickable(onClick = onCycleRange)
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
    RoundIconButton(
      if (isPlaying) R.drawable.volume_up else R.drawable.volume_off,
      if (isPlaying) "Mute" else "Play music",
      onToggleSound,
      tint,
    )
    Spacer(Modifier.width(8.dp))
    RoundIconButton(R.drawable.close, "Close", onClose, tint)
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
