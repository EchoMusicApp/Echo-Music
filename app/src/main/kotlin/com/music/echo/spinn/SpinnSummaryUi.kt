package echo.music.iad1tya.spinn

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val CardTop = Color(0xFF3B8CFF)
private val CardMid = Color(0xFF0A59F7)
private val CardBottom = Color(0xFF061E6B)

/** The recap card. It has no rounded corners of its own so that the saved picture is a clean rectangle. */
@Composable
fun SpinnSummaryCard(data: SummaryData, userName: String, modifier: Modifier = Modifier) {
  Column(
    modifier =
      modifier
        .background(Brush.verticalGradient(listOf(CardTop, CardMid, CardBottom)))
        .padding(horizontal = 24.dp, vertical = 22.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Box(
        Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(Color.White),
        contentAlignment = Alignment.Center,
      ) {
        Text("S", color = CardMid, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 20.sp)
      }
      Text(
        "Spinn",
        color = Color.White,
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        modifier = Modifier.padding(start = 10.dp).weight(1f),
      )
      Text(
        data.period.label.uppercase() + " RECAP",
        color = Color.White,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier =
          Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.2f)).padding(horizontal = 10.dp, vertical = 5.dp),
      )
    }

    Text(
      if (userName.isNotBlank()) "$userName's listening" else "Your listening",
      color = Color.White.copy(alpha = 0.85f),
      fontSize = 14.sp,
      modifier = Modifier.padding(top = 22.dp),
    )
    Text(data.rangeText, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
    Text(
      formatListeningTime(data.totalMs),
      color = Color.White,
      fontFamily = FontFamily.Serif,
      fontWeight = FontWeight.Bold,
      fontSize = 40.sp,
      modifier = Modifier.padding(top = 6.dp),
    )
    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
      Text("${data.songCount} songs", color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp)
      Text("${data.artistCount} artists", color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp)
    }

    val top = data.topSongs.firstOrNull()
    if (top != null) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
          Modifier.padding(top = 20.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.16f))
            .padding(10.dp),
      ) {
        AsyncImage(
          model = top.thumbnailUrl,
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.2f)),
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
          Text("TOP SONG", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
          Text(top.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(
            top.artistName.orEmpty(),
            color = Color.White.copy(alpha = 0.8f),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    if (data.topSongs.size > 1) {
      Text(
        "MORE FAVOURITES",
        color = Color.White.copy(alpha = 0.7f),
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
      )
      data.topSongs.drop(1).forEachIndexed { i, song ->
        Row(Modifier.padding(vertical = 2.dp)) {
          Text("${i + 2}", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, modifier = Modifier.width(22.dp))
          Text(song.title, color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }

    if (data.topArtists.isNotEmpty()) {
      Text(
        "TOP ARTISTS",
        color = Color.White.copy(alpha = 0.7f),
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp),
      )
      Text(
        data.topArtists.joinToString("  •  "),
        color = Color.White,
        fontSize = 13.sp,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }

    Spacer(Modifier.weight(1f))
    Text("Spinn  •  ΣTΣЯПITY", color = Color.White.copy(alpha = 0.55f), fontSize = 10.sp)
  }
}

private fun Bitmap.toJpegFile(context: Context, name: String): File {
  val dir = File(context.cacheDir, "images").apply { mkdirs() }
  val file = File(dir, "$name.jpg")
  file.outputStream().use { compress(Bitmap.CompressFormat.JPEG, 95, it) }
  return file
}

/** Saves the picture to Pictures/Spinn as a JPG. Returns false when Android refuses. */
private suspend fun saveJpgToGallery(context: Context, bitmap: Bitmap, name: String): Boolean =
  withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext false
    runCatching {
        val resolver = context.contentResolver
        val values =
          ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Spinn")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
          }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("refused")
        resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
          ?: error("no stream")
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        true
      }
      .getOrDefault(false)
  }

private fun shareJpg(context: Context, file: File) {
  val uri = FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)
  val send =
    Intent(Intent.ACTION_SEND).apply {
      type = "image/jpeg"
      putExtra(Intent.EXTRA_STREAM, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  context.startActivity(Intent.createChooser(send, "Share summary").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** The pop-up: the recap card with Download (JPG), Share and Close. */
@Composable
fun SpinnSummaryDialog(data: SummaryData, userName: String, onDismiss: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val layer = rememberGraphicsLayer()
  val fileName = remember(data) { "Spinn_${data.period.label}_${System.currentTimeMillis() / 1000}" }

  suspend fun exportBitmap(): Bitmap =
    layer.toImageBitmap().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
    Column(
      Modifier.fillMaxWidth().padding(horizontal = 20.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
        Modifier.width(320.dp)
          .height(520.dp)
          .clip(RoundedCornerShape(28.dp))
          .drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
          },
      ) {
        SpinnSummaryCard(data, userName, Modifier.fillMaxSize())
      }
      Row(
        Modifier.padding(top = 16.dp).width(320.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = {
            scope.launch {
              val bitmap = exportBitmap()
              if (saveJpgToGallery(context, bitmap, fileName)) {
                Toast.makeText(context, "Saved to Pictures/Spinn", Toast.LENGTH_SHORT).show()
              } else {
                // Older Android cannot save straight to the gallery, so let the user pick where.
                val file = withContext(Dispatchers.IO) { bitmap.toJpegFile(context, fileName) }
                shareJpg(context, file)
              }
            }
          },
          modifier = Modifier.weight(1f),
        ) {
          Text("Download JPG")
        }
        OutlinedButton(
          onClick = {
            scope.launch {
              val bitmap = exportBitmap()
              val file = withContext(Dispatchers.IO) { bitmap.toJpegFile(context, fileName) }
              shareJpg(context, file)
            }
          },
          modifier = Modifier.weight(1f),
        ) {
          Text("Share")
        }
      }
      Text(
        "Close",
        color = Color.White,
        style = MaterialTheme.typography.titleMedium,
        modifier =
          Modifier.padding(top = 12.dp).clip(CircleShape).clickable(onClick = onDismiss).padding(horizontal = 24.dp, vertical = 10.dp),
      )
    }
  }
}
