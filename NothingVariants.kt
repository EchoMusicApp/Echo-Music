package echo.music.iad1tya.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.constants.NothingVariant

/** How playback progress should be drawn for a variant (used by the Theme Store preview now). */
enum class NothingProgressStyle {
  DEFAULT,
  DOTS,
  SEGMENTED,
  GLOW_WIRE,
  HAIRLINE,
}

/**
 * Extra, variant-only design values that [NothingTokens] has no fields for. [tokens] is a normal
 * [NothingTokens] so every screen that already reads MaterialTheme.nothing picks the palette up.
 */
@Immutable
data class NothingVariantStyle(
  val variant: NothingVariant,
  val displayName: String,
  val edition: String,
  val description: String,
  val traits: List<String>,
  val accent: Color,
  val accentSoft: Color,
  val onAccent: Color,
  val controlBg: Color,
  val controlText: Color,
  val borderStrong: Color,
  val surfaceHover: Color,
  val navBg: Color,
  val buttonRadius: Dp,
  val artworkRadius: Dp,
  val progressStyle: NothingProgressStyle,
  val tokens: NothingTokens,
)

/** Null whenever no "✦" variant is active. */
val LocalNothingVariantStyle = staticCompositionLocalOf<NothingVariantStyle?> { null }

val MaterialTheme.nothingVariant: NothingVariantStyle?
  @Composable @ReadOnlyComposable get() = LocalNothingVariantStyle.current

private val NothingBlackStyle =
  NothingVariantStyle(
    variant = NothingVariant.BLACK,
    displayName = "Nothing OS Black",
    edition = "EDITION 01 // OBSIDIAN",
    description = "Matte dark canvas, fine hairlines and red telemetry accents.",
    traits = listOf("MATTE OBSIDIAN", "DOT-MATRIX PROGRESS", "RED TELEMETRY"),
    accent = Color(0xFFD71921),
    accentSoft = Color(0x29D71921),
    onAccent = Color.White,
    controlBg = Color(0xFFF4F4F2),
    controlText = Color(0xFF0C0C0E),
    borderStrong = Color(0xFF3E3E48),
    surfaceHover = Color(0xFF24242B),
    navBg = Color(0xE60C0C0E),
    buttonRadius = 999.dp,
    artworkRadius = 14.dp,
    progressStyle = NothingProgressStyle.DOTS,
    tokens =
      NothingTokens(
        isDark = true,
        canvas = Color(0xFF0C0C0E),
        surface1 = Color(0xFF151518),
        surface2 = Color(0xFF1D1D22),
        border = Color(0xFF2A2A31),
        textPrimary = Color(0xFFF4F4F2),
        textSecondary = Color(0xFFA1A1AA),
        textMuted = Color(0xFF686872),
        accentRed = Color(0xFFD71921),
        cardRadius = 20.dp,
        sheetRadius = 26.dp,
      ),
  )

private val NothingWhiteStyle =
  NothingVariantStyle(
    variant = NothingVariant.WHITE,
    displayName = "Nothing OS White",
    edition = "EDITION 02 // ALABASTER",
    description = "Warm stone daylight canvas with crisp ink and soft ceramic cards.",
    traits = listOf("WARM CERAMIC", "SEGMENTED PROGRESS", "HIGH-KEY INK"),
    accent = Color(0xFFD71921),
    accentSoft = Color(0x1CD71921),
    onAccent = Color.White,
    controlBg = Color(0xFF111113),
    controlText = Color(0xFFFFFFFF),
    borderStrong = Color(0xFFB8B8B0),
    surfaceHover = Color(0xFFE0E0DA),
    navBg = Color(0xEBF2F2EE),
    buttonRadius = 999.dp,
    artworkRadius = 14.dp,
    progressStyle = NothingProgressStyle.SEGMENTED,
    tokens =
      NothingTokens(
        isDark = false,
        canvas = Color(0xFFF2F2EE),
        surface1 = Color(0xFFFFFFFF),
        surface2 = Color(0xFFE8E8E3),
        border = Color(0xFFD8D8D2),
        textPrimary = Color(0xFF111113),
        textSecondary = Color(0xFF52525B),
        textMuted = Color(0xFF888890),
        accentRed = Color(0xFFD71921),
        cardRadius = 22.dp,
        sheetRadius = 28.dp,
      ),
  )

private val NothingAmoledStyle =
  NothingVariantStyle(
    variant = NothingVariant.AMOLED,
    displayName = "Nothing AMOLED",
    edition = "EDITION 03 // ZERO-LIGHT",
    description = "True #000000 canvas, fine wireframe edges and an electric crimson signal.",
    traits = listOf("TRUE #000000", "WIREFRAME EDGES", "LUMINOUS TRACK"),
    accent = Color(0xFFFF2A32),
    accentSoft = Color(0x2EFF2A32),
    onAccent = Color.White,
    controlBg = Color(0xFFFFFFFF),
    controlText = Color(0xFF000000),
    borderStrong = Color(0xFF3D3D48),
    surfaceHover = Color(0xFF14141A),
    navBg = Color(0xF5000000),
    buttonRadius = 999.dp,
    artworkRadius = 12.dp,
    progressStyle = NothingProgressStyle.GLOW_WIRE,
    tokens =
      NothingTokens(
        isDark = true,
        canvas = Color(0xFF000000),
        surface1 = Color(0xFF050507),
        surface2 = Color(0xFF0C0C10),
        border = Color(0xFF222229),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFA8A8B3),
        textMuted = Color(0xFF63636E),
        accentRed = Color(0xFFFF2A32),
        cardRadius = 16.dp,
        sheetRadius = 22.dp,
      ),
  )

private val NothingRedStyle =
  NothingVariantStyle(
    variant = NothingVariant.RED,
    displayName = "Nothing Red",
    edition = "EDITION 04 // SIGNAL RED",
    description = "Studio-monitor feel in deep crimson darkroom tones with bold red controls.",
    traits = listOf("CRIMSON DARKROOM", "RED HARDWARE KEYS", "STUDIO TELEMETRY"),
    accent = Color(0xFFE6222A),
    accentSoft = Color(0x40E6222A),
    onAccent = Color.White,
    controlBg = Color(0xFFE6222A),
    controlText = Color(0xFFFFFFFF),
    borderStrong = Color(0xFF7A2730),
    surfaceHover = Color(0xFF381519),
    navBg = Color(0xEB130708),
    buttonRadius = 999.dp,
    artworkRadius = 14.dp,
    progressStyle = NothingProgressStyle.DOTS,
    tokens =
      NothingTokens(
        isDark = true,
        canvas = Color(0xFF130708),
        surface1 = Color(0xFF1D0B0D),
        surface2 = Color(0xFF291013),
        border = Color(0xFF4D1C21),
        textPrimary = Color(0xFFFFF5F5),
        textSecondary = Color(0xFFE2A6AA),
        textMuted = Color(0xFF9F6267),
        accentRed = Color(0xFFE6222A),
        cardRadius = 18.dp,
        sheetRadius = 24.dp,
      ),
  )

private val NothingMinimalStyle =
  NothingVariantStyle(
    variant = NothingVariant.MINIMAL,
    displayName = "Nothing Minimal",
    edition = "EDITION 05 // MONOCHROME",
    description = "Quiet monochrome with soft 10dp corners and hairline precision.",
    traits = listOf("ZERO COLOR NOISE", "SOFT 10DP CORNERS", "HAIRLINE BAR"),
    accent = Color(0xFF161616),
    accentSoft = Color(0x1A161616),
    onAccent = Color(0xFFF6F6F3),
    controlBg = Color(0xFF161616),
    controlText = Color(0xFFF6F6F3),
    borderStrong = Color(0xFF1A1A1A),
    surfaceHover = Color(0xFFD4D4CE),
    navBg = Color(0xF0E8E8E4),
    buttonRadius = 999.dp,
    artworkRadius = 10.dp,
    progressStyle = NothingProgressStyle.HAIRLINE,
    tokens =
      NothingTokens(
        isDark = false,
        canvas = Color(0xFFE8E8E4),
        surface1 = Color(0xFFF6F6F3),
        surface2 = Color(0xFFDFDFDA),
        border = Color(0xFFC5C5BE),
        textPrimary = Color(0xFF161616),
        textSecondary = Color(0xFF4E4E4A),
        textMuted = Color(0xFF7E7E78),
        accentRed = Color(0xFF161616),
        cardRadius = 10.dp,
        sheetRadius = 16.dp,
      ),
  )

/** The five added variants in display order. */
val NothingVariantStyles: List<NothingVariantStyle> =
  listOf(
    NothingBlackStyle,
    NothingWhiteStyle,
    NothingAmoledStyle,
    NothingRedStyle,
    NothingMinimalStyle,
  )

/** Returns the style for [variant], or null for [NothingVariant.NONE]. */
fun nothingVariantStyle(variant: NothingVariant): NothingVariantStyle? =
  NothingVariantStyles.firstOrNull { it.variant == variant }

fun nothingVariantColorScheme(style: NothingVariantStyle): ColorScheme {
  val t = style.tokens
  val base = if (t.isDark) darkColorScheme() else lightColorScheme()
  return base.copy(
    primary = style.controlBg,
    onPrimary = style.controlText,
    primaryContainer = t.surface2,
    onPrimaryContainer = t.textPrimary,
    inversePrimary = t.canvas,
    secondary = t.textSecondary,
    onSecondary = t.canvas,
    secondaryContainer = t.surface2,
    onSecondaryContainer = t.textPrimary,
    tertiary = style.accent,
    onTertiary = style.onAccent,
    tertiaryContainer = style.accentSoft,
    onTertiaryContainer = style.accent,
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
    errorContainer = NothingRed.copy(alpha = 0.16f),
    onErrorContainer = NothingRed,
    outline = t.border,
    outlineVariant = t.border,
    scrim = Color.Black.copy(alpha = if (t.isDark) 0.72f else 0.45f),
    surfaceBright = if (t.isDark) t.surface2 else t.surface1,
    surfaceDim = if (t.isDark) t.canvas else t.surface2,
    surfaceContainerLowest = if (t.isDark) t.canvas else t.surface1,
    surfaceContainerLow = t.surface1,
    surfaceContainer = t.surface1,
    surfaceContainerHigh = t.surface2,
    surfaceContainerHighest = t.surface2,
  )
}

/** Soft, proportional corners derived from the variant's card radius. */
fun nothingVariantShapes(style: NothingVariantStyle): Shapes {
  val r = style.tokens.cardRadius
  return Shapes(
    extraSmall = RoundedCornerShape(r * 0.55f),
    small = RoundedCornerShape(r * 0.75f),
    medium = RoundedCornerShape(r),
    large = RoundedCornerShape(r * 1.15f),
    extraLarge = RoundedCornerShape(r * 1.35f),
  )
}
