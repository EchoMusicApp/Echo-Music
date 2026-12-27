package echo.music.iad1tya.ui.screens.settings

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.App
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.InnerTubeCookieKey
import echo.music.iad1tya.constants.SpotifySpDcKey
import echo.music.iad1tya.spotify.SpotifySessionManager
import echo.music.iad1tya.ui.component.IconButton
import echo.music.iad1tya.ui.component.PreferenceGroupTitle
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.ui.utils.backToMain
import echo.music.iad1tya.utils.InnerTubeXResolver
import echo.music.iad1tya.utils.rememberPreference
import kotlin.system.exitProcess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class FixStepStatus {
  PENDING,
  RUNNING,
  DONE,
  SKIPPED,
}

private data class FixStep(
  val title: String,
  val status: FixStepStatus = FixStepStatus.PENDING,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TroubleshootScreen(
  navController: NavController,
  @Suppress("UNUSED_PARAMETER") scrollBehavior: TopAppBarScrollBehavior,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val isNothing = MaterialTheme.isNothingTheme
  val nothingTokens = MaterialTheme.nothing
  val accentColor = if (isNothing) nothingTokens.accentRed else MaterialTheme.colorScheme.primary
  val onPrimaryColor = if (isNothing) Color.White else MaterialTheme.colorScheme.onPrimary
  val cardColor =
    if (isNothing) nothingTokens.surface1 else MaterialTheme.colorScheme.surfaceContainerHigh
  val cardBorder = if (isNothing) BorderStroke(1.dp, nothingTokens.border) else null

  val (innerTubeCookie) = rememberPreference(InnerTubeCookieKey, "")
  val (spotifySpDc) = rememberPreference(SpotifySpDcKey, "")

  val hasAccountSession = innerTubeCookie.isNotBlank()
  val hasSpotifySession = spotifySpDc.isNotBlank()

  var isRunning by remember { mutableStateOf(false) }
  var progress by remember { mutableFloatStateOf(0f) }
  var statusText by remember { mutableStateOf<String?>(null) }
  var showSignOutConfirm by remember { mutableStateOf(false) }
  val steps = remember {
    mutableStateListOf(
      FixStep("Checking active sessions"),
      FixStep("Clearing stale sign-in (Keep Data)"),
      FixStep("Disconnecting Spotify"),
      FixStep("Resetting playback resolver"),
      FixStep("Restarting Echo Music"),
    )
  }

  fun fixMusicStuck() {
    if (isRunning) return
    isRunning = true
    progress = 0.05f
    statusText = "Starting fix..."
    for (i in steps.indices) {
      steps[i] = steps[i].copy(status = FixStepStatus.PENDING)
    }

    scope.launch {
      steps[0] = steps[0].copy(status = FixStepStatus.RUNNING)
      delay(300)
      steps[0] = steps[0].copy(status = FixStepStatus.DONE)
      progress = 0.25f

      steps[1] = steps[1].copy(status = FixStepStatus.RUNNING)
      statusText = "Clearing stale sign-in session..."
      withContext(Dispatchers.IO) { App.forgetAccount(context) }
      delay(350)
      steps[1] =
        steps[1].copy(status = if (hasAccountSession) FixStepStatus.DONE else FixStepStatus.SKIPPED)
      progress = 0.50f

      steps[2] = steps[2].copy(status = FixStepStatus.RUNNING)
      if (hasSpotifySession) {
        statusText = "Disconnecting Spotify..."
        withContext(Dispatchers.IO) { SpotifySessionManager.clearSession(context) }
        delay(350)
        steps[2] = steps[2].copy(status = FixStepStatus.DONE)
      } else {
        delay(200)
        steps[2] = steps[2].copy(status = FixStepStatus.SKIPPED)
      }
      progress = 0.75f

      steps[3] = steps[3].copy(status = FixStepStatus.RUNNING)
      statusText = "Resetting playback resolver..."
      withContext(Dispatchers.IO) { InnerTubeXResolver.onSessionChanged() }
      delay(300)
      steps[3] = steps[3].copy(status = FixStepStatus.DONE)
      progress = 0.90f

      steps[4] = steps[4].copy(status = FixStepStatus.RUNNING)
      statusText = "Restarting Echo Music..."
      delay(700)
      steps[4] = steps[4].copy(status = FixStepStatus.DONE)
      progress = 1f

      withContext(Dispatchers.Main) {
        val launchIntent =
          context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
          }
        if (launchIntent != null) {
          context.startActivity(launchIntent)
        }
        exitProcess(0)
      }
    }
  }

  Column(
    Modifier.fillMaxSize()
      .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal))
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp),
  ) {
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top),
      ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    PreferenceGroupTitle(title = "Playback")

    // Add future troubleshoot items below as additional TroubleshootIssueCard entries.
    TroubleshootIssueCard(
      title = "Music is stuck or not playing",
      subtitle =
        "Clears stale sign-in session (Keep Data), disconnects Spotify if connected, and restarts the app.",
      isRunning = isRunning,
      progress = progress,
      statusText = statusText,
      steps = steps,
      accentColor = accentColor,
      cardColor = cardColor,
      cardBorder = cardBorder,
      onPrimaryColor = onPrimaryColor,
      onFixClick = {
        // Step 2 signs the account out. Only do that after the user says so.
        if (hasAccountSession) showSignOutConfirm = true else fixMusicStuck()
      },
    )

    Spacer(modifier = Modifier.height(16.dp))

    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
      ),
    )
  }

  if (showSignOutConfirm) {
    AlertDialog(
      onDismissRequest = { showSignOutConfirm = false },
      title = { Text(stringResource(R.string.troubleshoot_sign_out_title)) },
      text = { Text(stringResource(R.string.troubleshoot_sign_out_message)) },
      confirmButton = {
        TextButton(
          onClick = {
            showSignOutConfirm = false
            fixMusicStuck()
          }
        ) { Text(stringResource(R.string.troubleshoot_sign_out_confirm)) }
      },
      dismissButton = {
        TextButton(onClick = { showSignOutConfirm = false }) {
          Text(stringResource(android.R.string.cancel))
        }
      },
    )
  }

  TopAppBar(
    title = { Text("Troubleshoot") },
    navigationIcon = {
      IconButton(
        onClick = navController::navigateUp,
        onLongClick = navController::backToMain,
      ) {
        Icon(
          painterResource(R.drawable.arrow_back),
          contentDescription = null,
        )
      }
    },
  )
}

@Composable
private fun TroubleshootIssueCard(
  title: String,
  subtitle: String,
  isRunning: Boolean,
  progress: Float,
  statusText: String?,
  steps: List<FixStep>,
  accentColor: Color,
  cardColor: Color,
  cardBorder: BorderStroke?,
  onPrimaryColor: Color,
  onFixClick: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth().animateContentSize(),
    shape = RoundedCornerShape(24.dp),
    colors = CardDefaults.cardColors(containerColor = cardColor),
    border = cardBorder,
    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Button(
          onClick = onFixClick,
          enabled = !isRunning,
          shape = CircleShape,
          elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
          colors =
            ButtonDefaults.buttonColors(
              containerColor = accentColor,
              contentColor = onPrimaryColor,
            ),
        ) {
          if (isRunning) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = onPrimaryColor,
            )
          } else {
            Text(
              text = "Fix",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }
      }

      AnimatedVisibility(visible = isRunning) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
            color = accentColor,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
          )
          statusText?.let {
            Text(
              text = it,
              style = MaterialTheme.typography.labelSmall,
              color = accentColor,
              fontWeight = FontWeight.SemiBold,
            )
          }
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            steps.forEach { step ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Box(modifier = Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                  when (step.status) {
                    FixStepStatus.PENDING -> {
                      Box(
                        modifier =
                          Modifier.size(6.dp)
                            .clip(CircleShape)
                            .background(
                              MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                            ),
                      )
                    }
                    FixStepStatus.RUNNING -> {
                      CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = accentColor,
                      )
                    }
                    FixStepStatus.DONE -> {
                      Icon(
                        painter = painterResource(R.drawable.check),
                        contentDescription = "Done",
                        tint = accentColor,
                        modifier = Modifier.size(15.dp),
                      )
                    }
                    FixStepStatus.SKIPPED -> {
                      Icon(
                        painter = painterResource(R.drawable.check),
                        contentDescription = "Skipped",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(15.dp),
                      )
                    }
                  }
                }
                Text(
                  text = step.title,
                  style = MaterialTheme.typography.bodySmall,
                  color =
                    if (step.status == FixStepStatus.SKIPPED)
                      MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }
      }
    }
  }
}
