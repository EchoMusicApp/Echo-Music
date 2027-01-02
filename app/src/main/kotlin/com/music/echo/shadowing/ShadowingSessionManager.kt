package echo.music.iad1tya.shadowing

import android.content.Context
import androidx.media3.common.Timeline
import dagger.hilt.android.EntryPointAccessors
import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.db.entities.LyricsEntity
import echo.music.iad1tya.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import echo.music.iad1tya.di.LyricsHelperEntryPoint
import echo.music.iad1tya.lyrics.LyricsUtils.parseLyrics
import echo.music.iad1tya.lyrics.shadowing.EnglishLyricsDetector
import echo.music.iad1tya.lyrics.shadowing.SentenceGrouper
import echo.music.iad1tya.lyrics.shadowing.ShadowingConfig
import echo.music.iad1tya.lyrics.shadowing.ShadowingController
import echo.music.iad1tya.lyrics.shadowing.ShadowingLine
import echo.music.iad1tya.lyrics.shadowing.ShadowingLyricsMapper
import echo.music.iad1tya.lyrics.shadowing.ShadowingPhase
import echo.music.iad1tya.lyrics.shadowing.ShadowingState
import echo.music.iad1tya.playback.PlayerConnection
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
import echo.music.iad1tya.shadowing.localtts.LocalOnnxTtsSpeaker
import echo.music.iad1tya.shadowing.localtts.LocalVoiceManager
import echo.music.iad1tya.shadowing.localtts.LocalVoiceSpec
import echo.music.iad1tya.utils.dataStore
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Single process-level owner for Shadowing Practice.
 *
 * Key guarantees:
 * - Strictly ONE active [ShadowingController] at a time (stops & disposes any previous instance
 *   before rebinding on Activity/PlayerConnection recreation so duplicate loops can NEVER happen).
 * - Session-only Deep Fetch: pauses while loading the full song, shows live progress, supports
 *   instant cancellation, and auto-plays once fully loaded. Resets on song change or close.
 * - Auto-advances to the next song in Echo Music's queue when a track finishes.
 * - Silently prefetches lyrics + fast explanations for the next `N` songs in queue after the
 *   current song finishes loading, exposing [backgroundStatusText] for the bottom status overlay.
 */
object ShadowingSessionManager {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  @Volatile private var appContext: Context? = null
  @Volatile private var databaseRef: MusicDatabase? = null
  @Volatile private var currentPlayerConnection: PlayerConnection? = null
  @Volatile private var isRestrictedProvider: () -> Boolean = { false }
  @Volatile private var ttsSettingsProvider: () -> NeuralTtsSettings = { NeuralTtsSettings() }
  @Volatile private var lastAiConfig: AiExplanationConfig = AiExplanationConfig()
  @Volatile private var prefetchNextLimit: Int = 2
  @Volatile private var prefsObserverContext: Context? = null
  @Volatile var onVolumeRoutingChanged: (() -> Unit)? = null

  private val testVoiceMutex = Mutex()
  private var voiceManager: LocalVoiceManager? = null
  private var localOnnxSpeaker: LocalOnnxTtsSpeaker? = null
  private var systemTts: AndroidTtsSpeaker? = null
  private var neuralSpeaker: NeuralTtsSpeaker? = null
  private var clipPlayer: EchoMusicClipPlayer? = null
  private var controller: ShadowingController? = null
  private var voiceDownloadJob: Job? = null

  private var stateWatcherJob: Job? = null
  private var progressWatcherJob: Job? = null
  private var playerFlowWatcherJob: Job? = null
  private var prefsObserverJob: Job? = null
  private var metadataWatcherJob: Job? = null
  private var explainJob: Job? = null
  private var prefetchJob: Job? = null
  private var autoAdvanceLoadJob: Job? = null
  private var voiceLabelJob: Job? = null
  private var fallbackReasonJob: Job? = null
  private var pendingAutoPlayNextSong: Boolean = false
  @Volatile private var autoAdvancingToTrackId: String? = null
  @Volatile private var lastAutoAdvanceElapsedMs: Long = 0L
  private var autoAdvanceSkipsAttempted: Int = 0
  private var deepFetchCancelledByUser: Boolean = false
  private var directSpeakJob: Job? = null
  private var dismissedFallbackReason: String? = null
  private var lastReportedVolumeSkipActive: Boolean = false
  private var sessionActive: Boolean = false
  private var lastRawLyrics: String? = null
  private var lastTrackDurationMs: Long? = null
  @Volatile private var suppressClipPause: Boolean = false
  private var attachedListenerPlayer: androidx.media3.common.Player? = null
  private val normalPlaybackYieldListener =
    object : androidx.media3.common.Player.Listener {
      override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (
          sessionActive &&
            playWhenReady &&
            reason == androidx.media3.common.Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
        ) {
          val now = android.os.SystemClock.elapsedRealtime()
          val cp = clipPlayer
          val isExpectedAutoAdvance =
            pendingAutoPlayNextSong ||
              autoAdvancingToTrackId != null ||
              (now - lastAutoAdvanceElapsedMs) < 1_500L
          val recentlyDriven =
            cp != null &&
              (cp.isDrivingPlayer ||
                (cp.lastDriveEndElapsedMs > 0L && (now - cp.lastDriveEndElapsedMs) < 350L))
          if (!recentlyDriven && !isExpectedAutoAdvance) {
            stopSession(keepPlayerRunning = true)
          }
        }
      }

      override fun onMediaItemTransition(
        mediaItem: androidx.media3.common.MediaItem?,
        reason: Int,
      ) {
        val newId = mediaItem?.mediaId ?: return
        val loaded = _loadedTrackId.value
        val isExpectedAutoAdvance =
          pendingAutoPlayNextSong || autoAdvancingToTrackId == newId
        if (sessionActive && !isExpectedAutoAdvance && loaded != null && newId != loaded) {
          stopSession(keepPlayerRunning = true)
        }
      }
    }

  private val _state = MutableStateFlow(ShadowingState())
  val state: StateFlow<ShadowingState> = _state.asStateFlow()

  private val _clipProgress = MutableStateFlow(0f)
  val clipProgress: StateFlow<Float> = _clipProgress.asStateFlow()

  private val _config = MutableStateFlow(ShadowingConfig())
  val config: StateFlow<ShadowingConfig> = _config.asStateFlow()

  private val _activeVoiceLabel = MutableStateFlow("System Voice")
  val activeVoiceLabel: StateFlow<String> = _activeVoiceLabel.asStateFlow()

  private val _fallbackReason = MutableStateFlow<String?>(null)
  val fallbackReason: StateFlow<String?> = _fallbackReason.asStateFlow()

  private val _loadedTrackId = MutableStateFlow<String?>(null)
  val loadedTrackId: StateFlow<String?> = _loadedTrackId.asStateFlow()

  private val _loadedLyricsHash = MutableStateFlow<Int?>(null)
  val loadedLyricsHash: StateFlow<Int?> = _loadedLyricsHash.asStateFlow()

  private val _nonEnglishReason = MutableStateFlow<String?>(null)
  val nonEnglishReason: StateFlow<String?> = _nonEnglishReason.asStateFlow()

  private val _isFetchingLyrics = MutableStateFlow(false)
  val isFetchingLyrics: StateFlow<Boolean> = _isFetchingLyrics.asStateFlow()

  private val _isExplaining = MutableStateFlow(false)
  val isExplaining: StateFlow<Boolean> = _isExplaining.asStateFlow()

  private val _isDeepFetching = MutableStateFlow(false)
  val isDeepFetching: StateFlow<Boolean> = _isDeepFetching.asStateFlow()

  private val _deepFetchProgress = MutableStateFlow("")
  val deepFetchProgress: StateFlow<String> = _deepFetchProgress.asStateFlow()

  private val _deepFetchSources = MutableStateFlow<List<String>>(emptyList())
  val deepFetchSources: StateFlow<List<String>> = _deepFetchSources.asStateFlow()

  private val _deepFetchNote = MutableStateFlow<String?>(null)
  val deepFetchNote: StateFlow<String?> = _deepFetchNote.asStateFlow()

  private val _explanationError = MutableStateFlow<String?>(null)
  val explanationError: StateFlow<String?> = _explanationError.asStateFlow()

  private val _explainedSongKey = MutableStateFlow<String?>(null)
  val explainedSongKey: StateFlow<String?> = _explainedSongKey.asStateFlow()

  private val _providerName = MutableStateFlow("Synced")
  val providerName: StateFlow<String> = _providerName.asStateFlow()

  private val _backgroundStatusText = MutableStateFlow<String?>(null)
  val backgroundStatusText: StateFlow<String?> = _backgroundStatusText.asStateFlow()

  private val _showStatusOverlayEnabled = MutableStateFlow(true)
  val showStatusOverlayEnabled: StateFlow<Boolean> = _showStatusOverlayEnabled.asStateFlow()

  fun explainKeyFor(
    songId: String,
    sentences: List<echo.music.iad1tya.lyrics.shadowing.ShadowingSentence>,
    aiConfig: AiExplanationConfig,
  ): String {
    val practiceCount = sentences.count { !it.isPlayOnly }
    val provider = if (aiConfig.useEchoAiSettings) aiConfig.aiProvider else "Kilo"
    val model = if (aiConfig.useEchoAiSettings) aiConfig.model else "kilo-auto/free"
    return "$songId|${aiConfig.level.name}|$provider|$model|${sentences.size}|$practiceCount"
  }

  fun ensureVoiceManager(context: Context): LocalVoiceManager {
    val ctx = context.applicationContext
    appContext = ctx
    return voiceManager ?: LocalVoiceManager(ctx).also { voiceManager = it }
  }

  /**
   * Runs offline voice downloads in the process-level [scope] so leaving Settings mid-download
   * never aborts a 63–93 MB download.
   */
  fun startVoiceDownload(
    context: Context,
    spec: LocalVoiceSpec,
    onResult: (Result<Unit>) -> Unit = {},
  ) {
    val vm = ensureVoiceManager(context)
    if (vm.downloadState.value.isDownloading) {
      onResult(Result.failure(IllegalStateException("Another voice download is in progress.")))
      return
    }
    voiceDownloadJob =
      scope.launch {
        val result = vm.downloadVoice(spec)
        onResult(result)
      }
  }

  private fun ensurePrefsObserver(context: Context) {
    val ctx = context.applicationContext
    if (prefsObserverContext === ctx && prefsObserverJob?.isActive == true) return
    prefsObserverContext = ctx
    prefsObserverJob?.cancel()
    prefsObserverJob =
      scope.launch {
        ctx.dataStore.data.collect { prefs ->
          val sentenceLength =
            runCatching {
              SentenceLengthPreset.valueOf(prefs[ShadowingSentenceLengthKey] ?: SentenceLengthPreset.MEDIUM.name)
            }.getOrDefault(SentenceLengthPreset.MEDIUM)
          val explanationLevel =
            runCatching {
              ExplanationLevel.valueOf(prefs[ShadowingExplanationLevelKey] ?: ExplanationLevel.SIMPLE.name)
            }.getOrDefault(ExplanationLevel.SIMPLE)
          val ttsEngine =
            runCatching {
              ShadowingTtsEngine.valueOf(prefs[ShadowingTtsEngineKey] ?: ShadowingTtsEngine.SYSTEM_TTS.name)
            }.getOrDefault(ShadowingTtsEngine.SYSTEM_TTS)

          val prevPreset = _config.value.sentenceLengthPreset
          val updatedConfig =
            _config.value.copy(
              listenSpeed = prefs[ShadowingOriginalSpeedKey] ?: 1.0f,
              enableSpeakStep = prefs[ShadowingEnableSpeakStepKey] ?: false,
              speakPauseMs = prefs[ShadowingPauseMsKey] ?: 3_000L,
              enableSlowReplay = prefs[ShadowingEnableSlowReplayKey] ?: true,
              slowReplaySpeed = prefs[ShadowingReplaySpeedKey] ?: 0.85f,
              enableNormalReplay = prefs[ShadowingEnableNormalReplayKey] ?: true,
              normalReplaySpeed = prefs[ShadowingNormalReplaySpeedKey] ?: 1.0f,
              ttsRate = prefs[ShadowingTtsRateKey] ?: 0.92f,
              fadeInMs = prefs[ShadowingFadeInMsKey] ?: 140L,
              fadeOutMs = prefs[ShadowingFadeOutMsKey] ?: 220L,
              groupSentences = prefs[ShadowingGroupSentencesKey] ?: true,
              sentenceLengthPreset = sentenceLength,
              skipVocalizations = prefs[ShadowingSkipVocalizationsKey] ?: true,
              skipRepeatedLines = prefs[ShadowingSkipRepeatedLinesKey] ?: true,
              expandContractionsForTts = prefs[ShadowingExpandContractionsKey] ?: true,
              enableExplanations = prefs[ShadowingEnableExplanationsKey] ?: true,
              speakExplanationInUnderstand = prefs[ShadowingSpeakExplanationKey] ?: true,
              speakReferencesInUnderstand = prefs[ShadowingSpeakReferencesKey] ?: true,
              showReferences = prefs[ShadowingShowReferencesKey] ?: true,
              showListeningTips = prefs[ShadowingShowListeningTipsKey] ?: true,
              explanationLevel = explanationLevel,
              autoAdvance = prefs[ShadowingAutoAdvanceKey] ?: true,
              autoAdvanceToNextSong = prefs[ShadowingAutoNextSongKey] ?: true,
              screenOffVolumeSkip = prefs[ShadowingScreenOffVolumeSkipKey] ?: true,
              selectedVoiceName = prefs[ShadowingVoiceNameKey]?.takeIf { it.isNotBlank() },
            )
          val savedRaw = lastRawLyrics
          val remappedFromRaw =
            if (prevPreset != sentenceLength && !savedRaw.isNullOrBlank()) {
              ShadowingLyricsMapper.fromRawOrEntries(
                rawLyrics = savedRaw,
                parsedEntries = parseLyrics(savedRaw),
                trackDurationMs = lastTrackDurationMs,
                maxLineDurationMs = sentenceLength.maxLineDurationMs,
              ).takeIf { it.isNotEmpty() }
            } else {
              null
            }

          if (remappedFromRaw != null) {
            // Stop and clear old lines before updating config so updateConfig doesn't fire a
            // duplicate regroup + playFrom on the stale capped lines, and cancel stale explainJob.
            val wasRunning = _state.value.isRunning
            val anchorStartMs =
              _state.value.currentSentence?.startMs
                ?: runCatching { currentPlayerConnection?.player?.currentPosition ?: 0L }.getOrDefault(0L)
            explainJob?.cancel()
            _isExplaining.value = false
            _isDeepFetching.value = false
            _deepFetchProgress.value = ""
            _deepFetchSources.value = emptyList()
            _deepFetchNote.value = null
            _explanationError.value = null
            _explainedSongKey.value = null
            controller?.setLines(emptyList())
            _config.value = updatedConfig
            controller?.updateConfig { updatedConfig }
            controller?.setLines(remappedFromRaw)
            val newSentences = controller?.state?.value?.sentences.orEmpty()
            val newIdx =
              newSentences.indexOfFirst { it.endMs > anchorStartMs }.takeIf { it >= 0 } ?: 0
            if (wasRunning && newSentences.isNotEmpty()) {
              controller?.playFrom(newIdx, ShadowingPhase.LISTEN)
            } else {
              controller?.selectSentenceForPosition(anchorStartMs)
            }
          } else {
            _config.value = updatedConfig
            controller?.updateConfig { updatedConfig }
          }

          val aiProvider = prefs[AiProviderKey] ?: "Kilo"
          val openRouterApiKey = prefs[OpenRouterApiKey].orEmpty()
          val aiConfig =
            AiExplanationConfig(
              aiProvider = aiProvider,
              baseUrl = prefs[OpenRouterBaseUrlKey] ?: "https://api.kilo.ai/api/gateway/chat/completions",
              apiKey = openRouterApiKey,
              model = prefs[OpenRouterModelKey] ?: "kilo-auto/free",
              level = explanationLevel,
              useEchoAiSettings = prefs[ShadowingUseAiSettingsKey] ?: true,
              geniusToken = prefs[ShadowingGeniusTokenKey].orEmpty(),
            )
          val prefetchCount = (prefs[ShadowingPrefetchNextCountKey] ?: 2).coerceIn(0, 5)
          val showOverlay = prefs[ShadowingShowStatusOverlayKey] ?: true
          updateBackgroundPrefs(prefetchCount, showOverlay, aiConfig)

          val effectiveGeminiKey =
            prefs[ShadowingGeminiApiKey].orEmpty().ifBlank {
              if (aiProvider.equals("Gemini", ignoreCase = true)) openRouterApiKey else ""
            }
          val liveTts =
            NeuralTtsSettings(
              engine = ttsEngine,
              localVoiceId = prefs[ShadowingLocalVoiceIdKey] ?: "en_US-lessac-medium",
              baseUrl = prefs[ShadowingTtsBaseUrlKey] ?: NeuralTtsSettings.DEFAULT_OPENAI_SPEECH_URL,
              apiKey = prefs[ShadowingTtsApiKey].orEmpty(),
              model = prefs[ShadowingTtsModelKey] ?: NeuralTtsSettings.DEFAULT_OPENAI_TTS_MODEL,
              voice = prefs[ShadowingTtsVoiceKey] ?: NeuralTtsSettings.DEFAULT_OPENAI_TTS_VOICE,
              geminiApiKey = effectiveGeminiKey,
              geminiModel = prefs[ShadowingGeminiModelKey] ?: NeuralTtsSettings.DEFAULT_GEMINI_TTS_MODEL,
              geminiVoice = prefs[ShadowingGeminiVoiceKey] ?: NeuralTtsSettings.DEFAULT_GEMINI_TTS_VOICE,
              elevenLabsApiKey = prefs[ShadowingElevenLabsApiKey].orEmpty(),
              elevenLabsVoiceId = prefs[ShadowingElevenLabsVoiceIdKey] ?: NeuralTtsSettings.DEFAULT_ELEVENLABS_VOICE_ID,
            )
          val prevTts = runCatching { ttsSettingsProvider() }.getOrNull()
          if (prevTts != null && prevTts != liveTts) {
            dismissedFallbackReason = null
          }
          ttsSettingsProvider = { liveTts }
          notifyVolumeRoutingIfChanged()
        }
      }
  }

  private fun rebindYieldListener(player: androidx.media3.common.Player?) {
    if (player === attachedListenerPlayer) return
    runCatching { attachedListenerPlayer?.removeListener(normalPlaybackYieldListener) }
    attachedListenerPlayer = player
    if (player != null) {
      runCatching { player.addListener(normalPlaybackYieldListener) }
    }
  }

  fun attach(
    context: Context,
    database: MusicDatabase,
    playerConnection: PlayerConnection,
    isRestricted: () -> Boolean,
    settingsProvider: () -> NeuralTtsSettings,
    aiConfig: AiExplanationConfig,
    prefetchLimit: Int,
    showStatusOverlay: Boolean,
  ) {
    val ctx = context.applicationContext
    appContext = ctx
    databaseRef = database
    isRestrictedProvider = isRestricted
    ttsSettingsProvider = settingsProvider
    lastAiConfig = aiConfig
    prefetchNextLimit = prefetchLimit.coerceIn(0, 5)
    _showStatusOverlayEnabled.value = showStatusOverlay
    sessionActive = true
    ensurePrefsObserver(ctx)

    val vm = ensureVoiceManager(ctx)
    if (localOnnxSpeaker == null) {
      localOnnxSpeaker = LocalOnnxTtsSpeaker(vm)
    }
    if (systemTts == null) {
      systemTts = AndroidTtsSpeaker(ctx)
    }
    if (neuralSpeaker == null) {
      neuralSpeaker =
        NeuralTtsSpeaker(
          context = ctx,
          systemFallback = systemTts!!,
          settingsProvider = { ttsSettingsProvider() },
          localVoiceManager = vm,
          localOnnxSpeaker = localOnnxSpeaker,
        )
      voiceLabelJob?.cancel()
      voiceLabelJob = scope.launch { neuralSpeaker!!.activeVoiceLabel.collect { _activeVoiceLabel.value = it } }
      fallbackReasonJob?.cancel()
      fallbackReasonJob =
        scope.launch {
          neuralSpeaker!!.lastFallbackReason.collect { reason ->
            _fallbackReason.value = if (reason != null && reason == dismissedFallbackReason) null else reason
          }
        }
    }

    val connectionChanged = currentPlayerConnection !== playerConnection
    currentPlayerConnection = playerConnection
    if (clipPlayer == null || connectionChanged) {
      val prevSentences = _state.value.sentences
      val prevIndex = _state.value.currentIndex
      val prevPhase = _state.value.phase
      val wasPaused = _state.value.isPaused
      val wasRunning = _state.value.isRunning

      // CRITICAL FIX: ALWAYS stop & tear down the previous controller before creating a new one!
      stateWatcherJob?.cancel()
      progressWatcherJob?.cancel()
      playerFlowWatcherJob?.cancel()
      controller?.stop()
      clipPlayer?.restorePlaybackSpeed()
      neuralSpeaker?.stop()

      val newClipPlayer =
        EchoMusicClipPlayer(
          playerConnection = playerConnection,
          isRestricted = { isRestrictedProvider() },
          fadeProvider = { _config.value.fadeInMs to _config.value.fadeOutMs },
          suppressPauseProvider = { suppressClipPause },
          targetVolumeProvider = { playerConnection.service.skipFadeTargetVolume() },
        )
      clipPlayer = newClipPlayer

      // Follow crossfade ExoPlayer replacements dynamically so normal-play yielding never goes stale!
      rebindYieldListener(playerConnection.player)
      playerFlowWatcherJob =
        scope.launch {
          playerConnection.service.playerFlow.collect { livePlayer ->
            if (livePlayer != null) {
              rebindYieldListener(livePlayer)
            }
          }
        }

      val newController =
        ShadowingController(
          scope = scope,
          clipPlayer = newClipPlayer,
          speaker = neuralSpeaker!!,
          initialConfig = _config.value,
          onAwaitExplanation = { sentenceId -> awaitExplanationBriefly(sentenceId) },
          onTrackCompleted = { handleTrackCompleted() },
        )
      controller = newController
      stateWatcherJob =
        scope.launch {
          newController.state.collect { st ->
            _state.value = st
            notifyVolumeRoutingIfChanged()
          }
        }
      progressWatcherJob =
        scope.launch {
          newController.clipProgress.collect { p ->
            _clipProgress.value = p
          }
        }
      if (prevSentences.isNotEmpty() && connectionChanged) {
        val prevExplanations =
          prevSentences.mapNotNull { s -> s.explanation?.let { s.id to it } }.toMap()
        newController.setLines(prevSentences.flatMap { it.lines }, startIndex = prevIndex)
        newController.restoreState(
          startIndex = prevIndex,
          phase = prevPhase,
          paused = wasPaused || wasRunning,
          explanations = prevExplanations,
        )
        if (wasRunning) {
          showTransientStatus("Shadowing paused — tap Play to continue", 3_500L)
        }
      }

      // Watch for next track when Shadowing auto-advances in the background
      metadataWatcherJob?.cancel()
      metadataWatcherJob =
        scope.launch {
          var lastSeenId: String? = playerConnection.mediaMetadata.value?.id
          playerConnection.mediaMetadata.collect { meta ->
            val newId = meta?.id
            if (sessionActive && pendingAutoPlayNextSong && newId != null && (newId != lastSeenId || autoAdvancingToTrackId == newId)) {
              lastSeenId = newId
              autoAdvancingToTrackId = newId
              pendingAutoPlayNextSong = false
              autoAdvanceLoadAndPlay(
                meta.id,
                meta.title,
                meta.artists.joinToString(", ") { it.name },
                meta.album?.title,
                meta.duration,
              )
            } else {
              lastSeenId = newId
            }
          }
        }
    }
  }

  /** Called by [MusicService.onDestroy] so stale Service/Player/DB references are never retained. */
  fun onServiceDestroyed() {
    playerFlowWatcherJob?.cancel()
    playerFlowWatcherJob = null
    metadataWatcherJob?.cancel()
    metadataWatcherJob = null
    rebindYieldListener(null)
    stopSession(keepPlayerRunning = false)
    currentPlayerConnection = null
    clipPlayer = null
    databaseRef = null
    onVolumeRoutingChanged = null
  }

  private fun notifyVolumeRoutingIfChanged() {
    val active = isVolumeSkipActive()
    if (active != lastReportedVolumeSkipActive) {
      lastReportedVolumeSkipActive = active
      onVolumeRoutingChanged?.invoke()
    }
  }

  private fun ensureSessionActive() {
    val wasInactive = !sessionActive
    sessionActive = true
    val pc = currentPlayerConnection
    if (wasInactive && pc != null) {
      rebindYieldListener(pc.player)
    }
    notifyVolumeRoutingIfChanged()
  }

  private fun showTransientStatus(text: String, durationMs: Long = 4_000L) {
    _backgroundStatusText.value = text
    scope.launch {
      delay(durationMs)
      if (_backgroundStatusText.value == text) {
        _backgroundStatusText.value = null
      }
    }
  }

  private fun handleTrackCompleted() {
    autoAdvanceSkipsAttempted = 0
    advanceToNextQueuedTrack()
  }

  private fun advanceToNextQueuedTrack() {
    val pc = currentPlayerConnection ?: return
    if (!sessionActive || !_config.value.autoAdvanceToNextSong) return
    if (isRestrictedProvider()) {
      showTransientStatus("Shadowing paused for Cast or guest listening")
      stopSession(keepPlayerRunning = true)
      return
    }
    val player = pc.player
    val timeline = player.currentTimeline
    val currentIdx = player.currentMediaItemIndex
    val nextIdx =
      if (timeline.isEmpty || currentIdx == androidx.media3.common.C.INDEX_UNSET) {
        androidx.media3.common.C.INDEX_UNSET
      } else {
        timeline.getNextWindowIndex(currentIdx, player.repeatMode, player.shuffleModeEnabled)
      }
    if (nextIdx != androidx.media3.common.C.INDEX_UNSET && nextIdx >= 0 && nextIdx < timeline.windowCount) {
      val window = Timeline.Window()
      timeline.getWindow(nextIdx, window)
      val nextId = window.mediaItem.mediaId
      val nextMd = window.mediaItem.mediaMetadata
      val currentId = player.currentMediaItem?.mediaId
      autoAdvancingToTrackId = nextId
      lastAutoAdvanceElapsedMs = android.os.SystemClock.elapsedRealtime()
      pendingAutoPlayNextSong = nextId != currentId
      _backgroundStatusText.value = "Moving to next song…"
      // Seek directly with playWhenReady=false to bypass runWithSkipFade and prevent blaring raw audio
      // while lyrics are still fetching!
      try {
        player.playWhenReady = false
        player.seekTo(nextIdx, 0L)
        if (player.playbackState == androidx.media3.common.Player.STATE_IDLE ||
          player.playbackState == androidx.media3.common.Player.STATE_ENDED
        ) {
          player.prepare()
        }
      } catch (_: Exception) {}
      if (nextId == currentId) {
        pendingAutoPlayNextSong = false
        autoAdvanceLoadAndPlay(
          trackId = nextId,
          title = nextMd.title?.toString().orEmpty().ifBlank { "Next track" },
          artist = nextMd.artist?.toString()?.takeIf { it.isNotBlank() },
          album = nextMd.albumTitle?.toString()?.takeIf { it.isNotBlank() },
          durationSec = (window.durationMs / 1000L).toInt().coerceAtLeast(0),
        )
      } else {
        // Safety fallback: if mediaMetadata doesn't emit quickly for this track, load directly
        scope.launch {
          delay(1_000L)
          if (sessionActive && pendingAutoPlayNextSong && autoAdvancingToTrackId == nextId) {
            pendingAutoPlayNextSong = false
            autoAdvanceLoadAndPlay(
              trackId = nextId,
              title = nextMd.title?.toString().orEmpty().ifBlank { "Next track" },
              artist = nextMd.artist?.toString()?.takeIf { it.isNotBlank() },
              album = nextMd.albumTitle?.toString()?.takeIf { it.isNotBlank() },
              durationSec = (window.durationMs / 1000L).toInt().coerceAtLeast(0),
            )
          }
        }
      }
    } else {
      pendingAutoPlayNextSong = false
      autoAdvancingToTrackId = null
      showTransientStatus("Queue finished")
    }
  }

  private fun autoAdvanceLoadAndPlay(
    trackId: String,
    title: String,
    artist: String?,
    album: String?,
    durationSec: Int,
  ) {
    autoAdvanceLoadJob?.cancel()
    autoAdvanceLoadJob =
      scope.launch {
        try {
          val ctx = appContext ?: return@launch
          val db = databaseRef ?: return@launch
          _backgroundStatusText.value = "Loading next: $title"
          _isFetchingLyrics.value = true
          val loaded =
            loadSyncedLinesForTrack(
              ctx = ctx,
              db = db,
              trackId = trackId,
              title = title,
              artist = artist,
              album = album,
              durationMs = durationSec.takeIf { it > 0 }?.let { it * 1000L },
            )
          _isFetchingLyrics.value = false
          if (loaded == null || loaded.first.isEmpty()) {
            markMissingLyrics(trackId, null)
            if (autoAdvanceSkipsAttempted < 3) {
              autoAdvanceSkipsAttempted++
              _backgroundStatusText.value = "No synced lyrics for $title — skipping…"
              delay(400L)
              advanceToNextQueuedTrack()
            } else {
              showTransientStatus("No synced lyrics for next song")
            }
            return@launch
          }
          val (lines, rawText) = loaded
          applyLines(
            trackId = trackId,
            lyricsHash = rawText.hashCode(),
            lines = lines,
            playbackPositionMs = 0L,
            rawLyrics = rawText,
            trackDurationMs = durationSec.takeIf { it > 0 }?.let { it * 1000L },
          )
          if (_nonEnglishReason.value == null && _state.value.sentences.isNotEmpty()) {
            autoAdvanceSkipsAttempted = 0
            _backgroundStatusText.value = null
            controller?.playFrom(0, ShadowingPhase.LISTEN)
            if (_config.value.enableExplanations) {
              triggerFastExplain(trackId, title, artist, album, lastAiConfig)
            }
          } else if (autoAdvanceSkipsAttempted < 3) {
            autoAdvanceSkipsAttempted++
            _backgroundStatusText.value = "Skipped non-English track: $title"
            delay(400L)
            advanceToNextQueuedTrack()
          } else {
            showTransientStatus("Skipped non-English track: $title")
          }
        } finally {
          if (autoAdvancingToTrackId == trackId) {
            autoAdvancingToTrackId = null
          }
        }
      }
  }

  private suspend fun awaitExplanationBriefly(sentenceId: Int) {
    if (!_isExplaining.value && !_isDeepFetching.value) return
    val deadlineMs = 1_800L
    var waited = 0L
    while (waited < deadlineMs) {
      val sentence = _state.value.sentences.firstOrNull { it.id == sentenceId }
      if (sentence?.explanation != null) return
      if (!_isExplaining.value && !_isDeepFetching.value) return
      delay(120L)
      waited += 120L
    }
  }

  fun hasLoadedLinesFor(trackId: String, lyricsHash: Int? = null): Boolean {
    if (_loadedTrackId.value != trackId || _state.value.sentences.isEmpty()) return false
    if (lyricsHash != null && _loadedLyricsHash.value != null && _loadedLyricsHash.value != lyricsHash) {
      return false
    }
    return true
  }

  fun setFetchingLyrics(value: Boolean) {
    _isFetchingLyrics.value = value
  }

  fun setProviderName(name: String) {
    _providerName.value = name
  }

  fun updateBackgroundPrefs(prefetchLimit: Int, showOverlay: Boolean, aiConfig: AiExplanationConfig) {
    val clamped = prefetchLimit.coerceIn(0, 5)
    prefetchNextLimit = clamped
    if (clamped == 0) {
      prefetchJob?.cancel()
      if (!_isDeepFetching.value && _backgroundStatusText.value?.startsWith("Preloading") == true) {
        _backgroundStatusText.value = null
      }
    }
    _showStatusOverlayEnabled.value = showOverlay
    lastAiConfig = aiConfig
  }

  fun onExplanationCacheCleared() {
    explainJob?.cancel()
    prefetchJob?.cancel()
    _isExplaining.value = false
    _isDeepFetching.value = false
    _deepFetchProgress.value = ""
    _deepFetchSources.value = emptyList()
    _deepFetchNote.value = null
    _explainedSongKey.value = null
  }

  fun applyLines(
    trackId: String,
    lyricsHash: Int?,
    lines: List<ShadowingLine>,
    playbackPositionMs: Long,
    rawLyrics: String? = null,
    trackDurationMs: Long? = null,
  ) {
    val langCheck = EnglishLyricsDetector.evaluate(lines.map { it.text })
    if (!langCheck.isEnglish) {
      explainJob?.cancel()
      prefetchJob?.cancel()
      _isExplaining.value = false
      _isDeepFetching.value = false
      _deepFetchProgress.value = ""
      _loadedTrackId.value = trackId
      _loadedLyricsHash.value = lyricsHash
      lastRawLyrics = rawLyrics
      lastTrackDurationMs = trackDurationMs
      _nonEnglishReason.value = langCheck.reason
      _deepFetchSources.value = emptyList()
      _deepFetchNote.value = null
      _explanationError.value = null
      _backgroundStatusText.value = null
      controller?.stop()
      controller?.setLines(emptyList())
      return
    }

    val trackChanged = _loadedTrackId.value != trackId
    val lyricsChanged = lyricsHash != null && _loadedLyricsHash.value != null && _loadedLyricsHash.value != lyricsHash
    _nonEnglishReason.value = null
    if (trackChanged || lyricsChanged) {
      // Session-only Deep Fetch & old explanations reset automatically on track change OR manual lyric edit!
      explainJob?.cancel()
      if (trackChanged) prefetchJob?.cancel()
      _isExplaining.value = false
      _isDeepFetching.value = false
      _deepFetchProgress.value = ""
      _explainedSongKey.value = null
      _deepFetchSources.value = emptyList()
      _deepFetchNote.value = null
      _explanationError.value = null
      _backgroundStatusText.value = null
    }
    _loadedTrackId.value = trackId
    _loadedLyricsHash.value = lyricsHash
    if (rawLyrics != null) lastRawLyrics = rawLyrics
    if (trackDurationMs != null) lastTrackDurationMs = trackDurationMs
    controller?.setLines(lines)
    controller?.selectSentenceForPosition(playbackPositionMs)
  }

  fun markMissingLyrics(trackId: String, lyricsHash: Int?) {
    if (hasLoadedLinesFor(trackId, lyricsHash)) return
    _loadedTrackId.value = trackId
    _loadedLyricsHash.value = lyricsHash
    _nonEnglishReason.value = null
    controller?.setLines(emptyList())
  }

  fun updateConfig(transform: (ShadowingConfig) -> ShadowingConfig) {
    val updated = transform(_config.value)
    _config.value = updated
    controller?.updateConfig { updated }
    notifyVolumeRoutingIfChanged()
  }

  fun togglePlayPause() {
    directSpeakJob?.cancel()
    ensureSessionActive()
    controller?.togglePlayPause()
  }

  fun playFrom(index: Int, startPhase: ShadowingPhase = ShadowingPhase.LISTEN) {
    directSpeakJob?.cancel()
    ensureSessionActive()
    controller?.playFrom(index, startPhase)
  }

  fun jumpToPhase(phase: ShadowingPhase) {
    directSpeakJob?.cancel()
    ensureSessionActive()
    controller?.jumpToPhase(phase)
  }

  fun hasActiveSession(): Boolean {
    val st = _state.value
    return sessionActive && (st.isRunning || st.isPaused)
  }

  fun updateLiveProviders(
    isRestricted: () -> Boolean,
    settingsProvider: () -> NeuralTtsSettings,
  ) {
    isRestrictedProvider = isRestricted
    val prev = runCatching { ttsSettingsProvider() }.getOrNull()
    val next = runCatching { settingsProvider() }.getOrNull()
    if (prev != null && next != null && prev != next) {
      dismissedFallbackReason = null
    }
    ttsSettingsProvider = settingsProvider
  }

  fun invalidateLocalVoiceCache() {
    val runner = localOnnxSpeaker ?: return
    scope.launch {
      try {
        runner.invalidateCache()
      } catch (_: Exception) {}
    }
  }

  /**
   * Reuses the singleton neural/ONNX/system TTS stack from Settings → Shadowing Practice
   * so pressing "Test voice" never loads a second 63–93 MB model into RAM.
   * Serialized with [testVoiceMutex] and only pauses Shadowing if a session is active.
   */
  suspend fun testVoice(
    context: Context,
    text: String,
    settings: NeuralTtsSettings,
    rate: Float,
    systemVoiceName: String?,
  ): String? =
    testVoiceMutex.withLock {
      val ctx = context.applicationContext
      val vm = ensureVoiceManager(ctx)
      val onnx = localOnnxSpeaker ?: LocalOnnxTtsSpeaker(vm).also { localOnnxSpeaker = it }
      val sys = systemTts ?: AndroidTtsSpeaker(ctx).also { systemTts = it }
      val spk =
        neuralSpeaker
          ?: NeuralTtsSpeaker(
            context = ctx,
            systemFallback = sys,
            settingsProvider = { ttsSettingsProvider() },
            localVoiceManager = vm,
            localOnnxSpeaker = onnx,
          ).also { neuralSpeaker = it }
      directSpeakJob?.cancel()
      if (hasActiveSession()) {
        controller?.pause()
        clipPlayer?.pause()
      }
      spk.stop()
      spk.speakWithSettings(text, rate, systemVoiceName, settingsOverride = settings)
      spk.lastFallbackReason.value
    }

  fun speakTextDirectly(text: String) {
    val clean = text.trim()
    if (clean.isEmpty()) return
    val spk = neuralSpeaker ?: return
    val rate = _config.value.ttsRate
    val voice = _config.value.selectedVoiceName
    directSpeakJob?.cancel()
    directSpeakJob =
      scope.launch {
        try {
          if (hasActiveSession()) {
            controller?.pause()
            clipPlayer?.pause()
          }
          spk.speak(clean, rate, voice)
        } catch (cancel: CancellationException) {
          throw cancel
        } catch (err: Exception) {
          _explanationError.value = err.message ?: "Couldn't play voice audio right now."
        }
      }
  }

  fun clearError() {
    controller?.clearError()
    _explanationError.value = null
    _deepFetchNote.value = null
    dismissedFallbackReason = neuralSpeaker?.lastFallbackReason?.value
    _fallbackReason.value = null
    neuralSpeaker?.clearFallbackReason()
  }

  fun clearBackgroundStatus() {
    if (!_isDeepFetching.value) {
      _backgroundStatusText.value = null
    }
  }

  fun triggerFastExplain(
    songId: String,
    title: String,
    artist: String?,
    album: String?,
    aiConfig: AiExplanationConfig,
    forceRefresh: Boolean = false,
  ) {
    val ctx = appContext ?: return
    lastAiConfig = aiConfig
    val sentences = _state.value.sentences
    if (!_config.value.enableExplanations || sentences.isEmpty() || _nonEnglishReason.value != null) return
    if (_isExplaining.value || _isDeepFetching.value) return

    explainJob?.cancel()
    _isExplaining.value = true
    _explanationError.value = null
    _backgroundStatusText.value = "Loading meanings…"
    val keySnapshot = explainKeyFor(songId, sentences, aiConfig)
    var launchedJob: Job? = null
    launchedJob =
      scope.launch {
        try {
          val result =
            ShadowingExplanationService.explainSongFast(
              context = ctx,
              songId = songId,
              title = title,
              artist = artist,
              album = album,
              sentences = sentences,
              prioritySentenceIndex = _state.value.currentIndex,
              config = aiConfig,
              forceRefresh = forceRefresh,
              onBatchReady = { batch ->
                controller?.attachExplanations(batch)
              },
            )
          result
            .onSuccess { map ->
              val currentPracticeIds =
                _state.value.sentences.filter { !it.isPlayOnly }.map { it.id }.toSet()
              val fullyCovered = currentPracticeIds.all { it in map }
              if (fullyCovered) {
                _explainedSongKey.value = keySnapshot
                _backgroundStatusText.value = null
              } else {
                _explanationError.value =
                  "Loaded ${map.size}/${currentPracticeIds.size} meanings — tap to retry missing lines."
                _backgroundStatusText.value = null
              }
              // Kick off silent background preloading of the next N queued songs!
              if (prefetchNextLimit > 0) {
                startBackgroundPrefetch(aiConfig)
              }
            }
            .onFailure { err ->
              _explanationError.value =
                err.message ?: "Couldn't load explanations right now. Tap to retry."
              _backgroundStatusText.value = null
            }
        } finally {
          if (explainJob === launchedJob) {
            _isExplaining.value = false
          }
        }
      }
    explainJob = launchedJob
  }

  /**
   * Session-only Deep Fetch:
   * - Pauses playback immediately and waits until the ENTIRE song finishes loading.
   * - Exposes live progress and supports instant cancellation via [cancelDeepFetch].
   * - Auto-plays from the current sentence once fully loaded.
   */
  fun triggerDeepFetch(
    songId: String,
    title: String,
    artist: String?,
    album: String?,
    aiConfig: AiExplanationConfig,
  ) {
    val ctx = appContext ?: return
    lastAiConfig = aiConfig
    val sentences = _state.value.sentences
    if (sentences.isEmpty() || _nonEnglishReason.value != null || _isDeepFetching.value) return
    if (!_config.value.enableExplanations) {
      _explanationError.value = "Turn on Song Explanations in Settings → Shadowing Practice to use Deep Fetch."
      return
    }

    ensureSessionActive()
    directSpeakJob?.cancel()
    // Pause so the user doesn't race ahead of the full load
    controller?.pause()
    explainJob?.cancel()
    prefetchJob?.cancel()

    deepFetchCancelledByUser = false
    _isExplaining.value = false
    _isDeepFetching.value = true
    _deepFetchProgress.value = "Gathering Wikipedia, YouTube & Genius…"
    _backgroundStatusText.value = "Deep Fetch: preparing…"
    _explanationError.value = null
    _deepFetchNote.value = null
    val resumeIndex = _state.value.currentIndex
    val practiceCount = sentences.count { !it.isPlayOnly }
    val keySnapshot = explainKeyFor(songId, sentences, aiConfig)

    explainJob =
      scope.launch {
        try {
          val result =
            ShadowingExplanationService.deepFetchSong(
              context = ctx,
              songId = songId,
              title = title,
              artist = artist,
              album = album,
              sentences = sentences,
              prioritySentenceIndex = resumeIndex,
              config = aiConfig,
              onProgress = { done, total ->
                val text = if (total > 0) "Deep Fetch $done/$total" else "Deep Fetch…"
                _deepFetchProgress.value = text
                _backgroundStatusText.value = text
              },
              onBatchReady = { batch ->
                controller?.attachExplanations(batch)
              },
            )
          result
            .onSuccess { deep ->
              _deepFetchSources.value = deep.sourcesUsed
              val missingCount = (practiceCount - deep.explanations.size).coerceAtLeast(0)
              _deepFetchNote.value =
                if (missingCount > 0) {
                  listOfNotNull(deep.note, "Fetched ${deep.explanations.size}/$practiceCount lines.").joinToString(" ")
                } else {
                  deep.note
                }
              if (missingCount == 0) {
                _explainedSongKey.value = keySnapshot
              }
              _isDeepFetching.value = false
              _deepFetchProgress.value = ""
              showTransientStatus("Deep Fetch ready (${deep.sourcesUsed.joinToString(" + ")})", 3_000L)
              // Auto-play now that the song is loaded!
              controller?.playFrom(resumeIndex, ShadowingPhase.LISTEN)
              if (prefetchNextLimit > 0) startBackgroundPrefetch(aiConfig)
            }
            .onFailure { err ->
              _isDeepFetching.value = false
              _deepFetchProgress.value = ""
              _backgroundStatusText.value = null
              _explanationError.value =
                err.message ?: "Deep Fetch couldn't finish. Your normal shadowing still works fine."
            }
        } catch (cancel: CancellationException) {
          val userCancelled = deepFetchCancelledByUser
          deepFetchCancelledByUser = false
          _isDeepFetching.value = false
          _deepFetchProgress.value = ""
          if (userCancelled) {
            showTransientStatus("Deep Fetch cancelled", 1_800L)
          }
          throw cancel
        }
      }
  }

  fun cancelDeepFetch() {
    if (!_isDeepFetching.value) return
    deepFetchCancelledByUser = true
    explainJob?.cancel()
    _isDeepFetching.value = false
    _deepFetchProgress.value = ""
    showTransientStatus("Deep Fetch cancelled", 1_800L)
  }

  private fun startBackgroundPrefetch(aiConfig: AiExplanationConfig) {
    val ctx = appContext ?: return
    val db = databaseRef ?: return
    val pc = currentPlayerConnection ?: return
    val limit = prefetchNextLimit.coerceIn(0, 5)
    if (limit <= 0 || !_config.value.enableExplanations) return

    data class QueuedTrack(val id: String, val title: String, val artist: String?, val album: String?, val durationMs: Long?)

    val upcoming =
      runCatching {
        val player = pc.player
        val timeline = player.currentTimeline
        val currentIdx = player.currentMediaItemIndex
        val list = mutableListOf<QueuedTrack>()
        if (timeline.isEmpty || currentIdx == androidx.media3.common.C.INDEX_UNSET) return@runCatching list
        val seenIndices = mutableSetOf(currentIdx)
        val window = Timeline.Window()
        var idx = timeline.getNextWindowIndex(currentIdx, player.repeatMode, player.shuffleModeEnabled)
        while (idx != androidx.media3.common.C.INDEX_UNSET && idx !in seenIndices && idx < timeline.windowCount && list.size < limit) {
          seenIndices.add(idx)
          timeline.getWindow(idx, window)
          val item = window.mediaItem
          val id = item.mediaId
          if (id.isNotBlank() && id != _loadedTrackId.value) {
            val md = item.mediaMetadata
            list.add(
              QueuedTrack(
                id = id,
                title = md.title?.toString().orEmpty().ifBlank { "Next track" },
                artist = md.artist?.toString()?.takeIf { it.isNotBlank() },
                album = md.albumTitle?.toString()?.takeIf { it.isNotBlank() },
                durationMs = window.durationMs.takeIf { it > 0L && it != androidx.media3.common.C.TIME_UNSET },
              ),
            )
          }
          idx = timeline.getNextWindowIndex(idx, player.repeatMode, player.shuffleModeEnabled)
        }
        list
      }.getOrDefault(emptyList())

    if (upcoming.isEmpty()) return
    prefetchJob?.cancel()
    prefetchJob =
      scope.launch(Dispatchers.IO) {
        var readyCount = 0
        upcoming.forEachIndexed { i, track ->
          try {
            _backgroundStatusText.value = "Preloading ${i + 1}/${upcoming.size}: ${track.title}"
            val loaded = loadSyncedLinesForTrack(ctx, db, track.id, track.title, track.artist, track.album, track.durationMs)
            val lines = loaded?.first.orEmpty()
            if (lines.isEmpty()) return@forEachIndexed
            if (!EnglishLyricsDetector.evaluate(lines.map { it.text }).isEnglish) return@forEachIndexed
            val grouped = SentenceGrouper.groupWithStats(lines, _config.value).sentences
            if (grouped.isEmpty()) return@forEachIndexed
            val res =
              ShadowingExplanationService.explainSongFast(
                context = ctx,
                songId = track.id,
                title = track.title,
                artist = track.artist,
                album = track.album,
                sentences = grouped,
                prioritySentenceIndex = 0,
                config = aiConfig,
                forceRefresh = false,
                onBatchReady = {},
              )
            if (res.isSuccess) readyCount++
          } catch (cancel: CancellationException) {
            throw cancel
          } catch (_: Exception) {
            // Silently skip a single track failure without bothering the user
          }
        }
        if (readyCount > 0) {
          showTransientStatus("Next $readyCount song${if (readyCount == 1) "" else "s"} preloaded ✓", 2_800L)
        } else {
          _backgroundStatusText.value = null
        }
      }
  }

  private suspend fun loadSyncedLinesForTrack(
    ctx: Context,
    db: MusicDatabase,
    trackId: String,
    title: String,
    artist: String?,
    album: String?,
    durationMs: Long?,
  ): Pair<List<ShadowingLine>, String>? {
    fun tryMap(text: String?): List<ShadowingLine> {
      if (text.isNullOrBlank() || text == LYRICS_NOT_FOUND) return emptyList()
      return ShadowingLyricsMapper.fromRawOrEntries(
        rawLyrics = text,
        parsedEntries = parseLyrics(text),
        trackDurationMs = durationMs,
        maxLineDurationMs = _config.value.sentenceLengthPreset.maxLineDurationMs,
      )
    }
    val cached = withContext(Dispatchers.IO) { db.lyrics(trackId).firstOrNull()?.lyrics?.trim() }
    val fromCache = tryMap(cached)
    if (fromCache.isNotEmpty() && cached != null) return fromCache to cached

    val found =
      withTimeoutOrNull(12_000L) {
        withContext(Dispatchers.IO) {
          try {
            val ep = EntryPointAccessors.fromApplication(ctx, LyricsHelperEntryPoint::class.java)
            val helper = ep.lyricsHelper()
            val winning = AtomicReference<Pair<String, String>?>(null)
            helper.getAllLyrics(
              mediaId = trackId,
              songTitle = title,
              songArtists = artist.orEmpty(),
              duration = ((durationMs ?: 0L) / 1000L).toInt(),
              album = album,
              cancelPrevious = false,
            ) { res ->
              val trimmed = res.lyrics.trim()
              if (winning.get() == null && tryMap(trimmed).isNotEmpty()) {
                winning.compareAndSet(null, trimmed to res.providerName)
              }
            }
            winning.get()
          } catch (_: Exception) {
            null
          }
        }
      } ?: return null

    db.query { upsert(LyricsEntity(trackId, found.first, found.second)) }
    val mapped = tryMap(found.first)
    return if (mapped.isNotEmpty()) mapped to found.first else null
  }

  /**
   * True only while Shadowing is actively running (never while paused) so a paused session
   * does not report STATE_PLAYING or intercept remote volume keys.
   */
  fun isVolumeSkipActive(): Boolean {
    val st = _state.value
    return sessionActive &&
      st.sentences.isNotEmpty() &&
      st.isRunning &&
      !st.isPaused &&
      _config.value.screenOffVolumeSkip
  }

  fun onVolumeSkipNext() {
    ensureSessionActive()
    directSpeakJob?.cancel()
    controller?.nextAndPlay()
  }

  fun onVolumeSkipPrevious() {
    ensureSessionActive()
    directSpeakJob?.cancel()
    controller?.previousAndPlay()
  }

  fun stopSession(keepPlayerRunning: Boolean = false) {
    sessionActive = false
    pendingAutoPlayNextSong = false
    autoAdvancingToTrackId = null
    lastAutoAdvanceElapsedMs = 0L
    autoAdvanceSkipsAttempted = 0
    deepFetchCancelledByUser = false
    directSpeakJob?.cancel()
    directSpeakJob = null
    explainJob?.cancel()
    prefetchJob?.cancel()
    autoAdvanceLoadJob?.cancel()
    _isExplaining.value = false
    _isDeepFetching.value = false
    _deepFetchProgress.value = ""
    _backgroundStatusText.value = null
    suppressClipPause = keepPlayerRunning
    if (keepPlayerRunning) {
      clipPlayer?.markYieldingToNormalPlayback()
    }
    try {
      controller?.stop()
      clipPlayer?.restorePlaybackSpeed()
      neuralSpeaker?.stop()
    } finally {
      suppressClipPause = false
    }
    notifyVolumeRoutingIfChanged()
  }
}
