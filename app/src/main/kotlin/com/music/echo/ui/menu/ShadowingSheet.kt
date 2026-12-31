package echo.music.iad1tya.ui.menu

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dagger.hilt.android.EntryPointAccessors
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.LocalListenTogetherManager
import echo.music.iad1tya.LocalPlayerConnection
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
import echo.music.iad1tya.db.entities.LyricsEntity
import echo.music.iad1tya.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import echo.music.iad1tya.di.LyricsHelperEntryPoint
import echo.music.iad1tya.lyrics.LyricsUtils.parseLyrics
import echo.music.iad1tya.lyrics.shadowing.ExplanationLevel
import echo.music.iad1tya.lyrics.shadowing.SentenceLengthPreset
import echo.music.iad1tya.lyrics.shadowing.SentencePracticeMode
import echo.music.iad1tya.lyrics.shadowing.ShadowingController
import echo.music.iad1tya.lyrics.shadowing.ShadowingLine
import echo.music.iad1tya.lyrics.shadowing.ShadowingLyricsMapper
import echo.music.iad1tya.lyrics.shadowing.ShadowingPhase
import echo.music.iad1tya.lyrics.shadowing.ShadowingSentence
import echo.music.iad1tya.lyrics.shadowing.ShadowingTtsEngine
import echo.music.iad1tya.shadowing.AiExplanationConfig
import echo.music.iad1tya.shadowing.NeuralTtsSettings
import echo.music.iad1tya.shadowing.ShadowingSessionManager
import echo.music.iad1tya.shadowing.ShadowingStatusOverlay
import echo.music.iad1tya.ui.component.DefaultDialog
import echo.music.iad1tya.ui.component.ListDialog
import echo.music.iad1tya.ui.theme.NothingFonts
import echo.music.iad1tya.ui.theme.NothingRed
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.utils.dataStore
import echo.music.iad1tya.utils.rememberPreference
import echo.music.iad1tya.viewmodels.LyricsMenuViewModel
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val nonAlnumRegex = Regex("""[^a-z0-9]""")

/**
 * Redesigned Shadowing Practice sheet backed by [ShadowingSessionManager]:
 * - Survives minimizing the app, screen off, and opening Settings without losing place or lyrics.
 * - Calm, open, colorful tonal layout (zero double-nested borders or header clutter).
 * - Clickable step pills, clickable lyric card, clickable meaning card, clickable idiom chips, and
 *   clickable queue rows.
 * - Single centered Play/Pause button with live circular progress ring.
 * - Opt-in Deep Fetch button (Wikipedia + YouTube + official Genius API when configured).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShadowingSheet(
  onDismiss: () -> Unit,
  onOpenSettings: (() -> Unit)? = null,
  lyricsSearchViewModel: LyricsMenuViewModel = hiltViewModel(),
) {
  val playerConnection = LocalPlayerConnection.current ?: return
  val database = LocalDatabase.current
  val listenTogetherManager = LocalListenTogetherManager.current
  val context = LocalContext.current

  val isNothing = MaterialTheme.isNothingTheme
  val nothingTokens = MaterialTheme.nothing
  val scheme = MaterialTheme.colorScheme
  val isLightSurface = scheme.surface.luminance() > 0.5f

  val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
  val lyricsEntity by playerConnection.currentLyrics.collectAsState(initial = null)
  val currentSong by playerConnection.currentSong.collectAsState(initial = null)

  val listenSpeed by rememberPreference(ShadowingOriginalSpeedKey, 1.0f)
  val slowReplaySpeed by rememberPreference(ShadowingReplaySpeedKey, 0.85f)
  val enableSlowReplay by rememberPreference(ShadowingEnableSlowReplayKey, true)
  val enableNormalReplay by rememberPreference(ShadowingEnableNormalReplayKey, true)
  val normalReplaySpeed by rememberPreference(ShadowingNormalReplaySpeedKey, 1.0f)
  val enableSpeakStep by rememberPreference(ShadowingEnableSpeakStepKey, false)
  val speakPauseMs by rememberPreference(ShadowingPauseMsKey, 3_000L)
  val ttsRate by rememberPreference(ShadowingTtsRateKey, 0.92f)
  val fadeInMs by rememberPreference(ShadowingFadeInMsKey, 140L)
  val fadeOutMs by rememberPreference(ShadowingFadeOutMsKey, 220L)
  val groupSentences by rememberPreference(ShadowingGroupSentencesKey, true)
  val sentenceLengthRaw by rememberPreference(ShadowingSentenceLengthKey, SentenceLengthPreset.MEDIUM.name)
  val skipVocalizations by rememberPreference(ShadowingSkipVocalizationsKey, true)
  val skipRepeatedLines by rememberPreference(ShadowingSkipRepeatedLinesKey, true)
  val expandContractions by rememberPreference(ShadowingExpandContractionsKey, true)
  val autoAdvance by rememberPreference(ShadowingAutoAdvanceKey, true)
  val autoNextSong by rememberPreference(ShadowingAutoNextSongKey, true)
  val screenOffVolumeSkip by rememberPreference(ShadowingScreenOffVolumeSkipKey, true)
  val systemVoiceName by rememberPreference(ShadowingVoiceNameKey, "")

  val ttsEngineRaw by rememberPreference(ShadowingTtsEngineKey, ShadowingTtsEngine.SYSTEM_TTS.name)
  val localVoiceId by rememberPreference(ShadowingLocalVoiceIdKey, "en_US-lessac-medium")
  val ttsBaseUrl by rememberPreference(ShadowingTtsBaseUrlKey, NeuralTtsSettings.DEFAULT_OPENAI_SPEECH_URL)
  val ttsApiKey by rememberPreference(ShadowingTtsApiKey, "")
  val ttsModel by rememberPreference(ShadowingTtsModelKey, NeuralTtsSettings.DEFAULT_OPENAI_TTS_MODEL)
  val ttsVoice by rememberPreference(ShadowingTtsVoiceKey, NeuralTtsSettings.DEFAULT_OPENAI_TTS_VOICE)
  val geminiApiKey by rememberPreference(ShadowingGeminiApiKey, "")
  val geminiModel by rememberPreference(ShadowingGeminiModelKey, NeuralTtsSettings.DEFAULT_GEMINI_TTS_MODEL)
  val geminiVoice by rememberPreference(ShadowingGeminiVoiceKey, NeuralTtsSettings.DEFAULT_GEMINI_TTS_VOICE)
  val elevenLabsApiKey by rememberPreference(ShadowingElevenLabsApiKey, "")
  val elevenLabsVoiceId by rememberPreference(ShadowingElevenLabsVoiceIdKey, NeuralTtsSettings.DEFAULT_ELEVENLABS_VOICE_ID)

  val enableExplanations by rememberPreference(ShadowingEnableExplanationsKey, true)
  val speakExplanation by rememberPreference(ShadowingSpeakExplanationKey, true)
  val speakReferences by rememberPreference(ShadowingSpeakReferencesKey, true)
  val autoExplain by rememberPreference(ShadowingAutoExplainKey, true)
  val explanationLevelRaw by rememberPreference(ShadowingExplanationLevelKey, ExplanationLevel.SIMPLE.name)
  val showReferences by rememberPreference(ShadowingShowReferencesKey, true)
  val showListeningTips by rememberPreference(ShadowingShowListeningTipsKey, true)
  val useEchoAiSettings by rememberPreference(ShadowingUseAiSettingsKey, true)
  val geniusToken by rememberPreference(ShadowingGeniusTokenKey, "")
  val prefetchNextCount by rememberPreference(ShadowingPrefetchNextCountKey, 2)
  val showStatusOverlay by rememberPreference(ShadowingShowStatusOverlayKey, true)

  // Shadowing intentionally defaults to free Kilo when AiProviderKey is unset so learners get
  // explanations out of the box even before configuring Settings -> AI Settings.
  val aiProvider by rememberPreference(AiProviderKey, "Kilo")
  val openRouterApiKey by rememberPreference(OpenRouterApiKey, "")
  val openRouterBaseUrl by rememberPreference(OpenRouterBaseUrlKey, "https://api.kilo.ai/api/gateway/chat/completions")
  val openRouterModel by rememberPreference(OpenRouterModelKey, "kilo-auto/free")

  val savedLyricsOffsetMs = currentSong?.song?.lyricsOffset?.toLong() ?: 0L
  val ttsEngine = remember(ttsEngineRaw) {
    runCatching { ShadowingTtsEngine.valueOf(ttsEngineRaw) }.getOrDefault(ShadowingTtsEngine.SYSTEM_TTS)
  }
  val explanationLevel = remember(explanationLevelRaw) {
    runCatching { ExplanationLevel.valueOf(explanationLevelRaw) }.getOrDefault(ExplanationLevel.SIMPLE)
  }
  val sentenceLength = remember(sentenceLengthRaw) {
    runCatching { SentenceLengthPreset.valueOf(sentenceLengthRaw) }.getOrDefault(SentenceLengthPreset.MEDIUM)
  }
  val effectiveGeminiKey =
    geminiApiKey.ifBlank {
      if (aiProvider.equals("Gemini", ignoreCase = true)) openRouterApiKey else ""
    }

  val ttsSettings =
    remember(
      ttsEngine,
      localVoiceId,
      ttsBaseUrl,
      ttsApiKey,
      ttsModel,
      ttsVoice,
      effectiveGeminiKey,
      geminiModel,
      geminiVoice,
      elevenLabsApiKey,
      elevenLabsVoiceId,
    ) {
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
    }

  val aiConfig =
    remember(aiProvider, openRouterBaseUrl, openRouterApiKey, openRouterModel, explanationLevel, useEchoAiSettings, geniusToken) {
      AiExplanationConfig(
        aiProvider = aiProvider,
        baseUrl = openRouterBaseUrl,
        apiKey = openRouterApiKey,
        model = openRouterModel,
        level = explanationLevel,
        useEchoAiSettings = useEchoAiSettings,
        geniusToken = geniusToken,
      )
    }

  var prefsLoaded by remember { mutableStateOf(false) }
  LaunchedEffect(context) {
    context.dataStore.data.firstOrNull()
    prefsLoaded = true
  }

  // Attach only after preferences have loaded so initial config/AI/length never flash defaults
  LaunchedEffect(prefsLoaded, context, database, playerConnection) {
    if (!prefsLoaded) return@LaunchedEffect
    ShadowingSessionManager.attach(
      context = context,
      database = database,
      playerConnection = playerConnection,
      isRestricted = {
        listenTogetherManager?.isGuestPlaybackRestricted == true ||
          playerConnection.service.castConnectionHandler?.isCasting?.value == true
      },
      settingsProvider = { ttsSettings },
      aiConfig = aiConfig,
      prefetchLimit = prefetchNextCount,
      showStatusOverlay = showStatusOverlay,
    )
  }
  SideEffect {
    ShadowingSessionManager.updateLiveProviders(
      isRestricted = {
        listenTogetherManager?.isGuestPlaybackRestricted == true ||
          playerConnection.service.castConnectionHandler?.isCasting?.value == true
      },
      settingsProvider = { ttsSettings },
    )
  }

  val shadowState by ShadowingSessionManager.state.collectAsState()
  val shadowConfig by ShadowingSessionManager.config.collectAsState()
  val activeVoiceLabel by ShadowingSessionManager.activeVoiceLabel.collectAsState()
  val fallbackReason by ShadowingSessionManager.fallbackReason.collectAsState()
  val isFetchingLyrics by ShadowingSessionManager.isFetchingLyrics.collectAsState()
  val nonEnglishReason by ShadowingSessionManager.nonEnglishReason.collectAsState()
  val isExplaining by ShadowingSessionManager.isExplaining.collectAsState()
  val isDeepFetching by ShadowingSessionManager.isDeepFetching.collectAsState()
  val deepFetchSources by ShadowingSessionManager.deepFetchSources.collectAsState()
  val deepFetchNote by ShadowingSessionManager.deepFetchNote.collectAsState()
  val explanationError by ShadowingSessionManager.explanationError.collectAsState()
  val explainedSongKey by ShadowingSessionManager.explainedSongKey.collectAsState()
  val loadedTrackId by ShadowingSessionManager.loadedTrackId.collectAsState()

  var lyricsRetryToken by remember { mutableIntStateOf(0) }
  var showManualSearchDialog by rememberSaveable { mutableStateOf(false) }
  var showManualSearchResults by rememberSaveable { mutableStateOf(false) }
  var activeSearchMeta by remember { mutableStateOf<echo.music.iad1tya.models.MediaMetadata?>(null) }
  val searchMeta = activeSearchMeta
  var searchTitleField by rememberSaveable(showManualSearchDialog, activeSearchMeta?.id, stateSaver = TextFieldValue.Saver) {
    mutableStateOf(TextFieldValue(activeSearchMeta?.title ?: mediaMetadata?.title.orEmpty()))
  }
  var searchArtistField by rememberSaveable(showManualSearchDialog, activeSearchMeta?.id, stateSaver = TextFieldValue.Saver) {
    mutableStateOf(TextFieldValue(activeSearchMeta?.artists?.joinToString { it.name } ?: mediaMetadata?.artists?.joinToString { it.name }.orEmpty()))
  }

  if (showManualSearchDialog && searchMeta != null) {
    DefaultDialog(
      onDismiss = { showManualSearchDialog = false },
      icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
      title = { Text(stringResource(R.string.search_lyrics)) },
      buttons = {
        TextButton(onClick = { showManualSearchDialog = false }) {
          Text(stringResource(android.R.string.cancel))
        }
        TextButton(
          onClick = {
            lyricsSearchViewModel.search(
              searchMeta.id,
              searchTitleField.text,
              searchArtistField.text,
              searchMeta.duration,
              searchMeta.album?.title,
            )
            showManualSearchDialog = false
            showManualSearchResults = true
          },
        ) {
          Text(stringResource(android.R.string.ok))
        }
      },
    ) {
      OutlinedTextField(
        value = searchTitleField,
        onValueChange = { searchTitleField = it },
        singleLine = true,
        label = { Text(stringResource(R.string.song_title)) },
      )
      Spacer(Modifier.height(10.dp))
      OutlinedTextField(
        value = searchArtistField,
        onValueChange = { searchArtistField = it },
        singleLine = true,
        label = { Text(stringResource(R.string.song_artists)) },
      )
    }
  }

  if (showManualSearchResults && searchMeta != null) {
    val searchResults by lyricsSearchViewModel.results.collectAsState()
    val searchLoading by lyricsSearchViewModel.isLoading.collectAsState()
    ListDialog(
      onDismiss = {
        lyricsSearchViewModel.cancelSearch()
        showManualSearchResults = false
      },
      title = { Text(stringResource(R.string.shadowing_search_lyrics), style = MaterialTheme.typography.titleMedium) },
    ) {
      if (searchLoading && searchResults.isEmpty()) {
        item {
          Row(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.shadowing_finding_lyrics))
          }
        }
      } else if (searchResults.isEmpty()) {
        item {
          Text(
            text = "No lyrics found. Try editing the title or artist.",
            modifier = Modifier.padding(24.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
          )
        }
      } else {
        itemsIndexed(searchResults) { _, result ->
          val isSynced = ShadowingLyricsMapper.hasPotentialTimestamps(result.lyrics)
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clickable {
                  lyricsSearchViewModel.cancelSearch()
                  showManualSearchResults = false
                  database.query {
                    upsert(LyricsEntity(searchMeta.id, result.lyrics, result.providerName))
                  }
                  lyricsRetryToken++
                }
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = result.lyrics.trim(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
              )
              Spacer(Modifier.height(4.dp))
              Surface(
                color = if (isSynced) scheme.primaryContainer else scheme.surfaceContainerHigh,
                shape = RoundedCornerShape(6.dp),
              ) {
                Text(
                  text = if (isSynced) "${result.providerName} • Synced" else result.providerName,
                  style = MaterialTheme.typography.labelSmall,
                  color = if (isSynced) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
          }
        }
      }
    }
  }

  LaunchedEffect(prefsLoaded, savedLyricsOffsetMs) {
    if (!prefsLoaded) return@LaunchedEffect
    ShadowingSessionManager.updateConfig { it.copy(timingOffsetMs = savedLyricsOffsetMs) }
  }

  LaunchedEffect(prefsLoaded, prefetchNextCount, showStatusOverlay, aiConfig) {
    if (!prefsLoaded) return@LaunchedEffect
    ShadowingSessionManager.updateBackgroundPrefs(prefetchNextCount, showStatusOverlay, aiConfig)
  }

  LaunchedEffect(
    prefsLoaded,
    listenSpeed,
    enableSpeakStep,
    speakPauseMs,
    enableSlowReplay,
    slowReplaySpeed,
    enableNormalReplay,
    normalReplaySpeed,
    ttsRate,
    fadeInMs,
    fadeOutMs,
    groupSentences,
    sentenceLength,
    skipVocalizations,
    skipRepeatedLines,
    expandContractions,
    enableExplanations,
    speakExplanation,
    speakReferences,
    showReferences,
    showListeningTips,
    explanationLevel,
    autoAdvance,
    autoNextSong,
    screenOffVolumeSkip,
    systemVoiceName,
  ) {
    if (!prefsLoaded) return@LaunchedEffect
    ShadowingSessionManager.updateConfig {
      it.copy(
        listenSpeed = listenSpeed,
        enableSpeakStep = enableSpeakStep,
        speakPauseMs = speakPauseMs,
        enableSlowReplay = enableSlowReplay,
        slowReplaySpeed = slowReplaySpeed,
        enableNormalReplay = enableNormalReplay,
        normalReplaySpeed = normalReplaySpeed,
        ttsRate = ttsRate,
        fadeInMs = fadeInMs,
        fadeOutMs = fadeOutMs,
        timingOffsetMs = savedLyricsOffsetMs,
        groupSentences = groupSentences,
        sentenceLengthPreset = sentenceLength,
        skipVocalizations = skipVocalizations,
        skipRepeatedLines = skipRepeatedLines,
        expandContractionsForTts = expandContractions,
        enableExplanations = enableExplanations,
        speakExplanationInUnderstand = speakExplanation,
        speakReferencesInUnderstand = speakReferences,
        showReferences = showReferences,
        showListeningTips = showListeningTips,
        explanationLevel = explanationLevel,
        autoAdvance = autoAdvance,
        autoAdvanceToNextSong = autoNextSong,
        screenOffVolumeSkip = screenOffVolumeSkip,
        selectedVoiceName = systemVoiceName.takeIf { name -> name.isNotBlank() },
      )
    }
  }

  val matchingLyrics = lyricsEntity?.takeIf { it.id == mediaMetadata?.id }
  val rawLyrics = matchingLyrics?.lyrics?.trim()

  LaunchedEffect(prefsLoaded, mediaMetadata?.id, rawLyrics?.hashCode(), lyricsRetryToken) {
    val meta = mediaMetadata ?: return@LaunchedEffect
    if (!prefsLoaded) return@LaunchedEffect

    val currentHash = rawLyrics?.hashCode()
    // Reuse loaded lines only if both track ID and lyrics hash still match (manual edits reload cleanly!)
    if (ShadowingSessionManager.hasLoadedLinesFor(meta.id, currentHash) && lyricsRetryToken == 0) {
      return@LaunchedEffect
    }

    val durationSnapshot =
      playerConnection.duration.value.takeIf { it > 0L }
        ?: meta.duration.takeIf { it > 0 }?.let { it * 1000L }

    fun tryMap(text: String?): List<ShadowingLine> {
      if (text.isNullOrBlank() || text == LYRICS_NOT_FOUND) return emptyList()
      return ShadowingLyricsMapper.fromRawOrEntries(
        rawLyrics = text,
        parsedEntries = parseLyrics(text),
        trackDurationMs = durationSnapshot,
        maxLineDurationMs = sentenceLength.maxLineDurationMs,
      )
    }

    var resolvedText = rawLyrics
    var candidateLines = tryMap(rawLyrics)
    if (candidateLines.isEmpty()) {
      ShadowingSessionManager.setFetchingLyrics(true)
      val dbEntity = withContext(Dispatchers.IO) { database.lyrics(meta.id).firstOrNull() }
      val dbText = dbEntity?.lyrics?.trim()
      candidateLines = tryMap(dbText)
      if (candidateLines.isNotEmpty()) {
        resolvedText = dbText
      }
      if (candidateLines.isEmpty()) {
        delay(250L)
        val dbRetry = withContext(Dispatchers.IO) { database.lyrics(meta.id).firstOrNull() }
        val dbRetryText = dbRetry?.lyrics?.trim()
        candidateLines = tryMap(dbRetryText)
        if (candidateLines.isNotEmpty()) {
          resolvedText = dbRetryText
        }
      }
      if (candidateLines.isEmpty()) {
        val syncedFound =
          withTimeoutOrNull(14_000L) {
            withContext(Dispatchers.IO) {
              try {
                val ep = EntryPointAccessors.fromApplication(context.applicationContext, LyricsHelperEntryPoint::class.java)
                val helper = ep.lyricsHelper()
                val first = helper.getLyrics(meta)
                val firstTrimmed = first.lyrics?.trim()
                if (tryMap(firstTrimmed).isNotEmpty() && firstTrimmed != null) {
                  firstTrimmed to first.providerName
                } else {
                  val winning = AtomicReference<Pair<String, String>?>(null)
                  helper.getAllLyrics(
                    mediaId = meta.id,
                    songTitle = meta.title,
                    songArtists = meta.artists.joinToString { it.name },
                    duration = meta.duration,
                    album = meta.album?.title,
                    cancelPrevious = false,
                  ) { result ->
                    val candidate = result.lyrics.trim()
                    if (winning.get() == null && tryMap(candidate).isNotEmpty()) {
                      winning.compareAndSet(null, candidate to result.providerName)
                    }
                  }
                  winning.get()
                }
              } catch (_: Exception) {
                null
              }
            }
          }
        if (syncedFound != null) {
          val (text, prov) = syncedFound
          database.query { upsert(LyricsEntity(meta.id, text, prov)) }
          ShadowingSessionManager.setProviderName(prov)
          resolvedText = text
          candidateLines = tryMap(text)
        }
      } else {
        ShadowingSessionManager.setProviderName(dbEntity?.provider ?: "Synced")
      }
      ShadowingSessionManager.setFetchingLyrics(false)
    } else {
      ShadowingSessionManager.setProviderName(matchingLyrics?.provider ?: "Synced")
    }

    if (candidateLines.isEmpty()) {
      ShadowingSessionManager.markMissingLyrics(meta.id, currentHash)
      return@LaunchedEffect
    }

    val currentPos = try { playerConnection.player.currentPosition } catch (_: Exception) { 0L }
    val resolvedHash = resolvedText?.hashCode() ?: currentHash
    ShadowingSessionManager.applyLines(
      trackId = meta.id,
      lyricsHash = resolvedHash,
      lines = candidateLines,
      playbackPositionMs = currentPos,
      rawLyrics = resolvedText,
      trackDurationMs = durationSnapshot,
    )
  }

  val currentExplainKey =
    mediaMetadata?.id?.let {
      ShadowingSessionManager.explainKeyFor(it, shadowState.sentences, aiConfig)
    }
  LaunchedEffect(prefsLoaded, currentExplainKey, enableExplanations, autoExplain, shadowState.sentences.isNotEmpty(), nonEnglishReason) {
    val meta = mediaMetadata ?: return@LaunchedEffect
    if (
      !prefsLoaded ||
        !enableExplanations ||
        nonEnglishReason != null ||
        shadowState.sentences.isEmpty() ||
        explainedSongKey == currentExplainKey ||
        isExplaining ||
        isDeepFetching
    ) {
      return@LaunchedEffect
    }
    if (autoExplain) {
      ShadowingSessionManager.triggerFastExplain(
        songId = meta.id,
        title = meta.title,
        artist = meta.artists.joinToString(", ") { it.name }.takeIf { it.isNotBlank() },
        album = meta.album?.title,
        aiConfig = aiConfig,
      )
    }
  }

  val listState = rememberLazyListState()
  LaunchedEffect(shadowState.currentIndex, shadowState.sentences.size) {
    if (shadowState.sentences.isNotEmpty() && shadowState.currentIndex in shadowState.sentences.indices) {
      // Offset by header/hero/play-button items so active sentence stays nicely visible when scrolling
      listState.animateScrollToItem((shadowState.currentIndex + 3).coerceAtLeast(0))
    }
  }

  // Contrast-safe semantic step colors across Nothing, dark Material, and light Material themes
  val listenColor =
    when {
      isNothing -> NothingRed
      isLightSurface -> Color(0xFF0369A1)
      else -> Color(0xFF38BDF8)
    }
  val understandColor =
    when {
      isNothing -> NothingRed
      isLightSurface -> Color(0xFFB45309)
      else -> Color(0xFFF59E0B)
    }
  val speakColor =
    when {
      isNothing -> NothingRed
      isLightSurface -> Color(0xFF047857)
      else -> Color(0xFF34D399)
    }
  val replayColor =
    when {
      isNothing -> NothingRed
      isLightSurface -> Color(0xFF6D28D9)
      else -> Color(0xFFA78BFA)
    }

  val phaseAccent by animateColorAsState(
    targetValue =
      when (shadowState.phase) {
        ShadowingPhase.UNDERSTAND -> understandColor
        ShadowingPhase.SPEAK -> speakColor
        ShadowingPhase.REPLAY_SLOW, ShadowingPhase.REPLAY_NORMAL -> replayColor
        else -> listenColor
      },
    animationSpec = tween(260),
    label = "shadowPhaseAccent",
  )

  val subtleInk = if (isNothing) nothingTokens.textSecondary else scheme.onSurfaceVariant
  val surfaceSoft = if (isNothing) nothingTokens.surface1 else scheme.surfaceContainerHigh.copy(alpha = 0.72f)
  val primaryAccent = if (isNothing) NothingRed else scheme.primary
  val notice = shadowState.errorMessage ?: explanationError ?: deepFetchNote ?: fallbackReason
  val canRetryExplanation = explanationError != null && mediaMetadata != null && !isExplaining && !isDeepFetching

  // Single LazyColumn eliminates nested scrolling inside ModalBottomSheet
  LazyColumn(
    state = listState,
    modifier =
      Modifier.fillMaxWidth()
        .widthIn(max = 640.dp)
        .heightIn(max = 640.dp)
        .navigationBarsPadding()
        .padding(horizontal = 4.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    // Item 0: Header, notice, status banner
    item(key = "header") {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = if (isNothing) "SHADOWING" else stringResource(R.string.shadowing_practice),
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              color = scheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = activeVoiceLabel,
              style = MaterialTheme.typography.labelSmall,
              color = subtleInk,
              modifier =
                Modifier.semantics { role = Role.Button }
                  .clickable(enabled = onOpenSettings != null) { onOpenSettings?.invoke() },
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          // Compact Deep Fetch pill — shows clean "Cancel" while active so text never truncates
          if (nonEnglishReason == null && shadowState.sentences.isNotEmpty()) {
            val deepActive = deepFetchSources.isNotEmpty() || isDeepFetching
            Row(
              modifier =
                Modifier.heightIn(min = 40.dp)
                  .clip(CircleShape)
                  .background(if (deepActive) understandColor.copy(alpha = 0.16f) else surfaceSoft)
                  .semantics { role = Role.Button }
                  .clickable {
                    if (isDeepFetching) {
                      ShadowingSessionManager.cancelDeepFetch()
                    } else {
                      val meta = mediaMetadata ?: return@clickable
                      ShadowingSessionManager.triggerDeepFetch(
                        songId = meta.id,
                        title = meta.title,
                        artist = meta.artists.joinToString(", ") { it.name }.takeIf { it.isNotBlank() },
                        album = meta.album?.title,
                        aiConfig = aiConfig,
                      )
                    }
                  }
                  .padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              if (isDeepFetching) {
                CircularProgressIndicator(
                  modifier = Modifier.size(12.dp),
                  strokeWidth = 1.6.dp,
                  color = understandColor,
                )
              } else {
                Icon(
                  imageVector = Icons.Rounded.TravelExplore,
                  contentDescription = null,
                  tint = if (deepActive) understandColor else subtleInk,
                  modifier = Modifier.size(14.dp),
                )
              }
              Text(
                text = if (isDeepFetching) stringResource(android.R.string.cancel) else "Deep Fetch",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (deepActive) understandColor else scheme.onSurface,
                maxLines = 1,
                softWrap = false,
              )
            }
          }

          if (onOpenSettings != null) {
            IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
              Icon(
                Icons.Rounded.Settings,
                contentDescription = stringResource(R.string.shadowing_settings),
                tint = subtleInk,
                modifier = Modifier.size(20.dp),
              )
            }
          }
          IconButton(
            onClick = {
              ShadowingSessionManager.stopSession(
                keepPlayerRunning = !shadowState.isRunning && !shadowState.isPaused,
              )
              onDismiss()
            },
            modifier = Modifier.size(48.dp),
          ) {
            Icon(
              Icons.Rounded.Close,
              contentDescription = stringResource(android.R.string.cancel),
              tint = subtleInk,
              modifier = Modifier.size(20.dp),
            )
          }
        }

        AnimatedVisibility(visible = !notice.isNullOrBlank(), enter = fadeIn(), exit = fadeOut()) {
          notice?.let { msg ->
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .padding(top = 8.dp)
                  .clip(RoundedCornerShape(14.dp))
                  .background(surfaceSoft)
                  .then(
                    if (canRetryExplanation) {
                      Modifier.semantics { role = Role.Button }
                        .clickable {
                          val meta = mediaMetadata ?: return@clickable
                          ShadowingSessionManager.clearError()
                          ShadowingSessionManager.triggerFastExplain(
                            songId = meta.id,
                            title = meta.title,
                            artist = meta.artists.joinToString(", ") { it.name }.takeIf { it.isNotBlank() },
                            album = meta.album?.title,
                            aiConfig = aiConfig,
                            forceRefresh = false,
                          )
                        }
                    } else {
                      Modifier
                    },
                  )
                  .padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = if (shadowState.errorMessage != null) scheme.error else subtleInk,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
              )
              IconButton(
                onClick = { ShadowingSessionManager.clearError() },
                modifier = Modifier.size(48.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Close,
                  contentDescription = "Dismiss notice",
                  tint = subtleInk,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }

        ShadowingStatusOverlay()
        Spacer(Modifier.height(14.dp))
      }
    }

    // Loading / Non-English / Missing states
    if (isFetchingLyrics && loadedTrackId != mediaMetadata?.id) {
      item(key = "loading") {
        CenteredStatusCard(bg = surfaceSoft) {
          CircularProgressIndicator(color = primaryAccent, modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
          Spacer(Modifier.height(12.dp))
          Text(stringResource(R.string.shadowing_finding_lyrics), style = MaterialTheme.typography.bodyMedium, color = subtleInk)
        }
      }
      return@LazyColumn
    }

    if (!nonEnglishReason.isNullOrBlank()) {
      item(key = "nonEnglish") {
        CenteredStatusCard(bg = surfaceSoft) {
          Text("English songs only", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = scheme.onSurface)
          Spacer(Modifier.height(6.dp))
          Text(nonEnglishReason!!, style = MaterialTheme.typography.bodyMedium, color = subtleInk)
        }
      }
      return@LazyColumn
    }

    if (shadowState.sentences.isEmpty()) {
      item(key = "empty") {
        CenteredStatusCard(bg = surfaceSoft) {
          Text(stringResource(R.string.shadowing_no_synced_lyrics), style = MaterialTheme.typography.bodyMedium, color = subtleInk)
          Spacer(Modifier.height(14.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
              onClick = {
                activeSearchMeta = mediaMetadata
                showManualSearchDialog = true
              },
              shape = CircleShape,
              colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
            ) {
              Text(stringResource(R.string.shadowing_search_lyrics), color = if (isNothing) Color.White else scheme.onPrimary)
            }
            OutlinedButton(
              onClick = { lyricsRetryToken++ },
              shape = CircleShape,
            ) {
              Text("Retry")
            }
          }
        }
      }
      return@LazyColumn
    }

    val sentence = shadowState.currentSentence

    // Item 1: Step strip + Hero card
    item(key = "hero") {
      Column(modifier = Modifier.fillMaxWidth()) {
        ClickableStepStrip(
          activePhase = shadowState.phase,
          speakEnabled = enableSpeakStep,
          replayEnabled = enableSlowReplay || enableNormalReplay,
          listenColor = listenColor,
          understandColor = understandColor,
          speakColor = speakColor,
          replayColor = replayColor,
          onStepClick = { targetPhase ->
            ShadowingSessionManager.jumpToPhase(targetPhase)
          },
        )

        Spacer(Modifier.height(14.dp))

        Column(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(28.dp))
              .background(phaseAccent.copy(alpha = if (isNothing) 0.08f else 0.11f))
              .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
          if (sentence != null) {
            val statusText =
              when {
                sentence.practiceMode == SentencePracticeMode.PLAY_ONLY_REPEAT -> "Playing in flow • Repeat"
                sentence.practiceMode == SentencePracticeMode.PLAY_ONLY_NON_ENGLISH -> "Playing in flow • Non-English"
                sentence.practiceMode == SentencePracticeMode.PLAY_ONLY_VOCALIZATION -> "Playing in flow • Ad-lib"
                shadowState.phase == ShadowingPhase.IDLE -> "Tap lyric or Play to start"
                shadowState.phase == ShadowingPhase.LISTEN -> "Listening (${formatRate(listenSpeed)})"
                shadowState.phase == ShadowingPhase.UNDERSTAND ->
                  if (shadowState.isWaitingForExplanation) "Getting meaning…" else "Understand"
                shadowState.phase == ShadowingPhase.SPEAK ->
                  "Your turn • ${String.format(Locale.US, "%.1fs", shadowState.speakPauseRemainingMs / 1000f)}"
                shadowState.phase == ShadowingPhase.REPLAY_SLOW -> "Slow replay (${formatRate(slowReplaySpeed)})"
                shadowState.phase == ShadowingPhase.REPLAY_NORMAL -> "Original replay (${formatRate(normalReplaySpeed)})"
                shadowState.phase == ShadowingPhase.COMPLETED -> "Track finished"
                else -> ""
              }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium,
                color = phaseAccent,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text = formatMs(sentence.startMs),
                style = MaterialTheme.typography.labelSmall,
                color = subtleInk,
                fontFamily = if (isNothing) NothingFonts.Mono else null,
              )
            }

            Spacer(Modifier.height(10.dp))

            Text(
              text = sentence.sungText,
              style = MaterialTheme.typography.headlineSmall.copy(lineHeight = 31.sp),
              fontWeight = FontWeight.Bold,
              color = scheme.onSurface,
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .semantics { role = Role.Button }
                  .clickable { ShadowingSessionManager.playFrom(shadowState.currentIndex, ShadowingPhase.LISTEN) }
                  .padding(vertical = 2.dp),
            )

            val explanation = if (enableExplanations) sentence.explanation else null
            val faithfulClearEnglish =
              remember(sentence.id, sentence.explanation, shadowConfig.enableExplanations, shadowConfig.expandContractionsForTts) {
                ShadowingController.chooseFaithfulDictation(sentence = sentence, cfg = shadowConfig)
              }
            val hasDistinctClearLine =
              remember(sentence.id, sentence.sungText, faithfulClearEnglish) {
                !sentence.isPlayOnly &&
                  faithfulClearEnglish.lowercase().replace(nonAlnumRegex, "") !=
                    sentence.sungText.lowercase().replace(nonAlnumRegex, "")
              }

            val showInsightSection =
              !sentence.isPlayOnly && (hasDistinctClearLine || explanation != null || isExplaining || isDeepFetching)

            if (showInsightSection) {
              Spacer(Modifier.height(14.dp))
              HorizontalDivider(color = scheme.onSurface.copy(alpha = 0.09f))
              Spacer(Modifier.height(12.dp))

              if (hasDistinctClearLine) {
                Column(
                  modifier =
                    Modifier.fillMaxWidth()
                      .clip(RoundedCornerShape(12.dp))
                      .semantics { role = Role.Button }
                      .clickable { ShadowingSessionManager.speakTextDirectly(faithfulClearEnglish) }
                      .padding(vertical = 2.dp),
                ) {
                  Text(
                    text = stringResource(R.string.shadowing_spoken_clearly),
                    style = MaterialTheme.typography.labelSmall,
                    color = phaseAccent,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Spacer(Modifier.height(2.dp))
                  Text(
                    text = faithfulClearEnglish,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                  )
                }
                if (explanation != null) Spacer(Modifier.height(10.dp))
              }

              if (explanation != null) {
                Column(
                  modifier =
                    Modifier.fillMaxWidth()
                      .clip(RoundedCornerShape(12.dp))
                      .semantics { role = Role.Button }
                      .clickable { ShadowingSessionManager.speakTextDirectly(explanation.meaning) }
                      .padding(vertical = 2.dp),
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Text(
                      text = stringResource(R.string.shadowing_meaning_title),
                      style = MaterialTheme.typography.labelSmall,
                      color = understandColor,
                      fontWeight = FontWeight.SemiBold,
                    )
                    if (deepFetchSources.isNotEmpty()) {
                      Text(
                        text = deepFetchSources.joinToString(" + "),
                        style = MaterialTheme.typography.labelSmall,
                        color = subtleInk,
                        fontSize = 10.sp,
                      )
                    }
                  }
                  Spacer(Modifier.height(2.dp))
                  Text(
                    text = explanation.meaning,
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp),
                    color = scheme.onSurface.copy(alpha = 0.94f),
                  )
                }

                if (showReferences && explanation.references.isNotEmpty()) {
                  Spacer(Modifier.height(10.dp))
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    explanation.references.forEach { ref ->
                      Column(
                        modifier =
                          Modifier.clip(RoundedCornerShape(12.dp))
                            .background(understandColor.copy(alpha = 0.14f))
                            .semantics { role = Role.Button }
                            .clickable {
                              val cleanPhrase = ref.phrase.trim().trimEnd(':', ',', ';', '-')
                              val cleanExp = ShadowingController.cleanReferenceExplanation(ref.explanation)
                              ShadowingSessionManager.speakTextDirectly("$cleanPhrase means $cleanExp")
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                      ) {
                        Text(
                          text = ref.phrase,
                          style = MaterialTheme.typography.labelSmall,
                          fontWeight = FontWeight.Bold,
                          color = understandColor,
                        )
                        Text(
                          text = ref.explanation,
                          style = MaterialTheme.typography.bodySmall,
                          color = scheme.onSurface.copy(alpha = 0.85f),
                        )
                      }
                    }
                  }
                }

                if (showListeningTips && !explanation.listeningTip.isNullOrBlank()) {
                  Spacer(Modifier.height(10.dp))
                  Text(
                    text = explanation.listeningTip!!,
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = subtleInk,
                  )
                }
              } else if (isExplaining || isDeepFetching) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 1.6.dp, color = understandColor)
                  Text(
                    text = if (isDeepFetching) "Deep fetching insights…" else "Loading meaning…",
                    style = MaterialTheme.typography.bodySmall,
                    color = subtleInk,
                  )
                }
              }
            }
          }
        }
      }
    }

    // Item 2: Single centered Play/Pause button with isolated 40Hz progress ring collection
    item(key = "controls") {
      Column(modifier = Modifier.fillMaxWidth()) {
        PlayPauseProgressRing(
          isRunning = shadowState.isRunning,
          isUnderstandPhase = shadowState.phase == ShadowingPhase.UNDERSTAND,
          phaseAccent = phaseAccent,
          ringTrack = scheme.onSurface.copy(alpha = 0.12f),
          onToggle = { ShadowingSessionManager.togglePlayPause() },
        )

        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (enableExplanations) {
            Box(
              modifier =
                Modifier.size(6.dp)
                  .clip(CircleShape)
                  .background(phaseAccent),
            )
          }
          Text(
            text = if (enableExplanations) "Dot = Meaning ready  •  Tap any step or line" else "Tap any step or line",
            style = MaterialTheme.typography.labelSmall,
            color = subtleInk.copy(alpha = 0.85f),
            fontSize = 10.5.sp,
          )
        }
      }
    }

    // Upcoming & past lines (direct LazyColumn items — smooth scrolling, zero nesting!)
    itemsIndexed(
      items = shadowState.sentences,
      key = { _, item -> item.id },
    ) { index, item ->
      CleanSentenceRow(
        sentence = item,
        index = index,
        isActive = index == shadowState.currentIndex,
        showMeaningDot = enableExplanations,
        accent = phaseAccent,
        subtleInk = subtleInk,
        onClick = { ShadowingSessionManager.playFrom(index, ShadowingPhase.LISTEN) },
      )
    }

    item(key = "footerPad") {
      Spacer(Modifier.height(12.dp))
    }
  }
}

/**
 * Isolated composable that collects [ShadowingSessionManager.clipProgress] so 25ms progress
 * updates never recompose the rest of [ShadowingSheet].
 */
@Composable
private fun PlayPauseProgressRing(
  isRunning: Boolean,
  isUnderstandPhase: Boolean,
  phaseAccent: Color,
  ringTrack: Color,
  onToggle: () -> Unit,
) {
  val clipProgress by ShadowingSessionManager.clipProgress.collectAsState()
  val animatedProgress by animateFloatAsState(
    targetValue = if (isUnderstandPhase) 1f else clipProgress,
    animationSpec = tween(120),
    label = "shadowRingProgress",
  )
  val iconTint = if (phaseAccent.luminance() > 0.45f) Color(0xFF0B0F19) else Color.White

  Box(
    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier =
        Modifier.size(72.dp)
          .clip(CircleShape)
          .semantics {
            role = Role.Button
            contentDescription = if (isRunning) "Pause shadowing" else "Start shadowing"
          }
          .clickable(onClick = onToggle),
      contentAlignment = Alignment.Center,
    ) {
      Canvas(modifier = Modifier.size(72.dp)) {
        val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
        drawArc(
          color = ringTrack,
          startAngle = -90f,
          sweepAngle = 360f,
          useCenter = false,
          style = stroke,
        )
        drawArc(
          color = phaseAccent,
          startAngle = -90f,
          sweepAngle = 360f * animatedProgress.coerceIn(0f, 1f),
          useCenter = false,
          style = stroke,
        )
      }
      Box(
        modifier =
          Modifier.size(56.dp)
            .clip(CircleShape)
            .background(phaseAccent),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
          contentDescription = null,
          tint = iconTint,
          modifier = Modifier.size(30.dp),
        )
      }
    }
  }
}

@Composable
private fun ClickableStepStrip(
  activePhase: ShadowingPhase,
  speakEnabled: Boolean,
  replayEnabled: Boolean,
  listenColor: Color,
  understandColor: Color,
  speakColor: Color,
  replayColor: Color,
  onStepClick: (ShadowingPhase) -> Unit,
) {
  data class StepItem(val active: Boolean, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val color: Color, val target: ShadowingPhase)
  val replayActive = activePhase == ShadowingPhase.REPLAY_SLOW || activePhase == ShadowingPhase.REPLAY_NORMAL
  val steps =
    buildList {
      add(StepItem(activePhase == ShadowingPhase.LISTEN, "Listen", Icons.Rounded.GraphicEq, listenColor, ShadowingPhase.LISTEN))
      add(StepItem(activePhase == ShadowingPhase.UNDERSTAND, "Understand", Icons.AutoMirrored.Rounded.VolumeUp, understandColor, ShadowingPhase.UNDERSTAND))
      if (speakEnabled) {
        add(StepItem(activePhase == ShadowingPhase.SPEAK, "Speak", Icons.Rounded.RecordVoiceOver, speakColor, ShadowingPhase.SPEAK))
      }
      if (replayEnabled) {
        add(StepItem(replayActive, "Replay", Icons.Rounded.Replay, replayColor, ShadowingPhase.REPLAY_SLOW))
      }
    }

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    steps.forEach { step ->
      val bg by animateColorAsState(
        targetValue = if (step.active) step.color.copy(alpha = 0.22f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
        animationSpec = tween(220),
        label = "stepBg",
      )
      val fg by animateColorAsState(
        targetValue = if (step.active) step.color else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(220),
        label = "stepFg",
      )
      Row(
        modifier =
          Modifier.weight(1f)
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(bg)
            .semantics {
              role = Role.Button
              contentDescription = step.label
            }
            .clickable { onStepClick(step.target) }
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        Icon(imageVector = step.icon, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(3.dp))
        Text(
          text = step.label,
          color = fg,
          fontSize = if (steps.size >= 4) 9.5.sp else 11.sp,
          fontWeight = if (step.active) FontWeight.Bold else FontWeight.Medium,
          maxLines = 1,
          softWrap = false,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun CleanSentenceRow(
  sentence: ShadowingSentence,
  index: Int,
  isActive: Boolean,
  showMeaningDot: Boolean = true,
  accent: Color,
  subtleInk: Color,
  onClick: () -> Unit,
) {
  val rowBg by animateColorAsState(
    targetValue = if (isActive) accent.copy(alpha = 0.14f) else Color.Transparent,
    animationSpec = tween(200),
    label = "rowBg",
  )
  val tagText =
    when (sentence.practiceMode) {
      SentencePracticeMode.PLAY_ONLY_REPEAT -> "Repeat"
      SentencePracticeMode.PLAY_ONLY_NON_ENGLISH -> "Other lang"
      SentencePracticeMode.PLAY_ONLY_VOCALIZATION -> "Ad-lib"
      SentencePracticeMode.PRACTICE -> null
    }

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(rowBg)
        .semantics { role = Role.Button }
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = String.format(Locale.US, "%02d", index + 1),
      style = MaterialTheme.typography.labelSmall,
      color = if (isActive) accent else subtleInk.copy(alpha = 0.7f),
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      modifier = Modifier.widthIn(min = 28.dp).padding(end = 6.dp),
    )
    Text(
      text = sentence.sungText,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
      color =
        when {
          isActive -> MaterialTheme.colorScheme.onSurface
          sentence.isPlayOnly -> subtleInk.copy(alpha = 0.72f)
          else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.84f)
        },
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (tagText != null) {
      Spacer(Modifier.width(8.dp))
      Text(
        text = tagText,
        style = MaterialTheme.typography.labelSmall,
        color = subtleInk,
        fontSize = 10.sp,
        modifier =
          Modifier.clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
      )
    } else if (showMeaningDot && sentence.explanation != null) {
      Spacer(Modifier.width(8.dp))
      Box(
        modifier =
          Modifier.size(6.dp)
            .clip(CircleShape)
            .background(accent.copy(alpha = if (isActive) 1f else 0.55f)),
      )
    }
  }
}

@Composable
private fun CenteredStatusCard(
  bg: Color,
  content: @Composable () -> Unit,
) {
  Column(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(24.dp))
        .background(bg)
        .padding(26.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    content()
  }
}

private fun formatMs(ms: Long): String {
  val totalSec = (ms / 1000L).coerceAtLeast(0L)
  return String.format(Locale.US, "%02d:%02d", totalSec / 60L, totalSec % 60L)
}

private fun formatRate(rate: Float): String = String.format(Locale.US, "%.2fx", rate)
