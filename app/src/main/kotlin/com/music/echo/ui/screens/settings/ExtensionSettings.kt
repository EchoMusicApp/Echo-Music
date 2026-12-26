package com.music.echo.ui.screens.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.music.echo.extensions.AddonEndpoint
import com.music.echo.extensions.ExtensionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.JioSaavnSourceEnabledKey
import echo.music.iad1tya.constants.MonochromeSourceEnabledKey
import echo.music.iad1tya.constants.PreferExtensionAudioKey
import echo.music.iad1tya.constants.PreferredAudioAddonIdKey
import echo.music.iad1tya.data.sources.extra.ExtraAudioSources
import echo.music.iad1tya.data.sources.extra.MonochromeStreamAccess
import echo.music.iad1tya.ui.component.EchoSwitch
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.ui.utils.backToMain
import echo.music.iad1tya.utils.rememberPreference
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class ExtensionSettingsViewModel
@Inject
constructor(
  private val extensionManager: ExtensionManager,
) : ViewModel() {
  private val _addons = MutableStateFlow<List<AddonEndpoint>>(emptyList())
  val addons: StateFlow<List<AddonEndpoint>> = _addons

  init {
    loadAddons()
  }

  private fun loadAddons() {
    viewModelScope.launch {
      _addons.value = extensionManager.getAddons()
    }
  }

  fun addAddon(name: String, url: String) {
    viewModelScope.launch {
      extensionManager.addAddon(AddonEndpoint(UUID.randomUUID().toString(), name, url))
      loadAddons()
    }
  }

  fun toggleAddon(id: String, enabled: Boolean) {
    viewModelScope.launch {
      extensionManager.toggleAddon(id, enabled)
      loadAddons()
    }
  }

  fun removeAddon(id: String) {
    viewModelScope.launch {
      extensionManager.removeAddon(id)
      loadAddons()
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionSettingsScreen(
  navController: NavController? = null,
  scrollBehavior: TopAppBarScrollBehavior? = null,
  viewModel: ExtensionSettingsViewModel = hiltViewModel(),
) {
  val addons by viewModel.addons.collectAsState()
  var showDialog by remember { mutableStateOf(false) }
  val (preferExtensionAudio, onPreferExtensionAudioChange) =
    rememberPreference(key = PreferExtensionAudioKey, defaultValue = true)
  val (preferredAddonId, onPreferredAddonIdChange) =
    rememberPreference(key = PreferredAudioAddonIdKey, defaultValue = "")
  val (jioSaavnEnabled, onJioSaavnEnabledChange) =
    rememberPreference(key = JioSaavnSourceEnabledKey, defaultValue = false)
  val (monochromeEnabled, onMonochromeEnabledChange) =
    rememberPreference(key = MonochromeSourceEnabledKey, defaultValue = false)
  val extraScope = rememberCoroutineScope()
  var extraSourceStatus by remember {
    mutableStateOf("Tap to test JioSaavn & Monochrome reachability")
  }
  var preferredAddonMenuExpanded by remember { mutableStateOf(false) }
  val selectedAddon = addons.firstOrNull { it.id == preferredAddonId && it.enabled }
  val scrollState = rememberScrollState()

  Column(
    Modifier.windowInsetsPadding(
        echo.music.iad1tya.LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
      )
      .verticalScroll(scrollState)
      .padding(horizontal = 16.dp),
  ) {
    Spacer(
      Modifier.windowInsetsPadding(
        echo.music.iad1tya.LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top),
      ),
    )
    Spacer(Modifier.height(16.dp))

    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current

    Material3SettingsGroup(
      title = "Playback Priority",
      items =
        listOf(
          Material3SettingsItem(
            title = { Text("Prefer Extension Audio") },
            description = { Text("Search extensions before YouTube Music") },
            icon = painterResource(R.drawable.extension),
            trailingContent = {
              EchoSwitch(
                checked = preferExtensionAudio,
                onCheckedChange = onPreferExtensionAudioChange,
                modifier = Modifier.scale(0.8f),
              )
            },
            onClick = { onPreferExtensionAudioChange(!preferExtensionAudio) },
          ),
          Material3SettingsItem(
            title = { Text("High Quality (320kbps) Music") },
            description = { Text("Visit 320kbps.echomusic.fun for setup guide") },
            icon = painterResource(R.drawable.ic_hq),
            trailingContent = {
              Icon(
                painter = painterResource(R.drawable.navigate_next),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            },
            onClick = {
              try {
                uriHandler.openUri("https://320kbps.echomusic.fun/")
              } catch (_: Exception) {}
            },
          ),
        ),
    )

    Spacer(Modifier.height(16.dp))

    Material3SettingsGroup(
      title = "Built-in Extra Audio Sources",
      items =
        listOf(
          Material3SettingsItem(
            title = { Text("JioSaavn (AAC 320 kbps)") },
            description = {
              Text("Fallback stream source for Indian & international tracks, no account needed")
            },
            icon = painterResource(R.drawable.music_note),
            trailingContent = {
              EchoSwitch(
                checked = jioSaavnEnabled,
                onCheckedChange = onJioSaavnEnabledChange,
                modifier = Modifier.scale(0.8f),
              )
            },
            onClick = { onJioSaavnEnabledChange(!jioSaavnEnabled) },
          ),
          Material3SettingsItem(
            title = { Text("Monochrome (Lossless FLAC)") },
            description = { Text(stringResource(R.string.monochrome_source_desc)) },
            icon = painterResource(R.drawable.graphic_eq),
            trailingContent = {
              EchoSwitch(
                checked = monochromeEnabled,
                onCheckedChange = onMonochromeEnabledChange,
                modifier = Modifier.scale(0.8f),
              )
            },
            onClick = { onMonochromeEnabledChange(!monochromeEnabled) },
          ),
          Material3SettingsItem(
            title = { Text("Test Extra Sources") },
            description = { Text(extraSourceStatus) },
            icon = painterResource(R.drawable.sync),
            onClick = {
              extraSourceStatus = "Testing JioSaavn & Monochrome..."
              extraScope.launch {
                val saavn = ExtraAudioSources.testJioSaavn()
                val mono = ExtraAudioSources.testMonochrome()
                val saavnMsg = saavn.getOrElse { "JioSaavn: ${it.message ?: "offline"}" }
                val monoMsg =
                  mono.fold(
                    onSuccess = { result ->
                      when (result.access) {
                        MonochromeStreamAccess.Available ->
                          context.getString(R.string.monochrome_reachable_lossless)
                        MonochromeStreamAccess.SessionRequired ->
                          context.getString(
                            R.string.monochrome_session_required,
                            result.httpCode ?: 401,
                          )
                        MonochromeStreamAccess.Unreachable ->
                          result.httpCode?.let { context.getString(R.string.monochrome_http, it) }
                            ?: context.getString(R.string.monochrome_no_response)
                      }
                    },
                    onFailure = { "Monochrome: ${it.message ?: "offline"}" },
                  )
                extraSourceStatus = "$saavnMsg\n$monoMsg"
              }
            },
          ),
        ),
    )

    Spacer(Modifier.height(16.dp))

    if (addons.any { it.enabled }) {
      Material3SettingsGroup(
        title = "Audio Source",
        items =
          listOf(
            Material3SettingsItem(
              title = { Text("Preferred Extension") },
              description = {
                Text(
                  selectedAddon?.name ?: "Automatic — use the first available extension",
                  maxLines = 1,
                  overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
              },
              icon = painterResource(R.drawable.extension),
              trailingContent = {
                Box {
                  TextButton(onClick = { preferredAddonMenuExpanded = true }) {
                    Text(selectedAddon?.name ?: "Automatic")
                  }
                  DropdownMenu(
                    expanded = preferredAddonMenuExpanded,
                    onDismissRequest = { preferredAddonMenuExpanded = false },
                  ) {
                    DropdownMenuItem(
                      text = { Text("Automatic") },
                      onClick = {
                        onPreferredAddonIdChange("")
                        preferredAddonMenuExpanded = false
                      },
                    )
                    addons
                      .filter { it.enabled }
                      .forEach { addon ->
                        DropdownMenuItem(
                          text = { Text(addon.name) },
                          onClick = {
                            onPreferredAddonIdChange(addon.id)
                            preferredAddonMenuExpanded = false
                          },
                        )
                      }
                  }
                }
              },
              onClick = { preferredAddonMenuExpanded = true },
            ),
          ),
      )
      Spacer(Modifier.height(16.dp))
    }

    if (addons.isNotEmpty()) {
      Material3SettingsGroup(
        title = "Installed Addons",
        items =
          addons.map { addon ->
            Material3SettingsItem(
              title = {
                Text(
                  addon.name,
                  maxLines = 1,
                  overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
              },
              description = {
                Text(
                  addon.url,
                  maxLines = 1,
                  overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
              },
              customIcon = {
                coil3.compose.SubcomposeAsyncImage(
                  model = "${addon.url.removeSuffix("/")}/favicon.ico",
                  contentDescription = null,
                  modifier = Modifier.size(24.dp),
                  loading = {
                    Icon(
                      painter =
                        androidx.compose.ui.res.painterResource(
                          echo.music.iad1tya.R.drawable.extension,
                        ),
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  },
                  error = {
                    Icon(
                      painter =
                        androidx.compose.ui.res.painterResource(
                          echo.music.iad1tya.R.drawable.extension,
                        ),
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  },
                )
              },
              trailingContent = {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  EchoSwitch(
                    checked = addon.enabled,
                    onCheckedChange = { viewModel.toggleAddon(addon.id, it) },
                    modifier = Modifier.scale(0.8f),
                  )
                  androidx.compose.material3.IconButton(
                    onClick = { viewModel.removeAddon(addon.id) },
                    modifier = Modifier.size(36.dp),
                  ) {
                    Icon(
                      painterResource(R.drawable.delete),
                      contentDescription = "Remove",
                      modifier = Modifier.size(20.dp),
                      tint = MaterialTheme.colorScheme.error,
                    )
                  }
                }
              },
              onClick = {},
            )
          },
      )

      Spacer(Modifier.height(16.dp))
    }

    Material3SettingsGroup(
      title = "Add new",
      items =
        listOf(
          Material3SettingsItem(
            title = { Text("Add Custom Server") },
            description = { Text("Configure a custom addon host") },
            icon = painterResource(R.drawable.add),
            onClick = { showDialog = true },
          ),
        ),
    )

    Spacer(Modifier.height(32.dp))

    if (showDialog) {
      var name by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
      var url by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }

      echo.music.iad1tya.ui.component.TextFieldDialog(
        title = { Text("Add Extension") },
        textFields = listOf("Name" to name, "Server URL" to url),
        onTextFieldsChange = { index, value ->
          if (index == 0) name = value
          if (index == 1) url = value
        },
        onDismiss = { showDialog = false },
        onDoneMultiple = { inputs ->
          val finalName = inputs.getOrNull(0)?.trim() ?: ""
          val finalUrl = inputs.getOrNull(1)?.trim() ?: ""
          if (finalUrl.isNotBlank()) {
            viewModel.addAddon(finalName, finalUrl)
            showDialog = false
          }
        },
      )
    }
  }
  TopAppBar(
    title = { Text("Extension Sources") },
    navigationIcon = {
      if (navController != null) {
        echo.music.iad1tya.ui.component.IconButton(
          onClick = { navController.navigateUp() },
          onLongClick = navController::backToMain,
        ) {
          Icon(
            painterResource(echo.music.iad1tya.R.drawable.arrow_back),
            contentDescription = null,
          )
        }
      }
    },
    scrollBehavior = scrollBehavior,
  )
}
