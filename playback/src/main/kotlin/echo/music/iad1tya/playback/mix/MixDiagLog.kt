package echo.music.iad1tya.playback.mix

import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * The mix's own diagnostic log, in a file of the app's storage: logcat lost every line of a car test
 * (the audio DSP writes ~130k lines and the buffer held 5 h). Mix plans and results, underruns,
 * audio tracks lost and made again, decoders taken back by Android, audio outputs, Android Auto,
 * the charger, audio focus.
 *
 * [log] only queues the line: it is called from the playback thread (the mix sink's events), where
 * a disk write would itself be an underrun. One background thread writes, flushing every 2 s, into
 * [FILE] up to [MAX_BYTES], then [FILE] becomes [OLD_FILE] (the one before is dropped).
 */
object MixDiagLog {
  private const val FILE = "mix.log"
  private const val OLD_FILE = "mix.1.log"
  private const val MAX_BYTES = 2L * 1024 * 1024
  /** Lines waiting beyond this are dropped (a stuck disk must not grow the heap). */
  private const val MAX_QUEUED = 5_000

  private val queue = LinkedBlockingQueue<String>(MAX_QUEUED)
  @Volatile private var dir: File? = null
  private val stamp = ThreadLocal.withInitial { SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US) }

  /** Starts the writer on [directory] (the app's files dir + "/mixlog"). Once; later calls do nothing. */
  @Synchronized
  fun init(directory: File) {
    if (dir != null) return
    directory.mkdirs()
    dir = directory
    Thread({ writeLoop(directory) }, "MixDiagLog").apply {
      isDaemon = true
      priority = Thread.MIN_PRIORITY
      start()
    }
    log("log", "--- started ---")
  }

  /** Queues one line, "[tag] message", with the wall-clock time of the call. */
  fun log(tag: String, message: String) {
    queue.offer("${stamp.get()!!.format(Date())} [$tag] $message")
  }

  /** An exception with what Android says of a codec's (a decoder taken back by the resource manager). */
  fun codecText(e: Throwable): String {
    val ce = generateSequence(e) { it.cause }.filterIsInstance<android.media.MediaCodec.CodecException>().firstOrNull()
    return "${e.javaClass.simpleName}: ${e.message}" +
      (ce?.let { " [CodecException ${it.errorCode}, transient ${it.isTransient}, recoverable ${it.isRecoverable}]" } ?: "")
  }

  /** Both files of [directory], oldest first, as one text (for the export). Not on the main thread. */
  fun snapshot(directory: File): String {
    val d = dir ?: directory
    // What is still queued is written first, so the export has the last lines.
    if (dir != null) Thread.sleep(300)
    return buildString {
      for (name in listOf(OLD_FILE, FILE)) {
        val f = File(d, name)
        if (f.exists()) append(runCatching { f.readText() }.getOrDefault(""))
      }
    }
  }

  private fun writeLoop(d: File) {
    var file = File(d, FILE)
    var writer: FileWriter? = null
    var lastFlush = System.currentTimeMillis()
    while (true) {
      val line = runCatching { queue.poll(250, TimeUnit.MILLISECONDS) }.getOrNull()
      try {
        if (line != null) {
          if (writer == null) writer = FileWriter(file, true)
          writer.write(line)
          writer.write("\n")
          // Everything already waiting, in one go.
          while (true) {
            val more = queue.poll() ?: break
            writer.write(more)
            writer.write("\n")
          }
        }
        val now = System.currentTimeMillis()
        if (writer != null && (line == null || now - lastFlush >= 2_000)) {
          writer.flush()
          lastFlush = now
          if (file.length() > MAX_BYTES) {
            writer.close()
            writer = null
            val old = File(d, OLD_FILE)
            old.delete()
            file.renameTo(old)
            file = File(d, FILE)
          }
        }
      } catch (_: Exception) {
        runCatching { writer?.close() }
        writer = null
      }
    }
  }
}
