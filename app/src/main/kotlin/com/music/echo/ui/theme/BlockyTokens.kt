package echo.music.iad1tya.ui.theme

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.R
import kotlin.math.floor

/**
 * Colours for the Blocky theme: stone panels with a beveled edge, grass, dirt and diamond accents,
 * and an XP-green progress bar. All values are original; nothing is taken from any game's assets.
 */
@Immutable
data class BlockyTokens(
  val isDark: Boolean,
  /** App background. */
  val canvas: Color,
  /** Fill of a raised block (settings rows, bars, cards). */
  val panel: Color,
  /** Fill of a block while it is pressed in. */
  val panelPressed: Color,
  /** Top and left edge of a raised block. */
  val bevelLight: Color,
  /** Bottom and right edge of a raised block. */
  val bevelDark: Color,
  /** One-pixel frame around every block. */
  val outline: Color,
  /** Sunken wells such as empty progress tracks. */
  val slot: Color,
  val text: Color,
  val textSecondary: Color,
  /** Hard drop shadow under text; transparent when the theme has none. */
  val textShadow: Color,
  /** Frame drawn around the selected or highlighted block. */
  val selection: Color,
  val grass: Color,
  val grassDark: Color,
  val dirt: Color,
  val dirtDark: Color,
  val stone: Color,
  val diamond: Color,
  val redstone: Color,
  val gold: Color,
  val xp: Color,
  val xpDark: Color,
  val xpLight: Color,
)

val BlockyDarkTokens =
  BlockyTokens(
    isDark = true,
    canvas = Color(0xFF17171A),
    panel = Color(0xFF2E2E33),
    panelPressed = Color(0xFF26262A),
    bevelLight = Color(0xFF4B4B53),
    bevelDark = Color(0xFF1C1C20),
    outline = Color(0xFF060607),
    slot = Color(0xFF111113),
    text = Color(0xFFF4F4F4),
    textSecondary = Color(0xFFB6B6BF),
    textShadow = Color(0x99000000),
    selection = Color(0xFFF2F2F2),
    grass = Color(0xFF7CC34A),
    grassDark = Color(0xFF4E8A2C),
    dirt = Color(0xFF9C6B43),
    dirtDark = Color(0xFF6E4A2D),
    stone = Color(0xFF7A7A7A),
    diamond = Color(0xFF5CE1D6),
    redstone = Color(0xFFE8302F),
    gold = Color(0xFFF5C542),
    xp = Color(0xFF8BE03A),
    xpDark = Color(0xFF3F7A12),
    xpLight = Color(0xFFD2FF9E),
  )

val BlockyLightTokens =
  BlockyTokens(
    isDark = false,
    canvas = Color(0xFFE4E4E4),
    panel = Color(0xFFC6C6C6),
    panelPressed = Color(0xFFB4B4B4),
    bevelLight = Color(0xFFFFFFFF),
    bevelDark = Color(0xFF5E5E5E),
    outline = Color(0xFF1A1A1A),
    slot = Color(0xFF8B8B8B),
    text = Color(0xFF262626),
    textSecondary = Color(0xFF4C4C4C),
    textShadow = Color.Transparent,
    selection = Color(0xFFFFFFFF),
    grass = Color(0xFF4E9A2A),
    grassDark = Color(0xFF2F6B17),
    dirt = Color(0xFF8A5A34),
    dirtDark = Color(0xFF5F3D22),
    stone = Color(0xFF8E8E8E),
    diamond = Color(0xFF1E9C92),
    redstone = Color(0xFFC62828),
    gold = Color(0xFFC99A0E),
    xp = Color(0xFF6CC42A),
    xpDark = Color(0xFF2F6B10),
    xpLight = Color(0xFFB5F07A),
  )

object BlockyFonts {
  /** Pixelify Sans (SIL Open Font License 1.1), bundled as `res/font/pixelify_sans.ttf`. */
  @OptIn(ExperimentalTextApi::class)
  val Pixel: FontFamily =
    FontFamily(
      Font(
        resId = R.font.pixelify_sans,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
      ),
      Font(
        resId = R.font.pixelify_sans,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
      ),
      Font(
        resId = R.font.pixelify_sans,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
      ),
      Font(
        resId = R.font.pixelify_sans,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
      ),
    )
}

object BlockyMotion {
  /** One game tick. Blocky animations move in whole ticks instead of gliding. */
  const val TICK_MS = 50L

  /** Easing that advances in [steps] hard jumps, like a low-frame-rate sprite. */
  fun stepped(steps: Int): Easing {
    val count = steps.coerceAtLeast(1)
    return Easing { fraction -> (floor(fraction * count) / count).coerceIn(0f, 1f) }
  }

  /** An animation spec that takes [count] ticks and jumps once per tick. Use it in place of springs. */
  fun <T> ticks(count: Int = 2): FiniteAnimationSpec<T> =
    tween(durationMillis = (TICK_MS * count).toInt(), easing = stepped(count))
}

val LocalIsBlockyTheme = staticCompositionLocalOf { false }
val LocalBlockyTokens = staticCompositionLocalOf { BlockyDarkTokens }

val MaterialTheme.isBlockyTheme: Boolean
  @Composable @ReadOnlyComposable get() = LocalIsBlockyTheme.current

val MaterialTheme.blocky: BlockyTokens
  @Composable @ReadOnlyComposable get() = LocalBlockyTokens.current

fun blockyColorScheme(darkTheme: Boolean): ColorScheme {
  val t = if (darkTheme) BlockyDarkTokens else BlockyLightTokens
  return if (darkTheme) {
    darkColorScheme(
      primary = t.grass,
      onPrimary = Color(0xFF0E1A07),
      primaryContainer = Color(0xFF2F5A1B),
      onPrimaryContainer = Color(0xFFCDEFB5),
      inversePrimary = Color(0xFF3E7F22),
      secondary = Color(0xFFC8935F),
      onSecondary = Color(0xFF24150A),
      secondaryContainer = Color(0xFF4A3221),
      onSecondaryContainer = Color(0xFFF2D7BD),
      tertiary = t.diamond,
      onTertiary = Color(0xFF052523),
      tertiaryContainer = Color(0xFF134C47),
      onTertiaryContainer = Color(0xFFBFF6F1),
      background = t.canvas,
      onBackground = t.text,
      surface = t.canvas,
      onSurface = t.text,
      surfaceVariant = Color(0xFF34343A),
      onSurfaceVariant = t.textSecondary,
      surfaceTint = Color.Transparent,
      inverseSurface = Color(0xFFE6E6E6),
      inverseOnSurface = Color(0xFF1A1A1A),
      error = Color(0xFFFF5449),
      onError = Color(0xFF2A0000),
      errorContainer = Color(0xFF5C1212),
      onErrorContainer = Color(0xFFFFDAD6),
      outline = Color(0xFF5C5C66),
      outlineVariant = Color(0xFF3A3A41),
      scrim = Color.Black.copy(alpha = 0.7f),
      surfaceBright = Color(0xFF3A3A40),
      surfaceDim = Color(0xFF121214),
      surfaceContainerLowest = Color(0xFF111113),
      surfaceContainerLow = Color(0xFF1C1C20),
      surfaceContainer = Color(0xFF222226),
      surfaceContainerHigh = t.panel,
      surfaceContainerHighest = Color(0xFF38383E),
    )
  } else {
    lightColorScheme(
      primary = Color(0xFF2E7514),
      onPrimary = Color.White,
      primaryContainer = Color(0xFFA8DB86),
      onPrimaryContainer = Color(0xFF0F2E06),
      inversePrimary = Color(0xFF7CC34A),
      secondary = Color(0xFF7A5230),
      onSecondary = Color.White,
      secondaryContainer = Color(0xFFE5C7A5),
      onSecondaryContainer = Color(0xFF2E1D0E),
      tertiary = Color(0xFF127A72),
      onTertiary = Color.White,
      tertiaryContainer = Color(0xFFA6EDE6),
      onTertiaryContainer = Color(0xFF00312D),
      background = t.canvas,
      onBackground = t.text,
      surface = t.canvas,
      onSurface = t.text,
      surfaceVariant = Color(0xFFD0D0D0),
      onSurfaceVariant = t.textSecondary,
      surfaceTint = Color.Transparent,
      inverseSurface = Color(0xFF2E2E33),
      inverseOnSurface = Color(0xFFF0F0F0),
      error = Color(0xFFB3261E),
      onError = Color.White,
      errorContainer = Color(0xFFF9DEDC),
      onErrorContainer = Color(0xFF410E0B),
      outline = Color(0xFF6E6E6E),
      outlineVariant = Color(0xFFA9A9A9),
      scrim = Color.Black.copy(alpha = 0.45f),
      surfaceBright = Color(0xFFF2F2F2),
      surfaceDim = Color(0xFFCFCFCF),
      surfaceContainerLowest = Color(0xFFF3F3F3),
      surfaceContainerLow = Color(0xFFEBEBEB),
      surfaceContainer = Color(0xFFDADADA),
      surfaceContainerHigh = t.panel,
      surfaceContainerHighest = Color(0xFFBCBCBC),
    )
  }
}

/**
 * Pixel typography for every text style. In the dark variant headings, titles and labels get a hard
 * one-pixel drop shadow, the way text sits on a block-game menu.
 */
fun blockyTypography(darkTheme: Boolean, shadowOffsetPx: Float): Typography {
  val base = getTypography(BlockyFonts.Pixel, BlockyFonts.Pixel)
  if (!darkTheme) return base
  val shadow =
    Shadow(
      color = BlockyDarkTokens.textShadow,
      offset = Offset(shadowOffsetPx, shadowOffsetPx),
      blurRadius = 0f,
    )
  fun TextStyle.withShadow(): TextStyle = copy(shadow = shadow)
  return base.copy(
    displayLarge = base.displayLarge.withShadow(),
    displayMedium = base.displayMedium.withShadow(),
    displaySmall = base.displaySmall.withShadow(),
    headlineLarge = base.headlineLarge.withShadow(),
    headlineMedium = base.headlineMedium.withShadow(),
    headlineSmall = base.headlineSmall.withShadow(),
    titleLarge = base.titleLarge.withShadow(),
    titleMedium = base.titleMedium.withShadow(),
    titleSmall = base.titleSmall.withShadow(),
    labelLarge = base.labelLarge.withShadow(),
    labelMedium = base.labelMedium.withShadow(),
    labelSmall = base.labelSmall.withShadow(),
  )
}

/** Square corners with the corner pixel knocked out, like a pixel-art window. */
fun blockyShapes(): Shapes =
  Shapes(
    extraSmall = CutCornerShape(2.dp),
    small = CutCornerShape(2.dp),
    medium = CutCornerShape(3.dp),
    large = CutCornerShape(4.dp),
    extraLarge = CutCornerShape(4.dp),
  )
