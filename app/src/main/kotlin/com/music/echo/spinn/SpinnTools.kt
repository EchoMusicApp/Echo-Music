package echo.music.iad1tya.spinn

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.R

/** The extra tools Spinn adds. Both settings entry points are built from this list. */
enum class SpinnTool(
  val route: String,
  val title: String,
  val description: String,
  val icon: ImageVector,
) {
  STUDY("spinn/study", "Study mode", "Focus and break timer that controls your music", Icons.Rounded.Timer),
  ALARM("spinn/alarm", "Music alarm", "Wake up to your own playlist", Icons.Rounded.Alarm),
  DRIVE("spinn/drive", "Drive mode", "Big buttons for the road", Icons.Rounded.DirectionsCar),
  SHAKE("spinn/shake", "Shake to skip", "Shake the phone for the next song", Icons.Rounded.Vibration),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpinnToolScaffold(
  title: String,
  navController: NavController,
  content: @Composable ColumnScope.() -> Unit,
) {
  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        navigationIcon = {
          IconButton(onClick = { navController.navigateUp() }) {
            Icon(painterResource(R.drawable.arrow_back), contentDescription = "Back")
          }
        },
      )
    },
  ) { innerPadding ->
    Column(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .verticalScroll(rememberScrollState())
          // Leaves room for the mini player and the tab bar.
          .padding(start = 20.dp, end = 20.dp, bottom = 180.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      content = content,
    )
  }
}
