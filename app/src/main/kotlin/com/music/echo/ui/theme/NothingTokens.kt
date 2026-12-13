package echo.music.iad1tya.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import echo.music.iad1tya.R

val NothingRed = Color(0xFFD71921)

@Immutable
data class NothingTokens(
  val isDark: Boolean,
  val canvas: Color,
  val surface1: Color,
  val surface2: Color,
  val border: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val textMuted: Color,
  val accentRed: Color = NothingRed,
  val cardRadius: Dp = 22.dp,
  val sheetRadius: Dp = 26.dp,
  val pillRadius: Dp = 999.dp,
  val borderWidth: Dp = 1.dp,
)

val NothingDarkTokens =
  NothingTokens(
    isDark = true,
    canvas = Color(0xFF000000),
    surface1 = Color(0xFF111111),
    surface2 = Color(0xFF1C1C1E),
    border = Color(0xFF2A2A2D),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFF8E8E93),
    textMuted = Color(0xFF48484A),
  )

val NothingLightTokens =
  NothingTokens(
    isDark = false,
    canvas = Color(0xFFF4F4F4),
    surface1 = Color(0xFFFFFFFF),
    surface2 = Color(0xFFE8E8EA),
    border = Color(0xFFD4D4D8),
    textPrimary = Color(0xFF000000),
    textSecondary = Color(0xFF636366),
    textMuted = Color(0xFFAEAEB2),
  )

object NothingFonts {
  val DotMatrix: FontFamily = FontFamily(Font(R.font.dot_gothic_16, FontWeight.Normal))

  @OptIn(ExperimentalTextApi::class)
  val Sans: FontFamily =
    FontFamily(
      Font(
        resId = R.font.inter,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
      ),
      Font(
        resId = R.font.inter,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
      ),
      Font(
        resId = R.font.inter,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
      ),
      Font(
        resId = R.font.inter,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
      ),
    )

  @OptIn(ExperimentalTextApi::class)
  val Mono: FontFamily =
    FontFamily(
      Font(
        resId = R.font.jetbrains_mono,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
      ),
      Font(
        resId = R.font.jetbrains_mono,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
      ),
      Font(
        resId = R.font.jetbrains_mono,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
      ),
    )
}

object NothingTextStyles {
  val displayHeader =
    TextStyle(
      fontFamily = NothingFonts.DotMatrix,
      fontWeight = FontWeight.Normal,
      fontSize = 26.sp,
      lineHeight = 32.sp,
      letterSpacing = 0.08.em,
    )

  val screenTitle =
    TextStyle(
      fontFamily = NothingFonts.DotMatrix,
      fontWeight = FontWeight.Normal,
      fontSize = 20.sp,
      lineHeight = 26.sp,
      letterSpacing = 0.07.em,
    )

  val sectionHeader =
    TextStyle(
      fontFamily = NothingFonts.DotMatrix,
      fontWeight = FontWeight.Normal,
      fontSize = 13.sp,
      lineHeight = 18.sp,
      letterSpacing = 0.09.em,
    )

  val trackTitle =
    TextStyle(
      fontFamily = NothingFonts.Sans,
      fontWeight = FontWeight.SemiBold,
      fontSize = 15.sp,
      lineHeight = 20.sp,
      letterSpacing = 0.sp,
    )

  val body =
    TextStyle(
      fontFamily = NothingFonts.Sans,
      fontWeight = FontWeight.Normal,
      fontSize = 14.sp,
      lineHeight = 20.sp,
      letterSpacing = 0.1.sp,
    )

  val meta =
    TextStyle(
      fontFamily = NothingFonts.Sans,
      fontWeight = FontWeight.Medium,
      fontSize = 12.sp,
      lineHeight = 16.sp,
      letterSpacing = 0.15.sp,
    )

  val monoTimer =
    TextStyle(
      fontFamily = NothingFonts.Mono,
      fontWeight = FontWeight.Medium,
      fontSize = 12.sp,
      lineHeight = 16.sp,
      letterSpacing = 0.4.sp,
      fontFeatureSettings = "tnum",
    )

  val monoIndex =
    TextStyle(
      fontFamily = NothingFonts.Mono,
      fontWeight = FontWeight.Normal,
      fontSize = 12.sp,
      lineHeight = 16.sp,
      letterSpacing = 0.2.sp,
      fontFeatureSettings = "tnum",
    )

  val monoBadge =
    TextStyle(
      fontFamily = NothingFonts.Mono,
      fontWeight = FontWeight.Bold,
      fontSize = 10.sp,
      lineHeight = 14.sp,
      letterSpacing = 0.8.sp,
      fontFeatureSettings = "tnum",
    )
}

object NothingMotion {
  fun <T> snappySpring() = spring<T>(dampingRatio = 0.85f, stiffness = 550f)

  val springSpec = spring<Float>(dampingRatio = 0.85f, stiffness = 550f)
  val springDpSpec = spring<Dp>(dampingRatio = 0.85f, stiffness = 550f)
  const val FastDurationMs = 160
}

val LocalIsNothingTheme = staticCompositionLocalOf { false }
val LocalNothingTokens = staticCompositionLocalOf { NothingDarkTokens }

val MaterialTheme.isNothingTheme: Boolean
  @Composable @ReadOnlyComposable get() = LocalIsNothingTheme.current

val MaterialTheme.nothing: NothingTokens
  @Composable @ReadOnlyComposable get() = LocalNothingTokens.current

fun nothingColorScheme(darkTheme: Boolean): ColorScheme {
  val t = if (darkTheme) NothingDarkTokens else NothingLightTokens
  return if (darkTheme) {
    darkColorScheme(
      primary = t.textPrimary,
      onPrimary = t.canvas,
      primaryContainer = t.surface2,
      onPrimaryContainer = t.textPrimary,
      inversePrimary = t.canvas,
      secondary = t.textSecondary,
      onSecondary = t.canvas,
      secondaryContainer = t.surface2,
      onSecondaryContainer = t.textPrimary,
      tertiary = NothingRed,
      onTertiary = Color.White,
      tertiaryContainer = NothingRed.copy(alpha = 0.16f),
      onTertiaryContainer = NothingRed,
      background = t.canvas,
      onBackground = t.textPrimary,
      surface = t.canvas,
      onSurface = t.textPrimary,
      surfaceVariant = t.surface2,
      onSurfaceVariant = t.textSecondary,
      surfaceTint = Color.Transparent,
      inverseSurface = t.textPrimary,
      inverseOnSurface = t.canvas,
      error = NothingRed,
      onError = Color.White,
      errorContainer = NothingRed.copy(alpha = 0.18f),
      onErrorContainer = NothingRed,
      outline = t.border,
      outlineVariant = t.border,
      scrim = Color.Black.copy(alpha = 0.72f),
      surfaceBright = t.surface2,
      surfaceDim = t.canvas,
      surfaceContainerLowest = t.canvas,
      surfaceContainerLow = t.surface1,
      surfaceContainer = t.surface1,
      surfaceContainerHigh = t.surface2,
      surfaceContainerHighest = t.surface2,
    )
  } else {
    lightColorScheme(
      primary = t.textPrimary,
      onPrimary = t.surface1,
      primaryContainer = t.surface2,
      onPrimaryContainer = t.textPrimary,
      inversePrimary = t.surface1,
      secondary = t.textSecondary,
      onSecondary = t.surface1,
      secondaryContainer = t.surface2,
      onSecondaryContainer = t.textPrimary,
      tertiary = NothingRed,
      onTertiary = Color.White,
      tertiaryContainer = NothingRed.copy(alpha = 0.12f),
      onTertiaryContainer = NothingRed,
      background = t.canvas,
      onBackground = t.textPrimary,
      surface = t.canvas,
      onSurface = t.textPrimary,
      surfaceVariant = t.surface2,
      onSurfaceVariant = t.textSecondary,
      surfaceTint = Color.Transparent,
      inverseSurface = t.textPrimary,
      inverseOnSurface = t.surface1,
      error = NothingRed,
      onError = Color.White,
      errorContainer = NothingRed.copy(alpha = 0.14f),
      onErrorContainer = NothingRed,
      outline = t.border,
      outlineVariant = t.border,
      scrim = Color.Black.copy(alpha = 0.45f),
      surfaceBright = t.surface1,
      surfaceDim = t.surface2,
      surfaceContainerLowest = t.surface1,
      surfaceContainerLow = t.surface1,
      surfaceContainer = t.surface1,
      surfaceContainerHigh = t.surface2,
      surfaceContainerHighest = t.surface2,
    )
  }
}

fun nothingTypography(): Typography =
  Typography(
    displayLarge =
      TextStyle(
        fontFamily = NothingFonts.DotMatrix,
        fontWeight = FontWeight.Normal,
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = 0.06.em,
      ),
    displayMedium =
      TextStyle(
        fontFamily = NothingFonts.DotMatrix,
        fontWeight = FontWeight.Normal,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = 0.07.em,
      ),
    displaySmall =
      TextStyle(
        fontFamily = NothingFonts.DotMatrix,
        fontWeight = FontWeight.Normal,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.08.em,
      ),
    headlineLarge =
      TextStyle(
        fontFamily = NothingFonts.DotMatrix,
        fontWeight = FontWeight.Normal,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.07.em,
      ),
    headlineMedium =
      TextStyle(
        fontFamily = NothingFonts.DotMatrix,
        fontWeight = FontWeight.Normal,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.07.em,
      ),
    headlineSmall =
      TextStyle(
        fontFamily = NothingFonts.DotMatrix,
        fontWeight = FontWeight.Normal,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.06.em,
      ),
    titleLarge =
      TextStyle(
        fontFamily = NothingFonts.Sans,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.sp,
      ),
    titleMedium =
      TextStyle(
        fontFamily = NothingFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
      ),
    titleSmall =
      TextStyle(
        fontFamily = NothingFonts.Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.1.sp,
      ),
    bodyLarge =
      TextStyle(
        fontFamily = NothingFonts.Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.1.sp,
      ),
    bodyMedium =
      TextStyle(
        fontFamily = NothingFonts.Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
      ),
    bodySmall =
      TextStyle(
        fontFamily = NothingFonts.Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.15.sp,
      ),
    labelLarge =
      TextStyle(
        fontFamily = NothingFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp,
      ),
    labelMedium =
      TextStyle(
        fontFamily = NothingFonts.Mono,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
        fontFeatureSettings = "tnum",
      ),
    labelSmall =
      TextStyle(
        fontFamily = NothingFonts.Mono,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.6.sp,
        fontFeatureSettings = "tnum",
      ),
  )

fun nothingShapes(): Shapes =
  Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
  )
