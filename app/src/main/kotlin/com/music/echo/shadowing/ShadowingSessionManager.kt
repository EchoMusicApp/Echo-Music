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
import echo.music.iad1tya.shadowing.localtts.LocalOnnxTtsSpeaker
import echo.music.iad1tya.shadowing.localtts.LocalVoiceManager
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
  @Volatile var onVolumeRoutingChanged: (() -> Unit)? = null

  private var voiceManager: LocalVoiceManager? = null
  private var localOnnxSpeaker: LocalOnnxTtsSpeaker? = null
  private var systemTts: AndroidTtsSpeaker? = null
  private var neuralSpeaker: NeuralTtsSpeaker? = null
  private var clipPlayer: EchoMusicClipPlayer? = null
  private var controller: ShadowingController? = null

  private var stateWatcherJob: Job? = null
  private var metadataWatcherJob: Job? = null
  private var explainJob: Job? = null
  private var prefetchJob: Job? = null
  private var autoAdvanceLoadJob: Job? = null
  private var voiceLabelJob: Job? = null
  private var fallbackReasonJob: Job? = null
  private var pendingAutoPlayNextSong: Boolean = false
  private var sessionActive: Boolean = false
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
          val cp = clipPlayer
          val recentlyDriven =
            cp != null &&
              (cp.isDrivingPlayer ||
                (android.os.SystemClock.elapsedRealtime() - cp.lastDriveEndElapsedMs) < 350L)
          if (!recentlyDriven) {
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
        if (sessionActive && !pendingAutoPlayNextSong && loaded != null && newId != loaded) {
          stopSession(keepPlayerRunning = true)
        }
      }
    }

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

  fun ensureVoiceManager(context: Context): LocalVoiceManager {
    val ctx = context.applicationContext
    appContext = ctx
    return voiceManager ?: LocalVoiceManager(ctx).also { voiceManager = it }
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
      fallbackReasonJob = scope.launch { neuralSpeaker!!.lastFallbackReason.collect { _fallbackReason.value = it } }
    }

    val connectionChanged = currentPlayerConnection !== playerConnection
    currentPlayerConnection = playerConnection
    if (clipPlayer == null || connectionChanged) {
      val prevSentences = _state.value.sentences
      val prevIndex = _state.value.currentIndex
      val prevPhase = _state.value.phase
      val wasPaused = _state.value.isPaused

      // CRITICAL FIX: ALWAYS stop & tear down the previous controller before creating a new one!
      // Without this, minimizing/reopening left orphaned ShadowingController loops fighting over
      // ExoPlayer & TTS concurrently (causing double dictations and auto-restarts on pause).
      stateWatcherJob?.cancel()
      controller?.stop()
      clipPlayer?.restorePlaybackSpeed()
      neuralSpeaker?.stop()

      val newClipPlayer =
        EchoMusicClipPlayer(
          playerConnection = playerConnection,
          isRestricted = { isRestrictedProvider() },
          fadeProvider = { _config.value.fadeInMs to _config.value.fadeOutMs },
          suppressPauseProvider = { suppressClipPause },
        )
      clipPlayer = newClipPlayer

      // Re-attach yield listener so pressing normal Play or switching songs yields immediately
      runCatching { attachedListenerPlayer?.removeListener(normalPlaybackYieldListener) }
      attachedListenerPlayer = playerConnection.player
      runCatching { playerConnection.player.addListener(normalPlaybackYieldListener) }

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
            onVolumeRoutingChanged?.invoke()
          }
        }
      if (prevSentences.isNotEmpty() && connectionChanged) {
        newController.setLines(prevSentences.flatMap { it.lines }, startIndex = prevIndex)
        if (wasPaused && prevPhase != ShadowingPhase.IDLE) {
          // Never auto-start when rebinding a paused session!
          newController.pause()
        }
      }

      // Watch for next track when Shadowing auto-advances in the background
      metadataWatcherJob?.cancel()
      metadataWatcherJob =
        scope.launch {
          var lastSeenId: String? = playerConnection.mediaMetadata.value?.id
          playerConnection.mediaMetadata.collect { meta ->
            val newId = meta?.id
            if (sessionActive && pendingAutoPlayNextSong && newId != null && newId != lastSeenId) {
              lastSeenId = newId
              pendingAutoPlayNextSong = false
              autoAdvanceLoadAndPlay(meta.id, meta.title, meta.artists.joinToString(", ") { it.name }, meta.album?.title, meta.duration)
            } else {
              lastSeenId = newId
            }
          }
        }
    }
  }

  private fun handleTrackCompleted() {
    val pc = currentPlayerConnection ?: return
    if (!sessionActive || !_config.value.autoAdvanceToNextSong) return
    val nextIdx = pc.player.currentMediaItemIndex + 1
    if (nextIdx >= 0 && nextIdx < pc.player.currentTimeline.windowCount) {
      pendingAutoPlayNextSong = true
      _backgroundStatusText.value = "Moving to next song…"
      pc.seekToNext()
    } else {
      pendingAutoPlayNextSong = false
      _backgroundStatusText.value = "Queue finished"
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
        val ctx = appContext ?: return@launch
        val db = databaseRef ?: return@launch
        _backgroundStatusText.value = "Loading next: $title"
        _isFetchingLyrics.value = true
        val lines =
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
        if (lines.isEmpty()) {
          _backgroundStatusText.value = "No synced lyrics for next song"
          markMissingLyrics(trackId, null)
          return@launch
        }
        applyLines(trackId, null, lines, 0L)
        if (_nonEnglishReason.value == null && _state.value.sentences.isNotEmpty()) {
          _backgroundStatusText.value = null
          controller?.playFrom(0, ShadowingPhase.LISTEN)
          if (_config.value.enableExplanations) {
            triggerFastExplain(trackId, title, artist, album, lastAiConfig)
          }
        } else {
          // Non-English song in queue — keep advancing or stop cleanly with notice
          _backgroundStatusText.value = "Skipped non-English track: $title"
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

  fun updateBackgroundPrefs(prefetchLimit: Int, showOverlay: Boolean, aiConfig: AiExplanationConfig) {
    prefetchNextLimit = prefetchLimit.coerceIn(0, 5)
    _showStatusOverlayEnabled.value = showOverlay
    lastAiConfig = aiConfig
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
      _isExplaining.value = false
      _isDeepFetching.value = false
      _deepFetchProgress.value = ""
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
      // Session-only Deep Fetch resets automatically when moving to a new song!
      explainJob?.cancel()
      _isExplaining.value = false
      _isDeepFetching.value = false
      _deepFetchProgress.value = ""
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
    _deepFetchNote.value = null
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
            _backgroundStatusText.value = null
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
        _isExplaining.value = false
      }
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

    // Pause so the user doesn't race ahead of the full load
    controller?.pause()
    explainJob?.cancel()
    prefetchJob?.cancel()

    _isExplaining.value = false
    _isDeepFetching.value = true
    _deepFetchProgress.value = "Gathering Wikipedia, YouTube & Genius…"
    _backgroundStatusText.value = "Deep Fetch: preparing…"
    _explanationError.value = null
    _deepFetchNote.value = null
    val resumeIndex = _state.value.currentIndex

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
              _deepFetchNote.value = deep.note
              _explainedSongKey.value = "$songId|${aiConfig.level.name}|${sentences.size}"
              _isDeepFetching.value = false
              _deepFetchProgress.value = ""
              _backgroundStatusText.value = "Deep Fetch ready (${deep.sourcesUsed.joinToString(" + ")})"
              // Auto-play now that the WHOLE song is fully loaded!
              controller?.playFrom(resumeIndex, ShadowingPhase.LISTEN)
              if (prefetchNextLimit > 0) startBackgroundPrefetch(aiConfig)
              delay(3_000L)
              if (_backgroundStatusText.value?.startsWith("Deep Fetch ready") == true) {
                _backgroundStatusText.value = null
              }
            }
            .onFailure { err ->
              _isDeepFetching.value = false
              _deepFetchProgress.value = ""
              _backgroundStatusText.value = null
              _explanationError.value =
                err.message ?: "Deep Fetch couldn't finish. Your normal shadowing still works fine."
            }
        } catch (cancel: CancellationException) {
          _isDeepFetching.value = false
          _deepFetchProgress.value = ""
          _backgroundStatusText.value = "Deep Fetch cancelled"
          delay(1_800L)
          if (_backgroundStatusText.value == "Deep Fetch cancelled") {
            _backgroundStatusText.value = null
          }
          throw cancel
        }
      }
  }

  fun cancelDeepFetch() {
    if (!_isDeepFetching.value) return
    explainJob?.cancel()
    _isDeepFetching.value = false
    _deepFetchProgress.value = ""
    _backgroundStatusText.value = "Deep Fetch cancelled"
    scope.launch {
      delay(1_800L)
      if (_backgroundStatusText.value == "Deep Fetch cancelled") {
        _backgroundStatusText.value = null
      }
    }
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
        val timeline = pc.player.currentTimeline
        val startIdx = pc.player.currentMediaItemIndex + 1
        val list = mutableListOf<QueuedTrack>()
        var idx = startIdx
        val window = Timeline.Window()
        while (idx >= 0 && idx < timeline.windowCount && list.size < limit) {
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
          idx++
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
            val lines = loadSyncedLinesForTrack(ctx, db, track.id, track.title, track.artist, track.album, track.durationMs)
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
        _backgroundStatusText.value =
          if (readyCount > 0) "Next $readyCount song${if (readyCount == 1) "" else "s"} preloaded ✓" else null
        if (readyCount > 0) {
          delay(2_800L)
          if (_backgroundStatusText.value?.contains("preloaded") == true) {
            _backgroundStatusText.value = null
          }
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
  ): List<ShadowingLine> {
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
    if (fromCache.isNotEmpty()) return fromCache

    val found =
      withTimeoutOrNull(12_000L) {
        withContext(Dispatchers.IO) {
          try {
            val ep = EntryPointAccessors.fromApplication(ctx, LyricsHelperEntryPoint::class.java)
            val helper = ep.lyricsHelper()
            var winning: Pair<String, String>? = null
            helper.getAllLyrics(trackId, title, artist.orEmpty(), ((durationMs ?: 0L) / 1000L).toInt(), album) { res ->
              if (winning == null && tryMap(res.lyrics.trim()).isNotEmpty()) {
                winning = res.lyrics.trim() to res.providerName
              }
            }
            winning
          } catch (_: Exception) {
            null
          }
        }
      } ?: return emptyList()

    db.query { upsert(LyricsEntity(trackId, found.first, found.second)) }
    return tryMap(found.first)
  }

  fun isVolumeSkipActive(): Boolean {
    val st = _state.value
    return sessionActive &&
      st.sentences.isNotEmpty() &&
      (st.isRunning || st.isPaused) &&
      _config.value.screenOffVolumeSkip
  }

  fun onVolumeSkipNext() {
    controller?.nextAndPlay()
  }

  fun onVolumeSkipPrevious() {
    controller?.previousAndPlay()
  }

  fun stopSession(keepPlayerRunning: Boolean = false) {
    sessionActive = false
    pendingAutoPlayNextSong = false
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
    onVolumeRoutingChanged?.invoke()
  }
}
