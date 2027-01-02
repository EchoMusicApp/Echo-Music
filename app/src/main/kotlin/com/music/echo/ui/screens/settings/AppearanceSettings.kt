package echo.music.iad1tya.ui.screens.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import echo.music.iad1tya.ui.component.PlayerLivePreview
import echo.music.iad1tya.ui.component.PlayerLivePreviewCard
import echo.music.iad1tya.ui.component.PlayerPreviewPart
import echo.music.iad1tya.ui.component.PlayerPreviewState
import echo.music.iad1tya.ui.component.playerLivePreviewHeight
import echo.music.iad1tya.ui.component.previewPartTargetName
import echo.music.iad1tya.ui.utils.LocalHighlightRequest
import echo.music.iad1tya.ui.utils.LocalHighlightVisibleTop
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation.NavController
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.AlbumArtThemeRecoloringKey
import echo.music.iad1tya.constants.AppFont
import echo.music.iad1tya.constants.AppIconTypeKey
import echo.music.iad1tya.constants.AppleMusicLyricsBlurKey
import echo.music.iad1tya.constants.CanvasThumbnailAnimationKey
import echo.music.iad1tya.constants.ChipSortTypeKey
import echo.music.iad1tya.constants.CropAlbumArtKey
import echo.music.iad1tya.constants.DefaultOpenTabKey
import echo.music.iad1tya.constants.DensityScale
import echo.music.iad1tya.constants.DensityScaleKey
import echo.music.iad1tya.constants.EnableHighRefreshRateKey
import echo.music.iad1tya.constants.EnableLyricsThumbnailPlayPauseKey
import echo.music.iad1tya.constants.GridItemSize
import echo.music.iad1tya.constants.GridItemsSizeKey
import echo.music.iad1tya.constants.HidePlayerThumbnailKey
import echo.music.iad1tya.constants.HideStatusBarOnFullscreenKey
import echo.music.iad1tya.constants.LaunchIntroKey
import echo.music.iad1tya.constants.LibraryFilter
import echo.music.iad1tya.constants.ListenTogetherInTopBarKey
import echo.music.iad1tya.constants.LyricsAnimationStyle
import echo.music.iad1tya.constants.LyricsAnimationStyleKey
import echo.music.iad1tya.constants.LyricsClickKey
import echo.music.iad1tya.constants.LyricsGlowEffectKey
import echo.music.iad1tya.constants.LyricsLineSpacingKey
import echo.music.iad1tya.constants.LyricsScrollKey
import echo.music.iad1tya.constants.LyricsStandardBlurKey
import echo.music.iad1tya.constants.LyricsTextPositionKey
import echo.music.iad1tya.constants.LyricsTextSizeKey
import echo.music.iad1tya.constants.MiniPlayerBackgroundStyleKey
import echo.music.iad1tya.constants.PlayerBackgroundStyle
import echo.music.iad1tya.constants.PlayerBackgroundStyleKey
import echo.music.iad1tya.constants.PlayerButtonsStyle
import echo.music.iad1tya.constants.PlayerButtonsStyleKey
import echo.music.iad1tya.constants.RotatingThumbnailKey
import echo.music.iad1tya.constants.SelectedFontKey
import echo.music.iad1tya.constants.SelectedThemeColorKey
import echo.music.iad1tya.constants.ShowBottomPlaylistKey
import echo.music.iad1tya.constants.ShowCachedPlaylistKey
import echo.music.iad1tya.constants.ShowCommentButtonKey
import echo.music.iad1tya.constants.ShowDownloadedPlaylistKey
import echo.music.iad1tya.constants.ShowExportedPlaylistKey
import echo.music.iad1tya.constants.ShowLikedPlaylistKey
import echo.music.iad1tya.constants.ShowTopPlaylistKey
import echo.music.iad1tya.constants.SliderStyle
import echo.music.iad1tya.constants.SliderStyleKey
import echo.music.iad1tya.constants.SquigglySliderKey
import echo.music.iad1tya.constants.SwipeLyricsKey
import echo.music.iad1tya.constants.SwipeSensitivityKey
import echo.music.iad1tya.constants.SwipeThumbnailKey
import echo.music.iad1tya.constants.SwipeToRemoveSongKey
import echo.music.iad1tya.constants.SwipeToSongKey
import echo.music.iad1tya.constants.ThumbnailCornerRadiusKey
import echo.music.iad1tya.constants.UseNewPlayerDesignKey
import echo.music.iad1tya.constants.WavyPlayPauseKey
import echo.music.iad1tya.ui.component.DefaultDialog
import echo.music.iad1tya.ui.component.EnumDialog
import echo.music.iad1tya.ui.component.IconButton
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.ui.component.MiniPlayerBackgroundStyleModal
import echo.music.iad1tya.ui.component.PlayerBackgroundStyleModal
import echo.music.iad1tya.ui.component.PlayerButtonsStyleModal
import echo.music.iad1tya.ui.component.PlayerSliderTrack
import echo.music.iad1tya.ui.component.SquigglySlider
import echo.music.iad1tya.ui.component.ThumbnailCornerRadiusModal
import echo.music.iad1tya.ui.component.WavySlider
import echo.music.iad1tya.ui.theme.DefaultThemeColor
import echo.music.iad1tya.ui.theme.GoogleSansFontFamily
import echo.music.iad1tya.ui.theme.OutfitFontFamily
import echo.music.iad1tya.ui.theme.PlayerSliderColors
import echo.music.iad1tya.ui.theme.PlusJakartaSansFontFamily
import echo.music.iad1tya.ui.theme.SansFlexFontFamily
import echo.music.iad1tya.ui.theme.ShareTechMonoFontFamily
import echo.music.iad1tya.ui.utils.backToMain
import echo.music.iad1tya.utils.AppIconType
import echo.music.iad1tya.utils.IconUtils
import echo.music.iad1tya.utils.rememberEnumPreference
import echo.music.iad1tya.utils.rememberPreference
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettings(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
  activity: Activity,
  snackbarHostState: SnackbarHostState,
  highlightKey: String? = null,
  section: AppearanceSettingsSection = AppearanceSettingsSection.HUB,
) {
  val scrollState = androidx.compose.foundation.rememberScrollState()

  val (selectedFontValue) = rememberPreference(SelectedFontKey, defaultValue = AppFont.SYSTEM.value)
  val (customFontPathValue) =
    rememberPreference(echo.music.iad1tya.constants.CustomFontPathKey, defaultValue = "")

  val activeFontFamily =
    remember(selectedFontValue, customFontPathValue) {
      when (AppFont.fromValue(selectedFontValue)) {
        AppFont.SYSTEM -> FontFamily.Default
        AppFont.GOOGLE_SANS -> GoogleSansFontFamily
        AppFont.SANS_FLEX -> SansFlexFontFamily
        AppFont.OUTFIT -> OutfitFontFamily
        AppFont.PLUS_JAKARTA_SANS -> PlusJakartaSansFontFamily
        AppFont.SHARE_TECH_MONO -> ShareTechMonoFontFamily
        AppFont.CUSTOM -> {
          try {
            if (customFontPathValue.isNotEmpty() && java.io.File(customFontPathValue).exists()) {
              val typeface = android.graphics.Typeface.createFromFile(customFontPathValue)
              FontFamily(androidx.compose.ui.text.font.Typeface(typeface))
            } else {
              FontFamily.Default
            }
          } catch (e: Exception) {
            FontFamily.Default
          }
        }
      }
    }
  val (albumArtThemeRecoloring, onAlbumArtThemeRecoloringChange) =
    rememberPreference(AlbumArtThemeRecoloringKey, defaultValue = false)
  val (enableLegacyIcon, onEnableLegacyIconChange) =
    rememberPreference(echo.music.iad1tya.constants.EnableLegacyIconKey, defaultValue = false)

  val (appIconType, onAppIconTypeChange) =
    rememberEnumPreference(
      echo.music.iad1tya.constants.AppIconTypeKey,
      defaultValue = echo.music.iad1tya.utils.AppIconType.DEFAULT,
    )

  var showAppIconDialog by rememberSaveable { mutableStateOf(false) }
  val (enableHighRefreshRate, onEnableHighRefreshRateChange) =
    rememberPreference(echo.music.iad1tya.constants.EnableHighRefreshRateKey, defaultValue = true)
  val (launchIntro, onLaunchIntroChange) = rememberPreference(LaunchIntroKey, defaultValue = false)
  val (liveBlurDensity, onLiveBlurDensityChange) =
    rememberPreference(echo.music.iad1tya.constants.LiveBlurDensityKey, defaultValue = 50f)
  val (selectedThemeColorInt) =
    rememberPreference(SelectedThemeColorKey, defaultValue = DefaultThemeColor.toArgb())

  val isUsingCustomColor = selectedThemeColorInt != DefaultThemeColor.toArgb()
  val coroutineScope = rememberCoroutineScope()

  fun handleIconChange(iconType: echo.music.iad1tya.utils.AppIconType) {
    onAppIconTypeChange(iconType)
    IconUtils.setIcon(activity, iconType)
    coroutineScope.launch {
      val result =
        snackbarHostState.showSnackbar(
          message = "Icon updated, restart to apply",
          actionLabel = "Restart",
        )
      if (result == SnackbarResult.ActionPerformed) {
        val packageManager = activity.packageManager
        val intent = packageManager.getLaunchIntentForPackage(activity.packageName)
        val componentName = intent?.component
        val mainIntent = Intent.makeRestartActivityTask(componentName)
        activity.startActivity(mainIntent)
        Runtime.getRuntime().exit(0)
      }
    }
  }

  val (useNewPlayerDesign, onUseNewPlayerDesignChange) =
    rememberPreference(UseNewPlayerDesignKey, defaultValue = true)
  val (showCodecOnPlayer, onShowCodecOnPlayerChange) =
    rememberPreference(echo.music.iad1tya.constants.ShowCodecOnPlayerKey, defaultValue = false)
  val (hidePlayerSlider, onHidePlayerSliderChange) =
    rememberPreference(echo.music.iad1tya.constants.HidePlayerSliderKey, defaultValue = false)
  val (hidePlayerThumbnail, onHidePlayerThumbnailChange) =
    rememberPreference(HidePlayerThumbnailKey, defaultValue = false)
  val (cropAlbumArt, onCropAlbumArtChange) =
    rememberPreference(CropAlbumArtKey, defaultValue = false)
  val (playerBackground, onPlayerBackgroundChange) =
    rememberEnumPreference(PlayerBackgroundStyleKey, defaultValue = PlayerBackgroundStyle.GRADIENT)
  val (miniPlayerBackground, onMiniPlayerBackgroundChange) =
    rememberEnumPreference(
      MiniPlayerBackgroundStyleKey,
      defaultValue = PlayerBackgroundStyle.DEFAULT,
    )

  val (defaultOpenTab, onDefaultOpenTabChange) =
    rememberEnumPreference(DefaultOpenTabKey, defaultValue = NavigationTab.HOME)
  val (playerButtonsStyle, onPlayerButtonsStyleChange) =
    rememberEnumPreference(PlayerButtonsStyleKey, defaultValue = PlayerButtonsStyle.DEFAULT)
  val (lyricsPosition, onLyricsPositionChange) =
    rememberEnumPreference(LyricsTextPositionKey, defaultValue = LyricsPosition.LEFT)
  val (lyricsClick, onLyricsClickChange) = rememberPreference(LyricsClickKey, defaultValue = true)
  val (lyricsScroll, onLyricsScrollChange) =
    rememberPreference(LyricsScrollKey, defaultValue = true)
  val (lyricsAnimationStyle, onLyricsAnimationStyleChange) =
    rememberEnumPreference(LyricsAnimationStyleKey, defaultValue = LyricsAnimationStyle.echomusic_1)
  val (lyricsGlowEffect, onLyricsGlowEffectChange) =
    rememberPreference(LyricsGlowEffectKey, defaultValue = false)
  val (appleMusicLyricsBlur, onAppleMusicLyricsBlurChange) =
    rememberPreference(AppleMusicLyricsBlurKey, defaultValue = true)
  val (lyricsStandardBlur, onLyricsStandardBlurChange) =
    rememberPreference(LyricsStandardBlurKey, defaultValue = false)
  val (swipeLyrics, onSwipeLyricsChange) = rememberPreference(SwipeLyricsKey, defaultValue = false)
  val (enableLyricsThumbnailPlayPause, onEnableLyricsThumbnailPlayPauseChange) =
    rememberPreference(EnableLyricsThumbnailPlayPauseKey, defaultValue = false)
  val (hideStatusBarOnFullscreen, onHideStatusBarOnFullscreenChange) =
    rememberPreference(HideStatusBarOnFullscreenKey, defaultValue = false)

  val (sliderStyle, onSliderStyleChange) =
    rememberEnumPreference(SliderStyleKey, defaultValue = SliderStyle.SLIM)
  val (squigglySlider, onSquigglySliderChange) =
    rememberPreference(SquigglySliderKey, defaultValue = false)
  val (wavyPlayPause, onWavyPlayPauseChange) =
    rememberPreference(WavyPlayPauseKey, defaultValue = true)
  val (swipeThumbnail, onSwipeThumbnailChange) =
    rememberPreference(SwipeThumbnailKey, defaultValue = true)
  val (swipeSensitivity, onSwipeSensitivityChange) =
    rememberPreference(SwipeSensitivityKey, defaultValue = 0.73f)
  val (canvasThumbnailAnimation, onCanvasThumbnailAnimationChange) =
    rememberPreference(CanvasThumbnailAnimationKey, defaultValue = false)
  val (rotatingThumbnail, onRotatingThumbnailChange) =
    rememberPreference(RotatingThumbnailKey, defaultValue = false)
  val (gridItemSize, onGridItemSizeChange) =
    rememberEnumPreference(GridItemsSizeKey, defaultValue = GridItemSize.SMALL)

  val (thumbnailCornerRadius, onThumbnailCornerRadiusChange) =
    rememberPreference(ThumbnailCornerRadiusKey, defaultValue = 3f)

  var showSensitivityDialog by rememberSaveable { mutableStateOf(false) }
  var showThumbnailCornerRadiusDialog by rememberSaveable { mutableStateOf(false) }

  val context = activity as Context
  val sharedPreferences = remember {
    context.getSharedPreferences("echomusic_settings", Context.MODE_PRIVATE)
  }
  val prefDensityScale =
    remember(sharedPreferences) { sharedPreferences.getFloat("density_scale_factor", 1.0f) }
  val (densityScale, setDensityScale) =
    rememberPreference(DensityScaleKey, defaultValue = prefDensityScale)
  var showRestartDialog by rememberSaveable { mutableStateOf(false) }
  var showDensityScaleDialog by rememberSaveable { mutableStateOf(false) }

  val onDensityScaleChange: (Float) -> Unit = { newScale ->
    setDensityScale(newScale)

    sharedPreferences.edit { putFloat("density_scale_factor", newScale) }
    showRestartDialog = true
  }

  val (listenTogetherInTopBar, onListenTogetherInTopBarChange) =
    rememberPreference(ListenTogetherInTopBarKey, defaultValue = true)

  val (swipeToSong, onSwipeToSongChange) = rememberPreference(SwipeToSongKey, defaultValue = true)

  val (swipeToRemoveSong, onSwipeToRemoveSongChange) =
    rememberPreference(SwipeToRemoveSongKey, defaultValue = false)

  val (showLikedPlaylist, onShowLikedPlaylistChange) =
    rememberPreference(ShowLikedPlaylistKey, defaultValue = true)
  val (showDownloadedPlaylist, onShowDownloadedPlaylistChange) =
    rememberPreference(ShowDownloadedPlaylistKey, defaultValue = true)
  val (showExportedPlaylist, onShowExportedPlaylistChange) =
    rememberPreference(ShowExportedPlaylistKey, defaultValue = true)
  val (showTopPlaylist, onShowTopPlaylistChange) =
    rememberPreference(ShowTopPlaylistKey, defaultValue = true)
  val (showBottomPlaylist, onShowBottomPlaylistChange) =
    rememberPreference(ShowBottomPlaylistKey, defaultValue = true)
  val (showCachedPlaylist, onShowCachedPlaylistChange) =
    rememberPreference(ShowCachedPlaylistKey, defaultValue = true)
  val (showCommentButton, onShowCommentButtonChange) =
    rememberPreference(ShowCommentButtonKey, defaultValue = false)

  val availableBackgroundStyles =
    PlayerBackgroundStyle.entries.filter {
      it != PlayerBackgroundStyle.BLUR || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    }

  val availableMiniPlayerBackgroundStyles = availableBackgroundStyles.filter {
    it != PlayerBackgroundStyle.APPLE_MUSIC && it != PlayerBackgroundStyle.GRADIENT
  }

  val (defaultChip, onDefaultChipChange) =
    rememberEnumPreference(key = ChipSortTypeKey, defaultValue = LibraryFilter.LIBRARY)

  var showSliderOptionDialog by rememberSaveable { mutableStateOf(false) }

  var showPlayerBackgroundDialog by rememberSaveable { mutableStateOf(false) }

  var showMiniPlayerBackgroundDialog by rememberSaveable { mutableStateOf(false) }

  var showPlayerButtonsStyleDialog by rememberSaveable { mutableStateOf(false) }

  var showLyricsPositionDialog by rememberSaveable { mutableStateOf(false) }

  var showLyricsAnimationStyleDialog by rememberSaveable { mutableStateOf(false) }

  if (showLyricsPositionDialog) {
    EnumDialog(
      onDismiss = { showLyricsPositionDialog = false },
      onSelect = {
        onLyricsPositionChange(it)
        showLyricsPositionDialog = false
      },
      title = stringResource(R.string.lyrics_text_position),
      current = lyricsPosition,
      values = LyricsPosition.values().toList(),
      valueText = {
        when (it) {
          LyricsPosition.LEFT -> stringResource(R.string.left)
          LyricsPosition.CENTER -> stringResource(R.string.center)
          LyricsPosition.RIGHT -> stringResource(R.string.right)
        }
      },
    )
  }

  if (showLyricsAnimationStyleDialog) {
    EnumDialog(
      onDismiss = { showLyricsAnimationStyleDialog = false },
      onSelect = {
        onLyricsAnimationStyleChange(it)
        showLyricsAnimationStyleDialog = false
      },
      title = stringResource(R.string.lyrics_animation_style),
      current = lyricsAnimationStyle,
      values = LyricsAnimationStyle.values().toList(),
      valueText = {
        when (it) {
          LyricsAnimationStyle.NONE -> stringResource(R.string.none)
          LyricsAnimationStyle.FADE -> stringResource(R.string.fade)
          LyricsAnimationStyle.GLOW -> stringResource(R.string.glow)
          LyricsAnimationStyle.SLIDE -> stringResource(R.string.slide)
          LyricsAnimationStyle.KARAOKE -> stringResource(R.string.karaoke)
          LyricsAnimationStyle.APPLE -> stringResource(R.string.apple_music_style)
          LyricsAnimationStyle.APPLE_V2 -> stringResource(R.string.apple_music_style_letter)
          LyricsAnimationStyle.echomusic_1 -> stringResource(R.string.echomusic_1)
          LyricsAnimationStyle.LYRICS_V2 -> stringResource(R.string.lyrics_v2_fluid)
          LyricsAnimationStyle.METRO_LYRICS -> stringResource(R.string.lyrics_animation_metro)
        }
      },
    )
  }

  if (showPlayerButtonsStyleDialog) {
    PlayerButtonsStyleModal(
      current = playerButtonsStyle,
      availableStyles = PlayerButtonsStyle.values().toList(),
      onSelect = onPlayerButtonsStyleChange,
      onDismiss = { showPlayerButtonsStyleDialog = false },
      backgroundStyle = playerBackground,
      sliderStyle = sliderStyle,
      isSquiggly = squigglySlider,
      wavyPlayPause = wavyPlayPause,
      thumbnailCornerRadius = thumbnailCornerRadius.dp,
      cropAlbumArt = cropAlbumArt,
      fontFamily = activeFontFamily,
    )
  }

  if (showPlayerBackgroundDialog) {
    PlayerBackgroundStyleModal(
      current = playerBackground,
      availableStyles = availableBackgroundStyles,
      onSelect = onPlayerBackgroundChange,
      onDismiss = { showPlayerBackgroundDialog = false },
      buttonStyle = playerButtonsStyle,
      sliderStyle = sliderStyle,
      isSquiggly = squigglySlider,
      wavyPlayPause = wavyPlayPause,
      thumbnailCornerRadius = thumbnailCornerRadius.dp,
      cropAlbumArt = cropAlbumArt,
      fontFamily = activeFontFamily,
    )
  }

  if (showMiniPlayerBackgroundDialog) {
    MiniPlayerBackgroundStyleModal(
      current = miniPlayerBackground,
      availableStyles = availableMiniPlayerBackgroundStyles,
      onSelect = onMiniPlayerBackgroundChange,
      onDismiss = { showMiniPlayerBackgroundDialog = false },
    )
  }

  var showDefaultOpenTabDialog by rememberSaveable { mutableStateOf(false) }

  if (showDefaultOpenTabDialog) {
    EnumDialog(
      onDismiss = { showDefaultOpenTabDialog = false },
      onSelect = {
        onDefaultOpenTabChange(it)
        showDefaultOpenTabDialog = false
      },
      title = stringResource(R.string.default_open_tab),
      current = defaultOpenTab,
      values = NavigationTab.values().toList(),
      valueText = {
        when (it) {
          NavigationTab.HOME -> stringResource(R.string.home)
          NavigationTab.SEARCH -> stringResource(R.string.search)
          NavigationTab.LIBRARY -> stringResource(R.string.filter_library)
        }
      },
    )
  }

  var showDefaultChipDialog by rememberSaveable { mutableStateOf(false) }

  if (showDefaultChipDialog) {
    EnumDialog(
      onDismiss = { showDefaultChipDialog = false },
      onSelect = {
        onDefaultChipChange(it)
        showDefaultChipDialog = false
      },
      title = stringResource(R.string.default_lib_chips),
      current = defaultChip,
      values = LibraryFilter.entries.filter { it != LibraryFilter.SPOTIFY },
      valueText = {
        when (it) {
          LibraryFilter.SONGS -> stringResource(R.string.songs)
          LibraryFilter.ARTISTS -> stringResource(R.string.artists)
          LibraryFilter.ALBUMS -> stringResource(R.string.albums)
          LibraryFilter.PLAYLISTS -> stringResource(R.string.playlists)
          LibraryFilter.LIBRARY -> stringResource(R.string.filter_library)
          LibraryFilter.LOCAL -> stringResource(R.string.filter_local)
          LibraryFilter.SPOTIFY -> "Spotify"
          LibraryFilter.PODCASTS -> stringResource(R.string.filter_podcasts)
        }
      },
    )
  }

  var showGridSizeDialog by rememberSaveable { mutableStateOf(false) }

  if (showGridSizeDialog) {
    EnumDialog(
      onDismiss = { showGridSizeDialog = false },
      onSelect = {
        onGridItemSizeChange(it)
        showGridSizeDialog = false
      },
      title = stringResource(R.string.grid_cell_size),
      current = gridItemSize,
      values = GridItemSize.values().toList(),
      valueText = {
        when (it) {
          GridItemSize.BIG -> stringResource(R.string.big)
          GridItemSize.SMALL -> stringResource(R.string.small)
        }
      },
    )
  }

  if (showRestartDialog) {
    DefaultDialog(
      onDismiss = { showRestartDialog = false },
      buttons = {
        TextButton(onClick = { showRestartDialog = false }) {
          Text(text = stringResource(android.R.string.cancel))
        }
        TextButton(
          onClick = {
            showRestartDialog = false
            val intent =
              context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
              }
            context.startActivity(intent)
            Runtime.getRuntime().exit(0)
          },
        ) {
          Text(text = stringResource(R.string.restart))
        }
      },
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
          text = stringResource(R.string.restart_required),
          style = MaterialTheme.typography.titleLarge,
        )
        Text(
          text = stringResource(R.string.density_restart_message),
          style = MaterialTheme.typography.bodyMedium,
        )
      }
    }
  }

  if (showDensityScaleDialog) {
    DefaultDialog(
      onDismiss = { showDensityScaleDialog = false },
      buttons = {
        TextButton(onClick = { showDensityScaleDialog = false }) {
          Text(text = stringResource(android.R.string.cancel))
        }
      },
    ) {
      Column {
        DensityScale.entries.forEach { scale ->
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clickable {
                  onDensityScaleChange(scale.value)
                  showDensityScaleDialog = false
                }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = scale.label,
              style = MaterialTheme.typography.bodyLarge,
              color =
                if (densityScale == scale.value) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.onSurface
                },
            )
          }
        }
      }
    }
  }

  if (showSliderOptionDialog) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    DefaultDialog(
      title = {
        Column {
          Text(
            text = stringResource(R.string.player_slider_style),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = "Choose seekbar wave & style",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      },
      buttons = {
        TextButton(
          onClick = { showSliderOptionDialog = false },
          shape = CircleShape,
        ) {
          Text(text = stringResource(android.R.string.cancel))
        }
      },
      onDismiss = { showSliderOptionDialog = false },
    ) {
      val sliderPreviewColors =
        PlayerSliderColors.getSliderColors(
          MaterialTheme.colorScheme.primary,
          PlayerBackgroundStyle.DEFAULT,
          isSystemInDarkTheme(),
        )

      val barItem: @Composable (Modifier) -> Unit = { modifier ->
        val isSelected = sliderStyle == SliderStyle.DEFAULT && !squigglySlider
        Card(
          shape = RoundedCornerShape(20.dp),
          border =
            BorderStroke(
              width = if (isSelected) 2.dp else 1.dp,
              color =
                if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            ),
          colors =
            CardDefaults.cardColors(
              containerColor =
                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
            ),
          modifier =
            modifier.height(96.dp).clickable {
              onSliderStyleChange(SliderStyle.DEFAULT)
              onSquigglySliderChange(false)
              showSliderOptionDialog = false
            },
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(10.dp),
          ) {
            Box(
              modifier = Modifier.weight(1f).fillMaxWidth(),
              contentAlignment = Alignment.Center,
            ) {
              Slider(
                value = 0.35f,
                valueRange = 0f..1f,
                onValueChange = {},
                colors = sliderPreviewColors,
                enabled = false,
                modifier = Modifier.fillMaxWidth(),
              )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
              shape = CircleShape,
              color =
                if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
              contentColor =
                if (isSelected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              ) {
                if (isSelected) {
                  Icon(
                    painter = painterResource(R.drawable.check),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(12.dp),
                  )
                  Spacer(modifier = Modifier.width(3.dp))
                }
                Text(
                  text = "Bar",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }

      val wavyItem: @Composable (Modifier) -> Unit = { modifier ->
        val isSelected = sliderStyle == SliderStyle.WAVY && !squigglySlider
        Card(
          shape = RoundedCornerShape(20.dp),
          border =
            BorderStroke(
              width = if (isSelected) 2.dp else 1.dp,
              color =
                if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            ),
          colors =
            CardDefaults.cardColors(
              containerColor =
                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
            ),
          modifier =
            modifier.height(96.dp).clickable {
              onSliderStyleChange(SliderStyle.WAVY)
              onSquigglySliderChange(false)
              showSliderOptionDialog = false
            },
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(10.dp),
          ) {
            Box(
              modifier = Modifier.weight(1f).fillMaxWidth(),
              contentAlignment = Alignment.Center,
            ) {
              WavySlider(
                value = 0.5f,
                valueRange = 0f..1f,
                onValueChange = {},
                colors = sliderPreviewColors,
                modifier = Modifier.fillMaxWidth(),
                isPlaying = true,
                enabled = false,
              )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
              shape = CircleShape,
              color =
                if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
              contentColor =
                if (isSelected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              ) {
                if (isSelected) {
                  Icon(
                    painter = painterResource(R.drawable.check),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(12.dp),
                  )
                  Spacer(modifier = Modifier.width(3.dp))
                }
                Text(
                  text = stringResource(R.string.wavy),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }

      val slimItem: @Composable (Modifier) -> Unit = { modifier ->
        val isSelected = sliderStyle == SliderStyle.SLIM
        Card(
          shape = RoundedCornerShape(20.dp),
          border =
            BorderStroke(
              width = if (isSelected) 2.dp else 1.dp,
              color =
                if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            ),
          colors =
            CardDefaults.cardColors(
              containerColor =
                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
            ),
          modifier =
            modifier.height(96.dp).clickable {
              onSliderStyleChange(SliderStyle.SLIM)
              onSquigglySliderChange(false)
              showSliderOptionDialog = false
            },
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(10.dp),
          ) {
            Box(
              modifier = Modifier.weight(1f).fillMaxWidth(),
              contentAlignment = Alignment.Center,
            ) {
              Slider(
                value = 0.65f,
                valueRange = 0f..1f,
                onValueChange = {},
                thumb = { Spacer(modifier = Modifier.size(0.dp)) },
                track = { sliderState ->
                  PlayerSliderTrack(sliderState = sliderState, colors = sliderPreviewColors)
                },
                colors = sliderPreviewColors,
                enabled = false,
                modifier = Modifier.fillMaxWidth(),
              )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
              shape = CircleShape,
              color =
                if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
              contentColor =
                if (isSelected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              ) {
                if (isSelected) {
                  Icon(
                    painter = painterResource(R.drawable.check),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(12.dp),
                  )
                  Spacer(modifier = Modifier.width(3.dp))
                }
                Text(
                  text = stringResource(R.string.slim),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }

      val squigglyItem: @Composable (Modifier) -> Unit = { modifier ->
        val isSelected = sliderStyle == SliderStyle.WAVY && squigglySlider
        Card(
          shape = RoundedCornerShape(20.dp),
          border =
            BorderStroke(
              width = if (isSelected) 2.dp else 1.dp,
              color =
                if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            ),
          colors =
            CardDefaults.cardColors(
              containerColor =
                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
            ),
          modifier =
            modifier.height(96.dp).clickable {
              onSliderStyleChange(SliderStyle.WAVY)
              onSquigglySliderChange(true)
              showSliderOptionDialog = false
            },
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(10.dp),
          ) {
            Box(
              modifier = Modifier.weight(1f).fillMaxWidth(),
              contentAlignment = Alignment.Center,
            ) {
              SquigglySlider(
                value = 0.5f,
                valueRange = 0f..1f,
                onValueChange = {},
                modifier = Modifier.fillMaxWidth(),
                enabled = false,
                colors = sliderPreviewColors,
                isPlaying = true,
              )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
              shape = CircleShape,
              color =
                if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
              contentColor =
                if (isSelected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              ) {
                if (isSelected) {
                  Icon(
                    painter = painterResource(R.drawable.check),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(12.dp),
                  )
                  Spacer(modifier = Modifier.width(3.dp))
                }
                Text(
                  text = stringResource(R.string.squiggly),
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }

      if (isLandscape) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          barItem(Modifier.weight(1f))
          wavyItem(Modifier.weight(1f))
          slimItem(Modifier.weight(1f))
          squigglyItem(Modifier.weight(1f))
        }
      } else {
        Column(
          verticalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            barItem(Modifier.weight(1f))
            wavyItem(Modifier.weight(1f))
          }
          Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            slimItem(Modifier.weight(1f))
            squigglyItem(Modifier.weight(1f))
          }
        }
      }
    }
  }

  val (showSeekButtons) =
    rememberPreference(echo.music.iad1tya.constants.ShowSeekButtonsKey, defaultValue = false)
  var tappedPart by remember { mutableStateOf<PlayerPreviewPart?>(null) }
  // Every tap is a new request, so tapping the same part again scrolls back to its row and
  // restarts the highlight timer.
  var previewTapRequest by remember { mutableIntStateOf(0) }
  // A key from search is a one-time jump: once the preview is used it is not brought back.
  var searchHighlightConsumed by rememberSaveable { mutableStateOf(false) }
  var showEnlargedPreview by remember { mutableStateOf(false) }
  LaunchedEffect(previewTapRequest) {
    if (tappedPart != null) {
      delay(3500)
      tappedPart = null
    }
  }
  val previewState =
    PlayerPreviewState(
      backgroundStyle = playerBackground,
      buttonStyle = playerButtonsStyle,
      sliderStyle = sliderStyle,
      isSquiggly = squigglySlider,
      wavyPlayPause = wavyPlayPause,
      thumbnailCornerRadius = thumbnailCornerRadius.dp,
      cropAlbumArt = cropAlbumArt,
      hideThumbnail = hidePlayerThumbnail,
      showSeekButtons = showSeekButtons,
      appleMusicInspired = !useNewPlayerDesign,
      fontFamily = activeFontFamily,
    )
  val tappedSettingName = tappedPart?.let { previewPartTargetName(it, previewState) }
  val activeHighlightKey = tappedSettingName ?: highlightKey.takeUnless { searchHighlightConsumed }
  val previewScale = 0.34f

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    val topInset =
      with(density) { LocalPlayerAwareWindowInsets.current.getTop(density).toDp() }
    val previewBlockHeight = playerLivePreviewHeight(previewScale) + 40.dp
    // The preview stays pinned only while the list below it keeps a usable amount of room; in
    // short windows (landscape, split screen) it scrolls away with the list instead.
    val pinPreview =
      section == AppearanceSettingsSection.PLAYER &&
        maxHeight - topInset - previewBlockHeight >= 240.dp
    var previewBottomPx by remember { mutableFloatStateOf(0f) }
    val previewCard: @Composable () -> Unit = {
      PlayerLivePreviewCard(
        state = previewState,
        highlightedPart = tappedPart,
        onPartClick = { part ->
          searchHighlightConsumed = true
          if (part == PlayerPreviewPart.LYRICS_BUTTON) {
            navController.navigate(AppearanceSettingsSection.LYRICS.route)
          } else {
            tappedPart = part
            previewTapRequest++
          }
        },
        scale = previewScale,
        activeSettingName = tappedSettingName,
        onEnlarge = { showEnlargedPreview = true },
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

      Spacer(modifier = Modifier.height(16.dp))

      if (showSensitivityDialog) {
        var tempSensitivity by remember { mutableFloatStateOf(swipeSensitivity) }

        DefaultDialog(
          onDismiss = {
            tempSensitivity = swipeSensitivity
            showSensitivityDialog = false
          },
          buttons = {
            TextButton(onClick = { tempSensitivity = 0.73f }) { Text(stringResource(R.string.reset)) }

            Spacer(modifier = Modifier.weight(1f))

            TextButton(
              onClick = {
                tempSensitivity = swipeSensitivity
                showSensitivityDialog = false
              },
            ) {
              Text(stringResource(android.R.string.cancel))
            }
            TextButton(
              onClick = {
                onSwipeSensitivityChange(tempSensitivity)
                showSensitivityDialog = false
              },
            ) {
              Text(stringResource(android.R.string.ok))
            }
          },
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(16.dp),
          ) {
            Text(
              text = stringResource(R.string.swipe_sensitivity),
              style = MaterialTheme.typography.headlineSmall,
              modifier = Modifier.padding(bottom = 16.dp),
            )

            Text(
              text =
                stringResource(R.string.sensitivity_percentage, (tempSensitivity * 100).roundToInt()),
              style = MaterialTheme.typography.bodyLarge,
              modifier = Modifier.padding(bottom = 16.dp),
            )

            Slider(
              value = tempSensitivity,
              onValueChange = { tempSensitivity = it },
              valueRange = 0f..1f,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      }

      if (showThumbnailCornerRadiusDialog) {
        ThumbnailCornerRadiusModal(
          initialRadius = thumbnailCornerRadius,
          onDismiss = { showThumbnailCornerRadiusDialog = false },
          onRadiusSelected = { radius ->
            onThumbnailCornerRadiusChange(radius)
            showThumbnailCornerRadiusDialog = false
          },
        )
      }

      if (section == AppearanceSettingsSection.PLAYER) {
        if (pinPreview) {
          Spacer(modifier = Modifier.height(previewBlockHeight))
        } else {
          Box(modifier = Modifier.padding(vertical = 8.dp)) { previewCard() }
          Spacer(modifier = Modifier.height(8.dp))
        }
      }

      CompositionLocalProvider(
        LocalHighlightVisibleTop provides previewBottomPx.takeIf { pinPreview && it > 0f },
        LocalHighlightRequest provides previewTapRequest,
      ) {
        when (section) {
          AppearanceSettingsSection.HUB -> {
            Material3SettingsGroup(
              scrollState = scrollState,
              title = stringResource(R.string.theme),
              items =
                buildList {
                  add(
                    Material3SettingsItem(
                      isHighlighted = (activeHighlightKey == stringResource(R.string.legacy_icon)),
                      icon = painterResource(R.drawable.grid_view),
                      title = { Text("App Icon") },
                      description = { Text("Choose your launcher icon") },
                      onClick = { navController.navigate("settings/appearance/app_icon") },
                    ),
                  )
                  add(
                    Material3SettingsItem(
                      icon = painterResource(echo.music.iad1tya.R.drawable.alphabet_cyrillic),
                      title = { Text(stringResource(echo.music.iad1tya.R.string.app_font)) },
                      trailingContent = {
                        val fontLabel =
                          when (AppFont.fromValue(selectedFontValue)) {
                            AppFont.SYSTEM -> stringResource(echo.music.iad1tya.R.string.font_system)
                            AppFont.GOOGLE_SANS ->
                              stringResource(echo.music.iad1tya.R.string.font_google_sans)
                            AppFont.SANS_FLEX -> stringResource(echo.music.iad1tya.R.string.font_sans_flex)
                            AppFont.OUTFIT -> stringResource(echo.music.iad1tya.R.string.font_outfit)
                            AppFont.PLUS_JAKARTA_SANS ->
                              stringResource(echo.music.iad1tya.R.string.font_plus_jakarta_sans)
                            AppFont.SHARE_TECH_MONO ->
                              stringResource(echo.music.iad1tya.R.string.font_share_tech_mono)
                            AppFont.CUSTOM -> stringResource(echo.music.iad1tya.R.string.font_custom)
                          }
                        Text(fontLabel)
                      },
                      onClick = { navController.navigate("settings/appearance/font") },
                    ),
                  )

                  add(
                    Material3SettingsItem(
                      isHighlighted = (activeHighlightKey == stringResource(R.string.theme)),
                      icon = painterResource(R.drawable.palette),
                      title = { Text(stringResource(R.string.theme)) },
                      description = { Text(stringResource(R.string.theme_desc)) },
                      onClick = { navController.navigate("settings/appearance/theme") },
                    ),
                  )

                  add(
                    Material3SettingsItem(
                      isHighlighted = (activeHighlightKey == stringResource(R.string.album_art_theme_recoloring)),
                      icon = painterResource(R.drawable.palette),
                      title = { Text(stringResource(R.string.album_art_theme_recoloring)) },
                      description = { Text(stringResource(R.string.album_art_theme_recoloring_desc)) },
                      trailingContent = {
                        Switch(
                          checked = albumArtThemeRecoloring,
                          onCheckedChange = onAlbumArtThemeRecoloringChange,
                          thumbContent = {
                            Icon(
                              painter =
                                painterResource(
                                  id = if (albumArtThemeRecoloring) R.drawable.check else R.drawable.close,
                                ),
                              contentDescription = null,
                              modifier = Modifier.size(SwitchDefaults.IconSize),
                            )
                          },
                        )
                      },
                      onClick = {
                        onAlbumArtThemeRecoloringChange(!albumArtThemeRecoloring)
                      },
                    ),
                  )

                  add(
                    Material3SettingsItem(
                      icon = painterResource(R.drawable.water_drop),
                      title = { Text(stringResource(R.string.liquid_glass)) },
                      description = { Text(stringResource(R.string.liquid_glass_hub_desc)) },
                      onClick = { navController.navigate("settings/appearance/liquidglass") },
                    ),
                  )
                  add(
                    Material3SettingsItem(
                      isHighlighted = (activeHighlightKey == stringResource(R.string.enable_high_refresh_rate)),
                      icon = painterResource(R.drawable.speed),
                      title = { Text(stringResource(R.string.enable_high_refresh_rate)) },
                      description = { Text(stringResource(R.string.enable_high_refresh_rate_desc)) },
                      trailingContent = {
                        Switch(
                          checked = enableHighRefreshRate,
                          onCheckedChange = onEnableHighRefreshRateChange,
                          thumbContent = {
                            Icon(
                              painter =
                                painterResource(
                                  id = if (enableHighRefreshRate) R.drawable.check else R.drawable.close,
                                ),
                              contentDescription = null,
                              modifier = Modifier.size(SwitchDefaults.IconSize),
                            )
                          },
                        )
                      },
                      onClick = { onEnableHighRefreshRateChange(!enableHighRefreshRate) },
                    ),
                  )
                  add(
                    Material3SettingsItem(
                      isHighlighted = (activeHighlightKey == stringResource(R.string.launch_intro)),
                      icon = painterResource(R.drawable.ic_smart_display),
                      title = { Text(stringResource(R.string.launch_intro)) },
                      description = { Text(stringResource(R.string.launch_intro_desc)) },
                      trailingContent = {
                        Switch(
                          checked = launchIntro,
                          onCheckedChange = onLaunchIntroChange,
                          thumbContent = {
                            Icon(
                              painter =
                                painterResource(
                                  id = if (launchIntro) R.drawable.check else R.drawable.close,
                                ),
                              contentDescription = null,
                              modifier = Modifier.size(SwitchDefaults.IconSize),
                            )
                          },
                        )
                      },
                      onClick = { onLaunchIntroChange(!launchIntro) },
                    ),
                  )
                },
            )

            Spacer(modifier = Modifier.height(16.dp))

            Material3SettingsGroup(
              scrollState = scrollState,
              title = stringResource(R.string.appearance_group_customize),
              items =
                listOf(
                  Material3SettingsItem(
                    icon = painterResource(R.drawable.play),
                    title = { Text(stringResource(AppearanceSettingsSection.PLAYER.titleRes)) },
                    description = { Text(stringResource(R.string.appearance_section_player_desc)) },
                    onClick = { navController.navigate(AppearanceSettingsSection.PLAYER.route) },
                  ),
                  Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text(stringResource(AppearanceSettingsSection.LYRICS.titleRes)) },
                    description = { Text(stringResource(R.string.appearance_section_lyrics_desc)) },
                    onClick = { navController.navigate(AppearanceSettingsSection.LYRICS.route) },
                  ),
                  Material3SettingsItem(
                    icon = painterResource(R.drawable.nav_bar),
                    title = { Text(stringResource(AppearanceSettingsSection.LIBRARY.titleRes)) },
                    description = { Text(stringResource(R.string.appearance_section_library_desc)) },
                    onClick = { navController.navigate(AppearanceSettingsSection.LIBRARY.route) },
                  ),
                  Material3SettingsItem(
                    icon = painterResource(R.drawable.vibration),
                    title = { Text(stringResource(AppearanceSettingsSection.GESTURES.titleRes)) },
                    description = { Text(stringResource(R.string.appearance_section_gestures_desc)) },
                    onClick = { navController.navigate(AppearanceSettingsSection.GESTURES.route) },
                  ),
                ),
            )
          }

          AppearanceSettingsSection.PLAYER -> {
            AppearanceSettingsGroup(
              scrollState = scrollState,
              title = stringResource(R.string.mini_player),
              items =
                listOfNotNull(
                  Material3SettingsItem(
                    isHighlighted =
                      (activeHighlightKey == stringResource(R.string.miniplayer_background_style)),
                    icon = painterResource(R.drawable.dock_to_top),
                    title = { Text(stringResource(R.string.miniplayer_background_style)) },
                    description = {
                      Text(
                        when (miniPlayerBackground) {
                          PlayerBackgroundStyle.DEFAULT -> stringResource(R.string.follow_theme)
                          PlayerBackgroundStyle.GRADIENT -> stringResource(R.string.gradient)
                          PlayerBackgroundStyle.BLUR -> stringResource(R.string.player_background_blur)
                          PlayerBackgroundStyle.GLOW_ANIMATED -> stringResource(R.string.glow_animated)
                          PlayerBackgroundStyle.LIVE_MESH -> stringResource(R.string.live_mesh)
                          PlayerBackgroundStyle.LIQUID_GLASS ->
                            stringResource(R.string.player_background_liquid_glass)
                          else -> stringResource(R.string.follow_theme)
                        },
                      )
                    },
                    onClick = { showMiniPlayerBackgroundDialog = true },
                  ),
                ),
            )
            AppearanceSettingsGroup(
              scrollState = scrollState,
              title = stringResource(R.string.appearance_group_full_player),
              items =
                listOfNotNull(
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == "Apple Music Inspired"),
                    icon = painterResource(R.drawable.apple_music_me),
                    title = { Text("Apple Music Inspired") },
                    trailingContent = {
                      Switch(
                        checked = !useNewPlayerDesign,
                        onCheckedChange = { isChecked ->
                          onUseNewPlayerDesignChange(!isChecked)
                          if (isChecked) {
                            onPlayerBackgroundChange(PlayerBackgroundStyle.APPLE_MUSIC)
                          }
                        },
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (!useNewPlayerDesign) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = {
                      val newAppleMusicInspired = useNewPlayerDesign
                      onUseNewPlayerDesignChange(!newAppleMusicInspired)
                      if (newAppleMusicInspired) {
                        onPlayerBackgroundChange(PlayerBackgroundStyle.APPLE_MUSIC)
                      }
                    },
                  ),
                  if (!useNewPlayerDesign)
                    Material3SettingsItem(
                      isHighlighted = (activeHighlightKey == "Hide volume slider"),
                      icon = painterResource(R.drawable.linear_scale),
                      title = { Text("Hide volume slider") },
                      description = { Text("Hide the volume slider on the Apple Music player") },
                      trailingContent = {
                        Switch(
                          checked = hidePlayerSlider,
                          onCheckedChange = onHidePlayerSliderChange,
                          thumbContent = {
                            Icon(
                              painter =
                                painterResource(
                                  id = if (hidePlayerSlider) R.drawable.check else R.drawable.close,
                                ),
                              contentDescription = null,
                              modifier = Modifier.size(SwitchDefaults.IconSize),
                            )
                          },
                        )
                      },
                      onClick = { onHidePlayerSliderChange(!hidePlayerSlider) },
                    )
                  else null,
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.player_background_style)),
                    icon = painterResource(R.drawable.gradient),
                    title = { Text(stringResource(R.string.player_background_style)) },
                    description = {
                      Text(
                        when (playerBackground) {
                          PlayerBackgroundStyle.DEFAULT -> stringResource(R.string.follow_theme)
                          PlayerBackgroundStyle.GRADIENT -> stringResource(R.string.gradient)
                          PlayerBackgroundStyle.BLUR -> stringResource(R.string.player_background_blur)
                          PlayerBackgroundStyle.GLOW_ANIMATED -> stringResource(R.string.glow_animated)
                          PlayerBackgroundStyle.APPLE_MUSIC -> stringResource(R.string.apple_music)
                          PlayerBackgroundStyle.LIVE_MESH -> stringResource(R.string.live_mesh)
                          PlayerBackgroundStyle.LIQUID_GLASS ->
                            stringResource(R.string.player_background_liquid_glass)
                        },
                      )
                    },
                    onClick = { showPlayerBackgroundDialog = true },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.player_buttons_style)),
                    icon = painterResource(R.drawable.palette),
                    title = { Text(stringResource(R.string.player_buttons_style)) },
                    description = {
                      Text(
                        when (playerButtonsStyle) {
                          PlayerButtonsStyle.DEFAULT -> stringResource(R.string.default_style)
                          PlayerButtonsStyle.PRIMARY -> stringResource(R.string.primary_color_style)
                          PlayerButtonsStyle.TERTIARY -> stringResource(R.string.tertiary_color_style)
                        },
                      )
                    },
                    onClick = { showPlayerButtonsStyleDialog = true },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.player_slider_style)),
                    icon = painterResource(R.drawable.sliders),
                    title = { Text(stringResource(R.string.player_slider_style)) },
                    description = {
                      Text(
                        when (sliderStyle) {
                          SliderStyle.DEFAULT -> "Bar"
                          SliderStyle.WAVY ->
                            if (squigglySlider) stringResource(R.string.squiggly)
                            else stringResource(R.string.wavy)
                          SliderStyle.SLIM -> stringResource(R.string.slim)
                        },
                      )
                    },
                    onClick = { showSliderOptionDialog = true },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.wavy_play_pause)),
                    icon = painterResource(R.drawable.play),
                    title = { Text(stringResource(R.string.wavy_play_pause)) },
                    description = { Text(stringResource(R.string.wavy_play_pause_desc)) },
                    trailingContent = {
                      Switch(
                        checked = wavyPlayPause,
                        onCheckedChange = onWavyPlayPauseChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(if (wavyPlayPause) R.drawable.check else R.drawable.close),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onWavyPlayPauseChange(!wavyPlayPause) },
                  ),
                ),
            )
            AppearanceSettingsGroup(
              scrollState = scrollState,
              title = stringResource(R.string.appearance_group_album_art),
              items =
                listOfNotNull(
                  if (playerBackground != PlayerBackgroundStyle.APPLE_MUSIC)
                    Material3SettingsItem(
                      isHighlighted = (activeHighlightKey == stringResource(R.string.hide_player_thumbnail)),
                      icon = painterResource(R.drawable.hide_image),
                      title = { Text(stringResource(R.string.hide_player_thumbnail)) },
                      description = { Text(stringResource(R.string.hide_player_thumbnail_desc)) },
                      trailingContent = {
                        Switch(
                          checked = hidePlayerThumbnail,
                          onCheckedChange = onHidePlayerThumbnailChange,
                          thumbContent = {
                            Icon(
                              painter =
                                painterResource(
                                  id = if (hidePlayerThumbnail) R.drawable.check else R.drawable.close,
                                ),
                              contentDescription = null,
                              modifier = Modifier.size(SwitchDefaults.IconSize),
                            )
                          },
                        )
                      },
                      onClick = { onHidePlayerThumbnailChange(!hidePlayerThumbnail) },
                    )
                  else null,
                  if (playerBackground != PlayerBackgroundStyle.APPLE_MUSIC)
                    Material3SettingsItem(
                      isHighlighted = (activeHighlightKey == stringResource(R.string.thumbnail_corner_radius)),
                      icon = painterResource(R.drawable.image),
                      title = { Text(stringResource(R.string.thumbnail_corner_radius)) },
                      description = { Text(stringResource(R.string.thumbnail_corner_radius_desc)) },
                      trailingContent = {
                        Text(
                          text = "${thumbnailCornerRadius.roundToInt()}dp",
                          style = MaterialTheme.typography.bodyMedium,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      },
                      onClick = { showThumbnailCornerRadiusDialog = true },
                    )
                  else null,
                  if (playerBackground != PlayerBackgroundStyle.APPLE_MUSIC)
                    Material3SettingsItem(
                      isHighlighted = (activeHighlightKey == stringResource(R.string.crop_album_art)),
                      icon = painterResource(R.drawable.crop),
                      title = { Text(stringResource(R.string.crop_album_art)) },
                      description = { Text(stringResource(R.string.crop_album_art_desc)) },
                      trailingContent = {
                        Switch(
                          checked = cropAlbumArt,
                          onCheckedChange = onCropAlbumArtChange,
                          thumbContent = {
                            Icon(
                              painter =
                                painterResource(
                                  id = if (cropAlbumArt) R.drawable.check else R.drawable.close,
                                ),
                              contentDescription = null,
                              modifier = Modifier.size(SwitchDefaults.IconSize),
                            )
                          },
                        )
                      },
                      onClick = { onCropAlbumArtChange(!cropAlbumArt) },
                    )
                  else null,
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.rotating_thumbnail)),
                    icon = painterResource(R.drawable.image),
                    title = { Text(stringResource(R.string.rotating_thumbnail)) },
                    description = { Text(stringResource(R.string.rotating_thumbnail_desc)) },
                    trailingContent = {
                      Switch(
                        checked = rotatingThumbnail,
                        onCheckedChange = onRotatingThumbnailChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (rotatingThumbnail) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onRotatingThumbnailChange(!rotatingThumbnail) },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.echomusic_canvas)),
                    icon = painterResource(R.drawable.ic_canvas),
                    title = { Text(stringResource(R.string.echomusic_canvas)) },
                    description = { Text(stringResource(R.string.echomusic_canvas_desc)) },
                    trailingContent = {
                      Switch(
                        checked = canvasThumbnailAnimation,
                        onCheckedChange = onCanvasThumbnailAnimationChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (canvasThumbnailAnimation) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onCanvasThumbnailAnimationChange(!canvasThumbnailAnimation) },
                  ),
                ),
            )
            AppearanceSettingsGroup(
              scrollState = scrollState,
              title = stringResource(R.string.appearance_group_player_extras),
              items =
                listOfNotNull(
                  // Show comment button hidden
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.show_comment_button)),
                    icon = painterResource(R.drawable.chat_msg),
                    title = { Text(stringResource(R.string.show_comment_button)) },
                    description = { Text(stringResource(R.string.show_comment_button_description)) },
                    trailingContent = {
                      Switch(
                        checked = showCommentButton,
                        onCheckedChange = onShowCommentButtonChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (showCommentButton) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onShowCommentButtonChange(!showCommentButton) },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == "Show codec on player"),
                    icon = painterResource(R.drawable.info),
                    title = { Text("Show codec on player") },
                    description = { Text("Display audio codec information below the timeline") },
                    trailingContent = {
                      Switch(
                        checked = showCodecOnPlayer,
                        onCheckedChange = onShowCodecOnPlayerChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (showCodecOnPlayer) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                  ),
                ),
            )
          }

          AppearanceSettingsSection.LYRICS -> {
            AppearanceSettingsGroup(
              scrollState = scrollState,
              title = stringResource(R.string.appearance_group_lyrics_display),
              items =
                listOfNotNull(
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.lyrics_text_position)),
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text(stringResource(R.string.lyrics_text_position)) },
                    description = {
                      Text(
                        when (lyricsPosition) {
                          LyricsPosition.LEFT -> stringResource(R.string.left)
                          LyricsPosition.CENTER -> stringResource(R.string.center)
                          LyricsPosition.RIGHT -> stringResource(R.string.right)
                        },
                      )
                    },
                    onClick = { showLyricsPositionDialog = true },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.lyrics_animation_style)),
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text(stringResource(R.string.lyrics_animation_style)) },
                    description = {
                      Text(
                        when (lyricsAnimationStyle) {
                          LyricsAnimationStyle.NONE -> stringResource(R.string.none)
                          LyricsAnimationStyle.FADE -> stringResource(R.string.fade)
                          LyricsAnimationStyle.GLOW -> stringResource(R.string.glow)
                          LyricsAnimationStyle.SLIDE -> stringResource(R.string.slide)
                          LyricsAnimationStyle.KARAOKE -> stringResource(R.string.karaoke)
                          LyricsAnimationStyle.echomusic_1 -> stringResource(R.string.echomusic_1)
                          LyricsAnimationStyle.APPLE -> stringResource(R.string.apple_music_style)
                          LyricsAnimationStyle.APPLE_V2 -> stringResource(R.string.apple_music_style_letter)
                          LyricsAnimationStyle.LYRICS_V2 -> stringResource(R.string.lyrics_v2_fluid)
                          LyricsAnimationStyle.METRO_LYRICS ->
                            stringResource(R.string.lyrics_animation_metro)
                        },
                      )
                    },
                    onClick = { showLyricsAnimationStyleDialog = true },
                  ),
                  if (lyricsAnimationStyle == LyricsAnimationStyle.echomusic_1) {
                    Material3SettingsItem(
                      isHighlighted = (activeHighlightKey == stringResource(R.string.apple_music_lyrics_blur)),
                      icon = painterResource(R.drawable.lyrics),
                      title = { Text(stringResource(R.string.apple_music_lyrics_blur)) },
                      description = { Text(stringResource(R.string.apple_music_lyrics_blur_desc)) },
                      trailingContent = {
                        Switch(
                          checked = appleMusicLyricsBlur,
                          onCheckedChange = onAppleMusicLyricsBlurChange,
                          thumbContent = {
                            Icon(
                              painter =
                                painterResource(
                                  id = if (appleMusicLyricsBlur) R.drawable.check else R.drawable.close,
                                ),
                              contentDescription = null,
                              modifier = Modifier.size(SwitchDefaults.IconSize),
                            )
                          },
                        )
                      },
                      onClick = { onAppleMusicLyricsBlurChange(!appleMusicLyricsBlur) },
                    )
                  } else null,
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.standard_lyrics_blur)),
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text(stringResource(R.string.standard_lyrics_blur)) },
                    description = { Text(stringResource(R.string.apple_music_lyrics_blur_desc)) },
                    trailingContent = {
                      Switch(
                        checked = lyricsStandardBlur,
                        onCheckedChange = onLyricsStandardBlurChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (lyricsStandardBlur) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onLyricsStandardBlurChange(!lyricsStandardBlur) },
                  ),
                  Material3SettingsItem(
                    isHighlighted =
                      (activeHighlightKey == stringResource(R.string.hide_status_bar_on_fullscreen)),
                    icon = painterResource(R.drawable.fullscreen),
                    title = { Text(stringResource(R.string.hide_status_bar_on_fullscreen)) },
                    description = { Text(stringResource(R.string.hide_status_bar_on_fullscreen_desc)) },
                    trailingContent = {
                      Switch(
                        checked = hideStatusBarOnFullscreen,
                        onCheckedChange = onHideStatusBarOnFullscreenChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (hideStatusBarOnFullscreen) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onHideStatusBarOnFullscreenChange(!hideStatusBarOnFullscreen) },
                  ),
                ),
            )
            AppearanceSettingsGroup(
              scrollState = scrollState,
              title = stringResource(R.string.appearance_group_lyrics_behavior),
              items =
                listOfNotNull(
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.lyrics_click_change)),
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text(stringResource(R.string.lyrics_click_change)) },
                    description = { Text(stringResource(R.string.lyrics_click_change_desc)) },
                    trailingContent = {
                      Switch(
                        checked = lyricsClick,
                        onCheckedChange = onLyricsClickChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(id = if (lyricsClick) R.drawable.check else R.drawable.close),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onLyricsClickChange(!lyricsClick) },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.lyrics_auto_scroll)),
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text(stringResource(R.string.lyrics_auto_scroll)) },
                    description = { Text(stringResource(R.string.lyrics_auto_scroll_desc)) },
                    trailingContent = {
                      Switch(
                        checked = lyricsScroll,
                        onCheckedChange = onLyricsScrollChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (lyricsScroll) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onLyricsScrollChange(!lyricsScroll) },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.lyrics_swipe_to_change_song)),
                    icon = painterResource(R.drawable.swipe),
                    title = { Text(stringResource(R.string.lyrics_swipe_to_change_song)) },
                    description = { Text(stringResource(R.string.lyrics_swipe_to_change_song_desc)) },
                    trailingContent = {
                      Switch(
                        checked = swipeLyrics,
                        onCheckedChange = onSwipeLyricsChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(id = if (swipeLyrics) R.drawable.check else R.drawable.close),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onSwipeLyricsChange(!swipeLyrics) },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.lyrics_thumbnail_play_pause)),
                    icon = painterResource(R.drawable.play),
                    title = { Text(stringResource(R.string.lyrics_thumbnail_play_pause)) },
                    description = { Text(stringResource(R.string.lyrics_thumbnail_play_pause_desc)) },
                    trailingContent = {
                      Switch(
                        checked = enableLyricsThumbnailPlayPause,
                        onCheckedChange = onEnableLyricsThumbnailPlayPauseChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id =
                                  if (enableLyricsThumbnailPlayPause) R.drawable.check
                                  else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onEnableLyricsThumbnailPlayPauseChange(!enableLyricsThumbnailPlayPause) },
                  ),
                ),
            )
          }

          AppearanceSettingsSection.LIBRARY -> {
            AppearanceSettingsGroup(
              scrollState = scrollState,
              title = stringResource(R.string.appearance_group_navigation),
              items =
                listOfNotNull(
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.default_open_tab)),
                    icon = painterResource(R.drawable.nav_bar),
                    title = { Text(stringResource(R.string.default_open_tab)) },
                    description = {
                      Text(
                        when (defaultOpenTab) {
                          NavigationTab.HOME -> stringResource(R.string.home)
                          NavigationTab.SEARCH -> stringResource(R.string.search)
                          NavigationTab.LIBRARY -> stringResource(R.string.filter_library)
                        },
                      )
                    },
                    onClick = { showDefaultOpenTabDialog = true },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.default_lib_chips)),
                    icon = painterResource(R.drawable.tab),
                    title = { Text(stringResource(R.string.default_lib_chips)) },
                    description = {
                      Text(
                        when (defaultChip) {
                          LibraryFilter.SONGS -> stringResource(R.string.songs)
                          LibraryFilter.ARTISTS -> stringResource(R.string.artists)
                          LibraryFilter.ALBUMS -> stringResource(R.string.albums)
                          LibraryFilter.PLAYLISTS -> stringResource(R.string.playlists)
                          LibraryFilter.LIBRARY -> stringResource(R.string.filter_library)
                          LibraryFilter.LOCAL -> stringResource(R.string.filter_local)
                          LibraryFilter.SPOTIFY -> "Spotify"
                          LibraryFilter.PODCASTS -> stringResource(R.string.filter_podcasts)
                        },
                      )
                    },
                    onClick = { showDefaultChipDialog = true },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.listen_together_in_top_bar)),
                    icon = painterResource(R.drawable.group_outlined),
                    title = { Text(stringResource(R.string.listen_together_in_top_bar)) },
                    description = { Text(stringResource(R.string.listen_together_in_top_bar_desc)) },
                    trailingContent = {
                      Switch(
                        checked = listenTogetherInTopBar,
                        onCheckedChange = onListenTogetherInTopBarChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (listenTogetherInTopBar) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onListenTogetherInTopBarChange(!listenTogetherInTopBar) },
                  ),
                ),
            )
            AppearanceSettingsGroup(
              scrollState = scrollState,
              title = stringResource(R.string.appearance_group_layout),
              items =
                listOfNotNull(
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.grid_cell_size)),
                    icon = painterResource(R.drawable.grid_view),
                    title = { Text(stringResource(R.string.grid_cell_size)) },
                    description = {
                      Text(
                        when (gridItemSize) {
                          GridItemSize.BIG -> stringResource(R.string.big)
                          GridItemSize.SMALL -> stringResource(R.string.small)
                        },
                      )
                    },
                    onClick = { showGridSizeDialog = true },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.display_density)),
                    icon = painterResource(R.drawable.grid_view),
                    title = { Text(stringResource(R.string.display_density)) },
                    description = { Text(DensityScale.fromValue(densityScale).label) },
                    onClick = { showDensityScaleDialog = true },
                  ),
                ),
            )
            AppearanceSettingsGroup(
              scrollState = scrollState,
              title = stringResource(R.string.auto_playlists),
              items =
                listOfNotNull(
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.show_liked_playlist)),
                    icon = painterResource(R.drawable.favorite),
                    title = { Text(stringResource(R.string.show_liked_playlist)) },
                    description = { Text(stringResource(R.string.show_liked_playlist_desc)) },
                    trailingContent = {
                      Switch(
                        checked = showLikedPlaylist,
                        onCheckedChange = onShowLikedPlaylistChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (showLikedPlaylist) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onShowLikedPlaylistChange(!showLikedPlaylist) },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.show_downloaded_playlist)),
                    icon = painterResource(R.drawable.offline),
                    title = { Text(stringResource(R.string.show_downloaded_playlist)) },
                    description = { Text(stringResource(R.string.show_downloaded_playlist_desc)) },
                    trailingContent = {
                      Switch(
                        checked = showDownloadedPlaylist,
                        onCheckedChange = onShowDownloadedPlaylistChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (showDownloadedPlaylist) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onShowDownloadedPlaylistChange(!showDownloadedPlaylist) },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.action_exported)),
                    icon = painterResource(R.drawable.download),
                    title = { Text(stringResource(R.string.action_exported)) },
                    description = { Text(stringResource(R.string.action_exported_desc)) },
                    trailingContent = {
                      Switch(
                        checked = showExportedPlaylist,
                        onCheckedChange = onShowExportedPlaylistChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (showExportedPlaylist) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onShowExportedPlaylistChange(!showExportedPlaylist) },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.show_top_playlist)),
                    icon = painterResource(R.drawable.trending_up),
                    title = { Text(stringResource(R.string.show_top_playlist)) },
                    description = { Text(stringResource(R.string.show_top_playlist_desc)) },
                    trailingContent = {
                      Switch(
                        checked = showTopPlaylist,
                        onCheckedChange = onShowTopPlaylistChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (showTopPlaylist) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onShowTopPlaylistChange(!showTopPlaylist) },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.show_bottom_playlist)),
                    icon = painterResource(R.drawable.trending_down),
                    title = { Text(stringResource(R.string.show_bottom_playlist)) },
                    description = { Text(stringResource(R.string.show_bottom_playlist_desc)) },
                    trailingContent = {
                      Switch(
                        checked = showBottomPlaylist,
                        onCheckedChange = onShowBottomPlaylistChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (showBottomPlaylist) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onShowBottomPlaylistChange(!showBottomPlaylist) },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.show_cached_playlist)),
                    icon = painterResource(R.drawable.cached),
                    title = { Text(stringResource(R.string.show_cached_playlist)) },
                    description = { Text(stringResource(R.string.show_cached_playlist_desc)) },
                    trailingContent = {
                      Switch(
                        checked = showCachedPlaylist,
                        onCheckedChange = onShowCachedPlaylistChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (showCachedPlaylist) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onShowCachedPlaylistChange(!showCachedPlaylist) },
                  ),
                ),
            )
          }

          AppearanceSettingsSection.GESTURES -> {
            AppearanceSettingsGroup(
              scrollState = scrollState,
              title = stringResource(R.string.appearance_group_swipes),
              items =
                listOfNotNull(
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.enable_swipe_thumbnail)),
                    icon = painterResource(R.drawable.swipe),
                    title = { Text(stringResource(R.string.enable_swipe_thumbnail)) },
                    description = { Text(stringResource(R.string.enable_swipe_thumbnail_desc)) },
                    trailingContent = {
                      Switch(
                        checked = swipeThumbnail,
                        onCheckedChange = onSwipeThumbnailChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (swipeThumbnail) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onSwipeThumbnailChange(!swipeThumbnail) },
                  ),
                  if (swipeThumbnail)
                    Material3SettingsItem(
                      isHighlighted = (activeHighlightKey == stringResource(R.string.swipe_sensitivity)),
                      icon = painterResource(R.drawable.tune),
                      title = { Text(stringResource(R.string.swipe_sensitivity)) },
                      description = {
                        Text(
                          stringResource(
                            R.string.sensitivity_percentage,
                            (swipeSensitivity * 100).roundToInt(),
                          ),
                        )
                      },
                      onClick = { showSensitivityDialog = true },
                    )
                  else null,
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.swipe_song_to_add)),
                    icon = painterResource(R.drawable.swipe),
                    title = { Text(stringResource(R.string.swipe_song_to_add)) },
                    description = { Text(stringResource(R.string.swipe_song_to_add_desc)) },
                    trailingContent = {
                      Switch(
                        checked = swipeToSong,
                        onCheckedChange = onSwipeToSongChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(id = if (swipeToSong) R.drawable.check else R.drawable.close),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onSwipeToSongChange(!swipeToSong) },
                  ),
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.swipe_song_to_remove)),
                    icon = painterResource(R.drawable.swipe),
                    title = { Text(stringResource(R.string.swipe_song_to_remove)) },
                    description = { Text(stringResource(R.string.swipe_song_to_remove_desc)) },
                    trailingContent = {
                      Switch(
                        checked = swipeToRemoveSong,
                        onCheckedChange = onSwipeToRemoveSongChange,
                        thumbContent = {
                          Icon(
                            painter =
                              painterResource(
                                id = if (swipeToRemoveSong) R.drawable.check else R.drawable.close,
                              ),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                          )
                        },
                      )
                    },
                    onClick = { onSwipeToRemoveSongChange(!swipeToRemoveSong) },
                  ),
                ),
            )
            AppearanceSettingsGroup(
              scrollState = scrollState,
              title = stringResource(R.string.appearance_group_feedback),
              items =
                listOfNotNull(
                  Material3SettingsItem(
                    isHighlighted = (activeHighlightKey == stringResource(R.string.haptics)),
                    icon = painterResource(R.drawable.vibration),
                    title = { Text(stringResource(R.string.haptics)) },
                    description = { Text(stringResource(R.string.haptics_desc)) },
                    onClick = { navController.navigate("settings/appearance/haptics") },
                  ),
                ),
            )
          }
        }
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

  if (showEnlargedPreview) {
    Dialog(onDismissRequest = { showEnlargedPreview = false }) {
      val screenHeightDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
      PlayerLivePreview(
        state = previewState,
        highlightedPart = null,
        onPartClick = { showEnlargedPreview = false },
        scale = (screenHeightDp * 0.78f / 780f).coerceAtMost(0.9f),
        modifier = Modifier.clip(RoundedCornerShape(28.dp)),
      )
    }
  }

  TopAppBar(
    title = { Text(stringResource(section.titleRes)) },
    navigationIcon = {
      IconButton(onClick = navController::navigateUp, onLongClick = navController::backToMain) {
        Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
      }
    },
  )
}

/** The pages that make up Appearance settings. [HUB] is the landing page listing the others. */
enum class AppearanceSettingsSection(
  val id: String,
  @androidx.annotation.StringRes val titleRes: Int,
) {
  HUB("", R.string.appearance),
  PLAYER("player", R.string.appearance_section_player),
  LYRICS("lyrics", R.string.appearance_section_lyrics),
  LIBRARY("library", R.string.appearance_section_library),
  GESTURES("gestures", R.string.appearance_section_gestures);

  val route: String
    get() = if (id.isEmpty()) "settings/appearance" else "settings/appearance/section/$id"

  companion object {
    fun fromId(id: String?): AppearanceSettingsSection =
      entries.firstOrNull { it.id.isNotEmpty() && it.id == id } ?: HUB
  }
}

@Composable
private fun AppearanceSettingsGroup(
  title: String,
  scrollState: androidx.compose.foundation.ScrollState,
  items: List<Material3SettingsItem>,
) {
  if (items.isEmpty()) return
  Material3SettingsGroup(scrollState = scrollState, title = title, items = items)
  Spacer(modifier = Modifier.height(16.dp))
}

enum class DarkMode {
  ON,
  OFF,
  AUTO,
}

enum class NavigationTab {
  HOME,
  SEARCH,
  LIBRARY,
}

enum class LyricsPosition {
  LEFT,
  CENTER,
  RIGHT,
}

enum class PlayerTextAlignment {
  SIDED,
  CENTER,
}
