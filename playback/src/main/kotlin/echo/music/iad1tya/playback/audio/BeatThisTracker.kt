package echo.music.iad1tya.playback.audio

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import echo.music.iad1tya.playback.mix.Resampler
import java.io.Closeable
import java.nio.FloatBuffer
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/** Beats and first beats of bars found in a stretch of audio, in ms from its start. */
class TrackedBeats(val beatsMs: DoubleArray, val downbeatsMs: DoubleArray)

/** Finds the beats of a stretch of audio. */
interface BeatTracker {
  fun track(pcm: MonoPcm, shouldCancel: () -> Boolean = { false }): TrackedBeats?
}

/**
 * Beat This! (CPJKU, MIT), the small model: a neural network that marks every beat and every first
 * beat of a bar, trained on many genres. Far surer than onset statistics about which pulse is the
 * beat and which the offbeat, and where bars start. Runs on ONNX Runtime from the converted model
 * and its log-mel front end, the same way the reference implementation runs it: 22.05 kHz mono, 50
 * frames a second, windows of 1500 frames, peaks of the logits above 0, downbeats snapped to the
 * nearest beat.
 */
class BeatThisTracker(melModel: ByteArray, beatModel: ByteArray) : BeatTracker, Closeable {
  private val env = OrtEnvironment.getEnvironment()
  // Its threads sleep between jobs instead of spinning: a spinning pool held two cores busy for
  // the whole analysis, and the audio path, starved, glitched while it ran. Three, not two: a song
  // took 30-120 s on the phone, and the output buffer is now deep enough to ride over the load.
  // Keep CPU arena enabled for inference speed, and shrink unused arena blocks after every run via
  // RunOptions so BFCArena never pins gigabytes of scudo slabs between inferences.
  private val options =
    OrtSession.SessionOptions().apply {
      setIntraOpNumThreads(3)
      addConfigEntry("session.intra_op.allow_spinning", "0")
      addConfigEntry("session.inter_op.allow_spinning", "0")
    }
  private val lock = ReentrantReadWriteLock()
  @Volatile private var closed = false
  private val mel = env.createSession(melModel, options)
  private val net = env.createSession(beatModel, options)
  private val melInput = mel.inputNames.first()
  private val netInput = net.inputNames.first()

  override fun track(pcm: MonoPcm, shouldCancel: () -> Boolean): TrackedBeats? = lock.read {
    if (closed || pcm.samples.size < pcm.sampleRate * 4 || shouldCancel()) return null
    // A window longer than this is cut: the model runs in 30 s chunks and a longer input only costs
    // memory, and a native allocation failure takes the whole process down.
    val cap = MAX_INPUT_S * pcm.sampleRate
    val source = if (pcm.samples.size > cap) pcm.samples.copyOf(cap) else pcm.samples
    val audio =
      if (pcm.sampleRate == RATE) source
      else Resampler(pcm.sampleRate, RATE, 1).let { r -> r.process(source, 0, source.size) }
    if (shouldCancel()) return null
    val (spect, beatDown) =
      OrtSession.RunOptions().use { ro ->
        ro.addRunConfigEntry("memory.enable_memory_arena_shrinkage", "cpu:0")
        val s = logMel(audio, ro) ?: return null
        val f = s.size / MELS
        val bd = logits(s, f, shouldCancel, ro) ?: return null
        s to bd
      }
    val (beat, down) = beatDown
    val beats = peaks(beat)
    val downs =
      peaks(down).map { d -> beats.minByOrNull { kotlin.math.abs(it - d) } ?: d }.distinct()
    return TrackedBeats(
      beats.map { it * 1000.0 / FPS }.toDoubleArray(),
      downs.map { it * 1000.0 / FPS }.toDoubleArray(),
    )
  }

  /** Log-mel frames (frames x 128), from the converted front end. */
  private fun logMel(audio: FloatArray, runOptions: OrtSession.RunOptions): FloatArray? {
    OnnxTensor.createTensor(env, FloatBuffer.wrap(audio), longArrayOf(1, audio.size.toLong()))
      .use { input ->
        mel.run(mapOf(melInput to input), runOptions).use { out ->
          val t = out[0] as OnnxTensor
          val buf = t.floatBuffer
          return FloatArray(buf.remaining()).also { buf.get(it) }
        }
      }
  }

  /** Beat and downbeat logits per frame, over windows of 1500 frames as the reference does. */
  private fun logits(
    spect: FloatArray,
    frames: Int,
    shouldCancel: () -> Boolean,
    runOptions: OrtSession.RunOptions,
  ): Pair<FloatArray, FloatArray>? {
    val beat = FloatArray(frames) { -1000f }
    val down = FloatArray(frames) { -1000f }
    val starts = ArrayList<Int>()
    var s = -BORDER
    while (
      starts.isEmpty() ||
        (s < frames - BORDER && frames - (starts.last() + CHUNK - BORDER) > BORDER)
    ) {
      starts += s
      s += CHUNK - 2 * BORDER
    }
    if (starts.size > 1 && frames > CHUNK - 2 * BORDER)
      starts[starts.size - 1] = frames - (CHUNK - BORDER)
    val piece = FloatArray(CHUNK * MELS)
    // Earlier windows win the overlaps ("keep first"): run the later ones first.
    for (start in starts.asReversed()) {
      if (shouldCancel()) return null
      piece.fill(0f)
      val a = maxOf(start, 0)
      val b = minOf(start + CHUNK, frames)
      if (b > a) System.arraycopy(spect, a * MELS, piece, (a - start) * MELS, (b - a) * MELS)
      OnnxTensor.createTensor(
          env,
          FloatBuffer.wrap(piece),
          longArrayOf(1, CHUNK.toLong(), MELS.toLong()),
        )
        .use { input ->
          net.run(mapOf(netInput to input), runOptions).use { out ->
            val ob = (out[0] as OnnxTensor).floatBuffer
            val od = (out[1] as OnnxTensor).floatBuffer
            val keepFrom = maxOf(start + BORDER, 0)
            val keepTo = minOf(start + CHUNK - BORDER, frames)
            for (f in keepFrom until keepTo) {
              beat[f] = ob.get(f - start)
              down[f] = od.get(f - start)
            }
          }
        }
    }
    return beat to down
  }

  /** Frames (fractional) of the local maxima (±3 frames) above 0, adjacent ones merged. */
  private fun peaks(x: FloatArray): List<Double> {
    val idx = ArrayList<Int>()
    for (i in x.indices) {
      if (x[i] <= 0f) continue
      var isMax = true
      for (j in maxOf(0, i - 3)..minOf(x.size - 1, i + 3)) if (x[j] > x[i]) {
        isMax = false
        break
      }
      if (isMax) idx += i
    }
    val out = ArrayList<Double>()
    var run = ArrayList<Int>()
    fun close() {
      // A lone peak is placed between frames, on the parabola through it and its neighbours: the
      // frames are 20 ms apart, and two songs' beats each rounded to them were up to 20 ms apart in
      // a blend — a flam on every kick.
      out +=
        if (run.size == 1) {
          val i = run[0]
          if (i in 1 until x.size - 1) {
            val y0 = x[i - 1].toDouble()
            val y1 = x[i].toDouble()
            val y2 = x[i + 1].toDouble()
            val den = y0 - 2 * y1 + y2
            i + if (den < 0) (0.5 * (y0 - y2) / den).coerceIn(-0.5, 0.5) else 0.0
          } else {
            i.toDouble()
          }
        } else {
          run.average()
        }
    }
    for (i in idx) {
      if (run.isNotEmpty() && i - run.last() > 1) {
        close()
        run = ArrayList()
      }
      run += i
    }
    if (run.isNotEmpty()) close()
    return out
  }

  override fun close() {
    lock.write {
      if (!closed) {
        closed = true
        mel.close()
        net.close()
        options.close()
      }
    }
  }

  companion object {
    const val RATE = 22_050
    const val FPS = 50.0
    private const val MELS = 128
    private const val CHUNK = 1500
    private const val BORDER = 6
    /** The longest stretch handed to the models at once (analyzed windows are 30 s at most). */
    private const val MAX_INPUT_S = 40
  }
}
