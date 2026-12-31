package echo.music.iad1tya.shadowing.localtts

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Runs downloaded **Piper VITS** or **Kokoro-82M** ONNX models completely offline using Echo
 * Music's already-bundled `onnxruntime-android` runtime.
 *
 * Follows Echo Music's `AGENT.md` memory hygiene policy: lazy session loading, serialized mutex
 * inference, and `memory.enable_memory_arena_shrinkage = cpu:0` after every run.
 */
class LocalOnnxTtsSpeaker(
  private val voiceManager: LocalVoiceManager,
) {
  private val mutex = Mutex()
  private val phonemizer = EnglishG2pPhonemizer(voiceManager.cmuDictFile)

  private var env: OrtEnvironment? = null
  private var session: OrtSession? = null
  private var loadedModelFile: String? = null
  private var loadedPiperConfig: PiperMeta? = null
  private var loadedKokoroVocab: Map<String, Long>? = null
  private var cachedVoicePackFile: String? = null
  private var cachedVoicePackFloats: FloatArray? = null

  private data class PiperMeta(
    val sampleRate: Int,
    val noiseScale: Float,
    val lengthScale: Float,
    val noiseW: Float,
    val phonemeIdMap: Map<String, LongArray>,
  )

  suspend fun synthesizeToWav(
    text: String,
    rate: Float,
    spec: LocalVoiceSpec,
  ): ByteArray =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        if (!voiceManager.isInstalled(spec)) {
          throw IllegalStateException("Voice model not downloaded yet.")
        }
        val mdlFile = voiceManager.modelFile(spec)
        val cfgFile = voiceManager.configFile(spec)
        ensureSession(mdlFile, cfgFile, spec)

        val activeEnv = env ?: throw IllegalStateException("ONNX runtime unavailable")
        val activeSession = session ?: throw IllegalStateException("Voice session unavailable")
        val clampedSpeed = rate.coerceIn(0.6f, 1.35f)

        val (pcmFloats, sampleRate) =
          if (spec.modelFileName.startsWith("kokoro")) {
            runKokoro(activeEnv, activeSession, text, clampedSpeed, spec)
          } else {
            runPiper(activeEnv, activeSession, text, clampedSpeed)
          }

        if (pcmFloats.isEmpty()) throw IllegalStateException("Empty local voice output")
        encodeFloatPcmAsWav16Mono(pcmFloats, sampleRate)
      }
    }

  private fun ensureSession(mdlFile: File, cfgFile: File, spec: LocalVoiceSpec) {
    if (session != null && loadedModelFile == mdlFile.absolutePath) return
    releaseSessionLocked()

    val ortEnv = env ?: OrtEnvironment.getEnvironment().also { env = it }
    val opts =
      OrtSession.SessionOptions().apply {
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
      }
    val ortSession =
      try {
        ortEnv.createSession(mdlFile.absolutePath, opts)
      } finally {
        opts.close()
      }

    if (spec.modelFileName.startsWith("kokoro")) {
      loadedKokoroVocab = parseKokoroVocab(cfgFile)
      loadedPiperConfig = null
    } else {
      loadedPiperConfig = parsePiperMeta(cfgFile)
      loadedKokoroVocab = null
    }

    session = ortSession
    loadedModelFile = mdlFile.absolutePath
  }

  private fun runPiper(
    env: OrtEnvironment,
    session: OrtSession,
    text: String,
    speed: Float,
  ): Pair<FloatArray, Int> {
    val meta = loadedPiperConfig ?: throw IllegalStateException("Missing Piper config")
    val ipa = phonemizer.toIpa(text, forKokoro = false)
    val idMap = meta.phonemeIdMap

    val ids = ArrayList<Long>(ipa.length * 2 + 4)
    val padId = idMap["_"]?.firstOrNull() ?: 0L
    val bosId = idMap["^"]?.firstOrNull() ?: 1L
    val eosId = idMap["$"]?.firstOrNull() ?: 2L

    ids.add(bosId)
    ids.add(padId)
    for (ch in ipa) {
      val mapped = idMap[ch.toString()] ?: continue
      for (tokenId in mapped) {
        ids.add(tokenId)
      }
      ids.add(padId)
    }
    ids.add(eosId)

    val idArray = ids.toLongArray()
    val lengthScale = (meta.lengthScale / speed).coerceIn(0.6f, 1.8f)

    val inputTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(idArray), longArrayOf(1L, idArray.size.toLong()))
    val lengthsTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(idArray.size.toLong())), longArrayOf(1L))
    val scalesTensor =
      OnnxTensor.createTensor(
        env,
        FloatBuffer.wrap(floatArrayOf(meta.noiseScale, lengthScale, meta.noiseW)),
        longArrayOf(3L),
      )

    val runOptions = OrtSession.RunOptions().apply {
      addRunConfigEntry("memory.enable_memory_arena_shrinkage", "cpu:0")
    }

    try {
      val inputs =
        mapOf(
          "input" to inputTensor,
          "input_lengths" to lengthsTensor,
          "scales" to scalesTensor,
        )
      session.run(inputs, runOptions).use { result ->
        val rawOutput = result[0].value
        val pcm = flattenFloatOutput(rawOutput)
        return pcm to meta.sampleRate
      }
    } finally {
      inputTensor.close()
      lengthsTensor.close()
      scalesTensor.close()
      runOptions.close()
    }
  }

  private fun runKokoro(
    env: OrtEnvironment,
    session: OrtSession,
    text: String,
    speed: Float,
    spec: LocalVoiceSpec,
  ): Pair<FloatArray, Int> {
    val vocab = loadedKokoroVocab ?: throw IllegalStateException("Missing Kokoro vocab")
    val packFile = voiceManager.voicePackFile(spec) ?: throw IllegalStateException("Missing Kokoro voice pack")
    val voiceFloats = loadVoicePack(packFile)

    val ipa = phonemizer.toIpa(text, forKokoro = true)
    val phonemeIds = ArrayList<Long>(ipa.length + 2)
    for (ch in ipa) {
      val id = vocab[ch.toString()] ?: continue
      phonemeIds.add(id)
      if (phonemeIds.size >= 508) break // Kokoro voice pack has 510 rows
    }
    if (phonemeIds.isEmpty()) throw IllegalStateException("No phonemes produced")

    // Kokoro expects leading and trailing 0 padding token
    val paddedIds = LongArray(phonemeIds.size + 2)
    for (i in phonemeIds.indices) {
      paddedIds[i + 1] = phonemeIds[i]
    }

    val styleRow = (phonemeIds.size - 1).coerceIn(0, 509)
    val styleVec = FloatArray(256)
    val offset = styleRow * 256
    if (offset + 256 > voiceFloats.size) {
      throw IllegalStateException("Voice style file is incomplete or corrupted. Please re-download it.")
    }
    System.arraycopy(voiceFloats, offset, styleVec, 0, 256)

    // Read actual input name (`input_ids` in onnx-community v1.0, `tokens` in some older exports)
    val tokenInputName = if (session.inputNames.contains("input_ids")) "input_ids" else session.inputNames.first()
    val idsTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(paddedIds), longArrayOf(1L, paddedIds.size.toLong()))
    val styleTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(styleVec), longArrayOf(1L, 256L))
    val speedTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(speed)), longArrayOf(1L))
    val runOptions = OrtSession.RunOptions().apply {
      addRunConfigEntry("memory.enable_memory_arena_shrinkage", "cpu:0")
    }

    try {
      val inputs =
        mapOf(
          tokenInputName to idsTensor,
          "style" to styleTensor,
          "speed" to speedTensor,
        )
      session.run(inputs, runOptions).use { result ->
        val pcm = flattenFloatOutput(result[0].value)
        return pcm to spec.defaultSampleRate
      }
    } finally {
      idsTensor.close()
      styleTensor.close()
      speedTensor.close()
      runOptions.close()
    }
  }

  private fun loadVoicePack(file: File): FloatArray {
    if (cachedVoicePackFile == file.absolutePath && cachedVoicePackFloats != null) {
      return cachedVoicePackFloats!!
    }
    val bytes = file.readBytes()
    val floatBuf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
    val arr = FloatArray(floatBuf.remaining())
    floatBuf.get(arr)
    cachedVoicePackFile = file.absolutePath
    cachedVoicePackFloats = arr
    return arr
  }

  private fun parsePiperMeta(cfgFile: File): PiperMeta {
    val json = JSONObject(cfgFile.readText(Charsets.UTF_8))
    val sampleRate = json.optJSONObject("audio")?.optInt("sample_rate", 22_050) ?: 22_050
    val inf = json.optJSONObject("inference")
    val noiseScale = inf?.optDouble("noise_scale", 0.667)?.toFloat() ?: 0.667f
    val lengthScale = inf?.optDouble("length_scale", 1.0)?.toFloat() ?: 1.0f
    val noiseW = inf?.optDouble("noise_w", 0.8)?.toFloat() ?: 0.8f
    val mapObj = json.getJSONObject("phoneme_id_map")
    val map = HashMap<String, LongArray>()
    val keys = mapObj.keys()
    while (keys.hasNext()) {
      val key = keys.next()
      val arr = mapObj.getJSONArray(key)
      val longs = LongArray(arr.length()) { arr.getLong(it) }
      map[key] = longs
    }
    return PiperMeta(sampleRate, noiseScale, lengthScale, noiseW, map)
  }

  private fun parseKokoroVocab(cfgFile: File): Map<String, Long> {
    val json = JSONObject(cfgFile.readText(Charsets.UTF_8))
    val vocabObj =
      json.optJSONObject("model")?.optJSONObject("vocab")
        ?: json.optJSONObject("vocab")
        ?: throw IllegalStateException("Invalid Kokoro tokenizer file")
    val map = HashMap<String, Long>()
    val keys = vocabObj.keys()
    while (keys.hasNext()) {
      val k = keys.next()
      map[k] = vocabObj.getLong(k)
    }
    return map
  }

  private fun flattenFloatOutput(value: Any?): FloatArray {
    fun count(v: Any?): Int =
      when (v) {
        is FloatArray -> v.size
        is Array<*> -> v.sumOf { count(it) }
        else -> 0
      }
    val total = count(value)
    val out = FloatArray(total)
    var pos = 0
    fun copy(v: Any?) {
      when (v) {
        is FloatArray -> {
          System.arraycopy(v, 0, out, pos, v.size)
          pos += v.size
        }
        is Array<*> -> v.forEach { copy(it) }
      }
    }
    copy(value)
    return out
  }

  private fun encodeFloatPcmAsWav16Mono(samples: FloatArray, sampleRate: Int): ByteArray {
    val pcmBytes = ByteArray(samples.size * 2)
    val pcmBuf = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
    for (s in samples) {
      val clamped = s.coerceIn(-1f, 1f)
      val intSample = (clamped * 32767f).toInt().toShort()
      pcmBuf.putShort(intSample)
    }
    val byteRate = sampleRate * 2
    val out = ByteArrayOutputStream(44 + pcmBytes.size)
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    header.put("RIFF".toByteArray(Charsets.US_ASCII))
    header.putInt(36 + pcmBytes.size)
    header.put("WAVE".toByteArray(Charsets.US_ASCII))
    header.put("fmt ".toByteArray(Charsets.US_ASCII))
    header.putInt(16)
    header.putShort(1)
    header.putShort(1)
    header.putInt(sampleRate)
    header.putInt(byteRate)
    header.putShort(2)
    header.putShort(16)
    header.put("data".toByteArray(Charsets.US_ASCII))
    header.putInt(pcmBytes.size)
    out.write(header.array())
    out.write(pcmBytes)
    return out.toByteArray()
  }

  private fun releaseSessionLocked() {
    runCatching { session?.close() }
    session = null
    loadedModelFile = null
    loadedPiperConfig = null
    loadedKokoroVocab = null
    cachedVoicePackFile = null
    cachedVoicePackFloats = null
  }

  suspend fun invalidateCache() {
    mutex.withLock {
      releaseSessionLocked()
      phonemizer.clearMemory()
    }
  }

  fun release() {
    releaseSessionLocked()
    phonemizer.clearMemory()
  }
}
