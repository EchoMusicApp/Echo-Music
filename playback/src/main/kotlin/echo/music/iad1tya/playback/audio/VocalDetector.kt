package echo.music.iad1tya.playback.audio

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import echo.music.iad1tya.playback.mix.Resampler
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.LongBuffer
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/** Where a stretch of audio has a voice (singing, rap), as ms ranges from its start. */
interface VocalDetector {
  fun vocals(
    pcm: MonoPcm,
    shouldCancel: () -> Boolean = { false },
    stopAfterFirstLongMs: Long = 0L,
    breaths: MutableList<Long>? = null,
  ): List<LongRange>
}

/**
 * Silero VAD (MIT) on ONNX Runtime: a small voice activity model, 32 ms steps at 16 kHz. Made for
 * speech, it finds rap well and singing mostly; what the mix needs is where a song's last line ends
 * and the next one's first line starts, so two voices are never laid over each other.
 */
class SileroVocalDetector(model: ByteArray) : VocalDetector, Closeable {
  private val env = OrtEnvironment.getEnvironment()
  private val lock = ReentrantReadWriteLock()
  @Volatile private var closed = false
  private val sessionOptions =
    OrtSession.SessionOptions().apply {
      setIntraOpNumThreads(1)
      setCPUArenaAllocator(false)
      addConfigEntry("session.intra_op.allow_spinning", "0")
    }
  private val session = env.createSession(model, sessionOptions)

  override fun vocals(
    pcm: MonoPcm,
    shouldCancel: () -> Boolean,
    stopAfterFirstLongMs: Long,
    breaths: MutableList<Long>?,
  ): List<LongRange> = lock.read {
    if (closed || pcm.samples.size < pcm.sampleRate || shouldCancel()) return emptyList()
    val x =
      if (pcm.sampleRate == RATE) pcm.samples
      else Resampler(pcm.sampleRate, RATE, 1).let { it.process(pcm.samples, 0, pcm.samples.size) }
    val state = FloatArray(STATE_SIZE)
    val context = FloatArray(CONTEXT)
    val input = FloatArray(CONTEXT + CHUNK)
    val inBuf =
      ByteBuffer.allocateDirect(input.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    val stateBuf =
      ByteBuffer.allocateDirect(state.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    val inShape = longArrayOf(1, (CONTEXT + CHUNK).toLong())
    val stShape = longArrayOf(2, 1, 128)
    val stepMs = CHUNK * 1000.0 / RATE
    val outRanges = ArrayList<LongRange>()
    var segStart = -1
    var segLastOn = -1
    // A dip of the voice inside a line too short to end it (300 ms): a breath between two phrases, the
    // place a switch may fall without cutting words ("Sipario", sung on without a pause, breathes once
    // at 94.3 s, 2 s after the end of its part). Two steps (64 ms) at least.
    var dipStart = -1
    var k = 0
    val sr = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(RATE.toLong())), LongArray(0))
    val feed = HashMap<String, OnnxTensor>(3).apply { put("sr", sr) }
    sr.use {
      var i = 0
      while (i + CHUNK <= x.size) {
        if (shouldCancel()) return emptyList()
        System.arraycopy(context, 0, input, 0, CONTEXT)
        System.arraycopy(x, i, input, CONTEXT, CHUNK)
        inBuf.clear()
        inBuf.put(input)
        inBuf.flip()
        stateBuf.clear()
        stateBuf.put(state)
        stateBuf.flip()
        var prob = 0f
        OnnxTensor.createTensor(env, inBuf, inShape).use { inT ->
          OnnxTensor.createTensor(env, stateBuf, stShape).use { stT ->
            feed["input"] = inT
            feed["state"] = stT
            session.run(feed).use { out ->
              prob = (out[0] as OnnxTensor).floatBuffer.get(0)
              (out[1] as OnnxTensor).floatBuffer.get(state)
            }
          }
        }
        if (prob > 0.5f) {
          if (segStart < 0) segStart = k
          else if (dipStart >= 0 && k - dipStart >= 2) breaths?.add(((dipStart + k) / 2.0 * stepMs).toLong())
          dipStart = -1
          segLastOn = k
          if (stopAfterFirstLongMs > 0L) {
            val lenMs = (segLastOn - segStart + 1) * stepMs
            val sMs = (segStart * stepMs).toLong()
            val eMs = ((segLastOn + 1) * stepMs).toLong()
            if (lenMs >= 500 && eMs - sMs >= stopAfterFirstLongMs) {
              outRanges += sMs..eMs
              segStart = -1
              break
            }
          }
        } else if (segStart >= 0 && dipStart < 0) {
          dipStart = k
        }
        if (prob <= 0.5f && segStart >= 0 && (k - segLastOn) * stepMs > 300) {
          dipStart = -1
          if ((segLastOn - segStart + 1) * stepMs >= 500) {
            outRanges += (segStart * stepMs).toLong()..((segLastOn + 1) * stepMs).toLong()
          }
          segStart = -1
        }
        System.arraycopy(x, i + CHUNK - CONTEXT, context, 0, CONTEXT)
        i += CHUNK
        k++
      }
    }
    if (segStart >= 0 && (segLastOn - segStart + 1) * stepMs >= 500) {
      outRanges += (segStart * stepMs).toLong()..((segLastOn + 1) * stepMs).toLong()
    }
    return outRanges
  }

  override fun close() {
    lock.write {
      if (!closed) {
        closed = true
        session.close()
        sessionOptions.close()
      }
    }
  }

  companion object {
    private const val RATE = 16_000
    private const val CHUNK = 512
    private const val CONTEXT = 64
    private const val STATE_SIZE = 2 * 128
  }
}
