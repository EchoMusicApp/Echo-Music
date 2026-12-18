package echo.music.iad1tya.playback.mix

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * One song's side of the mixer, like a DJ mixer's channel: gain, a 3-band kill EQ, slow tone trims,
 * and high-pass / low-pass sweeps. Settings ease per sample toward their targets, and the swept
 * filters are topology-preserving state-variable filters (Zavalishin), so nothing clicks while they
 * move.
 *
 * The EQ is a DJ isolator, as in Mixxx's Linkwitz-Riley EQ (GPL-2.0-or-later; the design, not its
 * code): 4th-order Linkwitz-Riley crossovers at 246 Hz and 2.5 kHz split the song in three bands
 * that sum back flat (the low band through the upper crossover's all-pass), each band with its own
 * gain down to silence. The EQ is only switched in while a band is cut, eased in and out, so the
 * song is untouched the rest of the time.
 */
class ChannelStrip(private val sampleRate: Int, private val channels: Int) {
  /** Targets, set once per block from [echo.music.iad1tya.playback.crossfade.AutomixPlanner.mixAt]. */
  var gain = 0f
  /** Low band (below ~250 Hz: kick, bass) cut, 0 (open) .. 1 (killed). */
  var bassCut = 0f
  /** Mid band (vocals, leads) cut, 0..1. */
  var midCut = 0f
  /** High band (above ~2.5 kHz: hats, cymbals, sibilance) cut, 0..1. */
  var highCut = 0f
  /**
   * Slow tone trims per band, in dB (positive: boost, negative: cut): the transition's matching of
   * the two songs' spectral tilt, e.g. a bright song against a dull one. Applied through the same
   * isolator path as the cuts, so when all are zero the song stays untouched.
   */
  var lowTrimDb = 0f
  var midTrimDb = 0f
  var highTrimDb = 0f
  var highPass = 0f
  var lowPass = 0f
  /**
   * Echo send (0..1): the song, through its filters, fed into a beat-synced delay whose repeats go
   * on (and fade) after the song's own gain is down: a DJ's echo out.
   */
  var echo = 0f
  /** Delay between repeats, in frames (set with [setEchoDelay]). */
  private var echoDelay = 0
  private var echoBuffer = FloatArray(0)
  private var echoPos = 0
  private var curEcho = 0f

  /** The echo's repeat time ([frames], e.g. half a beat) and how much each repeat keeps. */
  fun setEchoDelay(frames: Int, feedback: Float = 0.5f) {
    echoDelay = frames.coerceAtLeast(1)
    echoFeedback = feedback
    if (echoBuffer.size < echoDelay * channels) echoBuffer = FloatArray(echoDelay * channels)
  }

  private var echoFeedback = 0.5f

  private var curGain = 0f
  private var curBass = 0f
  private var curMid = 0f
  private var curHigh = 0f
  private var curLowTrim = 0f
  private var curMidTrim = 0f
  private var curHighTrim = 0f
  private var trimLowGain = 1.0
  private var trimMidGain = 1.0
  private var trimHighGain = 1.0
  /** How much of the EQ path is heard (0: the dry song, exactly). */
  private var curEq = 0f
  private var curHp = 0f
  private var curLp = 0f
  private var initialized = false

  private val ease = (1000.0 / (EASE_MS * sampleRate)).toFloat().coerceIn(0f, 1f)

  // The isolator: Linkwitz-Riley 4 (two Butterworth biquads) low/high at each crossover, per channel.
  private val lowLp = Array(channels) { arrayOf(Biquad.lowPass(sampleRate, LOW_HZ), Biquad.lowPass(sampleRate, LOW_HZ)) }
  private val lowHp = Array(channels) { arrayOf(Biquad.highPass(sampleRate, LOW_HZ), Biquad.highPass(sampleRate, LOW_HZ)) }
  private val highLp = Array(channels) { arrayOf(Biquad.lowPass(sampleRate, HIGH_HZ), Biquad.lowPass(sampleRate, HIGH_HZ)) }
  private val highHp = Array(channels) { arrayOf(Biquad.highPass(sampleRate, HIGH_HZ), Biquad.highPass(sampleRate, HIGH_HZ)) }
  private val lowAp = Array(channels) { Biquad.allPass(sampleRate, HIGH_HZ) }

  private var hpA1 = 1.0
  private var hpA2 = 0.0
  private var hpA3 = 0.0
  private val hpIc1 = DoubleArray(channels)
  private val hpIc2 = DoubleArray(channels)
  private var lpA1 = 1.0
  private var lpA2 = 0.0
  private var lpA3 = 0.0
  private val lpIc1 = DoubleArray(channels)
  private val lpIc2 = DoubleArray(channels)
  private var countdown = 0

  init {
    updateCoefficients()
  }

  /** Jumps to the targets: the first block of a song starts where it should, not eased in. */
  fun snap() {
    curGain = gain
    curBass = bassCut
    curMid = midCut
    curHigh = highCut
    curLowTrim = lowTrimDb
    curMidTrim = midTrimDb
    curHighTrim = highTrimDb
    curEq = if (eqWanted) 1f else 0f
    curHp = highPass
    curLp = lowPass
    curEcho = echo
    updateCoefficients()
    initialized = true
  }

  /**
   * Processes [frames] interleaved frames of [src] from [srcOffset] and adds the result into [dst]
   * from [dstOffset] (the mixer sums both songs' strips).
   */
  fun processAdd(src: FloatArray, srcOffset: Int, dst: FloatArray, dstOffset: Int, frames: Int) {
    if (!initialized) snap()
    for (f in 0 until frames) {
      curGain += (gain - curGain) * ease
      curBass += (bassCut - curBass) * ease
      curMid += (midCut - curMid) * ease
      curHigh += (highCut - curHigh) * ease
      curLowTrim += (lowTrimDb - curLowTrim) * ease
      curMidTrim += (midTrimDb - curMidTrim) * ease
      curHighTrim += (highTrimDb - curHighTrim) * ease
      curEq += ((if (eqWanted) 1f else 0f) - curEq) * eqEase
      curHp += (highPass - curHp) * ease
      curLp += (lowPass - curLp) * ease
      curEcho += (echo - curEcho) * ease
      if (--countdown <= 0) {
        countdown = UPDATE_SAMPLES
        updateCoefficients()
      }
      val hpWet = (curHp * 20f).coerceAtMost(1f).toDouble()
      val lpWet = (curLp * 20f).coerceAtMost(1f).toDouble()
      for (c in 0 until channels) {
        val x = src[srcOffset + f * channels + c].toDouble()
        var v = x
        if (curEq > EQ_OFF) {
          // Three bands that sum back to the song (all-passed), each with its gain.
          val lo = lowAp[c].run(lowLp[c][1].run(lowLp[c][0].run(x)))
          val rest = lowHp[c][1].run(lowHp[c][0].run(x))
          val mid = highLp[c][1].run(highLp[c][0].run(rest))
          val hi = highHp[c][1].run(highHp[c][0].run(rest))
          // The bass is killed outright (two basslines must never sound together); the mids and
          // highs are shelved, down to -26 dB, along a curve in dB: a mixer's EQ, which sounds
          // natural where a linear kill thinned the song and still let a voice through half-way.
          val eq =
            lo * ((1 - curBass) * trimLowGain) +
              mid * (shelf(curMid) * trimMidGain) +
              hi * (shelf(curHigh) * trimHighGain)
          v = x + (eq - x) * curEq
        } else if (eqRunning[c]) {
          eqRunning[c] = false
          resetEq(c)
        }
        if (curEq > EQ_OFF) eqRunning[c] = true
        // High-pass.
        run {
          val v3 = v - hpIc2[c]
          val v1 = hpA1 * hpIc1[c] + hpA2 * v3
          val v2 = hpIc2[c] + hpA2 * hpIc1[c] + hpA3 * v3
          hpIc1[c] = 2 * v1 - hpIc1[c]
          hpIc2[c] = 2 * v2 - hpIc2[c]
          val hp = v - SVF_K * v1 - v2
          v += (hp - v) * hpWet
        }
        // Low-pass.
        run {
          val v3 = v - lpIc2[c]
          val v1 = lpA1 * lpIc1[c] + lpA2 * v3
          val v2 = lpIc2[c] + lpA2 * lpIc1[c] + lpA3 * v3
          lpIc1[c] = 2 * v1 - lpIc1[c]
          lpIc2[c] = 2 * v2 - lpIc2[c]
          v += (v2 - v) * lpWet
        }
        var outV = (v * curGain).toFloat()
        if (echoDelay > 0) {
          // The repeats: what was sent a delay ago, fed back a little quieter each time, darker.
          val k = echoPos * channels + c
          val delayed = echoBuffer[k]
          echoBuffer[k] = (v.toFloat() * curEcho + delayed * echoFeedback)
          outV += delayed
        }
        dst[dstOffset + f * channels + c] += outV
      }
      if (echoDelay > 0) echoPos = (echoPos + 1) % echoDelay
    }
  }

  /** A band's gain for a cut of [cut] (0..1): 0 dB to [SHELF_DB], even in dB. */
  private fun shelf(cut: Float): Double = if (cut <= 0f) 1.0 else Math.pow(10.0, SHELF_DB * cut / 20.0)

  /** The EQ is heard only while a band is cut or trimmed (and eased out after). */
  private val eqWanted: Boolean
    get() =
      bassCut > 0.001f || midCut > 0.001f || highCut > 0.001f ||
        kotlin.math.abs(lowTrimDb) > 0.01f || kotlin.math.abs(midTrimDb) > 0.01f || kotlin.math.abs(highTrimDb) > 0.01f

  private val eqEase = (1000.0 / (EQ_EASE_MS * sampleRate)).toFloat().coerceIn(0f, 1f)
  private val eqRunning = BooleanArray(channels)

  private fun resetEq(c: Int) {
    lowLp[c].forEach { it.reset() }
    lowHp[c].forEach { it.reset() }
    highLp[c].forEach { it.reset() }
    highHp[c].forEach { it.reset() }
    lowAp[c].reset()
  }

  private fun updateCoefficients() {
    val nyq = sampleRate * 0.45
    val hpHz = MIN_HP_HZ * (MAX_HP_HZ / MIN_HP_HZ).pow(curHp.toDouble())
    var g = tan(PI * hpHz.coerceAtMost(nyq) / sampleRate)
    hpA1 = 1.0 / (1.0 + g * (g + SVF_K))
    hpA2 = g * hpA1
    hpA3 = g * hpA2
    val lpHz = MAX_LP_HZ * (MIN_LP_HZ / MAX_LP_HZ).pow(curLp.toDouble())
    g = tan(PI * lpHz.coerceAtMost(nyq) / sampleRate)
    lpA1 = 1.0 / (1.0 + g * (g + SVF_K))
    lpA2 = g * lpA1
    lpA3 = g * lpA2
    trimLowGain = dbToLinear(curLowTrim)
    trimMidGain = dbToLinear(curMidTrim)
    trimHighGain = dbToLinear(curHighTrim)
  }

  private fun dbToLinear(db: Float): Double = Math.pow(10.0, db / 20.0)

  companion object {
    private const val EASE_MS = 15.0
    /** Crossovers of the isolator (Mixxx's defaults). */
    private const val LOW_HZ = 246.0
    private const val HIGH_HZ = 2_484.0
    /** How long the EQ takes to come in or go out (the all-pass phase shift is not heard). */
    private const val EQ_EASE_MS = 40.0
    private const val EQ_OFF = 0.0005f
    /** The mid and high shelves' deepest cut (a DJ mixer's EQ, not a full kill). */
    private const val SHELF_DB = -26.0
    private const val MIN_HP_HZ = 20.0
    private const val MAX_HP_HZ = 900.0
    private const val MAX_LP_HZ = 20_000.0
    private const val MIN_LP_HZ = 700.0
    private const val SVF_K = 1.4142135623730951
    private const val UPDATE_SAMPLES = 32
  }
}

/** A transposed direct form II biquad (RBJ cookbook coefficients). */
internal class Biquad(
  private val b0: Double,
  private val b1: Double,
  private val b2: Double,
  private val a1: Double,
  private val a2: Double,
) {
  private var z1 = 0.0
  private var z2 = 0.0

  fun run(x: Double): Double {
    val y = b0 * x + z1
    z1 = b1 * x - a1 * y + z2
    z2 = b2 * x - a2 * y
    return y
  }

  fun reset() {
    z1 = 0.0
    z2 = 0.0
  }

  companion object {
    private const val Q = 0.7071067811865476

    private fun make(rate: Int, hz: Double, kind: Int): Biquad {
      val w = 2.0 * PI * hz / rate
      val cw = cos(w)
      val alpha = sin(w) / (2.0 * Q)
      val a0 = 1.0 + alpha
      val b =
        when (kind) {
          0 -> doubleArrayOf((1 - cw) / 2, 1 - cw, (1 - cw) / 2)
          1 -> doubleArrayOf((1 + cw) / 2, -(1 + cw), (1 + cw) / 2)
          else -> doubleArrayOf(1 - alpha, -2 * cw, 1 + alpha)
        }
      return Biquad(b[0] / a0, b[1] / a0, b[2] / a0, -2 * cw / a0, (1 - alpha) / a0)
    }

    fun lowPass(rate: Int, hz: Double) = make(rate, hz, 0)

    fun highPass(rate: Int, hz: Double) = make(rate, hz, 1)

    /** The 2nd-order all-pass a Linkwitz-Riley 4 low + high sum to. */
    fun allPass(rate: Int, hz: Double) = make(rate, hz, 2)
  }
}
