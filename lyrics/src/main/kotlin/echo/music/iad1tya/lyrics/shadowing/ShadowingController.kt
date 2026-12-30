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
 * Coroutine state machine driving Echo Music's Shadowing Mode:
 *
 *   PLAY_ORIGINAL -> SPEAK_NORMAL -> (optional) SHADOW_PAUSE -> REPLAY_ORIGINAL
 *       -> repeat current sentence (if loopCurrentSentence) OR advance to next sentence.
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
  private var activeJob: Job? = null

  fun setLines(lines: List<ShadowingLine>, startIndex: Int = 0) {
    stopInternal(resetPhase = true)
    rawLines = lines
    val sentences = SentenceGrouper.group(rawLines, _config.value)
    val safeIndex = if (sentences.isEmpty()) 0 else startIndex.coerceIn(0, sentences.lastIndex)
    _state.value =
      ShadowingState(
        sentences = sentences,
        currentIndex = safeIndex,
        phase = ShadowingPhase.IDLE,
      )
  }

  /**
   * Jumps selection (without auto-starting) to the sentence containing [playbackPositionMs],
   * useful when opening Shadowing Mode mid-song.
   */
  fun selectSentenceForPosition(playbackPositionMs: Long) {
    val sentences = _state.value.sentences
    if (sentences.isEmpty() || _state.value.isRunning) return
    val offsetPos = playbackPositionMs + _config.value.timingOffsetMs
    val idx =
      sentences.indexOfLast { it.startMs <= offsetPos }.takeIf { it >= 0 } ?: 0
    _state.update { it.copy(currentIndex = idx) }
  }

  fun updateConfig(transform: (ShadowingConfig) -> ShadowingConfig) {
    val previous = _config.value
    val updated = transform(previous)
    _config.value = updated

    val needsRegroup =
      previous.groupSentences != updated.groupSentences ||
        previous.expandContractionsForTts != updated.expandContractionsForTts ||
        previous.maxLinesPerSentence != updated.maxLinesPerSentence ||
        previous.maxSentenceDurationMs != updated.maxSentenceDurationMs ||
        previous.maxSentenceGapMs != updated.maxSentenceGapMs

    if (needsRegroup && rawLines.isNotEmpty()) {
      val anchorStartMs = _state.value.currentSentence?.startMs ?: 0L
      val regrouped = SentenceGrouper.group(rawLines, updated)
      val newIndex =
        regrouped.indexOfFirst { it.endMs > anchorStartMs }.takeIf { it >= 0 }
          ?: regrouped.lastIndex.coerceAtLeast(0)

      _state.update {
        it.copy(
          sentences = regrouped,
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
      playFrom(startAt, ShadowingPhase.PLAY_ORIGINAL)
    }
  }

  fun playFrom(index: Int, startPhase: ShadowingPhase = ShadowingPhase.PLAY_ORIGINAL) {
    val sentences = _state.value.sentences
    if (sentences.isEmpty()) return

    val safeIndex = index.coerceIn(0, sentences.lastIndex)
    val safePhase =
      when (startPhase) {
        ShadowingPhase.IDLE, ShadowingPhase.COMPLETED -> ShadowingPhase.PLAY_ORIGINAL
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
        shadowPauseRemainingMs = 0L,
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
        shadowPauseRemainingMs = 0L,
      )
    }
  }

  fun resume() {
    val current = _state.value
    if (current.sentences.isEmpty()) return
    val resumePhase =
      when (current.phase) {
        ShadowingPhase.IDLE, ShadowingPhase.COMPLETED -> ShadowingPhase.PLAY_ORIGINAL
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
      playFrom(nextIndex, ShadowingPhase.PLAY_ORIGINAL)
    } else {
      _state.update {
        it.copy(
          currentIndex = nextIndex,
          phase = ShadowingPhase.IDLE,
          isPaused = false,
          clipProgress = 0f,
          shadowPauseRemainingMs = 0L,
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
      playFrom(prevIndex, ShadowingPhase.PLAY_ORIGINAL)
    } else {
      _state.update {
        it.copy(
          currentIndex = prevIndex,
          phase = ShadowingPhase.IDLE,
          isPaused = false,
          clipProgress = 0f,
          shadowPauseRemainingMs = 0L,
          errorMessage = null,
        )
      }
    }
  }

  fun replayCurrent() {
    if (_state.value.sentences.isEmpty()) return
    playFrom(_state.value.currentIndex, ShadowingPhase.PLAY_ORIGINAL)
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
        shadowPauseRemainingMs = 0L,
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

        // Follow Echo Music's per-song timing offset sign convention:
        // LyricsUtils compares `currentPosition + lyricsOffset >= entry.time`,
        // so audio position = entry.time - lyricsOffset.
        val offsetStartMs = (sentence.startMs - cfg.timingOffsetMs).coerceAtLeast(0L)
        val offsetEndMs = (sentence.endMs - cfg.timingOffsetMs).coerceAtLeast(offsetStartMs + 500L)

        if (nextPhase == ShadowingPhase.PLAY_ORIGINAL) {
          _state.update {
            it.copy(
              currentIndex = index,
              phase = ShadowingPhase.PLAY_ORIGINAL,
              clipProgress = 0f,
              shadowPauseRemainingMs = 0L,
            )
          }
          clipPlayer.playClip(offsetStartMs, offsetEndMs, cfg.originalSpeed) { progress ->
            _state.update { it.copy(clipProgress = progress.coerceIn(0f, 1f)) }
          }
          delay(cfg.preSpeakGapMs.coerceAtLeast(0L))
          nextPhase = ShadowingPhase.SPEAK_NORMAL
        }

        if (nextPhase == ShadowingPhase.SPEAK_NORMAL) {
          val spoken = if (cfg.expandContractionsForTts) sentence.spokenText else sentence.sungText
          _state.update {
            it.copy(
              currentIndex = index,
              phase = ShadowingPhase.SPEAK_NORMAL,
              clipProgress = 0f,
              shadowPauseRemainingMs = 0L,
            )
          }
          if (spoken.isNotBlank()) {
            speaker.speak(
              text = spoken,
              rate = cfg.ttsRate,
              voiceName = cfg.selectedVoiceName,
            )
          }
          nextPhase =
            if (cfg.shadowPauseMs > 0L) {
              ShadowingPhase.SHADOW_PAUSE
            } else {
              delay(cfg.postSpeakGapMs.coerceAtLeast(0L))
              ShadowingPhase.REPLAY_ORIGINAL
            }
        }

        if (nextPhase == ShadowingPhase.SHADOW_PAUSE) {
          val totalPauseMs = cfg.shadowPauseMs.coerceAtLeast(0L)
          if (totalPauseMs > 0L) {
            _state.update {
              it.copy(
                currentIndex = index,
                phase = ShadowingPhase.SHADOW_PAUSE,
                clipProgress = 0f,
                shadowPauseRemainingMs = totalPauseMs,
              )
            }
            runCountdown(totalPauseMs)
          }
          nextPhase = ShadowingPhase.REPLAY_ORIGINAL
        }

        if (nextPhase == ShadowingPhase.REPLAY_ORIGINAL) {
          _state.update {
            it.copy(
              currentIndex = index,
              phase = ShadowingPhase.REPLAY_ORIGINAL,
              clipProgress = 0f,
              shadowPauseRemainingMs = 0L,
            )
          }
          clipPlayer.playClip(offsetStartMs, offsetEndMs, cfg.replaySpeed) { progress ->
            _state.update { it.copy(clipProgress = progress.coerceIn(0f, 1f)) }
          }
          delay(200L)
        }

        val latestCfg = _config.value
        val latestSentences = _state.value.sentences
        if (latestCfg.loopCurrentSentence) {
          nextPhase = ShadowingPhase.PLAY_ORIGINAL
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
          nextPhase = ShadowingPhase.PLAY_ORIGINAL
        } else {
          _state.update {
            it.copy(
              currentIndex = index,
              phase = ShadowingPhase.COMPLETED,
              isRunning = false,
              isPaused = false,
              clipProgress = 1f,
              shadowPauseRemainingMs = 0L,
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
          shadowPauseRemainingMs = 0L,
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
          shadowPauseRemainingMs = remaining,
          clipProgress = ((totalMs - remaining).toFloat() / totalMs.toFloat()).coerceIn(0f, 1f),
        )
      }
      delay(step)
      remaining -= step
    }
    _state.update { it.copy(shadowPauseRemainingMs = 0L, clipProgress = 1f) }
  }
}
