package echo.music.iad1tya.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.ui.theme.NothingRed
import echo.music.iad1tya.ui.theme.NothingTextStyles
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import kotlin.math.roundToInt

/**
 * Compact circular "Mix (Beta)" action button designed to sit inline with Save and Play on
 * playlist and album headers, matching Echo Music's 48dp circular action buttons.
 */
@Composable
fun MixPlayButton(modifier: Modifier = Modifier, onPlay: () -> Unit) {
  val playerConnection = LocalPlayerConnection.current ?: return
  var asking by remember { mutableStateOf(false) }
  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing

  fun start(pickBest: Boolean) {
    playerConnection.service.startMixSession(pickBest)
    onPlay()
  }

  Surface(
    onClick = { asking = true },
    enabled = mixAllowed(),
    shape = CircleShape,
    color = if (isNothing) tokens.surface1 else MaterialTheme.colorScheme.surfaceVariant,
    border = if (isNothing) BorderStroke(1.dp, tokens.border) else null,
    modifier = modifier.size(48.dp),
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
      Icon(
        painter = painterResource(R.drawable.ic_mix_beta),
        contentDescription = stringResource(R.string.mix_source_beta),
        tint = if (isNothing) tokens.textPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(21.dp),
      )
    }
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
 * Styled Mix (Beta) confirmation popup matching Echo Music's Material 3 / Nothing aesthetics.
 */
@Composable
private fun MixStartDialog(onDismiss: () -> Unit, onStart: (pickBest: Boolean) -> Unit) {
  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  val colors = MaterialTheme.colorScheme

  Dialog(onDismissRequest = onDismiss) {
    Surface(
      shape = RoundedCornerShape(28.dp),
      color = if (isNothing) tokens.surface1 else colors.surfaceContainerHigh,
      border = if (isNothing) BorderStroke(1.dp, tokens.border) else null,
      tonalElevation = if (isNothing) 0.dp else 6.dp,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(22.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = if (isNothing) tokens.surface2 else colors.primaryContainer,
            border = if (isNothing) BorderStroke(1.dp, tokens.border) else null,
            modifier = Modifier.size(44.dp),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
              Icon(
                painter = painterResource(R.drawable.ic_mix_beta),
                contentDescription = null,
                tint = if (isNothing) NothingRed else colors.onPrimaryContainer,
                modifier = Modifier.size(22.dp),
              )
            }
          }
          Column(modifier = Modifier.weight(1f)) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text =
                  if (isNothing) stringResource(R.string.mix_source).uppercase()
                  else stringResource(R.string.mix_source),
                style =
                  if (isNothing) NothingTextStyles.monoBadge
                  else MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = if (isNothing) tokens.textPrimary else colors.onSurface,
              )
              MixBetaBadge()
            }
            Text(
              text = stringResource(R.string.mix_source_desc),
              style = MaterialTheme.typography.bodySmall,
              color = if (isNothing) tokens.textSecondary else colors.onSurfaceVariant,
            )
          }
        }

        Spacer(Modifier.height(16.dp))

        Text(
          text = stringResource(R.string.mix_ask_pick_best),
          style = MaterialTheme.typography.bodyMedium,
          color = if (isNothing) tokens.textPrimary else colors.onSurface,
        )

        Spacer(Modifier.height(14.dp))

        Surface(
          shape = RoundedCornerShape(16.dp),
          color = if (isNothing) tokens.surface2 else colors.surfaceContainer,
          border = if (isNothing) BorderStroke(1.dp, tokens.border) else null,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp),
          ) {
            Row(
              verticalAlignment = Alignment.Top,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                painter = painterResource(R.drawable.info),
                contentDescription = null,
                tint = if (isNothing) tokens.textSecondary else colors.primary,
                modifier = Modifier.padding(top = 2.dp).size(15.dp),
              )
              Text(
                text = stringResource(R.string.mix_data_warning),
                style = MaterialTheme.typography.bodySmall,
                color = if (isNothing) tokens.textSecondary else colors.onSurfaceVariant,
              )
            }
            Row(
              verticalAlignment = Alignment.Top,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_mix_beta),
                contentDescription = null,
                tint = if (isNothing) NothingRed else colors.secondary,
                modifier = Modifier.padding(top = 2.dp).size(15.dp),
              )
              Text(
                text = stringResource(R.string.mix_beta_notice),
                style = MaterialTheme.typography.bodySmall,
                color = if (isNothing) tokens.textSecondary else colors.onSurfaceVariant,
              )
            }
          }
        }

        Spacer(Modifier.height(18.dp))

        Row(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          OutlinedButton(
            onClick = { onStart(false) },
            shape = CircleShape,
            border =
              BorderStroke(
                1.dp,
                if (isNothing) tokens.border else colors.outline.copy(alpha = 0.5f),
              ),
            modifier = Modifier.weight(1f).height(44.dp),
          ) {
            Text(
              text = stringResource(R.string.mix_ask_pick_best_no),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              color = if (isNothing) tokens.textPrimary else colors.onSurface,
            )
          }
          Button(
            onClick = { onStart(true) },
            shape = CircleShape,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = if (isNothing) tokens.textPrimary else colors.primary,
                contentColor = if (isNothing) tokens.canvas else colors.onPrimary,
              ),
            modifier = Modifier.weight(1f).height(44.dp),
          ) {
            Text(
              text = stringResource(R.string.mix_ask_pick_best_yes),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun MixBetaBadge(modifier: Modifier = Modifier) {
  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  val colors = MaterialTheme.colorScheme
  Surface(
    shape = CircleShape,
    color = if (isNothing) NothingRed.copy(alpha = 0.16f) else colors.primary.copy(alpha = 0.14f),
    border =
      BorderStroke(
        0.5.dp,
        if (isNothing) NothingRed.copy(alpha = 0.5f) else colors.primary.copy(alpha = 0.35f),
      ),
    modifier = modifier,
  ) {
    Text(
      text = "BETA",
      style =
        if (isNothing) NothingTextStyles.monoBadge
        else
          MaterialTheme.typography.labelSmall.copy(
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
          ),
      color = if (isNothing) NothingRed else colors.primary,
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
    )
  }
}

/**
 * Not for a Listen Together guest, also when the host lets guests control the music: that is the
 * host's player, while a mix here would put this phone out of step with it.
 */
@Composable
private fun mixAllowed(): Boolean {
  val role = echo.music.iad1tya.LocalListenTogetherManager.current?.role?.collectAsState()?.value
  return role != echo.music.iad1tya.listentogether.RoomRole.GUEST
}

/** The mix switches for the queue playing now, styled as an Echo Music card in the queue sheet. */
@Composable
fun MixQueueSwitches(modifier: Modifier = Modifier) {
  val playerConnection = LocalPlayerConnection.current ?: return
  val on by playerConnection.service.mixOn.collectAsState()
  val pickBest by playerConnection.service.mixPickBest.collectAsState()
  val analysis by playerConnection.analysisProgress.collectAsState()
  var confirming by remember { mutableStateOf(false) }
  // A Listen Together guest follows the host's queue: a mix would reorder and time its own.
  val allowed = mixAllowed()

  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  val colors = MaterialTheme.colorScheme

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = if (isNothing) tokens.surface1 else colors.surfaceContainerHigh,
    border =
      if (isNothing) BorderStroke(1.dp, tokens.border)
      else BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.35f)),
    modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
  ) {
    Column(modifier = Modifier.animateContentSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color =
            if (isNothing) {
              if (on) NothingRed.copy(alpha = 0.15f) else tokens.surface2
            } else {
              if (on) colors.primaryContainer else colors.surfaceContainer
            },
          border = if (isNothing) BorderStroke(1.dp, tokens.border) else null,
          modifier = Modifier.size(38.dp),
        ) {
          Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
              painter = painterResource(R.drawable.ic_mix_beta),
              contentDescription = null,
              tint =
                if (isNothing) {
                  if (on) NothingRed else tokens.textSecondary
                } else {
                  if (on) colors.onPrimaryContainer else colors.onSurfaceVariant
                },
              modifier = Modifier.size(20.dp),
            )
          }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = stringResource(R.string.mix_source),
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = if (isNothing) tokens.textPrimary else colors.onSurface,
            )
            MixBetaBadge()
          }
          Text(
            text = stringResource(R.string.mix_source_desc),
            style = MaterialTheme.typography.bodySmall,
            color = if (isNothing) tokens.textSecondary else colors.onSurfaceVariant,
          )
        }
        Spacer(Modifier.width(8.dp))
        EchoSwitch(
          checked = on,
          enabled = if (on) true else allowed,
          onCheckedChange = { wanted ->
            if (wanted) confirming = true else playerConnection.service.setMixForCurrentQueue(false)
          },
          thumbContent = {
            Icon(
              painter = painterResource(if (on) R.drawable.check else R.drawable.close),
              contentDescription = null,
              modifier = Modifier.size(SwitchDefaults.IconSize),
            )
          },
        )
      }

      AnimatedVisibility(
        visible = on,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          HorizontalDivider(
            color =
              if (isNothing) tokens.border.copy(alpha = 0.6f)
              else colors.outlineVariant.copy(alpha = 0.4f),
            modifier = Modifier.padding(vertical = 10.dp),
          )

          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = if (isNothing) tokens.surface2 else colors.surfaceContainer,
              modifier = Modifier.size(34.dp),
            ) {
              Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Icon(
                  painter = painterResource(R.drawable.shuffle),
                  contentDescription = null,
                  tint = if (isNothing) tokens.textSecondary else colors.primary,
                  modifier = Modifier.size(17.dp),
                )
              }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stringResource(R.string.automix_pick_best_next),
                style = MaterialTheme.typography.titleSmall,
                color = if (isNothing) tokens.textPrimary else colors.onSurface,
              )
              Text(
                text = stringResource(R.string.automix_pick_best_next_desc),
                style = MaterialTheme.typography.bodySmall,
                color = if (isNothing) tokens.textSecondary else colors.onSurfaceVariant,
              )
            }
            Spacer(Modifier.width(8.dp))
            EchoSwitch(
              checked = pickBest,
              enabled = allowed,
              onCheckedChange = { playerConnection.service.setPickBestForCurrentQueue(it) },
              thumbContent = {
                Icon(
                  painter = painterResource(if (pickBest) R.drawable.check else R.drawable.close),
                  contentDescription = null,
                  modifier = Modifier.size(SwitchDefaults.IconSize),
                )
              },
            )
          }

          if (analysis.total > 0) {
            Spacer(Modifier.height(10.dp))
            val fraction =
              (analysis.ready.toFloat() / analysis.total.toFloat()).coerceIn(0f, 1f)
            val pct = (fraction * 100f).roundToInt()
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (isNothing) tokens.surface2 else colors.surfaceContainer,
              border = if (isNothing) BorderStroke(1.dp, tokens.border) else null,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text =
                      if (analysis.complete) {
                        stringResource(R.string.mix_analysis_done, analysis.total)
                      } else {
                        stringResource(R.string.mix_analysis_progress, analysis.ready, analysis.total)
                      },
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = if (isNothing) tokens.textPrimary else colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                  )
                  Text(
                    text = "$pct%",
                    style =
                      if (isNothing) NothingTextStyles.monoBadge
                      else
                        MaterialTheme.typography.labelSmall.copy(
                          fontWeight = FontWeight.Bold,
                        ),
                    color = if (isNothing) NothingRed else colors.primary,
                  )
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                  progress = { fraction },
                  strokeCap = StrokeCap.Round,
                  color = if (isNothing) NothingRed else colors.primary,
                  trackColor =
                    if (isNothing) tokens.surface1 else colors.surfaceContainerHighest,
                  modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                )
              }
            }
          }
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
  return remember(t) {
    derivedStateOf {
      val x = t.value
      val swell = if (x < 0.12f) x / 0.12f else 1f - (x - 0.12f) / 0.88f
      1f + 0.018f * swell * swell
    }
  }
}

/**
 * Mix status tag on the music page, styled to match Echo Music's audio codec badge.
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
  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  val badgeShape = if (isNothing) CircleShape else RoundedCornerShape(4.dp)
  val blendProgress by
    animateFloatAsState(
      targetValue = if (phase == 2) live?.progress ?: 0f else 0f,
      animationSpec = tween(400, easing = LinearEasing),
      label = "MixPillProgress",
    )
  val textStyle =
    if (isNothing) NothingTextStyles.monoBadge
    else
      MaterialTheme.typography.labelSmall.copy(
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
      )
  val badgeTint =
    if (isNothing) {
      if (phase > 0) NothingRed else tokens.textSecondary
    } else {
      contentColor.copy(alpha = if (phase > 0) 0.9f else 0.7f)
    }

  Box(
    modifier =
      modifier
        .clip(badgeShape)
        .background(if (isNothing) tokens.surface1 else contentColor.copy(alpha = 0.08f))
        .border(
          width = if (isNothing) 1.dp else 0.5.dp,
          color =
            if (isNothing) {
              if (phase > 0) NothingRed.copy(alpha = 0.7f) else tokens.border
            } else {
              contentColor.copy(alpha = 0.12f)
            },
          shape = badgeShape,
        )
        .drawBehind {
          if (phase == 2) {
            drawRect(
              color =
                if (isNothing) NothingRed.copy(alpha = 0.16f)
                else contentColor.copy(alpha = 0.14f),
              size = Size(size.width * blendProgress, size.height),
            )
          }
        }
        .animateContentSize()
        .padding(
          horizontal = if (isNothing) 10.dp else 6.dp,
          vertical = if (isNothing) 3.dp else 2.dp,
        ),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (phase == 2) {
        MixBars(
          animated = true,
          color = badgeTint,
          size = 10.dp,
          bpm = live?.bpm,
        )
      } else {
        Icon(
          painter = painterResource(R.drawable.ic_mix_beta),
          contentDescription = null,
          tint = badgeTint,
          modifier = Modifier.size(11.dp),
        )
      }
      Spacer(Modifier.width(4.dp))
      val label =
        when (phase) {
          1 -> stringResource(R.string.mix_in_seconds, secondsLeft ?: 0)
          else -> stringResource(R.string.mix_source)
        }
      Text(
        text = label.uppercase(),
        style = textStyle,
        color = badgeTint,
        maxLines = 1,
      )
    }
  }
}

/**
 * The song a mix goes into, on its own line above the times: shown from the countdown on, through
 * the blend.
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
  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  AnimatedVisibility(
    visible = soon,
    enter = fadeIn() + expandVertically(),
    exit = fadeOut() + shrinkVertically(),
    modifier = modifier,
  ) {
    val shown = live ?: return@AnimatedVisibility
    val pillColor = if (isNothing) tokens.surface1 else contentColor.copy(alpha = 0.08f)
    val pillBorder = if (isNothing) tokens.border else contentColor.copy(alpha = 0.14f)
    val textTint = if (isNothing) tokens.textPrimary else contentColor
    val labelTint = if (isNothing) NothingRed else contentColor.copy(alpha = 0.72f)
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
      Surface(
        shape = CircleShape,
        color = pillColor,
        border = BorderStroke(if (isNothing) 1.dp else 0.5.dp, pillBorder),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.Center,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_mix_beta),
            contentDescription = null,
            tint = labelTint,
            modifier = Modifier.size(13.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.mix_now_mixing).uppercase(),
            style =
              if (isNothing) NothingTextStyles.monoBadge
              else
                MaterialTheme.typography.labelSmall.copy(
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold,
                  letterSpacing = 0.8.sp,
                ),
            color = labelTint,
            maxLines = 1,
          )
          Spacer(Modifier.width(8.dp))
          if (shown.nextArtworkUri != null) {
            AsyncImage(
              model = shown.nextArtworkUri,
              contentDescription = null,
              contentScale = ContentScale.Crop,
              modifier = Modifier.size(18.dp).clip(CircleShape),
            )
            Spacer(Modifier.width(6.dp))
          }
          Text(
            text = listOfNotNull(shown.nextTitle, shown.nextArtist).joinToString(" · "),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = textTint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 220.dp),
          )
        }
      }
    }
  }
}
