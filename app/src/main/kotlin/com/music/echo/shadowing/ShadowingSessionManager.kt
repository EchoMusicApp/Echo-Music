package echo.music.iad1tya.shadowing

import android.content.Context
import echo.music.iad1tya.lyrics.shadowing.AudioClipPlayer
import echo.music.iad1tya.lyrics.shadowing.EnglishLyricsDetector
import echo.music.iad1tya.lyrics.shadowing.ExplanationLevel
import echo.music.iad1tya.lyrics.shadowing.ShadowingConfig
import echo.music.iad1tya.lyrics.shadowing.ShadowingController
import echo.music.iad1tya.lyrics.shadowing.ShadowingLine
import echo.music.iad1tya.lyrics.shadowing.ShadowingPhase
import echo.music.iad1tya.lyrics.shadowing.ShadowingState
import echo.music.iad1tya.playback.PlayerConnection
import echo.music.iad1tya.shadowing.localtts.LocalOnnxTtsSpeaker
import echo.music.iad1tya.shadowing.localtts.LocalVoiceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Process-level Shadowing session owner so minimizing the app, turning off the screen, or opening
 * Settings NEVER destroys, resets, or stops the active Shadowing loop.
 *
 * Also bridges screen-off rapid Volume Up / Volume Down double-taps from [MusicService]'s
 * `ScreenOffVolumeKeyController` directly to next / previous lyric sentence navigation.
 */
object ShadowingSessionManager {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  @Volatile private var appContext: Context? = null
  @Volatile private var currentPlayerConnection: PlayerConnection? = null
  @Volatile private var isRestrictedProvider: () -> Boolean = { false }
  @Volatile private var ttsSettingsProvider: () -> NeuralTtsSettings = { NeuralTtsSettings() }
  @Volatile var onVolumeRoutingChanged: (() -> Unit)? = null

  private var voiceManager: LocalVoiceManager? = null
  private var localOnnxSpeaker: LocalOnnxTtsSpeaker? = null
  private var systemTts: AndroidTtsSpeaker? = null
  private var neuralSpeaker: NeuralTtsSpeaker? = null
  private var clipPlayer: EchoMusicClipPlayer? = null
  private var controller: ShadowingController? = null
  private var stateWatcherJob: Job? = null
  private var explainJob: Job? = null

  private val _state = MutableStateFlow(ShadowingState())
  val state: StateFlow<ShadowingState> = _state.asStateFlow()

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

  fun ensureVoiceManager(context: Context): LocalVoiceManager {
    val ctx = context.applicationContext
    appContext = ctx
    return voiceManager ?: LocalVoiceManager(ctx).also { voiceManager = it }
  }

  fun attach(
    context: Context,
    playerConnection: PlayerConnection,
    isRestricted: () -> Boolean,
    settingsProvider: () -> NeuralTtsSettings,
  ) {
    val ctx = context.applicationContext
    appContext = ctx
    isRestrictedProvider = isRestricted
    ttsSettingsProvider = settingsProvider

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
      scope.launch {
        neuralSpeaker!!.activeVoiceLabel.collect { _activeVoiceLabel.value = it }
      }
      scope.launch {
        neuralSpeaker!!.lastFallbackReason.collect { _fallbackReason.value = it }
      }
    }

    // Rebind clip player if PlayerConnection instance changed after process/activity rebind
    val connectionChanged = currentPlayerConnection !== playerConnection
    currentPlayerConnection = playerConnection
    if (clipPlayer == null || connectionChanged) {
      val prevSentences = _state.value.sentences
      val prevIndex = _state.value.currentIndex
      val newClipPlayer =
        EchoMusicClipPlayer(
          playerConnection = playerConnection,
          isRestricted = { isRestrictedProvider() },
        )
      clipPlayer = newClipPlayer
      val newController =
        ShadowingController(
          scope = scope,
          clipPlayer = newClipPlayer,
          speaker = neuralSpeaker!!,
          initialConfig = _config.value,
          onAwaitExplanation = { sentenceId -> awaitExplanationBriefly(sentenceId) },
        )
      controller = newController
      stateWatcherJob?.cancel()
      stateWatcherJob =
        scope.launch {
          newController.state.collect { st ->
            _state.value = st
            onVolumeRoutingChanged?.invoke()
          }
        }
      if (prevSentences.isNotEmpty() && connectionChanged) {
        newController.setLines(prevSentences.flatMap { it.lines }, startIndex = prevIndex)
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

  fun hasLoadedLinesFor(trackId: String): Boolean =
    _loadedTrackId.value == trackId && _state.value.sentences.isNotEmpty()

  fun setFetchingLyrics(value: Boolean) {
    _isFetchingLyrics.value = value
  }

  fun setProviderName(name: String) {
    _providerName.value = name
  }

  fun applyLines(
    trackId: String,
    lyricsHash: Int?,
    lines: List<ShadowingLine>,
    playbackPositionMs: Long,
  ) {
    val langCheck = EnglishLyricsDetector.evaluate(lines.map { it.text })
    if (!langCheck.isEnglish) {
      explainJob?.cancel()
      _loadedTrackId.value = trackId
      _loadedLyricsHash.value = lyricsHash
      _nonEnglishReason.value = langCheck.reason
      _deepFetchSources.value = emptyList()
      _deepFetchNote.value = null
      _explanationError.value = null
      controller?.stop()
      controller?.setLines(emptyList())
      return
    }

    _nonEnglishReason.value = null
    if (_loadedTrackId.value != trackId) {
      explainJob?.cancel()
      _explainedSongKey.value = null
      _deepFetchSources.value = emptyList()
      _deepFetchNote.value = null
      _explanationError.value = null
    }
    _loadedTrackId.value = trackId
    _loadedLyricsHash.value = lyricsHash
    controller?.setLines(lines)
    controller?.selectSentenceForPosition(playbackPositionMs)
  }

  fun markMissingLyrics(trackId: String, lyricsHash: Int?) {
    // Only clear if we don't ALREADY hold valid lines for this exact track!
    if (hasLoadedLinesFor(trackId)) return
    _loadedTrackId.value = trackId
    _loadedLyricsHash.value = lyricsHash
    _nonEnglishReason.value = null
    controller?.setLines(emptyList())
  }

  fun updateConfig(transform: (ShadowingConfig) -> ShadowingConfig) {
    val updated = transform(_config.value)
    _config.value = updated
    controller?.updateConfig { updated }
    onVolumeRoutingChanged?.invoke()
  }

  fun togglePlayPause() = controller?.togglePlayPause()

  fun playFrom(index: Int, startPhase: ShadowingPhase = ShadowingPhase.LISTEN) {
    controller?.playFrom(index, startPhase)
  }

  fun jumpToPhase(phase: ShadowingPhase) {
    controller?.jumpToPhase(phase)
  }

  fun speakTextDirectly(text: String) {
    val clean = text.trim()
    if (clean.isEmpty()) return
    val spk = neuralSpeaker ?: return
    val rate = _config.value.ttsRate
    val voice = _config.value.selectedVoiceName
    scope.launch {
      try {
        clipPlayer?.pause()
        spk.speak(clean, rate, voice)
      } catch (_: Exception) {}
    }
  }

  fun clearError() {
    controller?.clearError()
    _explanationError.value = null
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
    val sentences = _state.value.sentences
    if (!_config.value.enableExplanations || sentences.isEmpty() || _nonEnglishReason.value != null) return
    if (_isExplaining.value || _isDeepFetching.value) return

    explainJob?.cancel()
    _isExplaining.value = true
    _explanationError.value = null
    explainJob =
      scope.launch {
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
          .onSuccess {
            _explainedSongKey.value = "$songId|${aiConfig.level.name}|${sentences.size}"
          }
          .onFailure { err ->
            _explanationError.value =
              err.message ?: "Couldn't load explanations right now. Tap to retry."
          }
        _isExplaining.value = false
      }
  }

  fun triggerDeepFetch(
    songId: String,
    title: String,
    artist: String?,
    album: String?,
    aiConfig: AiExplanationConfig,
  ) {
    val ctx = appContext ?: return
    val sentences = _state.value.sentences
    if (sentences.isEmpty() || _nonEnglishReason.value != null || _isDeepFetching.value) return

    explainJob?.cancel()
    _isExplaining.value = false
    _isDeepFetching.value = true
    _explanationError.value = null
    _deepFetchNote.value = null
    explainJob =
      scope.launch {
        val result =
          ShadowingExplanationService.deepFetchSong(
            context = ctx,
            songId = songId,
            title = title,
            artist = artist,
            album = album,
            sentences = sentences,
            prioritySentenceIndex = _state.value.currentIndex,
            config = aiConfig,
            onBatchReady = { batch ->
              controller?.attachExplanations(batch)
            },
          )
        result
          .onSuccess { deep ->
            _deepFetchSources.value = deep.sourcesUsed
            _deepFetchNote.value = deep.note
            _explainedSongKey.value = "$songId|${aiConfig.level.name}|${sentences.size}"
          }
          .onFailure { err ->
            _explanationError.value =
              err.message ?: "Deep Fetch couldn't finish. Your normal shadowing still works fine."
          }
        _isDeepFetching.value = false
      }
  }

  fun isVolumeSkipActive(): Boolean {
    val st = _state.value
    return st.sentences.isNotEmpty() &&
      (st.isRunning || st.isPaused) &&
      _config.value.screenOffVolumeSkip
  }

  fun onVolumeSkipNext() {
    controller?.nextAndPlay()
  }

  fun onVolumeSkipPrevious() {
    controller?.previousAndPlay()
  }

  fun stopSession() {
    explainJob?.cancel()
    _isExplaining.value = false
    _isDeepFetching.value = false
    controller?.stop()
    clipPlayer?.restorePlaybackSpeed()
    neuralSpeaker?.stop()
    onVolumeRoutingChanged?.invoke()
  }
}
