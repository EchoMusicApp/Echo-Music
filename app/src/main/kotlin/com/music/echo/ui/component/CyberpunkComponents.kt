package echo.music.iad1tya.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import echo.music.iad1tya.R
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.ui.theme.CyberpunkMotion
import echo.music.iad1tya.ui.theme.CyberpunkTextStyles
import echo.music.iad1tya.ui.theme.cyberpunk
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Animated cyberpunk neon bar equalizer with cyan, magenta, and yellow peak segments. */
@Composable
fun CyberpunkNeonEqualizer(
  isPlaying: Boolean,
  modifier: Modifier = Modifier,
  bars: Int = 4,
  barWidth: Dp = 3.dp,
  barSpacing: Dp = 2.dp,
) {
  val tokens = MaterialTheme.cyberpunk
  val levels = remember(bars) { List(bars) { Animatable(if (isPlaying) 0.55f else 0.25f) } }

  LaunchedEffect(isPlaying, bars) {
    if (!isPlaying) {
      levels.forEachIndexed { idx, anim ->
        launch {
          anim.animateTo(
            targetValue = if (idx % 2 == 0) 0.3f else 0.18f,
            animationSpec = tween(CyberpunkMotion.FastDurationMs),
          )
        }
      }
      return@LaunchedEffect
    }
    levels.forEachIndexed { idx, anim ->
      launch {
        delay(idx * 40L)
        while (true) {
          anim.animateTo(
            targetValue = Random.nextFloat().coerceIn(0.25f, 1f),
            animationSpec = tween(durationMillis = 150 + idx * 35),
          )
          delay(45L)
        }
      }
    }
  }

  val totalWidth = barWidth * bars + barSpacing * (bars - 1)
  Canvas(modifier = modifier.size(width = totalWidth, height = 18.dp)) {
    val w = barWidth.toPx()
    val gap = barSpacing.toPx()
    val h = size.height
    levels.forEachIndexed { idx, anim ->
      val level = anim.value.coerceIn(0.15f, 1f)
      val barH = h * level
      val x = idx * (w + gap)
      val color =
        when {
          level > 0.82f -> tokens.accentYellow
          idx % 2 == 0 -> tokens.accentCyan
          else -> tokens.accentMagenta
        }
      drawRect(
        color = color.copy(alpha = 0.25f),
        topLeft = Offset(x, 0f),
        size = Size(w, h),
      )
      drawRect(
        color = color,
        topLeft = Offset(x, h - barH),
        size = Size(w, barH),
      )
    }
  }
}

/**
 * Cyberpunk HUD seekbar with neon cyan active progress, magenta glow tip, segmented remaining
 * track, and a cyber-yellow chamfered thumb.
 */
@Composable
fun CyberpunkSegmentedSeekbar(
  value: Float,
  onValueChange: (Float) -> Unit,
  modifier: Modifier = Modifier,
  valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
  onValueChangeFinished: (() -> Unit)? = null,
  enabled: Boolean = true,
) {
  val tokens = MaterialTheme.cyberpunk
  val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
  val normalized = ((value - valueRange.start) / span).coerceIn(0f, 1f)

  var isDragging by remember { mutableStateOf(false) }
  var dragFraction by remember { mutableFloatStateOf(normalized) }
  val activeFraction = if (isDragging) dragFraction else normalized

  val currentOnValueChange by rememberUpdatedState(onValueChange)
  val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
  val currentRange by rememberUpdatedState(valueRange)
  val scope = rememberCoroutineScope()

  val thumbSize by
    animateDpAsState(
      targetValue = if (isDragging) 14.dp else 10.dp,
      animationSpec = CyberpunkMotion.snappySpring(),
      label = "cyberThumbSize",
    )

  val updateFraction: (Float) -> Unit = { f ->
    val clamped = f.coerceIn(0f, 1f)
    dragFraction = clamped
    val mapped = currentRange.start + clamped * (currentRange.endInclusive - currentRange.start)
    currentOnValueChange(mapped)
  }

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .height(34.dp)
        .then(
          if (enabled) {
            Modifier.pointerInput(Unit) {
                detectTapGestures { offset ->
                  val w = size.width.toFloat().coerceAtLeast(1f)
                  updateFraction(offset.x / w)
                  currentOnFinished?.invoke()
                }
              }
              .pointerInput(Unit) {
                detectHorizontalDragGestures(
                  onDragStart = { offset ->
                    isDragging = true
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    updateFraction(offset.x / w)
                  },
                  onDragEnd = {
                    isDragging = false
                    currentOnFinished?.invoke()
                  },
                  onDragCancel = {
                    isDragging = false
                    currentOnFinished?.invoke()
                  },
                  onHorizontalDrag = { change, _ ->
                    change.consume()
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    updateFraction(change.position.x / w)
                  },
                )
              }
          } else {
            Modifier
          }
        ),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxWidth().height(18.dp)) {
      val cy = size.height / 2f
      val thumbR = thumbSize.toPx() / 2f
      val usableW = (size.width - thumbR * 2f).coerceAtLeast(1f)
      val activeX = thumbR + usableW * activeFraction
      val trackH = 3.dp.toPx()

      // Inactive segmented track
      val segWidth = 5.dp.toPx()
      val segGap = 3.dp.toPx()
      var sx = activeX + thumbR + 3.dp.toPx()
      while (sx < size.width - thumbR) {
        val w = minOf(segWidth, size.width - thumbR - sx)
        if (w > 0f) {
          drawRect(
            color = tokens.border,
            topLeft = Offset(sx, cy - trackH / 2f),
            size = Size(w, trackH),
          )
        }
        sx += segWidth + segGap
      }

      // Active neon gradient bar
      if (activeX > thumbR) {
        drawRoundRect(
          brush = Brush.horizontalGradient(listOf(tokens.accentCyan, tokens.accentMagenta)),
          topLeft = Offset(thumbR, cy - trackH / 2f),
          size = Size(activeX - thumbR, trackH),
          cornerRadius = CornerRadius(1.dp.toPx()),
        )
      }

      // Diamond / chamfered HUD thumb
      val half = thumbR
      val path =
        Path().apply {
          moveTo(activeX, cy - half)
          lineTo(activeX + half, cy)
          lineTo(activeX, cy + half)
          lineTo(activeX - half, cy)
          close()
        }
      drawPath(path = path, color = tokens.accentYellow)
      drawPath(path = path, color = tokens.canvas, style = Stroke(width = 1.dp.toPx()))
    }
  }
}

/** Thin neon cyan/magenta progress bar for MiniPlayer in Cyberpunk theme. */
@Composable
fun CyberpunkMiniProgressLine(
  progress: Float,
  modifier: Modifier = Modifier,
) {
  val tokens = MaterialTheme.cyberpunk
  val clamped = progress.coerceIn(0f, 1f)
  Canvas(modifier = modifier.fillMaxWidth().height(2.5.dp)) {
    drawRect(color = tokens.border.copy(alpha = 0.55f), size = size)
    if (clamped > 0f) {
      drawRect(
        brush = Brush.horizontalGradient(listOf(tokens.accentCyan, tokens.accentMagenta)),
        size = Size(size.width * clamped, size.height),
      )
    }
  }
}

/** Chamfered cyberpunk HUD switch with glowing cyan thumb when checked. */
@Composable
fun CyberpunkSwitch(
  checked: Boolean,
  onCheckedChange: ((Boolean) -> Unit)?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val tokens = MaterialTheme.cyberpunk
  val onStateLabel = stringResource(R.string.cyberpunk_switch_on)
  val offStateLabel = stringResource(R.string.cyberpunk_switch_off)
  val trackShape = CutCornerShape(6.dp)
  val thumbOffset by
    animateDpAsState(
      targetValue = if (checked) 22.dp else 4.dp,
      animationSpec = CyberpunkMotion.snappySpring(),
      label = "cyberSwitchThumb",
    )
  val trackColor by
    animateColorAsState(
      targetValue = if (checked) tokens.accentCyan.copy(alpha = 0.22f) else tokens.surface2,
      animationSpec = tween(CyberpunkMotion.FastDurationMs),
      label = "cyberSwitchTrack",
    )
  val borderColor by
    animateColorAsState(
      targetValue = if (checked) tokens.accentCyan else tokens.border,
      animationSpec = tween(CyberpunkMotion.FastDurationMs),
      label = "cyberSwitchBorder",
    )
  val thumbColor by
    animateColorAsState(
      targetValue = if (checked) tokens.accentCyan else tokens.textSecondary,
      animationSpec = tween(CyberpunkMotion.FastDurationMs),
      label = "cyberSwitchThumbColor",
    )

  Box(
    modifier =
      modifier
        .size(width = 48.dp, height = 26.dp)
        .clip(trackShape)
        .background(trackColor)
        .border(1.dp, borderColor, trackShape)
        .semantics { stateDescription = if (checked) onStateLabel else offStateLabel }
        .then(
          if (enabled && onCheckedChange != null) {
            Modifier.clickable(
              role = Role.Switch,
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
            ) {
              onCheckedChange(!checked)
            }
          } else {
            Modifier
          }
        )
        .graphicsLayer { alpha = if (enabled) 1f else 0.45f },
    contentAlignment = Alignment.CenterStart,
  ) {
    Box(
      modifier =
        Modifier.offset { IntOffset(thumbOffset.roundToPx(), 0) }
          .size(width = 18.dp, height = 16.dp)
          .clip(CutCornerShape(3.dp))
          .background(thumbColor)
    )
  }
}

/** Segmented neon divider for Cyberpunk HUD sections. */
@Composable
fun CyberpunkDivider(
  modifier: Modifier = Modifier,
  color: Color = MaterialTheme.cyberpunk.border,
) {
  val tokens = MaterialTheme.cyberpunk
  Canvas(modifier = modifier.fillMaxWidth().height(1.dp)) {
    val dash = 8.dp.toPx()
    val gap = 4.dp.toPx()
    drawLine(
      color = tokens.accentCyan.copy(alpha = 0.65f),
      start = Offset(0f, 0.5f),
      end = Offset(minOf(24.dp.toPx(), size.width), 0.5f),
      strokeWidth = 1.dp.toPx(),
    )
    var x = 28.dp.toPx()
    while (x < size.width) {
      drawLine(
        color = color,
        start = Offset(x, 0.5f),
        end = Offset(minOf(x + dash, size.width), 0.5f),
        strokeWidth = 1.dp.toPx(),
      )
      x += dash + gap
    }
  }
}

/** Cyberpunk HUD section header: `[ // TITLE ]` with cyan/magenta status marker. */
@Composable
fun CyberpunkSectionHeader(
  title: String,
  modifier: Modifier = Modifier,
  showLiveDot: Boolean = false,
) {
  val tokens = MaterialTheme.cyberpunk
  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(
        modifier =
          Modifier.size(width = 4.dp, height = 14.dp)
            .background(if (showLiveDot) tokens.accentMagenta else tokens.accentCyan)
      )
      Text(
        text = "// ${title.uppercase()}",
        style = CyberpunkTextStyles.sectionHeader,
        color = tokens.accentCyan,
        maxLines = 1,
      )
      Spacer(modifier = Modifier.weight(1f))
      if (showLiveDot) {
        Text(
          text = "SYS.LIVE",
          style = CyberpunkTextStyles.monoBadge,
          color = tokens.accentYellow,
        )
      }
    }
    Spacer(modifier = Modifier.height(6.dp))
    CyberpunkDivider()
  }
}

/** Chamfered cyberpunk HUD card with obsidian surface and neon border. */
@Composable
fun CyberpunkHudCard(
  modifier: Modifier = Modifier,
  highlighted: Boolean = false,
  onClick: (() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  val tokens = MaterialTheme.cyberpunk
  val shape = tokens.cardShape
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val scale by
    animateFloatAsState(
      targetValue = if (isPressed && onClick != null) 0.985f else 1f,
      animationSpec = CyberpunkMotion.snappySpring(),
      label = "cyberCardScale",
    )

  Surface(
    modifier =
      modifier
        .graphicsLayer {
          scaleX = scale
          scaleY = scale
        }
        .then(
          if (onClick != null) {
            Modifier.clickable(
              interactionSource = interactionSource,
              indication = null,
              onClick = onClick,
            )
          } else {
            Modifier
          }
        ),
    shape = shape,
    color = if (highlighted) tokens.surface2 else tokens.surface1,
    border =
      BorderStroke(
        width = 1.dp,
        color = if (highlighted) tokens.accentCyan else tokens.border,
      ),
    shadowElevation = 0.dp,
    tonalElevation = 0.dp,
  ) {
    Column(content = content)
  }
}

/** Compact neon status badge used in Cyberpunk HUD headers. */
@Composable
fun CyberpunkStatusPill(
  text: String,
  modifier: Modifier = Modifier,
  accentColor: Color = MaterialTheme.cyberpunk.accentCyan,
) {
  val tokens = MaterialTheme.cyberpunk
  val shape = CutCornerShape(5.dp)
  Box(
    modifier =
      modifier
        .clip(shape)
        .background(accentColor.copy(alpha = 0.14f))
        .border(1.dp, accentColor.copy(alpha = 0.65f), shape)
        .padding(horizontal = 8.dp, vertical = 3.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = text.uppercase(),
      style = CyberpunkTextStyles.monoBadge,
      color = if (tokens.isDark) accentColor else tokens.textPrimary,
      maxLines = 1,
    )
  }
}

/**
 * Draws a multi-layered cyberpunk neon border (crisp gradient stroke + soft outer neon halo).
 */
@Composable
fun Modifier.cyberpunkNeonBorder(
  shape: Shape = MaterialTheme.cyberpunk.cardShape,
  highlighted: Boolean = false,
): Modifier {
  val tokens = MaterialTheme.cyberpunk
  val primary = if (highlighted) tokens.accentCyan else tokens.glowBorder
  val secondary = if (highlighted) tokens.accentMagenta else tokens.accentCyan.copy(alpha = 0.45f)
  return this.drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    drawOutline(
      outline = outline,
      brush = Brush.linearGradient(listOf(primary.copy(alpha = 0.28f), secondary.copy(alpha = 0.28f))),
      style = Stroke(width = 4.dp.toPx()),
    )
    drawOutline(
      outline = outline,
      brush = Brush.linearGradient(listOf(primary, secondary)),
      style = Stroke(width = 1.2.dp.toPx()),
    )
  }
}

/**
 * Subtle CRT/HUD scanlines + neon corner bracket ticks for Cyberpunk backgrounds.
 */
@Composable
fun Modifier.cyberpunkScanlines(alpha: Float = 0.035f): Modifier {
  val tokens = MaterialTheme.cyberpunk
  return this.drawWithContent {
    drawContent()
    val lineColor = tokens.accentCyan.copy(alpha = alpha)
    val step = 4.dp.toPx()
    var y = 0f
    while (y < size.height) {
      drawLine(
        color = lineColor,
        start = Offset(0f, y),
        end = Offset(size.width, y),
        strokeWidth = 1f,
      )
      y += step
    }
  }
}

/**
 * Chamfered artwork frame with neon HUD border for Cyberpunk theme.
 */
@Composable
fun CyberpunkArtworkFrame(
  modifier: Modifier = Modifier,
  shape: Shape = MaterialTheme.cyberpunk.cardShape,
  content: @Composable () -> Unit,
) {
  val tokens = MaterialTheme.cyberpunk
  Box(
    modifier =
      modifier
        .cyberpunkNeonBorder(shape = shape, highlighted = true)
        .clip(shape)
        .background(tokens.surface1)
  ) {
    content()
  }
}
