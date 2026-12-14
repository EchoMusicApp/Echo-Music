package echo.music.iad1tya.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R

/**
 * "Mix", an action like Play and Shuffle: starts the playlist, album or radio ([onPlay]) DJ-mixed,
 * for this listening only. Asks first whether to also pick the best-mixing next song, and says what
 * the look-ahead costs in data and battery.
 */
@Composable
fun MixPlayButton(modifier: Modifier = Modifier, onPlay: () -> Unit) {
  val playerConnection = LocalPlayerConnection.current ?: return
  var asking by remember { mutableStateOf(false) }
  fun start(pickBest: Boolean) {
    playerConnection.service.startMixSession(pickBest)
    onPlay()
  }
  FilledTonalButton(
    onClick = { asking = true },
    modifier = modifier.height(48.dp),
  ) {
    MixBars(
      animated = true,
      color = MaterialTheme.colorScheme.onSecondaryContainer,
      size = 18.dp,
    )
    Spacer(Modifier.size(8.dp))
    Text(stringResource(R.string.mix_source_beta), style = MaterialTheme.typography.labelLarge, maxLines = 1)
  }
  if (asking) {
    MixStartDialog(
      onDismiss = { asking = false },
      onStart = { pickBest ->
        asking = false
        start(pickBest)
      },
    )
  }
}

/**
 * Asked every time a mix is started, wherever from: whether to also pick the best-mixing next song.
 * Says what the look-ahead costs in data and battery. Dismissed, nothing starts.
 */
@Composable
private fun MixStartDialog(onDismiss: () -> Unit, onStart: (pickBest: Boolean) -> Unit) {
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(painterResource(R.drawable.graphic_eq), contentDescription = null) },
    title = { Text(stringResource(R.string.mix_source_beta)) },
    text = {
      Column {
        Text(stringResource(R.string.mix_ask_pick_best))
        Spacer(Modifier.height(12.dp))
        Text(
          stringResource(R.string.mix_data_warning),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
          stringResource(R.string.mix_beta_notice),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      TextButton(onClick = { onStart(true) }) { Text(stringResource(R.string.mix_ask_pick_best_yes)) }
    },
    dismissButton = {
      TextButton(onClick = { onStart(false) }) { Text(stringResource(R.string.mix_ask_pick_best_no)) }
    },
  )
}

/** The mix switches for the queue playing now, in the queue sheet (for this listening only). */
@Composable
fun MixQueueSwitches(modifier: Modifier = Modifier) {
  val playerConnection = LocalPlayerConnection.current ?: return
  val on by playerConnection.service.mixOn.collectAsState()
  val pickBest by playerConnection.service.mixPickBest.collectAsState()
  val analysis by playerConnection.analysisProgress.collectAsState()
  var confirming by remember { mutableStateOf(false) }
  Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
      Icon(painter = painterResource(R.drawable.graphic_eq), contentDescription = null, modifier = Modifier.size(22.dp))
      Spacer(Modifier.size(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(stringResource(R.string.mix_source_beta), style = MaterialTheme.typography.titleSmall)
        Text(
          stringResource(R.string.mix_source_desc),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Switch(
        checked = on,
        onCheckedChange = { wanted ->
          // The same question as the Mix button, with what the analysis costs.
          if (wanted) confirming = true else playerConnection.service.setMixForCurrentQueue(false)
        },
      )
    }
    if (on) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
      ) {
        Spacer(Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(stringResource(R.string.automix_pick_best_next), style = MaterialTheme.typography.titleSmall)
          Text(
            stringResource(R.string.automix_pick_best_next_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(checked = pickBest, onCheckedChange = { playerConnection.service.setPickBestForCurrentQueue(it) })
      }
      if (analysis.total > 0) {
        Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 34.dp, end = 4.dp)) {
          Text(
            if (analysis.complete) {
              stringResource(R.string.mix_analysis_done, analysis.total)
            } else {
              stringResource(R.string.mix_analysis_progress, analysis.ready, analysis.total)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(Modifier.height(4.dp))
          LinearProgressIndicator(
            progress = {
              if (analysis.total > 0) analysis.ready.toFloat() / analysis.total else 0f
            },
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    }
  }
  if (confirming) {
    MixStartDialog(
      onDismiss = { confirming = false },
      onStart = { pickBest ->
        confirming = false
        playerConnection.service.setMixForCurrentQueue(true, pickBest)
      },
    )
  }
}

/**
 * The Mix's mark: four equalizer bars. Moving while a mix plays (at the song's tempo when [bpm] is
 * known, so they bounce on the beat), still otherwise.
 */
@Composable
fun MixBars(
  animated: Boolean,
  color: Color,
  modifier: Modifier = Modifier,
  size: Dp = 14.dp,
  bpm: Float? = null,
) {
  val beatMs = (bpm?.takeIf { it in 40f..240f }?.let { 60_000f / it } ?: 500f).toInt()
  val transition = rememberInfiniteTransition(label = "MixBars")
  val phase by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(tween(beatMs * 2, easing = LinearEasing), RepeatMode.Restart),
      label = "MixBarsPhase",
    )
  val rest = floatArrayOf(0.45f, 0.8f, 0.6f, 0.35f)
  Canvas(modifier.size(size)) {
    val bars = 4
    val gap = this.size.width * 0.12f
    val barW = (this.size.width - gap * (bars - 1)) / bars
    for (i in 0 until bars) {
      val h =
        if (animated) {
          // Each bar peaks once per beat, a quarter beat after the one before it.
          val t = ((phase * 2f + i * 0.25f) % 1f)
          0.25f + 0.75f * (1f - kotlin.math.abs(2f * t - 1f))
        } else {
          rest[i]
        }
      val barH = this.size.height * h
      drawRoundRect(
        color = color,
        topLeft = Offset(i * (barW + gap), this.size.height - barH),
        size = Size(barW, barH),
        cornerRadius = CornerRadius(barW / 2f, barW / 2f),
      )
    }
  }
}

/**
 * A gentle pulse on the beat while a mix plays, for the artwork: 1 when [active] is off, otherwise
 * a quick swell at each beat of [bpm] that settles before the next.
 */
@Composable
fun rememberMixPulse(active: Boolean, bpm: Float?): androidx.compose.runtime.State<Float> {
  if (!active) return remember { mutableStateOf(1f) }
  val beatMs = (bpm?.takeIf { it in 40f..240f }?.let { 60_000f / it } ?: 500f).toInt()
  val transition = rememberInfiniteTransition(label = "MixPulse")
  val t =
    transition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(tween(beatMs, easing = LinearEasing), RepeatMode.Restart),
      label = "MixPulseBeat",
    )
  // Read in the drawing phase only (graphicsLayer), so the screen is not recomposed every frame.
  // Fast attack, slow release, like a kick: peaks just after the beat.
  return remember(t) {
    androidx.compose.runtime.derivedStateOf {
      val x = t.value
      val swell = if (x < 0.12f) x / 0.12f else 1f - (x - 0.12f) / 0.88f
      1f + 0.018f * swell * swell
    }
  }
}

/**
 * The one mark of the Mix in the player. While the queue plays as a Mix it says so; when the next
 * transition is close it counts down the seconds and shows the song coming in; during the blend it
 * moves on the beat and fills as the blend goes.
 */
@Composable
fun MixStatusPill(
  mixOn: Boolean,
  status: echo.music.iad1tya.playback.MusicService.MixStatus?,
  currentId: String?,
  positionMs: Long,
  contentColor: Color,
  modifier: Modifier = Modifier,
) {
  // A status for another song (the player moved on) is not this song's.
  val live = status?.takeIf { it.blending || it.outgoingId == currentId }
  if (!mixOn && live == null) return
  val secondsLeft =
    live?.takeIf { !it.blending }?.let { ((it.triggerMs - positionMs + 999) / 1000).toInt() }
  val phase =
    when {
      live?.blending == true -> 2
      secondsLeft != null && secondsLeft in 1..20 -> 1
      else -> 0
    }
  val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
  val blendProgress by
    androidx.compose.animation.core.animateFloatAsState(
      targetValue = if (phase == 2) live?.progress ?: 0f else 0f,
      animationSpec = tween(400, easing = LinearEasing),
      label = "MixPillProgress",
    )
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      modifier
        .clip(shape)
        .background(contentColor.copy(alpha = if (phase == 0) 0.08f else 0.14f))
        .drawBehind {
          // The blend filling the pill from the left.
          if (phase == 2) {
            drawRect(
              color = contentColor.copy(alpha = 0.16f),
              size = Size(size.width * blendProgress, size.height),
            )
          }
        }
        .animateContentSize()
        .padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
  ) {
    MixBars(
      animated = phase == 2,
      color = contentColor.copy(alpha = 0.9f),
      size = 12.dp,
      bpm = live?.bpm,
    )
    Spacer(Modifier.size(6.dp))
    val label =
      when (phase) {
        1 -> stringResource(R.string.mix_in_seconds, secondsLeft ?: 0)
        2 -> stringResource(R.string.mix_source)
        else -> stringResource(R.string.mix_source)
      }
    Text(
      text = label.uppercase(),
      style =
        MaterialTheme.typography.labelSmall.copy(
          fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
          letterSpacing = 1.sp,
        ),
      color = contentColor.copy(alpha = 0.85f),
      maxLines = 1,
    )
  }
}

/**
 * The song a mix goes into, on its own line above the times: in the pill next to them it pushed the
 * times aside until they were cut to dots. Shown from the countdown on, through the blend.
 */
@Composable
fun MixNextLine(
  status: echo.music.iad1tya.playback.MusicService.MixStatus?,
  currentId: String?,
  positionMs: Long,
  contentColor: Color,
  modifier: Modifier = Modifier,
) {
  val live = status?.takeIf { it.blending || it.outgoingId == currentId }
  val soon = live != null && (live.blending || live.triggerMs - positionMs in 0..20_000)
  androidx.compose.animation.AnimatedVisibility(
    visible = soon,
    enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
    exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically(),
    modifier = modifier,
  ) {
    val shown = live ?: return@AnimatedVisibility
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
      modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
    ) {
      Text(
        text = stringResource(R.string.mix_now_mixing).uppercase(),
        style =
          MaterialTheme.typography.labelSmall.copy(
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            letterSpacing = 1.sp,
          ),
        color = contentColor.copy(alpha = 0.6f),
        maxLines = 1,
      )
      Spacer(Modifier.size(8.dp))
      if (shown.nextArtworkUri != null) {
        coil3.compose.AsyncImage(
          model = shown.nextArtworkUri,
          contentDescription = null,
          contentScale = androidx.compose.ui.layout.ContentScale.Crop,
          modifier = Modifier.size(20.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(5.dp)),
        )
        Spacer(Modifier.size(8.dp))
      }
      Text(
        text = listOfNotNull(shown.nextTitle, shown.nextArtist).joinToString(" · "),
        style =
          MaterialTheme.typography.labelMedium.copy(
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
          ),
        color = contentColor,
        maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 260.dp),
      )
    }
  }
}
