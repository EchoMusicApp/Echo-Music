package echo.music.dsp.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import echo.music.dsp.core.BiquadFilter
import echo.music.dsp.core.NativeDspBridge
import echo.music.dsp.core.models.FilterType
import echo.music.dsp.core.models.ParametricEQ
import echo.music.dsp.core.models.ParametricEQBand
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow
import timber.log.Timber

@UnstableApi
@SuppressWarnings("Deprecated")
class CustomEqualizerAudioProcessor : AudioProcessor {

  private var sampleRate = 0
  private var channelCount = 0
  private var encoding = C.ENCODING_INVALID
  private var isActive = false
  private var equalizerEnabled = false

  private var inputBuffer: ByteBuffer = EMPTY_BUFFER
  private var outputBuffer: ByteBuffer = EMPTY_BUFFER
  private var inputEnded = false

  private var filters: List<BiquadFilter> = emptyList()
  private var preampGain: Double = 1.0
  private var pendingProfile: ParametricEQ? = null
  private var nativeHandle: Long = 0L

  companion object {
    private const val TAG = "CustomEqualizerAudioProcessor"
    private val EMPTY_BUFFER: ByteBuffer =
      ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
  }

  @Synchronized
  fun applyProfile(parametricEQ: ParametricEQ) {
    if (sampleRate == 0) {
      Timber.tag(TAG)
        .d(
          "Audio processor not configured yet. Storing profile as pending with ${parametricEQ.bands.size} bands",
        )
      pendingProfile = parametricEQ
      return
    }

    preampGain = 10.0.pow(parametricEQ.preamp / 20.0)
    createFilters(parametricEQ.bands, parametricEQ.preamp)
    equalizerEnabled = true
    filters.forEach { it.reset() }

    Timber.tag(TAG)
      .d("Applied EQ profile with ${filters.size} bands and ${parametricEQ.preamp} dB preamp")
  }

  @Synchronized
  fun disable() {
    equalizerEnabled = false
    filters = emptyList()
    preampGain = 1.0
    pendingProfile = null
    if (nativeHandle != 0L && NativeDspBridge.nativeLoaded) {
      NativeDspBridge.nativeEqReset(nativeHandle)
    }
    Timber.tag(TAG).d("Equalizer disabled")
  }

  fun isEnabled(): Boolean = equalizerEnabled

  private fun createFilters(bands: List<ParametricEQBand>, preampDb: Double = 0.0) {
    if (sampleRate == 0) {
      Timber.tag(TAG).w("Cannot create filters: sample rate not set")
      return
    }

    val activeBands = bands.filter { it.enabled && it.frequency < sampleRate / 2.0 }
    filters =
      activeBands.map { band ->
        BiquadFilter(
          sampleRate = sampleRate,
          frequency = band.frequency,
          gain = band.gain,
          q = band.q,
          filterType = band.filterType,
        )
      }

    if (NativeDspBridge.nativeLoaded) {
      if (nativeHandle == 0L) {
        nativeHandle = NativeDspBridge.nativeEqCreate()
      }
      if (nativeHandle != 0L) {
        val freqs = DoubleArray(activeBands.size) { activeBands[it].frequency }
        val gains = DoubleArray(activeBands.size) { activeBands[it].gain }
        val qs = DoubleArray(activeBands.size) { activeBands[it].q }
        val types =
          IntArray(activeBands.size) {
            when (activeBands[it].filterType) {
              FilterType.LSC -> 1
              FilterType.HSC -> 2
              else -> 0
            }
          }
        NativeDspBridge.nativeEqConfigure(
          nativeHandle,
          sampleRate,
          preampDb,
          freqs,
          gains,
          qs,
          types,
        )
      }
    }

    Timber.tag(TAG)
      .d("Created ${filters.size} biquad filters from ${bands.size} bands (PK/LSC/HSC)")
  }

  override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
    sampleRate = inputAudioFormat.sampleRate
    channelCount = inputAudioFormat.channelCount
    encoding = inputAudioFormat.encoding

    Timber.tag(TAG)
      .d("Configured: sampleRate=$sampleRate, channels=$channelCount, encoding=$encoding")

    pendingProfile?.let { profile ->
      preampGain = 10.0.pow(profile.preamp / 20.0)
      createFilters(profile.bands, profile.preamp)
      equalizerEnabled = true
      pendingProfile = null
      Timber.tag(TAG)
        .d("Applied pending profile with ${filters.size} bands and ${profile.preamp} dB preamp")
    }

    if (encoding != C.ENCODING_PCM_16BIT || channelCount > 2) {
      val exception = AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
      throw exception
    }

    isActive = true
    return inputAudioFormat
  }

  override fun isActive(): Boolean = isActive

  override fun queueInput(inputBuffer: ByteBuffer) {
    if (!equalizerEnabled || (filters.isEmpty() && preampGain == 1.0)) {
      val remaining = inputBuffer.remaining()
      if (remaining == 0) return

      if (outputBuffer.capacity() < remaining) {
        outputBuffer = ByteBuffer.allocateDirect(remaining).order(ByteOrder.nativeOrder())
      } else {
        outputBuffer.clear()
      }
      outputBuffer.put(inputBuffer)
      outputBuffer.flip()
      return
    }

    val inputSize = inputBuffer.remaining()
    if (inputSize == 0) {
      return
    }

    if (outputBuffer === EMPTY_BUFFER || outputBuffer === inputBuffer) {
      outputBuffer = ByteBuffer.allocateDirect(inputSize).order(ByteOrder.nativeOrder())
    } else if (outputBuffer.capacity() < inputSize) {
      outputBuffer = ByteBuffer.allocateDirect(inputSize).order(ByteOrder.nativeOrder())
    } else {
      outputBuffer.clear()
    }

    when (encoding) {
      C.ENCODING_PCM_16BIT -> {
        if (
          NativeDspBridge.nativeLoaded &&
            nativeHandle != 0L &&
            inputBuffer.isDirect &&
            outputBuffer.isDirect &&
            NativeDspBridge.nativeEqProcessPcm16(
              nativeHandle,
              channelCount,
              inputBuffer,
              inputBuffer.position(),
              inputSize,
              outputBuffer,
            )
        ) {
          inputBuffer.position(inputBuffer.limit())
          outputBuffer.position(0)
          outputBuffer.limit(inputSize)
          return
        }
        processAudioBuffer16Bit(inputBuffer, outputBuffer)
      }
      else -> {
        outputBuffer.put(inputBuffer)
      }
    }

    outputBuffer.flip()
  }

  private fun processAudioBuffer16Bit(input: ByteBuffer, output: ByteBuffer) {
    val sampleCount = input.remaining() / 2

    repeat(sampleCount / channelCount) {
      when (channelCount) {
        1 -> {
          val sample = input.getShort().toDouble() / 32768.0
          var processed = sample

          for (filter in filters) {
            processed = filter.processSample(processed)
          }

          processed *= preampGain

          val outputSample = (processed * 32768.0).coerceIn(-32768.0, 32767.0).toInt().toShort()
          output.putShort(outputSample)
        }
        2 -> {
          val leftSample = input.getShort().toDouble() / 32768.0
          val rightSample = input.getShort().toDouble() / 32768.0

          var processedLeft = leftSample
          var processedRight = rightSample

          for (filter in filters) {
            val (left, right) = filter.processStereo(processedLeft, processedRight)
            processedLeft = left
            processedRight = right
          }

          processedLeft *= preampGain
          processedRight *= preampGain

          val outputLeft = (processedLeft * 32768.0).coerceIn(-32768.0, 32767.0).toInt().toShort()
          val outputRight = (processedRight * 32768.0).coerceIn(-32768.0, 32767.0).toInt().toShort()

          output.putShort(outputLeft)
          output.putShort(outputRight)
        }
        else -> {
          repeat(channelCount) { output.putShort(input.getShort()) }
        }
      }
    }
  }

  override fun getOutput(): ByteBuffer {
    val buffer = outputBuffer
    outputBuffer = EMPTY_BUFFER
    return buffer
  }

  override fun isEnded(): Boolean {
    return inputEnded && outputBuffer.remaining() == 0
  }

  @Deprecated("Deprecated in Java")
  override fun flush() {
    outputBuffer = EMPTY_BUFFER
    inputEnded = false
    filters.forEach { it.reset() }
    if (nativeHandle != 0L && NativeDspBridge.nativeLoaded) {
      NativeDspBridge.nativeEqReset(nativeHandle)
    }
  }

  override fun reset() {
    @Suppress("DEPRECATION") flush()
    inputBuffer = EMPTY_BUFFER
    sampleRate = 0
    channelCount = 0
    encoding = C.ENCODING_INVALID
    isActive = false
    filters.forEach { it.reset() }
    if (nativeHandle != 0L && NativeDspBridge.nativeLoaded) {
      NativeDspBridge.nativeEqDestroy(nativeHandle)
      nativeHandle = 0L
    }
  }

  override fun queueEndOfStream() {
    inputEnded = true
  }
}
