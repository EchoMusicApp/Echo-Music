package echo.music.iad1tya.ui.component

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import echo.music.iad1tya.R
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.utils.SongCardData
import echo.music.iad1tya.utils.SongCardExporter
import echo.music.iad1tya.utils.SongCardRenderer
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape

private const val PREVIEW_WIDTH = 420

private enum class CardFormat {
  IMAGE,
  GIF,
}

/**
 * Minimal chooser shown when tapping Share: matches Echo Music's grouped smooth-corner aesthetic
 * and offers only "Share as card" and "Share as URL".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongShareOptionsDialog(
  onShareAsCard: () -> Unit,
  onShareAsUrl: () -> Unit,
  onDismiss: () -> Unit,
) {
  val isNothing = MaterialTheme.isNothingTheme
  val nothingTokens = MaterialTheme.nothing
  val accentColor = if (isNothing) nothingTokens.accentRed else MaterialTheme.colorScheme.primary
  val cardShape = if (isNothing) RoundedCornerShape(24.dp) else AbsoluteSmoothCornerShape(30.dp, 60)

  BasicAlertDialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth().widthIn(max = 380.dp),
      shape = cardShape,
      color =
        if (isNothing) nothingTokens.surface1
        else MaterialTheme.colorScheme.surfaceContainerHigh,
      border =
        BorderStroke(
          1.dp,
          if (isNothing) nothingTokens.border
          else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.24f),
        ),
      tonalElevation = if (isNothing) 0.dp else 6.dp,
      shadowElevation = 0.dp,
    ) {
      Column(
        modifier = Modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Header row matching WhatsNewDialog / UpdateAvailableDialog
        Row(
          modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = stringResource(R.string.share),
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "Choose how you want to share",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          Surface(
            onClick = onDismiss,
            shape = CircleShape,
            color =
              if (isNothing) nothingTokens.surface2
              else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.size(32.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                painter = painterResource(R.drawable.close),
                contentDescription = stringResource(R.string.close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
              )
            }
          }
        }

        // Signature Echo Music grouped-list option rows
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
          ShareOptionRow(
            iconRes = R.drawable.ic_share_card,
            title = "Share as card",
            subtitle = "Image or animated GIF",
            shape = leadingItemShape(),
            accentColor = accentColor,
            isNothing = isNothing,
            onClick = {
              onDismiss()
              onShareAsCard()
            },
          )

          ShareOptionRow(
            iconRes = R.drawable.link,
            title = "Share as URL",
            subtitle = "Send or copy the track link",
            shape = endItemShape(),
            accentColor = accentColor,
            isNothing = isNothing,
            onClick = {
              onDismiss()
              onShareAsUrl()
            },
          )
        }
      }
    }
  }
}

@Composable
private fun ShareOptionRow(
  iconRes: Int,
  title: String,
  subtitle: String,
  shape: RoundedCornerShape,
  accentColor: Color,
  isNothing: Boolean,
  onClick: () -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth().clip(shape).clickable(onClick = onClick),
    shape = shape,
    color =
      if (isNothing) MaterialTheme.nothing.surface2
      else MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Box(
        modifier =
          Modifier.size(40.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(accentColor.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          painter = painterResource(iconRes),
          contentDescription = null,
          tint = accentColor,
          modifier = Modifier.size(22.dp),
        )
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(1.dp),
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Icon(
        painter = painterResource(R.drawable.navigate_next),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

/**
 * "Share as card": minimal Spotify-style preview dialog letting the user share the track card as a
 * crisp PNG image or a looping animated GIF.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongShareCardDialog(song: SongCardData, onDismiss: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val isNothing = MaterialTheme.isNothingTheme
  val nothingTokens = MaterialTheme.nothing
  val accentColor = if (isNothing) nothingTokens.accentRed else MaterialTheme.colorScheme.primary
  val cardShape = if (isNothing) RoundedCornerShape(24.dp) else AbsoluteSmoothCornerShape(28.dp, 60)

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

  BasicAlertDialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth().widthIn(max = 380.dp),
      shape = cardShape,
      color =
        if (isNothing) nothingTokens.surface1
        else MaterialTheme.colorScheme.surfaceContainerHigh,
      border =
        BorderStroke(
          1.dp,
          if (isNothing) nothingTokens.border
          else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
        ),
      tonalElevation = if (isNothing) 0.dp else 4.dp,
      shadowElevation = 0.dp,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
      ) {
        // Minimal header row: title + circular dismiss button
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = stringResource(R.string.share_card_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Surface(
            onClick = onDismiss,
            shape = CircleShape,
            color =
              if (isNothing) nothingTokens.surface2
              else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(32.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                painter = painterResource(R.drawable.close),
                contentDescription = stringResource(R.string.close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
              )
            }
          }
        }

        Spacer(Modifier.height(16.dp))

        // Tall clean 9:16 card preview
        Surface(
          shape = RoundedCornerShape(22.dp),
          color =
            if (isNothing) nothingTokens.canvas
            else MaterialTheme.colorScheme.surfaceContainerLow,
          border =
            BorderStroke(
              1.dp,
              if (isNothing) nothingTokens.border
              else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
            ),
          modifier = Modifier.height(380.dp).aspectRatio(9f / 16f),
        ) {
          Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            val frame = preview
            if (frame != null) {
              Image(
                bitmap = frame,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
              )
            } else {
              CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                strokeWidth = 2.5.dp,
                color = accentColor,
              )
            }
          }
        }

        Spacer(Modifier.height(18.dp))

        if (working == CardFormat.GIF) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
          ) {
            LinearProgressIndicator(
              progress = { progress },
              modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
              color = accentColor,
              trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
              text = stringResource(R.string.share_card_creating, (progress * 100).toInt()),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        } else {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Button(
              onClick = { share(CardFormat.IMAGE) },
              enabled = renderer != null && working == null,
              shape = CircleShape,
              elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = accentColor,
                  contentColor =
                    if (isNothing) Color.White else MaterialTheme.colorScheme.onPrimary,
                ),
              modifier = Modifier.weight(1f).height(46.dp),
            ) {
              Text(
                text = "Image",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
              )
            }

            FilledTonalButton(
              onClick = { share(CardFormat.GIF) },
              enabled = renderer != null && working == null,
              shape = CircleShape,
              colors =
                ButtonDefaults.filledTonalButtonColors(
                  containerColor =
                    if (isNothing) nothingTokens.surface2
                    else MaterialTheme.colorScheme.secondaryContainer,
                  contentColor =
                    if (isNothing) nothingTokens.textPrimary
                    else MaterialTheme.colorScheme.onSecondaryContainer,
                ),
              modifier = Modifier.weight(1f).height(46.dp),
            ) {
              Text(
                text = "GIF",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
              )
            }
          }

          Spacer(Modifier.height(10.dp))

          Text(
            text = stringResource(R.string.share_card_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 6.dp),
          )
        }
      }
    }
  }
}
