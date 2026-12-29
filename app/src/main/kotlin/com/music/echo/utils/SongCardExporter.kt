package echo.music.iad1tya.utils

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.core.content.FileProvider
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import echo.music.iad1tya.R
import echo.music.iad1tya.ui.utils.resize
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Creates the files behind "Share as card" and hands them to the system share sheet. */
object SongCardExporter {
  /** Width of the still image; the height follows from the 9:16 shape. */
  const val IMAGE_WIDTH = 1080

  /** 540 x 960 at 12.5 fps (a GIF's delay is in hundredths of a second), looping every 5.76 s. */
  const val GIF_WIDTH = 540
  const val GIF_FRAMES = 72
  const val GIF_FRAME_DELAY_MS = 80
  const val GIF_LOOP_MS = GIF_FRAMES * GIF_FRAME_DELAY_MS

  const val MIME_PNG = "image/png"
  const val MIME_GIF = "image/gif"

  private const val FILE_PREFIX = "echo-card-"
  private const val KEEP_SHARED_MS = 24L * 60 * 60 * 1000

  /** Loads the cover and builds the renderer. Call from a background dispatcher. */
  suspend fun createRenderer(context: Context, data: SongCardData): SongCardRenderer =
    withContext(Dispatchers.Default) {
      val cover = loadCover(context, data.thumbnailUrl)
      SongCardRenderer(
        title = data.title,
        artist = data.artist,
        cover = cover,
        brand = context.getString(R.string.app_name),
        tagline = context.getString(R.string.share_card_tagline),
      )
    }

  private suspend fun loadCover(context: Context, url: String?): Bitmap? {
    if (url.isNullOrBlank()) return null
    return try {
      val request =
        ImageRequest.Builder(context).data(url.resize(1200, 1200)).allowHardware(false).build()
      val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
      result?.image?.toBitmap()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }
  }

  /** Writes the still card as a PNG into the cache and returns its content URI. */
  suspend fun saveImage(context: Context, renderer: SongCardRenderer, id: String): Uri =
    withContext(Dispatchers.Default) {
      val bitmap = renderer.render(IMAGE_WIDTH, SongCardRenderer.STILL_POSITION)
      try {
        val file = newCacheFile(context, id, "png")
        try {
          val written =
            FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
          if (!written) throw IOException("Could not write the card image")
        } catch (e: Throwable) {
          file.delete()
          throw e
        }
        uriFor(context, file)
      } finally {
        bitmap.recycle()
      }
    }

  /** Writes the looping card as a GIF into the cache. [onProgress] goes from 0 to 1. */
  suspend fun saveGif(
    context: Context,
    renderer: SongCardRenderer,
    id: String,
    onProgress: (Float) -> Unit,
  ): Uri =
    withContext(Dispatchers.Default) {
      val scopeContext = currentCoroutineContext()
      val width = GIF_WIDTH
      val height = SongCardRenderer.heightFor(width)
      val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
      try {
        val canvas = Canvas(bitmap)
        val file = newCacheFile(context, id, "gif")
        try {
          BufferedOutputStream(FileOutputStream(file)).use { out ->
            GifEncoder.encode(
              out = out,
              width = width,
              height = height,
              frameCount = GIF_FRAMES,
              frameDelayMs = GIF_FRAME_DELAY_MS,
              renderFrame = { index, pixels ->
                scopeContext.ensureActive()
                renderer.draw(canvas, width, index / GIF_FRAMES.toFloat())
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
              },
              onProgress = onProgress,
            )
          }
        } catch (e: Throwable) {
          file.delete()
          throw e
        }
        uriFor(context, file)
      } finally {
        bitmap.recycle()
      }
    }

  fun share(context: Context, uri: Uri, mimeType: String, link: String) {
    val send =
      Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, link)
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    val chooser =
      Intent.createChooser(send, null).apply {
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    context.startActivity(chooser)
  }

  private fun newCacheFile(context: Context, id: String, extension: String): File {
    val dir = File(context.cacheDir, "images").apply { mkdirs() }
    // Every export gets its own file, so a card already handed to another app is never replaced.
    // Old cards are dropped only once the receiving app has had plenty of time to read them.
    val cutoff = System.currentTimeMillis() - KEEP_SHARED_MS
    dir
      .listFiles { file -> file.name.startsWith(FILE_PREFIX) && file.lastModified() < cutoff }
      ?.forEach { it.delete() }
    val safeId = id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifEmpty { "song" }
    return File(dir, "$FILE_PREFIX$safeId-${System.currentTimeMillis()}.$extension")
  }

  private fun uriFor(context: Context, file: File): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)
}
