package echo.music.iad1tya.shadowing

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import echo.music.iad1tya.lyrics.shadowing.ShadowingTtsEngine
import echo.music.iad1tya.lyrics.shadowing.SpeechSpeaker
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class NeuralTtsSettings(
  val engine: ShadowingTtsEngine = ShadowingTtsEngine.SYSTEM_TTS,
  val baseUrl: String = DEFAULT_OPENAI_SPEECH_URL,
  val apiKey: String = "",
  val model: String = DEFAULT_OPENAI_TTS_MODEL,
  val voice: String = DEFAULT_OPENAI_TTS_VOICE,
  val elevenLabsApiKey: String = "",
  val elevenLabsVoiceId: String = DEFAULT_ELEVENLABS_VOICE_ID,
) {
  companion object {
    const val DEFAULT_OPENAI_SPEECH_URL = "https://api.openai.com/v1/audio/speech"
    const val DEFAULT_OPENAI_TTS_MODEL = "gpt-4o-mini-tts"
    const val DEFAULT_OPENAI_TTS_VOICE = "coral"
    const val DEFAULT_ELEVENLABS_VOICE_ID = "EXAVITQu4vr4xnSDxMaL" // Sarah (warm, clear tutor)

    val OPENAI_VOICES = listOf("coral", "sage", "nova", "alloy", "shimmer", "echo", "onyx", "fable")
  }
}

/**
 * Human-like neural TTS speaker built with Ktor + disk MP3 caching + automatic fallback to
 * [AndroidTtsSpeaker].
 *
 * Caching every synthesized line in `cacheDir/shadowing_tts/` keeps mobile data usage near zero
 * on repeat listens and offline reviews.
 */
class NeuralTtsSpeaker(
  context: Context,
  private val systemFallback: AndroidTtsSpeaker,
  private val settingsProvider: () -> NeuralTtsSettings,
) : SpeechSpeaker {

  private val cacheDir = File(context.applicationContext.cacheDir, "shadowing_tts").apply { mkdirs() }
  private val httpClient =
    HttpClient(OkHttp) {
      install(HttpTimeout) {
        connectTimeoutMillis = 12_000
        requestTimeoutMillis = 30_000
        socketTimeoutMillis = 25_000
      }
    }

  private val _activeVoiceLabel = MutableStateFlow("System TTS")
  val activeVoiceLabel: StateFlow<String> = _activeVoiceLabel.asStateFlow()

  private val _lastFallbackReason = MutableStateFlow<String?>(null)
  val lastFallbackReason: StateFlow<String?> = _lastFallbackReason.asStateFlow()

  @Volatile private var activePlayer: MediaPlayer? = null

  override suspend fun speak(
    text: String,
    rate: Float,
    voiceName: String?,
  ) {
    val cleanText = text.trim()
    if (cleanText.isEmpty()) return

    val settings = settingsProvider()
    val effectiveEngine = resolveEffectiveEngine(settings)

    if (effectiveEngine == ShadowingTtsEngine.SYSTEM_TTS) {
      _activeVoiceLabel.value = "System Voice (HQ)"
      _lastFallbackReason.value =
        if (settings.engine != ShadowingTtsEngine.SYSTEM_TTS) {
          "Add a voice API key in Settings → Shadowing Practice to enable neural voice."
        } else {
          null
        }
      systemFallback.speak(cleanText, rate, voiceName)
      return
    }

    val cacheFile =
      try {
        fetchOrLoadCachedAudio(cleanText, rate, settings, effectiveEngine)
      } catch (err: Exception) {
        _activeVoiceLabel.value = "System Voice (Fallback)"
        _lastFallbackReason.value = "Neural voice unavailable (${err.message?.take(60) ?: "error"}). Using system voice."
        systemFallback.speak(cleanText, rate, voiceName)
        return
      }

    _lastFallbackReason.value = null
    playMp3File(cacheFile)
  }

  private fun resolveEffectiveEngine(settings: NeuralTtsSettings): ShadowingTtsEngine =
    when (settings.engine) {
      ShadowingTtsEngine.OPENAI_COMPATIBLE ->
        if (settings.apiKey.isNotBlank() || isLocalEndpoint(settings.baseUrl)) {
          ShadowingTtsEngine.OPENAI_COMPATIBLE
        } else {
          ShadowingTtsEngine.SYSTEM_TTS
        }
      ShadowingTtsEngine.ELEVENLABS ->
        if (settings.elevenLabsApiKey.isNotBlank()) ShadowingTtsEngine.ELEVENLABS
        else ShadowingTtsEngine.SYSTEM_TTS
      ShadowingTtsEngine.SYSTEM_TTS -> ShadowingTtsEngine.SYSTEM_TTS
    }

  private fun isLocalEndpoint(url: String): Boolean =
    url.contains("localhost", ignoreCase = true) ||
      url.contains("127.0.0.1") ||
      url.contains("192.168.") ||
      url.contains("10.0.")

  private suspend fun fetchOrLoadCachedAudio(
    text: String,
    rate: Float,
    settings: NeuralTtsSettings,
    engine: ShadowingTtsEngine,
  ): File =
    withContext(Dispatchers.IO) {
      val clampedSpeed = rate.coerceIn(0.6f, 1.3f)
      val cacheKey =
        sha256(
          when (engine) {
            ShadowingTtsEngine.OPENAI_COMPATIBLE ->
              "oai|${settings.baseUrl}|${settings.model}|${settings.voice}|$clampedSpeed|$text"
            ShadowingTtsEngine.ELEVENLABS ->
              "el|${settings.elevenLabsVoiceId}|$clampedSpeed|$text"
            ShadowingTtsEngine.SYSTEM_TTS -> text
          },
        )
      val file = File(cacheDir, "$cacheKey.mp3")
      if (file.exists() && file.length() > 128L) {
        _activeVoiceLabel.value =
          if (engine == ShadowingTtsEngine.ELEVENLABS) "ElevenLabs (Cached)"
          else "Neural • ${settings.voice} (Cached)"
        return@withContext file
      }

      val bytes =
        when (engine) {
          ShadowingTtsEngine.OPENAI_COMPATIBLE -> fetchOpenAiCompatible(text, clampedSpeed, settings)
          ShadowingTtsEngine.ELEVENLABS -> fetchElevenLabs(text, settings)
          ShadowingTtsEngine.SYSTEM_TTS -> ByteArray(0)
        }

      if (bytes.size < 128) {
        throw IllegalStateException("Empty audio response")
      }

      val tmp = File(cacheDir, "$cacheKey.tmp")
      tmp.writeBytes(bytes)
      tmp.renameTo(file)

      _activeVoiceLabel.value =
        if (engine == ShadowingTtsEngine.ELEVENLABS) "ElevenLabs Neural"
        else "Neural • ${settings.voice}"
      file
    }

  private suspend fun fetchOpenAiCompatible(
    text: String,
    speed: Float,
    settings: NeuralTtsSettings,
  ): ByteArray {
    val url = settings.baseUrl.ifBlank { NeuralTtsSettings.DEFAULT_OPENAI_SPEECH_URL }
    val model = settings.model.ifBlank { NeuralTtsSettings.DEFAULT_OPENAI_TTS_MODEL }
    val voice = settings.voice.ifBlank { NeuralTtsSettings.DEFAULT_OPENAI_TTS_VOICE }

    val payload =
      JSONObject().apply {
        put("model", model)
        put("voice", voice)
        put("input", text)
        put("response_format", "mp3")
        put("speed", speed.toDouble())
        if (model.startsWith("gpt-4o", ignoreCase = true)) {
          put(
            "instructions",
            "Speak like a warm, patient, natural English tutor. Enunciate every word clearly with gentle natural rhythm.",
          )
        }
      }

    val response =
      httpClient.post(url) {
        if (settings.apiKey.isNotBlank()) {
          header("Authorization", "Bearer ${settings.apiKey.trim()}")
        }
        contentType(ContentType.Application.Json)
        setBody(payload.toString())
      }

    if (!response.status.isSuccess()) {
      throw IllegalStateException("TTS HTTP ${response.status.value}")
    }
    return response.readRawBytes()
  }

  private suspend fun fetchElevenLabs(
    text: String,
    settings: NeuralTtsSettings,
  ): ByteArray {
    val voiceId = settings.elevenLabsVoiceId.ifBlank { NeuralTtsSettings.DEFAULT_ELEVENLABS_VOICE_ID }
    val url = "https://api.elevenlabs.io/v1/text-to-speech/$voiceId"
    val payload =
      JSONObject().apply {
        put("text", text)
        put("model_id", "eleven_flash_v2_5")
        put(
          "voice_settings",
          JSONObject().apply {
            put("stability", 0.55)
            put("similarity_boost", 0.78)
          },
        )
      }

    val response =
      httpClient.post(url) {
        header("xi-api-key", settings.elevenLabsApiKey.trim())
        header("Accept", "audio/mpeg")
        contentType(ContentType.Application.Json)
        setBody(payload.toString())
      }

    if (!response.status.isSuccess()) {
      throw IllegalStateException("ElevenLabs HTTP ${response.status.value}")
    }
    return response.readRawBytes()
  }

  private suspend fun playMp3File(file: File) =
    withContext(Dispatchers.Main) {
      stopActiveMediaPlayer()
      suspendCancellableCoroutine { cont ->
        val mp =
          MediaPlayer().apply {
            setAudioAttributes(
              AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
            )
            setDataSource(file.absolutePath)
            setOnCompletionListener { player ->
              player.release()
              if (activePlayer === player) activePlayer = null
              if (cont.isActive) cont.resume(Unit)
            }
            setOnErrorListener { player, what, _ ->
              player.release()
              if (activePlayer === player) activePlayer = null
              if (cont.isActive) {
                cont.resumeWithException(IllegalStateException("Audio decode error $what"))
              }
              true
            }
          }
        activePlayer = mp
        cont.invokeOnCancellation {
          stopActiveMediaPlayer()
        }
        try {
          mp.prepare()
          mp.start()
        } catch (e: Exception) {
          stopActiveMediaPlayer()
          if (cont.isActive) cont.resumeWithException(e)
        }
      }
    }

  private fun stopActiveMediaPlayer() {
    val player = activePlayer ?: return
    activePlayer = null
    try {
      if (player.isPlaying) player.stop()
    } catch (_: Exception) {}
    try {
      player.release()
    } catch (_: Exception) {}
  }

  override fun stop() {
    stopActiveMediaPlayer()
    systemFallback.stop()
  }

  fun release() {
    stop()
    httpClient.close()
    systemFallback.release()
  }

  private fun sha256(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }.take(32)
  }

  companion object {
    fun cacheSizeBytes(context: Context): Long {
      val dir = File(context.applicationContext.cacheDir, "shadowing_tts")
      if (!dir.exists()) return 0L
      return dir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    fun clearCache(context: Context) {
      val dir = File(context.applicationContext.cacheDir, "shadowing_tts")
      dir.listFiles()?.forEach { it.delete() }
    }
  }
}
