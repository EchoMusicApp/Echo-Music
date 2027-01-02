package echo.music.iad1tya.ui.screens.settings

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.ListenBrainzEnabledKey
import echo.music.iad1tya.constants.ListenBrainzTokenKey
import echo.music.iad1tya.ui.component.EchoSwitch
import echo.music.iad1tya.ui.component.IconButton
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.ui.component.PreferenceGroupTitle
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.ui.utils.backToMain
import echo.music.iad1tya.ui.utils.safeOpenUri
import echo.music.iad1tya.utils.rememberPreference
import kotlinx.coroutines.launch

private const val PREFS_NAME = "listenbrainz_prefs"
private const val KEY_USERNAME = "username"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListenBrainzSettingsScreen(navController: NavController) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val scrollState = rememberScrollState()
  val isNothing = MaterialTheme.isNothingTheme
  val nothingTokens = MaterialTheme.nothing
  val accentColor = if (isNothing) nothingTokens.accentRed else MaterialTheme.colorScheme.primary
  val onPrimaryColor = if (isNothing) Color.White else MaterialTheme.colorScheme.onPrimary
  val cardColor =
    if (isNothing) nothingTokens.surface1
    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
  val cardBorder = if (isNothing) BorderStroke(1.dp, nothingTokens.border) else null

  val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
  val (enabled, onEnabledChange) = rememberPreference(ListenBrainzEnabledKey, false)
  val (savedToken, onSavedTokenChange) = rememberPreference(ListenBrainzTokenKey, "")

  var tokenInput by remember(savedToken) { mutableStateOf(savedToken) }
  var username by remember { mutableStateOf(prefs.getString(KEY_USERNAME, null)) }
  var validating by remember { mutableStateOf(false) }
  var statusError by remember { mutableStateOf<String?>(null) }

  val isConnected = savedToken.isNotBlank()

  fun verifyAndSave() {
    val clean = tokenInput.trim()
    if (clean.isBlank()) {
      statusError = "Please paste your ListenBrainz user token"
      return
    }
    validating = true
    statusError = null
    scope.launch {
      val result = ListenBrainzManager.validateToken(clean)
      validating = false
      if (result.valid) {
        onSavedTokenChange(clean)
        onEnabledChange(true)
        username = result.userName
        prefs.edit().putString(KEY_USERNAME, result.userName).apply()
        val msg =
          if (!result.userName.isNullOrBlank()) "Connected as ${result.userName}"
          else "ListenBrainz token verified"
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
      } else {
        statusError = result.error ?: "Invalid token"
      }
    }
  }

  fun disconnect() {
    onSavedTokenChange("")
    onEnabledChange(false)
    tokenInput = ""
    username = null
    statusError = null
    prefs.edit().remove(KEY_USERNAME).apply()
    Toast.makeText(context, "Disconnected from ListenBrainz", Toast.LENGTH_SHORT).show()
  }

  Column(
    Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
      )
      .verticalScroll(scrollState)
      .padding(horizontal = 16.dp),
  ) {
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top),
      ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    // Connection group matching Echo Music's grouped settings style
    Material3SettingsGroup(
      scrollState = scrollState,
      title = "Connection",
      items =
        listOf(
          Material3SettingsItem(
            icon = painterResource(R.drawable.ic_listenbrainz),
            title = { Text("ListenBrainz Scrobbling") },
            description = {
              Text(
                when {
                  isConnected && !username.isNullOrBlank() -> "Connected as $username"
                  isConnected -> "Connected"
                  else -> "Not connected"
                },
                color =
                  if (isConnected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            },
            trailingContent = {
              EchoSwitch(
                checked = enabled,
                onCheckedChange = { newValue ->
                  if (newValue && savedToken.isBlank()) {
                    statusError = "Add and verify a user token first"
                  } else {
                    onEnabledChange(newValue)
                  }
                },
                thumbContent = {
                  Icon(
                    painter = painterResource(if (enabled) R.drawable.check else R.drawable.close),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = {
              if (!enabled && savedToken.isBlank()) {
                statusError = "Add and verify a user token first"
              } else {
                onEnabledChange(!enabled)
              }
            },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.link),
            title = { Text("Get your user token") },
            description = { Text("Open listenbrainz.org/settings") },
            trailingContent = {
              Icon(
                painter = painterResource(R.drawable.navigate_next),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(20.dp),
              )
            },
            onClick = { context.safeOpenUri("https://listenbrainz.org/settings/") },
          ),
        ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    PreferenceGroupTitle(title = "User Token")

    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(24.dp),
      color = cardColor,
      border = cardBorder,
      tonalElevation = 0.dp,
      shadowElevation = 0.dp,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        OutlinedTextField(
          value = tokenInput,
          onValueChange = {
            tokenInput = it
            statusError = null
          },
          label = { Text("User Token") },
          placeholder = { Text("Paste token from listenbrainz.org") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          shape = RoundedCornerShape(16.dp),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = accentColor,
              unfocusedBorderColor =
                if (isNothing) nothingTokens.border
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
              focusedLabelColor = accentColor,
            ),
          isError = statusError != null,
          supportingText =
            statusError?.let { err -> { Text(text = err, color = MaterialTheme.colorScheme.error) } },
          modifier = Modifier.fillMaxWidth(),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Button(
            onClick = { verifyAndSave() },
            enabled = !validating && tokenInput.isNotBlank(),
            shape = CircleShape,
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = accentColor,
                contentColor = onPrimaryColor,
              ),
            modifier = Modifier.weight(1f).height(46.dp),
          ) {
            if (validating) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = onPrimaryColor,
              )
              Spacer(Modifier.width(8.dp))
            }
            Text(
              text = if (isConnected) "Verify & Update" else "Connect",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
            )
          }

          if (isConnected) {
            OutlinedButton(
              onClick = { disconnect() },
              shape = CircleShape,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
              modifier = Modifier.height(46.dp),
            ) {
              Text(
                text = "Disconnect",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelLarge,
              )
            }
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(16.dp))

    PreferenceGroupTitle(title = "About")

    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(24.dp),
      color = cardColor,
      border = cardBorder,
      tonalElevation = 0.dp,
      shadowElevation = 0.dp,
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = stringResource(R.string.listenbrainz_scrobbling_description),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text =
            "Echo Music submits live 'playing now' updates and finished listens using api.listenbrainz.org/1/submit-listens. Your token stays on this device.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier =
            Modifier.clip(RoundedCornerShape(8.dp))
              .clickable {
                context.safeOpenUri(
                  "https://listenbrainz.readthedocs.io/en/latest/users/api/index.html",
                )
              }
              .padding(top = 4.dp, bottom = 2.dp),
        ) {
          Box(
            modifier =
              Modifier.size(6.dp).clip(CircleShape).background(accentColor),
          )
          Text(
            text = "Read ListenBrainz API docs",
            style = MaterialTheme.typography.labelMedium,
            color = accentColor,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(24.dp))
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
      ),
    )
  }

  TopAppBar(
    title = { Text("ListenBrainz") },
    navigationIcon = {
      IconButton(onClick = navController::navigateUp, onLongClick = navController::backToMain) {
        Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
      }
    },
  )
}
