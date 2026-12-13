package echo.music.iad1tya.spinn

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavController
import echo.music.iad1tya.LocalPlayerConnection

/** Full screen, high contrast player: three huge targets and swipe to change song. */
@Composable
fun DriveScreen(navController: NavController) {
  Dialog(
    onDismissRequest = { navController.navigateUp() },
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    val view = LocalView.current
    DisposableEffect(view) {
      view.keepScreenOn = true
      onDispose { view.keepScreenOn = false }
    }
    DriveContent(onClose = { navController.navigateUp() })
  }
}

@Composable
private fun DriveContent(onClose: () -> Unit) {
  val connection = LocalPlayerConnection.current ?: return
  val metadata by connection.mediaMetadata.collectAsState()
  val isPlaying by connection.isPlaying.collectAsState()

  Column(
    modifier =
      Modifier.fillMaxSize()
        .pointerInput(connection) {
          var dragged = 0f
          detectHorizontalDragGestures(
            onDragStart = { dragged = 0f },
            onDragEnd = {
              if (dragged < -120f) connection.seekToNext()
              if (dragged > 120f) connection.seekToPrevious()
            },
          ) { _, amount ->
            dragged += amount
          }
        }
        .systemBarsPadding()
        .padding(20.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    IconButton(onClick = onClose, modifier = Modifier.align(Alignment.End).size(64.dp)) {
      Icon(Icons.Rounded.Close, "Close drive mode", Modifier.size(40.dp), tint = Color.White)
    }
    Spacer(Modifier.weight(0.5f))
    Text(
      text = metadata?.title ?: "Nothing playing",
      fontSize = 36.sp,
      lineHeight = 42.sp,
      fontWeight = FontWeight.Bold,
      color = Color.White,
      textAlign = TextAlign.Center,
      maxLines = 3,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = metadata?.artists?.joinToString { it.name }.orEmpty(),
      fontSize = 22.sp,
      color = MaterialTheme.colorScheme.primary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.weight(1f))
    FilledIconButton(
      onClick = connection::togglePlayPause,
      modifier = Modifier.fillMaxWidth().weight(2f),
      shape = RoundedCornerShape(48.dp),
    ) {
      Icon(
        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
        if (isPlaying) "Pause" else "Play",
        Modifier.size(120.dp),
      )
    }
    Spacer(Modifier.height(16.dp))
    Row(
      Modifier.fillMaxWidth().weight(1.2f),
      horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      SideButton(Icons.Rounded.SkipPrevious, "Previous") { connection.seekToPrevious() }
      SideButton(Icons.Rounded.SkipNext, "Next") { connection.seekToNext() }
    }
  }
}

@Composable
private fun RowScope.SideButton(icon: ImageVector, label: String, onClick: () -> Unit) {
  FilledIconButton(
    onClick = onClick,
    modifier = Modifier.weight(1f).fillMaxSize(),
    shape = RoundedCornerShape(32.dp),
    colors =
      IconButtonDefaults.filledIconButtonColors(
        containerColor = Color(0xFF2C2C2E),
        contentColor = Color.White,
      ),
  ) {
    Icon(icon, label, Modifier.size(72.dp))
  }
}
