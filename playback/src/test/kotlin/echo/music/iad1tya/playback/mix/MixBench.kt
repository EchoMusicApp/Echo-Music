package echo.music.iad1tya.playback.mix

import echo.music.iad1tya.playback.audio.BeatAnalyzer
import echo.music.iad1tya.playback.audio.MonoPcm
import echo.music.iad1tya.playback.audio.SongStructure
import echo.music.iad1tya.playback.audio.StemSeparator
import echo.music.iad1tya.playback.crossfade.AutomixPlanner
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * PC test bench: the whole mix (analysis, plan, engine, handover to the "player") on two real
 * audio files, rendered to a WAV to listen to. No app build, no phone.
 *
 *   gradlew :playback:testGmsDebugUnitTest --tests "*MixBench*" -Pmix.a=song1.mp3 -Pmix.b=song2.flac
 *
 * Optional: -Pmix.out=out.wav, -Pmix.shift=<ms> (where the simulated player lands off the asked
 * position, to hear the handover cope). Needs ffmpeg on the PATH to decode the files.
 */
class MixBench {

  private val rate = 48_000

  @Test
  fun render() {
    val aPath = System.getProperty("mix.a")
    val bPath = System.getProperty("mix.b")
    assumeTrue("set -Pmix.a and -Pmix.b to run the bench", aPath != null && bPath != null)
    val outPath =
      System.getProperty("mix.out")
        ?: File(File(aPath!!).parentFile, "${File(aPath).nameWithoutExtension} -- ${File(bPath!!).nameWithoutExtension}.wav").path
    val shiftMs = System.getProperty("mix.shift")?.toLongOrNull() ?: 40L
    // -Pmix.fx=true: the "Mix special effects" setting on (the stunts).
    AutomixPlanner.specialEffects = System.getProperty("mix.fx") == "true"
    val report = StringBuilder()
    fun log(s: String) {
      println(s)
      report.appendLine(s)
    }

    val a = decode(aPath!!)
    val b = decode(bPath!!)
    val aMs = a.size / 2 * 1000L / rate
    val bMs = b.size / 2 * 1000L / rate
    log("A: ${File(aPath).name}, ${aMs / 1000} s")
    log("B: ${File(bPath).name}, ${bMs / 1000} s")

    val ra = analyze(a) ?: error("A: analysis failed")
    val rb = analyze(b) ?: error("B: analysis failed")
    val sa = sectionsOf(a, ra)
    val sb = sectionsOf(b, rb)
    log("A sections: " + (sa?.joinToString("  ") { "%s %s-%s".format(it.kind, mmss(it.startMs), mmss(it.endMs)) } ?: "none"))
    log("B sections: " + (sb?.joinToString("  ") { "%s %s-%s".format(it.kind, mmss(it.startMs), mmss(it.endMs)) } ?: "none"))
    log("A analysis: %.2f bpm conf %.2f tailBar %s mixOut %s end %s last voice %s; %s".format(ra.bpm, ra.confidence, ra.tailAnchorMs, ra.mixOutPointMs, ra.lastSoundMs, ra.lastVocalMs, ra.phaseNote))
    log("B analysis: %.2f bpm conf %.2f headBar %s mixIn %s start %s first voice %s; %s".format(rb.bpm, rb.confidence, rb.headAnchorMs, rb.mixInPointMs, rb.firstSoundMs, rb.firstVocalMs, rb.phaseNote))

    val easeMs = 4_000L
    var plan =
      AutomixPlanner.plan(
        track(ra, aMs, sa),
        track(rb, bMs, sb),
        positionMs = 0,
        fadeMs = 8_000,
        tailRoomMs = 7_000L,
        stems = separator != null && System.getProperty("mix.style") == "STEMS",
      ) ?: error("no plan")
    // -Pmix.flavour=<Smart Crossmix style> (-Pmix.length=SHORT|MEDIUM|LONG): a manual style, as the
    // phone renders it when chosen in the settings.
    System.getProperty("mix.flavour")?.let { name ->
      plan =
        AutomixPlanner.planStyled(
          track(ra, aMs, sa), track(rb, bMs, sb), positionMs = 0, fadeMs = 8_000,
          flavour = AutomixPlanner.Flavour.valueOf(name),
          lengthBeats = AutomixPlanner.beatsForLength(System.getProperty("mix.length")),
          tailRoomMs = 7_000L,
        ) ?: error("no plan for $name")
    }
    log(
      "plan: ${plan.reason}: mix at %.2f s for %.1f s, B from %.2f s at x%.4f, bass swap at %.2f"
        .format(plan.triggerMs / 1000.0, plan.overlapMs / 1000.0, plan.incomingStartMs / 1000.0, plan.incomingSpeed, plan.bassSwapAt)
    )

    val engine = MixEngine(rate)
    // As the app does: the whole transition in the mixer (the stretch eased back over 16 beats),
    // then the player moves to B at its own tempo.
    val beatMs = plan.overlapMs * plan.beatFraction
    // Stem by stem, as the phone will: both songs' transition windows split with Spleeter.
    if (System.getProperty("mix.style") != "STEMS") {
      // Without stems (the classic DJ way): the kicks lined up on the songs themselves.
      // Beat This! on both songs right where the blend is.
      fun mono(x: FloatArray, fromMs: Long, toMs: Long): MonoPcm {
        val f0 = (fromMs.coerceAtLeast(0) * rate / 1000).toInt()
        val f1 = (toMs * rate / 1000).toInt().coerceAtMost(x.size / 2)
        return MonoPcm(FloatArray(f1 - f0) { (x[(f0 + it) * 2] + x[(f0 + it) * 2 + 1]) * 0.5f }, rate)
      }
      val oFrom = (plan.triggerMs - 2_000).coerceAtLeast(0)
      val iFrom = (plan.incomingStartMs - 1_000).coerceAtLeast(0)
      // The same windows and the same alignment as the phone (MusicService.runMix).
      val r =
        MixAlign.lagMs(
          beatThis,
          mono(a, oFrom, plan.triggerMs + plan.overlapMs + 1_000), oFrom.toDouble(),
          mono(b, iFrom, plan.incomingStartMs + (plan.overlapMs * plan.incomingSpeed).toLong() + 2_000), iFrom.toDouble(),
          plan.triggerMs.toDouble(), plan.incomingStartMs.toDouble(), plan.incomingSpeed.toDouble(), plan.overlapMs.toDouble(),
          plan.overlapMs * plan.beatFraction.toDouble(),
        )
      log("beats: the next song's fall ${r ?: "(too few beats to tell)"}")
      if (r != null && kotlin.math.abs(r.lagMs) >= 1.0) {
        plan = plan.copy(incomingStartMs = (plan.incomingStartMs + kotlin.math.round(r.lagMs * plan.incomingSpeed).toLong()).coerceAtLeast(0L))
        log("beats: the next song starts at %.3f s instead".format(plan.incomingStartMs / 1000.0))
      }
    }
    val stems =
      if (separator != null && System.getProperty("mix.style") == "STEMS") {
        val t0 = System.nanoTime()
        val outEnd = plan.triggerMs + plan.overlapMs + AutomixPlanner.TAIL_FILL_MS + 1_000
        val w1 = stemWindow(aPath, plan.triggerMs - 500, outEnd)
        val inLen = (plan.overlapMs * plan.incomingSpeed).toLong() + AutomixPlanner.TAIL_FILL_MS + 14_000
        // A little earlier than planned: the drums may move the start by up to half a beat.
        val w2 = stemWindow(bPath, plan.incomingStartMs - 600, plan.incomingStartMs + inLen)
        log("stems: both windows split in %d ms".format((System.nanoTime() - t0) / 1_000_000))
        val lag =
          StemAlign.lagMs(
            w1, plan.triggerMs * rate / 1000, w2, plan.incomingStartMs * rate / 1000,
            plan.incomingSpeed.toDouble(), plan.overlapMs * rate / 1000, plan.overlapMs * plan.beatFraction.toDouble(), rate,
          )
        log("drums: the next song's hit ${lag?.let { "%.0f ms late".format(it) } ?: "(too few drums to tell)"}")
        if (lag != null && kotlin.math.abs(lag) >= 5) {
          plan = plan.copy(incomingStartMs = plan.incomingStartMs + (lag * plan.incomingSpeed).toLong())
          log("drums: the next song starts at %.3f s instead".format(plan.incomingStartMs / 1000.0))
        }
        w1 to w2
      } else null
    stems?.let { (w1, w2) ->
      // How well the two songs' drums line up during the blend: the lag (in ms) between their
      // onsets around the cue, both read where the plan puts them.
      val cueMs = plan.triggerMs + plan.overlapMs * plan.bassSwapAt
      for (atBar in listOf(0.25, 0.5, 0.75)) {
        val tMs = plan.triggerMs + plan.overlapMs * atBar
        val aFrom = (tMs * rate / 1000).toLong()
        val bFrom = (plan.incomingStartMs * rate / 1000 + (tMs - plan.triggerMs) * plan.incomingSpeed * rate / 1000).toLong()
        log("drums lag at %.0f%% of the blend: %s".format(atBar * 100, drumLag(w1, aFrom, w2, bFrom, plan.incomingSpeed.toDouble())))
      }
    }
    engine.arm(
      "a", "b", plan, arraySource(b, plan.incomingStartMs * rate / 1000), null, 0, plan.overlapMs,
      easeMs = maxOf((beatMs * 8).toLong(), AutomixPlanner.TAIL_FILL_MS),
      stems = stems,
      outLastLineMs = ra.lastVocalMs,
    )

    // From 20 s before the mix: the outgoing song, block by block like a player.
    val from = ((plan.triggerMs - LEAD_MS) * rate / 1000).coerceAtLeast(0L).toInt()
    val out = Pcm()
    var f = from
    val aFrames = a.size / 2
    while (!engine.handoverDue && f < aFrames) {
      val n = minOf(BLOCK, aFrames - f)
      out.add(engine.processOutgoing(a.copyOfRange(f * 2, (f + n) * 2), n, f.toLong()))
      f += n
    }
    check(engine.handoverDue) { "the handover never came: ${engine.note}" }
    // As the phone logs it after each blend: the beats' offset in what was really mixed.
    engine.takeBlendCheck()?.let { (o, i, beat) ->
      val ms = o.samples.size * 1000.0 / o.sampleRate
      val c = MixAlign.lagMs(beatThis, o, 0.0, i, 0.0, 0.0, 0.0, 1.0, ms - 500.0, beat)
      log("blend check (%.0f s): as mixed, the next song's beats fell %s".format(ms / 1000, c ?: "too few beats to tell"))
    }
    log("the player moves to B at A %.2f s (the blend ended at %.2f s)".format(f / rate.toDouble(), (plan.triggerMs + plan.overlapMs) / 1000.0))

    // The player is moved to B (at the stretch's speed): 150 ms to get there, landing [shiftMs] off.
    val switchOut = out.frames
    engine.switchToNext()
    val gap = rate * 150 / 1000
    out.add(engine.fill(gap))
    var p = engine.incomingPositionFrame!! + shiftMs * rate / 1000
    val endAt = out.frames + 40 * rate
    while (out.frames < endAt && p + BLOCK < b.size / 2) {
      val block = b.copyOfRange((p * 2).toInt(), ((p + BLOCK) * 2).toInt())
      out.add(if (engine.state == MixEngine.State.DONE) block else engine.processIncoming(block, BLOCK, p))
      p += BLOCK
    }
    log("handover: ${engine.note}")
    log("both songs heard together %.1f s of a %.1f s blend".format(engine.bothAudibleMs / 1000.0, plan.overlapMs / 1000.0))
    check(engine.state == MixEngine.State.DONE) { "the blend never finished: ${engine.note}" }
    // What is heard: from the switch the phone's output plays at the blend's stretch (the player's
    // speed), applied here the same way.
    val all = out.toArray()
    val heard = all
    log("in the WAV: mix starts at %.1f s, blend ends at %.1f s".format(
      (plan.triggerMs * rate / 1000 - from) / rate.toDouble(),
      ((plan.triggerMs + plan.overlapMs) * rate / 1000 - from) / rate.toDouble(),
    ))

    writeWav(File(outPath), heard)
    File(outPath.removeSuffix(".wav") + ".txt").writeText(report.toString())
    log("written: $outPath")
  }

  /** -Pmix.scan=<folder>: tempo and confidence of every song in it, to pick pairs to mix. */
  @Test
  fun scan() {
    val dir = System.getProperty("mix.scan")
    assumeTrue("set -Pmix.scan to scan a folder", dir != null)
    val files =
      File(dir!!).listFiles { f -> f.extension.lowercase() in setOf("mp3", "flac", "m4a", "opus", "webm", "ogg", "wav") }
        ?.sortedBy { it.name }
        ?.let { all ->
          // -Pmix.max=N: an even sample of N songs.
          val max = System.getProperty("mix.max")?.toIntOrNull()
          if (max == null || max >= all.size) all else all.filterIndexed { i, _ -> i % ((all.size + max - 1) / max) == 0 }
        } ?: emptyList()
    val out = System.getProperty("mix.out")?.let { File(it) } ?: File(dir, "mixbench-scan.txt")
    out.writeText("")
    val lines = ArrayList<String>()
    var trackedSure = 0
    var dspSure = 0
    for (f in files) {
      val x = runCatching { decode(f.path) }.getOrNull()
      val r = x?.let { runCatching { analyze(it, useTracker = true) }.getOrNull() }
      val d = x?.let { runCatching { analyze(it, useTracker = false) }.getOrNull() }
      if ((r?.confidence ?: 0f) >= AutomixPlanner.MIN_CONFIDENCE) trackedSure++
      if ((d?.confidence ?: 0f) >= AutomixPlanner.MIN_CONFIDENCE) dspSure++
      val line =
        "beat this %7.2f bpm conf %.2f key %-4s | old %7.2f bpm conf %.2f | %s".format(
          r?.bpm ?: 0f, r?.confidence ?: 0f, keyName(r?.keyPitchClass, r?.keyIsMinor), d?.bpm ?: 0f, d?.confidence ?: 0f, f.name,
        )
      println(line)
      lines += line
      out.appendText(line + System.lineSeparator()) // written as it goes: stopping loses nothing
    }
    val summary = "clear beat: beat this ${trackedSure}/${files.size}, old ${dspSure}/${files.size}"
    println(summary)
    out.appendText(summary + System.lineSeparator())

  }

  /** -Pmix.timing=<song>: how long each step of a song's analysis takes (the phone's, on this PC). */
  @Test
  fun timing() {
    val path = System.getProperty("mix.timing")
    assumeTrue("set -Pmix.timing", path != null)
    fun <T> timed(what: String, f: () -> T): T {
      val t0 = System.nanoTime()
      val r = f()
      println("timing: $what %d ms".format((System.nanoTime() - t0) / 1_000_000))
      return r
    }
    val x = timed("decode whole song") { decode(path!!) }
    val frames = x.size / 2
    val mono = FloatArray(frames) { (x[it * 2] + x[it * 2 + 1]) / 2 }
    BeatAnalyzer.tracker = beatThis
    BeatAnalyzer.vocals = silero
    timed("warm up models") { analyze(x) }
    val r = timed("windows: beat tracker + voices + mix points") { analyze(x) }!!
    BeatAnalyzer.vocals = null
    timed("windows without the voice detector") { analyze(x) }
    BeatAnalyzer.vocals = silero
    val head = MonoPcm(mono.copyOfRange(0, 20 * rate), rate)
    timed("beat tracker on 20 s") { beatThis.track(head) }
    timed("voice detector on 20 s") { silero.vocals(head) }
    val feat = SongStructure.Features(rate)
    timed("whole-song features (loudness + spectra)") { feat.add(mono) }
    val anchor = (r.headAnchorMs ?: r.downbeatOffsetMs ?: r.firstBeatOffsetMs).toDouble()
    timed("sections") { SongStructure.analyze(feat, r.bpm, anchor, frames * 1000L / rate) }
    timed("parts") { SongStructure.parts(feat, r.bpm, anchor, frames * 1000L / rate) }
  }

  /** -Pmix.structure=<file or folder>: the sections of each song, to check them by ear. */
  /** -Dmix.stretch=<dir> -Dmix.out=<dir>: 24 s of each song as it is and 5.5 % faster and slower with [BeatStretch], as the renderer calls it. */
  @Test
  fun stretch() {
    val dir = System.getProperty("mix.stretch")
    assumeTrue(dir != null)
    val to = File(System.getProperty("mix.out")!!).apply { mkdirs() }
    val lines = StringBuilder()
    for (f in File(dir!!).listFiles()!!.sorted().filter { it.isFile }) {
      val x = decode(f.path)
      val r = analyze(x) ?: continue
      val period = 60_000.0 / r.bpm
      var step = period * rate / 1000
      while (step > rate * 0.45) step /= 2
      val pre = rate * 14 / 1000
      val n0 = Math.ceil((0.45 * x.size / 2 - (r.downbeatOffsetMs ?: r.firstBeatOffsetMs).toDouble() * rate / 1000) / step)
      val beats = (24 * rate / step).toInt()
      val from = LongArray(beats + 1) { Math.round((r.downbeatOffsetMs ?: r.firstBeatOffsetMs).toDouble() * rate / 1000 + (n0 + it) * step - pre) }
      val base = from[0].toInt() * 2
      writeWav(File(to, "${f.nameWithoutExtension}~orig.wav"), x.copyOfRange(base, minOf(x.size, base + (beats * step * 2).toInt() / 2 * 2)))
      for (faster in listOf(1.055, 0.945)) {
        val made = BeatStretch.render(x, rate, from, LongArray(beats + 1) { from[0] + Math.round(it * step / faster) })
        writeWav(File(to, "${f.nameWithoutExtension}~$faster.wav"), made.pcm)
        val l = made.likeness.sorted()
        lines.append("${f.nameWithoutExtension}\t$faster\t${step / rate}\t${l.size}\t${l[l.size / 2]}\t${l[l.size / 10]}\n")
      }
    }
    File(to, "stretch.tsv").writeText(lines.toString())
  }

  @Test
  fun structure() {
    val path = System.getProperty("mix.structure")
    assumeTrue("set -Pmix.structure", path != null)
    val f = File(path!!)
    val files = if (f.isDirectory) f.listFiles()!!.filter { it.extension.lowercase() in setOf("mp3", "flac", "m4a", "opus") }.sorted() else listOf(f)
    val out = StringBuilder()
    for (file in files.take(System.getProperty("mix.max")?.toIntOrNull() ?: 1000)) {
      val x = decode(file.path)
      val r = analyze(x) ?: continue
      val sections = sectionsOf(x, r)
      val durationMs = x.size / 2 * 1000L / rate
      val parts = partsOf(x, r)
      // Where the planner leaves this song for a next one at another tempo that starts hot: an echo
      // out, on the exit the song's own shape gives.
      val next = AutomixPlanner.Track(bpm = r.bpm * 1.2f, confidence = 0.9f, firstBeatOffsetMs = 0, durationMs = 180_000, downbeatOffsetMs = 0, headAnchorMs = 0, tailAnchorMs = 0, firstSoundMs = 0, lastSoundMs = 179_000, firstVocalMs = 500)
      val plan = AutomixPlanner.plan(track(r, durationMs, sections).copy(parts = parts), next, positionMs = 0, fadeMs = 8_000, tailRoomMs = 7_000)
      val exit = plan?.let { it.triggerMs + it.overlapMs * it.bassSwapAt }
      val line = "${file.name} (%.1f bpm): ".format(r.bpm) +
        (sections?.joinToString("  ") { "%s %s-%s (%d)".format(it.kind, mmss(it.startMs), mmss(it.endMs), it.energy) } ?: "none") +
        " | parts " + (parts?.joinToString("  ") { "%s-%s:%d".format(mmss(it.startMs), mmss(it.endMs), it.repeat) } ?: "none") +
        " | exit " + (exit?.let { mmss(it.toLong()) } ?: "none") + " (" + (plan?.reason ?: "no plan") + ")"
      println(line)
      out.appendLine(line)
    }
    System.getProperty("mix.out")?.let { File(it).writeText(out.toString()) }
  }

  /** -Pmix.stems=<song>: 30 s from its middle split into stems, the invariant and the time, and WAVs. */
  @Test
  fun stems() {
    val path = System.getProperty("mix.stems")
    assumeTrue("set -Pmix.stems", path != null)
    val sep = separator ?: error("no Spleeter models in $SPLEETER_DIR")
    val x = decode(path!!, StemSeparator.RATE)
    val frames = x.size / 2
    val from = frames / 2 - 15 * StemSeparator.RATE
    val n = 30 * StemSeparator.RATE
    val l = FloatArray(n) { x[(from + it) * 2] }
    val r = FloatArray(n) { x[(from + it) * 2 + 1] }
    val t0 = System.nanoTime()
    val stems = sep.separate(l, r)!!
    val ms = (System.nanoTime() - t0) / 1_000_000
    var err = 0.0
    var pow = 0.0
    for (i in 0 until n) {
      val sl = stems.values.sumOf { it[0][i].toDouble() }
      err += (sl - l[i]) * (sl - l[i])
      pow += l[i].toDouble() * l[i]
    }
    println("30 s split in $ms ms; sum(stems) - mix = %.1f dB".format(10 * kotlin.math.log10(err / pow)))
    val outDir = File(System.getProperty("mix.out") ?: File(path).parent)
    outDir.mkdirs()
    for ((stem, ch) in stems) {
      writeWav(File(outDir, "${File(path).nameWithoutExtension} - ${stem.name.lowercase()}.wav"), FloatArray(n * 2) { ch[it % 2][it / 2] }, StemSeparator.RATE)
    }
  }

  /**
   * [path] from [fromMs] to [toMs] split into stems at 44.1 kHz, then brought to the mixer's rate,
   * its first frame exactly at a 48 kHz frame (a start on a 1/300 s boundary).
   */
  private fun stemWindow(path: String, fromMs: Long, toMs: Long): StemWindow {
    val x = decode(path, StemSeparator.RATE)
    val k = (fromMs.coerceAtLeast(0) * 3 / 10)
    val s44 = (k * 147).toInt()
    val e44 = minOf(x.size / 2, (toMs * StemSeparator.RATE / 1000).toInt())
    val n = e44 - s44
    val l = FloatArray(n) { x[(s44 + it) * 2] }
    val r = FloatArray(n) { x[(s44 + it) * 2 + 1] }
    val st = separator!!.separate(l, r)!!
    fun to48(ch: Array<FloatArray>): Array<FloatArray> {
      val inter = FloatArray(n * 2) { ch[it % 2][it / 2] }
      val y = Resampler(StemSeparator.RATE, rate, 2).process(inter, 0, n)
      val m = y.size / 2
      return Array(2) { c -> FloatArray(m) { y[it * 2 + c] } }
    }
    return StemWindow(
      k * 160,
      to48(st.getValue(StemSeparator.Stem.VOCALS)),
      to48(st.getValue(StemSeparator.Stem.DRUMS)),
      to48(st.getValue(StemSeparator.Stem.BASS)),
      to48(st.getValue(StemSeparator.Stem.OTHER)),
    )
  }

  /**
   * The lag of the next song's drums behind the outgoing ones over 4 s from those frames (the next
   * song's read at [speed]): onset envelopes (10 ms) cross-correlated over +-300 ms.
   */
  private fun drumLag(a: StemWindow, aFrom: Long, b: StemWindow, bFrom: Long, speed: Double): String {
    val hop = rate / 100
    val n = 400
    val alpha = 1 - kotlin.math.exp(-2 * Math.PI * 120.0 / rate)
    fun env(w: StemWindow, from: Long, step: Double): DoubleArray {
      val e = DoubleArray(n)
      var lp = 0.0
      for (k in 0 until n) {
        var s = 0.0
        for (j in 0 until hop) {
          val f = from + ((k * hop + j) * step).toLong()
          if (!w.covers(f)) continue
          val i = (f - w.startFrame).toInt()
          lp += ((w.drums[0][i] + w.drums[1][i]) * 0.5 - lp) * alpha
          s += lp * lp
        }
        e[k] = s
      }
      // Onsets: the positive rise of the log energy.
      val l = DoubleArray(n) { kotlin.math.ln(e[it] + 1e-9) }
      return DoubleArray(n) { if (it == 0) 0.0 else maxOf(0.0, l[it] - l[it - 1]) }
    }
    val ea = env(a, aFrom, 1.0)
    val eb = env(b, bFrom, speed)
    var best = 0
    var bestScore = -1.0
    for (lag in -30..30) {
      var sc = 0.0
      for (k in 40 until n - 40) sc += ea[k] * eb[k + lag]
      if (sc > bestScore) {
        bestScore = sc
        best = lag
      }
    }
    return "${best * 10} ms"
  }

  private val separator: StemSeparator? by lazy {
    val dir = File(SPLEETER_DIR)
    if (!File(dir, "vocals.fp16.onnx").exists()) return@lazy null
    StemSeparator(StemSeparator.Stem.entries.associateWith { File(dir, "${it.name.lowercase()}.fp16.onnx").readBytes() })
  }

  private fun mmss(ms: Long) = "%d:%04.1f".format(ms / 60_000, ms % 60_000 / 1000.0)

  private fun sectionsOf(x: FloatArray, r: BeatAnalyzer.Result): List<SongStructure.Section>? {
    val feat = SongStructure.Features(rate)
    val frames = x.size / 2
    val mono = FloatArray(frames) { (x[it * 2] + x[it * 2 + 1]) / 2 }
    feat.add(mono)
    val anchor = (r.headAnchorMs ?: r.downbeatOffsetMs ?: r.firstBeatOffsetMs).toDouble()
    return SongStructure.analyze(feat, r.bpm, anchor, frames * 1000L / rate)
  }

  private fun partsOf(x: FloatArray, r: BeatAnalyzer.Result): List<SongStructure.Part>? {
    val feat = SongStructure.Features(rate)
    val frames = x.size / 2
    feat.add(FloatArray(frames) { (x[it * 2] + x[it * 2 + 1]) / 2 })
    val anchor = (r.headAnchorMs ?: r.downbeatOffsetMs ?: r.firstBeatOffsetMs).toDouble()
    return SongStructure.parts(feat, r.bpm, anchor, frames * 1000L / rate)
  }

  private fun keyName(pc: Int?, minor: Boolean?): String =
    pc?.let { listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")[it] + if (minor == true) "m" else "" } ?: "-"

  private fun track(r: BeatAnalyzer.Result, durationMs: Long, sections: List<SongStructure.Section>? = null) =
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
      sections = sections,
    )

  /** The same windows the phone analyzes: 18 s mid, the first 20 s, the last 30 s. */
  private fun analyze(x: FloatArray, useTracker: Boolean = System.getProperty("mix.tracker") != "dsp"): BeatAnalyzer.Result? {
    BeatAnalyzer.tracker = if (useTracker) beatThis else null
    BeatAnalyzer.vocals = if (useTracker) silero else null
    val frames = x.size / 2
    fun mono(fromMs: Long, lenMs: Long): Pair<MonoPcm, Long> {
      val start = (fromMs * rate / 1000).toInt().coerceIn(0, frames)
      val end = ((fromMs + lenMs) * rate / 1000).toInt().coerceIn(start, frames)
      val m = FloatArray(end - start) { i -> (x[(start + i) * 2] + x[(start + i) * 2 + 1]) / 2 }
      return MonoPcm(m, rate) to start * 1000L / rate
    }
    val durationMs = frames * 1000L / rate
    val middle = mono(durationMs / 2 - 9_000, 18_000)
    val head = mono(0, 20_000)
    val tail = mono(durationMs - 30_000, 30_000)
    return BeatAnalyzer.analyzePcm(
      BeatAnalyzer.Windows(
        durationMs = durationMs,
        middle = middle.first,
        middleStartMs = middle.second,
        head = head.first,
        headStartMs = head.second,
        tail = tail.first,
        tailStartMs = tail.second,
      )
    )
  }

  /** Decodes any audio file to 48 kHz stereo float with ffmpeg. */
  private fun decode(path: String, at: Int = rate): FloatArray {
    val proc =
      ProcessBuilder("ffmpeg", "-v", "error", "-i", path, "-f", "s16le", "-ac", "2", "-ar", "$at", "-")
        .redirectError(ProcessBuilder.Redirect.INHERIT)
        .start()
    val bytes = proc.inputStream.readBytes()
    check(proc.waitFor() == 0) { "ffmpeg could not decode $path" }
    val shorts = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    return FloatArray(shorts.remaining()) { shorts.get(it) / 32768f }
  }

  private fun arraySource(x: FloatArray, from: Long) =
    object : PcmSource {
      var pos = from
      override fun read(dst: FloatArray, maxFrames: Int): Int {
        val n = minOf(maxFrames, (x.size / 2 - pos).toInt())
        if (n <= 0) return 0
        System.arraycopy(x, (pos * 2).toInt(), dst, 0, n * 2)
        pos += n
        return n
      }
    }

  private class Pcm {
    private val parts = ArrayList<FloatArray>()
    var frames = 0L
      private set

    fun add(x: FloatArray) {
      parts += x
      frames += x.size / 2
    }

    fun toArray(): FloatArray {
      val all = FloatArray((frames * 2).toInt())
      var o = 0
      for (p in parts) {
        System.arraycopy(p, 0, all, o, p.size)
        o += p.size
      }
      return all
    }
  }

  private fun writeWav(file: File, x: FloatArray, rate: Int = this.rate) {
    val data = ByteBuffer.allocate(x.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    for (v in x) data.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
    RandomAccessFile(file, "rw").use { f ->
      f.setLength(0)
      val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
      h.put("RIFF".toByteArray()).putInt(36 + x.size * 2).put("WAVE".toByteArray())
      h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(rate).putInt(rate * 4).putShort(4).putShort(16)
      h.put("data".toByteArray()).putInt(x.size * 2)
      f.write(h.array())
      f.write(data.array())
    }
  }

  companion object {
    /** Where the Spleeter models were downloaded for the bench (outside the repo). */
    /** Next to the checkout (the tests run in the module's folder). */
    const val SPLEETER_DIR = "../../build-env/spleeter"
    /** Beat This! from the app's assets, on the desktop ONNX Runtime. */
    private val beatThis by lazy {
      val dir = File("src/main/assets/beatthis")
      echo.music.iad1tya.playback.audio.BeatThisTracker(
        File(dir, "mel_spectrogram.onnx").readBytes(),
        File(dir, "beat_this_small.onnx").readBytes(),
      )
    }
    /** Silero VAD from the app's assets. */
    private val silero by lazy {
      echo.music.iad1tya.playback.audio.SileroVocalDetector(File("src/main/assets/silero/silero_vad.onnx").readBytes())
    }
    private const val BLOCK = 1_152
    private const val LEAD_MS = 20_000L
    /** Room after the ease to move the player to the next song before the outgoing one ends. */
    const val HANDOVER_ROOM_MS = 3_000L
  }
}
