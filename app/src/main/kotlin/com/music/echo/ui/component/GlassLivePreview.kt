package echo.music.iad1tya.ui.component

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.R
import echo.music.iad1tya.ui.component.backdrop.backdrops.layerBackdrop
import echo.music.iad1tya.ui.component.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.delay

/** The parts of the app that the Liquid Glass settings affect and the preview can show. */
enum class GlassPreviewPart {
  MINI_PLAYER,
  NAV_BAR,
}

/** Height of the glass stage drawn by [GlassLivePreview]. */
val GlassPreviewStageHeight: Dp = 200.dp

/** Height reserved for the one or two line caption under the stage in [GlassLivePreviewCard]. */
val GlassPreviewCaptionHeight: Dp = 34.dp

private val GlassPreviewShape = RoundedCornerShape(percent = 50)

private val GlassPreviewTileGradients =
  listOf(
    listOf(Color(0xFFFF5F6D), Color(0xFFFFC371)),
    listOf(Color(0xFF36D1DC), Color(0xFF5B86E5)),
    listOf(Color(0xFFB24592), Color(0xFFF15F79)),
    listOf(Color(0xFF11998E), Color(0xFF38EF7D)),
    listOf(Color(0xFFFDC830), Color(0xFFF37335)),
    listOf(Color(0xFF8E2DE2), Color(0xFF4A00E0)),
  )

/**
 * The glass preview with a short caption under it, as pinned at the top of the Liquid Glass page.
 *
 * [activeSettingName] is the setting the user last jumped to by tapping the preview.
 */
@Composable
fun GlassLivePreviewCard(
  config: GlassEffectConfig,
  floatingNavBar: Boolean,
  collapseNavBar: Boolean,
  highlightedPart: GlassPreviewPart?,
  onPartClick: (GlassPreviewPart) -> Unit,
  activeSettingName: String?,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth()) {
    GlassLivePreview(
      config = config,
      floatingNavBar = floatingNavBar,
      collapseNavBar = collapseNavBar,
      highlightedPart = highlightedPart,
      onPartClick = onPartClick,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Box(
      modifier = Modifier.fillMaxWidth().height(GlassPreviewCaptionHeight),
      contentAlignment = Alignment.CenterStart,
    ) {
      val unsupported = !isGlassSupported()
      val off = !config.globalEnabled
      val text =
        when {
          unsupported -> stringResource(R.string.glass_preview_unsupported)
          off -> stringResource(R.string.glass_preview_off)
          activeSettingName != null -> activeSettingName
          else -> stringResource(R.string.glass_preview_hint)
        }
      val highlightedText = !unsupported && !off && activeSettingName != null
      Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color =
          if (highlightedText) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 8.dp),
      )
    }
  }
}

/**
 * A miniature of the app's bottom area (mini player and navigation bar) drawn with the real
 * [liquidGlass] modifier over colourful content, so every Liquid Glass setting is visible as it is
 * changed. With the navigation bar set to collapse on scroll the preview plays the scroll by
 * itself.
 */
@Composable
fun GlassLivePreview(
  config: GlassEffectConfig,
  floatingNavBar: Boolean,
  collapseNavBar: Boolean,
  highlightedPart: GlassPreviewPart?,
  onPartClick: (GlassPreviewPart) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colorScheme = MaterialTheme.colorScheme
  val baseBackground = colorScheme.surface
  val backdrop = rememberLayerBackdrop {
    drawRect(baseBackground)
    drawContent()
  }

  val glassSupported = isGlassSupported()
  val miniPlayerGlass = glassSupported && config.isEnabledFor(GlassComponent.MINI_PLAYER)
  val navBarGlass = glassSupported && config.isEnabledFor(GlassComponent.NAV_BAR)

  val adaptiveContentColor =
    if (colorScheme.surface.luminance() > 0.5f) Color.Black else Color.White
  val glassContentColor =
    if (config.textColor.isSpecified) config.textColor else adaptiveContentColor
  val flatContentColor = colorScheme.onSurface

  val navBarName = stringResource(R.string.liquid_glass_nav_bar)

  val canCollapse = collapseNavBar && !floatingNavBar
  var scrolled by remember { mutableStateOf(false) }
  LaunchedEffect(canCollapse) {
    scrolled = false
    while (canCollapse) {
      delay(2400)
      scrolled = !scrolled
    }
  }

  val stageShape = RoundedCornerShape(24.dp)
  CompositionLocalProvider(LocalAppBackdrop provides backdrop) {
    Box(
      modifier =
        modifier
          .fillMaxWidth()
          .height(GlassPreviewStageHeight)
          .clip(stageShape)
          .border(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f), stageShape)
    ) {
      Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
        GlassPreviewBackdropContent()
      }

      Crossfade(
        targetState = scrolled && canCollapse,
        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        label = "glassPreviewScroll",
      ) { collapsed ->
        Column(
          modifier = Modifier.fillMaxWidth().padding(10.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (collapsed) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              GlassPreviewRoundButton(
                iconRes = R.drawable.home_filled,
                glass = navBarGlass,
                config = config,
                contentColor = if (navBarGlass) glassContentColor else flatContentColor,
                highlighted = highlightedPart == GlassPreviewPart.NAV_BAR,
                onClick = { onPartClick(GlassPreviewPart.NAV_BAR) },
                name = navBarName,
              )
              GlassPreviewMiniPlayer(
                glass = miniPlayerGlass,
                config = config,
                contentColor = if (miniPlayerGlass) glassContentColor else flatContentColor,
                highlighted = highlightedPart == GlassPreviewPart.MINI_PLAYER,
                onClick = { onPartClick(GlassPreviewPart.MINI_PLAYER) },
                modifier = Modifier.weight(1f),
              )
            }
          } else {
            GlassPreviewMiniPlayer(
              glass = miniPlayerGlass,
              config = config,
              contentColor = if (miniPlayerGlass) glassContentColor else flatContentColor,
              highlighted = highlightedPart == GlassPreviewPart.MINI_PLAYER,
              onClick = { onPartClick(GlassPreviewPart.MINI_PLAYER) },
              modifier = Modifier.fillMaxWidth(),
            )
            GlassPreviewNavBar(
              glass = navBarGlass,
              config = config,
              contentColor = if (navBarGlass) glassContentColor else flatContentColor,
              floating = floatingNavBar,
              highlighted = highlightedPart == GlassPreviewPart.NAV_BAR,
              onClick = { onPartClick(GlassPreviewPart.NAV_BAR) },
            )
          }
        }
      }
    }
  }
}

/** Colourful tiles that scroll "behind" the glass, so blur, vibrancy and refraction show up. */
@Composable
private fun GlassPreviewBackdropContent() {
  val tileShape = RoundedCornerShape(14.dp)
  Column(
    modifier = Modifier.fillMaxSize().padding(10.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    repeat(3) { row ->
      Row(
        modifier = Modifier.fillMaxWidth().height(60.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        repeat(3) { column ->
          val index = row * 3 + column
          if (index == 0 || index == 5) {
            Image(
              painter = painterResource(R.drawable.preview_artwork),
              contentDescription = null,
              contentScale = ContentScale.Crop,
              modifier = Modifier.weight(1f).fillMaxHeight().clip(tileShape),
            )
          } else {
            Box(
              modifier =
                Modifier.weight(1f)
                  .fillMaxHeight()
                  .clip(tileShape)
                  .background(
                    Brush.linearGradient(
                      GlassPreviewTileGradients[index % GlassPreviewTileGradients.size]
                    )
                  )
            )
          }
        }
      }
    }
  }
}

@Composable
private fun GlassPreviewMiniPlayer(
  glass: Boolean,
  config: GlassEffectConfig,
  contentColor: Color,
  highlighted: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .height(52.dp)
        .glassSurface(glass, config, GlassPreviewShape)
        .previewPartRing(highlighted, GlassPreviewShape)
        .previewPartClick(
          GlassPreviewShape,
          stringResource(R.string.liquid_glass_mini_player),
          onClick,
        )
        .padding(start = 8.dp, end = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Image(
      painter = painterResource(R.drawable.preview_artwork),
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier = Modifier.size(36.dp).clip(CircleShape),
    )
    Spacer(modifier = Modifier.width(10.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = stringResource(R.string.preview_song_title),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = contentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = stringResource(R.string.preview_song_artist),
        style = MaterialTheme.typography.bodySmall,
        color = contentColor.copy(alpha = 0.7f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Icon(
      painter = painterResource(R.drawable.pause),
      contentDescription = null,
      tint = contentColor,
      modifier = Modifier.size(26.dp),
    )
    Spacer(modifier = Modifier.width(10.dp))
    Icon(
      painter = painterResource(R.drawable.skip_next),
      contentDescription = null,
      tint = contentColor,
      modifier = Modifier.size(26.dp),
    )
  }
}

@Composable
private fun GlassPreviewNavBar(
  glass: Boolean,
  config: GlassEffectConfig,
  contentColor: Color,
  floating: Boolean,
  highlighted: Boolean,
  onClick: () -> Unit,
) {
  val home = stringResource(R.string.home)
  val podcast = stringResource(R.string.podcast)
  val library = stringResource(R.string.filter_library)
  val search = stringResource(R.string.search)
  val navBarName = stringResource(R.string.liquid_glass_nav_bar)

  if (floating) {
    // The floating bar is a tab pill with the search button split off beside it.
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        modifier =
          Modifier.weight(1f)
            .height(56.dp)
            .glassSurface(glass, config, GlassPreviewShape)
            .previewPartRing(highlighted, GlassPreviewShape)
            .previewPartClick(GlassPreviewShape, navBarName, onClick)
            .padding(horizontal = 6.dp, vertical = 5.dp)
      ) {
        GlassPreviewNavItem(R.drawable.home_filled, home, true, contentColor, Modifier.weight(1f))
        GlassPreviewNavItem(R.drawable.radio, podcast, false, contentColor, Modifier.weight(1f))
        GlassPreviewNavItem(
          R.drawable.library_music_outlined,
          library,
          false,
          contentColor,
          Modifier.weight(1f),
        )
      }
      GlassPreviewRoundButton(
        iconRes = R.drawable.search,
        glass = glass,
        config = config,
        contentColor = contentColor,
        highlighted = highlighted,
        onClick = onClick,
        name = navBarName,
        size = 56.dp,
      )
    }
  } else {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .height(56.dp)
          .glassSurface(glass, config, GlassPreviewShape)
          .previewPartRing(highlighted, GlassPreviewShape)
          .previewPartClick(GlassPreviewShape, navBarName, onClick)
          .padding(horizontal = 6.dp, vertical = 5.dp)
    ) {
      GlassPreviewNavItem(R.drawable.home_filled, home, true, contentColor, Modifier.weight(1f))
      GlassPreviewNavItem(R.drawable.radio, podcast, false, contentColor, Modifier.weight(1f))
      GlassPreviewNavItem(
        R.drawable.library_music_outlined,
        library,
        false,
        contentColor,
        Modifier.weight(1f),
      )
      GlassPreviewNavItem(R.drawable.search, search, false, contentColor, Modifier.weight(1f))
    }
  }
}

@Composable
private fun GlassPreviewNavItem(
  iconRes: Int,
  label: String,
  selected: Boolean,
  contentColor: Color,
  modifier: Modifier = Modifier,
) {
  val color = if (selected) contentColor else contentColor.copy(alpha = 0.65f)
  Column(
    modifier =
      modifier
        .fillMaxHeight()
        .then(
          if (selected) {
            Modifier.clip(GlassPreviewShape).background(contentColor.copy(alpha = 0.14f))
          } else {
            Modifier
          }
        ),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Icon(
      painter = painterResource(iconRes),
      contentDescription = null,
      tint = color,
      modifier = Modifier.size(22.dp),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = color,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun GlassPreviewRoundButton(
  iconRes: Int,
  glass: Boolean,
  config: GlassEffectConfig,
  contentColor: Color,
  highlighted: Boolean,
  onClick: () -> Unit,
  name: String,
  size: Dp = 52.dp,
) {
  Box(
    modifier =
      Modifier.size(size)
        .glassSurface(glass, config, GlassPreviewShape)
        .previewPartRing(highlighted, GlassPreviewShape)
        .previewPartClick(GlassPreviewShape, name, onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painter = painterResource(iconRes),
      contentDescription = null,
      tint = contentColor,
      modifier = Modifier.size(24.dp),
    )
  }
}

/** Real liquid glass when [glass] is on, otherwise the plain surface the app falls back to. */
@Composable
private fun Modifier.glassSurface(
  glass: Boolean,
  config: GlassEffectConfig,
  shape: RoundedCornerShape,
): Modifier =
  if (glass) {
    this.liquidGlass(config = config, shape = shape)
  } else {
    this.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
  }

@Composable
private fun Modifier.previewPartRing(highlighted: Boolean, shape: Shape): Modifier =
  if (highlighted) {
    this.border(3.dp, MaterialTheme.colorScheme.primary, shape)
  } else {
    this
  }

@Composable
private fun Modifier.previewPartClick(shape: Shape, name: String, onClick: () -> Unit): Modifier {
  val interactionSource = remember { MutableInteractionSource() }
  val actionLabel = stringResource(R.string.preview_jump_to_setting, name)
  return this.clip(shape)
    .semantics { contentDescription = name }
    .clickable(
      interactionSource = interactionSource,
      indication = null,
      onClickLabel = actionLabel,
      role = Role.Button,
      onClick = onClick,
    )
}
