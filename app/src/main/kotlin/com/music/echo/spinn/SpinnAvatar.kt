package echo.music.iad1tya.spinn

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import echo.music.iad1tya.constants.SpinnAvatarKey
import echo.music.iad1tya.constants.SpinnUserNameKey
import echo.music.iad1tya.utils.rememberPreference
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The profile picture, or the user's initial when none has been chosen. */
@Composable
fun SpinnAvatar(size: Dp, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
  val path by rememberPreference(SpinnAvatarKey, defaultValue = "")
  val name by rememberPreference(SpinnUserNameKey, defaultValue = "")
  // A restored backup can name a picture that is not on this phone.
  val file = remember(path) { path.takeIf { it.isNotEmpty() }?.let(::File)?.takeIf { it.exists() } }
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier
        .size(size)
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.primary)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
  ) {
    if (file != null) {
      AsyncImage(
        model = file,
        contentDescription = "Profile photo",
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Text(
        text = name.trim().take(1).uppercase().ifEmpty { "S" },
        color = MaterialTheme.colorScheme.onPrimary,
        fontWeight = FontWeight.Bold,
        fontSize = (size.value * 0.42f).sp,
      )
    }
  }
}

/** Saves a square copy of the picked photo into app storage and returns its path, or null. */
suspend fun saveSpinnAvatar(context: Context, uri: Uri): String? =
  withContext(Dispatchers.IO) {
    runCatching {
        // Coil applies the photo's EXIF rotation while decoding.
        val result =
          context.imageLoader.execute(
            ImageRequest.Builder(context).data(uri).size(1024).allowHardware(false).build(),
          )
        val source = result.image?.toBitmap() ?: return@runCatching null
        val side = minOf(source.width, source.height)
        val square =
          Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, 512, 512, true)
        val target = File(context.filesDir, "spinn_avatar_${System.currentTimeMillis()}.jpg")
        target.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        context.filesDir
          .listFiles { f -> f.name.startsWith("spinn_avatar_") && f != target }
          ?.forEach { it.delete() }
        target.absolutePath
      }
      .getOrNull()
  }
