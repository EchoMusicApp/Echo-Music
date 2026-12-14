package echo.music.iad1tya.spinn

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import echo.music.iad1tya.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Suggests a short break after an hour of listening. */
object EarCare {
  private const val PREFS = "spinn_ear_care"
  private const val CHANNEL = "spinn_ear_care"
  private const val LIMIT_MINUTES = 60
  private const val RESET_AFTER_PAUSED_MINUTES = 5

  private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  fun isEnabled(context: Context) = prefs(context).getBoolean("enabled", false)

  fun setEnabled(context: Context, enabled: Boolean) =
    prefs(context).edit().putBoolean("enabled", enabled).apply()

  /** Checks once a minute, so it costs next to nothing while the music service is alive. */
  fun watch(context: Context, scope: CoroutineScope, isPlaying: () -> Boolean) {
    scope.launch {
      var listened = 0
      var paused = 0
      while (isActive) {
        delay(60_000)
        if (isPlaying()) {
          listened++
          paused = 0
        } else if (++paused >= RESET_AFTER_PAUSED_MINUTES) {
          listened = 0
        }
        if (listened >= LIMIT_MINUTES) {
          listened = 0
          if (isEnabled(context)) remind(context)
        }
      }
    }
  }

  private fun remind(context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(
      NotificationChannel(CHANNEL, "Ear break reminder", NotificationManager.IMPORTANCE_DEFAULT),
    )
    val notification =
      android.app.Notification.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.play)
        .setContentTitle("Give your ears a break")
        .setContentText("You have been listening for an hour. Rest for five minutes.")
        .setAutoCancel(true)
        .build()
    runCatching { manager.notify(7301, notification) }
  }
}
