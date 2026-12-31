package echo.music.iad1tya.shadowing.localtts

import echo.music.iad1tya.lyrics.shadowing.ShadowingTtsEngine

data class LocalVoiceSpec(
  val id: String,
  val displayName: String,
  val subtitle: String,
  val engine: ShadowingTtsEngine,
  val modelFileName: String,
  val modelUrl: String,
  val configFileName: String,
  val configUrl: String,
  val voicePackFileName: String? = null,
  val voicePackUrl: String? = null,
  val approxSizeMb: Int,
  val defaultSampleRate: Int,
  val minModelBytes: Long = if (engine == ShadowingTtsEngine.KOKORO_LOCAL) 70_000_000L else 30_000_000L,
  val minConfigBytes: Long = 1_000L,
  val minVoicePackBytes: Long = 400_000L,
  val expectedModelSha256: String? = null,
  val expectedConfigSha256: String? = null,
  val expectedVoicePackSha256: String? = null,
)

/**
 * Verified direct downloads for offline neural voices that run on Echo Music's existing
 * `onnxruntime-android` runtime (zero APK bloat, zero API keys, instant offline speech).
 * Optional `expected*Sha256` fields are verified whenever pinned digests are provided.
 */
object LocalVoiceCatalog {
  const val CMUDICT_FILE_NAME = "cmudict.dict"
  const val CMUDICT_MIN_BYTES = 1_000_000L
  const val CMUDICT_URL = "https://raw.githubusercontent.com/cmusphinx/cmudict/master/cmudict.dict"
  val CMUDICT_EXPECTED_SHA256: String? = null

  private const val KOKORO_MODEL_URL =
    "https://huggingface.co/onnx-community/Kokoro-82M-v1.0-ONNX/resolve/main/onnx/model_quantized.onnx"
  private const val KOKORO_TOKENIZER_URL =
    "https://huggingface.co/onnx-community/Kokoro-82M-v1.0-ONNX/raw/main/tokenizer.json"

  val voices: List<LocalVoiceSpec> =
    listOf(
      // Piper Medium voices (~63 MB each, very fast & natural on phone CPUs)
      LocalVoiceSpec(
        id = "en_US-lessac-medium",
        displayName = "Piper • Lessac (US Female)",
        subtitle = "Crisp tutor voice • Recommended • ~63 MB",
        engine = ShadowingTtsEngine.PIPER_LOCAL,
        modelFileName = "en_US-lessac-medium.onnx",
        modelUrl =
          "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/lessac/medium/en_US-lessac-medium.onnx",
        configFileName = "en_US-lessac-medium.onnx.json",
        configUrl =
          "https://huggingface.co/rhasspy/piper-voices/raw/main/en/en_US/lessac/medium/en_US-lessac-medium.onnx.json",
        approxSizeMb = 63,
        defaultSampleRate = 22_050,
      ),
      LocalVoiceSpec(
        id = "en_US-ryan-medium",
        displayName = "Piper • Ryan (US Male)",
        subtitle = "Warm natural male voice • ~63 MB",
        engine = ShadowingTtsEngine.PIPER_LOCAL,
        modelFileName = "en_US-ryan-medium.onnx",
        modelUrl =
          "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/ryan/medium/en_US-ryan-medium.onnx",
        configFileName = "en_US-ryan-medium.onnx.json",
        configUrl =
          "https://huggingface.co/rhasspy/piper-voices/raw/main/en/en_US/ryan/medium/en_US-ryan-medium.onnx.json",
        approxSizeMb = 63,
        defaultSampleRate = 22_050,
      ),
      LocalVoiceSpec(
        id = "en_GB-alba-medium",
        displayName = "Piper • Alba (UK Female)",
        subtitle = "Clear British English voice • ~63 MB",
        engine = ShadowingTtsEngine.PIPER_LOCAL,
        modelFileName = "en_GB-alba-medium.onnx",
        modelUrl =
          "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_GB/alba/medium/en_GB-alba-medium.onnx",
        configFileName = "en_GB-alba-medium.onnx.json",
        configUrl =
          "https://huggingface.co/rhasspy/piper-voices/raw/main/en/en_GB/alba/medium/en_GB-alba-medium.onnx.json",
        approxSizeMb = 63,
        defaultSampleRate = 22_050,
      ),
      // Kokoro-82M Quantized (shared 92 MB model + 0.5 MB voice packs, studio-grade)
      LocalVoiceSpec(
        id = "kokoro-af_heart",
        displayName = "Kokoro • Heart (US Female)",
        subtitle = "Studio-grade expressive voice • ~93 MB (model shared)",
        engine = ShadowingTtsEngine.KOKORO_LOCAL,
        modelFileName = "kokoro-v1.0-quantized.onnx",
        modelUrl = KOKORO_MODEL_URL,
        configFileName = "kokoro-tokenizer.json",
        configUrl = KOKORO_TOKENIZER_URL,
        voicePackFileName = "kokoro_af_heart.bin",
        voicePackUrl =
          "https://huggingface.co/onnx-community/Kokoro-82M-v1.0-ONNX/resolve/main/voices/af_heart.bin",
        approxSizeMb = 93,
        defaultSampleRate = 24_000,
      ),
      LocalVoiceSpec(
        id = "kokoro-af_bella",
        displayName = "Kokoro • Bella (US Female)",
        subtitle = "Clear friendly voice • shares Kokoro model",
        engine = ShadowingTtsEngine.KOKORO_LOCAL,
        modelFileName = "kokoro-v1.0-quantized.onnx",
        modelUrl = KOKORO_MODEL_URL,
        configFileName = "kokoro-tokenizer.json",
        configUrl = KOKORO_TOKENIZER_URL,
        voicePackFileName = "kokoro_af_bella.bin",
        voicePackUrl =
          "https://huggingface.co/onnx-community/Kokoro-82M-v1.0-ONNX/resolve/main/voices/af_bella.bin",
        approxSizeMb = 93,
        defaultSampleRate = 24_000,
      ),
      LocalVoiceSpec(
        id = "kokoro-am_adam",
        displayName = "Kokoro • Adam (US Male)",
        subtitle = "Natural male tutor voice • shares Kokoro model",
        engine = ShadowingTtsEngine.KOKORO_LOCAL,
        modelFileName = "kokoro-v1.0-quantized.onnx",
        modelUrl = KOKORO_MODEL_URL,
        configFileName = "kokoro-tokenizer.json",
        configUrl = KOKORO_TOKENIZER_URL,
        voicePackFileName = "kokoro_am_adam.bin",
        voicePackUrl =
          "https://huggingface.co/onnx-community/Kokoro-82M-v1.0-ONNX/resolve/main/voices/am_adam.bin",
        approxSizeMb = 93,
        defaultSampleRate = 24_000,
      ),
      LocalVoiceSpec(
        id = "kokoro-bf_emma",
        displayName = "Kokoro • Emma (UK Female)",
        subtitle = "British studio voice • shares Kokoro model",
        engine = ShadowingTtsEngine.KOKORO_LOCAL,
        modelFileName = "kokoro-v1.0-quantized.onnx",
        modelUrl = KOKORO_MODEL_URL,
        configFileName = "kokoro-tokenizer.json",
        configUrl = KOKORO_TOKENIZER_URL,
        voicePackFileName = "kokoro_bf_emma.bin",
        voicePackUrl =
          "https://huggingface.co/onnx-community/Kokoro-82M-v1.0-ONNX/resolve/main/voices/bf_emma.bin",
        approxSizeMb = 93,
        defaultSampleRate = 24_000,
      ),
    )

  fun findById(id: String?): LocalVoiceSpec? =
    if (id.isNullOrBlank()) null else voices.firstOrNull { it.id == id }

  fun defaultForEngine(engine: ShadowingTtsEngine): LocalVoiceSpec =
    when (engine) {
      ShadowingTtsEngine.KOKORO_LOCAL -> voices.first { it.id == "kokoro-af_heart" }
      else -> voices.first { it.id == "en_US-lessac-medium" }
    }

  fun voicesForEngine(engine: ShadowingTtsEngine): List<LocalVoiceSpec> =
    voices.filter { it.engine == engine }
}
