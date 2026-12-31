package echo.music.iad1tya.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.AiProviderKey
import echo.music.iad1tya.constants.OpenRouterApiKey
import echo.music.iad1tya.constants.OpenRouterBaseUrlKey
import echo.music.iad1tya.constants.OpenRouterModelKey
import echo.music.iad1tya.constants.ShadowingAutoAdvanceKey
import echo.music.iad1tya.constants.ShadowingAutoExplainKey
import echo.music.iad1tya.constants.ShadowingAutoNextSongKey
import echo.music.iad1tya.constants.ShadowingElevenLabsApiKey
import echo.music.iad1tya.constants.ShadowingElevenLabsVoiceIdKey
import echo.music.iad1tya.constants.ShadowingEnableExplanationsKey
import echo.music.iad1tya.constants.ShadowingEnableNormalReplayKey
import echo.music.iad1tya.constants.ShadowingEnableSlowReplayKey
import echo.music.iad1tya.constants.ShadowingEnableSpeakStepKey
import echo.music.iad1tya.constants.ShadowingExpandContractionsKey
import echo.music.iad1tya.constants.ShadowingExplanationLevelKey
import echo.music.iad1tya.constants.ShadowingFadeInMsKey
import echo.music.iad1tya.constants.ShadowingFadeOutMsKey
import echo.music.iad1tya.constants.ShadowingGeminiApiKey
import echo.music.iad1tya.constants.ShadowingGeminiModelKey
import echo.music.iad1tya.constants.ShadowingGeminiVoiceKey
import echo.music.iad1tya.constants.ShadowingGeniusTokenKey
import echo.music.iad1tya.constants.ShadowingGroupSentencesKey
import echo.music.iad1tya.constants.ShadowingLocalVoiceIdKey
import echo.music.iad1tya.constants.ShadowingNormalReplaySpeedKey
import echo.music.iad1tya.constants.ShadowingOriginalSpeedKey
import echo.music.iad1tya.constants.ShadowingPauseMsKey
import echo.music.iad1tya.constants.ShadowingPrefetchNextCountKey
import echo.music.iad1tya.constants.ShadowingReplaySpeedKey
import echo.music.iad1tya.constants.ShadowingScreenOffVolumeSkipKey
import echo.music.iad1tya.constants.ShadowingSentenceLengthKey
import echo.music.iad1tya.constants.ShadowingShowListeningTipsKey
import echo.music.iad1tya.constants.ShadowingShowReferencesKey
import echo.music.iad1tya.constants.ShadowingShowStatusOverlayKey
import echo.music.iad1tya.constants.ShadowingSkipRepeatedLinesKey
import echo.music.iad1tya.constants.ShadowingSkipVocalizationsKey
import echo.music.iad1tya.constants.ShadowingSpeakExplanationKey
import echo.music.iad1tya.constants.ShadowingSpeakReferencesKey
import echo.music.iad1tya.constants.ShadowingTtsApiKey
import echo.music.iad1tya.constants.ShadowingTtsBaseUrlKey
import echo.music.iad1tya.constants.ShadowingTtsEngineKey
import echo.music.iad1tya.constants.ShadowingTtsModelKey
import echo.music.iad1tya.constants.ShadowingTtsRateKey
import echo.music.iad1tya.constants.ShadowingTtsVoiceKey
import echo.music.iad1tya.constants.ShadowingUseAiSettingsKey
import echo.music.iad1tya.constants.ShadowingVoiceNameKey
import echo.music.iad1tya.lyrics.shadowing.ExplanationLevel
import echo.music.iad1tya.lyrics.shadowing.SentenceLengthPreset
import echo.music.iad1tya.lyrics.shadowing.ShadowingTtsEngine
import echo.music.iad1tya.shadowing.AiExplanationConfig
import echo.music.iad1tya.shadowing.AndroidTtsSpeaker
import echo.music.iad1tya.shadowing.NeuralTtsSettings
import echo.music.iad1tya.shadowing.NeuralTtsSpeaker
import echo.music.iad1tya.shadowing.ShadowingExplanationService
import echo.music.iad1tya.shadowing.ShadowingSessionManager
import echo.music.iad1tya.shadowing.localtts.LocalVoiceCatalog
import echo.music.iad1tya.ui.component.EchoSwitch
import echo.music.iad1tya.ui.component.EnumDialog
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.ui.component.TextFieldDialog
import echo.music.iad1tya.utils.rememberPreference
import java.util.Locale
import kotlin.math.roundToInt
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
  var fadeInMs by rememberPreference(ShadowingFadeInMsKey, 140L)
  var fadeOutMs by rememberPreference(ShadowingFadeOutMsKey, 220L)
  var groupSentences by rememberPreference(ShadowingGroupSentencesKey, true)
  var sentenceLengthRaw by rememberPreference(ShadowingSentenceLengthKey, SentenceLengthPreset.MEDIUM.name)
  var skipVocalizations by rememberPreference(ShadowingSkipVocalizationsKey, true)
  var skipRepeatedLines by rememberPreference(ShadowingSkipRepeatedLinesKey, true)
  var expandContractions by rememberPreference(ShadowingExpandContractionsKey, true)
  var autoAdvance by rememberPreference(ShadowingAutoAdvanceKey, true)
  var autoNextSong by rememberPreference(ShadowingAutoNextSongKey, true)
  var screenOffVolumeSkip by rememberPreference(ShadowingScreenOffVolumeSkipKey, true)
  var systemVoiceName by rememberPreference(ShadowingVoiceNameKey, "")

  var ttsEngineRaw by rememberPreference(ShadowingTtsEngineKey, ShadowingTtsEngine.SYSTEM_TTS.name)
  var localVoiceId by rememberPreference(ShadowingLocalVoiceIdKey, "en_US-lessac-medium")
  var ttsBaseUrl by rememberPreference(ShadowingTtsBaseUrlKey, NeuralTtsSettings.DEFAULT_OPENAI_SPEECH_URL)
  var ttsApiKey by rememberPreference(ShadowingTtsApiKey, "")
  var ttsModel by rememberPreference(ShadowingTtsModelKey, NeuralTtsSettings.DEFAULT_OPENAI_TTS_MODEL)
  var ttsVoice by rememberPreference(ShadowingTtsVoiceKey, NeuralTtsSettings.DEFAULT_OPENAI_TTS_VOICE)
  var geminiApiKey by rememberPreference(ShadowingGeminiApiKey, "")
  var geminiModel by rememberPreference(ShadowingGeminiModelKey, NeuralTtsSettings.DEFAULT_GEMINI_TTS_MODEL)
  var geminiVoice by rememberPreference(ShadowingGeminiVoiceKey, NeuralTtsSettings.DEFAULT_GEMINI_TTS_VOICE)
  var elevenLabsApiKey by rememberPreference(ShadowingElevenLabsApiKey, "")
  var elevenLabsVoiceId by rememberPreference(ShadowingElevenLabsVoiceIdKey, NeuralTtsSettings.DEFAULT_ELEVENLABS_VOICE_ID)

  var enableExplanations by rememberPreference(ShadowingEnableExplanationsKey, true)
  var speakExplanation by rememberPreference(ShadowingSpeakExplanationKey, true)
  var speakReferences by rememberPreference(ShadowingSpeakReferencesKey, true)
  var autoExplain by rememberPreference(ShadowingAutoExplainKey, true)
  var explanationLevelRaw by rememberPreference(ShadowingExplanationLevelKey, ExplanationLevel.SIMPLE.name)
  var showReferences by rememberPreference(ShadowingShowReferencesKey, true)
  var showListeningTips by rememberPreference(ShadowingShowListeningTipsKey, true)
  var useAiSettings by rememberPreference(ShadowingUseAiSettingsKey, true)
  var geniusToken by rememberPreference(ShadowingGeniusTokenKey, "")
  var prefetchNextCount by rememberPreference(ShadowingPrefetchNextCountKey, 2)
  var showStatusOverlay by rememberPreference(ShadowingShowStatusOverlayKey, true)

  val aiProvider by rememberPreference(AiProviderKey, "Kilo")
  val echoAiKey by rememberPreference(OpenRouterApiKey, "")
  val openRouterBaseUrl by rememberPreference(OpenRouterBaseUrlKey, "https://api.kilo.ai/api/gateway/chat/completions")
  val openRouterModel by rememberPreference(OpenRouterModelKey, "kilo-auto/free")

  val effectiveGeminiKey =
    geminiApiKey.ifBlank {
      if (aiProvider.equals("Gemini", ignoreCase = true)) echoAiKey else ""
    }

  val ttsEngine = remember(ttsEngineRaw) {
    runCatching { ShadowingTtsEngine.valueOf(ttsEngineRaw) }.getOrDefault(ShadowingTtsEngine.SYSTEM_TTS)
  }
  val explanationLevel = remember(explanationLevelRaw) {
    runCatching { ExplanationLevel.valueOf(explanationLevelRaw) }.getOrDefault(ExplanationLevel.SIMPLE)
  }
  val sentenceLength = remember(sentenceLengthRaw) {
    runCatching { SentenceLengthPreset.valueOf(sentenceLengthRaw) }.getOrDefault(SentenceLengthPreset.MEDIUM)
  }

  val voiceManager = remember(context) { ShadowingSessionManager.ensureVoiceManager(context) }
  val installedVoiceIds by voiceManager.installedIds.collectAsState()
  val downloadState by voiceManager.downloadState.collectAsState()

  val previewSystemTts = remember(context) { AndroidTtsSpeaker(context) }
  val availableSystemVoices by previewSystemTts.availableVoices.collectAsState()
  DisposableEffect(previewSystemTts) {
    onDispose { previewSystemTts.release() }
  }

  var cacheBytes by remember { mutableLongStateOf(0L) }
  var voiceDiskBytes by remember { mutableLongStateOf(0L) }
  LaunchedEffect(installedVoiceIds) {
    val (cBytes, vBytes) =
      kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        (NeuralTtsSpeaker.cacheSizeBytes(context) + ShadowingExplanationService.cacheSizeBytes(context)) to
          voiceManager.totalDiskBytes()
      }
    cacheBytes = cBytes
    voiceDiskBytes = vBytes
  }

  var showSpeakPauseDialog by rememberSaveable { mutableStateOf(false) }
  var showLengthDialog by rememberSaveable { mutableStateOf(false) }
  var showEngineDialog by rememberSaveable { mutableStateOf(false) }
  var showGeminiVoiceDialog by rememberSaveable { mutableStateOf(false) }
  var showGeminiKeyDialog by rememberSaveable { mutableStateOf(false) }
  var showGeminiModelDialog by rememberSaveable { mutableStateOf(false) }
  var showNeuralVoiceDialog by rememberSaveable { mutableStateOf(false) }
  var showSystemVoiceDialog by rememberSaveable { mutableStateOf(false) }
  var showExplanationLevelDialog by rememberSaveable { mutableStateOf(false) }
  var showBaseUrlDialog by rememberSaveable { mutableStateOf(false) }
  var showTtsApiKeyDialog by rememberSaveable { mutableStateOf(false) }
  var showTtsModelDialog by rememberSaveable { mutableStateOf(false) }
  var showElevenKeyDialog by rememberSaveable { mutableStateOf(false) }
  var showElevenVoiceDialog by rememberSaveable { mutableStateOf(false) }
  var showGeniusTokenDialog by rememberSaveable { mutableStateOf(false) }
  var showPrefetchDialog by rememberSaveable { mutableStateOf(false) }

  var isTestingAi by remember { mutableStateOf(false) }
  var aiTestMessage by remember { mutableStateOf<String?>(null) }
  var aiTestSuccess by remember { mutableStateOf<Boolean?>(null) }
  var isTestingGenius by remember { mutableStateOf(false) }
  var geniusTestMessage by remember { mutableStateOf<String?>(null) }
  var geniusTestSuccess by remember { mutableStateOf<Boolean?>(null) }

  LaunchedEffect(useAiSettings, aiProvider, openRouterBaseUrl, openRouterModel, echoAiKey) {
    aiTestMessage = null
    aiTestSuccess = null
  }
  LaunchedEffect(geniusToken) {
    geniusTestMessage = null
    geniusTestSuccess = null
  }

  if (showPrefetchDialog) {
    EnumDialog(
      onDismiss = { showPrefetchDialog = false },
      onSelect = { prefetchNextCount = it; showPrefetchDialog = false },
      title = "Preload upcoming songs",
      current = prefetchNextCount,
      values = listOf(0, 1, 2, 3, 4, 5),
      valueText = { count -> if (count == 0) "Off" else "Next $count song${if (count == 1) "" else "s"}" },
    )
  }

  if (showSpeakPauseDialog) {
    EnumDialog(
      onDismiss = { showSpeakPauseDialog = false },
      onSelect = { speakPauseMs = it; showSpeakPauseDialog = false },
      title = "Step 3 • Speak pause",
      current = speakPauseMs,
      values = listOf(2_000L, 3_000L, 4_000L, 5_000L, 7_000L),
      valueText = { "${it / 1000} seconds" },
    )
  }
  if (showLengthDialog) {
    EnumDialog(
      onDismiss = { showLengthDialog = false },
      onSelect = { sentenceLengthRaw = it.name; showLengthDialog = false },
      title = "Sentence length",
      current = sentenceLength,
      values = SentenceLengthPreset.entries,
      valueText = { "${it.label} (max ${it.maxWords} words)" },
    )
  }
  if (showEngineDialog) {
    EnumDialog(
      onDismiss = { showEngineDialog = false },
      onSelect = {
        ttsEngineRaw = it.name
        if (it == ShadowingTtsEngine.PIPER_LOCAL || it == ShadowingTtsEngine.KOKORO_LOCAL) {
          val matching = LocalVoiceCatalog.findById(localVoiceId)?.takeIf { spec -> spec.engine == it }
          if (matching == null) {
            localVoiceId = LocalVoiceCatalog.defaultForEngine(it).id
          }
        }
        showEngineDialog = false
      },
      title = "Voice Engine",
      current = ttsEngine,
      values = ShadowingTtsEngine.entries,
      valueText = { it.label },
    )
  }
  if (showGeminiVoiceDialog) {
    EnumDialog(
      onDismiss = { showGeminiVoiceDialog = false },
      onSelect = { geminiVoice = it; showGeminiVoiceDialog = false },
      title = "Gemini Voice",
      current = geminiVoice,
      values = NeuralTtsSettings.GEMINI_VOICES,
      valueText = { it },
    )
  }
  if (showGeminiKeyDialog) {
    TextFieldDialog(
      title = { Text("Gemini API Key (Free tier)") },
      initialTextFieldValue = TextFieldValue(geminiApiKey),
      keyboardType = KeyboardType.Password,
      visualTransformation = PasswordVisualTransformation(),
      onDismiss = { showGeminiKeyDialog = false },
      onDone = { geminiApiKey = it.trim() },
    )
  }
  if (showGeminiModelDialog) {
    TextFieldDialog(
      title = { Text("Gemini TTS Model") },
      initialTextFieldValue = TextFieldValue(geminiModel),
      onDismiss = { showGeminiModelDialog = false },
      onDone = { geminiModel = it.trim().ifBlank { NeuralTtsSettings.DEFAULT_GEMINI_TTS_MODEL } },
    )
  }
  if (showNeuralVoiceDialog) {
    EnumDialog(
      onDismiss = { showNeuralVoiceDialog = false },
      onSelect = { ttsVoice = it; showNeuralVoiceDialog = false },
      title = "Neural Voice",
      current = ttsVoice,
      values = NeuralTtsSettings.OPENAI_VOICES,
      valueText = { it.replaceFirstChar { ch -> ch.uppercase() } },
    )
  }
  if (showSystemVoiceDialog) {
    val options = listOf("") + availableSystemVoices.map { it.name }
    EnumDialog(
      onDismiss = { showSystemVoiceDialog = false },
      onSelect = { systemVoiceName = it; showSystemVoiceDialog = false },
      title = "On-device System Voice",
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
      title = { Text("Speech Endpoint URL") },
      initialTextFieldValue = TextFieldValue(ttsBaseUrl),
      keyboardType = KeyboardType.Uri,
      onDismiss = { showBaseUrlDialog = false },
      onDone = { ttsBaseUrl = it.trim().ifBlank { NeuralTtsSettings.DEFAULT_OPENAI_SPEECH_URL } },
    )
  }
  if (showTtsApiKeyDialog) {
    TextFieldDialog(
      title = { Text("Voice API Key") },
      initialTextFieldValue = TextFieldValue(ttsApiKey),
      keyboardType = KeyboardType.Password,
      visualTransformation = PasswordVisualTransformation(),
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
      keyboardType = KeyboardType.Password,
      visualTransformation = PasswordVisualTransformation(),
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
  if (showGeniusTokenDialog) {
    TextFieldDialog(
      title = { Text("Genius API Token (Optional)") },
      initialTextFieldValue = TextFieldValue(geniusToken),
      keyboardType = KeyboardType.Password,
      visualTransformation = PasswordVisualTransformation(),
      onDismiss = { showGeniusTokenDialog = false },
      onDone = { geniusToken = it.trim() },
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
      text = "English practice • mixed-language songs play foreign lines normally",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
    )

    // 1. Practice Flow & Smooth Speed Sliders
    Material3SettingsGroup(
      title = "Practice Flow & Speeds",
      items =
        listOf(
          Material3SettingsItem(
            customIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null) },
            title = { Text("Step 1 • Listen speed") },
            description = {
              SmoothSpeedSlider(
                label = "Listen speed",
                value = listenSpeed,
                valueRange = 0.60f..1.25f,
                onCommit = { listenSpeed = it },
              )
            },
          ),
          Material3SettingsItem(
            customIcon = { Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null) },
            title = { Text(stringResource(R.string.shadowing_speak_explanation)) },
            description = { Text(stringResource(R.string.shadowing_speak_explanation_desc)) },
            trailingContent = { EchoSwitch(checked = speakExplanation, onCheckedChange = { speakExplanation = it }) },
            onClick = { speakExplanation = !speakExplanation },
            enabled = enableExplanations,
          ),
          Material3SettingsItem(
            customIcon = { Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null) },
            title = { Text(stringResource(R.string.shadowing_enable_speak_step)) },
            description = { Text(stringResource(R.string.shadowing_enable_speak_step_desc)) },
            trailingContent = { EchoSwitch(checked = enableSpeakStep, onCheckedChange = { enableSpeakStep = it }) },
            onClick = { enableSpeakStep = !enableSpeakStep },
          ),
          Material3SettingsItem(
            customIcon = { Icon(Icons.Rounded.Speed, contentDescription = null) },
            title = { Text("Step 3 • Speak pause") },
            description = { Text("${speakPauseMs / 1000} seconds to repeat aloud") },
            onClick = { showSpeakPauseDialog = true },
            enabled = enableSpeakStep,
          ),
          Material3SettingsItem(
            customIcon = { Icon(Icons.Rounded.Replay, contentDescription = null) },
            title = { Text("Slow first replay") },
            description = {
              SmoothSpeedSlider(
                label = "Slow first replay speed",
                value = slowReplaySpeed,
                valueRange = 0.50f..1.00f,
                enabled = enableSlowReplay,
                onCommit = { slowReplaySpeed = it },
              )
            },
            trailingContent = { EchoSwitch(checked = enableSlowReplay, onCheckedChange = { enableSlowReplay = it }) },
            onClick = { enableSlowReplay = !enableSlowReplay },
          ),
          Material3SettingsItem(
            customIcon = { Icon(Icons.Rounded.Replay, contentDescription = null) },
            title = { Text("Normal second replay") },
            description = {
              SmoothSpeedSlider(
                label = "Normal second replay speed",
                value = normalReplaySpeed,
                valueRange = 0.75f..1.25f,
                enabled = enableNormalReplay,
                onCommit = { normalReplaySpeed = it },
              )
            },
            trailingContent = { EchoSwitch(checked = enableNormalReplay, onCheckedChange = { enableNormalReplay = it }) },
            onClick = { enableNormalReplay = !enableNormalReplay },
          ),
          Material3SettingsItem(
            customIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null) },
            title = { Text("Fade-in duration") },
            description = {
              SmoothMsSlider(
                label = "Fade-in duration",
                valueMs = fadeInMs,
                maxMs = 600L,
                onCommit = { fadeInMs = it },
              )
            },
          ),
          Material3SettingsItem(
            customIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null) },
            title = { Text("Fade-out duration") },
            description = {
              SmoothMsSlider(
                label = "Fade-out duration",
                valueMs = fadeOutMs,
                maxMs = 800L,
                onCommit = { fadeOutMs = it },
              )
            },
          ),
          Material3SettingsItem(
            customIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null) },
            title = { Text("Screen-off & volume skip") },
            description = { Text("Double-tap Vol+ / Vol− to jump next / previous lyric (screen off, Bluetooth, or in-app; single tap adjusts volume)") },
            trailingContent = { EchoSwitch(checked = screenOffVolumeSkip, onCheckedChange = { screenOffVolumeSkip = it }) },
            onClick = { screenOffVolumeSkip = !screenOffVolumeSkip },
          ),
        ),
    )

    Spacer(Modifier.height(14.dp))

    // 2. Smart Lyric Flow & Length
    Material3SettingsGroup(
      title = "Lyric Flow & Length",
      items =
        listOf(
          Material3SettingsItem(
            customIcon = { Icon(Icons.Rounded.Subtitles, contentDescription = null) },
            title = { Text("Sentence length") },
            description = { Text("${sentenceLength.label} (max ${sentenceLength.maxWords} words)") },
            onClick = { showLengthDialog = true },
          ),
          Material3SettingsItem(
            customIcon = { Icon(Icons.Rounded.FilterAlt, contentDescription = null) },
            title = { Text("Play filler lines without explaining") },
            description = { Text("Lines like \"Ooh, ooh, ooh\" still play in song order without TTS") },
            trailingContent = { EchoSwitch(checked = skipVocalizations, onCheckedChange = { skipVocalizations = it }) },
            onClick = { skipVocalizations = !skipVocalizations },
          ),
          Material3SettingsItem(
            customIcon = { Icon(Icons.Rounded.FilterAlt, contentDescription = null) },
            title = { Text("Play repeated choruses without explaining") },
            description = { Text("Full shadowing on the 1st time; repeats flow normally once") },
            trailingContent = { EchoSwitch(checked = skipRepeatedLines, onCheckedChange = { skipRepeatedLines = it }) },
            onClick = { skipRepeatedLines = !skipRepeatedLines },
          ),
          Material3SettingsItem(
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
        ),
    )

    Spacer(Modifier.height(14.dp))

    // 3. Voices (Offline Downloadable Piper / Kokoro + Cloud + System)
    Material3SettingsGroup(
      title = "Voice Engine & Offline Models",
      items =
        buildList {
          add(
            Material3SettingsItem(
              customIcon = { Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null) },
              title = { Text("Active Voice Engine") },
              description = { Text(ttsEngine.label) },
              onClick = { showEngineDialog = true },
            ),
          )
          when (ttsEngine) {
            ShadowingTtsEngine.PIPER_LOCAL, ShadowingTtsEngine.KOKORO_LOCAL -> {
              val engineVoices = LocalVoiceCatalog.voicesForEngine(ttsEngine)
              engineVoices.forEach { spec ->
                val installed = spec.id in installedVoiceIds
                val isSelected = localVoiceId == spec.id
                val isThisDownloading = downloadState.voiceId == spec.id
                val thisError = downloadState.error?.takeIf { downloadState.failedVoiceId == spec.id }
                val startDownload = {
                  voiceManager.clearDownloadError()
                  ShadowingSessionManager.startVoiceDownload(context, spec) { res ->
                    res.onSuccess {
                      localVoiceId = spec.id
                      Toast.makeText(context, "Ready offline!", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                      Toast.makeText(context, err.message ?: "Download failed", Toast.LENGTH_LONG).show()
                    }
                  }
                }
                add(
                  Material3SettingsItem(
                    customIcon = {
                      Icon(
                        imageVector = if (installed && isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
                        contentDescription = null,
                        tint =
                          when {
                            thisError != null -> MaterialTheme.colorScheme.error
                            installed && isSelected -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                          },
                      )
                    },
                    title = { Text(spec.displayName) },
                    description = {
                      Column {
                        Text(
                          text =
                            when {
                              isThisDownloading -> downloadState.statusLabel
                              thisError != null -> thisError
                              installed && isSelected -> "Selected • Ready offline"
                              installed -> "Downloaded • Tap to use"
                              else -> spec.subtitle
                            },
                          color =
                            if (thisError != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (isThisDownloading) {
                          Spacer(Modifier.height(6.dp))
                          LinearProgressIndicator(
                            progress = { downloadState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                          )
                        }
                      }
                    },
                    trailingContent = {
                      if (installed) {
                        IconButton(
                          onClick = {
                            voiceManager.deleteVoice(spec)
                            ShadowingSessionManager.invalidateLocalVoiceCache()
                            Toast.makeText(context, "Removed ${spec.displayName}", Toast.LENGTH_SHORT).show()
                          },
                        ) {
                          Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete voice")
                        }
                      } else if (!downloadState.isDownloading) {
                        TextButton(onClick = startDownload) {
                          Text(if (thisError != null) "Retry" else "Get")
                        }
                      }
                    },
                    onClick = {
                      if (installed) {
                        localVoiceId = spec.id
                      } else if (!downloadState.isDownloading) {
                        startDownload()
                      }
                    },
                  ),
                )
              }
            }
            ShadowingTtsEngine.GEMINI_TTS -> {
              add(
                Material3SettingsItem(
                  title = { Text("Gemini API Key (Free tier)") },
                  description = {
                    Text(
                      when {
                        geminiApiKey.isNotBlank() -> "••••••••${geminiApiKey.takeLast(4)} (get free key at aistudio.google.com)"
                        effectiveGeminiKey.isNotBlank() -> "Reusing key from Settings → AI Settings"
                        else -> "Not set — get a free key at aistudio.google.com"
                      },
                    )
                  },
                  onClick = { showGeminiKeyDialog = true },
                ),
              )
              add(
                Material3SettingsItem(
                  title = { Text("Gemini Voice") },
                  description = { Text(geminiVoice) },
                  onClick = { showGeminiVoiceDialog = true },
                ),
              )
              add(
                Material3SettingsItem(
                  title = { Text("Gemini TTS Model") },
                  description = { Text(geminiModel) },
                  onClick = { showGeminiModelDialog = true },
                ),
              )
            }
            ShadowingTtsEngine.OPENAI_COMPATIBLE -> {
              add(
                Material3SettingsItem(
                  title = { Text("API Key") },
                  description = { Text(if (ttsApiKey.isBlank()) "Not set (uses System TTS fallback)" else "••••••••${ttsApiKey.takeLast(4)}") },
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
                  description = { Text(if (elevenLabsApiKey.isBlank()) "Not set (uses System TTS fallback)" else "••••••••${elevenLabsApiKey.takeLast(4)}") },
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
              title = { Text("Voice speed") },
              description = {
                Column {
                  SmoothSpeedSlider(
                    label = "Voice speed",
                    value = ttsRate,
                    valueRange = 0.65f..1.25f,
                    onCommit = { ttsRate = it },
                  )
                  if (ttsEngine == ShadowingTtsEngine.GEMINI_TTS) {
                    Text(
                      text = "Gemini maps speed to slow, normal, or brisk pacing.",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
              },
            ),
          )
          add(
            Material3SettingsItem(
              customIcon = { Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null) },
              title = { Text(stringResource(R.string.shadowing_test_voice)) },
              description = { Text("Play a short English tutor sample right now") },
              onClick = {
                scope.launch {
                  try {
                    val settingsSnapshot =
                      NeuralTtsSettings(
                        engine = ttsEngine,
                        localVoiceId = localVoiceId,
                        baseUrl = ttsBaseUrl,
                        apiKey = ttsApiKey,
                        model = ttsModel,
                        voice = ttsVoice,
                        geminiApiKey = effectiveGeminiKey,
                        geminiModel = geminiModel,
                        geminiVoice = geminiVoice,
                        elevenLabsApiKey = elevenLabsApiKey,
                        elevenLabsVoiceId = elevenLabsVoiceId,
                      )
                    val fallbackMsg =
                      ShadowingSessionManager.testVoice(
                        context = context,
                        text = "That Arizona sky is burning in your eyes.",
                        settings = settingsSnapshot,
                        rate = ttsRate,
                        systemVoiceName = systemVoiceName.takeIf { it.isNotBlank() },
                      )
                    fallbackMsg?.let { reason ->
                      Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
                    }
                  } catch (_: Exception) {
                    Toast.makeText(context, "Could not test voice right now.", Toast.LENGTH_SHORT).show()
                  }
                }
              },
            ),
          )
        },
    )

    Spacer(Modifier.height(14.dp))

    // 4. Song Explanations & Opt-in Deep Fetch
    Material3SettingsGroup(
      title = "Song Explanations & Deep Fetch",
      items =
        buildList {
          add(
            Material3SettingsItem(
              customIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
              title = { Text("Enable song explanations") },
              description = { Text("Turn off for pure Listen → Replay practice with zero AI calls") },
              trailingContent = { EchoSwitch(checked = enableExplanations, onCheckedChange = { enableExplanations = it }) },
              onClick = { enableExplanations = !enableExplanations },
            ),
          )
          add(
            Material3SettingsItem(
              title = { Text(stringResource(R.string.shadowing_auto_explain)) },
              description = { Text("Fetches the active line first in a fast 2-line request") },
              trailingContent = { EchoSwitch(checked = autoExplain, onCheckedChange = { autoExplain = it }) },
              onClick = { autoExplain = !autoExplain },
              enabled = enableExplanations,
            ),
          )
          add(
            Material3SettingsItem(
              title = { Text("Speak idiom & phrase meanings") },
              description = { Text("Read phrases aloud hands-free (e.g. \"left in the dusk means...\")") },
              trailingContent = { EchoSwitch(checked = speakReferences, onCheckedChange = { speakReferences = it }) },
              onClick = { speakReferences = !speakReferences },
              enabled = enableExplanations && speakExplanation && showReferences,
            ),
          )
          add(
            Material3SettingsItem(
              title = { Text("Auto-play next song in queue") },
              description = { Text("Continue shadowing the next song automatically when a track ends") },
              trailingContent = { EchoSwitch(checked = autoNextSong, onCheckedChange = { autoNextSong = it }) },
              onClick = { autoNextSong = !autoNextSong },
            ),
          )
          add(
            Material3SettingsItem(
              title = { Text("Preload next songs in background") },
              description = {
                Text(
                  if (prefetchNextCount == 0) "Off"
                  else "Next $prefetchNextCount song${if (prefetchNextCount == 1) "" else "s"} after current track finishes loading",
                )
              },
              onClick = { showPrefetchDialog = true },
              enabled = enableExplanations,
            ),
          )
          add(
            Material3SettingsItem(
              title = { Text("Show status banner in Shadowing") },
              description = { Text("Compact inline banner inside the Shadowing page showing preload & Deep Fetch progress") },
              trailingContent = { EchoSwitch(checked = showStatusOverlay, onCheckedChange = { showStatusOverlay = it }) },
              onClick = { showStatusOverlay = !showStatusOverlay },
            ),
          )
          add(
            Material3SettingsItem(
              customIcon = { Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
              title = { Text("Info: Deep Fetch is per-session", color = MaterialTheme.colorScheme.onSurfaceVariant) },
              description = { Text("Tap Deep Fetch on the Shadowing screen to fully load one song before playing (resets next song/session)") },
            ),
          )
          add(
            Material3SettingsItem(
              title = { Text("Genius API Token (Optional)") },
              description = {
                Text(
                  if (geniusToken.isBlank()) "Optional free token (genius.com/api-clients) for verified annotations in Deep Fetch"
                  else "••••••••${geniusToken.takeLast(4)} — included during Deep Fetch",
                )
              },
              onClick = { showGeniusTokenDialog = true },
            ),
          )
          if (geniusToken.isNotBlank()) {
            add(
              Material3SettingsItem(
                customIcon = {
                  when {
                    isTestingGenius -> CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    geniusTestSuccess == true -> Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    geniusTestSuccess == false -> Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    else -> Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                  }
                },
                title = { Text("Test Genius token") },
                description = {
                  when {
                    isTestingGenius -> Text("Checking Genius API…")
                    geniusTestMessage != null ->
                      Text(
                        geniusTestMessage!!,
                        color =
                          if (geniusTestSuccess == true) MaterialTheme.colorScheme.primary
                          else MaterialTheme.colorScheme.error,
                      )
                    else -> Text("Verify that your Client Access Token works with Deep Fetch")
                  }
                },
                enabled = !isTestingGenius,
                onClick = {
                  if (!isTestingGenius) {
                    val tokenSnapshot = geniusToken.trim()
                    isTestingGenius = true
                    geniusTestMessage = null
                    geniusTestSuccess = null
                    scope.launch {
                      try {
                        val result = ShadowingExplanationService.testGeniusToken(tokenSnapshot)
                        if (tokenSnapshot == geniusToken.trim()) {
                          result
                            .onSuccess { msg ->
                              geniusTestSuccess = true
                              geniusTestMessage = msg
                            }
                            .onFailure { err ->
                              geniusTestSuccess = false
                              geniusTestMessage = err.message ?: "Genius token check failed."
                            }
                        }
                      } finally {
                        isTestingGenius = false
                      }
                    }
                  }
                },
              ),
            )
          }
          add(
            Material3SettingsItem(
              customIcon = { Icon(Icons.Rounded.Translate, contentDescription = null) },
              title = { Text("English level") },
              description = { Text(explanationLevel.label) },
              onClick = { showExplanationLevelDialog = true },
              enabled = enableExplanations,
            ),
          )
          add(
            Material3SettingsItem(
              title = { Text(stringResource(R.string.shadowing_show_references)) },
              description = { Text("Explain phrases like \"Arizona sky\" or \"California gold\"") },
              trailingContent = { EchoSwitch(checked = showReferences, onCheckedChange = { showReferences = it }) },
              onClick = { showReferences = !showReferences },
              enabled = enableExplanations,
            ),
          )
          add(
            Material3SettingsItem(
              title = { Text(stringResource(R.string.shadowing_show_listening_tips)) },
              description = { Text("Highlight connected speech and dropped sounds") },
              trailingContent = { EchoSwitch(checked = showListeningTips, onCheckedChange = { showListeningTips = it }) },
              onClick = { showListeningTips = !showListeningTips },
              enabled = enableExplanations,
            ),
          )
          add(
            Material3SettingsItem(
              title = { Text(stringResource(R.string.shadowing_use_echo_ai)) },
              description = { Text("Free Kilo gateway works with no key; or pick Gemini in AI Settings") },
              trailingContent = { EchoSwitch(checked = useAiSettings, onCheckedChange = { useAiSettings = it }) },
              onClick = { useAiSettings = !useAiSettings },
              enabled = enableExplanations,
            ),
          )
          add(
            Material3SettingsItem(
              title = { Text("Open AI Settings") },
              description = { Text("Configure Gemini (free tier), OpenRouter, OpenAI, Claude, or free Kilo") },
              onClick = { navController.navigate("settings/ai") },
            ),
          )

          val usingKiloDefault =
            !useAiSettings ||
              openRouterBaseUrl.isBlank() ||
              aiProvider.equals("Kilo", ignoreCase = true)
          val activeAiLabel = if (usingKiloDefault) "Kilo (free)" else aiProvider
          add(
            Material3SettingsItem(
              customIcon = {
                when {
                  isTestingAi -> CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                  aiTestSuccess == true -> Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                  aiTestSuccess == false -> Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                  else -> Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                }
              },
              title = { Text("Test explanation API") },
              description = {
                when {
                  isTestingAi -> Text("Checking $activeAiLabel…")
                  aiTestMessage != null ->
                    Text(
                      aiTestMessage!!,
                      color =
                        if (aiTestSuccess == true) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error,
                    )
                  else -> Text("Verify that $activeAiLabel responds before shadowing")
                }
              },
              enabled = !isTestingAi,
              onClick = {
                if (!isTestingAi) {
                  val configSnapshot =
                    AiExplanationConfig(
                      aiProvider = aiProvider,
                      baseUrl = openRouterBaseUrl,
                      apiKey = echoAiKey,
                      model = openRouterModel,
                      level = explanationLevel,
                      useEchoAiSettings = useAiSettings,
                      geniusToken = geniusToken,
                    )
                  isTestingAi = true
                  aiTestMessage = null
                  aiTestSuccess = null
                  scope.launch {
                    try {
                      val result = ShadowingExplanationService.testAiConnection(configSnapshot)
                      val currentMatches =
                        configSnapshot.useEchoAiSettings == useAiSettings &&
                          configSnapshot.aiProvider == aiProvider &&
                          configSnapshot.baseUrl == openRouterBaseUrl &&
                          configSnapshot.model == openRouterModel &&
                          configSnapshot.apiKey == echoAiKey
                      if (currentMatches) {
                        result
                          .onSuccess { msg ->
                            aiTestSuccess = true
                            aiTestMessage = msg
                          }
                          .onFailure { err ->
                            aiTestSuccess = false
                            aiTestMessage = err.message ?: "API test failed."
                          }
                      }
                    } finally {
                      isTestingAi = false
                    }
                  }
                }
              },
            ),
          )
        },
    )

    Spacer(Modifier.height(14.dp))

    // 5. Offline Storage & Cache
    Material3SettingsGroup(
      title = "Offline Cache & Models",
      items =
        listOf(
          Material3SettingsItem(
            customIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
            title = { Text(stringResource(R.string.shadowing_clear_cache)) },
            description = { Text("Audio/explanation cache: ${formatCacheSize(cacheBytes)}") },
            onClick = {
              scope.launch {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                  NeuralTtsSpeaker.clearCache(context)
                  ShadowingExplanationService.clearCache(context)
                }
                ShadowingSessionManager.onExplanationCacheCleared()
                cacheBytes = 0L
                Toast.makeText(context, "Shadowing cache cleared", Toast.LENGTH_SHORT).show()
              }
            },
          ),
          Material3SettingsItem(
            customIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
            title = { Text("Delete downloaded voice models") },
            description = { Text("Offline voice models: ${formatCacheSize(voiceDiskBytes)}") },
            onClick = {
              scope.launch {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                  voiceManager.clearAllVoices()
                }
                ShadowingSessionManager.invalidateLocalVoiceCache()
                voiceDiskBytes = 0L
                Toast.makeText(context, "Offline voice models deleted", Toast.LENGTH_SHORT).show()
              }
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

/**
 * Zero-lag slider that tracks drag state strictly in local Compose memory and writes to DataStore
 * only once when the finger lifts (`onValueChangeFinished`).
 */
@Composable
private fun SmoothSpeedSlider(
  label: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  enabled: Boolean = true,
  onCommit: (Float) -> Unit,
) {
  var sliderPos by remember(value) { mutableFloatStateOf(value.coerceIn(valueRange.start, valueRange.endInclusive)) }
  val formatted = formatSpeed(sliderPos)
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Slider(
      value = sliderPos,
      onValueChange = { raw ->
        // Snap smoothly to 0.05x increments without touching DataStore mid-drag
        sliderPos = (raw * 20f).roundToInt() / 20f
      },
      onValueChangeFinished = {
        onCommit(sliderPos)
      },
      enabled = enabled,
      valueRange = valueRange,
      modifier =
        Modifier.weight(1f).semantics {
          contentDescription = label
          stateDescription = formatted
        },
    )
    Text(
      text = formatted,
      style = MaterialTheme.typography.labelMedium,
      color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      modifier = Modifier.widthIn(min = 52.dp),
    )
  }
}

private fun formatSpeed(speed: Float): String = String.format(Locale.US, "%.2fx", speed)

@Composable
private fun SmoothMsSlider(
  label: String,
  valueMs: Long,
  maxMs: Long,
  onCommit: (Long) -> Unit,
) {
  var sliderPos by remember(valueMs) { mutableFloatStateOf(valueMs.coerceIn(0L, maxMs).toFloat()) }
  val formatted = if (sliderPos.toLong() == 0L) "Off" else "${sliderPos.toLong()} ms"
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Slider(
      value = sliderPos,
      onValueChange = { raw ->
        // Snap smoothly to 20ms steps without touching DataStore mid-drag
        sliderPos = ((raw / 20f).roundToInt() * 20f).coerceIn(0f, maxMs.toFloat())
      },
      onValueChangeFinished = {
        onCommit(sliderPos.toLong())
      },
      valueRange = 0f..maxMs.toFloat(),
      modifier =
        Modifier.weight(1f).semantics {
          contentDescription = label
          stateDescription = formatted
        },
    )
    Text(
      text = formatted,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.primary,
      maxLines = 1,
      modifier = Modifier.widthIn(min = 62.dp),
    )
  }
}

private fun formatCacheSize(bytes: Long): String =
  when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
  }
