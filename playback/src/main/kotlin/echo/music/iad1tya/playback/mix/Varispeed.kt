package echo.music.iad1tya.playback.mix

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Stereo PCM read at any position between its frames (windowed sinc): a song played a little faster
 * or slower like a record, its pitch moving with it (1 % is a sixth of a semitone, 6 % one).
 *
 * A blend used to keep the pitch, with [TimeStretcher]: its 40 ms frames follow on from the loudest
 * thing playing, and under a held 808 each was moved by the same fraction of a millisecond. The bass
 * went on unbroken while everything above it was combed at every frame, 50 times a second: heard as
 * crackling from the tempo ride to the end of the mix ("DOPE BOY", 13 times over the background).
 * Read this way there are no frames to join.
 */
internal object Varispeed {
  private const val HALF = 16
  private const val TAPS = 2 * HALF
  private const val PHASES = 256
  private const val CUTOFF = 0.97

  /** Tap k of phase p weighs frame (base - HALF + 1 + k) for a position p / PHASES past base. */
  private val table =
    Array(PHASES + 1) { phase ->
      FloatArray(TAPS) { k ->
        val x = (k - HALF + 1) - phase.toDouble() / PHASES
        val sinc = if (x == 0.0) 1.0 else sin(PI * CUTOFF * x) / (PI * CUTOFF * x)
        val w = (x + HALF) / TAPS
        (CUTOFF * sinc * (0.42 - 0.5 * cos(2 * PI * w) + 0.08 * cos(4 * PI * w))).toFloat()
      }
    }

  /** Frame [at] of [dst] = [src] at [position] (frames); silence outside [src]. */
  fun frame(src: FloatArray, position: Double, dst: FloatArray, at: Int) {
    val base = floor(position).toInt()
    val frames = src.size / 2
    if (base < 0 || base >= frames) return
    val p = (position - base) * PHASES
    val phase = p.toInt().coerceAtMost(PHASES - 1)
    val mix = (p - phase).toFloat()
    val t0 = table[phase]
    val t1 = table[phase + 1]
    var left = 0f
    var right = 0f
    val first = base - HALF + 1
    for (k in maxOf(0, -first) until minOf(TAPS, frames - first)) {
      val w = t0[k] + (t1[k] - t0[k]) * mix
      left += src[(first + k) * 2] * w
      right += src[(first + k) * 2 + 1] * w
    }
    dst[at * 2] = left
    dst[at * 2 + 1] = right
  }
}
