package echo.music.iad1tya.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.*
import echo.music.iad1tya.constants.LiquidGlassBlurRadiusKey
import echo.music.iad1tya.constants.LiquidGlassChromaticAberrationKey
import echo.music.iad1tya.constants.LiquidGlassDepthEffectKey
import echo.music.iad1tya.constants.LiquidGlassGlobalEnabledKey
import echo.music.iad1tya.constants.LiquidGlassLensAmountKey
import echo.music.iad1tya.constants.LiquidGlassLensHeightKey
import echo.music.iad1tya.constants.LiquidGlassMiniPlayerEnabledKey
import echo.music.iad1tya.constants.LiquidGlassNavBarEnabledKey
import echo.music.iad1tya.constants.LiquidGlassPlayerEnabledKey
import echo.music.iad1tya.constants.LiquidGlassSurfaceOpacityKey
import echo.music.iad1tya.constants.LiquidGlassSurfaceTintColorKey
import echo.music.iad1tya.constants.LiquidGlassTextColorKey
import echo.music.iad1tya.constants.LiquidGlassVibrancyKey
import echo.music.iad1tya.constants.UseFloatingNavBarKey
import echo.music.iad1tya.ui.component.ColorPickerDialog
import echo.music.iad1tya.ui.component.DefaultDialog
import echo.music.iad1tya.ui.component.GlassEffectConfig
import echo.music.iad1tya.ui.component.GlassLivePreviewCard
import echo.music.iad1tya.ui.component.GlassPreviewCaptionHeight
import echo.music.iad1tya.ui.component.GlassPreviewPart
import echo.music.iad1tya.ui.component.GlassPreviewStageHeight
import echo.music.iad1tya.ui.component.IconButton as AppIconButton
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.ui.utils.LocalHighlightRequest
import echo.music.iad1tya.ui.utils.LocalHighlightVisibleTop
import echo.music.iad1tya.ui.utils.backToMain
import echo.music.iad1tya.utils.rememberPreference
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassEffectSettings(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
) {
  val (globalEnabled, onGlobalEnabledChange) =
    rememberPreference(LiquidGlassGlobalEnabledKey, defaultValue = false)
  val (vibrancy, onVibrancyChange) = rememberPreference(LiquidGlassVibrancyKey, defaultValue = 1f)
  val (blurRadius, onBlurRadiusChange) =
    rememberPreference(LiquidGlassBlurRadiusKey, defaultValue = 8f)
  val (lensHeight, onLensHeightChange) =
    rememberPreference(LiquidGlassLensHeightKey, defaultValue = 0.5f)
  val (lensAmount, onLensAmountChange) =
    rememberPreference(LiquidGlassLensAmountKey, defaultValue = 0.5f)
  val (chromaticAberration, onChromaticAberrationChange) =
    rememberPreference(LiquidGlassChromaticAberrationKey, defaultValue = true)
  val (depthEffect, onDepthEffectChange) =
    rememberPreference(LiquidGlassDepthEffectKey, defaultValue = true)
  // 0 marks the theme-adaptive default tint (see MainActivity); the picker then
  // shows the color the current theme resolves to.
  val (surfaceTintColorInt, onSurfaceTintColorChange) =
    rememberPreference(LiquidGlassSurfaceTintColorKey, defaultValue = 0)
  val adaptiveTintColor =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
      Color(0xFFFAFAFA)
    } else {
      Color(0xFF121212)
    }
  val surfaceTintColor =
    if (surfaceTintColorInt == 0) {
      adaptiveTintColor
    } else {
      Color(surfaceTintColorInt)
    }
  val (surfaceOpacity, onSurfaceOpacityChange) =
    rememberPreference(LiquidGlassSurfaceOpacityKey, defaultValue = 0.4f)
  val (textColorInt, onTextColorChange) =
    rememberPreference(LiquidGlassTextColorKey, defaultValue = 0)
  val adaptiveTextColor =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
      Color.Black
    } else {
      Color.White
    }
  val textColor = if (textColorInt == 0) adaptiveTextColor else Color(textColorInt)
  val (playerEnabled, onPlayerEnabledChange) =
    rememberPreference(LiquidGlassPlayerEnabledKey, defaultValue = true)
  val (miniPlayerEnabled, onMiniPlayerEnabledChange) =
    rememberPreference(LiquidGlassMiniPlayerEnabledKey, defaultValue = true)
  val (navBarEnabled, onNavBarEnabledChange) =
    rememberPreference(LiquidGlassNavBarEnabledKey, defaultValue = true)
  val (useFloatingNavBar, onUseFloatingNavBarChange) =
    rememberPreference(UseFloatingNavBarKey, defaultValue = false)
  val (collapseNavBarOnScroll, onCollapseNavBarOnScrollChange) =
    rememberPreference(CollapseNavBarOnScrollKey, defaultValue = true)

  var showSurfaceTintDialog by rememberSaveable { mutableStateOf(false) }
  var showTextColorDialog by rememberSaveable { mutableStateOf(false) }

  // While a slider is being dragged its value only lives here, so the preview follows the
  // finger without waiting for the preference to be written back.
  var vibrancyDraft by remember { mutableStateOf<Float?>(null) }
  var blurRadiusDraft by remember { mutableStateOf<Float?>(null) }
  var lensHeightDraft by remember { mutableStateOf<Float?>(null) }
  var lensAmountDraft by remember { mutableStateOf<Float?>(null) }
  var surfaceOpacityDraft by remember { mutableStateOf<Float?>(null) }

  val previewConfig =
    GlassEffectConfig(
      globalEnabled = globalEnabled,
      vibrancy = vibrancyDraft ?: vibrancy,
      blurRadius = blurRadiusDraft ?: blurRadius,
      lensHeight = lensHeightDraft ?: lensHeight,
      lensAmount = lensAmountDraft ?: lensAmount,
      chromaticAberration = chromaticAberration,
      depthEffect = depthEffect,
      surfaceTintColor = if (surfaceTintColorInt == 0) Color.Unspecified else Color(surfaceTintColorInt),
      surfaceOpacity = surfaceOpacityDraft ?: surfaceOpacity,
      textColor = if (textColorInt == 0) Color.Unspecified else Color(textColorInt),
      playerEnabled = playerEnabled,
      miniPlayerEnabled = miniPlayerEnabled,
      navBarEnabled = navBarEnabled,
    )

  val scrollState = rememberScrollState()
  var tappedPart by remember { mutableStateOf<GlassPreviewPart?>(null) }
  // Bumped on every tap so tapping the same part again restarts the timer and re-scrolls.
  var previewTapRequest by remember { mutableIntStateOf(0) }
  LaunchedEffect(previewTapRequest) {
    if (tappedPart != null) {
      delay(3500)
      tappedPart = null
    }
  }
  val miniPlayerName = stringResource(R.string.liquid_glass_mini_player)
  val navBarName = stringResource(R.string.liquid_glass_nav_bar)
  val activeSettingName =
    when (tappedPart) {
      GlassPreviewPart.MINI_PLAYER -> miniPlayerName
      GlassPreviewPart.NAV_BAR -> navBarName
      null -> null
    }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    val topInset =
      with(density) { LocalPlayerAwareWindowInsets.current.getTop(density).toDp() }
    val previewBlockHeight =
      GlassPreviewStageHeight + GlassPreviewCaptionHeight + 6.dp + 16.dp + 8.dp
    // Pinned only while the list below keeps a usable amount of room; in short windows
    // (landscape, split screen) the preview scrolls away with the list instead.
    val pinPreview = maxHeight - topInset - previewBlockHeight >= 240.dp
    var previewBottomPx by remember { mutableFloatStateOf(0f) }
    val previewCard: @Composable () -> Unit = {
      GlassLivePreviewCard(
        config = previewConfig,
        floatingNavBar = useFloatingNavBar,
        collapseNavBar = collapseNavBarOnScroll,
        highlightedPart = tappedPart,
        onPartClick = { part ->
          tappedPart = part
          previewTapRequest++
        },
        activeSettingName = activeSettingName,
      )
    }

    Column(
      Modifier.windowInsetsPadding(
          LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
        )
        .verticalScroll(scrollState)
        .padding(horizontal = 16.dp),
    ) {
      Spacer(
        Modifier.windowInsetsPadding(
          LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top),
        ),
      )

      if (pinPreview) {
        // Room for the preview that is pinned on top of the list.
        Spacer(modifier = Modifier.height(previewBlockHeight))
      } else {
        Box(modifier = Modifier.padding(vertical = 8.dp)) { previewCard() }
        Spacer(modifier = Modifier.height(8.dp))
      }

      CompositionLocalProvider(
        LocalHighlightVisibleTop provides previewBottomPx.takeIf { pinPreview && it > 0f },
        LocalHighlightRequest provides previewTapRequest,
      ) {
        Material3SettingsGroup(
          scrollState = scrollState,
          title = stringResource(R.string.liquid_glass),
          items =
            listOf(
              Material3SettingsItem(
                icon = painterResource(R.drawable.check),
                title = { Text(stringResource(R.string.liquid_glass_global_enabled)) },
                description = { Text(stringResource(R.string.liquid_glass_performance_warning)) },
                trailingContent = {
                  GlassSwitch(checked = globalEnabled, onCheckedChange = onGlobalEnabledChange)
                },
                onClick = { onGlobalEnabledChange(!globalEnabled) },
              ),
            ),
        )

        Spacer(modifier = Modifier.height(16.dp))

        Material3SettingsGroup(
          scrollState = scrollState,
          title = stringResource(R.string.nav_bar_style),
          items =
            listOf(
              Material3SettingsItem(
                icon = painterResource(R.drawable.nav_bar),
                title = { Text(stringResource(R.string.floating_nav_bar)) },
                description = { Text(stringResource(R.string.floating_nav_bar_desc)) },
                trailingContent = {
                  GlassSwitch(
                    checked = useFloatingNavBar,
                    onCheckedChange = onUseFloatingNavBarChange,
                  )
                },
                onClick = { onUseFloatingNavBarChange(!useFloatingNavBar) },
              ),
              // Only the default bar collapses this way; the floating bar has its own shrink.
              Material3SettingsItem(
                icon = painterResource(R.drawable.nav_bar),
                title = { Text(stringResource(R.string.collapse_nav_bar_on_scroll)) },
                description = { Text(stringResource(R.string.collapse_nav_bar_on_scroll_desc)) },
                trailingContent = {
                  GlassSwitch(
                    checked = collapseNavBarOnScroll,
                    onCheckedChange = onCollapseNavBarOnScrollChange,
                    enabled = !useFloatingNavBar,
                  )
                },
                onClick = {
                  if (!useFloatingNavBar) onCollapseNavBarOnScrollChange(!collapseNavBarOnScroll)
                },
              ),
            ),
        )

        Spacer(modifier = Modifier.height(16.dp))

        Material3SettingsGroup(
          scrollState = scrollState,
          title = stringResource(R.string.liquid_glass_effects),
          items =
            listOf(
              Material3SettingsItem(
                icon = painterResource(R.drawable.tune),
                title = { Text(stringResource(R.string.liquid_glass_vibrancy)) },
                description = {
                  GlassSliderControl(
                    description = stringResource(R.string.liquid_glass_vibrancy_desc),
                    value = vibrancy,
                    valueRange = 0f..2f,
                    format = { "%.2f".format(it) },
                    onDraft = { vibrancyDraft = it },
                    onCommit = onVibrancyChange,
                  )
                },
              ),
              Material3SettingsItem(
                icon = painterResource(R.drawable.tune),
                title = { Text(stringResource(R.string.liquid_glass_blur_radius)) },
                description = {
                  GlassSliderControl(
                    description = stringResource(R.string.liquid_glass_blur_radius_desc),
                    value = blurRadius,
                    valueRange = 0f..100f,
                    format = { "%.0f".format(it) },
                    onDraft = { blurRadiusDraft = it },
                    onCommit = onBlurRadiusChange,
                  )
                },
              ),
              Material3SettingsItem(
                icon = painterResource(R.drawable.tune),
                title = { Text(stringResource(R.string.liquid_glass_lens_height)) },
                description = {
                  GlassSliderControl(
                    description = stringResource(R.string.liquid_glass_lens_height_hint),
                    value = lensHeight,
                    valueRange = 0f..1f,
                    format = { "%.2f".format(it) },
                    onDraft = { lensHeightDraft = it },
                    onCommit = onLensHeightChange,
                  )
                },
              ),
              Material3SettingsItem(
                icon = painterResource(R.drawable.tune),
                title = { Text(stringResource(R.string.liquid_glass_lens_amount)) },
                description = {
                  GlassSliderControl(
                    description = stringResource(R.string.liquid_glass_lens_amount_hint),
                    value = lensAmount,
                    valueRange = 0f..1f,
                    format = { "%.2f".format(it) },
                    onDraft = { lensAmountDraft = it },
                    onCommit = onLensAmountChange,
                  )
                },
              ),
              Material3SettingsItem(
                icon = painterResource(R.drawable.tune),
                title = { Text(stringResource(R.string.liquid_glass_chromatic_aberration)) },
                description = {
                  Text(stringResource(R.string.liquid_glass_chromatic_aberration_desc))
                },
                trailingContent = {
                  GlassSwitch(
                    checked = chromaticAberration,
                    onCheckedChange = onChromaticAberrationChange,
                  )
                },
                onClick = { onChromaticAberrationChange(!chromaticAberration) },
              ),
              Material3SettingsItem(
                icon = painterResource(R.drawable.tune),
                title = { Text(stringResource(R.string.liquid_glass_depth_effect)) },
                description = { Text(stringResource(R.string.liquid_glass_depth_effect_desc)) },
                trailingContent = {
                  GlassSwitch(checked = depthEffect, onCheckedChange = onDepthEffectChange)
                },
                onClick = { onDepthEffectChange(!depthEffect) },
              ),
            ),
        )

        Spacer(modifier = Modifier.height(16.dp))

        Material3SettingsGroup(
          scrollState = scrollState,
          title = stringResource(R.string.liquid_glass_appearance),
          items =
            listOf(
              Material3SettingsItem(
                icon = painterResource(R.drawable.contrast),
                title = { Text(stringResource(R.string.liquid_glass_surface_tint)) },
                description = { Text(stringResource(R.string.liquid_glass_surface_tint_desc)) },
                trailingContent = {
                  Box(
                    modifier =
                      Modifier.size(28.dp)
                        .clip(CircleShape)
                        .background(surfaceTintColor)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                  )
                },
                onClick = { showSurfaceTintDialog = true },
              ),
              Material3SettingsItem(
                icon = painterResource(R.drawable.tune),
                title = { Text(stringResource(R.string.liquid_glass_surface_opacity)) },
                description = {
                  GlassSliderControl(
                    description = stringResource(R.string.liquid_glass_surface_opacity_desc),
                    value = surfaceOpacity,
                    valueRange = 0f..1f,
                    format = { "%.0f%%".format(it * 100f) },
                    onDraft = { surfaceOpacityDraft = it },
                    onCommit = onSurfaceOpacityChange,
                  )
                },
              ),
              Material3SettingsItem(
                icon = painterResource(R.drawable.ic_text_color),
                title = { Text(stringResource(R.string.liquid_glass_text_color)) },
                description = { Text(stringResource(R.string.liquid_glass_text_color_desc)) },
                trailingContent = {
                  Box(
                    modifier =
                      Modifier.size(28.dp)
                        .clip(CircleShape)
                        .background(textColor)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                  )
                },
                onClick = { showTextColorDialog = true },
              ),
            ),
        )

        Spacer(modifier = Modifier.height(16.dp))

        Material3SettingsGroup(
          scrollState = scrollState,
          title = stringResource(R.string.liquid_glass_per_component),
          items =
            listOf(
              Material3SettingsItem(
                icon = painterResource(R.drawable.drag_handle),
                title = { Text(stringResource(R.string.liquid_glass_player)) },
                description = { Text(stringResource(R.string.liquid_glass_player_desc)) },
                trailingContent = {
                  GlassSwitch(checked = playerEnabled, onCheckedChange = onPlayerEnabledChange)
                },
                onClick = { onPlayerEnabledChange(!playerEnabled) },
              ),
              Material3SettingsItem(
                isHighlighted = tappedPart == GlassPreviewPart.MINI_PLAYER,
                icon = painterResource(R.drawable.drag_handle),
                title = { Text(stringResource(R.string.liquid_glass_mini_player)) },
                description = { Text(stringResource(R.string.liquid_glass_mini_player_hint)) },
                trailingContent = {
                  GlassSwitch(
                    checked = miniPlayerEnabled,
                    onCheckedChange = onMiniPlayerEnabledChange,
                  )
                },
                onClick = { onMiniPlayerEnabledChange(!miniPlayerEnabled) },
              ),
              Material3SettingsItem(
                isHighlighted = tappedPart == GlassPreviewPart.NAV_BAR,
                icon = painterResource(R.drawable.nav_bar),
                title = { Text(stringResource(R.string.liquid_glass_nav_bar)) },
                description = { Text(stringResource(R.string.liquid_glass_nav_bar_hint)) },
                trailingContent = {
                  GlassSwitch(checked = navBarEnabled, onCheckedChange = onNavBarEnabledChange)
                },
                onClick = { onNavBarEnabledChange(!navBarEnabled) },
              ),
            ),
        )

        Spacer(modifier = Modifier.height(16.dp))

        Material3SettingsGroup(
          scrollState = scrollState,
          items =
            listOf(
              Material3SettingsItem(
                icon = painterResource(R.drawable.refresh),
                title = { Text(stringResource(R.string.liquid_glass_reset)) },
                description = { Text(stringResource(R.string.liquid_glass_reset_desc)) },
                onClick = {
                  onVibrancyChange(1f)
                  onBlurRadiusChange(8f)
                  onLensHeightChange(0.5f)
                  onLensAmountChange(0.5f)
                  onChromaticAberrationChange(true)
                  onDepthEffectChange(true)
                  onSurfaceTintColorChange(0)
                  onSurfaceOpacityChange(0.4f)
                  onTextColorChange(0)
                },
              ),
            ),
        )
      }

      Spacer(modifier = Modifier.height(16.dp))
      Spacer(
        Modifier.windowInsetsPadding(
          LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
        ),
      )
    }

    if (pinPreview) {
      Column(
        modifier =
          Modifier.align(Alignment.TopCenter)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .onGloballyPositioned {
              previewBottomPx = it.positionInWindow().y + it.size.height
            }
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top))
            .padding(horizontal = 16.dp, vertical = 8.dp),
      ) {
        previewCard()
      }
    }
  }

  if (showSurfaceTintDialog) {
    ColorPickerDialog(
      initialColor = surfaceTintColor,
      title = stringResource(R.string.liquid_glass_surface_tint),
      onDismiss = { showSurfaceTintDialog = false },
      onConfirm = { color ->
        onSurfaceTintColorChange(color.toArgb())
        showSurfaceTintDialog = false
      },
      // Reset restores the theme-adaptive default rather than a fixed color.
      onReset = {
        onSurfaceTintColorChange(0)
        showSurfaceTintDialog = false
      },
    )
  }

  if (showTextColorDialog) {
    ColorPickerDialog(
      initialColor = textColor,
      title = stringResource(R.string.liquid_glass_text_color),
      onDismiss = { showTextColorDialog = false },
      onConfirm = { color ->
        onTextColorChange(color.toArgb())
        showTextColorDialog = false
      },
      onReset = {
        onTextColorChange(0)
        showTextColorDialog = false
      },
    )
  }

  TopAppBar(
    title = { Text(stringResource(R.string.liquid_glass_settings)) },
    navigationIcon = {
      AppIconButton(
        onClick = navController::navigateUp,
        onLongClick = navController::backToMain,
      ) {
        Icon(
          painterResource(R.drawable.arrow_back),
          contentDescription = null,
        )
      }
    },
  )
}


@Composable
private fun GlassSwitch(
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  enabled: Boolean = true,
) {
  Switch(
    checked = checked,
    onCheckedChange = onCheckedChange,
    enabled = enabled,
    thumbContent = {
      Icon(
        painter = painterResource(id = if (checked) R.drawable.check else R.drawable.close),
        contentDescription = null,
        modifier = Modifier.size(SwitchDefaults.IconSize),
      )
    },
  )
}

/**
 * A description line with a slider under it. [onDraft] reports the value while it is dragged (and
 * null once the stored value has caught up), [onCommit] stores it when the finger lifts.
 */
@Composable
private fun GlassSliderControl(
  description: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  format: (Float) -> String,
  onDraft: (Float?) -> Unit,
  onCommit: (Float) -> Unit,
) {
  var dragValue by remember(value) { mutableFloatStateOf(value) }
  LaunchedEffect(value) { onDraft(null) }

  Column {
    Text(description)
    Row(verticalAlignment = Alignment.CenterVertically) {
      Slider(
        value = dragValue,
        onValueChange = {
          dragValue = it
          onDraft(it)
        },
        onValueChangeFinished = { onCommit(dragValue) },
        valueRange = valueRange,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = format(dragValue),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.End,
        modifier = Modifier.width(48.dp),
      )
    }
  }
}
