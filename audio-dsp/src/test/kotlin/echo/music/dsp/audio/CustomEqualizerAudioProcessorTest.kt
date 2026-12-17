package echo.music.dsp.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import echo.music.dsp.core.models.FilterType
import echo.music.dsp.core.models.ParametricEQ
import echo.music.dsp.core.models.ParametricEQBand
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The processor is driven as ExoPlayer drives it (configure, then flush); its output runs the
 * limiter's look-ahead (5 ms) behind the input.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class CustomEqualizerAudioProcessorTest {

  private lateinit var processor: CustomEqualizerAudioProcessor

  @Before
  fun setUp() {
    processor = CustomEqualizerAudioProcessor()
  }

  private fun start(rate: Int, channels: Int) {
    processor.configure(AudioProcessor.AudioFormat(rate, channels, C.ENCODING_PCM_16BIT))
    processor.flush()
  }

  /** [input] through the processor, the look-ahead dropped: the output aligned with the input. */
  private fun run(input: ShortArray, rate: Int, channels: Int): ShortArray {
    val lag = (rate * 0.005).toInt() * channels
    val padded = input + ShortArray(lag)
    val out = ArrayList<Short>()
    var i = 0
    while (i < padded.size) {
      val n = minOf(1_024 * channels, padded.size - i)
      val buf = ByteBuffer.allocateDirect(n * 2).order(ByteOrder.nativeOrder())
      for (k in 0 until n) buf.putShort(padded[i + k])
      buf.flip()
      processor.queueInput(buf)
      val o = processor.getOutput()
      while (o.remaining() >= 2) out += o.getShort()
      i += n
    }
    return out.drop(lag).take(input.size).toShortArray()
  }

  @Test
  fun testBypassWhenDisabled() {
    start(44100, 2)
    assertFalse(processor.isEnabled())
    val input = ShortArray(2_000) { if (it % 2 == 0) 1234 else -5678 }
    val output = run(input, 44100, 2)
    assertTrue(input.contentEquals(output))
  }

  @Test
  fun testPreampGainScaling() {
    start(44100, 1)
    // 6 dB preamp is approximately 2.0x linear gain
    processor.applyProfile(ParametricEQ(preamp = 6.0206, bands = emptyList()))
    assertTrue(processor.isEnabled())
    val output = run(ShortArray(4_000) { 1000 }, 44100, 1)
    val outSample = output[3_000].toInt()
    assertTrue("Expected ~2000, got $outSample", outSample in 1990..2010)
  }

  @Test
  fun testProfileSetBeforeConfigureIsKept() {
    val eq =
      ParametricEQ(
        preamp = 0.0,
        bands = listOf(ParametricEQBand(frequency = 1000.0, gain = 3.0, q = 1.41, filterType = FilterType.PK, enabled = true)),
      )
    processor.applyProfile(eq)
    start(48000, 2)
    assertTrue(processor.isEnabled())
  }

  @Test
  fun testDisableRestoresBypass() {
    start(44100, 2)
    processor.applyProfile(ParametricEQ(preamp = -6.0, bands = emptyList()))
    assertTrue(processor.isEnabled())
    processor.disable()
    assertFalse(processor.isEnabled())
    val input = ShortArray(2_000) { 3000 }
    assertTrue(input.contentEquals(run(input, 44100, 2)))
  }

  @Test
  fun aBigBoostIsLimitedInsteadOfClipping() {
    start(48000, 1)
    processor.applyProfile(ParametricEQ(preamp = 12.0, bands = emptyList()))
    // A loud 220 Hz tone: x4 would clip on most of every cycle.
    val input = ShortArray(48_000) { (0.8 * 32767 * sin(2 * PI * 220 * it / 48_000)).toInt().toShort() }
    val output = run(input, 48000, 1)
    val clipped = output.drop(4_800).count { abs(it.toInt()) >= 32767 }
    assertTrue("$clipped clipped samples", clipped < 48_000 / 100)
    assertTrue(output.drop(4_800).maxOf { abs(it.toInt()) } > 30_000)
  }

  @Test
  fun queueEndOfStreamIsIdempotentAndTerminatesInFiniteSteps() {
    start(48000, 2)
    var steps = 0
    while (!processor.isEnded && steps < 10) {
      processor.queueEndOfStream()
      processor.queueInput(AudioProcessor.EMPTY_BUFFER)
      processor.output
      steps++
    }
    assertTrue(processor.isEnded)
    assertTrue(steps in 1..2)
    processor.flush()
    assertFalse(processor.isEnded)
  }

  /** The sink drains and flushes its processors at every new song: nothing may be added or lost. */
  @Test
  fun aRestartInTheMiddleOfTheSoundLeavesNoGap() = restartsLeaveNoGap(listOf(20_480))

  /** Ended again after 100 frames, fewer than the look-ahead holds. */
  @Test
  fun aVeryShortPieceBetweenTwoRestartsLeavesNoGap() = restartsLeaveNoGap(listOf(20_480, 20_680))

  private fun restartsLeaveNoGap(restarts: List<Int>) {
    for (withEq in listOf(false, true)) {
      processor = CustomEqualizerAudioProcessor()
      if (withEq) processor.applyProfile(ParametricEQ(preamp = -3.0, bands = emptyList()))
      start(48_000, 2)
      val input = ShortArray(48_000) { (8_000 * sin(2 * PI * 220 * (it / 2) / 48_000)).toInt().toShort() }
      val out = ArrayList<Short>()
      fun take() {
        val o = processor.getOutput()
        while (o.remaining() >= 2) out += o.getShort()
      }
      var i = 0
      while (i < input.size) {
        if (i in restarts) {
          processor.queueEndOfStream()
          take()
          while (!processor.isEnded) {
            processor.queueInput(ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder()))
            take()
          }
          processor.flush()
        }
        val n = minOf(2_048, (restarts.firstOrNull { it > i } ?: input.size) - i)
        val buf = ByteBuffer.allocateDirect(n * 2).order(ByteOrder.nativeOrder())
        for (k in 0 until n) buf.putShort(input[i + k])
        buf.flip()
        processor.queueInput(buf)
        take()
        i += n
      }
      val lag = 240 * 2
      val gain = if (withEq) Math.pow(10.0, -3.0 / 20) else 1.0
      assertEquals("output length", input.size, out.size)
      for (k in lag until out.size) {
        assertEquals("eq $withEq, sample $k", input[k - lag] * gain, out[k].toDouble(), 2.0)
      }
    }
  }
}
