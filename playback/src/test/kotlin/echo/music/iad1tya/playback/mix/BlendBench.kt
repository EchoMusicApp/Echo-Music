package echo.music.iad1tya.playback.mix

import echo.music.iad1tya.playback.audio.BeatAnalyzer
import echo.music.iad1tya.playback.audio.MonoPcm
import echo.music.iad1tya.playback.audio.SongStructure
import echo.music.iad1tya.playback.crossfade.AutomixPlanner
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Acceptance bench for the pre-rendered blend: real song pairs through the same code the phone
 * runs ([BlendRenderer] on the windows the phone decodes), and the beat error measured on what the
 * render plays.
 *
 *   gradlew :playback:testGmsDebugUnitTest --tests "*BlendBench*" -Pmix.dir="<folder>;<folder>" -Pmix.pairs=40
 *
 * Pairs are consecutive files of each folder. Two measures of the render, both on the two songs
 * exactly as summed over the blend: the kicks' (and else the whole band's) offset per 4-beat
 * segment (1 ms grid, sub-ms peak), and Beat This! run on each song on its own, beats paired.
 * Report: mixbench-out/blend/report.txt (and a WAV per pair with -Pmix.wav=true).
 */
class BlendBench {
  private val rate = 48_000

  private var benchLength = AutomixPlanner.Length.MEDIUM

  @Test
  fun bench() {
    val dirs = System.getProperty("mix.dir")?.split(';')?.filter { it.isNotBlank() }
    // -Pmix.pair="A;B": one pair, each a file or a YouTube id (fetched with yt-dlp into
    // mixbench-out/pairs-cache), rendered to WAV: a pair that sounded bad, heard before an APK.
    val pairArg = System.getProperty("mix.pair")?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() }
    assumeTrue("set -Pmix.dir or -Pmix.pair to run the blend bench", !dirs.isNullOrEmpty() || (pairArg?.size ?: 0) >= 2)
    // As on the phone, for the render too: analyses kept from before never got to turn them on.
    BeatAnalyzer.tracker = beatThis
    BeatAnalyzer.vocals = silero
    // -Pmix.classify=true: what the planner decides for each pair (no render).
    // The listener's length preset: -Pmix.length=SHORT|MEDIUM|LONG.
    benchLength = AutomixPlanner.lengthOf(System.getProperty("mix.length"))
    // -Pmix.fx=true: the "Mix special effects" setting on (the stunts).
    AutomixPlanner.specialEffects = System.getProperty("mix.fx") == "true"
    // -Pmix.long=true: long mixes in stages between songs that go together.
    AutomixPlanner.longMixes = System.getProperty("mix.long") == "true"
    // The slow filter of a club blend: -Pmix.sweep=-1 (drawn per pair, the app's default), 0 none, 1..6.
    AutomixPlanner.clubSweep = System.getProperty("mix.sweep")?.toIntOrNull() ?: -1
    // One crossmix style for every club blend: -Pmix.style=<name> (YumaPlayer's, e.g. GateFade).
    // -Pmix.style=all: the pair once per style, into mixbench-out/blend as "<nn> <style>.wav".
    val styleArg = System.getProperty("mix.style")
    // or a list: -Pmix.style=HighPassLift,EchoOut
    val styleList = styleArg?.split(',')?.mapNotNull { n -> echo.music.iad1tya.playback.mix.styles.CrossmixStyle.entries.firstOrNull { it.name.equals(n.trim(), true) } }
    val everyStyle = styleArg.equals("all", true) || (styleList?.size ?: 0) > 1
    AutomixPlanner.forcedStyle = styleArg?.let { n -> echo.music.iad1tya.playback.mix.styles.CrossmixStyle.entries.firstOrNull { it.name.equals(n, true) } }
    if (System.getProperty("mix.classify") == "true" && !dirs.isNullOrEmpty()) return classify(dirs)
    // -Pmix.plans=true: the plans alone, of the queue by name and of -Pmix.random=<n> pairs drawn from the folders (no render).
    if (System.getProperty("mix.plans") == "true" && !dirs.isNullOrEmpty()) return plans(dirs)
    // -Pmix.find=true: every pair of the songs of the folders that would play a long mix (no render).
    if (System.getProperty("mix.find") == "true" && !dirs.isNullOrEmpty()) return find(dirs)
    val maxPairs = System.getProperty("mix.pairs")?.toIntOrNull() ?: 40
    val wav = System.getProperty("mix.wav") == "true" || pairArg != null
    val outDir = File("../../mixbench-out/blend").canonicalFile.apply { mkdirs() }
    val report = StringBuilder()
    fun log(s: String) {
      println(s)
      report.appendLine(s)
      File(outDir, "report.txt").writeText(report.toString())
    }
    val exts = setOf("mp3", "flac", "m4a", "opus", "webm", "ogg", "wav")
    val perDir = dirs?.let { (maxPairs + it.size - 1) / it.size } ?: 1
    // Pairs a DJ would beat-match: of the first songs of each folder, those whose tempos are within
    // 3 % (or double/half), closest first, each song used once.
    val scan = System.getProperty("mix.scan")?.toIntOrNull() ?: 14
    // -Pmix.chain=true: each song into the next one by name, as a queue played them.
    val chain = System.getProperty("mix.chain") == "true"
    // The tempo ride before a stretched blend: -Pmix.ramp=<beats> (0: none).
    val pairs =
      if (pairArg != null) pairArg.map { songFile(it) }.zipWithNext() // A;B;C: A into B, B into C
      else if (chain) dirs!!.flatMap { d ->
        val files = File(d).listFiles { f -> f.extension.lowercase() in exts }?.sortedBy { it.name } ?: emptyList()
        files.zipWithNext()
      }.take(maxPairs) else
      dirs!!.flatMap { d ->
        val files = File(d).listFiles { f -> f.extension.lowercase() in exts }?.sortedBy { it.name }?.take(scan) ?: emptyList()
        val bpm = files.mapNotNull { f -> runCatching { analyze(decode(f.path))?.bpm }.getOrNull()?.let { f to it.toDouble() } }
        val cands =
          bpm.indices.flatMap { i -> (i + 1 until bpm.size).map { j -> Triple(i, j, listOf(0.5, 1.0, 2.0).minOf { m -> abs(bpm[i].second / (bpm[j].second * m) - 1) }) } }
            .filter { it.third <= 0.03 }
            .sortedBy { it.third }
        val used = HashSet<Int>()
        val chosen = ArrayList<Pair<File, File>>()
        for ((i, j, _) in cands) {
          if (i in used || j in used) continue
          used += i
          used += j
          chosen += bpm[i].first to bpm[j].first
          if (chosen.size >= perDir) break
        }
        chosen
      }.take(maxPairs)
    val styles: List<echo.music.iad1tya.playback.mix.styles.CrossmixStyle?> =
      if (styleArg.equals("all", true)) echo.music.iad1tya.playback.mix.styles.CrossmixStyle.entries.toList()
      else if (everyStyle) styleList!! else listOf(AutomixPlanner.forcedStyle)
    val runs = pairs.flatMap { p -> styles.map { p to it } }
    log("blend bench: ${pairs.size} pairs" + if (everyStyle) " x ${styles.size} styles" else "")

    val segAll = ArrayList<Double>()
    val verifyAll = ArrayList<Double>()
    val kickAll = ArrayList<Double>()
    val trackerAll = ArrayList<Double>()
    val perPairMax = ArrayList<Double>()
    var synced = 0
    var fallback = 0
    var noPlan = 0
    var failed = 0
    var outStretched = 0
    for ((i, run) in runs.withIndex()) {
      val (pair, style) = run
      val (fa, fb) = pair
      if (everyStyle) AutomixPlanner.forcedStyle = style
      val tag =
        if (everyStyle) "%02d %s".format(i + 1, style!!.name)
        else "%02d %s -> %s".format(i + 1, fa.nameWithoutExtension.take(40), fb.nameWithoutExtension.take(40))
      try {
        val (a, ra) = heard(fa)
        val (b, rb) = heard(fb)
        // Replaying a phone's log, the lengths are the player's (-Dmix.outms=<ms>) and the analysis': they draw the blend.
        val aMs = System.getProperty("mix.outms")?.toLong() ?: (a.size / 2 * 1000L / rate)
        val bMs = rb?.durationMs?.takeIf { System.getProperty("mix.log") != null } ?: (b.size / 2 * 1000L / rate)
        if (ra == null || rb == null) {
          failed++
          log("$tag: analysis failed")
          continue
        }
        log("$tag: grids, outgoing %.2f bpm conf %.2f (%s); next %.2f bpm conf %.2f (%s)".format(ra.bpm, ra.confidence, ra.phaseNote.substringBefore(';'), rb.bpm, rb.confidence, rb.phaseNote.substringBefore(';')))
        val lastOut = ra.lastVocalMs?.let { "%.1f s before its end".format((aMs - it) / 1000.0) } ?: "-"
        val firstIn = rb.firstVocalMs?.let { "%.1f s".format(it / 1000.0) } ?: "-"
        log("$tag: voice, outgoing ${voice(a, aMs)}; next ${voice(b, bMs)}; last line out $lastOut, first line next $firstIn")
        val secA = analysis(fa, a).second!!
        val plan =
          AutomixPlanner.plan(track(ra, aMs, secA), track(rb, bMs, analysis(fb, b).second!!), positionMs = 0, fadeMs = 8_000, tailRoomMs = maxOf(4_000L, (maxOf(8 * 60_000.0 / ra.bpm, AutomixPlanner.TAIL_FILL_MS.toDouble()) + 1_500).toLong()), length = benchLength)
        log(
          "$tag: outgoing sections " + (secA.first?.joinToString { "${it.kind} %.1f-%.1f s".format(it.startMs / 1000.0, it.endMs / 1000.0) } ?: "none") +
            "; parts " + (secA.second?.joinToString(" ") { "%.1f-%.1f:%d".format(it.startMs / 1000.0, it.endMs / 1000.0, it.repeat) } ?: "none") +
            (plan?.let { "; blend %.1f-%.1f s of %.1f".format(it.triggerMs / 1000.0, (it.triggerMs + it.overlapMs) / 1000.0, aMs / 1000.0) } ?: ""),
        )
        if (plan == null) {
          noPlan++
          log("$tag: no plan")
          continue
        }
        run {
          val at = plan.bassSwapAt
          if (plan.underwater) {
            // What the listener hears of both: the frames with both levels over 0.3.
            val heard = (0 until 1_000).count { AutomixPlanner.mixAt(plan, it / 1_000f).let { m -> m.outGain > 0.3f && m.inGain > 0.3f } } * plan.overlapMs / 1_000_000.0
            log("$tag: UNDERWATER both heard %.1f s of %.1f, switch %.1f s into it at %.2f s of the next song, its first line at %s".format(
              heard, plan.overlapMs / 1000.0, plan.bassSwapAt * plan.overlapMs / 1000, (plan.incomingStartMs + plan.bassSwapAt * plan.overlapMs * plan.incomingSpeed) / 1000, firstIn))
          }
          val landOut = plan.triggerMs + at * plan.overlapMs
          val landIn = plan.incomingStartMs + at * plan.overlapMs * plan.incomingSpeed
          log("$tag: lands out %.2f s, in %.2f s (beat out %.0f ms, in %.0f ms); voice out near: %s; voice in near: %s".format(
            landOut / 1000, landIn / 1000, ra.let { 60_000.0 / it.bpm }, rb.let { 60_000.0 / it.bpm },
            voiceNear(a, landOut.toLong()), voiceNear(b, landIn.toLong())))
        }
        // The windows the phone decodes (IncomingDecoder from these starts, these lengths).
        val outFrom = (plan.triggerMs - BlendRenderer.preMs(plan)).coerceAtLeast(0)
        val incFrom = (plan.incomingStartMs - BlendRenderer.incLeadMs(plan)).coerceAtLeast(0)
        val src =
          BlendSources(
            slice(a, outFrom, BlendRenderer.outLengthMs(plan)), outFrom * rate / 1000,
            slice(b, incFrom, BlendRenderer.incLengthMs(plan)), incFrom * rate / 1000,
            rate, level(fb) / level(fa), level(fa),
          )
        val notes = ArrayList<String>()
        val r = BlendRenderer.render(src, plan, beatThis, aMs, log = { notes += it })
        if (r == null) {
          failed++
          log("$tag: not rendered (${plan.reason})")
          continue
        }
        audit(tag, plan, src, r)
        if (!r.synced) {
          fallback++
          val recipe =
            if (plan.crossmix != null) " [stile ${plan.crossmix!!.label}]"
            else if (plan.club) " [filtro ${plan.sweep}, scambio ${(plan.swapBeats * 2).toInt()} battiti, ${if (plan.midSwap) "medi, " else ""}fx ${plan.fx.name.lowercase()}]"
            else ""
          log("$tag: ${plan.style}$recipe '${plan.reason}' -> ${r.report}")
          notes.forEach { log("      $it") }
          if (wav) writeWav(File(outDir, "$tag.wav".replace(Regex("[\\\\/:*?\"<>|]"), "_")), r.pcm)
          continue
        }
        synced++
        if (abs(r.stretch - 1) > 1e-6) outStretched++
        if (System.getProperty("mix.audit") != null) {
          // The audit judges the render; the beats' own measures are for the other runs.
          log("$tag: ${r.report}")
          notes.forEach { log("      $it") }
          continue
        }
        // Measured on what plays: both songs as summed over the blend.
        val seg = segments(r.checkOut!!, r.checkIn!!, r.beatMs)
        val trk = trackerPairs(r.checkOut, r.checkIn, r.beatMs)
        val kicksSigned = kickPairs(r.checkOut, r.checkIn, r.beatMs)
        val kicks = kicksSigned.map { abs(it) }
        // The measures checked against a known shift: the next song moved 8 ms later.
        val shifted = MonoPcm(FloatArray(r.checkIn.samples.size).also { d ->
          val n = 8 * r.checkIn.sampleRate / 1000
          System.arraycopy(r.checkIn.samples, 0, d, n, d.size - n)
        }, r.checkIn.sampleRate)
        val calSeg = signedSegments(r.checkOut, shifted, r.beatMs)
        val calKick = kickPairs(r.checkOut, shifted, r.beatMs)
        kickAll += kicks
        segAll += seg
        trackerAll += trk
        val mx = (seg.maxOrNull() ?: 0.0)
        perPairMax += mx
        verifyAll += r.residualsMs.map { abs(it) }
        log(
          "$tag: ${r.report.replace("%", "%%")}\n      measured: %d segments p50 %.1f p95 %.1f max %.1f ms | Beat This! %d beats p50 %.1f p95 %.1f max %.1f ms".format(
            seg.size, BlendRenderer.percentile(seg, 0.5), BlendRenderer.percentile(seg, 0.95), mx,
            trk.size, BlendRenderer.percentile(trk, 0.5), BlendRenderer.percentile(trk, 0.95), trk.maxOrNull() ?: 0.0,
          ),
        )
        log(
          "      kick attacks, beat by beat: %d beats p50 %.1f p95 %.1f max %.1f ms".format(
            kicks.size, BlendRenderer.percentile(kicks, 0.5), BlendRenderer.percentile(kicks, 0.95), kicks.maxOrNull() ?: 0.0,
          ),
        )
        log(
          "      signed medians: beat tracker per 4 beats %+.1f, kick attack %+.1f; with the next song moved +8 ms: beat tracker per 4 beats %+.1f, kick attack %+.1f".format(
            med(signedSegments(r.checkOut, r.checkIn, r.beatMs)), med(kicksSigned), med(calSeg), med(calKick),
          ),
        )
        if (wav) {
          val o = r.checkOut.samples
          val q = r.checkIn.samples
          val st = FloatArray(o.size * 2) { if (it % 2 == 0) o[it / 2] else q[it / 2] }
          writeWav(File(outDir, "$tag.stems.wav".replace(Regex("[\\\\/:*?\"<>|]"), "_")), st, r.checkOut.sampleRate)
        }
        notes.forEach { log("      $it") }
        if (wav) writeWav(File(outDir, "$tag.wav".replace(Regex("[\\\\/:*?\"<>|]"), "_")), r.pcm)
      } catch (e: Throwable) {
        failed++
        log("$tag: error ${e.javaClass.simpleName}: ${e.message}")
      }
    }
    log("")
    log("pairs ${pairs.size}: synced $synced, no-sync transitions $fallback, no plan $noPlan, failed $failed")
    log(
      "beat error over synced blends, Beat This! per 4 beats (${segAll.size} segments): p50 %.1f p95 %.1f max %.1f ms".format(
        BlendRenderer.percentile(segAll, 0.5), BlendRenderer.percentile(segAll, 0.95), segAll.maxOrNull() ?: 0.0,
      ),
    )
    log(
      "beat error, Beat This! on each rendered song (${trackerAll.size} beats): p50 %.1f p95 %.1f max %.1f ms".format(
        BlendRenderer.percentile(trackerAll, 0.5), BlendRenderer.percentile(trackerAll, 0.95), trackerAll.maxOrNull() ?: 0.0,
      ),
    )
    log(
      "beat error, kick attack beat by beat (${kickAll.size} beats): p50 %.1f p95 %.1f max %.1f ms".format(
        BlendRenderer.percentile(kickAll, 0.5), BlendRenderer.percentile(kickAll, 0.95), kickAll.maxOrNull() ?: 0.0,
      ),
    )
    log(
      "beat error, the renderer's own check (beat tracker on the render, 8-beat means, ${verifyAll.size} segments): p50 %.1f p95 %.1f max %.1f ms".format(
        BlendRenderer.percentile(verifyAll, 0.5), BlendRenderer.percentile(verifyAll, 0.95), verifyAll.maxOrNull() ?: 0.0,
      ),
    )
    log("incoming songs stretched or tempo-ramped: 0 (always 1.0x); outgoing songs stretched: $outStretched of $synced")
  }

  /** |offset| (ms) per 4 beats: Beat This! on each song, the next song's beats against the outgoing ones, averaged. */
  private fun segments(out: MonoPcm, inc: MonoPcm, beatMs: Double): List<Double> = signedSegments(out, inc, beatMs).map { abs(it) }

  /**
   * Beat by beat, independent of any correlation: where each song's kick attack starts (the low band
   * envelope crossing half its rise, interpolated between samples), around each beat Beat This! finds
   * in the outgoing song. Only beats where both songs have a clear kick.
   */
  private fun kickPairs(out: MonoPcm, inc: MonoPcm, beatMs: Double): List<Double> {
    val sr = out.sampleRate
    fun envelope(x: FloatArray): FloatArray {
      // Two one-pole low passes at 150 Hz, rectified: instant attack, ~1 ms release.
      val a = exp(-2 * PI * 150.0 / sr).toFloat()
      val rel = exp(-1000.0 / sr).toFloat()
      val e = FloatArray(x.size)
      var y1 = 0f
      var y2 = 0f
      var env = 0f
      for (i in x.indices) {
        y1 = (1 - a) * x[i] + a * y1
        y2 = (1 - a) * y1 + a * y2
        val r = abs(y2)
        env = if (r > env) r else rel * env + (1 - rel) * r
        e[i] = env
      }
      return e
    }
    val eo = envelope(out.samples)
    val ei = envelope(inc.samples)
    fun attack(e: FloatArray, centerMs: Double): Pair<Double, Float>? {
      val half = (beatMs / 3 * sr / 1000).toInt()
      val c = (centerMs * sr / 1000).toInt()
      val lo = (c - half).coerceAtLeast(1)
      val hi = (c + half).coerceAtMost(e.size - 1)
      if (hi - lo < 10) return null
      var pk = lo
      for (i in lo until hi) if (e[i] > e[pk]) pk = i
      if (pk <= lo) return null
      var floor = e[pk]
      for (i in lo until pk) if (e[i] < floor) floor = e[i]
      val level = floor + (e[pk] - floor) / 2
      var i = pk
      while (i > lo && e[i - 1] > level) i--
      if (i <= lo) return null
      val f = (level - e[i - 1]) / (e[i] - e[i - 1]).coerceAtLeast(1e-9f)
      return ((i - 1 + f) * 1000.0 / sr) to (e[pk] - floor)
    }
    val total = out.samples.size
    val piece = 30 * sr
    val centers = ArrayList<Double>()
    var s = 0
    while (s + 4 * sr <= total) {
      val e = minOf(total, s + piece)
      beatThis.track(MonoPcm(out.samples.copyOfRange(s, e), sr))?.beatsMs?.forEach { centers += s * 1000.0 / sr + it }
      if (e == total) break
      s = e
    }
    val found = centers.mapNotNull { c -> val o = attack(eo, c); val q = attack(ei, c); if (o != null && q != null) o to q else null }
    if (found.isEmpty()) return emptyList()
    val strongO = found.map { it.first.second }.sorted()[found.size / 2] * 0.4f
    val strongI = found.map { it.second.second }.sorted()[found.size / 2] * 0.4f
    return found
      .filter { it.first.second >= strongO && it.second.second >= strongI }
      .map { it.second.first - it.first.first }
      .filter { abs(it) < beatMs / 4 }
  }

  private fun med(xs: List<Double>): Double = if (xs.isEmpty()) Double.NaN else xs.sorted()[xs.size / 2]

  /** Signed (next song later = positive), per 4 beats. */
  private fun signedSegments(out: MonoPcm, inc: MonoPcm, beatMs: Double): List<Double> =
    trackerSigned(out, inc, beatMs).groupBy { (it.first / (4 * beatMs)).toInt() }.values.filter { it.size >= 2 }.map { g -> g.map { it.second }.average() }

  /** Beat This! on each song alone, each next-song beat against the nearest outgoing one: |ms|. */
  private fun trackerPairs(out: MonoPcm, inc: MonoPcm, beatMs: Double): List<Double> = trackerSigned(out, inc, beatMs).map { abs(it.second) }

  /** (ms into the blend, ms the next song's beat is later than the outgoing one's). */
  private fun trackerSigned(out: MonoPcm, inc: MonoPcm, beatMs: Double): List<Pair<Double, Double>> {
    val total = out.samples.size
    val piece = 30 * out.sampleRate
    val res = ArrayList<Pair<Double, Double>>()
    var s = 0
    while (s + 4 * out.sampleRate <= total) {
      val e = minOf(total, s + piece)
      val o = beatThis.track(MonoPcm(out.samples.copyOfRange(s, e), out.sampleRate))
      val q = beatThis.track(MonoPcm(inc.samples.copyOfRange(s, e), inc.sampleRate))
      if (o != null && q != null) {
        for (x in q.beatsMs) {
          val y = o.beatsMs.minByOrNull { abs(it - x) } ?: continue
          if (abs(x - y) < beatMs / 4) res += (s * 1000.0 / out.sampleRate + x) to (x - y)
        }
      }
      if (e == total) break
      s = e
    }
    return res
  }

  /** Each song at the level the phone plays it (normalized to -14 LUFS), from -Dmix.loud=<name\tLUFS file>; else as it is. */
  private val loudness by lazy {
    System.getProperty("mix.loud")?.let { f -> File(f).readLines().associate { it.substringBefore('\t') to it.substringAfter('\t').toDouble() } }.orEmpty()
  }

  private fun level(f: File): Float = loudness[f.name]?.let { Math.pow(10.0, (-14.0 - it) / 20).toFloat() } ?: 1f

  /** -Dmix.audit=<dir>: the transition as heard, 16 kHz mono, with what a listener would judge it by, for the audit script. */
  private fun audit(tag: String, planned: AutomixPlanner.Plan, src: BlendSources, r: RenderedBlend) {
    val dir = System.getProperty("mix.audit") ?: return
    val plan = r.played ?: planned
    val own = plan.crossmix?.takeIf { r.synced || (it.entersAtEnd && !it.needsBeatMatch) }?.let { ":" + it.name }
      ?: if ("long fade" in r.report) ":longfade" else if ("echo cut" in r.report) ":echocut" else ""
    val name = tag.replace(Regex("[^A-Za-z0-9 _.-]"), "_")
    File(dir).mkdirs()
    val n = r.pcm.size / 6
    writeWav(File(dir, "$name.wav"), FloatArray(n * 2) { i -> val k = i / 2 * 6; (r.pcm[k] + r.pcm[k + 1] + r.pcm[k + 2] + r.pcm[k + 3] + r.pcm[k + 4] + r.pcm[k + 5]) / 6 }, 16_000)
    fun ranges(x: FloatArray) = silero.vocals(MonoPcm(FloatArray(x.size / 2) { (x[it * 2] + x[it * 2 + 1]) / 2 }, rate))
    val trigger = r.triggerIndex.toDouble() / rate
    val end = r.blendEndIndex.toDouble() / rate
    // Both songs' voices in the render's own time.
    val outAt = (src.outStartFrame - r.outStartFrame).toDouble() / rate
    fun outT(s: Double) = (outAt + s).let { if (it <= trigger) it else trigger + (it - trigger) / r.stretch }
    val inAt = (src.incStartFrame + r.incIndexOffset).toDouble() / rate
    // Each song alone in the same time (left the outgoing one, right the next one), what the mix is held against.
    fun at(x: FloatArray, s: Double, g: Float): Float {
      val k = (s * rate).toInt()
      return if (k < 1 || k + 2 > x.size / 2) 0f else (x[k * 2 - 2] + x[k * 2 - 1] + x[k * 2] + x[k * 2 + 1] + x[k * 2 + 2] + x[k * 2 + 3]) / 6 * g
    }
    writeWav(File(dir, "$name.raw.wav"), FloatArray(n * 2) { i ->
      val t = (i / 2) / 16_000.0
      if (i % 2 == 0) at(src.out, (if (t <= trigger) t else trigger + (t - trigger) * r.stretch) - outAt, src.outLevel)
      else at(src.inc, t - inAt, src.outLevel * src.incLevel)
    }, 16_000)
    val vo = ranges(src.out).joinToString(",") { "%.2f-%.2f".format(java.util.Locale.ROOT, outT(it.first / 1000.0), outT(it.last / 1000.0)) }
    val vi = ranges(src.inc).joinToString(",") { "%.2f-%.2f".format(java.util.Locale.ROOT, inAt + it.first / 1000.0, inAt + it.last / 1000.0) }
    val curve = (0..100).joinToString(" ") { i ->
      val m = AutomixPlanner.mixAt(plan, i / 100f)
      "%.2f/%.2f/%.2f/%.2f/%.2f/%.2f/%.2f/%.2f".format(java.util.Locale.ROOT, m.outGain, m.inGain, m.outBassCut, m.inBassCut, m.outLowPass, m.inHighPass, m.outMidCut, m.inMidCut)
    }
    File(dir, "$name.txt").writeText(
      "trigger %.3f\nend %.3f\nswitch %.3f\nbeat %.1f\nsynced ${r.synced}\nstretch %.4f\nkind ${if (plan.staged != null) "long" else if (plan.underwater) "underwater" else if (plan.club) "club" else plan.style.name}$own\nvout $vo\nvin $vi\ncurve $curve\nreport ${r.report.replace("%", "%%")}\nreason ${plan.reason.replace("%", "%%")}\n"
        .format(java.util.Locale.ROOT, trigger, end, trigger + (plan.bassSwapAt) * (end - trigger), r.beatMs, r.stretch))
  }

  /** Silero on the last 30 s: how much of it has a voice, and its ranges of 1.5 s or more. */
  private fun voice(x: FloatArray, durMs: Long): String {
    if (System.getProperty("mix.quick") == "true") return "-"
    val frames = x.size / 2
    val from = ((durMs - 30_000).coerceAtLeast(0) * rate / 1000).toInt()
    val m = MonoPcm(FloatArray(frames - from) { (x[(from + it) * 2] + x[(from + it) * 2 + 1]) / 2 }, rate)
    val v = silero.vocals(m)
    val cover = v.sumOf { it.last - it.first } / 300.0
    return "%.0f %% of its last 30 s, %d ranges, %d of 1.5 s+".format(cover, v.size, v.count { it.last - it.first >= 1_500 })
  }

  /** Voice cover (Silero, ranges of 1.5 s or more) of the whole song, its first 20 s and last 30 s. */
  private fun voiceSignals(x: FloatArray, durMs: Long): String {
    val frames = x.size / 2
    val v = silero.vocals(MonoPcm(FloatArray(frames) { (x[it * 2] + x[it * 2 + 1]) / 2 }, rate)).filter { it.last - it.first >= 1_500 }
    fun cover(from: Long, to: Long) =
      100.0 * v.sumOf { maxOf(0L, minOf(it.last.toLong(), to) - maxOf(it.first.toLong(), from)) } / maxOf(1L, to - from)
    return "voice cover whole %.0f %%, head %.0f %%, tail %.0f %%".format(
      cover(0, durMs), cover(0, minOf(durMs, 20_000)), cover(maxOf(0, durMs - 30_000), durMs))
  }

  /** Silero's voice ranges within 10 s of [atMs], in song seconds. */
  private fun voiceNear(x: FloatArray, atMs: Long): String {
    if (System.getProperty("mix.quick") == "true") return "-"
    val frames = x.size / 2
    val from = ((atMs - 10_000).coerceAtLeast(0) * rate / 1000).toInt().coerceIn(0, frames)
    val to = ((atMs + 10_000) * rate / 1000).toInt().coerceIn(from, frames)
    val m = MonoPcm(FloatArray(to - from) { (x[(from + it) * 2] + x[(from + it) * 2 + 1]) / 2 }, rate)
    val off = from * 1000L / rate
    return silero.vocals(m).joinToString(" ") { "%.2f-%.2f".format((off + it.first) / 1000.0, (off + it.last) / 1000.0) }.ifEmpty { "none" }
  }

  /** A file as given, or a YouTube id fetched once with yt-dlp (the bench's venv) into a cache. */
  private fun songFile(arg: String): File {
    val f = File(arg)
    if (f.exists()) return f
    require(Regex("[A-Za-z0-9_-]{11}").matches(arg)) { "$arg: neither a file nor a YouTube id" }
    val cache = File("../../mixbench-out/pairs-cache").canonicalFile.apply { mkdirs() }
    cache.listFiles { c -> c.name.startsWith("$arg.") }?.firstOrNull()?.let { return it }
    val ytdlp = File("../../build-env/ytdlp-venv/Scripts/yt-dlp.exe").canonicalFile
    val proc = ProcessBuilder(ytdlp.path, "--no-warnings", "-q", "-f", "bestaudio", "-o", File(cache, "$arg.%(ext)s").path, "https://www.youtube.com/watch?v=$arg")
      .redirectErrorStream(true).start()
    val out = proc.inputStream.bufferedReader().readText()
    check(proc.waitFor() == 0) { "yt-dlp could not fetch $arg: $out" }
    return cache.listFiles { c -> c.name.startsWith("$arg.") }!!.first()
  }

  /**
   * For the songs of each folder in name order (a queue), what the current planner decides for each
   * pair and why: its style and reason, both songs' tempo, grid confidence, dance and sung flags,
   * first and last voice, and the voice around the landing. The family (A sung/rap, B dance, C
   * fade) is this bench's reading of the style, not the planner's: the planner has no families yet.
   * Report: mixbench-out/blend/classify.txt.
   */
  private fun plans(dirs: List<String>) {
    val out = File("../../mixbench-out/blend").canonicalFile.apply { mkdirs() }
    val exts = setOf("mp3", "flac", "m4a", "opus", "webm", "ogg", "wav")
    val folders = dirs.map { d -> File(d).listFiles { f -> f.extension.lowercase() in exts }?.sortedBy { it.name }.orEmpty() }
    val tracks = HashMap<File, AutomixPlanner.Track?>()
    fun trackOf(f: File) = tracks.getOrPut(f) { runCatching { val (r, sec, ms) = analysis(f); r?.let { track(it, ms, sec!!) } }.getOrNull() }
    val rnd = java.util.Random(11)
    val all = folders.flatten().distinctBy { it.name }
    val drawn = List(System.getProperty("mix.random")?.toIntOrNull() ?: 0) { all[rnd.nextInt(all.size)] to all[rnd.nextInt(all.size)] }.filter { it.first.name != it.second.name }
    val report = StringBuilder()
    fun line(set: String, i: Int, fa: File, fb: File) {
      val a = trackOf(fa) ?: return
      val b = trackOf(fb) ?: return
      val p = AutomixPlanner.plan(a, b, positionMs = 0, fadeMs = 8_000, tailRoomMs = 7_000L, length = benchLength)
      val at = p?.let { it.bassSwapAt } ?: 0f
      report.appendLine(listOf(
        set, "%02d".format(i), fa.nameWithoutExtension.take(40), fb.nameWithoutExtension.take(40),
        when { p == null -> "none"; p.underwater -> "underwater"; p.club -> "club"; p.style == AutomixPlanner.Style.SMOOTH -> "fade"; else -> p.style.name },
        p?.crossmix?.name ?: "", p?.triggerMs ?: 0, p?.overlapMs ?: 0, p?.let { (it.triggerMs + at * it.overlapMs).toLong() } ?: 0,
        p?.let { (it.incomingStartMs + at * it.overlapMs * it.incomingSpeed).toLong() } ?: 0,
        a.durationMs, a.audibleEndMs.toLong(), a.bpm, a.confidence, b.bpm, a.lastVocalMs ?: -1, b.firstVocalMs ?: -1,
        a.sections?.joinToString(",") { "${it.kind.code}${it.startMs}-${it.endMs}" }.orEmpty(), a.parts?.joinToString(",") { "${it.startMs}-${it.endMs}" }.orEmpty(),
        b.sections?.joinToString(",") { "${it.kind.code}${it.startMs}-${it.endMs}" }.orEmpty(),
        a.tailVoices?.let { v -> "${v.fromMs}:" + v.ranges.joinToString(",") { "${it.first}-${it.last}" } }.orEmpty(),
        if (p?.pastEnd == true) "past" else "", p?.fit ?: 0f, p?.reason.orEmpty(),
      ).joinToString("\t"))
    }
    dirs.zip(folders).forEach { (d, fs) -> fs.zipWithNext().forEachIndexed { i, (x, y) -> line(File(d).name, i + 1, x, y) } }
    drawn.forEachIndexed { i, (x, y) -> line("random", i + 1, x, y) }
    File(out, "report.txt").writeText(report.toString())
  }

  private fun find(dirs: List<String>) {
    val out = File("../../mixbench-out/blend").canonicalFile.apply { mkdirs() }
    val report = StringBuilder()
    fun log(s: String) {
      report.appendLine(s)
      File(out, "report.txt").writeText(report.toString())
    }
    val exts = setOf("mp3", "flac", "m4a", "opus", "webm", "ogg", "wav")
    val songs = dirs.flatMap { d -> File(d).listFiles { f -> f.extension.lowercase() in exts }?.sortedBy { it.name }.orEmpty() }.mapNotNull { f ->
      runCatching {
        val (r, sec, ms) = analysis(f)
        if (r == null) return@runCatching null
        val t = track(r, ms, sec!!)
        log("SONG ${f.path} | %.2f bpm conf %.2f key ${t.keyPitchClass}${if (t.keyIsMinor == true) "m" else ""} dance ${t.dance} sung ${t.sung} first voice ${t.firstVocalMs} drums ${t.drumsInMs} drop ${t.dropMs} sections ${t.sections?.joinToString(" ") { "${it.kind.code}${it.startMs / 1000}" }}".format(t.bpm, t.confidence))
        f to t
      }.getOrNull()
    }
    var tried = 0
    for ((fa, a) in songs) for ((fb, b) in songs) {
      if (fa == fb) continue
      tried++
      val plan = AutomixPlanner.plan(a, b, positionMs = 0, fadeMs = 8_000, tailRoomMs = 7_000L, length = benchLength) ?: continue
      val st = plan.staged ?: continue
      log("PAIR ${fa.path};${fb.path} | loop x${st.repeats} | %.1f s instead of %.1f s | gap %.1f %% | ${plan.reason}".format(
        plan.overlapMs / 1000.0, st.base.overlapMs / 1000.0, abs(AutomixPlanner.foldRatio(a.bpm / b.bpm) - 1f) * 100))
    }
    // The next song as the app picks it, among queues drawn from the same songs.
    val rnd = java.util.Random(7)
    val was = AutomixPlanner.longMixes
    for (size in listOf(8, 20)) for (long in listOf(false, true)) {
      var staged = 0
      var tier2 = 0
      var n = 0
      var gap = 0.0
      var keys = 0
      rnd.setSeed(7)
      repeat(8) {
        for ((fa, a) in songs) {
          val queue = songs.filter { it.first != fa }.shuffled(rnd).take(size).map { it.second }
          AutomixPlanner.longMixes = long
          val best = AutomixPlanner.pickBestNext(a, queue, benchLength) ?: 0
          AutomixPlanner.longMixes = true
          val b = queue[best]
          val m = AutomixPlanner.match(a, b, benchLength)
          n++
          if (m.tier == 2) tier2++
          if (AutomixPlanner.plan(a, b, positionMs = 0, fadeMs = 8_000, tailRoomMs = 7_000L, length = benchLength)?.staged != null) staged++
          gap += abs(AutomixPlanner.foldRatio(a.bpm / b.bpm) - 1f) * 100
          if (AutomixPlanner.keysCompatible(a, b) == true) keys++
        }
      }
      log("PICK of $size, long mixes ${if (long) "on" else "off"}: %.0f %% could be long, tier 2 %.0f %%, tempo gap %.1f %%, keys together %.0f %%".format(100.0 * staged / n, 100.0 * tier2 / n, gap / n, 100.0 * keys / n))
    }
    AutomixPlanner.longMixes = was
    log("${songs.size} songs, $tried pairs")
  }

  private fun classify(dirs: List<String>) {
    val out = File("../../mixbench-out/blend").canonicalFile.apply { mkdirs() }
    val report = StringBuilder()
    fun log(s: String) {
      println(s)
      report.appendLine(s)
      // Another run may have emptied the folder meanwhile.
      out.mkdirs()
      File(out, "classify.txt").writeText(report.toString())
    }
    val exts = setOf("mp3", "flac", "m4a", "opus", "webm", "ogg", "wav")
    class Song(val name: String, val pcm: FloatArray, val ms: Long, val track: AutomixPlanner.Track, val voice: String)
    val cache = HashMap<File, Song?>()
    fun song(f: File): Song? = cache.getOrPut(f) {
      runCatching {
        val x = decode(f.path)
        val ms = x.size / 2 * 1000L / rate
        val r = analyze(x) ?: return@runCatching null
        Song(f.nameWithoutExtension.take(40), x, ms, track(r, ms, sectionsOf(x, r)), voiceSignals(x, ms))
      }.getOrNull()
    }
    fun desc(s: Song): String {
      val t = s.track
      val drop = t.sections?.any { it.kind == echo.music.iad1tya.playback.audio.SongStructure.Kind.DROP } == true
      return "%.1f bpm conf %.2f%s, dance %s (drop %s), sung %s | %s | (voice %s..%s of %.0f s) | drums in %s s, first sound %s s, first drop %s s".format(
        t.bpm, t.confidence, if (t.hasBeat) "" else " (no beat)", t.dance, drop, t.sung, s.voice,
        t.firstVocalMs?.let { "%.0f".format(it / 1000.0) } ?: "-", t.lastVocalMs?.let { "%.0f".format(it / 1000.0) } ?: "-", s.ms / 1000.0,
        t.drumsInMs?.let { "%.1f".format(it / 1000.0) } ?: "-", t.trustedFirstSoundMs?.let { "%.1f".format(it / 1000.0) } ?: "-",
        t.sections?.firstOrNull { it.kind == echo.music.iad1tya.playback.audio.SongStructure.Kind.DROP }?.let { "%.1f".format(it.startMs / 1000.0) } ?: "-",
      )
    }
    val folders = dirs.map { d -> File(d).listFiles { f -> f.extension.lowercase() in exts }?.sortedBy { it.name }.orEmpty() }
    // Each folder as a queue, then pairs across genres (the family is decided per pair): the k-th
    // song of each folder into the k-th of the next one, and each folder's last into the next's first.
    val cross = folders.indices.flatMap { i ->
      val a = folders[i]
      val b = folders[(i + 1) % folders.size]
      if (a.isEmpty() || b.isEmpty() || folders.size < 2) emptyList()
      else (0 until minOf(3, a.size, b.size)).map { a[it] to b[it] } + (b.first() to a.last())
    }
    val groups = dirs.zip(folders).map { (d, f) -> d to f.zipWithNext() } + ("across genres" to cross)
    // The dry run of ClubCraft's mix-out and length against ours, per beat-matched pair.
    val dry = ArrayList<Triple<String, String, Int>>()
    val guarded = ArrayList<Pair<String, Int>>()
    for ((d, pairs) in groups) {
      log("== $d: ${pairs.size} pairs")
      for ((fa, fb) in pairs) {
        val a = song(fa)
        val b = song(fb)
        if (a == null || b == null) {
          log("${fa.name} -> ${fb.name}: analysis failed")
          continue
        }
        val plan = AutomixPlanner.plan(a.track, b.track, positionMs = 0, fadeMs = 8_000, tailRoomMs = 7_000L, length = benchLength)
        val gap = abs(AutomixPlanner.foldRatio(a.track.bpm / b.track.bpm) - 1f) * 100
        val family = when {
          plan == null -> "C"
          plan.underwater -> "A"
          plan.style == AutomixPlanner.Style.BEAT_MATCH -> "B"
          else -> "C"
        }
        log("${a.name} -> ${b.name}: family $family, ${plan?.style ?: "no plan"} '${plan?.reason ?: "-"}', tempo gap %.1f %%".format(gap))
        log("      out: ${desc(a)}")
        log("      in:  ${desc(b)}")
        if (plan != null) {
          val at = plan.bassSwapAt
          val landOut = (plan.triggerMs + at * plan.overlapMs).toLong()
          val landIn = (plan.incomingStartMs + at * plan.overlapMs * plan.incomingSpeed).toLong()
          log("      lands out %.1f s (voice near: %s), in %.1f s (voice near: %s)".format(
            landOut / 1000.0, voiceNear(a.pcm, landOut), landIn / 1000.0, voiceNear(b.pcm, landIn)))
          // Where the exit falls in the outgoing song's shape: its section, and how long after the
          // start of the last drop before it (an exit right after a drop is what the user hears).
          val secs = a.track.sections
          fun sectionAt(t: Long) = secs?.firstOrNull { t >= it.startMs && t < it.endMs }?.kind?.name ?: "-"
          val lastDrop = secs?.lastOrNull { it.kind == echo.music.iad1tya.playback.audio.SongStructure.Kind.DROP && it.startMs <= plan.triggerMs }
          if (plan.club || plan.style == AutomixPlanner.Style.BEAT_MATCH) {
            val now = exitShape(a.track, plan.triggerMs.toDouble(), plan.overlapMs.toDouble())
            val cc = clubCraftExit(a.track, b.track)
            log("      ours: %s".format(now))
            if (cc != null) {
              val ccShape = exitShape(a.track, cc.first, cc.second * a.track.periodMs)
              log("      ClubCraft: mix-out %.1f s, %d beats (%s): %s".format(cc.first / 1000.0, cc.second, cc.third, ccShape))
              dry += Triple(now, ccShape, cc.second)
            }
            clubCraftExit(a.track, b.track, guard = true)?.let { g ->
              val gShape = exitShape(a.track, g.first, g.second * a.track.periodMs)
              log("      guarded: mix-out %.1f s, %d beats (%s): %s".format(g.first / 1000.0, g.second, g.third, gShape))
              guarded += gShape to g.second
            }
          }
          log("      exit at %.1f s in %s (lands in %s), %s; sections: %s".format(
            plan.triggerMs / 1000.0, sectionAt(plan.triggerMs), sectionAt(landOut),
            lastDrop?.let { "%.0f beats after the last drop".format((plan.triggerMs - it.startMs) / a.track.periodMs) } ?: "no drop before it",
            secs?.joinToString(" ") { "${it.kind.code}%.0f".format(it.startMs / 1000.0) } ?: "none"))
        }
      }
    }
    val n = dry.size
    fun count(i: Int, key: String) = dry.count { (if (i == 0) it.first else it.second).contains(key) }
    log("== dry run, $n beat-matched pairs: exits within 32 beats after a drop start: ours %d, ClubCraft %d; blends over the outgoing song's own next drop: ours %d, ClubCraft %d; ClubCraft lengths: %s".format(
      count(0, "AFTER-DROP"), count(1, "AFTER-DROP"), count(0, "OVER-DROP"), count(1, "OVER-DROP"),
      dry.groupingBy { it.third }.eachCount().toSortedMap().entries.joinToString { "${it.key} beats x${it.value}" }))
    log("== guarded: after a drop %d, over its own next drop %d, lengths %s".format(
      guarded.count { it.first.contains("AFTER-DROP") }, guarded.count { it.first.contains("OVER-DROP") },
      guarded.groupingBy { it.second }.eachCount().toSortedMap().entries.joinToString { "${it.key} beats x${it.value}" }))
}

  /** Where a blend of [lenMs] from [startMs] sits in [t]'s shape: right after a drop, over its own next drop. */
  private fun exitShape(t: AutomixPlanner.Track, startMs: Double, lenMs: Double): String {
    val drops = t.sections?.filter { it.kind == echo.music.iad1tya.playback.audio.SongStructure.Kind.DROP }.orEmpty()
    val last = drops.lastOrNull { it.startMs <= startMs }
    val after = last?.let { (startMs - it.startMs) / t.periodMs }
    // A drop of its own starting inside the blend (or within 8 beats of its end): a build-up cut short.
    val over = drops.firstOrNull { it.startMs > startMs && it.startMs <= startMs + lenMs + 8 * t.periodMs }
    return "start %.1f s, %.0f beats%s%s".format(startMs / 1000.0, lenMs / t.periodMs,
      if (after != null && after < 32) " AFTER-DROP (%.0f beats after)".format(after) else "",
      over?.let { " OVER-DROP (its drop at %.0f s)".format(it.startMs / 1000.0) } ?: "")
  }

  /**
   * ClubCraft's mix-out (cues.rs slot 7) and transition length (planner.rs choose_transition_beats)
   * on our analysis: the outro start when the outro is 8..64 bars (on a 16-beat line within a bar),
   * else 64 beats before the end of the music; 32 beats halved (to 8) until the blend fits before
   * our hand-over room and before the next song's first drop. Beat 0 is the first downbeat with music.
   */
  private fun clubCraftExit(out: AutomixPlanner.Track, inc: AutomixPlanner.Track, guard: Boolean = false): Triple<Double, Int, String>? {
    if (!out.hasBeat) return null
    val p = out.periodMs
    val first = (out.trustedFirstSoundMs ?: 0L).toDouble()
    var anchor = out.headBars
    while (anchor < first - p) anchor += 4 * p
    while (anchor - 4 * p >= first - p) anchor -= 4 * p
    fun beat(t: Double) = (t - anchor) / p
    fun time(b: Double) = anchor + b * p
    fun roundTo(b: Double, q: Double) = Math.round(b / q) * q
    val musicEnd = beat(out.audibleEndMs)
    val endLine = roundTo(musicEnd, 16.0)
    var mixOut = if (endLine - 64 >= 4 * 32) endLine - 64 else endLine - 32
    var why = "64 beats before the music's end"
    val outro = out.sections?.firstOrNull { it.kind == echo.music.iad1tya.playback.audio.SongStructure.Kind.OUTRO && it.startMs > out.durationMs * 0.5 }
    if (outro != null) {
      val ob = Math.round(beat(outro.startMs.toDouble()) / 4.0) * 4.0
      val barsLeft = (musicEnd - ob) / 4
      if (barsLeft in 8.0..64.0) {
        val l16 = roundTo(ob, 16.0)
        mixOut = if (kotlin.math.abs(l16 - ob) <= 4) l16 else ob
        why = "the outro"
      }
    }
    // Our hand-over room after the blend (tail room and ease, as the bench plans with).
    val limit = beat(out.audibleEndMs - 7_000 - 4_500)
    val roomOut = limit - mixOut
    val inFirst = (inc.trustedFirstSoundMs ?: 0L).toDouble()
    val firstPeak = inc.sections?.firstOrNull { it.kind == echo.music.iad1tya.playback.audio.SongStructure.Kind.DROP && it.startMs > inFirst + 1_000 }?.startMs?.toDouble() ?: inc.durationMs.toDouble()
    val roomIn = (firstPeak - inFirst) / inc.periodMs
    var beats = 32.0
    while (beats > 8 && (beats > roomOut - 1 || beats > maxOf(roomIn, 16.0) + 0.5)) beats /= 2
    if (guard && why != "the outro") {
      // A drop is not cut before it has played 32 beats, and the blend does not run over the
      // song's own next drop (pulsegrid: "do not interrupt an unresolved drop"): the latest 16-beat
      // line in the last 64 + 32 beats of music where both hold.
      val drops = out.sections?.filter { it.kind == echo.music.iad1tya.playback.audio.SongStructure.Kind.DROP }?.map { beat(it.startMs.toDouble()) }.orEmpty()
      fun ok(b: Double, len: Double) = drops.none { (b - it) in 0.0..31.9 } && drops.none { it > b && it <= b + len + 8 }
      // The longest blend that fits, the latest of those: up to 160 beats before the music's end.
      val lines = generateSequence(Math.floor(minOf(limit - 8, endLine) / 16) * 16) { it - 16 }.takeWhile { it >= endLine - 160 }.toList()
      val pick = lines.mapNotNull { b ->
        val len = listOf(32.0, 16.0, 8.0).firstOrNull { len -> b + len <= limit - 1 && len <= maxOf(roomIn, 16.0) + 0.5 && ok(b, len) }
        len?.let { b to it }
      }.maxWithOrNull(compareBy<Pair<Double, Double>> { it.second }.thenBy { it.first })
      if (pick != null) {
        mixOut = pick.first
        beats = pick.second
        why = "guarded"
      }
    }
    return Triple(time(mixOut), (maxOf(beats, 8.0).roundToInt() / 4 * 4).coerceAtLeast(8), why)
  }

  private fun slice(x: FloatArray, fromMs: Long, lenMs: Long): FloatArray {
    val frames = x.size / 2
    val s = (fromMs * rate / 1000).toInt().coerceIn(0, frames)
    val e = ((fromMs + lenMs) * rate / 1000).toInt().coerceIn(s, frames)
    return x.copyOfRange(s * 2, e * 2)
  }

  /** The last two songs, decoded and analysed: in a chain each song but the ends is in two pairs. */
  private val lastHeard = LinkedHashMap<String, Pair<FloatArray, BeatAnalyzer.Result?>>()

  /** What the bench keeps of a song: its analysis, its sections, its length. */
  private fun analysis(f: File, pcm: FloatArray? = null): Triple<BeatAnalyzer.Result?, Triple<List<SongStructure.Section>?, List<SongStructure.Part>?, Long?>?, Long> =
    fromLog(f) ?:
    // -Dmix.from=<folder>: analysed from the file of the same number there, as the phone does with the
    // light stream, and played from its own; -Dmix.drop: the ms taken off the start of what it decodes to.
    System.getProperty("mix.from")?.let { d -> File(d).listFiles()?.firstOrNull { it.name.take(3) == f.name.take(3) } }?.let { other ->
      val drop = System.getProperty("mix.drop")?.toInt() ?: 0
      BenchStore.cached(File("../../../ana"), "from3 $drop " + other.length() + " " + other.name) {
        val x = decode(other.path).let { it.copyOfRange(drop * rate / 1000 * 2, it.size) }
        val a = analyze(x)
        Triple(a, a?.let { sectionsOf(x, it) }, x.size / 2 * 1000L / rate)
      }
    } ?: BenchStore.cached(File("../../../ana"), "v3 " + f.length() + " " + f.name.replace(Regex("^\\d\\d (?=\\S)"), "")) {
      val x = pcm ?: decode(f.path)
      val a = analyze(x)
      Triple(a, a?.let { sectionsOf(x, it) }, x.size / 2 * 1000L / rate)
    }

  private val retimed = HashMap<String, Triple<BeatAnalyzer.Result?, Triple<List<SongStructure.Section>?, List<SongStructure.Part>?, Long?>?, Long>>()

  /** -Dmix.log=<a phone's mix log>: the analysis the phone had of the song whose id the file is named by, [mix.clock] ms earlier. */
  private fun fromLog(f: File): Triple<BeatAnalyzer.Result?, Triple<List<SongStructure.Section>?, List<SongStructure.Part>?, Long?>?, Long>? {
    val log = System.getProperty("mix.log") ?: return null
    // -Dmix.kept=true: as the app keeps it (none when it would not); -Dmix.retime=true: and with its tempo read.
    val kept = System.getProperty("mix.kept") == "true"
    val id = f.nameWithoutExtension.drop(3)
    val l = File(log).useLines { lines -> lines.filter { "analysis $id: " in it && " bpm conf " in it }.lastOrNull() } ?: return null
    fun number(r: String) = Regex(r).find(l)!!.groupValues[1].replace(',', '.').toFloat()
    val by = if (kept) BeatAnalyzer.onSongClock(22, number("conf ([\\d,.]+)"), Regex(" dur (\\d+)").find(l)!!.groupValues[1].toLong(), false) ?: return null
      else System.getProperty("mix.clock")?.toLong() ?: 0L
    fun at(name: String) = Regex(" $name (-?\\d+)").find(l)?.groupValues?.get(1)?.toLong()?.let { if (it > 0) (it - by).coerceAtLeast(0) else it }
    fun span(name: String) = Regex(" $name (\\S+)\\.\\.(\\S+)").find(l)?.destructured?.let { (a, b) -> a.toLongOrNull()?.minus(by) to b.toLongOrNull()?.minus(by) }
    val coded = SongStructure.earlier(l.substringAfter("; sections "), by)
    val r = BeatAnalyzer.Result(
      bpm = Regex(": ([\\d,.]+) bpm").find(l)!!.groupValues[1].replace(',', '.').toFloat(),
      firstBeatOffsetMs = at("beat")!!, confidence = Regex("conf ([\\d,.]+)").find(l)!!.groupValues[1].replace(',', '.').toFloat(),
      mixInPointMs = at("mixIn"), mixOutPointMs = at("mixOut"), keyPitchClass = Regex(" key (\\d+)").find(l)?.groupValues?.get(1)?.toInt(),
      keyIsMinor = Regex(" key \\d+m").containsMatchIn(l), downbeatOffsetMs = at("bar"), headAnchorMs = at("headBar"), tailAnchorMs = at("tailBar"),
      firstSoundMs = span("sound")?.first, lastSoundMs = span("sound")?.second, durationMs = at("dur")!!, phaseNote = "from the phone's log",
      firstVocalMs = span("vocal")?.first, lastVocalMs = span("vocal")?.second, tailVoices = SongStructure.decodeVoices(coded), tracked = true,
    )
    fun kept(r: BeatAnalyzer.Result, s: String?) = Triple(r, Triple(SongStructure.decode(s), SongStructure.decodeParts(s), SongStructure.decodeDrumsIn(s)), r.durationMs)
    if (System.getProperty("mix.retime") != "true") return kept(r, coded)
    return retimed.getOrPut(id) {
      val x = decode(f.path)
      val mono = FloatArray(x.size / 2) { (x[it * 2] + x[it * 2 + 1]) / 2 }
      val song = BeatAnalyzer.Listened(echo.music.iad1tya.playback.audio.SongPulse(rate), SongStructure.Features(rate), r.durationMs, true)
      for (i in mono.indices step 4_096) mono.copyOfRange(i, minOf(mono.size, i + 4_096)).let { song.pulse.add(it); song.features.add(it) }
      val now = BeatAnalyzer.retimed(r.bpm, r.firstBeatOffsetMs, r.downbeatOffsetMs, r.headAnchorMs, r.tailAnchorMs, coded, song)
      println("RETIMED $id %.2f -> %s".format(r.bpm, now?.bpm?.let { "%.2f".format(it) } ?: "as it was"))
      if (now == null) kept(r, coded)
      else kept(r.copy(bpm = now.bpm, firstBeatOffsetMs = now.firstBeatOffsetMs, downbeatOffsetMs = now.downbeatOffsetMs, headAnchorMs = now.headAnchorMs, tailAnchorMs = now.tailAnchorMs, phaseNote = "from the phone's log, its tempo read"), now.sections)
    }
  }

  private fun heard(f: File): Pair<FloatArray, BeatAnalyzer.Result?> {
    lastHeard.remove(f.path)?.let { lastHeard[f.path] = it; return it }
    while (lastHeard.size > 1) lastHeard.remove(lastHeard.keys.first())
    return decode(f.path).let { it to analysis(f, it).first }.also { lastHeard[f.path] = it }
  }

  private fun sectionsOf(x: FloatArray, r: BeatAnalyzer.Result): Triple<List<SongStructure.Section>?, List<SongStructure.Part>?, Long?> {
    val feat = SongStructure.Features(rate)
    val frames = x.size / 2
    // In blocks, as the phone's decoder hands them over.
    val mono = FloatArray(frames) { (x[it * 2] + x[it * 2 + 1]) / 2 }
    var at = 0
    while (at < frames) {
      val n = minOf(4_096, frames - at)
      feat.add(mono.copyOfRange(at, at + n))
      at += n
    }
    val anchor = (r.headAnchorMs ?: r.downbeatOffsetMs ?: r.firstBeatOffsetMs).toDouble()
    return Triple(
      SongStructure.analyze(feat, r.bpm, anchor, frames * 1000L / rate),
      SongStructure.parts(feat, r.bpm, anchor, frames * 1000L / rate),
      SongStructure.drumsInMs(feat, r.bpm, anchor),
    )
  }

  private fun track(r: BeatAnalyzer.Result, durationMs: Long, sp: Triple<List<SongStructure.Section>?, List<SongStructure.Part>?, Long?>) =
    AutomixPlanner.Track(
      bpm = r.bpm,
      confidence = r.confidence,
      firstBeatOffsetMs = r.firstBeatOffsetMs,
      durationMs = durationMs,
      downbeatOffsetMs = r.downbeatOffsetMs,
      headAnchorMs = r.headAnchorMs,
      tailAnchorMs = r.tailAnchorMs,
      mixInMs = r.mixInPointMs,
      mixOutMs = r.mixOutPointMs,
      firstSoundMs = r.firstSoundMs,
      lastSoundMs = r.lastSoundMs,
      keyPitchClass = r.keyPitchClass,
      keyIsMinor = r.keyIsMinor,
      firstVocalMs = r.firstVocalMs,
      lastVocalMs = r.lastVocalMs,
      sections = sp.first,
      parts = sp.second,
      drumsInMs = sp.third,
      tailVoices = r.tailVoices,
    )

  /** The windows the phone analyzes: 18 s mid, the first 20 s, the last 30 s. */
  private fun analyze(x: FloatArray): BeatAnalyzer.Result? {
    BeatAnalyzer.tracker = beatThis
    BeatAnalyzer.vocals = silero
    val frames = x.size / 2
    fun mono(fromMs: Long, lenMs: Long): Pair<MonoPcm, Long> {
      val start = (fromMs * rate / 1000).toInt().coerceIn(0, frames)
      val end = ((fromMs + lenMs) * rate / 1000).toInt().coerceIn(start, frames)
      return MonoPcm(FloatArray(end - start) { i -> (x[(start + i) * 2] + x[(start + i) * 2 + 1]) / 2 }, rate) to start * 1000L / rate
    }
    val durationMs = frames * 1000L / rate
    val middle = mono(durationMs / 2 - 9_000, 18_000)
    val head = mono(0, 20_000)
    val tail = mono(durationMs - 30_000, 30_000)
    val voiceHead = mono(0, BeatAnalyzer.VOICE_HEAD_MS)
    val voiceTail = mono(durationMs - BeatAnalyzer.VOICE_TAIL_MS, BeatAnalyzer.VOICE_TAIL_MS)
    return BeatAnalyzer.analyzePcm(
      BeatAnalyzer.Windows(
        voiceHead = voiceHead.first,
        voiceTail = voiceTail.first,
        voiceTailStartMs = voiceTail.second,
        durationMs = durationMs,
        middle = middle.first,
        middleStartMs = middle.second,
        head = head.first,
        headStartMs = head.second,
        tail = tail.first,
        tailStartMs = tail.second,
        pulse = echo.music.iad1tya.playback.audio.SongPulse(rate).also { it.add(mono(0, durationMs).first.samples) },
      )
    )
  }

  private fun decode(path: String): FloatArray {
    val proc =
      ProcessBuilder("ffmpeg", "-v", "error", "-i", path, "-f", "s16le", "-ac", "2", "-ar", "$rate", "-")
        .redirectError(ProcessBuilder.Redirect.INHERIT)
        .start()
    val bytes = proc.inputStream.readBytes()
    check(proc.waitFor() == 0) { "ffmpeg could not decode $path" }
    val shorts = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    return FloatArray(shorts.remaining()) { shorts.get(it) / 32768f }
  }

  private fun writeWav(file: File, x: FloatArray, sr: Int = rate) {
    val data = ByteBuffer.allocate(x.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    for (v in x) data.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
    RandomAccessFile(file, "rw").use { f ->
      f.setLength(0)
      val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
      h.put("RIFF".toByteArray()).putInt(36 + x.size * 2).put("WAVE".toByteArray())
      h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(sr).putInt(sr * 4).putShort(4).putShort(16)
      h.put("data".toByteArray()).putInt(x.size * 2)
      f.write(h.array())
      f.write(data.array())
    }
  }

  companion object {
    private val beatThis by lazy {
      val dir = File("src/main/assets/beatthis")
      echo.music.iad1tya.playback.audio.BeatThisTracker(
        File(dir, "mel_spectrogram.onnx").readBytes(),
        File(dir, "beat_this_small.onnx").readBytes(),
      )
    }
    private val silero by lazy {
      echo.music.iad1tya.playback.audio.SileroVocalDetector(File("src/main/assets/silero/silero_vad.onnx").readBytes())
    }
  }
}
