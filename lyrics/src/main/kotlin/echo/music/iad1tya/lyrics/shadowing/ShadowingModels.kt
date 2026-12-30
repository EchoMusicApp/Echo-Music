package echo.music.iad1tya.lyrics.shadowing

/**
 * Pure Kotlin models for Echo Music Shadowing Practice ("Learn English through songs").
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

data class PhraseExplanation(
  val phrase: String,
  val explanation: String,
)

data class SentenceExplanation(
  val standardEnglish: String? = null,
  val meaning: String,
  val references: List<PhraseExplanation> = emptyList(),
  val listeningTip: String? = null,
)

enum class ExplanationLevel(val label: String, val promptGuidance: String) {
  SIMPLE(
    label = "A1–A2 Simple",
    promptGuidance = "Use very simple everyday English (CEFR A1-A2), short sentences, zero jargon.",
  ),
  CLEAR(
    label = "B1–B2 Clear",
    promptGuidance = "Use clear natural English (CEFR B1-B2) that explains metaphors and idioms warmly like a tutor.",
  ),
  NUANCED(
    label = "B2+ Native Nuance",
    promptGuidance = "Give concise literary, emotional, and cultural nuance suitable for upper-intermediate/advanced learners.",
  ),
}

enum class ShadowingTtsEngine(val label: String) {
  SYSTEM_TTS("On-device System TTS (Free fallback)"),
  OPENAI_COMPATIBLE("AI Neural Voice (OpenAI-compatible)"),
  ELEVENLABS("ElevenLabs Neural Voice"),
}

data class ShadowingSentence(
  val id: Int,
  val lines: List<ShadowingLine>,
  val sungText: String,
  val spokenText: String,
  val replacements: List<SpokenReplacement>,
  val startMs: Long,
  val endMs: Long,
  val explanation: SentenceExplanation? = null,
) {
  val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

/**
 * Updated 4-step shadowing workflow:
 * 1. [LISTEN] — hear original sung sentence
 * 2. [UNDERSTAND] — hear clear normal English (+ optional spoken meaning) and read explanation card
 * 3. [SPEAK] — optional silent pause to repeat aloud (OFF by default)
 * 4. [REPLAY_SLOW] / [REPLAY_NORMAL] — replay twice by default (slightly slow, then original speed)
 */
enum class ShadowingPhase {
  IDLE,
  LISTEN,
  UNDERSTAND,
  SPEAK,
  REPLAY_SLOW,
  REPLAY_NORMAL,
  COMPLETED,
}

data class ShadowingConfig(
  val listenSpeed: Float = 1.0f,
  val enableSpeakStep: Boolean = false,
  val speakPauseMs: Long = 3_000L,
  val enableSlowReplay: Boolean = true,
  val slowReplaySpeed: Float = 0.85f,
  val enableNormalReplay: Boolean = true,
  val normalReplaySpeed: Float = 1.0f,
  val ttsRate: Float = 0.92f,
  val preSpeakGapMs: Long = 220L,
  val postSpeakGapMs: Long = 220L,
  val timingOffsetMs: Long = 0L,
  val groupSentences: Boolean = true,
  val expandContractionsForTts: Boolean = true,
  val speakExplanationInUnderstand: Boolean = true,
  val showReferences: Boolean = true,
  val showListeningTips: Boolean = true,
  val explanationLevel: ExplanationLevel = ExplanationLevel.SIMPLE,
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
  val speakPauseRemainingMs: Long = 0L,
  val errorMessage: String? = null,
) {
  val currentSentence: ShadowingSentence?
    get() = sentences.getOrNull(currentIndex)
}
