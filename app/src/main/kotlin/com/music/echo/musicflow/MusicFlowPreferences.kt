package echo.music.iad1tya.musicflow

import androidx.datastore.preferences.core.Preferences
import echo.music.iad1tya.constants.CanvasThumbnailAnimationKey
import echo.music.iad1tya.constants.DataSaverEnabledKey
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

data class MusicFlowPreferences(
  val enabled: Boolean = true,
  val autoplay: Boolean = true,
  val autoNext: Boolean = true,
  val animatedBackground: Boolean = false,
  val lyrics: Boolean = true,
  val cellularPrefetch: Boolean = true,
  val hideRecent: Boolean = true,
  val dataSaver: Boolean = false,
  val defaultVideoMode: Boolean = false,
  val cardCornerRadiusDp: Int = 24,
  val cardMaxSizeDp: Int = 310,
  val backgroundBlurDp: Int = 80,
  val showActionPanel: Boolean = true,
  val showModeToggle: Boolean = true,
  val showAlbumInfo: Boolean = true,
  val showTransportControls: Boolean = true,
  val doubleTapLike: Boolean = true,
  val hapticsEnabled: Boolean = true,
) {
  companion object {
    fun from(preferences: Preferences) =
      MusicFlowPreferences(
        enabled = preferences[MusicFlowEnabledKey] ?: true,
        autoplay = preferences[MusicFlowAutoplayKey] ?: true,
        autoNext = preferences[MusicFlowAutoNextKey] ?: true,
        animatedBackground =
          preferences[MusicFlowAnimatedBackgroundKey]
            ?: preferences[CanvasThumbnailAnimationKey]
            ?: false,
        lyrics = preferences[MusicFlowLyricsKey] ?: true,
        cellularPrefetch = preferences[MusicFlowCellularPrefetchKey] ?: true,
        hideRecent = preferences[MusicFlowHideRecentKey] ?: true,
        dataSaver = preferences[DataSaverEnabledKey] ?: false,
        defaultVideoMode = preferences[MusicFlowDefaultVideoModeKey] ?: false,
        cardCornerRadiusDp = preferences[MusicFlowCardCornerRadiusKey] ?: 24,
        cardMaxSizeDp = preferences[MusicFlowCardSizeKey] ?: 310,
        backgroundBlurDp = preferences[MusicFlowBackgroundBlurKey] ?: 80,
        showActionPanel = preferences[MusicFlowShowActionPanelKey] ?: true,
        showModeToggle = preferences[MusicFlowShowModeToggleKey] ?: true,
        showAlbumInfo = preferences[MusicFlowShowAlbumInfoKey] ?: true,
        showTransportControls = preferences[MusicFlowShowTransportControlsKey] ?: true,
        doubleTapLike = preferences[MusicFlowDoubleTapLikeKey] ?: true,
        hapticsEnabled = preferences[MusicFlowHapticsKey] ?: true,
      )
  }
}
