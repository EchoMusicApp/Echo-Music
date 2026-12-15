package echo.music.iad1tya.spinn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.constants.SpinnUserNameKey
import echo.music.iad1tya.constants.SummaryMonthlyDayKey
import echo.music.iad1tya.constants.SummaryMonthlyOnKey
import echo.music.iad1tya.constants.SummaryWeeklyDayKey
import echo.music.iad1tya.constants.SummaryWeeklyOnKey
import echo.music.iad1tya.constants.SummaryYearlyOnKey
import echo.music.iad1tya.utils.rememberPreference
import java.time.LocalDate
import kotlinx.coroutines.launch

private val WeekDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpinnSummarySettingsScreen(navController: NavController) {
  val database = LocalDatabase.current
  val scope = rememberCoroutineScope()
  val userName by rememberPreference(SpinnUserNameKey, defaultValue = "")
  val (weeklyOn, setWeeklyOn) = rememberPreference(SummaryWeeklyOnKey, defaultValue = true)
  val (weeklyDay, setWeeklyDay) = rememberPreference(SummaryWeeklyDayKey, defaultValue = 7)
  val (monthlyOn, setMonthlyOn) = rememberPreference(SummaryMonthlyOnKey, defaultValue = true)
  val (monthlyDay, setMonthlyDay) = rememberPreference(SummaryMonthlyDayKey, defaultValue = 1)
  val (yearlyOn, setYearlyOn) = rememberPreference(SummaryYearlyOnKey, defaultValue = true)
  var preview by remember { mutableStateOf<SummaryData?>(null) }

  fun showPreview(period: SummaryPeriod) {
    scope.launch {
      val (from, to) = previewRange(period, LocalDate.now())
      preview = loadSummary(database, period, from, to)
    }
  }

  preview?.let { SpinnSummaryDialog(it, userName) { preview = null } }

  Column(
    Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal))
  ) {
    TopAppBar(
      title = { Text("Listening summary") },
      navigationIcon = {
        IconButton(onClick = navController::navigateUp) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
      },
      windowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
    )
    Column(
      Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        "A recap pops up when you open Spinn. Choose when you want it, and download it as a JPG.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      SummaryBlock(
        title = "Weekly summary",
        subtitle = "Shown on the day you pick, for the 7 days before it",
        enabled = weeklyOn,
        onEnabled = setWeeklyOn,
        onPreview = { showPreview(SummaryPeriod.WEEKLY) },
      ) {
        Text("Show it on", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
          WeekDays.forEachIndexed { index, label ->
            FilterChip(
              selected = weeklyDay == index + 1,
              onClick = { setWeeklyDay(index + 1) },
              label = { Text(label, maxLines = 1) },
              modifier = Modifier.weight(1f),
            )
          }
        }
      }

      SummaryBlock(
        title = "Monthly summary",
        subtitle = "Shown on the date you pick, for the month before it",
        enabled = monthlyOn,
        onEnabled = setMonthlyOn,
        onPreview = { showPreview(SummaryPeriod.MONTHLY) },
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text("Show it on date", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
          IconButton(onClick = { setMonthlyDay((monthlyDay - 1).coerceIn(1, 28)) }) {
            Icon(Icons.Rounded.Remove, contentDescription = "Earlier date")
          }
          Text("$monthlyDay", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
          IconButton(onClick = { setMonthlyDay((monthlyDay + 1).coerceIn(1, 28)) }) {
            Icon(Icons.Rounded.Add, contentDescription = "Later date")
          }
        }
        Text(
          "Dates go up to 28 so every month has the day.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      SummaryBlock(
        title = "Yearly summary",
        subtitle = "Shown as soon as the new year starts, for the year that ended",
        enabled = yearlyOn,
        onEnabled = setYearlyOn,
        onPreview = { showPreview(SummaryPeriod.YEARLY) },
      ) {}

      Spacer(Modifier.height(24.dp))
    }
  }
}

@Composable
private fun SummaryBlock(
  title: String,
  subtitle: String,
  enabled: Boolean,
  onEnabled: (Boolean) -> Unit,
  onPreview: () -> Unit,
  content: @Composable () -> Unit,
) {
  androidx.compose.material3.Surface(
    shape = RoundedCornerShape(24.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.fillMaxWidth(),
  ) {
      Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
              subtitle,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(checked = enabled, onCheckedChange = onEnabled)
        }
        content()
        TextButton(onClick = onPreview) { Text("Preview now") }
      }
  }
}
