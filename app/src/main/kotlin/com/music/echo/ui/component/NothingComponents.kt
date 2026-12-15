package echo.music.iad1tya.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import echo.music.iad1tya.R
import echo.music.iad1tya.ui.theme.NothingMotion
import echo.music.iad1tya.ui.theme.NothingRed
import echo.music.iad1tya.ui.theme.NothingTextStyles
import echo.music.iad1tya.ui.theme.nothing
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Animated Nothing-style dot-matrix equalizer indicator. Renders a 4-column x 4-row grid of
 * monochrome dots with a Nothing Red active peak dot.
 */
@Composable
fun NothingDotEqualizer(
  isPlaying: Boolean,
  modifier: Modifier = Modifier,
  columns: Int = 4,
  rows: Int = 4,
  dotSize: Dp = 3.dp,
  dotSpacing: Dp = 2.dp,
  activeColor: Color = MaterialTheme.nothing.textPrimary,
  inactiveColor: Color = MaterialTheme.nothing.textMuted.copy(alpha = 0.35f),
  peakColor: Color = NothingRed,
) {
  val levels = remember(columns) { List(columns) { Animatable(if (isPlaying) 0.5f else 0.25f) } }

  LaunchedEffect(isPlaying, columns) {
    if (!isPlaying) {
      levels.forEachIndexed { idx, anim ->
        launch {
          anim.animateTo(
            targetValue = if (idx % 2 == 0) 0.35f else 0.2f,
            animationSpec = tween(NothingMotion.FastDurationMs),
          )
        }
      }
      return@LaunchedEffect
    }
    levels.forEachIndexed { idx, anim ->
      launch {
        delay(idx * 35L)
        while (true) {
          anim.animateTo(
            targetValue = 0.25f + Random.nextFloat() * 0.75f,
            animationSpec = tween(durationMillis = 120),
          )
          delay(45L)
        }
      }
    }
  }

  val totalWidth = dotSize * columns + dotSpacing * (columns - 1)
  val totalHeight = dotSize * rows + dotSpacing * (rows - 1)

  Canvas(modifier = modifier.size(width = totalWidth, height = totalHeight)) {
    val dPx = dotSize.toPx()
    val sPx = dotSpacing.toPx()
    val radius = dPx / 2f

    for (col in 0 until columns) {
      val activeRows =
        (levels[col].value * rows).roundToInt().coerceIn(if (isPlaying) 1 else 0, rows)
      for (rowFromBottom in 0 until rows) {
        val rowFromTop = rows - 1 - rowFromBottom
        val cx = col * (dPx + sPx) + radius
        val cy = rowFromTop * (dPx + sPx) + radius
        val isLit = rowFromBottom < activeRows
        val isPeak = isPlaying && isLit && rowFromBottom == activeRows - 1 && activeRows >= rows - 1
        val color =
          when {
            isPeak -> peakColor
            isLit -> activeColor
            else -> inactiveColor
          }
        drawCircle(color = color, radius = radius, center = Offset(cx, cy))
      }
    }
  }
}

/**
 * Tactile hardware-style seekbar with a solid elapsed line, crisp Nothing Red thumb, and dotted
 * remaining track (`─────────● · · · · ·`).
 */
@Composable
fun NothingDottedSeekbar(
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  onValueChangeFinished: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  dotCount: Int = 46,
  trackHeight: Dp = 28.dp,
  lineStrokeWidth: Dp = 2.8.dp,
  dotRadius: Dp = 1.35.dp,
  restThumbRadius: Dp = 6.dp,
  dragThumbRadius: Dp = 8.dp,
  interactionSource: MutableInteractionSource? = null,
  activeColor: Color = MaterialTheme.nothing.textPrimary,
  inactiveColor: Color = MaterialTheme.nothing.textMuted,
  thumbColor: Color = NothingRed,
) {
  val rawSpan = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0f)
  val externalFraction =
    if (rawSpan > 0f) ((value - valueRange.start) / rawSpan).coerceIn(0f, 1f) else 0f

  var isDragging by remember { mutableStateOf(false) }
  var localFraction by remember { mutableFloatStateOf(externalFraction) }
  val displayFraction = if (isDragging) localFraction else externalFraction

  val thumbRadiusDp by
    animateDpAsState(
      targetValue = if (isDragging) dragThumbRadius else restThumbRadius,
      animationSpec = NothingMotion.springDpSpec,
      label = "nothingSeekbarThumb",
    )

  val coroutineScope = rememberCoroutineScope()
  val latestOnValueChange by rememberUpdatedState(onValueChange)
  val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
  val latestRange by rememberUpdatedState(valueRange)
  val latestSpan by rememberUpdatedState(rawSpan)
  val latestInteractionSource by rememberUpdatedState(interactionSource)

  fun fractionToValue(fraction: Float): Float {
    val clamped = fraction.coerceIn(0f, 1f)
    return latestRange.start + clamped * latestSpan
  }

  fun offsetToFraction(x: Float, widthPx: Float, padPx: Float): Float {
    val usable = (widthPx - padPx * 2f).coerceAtLeast(1f)
    return ((x - padPx) / usable).coerceIn(0f, 1f)
  }

  Canvas(
    modifier =
      modifier
        .fillMaxWidth()
        .height(trackHeight)
        .pointerInput(enabled, dragThumbRadius) {
          if (!enabled) return@pointerInput
          val padPx = dragThumbRadius.coerceAtLeast(6.dp).toPx()
          detectTapGestures(
            onPress = { offset ->
              val press = PressInteraction.Press(offset)
              latestInteractionSource?.let { source ->
                coroutineScope.launch { source.emit(press) }
              }
              val released = tryAwaitRelease()
              latestInteractionSource?.let { source ->
                coroutineScope.launch {
                  source.emit(
                    if (released) PressInteraction.Release(press)
                    else PressInteraction.Cancel(press),
                  )
                }
              }
            },
            onTap = { offset ->
              val f = offsetToFraction(offset.x, size.width.toFloat(), padPx)
              localFraction = f
              latestOnValueChange(fractionToValue(f))
              latestOnFinished?.invoke()
            },
          )
        }
        .pointerInput(enabled, dragThumbRadius) {
          if (!enabled) return@pointerInput
          val padPx = dragThumbRadius.coerceAtLeast(6.dp).toPx()
          var activeDrag: DragInteraction.Start? = null
          detectHorizontalDragGestures(
            onDragStart = { offset ->
              isDragging = true
              activeDrag =
                DragInteraction.Start().also { drag ->
                  latestInteractionSource?.let { source ->
                    coroutineScope.launch { source.emit(drag) }
                  }
                }
              val f = offsetToFraction(offset.x, size.width.toFloat(), padPx)
              localFraction = f
              latestOnValueChange(fractionToValue(f))
            },
            onHorizontalDrag = { change, _ ->
              change.consume()
              val f = offsetToFraction(change.position.x, size.width.toFloat(), padPx)
              localFraction = f
              latestOnValueChange(fractionToValue(f))
            },
            onDragEnd = {
              isDragging = false
              activeDrag?.let { drag ->
                latestInteractionSource?.let { source ->
                  coroutineScope.launch { source.emit(DragInteraction.Stop(drag)) }
                }
              }
              activeDrag = null
              latestOnFinished?.invoke()
            },
            onDragCancel = {
              isDragging = false
              activeDrag?.let { drag ->
                latestInteractionSource?.let { source ->
                  coroutineScope.launch { source.emit(DragInteraction.Cancel(drag)) }
                }
              }
              activeDrag = null
              latestOnFinished?.invoke()
            },
          )
        },
  ) {
    val horizontalPad = dragThumbRadius.coerceAtLeast(6.dp).toPx()
    val trackWidth = (size.width - horizontalPad * 2f).coerceAtLeast(1f)
    val cy = size.height / 2f
    val thumbX = horizontalPad + trackWidth * displayFraction
    val thumbR = thumbRadiusDp.toPx()
    val dotR = dotRadius.toPx()
    val strokePx = lineStrokeWidth.toPx()
    val contentAlpha = if (enabled) 1f else 0.45f

    // Solid continuous line for the played / active portion
    if (thumbX > horizontalPad) {
      drawLine(
        color = activeColor.copy(alpha = contentAlpha),
        start = Offset(horizontalPad, cy),
        end = Offset(thumbX, cy),
        strokeWidth = strokePx,
        cap = StrokeCap.Round,
      )
    }

    // Discrete dots strictly for the unplayed / remaining portion
    val effectiveDots = dotCount.coerceAtLeast(12)
    val dotClearance = thumbR + dotR * 1.5f
    for (i in 0 until effectiveDots) {
      val f = i.toFloat() / (effectiveDots - 1).toFloat()
      val x = horizontalPad + trackWidth * f
      if (x > thumbX + dotClearance) {
        drawCircle(
          color = inactiveColor.copy(alpha = 0.55f * contentAlpha),
          radius = dotR,
          center = Offset(x, cy),
        )
      }
    }

    // Razor-sharp Nothing Red thumb indicator
    drawCircle(
      color = thumbColor.copy(alpha = contentAlpha),
      radius = thumbR,
      center = Offset(thumbX, cy),
    )
  }
}

/** Circular album artwork surrounded by a high-contrast progress ring and a Nothing Red tip dot. */
@Composable
fun NothingCircularProgressArtwork(
  progress: Float,
  thumbnailUrl: String?,
  modifier: Modifier = Modifier,
  outerSize: Dp = 52.dp,
  artworkSize: Dp = 38.dp,
  strokeWidth: Dp = 2.5.dp,
  dotRadius: Dp = 3.dp,
) {
  val tokens = MaterialTheme.nothing
  val clampedProgress = progress.coerceIn(0f, 1f)

  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier.size(outerSize).drawWithContent {
        val strokePx = strokeWidth.toPx()
        val dotR = dotRadius.toPx()
        val inset = maxOf(dotR, strokePx / 2f)
        val diameter = (size.minDimension - inset * 2f).coerceAtLeast(1f)
        val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
        val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
        val startAngle = -90f
        val sweepAngle = 360f * clampedProgress

        drawArc(
          color = tokens.border,
          startAngle = 0f,
          sweepAngle = 360f,
          useCenter = false,
          topLeft = topLeft,
          size = Size(diameter, diameter),
          style = stroke,
        )

        if (clampedProgress > 0f) {
          drawArc(
            color = tokens.textPrimary,
            startAngle = startAngle,
            sweepAngle = sweepAngle,
            useCenter = false,
            topLeft = topLeft,
            size = Size(diameter, diameter),
            style = stroke,
          )
        }

        drawContent()

        val tipAngleRad = Math.toRadians((startAngle + sweepAngle).toDouble())
        val ringRadius = diameter / 2f
        val tipX = size.width / 2f + ringRadius * cos(tipAngleRad).toFloat()
        val tipY = size.height / 2f + ringRadius * sin(tipAngleRad).toFloat()
        drawCircle(
          color = NothingRed,
          radius = dotR,
          center = Offset(tipX, tipY),
        )
      },
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier =
        Modifier.size(artworkSize)
          .clip(CircleShape)
          .border(1.dp, tokens.border, CircleShape)
          .background(tokens.surface2),
    ) {
      if (!thumbnailUrl.isNullOrBlank()) {
        AsyncImage(
          model = ImageRequest.Builder(LocalContext.current).data(thumbnailUrl).build(),
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize().clip(CircleShape),
        )
      } else {
        Icon(
          painter = painterResource(R.drawable.music_note),
          contentDescription = null,
          tint = tokens.textSecondary,
          modifier = Modifier.size(artworkSize * 0.45f),
        )
      }
    }
  }
}

/** Compact dotted micro-progress bar placed cleanly along the bottom edge of the Mini-Player. */
@Composable
fun NothingMiniProgressLine(
  progress: Float,
  modifier: Modifier = Modifier,
  dotCount: Int = 36,
) {
  val tokens = MaterialTheme.nothing
  val clamped = progress.coerceIn(0f, 1f)
  Canvas(modifier = modifier.fillMaxWidth().height(4.dp)) {
    val cy = size.height / 2f
    val startX = 12.dp.toPx()
    val endX = (size.width - 12.dp.toPx()).coerceAtLeast(startX + 1f)
    val span = endX - startX
    val tipX = startX + span * clamped
    val dotRadius = 1.dp.toPx()

    for (i in 0 until dotCount) {
      val f = i.toFloat() / (dotCount - 1).toFloat()
      val x = startX + span * f
      val elapsed = f <= clamped
      drawCircle(
        color = if (elapsed) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.45f),
        radius = dotRadius,
        center = Offset(x, cy),
      )
    }
    if (clamped > 0f) {
      drawCircle(
        color = NothingRed,
        radius = 2.dp.toPx(),
        center = Offset(tipX, cy),
      )
    }
  }
}

/** Hardware-inspired Nothing OS pill switch with a circular knob and Nothing Red active state. */
@Composable
fun NothingSwitch(
  checked: Boolean,
  onCheckedChange: ((Boolean) -> Unit)?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val tokens = MaterialTheme.nothing
  val trackColor by
    animateColorAsState(
      targetValue =
        when {
          !enabled && checked -> NothingRed.copy(alpha = 0.45f)
          !enabled -> tokens.surface2.copy(alpha = 0.5f)
          checked -> NothingRed
          else -> tokens.surface2
        },
      animationSpec = tween(NothingMotion.FastDurationMs),
      label = "nothingSwitchTrack",
    )
  val borderColor by
    animateColorAsState(
      targetValue =
        when {
          checked && enabled -> NothingRed
          checked -> NothingRed.copy(alpha = 0.45f)
          else -> tokens.border
        },
      animationSpec = tween(NothingMotion.FastDurationMs),
      label = "nothingSwitchBorder",
    )
  val knobColor by
    animateColorAsState(
      targetValue = if (checked) Color.White else tokens.textSecondary,
      animationSpec = tween(NothingMotion.FastDurationMs),
      label = "nothingSwitchKnob",
    )
  val thumbOffset by
    animateDpAsState(
      targetValue = if (checked) 22.dp else 0.dp,
      animationSpec = NothingMotion.springDpSpec,
      label = "nothingSwitchOffset",
    )

  Box(
    modifier =
      modifier
        .size(width = 52.dp, height = 30.dp)
        .clip(CircleShape)
        .background(trackColor)
        .border(1.dp, borderColor, CircleShape)
        .then(
          if (onCheckedChange != null) {
            Modifier.clickable(
              enabled = enabled,
              role = Role.Switch,
              onClick = { onCheckedChange(!checked) },
            )
          } else {
            Modifier
          },
        )
        .semantics { stateDescription = if (checked) "On" else "Off" }
        .padding(4.dp),
    contentAlignment = Alignment.CenterStart,
  ) {
    Box(
      modifier =
        Modifier.offset { IntOffset(thumbOffset.roundToPx(), 0) }
          .size(22.dp)
          .clip(CircleShape)
          .background(knobColor),
    )
  }
}

/**
 * Theme-aware switch that renders [BlockySwitch] in the Blocky theme, [NothingSwitch] when Nothing OS
 * theme is active, and falls back to standard Material 3 [Switch] otherwise.
 */
@Composable
fun EchoSwitch(
  checked: Boolean,
  onCheckedChange: ((Boolean) -> Unit)?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  thumbContent: (@Composable () -> Unit)? = null,
  colors: androidx.compose.material3.SwitchColors? = null,
) {
  if (echo.music.iad1tya.ui.theme.LocalIsBlockyTheme.current) {
    BlockySwitch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = modifier,
      enabled = enabled,
    )
  } else if (echo.music.iad1tya.ui.theme.LocalIsNothingTheme.current) {
    NothingSwitch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = modifier,
      enabled = enabled,
    )
  } else {
    androidx.compose.material3.Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = modifier,
      enabled = enabled,
      thumbContent = thumbContent,
      colors = colors ?: androidx.compose.material3.SwitchDefaults.colors(),
    )
  }
}

/** Crisp horizontal dotted rule (`· · · · ·`) used for section breaks and structural separators. */
@Composable
fun NothingDottedDivider(
  modifier: Modifier = Modifier,
  color: Color = MaterialTheme.nothing.border,
  dotSize: Dp = 2.dp,
  gap: Dp = 6.dp,
) {
  Canvas(modifier = modifier.fillMaxWidth().height(dotSize + 2.dp)) {
    val dPx = dotSize.toPx()
    val gPx = gap.toPx()
    val step = dPx + gPx
    val radius = dPx / 2f
    val cy = size.height / 2f
    var x = radius
    while (x <= size.width - radius) {
      drawCircle(color = color, radius = radius, center = Offset(x, cy))
      x += step
    }
  }
}

/** Uppercase dot-matrix section header paired with a subtle dotted horizontal rule. */
@Composable
fun NothingSectionHeader(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  showLiveDot: Boolean = false,
  trailingContent: (@Composable RowScope.() -> Unit)? = null,
) {
  val tokens = MaterialTheme.nothing
  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      if (showLiveDot) {
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(NothingRed))
      }
      Text(
        text = title.uppercase(),
        style = NothingTextStyles.sectionHeader,
        color = tokens.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle.uppercase(),
          style = NothingTextStyles.monoBadge,
          color = tokens.textSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Box(modifier = Modifier.weight(1f)) {
        NothingDottedDivider(color = tokens.border)
      }
      trailingContent?.invoke(this)
    }
  }
}

/** Flat matte Nothing OS surface container with a crisp 1dp border and zero drop shadows. */
@Composable
fun NothingCard(
  modifier: Modifier = Modifier,
  shape: Shape = RoundedCornerShape(MaterialTheme.nothing.cardRadius),
  containerColor: Color = MaterialTheme.nothing.surface1,
  borderColor: Color = MaterialTheme.nothing.border,
  onClick: (() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  Surface(
    modifier =
      modifier.then(
        if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier,
      ),
    shape = shape,
    color = containerColor,
    contentColor = MaterialTheme.nothing.textPrimary,
    border = BorderStroke(1.dp, borderColor),
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
  ) {
    Column(content = content)
  }
}

/**
 * Monospace technical status badge (`FLAC · 96 KHZ`, `LIVE`, `04 TRACKS`) with optional red dot.
 */
@Composable
fun NothingStatusPill(
  text: String,
  modifier: Modifier = Modifier,
  showRedDot: Boolean = false,
  containerColor: Color = MaterialTheme.nothing.surface2,
  borderColor: Color = MaterialTheme.nothing.border,
  contentColor: Color = MaterialTheme.nothing.textPrimary,
  onClick: (() -> Unit)? = null,
) {
  Surface(
    shape = CircleShape,
    color = containerColor,
    contentColor = contentColor,
    border = BorderStroke(1.dp, borderColor),
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier =
      modifier.then(
        if (onClick != null) Modifier.clip(CircleShape).clickable(onClick = onClick) else Modifier,
      ),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
      if (showRedDot) {
        Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(NothingRed))
      }
      Text(
        text = text.uppercase(),
        style = NothingTextStyles.monoBadge,
        color = contentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/** Full-pill CTA button following Nothing OS geometry (999dp pill, high-contrast or hairline). */
@Composable
fun NothingPillButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  iconRes: Int? = null,
  primary: Boolean = true,
  enabled: Boolean = true,
) {
  val tokens = MaterialTheme.nothing
  val bgColor = if (primary) tokens.textPrimary else tokens.surface2
  val fgColor = if (primary) tokens.canvas else tokens.textPrimary
  val border =
    if (primary) BorderStroke(1.dp, tokens.textPrimary) else BorderStroke(1.dp, tokens.border)

  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val scale by
    animateFloatAsState(
      targetValue = if (isPressed) 0.96f else 1f,
      animationSpec = NothingMotion.springSpec,
      label = "nothingPillScale",
    )

  Surface(
    onClick = onClick,
    enabled = enabled,
    interactionSource = interactionSource,
    shape = CircleShape,
    color = bgColor,
    contentColor = fgColor,
    border = border,
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier =
      modifier.height(48.dp).graphicsLayer {
        scaleX = scale
        scaleY = scale
      },
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
      modifier = Modifier.padding(horizontal = 20.dp),
    ) {
      if (iconRes != null) {
        Icon(
          painter = painterResource(iconRes),
          contentDescription = null,
          tint = fgColor,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
      }
      Text(
        text = text.uppercase(),
        style = NothingTextStyles.monoTimer.copy(fontWeight = FontWeight.Bold, fontSize = 12.sp),
        color = fgColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Hardware-inspired circular transport button (`CircleShape`) with optional Nothing Red active
 * ring.
 */
@Composable
fun NothingCircleTransportButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  size: Dp = 56.dp,
  isPrimary: Boolean = false,
  isActiveRing: Boolean = false,
  enabled: Boolean = true,
  content: @Composable BoxScope.() -> Unit,
) {
  val tokens = MaterialTheme.nothing
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val scale by
    animateFloatAsState(
      targetValue = if (isPressed) 0.92f else 1f,
      animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
      label = "nothingTransportScale",
    )
  val bgColor = if (isPrimary) tokens.textPrimary else tokens.surface1
  val fgColor = if (isPrimary) tokens.canvas else tokens.textPrimary
  val ringColor =
    when {
      isActiveRing -> NothingRed
      isPrimary -> tokens.textPrimary
      else -> tokens.border
    }

  Surface(
    onClick = onClick,
    enabled = enabled,
    interactionSource = interactionSource,
    shape = CircleShape,
    color = bgColor,
    contentColor = fgColor,
    border = BorderStroke(if (isActiveRing) 2.dp else 1.dp, ringColor),
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier =
      modifier.size(size).graphicsLayer {
        scaleX = scale
        scaleY = scale
      },
  ) {
    Box(contentAlignment = Alignment.Center, content = content)
  }
}

/**
 * Clean square/rounded artwork container with a 1dp border and subtle hardware corner crop marks.
 */
@Composable
fun NothingArtworkFrame(
  modifier: Modifier = Modifier,
  cornerRadius: Dp = 20.dp,
  showCropMarks: Boolean = true,
  content: @Composable BoxScope.() -> Unit,
) {
  val tokens = MaterialTheme.nothing
  val shape = RoundedCornerShape(cornerRadius)
  Box(
    modifier =
      modifier
        .drawWithContent {
          drawContent()
          if (showCropMarks) {
            val mark = 10.dp.toPx()
            val stroke = 1.5.dp.toPx()
            val inset = 1.dp.toPx()
            val markColor = tokens.textMuted.copy(alpha = 0.7f)
            // Top-left
            drawLine(markColor, Offset(inset, inset), Offset(inset + mark, inset), stroke)
            drawLine(markColor, Offset(inset, inset), Offset(inset, inset + mark), stroke)
            // Top-right
            drawLine(
              markColor,
              Offset(size.width - inset - mark, inset),
              Offset(size.width - inset, inset),
              stroke,
            )
            drawLine(
              markColor,
              Offset(size.width - inset, inset),
              Offset(size.width - inset, inset + mark),
              stroke,
            )
            // Bottom-left
            drawLine(
              markColor,
              Offset(inset, size.height - inset),
              Offset(inset + mark, size.height - inset),
              stroke,
            )
            drawLine(
              markColor,
              Offset(inset, size.height - inset - mark),
              Offset(inset, size.height - inset),
              stroke,
            )
            // Bottom-right
            drawLine(
              markColor,
              Offset(size.width - inset - mark, size.height - inset),
              Offset(size.width - inset, size.height - inset),
              stroke,
            )
            drawLine(
              markColor,
              Offset(size.width - inset, size.height - inset - mark),
              Offset(size.width - inset, size.height - inset),
              stroke,
            )
          }
        }
        .padding(if (showCropMarks) 6.dp else 0.dp)
        .clip(shape)
        .border(1.dp, tokens.border, shape)
        .background(tokens.surface1),
    contentAlignment = Alignment.Center,
    content = content,
  )
}
