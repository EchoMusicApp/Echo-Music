package echo.music.iad1tya.playback.mix

import echo.music.iad1tya.playback.audio.BeatAnalyzer
import echo.music.iad1tya.playback.audio.BeatTracker
import echo.music.iad1tya.playback.audio.MonoPcm
import echo.music.iad1tya.playback.crossfade.AutomixPlanner
import echo.music.iad1tya.playback.mix.styles.CrossmixRole
import echo.music.iad1tya.playback.mix.styles.CrossmixStyle
import echo.music.iad1tya.playback.mix.styles.FxParams
import echo.music.iad1tya.playback.mix.styles.StyleSide
import echo.music.iad1tya.playback.mix.styles.headroom
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Both songs' audio around a transition, decoded by the decoder that the mix plays them with
 * (stereo interleaved at [rate]): the outgoing song from song frame [outStartFrame], the next one
 * from [incStartFrame]. The blend is lined up, rendered and checked on exactly these samples.
 */
class BlendSources(
  val out: FloatArray,
  val outStartFrame: Long,
  val inc: FloatArray,
  val incStartFrame: Long,
  val rate: Int,
  /**
   * The next song's level against the outgoing one's (linear): their normalization gains differ.
   */
  val incLevel: Float = 1f,
  /** The outgoing song's own level (linear) in the output: the whole render is at the levels heard. */
  val outLevel: Float = 1f,
  /** How late each file's audio is against its song's analysis (an AAC file: AacClock), in ms. */
  val outLateMs: Int = 0,
  val incLateMs: Int = 0,
) {
  val outFrames: Int
    get() = out.size / 2
  val incFrames: Int
    get() = inc.size / 2
}

/** How the report of a loop bridge starts. */
private const val BRIDGE = "loop bridge:"

/**
 * A transition rendered ahead, sample for sample what will be heard: from [outStartFrame] of the
 * outgoing song (as decoded) to some seconds of the next song alone after the blend. The audio
 * thread only copies it out.
 *
 * - Frames before [rawFrames] are the outgoing song untouched: the player's own audio is joined to
 *   them (matched by correlation, so how the player labels its samples does not matter).
 * - The next song plays at its own tempo (1.0x) throughout: buffer frame b is its frame
 *   b - [incIndexOffset]. After [blendEndIndex] it is alone, and the player, moved to it, is joined
 *   on it (matched against [incTail], the same decode unmixed).
 */
class RenderedBlend(
  val pcm: FloatArray,
  val rate: Int,
  val outStartFrame: Long,
  val rawFrames: Int,
  val triggerIndex: Int,
  val blendEndIndex: Int,
  val incIndexOffset: Long,
  val incTail: FloatArray,
  val incTailStartFrame: Long,
  /** Whether the beats were lined up (and checked) or the transition needs no common beat. */
  val synced: Boolean,
  /** The outgoing song's stretch in the blend (input frames per output frame); the next song's is 1. */
  val stretch: Double,
  /** The check of the rendered blend: how far apart the beats are, segment by segment (ms). */
  val residualsMs: DoubleArray,
  val bothAudibleFrames: Long,
  /** Both songs as summed in the blend (before their EQ), mono: what the blend check reads. */
  val checkOut: MonoPcm?,
  val checkIn: MonoPcm?,
  val beatMs: Double,
  val report: String,
  /** The level (linear) the next song is left at: the player's own audio goes on at it. */
  val nextLevel: Float = 1f,
  /** The plan as it was played (a fallback changes it). */
  val played: AutomixPlanner.Plan? = null,
) {
  val frames: Int
    get() = pcm.size / 2
  /** Carried to the next song's tempo on a loop of the outgoing one. */
  val bridged: Boolean
    get() = report.startsWith(BRIDGE)

  /** The next song's frame (as decoded) at buffer frame [index]. */
  fun incomingFrameAt(index: Int): Long = index - incIndexOffset

  fun withNote(note: String) = RenderedBlend(
    pcm, rate, outStartFrame, rawFrames, triggerIndex, blendEndIndex, incIndexOffset, incTail, incTailStartFrame,
    synced, stretch, residualsMs, bothAudibleFrames, checkOut, checkIn, beatMs, report + note, nextLevel, played,
  )
}

/**
 * Renders a transition ahead of time so that its beats are aligned by construction:
 *
 * 1. Both songs come from the decoder the mix uses ([BlendSources]); the look-ahead analysis (of
 *    whatever encode) only planned it: where, how long, which bars land where.
 * 2. The beats of both are found on those exact samples (Beat This!) and put on the beat each song
 *    keeps over its whole length. The next song is never stretched: the outgoing one is brought to
 *    its tempo (at most [MAX_STRETCH] off). It is played faster or slower like a record
 *    ([Varispeed]), sample by sample, so its beats in the render are known by arithmetic.
 * 3. The next song is placed by arithmetic on the two beats, corrected by the beats heard around the
 *    blend. Where those do not fall together, or a beat is not clear, or the tempos are too far
 *    apart, no beat is laid over another: the pair is handed over ([AutomixPlanner.Plan.instead]).
 * 4. It is rendered once, and its levels checked.
 *
 * Pure (no Android): the phone and the PC bench run this same code.
 */
object BlendRenderer {
  /** The outgoing song untouched before the trigger: the player is joined to the render in it. */
  /**
   * The outgoing song before the trigger: the player is joined to the render in its untouched part,
   * and before a stretched blend its tempo rides to the next song's over [RAMP_BEATS] beats there.
   */
  const val PRE_MS = 14_000L

  /** The bass is back when it rises this much over the beat before. */
  private const val RETURN_RISE_DB = 12.0

  /** Kept between the end of a blend moved to the song's last bar and the end of the song. */
  private const val LAST_BAR_ROOM_MS = 4_000L
  /** Beats over which the outgoing song's tempo rides to the next one's before the blend. */
  private const val RAMP_BEATS = 16
  /** The untouched part left before the ride, for the player to be matched on. */
  private const val MATCH_ROOM_MS = 5_000L
  /** The next song alone after the blend: time for the player to be moved to it and joined. */
  const val TAIL_MS = 10_000L
  /** How much of the next song is decoded before its planned start (the placement moves it). */
  const val INCOMING_LEAD_MS = 1_000L
  private const val ONSET_LAG_MS = 120L
  /** Under the output's soft clip (its knee at 0.85): the blend never reaches it. */
  private const val LIMIT_CEILING = 0.84f
  private const val END_LAG_MS = 150L
  /** The voice detector for exits (the phone's Silero); null leaves the plan's points as they are. */
  @Volatile var voices: (() -> echo.music.iad1tya.playback.audio.VocalDetector?) = { BeatAnalyzer.vocals }

  const val MAX_STRETCH = 0.06

  /**
   * The most a song that sings is played faster or slower: like a record, its voice goes up or down
   * with it, and 5 % (near a semitone) made the end of rap songs sound strange. Up to 3.5 % (about
   * half a semitone) is hardly heard as a change of key; beyond it the two play at their own tempos.
   * A stretch that keeps the pitch is not used: under a held 808 it crackled (see Varispeed).
   */
const val SUNG_MAX_STRETCH = 0.06
  /** Up to here a voice is played like a record; past it, its pitch is kept ([pitchKept]). */
  private val RECORD_STRETCH = AutomixPlanner.RECORD_TEMPO_CHANGE.toDouble()

  private fun maxStretch(plan: AutomixPlanner.Plan) = if (plan.sung || plan.underwater) SUNG_MAX_STRETCH else MAX_STRETCH
  private const val ANALYSIS_RATE = 22_050
  private const val CHECK_RATE = 16_000
  private const val BLOCK = 64
  private const val AUDIBLE = 0.1f
  /** How far two voices in a crossmix style get bands of their own (Yuma's yieldVocals, 0..1). */
  private const val YIELD = 0.6f
  /** Beats a stunt's outgoing song fades over at the hand-over, and where the next one's high-pass opens from. */
  private const val STUNT_FADE = 2f
  private const val STUNT_ENTRY_HZ = 900f
  /** After the blend the player must still be on the outgoing song this long, for the hand-over. */
  private const val HANDOVER_SLACK_MS = 4_000L
  /** The grid's resolution (ms). */
  private const val HOP_MS = 0.5
  /** A line through the beats heard in what is decoded: the fewest on it, how close to it, how close its tempo to the analysis'. */
  private const val MIN_LINE_BEATS = 16
  private const val MAX_LINE_RMS_MS = 14.0
  private const val MAX_OFF_ANALYSIS = 0.006
  /** Beats that agree on a phase of their own. */
  private const val SURE_AGREE = 0.9
  /** A long mix's loop: its join, how far from the grid its end is looked for, how alike its two ends must be. */
  private const val LOOP_JOIN_MS = 6
  private const val LOOP_SEARCH_MS = 15.0
  private const val MIN_LOOP_LIKENESS = 0.6
  /** How far below the song's own bass its opening's may be and still carry the outgoing song. */
  private const val OPENING_BASS_DB = 8.0
  private const val MAX_FALL_DB = 3.0
  private const val MAX_EASE_DB = 12.0
  /** How far the tempo between two points of a song may be from its analysis', and a beat from its line (ms). */
  private const val MAX_SONG_TEMPO_OFF = 0.0015
  private const val ON_SONG_MS = 35.0
  /** How far around a blend the beats heard say where a song's beat is in it. */
  private const val AROUND_MS = 4_000.0
  /** The beats heard here that place a song on its own line: how many, and how many of them on it. */
  private const val MIN_ON_SONG = 12
  private const val MIN_SONG_SHARE = 0.6
  /** The beats of the two songs around their blend, pair by pair: how many say anything, and how far apart is not together. */
  private const val MIN_PAIRED = 6
  private const val MAX_PAIR_SPREAD_MS = 16.0
  private const val MAX_PAIR_OFF_MS = 40.0
  /** Where the attacks fall together the tracker's beats may stray more around it. */
  private const val MAX_SURE_SPREAD_MS = 22.0
  /** The attacks: how far around a beat they are looked at, how far apart, from where the clicks are, and how alike and near the two songs' must be to be believed. */
  private const val ATTACK_REACH_MS = 40.0
  private const val ATTACK_LAG_MS = 40.0
  private const val CLICK_HZ = 1_500.0
  private const val ATTACK_FLOOR = 0.01
  private const val ATTACK_AGREE_MS = 12.0
  private const val MIN_ATTACK_LIKENESS = 0.25
  private const val MIN_ONE_BAND_LIKENESS = 0.5
  private const val SURE_ATTACK_LIKENESS = 0.45
  private const val MAX_ATTACK_MS = 35.0

  /** How much of the outgoing song before the trigger the caller decodes. */
  fun preMs(plan: AutomixPlanner.Plan): Long = PRE_MS +
    // It may be played where it was first placed ([AutomixPlanner.Plan.instead]), which can start earlier.
    ((plan.staged?.base ?: plan).instead?.let { maxOf(0L, plan.triggerMs - it.triggerMs) } ?: 0L)

  /** How much of the next song before [AutomixPlanner.Plan.incomingStartMs] the caller decodes. */
  fun incLeadMs(plan: AutomixPlanner.Plan): Long = INCOMING_LEAD_MS +
    ((plan.staged?.base ?: plan).instead?.let { maxOf(0L, plan.incomingStartMs - it.incomingStartMs) } ?: 0L)

  /** How much of the outgoing song the caller decodes, from [AutomixPlanner.Plan.triggerMs] - [preMs]. */
  fun outLengthMs(plan: AutomixPlanner.Plan): Long = preMs(plan) + outAfterMs(plan)

  /** The same, from the trigger on. */
  private fun outAfterMs(plan: AutomixPlanner.Plan): Long {
    val own = (plan.overlapMs * (1 + MAX_STRETCH)).toLong() + 3_000L
    // It may give way to another blend, which can end later.
    return listOfNotNull(plan.staged?.base, plan.instead).maxOfOrNull { it.triggerMs - plan.triggerMs + outAfterMs(it) }?.let { maxOf(own, it) } ?: own
  }

  /** How much of the next song the caller decodes, from its start - [incLeadMs]. */
  fun incLengthMs(plan: AutomixPlanner.Plan): Long = incLeadMs(plan) + incAfterMs(plan)

  /** The same, from [AutomixPlanner.Plan.incomingStartMs] on. */
  private fun incAfterMs(plan: AutomixPlanner.Plan): Long {
    val own = plan.staged?.let {
      val after = (plan.overlapMs * (1 - plan.bassSwapAt) * (1 + MAX_STRETCH)).toLong()
      it.landInMs.toLong() + after - plan.incomingStartMs + TAIL_MS + 3_000L
    } ?: ((plan.overlapMs * (1 + MAX_STRETCH) * maxOf(1f, plan.incomingSpeed)).toLong() + TAIL_MS + 3_000L)
    return listOfNotNull(plan.staged?.base, plan.instead).maxOfOrNull { it.incomingStartMs - plan.incomingStartMs + incAfterMs(it) }?.let { maxOf(own, it) } ?: own
  }

  fun render(
    src: BlendSources,
    planned: AutomixPlanner.Plan,
    tracker: BeatTracker?,
    /** Where the outgoing song ends (ms): the player must be moved before it gets there. */
    songEndMs: Long,
    log: (String) -> Unit = {},
    shouldCancel: () -> Boolean = { false },
  ): RenderedBlend? {
    if (src.outLateMs != 0 || src.incLateMs != 0) {
      // The analysis is on the song's clock, these files behind it: the plan is put on theirs.
      fun late(g: AutomixPlanner.SongGrid?, by: Int) = g?.copy(beatsMs = g.beatsMs.map { it + by })
      val here = BlendSources(src.out, src.outStartFrame, src.inc, src.incStartFrame, src.rate, src.incLevel, src.outLevel)
      return render(
        here,
        planned.copy(
          triggerMs = planned.triggerMs + src.outLateMs, incomingStartMs = planned.incomingStartMs + src.incLateMs,
          outGrid = late(planned.outGrid, src.outLateMs), inGrid = late(planned.inGrid, src.incLateMs),
        ),
        tracker, songEndMs, log, shouldCancel,
      )
    }
    planned.staged?.let { st ->
      val long = staged(src, planned, st, tracker, songEndMs, log, shouldCancel)
      if (long != null || shouldCancel()) return long
      return render(src, st.base.copy(outGrid = planned.outGrid, inGrid = planned.inGrid), tracker, songEndMs, log, shouldCancel)
    }
    // A blend planned to go on after the song's end needs no room before it: the player is moved
    // during it.
    val outSongEndMs = if (planned.pastEnd) maxOf(songEndMs, planned.triggerMs + 2 * planned.overlapMs + 2 * HANDOVER_SLACK_MS) else songEndMs
    val back = onTheReturn(src, planned, outSongEndMs)
    if (back.triggerMs != planned.triggerMs) log("the switch moved %+d ms, to where the outgoing beat comes back".format(back.triggerMs - planned.triggerMs))
    val plan = toItsEnd(src, afterTheLastBar(src, back, outSongEndMs))
    if (plan !== back) log("the switch moved %+d ms, the song plays its last bar out".format(plan.triggerMs - back.triggerMs))
    val first = renderOnce(src, plan, tracker, outSongEndMs, log, shouldCancel) ?: return null
    if (shouldCancel()) return null
    // Listened to before it is played (as musicmix-dj's QA does): a blend louder than either song,
    // or a hole in it, is replaced by the transition that needs no common beat.
    val fault = fault(first) ?: return first
    log("check of the render: $fault")
    val kT = (ms(plan.triggerMs, src.rate) - src.outStartFrame).toInt()
    val second = if (first.synced) unsynced(src, plan, kT, outSongEndMs, "the render failed its check ($fault)", shouldCancel) else null
    if (shouldCancel()) return null
    if (second != null && fault(second) == null) return second
    return first.withNote("; check: $fault")
  }

  /** The long mix ([AutomixPlanner.Staged]), when the two songs lock over all of it and it sounds whole; else null. */
  private fun staged(
    src: BlendSources,
    plan: AutomixPlanner.Plan,
    st: AutomixPlanner.Staged,
    tracker: BeatTracker?,
    songEndMs: Long,
    log: (String) -> Unit,
    shouldCancel: () -> Boolean,
  ): RenderedBlend? {
    val looped = loopedOpening(src, st, log) ?: return null.also { log("long mix: the loop does not fit what is decoded") }
    val inBarMs = plan.overlapMs * st.bar.toDouble() * plan.incomingSpeed
    val lead = plan.bassSwapAt / st.bar
    val landIn = st.landInMs
    // The basses swap before the switch only where the next song's opening has a bass to swap to.
    val carry = st.carryBars * inBarMs
    val early = st.carryBars > 0 && run {
      val lo = lowDb(looped.first.inc, looped.first.incStartFrame, src.rate, landIn - carry, landIn - inBarMs / 2)
      val full = lowDb(looped.first.inc, looped.first.incStartFrame, src.rate, landIn, landIn + 4 * inBarMs)
      log("long mix: the bass of the next song's opening %.1f dB against after the switch".format(lo - full))
      lo >= full - OPENING_BASS_DB
    }
    // Where the next song comes in well under the outgoing one, this one gives way little by little.
    val landOut = plan.triggerMs + plan.bassSwapAt.toDouble() * plan.overlapMs
    val barMs = plan.overlapMs * st.bar.toDouble()
    val fall = levelDb(src.out, src.outStartFrame, src.rate, landOut - 4 * barMs, landOut) + 20 * kotlin.math.log10(src.outLevel) -
      levelDb(src.inc, src.incStartFrame, src.rate, landIn, landIn + 4 * inBarMs) - 20 * kotlin.math.log10(src.incLevel * src.outLevel)
    val ease = if (!early && fall > MAX_FALL_DB) minOf(4, (lead / 2).toInt()) else 0
    val lowFall = lowDb(src.out, src.outStartFrame, src.rate, landOut - 4 * barMs, landOut) - lowDb(src.inc, src.incStartFrame, src.rate, landIn, landIn + 4 * inBarMs) - 20 * kotlin.math.log10(src.incLevel)
    // The shelf takes the bass down, and the level heard is the bass and the rest: a little more than the fall.
    val easeCut = ((maxOf(fall, lowFall) + 3).coerceIn(0.0, MAX_EASE_DB) / -ChannelStrip.SHELF_DB).toFloat()
    log("long mix: the next song comes in %.1f dB under the outgoing one%s".format(fall, if (ease > 0) ": it gives way over $ease bars, its bass by %.1f dB".format(easeCut * -ChannelStrip.SHELF_DB) else ""))
    val p = plan.copy(
      incomingStartMs = (landIn - lead * inBarMs).roundToLong(),
      staged = st.copy(bassAt = if (early) plan.bassSwapAt - st.carryBars * st.bar else plan.bassSwapAt, easeBars = ease, easeCut = easeCut),
    )
    val r = renderOnce(looped.first, p, tracker, songEndMs, log, shouldCancel) ?: return null
    if (!r.synced) return null
    fault(r)?.let { log("long mix: $it"); return null }
    return r.withNote("; long mix: ${plan.reason}${if (early) ", its beat under the last ${st.carryBars} bars" else ""}")
  }

  /**
   * [src] with the next song's opening looped as [st] asks, its frames numbered so that everything
   * after the loop keeps the song's own time. The end of the loop is put on its beginning by their
   * onsets (the grid is a few ms off here and there), joined over a few ms.
   */
  internal fun loopedOpening(src: BlendSources, st: AutomixPlanner.Staged, log: (String) -> Unit): Pair<BlendSources, Int>? {
    if (st.repeats == 0) return src to 0
    val rate = src.rate
    val from = (st.inStartMs * rate / 1000 - src.incStartFrame).roundToInt()
    var len = (st.loopMs * rate / 1000).roundToInt()
    val join = rate * LOOP_JOIN_MS / 1000
    if (from < join || from + len + len / 2 > src.incFrames) return null
    val m = mono(src.inc, rate)
    val at0 = from * 1000.0 / rate
    val look = minOf(st.loopMs / 2, 4_000.0)
    val a = kickRise(m, ANALYSIS_RATE, 0.0, maxOf(at0, 100.0), look, 8_000.0)
    val b = kickRise(m, ANALYSIS_RATE, 0.0, maxOf(at0, 100.0) + st.loopMs - LOOP_SEARCH_MS, look + 2 * LOOP_SEARCH_MS, 8_000.0)
    if (a != null && b != null) {
      val w = (LOOP_SEARCH_MS / HOP_MS).toInt()
      // Smoothed over a few ms: two takes of the same bar are not the same to the half millisecond.
      fun soft(x: DoubleArray) = DoubleArray(x.size) { i -> (maxOf(0, i - 6)..minOf(x.size - 1, i + 6)).sumOf { x[it] } }
      val sa = soft(a)
      val sb = soft(b)
      fun c(lag: Int): Double {
        var ab = 0.0
        var aa = 1e-9
        var bb = 1e-9
        for (i in sa.indices) {
          val y = sb.getOrElse(i + lag) { 0.0 }
          ab += sa[i] * y
          aa += sa[i] * sa[i]
          bb += y * y
        }
        return ab / sqrt(aa * bb)
      }
      val best = (0..2 * w).maxByOrNull { c(it) }!!
      val off = (best - w) * HOP_MS
      val sure = c(best) >= MIN_LOOP_LIKENESS && best in 1 until 2 * w
      log("long mix: loop of %.0f ms x%d, its end %+.1f ms from the grid, likeness %.2f%s".format(st.loopMs, st.repeats + 1, off, c(best), if (sure) "" else ": on the grid"))
      if (sure) len += (off * rate / 1000).roundToInt()
    }
    val extra = len * st.repeats
    val inc = FloatArray((src.incFrames + extra) * 2)
    System.arraycopy(src.inc, 0, inc, 0, (from + len) * 2)
    for (k in 1..st.repeats) {
      val to = from + k * len
      System.arraycopy(src.inc, from * 2, inc, to * 2, (if (k == st.repeats) src.incFrames - from else len) * 2)
      // What followed the loop's end fades out as its beginning comes in.
      for (i in 0 until join) {
        val g = i.toFloat() / join
        for (ch in 0 until 2) {
          val past = src.inc[(from + len + i) * 2 + ch]
          inc[(to + i) * 2 + ch] = past * (1 - g) + src.inc[(from + i) * 2 + ch] * g
        }
      }
    }
    return BlendSources(src.out, src.outStartFrame, inc, src.incStartFrame - extra, rate, src.incLevel, src.outLevel, src.outLateMs, src.incLateMs) to extra
  }

  /** The level of [x], decoded from frame [startFrame], between two times of its song, dB. */
  private fun levelDb(x: FloatArray, startFrame: Long, rate: Int, fromMs: Double, toMs: Double): Double {
    val a = (fromMs * rate / 1000 - startFrame).toInt().coerceIn(0, x.size / 2)
    val b = (toMs * rate / 1000 - startFrame).toInt().coerceIn(a, x.size / 2)
    var e = 0.0
    for (i in a * 2 until b * 2) e += x[i].toDouble() * x[i]
    return 10 * kotlin.math.log10(e / maxOf(1, (b - a) * 2) + 1e-12)
  }

  /** The same under 150 Hz. */
  private fun lowDb(x: FloatArray, startFrame: Long, rate: Int, fromMs: Double, toMs: Double): Double {
    val a = (fromMs * rate / 1000 - startFrame).toInt().coerceIn(0, x.size / 2)
    val b = (toMs * rate / 1000 - startFrame).toInt().coerceIn(a, x.size / 2)
    val k = 1 - kotlin.math.exp(-2 * Math.PI * 150 / rate)
    var y1 = 0.0
    var y2 = 0.0
    var e = 0.0
    for (i in a until b) {
      y1 += ((x[i * 2] + x[i * 2 + 1]) / 2 - y1) * k
      y2 += (y1 - y2) * k
      e += y2 * y2
    }
    return 10 * kotlin.math.log10(e / maxOf(1, b - a) + 1e-12)
  }

  /**
   * What is wrong with a rendered blend, by its loudness (400 ms windows) against the two songs
   * alone (the outgoing song before it, the next song after it): over 4 dB louder than the louder
   * one for a second (two songs summed at full level), or 15 dB under the quieter one for 1.5 s (a
   * hole). Null when it passes.
   */
  internal fun fault(r: RenderedBlend): String? {
    val rate = r.rate
    val win = (rate * 0.4).toInt()
    fun db(from: Int): Double {
      var e = 0.0
      val to = minOf(r.frames, from + win)
      if (to <= from) return -120.0
      for (k in from until to) {
        val l = r.pcm[k * 2]
        val rr = r.pcm[k * 2 + 1]
        e += (l * l + rr * rr) / 2.0
      }
      return 10 * kotlin.math.log10(e / (to - from) + 1e-12)
    }
    fun median(from: Int, to: Int): Double? {
      val v = (maxOf(0, from) until minOf(r.frames, to) - win step win).map { db(it) }.filter { it > -70 }.sorted()
      return if (v.size < 3) null else v[v.size / 2]
    }
    val outRef = median(r.triggerIndex - 8 * rate, r.triggerIndex) ?: return null
    val inRef = median(r.blendEndIndex, r.blendEndIndex + 8 * rate) ?: return null
    val hi = maxOf(outRef, inRef) + 4
    val lo = minOf(outRef, inRef) - 15
    var loud = 0
    var hole = 0
    var maxLoud = 0
    var maxHole = 0
    var k = r.triggerIndex
    while (k + win <= r.blendEndIndex) {
      val d = db(k)
      loud = if (d > hi) loud + 1 else 0
      hole = if (d < lo) hole + 1 else 0
      maxLoud = maxOf(maxLoud, loud)
      maxHole = maxOf(maxHole, hole)
      k += win
    }
    return when {
      maxLoud * 0.4 >= 1.0 -> "%.1f s louder than both songs (%.1f / %.1f dB)".format(maxLoud * 0.4, outRef, inRef)
      maxHole * 0.4 >= 1.5 -> "a hole of %.1f s in the blend (%.1f / %.1f dB)".format(maxHole * 0.4, outRef, inRef)
      else -> null
    }
  }

  /**
   * A new part of a rap song starts where its beat comes back after a break of a beat or more. The
   * planned edge can be up to a bar off it, a wrong grid or a change of sound read late ("Mu' Ammar
   * Gheddafi": the beat back at 129.3 s, the switch at 130.7 s, a bar into the new part). The whole
   * blend moves there, within [AutomixPlanner.Plan.snapMs]; as planned when there is no such break.
   */
  internal fun onTheReturn(src: BlendSources, plan: AutomixPlanner.Plan, outSongEndMs: Long): AutomixPlanner.Plan {
    if (!plan.underwater || plan.snapMs <= 0 || plan.style == AutomixPlanner.Style.BEAT_MATCH) return plan
    val swap = plan.triggerMs + plan.bassSwapAt.toDouble() * plan.overlapMs
    val beat = (plan.beatFraction.toDouble() * plan.overlapMs).let { if (it > 750) it / 2 else it }
    val n = src.outFrames / (src.rate / 20)
    val db = bandDb(src, 150.0, high = false)
    if (n < 100) return plan
    val loud = db.sorted()[(n * 0.85).toInt()]
    val b = Math.round(beat / 50).toInt().coerceAtLeast(4)
    val at = (swap - src.outStartFrame * 1000.0 / src.rate) / 50
    val reach = plan.snapMs / 50.0
    var best = 0.0
    var found = -1
    for (k in kotlin.math.ceil(at - reach).toInt()..kotlin.math.floor(at + reach).toInt()) {
      if (k - b < 0 || k + 3 * b > n) continue
      val off = (k - b until k).map { db[it].coerceAtLeast(loud - 30) - loud }
      val on = (k until k + 3 * b).sumOf { db[it].coerceAtLeast(loud - 30) - loud } / (3 * b)
      val rise = on - off.average()
      if (rise < RETURN_RISE_DB || on < -7 || off.max() > -6) continue
      val score = rise - abs(k - at) * 0.1
      if (score > best) {
        best = score
        found = k
      }
    }
    if (found < 0) return plan
    val shift = Math.round((found - at) * 50)
    val trigger = plan.triggerMs + shift
    if (abs(shift) < 25 || trigger < src.outStartFrame * 1000 / src.rate + MATCH_ROOM_MS || trigger + plan.overlapMs > outSongEndMs - 4_000) {
      return if (abs(shift) < 25) plan.copy(wholeToSwitch = true) else plan
    }
    return plan.copy(triggerMs = trigger, wholeToSwitch = true, reason = plan.reason + ", moved %+.1f s to its beat's return".format(java.util.Locale.US, shift / 1000.0))
  }

  /**
   * A song's last chorus often ends one bar past its section's edge, on the last hit and the last
   * word, and then only rings ("PASSI": the edge at 190.1 s, the chorus over at 192.6 s). When the
   * song plays on for a bar or two after the switch and then stops, the switch moves by the bars that
   * fit, the outgoing song whole up to there; its fade is shortened to what the song has left.
   */
  internal fun afterTheLastBar(src: BlendSources, plan: AutomixPlanner.Plan, outSongEndMs: Long): AutomixPlanner.Plan {
    if (!plan.underwater || plan.snapMs <= 0 || plan.style == AutomixPlanner.Style.BEAT_MATCH || plan.crossmixBeats > 0) return plan
    val before = plan.bassSwapAt.toDouble() * plan.overlapMs
    val beat = (plan.beatFraction.toDouble() * plan.overlapMs).let { if (it > 750) it / 2 else it }
    val bar = 4 * beat
    // How much starts in each bar: the rises of the level over 2 kHz.
    val db = bandDb(src, 2_000.0, high = true)
    val at = (plan.triggerMs + before - src.outStartFrame * 1000.0 / src.rate) / 50
    fun played(k: Int): Double? {
      val a = Math.round(at + k * bar / 50).toInt()
      val z = minOf(Math.round(at + (k + 1) * bar / 50).toInt(), db.size)
      if (a < 1 || z - a < bar / 100) return null
      return (a until z).sumOf { (db[it] - db[it - 1]).coerceAtLeast(0.0) } / (z - a)
    }
    val usual = (1..8).mapNotNull { played(-it) }.sorted().let { if (it.size < 4) return plan else it[it.size / 2] }
    var bars = 0
    while (bars < 3 && (played(bars) ?: return plan) >= usual * 0.6) bars++
    if (bars !in 1..2 || played(bars)!! > usual * 0.25) return plan
    val swap = plan.triggerMs + before
    while (bars > 0 && swap + bars * bar + 2 * beat > outSongEndMs - LAST_BAR_ROOM_MS) bars--
    if (bars == 0) return plan
    val trigger = plan.triggerMs + Math.round(bars * bar)
    val overlap = minOf(plan.overlapMs, outSongEndMs - LAST_BAR_ROOM_MS - trigger)
    val part = (before / overlap).toFloat()
    return plan.copy(
      triggerMs = trigger, overlapMs = overlap, bassSwapAt = part, beatFraction = plan.beatFraction * plan.overlapMs / overlap,
      lineEndsAt = part, wholeToSwitch = true, reason = plan.reason + ", its last ${if (bars == 1) "bar" else "$bars bars"} played out",
    )
  }

  /**
   * A song left just before its very end plays to it: the analysis read its last word a second or two
   * early, and the closing words and the last hit went under the next song ("Via con me", left at
   * 183.9 s, its voice and its beat over together at 185.4 s: "it leaves early"). Where the music
   * stops for good within [TO_ITS_END_MS] of the switch, the switch is there. Only for two songs each
   * at its own tempo: a common beat keeps its bars.
   */
  internal fun toItsEnd(src: BlendSources, plan: AutomixPlanner.Plan): AutomixPlanner.Plan {
    if (!plan.underwater || !plan.pastEnd || plan.style == AutomixPlanner.Style.BEAT_MATCH || plan.crossmixBeats > 0) return plan
    val db = bandDb(src, 200.0, high = true)
    val switch = plan.triggerMs + plan.bassSwapAt.toDouble() * plan.overlapMs
    val at = Math.round((switch - src.outStartFrame * 1000.0 / src.rate) / 50).toInt()
    if (at < 80 || at >= db.size) return plan
    val usual = db.copyOfRange(maxOf(0, at - 160), at).also { it.sort() }.let { it[it.size / 2] }
    // It must be seen to stop: a second of near silence after it, or the end of the file.
    val last = db.indexOfLast { it > usual - 12 }
    if (last < at || src.outFrames * 1000L / src.rate - (last + 1) * 50L < 1_000 && (src.outStartFrame + src.outFrames) * 1000L / src.rate < switch + 2 * TO_ITS_END_MS) return plan
    val shift = (last + 1 - at) * 50L
    if (shift !in 250L..TO_ITS_END_MS) return plan
    return plan.copy(triggerMs = plan.triggerMs + shift, lineEndsAt = plan.bassSwapAt, wholeToSwitch = true, reason = plan.reason + ", moved %+.1f s to the song's very end".format(java.util.Locale.US, shift / 1000.0))
  }

  /** The outgoing song's level in dB per 50 ms, under or over [hz] (a second-order filter). */
  private fun bandDb(src: BlendSources, hz: Double, high: Boolean): DoubleArray {
    val block = src.rate / 20
    val w = 2 * Math.PI * hz / src.rate
    val alpha = kotlin.math.sin(w) / (2 * 0.7071)
    val a0 = 1 + alpha
    val b0 = (if (high) 1 + kotlin.math.cos(w) else 1 - kotlin.math.cos(w)) / 2 / a0
    val b1 = if (high) -2 * b0 else 2 * b0
    val a1 = -2 * kotlin.math.cos(w) / a0
    val a2 = (1 - alpha) / a0
    var z1 = 0.0
    var z2 = 0.0
    return DoubleArray(src.outFrames / block) { k ->
      var e = 0.0
      for (f in k * block until (k + 1) * block) {
        val x = (src.out[2 * f] + src.out[2 * f + 1]) * 0.5
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b0 * x - a2 * y
        e += y * y
      }
      10 * kotlin.math.log10(e / block + (if (high) 1e-9 else 1e-12))
    }
  }

  private fun renderOnce(
    src: BlendSources,
    plan: AutomixPlanner.Plan,
    tracker: BeatTracker?,
    outSongEndMs: Long,
    log: (String) -> Unit,
    shouldCancel: () -> Boolean = { false },
  ): RenderedBlend? {
    val rate = src.rate
    if (shouldCancel() || src.outFrames < rate * 2 || src.incFrames < rate * 2) return null
    val kT = (ms(plan.triggerMs, rate) - src.outStartFrame).toInt()
    if (kT < 0 || kT >= src.outFrames) return null
    val outMono = mono(src.out, rate)
    val incMono = mono(src.inc, rate)
    if (plan.style == AutomixPlanner.Style.BEAT_MATCH) {
      val (locked, why) = onSongGrids(src, plan, kT, tracker, outMono, incMono, outSongEndMs, log, shouldCancel)
      if (shouldCancel()) return null
      if (locked == null && plan.staged != null) return null.also { log("long mix: $why") }
      return locked ?: unsynced(src, plan, kT, outSongEndMs, why, shouldCancel, tracker, log)
    }
    bridged(src, plan, tracker, outMono, incMono, outSongEndMs, log, shouldCancel)?.let { return it }
    return asPlanned(src, plan, kT, "no common beat to keep: as planned, at its own tempo", shouldCancel)
  }

  // ---------------------------------------------------------------------------------------------

  /** A song's own grid ([AutomixPlanner.SongGrid]) as a line: how many of the beats heard are on it, and how far off. */
  internal class SongLine(val period: Double, val beatMs: Double, val anchors: Int, val on: Double, val heard: Int, val offMs: Double)

  /**
   * The line through the beats measured along the song that the beats heard in what is decoded fall
   * on best. Two of the points give a tempo far finer than any stretch of the song can; the third,
   * when it is on it as well, says the song keeps it all along.
   */
  internal fun songLine(g: AutomixPlanner.SongGrid, heard: DoubleArray): SongLine? {
    val points = g.beatsMs
    val lines = ArrayList<Pair<Double, Double>>()
    for (i in points.indices) for (j in i + 1 until points.size) {
      val n = ((points[j] - points[i]) / g.periodMs).roundToLong()
      if (n < 32) continue
      val p = (points[j] - points[i]) / n
      if (abs(p / g.periodMs - 1) <= MAX_SONG_TEMPO_OFF) lines += p to points[i]
    }
    points.forEach { lines += g.periodMs to it }
    fun off(t: Double, p: Double, at: Double) = (t - at) / p - ((t - at) / p).roundToLong()
    return lines.map { (p, at) ->
      val anchors = points.count { abs(off(it, p, at)) * p <= ON_SONG_MS }
      // Beats read twice as fast are on it at its half beats.
      val gap = if (heard.size > 1) median((1 until heard.size).map { heard[it] - heard[it - 1] }) else p
      val q = if (gap < 0.75 * p) p / 2 else p
      val offs = heard.map { off(it, q, at) * q }
      val near = offs.filter { abs(it) <= ON_SONG_MS }
      SongLine(p, at, anchors, if (heard.isEmpty()) 0.0 else near.size.toDouble() / heard.size, heard.size, if (near.isEmpty()) Double.NaN else centre(near))
    }.maxByOrNull { it.on + 0.1 * it.anchors }
  }

  /**
   * The grid to place a song on in the blend, by the beats [heard] there ([near]; in all that is
   * decoded, when those say nothing). [g]: its tempo from the whole song, its phase from the beats
   * heard, when most of them are on it. Where they are not (the song's line is off, or it changes
   * tempo), a line of their own at about its tempo ([hintMs]). With no beat to hear (an intro
   * without drums), as the song has it, when its start, middle and end are on one line. Null when
   * none holds.
   */
  private fun songGrid(g: AutomixPlanner.SongGrid?, hintMs: Double?, heard: DoubleArray, near: ClosedFloatingPointRange<Double>, who: String, log: (String) -> Unit): Grid? {
    val stretches = listOf(heard.filter { it in near }.toDoubleArray(), heard)
    for (b in stretches) {
      val l = g?.let { songLine(it, b) } ?: break
      val on = l.heard >= MIN_ON_SONG && l.on >= MIN_SONG_SHARE
      log("$who song's own beat: %.3f ms, %d of its points on it, %.0f%% of the %d beats heard, %+.1f ms off%s".format(
        l.period, l.anchors, l.on * 100, l.heard, l.offMs, if (on) "" else ": not on it"))
      if (on) return Grid(l.period, l.beatMs + l.offMs, share = l.on)
    }
    val hint = g?.periodMs ?: hintMs
    if (hint != null) for (b in stretches) {
      val f = (if (b.size < MIN_LINE_BEATS) null else fit(b)) ?: continue
      val off = octaves(f.period, hint).let { f.period * it / hint - 1 }
      val holds = f.count >= MIN_LINE_BEATS && f.rmsMs <= MAX_LINE_RMS_MS && abs(off) <= MAX_OFF_ANALYSIS
      log("$who song, the beats heard: ${f.count} of ${b.size} %.3f ms apart, off their line by %.1f ms, %+.2f %% from its tempo%s".format(
        f.period, f.rmsMs, off * 100, if (holds) "" else ": not taken"))
      if (holds) return Grid(f.period, f.atMs)
    }
    val l = g?.let { songLine(it, heard) }
    if (l != null && l.anchors >= 3 && !(l.heard >= MIN_ON_SONG && elsewhere(heard, l.period))) {
      log("$who song: as it keeps its beat elsewhere")
      return Grid(l.period, l.beatMs)
    }
    return null
  }

  /** Whether the beats heard agree on a phase of their own at [period] (or its half): off the song's line, that is another beat. */
  private fun elsewhere(heard: DoubleArray, period: Double): Boolean = listOf(period, period / 2).any { p ->
    val x = heard.sumOf { kotlin.math.cos(2 * Math.PI * it / p) }
    val y = heard.sumOf { kotlin.math.sin(2 * Math.PI * it / p) }
    sqrt(x * x + y * y) / heard.size >= SURE_AGREE
  }

  /**
   * The two songs laid on each other by their own beats ([songGrid]): by arithmetic, rendered once.
   * The outgoing one is brought to the next one's tempo, and the next one placed on its beats; the
   * beats heard around the blend, laid out as they will play, correct it by the last few ms, or say
   * that the two do not fall together. The render, or null and why.
   */
  private fun onSongGrids(
    src: BlendSources,
    plan: AutomixPlanner.Plan,
    kT: Int,
    tracker: BeatTracker?,
    outMono: FloatArray,
    incMono: FloatArray,
    outSongEndMs: Long,
    log: (String) -> Unit,
    shouldCancel: () -> Boolean,
  ): Pair<RenderedBlend?, String> {
    if (tracker == null) return null to "no beat tracker"
    val rate = src.rate
    fun heard(m: FloatArray, startFrame: Long) = (startFrame * 1000.0 / rate).let { s -> beats(tracker, m, s, s + 100, s + m.size * 1000.0 / ANALYSIS_RATE - 50, shouldCancel) }
    val planned = (plan.overlapMs * plan.beatFraction).toDouble().takeIf { it in 250.0..1_500.0 }
    val outBeats = heard(outMono, src.outStartFrame)
    val gOut = songGrid(plan.outGrid, planned, outBeats, plan.triggerMs - AROUND_MS..plan.triggerMs + plan.overlapMs + AROUND_MS, "outgoing", log) ?: return null to "no clear beat in the outgoing song"
    if (shouldCancel()) return null to "cancelled"
    val incBeats = heard(incMono, src.incStartFrame)
    val gIn = songGrid(plan.inGrid, planned?.let { it * plan.incomingSpeed }, incBeats, plan.incomingStartMs - AROUND_MS..plan.incomingStartMs + plan.overlapMs + AROUND_MS, "next", log) ?: return null to "no clear beat in the next song"
    if (shouldCancel()) return null to "cancelled"

    // Counted as the blend is; the next song by the outgoing one's beat (every second beat of it, from
    // the first of a bar, or two to one).
    val pOut = gOut.period * octaves(gOut.period, planned ?: gOut.period)
    val pIn = gIn.period * listOf(0.25, 0.5, 1.0, 2.0, 4.0).minByOrNull { abs(ln(gIn.period * it / pOut)) }!!
    val r = pOut / pIn
    val most = maxStretch(plan)
    // (Measured here a little finer than planned: a hair over is the same tempo change.)
    if (abs(r - 1) > most + 0.0015) return null to "tempos %.1f %% apart (over %.1f %%%s)".format(abs(r - 1) * 100, most * 100, if (most < MAX_STRETCH) ", a voice played faster" else "")
    var beats = ((plan.overlapMs / pOut).roundToInt() / 4 * 4).coerceAtLeast(8)
    fun fits(n: Int) = plan.triggerMs + n * pIn + HANDOVER_SLACK_MS <= outSongEndMs
    if (plan.staged != null && (abs(plan.overlapMs / pOut - beats) > 0.5 || !fits(beats))) return null to "no room for the long mix"
    while (beats > 8 && !fits(beats)) beats = (beats / 2) / 4 * 4
    if (!fits(beats)) return null to "no room for the blend before the outgoing song ends"
    val lFrames = (beats * pIn * rate / 1000).roundToInt()
    val sFrame = ms(plan.incomingStartMs, rate)
    if (sFrame - src.incStartFrame + lFrames + rate > src.incFrames) return null to "the next song's decode is too short"

    val kTMs = kT * 1000.0 / rate
    val lMs = lFrames * 1000.0 / rate
    val tMs = (src.outStartFrame + kT) * 1000.0 / rate
    val sMs = sFrame * 1000.0 / rate
    // The next song's beat nearest its start put on the outgoing song's nearest one (less than half a beat away).
    val c = gIn.beatMs + ((sMs - gIn.beatMs) / pIn).roundToInt() * pIn
    val at = tMs + (c - sMs) * r
    val b = gOut.beatMs + ((at - gOut.beatMs) / pOut).roundToInt() * pOut
    var laterMs = (b - at) / r
    // The lines hold over the songs; right here either may play a little before or behind its own.
    val near = (kTMs - 8 * pIn)..(kTMs + lMs + 8 * pIn)
    // (The beats before the blend too as if already at its tempo: what counts is how they fall in it.)
    val o = outBeats.map { kTMs + (it - tMs) / r }.filter { it in near }
    val i = incBeats.map { kTMs + it - sMs + laterMs }.filter { it in near }
    var late = beatsApart(o, i)
    if (late.size >= MIN_PAIRED) {
      val by = centre(late)
      val spread = median(late.map { abs(it - by) })
      log("the beats heard around the blend: ${late.size} pairs, the next song %+.1f ms late, spread %.1f ms".format(by, spread))
      // The tracker puts a song's beats up to 15 ms off its kicks, each song its own way, and by
      // another amount as soon as it is played faster: the attacks themselves say the last few ms.
      val hit = if (abs(by) > MAX_PAIR_OFF_MS) null else {
        val beatsIn = (-8..beats + 8).map { c + it * pIn }
        attacksApart(outMono, src.outStartFrame * 1000.0 / rate, beatsIn.map { tMs + (it - sMs + laterMs - by) * r }, incMono, src.incStartFrame * 1000.0 / rate, beatsIn)
      }
      if (hit != null) log("their attacks around the blend: the next song %+.1f ms later still, alike %.2f".format(hit.first, hit.second))
      val sure = hit != null && hit.second >= MIN_ATTACK_LIKENESS && abs(hit.first) <= MAX_ATTACK_MS
      val scattered = spread > (if (sure && hit!!.second >= SURE_ATTACK_LIKENESS && abs(r - 1) <= RECORD_STRETCH) MAX_SURE_SPREAD_MS else MAX_PAIR_SPREAD_MS) || abs(by) > MAX_PAIR_OFF_MS
      // Both songs on their own lines there: what is scattered is the tracker's reading of single
      // beats (a syncopated snare), not the songs, which keep one line from start to end (3 ms in
      // the median over 108 of them). They are laid on each other by the lines alone.
      val lined = scattered && minOf(gOut.share, gIn.share) >= MIN_SONG_SHARE
      if (lined) log("the beats heard are scattered: laid on the songs' own lines")
      if (scattered && !lined) return null to "the beats heard there do not fall together (%+.0f ms, spread %.0f)".format(by, spread)
      if (!lined) laterMs -= by + if (sure) hit!!.first else 0.0
      late = late.map { it - by }
    }
    // The tempo change is not a jump at the trigger: the outgoing song rides to the next one's tempo
    // over the 16 beats before it, the way a DJ moves the pitch fader ("the passage is too quick").
    val rampIn = if (abs(r - 1) < 0.003) 0 else minOf((RAMP_BEATS * pOut * rate / 1000).toInt(), kT - (MATCH_ROOM_MS * rate / 1000).toInt()).coerceAtLeast(0)
    val began = System.nanoTime()
    val kept = if (abs(r - 1) > RECORD_STRETCH && (plan.sung || plan.underwater)) pitchKept(src, kT, r, lFrames + 3 * rate, rampIn, gOut.beatMs - src.outStartFrame * 1000.0 / rate, pOut) else null
    if (kept != null) log("pitch kept in ${(System.nanoTime() - began) / 1_000_000} ms: ${kept.joins.size} joins, alike %.2f (the worst tenth %.2f)".format(percentile(kept.joins.map { it.toDouble() }, 0.5), percentile(kept.joins.map { it.toDouble() }, 0.1)))
    val (tl, rampOut) = if (kept != null) kept.tl to kept.rampOut else rampedTimeline(src, kT, r, lFrames + 3 * rate, rampIn)
    val curves = { p: Float -> AutomixPlanner.mixAt(plan, p) }
    val echoFrames =
      if (plan.flavour == AutomixPlanner.Flavour.ECHO_FADE || plan.fx == AutomixPlanner.Fx.ECHO || plan.staged != null) (pIn * rate / 1000 / 2).toInt() else 0
    val report = "synced on the songs' own beats: outgoing x%.4f, next song x1.0000, moved %+.1f ms; $beats beats".format(r, laterMs) +
      "; fx ${plan.fx.name.lowercase()}" + (plan.crossmix?.let { "; style ${it.label}" } ?: "") + (if (rampIn > 0) "; tempo ridden over the $RAMP_BEATS beats before" else "") + (if (kept != null) ", the pitch kept" else "")
    val incOffset = (kT - sFrame + laterMs * rate / 1000).roundToLong()
    return mix(src, plan, tl, kT, lFrames, incOffset, curves, echoFrames, synced = true, stretch = r, residuals = late.toDoubleArray(), beatMs = pIn, report = report, rawEnd = kT - rampOut, outStart = src.outStartFrame + rampOut - rampIn, shouldCancel = shouldCancel) to report
  }

  /** How much later (ms) each beat of the next song ([inc]) falls than the outgoing one's ([out]); the song counted slower is the one paired beat by beat. */
  private fun beatsApart(out: List<Double>, inc: List<Double>): List<Double> {
    if (out.size < 2 || inc.size < 2) return emptyList()
    fun nearest(x: Double, l: List<Double>) = l.minByOrNull { abs(it - x) }!! - x
    val from = maxOf(out.first(), inc.first()) - 100
    val to = minOf(out.last(), inc.last()) + 100
    val o = out.filter { it in from..to }
    val i = inc.filter { it in from..to }
    return if (o.isEmpty() || i.isEmpty()) emptyList() else if (i.size <= o.size) i.map { -nearest(it, out) } else o.map { nearest(it, inc) }
  }

  /**
   * How much later (ms) the attacks of the next song fall than the outgoing one's, and how alike
   * the two are there (0..1): the rises of the kick band and of the clicks above it, laid over each
   * other beat by beat ([outAt], [incAt]: the same beats, in each song's own ms). Null without
   * enough of them, or when the two bands do not agree and neither is clear.
   */
  internal fun attacksApart(out: FloatArray, outStartMs: Double, outAt: List<Double>, inc: FloatArray, incStartMs: Double, incAt: List<Double>): Pair<Double, Double>? {
    val reach = ATTACK_REACH_MS + ATTACK_LAG_MS
    val both = outAt.indices.filter {
      outAt[it] - reach - 1 >= outStartMs && outAt[it] + reach + 1 <= outStartMs + out.size * 1000.0 / ANALYSIS_RATE &&
        incAt[it] - reach - 1 >= incStartMs && incAt[it] + reach + 1 <= incStartMs + inc.size * 1000.0 / ANALYSIS_RATE
    }
    if (both.size < MIN_LINE_BEATS) return null
    val half = (reach / HOP_MS).toInt()
    /** The mean rise around the beats [at], softened (2.5 ms), about zero and of length one over the middle. */
    fun folded(x: FloatArray, startMs: Double, at: List<Double>, high: Boolean): DoubleArray? {
      val from = at.first() - reach
      val rise = kickRise(x, ANALYSIS_RATE, startMs, from, at.last() - at.first() + 2 * reach, if (high) CLICK_HZ else 150.0, high, ATTACK_FLOOR) ?: return null
      val sum = DoubleArray(2 * half)
      for (b in at) {
        val first = ((b - from) / HOP_MS).roundToInt() - half
        for (k in sum.indices) if (first + k in rise.indices) sum[k] += rise[first + k]
      }
      val soft = DoubleArray(sum.size) { k ->
        var s = 0.0
        var w = 0.0
        for (d in -12..12) if (k + d in sum.indices) kotlin.math.exp(-d * d / 50.0).let { s += it * sum[k + d]; w += it }
        s / w
      }
      val mean = soft.average()
      val size = sqrt(soft.sumOf { (it - mean) * (it - mean) }).takeIf { it > 1e-9 } ?: return null
      return DoubleArray(soft.size) { (soft[it] - mean) / size }
    }
    val lags = (ATTACK_LAG_MS / HOP_MS).toInt()
    val bands = listOf(false, true).map { high ->
      val a = folded(out, outStartMs, both.map { outAt[it] }, high) ?: return null
      val b = folded(inc, incStartMs, both.map { incAt[it] }, high) ?: return null
      DoubleArray(2 * lags + 1) { l -> (lags until a.size - lags).sumOf { k -> a[k] * b[k + l - lags] } }
    }
    // The kicks and the clicks together; where they do not say the same (a bass line over the kick),
    // the one that is clear, or nothing is known.
    val (kicks, clicks) = bands.map { c -> c.indices.maxByOrNull { c[it] }!! }
    val alike = if (abs(kicks - clicks) * HOP_MS <= ATTACK_AGREE_MS) DoubleArray(2 * lags + 1) { (bands[0][it] + bands[1][it]) / 2 }
    else bands.maxByOrNull { it.max() }!!.takeIf { it.max() >= MIN_ONE_BAND_LIKENESS } ?: return null
    val top = alike.indices.maxByOrNull { alike[it] }!!
    val bend = if (top in 1 until alike.size - 1) alike[top - 1] - 2 * alike[top] + alike[top + 1] else 0.0
    val between = if (bend < 0) 0.5 * (alike[top - 1] - alike[top + 1]) / bend else 0.0
    return (top - lags + between) * HOP_MS to alike[top]
  }

  /** What [period] is multiplied by (half, one, two) to come closest to [to]. */
  private fun octaves(period: Double, to: Double): Double = listOf(0.5, 1.0, 2.0).minByOrNull { abs(ln(period * it / to)) }!!

  /** A steady beat: its period and one of its beats (song ms). */
  private class Grid(val period: Double, val beatMs: Double, /** The share of them that are. */ val share: Double = 0.0)

  /**
   * The rises of [x]'s kick band (two-pole low pass at 150 Hz, energy over ~2 ms, its log), or of
   * what is above [lowPassHz] when [high], from
   * song time [fromMs] for [lenMs], on a [HOP_MS] grid; the filters run 100 ms ahead to settle.
   */
  private fun kickRise(x: FloatArray, sr: Int, startMs: Double, fromMs: Double, lenMs: Double, lowPassHz: Double = 150.0, high: Boolean = false, floor: Double = 0.0): DoubleArray? {
    val first = ((fromMs - startMs) * sr / 1000).toInt()
    val perHop = HOP_MS * sr / 1000
    val hops = (lenMs / HOP_MS).toInt()
    val last = first + (hops * perHop).toInt() + 1
    if (first < 0 || last > x.size || hops < 200) return null
    val warmFrom = maxOf(0, first - sr / 10)
    val w = 2 * Math.PI * minOf(lowPassHz, sr * 0.45) / sr
    val cw = kotlin.math.cos(w)
    val alpha = kotlin.math.sin(w) / (2 * 0.7071067811865476)
    val a0 = 1 + alpha
    val b0 = (if (high) 1 + cw else 1 - cw) / 2 / a0
    val b1 = (if (high) -(1 + cw) else 1 - cw) / a0
    val a1 = -2 * cw / a0
    val a2 = (1 - alpha) / a0
    val smooth = 1 - kotlin.math.exp(-1.0 / (0.002 * sr))
    val env = DoubleArray(last - warmFrom)
    var z1 = 0.0
    var z2 = 0.0
    var e = 0.0
    for (i in warmFrom until last) {
      val v = x[i].toDouble()
      val y = b0 * v + z1
      z1 = b1 * v - a1 * y + z2
      z2 = b0 * v - a2 * y
      e += (y * y - e) * smooth
      env[i - warmFrom] = e
    }
    fun at(k: Int) = env[first + (k * perHop).toInt() - warmFrom]
    // What is under the loud attacks by more than [floor] does not count: a tick just before a kick is not the kick.
    val under = 1e-10 + if (floor > 0) floor * DoubleArray(hops) { at(it) }.also { it.sort() }[hops * 98 / 100] else 0.0
    val out = DoubleArray(hops)
    var prev = Double.NaN
    for (k in 0 until hops) {
      val v = kotlin.math.ln(at(k) + under)
      out[k] = if (prev.isNaN()) 0.0 else maxOf(0.0, v - prev)
      prev = v
    }
    return out
  }

  /**
   * [outgoingTimeline] with the tempo ridden from 1 to [r] over the [rampIn] song frames before the
   * trigger, which still lands on buffer frame [kT]. Returns the buffer and the ride's length in it;
   * the untouched part before is moved by the difference (its first frames, when the ride is shorter
   * than the song frames it read, are silence: the player is matched later on).
   */
  internal fun rampedTimeline(src: BlendSources, kT: Int, r: Double, after: Int, rampIn: Int): Pair<FloatArray, Int> {
    if (rampIn <= 0 || abs(r - 1) < 1e-9) return outgoingTimeline(src, kT, r, after) to 0
    // The speed grows evenly with the song frames read, 1 to r: that makes the position read an
    // exponential of the output frame, r at the trigger, and the ride this long in the output.
    val g = (r - 1) / rampIn
    val from = kT - rampIn
    val rampOut = (ln(r) / g).roundToInt()
    val shift = rampOut - rampIn
    val tl = FloatArray((kT + after) * 2)
    val rideStart = kT - rampOut
    for (j in 0 until rideStart) {
      val sIdx = j + shift
      if (sIdx < 0 || sIdx >= src.outFrames) continue
      tl[j * 2] = src.out[sIdx * 2]
      tl[j * 2 + 1] = src.out[sIdx * 2 + 1]
    }
    for (j in rideStart until kT) Varispeed.frame(src.out, from + (r * kotlin.math.exp(g * (j - kT)) - 1) / g, tl, j)
    for (j in kT until kT + after) Varispeed.frame(src.out, kT + (j - kT) * r, tl, j)
    return tl to rampOut
  }

  private class Kept(val tl: FloatArray, val rampOut: Int, val joins: List<Float>)

  /**
   * [rampedTimeline] with the pitch kept: every beat where the ride puts it, the song between them as
   * it is ([BeatStretch]). Past a third of a semitone a voice played like a record is heard to change.
   * [beatMs], [periodMs]: its beats, from the first frame decoded.
   */
  private fun pitchKept(src: BlendSources, kT: Int, r: Double, after: Int, rampIn: Int, beatMs: Double, periodMs: Double): Kept {
    val rate = src.rate
    val start = kT - rampIn
    val g = if (rampIn > 0) (r - 1) / rampIn else 0.0
    fun played(s: Double): Double = if (s >= kT || rampIn <= 0) kT + (s - kT) / r else kT + ln((1 + g * (s - start)) / r) / g
    var step = periodMs * rate / 1000
    while (step > rate * 0.45) step /= 2
    val from = ArrayList<Long>().apply { add(start.toLong()) }
    val pre = rate * BRIDGE_PRE_MS / 1000
    var n = kotlin.math.ceil((start + pre - beatMs * rate / 1000) / step)
    while (true) {
      val s = beatMs * rate / 1000 + n++ * step - pre
      if (s - from.last() < step / 2) continue
      from += s.roundToLong()
      if (played(s) > kT + after) break
    }
    val to = LongArray(from.size) { played(from[it].toDouble()).roundToLong() }
    val made = BeatStretch.render(src.out, rate, from.toLongArray(), to)
    val rampOut = kT - to[0].toInt()
    val shift = rampOut - rampIn
    val tl = FloatArray((kT + after) * 2)
    for (j in maxOf(0, -shift) until to[0].toInt()) {
      if (j + shift >= src.outFrames) break
      tl[j * 2] = src.out[(j + shift) * 2]
      tl[j * 2 + 1] = src.out[(j + shift) * 2 + 1]
    }
    System.arraycopy(made.pcm, 0, tl, to[0].toInt() * 2, minOf(made.pcm.size, tl.size - to[0].toInt() * 2))
    return Kept(tl, rampOut, made.likeness)
  }

  /** The outgoing song on the output's timeline: untouched to the trigger, then at [r]. */
  private fun outgoingTimeline(src: BlendSources, kT: Int, r: Double, after: Int): FloatArray {
    val total = kT + after
    val tl = FloatArray(total * 2)
    System.arraycopy(src.out, 0, tl, 0, minOf(kT, src.outFrames) * 2)
    if (abs(r - 1) < 1e-9) {
      val n = minOf(after, src.outFrames - kT)
      if (n > 0) System.arraycopy(src.out, kT * 2, tl, kT * 2, n * 2)
      return tl
    }
    for (j in kT until total) Varispeed.frame(src.out, kT + (j - kT) * r, tl, j)
    return tl
  }

  /**
   * A transition whose beats could not be locked: the hand-over planned for the pair in that case
   * ([AutomixPlanner.Plan.instead]), or this one gone under water where it is, each song at its own
   * tempo. A style the listener chose keeps its curves.
   */
  private fun unsynced(src: BlendSources, plan: AutomixPlanner.Plan, kT: Int, outSongEndMs: Long, why: String, shouldCancel: () -> Boolean = { false }, tracker: BeatTracker? = null, log: (String) -> Unit = {}): RenderedBlend? {
    if (shouldCancel()) return null
    if (plan.flavour != AutomixPlanner.Flavour.NONE) return asPlanned(src, plan.copy(incomingSpeed = 1f), kT, "$why: fade at their own tempos", shouldCancel)
    plan.instead?.let { other -> handedOver(src, other, outSongEndMs, why, shouldCancel, tracker, log)?.let { return it } }
    val under = apart(plan)
    val p = toItsEnd(src, under)
    return asPlanned(src, p, (ms(p.triggerMs, src.rate) - src.outStartFrame).toInt(), "$why: underwater at their own tempos" + if (p.triggerMs > under.triggerMs) ", the outgoing song played to its end" else "", shouldCancel)
  }

  /** The hand-over planned for the pair in case ([AutomixPlanner.Plan.instead]). */
  private fun handedOver(src: BlendSources, other: AutomixPlanner.Plan, outSongEndMs: Long, why: String, shouldCancel: () -> Boolean, tracker: BeatTracker?, log: (String) -> Unit): RenderedBlend? {
    val end = if (other.pastEnd) maxOf(outSongEndMs, other.triggerMs + 2 * other.overlapMs + 2 * HANDOVER_SLACK_MS) else outSongEndMs
    val p = toItsEnd(src, afterTheLastBar(src, onTheReturn(src, other, end), end))
    val kT = (ms(p.triggerMs, src.rate) - src.outStartFrame).toInt()
    if (kT < 0 || kT >= src.outFrames) return null
    if (p.bridge && tracker != null) bridged(src, p, tracker, mono(src.out, src.rate), mono(src.inc, src.rate), end, log, shouldCancel)?.let { return it }
    return asPlanned(src, p, kT, "$why: handed over at their own tempos", shouldCancel)
  }

  /** [plan] as an underwater hand-over with nothing stretched: the next song still reaches its cue at the switch. */
  private fun apart(plan: AutomixPlanner.Plan): AutomixPlanner.Plan {
    val cue = plan.bassSwapAt
    // The outgoing song has two beats at least to fade over after the switch.
    val beatMs = plan.overlapMs * plan.beatFraction
    val before = cue * plan.overlapMs
    val len = before + maxOf(plan.overlapMs - before, 2 * beatMs)
    return plan.copy(
      style = AutomixPlanner.Style.SMOOTH,
      underwater = true,
      fx = AutomixPlanner.Fx.NONE,
      incomingSpeed = 1f,
      overlapMs = len.roundToLong(),
      beatFraction = beatMs / len,
      bassSwapAt = before / len,
      // Meant to be in time and not: the outgoing kick would run free under the next song's beat.
      clashes = plan.clashes || plan.style == AutomixPlanner.Style.BEAT_MATCH,
      heardFrom = if (plan.style == AutomixPlanner.Style.BEAT_MATCH) (maxOf(0f, before - 4 * beatMs) / len) else plan.heardFrom * plan.overlapMs / len,
      lineEndsAt = plan.lineEndsAt * plan.overlapMs / len,
      incomingStartMs = (plan.incomingStartMs + before * plan.incomingSpeed - before).roundToLong(),
    )
  }

  /**
   * Two songs summed pass full scale, and the output's own limiter is a soft clip sample by sample
   * (a waveshaper: "saturated sound, poor quality" in loud blends). Here, ahead of time, the blend
   * [from, to) is brought under [LIMIT_CEILING] by its gain instead: lowered over 5 ms before each
   * peak, released over 150 ms (into the frames after the blend too), the waveform untouched.
   */
  internal fun limit(pcm: FloatArray, from: Int, to: Int, rate: Int) {
    val frames = pcm.size / 2
    val end = minOf(to, frames)
    if (end <= from) return
    val att = (rate * 0.005).toInt().coerceAtLeast(1)
    val rel = 1f / (rate * 0.15f)
    val stop = minOf(frames, end + (rate * 0.3).toInt())
    val need = FloatArray(stop - from) { i ->
      val k = from + i
      if (k >= end) 1f
      else {
        val peak = maxOf(abs(pcm[k * 2]), abs(pcm[k * 2 + 1]))
        if (peak > LIMIT_CEILING) LIMIT_CEILING / peak else 1f
      }
    }
    if (need.all { it >= 1f }) return
    // Backwards: the gain is down before each peak, on a straight ramp of [att] frames.
    var next = 1f
    for (i in need.indices.reversed()) {
      next = minOf(need[i], next + 1f / att)
      need[i] = next
    }
    // Forwards: released slowly after it.
    var cur = 1f
    for (i in need.indices) {
      cur = minOf(need[i], cur + rel)
      val k = from + i
      pcm[k * 2] *= cur
      pcm[k * 2 + 1] *= cur
    }
  }

  /** The voice ranges (song ms, 200 ms or longer) of a decoded piece. */
  private fun voiceRanges(
    det: echo.music.iad1tya.playback.audio.VocalDetector,
    pcm: FloatArray,
    frames: Int,
    startFrame: Long,
    rate: Int,
    shouldCancel: () -> Boolean = { false },
  ): List<LongRange> {
    if (frames <= 0 || shouldCancel()) return emptyList()
    val mono = FloatArray(frames) { (pcm[it * 2] + pcm[it * 2 + 1]) / 2 }
    val off = startFrame * 1000 / rate
    return runCatching { det.vocals(MonoPcm(mono, rate), shouldCancel) }.getOrDefault(emptyList())
      .filter { it.last - it.first >= 200 }
      // Silero's probability crosses 0.5 a little after a word starts over a beat, and stays over it
      // a little after the last one ends: onsets back 120 ms, ends back 150 ms.
      .map { (it.first + off - ONSET_LAG_MS)..(it.last + off - END_LAG_MS) }
  }

  /**
   * A beat roll on [tl] (the outgoing song, frame = song frame) into frame [land], [b] frames a
   * beat: the beat two before the landing repeated half a beat at a time, then a quarter, then an
   * eighth, each repeat faded in and out over 2 ms so no join clicks.
   */
  internal fun roll(tl: FloatArray, land: Int, b: Int) {
    val from = land - 2 * b
    if (from < 0 || land * 2 > tl.size) return
    val src = tl.copyOfRange(from * 2, from * 2 + b * 2)
    val edge = 96
    var at = from
    for ((len, count) in listOf(b / 2 to 2, b / 4 to 2, b / 8 to 4)) {
      for (r in 0 until count) {
        for (i in 0 until len) {
          if (at + i >= land) break
          val w = minOf(1f, (i + 1).toFloat() / edge, (len - i).toFloat() / edge)
          tl[(at + i) * 2] = src[i * 2] * w
          tl[(at + i) * 2 + 1] = src[i * 2 + 1] * w
        }
        at += len
      }
    }
    // Rounding leaves a few frames before the landing: silence, under the echo.
    while (at < land) {
      tl[at * 2] = 0f
      tl[at * 2 + 1] = 0f
      at++
    }
  }

  /**
   * Out of time, the outgoing song's echoes ring in its own tempo: a beat of it, in frames. A beat
   * repeated every beat of a faster next song was heard as the song speeding up ("Ferrari" into
   * "Get Back", 480 ms of it every 423).
   */
  private fun ownBeat(plan: AutomixPlanner.Plan, rate: Int): Int {
    val own = plan.overlapMs * plan.beatFraction.toDouble()
    return ((if (own > 700) own / 2 else own) * rate / 1000).roundToInt()
  }

  /**
   * Two beats out of time: an opening without drums may be long under the outgoing song, but not one
   * with a rhythm of its own (a riff, hats). The analysis only knows where the drums are; what is
   * heard is measured here. Such an opening is only the pickup the switch comes on.
   */
  private fun hushed(src: BlendSources, plan: AutomixPlanner.Plan): AutomixPlanner.Plan {
    if (!plan.underwater) return plan
    val switchMs = plan.bassSwapAt * plan.overlapMs
    val fromMs = plan.heardFrom * plan.overlapMs
    if (!plan.clashes) {
      // Tempos the analysis was not sure of, but two rhythms where the songs change: out of time all the same.
      fun rhythm(x: FloatArray, startFrame: Long, songMs: Float) = hits(x, (ms(songMs.toLong(), src.rate) - startFrame).toInt(), src.rate) > RHYTHM_DB
      val both = (0..3).count { rhythm(src.inc, src.incStartFrame, plan.incomingStartMs + switchMs + it * 500f) } >= 2 &&
        (1..4).count { rhythm(src.out, src.outStartFrame, plan.triggerMs + switchMs - it * 500f) } >= 2
      return if (both) hushed(src, plan.copy(clashes = true)) else plan
    }
    if (switchMs - fromMs <= LOOSE_MS + 500) return plan
    var together = 0
    var t = fromMs
    while (t < switchMs) {
      fun rhythm(x: FloatArray, startFrame: Long, songMs: Float) = hits(x, (ms(songMs.toLong(), src.rate) - startFrame).toInt(), src.rate) > RHYTHM_DB
      if (rhythm(src.inc, src.incStartFrame, plan.incomingStartMs + t) && rhythm(src.out, src.outStartFrame, plan.triggerMs + t)) together += 500
      t += 500
    }
    return if (together <= LOOSE_MS) plan else plan.copy(heardFrom = (switchMs - LOOSE_MS) / plan.overlapMs)
  }

  /** What announces the switch on the outgoing song alone: [from], and [closeFrom] its filter (not over its last words). */
  private class Approach(val from: Int, val closeFrom: Int) {
    fun at(k: Int, switch: Int, beat: Float, mix: AutomixPlanner.Mix): AutomixPlanner.Mix {
      fun along(a: Float, b: Float) = smoothstep(ramp(k.toFloat(), a, maxOf(b, a + beat / 2)))
      return mix.copy(
        outLowPass = maxOf(mix.outLowPass, 0.6f * along(closeFrom.toFloat(), switch - beat)),
        outBassCut = maxOf(mix.outBassCut, along(maxOf(closeFrom.toFloat(), switch - 3 * beat), switch - beat)),
        outEcho = if (AutomixPlanner.specialEffects && k >= switch - beat && k < switch) 0.5f else mix.outEcho,
      )
    }
  }

  private fun approach(tl: FloatArray, kT: Int, switch: Int, beat: Float, rate: Int, shouldCancel: () -> Boolean): Approach? {
    val from = (switch - 8 * beat).toInt()
    if (from > kT - beat / 2 || from < 4 * rate) return null
    val det = voices() ?: return Approach((switch - 2 * beat).toInt(), (switch - 2 * beat).toInt())
    val piece = tl.copyOfRange(minOf(tl.size, from * 2), minOf(tl.size, switch * 2))
    val sung = voiceRanges(det, piece, piece.size / 2, 0, rate, shouldCancel).filter { it.last - it.first >= 400 }.maxOfOrNull { it.last } ?: 0L
    val closeFrom = minOf(from + ms(sung, rate).toInt(), (switch - 1.5f * beat).toInt())
    return Approach(minOf(closeFrom, (switch - beat).toInt()), closeFrom)
  }

  /**
   * How much weaker the next song is on its own right after the switch than the outgoing one before it:
   * 0 up to [BARE_FROM_DB], 1 from [BARE_FULL_DB] on. A club track left for a voice over nearly nothing
   * fell 12 dB on a beat; as a DJ does, its last beat then rings on over the opening.
   */
  private fun bareness(src: BlendSources, tl: FloatArray, switch: Int, incOffset: Long): Float {
    val was = meanSquare(tl, switch - 4 * src.rate, switch)
    val from = switch - incOffset - src.incStartFrame
    if (from < 0 || from + src.rate > src.incFrames || was <= 0.0) return 0f
    // Its quietest second there: a song that starts on a word and then holds its breath leaves a hole too.
    val will = (0..4).minOf { meanSquare(src.inc, from.toInt() + it * src.rate / 2, from.toInt() + it * src.rate / 2 + src.rate) } * src.incLevel * src.incLevel
    val gap = 10 * kotlin.math.log10(was / maxOf(will, 1e-9))
    return ((gap - BARE_FROM_DB) / (BARE_FULL_DB - BARE_FROM_DB)).toFloat().coerceIn(0f, 1f)
  }

  /** How far the hits of [x] (stereo) stand over what is between them, in dB over 1.5 kHz, in the two seconds around [at]. */
  private fun hits(x: FloatArray, at: Int, rate: Int): Float {
    val a = maxOf(0, at - rate / 2)
    val b = minOf(x.size / 2, at + rate * 3 / 2)
    val hop = rate / 100
    val n = (b - a) / hop
    if (n < 100) return 0f
    val c = 1 - kotlin.math.exp(-2 * Math.PI * 1_500 / rate)
    var y1 = 0.0
    var y2 = 0.0
    val e = FloatArray(n) { j ->
      var p = 0.0
      for (i in a + j * hop until a + (j + 1) * hop) {
        val s = (x[i * 2] + x[i * 2 + 1]) / 2.0
        y1 += (s - y1) * c
        val h = s - y1
        y2 += (h - y2) * c
        p += (h - y2) * (h - y2)
      }
      (10 * kotlin.math.log10(p / hop + 1e-8)).toFloat()
    }
    e.sort()
    return e[(n * 0.93).toInt()] - e[(n * 0.4).toInt()]
  }

  /**
   * Two beats at different tempos, taken from one to the other the way a DJ does: the outgoing song
   * played whole up to the switch, then a bar of it without voice goes round, ridden
   * to the next song's tempo ([BeatStretch]: no change of pitch) and held there for a bar or two, the
   * next song's opening coming up in time with it; and that one takes over on its first beat. It is
   * put after the song's last bar, never in place of one. Null (the hand-over as planned) where any
   * of what it stands on is missing: a clear beat in both, a bar to loop, drums where the next song
   * comes in.
   */
  private fun bridged(
    src: BlendSources, asked: AutomixPlanner.Plan, tracker: BeatTracker?, outMono: FloatArray, incMono: FloatArray,
    outSongEndMs: Long, log: (String) -> Unit, shouldCancel: () -> Boolean,
  ): RenderedBlend? {
    if (!asked.bridge || !asked.underwater || tracker == null) return null
    val plan = hushed(src, asked)
    fun no(why: String): RenderedBlend? = null.also { log("no loop bridge: $why") }
    val rate = src.rate
    val outStart = src.outStartFrame * 1000.0 / rate
    val incStart = src.incStartFrame * 1000.0 / rate
    val before = plan.bassSwapAt.toDouble() * plan.overlapMs
    val switch = plan.triggerMs + before
    val landing = plan.incomingStartMs + before
    if (hits(src.inc, (ms(landing.toLong() + 500, rate) - src.incStartFrame).toInt(), rate) <= RHYTHM_DB) return no("no drums where the next song comes in")
    val det = voices() ?: return no("no voice detector")
    val outBeats = beats(tracker, outMono, outStart, maxOf(outStart + 100, switch - 14_000), minOf(outStart + outMono.size * 1000.0 / ANALYSIS_RATE - 50, switch + 4_000), shouldCancel)
    val gOut = songGrid(plan.outGrid, null, outBeats, switch - 10_000..switch + 1_000, "outgoing", log) ?: return no("no clear beat in the outgoing song")
    // The loop is cut a hair before a beat: off it, the cut falls inside a hit.
    if (shouldCancel()) return null
    val incBeats = beats(tracker, incMono, incStart, maxOf(incStart + 100, landing - 5_000), landing + 13_000, shouldCancel)
    val gIn = songGrid(plan.inGrid, null, incBeats, landing - 1_000..landing + 13_000, "next", log) ?: return no("no clear beat in the next song")
    if (shouldCancel()) return null
    val pOut = gOut.period.let { if (it > 700) it / 2 else if (it < 330) it * 2 else it }
    val pIn = gIn.period * listOf(0.25, 0.5, 1.0, 2.0, 4.0).minByOrNull { abs(ln(gIn.period * it / pOut)) }!!
    val faster = pOut / pIn
    if (abs(ln(faster)) > ln(BRIDGE_MOST) + 0.01) return no("tempos %.0f %% apart".format(abs(faster - 1) * 100))
    val edge = gOut.beatMs + ((switch - gOut.beatMs) / pOut).roundToInt() * pOut
    val land = gIn.beatMs + ((landing - gIn.beatMs) / pIn).roundToInt() * pIn

    // Up to there the outgoing song is whole: from the first beat after its last word, within a bar.
    val vFrom = maxOf(0, ((edge - 28 * pOut - outStart) * rate / 1000).toInt())
    val vTo = minOf(src.outFrames, ((edge + 8 * pOut - outStart) * rate / 1000).toInt())
    val sung = voiceRanges(det, src.out.copyOfRange(vFrom * 2, vTo * 2), vTo - vFrom, src.outStartFrame + vFrom, rate, shouldCancel)
    if (shouldCancel()) return null
    val late = (0..4).firstOrNull { n -> (edge + n * pOut).let { b -> sung.none { it.first < b && it.last > b + 60 } } } ?: return no("the voice goes on past the switch")

    // The bar that goes round: the nearest without a word, with the song's beat and about its level.
    fun frame(songMs: Double) = ((songMs - outStart) * rate / 1000).roundToInt()
    val pre = (rate * BRIDGE_PRE_MS / 1000).toInt()
    val usual = meanSquare(src.out, frame(edge - 16 * pOut), frame(edge))
    fun loops(at: Int, len: Int): Boolean {
      val a = edge + at * pOut
      val b = a + len * pOut
      if (frame(a) - 2 * pre < 0 || frame(b) + pre > src.outFrames || (a < edge + late * pOut && b > edge + late * pOut && at >= 0)) return false
      if (sung.sumOf { (minOf(it.last.toDouble(), b) - maxOf(it.first.toDouble(), a)).coerceAtLeast(0.0) } > BRIDGE_VOICE_MS) return false
      if (meanSquare(src.out, frame(a), frame(b)) < usual * BRIDGE_LEVEL) return false
      return hits(src.out, frame((a + b) / 2 - 500), rate) > RHYTHM_DB
    }
    val (loopAt, loopBeats) = ((1..6).map { -4 * it to 4 } + listOf(0 to 4, 4 to 4) + (1..12).map { -2 * it to 2 } + listOf(0 to 2, 2 to 2, 4 to 2))
      .firstOrNull { (at, len) -> loops(at, len) } ?: return no("no bar of the outgoing song without voice")

    // Ridden a couple of % a beat, then held; whole bars from the switch to the landing.
    val heardMs = (plan.bassSwapAt - plan.heardFrom) * plan.overlapMs
    val held = (kotlin.math.ceil(heardMs / pIn / 4 - 0.1).toInt() * 4).coerceIn(4, 8)
    var ride = (kotlin.math.ceil(abs(ln(faster)) / BRIDGE_A_BEAT / 4).toInt() * 4).coerceIn(4, 12) - late
    if (ride < 3) ride += 4
    val n = ride + held
    val gaps = DoubleArray(n + 2) { j -> if (j >= ride) pIn else pOut * Math.pow(pIn / pOut, (j + 1.0) / (ride + 1)) }
    val from = edge + late * pOut
    val lengthMs = gaps.take(n).sum()
    if (from + lengthMs + 2 * pIn > outSongEndMs - (if (plan.pastEnd) 0 else 3_000)) return no("no room for it before the song ends")

    // One loop, its end joined to its start, everything a hair before the beats: no hit is cut.
    val loopFrom = frame(edge + loopAt * pOut) - pre
    val loopLen = (loopBeats * pOut * rate / 1000).roundToInt()
    val loop = src.out.copyOfRange(loopFrom * 2, (loopFrom + loopLen) * 2)
    for (i in 0 until pre) {
      val g = (i + 0.5f) / pre
      val at = loopLen - pre + i
      for (c in 0 until 2) loop[at * 2 + c] = loop[at * 2 + c] * (1 - g) + src.out[(loopFrom - pre + i) * 2 + c] * g
    }
    val step = pOut / 2 * rate / 1000
    val kT = frame(from)
    val first = Math.floorMod(late - loopAt, loopBeats) * 2 * step
    val points = 2 * gaps.size
    val read = LongArray(points + 1) { (first + it * step).roundToLong() }
    val put = LongArray(points + 1)
    var t = 0.0
    for (h in 0..points) {
      put[h] = kT - pre + (t * rate / 1000).roundToLong()
      if (h < points) t += gaps[h / 2] / 2
    }
    val ridden = BeatStretch.render(loop, rate, read, put) { Math.floorMod(it, loopLen.toLong()) }
    // A long opening of the next song starts under the outgoing one, as planned, and goes on under the loop.
    val lead = (heardMs - lengthMs).coerceAtLeast(0.0).coerceAtMost(from - outStart - 4_000)
    val begin = kT - (lead * rate / 1000).roundToInt()
    val lFrames = ((lead + lengthMs + 2 * pIn) * rate / 1000).roundToInt()
    val tl = FloatArray((begin + lFrames + 3 * rate) * 2)
    System.arraycopy(src.out, 0, tl, 0, minOf(kT, src.outFrames) * 2)
    for (i in 0 until ridden.pcm.size / 2) {
      val k = kT - pre + i
      val g = minOf(1f, (i + 0.5f) / (pre * 0.7f))
      if (k * 2 + 1 >= tl.size) break
      for (c in 0 until 2) tl[k * 2 + c] = tl[k * 2 + c] * (1 - g) + ridden.pcm[i * 2 + c] * g
    }

    // Where the next song's hits are against the outgoing one's, both read the same way.
    val attack = attacksApart(outMono, outStart, (-16 until 0).map { edge + it * pOut }, incMono, incStart, (0 until 16).map { land + it * pIn })
    val lag = attack?.takeIf { it.second >= (if (abs(it.first) > 15) maxOf(0.3, MIN_ATTACK_LIKENESS) else MIN_ATTACK_LIKENESS) && abs(it.first) <= MAX_ATTACK_MS }?.first ?: 0.0
    // Its first hit is all there is to land on: beats heard off the song's line need the attacks to say where it is.
    val incOffset = (kT + (lengthMs - land - lag) * rate / 1000).roundToLong()
    val swap = ((lead + lengthMs) * rate / 1000 / lFrames).toFloat()
    val beat = (pIn * rate / 1000 / lFrames).toFloat()
    val played = plan.copy(
      triggerMs = (from - lead).roundToLong(), overlapMs = (lFrames * 1000.0 / rate).roundToLong(), bassSwapAt = swap, beatFraction = beat,
      incomingStartMs = (land - lengthMs - lead).roundToLong().coerceAtLeast(0L), heardFrom = if (lead > 0) 0f else swap - maxOf(held * beat, (heardMs * rate / 1000 / lFrames).toFloat()), lineEndsAt = 0f,
      crossmix = null, crossmixBeats = 0, clashes = false, fx = AutomixPlanner.Fx.NONE,
    )
    val weak = if (ridden.likeness.isEmpty()) 1f else ridden.likeness.min()
    log("loop bridge beats (ms from the trigger): " + gaps.take(n + 1).runningFold(lead) { a, b -> a + b }.joinToString(" ") { "%.0f".format(it) })
    val report = "$BRIDGE $loopBeats beats from %+d round, %.1f to %.1f bpm over $ride beats and $held held, the next song's hits %+.1f ms (heard %+.1f, %.2f), joins alike %.2f at least, %d beats after the switch"
      .format(loopAt, 60_000 / pOut, 60_000 / pIn, lag, attack?.first ?: 0.0, attack?.second ?: 0.0, weak, late)
    val r = mix(
      src, played, tl, begin, lFrames, incOffset, { bridgeMix(it, played.heardFrom, (lead * rate / 1000 / lFrames).toFloat(), swap, beat, held) }, 0, synced = false, stretch = 1.0,
      residuals = DoubleArray(0), beatMs = pIn, report = report, rawEnd = minOf(begin, kT - pre), level = false, shouldCancel = shouldCancel,
    ) ?: return null
    fault(r)?.let { return no("the render failed its check ($it)") }
    return r
  }

  /**
   * The curves of [bridged]: the loop goes round from [loop] on with all it has (it is the only bass there
   * is), thinning as it is held, its bass gone over the last two beats; the next song, heard from [heard] on, comes up over the held beats, and is
   * whole on the landing [swap].
   */
  private fun bridgeMix(p: Float, heard: Float, loop: Float, swap: Float, beat: Float, held: Int): AutomixPlanner.Mix {
    fun along(a: Float, b: Float) = smoothstep(ramp(p, a, b))
    val hold = swap - held * beat
    val here = along(swap - beat / 4, swap)
    return AutomixPlanner.Mix(
      outGain = (1f - 0.25f * along(hold, swap)) * (1f - along(swap - beat / 8, swap + beat)),
      outBassCut = along(swap - 2.5f * beat, swap - beat / 2),
      outHighPass = 0.25f * along(maxOf(loop, hold), swap - beat) + 0.25f * along(swap - 4 * beat, swap),
      inGain = 0.6f * along(heard, heard + 2 * beat) + 0.15f * along(hold, hold + 2 * beat) + 0.25f * here,
      inBassCut = 1f - here,
      inHighPass = 0.55f * (1f - along(hold, swap - beat / 4)),
    )
  }

  /** Before each beat by this much (ms) the loop is cut and joined: its hits start after it. */
  private const val BRIDGE_PRE_MS = 14.0
  private const val BRIDGE_VOICE_MS = 120.0
  /** The loop's level against the song's before the switch (as power: 7 dB down). */
  private const val BRIDGE_LEVEL = 0.2
  private const val BRIDGE_MOST = 1.25
  /** How much the loop's tempo changes from beat to beat (as a share). */
  private const val BRIDGE_A_BEAT = 0.018

  /** The plan's own curves, each song at its own tempo (a cut, a fade between beatless songs). */
  private fun asPlanned(src: BlendSources, planned: AutomixPlanner.Plan, kT: Int, why: String, shouldCancel: () -> Boolean = { false }): RenderedBlend? {
    val rate = src.rate
    val plan = hushed(src, planned)
    val lFrames = ms(plan.overlapMs, rate).toInt().coerceAtLeast(1)
    val incOffset = kT - ms(plan.incomingStartMs, rate)
    val tl = outgoingTimeline(src, kT, 1.0, lFrames + 3 * rate)
    // In the log: how much of a rhythm each song has where they change, what [hushed] went by.
    val around = if (!plan.underwater) "" else {
      val s = plan.bassSwapAt * plan.overlapMs
      "; hits %.0f/%.0f dB%s".format(
        hits(src.out, (ms((plan.triggerMs + s - 1_000).toLong(), rate) - src.outStartFrame).toInt(), rate),
        hits(src.inc, (ms((plan.incomingStartMs + s + 500).toLong(), rate) - src.incStartFrame).toInt(), rate),
        if (plan.clashes && plan.heardFrom > planned.heardFrom) ", the next song only from its pickup" else if (!plan.clashes) ", not two beats" else "",
      )
    }
    val echoFrames =
      if (plan.flavour == AutomixPlanner.Flavour.ECHO_FADE) (lFrames * plan.beatFraction / 2).toInt()
      else if (plan.clashes) ownBeat(plan, rate) else 0
    return mix(
      src, plan, tl, kT, lFrames, incOffset, { p -> AutomixPlanner.mixAt(plan, p) }, echoFrames,
      synced = false, stretch = 1.0, residuals = DoubleArray(0), beatMs = plan.overlapMs * plan.beatFraction.toDouble(), report = why + around,
      styleUnsynced = true, shouldCancel = shouldCancel,
    )
  }

  /**
   * Yuma's stunts cut the outgoing song in a sixteenth of a beat, its filter with it, and the next
   * song came in bare: a hole ("the filter drops off abruptly"). Here the outgoing song keeps the sound
   * the stunt brought it to (filters where they got, level) and fades over [STUNT_FADE] beats.
   * The next song is under the stunt from its first beat ("laid over it", not after it): it
   * rises under a high-pass that opens, its bass in only at the end, full at the hand-over.
   * Decks (spin-back, tape stop) end by themselves and are left as they are.
   */
  private fun crossfadeStunt(style: CrossmixStyle, beat: Float, length: Float, swap: Float, variation: Int, outFx: FxParams, inFx: FxParams, held: FxParams) {
    val end = length - 0.1f
    if (beat < 0f || beat > length + STUNT_FADE) return
    if (beat > end) style.evaluate(CrossmixRole.Outgoing, end, length, swap, variation, held)
    if (beat > end && held.deck == FxParams.Deck.Live) {
      val t = ((beat - end) / (length + STUNT_FADE - end)).coerceIn(0f, 1f)
      outFx.gain = held.gain * kotlin.math.cos(t * Math.PI.toFloat() / 2)
      outFx.lowCutHz = held.lowCutHz
      outFx.highCutHz = held.highCutHz
      outFx.resonance = held.resonance
    }
    val o = (beat / length).coerceIn(0f, 1f)
    inFx.gain = maxOf(inFx.gain, kotlin.math.sin(o * Math.PI.toFloat() / 2))
    inFx.lowCutHz = maxOf(inFx.lowCutHz, 20f * (STUNT_ENTRY_HZ / 20f).pow(1f - o))
  }

  /**
   * A club blend played as one of YumaPlayer's crossmix styles: each song through its own
   * [StyleSide], the style read every 32 frames from the beat of the blend (beat 0 at [kT]), the two
   * levels kept under one song's loudness together (Yuma's headroom), the voices given bands of
   * their own when the next song sings in it. The outgoing song's echoes and room ring on after it;
   * the next song, once it is alone and nothing rings, is copied as it is (the player takes over
   * from it). Returns the frames where both songs are heard and the frame the next song is alone from.
   */
  private fun crossmix(
    src: BlendSources,
    plan: AutomixPlanner.Plan,
    style: CrossmixStyle,
    tl: FloatArray,
    pcm: FloatArray,
    kT: Int,
    start: Int,
    lFrames: Int,
    total: Int,
    incOffset: Long,
  ): Pair<Long, Int> {
    val blendBeats = 1f / plan.beatFraction
    val beatFrames = lFrames.toDouble() / blendBeats
    // A stunt plays its own beats up to the hand-over; before them the outgoing song is untouched.
    val length = if (plan.crossmixBeats > 0) plan.crossmixBeats.toFloat() else blendBeats
    val from = if (plan.crossmixBeats > 0) plan.bassSwapAt * blendBeats - length else 0f
    val swap = style.swapAt(length.roundToInt()).toFloat()
    val outSide = StyleSide(src.rate)
    val inSide = StyleSide(src.rate)
    val outFx = FxParams()
    val inFx = FxParams()
    val held = FxParams()
    val block = StyleSide.BLOCK
    val a = FloatArray(block * 2)
    val b = FloatArray(block * 2)
    val tlFrames = tl.size / 2
    // the deck's memory: a loop roll or a spin-back reaches back into the bars before the blend
    val primed = minOf(start, tlFrames, 6 * src.rate)
    outSide.prime(tl, (start - primed) * 2, primed)
    // A stunt is never louder than the song it is thrown on was: what it adds (a room, repeats, the
    // record pulled back) came out up to 4 dB over both songs.
    val stuntAt = if (plan.crossmixBeats > 0) (kT + from * beatFrames).toInt() else Int.MAX_VALUE
    val ceiling = if (plan.crossmixBeats > 0) STUNT_OVER_SONG * minOf(
      meanSquare(tl, stuntAt - 8 * src.rate, stuntAt),
      // A song already fading out: its last seconds.
      1.3 * meanSquare(tl, stuntAt - 2 * src.rate, stuntAt),
    ) else 0.0
    val lone = FloatArray(block * 2)
    var heard = ceiling
    var turned = 1f
    val slow = 1 - kotlin.math.exp(-1.0 / (src.rate * STUNT_LEVEL_S))
    var both = 0L
    var aloneFrom = total
    var k = start
    while (k < total) {
      val n = minOf(block, if (k < kT) kT - k else total - k)
      val beat = ((k - kT) / beatFrames).toFloat() - from
      style.evaluate(CrossmixRole.Outgoing, beat, length, swap, plan.crossmixVariation, outFx)
      style.evaluate(CrossmixRole.Incoming, beat, length, swap, plan.crossmixVariation, inFx)
      if (style.entersAtEnd) crossfadeStunt(style, beat, length, swap, plan.crossmixVariation, outFx, inFx, held)
      if (plan.midSwap && !style.entersAtEnd) {
        style.yieldVocals(CrossmixRole.Outgoing, beat, length, swap, YIELD, outFx)
        style.yieldVocals(CrossmixRole.Incoming, beat, length, swap, YIELD, inFx)
      }
      // A stunt ends the blend it is thrown on: that one plays up to it as any other, the stunt only
      // over its own last beats. It was in place of the blend, and the mixes came out seconds long.
      if (style.entersAtEnd) {
        val uw = AutomixPlanner.mixAt(plan, ((k - kT).toDouble() / lFrames).coerceIn(0.0, 1.0).toFloat())
        if (beat < 0f) {
          underwaterSide(outFx, uw.outGain, uw.outBassCut, uw.outHighPass, uw.outLowPass, uw.outMidCut, uw.outHighCut)
          underwaterSide(inFx, uw.inGain, uw.inBassCut, uw.inHighPass, 0f, uw.inMidCut, uw.inHighCut)
        } else if (beat < length && (plan.clashes || inFx.gain < uw.inGain)) {
          // Out of time the next song does not rise with the stunt: it is heard from its pickup on.
          underwaterSide(inFx, uw.inGain, uw.inBassCut, uw.inHighPass, 0f, uw.inMidCut, uw.inHighCut)
        }
        // Before the blend itself: the stunt alone, the next song not there yet.
        if (k < kT) inFx.gain = 0f
      }
      val outGain = outFx.gain
      outFx.gain *= headroom(outGain, inFx.gain)
      inFx.gain *= headroom(inFx.gain, outGain)
      if (outFx.gain > AUDIBLE && inFx.gain > AUDIBLE && beat < length) both += n
      val alone = aloneFrom < total || (beat > length + 2 && !outSide.ringing && !inSide.ringing && outSide.peak < 1e-4f)
      for (i in 0 until n) {
        val idx = k + i
        a[i * 2] = if (idx < tlFrames) tl[idx * 2] else 0f
        a[i * 2 + 1] = if (idx < tlFrames) tl[idx * 2 + 1] else 0f
        val f = idx - incOffset - src.incStartFrame
        if (f >= 0 && f < src.incFrames) {
          b[i * 2] = src.inc[(f * 2).toInt()] * src.incLevel
          b[i * 2 + 1] = src.inc[(f * 2 + 1).toInt()] * src.incLevel
        } else {
          b[i * 2] = 0f
          b[i * 2 + 1] = 0f
        }
      }
      if (alone) {
        if (aloneFrom == total) aloneFrom = k
        for (i in 0 until n * 2) pcm[k * 2 + i] += b[i]
      } else {
        if (k < stuntAt || ceiling <= 0) outSide.process(a, 0, pcm, k * 2, n, outFx, beat, beatFrames)
        else {
          lone.fill(0f)
          outSide.process(a, 0, lone, 0, n, outFx, beat, beatFrames)
          val most = if (beat >= length - style.spoilsBeats) ceiling * style.levelPower else ceiling
          for (i in 0 until n) {
            val l = lone[i * 2]
            val r = lone[i * 2 + 1]
            heard += ((l * l + r * r) / 2 - heard) * slow
            val want = if (heard > most) kotlin.math.sqrt(most / heard).toFloat() else 1f
            turned += (want - turned) * 0.002f
            pcm[(k + i) * 2] += l * turned
            pcm[(k + i) * 2 + 1] += r * turned
          }
        }
        inSide.process(b, 0, pcm, k * 2, n, inFx, beat, beatFrames)
      }
      k += n
    }
    return both to aloneFrom
  }

  private fun meanSquare(x: FloatArray, from: Int, to: Int): Double {
    val a = from.coerceIn(0, x.size / 2)
    val z = to.coerceIn(a, x.size / 2)
    if (z == a) return 0.0
    var e = 0.0
    for (i in a * 2 until z * 2) e += x[i] * x[i]
    return e / ((z - a) * 2)
  }

  /** A beat is louder than the seconds around it: 2 dB (as power) over the song are left alone. */
  private const val STUNT_OVER_SONG = 1.6

  /** Over how long a stunt's loudness is measured (s). */
  private const val STUNT_LEVEL_S = 0.15

  /** One side of an underwater blend's curves ([AutomixPlanner.Mix]) as a stunt side's settings. */
  private fun underwaterSide(fx: FxParams, gain: Float, bassCut: Float, highPass: Float, lowPass: Float, midCut: Float, highCut: Float) {
    fx.gain = gain
    fx.bassCut = bassCut
    fx.lowCutHz = if (highPass <= 0f) 0f else (20.0 * Math.pow(900.0 / 20.0, highPass.toDouble())).toFloat()
    fx.highCutHz = if (lowPass <= 0f) FxParams.OpenHz else (FxParams.OpenHz * Math.pow(700.0 / FxParams.OpenHz, lowPass.toDouble())).toFloat()
    fx.midBand = 1f - midCut
    fx.highBand = 1f - highCut
  }

  /**
   * The next song alone after the blend is brought to exactly what the player plays, over
   * [SETTLE_MS]: a curve that ends short of it would be heard as a step when the player takes over.
   */
  internal fun settled(mix: AutomixPlanner.Mix, framesAfter: Int, rate: Int): AutomixPlanner.Mix {
    if (framesAfter <= 0) return mix
    val left = 1f - smoothstep((framesAfter / (rate * SETTLE_MS / 1000f)).coerceIn(0f, 1f))
    return mix.copy(
      inGain = 1f + (mix.inGain - 1f) * left,
      inBassCut = mix.inBassCut * left,
      inMidCut = mix.inMidCut * left,
      inHighCut = mix.inHighCut * left,
      inHighPass = mix.inHighPass * left,
    )
  }

  private const val SETTLE_MS = 400f

  /** [x] (one value per [LEVEL_HOP_MS]) read at the fractional place [i]. */
  private fun at(x: FloatArray, i: Double): Float {
    val j = i.toInt().coerceIn(0, x.size - 1)
    return x[j] + (x[minOf(j + 1, x.size - 1)] - x[j]) * (i - j).coerceIn(0.0, 1.0).toFloat()
  }

  /** How far each song is opened up along a blend, over its curves (its share of full power, every [LEVEL_HOP_MS]). */
  private class Fill(val out: FloatArray, val inc: FloatArray, val note: String, val bass: FloatArray?, val switch: Int)

  /** [m] with the outgoing song opened up by [o] and the next one by [i] (0: as planned, 1: the song as it is, its bass apart). */
  private fun heldUp(m: AutomixPlanner.Mix, o: Float, i: Float): AutomixPlanner.Mix {
    fun shut(f: Float) = 1f - minOf(1f, 1.4f * kotlin.math.sqrt(f))
    fun up(gain: Float, f: Float) = maxOf(gain, minOf(1f, kotlin.math.sqrt(gain * gain + f)))
    var r = m
    if (o > 0f) {
      val c = shut(o)
      r = r.copy(outGain = up(m.outGain, o), outLowPass = m.outLowPass * c, outHighPass = m.outHighPass * c, outMidCut = m.outMidCut * c, outHighCut = m.outHighCut * c)
    }
    if (i > 0f) {
      val c = shut(i)
      r = r.copy(inGain = up(m.inGain, i), inHighPass = m.inHighPass * c, inMidCut = m.inMidCut * c, inHighCut = m.inHighCut * c)
    }
    return r
  }

  /** [m] with the outgoing song's bass and beat kept by [b], its voice and its top left as they go; [past]: how far past the switch (0..1). */
  private fun withBass(m: AutomixPlanner.Mix, b: Float, past: Float): AutomixPlanner.Mix =
    if (b <= 0f) m else m.copy(
      outBassCut = m.outBassCut * (1 - b),
      outGain = maxOf(m.outGain, 0.9f * b * past),
      outHighPass = m.outHighPass * (1 - b * past),
      outLowPass = m.outLowPass * (1 - 0.4f * b * past),
    )

  /** The loudness (dB, without the bass, which weighs little to the ear) heard around each [LEVEL_HOP_MS] of [frames] from [from]: a second at a time. */
  private fun heardDb(frames: Int, rate: Int, sample: (Int) -> Float): FloatArray {
    val hop = rate * LEVEL_HOP_MS / 1000
    val n = frames / hop
    val e = DoubleArray(n + 1)
    val c = Math.exp(-2 * Math.PI * LEVEL_LOW_HZ / rate).toFloat()
    var last = 0f
    var y = 0f
    for (j in 0 until n) {
      var p = 0.0
      for (i in j * hop until (j + 1) * hop) {
        val x = sample(i)
        y = c * (y + x - last)
        last = x
        p += y * y
      }
      e[j + 1] = e[j] + p / hop
    }
    val half = 500 / LEVEL_HOP_MS
    return FloatArray(n) { j ->
      val a = maxOf(0, j - half)
      val b = minOf(n, j + half)
      (10 * kotlin.math.log10((e[b] - e[a]) / (b - a) + 1e-9)).toFloat()
    }
  }

  /** The levels a blend is held against: each song alone and the blend, every [LEVEL_HOP_MS] from its start; and how loud the quieter and the louder song are around it. */
  private class Levels(val out: FloatArray, val inc: FloatArray, val heard: FloatArray, val low: Float, val high: Float)

  private fun levels(src: BlendSources, tl: FloatArray, pcm: FloatArray, kT: Int, lFrames: Int, total: Int, incOffset: Long): Levels? {
    val rate = src.rate
    val before = minOf(kT, 8 * rate)
    if (before < 2 * rate || total - kT - lFrames < 2 * rate) return null
    fun outAt(k: Int) = if (k >= 0 && k * 2 + 1 < tl.size) (tl[k * 2] + tl[k * 2 + 1]) / 2 else 0f
    fun incAt(k: Int): Float {
      val f = k - incOffset - src.incStartFrame
      return if (f >= 0 && f < src.incFrames) (src.inc[(f * 2).toInt()] + src.inc[(f * 2 + 1).toInt()]) / 2 * src.incLevel else 0f
    }
    val o = heardDb(lFrames, rate) { outAt(kT + it) }
    val i = heardDb(total - kT, rate) { incAt(kT + it) }
    val h = heardDb(lFrames, rate) { (pcm[(kT + it) * 2] + pcm[(kT + it) * 2 + 1]) / 2 }
    if (h.size < 10) return null
    val was = heardDb(before, rate) { outAt(kT - before + it) }.also { it.sort() }.let { it[it.size / 2] }
    val will = i.copyOfRange(minOf(h.size, i.size - 1), i.size).also { it.sort() }.let { it[it.size / 2] }
    return Levels(o, i, h, minOf(was, will), maxOf(was, will))
  }

  /**
   * How far each song is to be opened up along the blend, or null when nothing is missing. The curves
   * know neither song's level: the outgoing one left on time while the next was still in a bare
   * opening 10 dB under it, or ran out under a next one held at half, and the music fell away for
   * seconds. Where the blend falls under the quieter of the two songs, the one that still has music
   * gives what is missing, the outgoing one first:
   * - the outgoing song past the switch only over the hole the switch leaves, and never once it sings
   *   again (its verse is over there); a last line that ends just after the switch is heard out;
   * - the next one never before the switch while it sings, but for the line that takes it there,
   *   once the outgoing voice is over: its first words were lost under a curve still opening.
   */
  private fun filled(
    src: BlendSources,
    plan: AutomixPlanner.Plan,
    tl: FloatArray,
    pcm: FloatArray,
    kT: Int,
    lFrames: Int,
    total: Int,
    incOffset: Long,
    synced: Boolean,
    shouldCancel: () -> Boolean,
  ): Fill? {
    val rate = src.rate
    val l = levels(src, tl, pcm, kT, lFrames, total, incOffset) ?: return null
    val n = l.heard.size
    val hop = rate * LEVEL_HOP_MS / 1000
    fun power(db: Float) = Math.pow(10.0, db / 10.0)
    fun missing(j: Int) = l.low - l.heard[j] > MISSING_DB && maxOf(l.out[j], l.inc[j]) > l.heard[j] + 1.5f
    val hole = (0 until n).count { missing(it) } * LEVEL_HOP_MS >= MISSING_MS
    val switch = (plan.bassSwapAt * n).toInt().coerceIn(0, n)
    // (A long mix hands the basses over in its own stages.)
    val none = if (plan.staged != null || !(synced || plan.underwater)) switch else bareUntil(src, tl, kT, lFrames, incOffset, switch, n)
    val bare = if (plan.clashes) switch else none
    // A next song with no bass yet but a rhythm of its own, as loud as a song, is there all the same
    // (a voice alone has "hits" too, but over it the outgoing song's end is what fills the hole).
    val looseTo = if (!plan.clashes || none <= switch) switch else
      (switch until none step 5).firstOrNull { minOf(it, l.inc.size - 1).let { j -> l.inc[j] > l.low - THERE_DB } && hits(src.inc, (kT - incOffset - src.incStartFrame).toInt() + (it + 5) * hop, rate) > RHYTHM_DB } ?: none
    if (!hole && !plan.underwater && bare - switch < BARE_HOPS) return null
    // Both voices, in ms of the blend.
    val det = voices()
    val outV = if (det == null) null else {
      val piece = tl.copyOfRange(minOf(tl.size, kT * 2), minOf(tl.size, (kT + lFrames) * 2))
      voiceRanges(det, piece, piece.size / 2, 0, rate, shouldCancel).filter { it.last - it.first >= 400 }
    }
    val inV = if (det == null) null else {
      val from = (kT - incOffset - src.incStartFrame).coerceIn(0L, src.incFrames.toLong()).toInt()
      val piece = src.inc.copyOfRange(from * 2, minOf(src.inc.size, (from + lFrames + rate) * 2))
      val late = src.incStartFrame + from + incOffset - kT
      voiceRanges(det, piece, piece.size / 2, 0, rate, shouldCancel).filter { it.last - it.first >= 400 }.map { (it.first + late * 1000 / rate)..(it.last + late * 1000 / rate) }
    }
    if (shouldCancel()) return null
    val switchMs = switch * LEVEL_HOP_MS.toLong()
    // The outgoing song's last line runs over the switch by a little: heard out, unless the next one sings already.
    val ending = outV?.firstOrNull { it.first < switchMs - 300 && it.last > switchMs + 150 && it.last < switchMs + LINE_OUT_MS }
      ?.takeIf { e -> inV.orEmpty().none { it.first < e.last - 300 && it.last > switchMs } }
    val outLast =
      if (outV == null) (if (plan.sung || plan.underwater) switch else n)
      else outV.firstOrNull { it !== ending && it.last > switchMs + 300 }?.let { (maxOf(switchMs, it.first - 200) / LEVEL_HOP_MS).toInt() } ?: n
    // The line that takes the next song to the switch and over it.
    val first = inV?.firstOrNull { it.last > switchMs + 300 && it.first < switchMs - 250 && it.first > switchMs - FIRST_LINE_MS }
      ?.takeIf { f -> plan.underwater && outV.orEmpty().none { it.last > f.first + 200 && it.first < switchMs } }
    fun sings(v: List<LongRange>?, j: Int) = v == null || v.any { j * LEVEL_HOP_MS >= it.first - 300 && j * LEVEL_HOP_MS <= it.last + 200 }
    val out = FloatArray(n) { j ->
      val ms = j * LEVEL_HOP_MS
      if (ending != null && ms >= switchMs - 300 && ms <= ending.last) 1f
      // Two beats out of time: whatever the levels, the outgoing one is not held under the next one's.
      else if (plan.clashes && j >= looseTo) 0f
      else if (!hole || j >= outLast || l.low - l.heard[j] < 1f) 0f
      else ((power(l.low - 1.5f) - power(l.heard[j])) / power(l.out[j])).coerceIn(0.0, 1.0).toFloat()
    }
    // Past the switch only the hole the switch itself leaves: held to its end, never coming back up in
    // the next song's own pauses.
    if (switch < n) {
      val open = (switch until minOf(n, switch + HOLE_AFTER_MS / LEVEL_HOP_MS)).firstOrNull { out[it] > 0.05f }
      var close = open ?: switch
      while (close < n && (close until minOf(n, close + 5)).any { out[it] > 0.05f }) close++
      java.util.Arrays.fill(out, close, n, 0f)
      for (j in close - 1 downTo switch + 1) if (out[j - 1] < out[j]) out[j - 1] = out[j]
    }
    val inc = FloatArray(n) { j ->
      if (first != null && j * LEVEL_HOP_MS >= first.first - 200 && j <= switch && !(plan.clashes && j < switch - LOOSE_HOPS)) 1f
      else if (!hole || j >= switch || sings(inV, j)) 0f
      else ((power(l.low - 1.5f) - maxOf(power(l.heard[j]), power(l.out[j]))) / power(l.inc[j])).coerceIn(0.0, 1.0).toFloat()
    }
    // Held a little to either side, then eased: a fader, not a gate. Gone by [end].
    fun eased(f: FloatArray, end: Int): FloatArray {
      val wide = FloatArray(n) { j -> (maxOf(0, j - 4)..minOf(n - 1, j + 4)).maxOf { f[it] } }
      return FloatArray(n) { j ->
        val a = maxOf(0, j - 4)
        val b = minOf(n - 1, j + 4)
        var x = 0f
        for (i in a..b) x += wide[i]
        x / (b - a + 1) * smoothstep(ramp(j.toFloat(), 0f, 5f)) * (1f - smoothstep(ramp(j.toFloat(), end - 8f, end.toFloat())))
      }
    }
    val o = eased(out, minOf(n, outLast))
    val i = eased(inc, n)
    var note = ""
    if (o.any { it > 0.05f }) {
      note += "; the outgoing song held up to %.1f s in, ".format((o.indexOfLast { it > 0.05f } + 1) * LEVEL_HOP_MS / 1000.0) +
        if (ending != null) "to the end of its last line" else "until the next one is there"
    }
    // The basses change hands when there is one to take over: till then the outgoing song keeps its own.
    val carried = minOf(bare, outLast)
    val bass = if (carried - switch < BARE_HOPS) null else {
      val fade = if (carried == n || carried == outLast) 8 else 3
      note += "; its bass kept %.1f s more, the next one has none yet".format((carried - switch) * LEVEL_HOP_MS / 1000.0)
      FloatArray(n) { j -> 1f - smoothstep(ramp(j.toFloat(), (carried - fade).toFloat(), carried.toFloat())) }
    }
    if (i.any { it > 0.05f }) note += "; the next song up from %.1f s in, ".format(i.indexOfFirst { it > 0.05f } * LEVEL_HOP_MS / 1000.0) + if (first != null) "for its first line" else "where the outgoing one runs out"
    return if (note.isEmpty()) null else Fill(o, i, note, bass, switch)
  }

  /**
   * To where, from the [switch] on, the outgoing song still has its bass and the next one has none
   * ([LEVEL_HOP_MS] steps). The curves swap the basses on the switch whatever the songs are: a next
   * song that sings over a bare opening took the kick and the bass away for as long as that lasts,
   * 10 dB of the music, though its voice alone is as loud as the song before ("Via con me" into
   * "Tokicha", 6 s: "it leaves early").
   */
  private fun bareUntil(src: BlendSources, tl: FloatArray, kT: Int, lFrames: Int, incOffset: Long, switch: Int, n: Int): Int {
    val rate = src.rate
    val before = minOf(kT, 8 * rate)
    if (before < 2 * rate) return switch
    fun outAt(k: Int) = if (k >= 0 && k * 2 + 1 < tl.size) (tl[k * 2] + tl[k * 2 + 1]) / 2 else 0f
    fun incAt(k: Int): Float {
      val f = k - incOffset - src.incStartFrame
      return if (f >= 0 && f < src.incFrames) (src.inc[(f * 2).toInt()] + src.inc[(f * 2 + 1).toInt()]) / 2 * src.incLevel else 0f
    }
    val was = bassDb(before, rate) { outAt(kT - before + it) }.also { it.sort() }.let { it[it.size / 2] }
    val o = bassDb(lFrames, rate) { outAt(kT + it) }
    val i = bassDb(lFrames, rate) { incAt(kT + it) }
    if (was < BASS_THERE_DB) return switch
    // The next one has a bass once it is near what the outgoing one has had, or has at that moment.
    return (switch until minOf(n, o.size, i.size)).firstOrNull { o[it] < was - 10 || i[it] > was - BARE_DB || i[it] > o[it] - BARE_DB / 2 } ?: minOf(n, o.size, i.size)
  }

  /** The bass (under about 110 Hz, dB) around each [LEVEL_HOP_MS]: a second at a time. */
  private fun bassDb(frames: Int, rate: Int, sample: (Int) -> Float): FloatArray {
    val hop = rate * LEVEL_HOP_MS / 1000
    val n = frames / hop
    val e = DoubleArray(n + 1)
    val c = 1 - kotlin.math.exp(-2 * Math.PI * 110 / rate)
    var y1 = 0.0
    var y2 = 0.0
    for (j in 0 until n) {
      var p = 0.0
      for (i in j * hop until (j + 1) * hop) {
        y1 += (sample(i) - y1) * c
        y2 += (y1 - y2) * c
        p += y2 * y2
      }
      e[j + 1] = e[j] + p / hop
    }
    return FloatArray(n) { j ->
      val a = maxOf(0, j - 5)
      val b = minOf(n, j + 5)
      (10 * kotlin.math.log10((e[b] - e[a]) / (b - a) + 1e-9)).toFloat()
    }
  }

  /** The most a switch waits for the song's end. */
  private const val TO_ITS_END_MS = 2_500L

  /** A next song this far under the outgoing one's bass has none; for this long at least ([LEVEL_HOP_MS] steps) for it to matter. */
  private const val BARE_DB = 8f
  private const val BARE_HOPS = 10


  /** Under this the outgoing song has no bass of its own to keep. */
  private const val BASS_THERE_DB = -35f

  /**
   * A blend brought back between the two songs' levels, by up to [down] and [up] dB: Yuma's styles
   * muffle, wash or gate by the clock, whatever the songs are, and some came out 8 dB under both for
   * six seconds, others 5 dB over. Returns what it did, null when nothing was needed.
   */
  private fun evened(src: BlendSources, tl: FloatArray, pcm: FloatArray, kT: Int, lFrames: Int, total: Int, incOffset: Long, down: Float, up: Float): String? {
    val rate = src.rate
    val l = levels(src, tl, pcm, kT, lFrames, total, incOffset) ?: return null
    val n = l.heard.size
    val d = FloatArray(n) { j ->
      // Not louder than the songs themselves are there: a break stays one.
      val floor = minOf(l.low, maxOf(l.out[j], l.inc[minOf(j, l.inc.size - 1)])) - 1.5f
      if (l.heard[j] < floor) minOf(up, floor - l.heard[j])
      else if (l.heard[j] > l.high + 1.5f) maxOf(-down, l.high + 1.5f - l.heard[j])
      else 0f
    }
    if (d.count { it > MISSING_DB - 1.5f || it < -1f } * LEVEL_HOP_MS < MISSING_MS) return null
    val eased = FloatArray(n) { j ->
      val a = maxOf(0, j - 5)
      val b = minOf(n - 1, j + 5)
      var x = 0f
      for (i in a..b) x += d[i]
      x / (b - a + 1) * smoothstep(ramp(j.toFloat(), 0f, 5f)) * (1f - smoothstep(ramp(j.toFloat(), n - 6f, n - 1f)))
    }
    for (k in 0 until lFrames) {
      val g = Math.pow(10.0, at(eased, k * 1000.0 / rate / LEVEL_HOP_MS) / 20.0).toFloat()
      pcm[(kT + k) * 2] *= g
      pcm[(kT + k) * 2 + 1] *= g
    }
    return "; its level evened by %+.1f to %+.1f dB".format(eased.min(), eased.max())
  }

  private const val LEVEL_HOP_MS = 100

  /** Two beats out of time: how long before the switch the next song may be opened up for its first line. */
  private const val LOOSE_MS = 2_000f

  /** The echo out over a bare opening: from how much weaker it is, to where it is whole; by the blend's end it is this far down. */
  private const val BARE_FROM_DB = 3.0
  private const val BARE_FULL_DB = 11.0
  private const val ECHO_GONE_DB = -24.0
  private const val LOOSE_HOPS = 2_000 / LEVEL_HOP_MS

  /** Hits this far over what is between them (dB, over 1.5 kHz) are a rhythm: drums 10 to 30, a held melody under 6. */
  private const val RHYTHM_DB = 7f

  /** This far under the quieter of the two songs, the next one is not there yet. */
  private const val THERE_DB = 8f

  private const val LEVEL_LOW_HZ = 100.0

  /** Under the quieter of the two songs by this, for this long: heard as a hole. */
  private const val MISSING_DB = 4f
  private const val MISSING_MS = 600
  private const val EVEN_DB = 6f

  /** A hole that starts within this of the switch is the switch's own. */
  private const val HOLE_AFTER_MS = 2_500

  /** A last line ending this long after the switch is heard out; a first one from this long before it is opened for. */
  private const val LINE_OUT_MS = 1_900L
  private const val FIRST_LINE_MS = 2_500L

  /**
   * The whole transition summed: the outgoing timeline [tl] (untouched before [kT]), the next song
   * (its frame f at output frame f + [incOffset]), each through its channel strip with [curves] over
   * the [lFrames] from [kT], then [TAIL_MS] of the next song alone.
   */
  private fun mix(
    src: BlendSources,
    plan: AutomixPlanner.Plan,
    tl: FloatArray,
    kT: Int,
    lFrames: Int,
    incOffset: Long,
    curves: (Float) -> AutomixPlanner.Mix,
    echoFrames: Int,
    synced: Boolean,
    stretch: Double,
    residuals: DoubleArray,
    beatMs: Double,
    report: String,
    /** Where the untouched outgoing song ends in the buffer (the tempo ride starts there). */
    rawEnd: Int = kT,
    /** The outgoing song's frame at buffer frame 0 (moved by the ride's length). */
    outStart: Long = src.outStartFrame,
    /** The plan's own blend, not in time: a stunt of Yuma's that needs no beat match still plays. */
    styleUnsynced: Boolean = false,
    /** The levels may be evened (see [filled]); not in an exit, which leaves on purpose. */
    level: Boolean = true,
    shouldCancel: () -> Boolean = { false },
  ): RenderedBlend? {
    val rate = src.rate
    // The next song as far as it was decoded, at most the tail after the blend.
    val incLast = src.incStartFrame + src.incFrames + incOffset
    val total = minOf((kT + lFrames + ms(TAIL_MS, rate)).toLong(), incLast).toInt()
    if (total <= kT + lFrames) return null
    val pcm = FloatArray(total * 2)
    System.arraycopy(tl, 0, pcm, 0, minOf(kT, tl.size / 2) * 2)
    var both = 0L
    val tlFrames = tl.size / 2
    var note = ""
    val style = plan.crossmix?.takeIf { synced || (styleUnsynced && it.entersAtEnd && !it.needsBeatMatch) }
    val switchAt = kT + (plan.bassSwapAt * lFrames).toInt()
    val beatF = (lFrames * plan.beatFraction).let { if (it * 1000 / rate > 700) it / 2 else it }
    // A next song that is there at once leaves the blend no time before the switch, and the change
    // came out of nowhere: a cut. What announces it is all on the outgoing song, so it starts before
    // the blend does: the stunt's beats, or the record closing over its last ones.
    val approach =
      if (!plan.clashes || !plan.underwater || synced) null
      else if (style != null) (switchAt - plan.crossmixBeats * lFrames * plan.beatFraction).toInt().let { Approach(it, it) }
      else approach(tl, kT, switchAt, beatF, rate, shouldCancel)
    val start = (approach?.from ?: kT).coerceIn(minOf(kT, 4 * rate), kT)
    java.util.Arrays.fill(pcm, start * 2, kT * 2, 0f)
    // How bare the next song is where it takes over (0 to 1), and how long the echo out rings for it.
    val bareness = if (echoFrames <= 0 || !plan.clashes) 0f else bareness(src, tl, kT + (plan.bassSwapAt * lFrames).toInt(), incOffset)
    val rings = Math.pow(10.0, ECHO_GONE_DB / 20.0 / maxOf(1.0, (1.0 - plan.bassSwapAt) * lFrames / maxOf(1, echoFrames))).toFloat().coerceIn(0.55f, 0.8f)
    fun play(fill: Fill?): Long {
      val stripA = ChannelStrip(rate, 2)
      val stripB = ChannelStrip(rate, 2)
      if (echoFrames > 0) {
        stripA.setEchoDelay(echoFrames, 0.55f + (rings - 0.55f) * bareness)
        stripA.echoAsHeard = plan.clashes
      }
      val a = FloatArray(BLOCK * 2)
      val bIn = FloatArray(BLOCK * 2)
      var heard = 0L
      var tapePos = -1.0
      var k = start
      while (k < total) {
        val n = minOf(BLOCK, if (k < kT) kT - k else total - k)
        val p = ((k - kT).toDouble() / lFrames).coerceIn(0.0, 1.0).toFloat()
        val planned = settled(curves(p), k - (kT + lFrames), rate)
        val mix = if (k < kT) approach!!.at(k, switchAt, beatF, AutomixPlanner.Mix(outGain = 1f, inGain = 0f)) else if (fill == null || p >= 1f) planned.let { if (approach == null || start == kT) it else approach.at(k, switchAt, beatF, it) } else ((k - kT) * 1000.0 / rate / LEVEL_HOP_MS).let { 
          val m = heldUp(planned, at(fill.out, it), at(fill.inc, it))
          if (approach != null && start < kT) approach.at(k, switchAt, beatF, m)
          else if (fill.bass == null) m else withBass(m, at(fill.bass, it), smoothstep(ramp(it.toFloat(), fill.switch - 3f, fill.switch.toFloat())))
        }
        stripA.gain = if (p >= 1f) 0f else mix.outGain
        stripA.bassCut = mix.outBassCut
        stripA.midCut = mix.outMidCut
        stripA.highCut = mix.outHighCut
        stripA.highPass = mix.outHighPass
        stripA.lowPass = mix.outLowPass
        stripA.echo = mix.outEcho * (if (plan.clashes) 1.2f + 0.3f * bareness else 1f)
        stripB.gain = mix.inGain
        stripB.bassCut = mix.inBassCut
        stripB.midCut = mix.inMidCut
        stripB.highCut = mix.inHighCut
        stripB.highPass = mix.inHighPass
        stripB.lowPass = 0f
        if (mix.outGain > AUDIBLE && mix.inGain > AUDIBLE && p < 1f) heard += n
        for (i in 0 until n) {
          val idx = k + i
          if (mix.outTapeRate < 1f || tapePos >= 0) {
            // A tape stop: the outgoing song read back slower and slower from where it began.
            if (tapePos < 0) tapePos = idx.toDouble()
            val ip = tapePos.toInt()
            val fr = (tapePos - ip).toFloat()
            for (c in 0 until 2) {
              val x0 = if (ip < tlFrames) tl[ip * 2 + c] else 0f
              val x1 = if (ip + 1 < tlFrames) tl[(ip + 1) * 2 + c] else 0f
              a[i * 2 + c] = x0 + (x1 - x0) * fr
            }
            tapePos += mix.outTapeRate
          } else {
            a[i * 2] = if (idx < tlFrames) tl[idx * 2] else 0f
            a[i * 2 + 1] = if (idx < tlFrames) tl[idx * 2 + 1] else 0f
          }
          val f = idx - incOffset - src.incStartFrame
          if (f >= 0 && f < src.incFrames) {
            bIn[i * 2] = src.inc[(f * 2).toInt()] * src.incLevel
            bIn[i * 2 + 1] = src.inc[(f * 2 + 1).toInt()] * src.incLevel
          } else {
            bIn[i * 2] = 0f
            bIn[i * 2 + 1] = 0f
          }
        }
        stripA.processAdd(a, 0, pcm, k * 2, n)
        stripB.processAdd(bIn, 0, pcm, k * 2, n)
        k += n
      }
      return heard
    }
    // Yuma's styles only once both songs are in time; a blend that fell back keeps its own curves.
    // A stunt that needs no beat match plays on the plan's own geometry too (styleUnsynced).
    var limitTo = if (src.incLevel * src.outLevel > 1f) total else kT + lFrames
    if (style != null) {
      val (b, aloneFrom) = crossmix(src, plan, style, tl, pcm, kT, start, lFrames, total, incOffset)
      both = b
      if (!style.entersAtEnd) evened(src, tl, pcm, kT, lFrames, total, incOffset, EVEN_DB, EVEN_DB)?.let { note += it }
      // the outgoing song's echoes and room ring past the blend: limited until they are out
      if (aloneFrom > limitTo) limitTo = aloneFrom
    } else {
      both = play(null)
      val fill = if (level) filled(src, plan, tl, pcm, kT, lFrames, total, incOffset, synced, shouldCancel) else null
      if (fill != null) {
        java.util.Arrays.fill(pcm, start * 2, pcm.size, 0f)
        both = play(fill)
        note += fill.note
      }
      if (level) evened(src, tl, pcm, kT, lFrames, total, incOffset, EVEN_DB, 0f)?.let { note += it }
    }
    // At the levels heard, and only then limited: limited first, a next song to be raised was
    // pressed down at each of its peaks although the output turned it down again.
    if (src.outLevel != 1f) for (i in pcm.indices) pcm[i] *= src.outLevel
    // A song raised by its normalization may pass full scale alone: all of it then.
    limit(pcm, if (src.outLevel > 1f) 0 else start, limitTo, rate)
    // The next song unmixed from a little before the blend's end: the player is matched against it.
    val tailFrom = maxOf(src.incStartFrame, kT + lFrames - 2L * rate - incOffset)
    val tailOff = (tailFrom - src.incStartFrame).toInt()
    val incTail = if (tailOff < src.incFrames) src.inc.copyOfRange(tailOff * 2, src.inc.size) else FloatArray(0)
    // Both songs as summed, unfiltered, over the blend: the blend check.
    val step = rate / CHECK_RATE
    val checkLen = lFrames / step
    val checkOut = FloatArray(checkLen)
    val checkIn = FloatArray(checkLen)
    for (j in 0 until checkLen) {
      var o = 0f
      var q = 0f
      for (s in 0 until step) {
        val idx = kT + j * step + s
        if (idx < tlFrames) o += tl[idx * 2] + tl[idx * 2 + 1]
        val f = idx - incOffset - src.incStartFrame
        if (f >= 0 && f < src.incFrames) q += src.inc[(f * 2).toInt()] + src.inc[(f * 2 + 1).toInt()]
      }
      checkOut[j] = o / (2 * step)
      checkIn[j] = q / (2 * step)
    }
    return RenderedBlend(
      pcm = pcm,
      rate = rate,
      outStartFrame = outStart,
      rawFrames = minOf(rawEnd, start),
      triggerIndex = kT,
      blendEndIndex = kT + lFrames,
      incIndexOffset = incOffset,
      incTail = incTail,
      incTailStartFrame = tailFrom,
      synced = synced,
      stretch = stretch,
      residualsMs = residuals,
      bothAudibleFrames = both,
      checkOut = if (step >= 1) MonoPcm(checkOut, CHECK_RATE) else null,
      checkIn = if (step >= 1) MonoPcm(checkIn, CHECK_RATE) else null,
      beatMs = beatMs,
      report = report + note + " (style ${plan.style}${if (plan.flavour != AutomixPlanner.Flavour.NONE) " ${plan.flavour}" else ""})",
      nextLevel = src.outLevel * src.incLevel,
      played = plan,
    )
  }

  // ---------------------------------------------------------------------------------------------

  /** [atMs]: a beat of the line. */
  class Fit(val period: Double, val rmsMs: Double, val count: Int, val atMs: Double = 0.0)

  /**
   * The tempo of a run of beats: their median spacing, then a straight line through them (each beat
   * numbered by that spacing). Null with fewer than 8 beats or beats too uneven to sync on.
   */
  fun fit(beats: DoubleArray): Fit? {
    if (beats.size < 8) return null
    val gaps = (1 until beats.size).map { beats[it] - beats[it - 1] }
    var period = median(gaps)
    if (period < 250.0 || period > 1_500.0) return null
    // A beat the network added between two (or put a little off) is left out, and the line is
    // drawn again through the rest, numbered by the period just found.
    var keep = beats.toList()
    var rms = 0.0
    var at = beats[0]
    for (pass in 0 until 4) {
      val idx = keep.map { ((it - keep[0]) / period).roundToInt().toDouble() }
      val pts = idx.zip(keep)
      val (a, b) = line(pts)
      period = b
      at = a
      val res = pts.map { (x, y) -> y - (a + b * x) }
      rms = sqrt(res.sumOf { it * it } / res.size)
      val tol = maxOf(30.0, period * 0.12)
      val next = keep.filterIndexed { i, _ -> abs(res[i]) <= tol }
      if (next.size == keep.size || next.size < 8) break
      keep = next
    }
    if (period < 250.0 || period > 1_500.0) return null
    if (keep.size < 8 || keep.size < beats.size * 0.7) return null
    if (rms > 25.0) return null
    return Fit(period, rms, keep.size, at)
  }

  /** The beats (song ms) between [fromMs] and [toMs], from Beat This! in 30 s pieces. */
  private fun beats(
    tracker: BeatTracker?,
    mono: FloatArray,
    startMs: Double,
    fromMs: Double,
    toMs: Double,
    shouldCancel: () -> Boolean = { false },
  ): DoubleArray {
    if (tracker == null || shouldCancel()) return DoubleArray(0)
    val perMs = ANALYSIS_RATE / 1000.0
    val first = ((fromMs - startMs) * perMs).toInt().coerceIn(0, mono.size)
    val last = ((toMs - startMs) * perMs).toInt().coerceIn(first, mono.size)
    val piece = 30 * ANALYSIS_RATE
    val stepLen = 25 * ANALYSIS_RATE
    val found = ArrayList<Double>()
    var s = first
    while (s < last) {
      if (shouldCancel()) return DoubleArray(0)
      val e = minOf(last, s + piece)
      if (e - s < 4 * ANALYSIS_RATE) break
      val t = runCatching { tracker.track(MonoPcm(mono.copyOfRange(s, e), ANALYSIS_RATE), shouldCancel) }.getOrNull()
      if (t != null) {
        val sMs = startMs + s / perMs
        val eMs = startMs + e / perMs
        for (bMs in t.beatsMs) {
          val at = sMs + bMs
          // The edges of a piece are where the network sees least: the next piece covers them.
          if ((s > first && at < sMs + 1_000) || (e < last && at > eMs - 1_000)) continue
          found += at
        }
      }
      if (e == last) break
      s += stepLen
    }
    found.sort()
    val merged = ArrayList<Double>()
    for (x in found) if (merged.isEmpty() || x - merged.last() > 40.0) merged += x else merged[merged.size - 1] = (merged.last() + x) / 2
    return merged.toDoubleArray()
  }

  /** Least squares a + b x. */
  private fun line(pts: List<Pair<Double, Double>>): Pair<Double, Double> {
    if (pts.size < 2) return (pts.firstOrNull()?.second ?: 0.0) to 0.0
    val mx = pts.sumOf { it.first } / pts.size
    val my = pts.sumOf { it.second } / pts.size
    val sxx = pts.sumOf { (it.first - mx) * (it.first - mx) }
    if (sxx < 1e-9) return my to 0.0
    val b = pts.sumOf { (it.first - mx) * (it.second - my) } / sxx
    return (my - b * mx) to b
  }

  fun percentile(xs: List<Double>, q: Double): Double {
    if (xs.isEmpty()) return 0.0
    val s = xs.sorted()
    return s[((s.size - 1) * q).roundToInt().coerceIn(0, s.size - 1)]
  }

  private fun median(xs: List<Double>): Double = percentile(xs, 0.5)

  /** Where most of [xs] are: the mean of those near their median. The tracker's beats fall on steps of 20 ms, and so does a median of them. */
  private fun centre(xs: List<Double>): Double = median(xs).let { m -> xs.filter { abs(it - m) <= 30.0 }.average() }

  /** Stereo at [rate] to mono at the analysis rate (the resampler adds no delay). */
  private fun mono(stereo: FloatArray, rate: Int): FloatArray {
    val frames = stereo.size / 2
    val m = FloatArray(frames) { (stereo[it * 2] + stereo[it * 2 + 1]) * 0.5f }
    return if (rate == ANALYSIS_RATE) m else Resampler(rate, ANALYSIS_RATE, 1).process(m, 0, frames)
  }

  private fun ms(ms: Long, rate: Int): Long = (ms * rate / 1000.0).roundToLong()

  private fun ramp(p: Float, from: Float, to: Float): Float = if (to <= from) (if (p >= to) 1f else 0f) else ((p - from) / (to - from)).coerceIn(0f, 1f)

  private fun smoothstep(x: Float): Float = x * x * (3 - 2 * x)
}
