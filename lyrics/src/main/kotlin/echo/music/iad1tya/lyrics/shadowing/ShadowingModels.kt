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
  val isEnglish: Boolean = true,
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

enum class SentenceLengthPreset(
  val label: String,
  val maxLines: Int,
  val maxWords: Int,
  val maxDurationMs: Long,
  val maxLineDurationMs: Long,
) {
  SHORT(
    label = "Short (Beginner)",
    maxLines = 1,
    maxWords = 12,
    maxDurationMs = 6_500L,
    maxLineDurationMs = 6_000L,
  ),
  MEDIUM(
    label = "Medium (Balanced)",
    maxLines = 2,
    maxWords = 14,
    maxDurationMs = 8_000L,
    maxLineDurationMs = 7_000L,
  ),
  FULL(
    label = "Full sentences",
    maxLines = 3,
    maxWords = 20,
    maxDurationMs = 12_000L,
    maxLineDurationMs = 9_000L,
  ),
}

enum class ShadowingTtsEngine(val label: String) {
  PIPER_LOCAL("Piper Offline Neural (Download ~63 MB, instant)"),
  KOKORO_LOCAL("Kokoro-82M Offline Neural (Download ~92 MB, studio)"),
  SYSTEM_TTS("On-device System TTS (Built-in fallback)"),
  GEMINI_TTS("Gemini Neural Voice (Free tier API key)"),
  OPENAI_COMPATIBLE("AI Neural Voice (OpenAI-compatible)"),
  ELEVENLABS("ElevenLabs Neural Voice"),
}

enum class SentencePracticeMode {
  PRACTICE,
  PLAY_ONLY_REPEAT,
  PLAY_ONLY_VOCALIZATION,
  PLAY_ONLY_NON_ENGLISH,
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
  val practiceMode: SentencePracticeMode = SentencePracticeMode.PRACTICE,
) {
  val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
  val isPlayOnly: Boolean get() = practiceMode != SentencePracticeMode.PRACTICE
}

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
  val fadeInMs: Long = 140L,
  val fadeOutMs: Long = 220L,
  val timingOffsetMs: Long = 0L,
  val groupSentences: Boolean = true,
  val sentenceLengthPreset: SentenceLengthPreset = SentenceLengthPreset.MEDIUM,
  val skipVocalizations: Boolean = true,
  val skipRepeatedLines: Boolean = true,
  val expandContractionsForTts: Boolean = true,
  val enableExplanations: Boolean = true,
  val speakExplanationInUnderstand: Boolean = true,
  val speakReferencesInUnderstand: Boolean = true,
  val showReferences: Boolean = true,
  val showListeningTips: Boolean = true,
  val explanationLevel: ExplanationLevel = ExplanationLevel.SIMPLE,
  val loopCurrentSentence: Boolean = false,
  val autoAdvance: Boolean = true,
  val autoAdvanceToNextSong: Boolean = true,
  val screenOffVolumeSkip: Boolean = true,
  val maxLineDurationMs: Long = 7_000L,
  val maxSentenceDurationMs: Long = 8_000L,
  val maxLinesPerSentence: Int = 2,
  val maxWordsPerSentence: Int = 14,
  val maxSentenceGapMs: Long = 1_500L,
  val selectedVoiceName: String? = null,
)

data class ShadowingState(
  val sentences: List<ShadowingSentence> = emptyList(),
  val skippedDuplicatesCount: Int = 0,
  val skippedVocalizationsCount: Int = 0,
  val nonEnglishFlowCount: Int = 0,
  val currentIndex: Int = 0,
  val phase: ShadowingPhase = ShadowingPhase.IDLE,
  val isRunning: Boolean = false,
  val isPaused: Boolean = false,
  val isWaitingForExplanation: Boolean = false,
  val clipProgress: Float = 0f,
  val speakPauseRemainingMs: Long = 0L,
  val errorMessage: String? = null,
) {
  val currentSentence: ShadowingSentence?
    get() = sentences.getOrNull(currentIndex)
}
