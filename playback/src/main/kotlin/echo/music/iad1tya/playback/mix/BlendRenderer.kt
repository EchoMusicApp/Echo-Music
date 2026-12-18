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
) {
  /**
   * The next song's own level (linear) in the output: [outLevel] times its level against the
   * outgoing one's. This, not [incLevel], is what the mix sink's own audio of the next song takes
   * (its `nextGain`): a song raised above full scale is bent there, whatever the other song's level.
   */
  val incGain: Float
    get() = outLevel * incLevel

  val outFrames: Int
    get() = out.size / 2
  val incFrames: Int
    get() = inc.size / 2
}

/**
 * A transition rendered ahead, sample for sample what will be heard: from [outStartFrame] of the
 * outgoing song (as decoded) to some seconds of the next song alone after the blend. The audio
 * thread only copies it out.
 *
 * - Frames before [rawFrames] are the outgoing song untouched by the blend, at [outLevel]: the
 *   player's own audio is joined to them (matched by correlation, so how the player labels its
 *   samples does not matter).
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
  /** The outgoing song's level (linear) baked into the render: the player's is at it before the join. */
  val outLevel: Float = 1f,
) {
  val frames: Int
    get() = pcm.size / 2

  /** The next song's frame (as decoded) at buffer frame [index]. */
  fun incomingFrameAt(index: Int): Long = index - incIndexOffset

  fun withNote(note: String) = RenderedBlend(
    pcm, rate, outStartFrame, rawFrames, triggerIndex, blendEndIndex, incIndexOffset, incTail, incTailStartFrame,
    synced, stretch, residualsMs, bothAudibleFrames, checkOut, checkIn, beatMs, report + note, nextLevel, outLevel,
  )
}

/**
 * Renders a transition ahead of time so that its beats are aligned by construction:
 *
 * 1. Both songs come from the decoder the mix uses ([BlendSources]); the look-ahead analysis (of
 *    whatever encode) only planned it: where, how long, which bars land where.
 * 2. The beats of both are found on those exact samples (Beat This!) and their tempos fitted over
 *    the blend. The next song is never stretched: the outgoing one is brought to its tempo (at most
 *    [MAX_STRETCH] off; beyond that, or with no clear beat, a transition that needs no common beat).
 *    It is played faster or slower like a record ([Varispeed]), sample by sample, so its beats in
 *    the render are known by arithmetic.
 * 3. The next song is placed by sample arithmetic on the two beat lists, then to the millisecond on
 *    the kicks.
 * 4. The render is checked segment by segment (kicks, else the whole band, else Beat This! on the
 *    rendered song), and re-placed / re-stretched until p95 <= [TARGET_P95_MS] and max <=
 *    [TARGET_MAX_MS]; otherwise the transition falls back to an echo cut, which lays no beats over.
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
  /** Beats over which the outgoing song's tempo rides to the next one's before the blend. */
  private const val RAMP_BEATS = 16
  /** The untouched part left before the ride, for the player to be matched on. */
  private const val MATCH_ROOM_MS = 5_000L
  /** The next song alone after the blend: time for the player to be moved to it and joined. */
  const val TAIL_MS = 10_000L
  /** How much of the next song is decoded before its planned start (the placement moves it). */
  const val INCOMING_LEAD_MS = 1_000L
  private const val ONSET_LAG_MS = 120L
  /** Beats further apart than this (6 %) never sound together in an echo cut. */
  private const val FAR_TEMPO = 0.06
  /**
   * Full scale: while a render plays, the render is the output (the sink skips its own limiter on
   * it, [MixAudioSink]'s `limitedAhead`), so the limiter here only has to keep a *summed* blend
   * from passing full scale. A song alone is already bent by [amplified] at its own level and stays
   * under full scale, so it must never be turned down: its level at the joins is the player's.
   */
  private const val LIMIT_CEILING = 1f
  private const val END_LAG_MS = 150L
  private const val EXIT_PRE_EXTRA_MS = 14_000L
  private const val EXIT_POST_EXTRA_MS = 22_000L
  /** How far past its planned entry an exit looks for the next song's first line. */
  private const val ENTRY_SEARCH_MS = 24_000L
  /** The voice detector for exits (the phone's Silero); null leaves the plan's points as they are. */
  @Volatile var voices: (() -> echo.music.iad1tya.playback.audio.VocalDetector?) = { BeatAnalyzer.vocals }

  /** The same: a voice-expected blend keeps the stretch tighter so the stretched voice does not move key audibly. */
  const val VOCAL_MAX_STRETCH = 0.035
  const val MAX_STRETCH = 0.06
  /** Tone matching: the most each band is trimmed toward the other song, and the least worth applying. */
  private const val MAX_TILT_DB = 2.5f
  private const val MIN_TILT_DB = 0.15f
  /** Loudness matching: the most the two songs' levels are drawn together over the blend (total dB). */
  private const val MAX_LOUD_MATCH_DB = 3.0
  private const val MIN_LOUD_MATCH_DB = 0.25
  /**
   * Phase lock: the most the outgoing timeline is warped to follow a drifting beat, and the least
   * worth paying a second resampling pass for (under it the beats are already under 3 ms apart).
   */
  private const val MAX_PHASE_WARP_MS = 12.0
  private const val MIN_PHASE_WARP_MS = 2.5
  /**
   * How fast the phase warp may move the outgoing timeline: 0.4 % of speed (4 ms a second). At most
   * 0.07 of a semitone, under where a pitch bend is heard; the residual is followed over a second or
   * two instead of jumping the song's speed at an anchor.
   */
  internal const val MAX_WARP_RATE = 0.004
  const val TARGET_P95_MS = 14.0
  /** Bench only (-Pmix.force=true): keep the closest try whatever it measures, to hear it. */
  @Volatile var benchKeepClosest = false
  /** The bench's tempo ride before a stretched blend, in beats (0: the tempo jumps at the trigger). */
  @Volatile var benchRampBeats = RAMP_BEATS
  const val TARGET_MAX_MS = 20.0
  private const val ANALYSIS_RATE = 22_050
  private const val CHECK_RATE = 16_000
  private const val BLOCK = 64
  private const val TRIES = 5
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
  /** How much sharper than its average a song's folded kick must be to lock a grid on. */
  private const val MIN_SHARPNESS = 2.0
  /** A drift over the blend (ms) worth correcting the stretch for. */
  private const val MIN_DRIFT_MS = 4.0
  /** How far the stretched outgoing song may beat from the next one's period (~10 ms over 16 beats). */
  private const val MAX_GRID_MISMATCH = 0.001
  /** A kick grid this far off the tracker's line (a few hundredths of a ms per beat): not the beat. */
  private const val MAX_GRID_OFF_TRACKER = 0.003
  /** How far uneven beats must agree on a kick grid's phase for its tempo to stand against the analysis'. */
  private const val MIN_UNEVEN_AGREE = 0.6
  private const val MAX_UNEVEN_OFF = 0.008
  /** Close enough to keep when the transition is due before a try reaches the target (ms). */
  private const val NEAR_P95_MS = 15.0
  private const val NEAR_MAX_MS = 25.0
  /** The fade a club blend falls back to when the beats cannot be locked (ms). */
  const val LONG_FADE_MS = 16_000L


  /**
   * How much of the outgoing song before the trigger the caller decodes: [PRE_MS], and for an exit
   * enough more to move it back to the start of a line it fell in the middle of (a verse of 20 s).
   */
  fun preMs(plan: AutomixPlanner.Plan): Long = PRE_MS + if (plan.style == AutomixPlanner.Style.ECHO_OUT) EXIT_PRE_EXTRA_MS else 0L

  /**
   * How long the outgoing song rides to the next one's tempo before the trigger, in ms at
   * [periodMs] (the ride [rampedTimeline] stretches over: [RAMP_BEATS] beats, at most the room
   * between the decoded lead and the player's join).
   */
  fun rideMs(periodMs: Double): Double = minOf(RAMP_BEATS * periodMs, (PRE_MS - MATCH_ROOM_MS).toDouble())

  /** How much of the outgoing song the caller decodes, from [AutomixPlanner.Plan.triggerMs] - [preMs]. */
  fun outLengthMs(plan: AutomixPlanner.Plan): Long =
    preMs(plan) + (plan.overlapMs * (1 + MAX_STRETCH)).toLong() + 3_000L +
      // And after: an exit inside a verse that never pauses moves past its end.
      (if (plan.style == AutomixPlanner.Style.ECHO_OUT) EXIT_POST_EXTRA_MS else 0L)

  /** How much of the next song the caller decodes, from its start - [INCOMING_LEAD_MS]. */
  fun incLengthMs(plan: AutomixPlanner.Plan): Long =
    INCOMING_LEAD_MS + (plan.overlapMs * (1 + MAX_STRETCH) * maxOf(1f, plan.incomingSpeed)).toLong() + TAIL_MS + 3_000L +
      // An exit may land the next song later, on its first line after an intro.
      (if (plan.style == AutomixPlanner.Style.ECHO_OUT) ENTRY_SEARCH_MS else 0L)

  fun render(
    src: BlendSources,
    plan: AutomixPlanner.Plan,
    tracker: BeatTracker?,
    /** Where the outgoing song ends (ms): the player must be moved before it gets there. */
    outSongEndMs: Long,
    log: (String) -> Unit = {},
    /**
     * The transition is due soon: the tries stop and the best one close enough is kept. On the phone
     * a try takes 6-9 s, and a render still refining when the blend came was thrown away whole
     * ("could not be rendered (36296 ms)") with a try under 15 ms already made.
     */
    timeUp: () -> Boolean = { false },
  ): RenderedBlend? {
    val first = renderOnce(src, plan, tracker, outSongEndMs, log, timeUp) ?: return null
    // Listened to before it is played (as musicmix-dj's QA does): a blend louder than either song,
    // or a hole in it, is replaced by the transition that needs no common beat.
    val fault = fault(first) ?: return first
    log("check of the render: $fault")
    val kT = (ms(plan.triggerMs, src.rate) - src.outStartFrame).toInt()
    val second = if (first.synced) unsynced(src, plan, kT, outSongEndMs, "the render failed its check ($fault)") else null
    if (second != null && fault(second) == null) return second
    return first.withNote("; check: $fault")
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

  private fun renderOnce(
    src: BlendSources,
    plan: AutomixPlanner.Plan,
    tracker: BeatTracker?,
    outSongEndMs: Long,
    log: (String) -> Unit,
    timeUp: () -> Boolean,
  ): RenderedBlend? {
    val rate = src.rate
    if (src.outFrames < rate * 2 || src.incFrames < rate * 2) return null
    val kT = (ms(plan.triggerMs, rate) - src.outStartFrame).toInt()
    if (kT < 0 || kT >= src.outFrames) return null
    val outStartMs = src.outStartFrame * 1000.0 / rate
    val incStartMs = src.incStartFrame * 1000.0 / rate
    val loops = plan.outLoop != null || plan.inLoop != null
    val wantsSync = !loops && (plan.style == AutomixPlanner.Style.BEAT_MATCH || plan.style == AutomixPlanner.Style.ECHO_OUT)
    // A voice in the outgoing blend keeps the stretch under VOCAL_MAX_STRETCH: when the plan
    // already stretches it further, the beat tracker (seconds on the phone) would only find beats
    // for a sync that cannot pass, so fall back before it runs (sync() checks the measured tempo).
    val plannedStretch = if (plan.incomingSpeed > 0f) 1.0 / plan.incomingSpeed else 1.0
    if (wantsSync && plan.vocalBlend && abs(plannedStretch - 1.0) > VOCAL_MAX_STRETCH + 0.002) {
      return unsynced(
        src, plan, kT, outSongEndMs,
        "voice in the blend, tempos %.1f %% apart (over %.1f %%)".format(abs(plannedStretch - 1.0) * 100, VOCAL_MAX_STRETCH * 100),
      )
    }
    if (plan.style == AutomixPlanner.Style.CUT && !loops) return asPlanned(src, plan, kT, "a cut on the beat: no common beat needed")
    // A manual style to be played as planned needs neither the beat tracker nor the mono copies
    // (the resampled whole clips were allocated and decoded for nothing).
    if (!wantsSync && !loops && plan.ownCurves) return asPlanned(src, plan, kT, "the style's own curves, as planned")

    var outFit: Fit? = null
    var incFit: Fit? = null
    var outBeats = DoubleArray(0)
    var incBeats = DoubleArray(0)
    var outMono: FloatArray? = null
    var incMono: FloatArray? = null
    if (tracker != null) {
      val om = mono(src.out, rate)
      val im = mono(src.inc, rate)
      outMono = om
      incMono = im
      val incSpan = plan.overlapMs * maxOf(1f, plan.incomingSpeed) * (1 + MAX_STRETCH)
      outBeats = beats(tracker, om, outStartMs, plan.triggerMs - 4_000.0, plan.triggerMs + plan.overlapMs + 1_000.0)
      incBeats = beats(tracker, im, incStartMs, plan.incomingStartMs - 1_000.0, plan.incomingStartMs + incSpan + 1_000.0)
      // The tempo itself comes from the grids (folded onsets); here only roughly, so beats a little
      // uneven (a fill, a beat the network doubled) still give it by their median spacing.
      // The analysis' tempo, for when the beats are too uneven for a line: their median gap alone
      // read 145.7 bpm on a 141 bpm song, and the pair was refused as "7.9 % apart".
      val outHint = (plan.overlapMs * plan.beatFraction).toDouble().takeIf { it in 250.0..1_500.0 }
      val incHint = outHint?.let { it * plan.incomingSpeed }
      outFit = fit(outBeats) ?: roughFit(outBeats, outHint)
      incFit = fit(incBeats) ?: roughFit(incBeats, incHint)
    }
    if (tracker != null) {
      fun info(b: DoubleArray, f: Fit?) =
        "${b.size} beats" + (f?.let { ", %.1f ms apart (%.1f bpm), off the line by %.1f ms rms".format(it.period, 60_000 / it.period, it.rmsMs) } ?: ", no steady tempo")
      log("beats on the decoded audio: outgoing ${info(outBeats, outFit)}; next ${info(incBeats, incFit)}")
    }
    val bothBeat = outFit != null && incFit != null
    if (wantsSync) {
      if (outFit == null || incFit == null) {
        return unsynced(src, plan, kT, outSongEndMs, "no clear beat on the decoded audio (${if (outFit == null) "outgoing" else "next"} song)")
      }
      val synced = sync(src, plan, kT, tracker, outMono!!, incMono!!, outBeats, incBeats, outFit, incFit, outSongEndMs, log, timeUp)
      return synced.first ?: unsynced(src, plan, kT, outSongEndMs, synced.second)
    }
    if (loops || (plan.style == AutomixPlanner.Style.SMOOTH && bothBeat && !plan.ownCurves)) {
      return echoCut(src, plan, outSongEndMs, if (loops) "a looped transition is not rendered: echo cut" else "two beats not to be laid over each other: echo cut")
    }
    return asPlanned(src, plan, kT, "no common beat to keep: as planned, at its own tempo")
  }

  // ---------------------------------------------------------------------------------------------

  private fun sync(
    src: BlendSources,
    plan: AutomixPlanner.Plan,
    kT: Int,
    tracker: BeatTracker?,
    outMono: FloatArray,
    incMono: FloatArray,
    outBeats: DoubleArray,
    incBeats: DoubleArray,
    outFit: Fit,
    incFit: Fit,
    outSongEndMs: Long,
    log: (String) -> Unit,
    timeUp: () -> Boolean,
  ): Pair<RenderedBlend?, String> {
    val rate = src.rate
    // The next song's beat as the outgoing one's counts it (one may be tracked at half time).
    val m = listOf(0.5, 1.0, 2.0).minByOrNull { abs(outFit.period / (incFit.period * it) - 1) }!!
    val pIn = incFit.period * m
    var r = outFit.period / pIn
    val stretchCap = if (plan.vocalBlend) VOCAL_MAX_STRETCH else MAX_STRETCH
    if (abs(r - 1) > stretchCap) {
      return null to
        if (plan.vocalBlend) "tempos %.1f %% apart (over %.1f %% with a voice in the blend)".format(abs(r - 1) * 100, stretchCap * 100)
        else "tempos %.1f %% apart (over %.0f %%)".format(abs(r - 1) * 100, stretchCap * 100)
    }
    var beats = ((plan.overlapMs / outFit.period).roundToInt() / 4 * 4).coerceAtLeast(8)
    // The player keeps playing the outgoing song through the blend at its own tempo: it must not
    // reach the end before it is moved to the next one.
    while (beats > 8 && plan.triggerMs + beats * pIn + HANDOVER_SLACK_MS > outSongEndMs) beats = (beats / 2) / 4 * 4
    if (plan.triggerMs + beats * pIn + HANDOVER_SLACK_MS > outSongEndMs) return null to "no room for the blend before the outgoing song ends"
    val lFrames = (beats * pIn * rate / 1000).roundToInt()
    val lMs = lFrames * 1000.0 / rate
    val tFrame = src.outStartFrame + kT
    val sFrame = ms(plan.incomingStartMs, rate)
    val kTMs = kT * 1000.0 / rate
    val incStartMs = src.incStartFrame * 1000.0 / rate
    if (sFrame - src.incStartFrame + lFrames + rate > src.incFrames) return null to "the next song's decode is too short"

    fun outIndex(bMs: Double, r: Double): Double {
      val b = bMs * rate / 1000
      return if (b < tFrame) b - src.outStartFrame else kT + (b - tFrame) / r
    }
    fun incIndex(cMs: Double, delta: Double): Double = kT + (cMs * rate / 1000 - sFrame) + delta
    /** The next song's time (ms) at output frame [k]. */
    fun incMsAt(k: Double, delta: Double): Double = (sFrame + (k - kT) - delta) * 1000.0 / rate

    // Placement from the two beat lists: each of the next song's beats on the nearest outgoing one.
    val placed = outBeats.map { outIndex(it, r) }
    val near =
      incBeats
        .map { incIndex(it, 0.0) }
        .filter { it >= kT && it <= kT + lFrames }
        .mapNotNull { x -> placed.minByOrNull { abs(it - x) }?.let { x - it } }
    if (near.size < 4) return null to "too few beats in the blend to place the next song on"
    var delta = -median(near)
    val planned = delta

    // Each song's own grid, to the hundredth of a millisecond per beat: its kick attacks folded on
    // the beat, the period that folds them sharpest, the steepest rise of the folded kick as the
    // beat. The beat tracker only said where the beats roughly are (its tempo is a few tenths of a
    // millisecond per beat off, which over a long blend walks the kicks 20-30 ms apart).
    val tMs = tFrame * 1000.0 / rate
    val sMs = sFrame * 1000.0 / rate
    val gOut = grid(outMono, src.outStartFrame * 1000.0 / rate, tMs - 8_000, tMs + lMs * r + 500, outFit.period, outBeats)
    val gIn = grid(incMono, incStartMs, sMs - 500, sMs + lMs + 500, pIn, if (m == 1.0) incBeats else incBeats.filterIndexed { i, _ -> m < 1 || i % 2 == 0 }.toDoubleArray())
    log(
      "grids: outgoing " + (gOut?.let { "%.3f ms (%.1fx sharp, kick %+.0f ms from the tracker's beat, tracker agree %.2f)".format(it.period, it.sharpness, it.kickAfterBeatMs, it.agree) } ?: "none") +
        ", next " + (gIn?.let { "%.3f ms (%.1fx sharp, kick %+.0f ms from the tracker's beat, tracker agree %.2f)".format(it.period, it.sharpness, it.kickAfterBeatMs, it.agree) } ?: "none"),
    )
    // A side whose kick does not fold (a rolling or broken kick, a stretch with little of it): its
    // grid from the beat tracker's beats instead, when they agree on one phase. The checked tries
    // below still decide whether the blend locks; refusing here sent half the techno pairs to a fade.
    // A kick that folds, but to a tempo off the line through the beat tracker's beats (YumaPlayer's
    // local grid, least squares over the beats near the blend): it folded something else, the
    // off-beat bass of a thin outro ("Runaway": 499.2 ms against the tracker's 495.7, 43 beats 7.9 ms
    // off the line, the stretch then 1.3 % off the next song). The line's tempo is the one then.
    // With no line to compare with (beats too uneven for one), a fold away from the analysis' tempo
    // counts only if the beats agree on it: "Mambolosco" folded at 480.3 ms with its beats at 0.38
    // on it, against 471.5 measured over the whole song, and the stretch came out 1.4 % off; and
    // never far from it ("Icy Subzero": 974 ms for two beats of 480).
    fun onLine(g: Grid, f: Fit, p: Double) = abs(g.period / p - 1) <= (if (f.rmsMs.isNaN() && g.agree >= MIN_UNEVEN_AGREE) MAX_UNEVEN_OFF else MAX_GRID_OFF_TRACKER)
    val outOk = gOut?.takeIf { it.sharpness >= MIN_SHARPNESS && onLine(it, outFit, outFit.period) }
    val inOk = gIn?.takeIf { it.sharpness >= MIN_SHARPNESS && onLine(it, incFit, pIn) }
    val gOutUsed = outOk ?: trackerGrid(outBeats, gOut?.takeIf { onLine(it, outFit, outFit.period) }?.period ?: outFit.period, tMs - 8_000, tMs + lMs * r + 500)
    val gInUsed = inOk ?: trackerGrid(incBeats, gIn?.takeIf { onLine(it, incFit, pIn) }?.period ?: pIn, sMs - 500, sMs + lMs + 500)
    if (gOutUsed !== gOut || gInUsed !== gIn) {
      log("grids from the beat tracker: outgoing " + (gOutUsed?.let { "%.3f ms (agree %.2f)".format(it.period, it.agree) } ?: "none") +
        ", next " + (gInUsed?.let { "%.3f ms (agree %.2f)".format(it.period, it.agree) } ?: "none"))
    }
    if (gOutUsed == null || gInUsed == null) {
      return null to "no steady kick to lock the two grids on"
    }
    return syncOnGrids(src, plan, kT, tracker, outMono, incMono, outBeats, incBeats, outFit, incFit, outSongEndMs, log, timeUp, gOutUsed, gInUsed, m, pIn, beats, lFrames, lMs, tFrame, sFrame, kTMs, incStartMs, delta, planned)
  }

  /** The beat tracker's beats between [from] and [to] on [period]: their phase, if they agree on one. */
  private fun trackerGrid(beats: DoubleArray, period: Double, from: Double, to: Double): Grid? {
    val inWindow = beats.filter { it >= from && it <= to }
    if (inWindow.size < 16) return null
    var sx = 0.0
    var sy = 0.0
    for (t in inWindow) {
      val ang = 2 * Math.PI * ((t - from) % period) / period
      sx += kotlin.math.cos(ang)
      sy += kotlin.math.sin(ang)
    }
    val agree = kotlin.math.sqrt(sx * sx + sy * sy) / inWindow.size
    if (agree < 0.7) return null
    val near = ((kotlin.math.atan2(sy, sx) / (2 * Math.PI) * period) + period) % period
    return Grid(period, from + near, 0.0, agree = agree)
  }

  private fun syncOnGrids(
    src: BlendSources,
    plan: AutomixPlanner.Plan,
    kT: Int,
    tracker: BeatTracker?,
    outMono: FloatArray,
    incMono: FloatArray,
    outBeats: DoubleArray,
    incBeats: DoubleArray,
    outFit: Fit,
    incFit: Fit,
    outSongEndMs: Long,
    log: (String) -> Unit,
    timeUp: () -> Boolean,
    gOut: Grid,
    gIn: Grid,
    m: Double,
    pIn: Double,
    beats: Int,
    lFrames: Int,
    lMs: Double,
    tFrame: Long,
    sFrame: Long,
    kTMs: Double,
    incStartMs: Double,
    delta0: Double,
    trackerPlaced: Double,
  ): Pair<RenderedBlend?, String> {
    val rate = src.rate
    var r: Double
    var delta = delta0
    var planned = trackerPlaced
    val tMs = tFrame * 1000.0 / rate
    val sMs = sFrame * 1000.0 / rate
    fun outIndex(bMs: Double, r: Double): Double {
      val b = bMs * rate / 1000
      return if (b < tFrame) b - src.outStartFrame else kT + (b - tFrame) / r
    }
    fun incIndex(cMs: Double, delta: Double): Double = kT + (cMs * rate / 1000 - sFrame) + delta
    r = gOut.period / gIn.period
    val stretchCap = if (plan.vocalBlend) VOCAL_MAX_STRETCH else MAX_STRETCH
    if (abs(r - 1) > stretchCap) {
      return null to
        if (plan.vocalBlend) "tempos %.1f %% apart (over %.1f %% with a voice in the blend)".format(abs(r - 1) * 100, stretchCap * 100)
        else "tempos %.1f %% apart (over %.0f %%)".format(abs(r - 1) * 100, stretchCap * 100)
    }
    // The phase is the beat tracker's, not the folded low band's steepest rise: on a rolling bass
    // ("Rampage") that rise is the off-beat bass note, half a beat from the kick, and kick on "kick"
    // put the blends 20-50 ms further off by both independent measures (tried, Dec 2026).
    val outPhase = gOut.beatMs
    val inPhase = gIn.beatMs
    run {
      // The next song's grid beat nearest its start, where the beat tracker placed it; the outgoing
      // grid beat nearest that point: the next song moved onto it (less than half a beat).
      val c = inPhase + ((sMs - inPhase) / gIn.period).roundToInt() * gIn.period
      val x = incIndex(c, delta)
      val at = tMs + (x - kT) * r * 1000.0 / rate
      val b = outPhase + ((at - outPhase) / gOut.period).roundToInt() * gOut.period
      val y = kT + (b - tMs) / r * rate / 1000.0
      delta += y - x
    }
    // The grids only refine where the tracker put the next song (a few ms). Moved by more than a
    // quarter beat, the two did not agree on which pulse is the beat: not blended then.
    val shiftMs = (delta - planned) * 1000.0 / rate
    // Where either song's beats did not keep to a line, the beat tracker's placement (one beat list
    // against the other) is the one not to trust: a song read at 190 bpm placed the next one a
    // third of a beat off. The grids (its beats folded over the whole blend) place it then, and the
    // checked tries below decide whether it locks.
    val trackerTrusted = !outFit.rmsMs.isNaN() && !incFit.rmsMs.isNaN()
    if (!trackerTrusted && abs(shiftMs) > gIn.period / 4) {
      log("placed on the grids, %+.0f ms from the beat tracker (its beats are uneven)".format(shiftMs))
      planned = delta
    }
    if (abs(shiftMs) > gIn.period / 4 && trackerTrusted) {
      return null to "the kick grids moved the next song %+.0f ms from the beat tracker (over a quarter beat)".format(shiftMs)
    }
    // The tempo change is not a jump at the trigger: the outgoing song rides to the next one's tempo
    // over the 16 beats before it, the way a DJ moves the pitch fader ("the passage is too quick").
    val rampIn = if (abs(r - 1) < 0.003) 0 else minOf((benchRampBeats * outFit.period * rate / 1000).toInt(), kT - (MATCH_ROOM_MS * rate / 1000).toInt()).coerceAtLeast(0)
    var rampOut = rampIn
    var rampShift = 0L
    fun timeline(r: Double): FloatArray {
      val t = rampedTimeline(src, kT, r, lFrames + 3 * rate, rampIn)
      rampOut = t.second
      rampShift = (t.second - rampIn).toLong()
      return t.first
    }
    var tl = timeline(r)
    var tl22 = mono(tl, rate)
    // The stretch as it came out: the outgoing grid on the rendered song should beat at the next one's.
    // Read again on the render it must beat at the next song's period: where it does not, one of the
    // two grids was read wrong (a song with no clear kick), and the blend would drift apart.
    grid(tl22, 0.0, kTMs, kTMs + lMs, gIn.period, outBeats.map { kTMs + (it - tMs) / r }.toDoubleArray())?.let {
      val off = it.period / gIn.period - 1
      log("stretched outgoing grid: %.3f ms (wanted %.3f, %.1fx sharp)".format(it.period, gIn.period, it.sharpness))
      // A grid with no clear kick (under [MIN_SHARPNESS]) is no measure: it read 0.9 % off on a sung
      // EDM track the beat tracker had at a steady 121 bpm. The checked tries below decide then.
      // Nor is it where the outgoing kick did not fold before the stretch either (its grid is the
      // tracker's): the same thin kick read again ("Runaway": +0.39 % on a stretch the tracker had right).
      if (abs(off) > MAX_GRID_MISMATCH && it.sharpness >= MIN_SHARPNESS && gOut.sharpness >= MIN_SHARPNESS) {
        return null to "the stretched song beats %.2f %% off the next one's grid".format(off * 100)
      }
    }

    // The next song's beats as its grid lays them (it is not stretched): its own beat-tracker list
    // is a few ms off beat by beat, and on a song with few clear beats off by tens, which the check
    // then read as the blend being off and "corrected" away from where the kicks meet. Only when that
    // list kept to a line, though: the grid's phase comes from it, and from a list that does not (a
    // tempo read from the median gap alone) the grid can be a third of a beat off, and the check
    // would then only agree with itself. There the list itself is the reference, as before.
    val inGrid = if (incFit.rmsMs.isNaN()) incBeats.toList() else run {
      val k0 = ((sMs - 1_000 - gIn.beatMs) / gIn.period).toInt()
      val k1 = ((sMs + lMs + 1_000 - gIn.beatMs) / gIn.period).toInt()
      (k0..k1).map { gIn.beatMs + it * gIn.period }
    }
    var residuals = DoubleArray(0)
    var how = ""
    var accepted = false
    var renderedR = r
    // The beat tracker on the rendered outgoing timeline: when a retry only moves the next song
    // (delta) the outgoing audio is the same, so its beats are reused instead of running the
    // neural tracker again on the whole clip (seconds on the phone for every try).
    var checkTl: FloatArray? = null
    var checkRendered = DoubleArray(0)
    // The best try that passed, kept for when a refinement after it only made things worse.
    var best: Triple<Double, Double, Pair<DoubleArray, String>>? = null
    var bestPoints: List<Pair<Double, Double>> = emptyList()
    var bestP95 = Double.MAX_VALUE
    // The best try close to the target, kept only when time runs out before one passes.
    var closest: Triple<Double, Double, Pair<DoubleArray, String>>? = null
    var closestPoints: List<Pair<Double, Double>> = emptyList()
    var acceptedPoints: List<Pair<Double, Double>> = emptyList()
    var nearP95 = Double.MAX_VALUE
    for (attempt in 0 until TRIES) {
      if (renderedR != r) {
        tl = timeline(r)
        tl22 = mono(tl, rate)
        renderedR = r
      }
      // Checked on the render itself: the beat tracker on the outgoing song as stretched and laid
      // out, against the next song's beats where they now fall, averaged four beats at a time (one
      // beat of it is ~10 ms off; four, ~5).
      if (checkTl !== tl22) {
        checkTl = tl22
        checkRendered = renderedBeats(tracker, tl22, kTMs, lMs)
      }
      val check =
        trackerCheck(checkRendered, kTMs, lMs, gIn.period, inGrid.map { incIndex(it, delta) * 1000.0 / rate })
          ?: return null to "too few beats in the render to check"
      residuals = check.second.map { it.second }.toDoubleArray()
      how = check.first
      // On a long blend (six segments or more) one segment may be the tracker's miss (a fill, a
      // break bar): the p95 is read without the worst one, which must still stay under the max.
      val sortedAbs = residuals.map { abs(it) }.sorted()
      val p95 = percentile(if (sortedAbs.size >= 6) sortedAbs.dropLast(1) else sortedAbs, 0.95)
      val max = residuals.maxOf { abs(it) }
      val (a, b) = line(check.second)
      val tMid = check.second.map { it.first }.average()
      val mean = a + b * tMid
      val drift = b * lMs
      val pass = p95 <= TARGET_P95_MS && max <= TARGET_MAX_MS
      log(
        "blend render: try ${attempt + 1}: ${residuals.size} segments ($how): p95 %.1f max %.1f ms, mean %+.1f, drift %+.1f ms over the blend".format(p95, max, mean, drift),
      )
      if (pass && p95 < bestP95) {
        bestP95 = p95
        best = Triple(r, delta, residuals to how)
        bestPoints = check.second
      }
      if ((benchKeepClosest || (p95 <= NEAR_P95_MS && max <= NEAR_MAX_MS)) && p95 < nearP95) {
        nearP95 = p95
        closest = Triple(r, delta, residuals to how)
        closestPoints = check.second
      }
      if (pass && (abs(mean) < 2.0 && (abs(drift) < MIN_DRIFT_MS || residuals.size < 3) || attempt == TRIES - 1)) {
        accepted = true
        acceptedPoints = check.second
        break
      }
      if (attempt == TRIES - 1) break
      if ((best != null || closest != null) && timeUp()) {
        log("blend render: the transition is close, no more tries")
        break
      }
      if (timeUp()) {
        // No try close enough to keep, and none can finish before the transition is due: give
        // up now so the fallback still has time instead of timing the whole render out.
        log("blend render: out of time before the transition is close")
        break
      }
      // The next song late by [mean] ms: earlier by as much. Later and later through the blend (a
      // drift, read over three segments or more): the outgoing song plays its beats too fast, so it
      // is stretched a little less, and rendered again. An offset alone left the same p95 on every
      // try when the residual was a drift.
      delta -= mean * rate / 1000
      if (abs(drift) >= MIN_DRIFT_MS && residuals.size >= 3) {
        // Half of it: the drift read over three or four segments is noisy, and the whole of it
        // overshot, flipping its sign from one try to the next.
        r = (r * (1 - b / 2)).coerceIn(1 - stretchCap, 1 + stretchCap)
      }
    }
    if (!accepted) best?.let { (bR, bDelta, bRes) ->
      r = bR
      delta = bDelta
      residuals = bRes.first
      how = bRes.second
      acceptedPoints = bestPoints
      if (renderedR != r) tl = timeline(r)
      accepted = true
      log("blend render: kept the best try that passed, p95 %.1f ms".format(bestP95))
    }
    if (!accepted && (timeUp() || benchKeepClosest)) closest?.let { (bR, bDelta, bRes) ->
      r = bR
      delta = bDelta
      residuals = bRes.first
      how = bRes.second
      acceptedPoints = closestPoints
      if (renderedR != r) tl = timeline(r)
      accepted = true
      log("blend render: out of time, kept the closest try, p95 %.1f ms".format(nearP95))
    }
    if (!accepted) {
      return null to "beats still %.1f ms apart (p95) after $TRIES tries".format(percentile(residuals.map { abs(it) }, 0.95))
    }
    // Grids and check together only refine where the tracker put it (a few ms): moved over a quarter
    // beat, they chased another pulse ("The Portal" into "Rampage", 152 ms, heard off).
    val movedMs = (delta - planned) * 1000.0 / rate
    if (abs(movedMs) > gIn.period / 4) {
      return null to "the next song moved %+.0f ms from where the beat tracker put it (over a quarter beat)".format(movedMs)
    }
    // A beat that wavers within the blend (tempo breathing, a fill, a slightly uneven grid) leaves
    // a residual curve after the fixed stretch: warp the outgoing timeline a few ms along the
    // measured segments so it stays on the next song's beat all the way through. The anchors zero
    // the residuals they were measured at, linearly in between; no second beat-tracker pass.
    val sorted = residuals.map { abs(it) }
    val residualMax = sorted.maxOrNull() ?: 0.0
    var warpNote = ""
    val warp = buildPhaseWarp(acceptedPoints, lMs)
    if (warp != null) {
      applyPhaseWarp(src, kT, r, tl, kT + lFrames + 3 * rate, rampIn, rate, warp)
      warpNote = "; phase warp %.1f ms joined (was up to %.1f ms off)".format(warp.maxShiftMs, residualMax)
      log("blend render: phase warp applied, max %.1f ms (was %.1f ms off)".format(warp.maxShiftMs, residualMax))
    }
    val incOffset = (kT - sFrame + delta).roundToLong()
    val curves = { p: Float -> AutomixPlanner.mixAt(plan, p) }
    val echoFrames =
      if (plan.style == AutomixPlanner.Style.ECHO_OUT || plan.flavour == AutomixPlanner.Flavour.ECHO_FADE || plan.fx == AutomixPlanner.Fx.ECHO) (pIn * rate / 1000 / 2).toInt() else 0
    val report =
      "synced on the decoded audio: outgoing x%.4f, next song x1.0000; placed by the beat tracker, then %+.1f ms onto the kick grids; $beats beats; %d segments ($how): p50 %.1f p95 %.1f max %.1f ms".format(
        r, (delta - planned) * 1000.0 / rate,
        residuals.size, percentile(sorted, 0.5), percentile(sorted, 0.95), residualMax,
      ) + "; fx ${plan.fx.name.lowercase()}" + (plan.crossmix?.let { "; style ${it.label}" } ?: "")
    val rideNote = if (rampIn > 0) "; tempo ridden over the %d beats before".format(benchRampBeats) else ""
    return mix(src, plan, tl, kT, lFrames, incOffset, curves, echoFrames, synced = true, stretch = r, residuals = residuals, beatMs = pIn, report = report + warpNote + rideNote, rawEnd = kT - rampOut, outStart = src.outStartFrame + rampShift) to report + warpNote + rideNote
  }

  /** The beat tracker's beats on the rendered outgoing timeline, around the blend (output ms). */
  private fun renderedBeats(tracker: BeatTracker?, tl22: FloatArray, kTMs: Double, lMs: Double): DoubleArray =
    beats(tracker, tl22, 0.0, maxOf(0.0, kTMs - 2_000), kTMs + lMs + 1_000)

  /**
   * The next song's beats (output ms) against the beat tracker's on the rendered outgoing song: how
   * much later each lands, averaged per 4 beats. With (segment middle from the trigger, ms late).
   */
  private fun trackerCheck(
    rendered: DoubleArray,
    kTMs: Double,
    lMs: Double,
    beatMs: Double,
    incOut: List<Double>,
  ): Pair<String, List<Pair<Double, Double>>>? {
    val pairs =
      incOut
        .filter { it >= kTMs && it <= kTMs + lMs }
        .mapNotNull { x -> rendered.minByOrNull { abs(it - x) }?.takeIf { abs(it - x) < beatMs / 4 }?.let { (x - kTMs) to (x - it) } }
    if (pairs.size < 8) return null
    // Eight beats a mean: one beat of the tracker is ~10 ms off, eight ~3.5. The grid is a straight
    // line through the blend (the stretch is checked on its own), so nothing moves within eight beats.
    val seg = 8 * beatMs
    val out =
      pairs
        .groupBy { (it.first / seg).toInt() }
        .values
        .filter { it.size >= 2 }
        .map { g -> g.map { it.first }.average() to g.map { it.second }.average() }
    return if (out.size >= 2) "beat tracker, 8-beat means" to out else null
  }

  /** A song's beat grid: [period] ms, a beat at [beatMs] (song time), how sharp its kicks fold. */
  class Grid(
    val period: Double,
    val beatMs: Double,
    val sharpness: Double,
    /** Where the folded kick's attack falls (song time). */
    val kickMs: Double = beatMs,
    /** How well the beat tracker's beats agree on [beatMs]: 1, all of them on it. */
    val agree: Double = 1.0,
  ) {
    /** The kick's attack after the tracker's beat (ms, within half a beat either way). */
    val kickAfterBeatMs: Double
      get() = ((kickMs - beatMs) % period + 1.5 * period) % period - period / 2
  }

  /**
   * The grid of [mono] (analysis rate, starting at song time [startMs]) between [fromMs] and [toMs]:
   * the period near [periodGuess] that folds its kick attacks sharpest, and the steepest rise of the
   * folded kick near where [beats] (the beat tracker's) fall, as its beat.
   */
  private fun grid(mono: FloatArray, startMs: Double, fromMs: Double, toMs: Double, periodGuess: Double, beats: DoubleArray): Grid? {
    val from = maxOf(fromMs, startMs + 150.0)
    val to = minOf(toMs, startMs + mono.size * 1000.0 / ANALYSIS_RATE - 10.0)
    if (to - from < 8 * periodGuess) return null
    // The kick band first; where the kick is thin (rap, pop: the snare and the hats carry the beat),
    // the whole band. Whichever folds sharper.
    var p = 0.0
    var prof = DoubleArray(0)
    for (band in listOf(150.0, 8_000.0)) {
      val o = kickRise(mono, ANALYSIS_RATE, startMs, from, to - from, band) ?: continue
      fun best(centre: Double, step: Double, n: Int): Pair<Double, Int> {
        val i = (-n..n).maxByOrNull { sharpness(fold(o, centre * (1 + it * step))) }!!
        return centre * (1 + i * step) to i
      }
      // At the edge of the search the onsets fold no sharper there than anywhere: no tempo to trust.
      val (coarse, ci) = best(periodGuess, 0.001, 20)
      if (abs(ci) == 20) continue
      val mid = best(coarse, 0.0001, 10).first
      val fine = best(mid, 0.00002, 5).first
      val f = fold(o, fine)
      if (sharpness(f) > sharpness(prof)) {
        p = fine
        prof = f
      }
    }
    if (prof.isEmpty()) return null
    // The phase: the beat tracker's beats averaged on that period (each ~10 ms off, a few ms over
    // twenty). Not the folded kick's steepest rise: two kicks are built differently (one's attack
    // above the kick band, another's loudest rise a bass note after it), and on such a pair the
    // rises sat 40 ms from where the beats are heard.
    val inWindow = beats.filter { it >= from && it <= to }
    if (inWindow.size < 8) return null
    var sx = 0.0
    var sy = 0.0
    for (t in inWindow) {
      val ang = 2 * Math.PI * ((t - from) % p) / p
      sx += kotlin.math.cos(ang)
      sy += kotlin.math.sin(ang)
    }
    val near = ((kotlin.math.atan2(sy, sx) / (2 * Math.PI) * p) + p) % p
    // How well the tracker's beats agree on that phase (1: all on it).
    val agree = kotlin.math.sqrt(sx * sx + sy * sy) / inWindow.size
    // The folded kick's attack: where its rise is steepest.
    val kick = prof.indices.maxByOrNull { prof[it] }!! * p / prof.size
    return Grid(p, from + near, sharpness(prof), from + kick, agree)
  }

  /**
   * The rises of [x]'s kick band (two-pole low pass at 150 Hz, energy over ~2 ms, its log) from
   * song time [fromMs] for [lenMs], on a [HOP_MS] grid; the filters run 100 ms ahead to settle.
   */
  private fun kickRise(x: FloatArray, sr: Int, startMs: Double, fromMs: Double, lenMs: Double, lowPassHz: Double = 150.0): DoubleArray? {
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
    val b0 = (1 - cw) / 2 / a0
    val b1 = (1 - cw) / a0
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
    val out = DoubleArray(hops)
    var prev = Double.NaN
    for (k in 0 until hops) {
      val v = kotlin.math.ln(env[first + (k * perHop).toInt() - warmFrom] + 1e-10)
      out[k] = if (prev.isNaN()) 0.0 else maxOf(0.0, v - prev)
      prev = v
    }
    return out
  }

  /** [o] folded on [period] ms (bins of [HOP_MS]), lightly smoothed. */
  private fun fold(o: DoubleArray, period: Double): DoubleArray {
    val nb = (period / HOP_MS).roundToInt().coerceAtLeast(4)
    val p = DoubleArray(nb)
    for (k in o.indices) {
      val ph = (k * HOP_MS) % period
      p[((ph / period) * nb).toInt().coerceAtMost(nb - 1)] += o[k]
    }
    return DoubleArray(nb) { (p[(it - 1 + nb) % nb] + 2 * p[it] + p[(it + 1) % nb]) / 4 }
  }

  private fun sharpness(prof: DoubleArray): Double {
    if (prof.isEmpty()) return 0.0
    val mean = prof.average()
    return if (mean <= 1e-12) 0.0 else prof.max() / mean
  }


  /**
   * The frame of the outgoing song's decoded audio ([BlendSources.out]) that output frame [j] of
   * the outgoing timeline reads at stretch [r], with the tempo ride over [rampIn] frames before the
   * trigger [kT]: the one mapping [rampedTimeline] and [outgoingTimeline] draw from, so the phase
   * warp reads the unwarped source at a shifted position without a second formula.
   */
  internal fun outgoingSourceAt(j: Double, kT: Int, r: Double, rampIn: Int): Double {
    if (rampIn <= 0 || abs(r - 1) < 1e-9) return if (j < kT) j else kT + (j - kT) * r
    if (j >= kT) return kT + (j - kT) * r
    val g = (r - 1) / rampIn
    val rampOut = (ln(r) / g).roundToInt()
    val rideStart = kT - rampOut
    return if (j >= rideStart) (kT - rampIn) + (r * kotlin.math.exp(g * (j - kT)) - 1) / g else j + (rampOut - rampIn)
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
    for (j in rideStart until kT + after) Varispeed.frame(src.out, outgoingSourceAt(j.toDouble(), kT, r, rampIn), tl, j)
    return tl to rampOut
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
    for (j in kT until total) Varispeed.frame(src.out, outgoingSourceAt(j.toDouble(), kT, r, 0), tl, j)
    return tl
  }

  /**
   * A transition whose beats could not be locked: a club blend (techno, house: long phrases, a kick
   * on every beat) becomes a long fade, the next song coming in under the outgoing one and taking its
   * bass halfway, never both kicks full at once; anything else the echo cut. The quick echo cut on a
   * techno record, a few beats from the end, was the fallback heard most and sounded worst.
   */
  private fun unsynced(src: BlendSources, plan: AutomixPlanner.Plan, kT: Int, outSongEndMs: Long, why: String): RenderedBlend? =
    // A song that sings goes underwater, each at its own tempo, whatever was planned: long, filtered,
    // the switch where the next one starts to sing. Never the echo cut ("very fast, odd").
    if (plan.underwater || (plan.sung && !plan.club && plan.flavour == AutomixPlanner.Flavour.NONE)) asPlanned(src, apart(plan), kT, "$why: underwater at their own tempos")
    else if (plan.ownCurves) asPlanned(src, plan.copy(incomingSpeed = 1f), kT, "$why: fade at their own tempos")
    else if (plan.club) longFade(src, plan, kT, outSongEndMs, "$why: long fade") ?: echoCut(src, plan, outSongEndMs, "$why: echo cut")
    else echoCut(src, plan, outSongEndMs, "$why: echo cut")

  /** [plan] as an underwater hand-over with nothing stretched: the next song still reaches its cue at the switch. */
  private fun apart(plan: AutomixPlanner.Plan): AutomixPlanner.Plan {
    val cue = if (!plan.underwater && plan.dropOnCue) 1f else plan.bassSwapAt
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
      lineEndsAt = plan.lineEndsAt * plan.overlapMs / len,
      incomingStartMs = (plan.incomingStartMs + before * plan.incomingSpeed - before).roundToLong(),
    )
  }

  /**
   * Both songs at their own tempo from the planned point, over up to [LONG_FADE_MS]: the next one
   * fades in thin and with no bass, the basses swap at the middle (the outgoing one loses its own a
   * little before), then the outgoing song thins out and fades away.
   */
  private fun longFade(src: BlendSources, plan: AutomixPlanner.Plan, kT: Int, outSongEndMs: Long, why: String): RenderedBlend? {
    val rate = src.rate
    val roomMs = outSongEndMs - plan.triggerMs - HANDOVER_SLACK_MS
    val availMs = (src.outFrames - kT) * 1000L / rate - 1_000L
    val lenMs = minOf(LONG_FADE_MS, plan.overlapMs, roomMs, availMs)
    if (lenMs < 6_000L) return null
    val lFrames = ms(lenMs, rate).toInt()
    val incOffset = kT - ms(plan.incomingStartMs, rate)
    if (ms(plan.incomingStartMs, rate) < src.incStartFrame) return null
    val curves = { p: Float ->
      AutomixPlanner.Mix(
        outGain = 1f - smoothstep(ramp(p, 0.45f, 1f)),
        inGain = smoothstep(ramp(p, 0f, 0.5f)),
        outBassCut = smoothstep(ramp(p, 0.35f, 0.5f)),
        outHighPass = 0.5f * smoothstep(ramp(p, 0.5f, 1f)),
        inBassCut = 1f - smoothstep(ramp(p, 0.5f, 0.56f)),
        inHighPass = 0.4f * (1f - smoothstep(ramp(p, 0f, 0.5f))),
      )
    }
    val tl = outgoingTimeline(src, kT, 1.0, lFrames + 3 * rate)
    return mix(
      src, plan, tl, kT, lFrames, incOffset, curves, 0,
      synced = false, stretch = 1.0, residuals = DoubleArray(0), beatMs = (plan.overlapMs * plan.beatFraction).toDouble().coerceIn(250.0, 1_500.0),
      // Not a format string with the reason in it: "tempos 7.9 % apart" broke it.
      report = why + " over %.1f s".format(lenMs / 1000.0),
    )
  }

  /**
   * The outgoing song echoes out on its last beat before the planned landing point and the next
   * song starts there, on that point of its own: nothing of the two beats is laid over the other.
   */
  private fun echoCut(src: BlendSources, plan: AutomixPlanner.Plan, outSongEndMs: Long, why: String): RenderedBlend? {
    val rate = src.rate
    val beatMs = (plan.overlapMs * plan.beatFraction).toDouble().coerceIn(250.0, 1_500.0)
    // Where the plan hands over: its swap, or the end of the blend when the next song's drop (or
    // first line) lands there — the phrase boundary, not a bar before it in the middle of a chorus.
    val at = if (plan.dropOnCue) 1f else plan.bassSwapAt
    var landOutMs = (plan.triggerMs + at * plan.overlapMs).toDouble()
    var landInMs = (plan.incomingStartMs + at * plan.overlapMs * plan.incomingSpeed).toDouble()
    // On the voices as the decoded audio has them (the plan only knows the first and the last line):
    // the exit off a line still running, the entry on the next song's first line, and open for the
    // word it starts a little before its bar.
    var openMs = 0.0
    var voiceNote = ""
    var outVoices: List<LongRange> = emptyList()
    voices()?.let { det ->
      val outV = voiceRanges(det, src.out, src.outFrames, src.outStartFrame, rate)
      val inV = voiceRanges(det, src.inc, src.incFrames, src.incStartFrame, rate)
      val bufStartMs = src.outStartFrame * 1000.0 / rate
      val outEndMs = (src.outStartFrame + src.outFrames) * 1000.0 / rate
      exitOffLine(outV, landOutMs, beatMs, bufStartMs + MATCH_ROOM_MS + 8 * beatMs, minOf(outEndMs - 3 * beatMs, outSongEndMs - beatMs - HANDOVER_SLACK_MS))?.let { moved ->
        voiceNote += "; exit moved %+.1f s off a line".format((moved - landOutMs) / 1000)
        landOutMs = moved
      }
      outVoices = outV
      val inBeat = plan.incomingBeatMs
      val inEndMs = (src.incStartFrame + src.incFrames) * 1000.0 / rate
      if (inBeat > 0) {
        val inStartMs = src.incStartFrame * 1000.0 / rate
        (entryOnLine(inV, landInMs, inBeat, inEndMs - 6 * inBeat - TAIL_MS)
          ?: entryAtVerseStart(inV, landInMs, inBeat, if (src.incStartFrame <= 0) 0.0 else inStartMs + 2 * inBeat))?.let { moved ->
          voiceNote += "; entry moved %+.1f s onto the start of its lines".format((moved - landInMs) / 1000)
          landInMs = moved
        }
      }
      // A first word just before the bar (a pickup): the next song open from it.
      val pickup = inV.firstOrNull { it.first < landInMs - 40 && it.last > landInMs && it.first > landInMs - 1.5 * (if (inBeat > 0) inBeat else beatMs) }
      if (pickup != null) {
        openMs = landInMs - pickup.first + 120.0
        voiceNote += "; open %.0f ms early for its first word".format(openMs)
      } else if (inV.any { it.first >= landInMs - 40 && it.first < landInMs + (if (inBeat > 0) inBeat else beatMs) }) {
        // A line starting right on (or just after) the bar: its first word is often on the pickup,
        // softer than the detector hears it. Open half a beat early.
        openMs = 0.5 * (if (inBeat > 0) inBeat else beatMs)
        voiceNote += "; open half a beat early for a line on the bar"
      }
    }
    // The outgoing song's last word, where it ends around the landing: let it end (up to a beat and
    // a half past the one), then fade it into an echo. A cut a tenth of a second after the one cut
    // every last word ("brutally cut off").
    val lastWordEnd = outVoices
      // (a line that starts at the one is not a last word: it goes before it speaks)
      .filter { it.last > landOutMs - beatMs && it.first < landOutMs - beatMs / 2 }
      .maxOfOrNull { it.last }
      ?.toDouble()
    var beatsAfter = 4
    while (beatsAfter > 1 && landOutMs + beatsAfter * beatMs + HANDOVER_SLACK_MS > outSongEndMs) beatsAfter--
    val e = (ms(landOutMs.roundToLong(), rate) - src.outStartFrame).toInt()
    val b = (beatMs * rate / 1000).roundToInt()
    // Two bars before the landing, a DJ's build: the outgoing song thins out under a rising
    // high-pass and loses its bass over the last bar, so the next song's entry hits like a drop.
    // The next song comes up thin over the last two beats (at its own tempo: low and high-passed,
    // its kick not against the outgoing one's) and takes over, bass and all, on the landing; the
    // outgoing song's tail (its repeats, darker each time) rings on over it for the beats after.
    // Before, it was four beats and a plain echo ("nice but a bit plain").
    var lead = 8
    if (e - lead * b < 0) lead = 4
    val start = e - lead * b
    if (start < 0 || e >= src.outFrames) return null
    val lFrames = b * (lead + beatsAfter)
    val incOffset = e - ms(landInMs.roundToLong(), rate)
    if (ms(landInMs.roundToLong(), rate) < src.incStartFrame) return null
    val one = 1f / (lead + beatsAfter)
    val land = lead * one
    // Tempos far apart (126 into 87 bpm) with a club track in it: the two rhythms never sound
    // together, or it is a train wreck ("the transition sounds awful"); see the curves.
    val inBeatMs = plan.incomingBeatMs.takeIf { it > 0 } ?: beatMs
    val farTempos = plan.apartTempos && abs(inBeatMs / beatMs - 1) > FAR_TEMPO
    // Where the next song is whole: on the landing, or before it for a first word on a pickup; the
    // outgoing song's dry sound is gone by then (its echo rings on).
    val inOpen = land - maxOf(0.1f * one, (openMs / beatMs).toFloat() * one)
    val early = openMs > 0
    // Where the last word ends, in blend progress from the landing (0: before it).
    val wordTail = lastWordEnd?.let { (((it + 80 - landOutMs) / beatMs).coerceIn(0.0, 1.5)).toFloat() * one } ?: 0f
    val wordEnd = land + wordTail
    val hasWord = lastWordEnd != null
    // The exit's effect (the planner varies it): the echo, a turntable stop on the last beat, a
    // high-pass sweep over the whole build, or a beat roll into the one.
    val fx = when (plan.fx) {
      AutomixPlanner.Fx.TAPE_STOP -> AutomixPlanner.Fx.TAPE_STOP
      AutomixPlanner.Fx.FILTER -> AutomixPlanner.Fx.FILTER
      // A roll repeats the beat two before the one: a word in the last beat would be lost to it.
      AutomixPlanner.Fx.ROLL -> if (lastWordEnd != null && lastWordEnd > landOutMs - beatMs) AutomixPlanner.Fx.ECHO else AutomixPlanner.Fx.ROLL
      AutomixPlanner.Fx.ECHO -> AutomixPlanner.Fx.ECHO
      // No effect: the outgoing song thins out and leaves dry on the one.
      else -> AutomixPlanner.Fx.NONE
    }
    val curves = curves@{ p: Float ->
      val m = AutomixPlanner.Mix(
        outGain = 1f - (if (hasWord) 0.35f else 1f) * smoothstep(ramp(p, land - 0.5f * one, land + one)),
        // The next song under the outgoing one's last bar already, thin (high-passed, its voice held
        // back): a little of a blend even with the effect ("at least some blend").
        inGain = (if (farTempos) 0f else 0.4f * smoothstep(ramp(p, inOpen - 4 * one, inOpen))) +
          (if (farTempos) 1f else 0.6f) * smoothstep(ramp(p, inOpen, inOpen + 0.08f * one)),
        outEcho = if (p >= land - one && p <= maxOf(land, wordEnd)) 0.8f else 0f,
        outBassCut = smoothstep(ramp(p, land - 4 * one, land - one)),
        outHighPass = 0.3f * smoothstep(ramp(p, 0f, land - one)) + 0.3f * smoothstep(ramp(p, land - one, land)),
        outLowPass = 0.7f * smoothstep(ramp(p, land, land + 1.5f * one)),
        inBassCut = 1f - smoothstep(ramp(p, inOpen, inOpen + 0.1f * one)),
        inHighPass = 0.65f * (1f - smoothstep(ramp(p, inOpen, inOpen + 0.08f * one))),
        inMidCut = 0.5f * (1f - smoothstep(ramp(p, inOpen, inOpen + 0.08f * one))),
      )
      val fxed = when (fx) {
        AutomixPlanner.Fx.TAPE_STOP -> m.copy(
          outEcho = 0f,
          outHighPass = 0.3f * smoothstep(ramp(p, 0f, land - one)),
          outTapeRate = 1f - smoothstep(ramp(p, wordEnd - one, wordEnd)),
          outGain = 1f - smoothstep(ramp(p, wordEnd - 0.2f * one, wordEnd + 0.3f * one)),
        )
        AutomixPlanner.Fx.FILTER -> m.copy(
          // The last word left in a short echo, the sweep's own tail.
          outEcho = if (hasWord && p >= wordEnd - 0.5f * one && p <= wordEnd) 0.6f else 0f,
          outHighPass = 0.9f * smoothstep(ramp(p, 0f, land)),
          outGain = 1f - smoothstep(ramp(p, land - 0.3f * one, wordEnd + 2.5f * one)),
        )
        AutomixPlanner.Fx.ROLL -> m.copy(
          // The roll itself is in the timeline (below); the last eighths ring on in the echo.
          outEcho = if (p >= land - 0.25f * one && p <= land) 0.7f else 0f,
          outHighPass = 0.2f * smoothstep(ramp(p, 0f, land - 2 * one)) + 0.45f * smoothstep(ramp(p, land - 2 * one, land)),
          outGain = 1f - 0.6f * smoothstep(ramp(p, land - 0.05f * one, land + 0.2f * one)),
        )
        AutomixPlanner.Fx.NONE -> m.copy(outEcho = 0f)
        else -> m
      }
      // Tempos far apart: no effect at all, a clean short crossfade on the phrase, as an automix does
      // when it cannot beat-match (the echo cut there was "unlistenable"). The outgoing song loses
      // its bass and its top over its last bar and fades in a beat; the next one is in on its one.
      if (farTempos) return@curves AutomixPlanner.Mix(
        outGain = 1f - smoothstep(ramp(p, land - 0.25f * one, land + one)),
        inGain = smoothstep(ramp(p, inOpen - 0.1f * one, inOpen + 0.1f * one)),
        outBassCut = smoothstep(ramp(p, land - 4 * one, land - 0.5f * one)),
        outLowPass = 0.5f * smoothstep(ramp(p, land - 4 * one, land + one)),
      )
      // The outgoing dry sound out over 0.4 beat once its last word has ended (into its echo); with
      // no word there, by the next song's opening (a quarter beat after the landing at the latest).
      // Then not gone at once: its beat stays under the next song for two beats more, dulled, its
      // voice (the mids) out, fading away.
      val dryFrom = if (hasWord) wordEnd else if (early) inOpen - 0.35f * one else land - 0.15f * one
      val washBeats = if (farTempos) 0.6f else 2.4f
      val wash = (1f - 0.65f * smoothstep(ramp(p, dryFrom, dryFrom + 0.4f * one))) * (1f - smoothstep(ramp(p, dryFrom + 0.4f * one, dryFrom + washBeats * one)))
      fxed.copy(
        outGain = fxed.outGain * wash,
        outMidCut = maxOf(fxed.outMidCut, 0.85f * smoothstep(ramp(p, dryFrom, dryFrom + 0.3f * one))),
        // Its highs too: with its mids gone, what was left of its voice was the sibilance, heard
        // as a scratchy, metallic voice under the next song.
        outHighCut = maxOf(fxed.outHighCut, 0.8f * smoothstep(ramp(p, dryFrom, dryFrom + 0.3f * one))),
      )
    }
    val tl = outgoingTimeline(src, start, 1.0, lFrames + 3 * rate)
    if (fx == AutomixPlanner.Fx.ROLL && !farTempos) roll(tl, e, b)
    val echoFrames = when {
      farTempos -> 0
      fx == AutomixPlanner.Fx.ECHO -> b / 2
      fx == AutomixPlanner.Fx.ROLL -> b / 4
      fx == AutomixPlanner.Fx.FILTER -> if (hasWord) b / 2 else 0
      else -> 0
    }
    if (farTempos) voiceNote += "; tempos far apart: a clean crossfade on the phrase, no effect"
    if (hasWord) voiceNote += "; last word ends %+.0f ms from the one".format(lastWordEnd!! - landOutMs)
    return mix(
      src, plan, tl, start, lFrames, incOffset, curves, echoFrames,
      synced = false, stretch = 1.0, residuals = DoubleArray(0), beatMs = beatMs, report = "$why, ${fx.name.lowercase().replace('_', ' ')}, $lead beats of build$voiceNote",
    )
  }

  /**
   * Two songs summed pass full scale, and the output's own limiter is a soft clip sample by sample
   * (a waveshaper: "saturated sound, poor quality" in loud blends). Here, ahead of time, the blend
   * [from, to) is brought under [ceiling] by its gain instead: lowered over 5 ms before each peak,
   * released over 150 ms (into the frames after the blend too), the waveform untouched. A single
   * song alone never passes the ceiling (its own bend keeps it under full scale), so its level is
   * left exactly as it is: only where the two sum is the gain moved.
   */
  private fun amplified(v: Float, gain: Float): Float = amplifiedSample(v, gain)

  internal fun limit(pcm: FloatArray, from: Int, to: Int, rate: Int, ceiling: Float = LIMIT_CEILING) {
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
        if (peak > ceiling) ceiling / peak else 1f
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
  private fun voiceRanges(det: echo.music.iad1tya.playback.audio.VocalDetector, pcm: FloatArray, frames: Int, startFrame: Long, rate: Int): List<LongRange> {
    if (frames <= 0) return emptyList()
    val mono = FloatArray(frames) { (pcm[it * 2] + pcm[it * 2 + 1]) / 2 }
    val off = startFrame * 1000 / rate
    return runCatching { det.vocals(MonoPcm(mono, rate)) }.getOrDefault(emptyList())
      .filter { it.last - it.first >= 200 }
      // Silero's probability crosses 0.5 a little after a word starts over a beat, and stays over it
      // a little after the last one ends: onsets back 120 ms, ends back 150 ms.
      .map { (it.first + off - ONSET_LAG_MS)..(it.last + off - END_LAG_MS) }
  }

  /**
   * An exit at [landMs] inside a line (a voice from over a quarter beat before it to half a beat
   * after): the nearest bar (whole bars of [beatMs]) within [minMs, maxMs] that no line runs
   * across, earlier first at each distance (the line's start, not the middle of the verse it opens),
   * else after it (a verse rapped without a pause, left at its end). Null: as planned.
   */
  internal fun exitOffLine(v: List<LongRange>, landMs: Double, beatMs: Double, minMs: Double, maxMs: Double): Double? {
    // A line's last word may end just past the bar (thrown into the echo); its first may not start before it.
    fun across(t: Double) = v.any { it.first < t - beatMs / 4 && it.last > t + beatMs / 2 }
    if (v.none { it.first < landMs - beatMs / 4 && it.last > landMs + beatMs / 2 }) return null
    val bar = 4 * beatMs
    // Up to ten bars either way: a 16-bar verse is left at its start or its end.
    for (k in 1..10) {
      for (t in listOf(landMs - k * bar, landMs + k * bar)) {
        if (t < minMs || t > maxMs) continue
        if (!across(t)) return t
      }
    }
    return null
  }

  /**
   * The next song's entry at [landMs] with its first line far after (an intro): moved by whole bars
   * of [beatMs] to the bar its first line starts on (or just after it, a word on the pickup), within
   * [maxMs]. Null when a line starts within two bars of it, none comes, or none fits.
   */
  internal fun entryOnLine(v: List<LongRange>, landMs: Double, beatMs: Double, maxMs: Double): Double? {
    val bar = 4 * beatMs
    val first = v.firstOrNull { it.last > landMs - 1.5 * beatMs && it.last - it.first >= 600 } ?: return null
    if (first.first < landMs + 2 * bar) return null
    val n = kotlin.math.ceil((first.first - 0.75 * beatMs - landMs) / bar)
    val t = landMs + n * bar
    return if (t <= maxMs) t else null
  }

  /**
   * The next song's entry at [landMs] inside its lines (a verse that began before it: "Lifestyle"
   * came in on its second line, the first lost): moved back by whole bars of [beatMs] to the bar its
   * lines start on (a word on the pickup is opened for), not before [minMs]. The lines are the
   * voices with gaps under a bar between them, running to within a bar before the entry.
   */
  internal fun entryAtVerseStart(v: List<LongRange>, landMs: Double, beatMs: Double, minMs: Double): Double? {
    val bar = 4 * beatMs
    // A line from over a beat before it (within a beat: a word on the pickup, opened for).
    val before = v.filter { it.first < landMs - beatMs }
    if (before.isEmpty() || before.last().last < landMs - bar) return null
    var start = before.last().first.toDouble()
    for (i in before.size - 2 downTo 0) {
      if (start - before[i].last < bar) start = before[i].first.toDouble() else break
    }
    val n = kotlin.math.ceil((landMs - start - 0.1 * beatMs) / bar)
    if (n < 1) return null
    val t = landMs - n * bar
    return if (t >= minMs) t else null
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

  /** The plan's own curves, each song at its own tempo (a cut, a fade between beatless songs). */
  private fun asPlanned(src: BlendSources, plan: AutomixPlanner.Plan, kT: Int, why: String): RenderedBlend? {
    val rate = src.rate
    val lFrames = ms(plan.overlapMs, rate).toInt().coerceAtLeast(1)
    val incOffset = kT - ms(plan.incomingStartMs, rate)
    val tl = outgoingTimeline(src, kT, 1.0, lFrames + 3 * rate)
    val echoFrames =
      if (plan.style == AutomixPlanner.Style.ECHO_OUT || plan.flavour == AutomixPlanner.Flavour.ECHO_FADE) (lFrames * plan.beatFraction / 2).toInt() else 0
    return mix(
      src, plan, tl, kT, lFrames, incOffset, { p -> AutomixPlanner.mixAt(plan, p) }, echoFrames,
      synced = false, stretch = 1.0, residuals = DoubleArray(0), beatMs = plan.overlapMs * plan.beatFraction.toDouble(), report = why,
      styleUnsynced = true,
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
    val primed = minOf(kT, tlFrames, 6 * src.rate)
    if (primed > 0) {
      val pre = FloatArray(primed * 2)
      val off = (kT - primed) * 2
      for (i in pre.indices) pre[i] = amplified(tl[off + i], src.outLevel)
      outSide.prime(pre, 0, primed)
    }
    var both = 0L
    var aloneFrom = total
    var k = kT
    while (k < total) {
      val n = minOf(block, total - k)
      val beat = ((k - kT) / beatFrames).toFloat() - from
      style.evaluate(CrossmixRole.Outgoing, beat, length, swap, plan.crossmixVariation, outFx)
      style.evaluate(CrossmixRole.Incoming, beat, length, swap, plan.crossmixVariation, inFx)
      if (style.entersAtEnd) crossfadeStunt(style, beat, length, swap, plan.crossmixVariation, outFx, inFx, held)
      if (plan.midSwap) {
        style.yieldVocals(CrossmixRole.Outgoing, beat, length, swap, YIELD, outFx)
        style.yieldVocals(CrossmixRole.Incoming, beat, length, swap, YIELD, inFx)
      }
      val outGain = outFx.gain
      outFx.gain *= headroom(outGain, inFx.gain)
      inFx.gain *= headroom(inFx.gain, outGain)
      if (outFx.gain > AUDIBLE && inFx.gain > AUDIBLE && beat < length) both += n
      val alone = aloneFrom < total || (beat > length + 2 && !outSide.ringing && !inSide.ringing && outSide.peak < 1e-4f)
      for (i in 0 until n) {
        val idx = k + i
        // Each song enters its side at its own absolute level, with the same gain law the player's
        // own samples take in the sink: a solo side sounds exactly like the player it joins.
        a[i * 2] = if (idx < tlFrames) amplified(tl[idx * 2], src.outLevel) else 0f
        a[i * 2 + 1] = if (idx < tlFrames) amplified(tl[idx * 2 + 1], src.outLevel) else 0f
        val f = idx - incOffset - src.incStartFrame
        if (f >= 0 && f < src.incFrames) {
          b[i * 2] = amplified(src.inc[(f * 2).toInt()], src.incGain)
          b[i * 2 + 1] = amplified(src.inc[(f * 2 + 1).toInt()], src.incGain)
        } else {
          b[i * 2] = 0f
          b[i * 2 + 1] = 0f
        }
      }
      if (alone) {
        if (aloneFrom == total) aloneFrom = k
        for (i in 0 until n * 2) pcm[k * 2 + i] += b[i]
      } else {
        outSide.process(a, 0, pcm, k * 2, n, outFx, beat, beatFrames)
        inSide.process(b, 0, pcm, k * 2, n, inFx, beat, beatFrames)
      }
      k += n
    }
    return both to aloneFrom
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

  /** One side's slow tone match of the other song, in dB per isolator band (low, mid, high). */
  internal data class ToneTrims(val lowDb: Float, val midDb: Float, val highDb: Float) {
    val maxAbsDb: Float
      get() = maxOf(abs(lowDb), abs(midDb), abs(highDb))
  }

  /**
   * The two songs' per-band power shares (low below 246 Hz, high above 2.5 kHz) converted to the
   * gentle tone trims that move both toward a common tilt, each capped at [MAX_TILT_DB] and
   * normalized so a song's broadband power is unchanged. Null when there is too little signal, a
   * band is missing on one side, or the two are already within [MIN_TILT_DB] of each other.
   */
  internal fun tonalTrims(outBands: DoubleArray, inBands: DoubleArray): Pair<ToneTrims, ToneTrims>? {
    if (outBands.size != 3 || inBands.size != 3) return null
    val sumOut = outBands[0] + outBands[1] + outBands[2]
    val sumIn = inBands[0] + inBands[1] + inBands[2]
    if (!(sumOut > 1e-9) || !(sumIn > 1e-9)) return null
    val pOut = DoubleArray(3) { outBands[it] / sumOut }
    val pIn = DoubleArray(3) { inBands[it] / sumIn }
    if ((0 until 3).any { pOut[it] < 1e-4 || pIn[it] < 1e-4 }) return null
    fun trimFor(p: DoubleArray, other: DoubleArray): ToneTrims {
      val q = DoubleArray(3) { sqrt(p[it] * other[it]) }
      val qSum = q[0] + q[1] + q[2]
      // Per-band power trims (dB) that move this song's band shares to the target (their geometric
      // mean): they add up to the song's own power (sum of p_i * want_i = 1). The target power
      // shares are q_i / qSum, so the trims are 10 log10((q_i / qSum) / p_i).
      val wantDb = DoubleArray(3) { 10.0 * kotlin.math.log10((q[it] / qSum) / p[it]) }
      val cap = MAX_TILT_DB.toDouble()
      fun settled(alpha: Double): DoubleArray {
        val d = DoubleArray(3) { (wantDb[it] * alpha).coerceIn(-cap, cap) }
        var power = 0.0
        for (i in 0..2) power += p[i] * Math.pow(10.0, d[i] / 10.0)
        // The common offset restoring the song's total power exactly: the trims move the tone, not
        // the level. Uncapped, the power is already 1 and the offset is 0.
        val offset = -10.0 * kotlin.math.log10(power)
        for (i in 0..2) d[i] += offset
        return d
      }
      val db =
        if (wantDb.all { abs(it) <= cap }) {
          wantDb
        } else {
          // A band would hit the cap before the power comes back (the cap takes more from the
          // loudest band than the rest gain): ease the whole tilt back until every band fits the
          // cap with its power restored exactly.
          var lo = 0.0
          var hi = 1.0
          repeat(48) {
            val mid = (lo + hi) / 2
            if (settled(mid).all { abs(it) <= cap }) lo = mid else hi = mid
          }
          settled(lo)
        }
      val out = FloatArray(3) { db[it].toFloat().coerceIn(-MAX_TILT_DB, MAX_TILT_DB) }
      return ToneTrims(out[0], out[1], out[2])
    }
    val a = trimFor(pOut, pIn)
    val b = trimFor(pIn, pOut)
    if (a.maxAbsDb < MIN_TILT_DB && b.maxAbsDb < MIN_TILT_DB) return null
    return a to b
  }

  /**
   * Three band energies of the mono mix over [frames] stereo frames from [fromFrame], split with
   * the channel strip's own Linkwitz-Riley 4 crossovers (246 Hz and 2.5 kHz) so a band's gain
   * moves the same energy this measures.
   */
  private fun bandEnergies(pcm: FloatArray, fromFrame: Int, frames: Int, rate: Int): DoubleArray? {
    val total = pcm.size / 2
    val start = maxOf(0, fromFrame)
    val end = minOf(total, fromFrame + frames)
    if (end - start < rate / 2) return null
    val lowLp1 = Biquad.lowPass(rate, 246.0)
    val lowLp2 = Biquad.lowPass(rate, 246.0)
    val lowHp1 = Biquad.highPass(rate, 246.0)
    val lowHp2 = Biquad.highPass(rate, 246.0)
    val highLp1 = Biquad.lowPass(rate, 2_484.0)
    val highLp2 = Biquad.lowPass(rate, 2_484.0)
    val highHp1 = Biquad.highPass(rate, 2_484.0)
    val highHp2 = Biquad.highPass(rate, 2_484.0)
    val lowAp = Biquad.allPass(rate, 2_484.0)
    val e = DoubleArray(3)
    val warm = (rate * 0.1).toInt()
    for (i in start until end) {
      val x = ((pcm[i * 2] + pcm[i * 2 + 1]) * 0.5).toDouble()
      val lo = lowAp.run(lowLp2.run(lowLp1.run(x)))
      val rest = lowHp2.run(lowHp1.run(x))
      val mid = highLp2.run(highLp1.run(rest))
      val hi = highHp2.run(highHp1.run(rest))
      if (i - start < warm) continue
      e[0] += lo * lo
      e[1] += mid * mid
      e[2] += hi * hi
    }
    return e
  }

  /** The gentle gain trims that draw the louder song down and the quieter one up by up to 1.5 dB each. */
  internal data class LoudnessTrims(val outDb: Float, val inDb: Float)

  /**
   * How far each side's level is moved to meet the other over the blend: the two songs' power
   * ratio split evenly between them, capped at [MAX_LOUD_MATCH_DB] in total, and null when they
   * are already within [MIN_LOUD_MATCH_DB]. The trims are weighted to 0 at the joins by the caller
   * so each song's own audio still joins at its own level.
   */
  internal fun loudnessTrims(outPower: Double, inPower: Double): LoudnessTrims? {
    if (!(outPower > 1e-12) || !(inPower > 1e-12) || !outPower.isFinite() || !inPower.isFinite()) return null
    val diff = 10.0 * kotlin.math.log10(outPower / inPower)
    if (abs(diff) < MIN_LOUD_MATCH_DB) return null
    val move = diff.coerceIn(-MAX_LOUD_MATCH_DB, MAX_LOUD_MATCH_DB) / 2.0
    return LoudnessTrims((-move).toFloat(), move.toFloat())
  }

  /** Mean stereo power of [pcm] over [frames] stereo frames from [fromFrame] (clamped). */
  private fun windowPower(pcm: FloatArray, fromFrame: Int, frames: Int): Double {
    val total = pcm.size / 2
    val start = maxOf(0, fromFrame)
    val end = minOf(total, fromFrame + frames)
    if (end - start < 100) return 0.0
    var e = 0.0
    for (i in start until end) {
      val l = pcm[i * 2].toDouble()
      val r = pcm[i * 2 + 1].toDouble()
      e += (l * l + r * r) * 0.5
    }
    return e / (end - start)
  }

  /** A transition's tone trims and loudness trims, each null when the songs already match. */
  private data class BlendMatch(val tilt: Pair<ToneTrims, ToneTrims>?, val loudness: LoudnessTrims?)

  /** Both songs' tone and loudness trims, from the outgoing's solo before the blend and the next song's solo after it. */
  private fun tonalMatch(
    src: BlendSources,
    tl: FloatArray,
    kT: Int,
    lFrames: Int,
    incOffset: Long,
    rate: Int,
  ): BlendMatch {
    val window = minOf(5 * rate, maxOf(rate, kT - rate / 4))
    val outFrom = kT - rate / 4 - window
    val inFrom = (kT + lFrames + rate / 2 - incOffset - src.incStartFrame).toInt()
    val outBands = bandEnergies(tl, outFrom, window, rate)
    val inBands = bandEnergies(src.inc, inFrom, window, rate)
    val tilt = if (outBands != null && inBands != null) tonalTrims(outBands, inBands) else null
    // Loudness is measured at the levels actually heard: each side's own normalization gain counts.
    val outPower = windowPower(tl, outFrom, window) * src.outLevel.toDouble().let { it * it }
    val inPower = windowPower(src.inc, inFrom, window) * src.incGain.toDouble().let { it * it }
    return BlendMatch(tilt, loudnessTrims(outPower, inPower))
  }

  /** How visible the tone match is on the outgoing / incoming side while both play (0 at the joins). */
  private fun toneWeightOut(p: Float): Float =
    smoothstep(ramp(p, 0f, 0.12f)) * (1f - smoothstep(ramp(p, 0.75f, 1f)))

  private fun toneWeightIn(p: Float): Float =
    smoothstep(ramp(p, 0f, 0.12f)) * (1f - smoothstep(ramp(p, 0.86f, 1f)))

  /**
   * A phase correction along the blend: the measured residual (ms) of each 8-beat segment of the
   * rendered outgoing against the next song's grid, turned into a smooth delay of the outgoing
   * timeline. Zero at the trigger (the player's join is untouched) and linear between the segment
   * anchors; a song whose tempo breathes or wavers is kept on the beat instead of only being given
   * one fixed stretch. Null when the residuals are already flat enough or too few to trust.
   */
  internal class PhaseWarp(
    private val timesMs: DoubleArray,
    private val shiftsMs: DoubleArray,
    val maxShiftMs: Double,
  ) {
    fun shiftMsAt(tMs: Double): Double {
      if (timesMs.isEmpty() || tMs <= timesMs[0]) return 0.0
      if (tMs >= timesMs.last()) return shiftsMs.last()
      var i = 0
      while (i + 1 < timesMs.size && tMs > timesMs[i + 1]) i++
      if (i + 1 >= timesMs.size) return shiftsMs.last()
      val t0 = timesMs[i]
      val t1 = timesMs[i + 1]
      val u = if (t1 > t0) (tMs - t0) / (t1 - t0) else 1.0
      return shiftsMs[i] + (shiftsMs[i + 1] - shiftsMs[i]) * u
    }
  }

  internal fun buildPhaseWarp(points: List<Pair<Double, Double>>, blendMs: Double): PhaseWarp? {
    if (points.size < 2 || blendMs <= 0.0) return null
    val clean =
      points
        .filter { it.first.isFinite() && it.second.isFinite() && it.first > 0.0 && it.first < blendMs }
        .sortedBy { it.first }
    if (clean.size < 2) return null
    val maxAbs = clean.maxOf { abs(it.second) }
    if (maxAbs < MIN_PHASE_WARP_MS) return null
    val times = DoubleArray(clean.size + 1)
    val shifts = DoubleArray(clean.size + 1)
    times[0] = 0.0
    shifts[0] = 0.0
    for (i in clean.indices) {
      times[i + 1] = clean[i].first
      shifts[i + 1] = clean[i].second.coerceIn(-MAX_PHASE_WARP_MS, MAX_PHASE_WARP_MS)
    }
    return PhaseWarp(times, shifts, shifts.maxOf { abs(it) })
  }

  /**
   * The anchored phase warp applied to [tl] from the trigger [kT] on: the outgoing timeline is read
   * at `j - shift(j)`, delaying or advancing it smoothly by a few milliseconds. The shift follows
   * [warp] at no more than [MAX_WARP_RATE] of speed (a bend no one hears, not a step in pitch at
   * an anchor). Before the trigger [tl] is left untouched, so the player's join and the tempo ride
   * stay exactly as they were.
   */
  internal fun applyPhaseWarp(
    src: BlendSources,
    kT: Int,
    r: Double,
    tl: FloatArray,
    total: Int,
    rampIn: Int,
    rate: Int,
    warp: PhaseWarp,
  ) {
    val end = minOf(total, tl.size / 2)
    val maxStepMs = MAX_WARP_RATE * 1000.0 / rate
    var shiftMs = 0.0
    for (j in kT until end) {
      val tMs = (j - kT) * 1000.0 / rate
      shiftMs += (warp.shiftMsAt(tMs) - shiftMs).coerceIn(-maxStepMs, maxStepMs)
      Varispeed.frame(src.out, outgoingSourceAt(j - shiftMs * rate / 1000.0, kT, r, rampIn), tl, j)
    }
  }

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
  ): RenderedBlend? {
    val rate = src.rate
    // The next song as far as it was decoded, at most the tail after the blend.
    val incLast = src.incStartFrame + src.incFrames + incOffset
    val total = minOf((kT + lFrames + ms(TAIL_MS, rate)).toLong(), incLast).toInt()
    if (total <= kT + lFrames) return null
    val pcm = FloatArray(total * 2)
    // The outgoing song alone before the blend, at the level the player's own audio is at there.
    val leadFrames = minOf(kT, tl.size / 2)
    for (i in 0 until leadFrames * 2) pcm[i] = amplified(tl[i], src.outLevel)
    val stripA = ChannelStrip(rate, 2)
    val stripB = ChannelStrip(rate, 2)
    if (echoFrames > 0) stripA.setEchoDelay(echoFrames, 0.55f)
    // The two songs' tonal tilt and loudness matched over the blend (none for the crossmix path,
    // which has its own per-band filters and level laws): slow, capped, and eased to zero at both
    // ends so the joins stay exact.
    val match = if (plan.crossmix == null) tonalMatch(src, tl, kT, lFrames, incOffset, rate) else BlendMatch(null, null)
    val tilt = match.tilt
    val loud = match.loudness
    val a = FloatArray(BLOCK * 2)
    val bIn = FloatArray(BLOCK * 2)
    var both = 0L
    var tapePos = -1.0
    val tlFrames = tl.size / 2
    var k = kT
    // Yuma's styles only once both songs are in time; a blend that fell back keeps its own curves.
    // A stunt that needs no beat match plays on the plan's own geometry too (styleUnsynced).
    val style = plan.crossmix?.takeIf { synced || (styleUnsynced && it.entersAtEnd && !it.needsBeatMatch) }
    var limitTo = total
    if (style != null) {
      val (b, aloneFrom) = crossmix(src, plan, style, tl, pcm, kT, lFrames, total, incOffset)
      both = b
      // the outgoing song's echoes and room ring past the blend: protected until they are out
      limitTo = maxOf(kT + lFrames, aloneFrom)
      k = total
    }
    while (k < total) {
      val n = minOf(BLOCK, total - k)
      val p = ((k - kT).toDouble() / lFrames).coerceIn(0.0, 1.0).toFloat()
      val mix = settled(curves(p), k - (kT + lFrames), rate)
      var gainA = if (p >= 1f) 0f else mix.outGain
      var gainB = mix.inGain
      stripA.bassCut = mix.outBassCut
      stripA.midCut = mix.outMidCut
      stripA.highCut = mix.outHighCut
      stripA.highPass = mix.outHighPass
      stripA.lowPass = mix.outLowPass
      stripA.echo = mix.outEcho
      stripB.bassCut = mix.inBassCut
      stripB.midCut = mix.inMidCut
      stripB.highCut = mix.inHighCut
      stripB.highPass = mix.inHighPass
      stripB.lowPass = 0f
      if (tilt != null || loud != null) {
        val wo = toneWeightOut(p)
        val wi = toneWeightIn(p)
        if (tilt != null) {
          stripA.lowTrimDb = tilt.first.lowDb * wo
          stripA.midTrimDb = tilt.first.midDb * wo
          stripA.highTrimDb = tilt.first.highDb * wo
          stripB.lowTrimDb = tilt.second.lowDb * wi
          stripB.midTrimDb = tilt.second.midDb * wi
          stripB.highTrimDb = tilt.second.highDb * wi
        }
        if (loud != null) {
          gainA *= Math.pow(10.0, (loud.outDb * wo / 20.0).toDouble()).toFloat()
          gainB *= Math.pow(10.0, (loud.inDb * wi / 20.0).toDouble()).toFloat()
        }
      }
      stripA.gain = gainA
      stripB.gain = gainB
      if (gainA > AUDIBLE && gainB > AUDIBLE && p < 1f) both += n
      for (i in 0 until n) {
        val idx = k + i
        if (mix.outTapeRate < 1f || tapePos >= 0) {
          // A tape stop: the outgoing song read back slower and slower from where it began.
          if (tapePos < 0) tapePos = idx.toDouble()
          val ip = tapePos.toInt()
          val fr = (tapePos - ip).toFloat()
          for (c in 0 until 2) {
            val x0 = if (ip < tlFrames) amplified(tl[ip * 2 + c], src.outLevel) else 0f
            val x1 = if (ip + 1 < tlFrames) amplified(tl[(ip + 1) * 2 + c], src.outLevel) else 0f
            a[i * 2 + c] = x0 + (x1 - x0) * fr
          }
          tapePos += mix.outTapeRate
        } else {
          a[i * 2] = if (idx < tlFrames) amplified(tl[idx * 2], src.outLevel) else 0f
          a[i * 2 + 1] = if (idx < tlFrames) amplified(tl[idx * 2 + 1], src.outLevel) else 0f
        }
        val f = idx - incOffset - src.incStartFrame
        if (f >= 0 && f < src.incFrames) {
          // The next song at its own absolute level, exactly as the player's own audio of it is
          // gained in the sink: a song raised above full scale is bent there too, not by a gain.
          bIn[i * 2] = amplified(src.inc[(f * 2).toInt()], src.incGain)
          bIn[i * 2 + 1] = amplified(src.inc[(f * 2 + 1).toInt()], src.incGain)
        } else {
          bIn[i * 2] = 0f
          bIn[i * 2 + 1] = 0f
        }
      }
      stripA.processAdd(a, 0, pcm, k * 2, n)
      stripB.processAdd(bIn, 0, pcm, k * 2, n)
      k += n
    }
    // The next song unmixed from a little before the blend's end: the player is matched against it.
    val tailFrom = maxOf(src.incStartFrame, kT + lFrames - 2L * rate - incOffset)
    // Both songs are already at the levels heard, each through the same gain law the sink applies
    // to the player's own audio (a raised song bends above full scale sample by sample, not by gain):
    // the joins match. Where the two sum, the envelope limiter keeps the sum under full scale.
    limit(pcm, kT, limitTo, rate)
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
      rawFrames = rawEnd,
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
      report = report +
        " (style ${plan.style}${if (plan.flavour != AutomixPlanner.Flavour.NONE) " ${plan.flavour}" else ""}" +
        (tilt?.let { "; tone matched out %.1f/%.1f/%.1f in %.1f/%.1f/%.1f dB".format(it.first.lowDb, it.first.midDb, it.first.highDb, it.second.lowDb, it.second.midDb, it.second.highDb) } ?: "") +
        (loud?.let { "; loudness matched out %+.1f in %+.1f dB".format(it.outDb, it.inDb) } ?: "") +
        ")",
      nextLevel = src.incGain,
      outLevel = src.outLevel,
    )
  }

  // ---------------------------------------------------------------------------------------------

  class Fit(val period: Double, val rmsMs: Double, val count: Int)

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
    for (pass in 0 until 4) {
      val idx = keep.map { ((it - keep[0]) / period).roundToInt().toDouble() }
      val pts = idx.zip(keep)
      val (a, b) = line(pts)
      period = b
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
    return Fit(period, rms, keep.size)
  }

  /**
   * A tempo from the median spacing alone (the grid will say whether it holds). Beats missed or
   * doubled here and there move that median (190 bpm read on a 140 bpm song): given [hintMs], the
   * analysis' beat (measured on the whole song; its half or double nearest the median) is taken,
   * and the grid refines it.
   */
  private fun roughFit(beats: DoubleArray, hintMs: Double? = null): Fit? {
    if (beats.size < 12) return null
    val p = median((1 until beats.size).map { beats[it] - beats[it - 1] })
    if (hintMs != null && p in 100.0..3_000.0) {
      // A piano or hi-hat intro tracked in eighths (a median of 234 ms on a 128 bpm song) was "no
      // clear beat" and the club blend a plain fade: the analysis' beat, the grid checks it.
      val h = listOf(0.5, 1.0, 2.0).map { hintMs * it }.filter { it in 250.0..1_500.0 }.minByOrNull { abs(ln(p / it)) }
      if (h != null && abs(ln(p / h)) < ln(1.6)) return Fit(h, Double.NaN, beats.size)
      if (h != null && abs(ln(2 * p / h)) < 0.1) return Fit(h, Double.NaN, beats.size)
    }
    if (p < 250.0 || p > 1_500.0) return null
    return Fit(p, Double.NaN, beats.size)
  }

  /** The beats (song ms) between [fromMs] and [toMs], from Beat This! in 30 s pieces. */
  private fun beats(tracker: BeatTracker?, mono: FloatArray, startMs: Double, fromMs: Double, toMs: Double): DoubleArray {
    if (tracker == null) return DoubleArray(0)
    val perMs = ANALYSIS_RATE / 1000.0
    val first = ((fromMs - startMs) * perMs).toInt().coerceIn(0, mono.size)
    val last = ((toMs - startMs) * perMs).toInt().coerceIn(first, mono.size)
    val piece = 30 * ANALYSIS_RATE
    val stepLen = 25 * ANALYSIS_RATE
    val found = ArrayList<Double>()
    var s = first
    while (s < last) {
      val e = minOf(last, s + piece)
      if (e - s < 4 * ANALYSIS_RATE) break
      val t = runCatching { tracker.track(MonoPcm(mono.copyOfRange(s, e), ANALYSIS_RATE)) }.getOrNull()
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
