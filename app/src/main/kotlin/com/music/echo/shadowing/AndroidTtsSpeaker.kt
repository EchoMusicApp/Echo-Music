package echo.music.iad1tya.shadowing

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import echo.music.iad1tya.lyrics.shadowing.SpeechSpeaker
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

data class TtsVoiceOption(
  val name: String,
  val displayLabel: String,
  val isOffline: Boolean,
)

/**
 * Android built-in [TextToSpeech] implementation of [SpeechSpeaker].
 * Uses [AudioAttributes.USAGE_MEDIA] so speech routes cleanly to Bluetooth earbuds and headphones
 * at the same media volume slider as music playback.
 */
class AndroidTtsSpeaker(context: Context) : SpeechSpeaker {

  private val audioFocusHelper = ShadowingAudioFocusHelper(context) { stop() }
  private val initDeferred = CompletableDeferred<Boolean>()
  private val pendingUtterances = ConcurrentHashMap<String, CancellableContinuation<Unit>>()
  private val voiceMap = ConcurrentHashMap<String, Voice>()

  private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
  val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

  private val _isReady = MutableStateFlow(false)
  val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

  private val _initError = MutableStateFlow<String?>(null)
  val initError: StateFlow<String?> = _initError.asStateFlow()

  private var tts: TextToSpeech? = null

  init {
    tts =
      TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
          configureEngine()
          _isReady.value = true
          _initError.value = null
          initDeferred.complete(true)
        } else {
          _isReady.value = false
          _initError.value =
            "Android Text-to-Speech unavailable (status $status). Check device TTS settings."
          initDeferred.complete(false)
        }
      }
  }

  private fun configureEngine() {
    val engine = tts ?: return
    engine.setAudioAttributes(
      AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build(),
    )
    engine.language = Locale.US

    engine.setOnUtteranceProgressListener(
      object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
          val id = utteranceId ?: return
          pendingUtterances.remove(id)?.let { cont ->
            if (cont.isActive) cont.resume(Unit)
          }
          if (pendingUtterances.isEmpty()) audioFocusHelper.abandonFocus()
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
          val id = utteranceId ?: return
          pendingUtterances.remove(id)?.let { cont ->
            if (cont.isActive) {
              cont.resumeWithException(IllegalStateException("TTS failed to speak this sentence."))
            }
          }
          if (pendingUtterances.isEmpty()) audioFocusHelper.abandonFocus()
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
          val id = utteranceId ?: return
          pendingUtterances.remove(id)?.let { cont ->
            if (cont.isActive) {
              cont.resumeWithException(IllegalStateException("TTS error code $errorCode."))
            }
          }
          if (pendingUtterances.isEmpty()) audioFocusHelper.abandonFocus()
        }

        override fun onStop(utteranceId: String?, interrupted: Boolean) {
          val id = utteranceId ?: return
          pendingUtterances.remove(id)?.let { cont ->
            if (cont.isActive) cont.cancel()
          }
          if (pendingUtterances.isEmpty()) audioFocusHelper.abandonFocus()
        }
      },
    )

    val voices = runCatching { engine.voices }.getOrNull().orEmpty()
    val englishVoices =
      voices
        .filter { it.locale.language.equals("en", ignoreCase = true) }
        .sortedWith(
          compareByDescending<Voice> { it.quality }
            .thenByDescending { it.name.contains("neural", ignoreCase = true) || it.name.contains("tpd", ignoreCase = true) }
            .thenByDescending { it.locale.country.equals("US", ignoreCase = true) || it.locale.country.equals("GB", ignoreCase = true) }
            .thenByDescending { !it.isNetworkConnectionRequired }
            .thenBy { it.name },
        )

    voiceMap.clear()
    _availableVoices.value =
      englishVoices.take(24).map { voice ->
        voiceMap[voice.name] = voice
        val region = voice.locale.displayCountry.ifBlank { voice.locale.displayLanguage }
        val mode = if (voice.isNetworkConnectionRequired) "HQ Online" else "Offline"
        val shortId = voice.name.substringAfterLast('-').take(12)
        TtsVoiceOption(
          name = voice.name,
          displayLabel = "English ($region) • $mode • $shortId",
          isOffline = !voice.isNetworkConnectionRequired,
        )
      }
  }

  override suspend fun speak(
    text: String,
    rate: Float,
    voiceName: String?,
  ) {
    val ready = kotlinx.coroutines.withTimeoutOrNull(5_000L) { initDeferred.await() }
    if (ready != true) {
      throw IllegalStateException(_initError.value ?: "Android Text-to-Speech took too long to start.")
    }
    if (!audioFocusHelper.requestFocus()) {
      throw IllegalStateException("Audio focus unavailable — shadowing paused.")
    }

    val engine = tts ?: throw IllegalStateException("TTS engine not initialized.")
    val utteranceId = "echo-shadow-${UUID.randomUUID()}"

    try {
      withContext(Dispatchers.Main) {
        val selectedVoice =
          voiceName?.let { voiceMap[it] }
            ?: _availableVoices.value.firstOrNull()?.let { voiceMap[it.name] }
        if (selectedVoice != null) {
          engine.voice = selectedVoice
        } else {
          engine.language = Locale.US
        }
        engine.setSpeechRate(rate.coerceIn(0.5f, 1.5f))
        engine.setPitch(1.0f)
      }

      suspendCancellableCoroutine { continuation ->
        pendingUtterances[utteranceId] = continuation
        continuation.invokeOnCancellation {
          pendingUtterances.remove(utteranceId)
          engine.stop()
          if (pendingUtterances.isEmpty()) audioFocusHelper.abandonFocus()
        }

        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
          pendingUtterances.remove(utteranceId)
          if (pendingUtterances.isEmpty()) audioFocusHelper.abandonFocus()
          if (continuation.isActive) {
            continuation.resumeWithException(IllegalStateException("Could not queue TTS utterance."))
          }
        }
      }
    } finally {
      if (pendingUtterances.isEmpty()) audioFocusHelper.abandonFocus()
    }
  }

  override fun stop() {
    val pending = pendingUtterances.values.toList()
    pendingUtterances.clear()
    tts?.stop()
    audioFocusHelper.abandonFocus()
    pending.forEach { if (it.isActive) it.cancel() }
  }

  fun release() {
    stop()
    tts?.shutdown()
    tts = null
  }
}
