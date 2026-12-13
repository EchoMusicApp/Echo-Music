package echo.music.dsp.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import echo.music.dsp.core.NativeDspBridge
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class ReverbPreset(
  val title: String,
  val subtitle: String,
  val defaultRoomSize: Float,
  val defaultWet: Float,
  val damping: Float,
) {
  OFF("Off", "Bypass reverb", 0f, 0f, 0.5f),
  STUDIO("Studio", "Tight, intimate room ambience", 0.42f, 0.20f, 0.45f),
  WARM_HALL("Warm Hall", "Balanced concert hall tail", 0.68f, 0.30f, 0.55f),
  CATHEDRAL("Cathedral", "Expansive, lush decay", 0.88f, 0.40f, 0.35f),
  PLATE("Vintage Plate", "Bright, dense studio plate", 0.58f, 0.28f, 0.20f),
}

/**
 * Pure-Kotlin Progenitor-style Schroeder stereo reverb + Spatial 8D rotating panner for ExoPlayer's
 * 16-bit stereo PCM pipeline. Allocation-free in [queueInput].
 */
@UnstableApi
class SpatialReverbAudioProcessor : AudioProcessor {

  @Volatile var reverbPreset: ReverbPreset = ReverbPreset.OFF
  @Volatile var reverbRoomSize: Float = 0.65f
    set(value) {
      field = value.coerceIn(0f, 0.96f)
    }
  @Volatile var reverbWet: Float = 0.25f
    set(value) {
      field = value.coerceIn(0f, 0.75f)
    }
  @Volatile var reverbDamping: Float = 0.45f
    set(value) {
      field = value.coerceIn(0.05f, 0.95f)
    }

  @Volatile var spatial8dEnabled: Boolean = false
  @Volatile var spatial8dSpeedHz: Float = 0.14f
    set(value) {
      field = value.coerceIn(0.04f, 0.60f)
    }
  @Volatile var spatial8dDepth: Float = 0.75f
    set(value) {
      field = value.coerceIn(0f, 1f)
    }

  private var sampleRate = 44100
  private var channelCount = 0
  private var encoding = C.ENCODING_INVALID
  private var active = false

  private var outputBuffer: ByteBuffer = EMPTY_BUFFER
  private var inputEnded = false

  // 4 parallel stereo comb filters + 2 all-pass diffusers (sized for up to 192 kHz)
  private val combDelaysBase = intArrayOf(1557, 1617, 1491, 1422)
  private val allPassDelaysBase = intArrayOf(556, 441)

  private var combL = Array(4) { FloatArray(1) }
  private var combR = Array(4) { FloatArray(1) }
  private var combIdxL = IntArray(4)
  private var combIdxR = IntArray(4)
  private var combFilterL = FloatArray(4)
  private var combFilterR = FloatArray(4)

  private var allPassL = Array(2) { FloatArray(1) }
  private var allPassR = Array(2) { FloatArray(1) }
  private var allPassIdxL = IntArray(2)
  private var allPassIdxR = IntArray(2)

  private var phase8d = 0.0
  private var nativeHandle: Long = 0L

  companion object {
    private val EMPTY_BUFFER: ByteBuffer =
      ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    private const val STEREO_SPREAD = 23
    private const val ALLPASS_FEEDBACK = 0.5f
  }

  override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
    sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(8000)
    channelCount = inputAudioFormat.channelCount
    encoding = inputAudioFormat.encoding

    if (encoding != C.ENCODING_PCM_16BIT || channelCount != 2) {
      active = false
      return AudioProcessor.AudioFormat.NOT_SET
    }

    allocateBuffers(sampleRate)
    if (NativeDspBridge.nativeLoaded) {
      if (nativeHandle == 0L) {
        nativeHandle = NativeDspBridge.nativeReverbCreate()
      }
      if (nativeHandle != 0L) {
        NativeDspBridge.nativeReverbConfigure(nativeHandle, sampleRate)
      }
    }
    active = true
    return inputAudioFormat
  }

  private fun allocateBuffers(sr: Int) {
    val scale = sr / 44100f
    for (i in 0 until 4) {
      val lenL = (combDelaysBase[i] * scale).toInt().coerceAtLeast(32)
      val lenR = ((combDelaysBase[i] + STEREO_SPREAD) * scale).toInt().coerceAtLeast(32)
      combL[i] = FloatArray(lenL)
      combR[i] = FloatArray(lenR)
      combIdxL[i] = 0
      combIdxR[i] = 0
      combFilterL[i] = 0f
      combFilterR[i] = 0f
    }
    for (i in 0 until 2) {
      val lenL = (allPassDelaysBase[i] * scale).toInt().coerceAtLeast(16)
      val lenR = ((allPassDelaysBase[i] + STEREO_SPREAD) * scale).toInt().coerceAtLeast(16)
      allPassL[i] = FloatArray(lenL)
      allPassR[i] = FloatArray(lenR)
      allPassIdxL[i] = 0
      allPassIdxR[i] = 0
    }
  }

  override fun isActive(): Boolean = active

  override fun queueInput(inputBuffer: ByteBuffer) {
    val remaining = inputBuffer.remaining()
    if (remaining == 0) return

    val reverbOn = reverbPreset != ReverbPreset.OFF && reverbWet > 0.005f
    val spatialOn = spatial8dEnabled && spatial8dDepth > 0.005f

    if (outputBuffer.capacity() < remaining) {
      outputBuffer = ByteBuffer.allocateDirect(remaining).order(ByteOrder.nativeOrder())
    } else {
      outputBuffer.clear()
    }

    if (!reverbOn && !spatialOn) {
      outputBuffer.put(inputBuffer)
      outputBuffer.flip()
      return
    }

    if (
      NativeDspBridge.nativeLoaded &&
        nativeHandle != 0L &&
        inputBuffer.isDirect &&
        outputBuffer.isDirect &&
        NativeDspBridge.nativeReverbProcessPcm16(
          nativeHandle,
          reverbOn,
          reverbRoomSize,
          reverbWet,
          reverbDamping,
          spatialOn,
          spatial8dSpeedHz,
          spatial8dDepth,
          inputBuffer,
          inputBuffer.position(),
          remaining,
          outputBuffer,
        )
    ) {
      inputBuffer.position(inputBuffer.limit())
      outputBuffer.position(0)
      outputBuffer.limit(remaining)
      return
    }

    val room = (0.70f + reverbRoomSize * 0.27f).coerceIn(0.65f, 0.97f)
    val damp1 = reverbDamping
    val damp2 = 1f - damp1
    val wet = reverbWet
    val dry = 1f - (wet * 0.35f)
    val phaseStep = (2.0 * PI * spatial8dSpeedHz) / sampleRate
    val depth = spatial8dDepth

    while (inputBuffer.remaining() >= 4) {
      var l = inputBuffer.short / 32768f
      var r = inputBuffer.short / 32768f

      if (spatialOn) {
        val pan = (sin(phase8d) * depth).toFloat().coerceIn(-0.95f, 0.95f)
        val angle = (pan + 1f) * (PI.toFloat() * 0.25f)
        val gainL = cos(angle) * 1.15f
        val gainR = sin(angle) * 1.15f
        val mid = 0.5f * (l + r)
        val side = 0.5f * (l - r)
        l = (mid * gainL + side * 0.85f)
        r = (mid * gainR - side * 0.85f)
        phase8d += phaseStep
        if (phase8d > 2.0 * PI) phase8d -= 2.0 * PI
      }

      if (reverbOn) {
        val monoIn = (l + r) * 0.015f
        var outL = 0f
        var outR = 0f

        for (i in 0 until 4) {
          val bufL = combL[i]
          val idxL = combIdxL[i]
          val yL = bufL[idxL]
          combFilterL[i] = yL * damp2 + combFilterL[i] * damp1
          bufL[idxL] = monoIn + combFilterL[i] * room
          combIdxL[i] = if (idxL + 1 >= bufL.size) 0 else idxL + 1
          outL += yL

          val bufR = combR[i]
          val idxR = combIdxR[i]
          val yR = bufR[idxR]
          combFilterR[i] = yR * damp2 + combFilterR[i] * damp1
          bufR[idxR] = monoIn + combFilterR[i] * room
          combIdxR[i] = if (idxR + 1 >= bufR.size) 0 else idxR + 1
          outR += yR
        }

        for (i in 0 until 2) {
          val apL = allPassL[i]
          val idxL = allPassIdxL[i]
          val bufValL = apL[idxL]
          val newOutL = -outL + bufValL
          apL[idxL] = outL + bufValL * ALLPASS_FEEDBACK
          allPassIdxL[i] = if (idxL + 1 >= apL.size) 0 else idxL + 1
          outL = newOutL

          val apR = allPassR[i]
          val idxR = allPassIdxR[i]
          val bufValR = apR[idxR]
          val newOutR = -outR + bufValR
          apR[idxR] = outR + bufValR * ALLPASS_FEEDBACK
          allPassIdxR[i] = if (idxR + 1 >= apR.size) 0 else idxR + 1
          outR = newOutR
        }

        l = l * dry + outL * wet * 16f
        r = r * dry + outR * wet * 16f
      }

      val outShortL = (l * 32767f).toInt().coerceIn(-32768, 32767).toShort()
      val outShortR = (r * 32767f).toInt().coerceIn(-32768, 32767).toShort()
      outputBuffer.putShort(outShortL)
      outputBuffer.putShort(outShortR)
    }

    outputBuffer.flip()
  }

  override fun queueEndOfStream() {
    inputEnded = true
  }

  override fun getOutput(): ByteBuffer {
    val out = outputBuffer
    outputBuffer = EMPTY_BUFFER
    return out
  }

  override fun isEnded(): Boolean = inputEnded && outputBuffer === EMPTY_BUFFER

  @Deprecated("Deprecated in Java")
  override fun flush() {
    outputBuffer = EMPTY_BUFFER
    inputEnded = false
    for (i in 0 until 4) {
      combL[i].fill(0f)
      combR[i].fill(0f)
      combFilterL[i] = 0f
      combFilterR[i] = 0f
    }
    for (i in 0 until 2) {
      allPassL[i].fill(0f)
      allPassR[i].fill(0f)
    }
    if (nativeHandle != 0L && NativeDspBridge.nativeLoaded) {
      NativeDspBridge.nativeReverbFlush(nativeHandle)
    }
  }

  override fun reset() {
    flush()
    active = false
    sampleRate = 44100
    channelCount = 0
    encoding = C.ENCODING_INVALID
    if (nativeHandle != 0L && NativeDspBridge.nativeLoaded) {
      NativeDspBridge.nativeReverbDestroy(nativeHandle)
      nativeHandle = 0L
    }
  }
}
