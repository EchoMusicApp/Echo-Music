package echo.music.iad1tya.ui.theme

import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CutCornerShape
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

val CyberCyan = Color(0xFF00F0FF)
val CyberMagenta = Color(0xFFFF0055)
val CyberYellow = Color(0xFFFCE803)
val CyberGreen = Color(0xFF39FF14)

@Immutable
data class CyberpunkTokens(
  val isDark: Boolean,
  val canvas: Color,
  val surface1: Color,
  val surface2: Color,
  val border: Color,
  val glowBorder: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val textMuted: Color,
  val accentCyan: Color = CyberCyan,
  val accentMagenta: Color = CyberMagenta,
  val accentYellow: Color = CyberYellow,
  val accentGreen: Color = CyberGreen,
  val cornerCut: Dp = 12.dp,
  val smallCornerCut: Dp = 8.dp,
  val borderWidth: Dp = 1.dp,
) {
  val cardShape: CornerBasedShape
    get() = CutCornerShape(topStart = cornerCut, bottomEnd = cornerCut, topEnd = 2.dp, bottomStart = 2.dp)

  val pillShape: CornerBasedShape
    get() = CutCornerShape(smallCornerCut)
}

val CyberpunkDarkTokens =
  CyberpunkTokens(
    isDark = true,
    canvas = Color(0xFF06070B),
    surface1 = Color(0xFF0C101B),
    surface2 = Color(0xFF131A2C),
    border = Color(0xFF1E2D4A),
    glowBorder = CyberCyan.copy(alpha = 0.55f),
    textPrimary = Color(0xFFEAF6FF),
    textSecondary = Color(0xFF7D93B2),
    textMuted = Color(0xFF425470),
  )

val CyberpunkLightTokens =
  CyberpunkTokens(
    isDark = false,
    canvas = Color(0xFFECF2F8),
    surface1 = Color(0xFFF7FAFD),
    surface2 = Color(0xFFE1E9F4),
    border = Color(0xFFB3C5DE),
    glowBorder = Color(0xFF0099AA).copy(alpha = 0.6f),
    textPrimary = Color(0xFF0A1120),
    textSecondary = Color(0xFF435570),
    textMuted = Color(0xFF7A8CA8),
    accentCyan = Color(0xFF0099AA),
    accentMagenta = Color(0xFFD9004C),
    accentYellow = Color(0xFFD6B800),
    accentGreen = Color(0xFF1BB500),
  )

object CyberpunkTextStyles {
  val displayHeader =
    TextStyle(
      fontFamily = NothingFonts.Mono,
      fontWeight = FontWeight.Bold,
      fontSize = 24.sp,
      lineHeight = 30.sp,
      letterSpacing = 0.10.em,
      fontFeatureSettings = "tnum",
    )

  val screenTitle =
    TextStyle(
      fontFamily = NothingFonts.Mono,
      fontWeight = FontWeight.Bold,
      fontSize = 19.sp,
      lineHeight = 25.sp,
      letterSpacing = 0.08.em,
      fontFeatureSettings = "tnum",
    )

  val sectionHeader =
    TextStyle(
      fontFamily = NothingFonts.Mono,
      fontWeight = FontWeight.Bold,
      fontSize = 12.sp,
      lineHeight = 16.sp,
      letterSpacing = 0.12.em,
      fontFeatureSettings = "tnum",
    )

  val trackTitle =
    TextStyle(
      fontFamily = NothingFonts.Sans,
      fontWeight = FontWeight.SemiBold,
      fontSize = 15.sp,
      lineHeight = 20.sp,
      letterSpacing = 0.1.sp,
    )

  val monoTimer =
    TextStyle(
      fontFamily = NothingFonts.Mono,
      fontWeight = FontWeight.Medium,
      fontSize = 12.sp,
      lineHeight = 16.sp,
      letterSpacing = 0.5.sp,
      fontFeatureSettings = "tnum",
    )

  val monoBadge =
    TextStyle(
      fontFamily = NothingFonts.Mono,
      fontWeight = FontWeight.Bold,
      fontSize = 10.sp,
      lineHeight = 14.sp,
      letterSpacing = 0.9.sp,
      fontFeatureSettings = "tnum",
    )
}

object CyberpunkMotion {
  fun <T> snappySpring() = spring<T>(dampingRatio = 0.78f, stiffness = 620f)

  const val FastDurationMs = 140
}

val LocalIsCyberpunkTheme = staticCompositionLocalOf { false }
val LocalCyberpunkTokens = staticCompositionLocalOf { CyberpunkDarkTokens }

val MaterialTheme.isCyberpunkTheme: Boolean
  @Composable @ReadOnlyComposable get() = LocalIsCyberpunkTheme.current

val MaterialTheme.cyberpunk: CyberpunkTokens
  @Composable @ReadOnlyComposable get() = LocalCyberpunkTokens.current

fun cyberpunkColorScheme(darkTheme: Boolean): ColorScheme {
  val t = if (darkTheme) CyberpunkDarkTokens else CyberpunkLightTokens
  return if (darkTheme) {
    darkColorScheme(
      primary = t.accentCyan,
      onPrimary = Color(0xFF031218),
      primaryContainer = t.accentCyan.copy(alpha = 0.16f),
      onPrimaryContainer = t.accentCyan,
      inversePrimary = t.canvas,
      secondary = t.accentMagenta,
      onSecondary = Color.White,
      secondaryContainer = t.accentMagenta.copy(alpha = 0.18f),
      onSecondaryContainer = t.accentMagenta,
      tertiary = t.accentYellow,
      onTertiary = Color(0xFF141100),
      tertiaryContainer = t.accentYellow.copy(alpha = 0.16f),
      onTertiaryContainer = t.accentYellow,
      background = t.canvas,
      onBackground = t.textPrimary,
      surface = t.canvas,
      onSurface = t.textPrimary,
      surfaceVariant = t.surface2,
      onSurfaceVariant = t.textSecondary,
      surfaceTint = Color.Transparent,
      inverseSurface = t.textPrimary,
      inverseOnSurface = t.canvas,
      error = t.accentMagenta,
      onError = Color.White,
      errorContainer = t.accentMagenta.copy(alpha = 0.18f),
      onErrorContainer = t.accentMagenta,
      outline = t.border,
      outlineVariant = t.border,
      scrim = Color.Black.copy(alpha = 0.78f),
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
      primary = t.accentCyan,
      onPrimary = Color.White,
      primaryContainer = t.accentCyan.copy(alpha = 0.14f),
      onPrimaryContainer = t.accentCyan,
      inversePrimary = t.surface1,
      secondary = t.accentMagenta,
      onSecondary = Color.White,
      secondaryContainer = t.accentMagenta.copy(alpha = 0.14f),
      onSecondaryContainer = t.accentMagenta,
      tertiary = t.accentYellow,
      onTertiary = Color.Black,
      tertiaryContainer = t.accentYellow.copy(alpha = 0.16f),
      onTertiaryContainer = t.textPrimary,
      background = t.canvas,
      onBackground = t.textPrimary,
      surface = t.canvas,
      onSurface = t.textPrimary,
      surfaceVariant = t.surface2,
      onSurfaceVariant = t.textSecondary,
      surfaceTint = Color.Transparent,
      inverseSurface = t.textPrimary,
      inverseOnSurface = t.surface1,
      error = t.accentMagenta,
      onError = Color.White,
      errorContainer = t.accentMagenta.copy(alpha = 0.14f),
      onErrorContainer = t.accentMagenta,
      outline = t.border,
      outlineVariant = t.border,
      scrim = Color.Black.copy(alpha = 0.48f),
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

fun cyberpunkTypography(): Typography =
  Typography(
    displayLarge =
      TextStyle(
        fontFamily = NothingFonts.Mono,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 46.sp,
        letterSpacing = 0.08.em,
      ),
    displayMedium =
      TextStyle(
        fontFamily = NothingFonts.Mono,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = 0.08.em,
      ),
    displaySmall =
      TextStyle(
        fontFamily = NothingFonts.Mono,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.09.em,
      ),
    headlineLarge =
      TextStyle(
        fontFamily = NothingFonts.Mono,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.08.em,
      ),
    headlineMedium =
      TextStyle(
        fontFamily = NothingFonts.Mono,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = 0.08.em,
      ),
    headlineSmall =
      TextStyle(
        fontFamily = NothingFonts.Mono,
        fontWeight = FontWeight.Bold,
        fontSize = 17.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.07.em,
      ),
    titleLarge =
      TextStyle(
        fontFamily = NothingFonts.Mono,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = 0.06.em,
      ),
    titleMedium =
      TextStyle(
        fontFamily = NothingFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.1.sp,
      ),
    titleSmall =
      TextStyle(
        fontFamily = NothingFonts.Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.15.sp,
      ),
    bodyLarge =
      TextStyle(
        fontFamily = NothingFonts.Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.15.sp,
      ),
    bodyMedium =
      TextStyle(
        fontFamily = NothingFonts.Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.15.sp,
      ),
    bodySmall =
      TextStyle(
        fontFamily = NothingFonts.Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
      ),
    labelLarge =
      TextStyle(
        fontFamily = NothingFonts.Mono,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp,
        fontFeatureSettings = "tnum",
      ),
    labelMedium =
      TextStyle(
        fontFamily = NothingFonts.Mono,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.6.sp,
        fontFeatureSettings = "tnum",
      ),
    labelSmall =
      TextStyle(
        fontFamily = NothingFonts.Mono,
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp,
        fontFeatureSettings = "tnum",
      ),
  )

fun cyberpunkShapes(): Shapes =
  Shapes(
    extraSmall = CutCornerShape(6.dp),
    small = CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp, topEnd = 2.dp, bottomStart = 2.dp),
    medium = CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp, topEnd = 2.dp, bottomStart = 2.dp),
    large = CutCornerShape(topStart = 14.dp, bottomEnd = 14.dp, topEnd = 3.dp, bottomStart = 3.dp),
    extraLarge = CutCornerShape(topStart = 18.dp, bottomEnd = 18.dp, topEnd = 4.dp, bottomStart = 4.dp),
  )
