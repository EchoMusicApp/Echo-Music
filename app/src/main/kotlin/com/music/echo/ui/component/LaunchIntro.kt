package echo.music.iad1tya.ui.component

import android.media.AudioManager
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import echo.music.iad1tya.R
import kotlinx.coroutines.delay

/** The intro video's own background, so its faded edges blend into the screen around it. */
private val LaunchIntroBackground = Color(0xFF050407)

/** Ends the intro even if the video never reports that it ended. */
private const val LaunchIntroTimeoutMs = 8_000L

/**
 * Plays the Echo logo intro over the app as it opens. Tapping it, pressing back or leaving the app
 * skips it. The sound stays off while other audio plays or the phone is not on ring. [onFinished]
 * is called once, when the video ends, is skipped or cannot play.
 */
@Composable
fun LaunchIntro(onFinished: () -> Unit, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val currentOnFinished by rememberUpdatedState(onFinished)
  val player = remember {
    val audioManager = context.getSystemService(AudioManager::class.java)
    val muted =
      audioManager == null ||
        audioManager.isMusicActive ||
        audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL
    ExoPlayer.Builder(context).build().apply {
      volume = if (muted) 0f else 1f
      setMediaItem(
        MediaItem.fromUri("android.resource://${context.packageName}/${R.raw.launch_intro}")
      )
      prepare()
      playWhenReady = true
    }
  }
  var finished by remember { mutableStateOf(false) }
  val finish = {
    if (!finished) {
      finished = true
      player.pause()
      currentOnFinished()
    }
  }

  DisposableEffect(player) {
    val listener =
      object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
          if (playbackState == Player.STATE_ENDED) finish()
        }

        override fun onPlayerError(error: PlaybackException) {
          finish()
        }
      }
    player.addListener(listener)
    onDispose {
      player.removeListener(listener)
      player.release()
    }
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP) finish()
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(Unit) {
    delay(LaunchIntroTimeoutMs)
    finish()
  }

  BackHandler(enabled = !finished) { finish() }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(LaunchIntroBackground)
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = finish,
        ),
    contentAlignment = Alignment.Center,
  ) {
    AndroidView(
      factory = { viewContext -> TextureView(viewContext).also(player::setVideoTextureView) },
      modifier = Modifier.sizeIn(maxWidth = 480.dp, maxHeight = 480.dp).aspectRatio(1f),
    )
  }
}
