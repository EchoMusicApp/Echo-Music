package echo.music.iad1tya.spinn

import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import echo.music.iad1tya.LocalPlayerConnection

private val presets = listOf(25 to 5, 50 to 10, 15 to 3)

@Composable
fun StudyScreen(navController: NavController) {
  val connection = LocalPlayerConnection.current
  val state by StudyTimer.state.collectAsState()
  var preset by rememberSaveable { mutableIntStateOf(0) }
  var rounds by rememberSaveable { mutableIntStateOf(4) }
  val (focus, rest) = presets[preset]
  val idle = state.phase == StudyTimer.Phase.IDLE

  val shownMs = if (idle) focus * 60_000L else state.remainingMs
  val progress = if (idle || state.phaseMs == 0L) 1f else state.remainingMs.toFloat() / state.phaseMs
  val seconds = (shownMs + 999) / 1000

  SpinnToolScaffold("Study mode", navController) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val accent =
      if (state.phase == StudyTimer.Phase.BREAK) MaterialTheme.colorScheme.tertiary
      else MaterialTheme.colorScheme.primary

    Box(
      modifier = Modifier.fillMaxWidth(0.82f).aspectRatio(1f).padding(8.dp),
      contentAlignment = Alignment.Center,
    ) {
      Canvas(Modifier.fillMaxSize()) {
        val width = 18.dp.toPx()
        val arcSize = Size(size.width - width, size.height - width)
        val topLeft = Offset(width / 2, width / 2)
        val stroke = Stroke(width, cap = StrokeCap.Round)
        drawArc(track, 135f, 270f, false, topLeft, arcSize, style = stroke)
        drawArc(accent, 135f, 270f * progress, false, topLeft, arcSize, style = stroke)
      }
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
          text =
            when (state.phase) {
              StudyTimer.Phase.IDLE -> "READY"
              StudyTimer.Phase.FOCUS -> "FOCUS"
              StudyTimer.Phase.BREAK -> "BREAK"
            },
          style = MaterialTheme.typography.labelLarge,
          color = accent,
        )
        Text(
          text = "%02d:%02d".format(seconds / 60, seconds % 60),
          fontSize = 56.sp,
          fontWeight = FontWeight.Light,
        )
        if (!idle) Text("Round ${state.round} of ${state.rounds}")
      }
    }

    Spacer(Modifier.height(20.dp))

    if (idle) {
      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        presets.forEachIndexed { index, (focusMin, breakMin) ->
          FilterChip(
            selected = preset == index,
            onClick = { preset = index },
            label = { Text("$focusMin / $breakMin") },
          )
        }
      }
      Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { if (rounds > 1) rounds-- }) { Text("−", fontSize = 24.sp) }
        Text("$rounds rounds")
        TextButton(onClick = { if (rounds < 8) rounds++ }) { Text("+", fontSize = 24.sp) }
      }
      Spacer(Modifier.height(12.dp))
      Button(
        onClick = { connection?.let { StudyTimer.start(it.service, focus, rest, rounds) } },
        enabled = connection != null,
        modifier = Modifier.fillMaxWidth().height(56.dp),
      ) {
        Text("Start session")
      }
      Spacer(Modifier.height(12.dp))
      Text(
        "Pehle koi song queue mein lagao. Focus mein music chalega, break mein ruk jayega.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = StudyTimer::skipPhase) { Text("Skip phase") }
        Button(onClick = StudyTimer::stop) { Text("End session") }
      }
    }
  }
}
