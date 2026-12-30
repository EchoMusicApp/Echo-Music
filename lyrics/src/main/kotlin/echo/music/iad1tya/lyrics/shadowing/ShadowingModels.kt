package echo.music.iad1tya.lyrics.shadowing

/**
 * Pure Kotlin models for Echo Music Shadowing Mode (Feature 1: listening & shadowing practice).
 *
 * Feature 2 fields ([meaningSummary], [culturalReferences], [listeningTip]) are kept optional so
 * Genius/Wikipedia + AI explanations can attach directly to each sentence later.
 */
data class ShadowingWord(
  val text: String,
  val startMs: Long,
  val endMs: Long? = null,
)

data class ShadowingLine(
  val text: String,
  val startMs: Long,
  val endMs: Long,
  val words: List<ShadowingWord> = emptyList(),
)

data class SpokenReplacement(
  val sungForm: String,
  val normalForm: String,
)

data class NormalizedSpeech(
  val originalText: String,
  val spokenText: String,
  val replacements: List<SpokenReplacement> = emptyList(),
)

data class ShadowingSentence(
  val id: Int,
  val lines: List<ShadowingLine>,
  val sungText: String,
  val spokenText: String,
  val replacements: List<SpokenReplacement>,
  val startMs: Long,
  val endMs: Long,
  val meaningSummary: String? = null,
  val culturalReferences: List<String> = emptyList(),
  val listeningTip: String? = null,
) {
  val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

enum class ShadowingPhase {
  IDLE,
  PLAY_ORIGINAL,
  SPEAK_NORMAL,
  SHADOW_PAUSE,
  REPLAY_ORIGINAL,
  COMPLETED,
}

data class ShadowingConfig(
  val originalSpeed: Float = 1.0f,
  val replaySpeed: Float = 0.85f,
  val ttsRate: Float = 0.90f,
  val shadowPauseMs: Long = 2_500L,
  val preSpeakGapMs: Long = 250L,
  val postSpeakGapMs: Long = 250L,
  val timingOffsetMs: Long = 0L,
  val groupSentences: Boolean = true,
  val expandContractionsForTts: Boolean = true,
  val loopCurrentSentence: Boolean = false,
  val autoAdvance: Boolean = true,
  val maxLineDurationMs: Long = 9_000L,
  val maxSentenceDurationMs: Long = 13_000L,
  val maxLinesPerSentence: Int = 3,
  val maxSentenceGapMs: Long = 1_600L,
  val selectedVoiceName: String? = null,
)

data class ShadowingState(
  val sentences: List<ShadowingSentence> = emptyList(),
  val currentIndex: Int = 0,
  val phase: ShadowingPhase = ShadowingPhase.IDLE,
  val isRunning: Boolean = false,
  val isPaused: Boolean = false,
  val clipProgress: Float = 0f,
  val shadowPauseRemainingMs: Long = 0L,
  val errorMessage: String? = null,
) {
  val currentSentence: ShadowingSentence?
    get() = sentences.getOrNull(currentIndex)
}
