package echo.music.iad1tya.playback.mix

import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BlendLimiterTest {
  @Test
  fun aSumPastFullScaleIsBroughtUnderTheCeilingByItsGainNotClipped() {
    val rate = 48_000
    val frames = rate * 4
    // Quiet for a second, then two songs summed to 1.6 for two seconds, then quiet again.
    val pcm = FloatArray(frames * 2) { i ->
      val k = i / 2
      val amp = if (k in rate until 3 * rate) 1.6f else 0.3f
      (amp * sin(2 * Math.PI * 220 * k / rate)).toFloat()
    }
    val before = pcm.copyOf()
    BlendRenderer.limit(pcm, 0, frames, rate)
    assertTrue(pcm.maxOf { abs(it) } <= 0.841f)
    // Well before the loud part: untouched.
    assertEquals(before[rate], pcm[rate], 0f)
    // Inside it, a gain, not a bent waveform: the ratio to the original is the same at two samples
    // a few ms apart (a soft clip would flatten the peak and keep the zero crossings).
    val k1 = 2 * rate + 50
    val k2 = 2 * rate + 60
    assertEquals(pcm[k1 * 2] / before[k1 * 2], pcm[k2 * 2] / before[k2 * 2], 0.01f)
  }
}
