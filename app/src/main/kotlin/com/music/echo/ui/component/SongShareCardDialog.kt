package echo.music.iad1tya.ui.component

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.R
import echo.music.iad1tya.utils.SongCardData
import echo.music.iad1tya.utils.SongCardExporter
import echo.music.iad1tya.utils.SongCardRenderer
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREVIEW_WIDTH = 360

private enum class CardFormat {
  IMAGE,
  GIF,
}

/**
 * "Share as card": shows the card (moving, like the GIF) and lets the user send it as a still image
 * or as an animated GIF.
 */
@Composable
fun SongShareCardDialog(song: SongCardData, onDismiss: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  var renderer by remember(song) { mutableStateOf<SongCardRenderer?>(null) }
  var working by remember { mutableStateOf<CardFormat?>(null) }
  var progress by remember { mutableFloatStateOf(0f) }

  LaunchedEffect(song) { renderer = SongCardExporter.createRenderer(context, song) }

  // The preview plays the same loop as the GIF; it holds still while a file is being made.
  val preview by
    produceState<ImageBitmap?>(null, renderer, working) {
      val card = renderer ?: return@produceState
      val start = System.nanoTime()
      while (isActive && working == null) {
        val elapsedMs = (System.nanoTime() - start) / 1_000_000
        val loopMs = SongCardExporter.GIF_LOOP_MS
        val position = (elapsedMs % loopMs) / loopMs.toFloat()
        value =
          withContext(Dispatchers.Default) { card.render(PREVIEW_WIDTH, position).asImageBitmap() }
        delay(33)
      }
    }

  fun share(format: CardFormat) {
    val card = renderer ?: return
    if (working != null) return
    working = format
    progress = 0f
    scope.launch {
      try {
        val uri =
          when (format) {
            CardFormat.IMAGE -> SongCardExporter.saveImage(context, card, song.id)
            CardFormat.GIF ->
              SongCardExporter.saveGif(context, card, song.id) { progress = it }
          }
        val mime =
          if (format == CardFormat.GIF) SongCardExporter.MIME_GIF else SongCardExporter.MIME_PNG
        SongCardExporter.share(context, uri, mime, song.link)
        onDismiss()
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        Toast.makeText(context, R.string.share_card_failed, Toast.LENGTH_SHORT).show()
        working = null
      }
    }
  }

  DefaultDialog(
    onDismiss = onDismiss,
    title = { Text(stringResource(R.string.share_card_title)) },
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.verticalScroll(rememberScrollState()),
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier.height(340.dp)
            .aspectRatio(9f / 16f)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
      ) {
        val frame = preview
        if (frame != null) {
          Image(
            bitmap = frame,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
        }
      }

      Spacer(Modifier.height(20.dp))

      if (working == CardFormat.GIF) {
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Text(
          text = stringResource(R.string.share_card_creating, (progress * 100).toInt()),
          style = MaterialTheme.typography.bodyMedium,
        )
      } else {
        Button(
          onClick = { share(CardFormat.IMAGE) },
          enabled = renderer != null && working == null,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(stringResource(R.string.share_card_image))
        }
        Spacer(Modifier.height(8.dp))
        FilledTonalButton(
          onClick = { share(CardFormat.GIF) },
          enabled = renderer != null && working == null,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(stringResource(R.string.share_card_gif))
        }
        Spacer(Modifier.height(12.dp))
        Text(
          text = stringResource(R.string.share_card_note),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }

      Spacer(Modifier.height(8.dp))
      TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
    }
  }
}
