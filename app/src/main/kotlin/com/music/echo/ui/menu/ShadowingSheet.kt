package echo.music.iad1tya.ui.menu

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import echo.music.iad1tya.constants.ShadowingElevenLabsApiKey
import echo.music.iad1tya.constants.ShadowingElevenLabsVoiceIdKey
import echo.music.iad1tya.constants.ShadowingEnableExplanationsKey
import echo.music.iad1tya.constants.ShadowingEnableNormalReplayKey
import echo.music.iad1tya.constants.ShadowingEnableSlowReplayKey
import echo.music.iad1tya.constants.ShadowingEnableSpeakStepKey
import echo.music.iad1tya.constants.ShadowingExpandContractionsKey
import echo.music.iad1tya.constants.ShadowingExplanationLevelKey
import echo.music.iad1tya.constants.ShadowingGeminiApiKey
import echo.music.iad1tya.constants.ShadowingGeminiModelKey
import echo.music.iad1tya.constants.ShadowingGeminiVoiceKey
import echo.music.iad1tya.constants.ShadowingGroupSentencesKey
import echo.music.iad1tya.constants.ShadowingNormalReplaySpeedKey
import echo.music.iad1tya.constants.ShadowingOriginalSpeedKey
import echo.music.iad1tya.constants.ShadowingPauseMsKey
import echo.music.iad1tya.constants.ShadowingReplaySpeedKey
import echo.music.iad1tya.constants.ShadowingSentenceLengthKey
import echo.music.iad1tya.constants.ShadowingShowListeningTipsKey
import echo.music.iad1tya.constants.ShadowingShowReferencesKey
import echo.music.iad1tya.constants.ShadowingSkipRepeatedLinesKey
import echo.music.iad1tya.constants.ShadowingSkipVocalizationsKey
import echo.music.iad1tya.constants.ShadowingSpeakExplanationKey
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
import echo.music.iad1tya.lyrics.shadowing.EnglishLyricsDetector
import echo.music.iad1tya.lyrics.shadowing.ExplanationLevel
import echo.music.iad1tya.lyrics.shadowing.SentenceLengthPreset
import echo.music.iad1tya.lyrics.shadowing.ShadowingConfig
import echo.music.iad1tya.lyrics.shadowing.ShadowingController
import echo.music.iad1tya.lyrics.shadowing.ShadowingLyricsMapper
import echo.music.iad1tya.lyrics.shadowing.ShadowingPhase
import echo.music.iad1tya.lyrics.shadowing.ShadowingSentence
import echo.music.iad1tya.lyrics.shadowing.ShadowingTtsEngine
import echo.music.iad1tya.shadowing.AiExplanationConfig
import echo.music.iad1tya.shadowing.AndroidTtsSpeaker
import echo.music.iad1tya.shadowing.EchoMusicClipPlayer
import echo.music.iad1tya.shadowing.NeuralTtsSettings
import echo.music.iad1tya.shadowing.NeuralTtsSpeaker
import echo.music.iad1tya.shadowing.ShadowingExplanationService
import echo.music.iad1tya.ui.theme.NothingFonts
import echo.music.iad1tya.ui.theme.NothingRed
import echo.music.iad1tya.ui.theme.NothingTextStyles
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.utils.rememberPreference
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Echo Music Shadowing Practice ("Learn English through songs") sheet.
 *
 * Designed strictly against MaterialTheme + Nothing OS tokens so upstream UI theme updates flow
 * directly into this sheet without changing shadowing logic.
 *
 * Bug fixes included:
 * - Never restarts or resets mid-song when trackDurationMs updates during buffering.
 * - Reads Room directly with a grace wait + falls back to getAllLyrics to find a synced source.
 * - Filters non-English / Hindi / Hinglish songs with a clear message.
 * - Skips filler vocalizations ("Ooh, ooh, ooh") and repeated chorus lines by default.
 * - Explains songs in small fast batches starting from the current sentence, with friendly errors.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShadowingSheet(
  onDismiss: () -> Unit,
  onOpenSettings: (() -> Unit)? = null,
) {
  val playerConnection = LocalPlayerConnection.current ?: return
  val database = LocalDatabase.current
  val listenTogetherManager = LocalListenTogetherManager.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  val isNothing = MaterialTheme.isNothingTheme
  val nothingTokens = MaterialTheme.nothing
  val cardShape = RoundedCornerShape(24.dp)
  val cardBg =
    if (isNothing) nothingTokens.surface1
    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
  val cardBorder =
    if (isNothing) nothingTokens.border
    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
  val primaryAccent = if (isNothing) NothingRed else MaterialTheme.colorScheme.primary
  val subtleInk = if (isNothing) nothingTokens.textSecondary else MaterialTheme.colorScheme.onSurfaceVariant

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
  val groupSentences by rememberPreference(ShadowingGroupSentencesKey, true)
  val sentenceLengthRaw by rememberPreference(ShadowingSentenceLengthKey, SentenceLengthPreset.MEDIUM.name)
  val skipVocalizations by rememberPreference(ShadowingSkipVocalizationsKey, true)
  val skipRepeatedLines by rememberPreference(ShadowingSkipRepeatedLinesKey, true)
  val expandContractions by rememberPreference(ShadowingExpandContractionsKey, true)
  val autoAdvance by rememberPreference(ShadowingAutoAdvanceKey, true)
  val systemVoiceName by rememberPreference(ShadowingVoiceNameKey, "")

  val ttsEngineRaw by rememberPreference(ShadowingTtsEngineKey, ShadowingTtsEngine.SYSTEM_TTS.name)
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
  val autoExplain by rememberPreference(ShadowingAutoExplainKey, true)
  val explanationLevelRaw by rememberPreference(ShadowingExplanationLevelKey, ExplanationLevel.SIMPLE.name)
  val showReferences by rememberPreference(ShadowingShowReferencesKey, true)
  val showListeningTips by rememberPreference(ShadowingShowListeningTipsKey, true)
  val useEchoAiSettings by rememberPreference(ShadowingUseAiSettingsKey, true)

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

  val clipPlayer = remember(playerConnection) {
    EchoMusicClipPlayer(
      playerConnection = playerConnection,
      isRestricted = {
        listenTogetherManager?.isGuestPlaybackRestricted == true ||
          playerConnection.service.castConnectionHandler?.isCasting?.value == true
      },
    )
  }
  val systemTts = remember(context) { AndroidTtsSpeaker(context) }
  val neuralSpeaker = remember(context, systemTts) {
    NeuralTtsSpeaker(
      context = context,
      systemFallback = systemTts,
      settingsProvider = { ttsSettings },
    )
  }
  val controller = remember(clipPlayer, neuralSpeaker, scope) {
    ShadowingController(
      scope = scope,
      clipPlayer = clipPlayer,
      speaker = neuralSpeaker,
      initialConfig =
        ShadowingConfig(
          listenSpeed = listenSpeed,
          enableSpeakStep = enableSpeakStep,
          speakPauseMs = speakPauseMs,
          enableSlowReplay = enableSlowReplay,
          slowReplaySpeed = slowReplaySpeed,
          enableNormalReplay = enableNormalReplay,
          normalReplaySpeed = normalReplaySpeed,
          ttsRate = ttsRate,
          timingOffsetMs = savedLyricsOffsetMs,
          groupSentences = groupSentences,
          sentenceLengthPreset = sentenceLength,
          skipVocalizations = skipVocalizations,
          skipRepeatedLines = skipRepeatedLines,
          expandContractionsForTts = expandContractions,
          enableExplanations = enableExplanations,
          speakExplanationInUnderstand = speakExplanation,
          showReferences = showReferences,
          showListeningTips = showListeningTips,
          explanationLevel = explanationLevel,
          autoAdvance = autoAdvance,
          selectedVoiceName = systemVoiceName.takeIf { it.isNotBlank() },
        ),
    )
  }

  val shadowState by controller.state.collectAsState()
  val config by controller.config.collectAsState()
  val activeVoiceLabel by neuralSpeaker.activeVoiceLabel.collectAsState()
  val fallbackReason by neuralSpeaker.lastFallbackReason.collectAsState()

  var isFetchingLyrics by remember { mutableStateOf(false) }
  var loadedTrackId by remember { mutableStateOf<String?>(null) }
  var loadedLyricsHash by remember { mutableStateOf<Int?>(null) }
  var nonEnglishReason by remember { mutableStateOf<String?>(null) }
  var isExplaining by remember { mutableStateOf(false) }
  var explanationError by remember { mutableStateOf<String?>(null) }
  var explainedSongKey by remember { mutableStateOf<String?>(null) }
  var lyricsRetryToken by remember { mutableStateOf(0) }

  LaunchedEffect(
    listenSpeed,
    enableSpeakStep,
    speakPauseMs,
    enableSlowReplay,
    slowReplaySpeed,
    enableNormalReplay,
    normalReplaySpeed,
    ttsRate,
    savedLyricsOffsetMs,
    groupSentences,
    sentenceLength,
    skipVocalizations,
    skipRepeatedLines,
    expandContractions,
    enableExplanations,
    speakExplanation,
    showReferences,
    showListeningTips,
    explanationLevel,
    autoAdvance,
    systemVoiceName,
  ) {
    controller.updateConfig {
      it.copy(
        listenSpeed = listenSpeed,
        enableSpeakStep = enableSpeakStep,
        speakPauseMs = speakPauseMs,
        enableSlowReplay = enableSlowReplay,
        slowReplaySpeed = slowReplaySpeed,
        enableNormalReplay = enableNormalReplay,
        normalReplaySpeed = normalReplaySpeed,
        ttsRate = ttsRate,
        timingOffsetMs = savedLyricsOffsetMs,
        groupSentences = groupSentences,
        sentenceLengthPreset = sentenceLength,
        skipVocalizations = skipVocalizations,
        skipRepeatedLines = skipRepeatedLines,
        expandContractionsForTts = expandContractions,
        enableExplanations = enableExplanations,
        speakExplanationInUnderstand = speakExplanation,
        showReferences = showReferences,
        showListeningTips = showListeningTips,
        explanationLevel = explanationLevel,
        autoAdvance = autoAdvance,
        selectedVoiceName = systemVoiceName.takeIf { name -> name.isNotBlank() },
      )
    }
  }

  val matchingLyrics = lyricsEntity?.takeIf { it.id == mediaMetadata?.id }
  val rawLyrics = matchingLyrics?.lyrics?.trim()
  val providerName = matchingLyrics?.provider ?: "Synced"

  // Key ONLY on track id + rawLyrics hash + manual retry token (NEVER trackDurationMs!)
  // so mid-song buffering/duration updates never interrupt or reset your active practice loop.
  LaunchedEffect(mediaMetadata?.id, rawLyrics?.hashCode(), lyricsRetryToken) {
    val meta = mediaMetadata
    if (meta == null) {
      loadedTrackId = null
      loadedLyricsHash = null
      nonEnglishReason = null
      controller.setLines(emptyList())
      return@LaunchedEffect
    }

    val currentHash = rawLyrics?.hashCode()
    // If we already have valid sentences for this exact track & lyrics, do NOT reset mid-song!
    if (loadedTrackId == meta.id && loadedLyricsHash == currentHash && shadowState.sentences.isNotEmpty() && lyricsRetryToken == 0) {
      return@LaunchedEffect
    }

    val durationSnapshot =
      playerConnection.duration.value.takeIf { it > 0L }
        ?: meta.duration.takeIf { it > 0 }?.let { it * 1000L }

    fun tryMap(text: String?): List<echo.music.iad1tya.lyrics.shadowing.ShadowingLine> {
      if (text.isNullOrBlank() || text == LYRICS_NOT_FOUND) return emptyList()
      return ShadowingLyricsMapper.fromRawOrEntries(
        rawLyrics = text,
        parsedEntries = parseLyrics(text),
        trackDurationMs = durationSnapshot,
        maxLineDurationMs = sentenceLength.maxLineDurationMs,
      )
    }

    // 1. Check already-observed Flow lyrics first
    var candidateLines = tryMap(rawLyrics)
    if (candidateLines.isEmpty()) {
      isFetchingLyrics = true
      nonEnglishReason = null
      // 2. Give Room a short moment / query DB directly so we don't prematurely report missing lyrics
      val dbEntity =
        withContext(Dispatchers.IO) {
          database.lyrics(meta.id).firstOrNull()
        }
      candidateLines = tryMap(dbEntity?.lyrics?.trim())
      if (candidateLines.isEmpty()) {
        delay(250L)
        val dbRetry = withContext(Dispatchers.IO) { database.lyrics(meta.id).firstOrNull() }
        candidateLines = tryMap(dbRetry?.lyrics?.trim())
      }

      // 3. Still missing or plain text -> fetch from Echo Music's providers (trying getLyrics, then getAllLyrics for any synced match)
      if (candidateLines.isEmpty()) {
        val syncedFound =
          withTimeoutOrNull(14_000L) {
            withContext(Dispatchers.IO) {
              try {
                val ep = EntryPointAccessors.fromApplication(context.applicationContext, LyricsHelperEntryPoint::class.java)
                val helper = ep.lyricsHelper()
                val first = helper.getLyrics(meta)
                if (tryMap(first.lyrics?.trim()).isNotEmpty()) {
                  first.lyrics!!.trim() to first.providerName
                } else {
                  var winning: Pair<String, String>? = null
                  helper.getAllLyrics(meta.id, meta.title, meta.artists.joinToString { it.name }, meta.duration, meta.album?.title) { result ->
                    if (winning == null && tryMap(result.lyrics.trim()).isNotEmpty()) {
                      winning = result.lyrics.trim() to result.providerName
                    }
                  }
                  winning
                }
              } catch (_: Exception) {
                null
              }
            }
          }

        if (syncedFound != null) {
          val (text, prov) = syncedFound
          database.query { upsert(LyricsEntity(meta.id, text, prov)) }
          candidateLines = tryMap(text)
        }
      }
      isFetchingLyrics = false
    }

    if (candidateLines.isEmpty()) {
      loadedTrackId = meta.id
      loadedLyricsHash = currentHash
      nonEnglishReason = null
      controller.setLines(emptyList())
      return@LaunchedEffect
    }

    // Enforce English-only check (rejects Hindi, Hinglish, non-Latin, and romanized non-English songs)
    val langCheck = EnglishLyricsDetector.evaluate(candidateLines.map { it.text })
    if (!langCheck.isEnglish) {
      loadedTrackId = meta.id
      loadedLyricsHash = currentHash
      nonEnglishReason = langCheck.reason
      controller.stop()
      controller.setLines(emptyList())
      return@LaunchedEffect
    }

    nonEnglishReason = null
    loadedTrackId = meta.id
    loadedLyricsHash = currentHash
    controller.setLines(candidateLines)
    val currentPos = try { playerConnection.player.currentPosition } catch (_: Exception) { 0L }
    controller.selectSentenceForPosition(currentPos)
  }

  fun triggerExplain(forceRefresh: Boolean = false) {
    val meta = mediaMetadata ?: return
    val sentences = shadowState.sentences
    if (!enableExplanations || sentences.isEmpty() || isExplaining || nonEnglishReason != null) return
    isExplaining = true
    explanationError = null
    scope.launch {
      val result =
        ShadowingExplanationService.explainSongInBatches(
          context = context,
          songId = meta.id,
          title = meta.title,
          artist = meta.artists.joinToString(", ") { it.name }.takeIf { it.isNotBlank() },
          album = meta.album?.title,
          sentences = sentences,
          prioritySentenceIndex = shadowState.currentIndex,
          config =
            AiExplanationConfig(
              aiProvider = aiProvider,
              baseUrl = openRouterBaseUrl,
              apiKey = openRouterApiKey,
              model = openRouterModel,
              level = explanationLevel,
              useEchoAiSettings = useEchoAiSettings,
            ),
          forceRefresh = forceRefresh,
          onBatchReady = { batchMap ->
            controller.attachExplanations(batchMap)
          },
        )
      result
        .onSuccess {
          explainedSongKey = "${meta.id}|${explanationLevel.name}|${sentences.size}"
        }
        .onFailure { err ->
          explanationError = err.message ?: "Could not explain this song right now. Please try again."
        }
      isExplaining = false
    }
  }

  val currentExplainKey =
    mediaMetadata?.id?.let { "$it|${explanationLevel.name}|${shadowState.sentences.size}" }
  LaunchedEffect(currentExplainKey, enableExplanations, autoExplain, shadowState.sentences.isNotEmpty(), nonEnglishReason) {
    if (
      enableExplanations &&
        autoExplain &&
        nonEnglishReason == null &&
        shadowState.sentences.isNotEmpty() &&
        explainedSongKey != currentExplainKey &&
        !isExplaining
    ) {
      triggerExplain(forceRefresh = false)
    }
  }

  DisposableEffect(controller, clipPlayer, neuralSpeaker) {
    onDispose {
      controller.stop()
      clipPlayer.restorePlaybackSpeed()
      neuralSpeaker.release()
    }
  }

  val listState = rememberLazyListState()
  LaunchedEffect(shadowState.currentIndex, shadowState.sentences.size) {
    if (shadowState.sentences.isNotEmpty() && shadowState.currentIndex in shadowState.sentences.indices) {
      listState.animateScrollToItem((shadowState.currentIndex - 1).coerceAtLeast(0))
    }
  }

  Column(modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
    // Header
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text =
            if (isNothing) stringResource(R.string.shadowing_practice).uppercase()
            else stringResource(R.string.shadowing_practice),
          style = if (isNothing) NothingTextStyles.displayHeader else MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text =
            buildString {
              append(stringResource(R.string.shadowing_practice_subtitle))
              if (shadowState.sentences.isNotEmpty()) {
                append(" • ")
                append(providerName)
              }
            },
          style = MaterialTheme.typography.bodySmall,
          color = subtleInk,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (onOpenSettings != null) {
        IconButton(onClick = onOpenSettings) {
          Icon(
            imageVector = Icons.Rounded.Settings,
            contentDescription = stringResource(R.string.shadowing_settings),
            tint = subtleInk,
          )
        }
      }
      IconButton(onClick = onDismiss) {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = stringResource(android.R.string.cancel),
          tint = subtleInk,
        )
      }
    }

    // Status pills
    val skippedTotal = shadowState.skippedVocalizationsCount + shadowState.skippedDuplicatesCount
    Row(
      modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      CompactPill(text = activeVoiceLabel, accent = primaryAccent, isNothing = isNothing)
      if (skippedTotal > 0) {
        CompactPill(text = "Skipped $skippedTotal filler/repeat", accent = subtleInk, isNothing = isNothing)
      }
      Spacer(Modifier.weight(1f))
      if (enableExplanations && nonEnglishReason == null && shadowState.sentences.isNotEmpty()) {
        Row(
          modifier =
            Modifier.clip(CircleShape)
              .background(primaryAccent.copy(alpha = 0.12f))
              .border(1.dp, primaryAccent.copy(alpha = 0.45f), CircleShape)
              .clickable(enabled = !isExplaining) {
                triggerExplain(forceRefresh = explainedSongKey == currentExplainKey)
              }
              .padding(horizontal = 10.dp, vertical = 5.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          if (isExplaining) {
            CircularProgressIndicator(
              modifier = Modifier.size(11.dp),
              strokeWidth = 1.5.dp,
              color = primaryAccent,
            )
          } else {
            Icon(
              imageVector = Icons.Rounded.AutoAwesome,
              contentDescription = null,
              tint = primaryAccent,
              modifier = Modifier.size(12.dp),
            )
          }
          Text(
            text =
              when {
                isExplaining -> stringResource(R.string.shadowing_explaining)
                explainedSongKey == currentExplainKey -> stringResource(R.string.shadowing_refresh_explanation)
                else -> stringResource(R.string.shadowing_explain_song)
              },
            style = MaterialTheme.typography.labelSmall,
            color = primaryAccent,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }
    }

    // Friendly notice banner (never raw JSONException or stack traces)
    val notice = shadowState.errorMessage ?: explanationError ?: fallbackReason
    if (!notice.isNullOrBlank()) {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .border(1.dp, cardBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = notice,
          style = MaterialTheme.typography.bodySmall,
          color = if (shadowState.errorMessage != null) MaterialTheme.colorScheme.error else subtleInk,
          modifier = Modifier.weight(1f),
        )
        IconButton(
          onClick = {
            controller.clearError()
            explanationError = null
          },
          modifier = Modifier.size(26.dp),
        ) {
          Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp), tint = subtleInk)
        }
      }
    }

    if (isFetchingLyrics) {
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .clip(cardShape)
            .background(cardBg)
            .border(1.dp, cardBorder, cardShape)
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        CircularProgressIndicator(color = primaryAccent, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(12.dp))
        Text(
          text = stringResource(R.string.shadowing_finding_lyrics),
          style = MaterialTheme.typography.bodyMedium,
          color = subtleInk,
        )
      }
      return@Column
    }

    if (!nonEnglishReason.isNullOrBlank()) {
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .clip(cardShape)
            .background(cardBg)
            .border(1.dp, cardBorder, cardShape)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = if (isNothing) "ENGLISH ONLY" else "English songs only",
          style = if (isNothing) NothingTextStyles.displayHeader else MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Text(
          text = nonEnglishReason!!,
          style = MaterialTheme.typography.bodyMedium,
          color = subtleInk,
        )
      }
      return@Column
    }

    if (shadowState.sentences.isEmpty()) {
      Column(
        modifier =
          Modifier.fillMaxWidth()
            .clip(cardShape)
            .background(cardBg)
            .border(1.dp, cardBorder, cardShape)
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = stringResource(R.string.shadowing_no_synced_lyrics),
          style = MaterialTheme.typography.bodyMedium,
          color = subtleInk,
        )
        Spacer(Modifier.height(14.dp))
        Button(
          onClick = { lyricsRetryToken++ },
          colors = ButtonDefaults.buttonColors(containerColor = primaryAccent),
        ) {
          Text(
            stringResource(R.string.shadowing_search_lyrics),
            color = if (isNothing) Color.White else MaterialTheme.colorScheme.onPrimary,
          )
        }
      }
      return@Column
    }

    val sentence = shadowState.currentSentence
    val phaseAccent by animateColorAsState(
      targetValue =
        when {
          isNothing -> NothingRed
          shadowState.phase == ShadowingPhase.UNDERSTAND -> MaterialTheme.colorScheme.tertiary
          shadowState.phase == ShadowingPhase.SPEAK -> MaterialTheme.colorScheme.secondary
          else -> MaterialTheme.colorScheme.primary
        },
      label = "shadowAccent",
    )

    Column(
      modifier =
        Modifier.fillMaxWidth()
          .clip(cardShape)
          .background(cardBg)
          .border(1.dp, if (shadowState.isRunning) phaseAccent.copy(alpha = 0.65f) else cardBorder, cardShape)
          .padding(16.dp),
    ) {
      PhaseStepperRow(
        activePhase = shadowState.phase,
        speakEnabled = enableSpeakStep,
        accent = phaseAccent,
      )

      Spacer(Modifier.height(12.dp))

      if (sentence != null) {
        val phaseLabel =
          when (shadowState.phase) {
            ShadowingPhase.IDLE -> "Ready • tap Play"
            ShadowingPhase.LISTEN -> "Step 1 • Listen (${formatRate(config.listenSpeed)})"
            ShadowingPhase.UNDERSTAND -> "Step 2 • Understand"
            ShadowingPhase.SPEAK -> "Step 3 • Speak (${String.format(Locale.US, "%.1fs", shadowState.speakPauseRemainingMs / 1000f)})"
            ShadowingPhase.REPLAY_SLOW -> "Replay 1/2 • Slow (${formatRate(config.slowReplaySpeed)})"
            ShadowingPhase.REPLAY_NORMAL ->
              if (config.enableSlowReplay) "Replay 2/2 • Original (${formatRate(config.normalReplaySpeed)})"
              else "Replay • Original (${formatRate(config.normalReplaySpeed)})"
            ShadowingPhase.COMPLETED -> "Track complete"
          }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = phaseLabel,
            style = MaterialTheme.typography.labelMedium,
            color = phaseAccent,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "${formatMs(sentence.startMs)} – ${formatMs(sentence.endMs)}",
            style = if (isNothing) NothingTextStyles.monoBadge else MaterialTheme.typography.labelSmall,
            color = subtleInk,
          )
        }

        Spacer(Modifier.height(8.dp))

        Text(
          text = sentence.sungText,
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )

        val explanation = if (enableExplanations) sentence.explanation else null
        val showNormalBlock =
          (explanation?.standardEnglish != null && explanation.standardEnglish != sentence.sungText) ||
            (expandContractions && sentence.replacements.isNotEmpty())

        if (explanation != null || showNormalBlock) {
          Spacer(Modifier.height(10.dp))
          Column(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(phaseAccent.copy(alpha = 0.08f))
                .border(1.dp, phaseAccent.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (showNormalBlock) {
              Column {
                Text(
                  text = stringResource(R.string.shadowing_spoken_clearly),
                  style = MaterialTheme.typography.labelSmall,
                  color = phaseAccent,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = explanation?.standardEnglish?.takeIf { it.isNotBlank() } ?: sentence.spokenText,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }

            if (explanation != null) {
              Column {
                Text(
                  text = stringResource(R.string.shadowing_meaning_title),
                  style = MaterialTheme.typography.labelSmall,
                  color = phaseAccent,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = explanation.meaning,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f),
                )
              }

              if (showReferences && explanation.references.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(
                    text = stringResource(R.string.shadowing_references_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = phaseAccent,
                    fontWeight = FontWeight.SemiBold,
                  )
                  explanation.references.forEach { ref ->
                    Text(
                      text = "• \"${ref.phrase}\" — ${ref.explanation}",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    )
                  }
                }
              }

              if (showListeningTips && !explanation.listeningTip.isNullOrBlank()) {
                Text(
                  text = "${stringResource(R.string.shadowing_listening_tip_title)}: ${explanation.listeningTip}",
                  style = MaterialTheme.typography.labelSmall,
                  color = subtleInk,
                )
              }
            } else if (expandContractions && sentence.replacements.isNotEmpty()) {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                sentence.replacements.forEach { rep ->
                  Text(
                    text = "${rep.sungForm} → ${rep.normalForm}",
                    style = MaterialTheme.typography.labelSmall,
                    color = phaseAccent,
                    modifier =
                      Modifier.clip(CircleShape)
                        .background(phaseAccent.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                  )
                }
              }
            }
          }
        }
      }

      Spacer(Modifier.height(12.dp))

      LinearProgressIndicator(
        progress = {
          if (shadowState.phase == ShadowingPhase.UNDERSTAND) 1f else shadowState.clipProgress
        },
        modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
        color = phaseAccent,
        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
      )
    }

    Spacer(Modifier.height(10.dp))

    Row(
      modifier =
        Modifier.fillMaxWidth()
          .clip(cardShape)
          .background(cardBg)
          .border(1.dp, cardBorder, cardShape)
          .padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      IconButton(
        onClick = { controller.updateConfig { it.copy(loopCurrentSentence = !it.loopCurrentSentence) } },
      ) {
        Icon(
          imageVector = Icons.Rounded.RepeatOne,
          contentDescription = "Loop sentence",
          tint = if (config.loopCurrentSentence) primaryAccent else subtleInk,
        )
      }
      IconButton(onClick = controller::previous) {
        Icon(
          imageVector = Icons.Rounded.SkipPrevious,
          contentDescription = "Previous sentence",
          tint = MaterialTheme.colorScheme.onSurface,
        )
      }
      Box(
        modifier =
          Modifier.size(54.dp)
            .clip(CircleShape)
            .background(primaryAccent)
            .clickable(onClick = controller::togglePlayPause),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = if (shadowState.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
          contentDescription = if (shadowState.isRunning) "Pause" else "Play",
          tint = if (isNothing) Color.White else MaterialTheme.colorScheme.onPrimary,
          modifier = Modifier.size(30.dp),
        )
      }
      IconButton(onClick = controller::next) {
        Icon(
          imageVector = Icons.Rounded.SkipNext,
          contentDescription = "Next sentence",
          tint = MaterialTheme.colorScheme.onSurface,
        )
      }
      IconButton(onClick = controller::replayCurrent) {
        Icon(
          imageVector = Icons.Rounded.Replay,
          contentDescription = "Restart sentence",
          tint = MaterialTheme.colorScheme.onSurface,
        )
      }
    }

    Spacer(Modifier.height(10.dp))

    LazyColumn(
      state = listState,
      modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp, max = 230.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      itemsIndexed(
        items = shadowState.sentences,
        key = { _, item -> item.id },
      ) { index, item ->
        SentenceItemRow(
          sentence = item,
          index = index,
          isActive = index == shadowState.currentIndex,
          accent = phaseAccent,
          cardBg = cardBg,
          cardBorder = cardBorder,
          isNothing = isNothing,
          onClick = { controller.playFrom(index) },
        )
      }
    }
  }
}

@Composable
private fun PhaseStepperRow(
  activePhase: ShadowingPhase,
  speakEnabled: Boolean,
  accent: Color,
) {
  val replayActive =
    activePhase == ShadowingPhase.REPLAY_SLOW || activePhase == ShadowingPhase.REPLAY_NORMAL
  val steps =
    buildList {
      add(Triple(activePhase == ShadowingPhase.LISTEN, stringResource(R.string.shadowing_phase_listen), Icons.Rounded.GraphicEq))
      add(Triple(activePhase == ShadowingPhase.UNDERSTAND, stringResource(R.string.shadowing_phase_understand), Icons.AutoMirrored.Rounded.VolumeUp))
      if (speakEnabled) {
        add(Triple(activePhase == ShadowingPhase.SPEAK, stringResource(R.string.shadowing_phase_speak), Icons.Rounded.RecordVoiceOver))
      }
      add(
        Triple(
          replayActive,
          stringResource(if (speakEnabled) R.string.shadowing_phase_replay else R.string.shadowing_phase_replay_short),
          Icons.Rounded.Replay,
        ),
      )
    }

  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    steps.forEach { (active, label, icon) ->
      Row(
        modifier =
          Modifier.weight(1f)
            .clip(CircleShape)
            .background(if (active) accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .border(1.dp, if (active) accent else Color.Transparent, CircleShape)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(11.dp),
        )
        Spacer(Modifier.width(3.dp))
        Text(
          text = label,
          color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
          fontSize = 9.5.sp,
          fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun SentenceItemRow(
  sentence: ShadowingSentence,
  index: Int,
  isActive: Boolean,
  accent: Color,
  cardBg: Color,
  cardBorder: Color,
  isNothing: Boolean,
  onClick: () -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .background(if (isActive) accent.copy(alpha = 0.12f) else cardBg)
        .border(1.dp, if (isActive) accent.copy(alpha = 0.55f) else cardBorder, RoundedCornerShape(16.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.Top,
  ) {
    Text(
      text = String.format(Locale.US, "%02d", index + 1),
      style = if (isNothing) NothingTextStyles.monoBadge else MaterialTheme.typography.labelSmall,
      color = if (isActive) accent else MaterialTheme.colorScheme.onSurfaceVariant,
      fontWeight = FontWeight.Bold,
      fontFamily = if (isNothing) NothingFonts.Mono else null,
      modifier = Modifier.width(26.dp),
    )
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = sentence.sungText,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text =
          buildString {
            append("${formatMs(sentence.startMs)} – ${formatMs(sentence.endMs)}")
            if (sentence.explanation != null) append(" • Explained")
          },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun CompactPill(text: String, accent: Color, isNothing: Boolean) {
  Text(
    text = if (isNothing) text.uppercase() else text,
    style = if (isNothing) NothingTextStyles.monoBadge else MaterialTheme.typography.labelSmall,
    color = accent,
    fontSize = 10.sp,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier =
      Modifier.clip(CircleShape)
        .background(accent.copy(alpha = 0.12f))
        .padding(horizontal = 8.dp, vertical = 4.dp),
  )
}

private fun formatMs(ms: Long): String {
  val totalSec = (ms / 1000L).coerceAtLeast(0L)
  return String.format(Locale.US, "%02d:%02d", totalSec / 60L, totalSec % 60L)
}

private fun formatRate(rate: Float): String = String.format(Locale.US, "%.2fx", rate)
