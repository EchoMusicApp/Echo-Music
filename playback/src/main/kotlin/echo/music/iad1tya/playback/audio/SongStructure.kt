package echo.music.iad1tya.playback.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The shape of a whole song, on its bar grid: where the intro ends and the first drop (or first
 * chorus at full power) comes, where breakdowns are, where the outro starts. A DJ mixes at those
 * moments: out of a song at a breakdown or its outro, into the next one so its drop lands as the
 * blend ends.
 *
 * From three loudness curves over the whole song (bass, all, highs; [Features], 100 ms blocks),
 * averaged per bar and per 8-bar phrase; the phrase grid is the one whose boundaries fall on the
 * biggest changes.
 */
object SongStructure {

  enum class Kind(val code: Char) {
    INTRO('I'),
    /** Full power: a drop, a chorus, a verse with the whole beat. */
    BODY('B'),
    /** The first bar of full power after an intro or a breakdown. */
    DROP('D'),
    /** Quieter, thinner (bass gone) in the middle of the song. */
    BREAKDOWN('K'),
    /** The bars right before a drop where the beat is back but the bass is not yet, or a riser. */
    BUILDUP('U'),
    OUTRO('O');

    companion object {
      fun of(c: Char) = entries.firstOrNull { it.code == c }
    }
  }

  data class Section(val startMs: Long, val endMs: Long, val kind: Kind, /** 0..100 */ val energy: Int)

  /** Loudness per 100 ms block of a whole song: bass (< 150 Hz), all, highs (> 4 kHz). */
  class Features(private val sampleRate: Int) {
    private val blockSamples = sampleRate / 10
    private val low = Lp(sampleRate, 150.0)
    private val high = Hp(sampleRate, 4_000.0)
    private var n = 0
    private var sLow = 0.0
    private var sAll = 0.0
    private var sHigh = 0.0
    private val lowB = ArrayList<Float>()
    private val allB = ArrayList<Float>()
    private val highB = ArrayList<Float>()

    // Timbre and harmony per half second (see [parts]): 12 log-spaced bands and 12 pitch classes,
    // from SUB_FFTS spectra spread over each half second.
    private val fftSize = if (sampleRate <= 24_000) 4_096 else 8_192
    private val hop = sampleRate / 2
    private val subHop = hop / SUB_FFTS
    private val ring = FloatArray(fftSize)
    private var ringPos = 0
    private var seen = 0L
    private var sinceFft = 0
    private var ffts = 0
    private val re = FloatArray(fftSize)
    private val im = FloatArray(fftSize)
    private val window = FloatArray(fftSize) { (0.5 - 0.5 * cos(2 * PI * it / (fftSize - 1))).toFloat() }
    private val bandOf = IntArray(fftSize / 2 + 1) { -1 }
    private val pitchOf = IntArray(fftSize / 2 + 1) { -1 }
    private val bandAcc = DoubleArray(12)
    private val pitchAcc = DoubleArray(12)
    private val frames = ArrayList<FloatArray>()

    init {
      val edges = DoubleArray(13) { 60.0 * Math.pow(10_000.0 / 60.0, it / 12.0) }
      for (k in 1..fftSize / 2) {
        val hz = k.toDouble() * sampleRate / fftSize
        bandOf[k] = (0 until 12).firstOrNull { hz >= edges[it] && hz < edges[it + 1] } ?: -1
        if (hz in 80.0..5_000.0) {
          pitchOf[k] = Math.floorMod(Math.round(12 * ln(hz / 440.0) / ln(2.0)).toInt() + 9, 12)
        }
      }
    }

    private fun spectrum() {
      for (i in 0 until fftSize) {
        re[i] = ring[(ringPos + i) % fftSize] * window[i]
        im[i] = 0f
      }
      BeatDsp.fft(re, im)
      for (k in 1..fftSize / 2) {
        val p = (re[k] * re[k] + im[k] * im[k]).toDouble()
        val b = bandOf[k]
        if (b >= 0) bandAcc[b] += p
        val c = pitchOf[k]
        if (c >= 0) pitchAcc[c] += p
      }
      if (++ffts == SUB_FFTS) {
        val pitchSum = pitchAcc.sum().coerceAtLeast(1e-12)
        frames += FloatArray(24) { if (it < 12) log10(bandAcc[it] + 1e-6).toFloat() else (pitchAcc[it - 12] / pitchSum).toFloat() }
        bandAcc.fill(0.0)
        pitchAcc.fill(0.0)
        ffts = 0
      }
    }

    /** Timbre (12 log bands) then harmony (12 pitch-class shares), one row per half second. */
    fun frames(): List<FloatArray> = frames

    fun add(x: FloatArray, from: Int = 0, count: Int = x.size - from) {
      for (i in from until from + count) {
        ring[ringPos] = x[i]
        ringPos = (ringPos + 1) % fftSize
        seen++
        if (++sinceFft >= subHop && seen >= fftSize) {
          sinceFft = 0
          spectrum()
        }
        val v = x[i].toDouble()
        val l = low.run(v)
        val h = high.run(v)
        sLow += l * l
        sAll += v * v
        sHigh += h * h
        if (++n == blockSamples) {
          lowB += sqrt(sLow / n).toFloat()
          allB += sqrt(sAll / n).toFloat()
          highB += sqrt(sHigh / n).toFloat()
          n = 0
          sLow = 0.0
          sAll = 0.0
          sHigh = 0.0
        }
      }
    }

    val blocks: Int
      get() = allB.size

    fun low() = lowB.toFloatArray()

    fun all() = allB.toFloatArray()

    fun high() = highB.toFloatArray()

    private class Lp(rate: Int, hz: Double) {
      private val b = biquad(rate, hz, true)
      private var z1 = 0.0
      private var z2 = 0.0

      fun run(x: Double): Double {
        val y = b[0] * x + z1
        z1 = b[1] * x - b[3] * y + z2
        z2 = b[2] * x - b[4] * y
        return y
      }
    }

    private class Hp(rate: Int, hz: Double) {
      private val b = biquad(rate, hz, false)
      private var z1 = 0.0
      private var z2 = 0.0

      fun run(x: Double): Double {
        val y = b[0] * x + z1
        z1 = b[1] * x - b[3] * y + z2
        z2 = b[2] * x - b[4] * y
        return y
      }
    }

    companion object {
      private fun biquad(rate: Int, hz: Double, lowPass: Boolean): DoubleArray {
        val w = 2 * PI * hz / rate
        val cw = cos(w)
        val alpha = sin(w) / (2 * 0.7071067811865476)
        val a0 = 1 + alpha
        return if (lowPass) {
          doubleArrayOf((1 - cw) / 2 / a0, (1 - cw) / a0, (1 - cw) / 2 / a0, -2 * cw / a0, (1 - alpha) / a0)
        } else {
          doubleArrayOf((1 + cw) / 2 / a0, -(1 + cw) / a0, (1 + cw) / 2 / a0, -2 * cw / a0, (1 - alpha) / a0)
        }
      }
    }
  }

  const val BLOCK_MS = 100.0
  const val PHRASE_BARS = 8

  /**
   * The sections of a song from its [features], on its bar grid ([bpm], a downbeat at
   * [barAnchorMs]). Null when the song is too short or has no beat.
   */
  fun analyze(features: Features, bpm: Float, barAnchorMs: Double, durationMs: Long): List<Section>? =
    analyze(features.low(), features.all(), features.high(), bpm, barAnchorMs, durationMs)

  fun analyze(
    low: FloatArray,
    all: FloatArray,
    high: FloatArray,
    bpm: Float,
    barAnchorMs: Double,
    durationMs: Long,
  ): List<Section>? {
    if (bpm <= 0f || all.size < 300) return null
    val barMs = 4 * 60_000.0 / bpm
    val first = barAnchorMs - floor(barAnchorMs / barMs) * barMs
    val bars = floor((all.size * BLOCK_MS - first) / barMs).toInt()
    if (bars < PHRASE_BARS * 3) return null
    fun perBar(x: FloatArray): DoubleArray =
      DoubleArray(bars) { k ->
        val from = ((first + k * barMs) / BLOCK_MS).toInt()
        val to = ((first + (k + 1) * barMs) / BLOCK_MS).toInt().coerceAtMost(x.size)
        var s = 0.0
        for (i in from until to) s += x[i]
        if (to > from) s / (to - from) else 0.0
      }
    val bLow = normalize(perBar(low))
    val bAll = normalize(perBar(all))
    val bHigh = normalize(perBar(high))
    val intensity = DoubleArray(bars) { 0.45 * bAll[it] + 0.4 * bLow[it] + 0.15 * bHigh[it] }

    // The phrase grid: the offset (in bars) whose boundaries fall on the biggest changes.
    val change = DoubleArray(bars) { k -> if (k == 0) 0.0 else abs(intensity[k] - intensity[k - 1]) + abs(bLow[k] - bLow[k - 1]) }
    val offset =
      (0 until PHRASE_BARS).maxByOrNull { o ->
        var s = 0.0
        var k = o
        while (k < bars) {
          s += change[k]
          k += PHRASE_BARS
        }
        s
      } ?: 0

    // What plays in each bar, as ClubCraft (MIT/Apache-2.0, structure.rs) estimates it without
    // stems: the drums from the highs (the hats), the bass from the lows, each in dB under the
    // song's loud level mapped to 0..1, and an energy from the loudness and both.
    fun db(r: Double) = 20 * log10(r.coerceAtLeast(1e-3))
    fun active(r: Double, lo: Double, hi: Double) = ((db(r) - lo) / (hi - lo)).coerceIn(0.0, 1.0)
    val drums = DoubleArray(bars) { active(bHigh[it], -12.0, -3.0) }
    val bass = DoubleArray(bars) { active(bLow[it], -14.0, -5.0) }
    val energy = DoubleArray(bars) { 0.5 * ((db(bAll[it]) + 15) / 15).coerceIn(0.0, 1.0) + 0.25 * (drums[it] + bass[it]) }

    // Phrases (the first may be shorter: the bars before the grid's first boundary).
    class Phrase(val from: Int, val to: Int, val energy: Double, val drums: Double, val bass: Double)
    val phrases = ArrayList<Phrase>()
    var k = 0
    var next = if (offset == 0) PHRASE_BARS else offset
    while (k < bars) {
      val to = minOf(next, bars)
      fun mean(x: DoubleArray) = (k until to).sumOf { x[it] } / (to - k)
      phrases += Phrase(k, to, mean(energy), mean(drums), mean(bass))
      k = to
      next = to + PHRASE_BARS
    }
    val n = phrases.size
    val top = phrases.maxOf { it.energy }.coerceAtLeast(1e-9)
    fun rel(ph: Phrase) = ph.energy / top

    // ClubCraft's labels: a drop has the drums, the bass and 85 % of the loudest phrase's energy;
    // a breakdown is missing the drums or the bass; everything else with both is a groove (BODY).
    val drop = BooleanArray(n) { phrases[it].drums >= 0.6 && phrases[it].bass >= 0.6 && rel(phrases[it]) >= 0.85 }
    // No clear full-power part: the loudest phrases with a beat are the drops.
    if (drop.none { it }) for (i in 0 until n) drop[i] = phrases[i].drums >= 0.5 && rel(phrases[i]) >= 0.9
    val kinds = Array(n) { i ->
      when {
        drop[i] -> if (i > 0 && drop[i - 1]) Kind.BODY else Kind.DROP
        phrases[i].drums < 0.35 || phrases[i].bass < 0.3 -> Kind.BREAKDOWN
        else -> Kind.BODY
      }
    }
    val firstDrop = drop.indexOfFirst { it }
    val lastDrop = drop.indexOfLast { it }
    // The intro: the opening phrase always; then everything before the first drop up to where the
    // drums drop out again after having been there (intro groove, breakdown, drop).
    if (n > 2) kinds[0] = Kind.INTRO
    var hadDrums = false
    for (i in 0 until (if (firstDrop >= 0) firstDrop else minOf(n, 1))) {
      if (hadDrums && phrases[i].drums < 0.35 && i > 0) break
      hadDrums = hadDrums || phrases[i].drums >= 0.5
      kinds[i] = Kind.INTRO
    }
    // The outro: phrases after the last drop with less energy or without the bass or the drums,
    // and a groove left alone between outro phrases.
    if (lastDrop >= 0) {
      for (i in lastDrop + 1 until n) {
        val ph = phrases[i]
        if (rel(ph) < rel(phrases[lastDrop]) - 0.03 || ph.bass < 0.5 || ph.drums < 0.5) kinds[i] = Kind.OUTRO
      }
      var i = n
      while (i > lastDrop + 1 && kinds[i - 1] == Kind.OUTRO) i--
      for (q in i until n) kinds[q] = Kind.OUTRO
    }

    // Per bar, then the build-ups before each drop that follows something else (ClubCraft): the
    // bars where the drums are back but the bass is not yet, 4 to 16 bars, tolerating the bar or
    // two of silence right before the drop; or the last 4 or 8 bars of a drumless breakdown when
    // they get busier (a snare roll, a riser).
    val barKind = Array(bars) { Kind.BODY }
    for ((i, ph) in phrases.withIndex()) for (j in ph.from until ph.to) barKind[j] = kinds[i]
    val isDrop = BooleanArray(bars)
    for ((i, ph) in phrases.withIndex()) if (drop[i]) for (j in ph.from until ph.to) isDrop[j] = true
    for (dropBar in 1 until bars) {
      if (!isDrop[dropBar] || isDrop[dropBar - 1]) continue
      var regionStart = dropBar
      while (regionStart > 0 && !isDrop[regionStart - 1]) regionStart--
      var end = dropBar
      while (end > regionStart && dropBar - end < 2 && drums[end - 1] < 0.3) end--
      var tail = dropBar
      for (t in end - 1 downTo regionStart) {
        val e = minOf(t + 4, end)
        val d = (t until e).sumOf { drums[it] } / (e - t)
        val b = (t until e).sumOf { bass[it] } / (e - t)
        if (d >= 0.4 && b < 0.5) tail = t else break
      }
      tail = (Math.round(tail / 4.0) * 4).toInt().coerceIn(regionStart, dropBar)
      val len = dropBar - tail
      val drumless = (regionStart until tail).count { drums[it] < 0.3 }
      val bassTail = if (len > 0) (tail until dropBar).sumOf { bass[it] } / len else 1.0
      val inIntro = (tail until dropBar).all { barKind[it] == Kind.INTRO }
      val introOk = !inIntro || (dropBar - regionStart >= 16 && len <= 8)
      val build =
        if (len in 4..16 && drumless >= 4 && bassTail < 0.5 && introOk) tail
        else if (len < 4 && dropBar - regionStart >= 12 && !inIntro) {
          val cut = dropBar - if (dropBar - regionStart >= 24) 8 else 4
          fun busy(a: Int, e: Int) = (a until e).sumOf { 0.5 * drums[it] + 0.03 * db(bHigh[it]) } / (e - a)
          if (busy(cut, dropBar) > busy(regionStart, cut) + 0.12) cut else null
        } else null
      if (build != null) for (j in build until dropBar) barKind[j] = Kind.BUILDUP
    }

    // Sections: runs of the same kind per bar (a drop is its phrase, then the body goes on).
    fun ms(bar: Int) = (first + bar * barMs).toLong()
    val out = ArrayList<Section>()
    var i = 0
    while (i < bars) {
      var j = i + 1
      while (j < bars && barKind[j] == barKind[i]) j++
      val e = (i until j).sumOf { energy[it] } / (j - i)
      out += Section(if (i == 0) 0L else ms(i), if (j == bars) durationMs else ms(j), barKind[i], (100 * e / top).toInt().coerceIn(0, 100))
      i = j
    }
    // A drop starts on the bar where the bass comes in: the phrase grid can put it a bar or two off
    // (the user heard drops landing late). Within two bars of it, the biggest rise of the bass; or
    // as much as half a phrase before it, where the bass came back whole halfway through the phrase
    // before (a 4-bar break then the drop, one phrase of the grid: read as all breakdown, the drop
    // 16 beats late — a blend then ran over the outgoing drop and swapped after it).
    for (q in 1 until out.size) {
      if (out[q].kind != Kind.DROP) continue
      val k = Math.round((out[q].startMs - first) / barMs).toInt()
      val back = (maxOf(1, k - PHRASE_BARS / 2) until maxOf(1, k - 2)).filter { b ->
        b < bars && (b until minOf(k, bars)).all { bLow[it] >= 0.6 } && bLow[b - 1] < 0.3
      }
      val best =
        back.firstOrNull()
          ?: (maxOf(1, k - 2)..minOf(bars - 1, k + 2)).maxByOrNull { bLow[it] - bLow[it - 1] } ?: continue
      if (best == k) continue
      val at = ms(best)
      if (at <= out[q - 1].startMs || at >= out[q].endMs) continue
      out[q - 1] = out[q - 1].copy(endMs = at)
      out[q] = out[q].copy(startMs = at)
    }
    return out
  }

  /**
   * Where the drums are established ([ClubCraft](MIT/Apache-2.0, cues.rs) starts the next song's
   * blend on the phrase line of it): the start of the first two bars in a row with the drums (the
   * highs, as in [analyze]) at least half there. Null when there is no such pair of bars.
   */
  fun drumsInMs(features: Features, bpm: Float, barAnchorMs: Double): Long? {
    val high = features.high()
    if (bpm <= 0f || high.size < 300) return null
    val barMs = 4 * 60_000.0 / bpm
    val first = barAnchorMs - floor(barAnchorMs / barMs) * barMs
    val bars = floor((high.size * BLOCK_MS - first) / barMs).toInt()
    if (bars < 2) return null
    val level = normalize(DoubleArray(bars) { k ->
      val from = ((first + k * barMs) / BLOCK_MS).toInt()
      val to = ((first + (k + 1) * barMs) / BLOCK_MS).toInt().coerceAtMost(high.size)
      if (to > from) (from until to).sumOf { high[it].toDouble() } / (to - from) else 0.0
    })
    fun drums(k: Int) = ((20 * log10(level[k].coerceAtLeast(1e-3)) + 12.0) / 9.0).coerceIn(0.0, 1.0)
    val k = (0 until bars - 1).firstOrNull { drums(it) > 0.5 && drums(it + 1) > 0.5 } ?: return null
    return (first + k * barMs).toLong()
  }

  /** Bars' values over the song's loud level (its 90th percentile): 1 is full. */
  private fun normalize(x: DoubleArray): DoubleArray {
    val sorted = x.sorted()
    val ref = sorted[(sorted.size * 0.9).toInt().coerceAtMost(sorted.size - 1)].coerceAtLeast(1e-9)
    return DoubleArray(x.size) { (x[it] / ref).coerceAtMost(1.5) }
  }

  /**
   * A stretch of a song between two changes of its sound (timbre and harmony), on a bar: a verse, a
   * chorus, a bridge. [repeat] (0..100) is how closely it comes back elsewhere in the song: a
   * chorus repeats (80 and more), a rap verse does not.
   */
  data class Part(val startMs: Long, val endMs: Long, val repeat: Int)

  private const val SUB_FFTS = 4
  private const val FRAME_MS = 500.0

  /** Novelty kernel: 8 s each side. */
  private const val KERNEL_HALF = 16

  /** Parts are 12 s at least (a rap hook is 8 bars, 20 s at 95 bpm). */
  private const val MIN_PART_FRAMES = 24
  /** 20 minutes at two frames a second. */
  private const val MAX_PART_FRAMES = 2_400

  /** A change counts from this share of the song's strongest. */
  private const val MIN_CHANGE = 0.15

  /** A part that repeats this closely (0..100) is a chorus. */
  const val CHORUS_REPEAT = 78

  /**
   * The parts of a song from the sound of its [features] — verses and choruses, which the
   * loudness sections cannot tell apart in a song as level as rap: a self-similarity matrix of
   * timbre and harmony per half second, a checkerboard novelty for where the sound changes, each
   * boundary on the nearest bar. Measured on Italian rap songs against All-In-One's labels:
   * 80 % of the boundaries found within 3 s, the choruses repeating 0.8-0.97 and the verses
   * mostly under 0.7.
   */
  fun parts(features: Features, bpm: Float, barAnchorMs: Double, durationMs: Long): List<Part>? {
    val raw = features.frames()
    val n = raw.size
    if (n < 4 * MIN_PART_FRAMES) return null
    // The matrix grows with the square of the length: an hour-long file took 200 MB for it alone.
    if (n > MAX_PART_FRAMES) return null
    // Smoothed (timbre over 2 s, harmony over 4 s) and z-normalised per dimension; harmony weighs
    // 0.8 of timbre.
    fun column(d: Int, w: Int): DoubleArray {
      val c = DoubleArray(n)
      for (i in 0 until n) {
        var s = 0.0
        var k = 0
        for (j in i - w / 2 until i - w / 2 + w) if (j in 0 until n) {
          s += raw[j][d]
          k++
        }
        c[i] = s / k
      }
      val mean = c.average()
      val sd = sqrt(c.sumOf { (it - mean) * (it - mean) } / n).coerceAtLeast(1e-6)
      return DoubleArray(n) { (c[it] - mean) / sd }
    }
    val cols = Array(24) { d -> if (d < 12) column(d, 4) else column(d, 8).also { c -> for (i in c.indices) c[i] *= 0.8 } }
    val f = Array(n) { i -> DoubleArray(24) { cols[it][i] } }
    for (row in f) {
      val norm = sqrt(row.sumOf { it * it }).coerceAtLeast(1e-9)
      for (d in row.indices) row[d] /= norm
    }
    val s = Array(n) { i -> FloatArray(n) { j -> var dot = 0.0; for (d in 0 until 24) dot += f[i][d] * f[j][d]; dot.toFloat() } }
    // Checkerboard novelty with a gaussian taper.
    val h = KERNEL_HALF
    val g = DoubleArray(2 * h) { val x = (it - h + 0.5) / (h / 2.0); kotlin.math.exp(-0.5 * x * x) }
    val nov = DoubleArray(n) { i ->
      var v = 0.0
      for (a in 0 until 2 * h) for (b in 0 until 2 * h) {
        val sign = if ((a < h) == (b < h)) 1.0 else -1.0
        v += sign * g[a] * g[b] * s[(i - h + a).coerceIn(0, n - 1)][(i - h + b).coerceIn(0, n - 1)]
      }
      v.coerceAtLeast(0.0)
    }
    val top = nov.maxOrNull()?.takeIf { it > 0 } ?: return null
    val peaks = (1 until n - 1).filter { nov[it] >= nov[it - 1] && nov[it] >= nov[it + 1] && nov[it] > MIN_CHANGE * top }.sortedByDescending { nov[it] }
    val kept = ArrayList<Int>()
    for (p in peaks) if (p > 8 && p < n - 8 && kept.all { abs(it - p) >= MIN_PART_FRAMES }) kept += p
    val bounds = listOf(0) + kept.sorted() + listOf(n)
    // How each part comes back: the best match of its diagonal anywhere else (a whole part away).
    val barMs = 4 * 60_000.0 / bpm
    fun onBar(ms: Double): Long = if (bpm > 0f) (barAnchorMs + Math.round((ms - barAnchorMs) / barMs) * barMs).toLong() else ms.toLong()
    val out = ArrayList<Part>()
    for (q in 0 until bounds.size - 1) {
      val a0 = bounds[q]
      val a1 = bounds[q + 1]
      val len = a1 - a0
      var best = 0.0
      for (st in 0..n - len) {
        if (abs(st - a0) < len) continue
        var sum = 0.0
        for (t in 0 until len) sum += s[a0 + t][st + t]
        best = maxOf(best, sum / len)
      }
      val start = if (q == 0) 0L else onBar(a0 * FRAME_MS)
      val end = if (q == bounds.size - 2) durationMs else onBar(a1 * FRAME_MS)
      if (end > start) out += Part(start, end, (100 * best).toInt().coerceIn(0, 100))
    }
    return out.takeIf { it.size >= 2 }
  }

  /**
   * "I:0:15400:30;D:15400:...", then "M:<ms>" where the drums are established ([drumsInMs]; read
   * by [decodeDrumsIn], skipped by [decode] and by older apps: it has two fields, not four), then
   * the parts after "|": "0:20000:35;20000:41000:88;..."
   */
  fun encode(sections: List<Section>, parts: List<Part>? = null, drumsInMs: Long? = null): String =
    sections.joinToString(";") { "${it.kind.code}:${it.startMs}:${it.endMs}:${it.energy}" } +
      (drumsInMs?.let { ";M:$it" } ?: "") +
      (parts?.let { p -> "|" + p.joinToString(";") { "${it.startMs}:${it.endMs}:${it.repeat}" } } ?: "")

  /** Where the voice is (song ms) from [fromMs] to the song's end: what was looked at, and what was heard. */
  data class Voices(val fromMs: Long, val ranges: List<LongRange>, val breaths: List<Long> = emptyList())

  /** [voices] after the sections ([encode]): "#from;a-b;a-b". */
  fun withVoices(encoded: String?, voices: Voices?): String? =
    if (voices == null) encoded
    else (encoded ?: "") + "#" + (listOf(voices.fromMs.toString()) + voices.ranges.map { "${it.first}-${it.last}" } + voices.breaths.map { "b$it" }).joinToString(";")

  /** [s] (all of it, as stored) with every time in it [ms] earlier. */
  fun earlier(s: String?, ms: Long): String? {
    if (s == null || ms == 0L) return s
    fun t(x: String) = x.toLongOrNull()?.let { maxOf(0L, it - ms).toString() } ?: x
    /** The fields of "a:b:c" at [times] put earlier. */
    fun part(p: String, times: IntRange) = p.split(':').mapIndexed { i, f -> if (i in times) t(f) else f }.joinToString(":")
    fun list(x: String, one: (String) -> String) = x.split(';').joinToString(";", transform = one)
    val main = s.substringBefore('#')
    val sections = list(main.substringBefore('|')) { part(it, 1..2) }
    val parts = if ('|' in main) "|" + list(main.substringAfter('|')) { part(it, 0..1) } else ""
    val voices = if ('#' in s) "#" + list(s.substringAfter('#')) { v -> if (v.startsWith('b')) "b" + t(v.drop(1)) else v.split('-').joinToString("-", transform = ::t) } else ""
    return sections + parts + voices
  }

  fun decodeVoices(s: String?): Voices? {
    val f = s?.substringAfter('#', "")?.takeIf { it.isNotBlank() }?.split(';') ?: return null
    val from = f[0].toLongOrNull() ?: return null
    return Voices(from, f.drop(1).filterNot { it.startsWith('b') }.mapNotNull { r -> r.split('-').takeIf { it.size == 2 }?.let { (a, b) -> (a.toLongOrNull() ?: return@mapNotNull null)..(b.toLongOrNull() ?: return@mapNotNull null) } }, f.drop(1).filter { it.startsWith('b') }.mapNotNull { it.drop(1).toLongOrNull() })
  }

  fun decodeParts(s: String?): List<Part>? =
    s?.substringBefore('#')?.substringAfter('|', "")?.takeIf { it.isNotBlank() }?.split(';')?.mapNotNull { part ->
      val f = part.split(':')
      if (f.size != 3) return@mapNotNull null
      Part(f[0].toLongOrNull() ?: return@mapNotNull null, f[1].toLongOrNull() ?: return@mapNotNull null, f[2].toIntOrNull() ?: 0)
    }?.takeIf { it.size >= 2 }

  fun decodeDrumsIn(s: String?): Long? =
    s?.substringBefore('#')?.substringBefore('|')?.split(';')?.firstOrNull { it.startsWith("M:") }?.substring(2)?.toLongOrNull()

  fun decode(s: String?): List<Section>? =
    s?.substringBefore('#')?.substringBefore('|')?.takeIf { it.isNotBlank() }?.split(';')?.mapNotNull { part ->
      val f = part.split(':')
      if (f.size != 4) return@mapNotNull null
      Section(f[1].toLongOrNull() ?: return@mapNotNull null, f[2].toLongOrNull() ?: return@mapNotNull null, Kind.of(f[0].firstOrNull() ?: ' ') ?: return@mapNotNull null, f[3].toIntOrNull() ?: 0)
    }?.takeIf { it.isNotEmpty() }
}
