package echo.music.iad1tya.playback.audio

import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Test

/** Real ONNX Silero VAD tests: buffer reuse stability, early-exit parity, and cancellation. */
class SileroVocalDetectorTest {

  private fun speechLikePcm(durationSec: Int = 8): MonoPcm {
    val rate = 16_000
    val samples = FloatArray(durationSec * rate)
    // Voiced harmonics between 1.5s and 4.5s, silence around it.
    val start = rate * 3 / 2
    val end = rate * 9 / 2
    for (i in start until end) {
      val t = i.toDouble() / rate
      val env = 0.35 * (0.6 + 0.4 * sin(2 * PI * 4.0 * t))
      samples[i] =
        (env *
            (0.5 * sin(2 * PI * 140.0 * t) +
              0.3 * sin(2 * PI * 420.0 * t) +
              0.2 * sin(2 * PI * 1100.0 * t)))
          .toFloat()
    }
    return MonoPcm(samples, rate)
  }

  @Test
  fun bufferReuseProducesDeterministicResultsAndHonorsCancellation() {
    val pcm = speechLikePcm()
    val first = detector.vocals(pcm)
    val second = detector.vocals(pcm)
    assertEquals(first, second)

    val early = detector.vocals(pcm, stopAfterFirstLongMs = 1_500L)
    assertEquals(
      first.firstOrNull { it.last - it.first >= 1_500L }?.first,
      early.firstOrNull { it.last - it.first >= 1_500L }?.first,
    )

    var calls = 0
    val cancelled = detector.vocals(pcm, shouldCancel = { ++calls >= 3 })
    assertEquals(emptyList<LongRange>(), cancelled)
  }

  @Test
  fun vocalsAfterCloseReturnsEmptySafelyAndCloseIsIdempotent() {
    val temporary = SileroVocalDetector(File("src/main/assets/silero/silero_vad.onnx").readBytes())
    val pcm = speechLikePcm()
    temporary.close()
    temporary.close()
    assertEquals(emptyList<LongRange>(), temporary.vocals(pcm))
  }

  companion object {
    private val detector by lazy {
      SileroVocalDetector(File("src/main/assets/silero/silero_vad.onnx").readBytes())
    }
  }
}
