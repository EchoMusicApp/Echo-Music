package echo.music.iad1tya.spinn

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import echo.music.iad1tya.MainActivity
import echo.music.iad1tya.R
import java.util.Calendar

data class MusicAlarmConfig(
  val enabled: Boolean = false,
  val hour: Int = 6,
  val minute: Int = 30,
  val daily: Boolean = true,
  /** Blank means liked songs. */
  val playlistId: String = "",
  val playlistName: String = "Liked songs",
)

object MusicAlarm {
  private const val PREFS = "spinn_alarm"
  private const val CHANNEL = "spinn_alarm"
  const val NOTIFICATION_ID = 7301
  const val ACTION_FIRE = "echo.music.iad1tya.spinn.ALARM"

  fun load(context: Context): MusicAlarmConfig {
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val defaults = MusicAlarmConfig()
    return MusicAlarmConfig(
      enabled = prefs.getBoolean("enabled", defaults.enabled),
      hour = prefs.getInt("hour", defaults.hour),
      minute = prefs.getInt("minute", defaults.minute),
      daily = prefs.getBoolean("daily", defaults.daily),
      playlistId = prefs.getString("playlistId", null) ?: defaults.playlistId,
      playlistName = prefs.getString("playlistName", null) ?: defaults.playlistName,
    )
  }

  fun save(context: Context, config: MusicAlarmConfig) {
    context
      .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .edit()
      .putBoolean("enabled", config.enabled)
      .putInt("hour", config.hour)
      .putInt("minute", config.minute)
      .putBoolean("daily", config.daily)
      .putString("playlistId", config.playlistId)
      .putString("playlistName", config.playlistName)
      .apply()
    if (config.enabled) schedule(context, nextTrigger(config)) else cancel(context)
  }

  fun canScheduleExact(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
      context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

  fun nextTrigger(config: MusicAlarmConfig): Long {
    val time =
      Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, config.hour)
        set(Calendar.MINUTE, config.minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
      }
    if (time.timeInMillis <= System.currentTimeMillis()) time.add(Calendar.DAY_OF_YEAR, 1)
    return time.timeInMillis
  }

  fun schedule(context: Context, triggerAt: Long) {
    if (!canScheduleExact(context)) return
    val show =
      PendingIntent.getActivity(
        context,
        1,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    context
      .getSystemService(AlarmManager::class.java)
      .setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, show), fireIntent(context))
  }

  private fun cancel(context: Context) {
    context.getSystemService(AlarmManager::class.java).cancel(fireIntent(context))
  }

  private fun fireIntent(context: Context): PendingIntent =
    PendingIntent.getBroadcast(
      context,
      0,
      Intent(context, MusicAlarmReceiver::class.java).setAction(ACTION_FIRE),
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

  fun showRinging(context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java)
    val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    manager.createNotificationChannel(
      NotificationChannel(CHANNEL, "Music alarm", NotificationManager.IMPORTANCE_HIGH).apply {
        setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        enableVibration(true)
      },
    )
    val open =
      PendingIntent.getActivity(
        context,
        2,
        Intent(context, AlarmRingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val notification =
      Notification.Builder(context, CHANNEL)
        .setSmallIcon(R.drawable.ic_launcher_nobg)
        .setContentTitle("Spinn alarm")
        .setContentText("Tap to play your music")
        .setCategory(Notification.CATEGORY_ALARM)
        .setContentIntent(open)
        .setFullScreenIntent(open, true)
        .setOngoing(true)
        .build()
    // Keeps sounding until the alarm screen opens, even if the system only shows a banner.
    notification.flags = notification.flags or Notification.FLAG_INSISTENT
    manager.notify(NOTIFICATION_ID, notification)
  }
}

/** Fires the alarm and restores it after a reboot, app update or clock change. */
class MusicAlarmReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val config = MusicAlarm.load(context)
    if (intent.action == MusicAlarm.ACTION_FIRE) {
      MusicAlarm.showRinging(context)
      if (config.daily) {
        MusicAlarm.schedule(context, MusicAlarm.nextTrigger(config))
      } else {
        MusicAlarm.save(context, config.copy(enabled = false))
      }
    } else if (config.enabled) {
      MusicAlarm.schedule(context, MusicAlarm.nextTrigger(config))
    }
  }
}
