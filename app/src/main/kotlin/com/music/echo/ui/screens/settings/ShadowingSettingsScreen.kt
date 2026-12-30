package echo.music.iad1tya.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.ShadowingAutoAdvanceKey
import echo.music.iad1tya.constants.ShadowingAutoExplainKey
import echo.music.iad1tya.constants.ShadowingElevenLabsApiKey
import echo.music.iad1tya.constants.ShadowingElevenLabsVoiceIdKey
import echo.music.iad1tya.constants.ShadowingEnableNormalReplayKey
import echo.music.iad1tya.constants.ShadowingEnableSlowReplayKey
import echo.music.iad1tya.constants.ShadowingEnableSpeakStepKey
import echo.music.iad1tya.constants.ShadowingExpandContractionsKey
import echo.music.iad1tya.constants.ShadowingExplanationLevelKey
import echo.music.iad1tya.constants.ShadowingGroupSentencesKey
import echo.music.iad1tya.constants.ShadowingNormalReplaySpeedKey
import echo.music.iad1tya.constants.ShadowingOriginalSpeedKey
import echo.music.iad1tya.constants.ShadowingPauseMsKey
import echo.music.iad1tya.constants.ShadowingReplaySpeedKey
import echo.music.iad1tya.constants.ShadowingShowListeningTipsKey
import echo.music.iad1tya.constants.ShadowingShowReferencesKey
import echo.music.iad1tya.constants.ShadowingSpeakExplanationKey
import echo.music.iad1tya.constants.ShadowingTtsApiKey
import echo.music.iad1tya.constants.ShadowingTtsBaseUrlKey
import echo.music.iad1tya.constants.ShadowingTtsEngineKey
import echo.music.iad1tya.constants.ShadowingTtsModelKey
import echo.music.iad1tya.constants.ShadowingTtsRateKey
import echo.music.iad1tya.constants.ShadowingTtsVoiceKey
import echo.music.iad1tya.constants.ShadowingUseAiSettingsKey
import echo.music.iad1tya.constants.ShadowingVoiceNameKey
import echo.music.iad1tya.lyrics.shadowing.ExplanationLevel
import echo.music.iad1tya.lyrics.shadowing.ShadowingTtsEngine
import echo.music.iad1tya.shadowing.AndroidTtsSpeaker
import echo.music.iad1tya.shadowing.NeuralTtsSettings
import echo.music.iad1tya.shadowing.NeuralTtsSpeaker
import echo.music.iad1tya.shadowing.ShadowingExplanationService
import echo.music.iad1tya.ui.component.EchoSwitch
import echo.music.iad1tya.ui.component.EnumDialog
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.ui.component.TextFieldDialog
import echo.music.iad1tya.utils.rememberPreference
import java.util.Locale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShadowingSettingsScreen(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val scrollState = rememberScrollState()

  var listenSpeed by rememberPreference(ShadowingOriginalSpeedKey, 1.0f)
  var slowReplaySpeed by rememberPreference(ShadowingReplaySpeedKey, 0.85f)
  var enableSlowReplay by rememberPreference(ShadowingEnableSlowReplayKey, true)
  var enableNormalReplay by rememberPreference(ShadowingEnableNormalReplayKey, true)
  var normalReplaySpeed by rememberPreference(ShadowingNormalReplaySpeedKey, 1.0f)
  var enableSpeakStep by rememberPreference(ShadowingEnableSpeakStepKey, false)
  var speakPauseMs by rememberPreference(ShadowingPauseMsKey, 3_000L)
  var ttsRate by rememberPreference(ShadowingTtsRateKey, 0.92f)
  var groupSentences by rememberPreference(ShadowingGroupSentencesKey, true)
  var expandContractions by rememberPreference(ShadowingExpandContractionsKey, true)
  var autoAdvance by rememberPreference(ShadowingAutoAdvanceKey, true)
  var systemVoiceName by rememberPreference(ShadowingVoiceNameKey, "")

  var ttsEngineRaw by rememberPreference(ShadowingTtsEngineKey, ShadowingTtsEngine.SYSTEM_TTS.name)
  var ttsBaseUrl by rememberPreference(ShadowingTtsBaseUrlKey, NeuralTtsSettings.DEFAULT_OPENAI_SPEECH_URL)
  var ttsApiKey by rememberPreference(ShadowingTtsApiKey, "")
  var ttsModel by rememberPreference(ShadowingTtsModelKey, NeuralTtsSettings.DEFAULT_OPENAI_TTS_MODEL)
  var ttsVoice by rememberPreference(ShadowingTtsVoiceKey, NeuralTtsSettings.DEFAULT_OPENAI_TTS_VOICE)
  var elevenLabsApiKey by rememberPreference(ShadowingElevenLabsApiKey, "")
  var elevenLabsVoiceId by rememberPreference(ShadowingElevenLabsVoiceIdKey, NeuralTtsSettings.DEFAULT_ELEVENLABS_VOICE_ID)

  var speakExplanation by rememberPreference(ShadowingSpeakExplanationKey, true)
  var autoExplain by rememberPreference(ShadowingAutoExplainKey, true)
  var explanationLevelRaw by rememberPreference(ShadowingExplanationLevelKey, ExplanationLevel.SIMPLE.name)
  var showReferences by rememberPreference(ShadowingShowReferencesKey, true)
  var showListeningTips by rememberPreference(ShadowingShowListeningTipsKey, true)
  var useAiSettings by rememberPreference(ShadowingUseAiSettingsKey, true)

  val ttsEngine = remember(ttsEngineRaw) {
    runCatching { ShadowingTtsEngine.valueOf(ttsEngineRaw) }.getOrDefault(ShadowingTtsEngine.SYSTEM_TTS)
  }
  val explanationLevel = remember(explanationLevelRaw) {
    runCatching { ExplanationLevel.valueOf(explanationLevelRaw) }.getOrDefault(ExplanationLevel.SIMPLE)
  }

  val systemTts = remember(context) { AndroidTtsSpeaker(context) }
  val availableSystemVoices by systemTts.availableVoices.collectAsState()
  val neuralSpeaker = remember(context, systemTts) {
    NeuralTtsSpeaker(
      context = context,
      systemFallback = systemTts,
      settingsProvider = {
        NeuralTtsSettings(
          engine = ttsEngine,
          baseUrl = ttsBaseUrl,
          apiKey = ttsApiKey,
          model = ttsModel,
          voice = ttsVoice,
          elevenLabsApiKey = elevenLabsApiKey,
          elevenLabsVoiceId = elevenLabsVoiceId,
        )
      },
    )
  }
  DisposableEffect(neuralSpeaker) {
    onDispose { neuralSpeaker.release() }
  }

  var cacheBytes by remember { mutableLongStateOf(0L) }
  LaunchedEffect(Unit) {
    cacheBytes = NeuralTtsSpeaker.cacheSizeBytes(context) + ShadowingExplanationService.cacheSizeBytes(context)
  }

  // Dialog flags
  var showListenSpeedDialog by rememberSaveable { mutableStateOf(false) }
  var showSlowSpeedDialog by rememberSaveable { mutableStateOf(false) }
  var showNormalSpeedDialog by rememberSaveable { mutableStateOf(false) }
  var showSpeakPauseDialog by rememberSaveable { mutableStateOf(false) }
  var showEngineDialog by rememberSaveable { mutableStateOf(false) }
  var showNeuralVoiceDialog by rememberSaveable { mutableStateOf(false) }
  var showSystemVoiceDialog by rememberSaveable { mutableStateOf(false) }
  var showExplanationLevelDialog by rememberSaveable { mutableStateOf(false) }
  var showBaseUrlDialog by rememberSaveable { mutableStateOf(false) }
  var showTtsApiKeyDialog by rememberSaveable { mutableStateOf(false) }
  var showTtsModelDialog by rememberSaveable { mutableStateOf(false) }
  var showElevenKeyDialog by rememberSaveable { mutableStateOf(false) }
  var showElevenVoiceDialog by rememberSaveable { mutableStateOf(false) }

  if (showListenSpeedDialog) {
    EnumDialog(
      onDismiss = { showListenSpeedDialog = false },
      onSelect = { listenSpeed = it; showListenSpeedDialog = false },
      title = "Step 1 • Listen speed",
      current = listenSpeed,
      values = listOf(0.75f, 0.85f, 0.90f, 1.0f),
      valueText = { formatSpeed(it) },
    )
  }
  if (showSlowSpeedDialog) {
    EnumDialog(
      onDismiss = { showSlowSpeedDialog = false },
      onSelect = { slowReplaySpeed = it; showSlowSpeedDialog = false },
      title = "Step 4 • Slow replay speed",
      current = slowReplaySpeed,
      values = listOf(0.70f, 0.75f, 0.80f, 0.85f, 0.90f),
      valueText = { formatSpeed(it) },
    )
  }
  if (showNormalSpeedDialog) {
    EnumDialog(
      onDismiss = { showNormalSpeedDialog = false },
      onSelect = { normalReplaySpeed = it; showNormalSpeedDialog = false },
      title = "Step 4 • Second replay speed",
      current = normalReplaySpeed,
      values = listOf(0.90f, 1.0f, 1.05f),
      valueText = { formatSpeed(it) },
    )
  }
  if (showSpeakPauseDialog) {
    EnumDialog(
      onDismiss = { showSpeakPauseDialog = false },
      onSelect = { speakPauseMs = it; showSpeakPauseDialog = false },
      title = "Step 3 • Speak pause duration",
      current = speakPauseMs,
      values = listOf(2_000L, 3_000L, 5_000L, 8_000L),
      valueText = { "${it / 1000} seconds" },
    )
  }
  if (showEngineDialog) {
    EnumDialog(
      onDismiss = { showEngineDialog = false },
      onSelect = { ttsEngineRaw = it.name; showEngineDialog = false },
      title = "Voice Engine",
      current = ttsEngine,
      values = ShadowingTtsEngine.entries,
      valueText = { it.label },
    )
  }
  if (showNeuralVoiceDialog) {
    EnumDialog(
      onDismiss = { showNeuralVoiceDialog = false },
      onSelect = { ttsVoice = it; showNeuralVoiceDialog = false },
      title = "AI Neural Voice",
      current = ttsVoice,
      values = NeuralTtsSettings.OPENAI_VOICES,
      valueText = { it.replaceFirstChar { c -> c.uppercase() } },
    )
  }
  if (showSystemVoiceDialog) {
    val options = listOf("") + availableSystemVoices.map { it.name }
    EnumDialog(
      onDismiss = { showSystemVoiceDialog = false },
      onSelect = { systemVoiceName = it; showSystemVoiceDialog = false },
      title = "On-device English Voice",
      current = systemVoiceName,
      values = options,
      valueText = { name ->
        if (name.isBlank()) "Auto (Highest Quality English)"
        else availableSystemVoices.firstOrNull { it.name == name }?.displayLabel ?: name
      },
    )
  }
  if (showExplanationLevelDialog) {
    EnumDialog(
      onDismiss = { showExplanationLevelDialog = false },
      onSelect = { explanationLevelRaw = it.name; showExplanationLevelDialog = false },
      title = "Explanation Level",
      current = explanationLevel,
      values = ExplanationLevel.entries,
      valueText = { it.label },
    )
  }
  if (showBaseUrlDialog) {
    TextFieldDialog(
      title = { Text("TTS Endpoint URL") },
      initialTextFieldValue = TextFieldValue(ttsBaseUrl),
      onDismiss = { showBaseUrlDialog = false },
      onDone = { ttsBaseUrl = it.trim().ifBlank { NeuralTtsSettings.DEFAULT_OPENAI_SPEECH_URL } },
    )
  }
  if (showTtsApiKeyDialog) {
    TextFieldDialog(
      title = { Text("Neural TTS API Key") },
      initialTextFieldValue = TextFieldValue(ttsApiKey),
      onDismiss = { showTtsApiKeyDialog = false },
      onDone = { ttsApiKey = it.trim() },
    )
  }
  if (showTtsModelDialog) {
    TextFieldDialog(
      title = { Text("Neural TTS Model") },
      initialTextFieldValue = TextFieldValue(ttsModel),
      onDismiss = { showTtsModelDialog = false },
      onDone = { ttsModel = it.trim().ifBlank { NeuralTtsSettings.DEFAULT_OPENAI_TTS_MODEL } },
    )
  }
  if (showElevenKeyDialog) {
    TextFieldDialog(
      title = { Text("ElevenLabs API Key") },
      initialTextFieldValue = TextFieldValue(elevenLabsApiKey),
      onDismiss = { showElevenKeyDialog = false },
      onDone = { elevenLabsApiKey = it.trim() },
    )
  }
  if (showElevenVoiceDialog) {
    TextFieldDialog(
      title = { Text("ElevenLabs Voice ID") },
      initialTextFieldValue = TextFieldValue(elevenLabsVoiceId),
      onDismiss = { showElevenVoiceDialog = false },
      onDone = { elevenLabsVoiceId = it.trim().ifBlank { NeuralTtsSettings.DEFAULT_ELEVENLABS_VOICE_ID } },
    )
  }

  Column(
    Modifier.windowInsetsPadding(
      LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
    )
      .verticalScroll(scrollState)
      .padding(horizontal = 16.dp),
  ) {
    Spacer(Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top)).height(64.dp))

    Text(
      text = stringResource(R.string.shadowing_practice_subtitle),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
    )

    // 1. 4-step Practice Flow
    Material3SettingsGroup(
      title = "4-Step Practice Flow",
      items =
        listOf(
          Material3SettingsItem(
            icon = null,
            customIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null) },
            title = { Text("Step 1 • Listen speed") },
            description = { Text("Original sung line speed (${formatSpeed(listenSpeed)})") },
            onClick = { showListenSpeedDialog = true },
          ),
          Material3SettingsItem(
            icon = null,
            customIcon = { Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null) },
            title = { Text(stringResource(R.string.shadowing_speak_explanation)) },
            description = { Text(stringResource(R.string.shadowing_speak_explanation_desc)) },
            trailingContent = { EchoSwitch(checked = speakExplanation, onCheckedChange = { speakExplanation = it }) },
            onClick = { speakExplanation = !speakExplanation },
          ),
          Material3SettingsItem(
            icon = null,
            customIcon = { Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null) },
            title = { Text(stringResource(R.string.shadowing_enable_speak_step)) },
            description = { Text(stringResource(R.string.shadowing_enable_speak_step_desc)) },
            trailingContent = { EchoSwitch(checked = enableSpeakStep, onCheckedChange = { enableSpeakStep = it }) },
            onClick = { enableSpeakStep = !enableSpeakStep },
          ),
          Material3SettingsItem(
            icon = null,
            customIcon = { Icon(Icons.Rounded.Speed, contentDescription = null) },
            title = { Text("Step 3 • Speak pause") },
            description = { Text("${speakPauseMs / 1000} seconds to repeat aloud") },
            onClick = { showSpeakPauseDialog = true },
          ),
          Material3SettingsItem(
            icon = null,
            customIcon = { Icon(Icons.Rounded.Replay, contentDescription = null) },
            title = { Text(stringResource(R.string.shadowing_slow_replay)) },
            description = { Text("${formatSpeed(slowReplaySpeed)} — tap row to change speed") },
            trailingContent = { EchoSwitch(checked = enableSlowReplay, onCheckedChange = { enableSlowReplay = it }) },
            onClick = { showSlowSpeedDialog = true },
          ),
          Material3SettingsItem(
            icon = null,
            customIcon = { Icon(Icons.Rounded.Replay, contentDescription = null) },
            title = { Text(stringResource(R.string.shadowing_normal_replay)) },
            description = { Text("${formatSpeed(normalReplaySpeed)} — tap row to change speed") },
            trailingContent = { EchoSwitch(checked = enableNormalReplay, onCheckedChange = { enableNormalReplay = it }) },
            onClick = { showNormalSpeedDialog = true },
          ),
        ),
    )

    Spacer(Modifier.height(14.dp))

    // 2. Human-like Voice (TTS)
    Material3SettingsGroup(
      title = "Human-Like Voice (TTS)",
      items =
        buildList {
          add(
            Material3SettingsItem(
              icon = null,
              customIcon = { Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null) },
              title = { Text("Voice Engine") },
              description = { Text(ttsEngine.label) },
              onClick = { showEngineDialog = true },
            ),
          )
          when (ttsEngine) {
            ShadowingTtsEngine.OPENAI_COMPATIBLE -> {
              add(
                Material3SettingsItem(
                  title = { Text("API Key") },
                  description = { Text(if (ttsApiKey.isBlank()) "Not set (will fall back to System TTS)" else "••••••••${ttsApiKey.takeLast(4)}") },
                  onClick = { showTtsApiKeyDialog = true },
                ),
              )
              add(
                Material3SettingsItem(
                  title = { Text("Voice") },
                  description = { Text(ttsVoice.replaceFirstChar { it.uppercase() }) },
                  onClick = { showNeuralVoiceDialog = true },
                ),
              )
              add(
                Material3SettingsItem(
                  title = { Text("Model") },
                  description = { Text(ttsModel) },
                  onClick = { showTtsModelDialog = true },
                ),
              )
              add(
                Material3SettingsItem(
                  title = { Text("Endpoint URL") },
                  description = { Text(ttsBaseUrl) },
                  onClick = { showBaseUrlDialog = true },
                ),
              )
            }
            ShadowingTtsEngine.ELEVENLABS -> {
              add(
                Material3SettingsItem(
                  title = { Text("ElevenLabs API Key") },
                  description = { Text(if (elevenLabsApiKey.isBlank()) "Not set (will fall back to System TTS)" else "••••••••${elevenLabsApiKey.takeLast(4)}") },
                  onClick = { showElevenKeyDialog = true },
                ),
              )
              add(
                Material3SettingsItem(
                  title = { Text("ElevenLabs Voice ID") },
                  description = { Text(elevenLabsVoiceId) },
                  onClick = { showElevenVoiceDialog = true },
                ),
              )
            }
            ShadowingTtsEngine.SYSTEM_TTS -> {
              add(
                Material3SettingsItem(
                  title = { Text("On-device English Voice") },
                  description = {
                    Text(
                      if (systemVoiceName.isBlank()) "Auto (Highest Quality English)"
                      else availableSystemVoices.firstOrNull { it.name == systemVoiceName }?.displayLabel ?: systemVoiceName,
                    )
                  },
                  onClick = { showSystemVoiceDialog = true },
                ),
              )
            }
          }
          add(
            Material3SettingsItem(
              title = { Text("Voice speed (${formatSpeed(ttsRate)})") },
              description = {
                Slider(
                  value = ttsRate,
                  onValueChange = { ttsRate = it },
                  valueRange = 0.65f..1.20f,
                )
              },
            ),
          )
          add(
            Material3SettingsItem(
              icon = null,
              customIcon = { Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null) },
              title = { Text(stringResource(R.string.shadowing_test_voice)) },
              description = { Text("Play a short English tutor sample right now") },
              onClick = {
                scope.launch {
                  try {
                    neuralSpeaker.speak(
                      text = "That Arizona sky is burning in your eyes — it means the memory of love feels bright and unforgettable.",
                      rate = ttsRate,
                      voiceName = systemVoiceName.takeIf { it.isNotBlank() },
                    )
                    neuralSpeaker.lastFallbackReason.value?.let { reason ->
                      Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
                    }
                  } catch (e: Exception) {
                    Toast.makeText(context, e.localizedMessage ?: "Voice test failed", Toast.LENGTH_SHORT).show()
                  }
                }
              },
            ),
          )
        },
    )

    Spacer(Modifier.height(14.dp))

    // 3. Song Explanations (Feature 2)
    Material3SettingsGroup(
      title = "Song Explanations (Feature 2)",
      items =
        listOf(
          Material3SettingsItem(
            icon = null,
            customIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
            title = { Text(stringResource(R.string.shadowing_auto_explain)) },
            description = { Text(stringResource(R.string.shadowing_auto_explain_desc)) },
            trailingContent = { EchoSwitch(checked = autoExplain, onCheckedChange = { autoExplain = it }) },
            onClick = { autoExplain = !autoExplain },
          ),
          Material3SettingsItem(
            icon = null,
            customIcon = { Icon(Icons.Rounded.Translate, contentDescription = null) },
            title = { Text("English level") },
            description = { Text(explanationLevel.label) },
            onClick = { showExplanationLevelDialog = true },
          ),
          Material3SettingsItem(
            title = { Text(stringResource(R.string.shadowing_show_references)) },
            description = { Text("Explain phrases like \"Arizona sky\" or \"California gold\"") },
            trailingContent = { EchoSwitch(checked = showReferences, onCheckedChange = { showReferences = it }) },
            onClick = { showReferences = !showReferences },
          ),
          Material3SettingsItem(
            title = { Text(stringResource(R.string.shadowing_show_listening_tips)) },
            description = { Text("Highlight connected speech and dropped sounds") },
            trailingContent = { EchoSwitch(checked = showListeningTips, onCheckedChange = { showListeningTips = it }) },
            onClick = { showListeningTips = !showListeningTips },
          ),
          Material3SettingsItem(
            title = { Text(stringResource(R.string.shadowing_use_echo_ai)) },
            description = { Text(stringResource(R.string.shadowing_use_echo_ai_desc)) },
            trailingContent = { EchoSwitch(checked = useAiSettings, onCheckedChange = { useAiSettings = it }) },
            onClick = { useAiSettings = !useAiSettings },
          ),
          Material3SettingsItem(
            title = { Text("Open AI Settings") },
            description = { Text("Configure OpenRouter, OpenAI, Gemini, Claude, or free Kilo") },
            onClick = { navController.navigate("settings/ai") },
          ),
        ),
    )

    Spacer(Modifier.height(14.dp))

    // 4. Lyrics & Offline Cache
    Material3SettingsGroup(
      title = "Lyrics & Offline Cache",
      items =
        listOf(
          Material3SettingsItem(
            icon = null,
            customIcon = { Icon(Icons.Rounded.Subtitles, contentDescription = null) },
            title = { Text(stringResource(R.string.shadowing_group_sentences)) },
            description = { Text(stringResource(R.string.shadowing_group_sentences_desc)) },
            trailingContent = { EchoSwitch(checked = groupSentences, onCheckedChange = { groupSentences = it }) },
            onClick = { groupSentences = !groupSentences },
          ),
          Material3SettingsItem(
            title = { Text(stringResource(R.string.shadowing_expand_contractions)) },
            description = { Text(stringResource(R.string.shadowing_expand_contractions_desc)) },
            trailingContent = { EchoSwitch(checked = expandContractions, onCheckedChange = { expandContractions = it }) },
            onClick = { expandContractions = !expandContractions },
          ),
          Material3SettingsItem(
            title = { Text(stringResource(R.string.shadowing_auto_advance)) },
            description = { Text(stringResource(R.string.shadowing_auto_advance_desc)) },
            trailingContent = { EchoSwitch(checked = autoAdvance, onCheckedChange = { autoAdvance = it }) },
            onClick = { autoAdvance = !autoAdvance },
          ),
          Material3SettingsItem(
            icon = null,
            customIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
            title = { Text(stringResource(R.string.shadowing_clear_cache)) },
            description = { Text("Cached offline data: ${formatCacheSize(cacheBytes)}") },
            onClick = {
              NeuralTtsSpeaker.clearCache(context)
              ShadowingExplanationService.clearCache(context)
              cacheBytes = 0L
              Toast.makeText(context, "Shadowing cache cleared", Toast.LENGTH_SHORT).show()
            },
          ),
        ),
    )

    Spacer(Modifier.height(24.dp))
  }

  TopAppBar(
    title = { Text(stringResource(R.string.shadowing_practice)) },
    navigationIcon = {
      IconButton(onClick = navController::navigateUp) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
      }
    },
    scrollBehavior = scrollBehavior,
  )
}

private fun formatSpeed(speed: Float): String = String.format(Locale.US, "%.2fx", speed)

private fun formatCacheSize(bytes: Long): String =
  when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
  }
