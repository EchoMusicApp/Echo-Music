package echo.music.iad1tya.playback.audio

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.Closeable
import java.nio.FloatBuffer
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Splits music into four stems (vocals, drums, bass, other) with Deezer's Spleeter 4stems U-Nets
 * (MIT weights; ONNX export by Best-Practice/spleeter-4stems-onnx, Apache-2.0, after sherpa-onnx):
 * the same code on the phone and on the PC bench.
 *
 * Their contract: 44.1 kHz stereo, periodic Hann STFT of 4096 with hop 1024 (3072 zeros in front),
 * the magnitudes of the lower 1024 bins in splits of 512 frames into each net; each net gives its
 * stem's magnitudes; soft ratio masks across the four (power), the per-frame mean carried up to the
 * 2049 bins, applied to the mixture's complex spectrum; weighted overlap-add back. The four stems
 * sum to the input (to float precision): [separate] checks nothing, the tests do.
 *
 * Done split by split (about 12 s each), so memory stays at a few MB beyond the input and output.
 */
class StemSeparator(models: Map<Stem, ByteArray>) : Closeable {

  enum class Stem {
    VOCALS,
    DRUMS,
    BASS,
    OTHER,
  }

  private val env = OrtEnvironment.getEnvironment()
  private val lock = ReentrantReadWriteLock()
  @Volatile private var closed = false
  private val sessions: Map<Stem, OrtSession> =
    Stem.entries.associateWith { stem ->
      val bytes = models[stem] ?: error("missing the $stem model")
      OrtSession.SessionOptions().use { opts ->
        opts.setIntraOpNumThreads(2)
        env.createSession(bytes, opts)
      }
    }

  /**
   * The four stems of [left]/[right] (44.1 kHz), each as [left, right] of the same length.
   * [shouldCancel] is asked between splits.
   */
  fun separate(
    left: FloatArray,
    right: FloatArray,
    shouldCancel: () -> Boolean = { false },
  ): Map<Stem, Array<FloatArray>>? = lock.read {
    if (closed || shouldCancel()) return null
    val n = left.size
    require(right.size == n)
    val frames = ceil((PAD + n).toDouble() / HOP).toInt()
    val total = (frames - 1) * HOP + N_FFT
    val out = Stem.entries.associateWith { Array(2) { FloatArray(total) } }
    val wsum = FloatArray(total)
    for (i in 0 until frames) {
      val at = i * HOP
      for (k in 0 until N_FFT) wsum[at + k] += WINDOW[k] * WINDOW[k]
    }
    val chans = arrayOf(left, right)
    val re = DoubleArray(N_FFT)
    val im = DoubleArray(N_FFT)
    var split = 0
    while (split * T < frames) {
      if (shouldCancel()) return null
      val f0 = split * T
      val count = minOf(T, frames - f0)
      // The mixture's spectrum of this split, both channels: [ch][frame][bin], complex.
      val specRe = Array(2) { Array(count) { FloatArray(BINS) } }
      val specIm = Array(2) { Array(count) { FloatArray(BINS) } }
      val mag = FloatArray(2 * T * F)
      for (c in 0 until 2) for (j in 0 until count) {
        val start = (f0 + j) * HOP - PAD
        val x = chans[c]
        for (k in 0 until N_FFT) {
          val s = start + k
          re[k] = if (s in 0 until n) x[s] * WINDOW[k].toDouble() else 0.0
          im[k] = 0.0
        }
        fft(re, im)
        for (b in 0 until BINS) {
          specRe[c][j][b] = re[b].toFloat()
          specIm[c][j][b] = im[b].toFloat()
        }
        val base = (c * T + j) * F
        for (b in 0 until F) mag[base + b] = sqrt(re[b] * re[b] + im[b] * im[b]).toFloat()
      }
      // Each stem's magnitude estimate for the split.
      val est =
        OrtSession.RunOptions().use { ro ->
          ro.addRunConfigEntry("memory.enable_memory_arena_shrinkage", "cpu:0")
          Stem.entries.associateWith { stem ->
            OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(mag),
                longArrayOf(2, 1, T.toLong(), F.toLong()),
              )
              .use { x ->
                sessions.getValue(stem).run(mapOf("x" to x), ro).use { r ->
                  val buf = (r[0] as OnnxTensor).floatBuffer
                  FloatArray(buf.remaining()).also { buf.get(it) }
                }
              }
          }
        }
      // Masks, the mixture masked, back to time, added in.
      val masked = DoubleArray(N_FFT)
      val maskedIm = DoubleArray(N_FFT)
      val m = Stem.entries.associateWith { FloatArray(BINS) }
      for (c in 0 until 2) for (j in 0 until count) {
        val base = (c * T + j) * F
        for (b in 0 until F) {
          var denom = 1e-10
          for (stem in Stem.entries) {
            val e = est.getValue(stem)[base + b].toDouble()
            denom += e * e
          }
          for (stem in Stem.entries) {
            val e = est.getValue(stem)[base + b].toDouble()
            m.getValue(stem)[b] = ((e * e + 1e-10 / 4) / denom).toFloat()
          }
        }
        for (stem in Stem.entries) {
          val mask = m.getValue(stem)
          var mean = 0.0
          for (b in 0 until F) mean += mask[b]
          val tail = (mean / F).toFloat()
          for (b in F until BINS) mask[b] = tail
          // Inverse real FFT of the masked spectrum (Hermitian), windowed, overlap-added.
          for (b in 0 until BINS) {
            masked[b] = specRe[c][j][b] * mask[b].toDouble()
            maskedIm[b] = specIm[c][j][b] * mask[b].toDouble()
          }
          for (b in BINS until N_FFT) {
            masked[b] = masked[N_FFT - b]
            maskedIm[b] = -maskedIm[N_FFT - b]
          }
          // ifft via the conjugate trick.
          for (k in 0 until N_FFT) maskedIm[k] = -maskedIm[k]
          fft(masked, maskedIm)
          val o = out.getValue(stem)[c]
          val at = (f0 + j) * HOP
          for (k in 0 until N_FFT) o[at + k] += (masked[k] / N_FFT * WINDOW[k]).toFloat()
        }
      }
      split++
    }
    return out.mapValues { (_, chs) ->
      Array(2) { c ->
        val o = chs[c]
        FloatArray(n) { i ->
          val w = wsum[PAD + i]
          if (w > 1e-8f) o[PAD + i] / w else 0f
        }
      }
    }
  }

  override fun close() {
    lock.write {
      if (!closed) {
        closed = true
        sessions.values.forEach { it.close() }
      }
    }
  }

  companion object {
    const val RATE = 44_100
    private const val N_FFT = 4096
    private const val HOP = 1024
    private const val PAD = N_FFT - HOP
    private const val T = 512
    private const val F = 1024
    private const val BINS = N_FFT / 2 + 1
    /** Periodic Hann, as the nets were trained with. */
    private val WINDOW = FloatArray(N_FFT) { (0.5 - 0.5 * cos(2 * PI * it / N_FFT)).toFloat() }

    private val cosTable = DoubleArray(N_FFT / 2) { cos(2 * PI * it / N_FFT) }
    private val sinTable = DoubleArray(N_FFT / 2) { sin(2 * PI * it / N_FFT) }

    /** In-place radix-2 complex FFT of length [N_FFT] (forward, e^{-i...}). */
    private fun fft(re: DoubleArray, im: DoubleArray) {
      val n = re.size
      var j = 0
      for (i in 1 until n) {
        var bit = n shr 1
        while (j and bit != 0) {
          j = j xor bit
          bit = bit shr 1
        }
        j = j xor bit
        if (i < j) {
          var t = re[i]
          re[i] = re[j]
          re[j] = t
          t = im[i]
          im[i] = im[j]
          im[j] = t
        }
      }
      var len = 2
      while (len <= n) {
        val half = len / 2
        val step = n / len
        var i = 0
        while (i < n) {
          for (k in 0 until half) {
            val wr = cosTable[k * step]
            val wi = -sinTable[k * step]
            val a = i + k
            val b = a + half
            val xr = re[b] * wr - im[b] * wi
            val xi = re[b] * wi + im[b] * wr
            re[b] = re[a] - xr
            im[b] = im[a] - xi
            re[a] += xr
            im[a] += xi
          }
          i += len
        }
        len = len shl 1
      }
    }
  }
}
