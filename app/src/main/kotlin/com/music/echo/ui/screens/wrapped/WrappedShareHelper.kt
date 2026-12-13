package com.music.echo.ui.screens.wrapped

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import echo.music.iad1tya.db.entities.Song
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val Song?.artistsText: String
  get() = this?.artists?.joinToString(", ") { it.name }?.ifBlank { null } ?: "Various Artists"

enum class WrappedPosterTheme(
  val displayName: String,
  val composeBg: Color,
  val composeBg2: Color,
  val composeAccent: Color,
  val composeHeadline: Color,
  val composeSecondary: Color,
) {
  VIOLET_MINT(
    "Neon Violet",
    Color(0xFF2810C0),
    Color(0xFF8B5CF6),
    Color(0xFF00F5D4),
    Color.White,
    Color(0xFFD8CCFF),
  ),
  OBSIDIAN(
    "Obsidian",
    Color(0xFF0D0D10),
    Color(0xFF3F3F46),
    Color(0xFFC6F432),
    Color.White,
    Color(0xFFA1A1AA),
  ),
  FIRE_RED(
    "Crimson Gold",
    Color(0xFFB3122E),
    Color(0xFFF97316),
    Color(0xFFFFDF00),
    Color.White,
    Color(0xFFFFD0D6),
  ),
  COBALT_BLUE(
    "Electric Cobalt",
    Color(0xFF1B2F7A),
    Color(0xFF0EA5E9),
    Color(0xFF7DD3FC),
    Color.White,
    Color(0xFFC7D7FB),
  ),
  SUNSET_ORANGE(
    "Sunset",
    Color(0xFFC2410C),
    Color(0xFFF59E0B),
    Color(0xFFFFF4D6),
    Color.White,
    Color(0xFFFFD9B8),
  ),
  BUBBLEGUM(
    "Bubblegum",
    Color(0xFFD0246F),
    Color(0xFFF472B6),
    Color(0xFFFFF0A3),
    Color.White,
    Color(0xFFFFD6E8),
  ),
  FOREST(
    "Forest",
    Color(0xFF053D2F),
    Color(0xFF10B981),
    Color(0xFFD9F99D),
    Color.White,
    Color(0xFFB4E6D2),
  ),
  PAPER(
    "Paper",
    Color(0xFFF3EEE4),
    Color(0xFFE4D6BE),
    Color(0xFFE4572E),
    Color(0xFF15120F),
    Color(0xFF5E5850),
  ),
}

object WrappedShareHelper {

  private const val INSTAGRAM_PACKAGE = "com.instagram.android"

  private fun Color.hex(): String = String.format("#%06X", 0xFFFFFF and toArgb())

  private fun cacheUri(context: Context, bitmap: Bitmap, name: String): Uri {
    val dir = File(context.cacheDir, "images").apply { mkdirs() }
    val file = File(dir, "${name}_${UUID.randomUUID()}.png")
    FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)
  }

  suspend fun saveToGallery(context: Context, bitmap: Bitmap, fileName: String): Boolean =
    withContext(Dispatchers.IO) {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext false
      runCatching {
          val resolver = context.contentResolver
          val values =
            ContentValues().apply {
              put(MediaStore.MediaColumns.DISPLAY_NAME, "$fileName.png")
              put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
              put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/Echo Music",
              )
              put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
          val uri =
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
              ?: error("MediaStore refused the image")
          resolver.openOutputStream(uri)?.use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
          } ?: error("No output stream")
          values.clear()
          values.put(MediaStore.MediaColumns.IS_PENDING, 0)
          resolver.update(uri, values, null, null)
          true
        }
        .getOrDefault(false)
    }

  suspend fun shareToInstagramStory(
    context: Context,
    card: Bitmap,
    topColor: Color,
    bottomColor: Color,
  ): Boolean {
    val uri =
      withContext(Dispatchers.IO) {
        cacheUri(context, roundCorners(card, card.width * 0.045f), "echo_wrapped_sticker")
      }
    val intent =
      Intent("com.instagram.share.ADD_TO_STORY").apply {
        setPackage(INSTAGRAM_PACKAGE)
        type = "image/png"
        putExtra("interactive_asset_uri", uri)
        putExtra("top_background_color", topColor.hex())
        putExtra("bottom_background_color", bottomColor.hex())
        putExtra("source_application", context.packageName)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    return try {
      context.grantUriPermission(INSTAGRAM_PACKAGE, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
      context.startActivity(intent)
      true
    } catch (_: ActivityNotFoundException) {
      false
    } catch (_: SecurityException) {
      false
    }
  }

  suspend fun shareImage(context: Context, bitmap: Bitmap, data: WrappedData) {
    shareImage(
      context = context,
      bitmap = bitmap,
      fileName = "echo_wrapped_${data.yearLabel}",
      caption =
        "My ${data.yearLabel} Wrapped on Echo Music\n" +
          "Top song: ${data.topSong?.title ?: "-"}\n" +
          "Top artist: ${data.topArtist?.title ?: "-"}",
    )
  }

  suspend fun shareImage(
    context: Context,
    bitmap: Bitmap,
    fileName: String,
    caption: String,
  ) {
    val uri = withContext(Dispatchers.IO) { cacheUri(context, bitmap, fileName) }
    val intent =
      Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, caption)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    context.startActivity(
      Intent.createChooser(intent, "Share Echo Wrapped").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
  }

  private fun roundCorners(source: Bitmap, radius: Float): Bitmap {
    val out = createBitmap(source.width, source.height)
    val paint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
      }
    Canvas(out)
      .drawRoundRect(
        RectF(0f, 0f, source.width.toFloat(), source.height.toFloat()),
        radius,
        radius,
        paint,
      )
    return out
  }
}
