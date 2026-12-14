package echo.music.iad1tya.playback

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.FileProvider
import echo.music.iad1tya.playback.mix.MixDiagLog
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Shares the mix's diagnostic log ([MixDiagLog]) as one text file, through the app's FileProvider. */
object MixLogExport {
  fun share(context: Context) {
    val app = context.applicationContext
    Thread({
      val text = runCatching { MixDiagLog.snapshot(File(app.filesDir, "mixlog")) }.getOrDefault("")
      val main = Handler(Looper.getMainLooper())
      if (text.isEmpty()) {
        main.post { Toast.makeText(context, "The Mix log is empty", Toast.LENGTH_SHORT).show() }
        return@Thread
      }
      val name = "mix-log-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".txt"
      // The cache dir is one of the FileProvider's paths.
      val dir = File(app.cacheDir, "mixlog").apply { mkdirs() }
      dir.listFiles()?.forEach { it.delete() }
      val file = File(dir, name)
      file.writeText(text)
      val uri = FileProvider.getUriForFile(app, app.packageName + ".FileProvider", file)
      val send =
        Intent(Intent.ACTION_SEND)
          .setType("text/plain")
          .putExtra(Intent.EXTRA_STREAM, uri)
          .putExtra(Intent.EXTRA_SUBJECT, name)
          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      main.post {
        context.startActivity(Intent.createChooser(send, "Export Mix log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      }
    }, "MixLogExport").start()
  }
}
