package echo.music.iad1tya.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.navigation.NavController
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.CanvasThumbnailAnimationKey
import echo.music.iad1tya.constants.MusicFlowAnimatedBackgroundKey
import echo.music.iad1tya.constants.MusicFlowAutoNextKey
import echo.music.iad1tya.constants.MusicFlowAutoplayKey
import echo.music.iad1tya.constants.MusicFlowBackgroundBlurKey
import echo.music.iad1tya.constants.MusicFlowCardCornerRadiusKey
import echo.music.iad1tya.constants.MusicFlowCardSizeKey
import echo.music.iad1tya.constants.MusicFlowCellularPrefetchKey
import echo.music.iad1tya.constants.MusicFlowDefaultVideoModeKey
import echo.music.iad1tya.constants.MusicFlowDoubleTapLikeKey
import echo.music.iad1tya.constants.MusicFlowEnabledKey
import echo.music.iad1tya.constants.MusicFlowHapticsKey
import echo.music.iad1tya.constants.MusicFlowHideRecentKey
import echo.music.iad1tya.constants.MusicFlowLyricsKey
import echo.music.iad1tya.constants.MusicFlowShowActionPanelKey
import echo.music.iad1tya.constants.MusicFlowShowAlbumInfoKey
import echo.music.iad1tya.constants.MusicFlowShowModeToggleKey
import echo.music.iad1tya.constants.MusicFlowShowTransportControlsKey
import echo.music.iad1tya.ui.component.EchoSwitch
import echo.music.iad1tya.ui.component.IconButton
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.ui.utils.backToMain
import echo.music.iad1tya.utils.rememberPreference

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicFlowSettings(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
) {
  val scrollState = rememberScrollState()
  val (inheritedCanvas) = rememberPreference(CanvasThumbnailAnimationKey, defaultValue = false)

  var showCornerDialog by remember { mutableStateOf(false) }
  var showSizeDialog by remember { mutableStateOf(false) }
  var showBlurDialog by remember { mutableStateOf(false) }

  val (cardCorner, setCardCorner) =
    rememberPreference(MusicFlowCardCornerRadiusKey, defaultValue = 24)
  val (cardSize, setCardSize) = rememberPreference(MusicFlowCardSizeKey, defaultValue = 310)
  val (bgBlur, setBgBlur) = rememberPreference(MusicFlowBackgroundBlurKey, defaultValue = 80)

  val cornerOptions =
    listOf(
      8 to R.string.music_flow_card_corner_sharp,
      16 to R.string.music_flow_card_corner_soft,
      24 to R.string.music_flow_card_corner_rounded,
      36 to R.string.music_flow_card_corner_pill,
    )
  val sizeOptions =
    listOf(
      240 to R.string.music_flow_card_size_compact,
      280 to R.string.music_flow_card_size_medium,
      310 to R.string.music_flow_card_size_large,
    )
  val blurOptions =
    listOf(
      0 to R.string.music_flow_bg_blur_none,
      40 to R.string.music_flow_bg_blur_soft,
      80 to R.string.music_flow_bg_blur_deep,
      120 to R.string.music_flow_bg_blur_ultra,
    )

  @Composable
  fun toggle(
    key: Preferences.Key<Boolean>,
    default: Boolean,
    icon: Int,
    title: Int,
    description: Int,
  ): Material3SettingsItem {
    val (checked, onCheckedChange) = rememberPreference(key, defaultValue = default)
    return Material3SettingsItem(
      icon = painterResource(icon),
      title = { Text(stringResource(title)) },
      description = { Text(stringResource(description)) },
      trailingContent = { EchoSwitch(checked = checked, onCheckedChange = onCheckedChange) },
      onClick = { onCheckedChange(!checked) },
    )
  }

  val general =
    listOf(
      toggle(
        MusicFlowEnabledKey,
        true,
        R.drawable.swipe_vertical,
        R.string.music_flow_enable,
        R.string.music_flow_enable_description,
      ),
      toggle(
        MusicFlowAutoplayKey,
        true,
        R.drawable.play,
        R.string.music_flow_autoplay,
        R.string.music_flow_autoplay_description,
      ),
      toggle(
        MusicFlowAutoNextKey,
        true,
        R.drawable.skip_next,
        R.string.music_flow_auto_next,
        R.string.music_flow_auto_next_description,
      ),
      toggle(
        MusicFlowHideRecentKey,
        true,
        R.drawable.history,
        R.string.music_flow_hide_recent,
        R.string.music_flow_hide_recent_description,
      ),
      toggle(
        MusicFlowDefaultVideoModeKey,
        false,
        R.drawable.ic_smart_display,
        R.string.music_flow_default_video,
        R.string.music_flow_default_video_description,
      ),
    )

  val layoutVisuals =
    listOf(
      Material3SettingsItem(
        icon = painterResource(R.drawable.crop),
        title = { Text(stringResource(R.string.music_flow_card_corner)) },
        description = {
          Text(
            stringResource(
              cornerOptions.firstOrNull { it.first == cardCorner }?.second
                ?: R.string.music_flow_card_corner_rounded,
            ),
          )
        },
        onClick = { showCornerDialog = true },
      ),
      Material3SettingsItem(
        icon = painterResource(R.drawable.grid_view),
        title = { Text(stringResource(R.string.music_flow_card_size)) },
        description = {
          Text(
            stringResource(
              sizeOptions.firstOrNull { it.first == cardSize }?.second
                ?: R.string.music_flow_card_size_large,
            ),
          )
        },
        onClick = { showSizeDialog = true },
      ),
      Material3SettingsItem(
        icon = painterResource(R.drawable.palette),
        title = { Text(stringResource(R.string.music_flow_bg_blur)) },
        description = {
          Text(
            stringResource(
              blurOptions.firstOrNull { it.first == bgBlur }?.second
                ?: R.string.music_flow_bg_blur_deep,
            ),
          )
        },
        onClick = { showBlurDialog = true },
      ),
      toggle(
        MusicFlowAnimatedBackgroundKey,
        inheritedCanvas,
        R.drawable.graphic_eq,
        R.string.music_flow_animated_background,
        R.string.music_flow_animated_background_description,
      ),
      toggle(
        MusicFlowLyricsKey,
        true,
        R.drawable.lyrics,
        R.string.music_flow_lyrics,
        R.string.music_flow_lyrics_description,
      ),
      toggle(
        MusicFlowCellularPrefetchKey,
        true,
        R.drawable.music_note,
        R.string.music_flow_cellular_prefetch,
        R.string.music_flow_cellular_prefetch_description,
      ),
    )

  val interaction =
    listOf(
      toggle(
        MusicFlowShowActionPanelKey,
        true,
        R.drawable.visibility,
        R.string.music_flow_show_actions,
        R.string.music_flow_show_actions_description,
      ),
      toggle(
        MusicFlowShowModeToggleKey,
        true,
        R.drawable.tune,
        R.string.music_flow_show_mode_toggle,
        R.string.music_flow_show_mode_toggle_description,
      ),
      toggle(
        MusicFlowShowAlbumInfoKey,
        true,
        R.drawable.album,
        R.string.music_flow_show_album_info,
        R.string.music_flow_show_album_info_description,
      ),
      toggle(
        MusicFlowShowTransportControlsKey,
        true,
        R.drawable.speed,
        R.string.music_flow_show_transport,
        R.string.music_flow_show_transport_description,
      ),
      toggle(
        MusicFlowDoubleTapLikeKey,
        true,
        R.drawable.favorite,
        R.string.music_flow_double_tap_like,
        R.string.music_flow_double_tap_like_description,
      ),
      toggle(
        MusicFlowHapticsKey,
        true,
        R.drawable.vibration,
        R.string.music_flow_haptics,
        R.string.music_flow_haptics_description,
      ),
    )

  if (showCornerDialog) {
    IntOptionDialog(
      title = stringResource(R.string.music_flow_card_corner),
      options = cornerOptions.map { it.first to stringResource(it.second) },
      selectedValue = cardCorner,
      onSelect = {
        setCardCorner(it)
        showCornerDialog = false
      },
      onDismiss = { showCornerDialog = false },
    )
  }

  if (showSizeDialog) {
    IntOptionDialog(
      title = stringResource(R.string.music_flow_card_size),
      options = sizeOptions.map { it.first to stringResource(it.second) },
      selectedValue = cardSize,
      onSelect = {
        setCardSize(it)
        showSizeDialog = false
      },
      onDismiss = { showSizeDialog = false },
    )
  }

  if (showBlurDialog) {
    IntOptionDialog(
      title = stringResource(R.string.music_flow_bg_blur),
      options = blurOptions.map { it.first to stringResource(it.second) },
      selectedValue = bgBlur,
      onSelect = {
        setBgBlur(it)
        showBlurDialog = false
      },
      onDismiss = { showBlurDialog = false },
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
    Material3SettingsGroup(
      scrollState = scrollState,
      title = stringResource(R.string.music_flow_discover),
      items = general,
    )
    Spacer(modifier = Modifier.height(16.dp))
    Material3SettingsGroup(
      scrollState = scrollState,
      title = stringResource(R.string.music_flow_section_layout),
      items = layoutVisuals,
    )
    Spacer(modifier = Modifier.height(16.dp))
    Material3SettingsGroup(
      scrollState = scrollState,
      title = stringResource(R.string.music_flow_section_interaction),
      items = interaction,
    )
    Spacer(modifier = Modifier.height(16.dp))
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
      ),
    )
  }

  TopAppBar(
    title = { Text(stringResource(R.string.music_flow_discover)) },
    navigationIcon = {
      IconButton(onClick = navController::navigateUp, onLongClick = navController::backToMain) {
        Icon(
          painterResource(R.drawable.arrow_back),
          contentDescription = stringResource(R.string.back_button_desc),
        )
      }
    },
    scrollBehavior = scrollBehavior,
  )
}

@Composable
private fun IntOptionDialog(
  title: String,
  options: List<Pair<Int, String>>,
  selectedValue: Int,
  onSelect: (Int) -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(text = title, style = MaterialTheme.typography.titleLarge) },
    text = {
      Column {
        options.forEach { (value, label) ->
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
              Modifier.fillMaxWidth().clickable { onSelect(value) }.padding(vertical = 8.dp),
          ) {
            RadioButton(selected = value == selectedValue, onClick = { onSelect(value) })
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
    },
  )
}
