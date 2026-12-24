package echo.music.iad1tya.echomusic

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import echo.music.iad1tya.MainActivity
import echo.music.iad1tya.R
import java.util.Calendar
import java.util.concurrent.TimeUnit
import timber.log.Timber

/**
 * Schedules and displays a one-time "Merry Christmas" notification with the holiday greeting
 * image on December 25th (once per calendar year).
 */
class ChristmasNotificationWorker(
  appContext: Context,
  workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

  override suspend fun doWork(): Result {
    val now = Calendar.getInstance()
    if (isChristmasDay(now)) {
      showGreetingIfNeeded(applicationContext, now.get(Calendar.YEAR))
    }
    return Result.success()
  }

  companion object {
    private const val CHANNEL_ID = "seasonal_greetings"
    private const val CHANNEL_NAME = "Seasonal Greetings"
    private const val NOTIFICATION_ID = 1225
    private const val WORK_NAME = "christmas_greeting_notification"
    private const val PREFS_NAME = "seasonal_greeting_prefs"
    private const val KEY_SENT_YEAR = "christmas_sent_year"

    /**
     * If today is December 25th and the greeting hasn't been shown this year, displays it
     * immediately. Otherwise schedules a one-time WorkManager job for December 25th at 9:00 AM
     * local time.
     */
    fun schedule(context: Context) {
      val appContext = context.applicationContext
      val now = Calendar.getInstance()
      val currentYear = now.get(Calendar.YEAR)

      if (isChristmasDay(now)) {
        showGreetingIfNeeded(appContext, currentYear)
        return
      }

      val target =
        Calendar.getInstance().apply {
          set(Calendar.MONTH, Calendar.DECEMBER)
          set(Calendar.DAY_OF_MONTH, 25)
          set(Calendar.HOUR_OF_DAY, 9)
          set(Calendar.MINUTE, 0)
          set(Calendar.SECOND, 0)
          set(Calendar.MILLISECOND, 0)
          if (timeInMillis <= now.timeInMillis) {
            add(Calendar.YEAR, 1)
          }
        }

      val delayMs = (target.timeInMillis - now.timeInMillis).coerceAtLeast(0L)
      val request =
        OneTimeWorkRequestBuilder<ChristmasNotificationWorker>()
          .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
          .build()

      try {
        WorkManager.getInstance(appContext)
          .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
      } catch (e: Exception) {
        Timber.w(e, "Failed to schedule Christmas greeting notification")
      }
    }

    private fun isChristmasDay(cal: Calendar): Boolean =
      cal.get(Calendar.MONTH) == Calendar.DECEMBER && cal.get(Calendar.DAY_OF_MONTH) == 25

    internal fun showGreetingIfNeeded(context: Context, year: Int): Boolean {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      if (prefs.getInt(KEY_SENT_YEAR, -1) == year) return false

      if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
          ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
      ) {
        return false
      }

      val nm = context.getSystemService(NotificationManager::class.java) ?: return false
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val channel =
          NotificationChannel(
              CHANNEL_ID,
              CHANNEL_NAME,
              NotificationManager.IMPORTANCE_DEFAULT,
            )
            .apply { description = "Holiday greetings and seasonal messages from Echo Music" }
        nm.createNotificationChannel(channel)
      }

      val intent =
        Intent(context, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
      val pending =
        PendingIntent.getActivity(
          context,
          NOTIFICATION_ID,
          intent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

      val greetingBitmap =
        BitmapFactory.decodeResource(context.resources, R.drawable.christmas_greeting)

      val builder =
        NotificationCompat.Builder(context, CHANNEL_ID)
          .setSmallIcon(R.drawable.ic_launcher_nobg)
          .setContentTitle("Merry Christmas! 🎄")
          .setContentText("Wishing you a joyful holiday filled with great music — Echo Music")
          .setPriority(NotificationCompat.PRIORITY_DEFAULT)
          .setContentIntent(pending)
          .setAutoCancel(true)

      if (greetingBitmap != null) {
        builder
          .setLargeIcon(greetingBitmap)
          .setStyle(
            NotificationCompat.BigPictureStyle()
              .bigPicture(greetingBitmap)
              .bigLargeIcon(null as Bitmap?),
          )
      }

      NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
      prefs.edit { putInt(KEY_SENT_YEAR, year) }
      return true
    }
  }
}
