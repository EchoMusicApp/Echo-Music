package com.music.echo.ui.screens.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import com.music.echo.profiles.EchoProfile
import com.music.echo.profiles.EchoProfiles
import com.music.echo.profiles.LockCheck
import com.music.echo.profiles.ProfileLock
import echo.music.iad1tya.R
import java.io.File
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilesScreen(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  LaunchedEffect(Unit) { EchoProfiles.load(context) }

  val profiles by EchoProfiles.profiles.collectAsState()
  val activeId by EchoProfiles.activeId.collectAsState()

  var showCreateDialog by remember { mutableStateOf(false) }
  var editingProfile by remember { mutableStateOf<EchoProfile?>(null) }
  var unlockTarget by remember { mutableStateOf<EchoProfile?>(null) }

  var avatarTargetId by remember { mutableStateOf<String?>(null) }
  val avatarPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      val target = avatarTargetId ?: return@rememberLauncherForActivityResult
      if (uri != null) {
        scope.launch {
          val path = EchoProfiles.saveAvatar(context, target, uri)
          if (path != null) {
            EchoProfiles.update(context, target) { it.copy(avatarPath = path) }
          }
        }
      }
    }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Profiles & PIN Lock") },
        navigationIcon = {
          IconButton(onClick = { navController.navigateUp() }) {
            Icon(painter = painterResource(R.drawable.arrow_back), contentDescription = null)
          }
        },
        scrollBehavior = scrollBehavior,
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier.fillMaxSize().windowInsetsPadding(LocalPlayerAwareWindowInsets.current),
      contentPadding =
        PaddingValues(
          start = 16.dp,
          end = 16.dp,
          top = innerPadding.calculateTopPadding() + 8.dp,
          bottom = innerPadding.calculateBottomPadding() + 24.dp,
        ),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Card(
          colors =
            CardDefaults.cardColors(
              containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
          shape = RoundedCornerShape(20.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Listener Profiles",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = "Create separate profiles and protect them with a 6-digit PIN.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Spacer(modifier = Modifier.width(12.dp))
            FilledTonalButton(onClick = { showCreateDialog = true }) {
              Text("New profile")
            }
          }
        }
      }

      items(profiles, key = { it.id }) { profile ->
        val isActive = profile.id == activeId
        Card(
          colors =
            CardDefaults.cardColors(
              containerColor =
                if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.surfaceContainer,
            ),
          shape = RoundedCornerShape(18.dp),
        ) {
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clickable {
                  if (!isActive) {
                    if (profile.hasPasscode) {
                      unlockTarget = profile
                    } else {
                      EchoProfiles.switchTo(context, profile.id)
                    }
                  } else {
                    editingProfile = profile
                  }
                }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier =
                Modifier.size(48.dp)
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
              contentAlignment = Alignment.Center,
            ) {
              if (profile.avatarPath != null && File(profile.avatarPath).exists()) {
                AsyncImage(
                  model = File(profile.avatarPath),
                  contentDescription = null,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.matchParentSize(),
                )
              } else {
                Text(
                  text = profile.name.take(1).uppercase(),
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = profile.name,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                )
                if (isActive) {
                  Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(999.dp),
                  ) {
                    Text(
                      text = "Active",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onPrimary,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                  }
                }
              }
              Text(
                text =
                  buildString {
                    append(profile.cardNumber)
                    if (profile.hasPasscode) append(" • PIN protected")
                  },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            IconButton(
              onClick = {
                avatarTargetId = profile.id
                avatarPicker.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
              },
            ) {
              Icon(
                painter = painterResource(R.drawable.edit),
                contentDescription = "Change avatar",
              )
            }

            OutlinedButton(onClick = { editingProfile = profile }) {
              Text("Manage")
            }
          }
        }
      }
    }
  }

  if (showCreateDialog) {
    CreateProfileDialog(
      onDismiss = { showCreateDialog = false },
      onCreate = { name, pin, question, answer ->
        scope.launch {
          val pinHash = pin?.let { ProfileLock.hash(it) }
          val ansHash = answer?.let { ProfileLock.hash(ProfileLock.normalizeAnswer(it)) }
          val created =
            EchoProfiles.createProfile(
              context = context,
              name = name,
              passcode = pinHash,
              question = question,
              answer = ansHash,
            )
          EchoProfiles.switchTo(context, created.id)
          showCreateDialog = false
          Toast.makeText(context, "Switched to ${created.name}", Toast.LENGTH_SHORT).show()
        }
      },
    )
  }

  editingProfile?.let { target ->
    ManageProfileDialog(
      profile = target,
      onDismiss = { editingProfile = null },
      onRename = { newName ->
        EchoProfiles.update(context, target.id) { it.copy(name = newName.trim()) }
      },
      onSetPin = { newPin, question, answer ->
        scope.launch {
          val pinHash = ProfileLock.hash(newPin)
          val ansHash =
            answer?.takeIf { it.isNotBlank() }?.let { ProfileLock.hash(ProfileLock.normalizeAnswer(it)) }
          EchoProfiles.update(context, target.id) {
            it.copy(
              passcode = pinHash,
              question = question?.trim()?.ifBlank { null },
              answer = ansHash ?: it.answer,
              failedTries = 0,
              lockedUntil = 0L,
            )
          }
          Toast.makeText(context, "PIN updated", Toast.LENGTH_SHORT).show()
        }
      },
      onRemovePin = {
        EchoProfiles.update(context, target.id) {
          it.copy(passcode = null, question = null, answer = null, failedTries = 0, lockedUntil = 0L)
        }
        Toast.makeText(context, "PIN removed", Toast.LENGTH_SHORT).show()
      },
      onDelete = {
        EchoProfiles.deleteProfile(context, target.id)
        editingProfile = null
      },
    )
  }

  unlockTarget?.let { target ->
    ProfileUnlockDialog(
      profile = target,
      onDismiss = { unlockTarget = null },
      onUnlocked = {
        EchoProfiles.switchTo(context, target.id)
        unlockTarget = null
        Toast.makeText(context, "Switched to ${target.name}", Toast.LENGTH_SHORT).show()
      },
    )
  }
}

@Composable
private fun CreateProfileDialog(
  onDismiss: () -> Unit,
  onCreate: (name: String, pin: String?, question: String?, answer: String?) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var pin by remember { mutableStateOf("") }
  var question by remember { mutableStateOf("") }
  var answer by remember { mutableStateOf("") }

  val pinValid = pin.isEmpty() || pin.length == ProfileLock.PASSCODE_LENGTH

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Create Profile") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Profile name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = pin,
          onValueChange = { input ->
            pin = input.filter { it.isDigit() }.take(ProfileLock.PASSCODE_LENGTH)
          },
          label = { Text("6-digit PIN (optional)") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
          modifier = Modifier.fillMaxWidth(),
        )
        if (pin.isNotEmpty()) {
          OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            label = { Text("Backup security question (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          if (question.isNotBlank()) {
            OutlinedTextField(
              value = answer,
              onValueChange = { answer = it },
              label = { Text("Backup answer") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        enabled = name.isNotBlank() && pinValid,
        onClick = {
          onCreate(
            name.trim(),
            pin.takeIf { it.length == ProfileLock.PASSCODE_LENGTH },
            question.takeIf { it.isNotBlank() },
            answer.takeIf { it.isNotBlank() },
          )
        },
      ) {
        Text("Create")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
private fun ManageProfileDialog(
  profile: EchoProfile,
  onDismiss: () -> Unit,
  onRename: (String) -> Unit,
  onSetPin: (pin: String, question: String?, answer: String?) -> Unit,
  onRemovePin: () -> Unit,
  onDelete: () -> Unit,
) {
  var name by remember(profile.id) { mutableStateOf(profile.name) }
  var pin by remember(profile.id) { mutableStateOf("") }
  var question by remember(profile.id) { mutableStateOf(profile.question.orEmpty()) }
  var answer by remember(profile.id) { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Manage ${profile.name}") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Profile name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = pin,
          onValueChange = { input ->
            pin = input.filter { it.isDigit() }.take(ProfileLock.PASSCODE_LENGTH)
          },
          label = { Text(if (profile.hasPasscode) "New 6-digit PIN" else "Set 6-digit PIN") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
          modifier = Modifier.fillMaxWidth(),
        )
        if (pin.length == ProfileLock.PASSCODE_LENGTH) {
          OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            label = { Text("Backup question (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          if (question.isNotBlank()) {
            OutlinedTextField(
              value = answer,
              onValueChange = { answer = it },
              label = { Text("Backup answer") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (profile.hasPasscode) {
            OutlinedButton(
              onClick = {
                onRemovePin()
                onDismiss()
              },
            ) {
              Text("Remove PIN")
            }
          }
          if (!profile.primary) {
            OutlinedButton(
              onClick = onDelete,
              colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
              Text("Delete")
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        enabled = name.isNotBlank() && (pin.isEmpty() || pin.length == ProfileLock.PASSCODE_LENGTH),
        onClick = {
          if (name.trim() != profile.name) onRename(name.trim())
          if (pin.length == ProfileLock.PASSCODE_LENGTH) {
            onSetPin(pin, question, answer)
          }
          onDismiss()
        },
      ) {
        Text("Save")
      }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
  )
}

@Composable
fun ProfileUnlockDialog(
  profile: EchoProfile,
  onDismiss: (() -> Unit)?,
  onUnlocked: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var pin by remember(profile.id) { mutableStateOf("") }
  var backupAnswer by remember(profile.id) { mutableStateOf("") }
  var usingBackup by remember(profile.id) { mutableStateOf(false) }
  var errorText by remember(profile.id) { mutableStateOf<String?>(null) }
  var checking by remember(profile.id) { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = { if (!checking) onDismiss?.invoke() },
    title = { Text("Unlock ${profile.name}") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!usingBackup) {
          OutlinedTextField(
            value = pin,
            onValueChange = { input ->
              pin = input.filter { it.isDigit() }.take(ProfileLock.PASSCODE_LENGTH)
              errorText = null
            },
            label = { Text("Enter 6-digit PIN") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth(),
          )
        } else {
          Text(
            text = profile.question.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
          )
          OutlinedTextField(
            value = backupAnswer,
            onValueChange = {
              backupAnswer = it
              errorText = null
            },
            label = { Text("Backup answer") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
        if (errorText != null) {
          Text(
            text = errorText!!,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
        if (profile.hasBackupQuestion) {
          TextButton(onClick = { usingBackup = !usingBackup; errorText = null }) {
            Text(if (usingBackup) "Use PIN instead" else "Forgot PIN? Use backup question")
          }
        }
      }
    },
    confirmButton = {
      Button(
        enabled =
          !checking &&
            if (usingBackup) backupAnswer.isNotBlank() else pin.length == ProfileLock.PASSCODE_LENGTH,
        onClick = {
          checking = true
          scope.launch {
            val result =
              if (usingBackup) ProfileLock.checkAnswer(context, profile.id, backupAnswer)
              else ProfileLock.checkPasscode(context, profile.id, pin)
            checking = false
            when (result) {
              LockCheck.Right -> onUnlocked()
              is LockCheck.Wrong -> errorText = "Incorrect (${result.triesLeft} tries left)"
              is LockCheck.Waiting -> {
                val secs = ((result.untilMillis - System.currentTimeMillis()) / 1000L).coerceAtLeast(1L)
                errorText = "Too many attempts. Try again in ${secs}s."
              }
            }
          }
        },
      ) {
        Text(if (checking) "Checking..." else "Unlock")
      }
    },
    dismissButton = {
      if (onDismiss != null) {
        TextButton(enabled = !checking, onClick = onDismiss) { Text("Cancel") }
      }
    },
  )
}
