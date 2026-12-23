package echo.music.iad1tya.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.ui.theme.NothingRed
import echo.music.iad1tya.ui.theme.cyberpunk
import echo.music.iad1tya.ui.theme.isCyberpunkTheme
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSliderTrack(
  sliderState: SliderState,
  modifier: Modifier = Modifier,
  colors: SliderColors = SliderDefaults.colors(),
  trackHeight: Dp = 10.dp,
) {
  if (androidx.compose.material3.MaterialTheme.isCyberpunkTheme) {
    val cyber = androidx.compose.material3.MaterialTheme.cyberpunk
    val valueRange = sliderState.valueRange
    val fraction =
      calcFraction(
        valueRange.start,
        valueRange.endInclusive,
        sliderState.value.coerceIn(valueRange.start, valueRange.endInclusive),
      )
    Canvas(modifier.fillMaxWidth().height(trackHeight.coerceAtLeast(16.dp))) {
      val cy = size.height / 2f
      val pad = 5.dp.toPx()
      val span = (size.width - pad * 2f).coerceAtLeast(1f)
      val tipX = pad + span * fraction
      val trackH = 3.dp.toPx()

      // Segmented remaining track
      val segW = 5.dp.toPx()
      val segGap = 3.dp.toPx()
      var sx = tipX + 4.dp.toPx()
      while (sx < size.width - pad) {
        val w = minOf(segW, size.width - pad - sx)
        if (w > 0f) {
          drawRect(
            color = cyber.border,
            topLeft = Offset(sx, cy - trackH / 2f),
            size = androidx.compose.ui.geometry.Size(w, trackH),
          )
        }
        sx += segW + segGap
      }

      // Active neon cyan -> magenta bar
      if (tipX > pad) {
        drawRect(
          brush =
            androidx.compose.ui.graphics.Brush.horizontalGradient(
              listOf(cyber.accentCyan, cyber.accentMagenta)
            ),
          topLeft = Offset(pad, cy - trackH / 2f),
          size = androidx.compose.ui.geometry.Size(tipX - pad, trackH),
        )
      }

      // Diamond HUD thumb
      val r = 5.dp.toPx()
      val path =
        androidx.compose.ui.graphics.Path().apply {
          moveTo(tipX, cy - r)
          lineTo(tipX + r, cy)
          lineTo(tipX, cy + r)
          lineTo(tipX - r, cy)
          close()
        }
      drawPath(path = path, color = cyber.accentYellow)
    }
    return
  }

  if (androidx.compose.material3.MaterialTheme.isNothingTheme) {
    val tokens = androidx.compose.material3.MaterialTheme.nothing
    val valueRange = sliderState.valueRange
    val fraction =
      calcFraction(
        valueRange.start,
        valueRange.endInclusive,
        sliderState.value.coerceIn(valueRange.start, valueRange.endInclusive),
      )
    Canvas(modifier.fillMaxWidth().height(trackHeight.coerceAtLeast(14.dp))) {
      val cy = size.height / 2f
      val pad = 4.dp.toPx()
      val span = (size.width - pad * 2f).coerceAtLeast(1f)
      val tipX = pad + span * fraction
      val dots = 34
      for (i in 0 until dots) {
        val f = i.toFloat() / (dots - 1).toFloat()
        val x = pad + span * f
        val elapsed = f <= fraction
        drawCircle(
          color = if (elapsed) tokens.textPrimary else tokens.textMuted.copy(alpha = 0.5f),
          radius = if (elapsed) 1.8.dp.toPx() else 1.4.dp.toPx(),
          center = Offset(x, cy),
        )
      }
      drawCircle(
        color = NothingRed,
        radius = 5.dp.toPx(),
        center = Offset(tipX, cy),
      )
    }
    return
  }

  val inactiveTrackColor = colors.inactiveTrackColor
  val activeTrackColor = colors.activeTrackColor
  val inactiveTickColor = colors.inactiveTickColor
  val activeTickColor = colors.activeTickColor
  val valueRange = sliderState.valueRange
  Canvas(modifier.fillMaxWidth().height(trackHeight)) {
    drawTrack(
      stepsToTickFractions(sliderState.steps),
      0f,
      calcFraction(
        valueRange.start,
        valueRange.endInclusive,
        sliderState.value.coerceIn(valueRange.start, valueRange.endInclusive),
      ),
      inactiveTrackColor,
      activeTrackColor,
      inactiveTickColor,
      activeTickColor,
      trackHeight,
    )
  }
}

private fun DrawScope.drawTrack(
  tickFractions: FloatArray,
  activeRangeStart: Float,
  activeRangeEnd: Float,
  inactiveTrackColor: Color,
  activeTrackColor: Color,
  inactiveTickColor: Color,
  activeTickColor: Color,
  trackHeight: Dp = 2.dp,
) {
  val isRtl = layoutDirection == LayoutDirection.Rtl
  val sliderLeft = Offset(0f, center.y)
  val sliderRight = Offset(size.width, center.y)
  val sliderStart = if (isRtl) sliderRight else sliderLeft
  val sliderEnd = if (isRtl) sliderLeft else sliderRight
  val tickSize = 2.0.dp.toPx()
  val trackStrokeWidth = trackHeight.toPx()
  drawLine(inactiveTrackColor, sliderStart, sliderEnd, trackStrokeWidth, StrokeCap.Round)
  val sliderValueEnd =
    Offset(sliderStart.x + (sliderEnd.x - sliderStart.x) * activeRangeEnd, center.y)
  val sliderValueStart =
    Offset(sliderStart.x + (sliderEnd.x - sliderStart.x) * activeRangeStart, center.y)
  drawLine(activeTrackColor, sliderValueStart, sliderValueEnd, trackStrokeWidth, StrokeCap.Round)
  for (tick in tickFractions) {
    val outsideFraction = tick > activeRangeEnd || tick < activeRangeStart
    drawCircle(
      color = if (outsideFraction) inactiveTickColor else activeTickColor,
      center = Offset(lerp(sliderStart, sliderEnd, tick).x, center.y),
      radius = tickSize / 2f,
    )
  }
}

private fun stepsToTickFractions(steps: Int): FloatArray {
  return if (steps == 0) floatArrayOf() else FloatArray(steps + 2) { it.toFloat() / (steps + 1) }
}

private fun calcFraction(a: Float, b: Float, pos: Float) =
  (if (b - a == 0f) 0f else (pos - a) / (b - a)).coerceIn(0f, 1f)
