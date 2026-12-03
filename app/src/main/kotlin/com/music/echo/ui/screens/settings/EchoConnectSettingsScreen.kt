package echo.music.iad1tya.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.lansync.LanSyncManager
import echo.music.iad1tya.ui.component.IconButton
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.ui.utils.backToMain
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EchoConnectSettingsScreen(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
) {
  val context = LocalContext.current
  val lanManager = remember(context) { LanSyncManager.getInstance(context) }
  val focusManager = LocalFocusManager.current

  val peers by lanManager.peers.collectAsState()
  val pairedPeerId by lanManager.pairedPeerId.collectAsState()
  val pairedPeerName by lanManager.pairedPeerName.collectAsState()
  val activeRemotePeer by lanManager.activeRemotePeer.collectAsState()
  val remoteStates by lanManager.remoteStates.collectAsState()
  val syncBusy by lanManager.syncBusy.collectAsState()
  val syncDetails by lanManager.syncDetails.collectAsState()
  val syncLogs by lanManager.syncLogs.collectAsState()
  val statusMessage by lanManager.statusMessage.collectAsState()

  var ownCode by remember { mutableStateOf<String?>(null) }
  var loadingCode by remember { mutableStateOf(true) }
  var codeAttempt by remember { mutableStateOf(0) }
  var codeCopied by remember { mutableStateOf(false) }
  var peerCode by rememberSaveable { mutableStateOf("") }
  var pairingError by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(lanManager, codeAttempt) {
    loadingCode = true
    ownCode = withContext(Dispatchers.IO) { lanManager.pairingCode() }
    loadingCode = false
  }

  val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

  Column(modifier = Modifier.fillMaxSize()) {
    TopAppBar(
      title = { Text("Echo Connect") },
      navigationIcon = {
        IconButton(
          onClick = navController::navigateUp,
          onLongClick = navController::backToMain,
        ) {
          Icon(
            painter = painterResource(R.drawable.arrow_back),
            contentDescription = null,
          )
        }
      },
      scrollBehavior = scrollBehavior,
    )

    Column(
      modifier =
        Modifier.fillMaxSize()
          .verticalScroll(rememberScrollState())
          .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom))
          .padding(horizontal = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Hero / Overview Card
      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
          modifier = Modifier.padding(16.dp),
        ) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            modifier = Modifier.size(46.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                painter = painterResource(R.drawable.ic_echo_connect),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
              )
            }
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Echo Connect",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text =
                "Encrypted playback and sync between paired devices. Sign in separately on each device.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      if (statusMessage != null) {
        Text(
          text = statusMessage!!,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(horizontal = 4.dp),
        )
      }

      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = "Secure pairing",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text =
              if (pairedPeerId == null) {
                "Exchange codes in Echo Connect and select Pair device on both devices. Use only codes shown on devices you trust."
              } else {
                "Paste this code into Echo Connect on the other device to finish pairing."
              },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          val code = ownCode
          if (code == null) {
            Text(
              if (loadingCode) "Loading this device's code…"
              else "This device's code is unavailable.",
              style = MaterialTheme.typography.bodySmall,
            )
            if (!loadingCode) {
              OutlinedButton(onClick = { codeAttempt++ }) { Text("Retry") }
            }
          } else {
            SelectionContainer {
              Text(
                text = code,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
              )
            }
            OutlinedButton(
              onClick = {
                context.getSystemService(ClipboardManager::class.java)?.let { clipboard ->
                  clipboard.setPrimaryClip(ClipData.newPlainText("Echo Connect pairing code", code))
                  codeCopied = true
                }
              },
            ) {
              Text(if (codeCopied) "Copied" else "Copy this device's code")
            }
            if (pairedPeerId == null) {
              OutlinedTextField(
                value = peerCode,
                onValueChange = {
                  pairingError = it.length > 160
                  peerCode = if (pairingError) "" else it
                },
                label = { Text("Other device's code") },
                supportingText =
                  if (pairingError) {
                    { Text("Check the code and copy it again from the other device.") }
                  } else {
                    null
                  },
                isError = pairingError,
                singleLine = true,
                keyboardOptions =
                  KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
              )
              Button(
                onClick = {
                  pairingError = !lanManager.pairWith(peerCode)
                  if (!pairingError) {
                    peerCode = ""
                    focusManager.clearFocus()
                  }
                },
                enabled = peerCode.isNotBlank(),
              ) {
                Text("Pair device")
              }
            }
          }
        }
      }

      // Paired Device + Playback Handoff & Force Sync
      if (!pairedPeerId.isNullOrBlank()) {
        val onlinePeer = peers.firstOrNull { it.id == pairedPeerId }
        val isLive = activeRemotePeer?.id == pairedPeerId
        val peerState = onlinePeer?.let { remoteStates[it.id] }
        Surface(
          shape = RoundedCornerShape(24.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_echo_connect),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = peerState?.deviceName ?: pairedPeerName ?: "Paired device",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text =
                    when {
                      isLive -> "Playing / Controlling remotely"
                      peerState != null -> "Connected securely"
                      else -> "Waiting for a secure connection. Pair on both devices."
                    },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            if (onlinePeer != null && peerState != null) {
              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                FilledTonalButton(
                  onClick = {
                    if (isLive) lanManager.disconnectRemotePeer()
                    else lanManager.handoffToPeer(onlinePeer)
                  },
                  modifier = Modifier.weight(1f),
                ) {
                  Text(
                    if (isLive) "Disconnect" else "Play on ${peerState.deviceName}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                OutlinedButton(
                  onClick = { lanManager.continueFromPeer(onlinePeer) },
                  modifier = Modifier.weight(1f),
                ) {
                  Text("Move to Phone", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
              }
            }

            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Button(
                onClick = { lanManager.forceSyncNow(onlinePeer) },
                enabled = !syncBusy && onlinePeer != null,
                modifier = Modifier.weight(1f),
              ) {
                if (syncBusy) {
                  CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                  Spacer(Modifier.width(8.dp))
                  Text("Syncing...")
                } else {
                  Icon(
                    Icons.Filled.Sync,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(Modifier.width(6.dp))
                  Text("Force Sync")
                }
              }
              OutlinedButton(
                onClick = { lanManager.unpair() },
                modifier = Modifier.weight(1f),
              ) {
                Text("Unpair")
              }
            }
          }
        }
      }

      // Available Devices using native Material3SettingsGroup
      Material3SettingsGroup(
        title = "Available Devices",
        items =
          if (peers.isEmpty()) {
            listOf(
              Material3SettingsItem(
                icon = painterResource(R.drawable.ic_echo_connect),
                title = { Text("No devices found on Wi-Fi") },
                description = { Text("You can still pair using a code from the other device.") },
              ),
            )
          } else {
            peers.map { peer ->
              val isPaired = peer.id == pairedPeerId
              val peerIcon =
                if (peer.platform.equals("android", ignoreCase = true)) Icons.Filled.PhoneAndroid
                else Icons.Filled.Computer
              Material3SettingsItem(
                customIcon = {
                  Icon(
                    imageVector = peerIcon,
                    contentDescription = null,
                    tint =
                      if (isPaired) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                },
                title = { Text(peer.name) },
                description = {
                  Text(
                    if (isPaired) "Paired" else "Use its code to pair",
                  )
                },
              )
            }
          },
      )

      // Sync Details Card
      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "Sync Details",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
          )
          val lastText =
            if (syncDetails.lastSyncAtMs > 0L) timeFmt.format(Date(syncDetails.lastSyncAtMs))
            else "Never"
          SyncDetailRow("Last Sync", lastText)
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
          SyncDetailRow("Local Playlists", syncDetails.localPlaylistsStatus)
          SyncDetailRow("Spotify Playlists", syncDetails.spotifyPlaylistsStatus)
          SyncDetailRow("Podcast Episodes", syncDetails.episodesStatus)

          if (syncLogs.isNotEmpty()) {
            HorizontalDivider(
              modifier = Modifier.padding(vertical = 4.dp),
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            )
            Text(
              text = "Recent Activity",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            syncLogs.take(8).forEach { entry ->
              Text(
                text = entry,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      Spacer(Modifier.height(16.dp))
    }
  }
}

@Composable
private fun SyncDetailRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodySmall,
      fontWeight = FontWeight.Medium,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
