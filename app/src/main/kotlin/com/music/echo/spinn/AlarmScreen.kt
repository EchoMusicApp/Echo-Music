package echo.music.iad1tya.spinn

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import echo.music.iad1tya.LocalDatabase

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmScreen(navController: NavController) {
  val context = LocalContext.current
  val database = LocalDatabase.current
  val playlists by
    remember(database) { database.playlistsByNameAsc() }.collectAsState(initial = emptyList())
  var config by remember { mutableStateOf(MusicAlarm.load(context)) }
  var picking by remember { mutableStateOf(false) }
  val notificationPermission =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

  fun update(new: MusicAlarmConfig) {
    if (new.enabled && !MusicAlarm.canScheduleExact(context)) {
      Toast.makeText(context, "Allow \"Alarms & reminders\" for Spinn", Toast.LENGTH_LONG).show()
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.startActivity(
          Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.parse("package:${context.packageName}"),
          ),
        )
      }
      return
    }
    if (
      new.enabled &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
          PackageManager.PERMISSION_GRANTED
    ) {
      // The alarm rings through a notification.
      notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    config = new
    MusicAlarm.save(context, new)
  }

  SpinnToolScaffold("Music alarm", navController) {
    Card(
      shape = RoundedCornerShape(36.dp),
      modifier = Modifier.fillMaxWidth().clickable { picking = true },
    ) {
      Column(Modifier.padding(28.dp).fillMaxWidth()) {
        val hour =
          if (DateFormat.is24HourFormat(context)) config.hour
          else ((config.hour + 11) % 12) + 1
        val suffix =
          if (DateFormat.is24HourFormat(context)) "" else if (config.hour < 12) " AM" else " PM"
        Text(
          "%d:%02d%s".format(hour, config.minute, suffix),
          fontSize = 60.sp,
          fontWeight = FontWeight.Light,
        )
        Text("Tap to change time", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Text("Alarm on", Modifier.weight(1f))
          Switch(config.enabled, onCheckedChange = { update(config.copy(enabled = it)) })
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Text("Repeat every day", Modifier.weight(1f))
          Switch(config.daily, onCheckedChange = { update(config.copy(daily = it)) })
        }
      }
    }

    Spacer(Modifier.height(24.dp))
    Text(
      "Wake me with",
      style = MaterialTheme.typography.titleMedium,
      modifier = Modifier.fillMaxWidth(),
    )

    val choices =
      listOf("" to "Liked songs") + playlists.map { it.playlist.id to it.playlist.name }
    choices.forEach { (id, name) ->
      val select = { update(config.copy(playlistId = id, playlistName = name)) }
      Row(
        Modifier.fillMaxWidth().clickable(onClick = select).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        RadioButton(selected = config.playlistId == id, onClick = select)
        Text(name)
      }
    }

    Spacer(Modifier.height(16.dp))
    Text(
      "Offline jagne ke liye playlist download kar lo. Music na chale to phone ka alarm tone bajega.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }

  if (picking) {
    val pickerState =
      rememberTimePickerState(config.hour, config.minute, DateFormat.is24HourFormat(context))
    AlertDialog(
      onDismissRequest = { picking = false },
      confirmButton = {
        TextButton(
          onClick = {
            picking = false
            update(
              config.copy(hour = pickerState.hour, minute = pickerState.minute, enabled = true),
            )
          },
        ) {
          Text("Set")
        }
      },
      dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
      text = { TimePicker(state = pickerState) },
    )
  }
}
