package echo.music.iad1tya.spinn

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShakeScreen(navController: NavController) {
  val context = LocalContext.current
  var enabled by remember { mutableStateOf(ShakeSettings.isEnabled(context)) }
  var level by remember { mutableIntStateOf(ShakeSettings.level(context)) }
  var testCount by remember { mutableIntStateOf(0) }

  DisposableEffect(context) {
    val detector = ShakeDetector(context) { testCount++ }
    detector.start()
    onDispose { detector.stop() }
  }

  SpinnToolScaffold("Shake to skip", navController) {
    Spacer(Modifier.height(24.dp))
    Icon(
      Icons.Rounded.Vibration,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.primary,
      modifier = Modifier.size(140.dp).rotate(if (testCount % 2 == 0) -12f else 12f),
    )
    Text("Shakes detected here: $testCount")
    Spacer(Modifier.height(32.dp))

    Card(shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
      Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Skip song on shake", Modifier.weight(1f))
        Switch(
          enabled,
          onCheckedChange = {
            enabled = it
            ShakeSettings.setEnabled(context, it)
          },
        )
      }
    }

    Spacer(Modifier.height(24.dp))
    Text("Sensitivity", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
      ShakeSettings.levels.forEachIndexed { index, name ->
        SegmentedButton(
          selected = level == index,
          onClick = {
            level = index
            ShakeSettings.setLevel(context, index)
          },
          shape = SegmentedButtonDefaults.itemShape(index, ShakeSettings.levels.size),
        ) {
          Text(name)
        }
      }
    }
  }
}
