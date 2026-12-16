/** Metrolist Project (C) 2026 Licensed under GPL-3.0 | See git history for contributors */
package echo.music.iad1tya.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
import dagger.hilt.android.AndroidEntryPoint
import echo.music.iad1tya.R
import echo.music.iad1tya.playback.MusicService
import javax.inject.Inject

/**
 * AppWidgetProvider for the Blocky widget: a resizable pixel-art player with a day and night sky
 * that matches the in-app Blocky theme. Rendering lives in [EchoMusicWidgetManager].
 *
 * While the player service runs it keeps the widget up to date. When it does not, this receiver
 * draws an idle state itself (sky for the current hour, the layout for the widget's size and
 * working buttons) without starting the service.
 */
@AndroidEntryPoint
class EchoBlockyWidgetReceiver : MusicWidgetReceiver() {
  @Inject lateinit var widgetManager: EchoMusicWidgetManager

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    if (MusicService.isRunning) {
      super.onUpdate(context, appWidgetManager, appWidgetIds)
    } else {
      renderIdle(context, appWidgetIds)
    }
  }

  override fun onAppWidgetOptionsChanged(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetId: Int,
    newOptions: Bundle,
  ) {
    super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
    if (!MusicService.isRunning) renderIdle(context, intArrayOf(appWidgetId))
  }

  private fun renderIdle(context: Context, appWidgetIds: IntArray) {
    runCatching {
      widgetManager.updateBlockyWidgets(
        widgetIds = appWidgetIds,
        title = context.getString(R.string.app_name),
        artist = "",
        blockyArt = null,
        isPlaying = false,
        isLiked = false,
        duration = 0L,
        currentPosition = 0L,
      )
    }
  }
}
