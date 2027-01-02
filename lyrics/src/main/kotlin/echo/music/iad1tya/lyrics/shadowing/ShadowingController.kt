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
  private val onAwaitExplanation: (suspend (sentenceId: Int) -> Unit)? = null,
  private val onTrackCompleted: (() -> Unit)? = null,
) {
  private val _state = MutableStateFlow(ShadowingState())
  val state: StateFlow<ShadowingState> = _state.asStateFlow()

  private val _clipProgress = MutableStateFlow(0f)
  val clipProgress: StateFlow<Float> = _clipProgress.asStateFlow()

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
    _clipProgress.value = 0f
    _state.value =
      ShadowingState(
        sentences = sentences,
        skippedDuplicatesCount = grouped.skippedDuplicatesCount,
        skippedVocalizationsCount = grouped.skippedVocalizationsCount,
        nonEnglishFlowCount = grouped.nonEnglishFlowCount,
        currentIndex = safeIndex,
        phase = ShadowingPhase.IDLE,
      )
  }

  /**
   * Restores index, phase, paused flag, and explanations after a PlayerConnection rebind
   * without launching [runLoop] (no audible blip, seek, or wasted TTS call).
   */
  fun restoreState(
    startIndex: Int,
    phase: ShadowingPhase,
    paused: Boolean,
    explanations: Map<Int, SentenceExplanation>,
  ) {
    if (explanations.isNotEmpty()) {
      attachExplanations(explanations)
    }
    _clipProgress.value = 0f
    _state.update { current ->
      if (current.sentences.isEmpty()) current
      else {
        current.copy(
          currentIndex = startIndex.coerceIn(0, current.sentences.lastIndex),
          phase = phase,
          isRunning = false,
          isPaused = paused && phase != ShadowingPhase.IDLE && phase != ShadowingPhase.COMPLETED,
          isWaitingForExplanation = false,
          clipProgress = 0f,
          speakPauseRemainingMs = 0L,
        )
      }
    }
  }

  fun attachExplanations(explanations: Map<Int, SentenceExplanation>) {
    explanationsBySentenceId = explanationsBySentenceId + explanations
    _state.update { current ->
      current.copy(
        sentences =
          current.sentences.map { sentence ->
            val exp = explanations[sentence.id]
            if (exp != null) {
              val mode =
                if (!exp.isEnglish) SentencePracticeMode.PLAY_ONLY_NON_ENGLISH
                else sentence.practiceMode
              sentence.copy(explanation = exp, practiceMode = mode)
            } else {
              sentence
            }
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
      val wasRunning = _state.value.isRunning
      val anchorStartMs = _state.value.currentSentence?.startMs ?: 0L
      val structureChanged =
        previous.groupSentences != updated.groupSentences ||
          previous.sentenceLengthPreset != updated.sentenceLengthPreset
      val grouped = SentenceGrouper.groupWithStats(rawLines, updated)
      val regrouped =
        grouped.sentences.map { s ->
          val exp = explanationsBySentenceId[s.id]
          if (exp != null && !structureChanged) {
            val mode = if (!exp.isEnglish) SentencePracticeMode.PLAY_ONLY_NON_ENGLISH else s.practiceMode
            s.copy(explanation = exp, practiceMode = mode)
          } else {
            s
          }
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
          nonEnglishFlowCount = grouped.nonEnglishFlowCount,
          currentIndex = newIndex,
          errorMessage = null,
        )
      }
      // Restart runLoop cleanly on structural regroup so the coroutine never uses a stale local index
      if (structureChanged && wasRunning && regrouped.isNotEmpty()) {
        playFrom(newIndex, ShadowingPhase.LISTEN)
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

  fun jumpToPhase(phase: ShadowingPhase) {
    val current = _state.value
    if (current.sentences.isEmpty()) return
    playFrom(current.currentIndex, phase, forcePracticeSingleStep = true)
  }

  fun playFrom(
    index: Int,
    startPhase: ShadowingPhase = ShadowingPhase.LISTEN,
    forcePracticeSingleStep: Boolean = false,
  ) {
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
        isWaitingForExplanation = false,
        clipProgress = 0f,
        speakPauseRemainingMs = 0L,
        errorMessage = null,
      )
    }

    activeJob =
      scope.launch {
        runLoop(
          startIndex = safeIndex,
          initialPhase = safePhase,
          forcePracticeFirst = forcePracticeSingleStep,
        )
      }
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
        isWaitingForExplanation = false,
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
    if (current.isRunning || current.isPaused) {
      playFrom(nextIndex, ShadowingPhase.LISTEN)
    } else {
      _state.update {
        it.copy(
          currentIndex = nextIndex,
          phase = ShadowingPhase.IDLE,
          isPaused = false,
          isWaitingForExplanation = false,
          clipProgress = 0f,
          speakPauseRemainingMs = 0L,
          errorMessage = null,
        )
      }
    }
  }

  fun nextAndPlay() {
    val current = _state.value
    if (current.sentences.isEmpty()) return
    val nextIndex = (current.currentIndex + 1).coerceAtMost(current.sentences.lastIndex)
    playFrom(nextIndex, ShadowingPhase.LISTEN)
  }

  fun previous() {
    val current = _state.value
    if (current.sentences.isEmpty()) return
    val prevIndex = (current.currentIndex - 1).coerceAtLeast(0)
    if (current.isRunning || current.isPaused) {
      playFrom(prevIndex, ShadowingPhase.LISTEN)
    } else {
      _state.update {
        it.copy(
          currentIndex = prevIndex,
          phase = ShadowingPhase.IDLE,
          isPaused = false,
          isWaitingForExplanation = false,
          clipProgress = 0f,
          speakPauseRemainingMs = 0L,
          errorMessage = null,
        )
      }
    }
  }

  fun previousAndPlay() {
    val current = _state.value
    if (current.sentences.isEmpty()) return
    val prevIndex = (current.currentIndex - 1).coerceAtLeast(0)
    playFrom(prevIndex, ShadowingPhase.LISTEN)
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
    _clipProgress.value = 0f
    _state.update {
      it.copy(
        phase = if (resetPhase) ShadowingPhase.IDLE else it.phase,
        isRunning = false,
        isPaused = false,
        isWaitingForExplanation = false,
        clipProgress = 0f,
        speakPauseRemainingMs = 0L,
      )
    }
  }

  private suspend fun runLoop(
    startIndex: Int,
    initialPhase: ShadowingPhase,
    forcePracticeFirst: Boolean = false,
  ) {
    var index = startIndex
    var nextPhase = initialPhase
    var forcePractice = forcePracticeFirst

    try {
      while (true) {
        val snapshot = _state.value
        val sentence = snapshot.sentences.getOrNull(index) ?: break
        val cfg = _config.value

        // Echo Music convention: LyricsUtils checks `pos + lyricsOffset >= entry.time`
        // so audio position = entry.time - lyricsOffset.
        val offsetStartMs = (sentence.startMs - cfg.timingOffsetMs).coerceAtLeast(0L)
        val offsetEndMs = (sentence.endMs - cfg.timingOffsetMs).coerceAtLeast(offsetStartMs + 500L)

        // Repeated chorus lines, filler ad-libs, and non-English lines in mixed songs STILL PLAY
        // smoothly in exact song order once — without repeating TTS or explanations — unless the
        // user explicitly tapped a step chip to inspect them.
        val flowOnly = sentence.isPlayOnly && !forcePractice
        forcePractice = false

        // Step 1: Listen
        if (nextPhase == ShadowingPhase.LISTEN) {
          _clipProgress.value = 0f
          _state.update {
            it.copy(
              currentIndex = index,
              phase = ShadowingPhase.LISTEN,
              isWaitingForExplanation = false,
              clipProgress = 0f,
              speakPauseRemainingMs = 0L,
            )
          }
          clipPlayer.playClip(offsetStartMs, offsetEndMs, cfg.listenSpeed) { progress ->
            _clipProgress.value = progress.coerceIn(0f, 1f)
          }
          if (flowOnly) {
            delay(80L)
            val latestCfg = _config.value
            val latestSentences = _state.value.sentences
            val isAiNonEnglish =
              latestSentences.getOrNull(index)?.explanation?.isEnglish == false
            if (latestCfg.loopCurrentSentence && !isAiNonEnglish) {
              nextPhase = ShadowingPhase.LISTEN
              continue
            }
            if (index < latestSentences.lastIndex && latestCfg.autoAdvance) {
              index += 1
              nextPhase = ShadowingPhase.LISTEN
              continue
            }
            _clipProgress.value = 1f
            _state.update {
              it.copy(
                currentIndex = index,
                phase = if (index >= latestSentences.lastIndex) ShadowingPhase.COMPLETED else ShadowingPhase.IDLE,
                isRunning = false,
                isPaused = false,
                clipProgress = 1f,
              )
            }
            if (index >= latestSentences.lastIndex && latestCfg.autoAdvanceToNextSong) {
              onTrackCompleted?.invoke()
            }
            return
          }
          delay(cfg.preSpeakGapMs.coerceAtLeast(0L))
          nextPhase = ShadowingPhase.UNDERSTAND
        }

        // Step 2: Understand (faithful clear English dictation + spoken meaning + spoken idioms)
        var skippedAsAiNonEnglish = false
        if (nextPhase == ShadowingPhase.UNDERSTAND) {
          val initialSentence = _state.value.sentences.getOrNull(index) ?: sentence

          _clipProgress.value = 1f
          _state.update {
            it.copy(
              currentIndex = index,
              phase = ShadowingPhase.UNDERSTAND,
              isWaitingForExplanation = false,
              clipProgress = 0f,
              speakPauseRemainingMs = 0L,
            )
          }

          // Check in-flight explanation briefly BEFORE speaking so AI isEnglish=false stops TTS on pass 1
          if (
            cfg.enableExplanations &&
              !initialSentence.isPlayOnly &&
              (_state.value.sentences.getOrNull(index)?.explanation == null) &&
              onAwaitExplanation != null
          ) {
            _state.update { it.copy(isWaitingForExplanation = true) }
            onAwaitExplanation.invoke(initialSentence.id)
            _state.update { it.copy(isWaitingForExplanation = false) }
          }

          val latestSentence = _state.value.sentences.getOrNull(index) ?: initialSentence
          val latestExp = latestSentence.explanation
          if (latestExp != null && !latestExp.isEnglish) {
            // AI flagged this line as non-English — skip TTS, replays, and single-line loop cleanly
            skippedAsAiNonEnglish = true
            nextPhase = ShadowingPhase.COMPLETED
          } else {
            val refinedClearEnglish = chooseFaithfulDictation(latestSentence, cfg)
            if (refinedClearEnglish.isNotBlank()) {
              speaker.speak(refinedClearEnglish, cfg.ttsRate, cfg.selectedVoiceName)
            }
            if (cfg.enableExplanations && cfg.speakExplanationInUnderstand && latestExp != null && latestExp.isEnglish) {
              val meaningText = latestExp.meaning.trim()
              if (meaningText.isNotEmpty() && !meaningText.equals("Non-English lyric", ignoreCase = true)) {
                delay(220L)
                speaker.speak(meaningText, cfg.ttsRate, cfg.selectedVoiceName)
              }
              // Eyes-free listening: speak idiom/phrase explanations too (e.g. "left in the dusk means ...")
              if (cfg.speakReferencesInUnderstand && cfg.showReferences && latestExp.references.isNotEmpty()) {
                latestExp.references.take(3).forEach { ref ->
                  val phrase = ref.phrase.trim().trimEnd(':', ',', ';', '-')
                  val explanation = cleanReferenceExplanation(ref.explanation)
                  if (phrase.isNotEmpty() && explanation.isNotEmpty()) {
                    delay(180L)
                    speaker.speak("$phrase means $explanation", cfg.ttsRate, cfg.selectedVoiceName)
                  }
                }
              }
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
        }

        // Step 3: Speak (optional shadowing pause, OFF by default)
        if (nextPhase == ShadowingPhase.SPEAK) {
          val totalPauseMs = cfg.speakPauseMs.coerceAtLeast(0L)
          if (cfg.enableSpeakStep && totalPauseMs > 0L) {
            _clipProgress.value = 0f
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
            _clipProgress.value = 0f
            _state.update {
              it.copy(
                currentIndex = index,
                phase = ShadowingPhase.REPLAY_SLOW,
                clipProgress = 0f,
                speakPauseRemainingMs = 0L,
              )
            }
            clipPlayer.playClip(offsetStartMs, offsetEndMs, cfg.slowReplaySpeed) { progress ->
              _clipProgress.value = progress.coerceIn(0f, 1f)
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
            _clipProgress.value = 0f
            _state.update {
              it.copy(
                currentIndex = index,
                phase = ShadowingPhase.REPLAY_NORMAL,
                clipProgress = 0f,
                speakPauseRemainingMs = 0L,
              )
            }
            clipPlayer.playClip(offsetStartMs, offsetEndMs, cfg.normalReplaySpeed) { progress ->
              _clipProgress.value = progress.coerceIn(0f, 1f)
            }
            delay(220L)
          }
        }

        val latestCfg = _config.value
        val latestSentences = _state.value.sentences
        if (latestCfg.loopCurrentSentence && !skippedAsAiNonEnglish) {
          nextPhase = ShadowingPhase.LISTEN
          continue
        }

        if (!latestCfg.autoAdvance) {
          _clipProgress.value = 1f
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
          _clipProgress.value = 1f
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
          if (latestCfg.autoAdvanceToNextSong) {
            onTrackCompleted?.invoke()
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
          isWaitingForExplanation = false,
          speakPauseRemainingMs = 0L,
          errorMessage = err.message ?: "Shadowing playback paused.",
        )
      }
    }
  }

  companion object {
    private val leadingCopulaRegex =
      Regex("""^(?:means|refers\s+to|stands\s+for|is)\s+""", RegexOption.IGNORE_CASE)

    private val negationWords =
      setOf(
        "not", "never", "no", "none", "nothing", "nobody", "neither", "nor",
        "don't", "doesn't", "didn't", "can't", "cannot", "won't", "wouldn't",
        "couldn't", "shouldn't", "isn't", "aren't", "wasn't", "weren't",
        "hasn't", "haven't", "hadn't", "ain't",
      )

    fun cleanReferenceExplanation(raw: String): String =
      raw.trim().replaceFirst(leadingCopulaRegex, "").trim()

    /**
     * Keeps spoken dictation faithful to the actual sung lyric instead of letting AI paraphrase
     * it into a completely different sentence.
     */
    fun chooseFaithfulDictation(sentence: ShadowingSentence, cfg: ShadowingConfig): String {
      val fallback = if (cfg.expandContractionsForTts) sentence.spokenText else sentence.sungText
      if (!cfg.enableExplanations || !cfg.expandContractionsForTts) return fallback
      val aiStandard = sentence.explanation?.standardEnglish?.trim().orEmpty()
      if (aiStandard.isBlank()) return fallback
      if (
        isFaithfulToLyric(sentence.sungText, aiStandard) ||
          isFaithfulToLyric(sentence.spokenText, aiStandard)
      ) {
        return aiStandard
      }
      return fallback
    }

    fun isFaithfulToLyric(sungText: String, candidate: String): Boolean {
      val sungWords = wordSet(sungText)
      val candWords = wordSet(candidate)
      if (sungWords.isEmpty() || candWords.isEmpty()) return false
      val overlap = sungWords.count { it in candWords }
      if (overlap.toFloat() / sungWords.size.toFloat() < 0.55f) return false
      // Reject candidates that add OR drop negation (e.g. "want to stay" <-> "do not want to stay")
      val sungHasNeg = sungWords.any { it in negationWords }
      val candHasNeg = candWords.any { it in negationWords }
      if (candHasNeg != sungHasNeg) return false
      // Reject candidates that rewrite/pad the sentence well beyond normal contraction expansion
      if (candWords.size > (sungWords.size * 2 + 2)) return false
      return true
    }

    private fun wordSet(text: String): Set<String> =
      Regex("""[a-z']+""")
        .findAll(text.lowercase())
        .map { it.value.trim('\'') }
        .filter { it.length > 1 || it == "i" }
        .toSet()
  }

  private suspend fun runCountdown(totalMs: Long) {
    var remaining = totalMs
    val tickMs = 100L
    while (remaining > 0L) {
      val step = minOf(tickMs, remaining)
      _clipProgress.value = ((totalMs - remaining).toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
      _state.update { it.copy(speakPauseRemainingMs = remaining) }
      delay(step)
      remaining -= step
    }
    _clipProgress.value = 1f
    _state.update { it.copy(speakPauseRemainingMs = 0L, clipProgress = 1f) }
  }
}
