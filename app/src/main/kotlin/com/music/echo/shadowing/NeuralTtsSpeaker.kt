package echo.music.iad1tya.shadowing

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Base64
import echo.music.iad1tya.lyrics.shadowing.ShadowingTtsEngine
import echo.music.iad1tya.lyrics.shadowing.SpeechSpeaker
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import echo.music.iad1tya.shadowing.localtts.LocalOnnxTtsSpeaker
import echo.music.iad1tya.shadowing.localtts.LocalVoiceCatalog
import echo.music.iad1tya.shadowing.localtts.LocalVoiceManager
import org.json.JSONArray
import org.json.JSONObject

data class NeuralTtsSettings(
  val engine: ShadowingTtsEngine = ShadowingTtsEngine.SYSTEM_TTS,
  val localVoiceId: String = "en_US-lessac-medium",
  val baseUrl: String = DEFAULT_OPENAI_SPEECH_URL,
  val apiKey: String = "",
  val model: String = DEFAULT_OPENAI_TTS_MODEL,
  val voice: String = DEFAULT_OPENAI_TTS_VOICE,
  val geminiApiKey: String = "",
  val geminiModel: String = DEFAULT_GEMINI_TTS_MODEL,
  val geminiVoice: String = DEFAULT_GEMINI_TTS_VOICE,
  val elevenLabsApiKey: String = "",
  val elevenLabsVoiceId: String = DEFAULT_ELEVENLABS_VOICE_ID,
) {
  companion object {
    const val DEFAULT_OPENAI_SPEECH_URL = "https://api.openai.com/v1/audio/speech"
    const val DEFAULT_OPENAI_TTS_MODEL = "gpt-4o-mini-tts"
    const val DEFAULT_OPENAI_TTS_VOICE = "coral"
    const val DEFAULT_GEMINI_TTS_MODEL = "gemini-2.5-flash-preview-tts"
    const val DEFAULT_GEMINI_TTS_VOICE = "Kore"
    const val DEFAULT_ELEVENLABS_VOICE_ID = "EXAVITQu4vr4xnSDxMaL"

    val OPENAI_VOICES = listOf("coral", "sage", "nova", "alloy", "shimmer", "echo", "onyx", "fable")
    val GEMINI_VOICES = listOf("Kore", "Zephyr", "Aoede", "Puck", "Charon", "Leda", "Fenrir", "Orus")
  }
}

/**
 * Human-like neural TTS engine built with Ktor + local ONNX Runtime (Piper / Kokoro-82M) +
 * audio caching + automatic fallback to [AndroidTtsSpeaker].
 */
class NeuralTtsSpeaker(
  context: Context,
  private val systemFallback: AndroidTtsSpeaker,
  private val settingsProvider: () -> NeuralTtsSettings,
  private val localVoiceManager: LocalVoiceManager? = null,
  private val localOnnxSpeaker: LocalOnnxTtsSpeaker? = null,
) : SpeechSpeaker {

  private val audioFocusHelper = ShadowingAudioFocusHelper(context) { stopActiveMediaPlayer() }
  private val cacheDir = File(context.applicationContext.cacheDir, "shadowing_tts").apply { mkdirs() }
  private val httpClient =
    HttpClient(OkHttp) {
      install(HttpTimeout) {
        connectTimeoutMillis = 12_000
        requestTimeoutMillis = 30_000
        socketTimeoutMillis = 25_000
      }
    }

  private val _activeVoiceLabel = MutableStateFlow("System Voice")
  val activeVoiceLabel: StateFlow<String> = _activeVoiceLabel.asStateFlow()

  private val _lastFallbackReason = MutableStateFlow<String?>(null)
  val lastFallbackReason: StateFlow<String?> = _lastFallbackReason.asStateFlow()

  @Volatile private var activePlayer: MediaPlayer? = null
  @Volatile private var activeContinuation: kotlinx.coroutines.CancellableContinuation<Unit>? = null

  override suspend fun speak(
    text: String,
    rate: Float,
    voiceName: String?,
  ) = speakWithSettings(text, rate, voiceName, settingsOverride = null)

  suspend fun speakWithSettings(
    text: String,
    rate: Float,
    voiceName: String?,
    settingsOverride: NeuralTtsSettings? = null,
  ) {
    val cleanText = text.trim()
    if (cleanText.isEmpty()) return

    val settings = settingsOverride ?: settingsProvider()
    val effectiveEngine = resolveEffectiveEngine(settings)

    if (effectiveEngine == ShadowingTtsEngine.SYSTEM_TTS) {
      _activeVoiceLabel.value = "System Voice"
      _lastFallbackReason.value =
        when (settings.engine) {
          ShadowingTtsEngine.PIPER_LOCAL, ShadowingTtsEngine.KOKORO_LOCAL ->
            "Download your offline voice model in Settings → Shadowing Practice to switch off System Voice."
          ShadowingTtsEngine.SYSTEM_TTS -> null
          else -> "Add your voice API key in Settings → Shadowing Practice to switch to the neural voice."
        }
      systemFallback.speak(cleanText, rate, voiceName)
      return
    }

    val cacheFile =
      try {
        fetchOrLoadCachedAudio(cleanText, rate, settings, effectiveEngine)
      } catch (cancel: kotlinx.coroutines.CancellationException) {
        throw cancel
      } catch (err: Exception) {
        _activeVoiceLabel.value = "System Voice"
        _lastFallbackReason.value = friendlyTtsError(err, effectiveEngine)
        systemFallback.speak(cleanText, rate, voiceName)
        return
      }

    _lastFallbackReason.value = null
    playAudioFile(cacheFile)
  }

  private fun friendlyTtsError(err: Exception, engine: ShadowingTtsEngine): String {
    if (engine == ShadowingTtsEngine.PIPER_LOCAL || engine == ShadowingTtsEngine.KOKORO_LOCAL) {
      return "Offline neural voice couldn't synthesize that line — using System Voice for now."
    }
    val msg = err.message.orEmpty()
    return when {
      msg.contains("https://", ignoreCase = true) || msg.contains("blocked endpoint", ignoreCase = true) ->
        msg
      msg.contains("401") || msg.contains("403") ->
        "Voice API key was rejected. Check Settings → Shadowing Practice. Using System Voice."
      msg.contains("429") ->
        "Voice rate limit reached for this minute. Using System Voice for now."
      msg.contains("timeout", ignoreCase = true) ->
        "Voice server took too long to reply. Using System Voice for now."
      msg.contains("Unable to resolve host", ignoreCase = true) ||
        msg.contains("UnknownHost", ignoreCase = true) ->
        "No internet for cloud voice — using offline System Voice."
      else ->
        "Could not load neural voice right now. Using System Voice instead."
    }
  }

  private fun resolveEffectiveEngine(settings: NeuralTtsSettings): ShadowingTtsEngine =
    when (settings.engine) {
      ShadowingTtsEngine.PIPER_LOCAL, ShadowingTtsEngine.KOKORO_LOCAL -> {
        val manager = localVoiceManager
        val spec = LocalVoiceCatalog.findById(settings.localVoiceId)?.takeIf { it.engine == settings.engine }
          ?: LocalVoiceCatalog.defaultForEngine(settings.engine)
        if (manager != null && localOnnxSpeaker != null && manager.isInstalled(spec)) {
          settings.engine
        } else {
          ShadowingTtsEngine.SYSTEM_TTS
        }
      }
      ShadowingTtsEngine.GEMINI_TTS ->
        if (settings.geminiApiKey.isNotBlank()) ShadowingTtsEngine.GEMINI_TTS
        else ShadowingTtsEngine.SYSTEM_TTS
      ShadowingTtsEngine.OPENAI_COMPATIBLE ->
        if (settings.apiKey.isNotBlank() || ShadowingSecurity.isLocalEndpoint(settings.baseUrl)) {
          ShadowingTtsEngine.OPENAI_COMPATIBLE
        } else {
          ShadowingTtsEngine.SYSTEM_TTS
        }
      ShadowingTtsEngine.ELEVENLABS ->
        if (settings.elevenLabsApiKey.isNotBlank()) ShadowingTtsEngine.ELEVENLABS
        else ShadowingTtsEngine.SYSTEM_TTS
      ShadowingTtsEngine.SYSTEM_TTS -> ShadowingTtsEngine.SYSTEM_TTS
    }

  private suspend fun fetchOrLoadCachedAudio(
    text: String,
    rate: Float,
    settings: NeuralTtsSettings,
    engine: ShadowingTtsEngine,
  ): File =
    withContext(Dispatchers.IO) {
      val clampedSpeed = rate.coerceIn(0.6f, 1.3f)
      val localSpec =
        if (engine == ShadowingTtsEngine.PIPER_LOCAL || engine == ShadowingTtsEngine.KOKORO_LOCAL) {
          LocalVoiceCatalog.findById(settings.localVoiceId)?.takeIf { it.engine == engine }
            ?: LocalVoiceCatalog.defaultForEngine(engine)
        } else {
          null
        }
      val ext =
        when (engine) {
          ShadowingTtsEngine.GEMINI_TTS,
          ShadowingTtsEngine.PIPER_LOCAL,
          ShadowingTtsEngine.KOKORO_LOCAL,
          -> "wav"
          else -> "mp3"
        }
      val cacheKey =
        sha256(
          when (engine) {
            ShadowingTtsEngine.PIPER_LOCAL, ShadowingTtsEngine.KOKORO_LOCAL ->
              "local|${localSpec?.id}|$clampedSpeed|$text"
            ShadowingTtsEngine.GEMINI_TTS ->
              "gem|${settings.geminiModel}|${settings.geminiVoice}|$clampedSpeed|$text"
            ShadowingTtsEngine.OPENAI_COMPATIBLE ->
              "oai|${settings.baseUrl}|${settings.model}|${settings.voice}|$clampedSpeed|$text"
            ShadowingTtsEngine.ELEVENLABS ->
              "el|${settings.elevenLabsVoiceId}|$clampedSpeed|$text"
            ShadowingTtsEngine.SYSTEM_TTS -> text
          },
        )
      val file = File(cacheDir, "$cacheKey.$ext")
      if (file.exists() && file.length() > 128L) {
        _activeVoiceLabel.value = labelFor(engine, settings, localSpec?.displayName)
        return@withContext file
      }

      val bytes =
        when (engine) {
          ShadowingTtsEngine.PIPER_LOCAL, ShadowingTtsEngine.KOKORO_LOCAL -> {
            val runner = localOnnxSpeaker ?: throw IllegalStateException("Local engine unavailable")
            val spec = localSpec ?: throw IllegalStateException("Local voice not found")
            runner.synthesizeToWav(text, clampedSpeed, spec)
          }
          ShadowingTtsEngine.GEMINI_TTS -> fetchGeminiTtsWav(text, clampedSpeed, settings)
          ShadowingTtsEngine.OPENAI_COMPATIBLE -> fetchOpenAiCompatible(text, clampedSpeed, settings)
          ShadowingTtsEngine.ELEVENLABS -> fetchElevenLabs(text, clampedSpeed, settings)
          ShadowingTtsEngine.SYSTEM_TTS -> ByteArray(0)
        }

      if (bytes.size < 128) throw IllegalStateException("Empty voice audio")

      val tmp = File.createTempFile("${cacheKey}_", ".tmp", cacheDir)
      try {
        tmp.writeBytes(bytes)
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
          tmp.copyTo(file, overwrite = true)
          tmp.delete()
        }
      } catch (e: Exception) {
        tmp.delete()
        throw e
      }

      _activeVoiceLabel.value = labelFor(engine, settings, localSpec?.displayName)
      file
    }

  private fun labelFor(
    engine: ShadowingTtsEngine,
    settings: NeuralTtsSettings,
    localName: String?,
  ): String =
    when (engine) {
      ShadowingTtsEngine.PIPER_LOCAL -> localName?.substringAfter("• ")?.substringBefore(" (")?.let { "Piper • $it" } ?: "Piper Offline"
      ShadowingTtsEngine.KOKORO_LOCAL -> localName?.substringAfter("• ")?.substringBefore(" (")?.let { "Kokoro • $it" } ?: "Kokoro Offline"
      ShadowingTtsEngine.GEMINI_TTS -> "Gemini • ${settings.geminiVoice}"
      ShadowingTtsEngine.ELEVENLABS -> "ElevenLabs"
      ShadowingTtsEngine.OPENAI_COMPATIBLE -> "Neural • ${settings.voice}"
      ShadowingTtsEngine.SYSTEM_TTS -> "System Voice"
    }

  private suspend fun fetchGeminiTtsWav(
    text: String,
    speed: Float,
    settings: NeuralTtsSettings,
  ): ByteArray {
    val model = settings.geminiModel.trim().ifBlank { NeuralTtsSettings.DEFAULT_GEMINI_TTS_MODEL }
    val voice = settings.geminiVoice.trim().ifBlank { NeuralTtsSettings.DEFAULT_GEMINI_TTS_VOICE }
    val encodedModel = model.encodeURLPathPart()
    val url =
      "https://generativelanguage.googleapis.com/v1beta/models/$encodedModel:generateContent"
    val paceHint =
      when {
        speed < 0.85f -> "slowly and very clearly"
        speed > 1.05f -> "at a brisk, natural pace"
        else -> "clearly and naturally"
      }

    val payload =
      JSONObject().apply {
        put(
          "contents",
          JSONArray().put(
            JSONObject().put(
              "parts",
              JSONArray().put(
                JSONObject().put(
                  "text",
                  "Read this aloud $paceHint like a warm, patient English tutor: $text",
                ),
              ),
            ),
          ),
        )
        put(
          "generationConfig",
          JSONObject().apply {
            put("responseModalities", JSONArray().put("AUDIO"))
            put(
              "speechConfig",
              JSONObject().put(
                "voiceConfig",
                JSONObject().put(
                  "prebuiltVoiceConfig",
                  JSONObject().put("voiceName", voice),
                ),
              ),
            )
          },
        )
      }

    val response =
      httpClient.post(url) {
        header("x-goog-api-key", settings.geminiApiKey.trim())
        contentType(ContentType.Application.Json)
        setBody(payload.toString())
      }
    val bodyText = response.bodyAsText()
    if (!response.status.isSuccess()) {
      throw IllegalStateException("HTTP ${response.status.value}")
    }

    val json = JSONObject(bodyText)
    val inlineData =
      json
        .optJSONArray("candidates")
        ?.optJSONObject(0)
        ?.optJSONObject("content")
        ?.optJSONArray("parts")
        ?.optJSONObject(0)
        ?.optJSONObject("inlineData")
        ?: throw IllegalStateException("No audio returned")

    val b64 = inlineData.optString("data")
    val mimeType = inlineData.optString("mimeType", "audio/L16;rate=24000")
    val rawBytes = Base64.decode(b64, Base64.DEFAULT)

    // Gemini TTS returns raw PCM L16 24kHz mono — wrap with WAV header for MediaPlayer
    return if (mimeType.contains("wav", ignoreCase = true) || mimeType.contains("mpeg", ignoreCase = true)) {
      rawBytes
    } else {
      val sampleRate =
        Regex("""rate=(\d+)""").find(mimeType)?.groupValues?.get(1)?.toIntOrNull() ?: 24_000
      wrapPcm16MonoAsWav(rawBytes, sampleRate)
    }
  }

  private fun wrapPcm16MonoAsWav(pcm: ByteArray, sampleRate: Int): ByteArray {
    val byteRate = sampleRate * 2 // 16-bit mono
    val out = ByteArrayOutputStream(44 + pcm.size)
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    header.put("RIFF".toByteArray(Charsets.US_ASCII))
    header.putInt(36 + pcm.size)
    header.put("WAVE".toByteArray(Charsets.US_ASCII))
    header.put("fmt ".toByteArray(Charsets.US_ASCII))
    header.putInt(16) // PCM chunk size
    header.putShort(1) // PCM format
    header.putShort(1) // mono
    header.putInt(sampleRate)
    header.putInt(byteRate)
    header.putShort(2) // block align
    header.putShort(16) // bits per sample
    header.put("data".toByteArray(Charsets.US_ASCII))
    header.putInt(pcm.size)
    out.write(header.array())
    out.write(pcm)
    return out.toByteArray()
  }

  private suspend fun fetchOpenAiCompatible(
    text: String,
    speed: Float,
    settings: NeuralTtsSettings,
  ): ByteArray {
    val url = settings.baseUrl.trim().ifBlank { NeuralTtsSettings.DEFAULT_OPENAI_SPEECH_URL }
    ShadowingSecurity.validateEndpointUrl(url)?.let { err ->
      throw IllegalStateException(err)
    }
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
      throw IllegalStateException("HTTP ${response.status.value}")
    }
    return response.readRawBytes()
  }

  private suspend fun fetchElevenLabs(
    text: String,
    speed: Float,
    settings: NeuralTtsSettings,
  ): ByteArray {
    val voiceId = settings.elevenLabsVoiceId.trim().ifBlank { NeuralTtsSettings.DEFAULT_ELEVENLABS_VOICE_ID }
    val encodedVoiceId = voiceId.encodeURLPathPart()
    val url = "https://api.elevenlabs.io/v1/text-to-speech/$encodedVoiceId"
    val elevenSpeed = speed.coerceIn(0.7f, 1.2f)
    val payload =
      JSONObject().apply {
        put("text", text)
        put("model_id", "eleven_flash_v2_5")
        put(
          "voice_settings",
          JSONObject().apply {
            put("stability", 0.55)
            put("similarity_boost", 0.78)
            put("speed", elevenSpeed.toDouble())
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
      throw IllegalStateException("HTTP ${response.status.value}")
    }
    return response.readRawBytes()
  }

  private suspend fun playAudioFile(file: File) =
    withContext(Dispatchers.Main) {
      stopActiveMediaPlayer()
      if (!audioFocusHelper.requestFocus()) {
        throw IllegalStateException("Audio focus unavailable — shadowing paused.")
      }
      try {
        suspendCancellableCoroutine { cont ->
          activeContinuation = cont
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
                if (activeContinuation === cont) activeContinuation = null
                audioFocusHelper.abandonFocus()
                if (cont.isActive) cont.resume(Unit)
              }
              setOnErrorListener { player, _, _ ->
                player.release()
                if (activePlayer === player) activePlayer = null
                if (activeContinuation === cont) activeContinuation = null
                audioFocusHelper.abandonFocus()
                if (cont.isActive) {
                  cont.resumeWithException(IllegalStateException("Could not play cached voice audio."))
                }
                true
              }
            }
          activePlayer = mp
          cont.invokeOnCancellation { stopActiveMediaPlayer() }
          try {
            mp.prepare()
            mp.start()
          } catch (e: Exception) {
            stopActiveMediaPlayer()
            if (cont.isActive) cont.resumeWithException(e)
          }
        }
      } finally {
        if (activePlayer == null) audioFocusHelper.abandonFocus()
      }
    }

  private fun stopActiveMediaPlayer() {
    val player = activePlayer
    val cont = activeContinuation
    activePlayer = null
    activeContinuation = null
    if (player != null) {
      try {
        if (player.isPlaying) player.stop()
      } catch (_: Exception) {}
      try {
        player.release()
      } catch (_: Exception) {}
    }
    audioFocusHelper.abandonFocus()
    if (cont != null && cont.isActive) {
      cont.cancel()
    }
  }

  fun clearFallbackReason() {
    _lastFallbackReason.value = null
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
