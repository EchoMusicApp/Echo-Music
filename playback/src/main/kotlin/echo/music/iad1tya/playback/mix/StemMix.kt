package echo.music.iad1tya.playback.mix

import echo.music.iad1tya.playback.audio.MonoPcm
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A song's transition window split into stems (vocals, drums, bass, other), at the mixer's rate,
 * from song frame [startFrame]. The four sum to the song.
 */
class StemWindow(val startFrame: Long, val vocals: Array<FloatArray>, val drums: Array<FloatArray>, val bass: Array<FloatArray>, val other: Array<FloatArray>) {
  val frames: Int
    get() = vocals[0].size

  val endFrame: Long
    get() = startFrame + frames

  fun covers(f: Long) = f >= startFrame && f < endFrame

  /** The song itself (the stems summed) at [f], channel [c]. */
  fun mix(f: Long, c: Int): Float {
    val i = (f - startFrame).toInt()
    return vocals[c][i] + drums[c][i] + bass[c][i] + other[c][i]
  }
}

/**
 * The stem mix of a transition, after automix-engine (VertexSelection, LGPL-2.1: its stem curves
 * and numbers, reimplemented): bars of the blend 0..[bars], the cue where the next song takes over.
 *
 * The next song: its other parts from bar 0.35 (high-passed at 320 Hz until shortly before the
 * cue), its drums from 0.75 (high-passed at 170 Hz until the cue), its bass over the bar before the
 * cue; its vocals silent until its first line after the blend. The outgoing song: its other parts
 * start to go at bar 2 (and are dulled at 3.6 kHz in the second half), drums and bass from before
 * the cue, its vocals fade half a bar after its last line; none of it below a floor, which then
 * fades while the next song settles.
 */
class StemCurves(val bars: Float, val cueBar: Float, val outLastLineBar: Float?, val floor: Float) {
  private val k = bars / 8f
  private val tail = minOf(7.5f * k, cueBar + 0.45f * k)

  private fun x(b: Float, s: Float, e: Float): Float {
    val t = if (e <= s) (if (b >= e) 1f else 0f) else ((b - s) / (e - s)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
  }

  private fun fi(b: Float, s: Float, e: Float) = sin(PI / 2 * x(b, s, e)).toFloat()

  private fun fo(b: Float, s: Float, e: Float) = cos(PI / 2 * x(b, s, e)).toFloat()

  private fun floored(g: Float) = floor + (1 - floor) * g

  /** Outgoing stem gains at bar [b] (past the blend: the floor, faded by [fillLeft] 1..0). */
  fun outgoing(b: Float, fillLeft: Float, dst: FloatArray) {
    if (b >= bars) {
      // The floor while the next song settles at its own tempo: no drums (two kits drifting apart
      // by a few ms sound like lag), no bass; its other parts and voice only.
      val g = floor * fillLeft
      dst[0] = g; dst[1] = 0f; dst[2] = 0f; dst[3] = g; dst[4] = 0f
      return
    }
    val vStart = minOf(bars, outLastLineBar ?: cueBar)
    dst[VOCALS] = floored(fo(b, vStart, minOf(bars, vStart + 0.5f * k)))
    dst[DRUMS] = floored(0.68f * fo(b, tail, bars) + 0.32f * fo(b, maxOf(3f * k, cueBar - 2.5f * k), tail))
    // One bassline at a time: the outgoing one goes over the bar before the cue, no floor.
    dst[BASS] = fo(b, maxOf(1f * k, cueBar - 2f * k), minOf(7.7f * k, cueBar + 0.15f * k))
    dst[OTHER] = floored(0.72f * fo(b, tail, bars) + 0.28f * fo(b, 2f * k, tail))
    dst[DARK] = OUT_DARK_SWEEP * fi(b, 4f * k, 6.5f * k) * fo(b, 7f * k, bars)
  }

  /** Incoming stem gains at bar [b] (vocals apart: see [StemMixSource]); [dst][4], [5]: high-pass amounts. */
  fun incoming(b: Float, dst: FloatArray) {
    val bedEnd = minOf(7.5f * k, cueBar + 0.25f * k)
    val rhythmEnd = minOf(7.7f * k, cueBar + 0.15f * k)
    dst[VOCALS] = 0f
    dst[DRUMS] = fi(b, 0.75f * k, rhythmEnd)
    dst[BASS] = fi(b, maxOf(1f * k, cueBar - 2f * k), rhythmEnd)
    dst[OTHER] = fi(b, 0.35f * k, bedEnd)
    // High-pass sweeps (cutoff, not wet/dry): about 250 Hz on its other parts, 120 Hz on its drums,
    // down to nothing a bar before the cue.
    val open = maxOf(1.5f * k, cueBar - 1f * k)
    dst[4] = IN_OTHER_SWEEP * (1f - fi(b, 1f * k, open))
    dst[5] = IN_DRUMS_SWEEP * (1f - fi(b, 1.5f * k, open))
  }

  companion object {
    const val VOCALS = 0
    const val DRUMS = 1
    const val BASS = 2
    const val OTHER = 3
    const val DARK = 4
    /** On [ChannelStrip]'s sweep scales: ~250 Hz, ~120 Hz high-pass; ~6 kHz low-pass. */
    // Off: with stems the layers are made by their levels; the user heard the filters as cheap.
    const val IN_OTHER_SWEEP = 0f
    const val IN_DRUMS_SWEEP = 0f
    const val OUT_DARK_SWEEP = 0f
  }
}

/**
 * The next song read from its stems with the transition's gains, before the time stretch: its
 * frames go through the stretcher like the plain decode would. Past the window, the plain decode.
 *
 * [blendStart] is the song frame where the blend starts, [blendFrames] the blend's length in this
 * song's frames (at the blend's stretch). The vocals come in at their first line after the blend
 * ([revealAt], two stages as automix-engine: to about 0.4 before the line, whole just after).
 */
class StemMixSource(
  private val inner: PcmSource,
  private val window: StemWindow,
  private val curves: StemCurves,
  private val blendStart: Long,
  private val blendFrames: Double,
  rate: Int,
  private val channels: Int = 2,
  /** The latest the vocals may come in, in frames after the blend (the next song settling). */
  latestAfterBlend: Long = (6.48 * rate).toLong(),
) : PcmSource {
  private var position = blendStart
  private val gains = FloatArray(6)
  private val otherStrip = ChannelStrip(rate, channels).apply { gain = 0f }
  private val drumsStrip = ChannelStrip(rate, channels).apply { gain = 0f }
  private val otherBuf = FloatArray(SUB * channels)
  private val drumsBuf = FloatArray(SUB * channels)
  private val sumBuf = FloatArray(SUB * channels)
  private val tmp = FloatArray(4096 * channels)
  private val lead = (0.6 * rate).toLong()
  private val tailLen = (0.6 * rate).toLong()

  /** Where the next song's vocals come in (song frame): its first line after the blend. */
  val revealAt: Long =
    minOf(
      findLine(window, (blendStart + blendFrames).toLong(), rate),
      window.endFrame - lead - tailLen,
      (blendStart + blendFrames).toLong() + latestAfterBlend,
    )
  /** By when they are whole. */
  val revealEnd: Long = revealAt + tailLen

  override fun read(dst: FloatArray, maxFrames: Int): Int {
    // Keep the decode in step: its frames are read and dropped where the stems stand for them.
    val n = minOf(maxFrames, tmp.size / channels)
    val got = inner.read(tmp, n)
    if (got <= 0) return got
    var i = 0
    while (i < got) {
      val f = position + i
      if (!window.covers(f)) {
        for (c in 0 until channels) dst[i * channels + c] = tmp[i * channels + c]
        i++
        continue
      }
      val m = minOf(SUB, got - i, (window.endFrame - f).toInt())
      val bar = ((f - blendStart) / blendFrames * curves.bars).toFloat()
      curves.incoming(bar, gains)
      otherStrip.gain = gains[StemCurves.OTHER]
      otherStrip.highPass = gains[4]
      drumsStrip.gain = gains[StemCurves.DRUMS]
      drumsStrip.highPass = gains[5]
      val w0 = (f - window.startFrame).toInt()
      for (j in 0 until m) for (c in 0 until channels) {
        otherBuf[j * channels + c] = window.other[c][w0 + j]
        drumsBuf[j * channels + c] = window.drums[c][w0 + j]
      }
      java.util.Arrays.fill(sumBuf, 0f)
      otherStrip.processAdd(otherBuf, 0, sumBuf, 0, m)
      drumsStrip.processAdd(drumsBuf, 0, sumBuf, 0, m)
      for (j in 0 until m) {
        val v = vocalGain(f + j)
        for (c in 0 until channels) {
          dst[(i + j) * channels + c] =
            sumBuf[j * channels + c] + window.vocals[c][w0 + j] * v + window.bass[c][w0 + j] * gains[StemCurves.BASS]
        }
      }
      i += m
    }
    position += got
    return got
  }

  /** The next song's vocal gain at its frame [f]. */
  fun vocalGain(f: Long): Float {
    if (f < revealAt - lead) return 0f
    if (f < revealAt) return 0.4f * smooth((f - (revealAt - lead)).toFloat() / lead)
    if (f < revealEnd) return 0.4f + 0.6f * smooth((f - revealAt).toFloat() / tailLen)
    return 1f
  }

  private fun smooth(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3 - 2 * x)
  }

  companion object {
    /**
     * The first vocal line in [w] from song frame [from]: 50 ms frames of the vocal stem, a
     * threshold 15 dB under its 75th percentile (not under -42 dB), a line being 0.75 s of voice
     * after a pause (automix-engine's rule). None: the window's end.
     */
    fun findLine(w: StemWindow, from: Long, rate: Int): Long {
      val hop = rate / 20
      val n = w.frames / hop
      if (n < 4) return w.endFrame
      val db = FloatArray(n) { k ->
        var s = 0.0
        for (i in k * hop until (k + 1) * hop) {
          val m = (w.vocals[0][i] + w.vocals[1][i]) * 0.5
          s += m * m
        }
        (10 * log10(s / hop + 1e-12)).toFloat()
      }
      val sorted = db.sorted()
      val ref = sorted[(sorted.size * 0.75).toInt().coerceAtMost(sorted.size - 1)]
      val thr = maxOf(-42f, ref - 15f)
      val active = BooleanArray(n) { k ->
        var c = 0
        for (j in maxOf(0, k - 1)..minOf(n - 1, k + 1)) if (db[j] > thr) c++
        c >= 2
      }
      val first = ((from - w.startFrame) / hop).toInt().coerceIn(1, n - 1)
      for (k in first until n) {
        if (active[k] && !active[k - 1]) {
          var len = 0
          while (k + len < n && active[k + len]) len++
          if (len >= 15) return w.startFrame + k.toLong() * hop
        }
      }
      return w.endFrame
    }

    /** RMS of a buffer, for the tests. */
    fun rms(x: FloatArray): Double = sqrt(x.sumOf { it.toDouble() * it } / x.size.coerceAtLeast(1))
  }
}

/**
 * The outgoing song through its stems with the transition's gains, frame by frame, in place of
 * the player's samples (which the stems sum to).
 */
class StemOutgoing(private val window: StemWindow, private val curves: StemCurves, rate: Int, private val channels: Int = 2) {
  private val gains = FloatArray(5)
  private val otherStrip = ChannelStrip(rate, channels).apply { gain = 1f }
  private val otherBuf = FloatArray(SUB * channels)
  private val sumBuf = FloatArray(SUB * channels)

  /**
   * Writes [n] (at most [SUB]) frames from song frame [f], the first at bar [bar] (fill 1..0 past
   * the blend), into [dst] at [at]; frames outside the window are silence.
   */
  fun block(f: Long, n: Int, bar: Float, fillLeft: Float, dst: FloatArray, at: Int) {
    curves.outgoing(bar, fillLeft, gains)
    otherStrip.gain = gains[StemCurves.OTHER]
    otherStrip.lowPass = gains[StemCurves.DARK]
    for (j in 0 until n) for (c in 0 until channels) {
      val w = f + j - window.startFrame
      otherBuf[j * channels + c] = if (window.covers(f + j)) window.other[c][w.toInt()] else 0f
    }
    java.util.Arrays.fill(sumBuf, 0f)
    otherStrip.processAdd(otherBuf, 0, sumBuf, 0, n)
    for (j in 0 until n) {
      val inside = window.covers(f + j)
      val w = (f + j - window.startFrame).toInt()
      for (c in 0 until channels) {
        dst[at + j * channels + c] =
          if (!inside) 0f
          else sumBuf[j * channels + c] + window.vocals[c][w] * gains[StemCurves.VOCALS] +
            window.drums[c][w] * gains[StemCurves.DRUMS] + window.bass[c][w] * gains[StemCurves.BASS]
      }
    }
  }
}

/** Frames per step of the stems' gains (the strips ease within it). */
const val SUB = 64

/**
 * The transition's loudness ridden smoothly from the outgoing song's level to the next one's, after
 * automix-engine's smooth_loudness_control (LGPL-2.1; reimplemented): both songs' stems are known
 * before the blend, so it is worked out ahead. In 100 ms steps: the blend as it will sound (stems
 * times their gains), its level against a straight line from the outgoing song's level to the next
 * one's; the correction kept within -3..+5 dB, smoothed (Gaussian, 2 steps), eased to none over
 * 0.5 s at both ends. Without it the next song's drop on the cue, with the outgoing one still most
 * of the way up, lands 4-5 dB loud: the "dry" entry the user heard.
 */
object StemLoudness {
  const val STEP = 4_800

  /**
   * Corrections for each [STEP] frames of the transition from the outgoing song's frame [trigger]:
   * the blend ([blendFrames]) and the settling after it ([afterFrames]). The next song's frames
   * advance at [speed] in the blend, then at 1.
   */
  fun plan(
    out: StemWindow,
    inc: StemWindow,
    curves: StemCurves,
    nextSong: StemMixSource,
    trigger: Long,
    blendFrames: Long,
    afterFrames: Long,
    incStart: Long,
    speed: Double,
  ): FloatArray {
    val total = blendFrames + afterFrames
    val n = (total / STEP).toInt().coerceAtLeast(1)
    val mixPow = DoubleArray(n)
    val outPow = DoubleArray(n)
    val inPow = DoubleArray(n)
    val og = FloatArray(5)
    val ig = FloatArray(6)
    val sub = 480
    for (k in 0 until n) {
      var sm = 0.0
      var so = 0.0
      var si = 0.0
      var v = k.toLong() * STEP
      while (v < (k + 1L) * STEP) {
        val bar = (v.toDouble() / blendFrames * curves.bars).toFloat()
        val fillLeft =
          if (v < blendFrames) 1f
          else (1f - ((v - blendFrames).toFloat() / afterFrames.coerceAtLeast(1)).coerceIn(0f, 1f)).let { it * it * (3 - 2 * it) }
        curves.outgoing(bar, fillLeft, og)
        if (v < blendFrames) curves.incoming(bar, ig) else { ig[0] = 1f; ig[1] = 1f; ig[2] = 1f; ig[3] = 1f }
        for (j in 0 until sub) {
          val vv = v + j
          val of = trigger + vv
          val inf = incStart + (if (vv < blendFrames) vv * speed else blendFrames * speed + (vv - blendFrames)).toLong()
          var o = 0.0
          var full = 0.0
          if (out.covers(of)) {
            val w = (of - out.startFrame).toInt()
            for (c in 0..1) {
              o += out.vocals[c][w] * og[0] + out.drums[c][w] * og[1] + out.bass[c][w] * og[2] + out.other[c][w] * og[3]
              full += out.vocals[c][w] + out.drums[c][w] + out.bass[c][w] + out.other[c][w]
            }
          }
          var i = 0.0
          var ifull = 0.0
          if (inc.covers(inf)) {
            val w = (inf - inc.startFrame).toInt()
            val vg = nextSong.vocalGain(inf)
            for (c in 0..1) {
              i += inc.vocals[c][w] * vg + inc.drums[c][w] * ig[1] + inc.bass[c][w] * ig[2] + inc.other[c][w] * ig[3]
              ifull += inc.vocals[c][w] + inc.drums[c][w] + inc.bass[c][w] + inc.other[c][w]
            }
          }
          sm += (o + i) * (o + i) / 4
          so += full * full / 4
          si += ifull * ifull / 4
        }
        v += sub
      }
      mixPow[k] = sm / STEP
      outPow[k] = so / STEP
      inPow[k] = si / STEP
    }
    fun rms(x: Double) = kotlin.math.sqrt(x)
    val edge = maxOf(2, n / 8)
    val refOut = outPow.take(edge).map(::rms).sorted().let { it[it.size / 2] }
    val refIn = inPow.takeLast(edge).filter { it > 0 }.map(::rms).sorted().let { if (it.isEmpty()) refOut else it[it.size / 2] }
    val lo = 10.0.pow(-3.0 / 20)
    val hi = 10.0.pow(5.0 / 20)
    val corr = DoubleArray(n) { k ->
      val target = refOut + (refIn - refOut) * k / (n - 1).coerceAtLeast(1)
      val cur = rms(mixPow[k])
      if (cur < 1e-6) 1.0 else (target / cur).coerceIn(lo, hi)
    }
    // Gaussian smoothing, sigma 2 steps.
    val smooth = DoubleArray(n) { k ->
      var a = 0.0
      var w = 0.0
      for (d in -6..6) {
        val j = (k + d).coerceIn(0, n - 1)
        val g = kotlin.math.exp(-d * d / 8.0)
        a += corr[j] * g
        w += g
      }
      a / w
    }
    // Eased to none over 0.5 s at both ends.
    val taper = 5
    return FloatArray(n) { k ->
      val e = minOf(k, n - 1 - k).coerceAtMost(taper).toDouble() / taper
      val t = kotlin.math.sin(e * Math.PI / 2).let { it * it }
      (1.0 + (smooth[k] - 1.0) * t).toFloat()
    }
  }

  private fun Double.pow(x: Double) = Math.pow(this, x)
}

/**
 * Lines the next song's drums up with the outgoing song's, by ear as a DJ does: the beat grids come
 * from a few seconds of each song and can be off by tens of ms (even half a beat) where a blend
 * starts far into the next song. Both songs' drum stems over the blend, onset envelopes in 5 ms
 * steps, cross-correlated over at most half a beat; the lag where the kicks meet.
 */
object StemAlign {
  /**
   * How much later (ms, in output time) the next song's drums hit than the outgoing song's when it
   * starts at [incFrom] while the outgoing one is at [outFrom], read at [speed] over [frames]
   * output frames; null when there are too few drums to tell.
   */
  fun lagMs(out: StemWindow, outFrom: Long, inc: StemWindow, incFrom: Long, speed: Double, frames: Long, beatMs: Double, rate: Int): Double? {
    val hop = rate / 200
    val n = (frames / hop).toInt()
    if (n < 400) return null
    // The kicks only (the drum stem under ~120 Hz): hi-hats on the off-beats would lock half a
    // beat off.
    val alpha = 1 - kotlin.math.exp(-2 * Math.PI * 120.0 / rate)
    fun onsets(w: StemWindow, from: Long, step: Double): DoubleArray {
      val e = DoubleArray(n)
      var lp = 0.0
      for (k in 0 until n) {
        var s = 0.0
        for (j in 0 until hop) {
          val f = from + ((k.toLong() * hop + j) * step).toLong()
          if (!w.covers(f)) continue
          val i = (f - w.startFrame).toInt()
          lp += ((w.drums[0][i] + w.drums[1][i]) * 0.5 - lp) * alpha
          s += lp * lp
        }
        e[k] = kotlin.math.ln(s + 1e-9)
      }
      return DoubleArray(n) { if (it == 0) 0.0 else maxOf(0.0, e[it] - e[it - 1]) }
    }
    val a = onsets(out, outFrom, 1.0)
    val b = onsets(inc, incFrom, speed)
    val maxLag = (beatMs / 2 / 5).toInt().coerceAtLeast(1)
    // In 4 s pieces across the blend: the lag of each piece where both songs have drums and the
    // kicks clearly meet at one lag; the median of those.
    val seg = 800
    val lags = ArrayList<Int>()
    var from = maxLag
    while (from + seg + maxLag <= n) {
      var best = 0
      var bestScore = 0.0
      var total = 0.0
      for (lag in -maxLag..maxLag) {
        var sc = 0.0
        for (k in from until from + seg) sc += a[k] * b[k + lag]
        total += sc
        if (sc > bestScore) {
          bestScore = sc
          best = lag
        }
      }
      val mean = total / (2 * maxLag + 1)
      if (bestScore > 1e-6 && bestScore >= 1.3 * mean) lags += best
      from += seg / 2
    }
    if (lags.size < 2) return null
    lags.sort()
    return lags[lags.size / 2] * 5.0
  }
}

/**
 * The same alignment as [StemAlign] without stems: the kick band of the songs themselves (both
 * mixes under ~120 Hz: kick and bass, the bass's onsets mostly on the kicks). Interleaved stereo at
 * [rate]; [a] from frame [aStart] of the outgoing song, [b] from frame [bStart] of the next one.
 */
object KickAlign {
  fun lagMs(a: FloatArray, aStart: Long, aFrom: Long, b: FloatArray, bStart: Long, bFrom: Long, speed: Double, frames: Long, beatMs: Double, rate: Int): Double? {
    fun window(x: FloatArray, start: Long): StemWindow {
      val n = x.size / 2
      val l = FloatArray(n) { x[it * 2] }
      val r = FloatArray(n) { x[it * 2 + 1] }
      val z = Array(2) { FloatArray(n) }
      return StemWindow(start, z, arrayOf(l, r), z, z)
    }
    return StemAlign.lagMs(window(a, aStart), aFrom, window(b, bStart), bFrom, speed, frames, beatMs, rate)
  }
}

/**
 * The fine alignment without a beat tracker (Beat This! may be off, or have been turned off after a
 * crash): the kicks of both songs, cross-correlated over a window narrow enough that only the small
 * offset the beat grids leave behind can be found — never a whole beat, and never an off-beat
 * bassline, which is what a wide kick-band match locks onto.
 */
object MonoKickAlign {
  /**
   * [out] and [inc] are windows of the two songs decoded from [outWindowMs] and [incWindowMs]; the
   * blend starts at [outFromMs] in the outgoing song's time and at [incFromMs] in the next one's.
   * Both are read on the same 5 ms grid from there, the next song at [speed].
   */
  fun lagMs(
    out: MonoPcm,
    outWindowMs: Double,
    outFromMs: Double,
    inc: MonoPcm,
    incWindowMs: Double,
    incFromMs: Double,
    speed: Double,
    overlapMs: Double,
    withinMs: Double = 60.0,
  ): Double? {
    val hopMs = 5.0
    val hops = (overlapMs / hopMs).toInt()
    if (hops < 200) return null
    // The kick and the bass under ~120 Hz: the hi-hats either side of the beat would pull it off.
    fun onsets(pcm: MonoPcm, windowMs: Double, fromMs: Double, step: Double): DoubleArray? {
      val rate = pcm.sampleRate
      if (rate <= 0) return null
      val alpha = 1 - kotlin.math.exp(-2 * Math.PI * 120.0 / rate)
      val perHop = (hopMs / 1000.0 * rate).toInt().coerceAtLeast(1)
      val offset = (fromMs - windowMs) / 1000.0 * rate
      val e = DoubleArray(hops)
      var lp = 0.0
      for (k in 0 until hops) {
        val base = (offset + k * hopMs * step / 1000.0 * rate).toInt()
        var s = 0.0
        for (j in 0 until perHop) {
          val i = base + j
          if (i < 0 || i >= pcm.samples.size) continue
          lp += (pcm.samples[i] - lp) * alpha
          s += lp * lp
        }
        e[k] = kotlin.math.ln(s + 1e-9)
      }
      return DoubleArray(hops) { if (it == 0) 0.0 else maxOf(0.0, e[it] - e[it - 1]) }
    }
    val a = onsets(out, outWindowMs, outFromMs, 1.0) ?: return null
    val b = onsets(inc, incWindowMs, incFromMs, speed) ?: return null
    val maxLag = (withinMs / hopMs).toInt().coerceAtLeast(1)
    // In 4 s pieces: the lag of each piece where the kicks clearly meet at one lag; the median.
    val seg = 800
    val lags = ArrayList<Int>()
    var from = maxLag
    while (from + seg + maxLag <= hops) {
      var best = 0
      var bestScore = 0.0
      var total = 0.0
      for (lag in -maxLag..maxLag) {
        var sc = 0.0
        for (k in from until from + seg) sc += a[k] * b[k + lag]
        total += sc
        if (sc > bestScore) {
          bestScore = sc
          best = lag
        }
      }
      val mean = total / (2 * maxLag + 1)
      if (bestScore > 1e-6 && bestScore >= 1.3 * mean) lags += best
      from += seg / 2
    }
    if (lags.size < 2) return null
    lags.sort()
    // A lag of `l` hops is how much later the next song's kicks land: positive means late.
    return lags[lags.size / 2] * hopMs
  }
}

/**
 * The next song lined up on the outgoing one by their beats as Beat This! hears them right where
 * the blend is (the beat grids are measured elsewhere in each song and drift by tens of ms over a
 * minute; a kick-band match can lock on an off-beat bassline): for each of the next song's beats in
 * the blend, how far after the nearest outgoing beat it would sound; the median.
 */
object BeatAlign {
  /**
   * [out] is the outgoing song from [outStartMs], [inc] the next one from [incStartMs]; the blend
   * starts at [triggerMs] with the next song at [incomingStartMs], read at [speed], for
   * [overlapMs]. Null when too few beats pair up.
   */
  fun lagMs(
    tracker: echo.music.iad1tya.playback.audio.BeatTracker,
    out: echo.music.iad1tya.playback.audio.MonoPcm,
    outStartMs: Double,
    inc: echo.music.iad1tya.playback.audio.MonoPcm,
    incStartMs: Double,
    triggerMs: Double,
    incomingStartMs: Double,
    speed: Double,
    overlapMs: Double,
    beatMs: Double,
  ): Double? {
    val ob = tracker.track(out)?.beatsMs?.map { it + outStartMs }?.sorted() ?: return null
    val ib = tracker.track(inc)?.beatsMs?.map { it + incStartMs } ?: return null
    if (ob.size < 8) return null
    val diffs = ArrayList<Double>()
    for (b in ib) {
      if (b < incomingStartMs || b > incomingStartMs + overlapMs * speed) continue
      val t = triggerMs + (b - incomingStartMs) / speed
      var i = java.util.Collections.binarySearch(ob, t).let { if (it < 0) -it - 1 else it }
      if (i >= ob.size) i = ob.size - 1
      val near = listOfNotNull(ob.getOrNull(i), ob.getOrNull(i - 1)).minByOrNull { kotlin.math.abs(it - t) } ?: continue
      val d = t - near
      if (kotlin.math.abs(d) < beatMs / 2) diffs += d
    }
    if (diffs.size < 8) return null
    diffs.sort()
    val median = diffs[diffs.size / 2]
    // The pairs must agree with each other: beats lined up one way, not half of them on the beat and
    // half on the next one (a grid a fraction of a beat out). Such a "median" is a wrong number, and
    // applied it lands the blend further off than the planner had it.
    val near = diffs.count { kotlin.math.abs(it - median) <= beatMs / 8 }
    if (near < diffs.size * 0.6) return null
    return median
  }
}

/**
 * Where the next song's beats fall against the outgoing ones in the blend, to the millisecond, the
 * same on the bench and on the phone: Beat This! says which beat goes on which ([BeatAlign], its
 * beats a few ms either way), then the kicks of both songs, cross-correlated at 1 ms within
 * [FINE_MS] of it, give the last few milliseconds a flam is made of. The search is that narrow so it
 * can never move to another beat or onto an off-beat bassline. Without the tracker (or when its
 * beats disagree) the kicks alone, within [KICKS_ONLY_MS] of the grids.
 */
object MixAlign {
  class Result(val lagMs: Double, val coarseMs: Double?, val fineMs: Double?) {
    override fun toString(): String =
      when {
        coarseMs != null -> "%.1f ms late (beat tracker %.1f, kicks %s)".format(lagMs, coarseMs, fineMs?.let { "%+.1f".format(it) } ?: "unclear")
        else -> "%.1f ms late (kicks only)".format(lagMs)
      }
  }

  const val FINE_MS = 16.0
  const val KICKS_ONLY_MS = 30.0
  private const val HOP_MS = 1.0

  fun lagMs(
    tracker: echo.music.iad1tya.playback.audio.BeatTracker?,
    out: echo.music.iad1tya.playback.audio.MonoPcm,
    outStartMs: Double,
    inc: echo.music.iad1tya.playback.audio.MonoPcm,
    incStartMs: Double,
    triggerMs: Double,
    incomingStartMs: Double,
    speed: Double,
    overlapMs: Double,
    beatMs: Double,
  ): Result? {
    val coarse =
      tracker?.let {
        runCatching { BeatAlign.lagMs(it, out, outStartMs, inc, incStartMs, triggerMs, incomingStartMs, speed, overlapMs, beatMs) }.getOrNull()
      }
    if (coarse != null) {
      val fine = fineMs(out, outStartMs, triggerMs, inc, incStartMs, incomingStartMs + coarse * speed, speed, overlapMs, FINE_MS)
      return Result(coarse + (fine ?: 0.0), coarse, fine)
    }
    val kicks = fineMs(out, outStartMs, triggerMs, inc, incStartMs, incomingStartMs, speed, overlapMs, KICKS_ONLY_MS) ?: return null
    return Result(kicks, null, kicks)
  }

  /**
   * How much later (ms) the next song's kicks land than the outgoing ones, within [withinMs]: both
   * read on a 1 ms grid from where the blend starts in each ([outFromMs], [incFromMs], the next song
   * at [speed]), over the whole blend; the correlation peak placed between steps. Null when there is
   * no clear peak inside the range (no kicks, or the offset is bigger).
   */
  fun fineMs(
    out: echo.music.iad1tya.playback.audio.MonoPcm,
    outWindowMs: Double,
    outFromMs: Double,
    inc: echo.music.iad1tya.playback.audio.MonoPcm,
    incWindowMs: Double,
    incFromMs: Double,
    speed: Double,
    overlapMs: Double,
    withinMs: Double,
    /** The band read: the kick's (150 Hz) between two songs, wider for one song against itself. */
    lowPassHz: Double = 150.0,
    /** The shortest stretch (ms) read: a whole blend by default, a few bars for a check per segment. */
    minHops: Int = 4_000,
  ): Double? {
    val hops = (overlapMs / HOP_MS).toInt()
    if (hops < minHops) return null
    val a = kickOnsets(out, outWindowMs, outFromMs, 1.0, hops, lowPassHz) ?: return null
    val b = kickOnsets(inc, incWindowMs, incFromMs, speed, hops, lowPassHz) ?: return null
    val maxLag = (withinMs / HOP_MS).toInt()
    val scores = DoubleArray(2 * maxLag + 1)
    for (li in scores.indices) {
      val lag = li - maxLag
      var s = 0.0
      for (k in maxOf(0, -lag) until minOf(hops, hops - lag)) s += a[k] * b[k + lag]
      scores[li] = s
    }
    val bi = scores.indices.maxByOrNull { scores[it] } ?: return null
    val mean = scores.average()
    if (scores[bi] <= 1e-9 || scores[bi] < 1.15 * mean) return null
    // At the edge of the range: the real offset lies outside it, and the edge is not it.
    if (bi == 0 || bi == scores.size - 1) return null
    val y0 = scores[bi - 1]
    val y1 = scores[bi]
    val y2 = scores[bi + 1]
    val den = y0 - 2 * y1 + y2
    val frac = if (den < 0) (0.5 * (y0 - y2) / den).coerceIn(-0.5, 0.5) else 0.0
    return (bi - maxLag + frac) * HOP_MS
  }

  /**
   * The kick's attacks on a 1 ms grid: the song under 150 Hz (two poles), its energy smoothed over
   * ~3 ms, the rises of its log. The same filters on both songs delay both alike.
   */
  private fun kickOnsets(
    pcm: echo.music.iad1tya.playback.audio.MonoPcm,
    windowMs: Double,
    fromMs: Double,
    step: Double,
    hops: Int,
    lowPassHz: Double = 150.0,
  ): DoubleArray? {
    val rate = pcm.sampleRate
    if (rate <= 0) return null
    val x = pcm.samples
    val first = ((fromMs - windowMs) / 1000.0 * rate).toInt()
    val samplesPerHop = HOP_MS / 1000.0 * rate * step
    val last = (first + hops * samplesPerHop).toInt() + 1
    if (last <= 0 || first >= x.size) return null
    val w = 2 * Math.PI * minOf(lowPassHz, rate * 0.45) / rate
    val cw = kotlin.math.cos(w)
    val alpha = kotlin.math.sin(w) / (2 * 0.7071067811865476)
    val a0 = 1 + alpha
    val b0 = (1 - cw) / 2 / a0
    val b1 = (1 - cw) / a0
    val a1 = -2 * cw / a0
    val a2 = (1 - alpha) / a0
    val smooth = 1 - kotlin.math.exp(-1.0 / (0.003 * rate))
    // The filters start from silence: run them ~100 ms before the window so its first hops do not
    // read that start as an attack (the same false attack at the same place in both songs would
    // pull every reading to 0 ms). Where the song has no 100 ms before, those hops read no attack.
    val warm = (0.1 * rate).toInt()
    val from = maxOf(0, first - warm)
    val settled = from + warm
    val to = minOf(x.size, last)
    if (to <= from) return null
    val env = FloatArray(to - from)
    var z1 = 0.0
    var z2 = 0.0
    var e = 0.0
    for (i in from until to) {
      val v = x[i].toDouble()
      val y = b0 * v + z1
      z1 = b1 * v - a1 * y + z2
      z2 = b0 * v - a2 * y
      e += (y * y - e) * smooth
      env[i - from] = e.toFloat()
    }
    val log = DoubleArray(hops) { k ->
      val i = (first + k * samplesPerHop).toInt()
      if (i < settled || i >= to) Double.NaN else kotlin.math.ln(env[i - from] + 1e-10)
    }
    var valid = 0
    val onsets =
      DoubleArray(hops) { k ->
        if (k == 0 || log[k].isNaN() || log[k - 1].isNaN()) 0.0 else maxOf(0.0, log[k] - log[k - 1]).also { valid++ }
      }
    return if (valid < hops / 2) null else onsets
  }
}
