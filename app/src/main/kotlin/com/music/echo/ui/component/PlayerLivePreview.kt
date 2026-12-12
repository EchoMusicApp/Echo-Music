package echo.music.iad1tya.ui.component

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.PlayerBackgroundStyle
import echo.music.iad1tya.constants.PlayerButtonsStyle
import echo.music.iad1tya.constants.SliderStyle
import echo.music.iad1tya.ui.theme.PlayerSliderColors
import kotlin.math.roundToInt

/** Parts of the player that can be tapped in [PlayerLivePreview] to jump to their setting. */
enum class PlayerPreviewPart {
  BACKGROUND,
  COVER,
  SLIDER,
  PLAY_BUTTON,
  SIDE_BUTTONS,
  LYRICS_BUTTON,
}

/**
 * Everything [PlayerLivePreview] needs to draw the player the way the current settings describe.
 */
data class PlayerPreviewState(
  val backgroundStyle: PlayerBackgroundStyle,
  val buttonStyle: PlayerButtonsStyle,
  val sliderStyle: SliderStyle,
  val isSquiggly: Boolean,
  val wavyPlayPause: Boolean,
  val thumbnailCornerRadius: Dp,
  val cropAlbumArt: Boolean,
  val hideThumbnail: Boolean,
  val showSeekButtons: Boolean,
  val fontFamily: FontFamily,
  /** The Apple Music inspired (legacy) player design, which draws plain transport icons. */
  val appleMusicInspired: Boolean = false,
)

/** Title of the Appearance switch that turns on the legacy player design. */
internal const val AppleMusicInspiredTitle = "Apple Music Inspired"

/**
 * Name of the setting that tapping [part] leads to, given the current [state]. Matches the titles
 * the Player style page uses to highlight its rows.
 */
@Composable
fun previewPartTargetName(part: PlayerPreviewPart, state: PlayerPreviewState): String =
  when (part) {
    PlayerPreviewPart.BACKGROUND -> stringResource(R.string.player_background_style)
    PlayerPreviewPart.COVER ->
      when {
        state.backgroundStyle == PlayerBackgroundStyle.APPLE_MUSIC ->
          stringResource(R.string.player_background_style)
        state.hideThumbnail -> stringResource(R.string.hide_player_thumbnail)
        else -> stringResource(R.string.thumbnail_corner_radius)
      }
    PlayerPreviewPart.SLIDER -> stringResource(R.string.player_slider_style)
    PlayerPreviewPart.PLAY_BUTTON ->
      if (state.appleMusicInspired) AppleMusicInspiredTitle
      else stringResource(R.string.wavy_play_pause)
    PlayerPreviewPart.SIDE_BUTTONS -> stringResource(R.string.player_buttons_style)
    PlayerPreviewPart.LYRICS_BUTTON -> stringResource(R.string.appearance_section_lyrics)
  }

// The preview is laid out like a 360 x 780 dp phone screen and then scaled down, so spacing and
// sizes below can be written the way they are in the real player.
private val DesignWidth = 360.dp
private val DesignHeight = 780.dp

/** Height a [PlayerLivePreview] takes up when drawn at [scale]. */
fun playerLivePreviewHeight(scale: Float): Dp = DesignHeight * scale

/**
 * A miniature of the full-screen player that follows the appearance settings. Every part that has a
 * setting can be tapped ([onPartClick]); [highlightedPart] gets a ring around it.
 */
@Composable
fun PlayerLivePreview(
  state: PlayerPreviewState,
  highlightedPart: PlayerPreviewPart?,
  onPartClick: (PlayerPreviewPart) -> Unit,
  scale: Float,
  modifier: Modifier = Modifier,
) {
  Layout(
    content = {
      PlayerPreviewContent(
        state = state,
        highlightedPart = highlightedPart,
        onPartClick = onPartClick,
      )
    },
    modifier = modifier.clipToBounds(),
  ) { measurables, _ ->
    val width = DesignWidth.roundToPx()
    val height = DesignHeight.roundToPx()
    val placeable = measurables.first().measure(Constraints.fixed(width, height))
    layout((width * scale).roundToInt(), (height * scale).roundToInt()) {
      placeable.placeWithLayer(0, 0) {
        scaleX = scale
        scaleY = scale
        transformOrigin = TransformOrigin(0f, 0f)
      }
    }
  }
}

/** The preview next to a short explanation, as pinned at the top of the Player style page. */
@Composable
fun PlayerLivePreviewCard(
  state: PlayerPreviewState,
  highlightedPart: PlayerPreviewPart?,
  onPartClick: (PlayerPreviewPart) -> Unit,
  scale: Float,
  activeSettingName: String?,
  onEnlarge: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(24.dp),
    colors =
      CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
      PlayerLivePreview(
        state = state,
        highlightedPart = highlightedPart,
        onPartClick = onPartClick,
        scale = scale,
        modifier = Modifier.clip(RoundedCornerShape(14.dp)),
      )
      Column(modifier = Modifier.weight(1f).height(playerLivePreviewHeight(scale))) {
        Text(
          text = stringResource(R.string.appearance_preview_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = stringResource(R.string.appearance_preview_hint),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (activeSettingName != null) {
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = activeSettingName,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(onClick = onEnlarge) {
          Text(text = stringResource(R.string.appearance_preview_enlarge))
        }
      }
    }
  }
}

/**
 * Makes a region of the preview tappable and rings it while it is [highlighted]. [name] is what a
 * screen reader calls the region and [target] the setting a tap jumps to.
 */
@Composable
private fun Modifier.previewPart(
  part: PlayerPreviewPart,
  highlighted: PlayerPreviewPart?,
  shape: Shape,
  onClick: (PlayerPreviewPart) -> Unit,
  name: String,
  target: String,
): Modifier {
  val interactionSource = remember { MutableInteractionSource() }
  val ring = MaterialTheme.colorScheme.primary
  val actionLabel = stringResource(R.string.preview_jump_to_setting, target)
  return this.semantics { contentDescription = name }
    .clickable(
      interactionSource = interactionSource,
      indication = null,
      onClickLabel = actionLabel,
      role = Role.Button,
      onClick = { onClick(part) },
    )
    .then(if (highlighted == part) Modifier.border(5.dp, ring, shape) else Modifier)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerPreviewContent(
  state: PlayerPreviewState,
  highlightedPart: PlayerPreviewPart?,
  onPartClick: (PlayerPreviewPart) -> Unit,
) {
  val colorScheme = MaterialTheme.colorScheme
  val isDark = colorScheme.surface.luminance() < 0.5f
  val targets = PlayerPreviewPart.entries.associateWith { previewPartTargetName(it, state) }
  val albumArtName = stringResource(R.string.appearance_group_album_art)
  // In the Apple Music style the artwork bleeds to the edges under a dark fade, so text is white.
  val bleed = state.backgroundStyle == PlayerBackgroundStyle.APPLE_MUSIC
  val onBackground = if (bleed) Color.White else colorScheme.onSurface
  val onBackgroundVariant =
    if (bleed) Color.White.copy(alpha = 0.85f) else colorScheme.onSurfaceVariant

  val sliderColors =
    PlayerSliderColors.getSliderColors(
      activeColor = colorScheme.primary,
      playerBackground = state.backgroundStyle,
      useDarkTheme = isDark,
    )

  val (playContainer, playContent) =
    when (state.buttonStyle) {
      PlayerButtonsStyle.DEFAULT ->
        if (isDark) Pair(Color.White, Color.Black)
        else Pair(colorScheme.primary, colorScheme.onPrimary)
      PlayerButtonsStyle.PRIMARY -> Pair(colorScheme.primary, colorScheme.onPrimary)
      PlayerButtonsStyle.TERTIARY -> Pair(colorScheme.tertiary, colorScheme.onTertiary)
    }
  val (sideContainer, sideContent) =
    when (state.buttonStyle) {
      PlayerButtonsStyle.DEFAULT ->
        Pair(
          Color.White.copy(alpha = 0.15f),
          if (isDark || bleed) Color.White else colorScheme.onSurface,
        )
      PlayerButtonsStyle.PRIMARY ->
        Pair(colorScheme.primaryContainer, colorScheme.onPrimaryContainer)
      PlayerButtonsStyle.TERTIARY ->
        Pair(colorScheme.tertiaryContainer, colorScheme.onTertiaryContainer)
    }

  val mainButtonSize = if (state.showSeekButtons) 58.dp else 88.dp
  val mainButtonShape: Shape = RoundedCornerShape(if (state.showSeekButtons) 18.dp else 26.dp)
  val playShape: Shape =
    if (state.wavyPlayPause) {
      remember { PreviewWavyShape(sides = 9, indent = 0.08f, rotationDegrees = 0f) }
    } else {
      mainButtonShape
    }
  val seekButtonShape = RoundedCornerShape(15.dp)

  val backgroundModifier =
    if (bleed) {
      Modifier.background(Color(0xFF16110F))
    } else {
      remember(state.backgroundStyle, colorScheme) {
        previewBackgroundModifier(state.backgroundStyle, colorScheme)
      }
    }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .then(backgroundModifier)
        .previewPart(
          PlayerPreviewPart.BACKGROUND,
          highlightedPart,
          RoundedCornerShape(0.dp),
          onPartClick,
          name = targets.getValue(PlayerPreviewPart.BACKGROUND),
          target = targets.getValue(PlayerPreviewPart.BACKGROUND),
        )
  ) {
    if (bleed) {
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(540.dp)
            .previewPart(
              PlayerPreviewPart.COVER,
              highlightedPart,
              RoundedCornerShape(0.dp),
              onPartClick,
              name = albumArtName,
              target = targets.getValue(PlayerPreviewPart.COVER),
            )
      ) {
        Image(
          painter = painterResource(R.drawable.preview_artwork),
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        Box(
          modifier =
            Modifier.fillMaxSize()
              .background(
                Brush.verticalGradient(
                  colors = listOf(Color.Transparent, Color.Transparent, Color(0xFF16110F))
                )
              )
        )
      }
    }

    Column(
      modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Spacer(modifier = Modifier.height(48.dp))

      // Song / Video switch
      Row(
        modifier =
          Modifier.clip(CircleShape)
            .border(1.dp, onBackground.copy(alpha = 0.25f), CircleShape)
            .padding(4.dp)
      ) {
        PreviewModeSegment(
          selected = true,
          icon = R.drawable.music_note,
          label = "Song",
          color = onBackground,
          fontFamily = state.fontFamily,
        )
        PreviewModeSegment(
          selected = false,
          icon = R.drawable.ic_smart_display,
          label = "Video",
          color = onBackground,
          fontFamily = state.fontFamily,
        )
      }

      if (!bleed) {
        Spacer(modifier = Modifier.height(24.dp))
        val coverShape = RoundedCornerShape(state.thumbnailCornerRadius)
        Box(
          modifier =
            Modifier.size(312.dp)
              .clip(coverShape)
              .background(colorScheme.surfaceVariant)
              .previewPart(
                PlayerPreviewPart.COVER,
                highlightedPart,
                coverShape,
                onPartClick,
                name = albumArtName,
                target = targets.getValue(PlayerPreviewPart.COVER),
              ),
          contentAlignment = Alignment.Center,
        ) {
          if (state.hideThumbnail) {
            // The same placeholder the player shows in place of a hidden thumbnail.
            Icon(
              painter = painterResource(R.drawable.ic_launcher_nobg),
              contentDescription = null,
              tint = onBackground.copy(alpha = 0.7f),
              modifier = Modifier.size(120.dp),
            )
          } else {
            Image(
              painter = painterResource(R.drawable.preview_artwork),
              contentDescription = null,
              contentScale = if (state.cropAlbumArt) ContentScale.Crop else ContentScale.Fit,
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
      }

      Spacer(modifier = Modifier.weight(1f))

      // Title, artist and quick actions
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = stringResource(R.string.preview_song_title),
            fontFamily = state.fontFamily,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = onBackground,
          )
          Text(
            text = stringResource(R.string.preview_song_artist),
            fontFamily = state.fontFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = onBackgroundVariant,
          )
        }
        Spacer(modifier = Modifier.width(10.dp))
        val actionContainer = if (bleed) Color.White else colorScheme.onSurface.copy(alpha = 0.14f)
        val actionContent = if (bleed) Color.Black else colorScheme.onSurface
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          PreviewActionButton(
            R.drawable.download,
            actionContainer,
            actionContent,
            RoundedCornerShape(
              topStart = 20.dp,
              bottomStart = 20.dp,
              topEnd = 5.dp,
              bottomEnd = 5.dp,
            ),
          )
          PreviewActionButton(
            R.drawable.thumb_down,
            actionContainer,
            actionContent,
            RoundedCornerShape(5.dp),
          )
          PreviewActionButton(
            R.drawable.favorite_border,
            actionContainer,
            actionContent,
            RoundedCornerShape(
              topStart = 5.dp,
              bottomStart = 5.dp,
              topEnd = 20.dp,
              bottomEnd = 20.dp,
            ),
          )
        }
      }

      Spacer(modifier = Modifier.height(16.dp))

      // Seek bar
      Box(modifier = Modifier.fillMaxWidth().height(28.dp), contentAlignment = Alignment.Center) {
        when {
          state.sliderStyle == SliderStyle.WAVY && state.isSquiggly ->
            SquigglySlider(
              value = 0.27f,
              onValueChange = {},
              valueRange = 0f..1f,
              colors = sliderColors,
              isPlaying = false,
              enabled = false,
              modifier = Modifier.fillMaxWidth().height(28.dp),
            )
          state.sliderStyle == SliderStyle.WAVY ->
            WavySlider(
              value = 0.27f,
              onValueChange = {},
              valueRange = 0f..1f,
              colors = sliderColors,
              isPlaying = false,
              enabled = false,
              modifier = Modifier.fillMaxWidth().height(28.dp),
            )
          state.sliderStyle == SliderStyle.SLIM ->
            Slider(
              value = 0.27f,
              onValueChange = {},
              valueRange = 0f..1f,
              thumb = { Spacer(modifier = Modifier.size(0.dp)) },
              track = { sliderState ->
                PlayerSliderTrack(
                  sliderState = sliderState,
                  colors = sliderColors,
                  trackHeight = 4.dp,
                )
              },
              colors = sliderColors,
              enabled = false,
              modifier = Modifier.fillMaxWidth().height(28.dp),
            )
          else ->
            Slider(
              value = 0.27f,
              onValueChange = {},
              valueRange = 0f..1f,
              colors = sliderColors,
              enabled = false,
              modifier = Modifier.fillMaxWidth().height(28.dp),
            )
        }
        // A transparent layer on top, so the disabled slider can still be tapped.
        Box(
          modifier =
            Modifier.matchParentSize()
              .previewPart(
                PlayerPreviewPart.SLIDER,
                highlightedPart,
                RoundedCornerShape(10.dp),
                onPartClick,
                name = targets.getValue(PlayerPreviewPart.SLIDER),
                target = targets.getValue(PlayerPreviewPart.SLIDER),
              )
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "0:48",
          fontFamily = state.fontFamily,
          fontSize = 13.sp,
          fontWeight = FontWeight.SemiBold,
          color = onBackground,
        )
        Text(
          text = "2:54",
          fontFamily = state.fontFamily,
          fontSize = 13.sp,
          fontWeight = FontWeight.SemiBold,
          color = onBackground,
        )
      }

      Spacer(modifier = Modifier.height(22.dp))

      // Transport controls
      if (state.appleMusicInspired) {
        // The Apple Music inspired (legacy) player draws plain icons without button containers.
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            PreviewPlainControl(
              icon = R.drawable.apple_skip_previous,
              size = 48.dp,
              iconSize = 48.dp,
              tint = onBackground,
              part = PlayerPreviewPart.SIDE_BUTTONS,
              highlightedPart = highlightedPart,
              onPartClick = onPartClick,
              name = stringResource(R.string.previous),
              target = targets.getValue(PlayerPreviewPart.SIDE_BUTTONS),
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          PreviewPlainControl(
            icon = R.drawable.play_applemusic,
            size = 100.dp,
            iconSize = 72.dp,
            tint = onBackground,
            part = PlayerPreviewPart.PLAY_BUTTON,
            highlightedPart = highlightedPart,
            onPartClick = onPartClick,
            name = stringResource(R.string.play),
            target = targets.getValue(PlayerPreviewPart.PLAY_BUTTON),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            PreviewPlainControl(
              icon = R.drawable.apple_skip_next,
              size = 48.dp,
              iconSize = 48.dp,
              tint = onBackground,
              part = PlayerPreviewPart.SIDE_BUTTONS,
              highlightedPart = highlightedPart,
              onPartClick = onPartClick,
              name = stringResource(R.string.next),
              target = targets.getValue(PlayerPreviewPart.SIDE_BUTTONS),
            )
          }
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement =
            if (state.showSeekButtons) Arrangement.SpaceEvenly else Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          PreviewControlButton(
            icon = R.drawable.skip_previous,
            size = mainButtonSize,
            iconSize = if (state.showSeekButtons) 28.dp else 36.dp,
            shape = mainButtonShape,
            container = sideContainer,
            content = sideContent,
            part = PlayerPreviewPart.SIDE_BUTTONS,
            name = stringResource(R.string.previous),
            target = targets.getValue(PlayerPreviewPart.SIDE_BUTTONS),
            highlightedPart = highlightedPart,
            onPartClick = onPartClick,
          )
          if (state.showSeekButtons) {
            PreviewControlButton(
              icon = R.drawable.ic_replay_10,
              size = 48.dp,
              iconSize = 24.dp,
              shape = seekButtonShape,
              container = sideContainer,
              content = sideContent,
              part = PlayerPreviewPart.SIDE_BUTTONS,
              name = stringResource(R.string.seek_back_ten_seconds),
              target = targets.getValue(PlayerPreviewPart.SIDE_BUTTONS),
              highlightedPart = highlightedPart,
              onPartClick = onPartClick,
            )
          } else {
            Spacer(modifier = Modifier.width(16.dp))
          }
          PreviewControlButton(
            icon = R.drawable.play,
            size = mainButtonSize,
            iconSize = if (state.showSeekButtons) 30.dp else 38.dp,
            shape = playShape,
            container = playContainer,
            content = playContent,
            part = PlayerPreviewPart.PLAY_BUTTON,
            name = stringResource(R.string.play),
            target = targets.getValue(PlayerPreviewPart.PLAY_BUTTON),
            highlightedPart = highlightedPart,
            onPartClick = onPartClick,
          )
          if (state.showSeekButtons) {
            PreviewControlButton(
              icon = R.drawable.ic_forward_10,
              size = 48.dp,
              iconSize = 24.dp,
              shape = seekButtonShape,
              container = sideContainer,
              content = sideContent,
              part = PlayerPreviewPart.SIDE_BUTTONS,
              name = stringResource(R.string.seek_forward_ten_seconds),
              target = targets.getValue(PlayerPreviewPart.SIDE_BUTTONS),
              highlightedPart = highlightedPart,
              onPartClick = onPartClick,
            )
          } else {
            Spacer(modifier = Modifier.width(16.dp))
          }
          PreviewControlButton(
            icon = R.drawable.skip_next,
            size = mainButtonSize,
            iconSize = if (state.showSeekButtons) 28.dp else 36.dp,
            shape = mainButtonShape,
            container = sideContainer,
            content = sideContent,
            part = PlayerPreviewPart.SIDE_BUTTONS,
            name = stringResource(R.string.next),
            target = targets.getValue(PlayerPreviewPart.SIDE_BUTTONS),
            highlightedPart = highlightedPart,
            onPartClick = onPartClick,
          )
        }
      }

      Spacer(modifier = Modifier.height(30.dp))

      // Bottom action row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val outline = onBackground.copy(alpha = 0.45f)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          PreviewOutlinedButton(
            R.drawable.queue_music,
            outline,
            onBackground,
            RoundedCornerShape(
              topStart = 20.dp,
              bottomStart = 20.dp,
              topEnd = 5.dp,
              bottomEnd = 5.dp,
            ),
          )
          PreviewOutlinedButton(R.drawable.bedtime, outline, onBackground, RoundedCornerShape(5.dp))
          PreviewOutlinedButton(
            R.drawable.lyrics,
            outline,
            onBackground,
            RoundedCornerShape(5.dp),
            modifier =
              Modifier.previewPart(
                PlayerPreviewPart.LYRICS_BUTTON,
                highlightedPart,
                RoundedCornerShape(5.dp),
                onPartClick,
                name = stringResource(R.string.lyrics),
                target = targets.getValue(PlayerPreviewPart.LYRICS_BUTTON),
              ),
          )
          PreviewOutlinedButton(R.drawable.shuffle, outline, onBackground, RoundedCornerShape(5.dp))
          PreviewOutlinedButton(
            R.drawable.repeat,
            outline,
            onBackground,
            RoundedCornerShape(
              topStart = 5.dp,
              bottomStart = 5.dp,
              topEnd = 20.dp,
              bottomEnd = 20.dp,
            ),
          )
        }
        Box(
          modifier =
            Modifier.size(42.dp)
              .clip(CircleShape)
              .background(if (bleed) Color.White else colorScheme.onSurface),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            painter = painterResource(R.drawable.more_vert),
            contentDescription = null,
            tint = if (bleed) Color.Black else colorScheme.surface,
            modifier = Modifier.size(22.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(36.dp))
    }
  }
}

@Composable
private fun PreviewModeSegment(
  selected: Boolean,
  icon: Int,
  label: String,
  color: Color,
  fontFamily: FontFamily,
) {
  Row(
    modifier =
      Modifier.clip(CircleShape)
        .then(if (selected) Modifier.background(color.copy(alpha = 0.2f)) else Modifier)
        .padding(horizontal = 18.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      painter = painterResource(icon),
      contentDescription = null,
      tint = color,
      modifier = Modifier.size(18.dp),
    )
    Spacer(modifier = Modifier.width(6.dp))
    Text(
      text = label,
      fontFamily = fontFamily,
      fontSize = 16.sp,
      fontWeight = FontWeight.Bold,
      color = color,
    )
  }
}

@Composable
private fun PreviewActionButton(icon: Int, container: Color, content: Color, shape: Shape) {
  Box(
    modifier = Modifier.size(width = 40.dp, height = 40.dp).clip(shape).background(container),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painter = painterResource(icon),
      contentDescription = null,
      tint = content,
      modifier = Modifier.size(20.dp),
    )
  }
}

@Composable
private fun PreviewOutlinedButton(
  icon: Int,
  outline: Color,
  content: Color,
  shape: Shape,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier =
      modifier.size(width = 40.dp, height = 40.dp).clip(shape).border(1.dp, outline, shape),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painter = painterResource(icon),
      contentDescription = null,
      tint = content,
      modifier = Modifier.size(20.dp),
    )
  }
}

@Composable
private fun PreviewControlButton(
  icon: Int,
  size: Dp,
  iconSize: Dp,
  shape: Shape,
  container: Color,
  content: Color,
  part: PlayerPreviewPart,
  highlightedPart: PlayerPreviewPart?,
  onPartClick: (PlayerPreviewPart) -> Unit,
  name: String,
  target: String,
) {
  Box(
    modifier =
      Modifier.size(size)
        .clip(shape)
        .background(container)
        .previewPart(part, highlightedPart, shape, onPartClick, name = name, target = target),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painter = painterResource(icon),
      contentDescription = null,
      tint = content,
      modifier = Modifier.size(iconSize),
    )
  }
}

/** A transport icon without a container, as drawn by the legacy player design. */
@Composable
private fun PreviewPlainControl(
  icon: Int,
  size: Dp,
  iconSize: Dp,
  tint: Color,
  part: PlayerPreviewPart,
  highlightedPart: PlayerPreviewPart?,
  onPartClick: (PlayerPreviewPart) -> Unit,
  name: String,
  target: String,
) {
  val shape = RoundedCornerShape(percent = 50)
  Box(
    modifier =
      Modifier.size(size)
        .clip(shape)
        .previewPart(part, highlightedPart, shape, onPartClick, name = name, target = target),
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      painter = painterResource(icon),
      contentDescription = null,
      tint = tint,
      modifier = Modifier.size(iconSize),
    )
  }
}
