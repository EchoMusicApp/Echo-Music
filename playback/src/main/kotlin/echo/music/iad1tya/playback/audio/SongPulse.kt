package echo.music.iad1tya.playback.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The attacks of a whole song as it is decoded, and the tempo they come back at. The beats of three
 * windows minutes apart leave the tempo open by a beat more or less between them: where the tracker
 * wavers (half-time drums, a syncopated snare) it came out 0.3 to 1 % off in 11 songs of 71, and a
 * blend cannot be locked on it. The attacks of the whole song have one sharp peak there: it falls on
 * the round tempo the song was made at (131.00, 96.00, 140.00) without being told of it, and agrees
 * with the windows, to 0.01 %, in the songs whose beats all held.
 */
class SongPulse(private val sampleRate: Int) {
  private val hop = sampleRate / HOPS_A_SECOND
  private val a = (1 - exp(-2 * PI * SPLIT_HZ / sampleRate)).toFloat()
  private var low = 0f
  private var n = 0
  private var sumLow = 0.0
  private var sumHigh = 0.0
  private var lows = FloatArray(1 shl 14)
  private var highs = FloatArray(1 shl 14)
  private var size = 0

  fun add(x: FloatArray) {
    for (v in x) {
      low += (v - low) * a
      val h = v - low
      sumLow += low * low
      sumHigh += h * h
      if (++n == hop) {
        if (size == lows.size) {
          lows = lows.copyOf(size * 2)
          highs = highs.copyOf(size * 2)
        }
        lows[size] = (sumLow / hop).toFloat()
        highs[size++] = (sumHigh / hop).toFloat()
        n = 0
        sumLow = 0.0
        sumHigh = 0.0
      }
    }
  }

  /** The rises of both bands, each about zero and of one size. */
  private fun rises(): FloatArray {
    val out = FloatArray(maxOf(0, size - 2))
    for (band in listOf(lows, highs)) {
      var mean = 0.0
      for (i in 0 until size) mean += band[i]
      val floor = mean / size * 0.02 + 1e-7
      val d = FloatArray(out.size) { maxOf(0.0, ln((band[it + 2] + floor) / (band[it] + floor))).toFloat() }
      val centre = d.average()
      val spread = sqrt(d.sumOf { (it - centre) * (it - centre) } / d.size) + 1e-9
      for (i in d.indices) out[i] += ((d[i] - centre) / spread).toFloat()
    }
    return out
  }

  /**
   * The song's beat (ms) within [WITHIN] of [nearMs]: where its attacks come back at the beat, the
   * half beat and the quarter all through the song; null when no tempo there stands out (played by
   * hand, or no attacks to speak of).
   */
  fun periodMs(nearMs: Double): Double? {
    if (size < HOPS_A_SECOND * MIN_SECONDS) return null
    val e = rises()
    val hopMs = hop * 1000.0 / sampleRate
    fun power(period: Double): Double = HARMONICS.sumOf { k ->
      // A rotation carried on, rather than a sine for every hop.
      val w = 2 * PI * k * hopMs / period
      val cw = cos(w)
      val sw = sin(w)
      var c = 1.0
      var s = 0.0
      var re = 0.0
      var im = 0.0
      for (v in e) {
        re += v * c
        im += v * s
        val next = c * cw - s * sw
        s = s * cw + c * sw
        c = next
      }
      (re * re + im * im) / e.size
    }
    val steps = (WITHIN / STEP).roundToInt()
    val at = DoubleArray(2 * steps + 1) { nearMs * (1 + (it - steps) * STEP) }
    val p = DoubleArray(at.size) { power(at[it]) }
    val best = p.indices.maxByOrNull { p[it] } ?: return null
    if (best == 0 || best == p.lastIndex) return null
    val beside = p.indices.filter { abs(it - best) * STEP > BESIDE }.maxOf { p[it] }
    if (p[best] < SHARP * beside) return null
    // Finer about the peak.
    var centre = at[best]
    var step = nearMs * STEP / 2
    repeat(5) {
      val l = power(centre - step)
      val m = power(centre)
      val r = power(centre + step)
      centre = if (l > m && l >= r) centre - step else if (r > m) centre + step else centre
      step /= 2
    }
    return centre
  }

  /**
   * A beat of the song at [periodMs], by where its attacks fall in the beat all through: the place
   * nearest the beats heard [at], when most of those are about it; null when they are not.
   */
  fun beatNear(periodMs: Double, at: List<Double>): Double? {
    val e = rises()
    val hopMs = hop * 1000.0 / sampleRate
    val bins = (periodMs / hopMs).roundToInt()
    val sum = DoubleArray(bins)
    val count = IntArray(bins)
    for (i in e.indices) {
      // A rise is between the hops it compares.
      val phase = (i + 1.5) * hopMs / periodMs
      val b = ((phase - floor(phase)) * bins).toInt().coerceAtMost(bins - 1)
      sum[b] += e[i].toDouble()
      count[b]++
    }
    val reach = (3 * SMOOTH_MS / hopMs).roundToInt()
    val profile = DoubleArray(bins) { b ->
      (-reach..reach).sumOf { d -> Math.floorMod(b + d, bins).let { sum[it] / maxOf(1, count[it]) } * exp(-0.5 * (d * hopMs / SMOOTH_MS).pow(2)) }
    }
    val most = profile.max()
    if (most <= 0) return null
    fun off(t: Double, beat: Double) = ((t - beat) / periodMs - ((t - beat) / periodMs).roundToLong()) * periodMs
    return profile.indices
      .filter { profile[it] >= PEAK * most && profile[it] >= profile[Math.floorMod(it - 1, bins)] && profile[it] > profile[(it + 1) % bins] }
      .map { (it + 0.5) * periodMs / bins + HEARD_LATE_MS }
      .minByOrNull { beat -> at.sumOf { minOf(abs(off(it, beat)), 2 * ABOUT_MS) } }
      ?.takeIf { beat -> at.count { abs(off(it, beat)) <= ABOUT_MS } * 2 > at.size }
      // Two that were heard there already say how long after its attacks this song's beat is.
      ?.let { beat -> beat + (at.map { off(it, beat) }.filter { abs(it) <= RIGHT_MS }.takeIf { it.size >= 2 }?.average() ?: 0.0) }
  }

  private companion object {
    const val HOPS_A_SECOND = 200
    const val SPLIT_HZ = 250.0
    const val MIN_SECONDS = 60
    const val WITHIN = 0.015
    const val STEP = 0.0005
    /** Outside the peak itself. */
    const val BESIDE = 0.0045
    const val SHARP = 4.0
    val HARMONICS = intArrayOf(1, 2, 4)

    const val SMOOTH_MS = 8.0
    /** Of the strongest place in the beat. */
    const val PEAK = 0.35
    /** The tracker has a beat this long after its attack (the median of 95 windows, 65 % within 15 ms of it). */
    const val HEARD_LATE_MS = 13.0
    const val ABOUT_MS = 60.0
    const val RIGHT_MS = 25.0
  }
}
