package com.music.echo.ui.screens.wrapped

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

@Composable
@ReadOnlyComposable
private fun appFont(): FontFamily? = MaterialTheme.typography.bodyLarge.fontFamily

@Composable
@ReadOnlyComposable
internal fun displayStyle(size: TextUnit, weight: Int = 900, tracking: Float = -0.03f): TextStyle =
  TextStyle(
    fontFamily = appFont(),
    fontWeight = FontWeight(weight),
    fontSize = size,
    lineHeight = size * 1.04f,
    letterSpacing = (size.value * tracking).sp,
  )

@Composable
@ReadOnlyComposable
internal fun accentStyle(size: TextUnit): TextStyle = displayStyle(size, 900, -0.035f)

@Composable
@ReadOnlyComposable
internal fun bodyStyle(size: TextUnit, weight: Int = 500): TextStyle =
  TextStyle(
    fontFamily = appFont(),
    fontWeight = FontWeight(weight),
    fontSize = size,
    lineHeight = size * 1.4f,
  )

@Composable
@ReadOnlyComposable
internal fun labelStyle(size: TextUnit = 11.sp, weight: Int = 900): TextStyle =
  TextStyle(
    fontFamily = appFont(),
    fontWeight = FontWeight(weight),
    fontSize = size,
    letterSpacing = (size.value * 0.16f).sp,
  )

@Immutable
data class WrappedPalette(
  val base: Color,
  val glowA: Color,
  val glowB: Color,
  val glowC: Color,
  val ink: Color,
  val accent: Color,
  val muted: Color,
)

internal val SlidePalettes =
  listOf(
    WrappedPalette(
      Color(0xFF0E0727),
      Color(0xFF6D28D9),
      Color(0xFF00C9A7),
      Color(0xFF2563EB),
      Color.White,
      Color(0xFF5EF2D6),
      Color(0xFFCBC3E8),
    ),
    WrappedPalette(
      Color(0xFF1A0F02),
      Color(0xFFFF9F0A),
      Color(0xFFFF5C00),
      Color(0xFFFFD66B),
      Color(0xFFFFF7E8),
      Color(0xFFFFC93C),
      Color(0xFFF1DDB6),
    ),
    WrappedPalette(
      Color(0xFF02150F),
      Color(0xFF0F9F72),
      Color(0xFF18B4D1),
      Color(0xFF84CC16),
      Color(0xFFEFFFF8),
      Color(0xFF5EEAD4),
      Color(0xFFB9E4D6),
    ),
    WrappedPalette(
      Color(0xFF1C0306),
      Color(0xFFE11D48),
      Color(0xFFF97316),
      Color(0xFF9F1239),
      Color(0xFFFFF1F2),
      Color(0xFFFFD23F),
      Color(0xFFF5C2C9),
    ),
    WrappedPalette(
      Color(0xFF040A20),
      Color(0xFF2563EB),
      Color(0xFF0EA5E9),
      Color(0xFF6366F1),
      Color.White,
      Color(0xFF7DD3FC),
      Color(0xFFC3D3F2),
    ),
    WrappedPalette(
      Color(0xFF13041F),
      Color(0xFFA21CAF),
      Color(0xFF7C3AED),
      Color(0xFF06B6D4),
      Color.White,
      Color(0xFFF0ABFC),
      Color(0xFFDCC6EC),
    ),
    WrappedPalette(
      Color(0xFF1A0902),
      Color(0xFFEA580C),
      Color(0xFFE11D48),
      Color(0xFFF59E0B),
      Color(0xFFFFF7ED),
      Color(0xFFFDBA74),
      Color(0xFFF3D2BC),
    ),
    WrappedPalette(
      Color(0xFF0B1203),
      Color(0xFF65A30D),
      Color(0xFFC026D3),
      Color(0xFF0D9488),
      Color(0xFFF7FEE7),
      Color(0xFFBEF264),
      Color(0xFFD4E3BE),
    ),
  )

internal fun WrappedPosterTheme.stagePalette(): WrappedPalette =
  WrappedPalette(
    base = Color(0xFF0A0A0F),
    glowA = composeBg,
    glowB = composeAccent.copy(alpha = 0.5f),
    glowC = composeBg2,
    ink = Color.White,
    accent = composeAccent,
    muted = Color.White.copy(alpha = 0.65f),
  )

@Composable
internal fun animatePalette(target: WrappedPalette): WrappedPalette {
  val spec = tween<Color>(durationMillis = 750)
  val base by animateColorAsState(target.base, spec, label = "base")
  val a by animateColorAsState(target.glowA, spec, label = "glowA")
  val b by animateColorAsState(target.glowB, spec, label = "glowB")
  val c by animateColorAsState(target.glowC, spec, label = "glowC")
  val ink by animateColorAsState(target.ink, spec, label = "ink")
  val accent by animateColorAsState(target.accent, spec, label = "accent")
  val muted by animateColorAsState(target.muted, spec, label = "muted")
  return WrappedPalette(base, a, b, c, ink, accent, muted)
}

@Composable
internal fun AuroraBackground(
  palette: WrappedPalette,
  modifier: Modifier = Modifier,
  energy: Float = 1f,
) {
  val transition = rememberInfiniteTransition(label = "aurora")
  val t by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = (2 * Math.PI).toFloat(),
      animationSpec = infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Restart),
      label = "auroraClock",
    )
  Canvas(modifier.fillMaxSize()) {
    drawRect(palette.base)
    val w = size.width
    val h = size.height
    val r = max(w, h)
    fun glow(color: Color, cx: Float, cy: Float, radius: Float, alpha: Float) {
      drawCircle(
        brush =
          Brush.radialGradient(
            colors =
              listOf(
                color.copy(alpha = alpha),
                color.copy(alpha = alpha * 0.35f),
                Color.Transparent,
              ),
            center = Offset(cx, cy),
            radius = radius,
          ),
        radius = radius,
        center = Offset(cx, cy),
      )
    }
    glow(
      palette.glowA,
      w * (0.15f + 0.12f * cos(t)),
      h * (0.12f + 0.06f * sin(t * 2)),
      r * 0.62f,
      0.62f * energy,
    )
    glow(
      palette.glowB,
      w * (0.92f + 0.10f * sin(t)),
      h * (0.48f + 0.10f * cos(t)),
      r * 0.52f,
      0.48f * energy,
    )
    glow(
      palette.glowC,
      w * (0.30f + 0.16f * sin(t + 1.4f)),
      h * (0.98f + 0.05f * cos(t * 2)),
      r * 0.58f,
      0.55f * energy,
    )
    drawRect(
      Brush.verticalGradient(
        0f to Color.Black.copy(alpha = 0.32f),
        0.22f to Color.Transparent,
        0.78f to Color.Transparent,
        1f to Color.Black.copy(alpha = 0.38f),
      ),
    )
  }
}

@Immutable
class SlideClock(internal val anim: Animatable<Float, AnimationVector1D>) {
  val ms: Float
    get() = anim.value

  fun beat(start: Int, duration: Int = 600): Float =
    ((anim.value - start) / duration).coerceIn(0f, 1f)
}

@Composable
internal fun rememberSlideClock(totalMs: Int = 6000): SlideClock {
  val anim = remember { Animatable(0f) }
  LaunchedEffect(Unit) { anim.animateTo(totalMs.toFloat(), tween(totalMs, easing = LinearEasing)) }
  return remember(anim) { SlideClock(anim) }
}

internal fun easeOutCubic(t: Float): Float = 1f - (1f - t).pow(3)

internal fun easeOutExpo(t: Float): Float = if (t >= 1f) 1f else 1f - 2f.pow(-10f * t)

internal fun easeOutBack(t: Float, overshoot: Float = 1.6f): Float {
  val c3 = overshoot + 1f
  val x = t - 1f
  return 1f + c3 * x * x * x + overshoot * x * x
}

internal fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

internal fun Modifier.rise(
  clock: SlideClock,
  start: Int,
  duration: Int = 650,
  distance: Dp = 26.dp,
): Modifier = graphicsLayer {
  val t = easeOutCubic(clock.beat(start, duration))
  alpha = t
  translationY = (1f - t) * distance.toPx()
}

internal fun Modifier.slideIn(
  clock: SlideClock,
  start: Int,
  duration: Int = 650,
  distance: Dp = 48.dp,
): Modifier = graphicsLayer {
  val t = easeOutCubic(clock.beat(start, duration))
  alpha = t
  translationX = (1f - t) * distance.toPx()
}

internal fun Modifier.pop(
  clock: SlideClock,
  start: Int,
  duration: Int = 750,
  from: Float = 0.55f,
  rotateFrom: Float = 0f,
  rotateTo: Float = 0f,
): Modifier = graphicsLayer {
  val raw = clock.beat(start, duration)
  val t = easeOutBack(raw)
  alpha = (raw * 2.5f).coerceIn(0f, 1f)
  val s = lerpF(from, 1f, t)
  scaleX = s
  scaleY = s
  rotationZ = lerpF(rotateFrom, rotateTo, easeOutCubic(raw))
}

@Composable
internal fun CountUpText(
  value: Long,
  clock: SlideClock,
  start: Int,
  style: TextStyle,
  color: Color,
  modifier: Modifier = Modifier,
  duration: Int = 1600,
  format: (Long) -> String = { formatThousands(it) },
) {
  val t = easeOutExpo(clock.beat(start, duration))
  Text(
    text = format((value * t).toLong()),
    style = style,
    color = color,
    modifier = modifier,
    maxLines = 1,
  )
}

internal fun formatThousands(n: Long): String = String.format(java.util.Locale.US, "%,d", n)
