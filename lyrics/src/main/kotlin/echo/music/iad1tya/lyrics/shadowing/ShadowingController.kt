package echo.music.iad1tya.lyrics.shadowing

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coroutine state machine driving Echo Music's 4-step Shadowing Practice loop:
 *
 *   1. LISTEN         — original sung sentence (configurable speed, default 1.0x)
 *   2. UNDERSTAND     — clear normal English via neural/system TTS + optional spoken meaning
 *   3. SPEAK          — optional silent countdown to repeat aloud (OFF by default)
 *   4. REPLAY_SLOW    — first replay, slightly slower (default 0.85x, toggleable)
 *      REPLAY_NORMAL  — second replay, original speed (default 1.0x, toggleable)
 */
class ShadowingController(
  private val scope: CoroutineScope,
  private val clipPlayer: AudioClipPlayer,
  private val speaker: SpeechSpeaker,
  initialConfig: ShadowingConfig = ShadowingConfig(),
) {
  private val _state = MutableStateFlow(ShadowingState())
  val state: StateFlow<ShadowingState> = _state.asStateFlow()

  private val _config = MutableStateFlow(initialConfig)
  val config: StateFlow<ShadowingConfig> = _config.asStateFlow()

  private var rawLines: List<ShadowingLine> = emptyList()
  private var explanationsBySentenceId: Map<Int, SentenceExplanation> = emptyMap()
  private var activeJob: Job? = null

  fun setLines(lines: List<ShadowingLine>, startIndex: Int = 0) {
    stopInternal(resetPhase = true)
    rawLines = lines
    explanationsBySentenceId = emptyMap()
    val grouped = SentenceGrouper.groupWithStats(rawLines, _config.value)
    val sentences = grouped.sentences
    val safeIndex = if (sentences.isEmpty()) 0 else startIndex.coerceIn(0, sentences.lastIndex)
    _state.value =
      ShadowingState(
        sentences = sentences,
        skippedDuplicatesCount = grouped.skippedDuplicatesCount,
        skippedVocalizationsCount = grouped.skippedVocalizationsCount,
        currentIndex = safeIndex,
        phase = ShadowingPhase.IDLE,
      )
  }

  fun attachExplanations(explanations: Map<Int, SentenceExplanation>) {
    explanationsBySentenceId = explanationsBySentenceId + explanations
    _state.update { current ->
      current.copy(
        sentences =
          current.sentences.map { sentence ->
            val exp = explanations[sentence.id]
            if (exp != null) sentence.copy(explanation = exp) else sentence
          },
      )
    }
  }

  fun selectSentenceForPosition(playbackPositionMs: Long) {
    val sentences = _state.value.sentences
    if (sentences.isEmpty() || _state.value.isRunning) return
    val offsetPos = playbackPositionMs + _config.value.timingOffsetMs
    val idx = sentences.indexOfLast { it.startMs <= offsetPos }.takeIf { it >= 0 } ?: 0
    _state.update { it.copy(currentIndex = idx) }
  }

  fun updateConfig(transform: (ShadowingConfig) -> ShadowingConfig) {
    val previous = _config.value
    val updated = transform(previous)
    _config.value = updated

    val needsRegroup =
      previous.groupSentences != updated.groupSentences ||
        previous.sentenceLengthPreset != updated.sentenceLengthPreset ||
        previous.skipVocalizations != updated.skipVocalizations ||
        previous.skipRepeatedLines != updated.skipRepeatedLines ||
        previous.expandContractionsForTts != updated.expandContractionsForTts ||
        previous.maxLinesPerSentence != updated.maxLinesPerSentence ||
        previous.maxWordsPerSentence != updated.maxWordsPerSentence ||
        previous.maxSentenceDurationMs != updated.maxSentenceDurationMs ||
        previous.maxSentenceGapMs != updated.maxSentenceGapMs

    if (needsRegroup && rawLines.isNotEmpty()) {
      val anchorStartMs = _state.value.currentSentence?.startMs ?: 0L
      val structureChanged =
        previous.groupSentences != updated.groupSentences ||
          previous.sentenceLengthPreset != updated.sentenceLengthPreset ||
          previous.skipVocalizations != updated.skipVocalizations ||
          previous.skipRepeatedLines != updated.skipRepeatedLines
      val grouped = SentenceGrouper.groupWithStats(rawLines, updated)
      val regrouped =
        grouped.sentences.map { s ->
          val exp = explanationsBySentenceId[s.id]
          if (exp != null && !structureChanged) s.copy(explanation = exp) else s
        }
      if (structureChanged) {
        explanationsBySentenceId = emptyMap()
      }
      val newIndex =
        regrouped.indexOfFirst { it.endMs > anchorStartMs }.takeIf { it >= 0 }
          ?: regrouped.lastIndex.coerceAtLeast(0)

      _state.update {
        it.copy(
          sentences = regrouped,
          skippedDuplicatesCount = grouped.skippedDuplicatesCount,
          skippedVocalizationsCount = grouped.skippedVocalizationsCount,
          currentIndex = newIndex,
          errorMessage = null,
        )
      }
    }
  }

  fun togglePlayPause() {
    val current = _state.value
    if (current.sentences.isEmpty()) return

    if (current.isRunning && !current.isPaused) {
      pause()
    } else if (current.isPaused) {
      resume()
    } else {
      val startAt = if (current.phase == ShadowingPhase.COMPLETED) 0 else current.currentIndex
      playFrom(startAt, ShadowingPhase.LISTEN)
    }
  }

  fun playFrom(index: Int, startPhase: ShadowingPhase = ShadowingPhase.LISTEN) {
    val sentences = _state.value.sentences
    if (sentences.isEmpty()) return

    val safeIndex = index.coerceIn(0, sentences.lastIndex)
    val safePhase =
      when (startPhase) {
        ShadowingPhase.IDLE, ShadowingPhase.COMPLETED -> ShadowingPhase.LISTEN
        else -> startPhase
      }

    stopInternal(resetPhase = false)
    _state.update {
      it.copy(
        currentIndex = safeIndex,
        phase = safePhase,
        isRunning = true,
        isPaused = false,
        clipProgress = 0f,
        speakPauseRemainingMs = 0L,
        errorMessage = null,
      )
    }

    activeJob = scope.launch { runLoop(startIndex = safeIndex, initialPhase = safePhase) }
  }

  fun pause() {
    if (!_state.value.isRunning) return
    activeJob?.cancel()
    activeJob = null
    clipPlayer.pause()
    speaker.stop()
    _state.update {
      it.copy(
        isRunning = false,
        isPaused = true,
        speakPauseRemainingMs = 0L,
      )
    }
  }

  fun resume() {
    val current = _state.value
    if (current.sentences.isEmpty()) return
    val resumePhase =
      when (current.phase) {
        ShadowingPhase.IDLE, ShadowingPhase.COMPLETED -> ShadowingPhase.LISTEN
        else -> current.phase
      }
    playFrom(current.currentIndex, resumePhase)
  }

  fun stop() {
    stopInternal(resetPhase = true)
  }

  fun next() {
    val current = _state.value
    if (current.sentences.isEmpty()) return
    val nextIndex = (current.currentIndex + 1).coerceAtMost(current.sentences.lastIndex)
    if (current.isRunning) {
      playFrom(nextIndex, ShadowingPhase.LISTEN)
    } else {
      _state.update {
        it.copy(
          currentIndex = nextIndex,
          phase = ShadowingPhase.IDLE,
          isPaused = false,
          clipProgress = 0f,
          speakPauseRemainingMs = 0L,
          errorMessage = null,
        )
      }
    }
  }

  fun previous() {
    val current = _state.value
    if (current.sentences.isEmpty()) return
    val prevIndex = (current.currentIndex - 1).coerceAtLeast(0)
    if (current.isRunning) {
      playFrom(prevIndex, ShadowingPhase.LISTEN)
    } else {
      _state.update {
        it.copy(
          currentIndex = prevIndex,
          phase = ShadowingPhase.IDLE,
          isPaused = false,
          clipProgress = 0f,
          speakPauseRemainingMs = 0L,
          errorMessage = null,
        )
      }
    }
  }

  fun replayCurrent() {
    if (_state.value.sentences.isEmpty()) return
    playFrom(_state.value.currentIndex, ShadowingPhase.LISTEN)
  }

  fun clearError() {
    _state.update { it.copy(errorMessage = null) }
  }

  private fun stopInternal(resetPhase: Boolean) {
    activeJob?.cancel()
    activeJob = null
    clipPlayer.pause()
    speaker.stop()
    _state.update {
      it.copy(
        phase = if (resetPhase) ShadowingPhase.IDLE else it.phase,
        isRunning = false,
        isPaused = false,
        clipProgress = 0f,
        speakPauseRemainingMs = 0L,
      )
    }
  }

  private suspend fun runLoop(startIndex: Int, initialPhase: ShadowingPhase) {
    var index = startIndex
    var nextPhase = initialPhase

    try {
      while (true) {
        val snapshot = _state.value
        val sentence = snapshot.sentences.getOrNull(index) ?: break
        val cfg = _config.value

        // Echo Music convention: LyricsUtils checks `pos + lyricsOffset >= entry.time`
        // so audio position = entry.time - lyricsOffset.
        val offsetStartMs = (sentence.startMs - cfg.timingOffsetMs).coerceAtLeast(0L)
        val offsetEndMs = (sentence.endMs - cfg.timingOffsetMs).coerceAtLeast(offsetStartMs + 500L)

        // Step 1: Listen
        if (nextPhase == ShadowingPhase.LISTEN) {
          _state.update {
            it.copy(
              currentIndex = index,
              phase = ShadowingPhase.LISTEN,
              clipProgress = 0f,
              speakPauseRemainingMs = 0L,
            )
          }
          clipPlayer.playClip(offsetStartMs, offsetEndMs, cfg.listenSpeed) { progress ->
            _state.update { it.copy(clipProgress = progress.coerceIn(0f, 1f)) }
          }
          delay(cfg.preSpeakGapMs.coerceAtLeast(0L))
          nextPhase = ShadowingPhase.UNDERSTAND
        }

        // Step 2: Understand (clear normal English + optional spoken meaning explanation)
        if (nextPhase == ShadowingPhase.UNDERSTAND) {
          val latestSentence = _state.value.sentences.getOrNull(index) ?: sentence
          val clearEnglish =
            (if (cfg.enableExplanations) latestSentence.explanation?.standardEnglish else null)
              ?.takeIf { it.isNotBlank() }
              ?: if (cfg.expandContractionsForTts) latestSentence.spokenText else latestSentence.sungText
          val explanationSpeech =
            if (cfg.enableExplanations && cfg.speakExplanationInUnderstand) {
              latestSentence.explanation?.meaning?.takeIf { it.isNotBlank() }
            } else {
              null
            }

          _state.update {
            it.copy(
              currentIndex = index,
              phase = ShadowingPhase.UNDERSTAND,
              clipProgress = 0f,
              speakPauseRemainingMs = 0L,
            )
          }

          if (clearEnglish.isNotBlank()) {
            speaker.speak(clearEnglish, cfg.ttsRate, cfg.selectedVoiceName)
          }
          if (!explanationSpeech.isNullOrBlank()) {
            delay(280L)
            speaker.speak("Meaning: $explanationSpeech", cfg.ttsRate, cfg.selectedVoiceName)
          }

          nextPhase =
            when {
              cfg.enableSpeakStep && cfg.speakPauseMs > 0L -> ShadowingPhase.SPEAK
              cfg.enableSlowReplay -> {
                delay(cfg.postSpeakGapMs.coerceAtLeast(0L))
                ShadowingPhase.REPLAY_SLOW
              }
              cfg.enableNormalReplay -> {
                delay(cfg.postSpeakGapMs.coerceAtLeast(0L))
                ShadowingPhase.REPLAY_NORMAL
              }
              else -> ShadowingPhase.COMPLETED
            }
        }

        // Step 3: Speak (optional shadowing pause, OFF by default)
        if (nextPhase == ShadowingPhase.SPEAK) {
          val totalPauseMs = cfg.speakPauseMs.coerceAtLeast(0L)
          if (cfg.enableSpeakStep && totalPauseMs > 0L) {
            _state.update {
              it.copy(
                currentIndex = index,
                phase = ShadowingPhase.SPEAK,
                clipProgress = 0f,
                speakPauseRemainingMs = totalPauseMs,
              )
            }
            runCountdown(totalPauseMs)
          }
          nextPhase =
            when {
              cfg.enableSlowReplay -> ShadowingPhase.REPLAY_SLOW
              cfg.enableNormalReplay -> ShadowingPhase.REPLAY_NORMAL
              else -> ShadowingPhase.COMPLETED
            }
        }

        // Step 4a: Replay #1 — slightly slower
        if (nextPhase == ShadowingPhase.REPLAY_SLOW) {
          if (cfg.enableSlowReplay) {
            _state.update {
              it.copy(
                currentIndex = index,
                phase = ShadowingPhase.REPLAY_SLOW,
                clipProgress = 0f,
                speakPauseRemainingMs = 0L,
              )
            }
            clipPlayer.playClip(offsetStartMs, offsetEndMs, cfg.slowReplaySpeed) { progress ->
              _state.update { it.copy(clipProgress = progress.coerceIn(0f, 1f)) }
            }
            if (cfg.enableNormalReplay) {
              delay(320L)
            }
          }
          nextPhase = if (cfg.enableNormalReplay) ShadowingPhase.REPLAY_NORMAL else ShadowingPhase.COMPLETED
        }

        // Step 4b: Replay #2 — original speed
        if (nextPhase == ShadowingPhase.REPLAY_NORMAL) {
          if (cfg.enableNormalReplay) {
            _state.update {
              it.copy(
                currentIndex = index,
                phase = ShadowingPhase.REPLAY_NORMAL,
                clipProgress = 0f,
                speakPauseRemainingMs = 0L,
              )
            }
            clipPlayer.playClip(offsetStartMs, offsetEndMs, cfg.normalReplaySpeed) { progress ->
              _state.update { it.copy(clipProgress = progress.coerceIn(0f, 1f)) }
            }
            delay(220L)
          }
        }

        val latestCfg = _config.value
        val latestSentences = _state.value.sentences
        if (latestCfg.loopCurrentSentence) {
          nextPhase = ShadowingPhase.LISTEN
          continue
        }

        if (!latestCfg.autoAdvance) {
          _state.update {
            it.copy(
              isRunning = false,
              isPaused = false,
              phase = ShadowingPhase.IDLE,
              clipProgress = 1f,
            )
          }
          return
        }

        if (index < latestSentences.lastIndex) {
          index += 1
          nextPhase = ShadowingPhase.LISTEN
        } else {
          _state.update {
            it.copy(
              currentIndex = index,
              phase = ShadowingPhase.COMPLETED,
              isRunning = false,
              isPaused = false,
              clipProgress = 1f,
              speakPauseRemainingMs = 0L,
            )
          }
          return
        }
      }
    } catch (cancel: CancellationException) {
      throw cancel
    } catch (err: Exception) {
      clipPlayer.pause()
      speaker.stop()
      _state.update {
        it.copy(
          isRunning = false,
          isPaused = true,
          speakPauseRemainingMs = 0L,
          errorMessage = err.message ?: "Shadowing playback error",
        )
      }
    }
  }

  private suspend fun runCountdown(totalMs: Long) {
    var remaining = totalMs
    val tickMs = 100L
    while (remaining > 0L) {
      val step = minOf(tickMs, remaining)
      _state.update {
        it.copy(
          speakPauseRemainingMs = remaining,
          clipProgress = ((totalMs - remaining).toFloat() / totalMs.toFloat()).coerceIn(0f, 1f),
        )
      }
      delay(step)
      remaining -= step
    }
    _state.update { it.copy(speakPauseRemainingMs = 0L, clipProgress = 1f) }
  }
}
