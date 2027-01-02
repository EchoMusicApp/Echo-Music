package echo.music.iad1tya.playback.crossfade

import echo.music.iad1tya.playback.audio.BeatAnalyzer
import echo.music.iad1tya.playback.audio.SongStructure
import echo.music.iad1tya.playback.mix.styles.CrossmixStyle
import echo.music.iad1tya.playback.mix.styles.StyleUse
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.ln
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Decides how one song hands over to the next, from the beat analysis of both. Pure: no player, so
 * every rule is covered by unit tests.
 *
 * Two styles. When both songs have a clear beat and tempos within [MAX_TEMPO_CHANGE], a DJ blend:
 * the incoming song is time-stretched to the outgoing tempo, both start on the first beat of a bar,
 * the incoming intro plays over the outgoing outro, and the basslines swap on a bar in the middle.
 * Otherwise a smooth equal-power crossfade, still placed where the outgoing song's body ends and
 * past the incoming song's leading silence.
 */
object AutomixPlanner {

  /** Largest time stretch of the incoming song; beyond it the change of tempo is audible. */
  const val MAX_TEMPO_CHANGE = 0.06f
  /** The most a song is sped up or slowed down in a hand-over of sung songs (BlendRenderer.SUNG_MAX_STRETCH). */
  const val SUNG_TEMPO_CHANGE = 0.06f
  /** Up to here a sung song is played faster like a record, its pitch moving with it; past it the pitch is kept (BlendRenderer.pitchKept). */
  const val RECORD_TEMPO_CHANGE = 0.035f
  /**
   * The least confidence a grid needs to be mixed on. The analyser caps it at 0.2 when the beats
   * are right but it cannot tell the beat from the off-beat (a half-beat ambiguity); those songs
   * have a real grid, and the blend's own beat alignment measures them again where the mix is, so
   * refusing them left most of a techno playlist as plain crossfades.
   */
  const val MIN_CONFIDENCE = 0.2f
  /** Club tempos (house, EDM, techno): a dance track has one and a drop. */
  private val DANCE_BPM = 115f..140f
  /** A long blend (16 bars) when the outgoing song's outro holds one. */
  private const val MAX_LONG_BLEND_MS = 48_000.0
  /** A blend never starts earlier than this before the end, nor in the first 3/4 of a short song. */
  const val MAX_MIX_LEAD_MS = 60_000L
  /** Trailing silence longer than this is taken for an analysis error, not silence. */
  private const val MAX_TRAILING_SILENCE_MS = 20_000L
  /** Room kept before the outgoing stream's real end. */
  private const val END_MARGIN_MS = 300L
  private const val MIN_SMOOTH_MS = 1_500L
  /** The filtered fade into a next song not analyzed yet. */
  internal const val UNKNOWN_NEXT_FADE_MS = 8_000L
  /**
   * How much of the outgoing song must be left before a blend may start: a blend dropped within a
   * bar of the position the listener is at is a blend dropped on top of a seek (they land in the
   * last seconds, and the two songs meet at an arbitrary point of the phrase, which sounds out of
   * time).
   */
  private const val MIN_BLEND_ROOM_MS = 3_000L
  /** How long the incoming song takes to return to its own tempo after a blend: 8 bars. */
  private const val RESTORE_BEATS = 32
  /**
   * The furthest into the next song a blend may start it (past its intro): a "mix in" later than
   * this, or than [MAX_MIX_IN_SHARE] of the song, is an analysis error, not an intro.
   */
  const val MAX_MIX_IN_MS = 45_000L
  private const val MAX_MIX_IN_SHARE = 0.2

  data class Track(
    val bpm: Float,
    val confidence: Float,
    val firstBeatOffsetMs: Long,
    val durationMs: Long,
    val downbeatOffsetMs: Long? = null,
    val headAnchorMs: Long? = null,
    val tailAnchorMs: Long? = null,
    val mixInMs: Long? = null,
    val mixOutMs: Long? = null,
    val firstSoundMs: Long? = null,
    val lastSoundMs: Long? = null,
    val keyPitchClass: Int? = null,
    val keyIsMinor: Boolean? = null,
    /** False when the beat positions were not measured on the stream that plays. */
    val gridTrusted: Boolean = true,
    /** Where the first voice (singing, rap) starts; null when not known. */
    val firstVocalMs: Long? = null,
    /** Where the last voice ends; null when not known. */
    val lastVocalMs: Long? = null,
    /** The song's sections (intro, drops, breakdowns, outro), when its whole length was analysed. */
    val sections: List<SongStructure.Section>? = null,
    /** Its verses and choruses from its sound ([SongStructure.parts]), when its whole length was analysed. */
    val parts: List<SongStructure.Part>? = null,
    /** Where its drums are established ([SongStructure.drumsInMs]), when its whole length was analysed. */
    val drumsInMs: Long? = null,
    /** Where the voice is over its last 90 s ([SongStructure.Voices]); null when not known. */
    val tailVoices: echo.music.iad1tya.playback.audio.SongStructure.Voices? = null,
  ) {
    /**
     * The first drop near the start: where its intro (or the breakdown after a short hot opening)
     * ends. A song that opens at full power for a few bars and then breaks down has its real drop
     * after that breakdown: landing the opening on the cue would let the energy fall right after.
     */
    val dropMs: Long?
      get() =
        sections
          ?.firstOrNull { it.kind == SongStructure.Kind.DROP && it.startMs >= 4 * 4 * periodMs }
          ?.startMs
          ?.takeIf { it <= minOf(MAX_DROP_MS, (durationMs * 0.4).toLong()) }

    /** Where the last full-power section ends (the outro or the song's end follows). */
    val lastPowerEndMs: Long?
      get() =
        sections
          ?.lastOrNull { it.kind == SongStructure.Kind.BODY || it.kind == SongStructure.Kind.DROP }
          ?.endMs
          ?.takeIf { it >= durationMs * 0.6 }

    /** The last breakdown, when it comes late enough to leave the song there. */
    val lateBreakdownMs: Long?
      get() =
        sections
          ?.lastOrNull { it.kind == SongStructure.Kind.BREAKDOWN }
          ?.startMs
          ?.takeIf { it >= durationMs * LATE_BREAKDOWN_SHARE }

    /** Starts at full power: no intro to blend over. */
    val startsHot: Boolean
      get() = sections?.firstOrNull()?.let { it.kind != SongStructure.Kind.INTRO || it.endMs - it.startMs < 4 * 4 * periodMs } == true

    val periodMs: Double
      get() = 60_000.0 / bpm

    /** A voice (singing, rap) in its last or first seconds: a sung song, not a dance track. */
    val sung: Boolean
      get() = lastVocalMs?.let { it > durationMs - TAIL_WINDOW_MS + 1_000 } == true ||
        firstVocalMs?.let { it < HEAD_WINDOW_MS - 1_000 } == true

    val hasBeat: Boolean
      get() = gridTrusted && bpm > 0f && confidence >= MIN_CONFIDENCE

    /**
     * A dance track (house, EDM, techno), sung or not: a club tempo and a drop. Two of them are
     * blended on the beat like a DJ does, voices kept apart by the blend's placement and EQ; the
     * sung song's echo out is for when no such blend fits ("never a proper blend on the EDM playlist").
     */
    val dance: Boolean
      get() = hasBeat && bpm in DANCE_BPM && sections?.any { it.kind == SongStructure.Kind.DROP } == true

    /** Its beat over its whole length, when it was measured on the stream that plays. */
    val grid: SongGrid?
      get() {
        if (!gridTrusted || bpm <= 0f) return null
        // The middle one is kept as an offset from the start: put back where it was measured. An edit
        // measured again on the stream that plays has no bar of its own there.
        val middle = if (downbeatOffsetMs == null) null else snapNearest(durationMs / 2.0, firstBeatOffsetMs.toDouble(), periodMs)
        return SongGrid(periodMs, listOfNotNull(headAnchorMs?.toDouble(), middle, tailAnchorMs?.toDouble())).takeIf { it.beatsMs.isNotEmpty() }
      }

    /** A downbeat to build the bar grid near the start / the end from. */
    val headBars: Double
      get() = (headAnchorMs ?: downbeatOffsetMs ?: firstBeatOffsetMs).toDouble()

    val tailBars: Double
      get() = (tailAnchorMs ?: downbeatOffsetMs ?: firstBeatOffsetMs).toDouble()

    /** Where the audio really ends; a "last sound" far from the end is not believed. */
    val audibleEndMs: Double
      get() =
        (lastSoundMs?.takeIf { it >= durationMs - MAX_TRAILING_SILENCE_MS } ?: durationMs)
          .coerceAtMost(durationMs)
          .toDouble()

    /** The earliest a blend out of this song may start: inside its last minute (or quarter). */
    val earliestMixOutMs: Double
      get() = (durationMs - minOf(MAX_MIX_LEAD_MS.toDouble(), durationMs * 0.25)).coerceAtLeast(0.0)

    /** The outro start, when it lies where an outro can be. */
    val trustedMixOutMs: Long?
      get() = mixOutMs?.takeIf { it >= earliestMixOutMs && it < durationMs }

    /** The intro end, when it lies where an intro can end: a mix never starts mid-song. */
    val trustedMixInMs: Long?
      get() =
        mixInMs?.takeIf {
          it in 0..MAX_MIX_IN_MS && (durationMs <= 0 || it <= durationMs * MAX_MIX_IN_SHARE)
        }

    /** Where the first sound is, when it is near the start. */
    val trustedFirstSoundMs: Long?
      get() = firstSoundMs?.takeIf { it in 0..MAX_MIX_IN_MS }
  }

  enum class Style {
    BEAT_MATCH,
    SMOOTH,
  }

  /**
   * A long mix in stages before the same switch as [base], the plan it was made from (played when the
   * two songs cannot be put in time). The next song's opening, from [inStartMs], is looped when it is
   * shorter than the lead: [loopMs] of it, [repeats] times more, then it goes on to the switch.
   */
  data class Staged(
    val base: Plan,
    val inStartMs: Double,
    val loopMs: Double,
    val repeats: Int,
    /** A bar, as a share of the overlap. */
    val bar: Float,
    /** Where the basses swap: before the switch when the next song's opening has its beat. */
    val bassAt: Float,
    /** The bars before the switch over which its beat, where it has one, already carries the outgoing song. */
    val carryBars: Int,
    val dance: Boolean,
    /** The next song's time at the switch. */
    val landInMs: Double,
    /** The bars before the switch over which the outgoing song gives way, where the next one comes in quieter. */
    val easeBars: Int = 0,
    /** How far its bass goes down over them, to the next song's (a share of the full cut). */
    val easeCut: Float = 0f,
  )

  /**
   * A song's own beat, from the analysis of its whole length: its tempo, and beats measured at its
   * start, middle and end. A song made on a grid keeps it through an intro without drums, where a few
   * seconds of it have no beat to read.
   */
  data class SongGrid(val periodMs: Double, val beatsMs: List<Double>)

  data class Plan(
    val style: Style,
    /** Outgoing position where the blend starts. */
    val triggerMs: Long,
    /** Incoming position it starts from. */
    val incomingStartMs: Long,
    /** Length of the blend in real time. */
    val overlapMs: Long,
    /** Playback speed of the incoming song during the blend (1 = its own tempo). */
    val incomingSpeed: Float = 1f,
    /** Real time over which the incoming song returns to speed 1 after the blend. */
    val restoreMs: Long = 0L,
    /** Blend progress (0..1) where the basslines swap, on a bar. */
    val bassSwapAt: Float = 0.5f,
    /** One beat as a fraction of the blend: how fast the bass swap goes. */
    val beatFraction: Float = 0.05f,
    /** Whether the blend filters the songs (high-pass sweeps, bass swap). */
    val filters: Boolean = false,
    val reason: String = "",
    /**
     * The outgoing song's level at the end of the blend (0..1): it does not vanish there but lingers
     * quietly under the next song, fading over [tailFillMs] while that one settles at its own tempo.
     */
    val tailFill: Float = 0f,
    val tailFillMs: Long = 0L,
    /** A style the listener chose (Smart Crossmix, manual): its curves instead of the planner's. */
    val flavour: Flavour = Flavour.NONE,
    /** The club blend's curves (see clubBlend). */
    val club: Boolean = false,
    /** The long hand-over under the next song's intro (see underwater and underwaterMix): a sung song's exit. */
    val underwater: Boolean = false,
    /** Where in the overlap the outgoing song stops singing (0: before it): [underwaterMix] leaves it clear until there. */
    val lineEndsAt: Float = 0f,
    /** How good a sung song's hand-over is, about 0 to 3: its exit, the overlap it has, the next song's entry (see match). */
    val fit: Float = 0f,
    /** The outgoing voice is known to stop at [lineEndsAt], or the switch is on its beat's return: it is left whole to there. */
    val wholeToSwitch: Boolean = false,
    /** The blend runs on after the outgoing song's end: the player is moved to the next one during it, not after it. */
    val pastEnd: Boolean = false,
    /** How far (ms) the render may move the blend to put the switch where the outgoing beat comes back (0: not at all). */
    val snapMs: Long = 0L,
    /** One of the two songs sings: a blend that cannot be put in time goes [underwater]. */
    val sung: Boolean = false,
    /** The slow filter of a long club blend (see [clubSweep]): 0 none. */
    val sweep: Int = 0,
    /** A club blend whose next song sings in it: the mids swap with the basses (see clubMix). */
    val midSwap: Boolean = false,
    /** A club blend's bass swap: over this many beats each side of [bassSwapAt]. */
    val swapBeats: Float = 1f,
    /**
     * A club blend played as one of YumaPlayer's crossmix styles (filters with resonance, gates,
     * phaser, orbit, room...) instead of [clubMix]; the renderer plays it once both songs are in
     * time. Null: [clubMix] and its recipe.
     */
    val crossmix: CrossmixStyle? = null,
    /** The style's close variant (Yuma's: the longer counts at quick tempos). */
    val crossmixVariation: Int = 0,
    /**
     * A stunt's own length in beats (0: the style fills the blend). The blend keeps its length, so
     * the songs are put in time over all of it; the stunt plays its last beats up to the hand-over
     * ([bassSwapAt]), the next song silent until then and alone after.
     */
    val crossmixBeats: Int = 0,
    /** The DJ effect over an automatic transition (see pickFx). */
    val fx: Fx = Fx.NONE,
    /** A long mix in stages (see [Staged] and stagedMix). */
    val staged: Staged? = null,
    /** The same two songs handed over each at its own tempo ([underwater]): played when a club blend's beats cannot be locked. */
    val instead: Plan? = null,
    /** What is wrong with a club blend's place ([ClubPlace]). */
    val placeCost: Double = 0.0,
    /** The part of it that is the outgoing song's: where it is left. */
    val placeOutCost: Double = 0.0,
    /** From where in the blend the next song is heard: before it the two are only put in time (0: from its start). */
    val heardFrom: Float = 0f,
    /** Two beats at tempos too far apart: neither goes on under the other. */
    val clashes: Boolean = false,
    /** Two beats not too far apart: the render may take the outgoing one to the next one's tempo on a loop (BlendRenderer.bridged). */
    val bridge: Boolean = false,
    /** Each song's own beat over its whole length (see [SongGrid]). */
    val outGrid: SongGrid? = null,
    val inGrid: SongGrid? = null,
  ) {
    /**
     * A hand-over with curves of its own, synced or not: one that keeps the two songs apart, or
     * the manual style chosen, never replaced by an automatic fallback.
     */
    val ownCurves: Boolean
      get() = underwater || flavour != Flavour.NONE
  }

  /** DJ effects over an automatic transition, for variety. */
  enum class Fx {
    /** Just the blend (the bass swap). */
    NONE,
    /** A high-pass sweep: the outgoing song thins out (a synced blend: over its last 8 beats). */
    FILTER,
    /** The outgoing song's last beat into a beat-synced echo (exits only). */
    ECHO,
    /** The outgoing song slows to a stop like a turntable. */
    TAPE_STOP,
    /** The outgoing song's last two beats rolled (1/2, 1/4, 1/8 of a beat), into the one (exits only). */
    ROLL,
  }

  /**
   * Smart Crossmix's manual styles (the names of its settings), rendered by this engine on the
   * placement the planner found: the next song's landing point (its drop, or the one) stays where
   * the planner put it, on the outgoing phrase, and the style decides how the songs get there.
   */
  enum class Flavour {
    /** The planner's own choice (Smart Crossmix "Auto"). */
    NONE,
    /** Equal power, one bassline at a time, the voices kept apart by their mids. */
    SMOOTH_BLEND,
    /** The next song comes up with no bass; the basslines swap on its drop. */
    BASS_SWAP,
    /** The outgoing song's last beat rings out in a beat-synced echo over the next song's one. */
    ECHO_FADE,
    /** The outgoing song thins under a rising high-pass into the next song's beat. */
    FILTER_SWEEP,
    /** A two-bar build (the outgoing song thinning and lifting) into the next song's drop. */
    ENERGY_LIFT,
    /** A long, gentle hand-over: the outgoing song dulls under a low-pass, the next one rises. */
    CHILL_DROP,
    /** The outgoing song slows to a halt like a stopped turntable; the next one lands on the one. */
    TAPE_STOP,
  }

  /**
   * The length the listener asked for (Smart Crossmix's Short / Medium / Long), a target: the
   * longest that fits up to it is planned. Medium is the planner's own default.
   * - club blend (B): 16 / 32 / 64 beats;
   * - underwater hand-over (A): up to 10 / 18 / 28 s with both songs heard, in time or not;
   */
  enum class Length { SHORT, MEDIUM, LONG }

  /** The length preset by its name (CrossmixLength); Medium when unknown. */
  fun lengthOf(name: String?): Length = Length.entries.firstOrNull { it.name == name } ?: Length.MEDIUM

  /** Beats of a manual transition per Smart Crossmix length preset (by its name). */
  fun beatsForLength(lengthName: String?): Int =
    when (lengthName) {
      "SHORT" -> 16
      "LONG" -> 64
      else -> 32
    }

  /**
   * A manual Smart Crossmix transition: [flavour] over [lengthBeats] beats of the outgoing song.
   * Placed by the planner (the same analysis, phrases and alignment as the automatic mix): the next
   * song's landing point (its drop on a phrase boundary, or the one of an echo) becomes the style's
   * cue, the blend built around it. Two songs without a common beat keep the planner's time-based
   * placement and get the style's curves over it.
   */
  fun planStyled(
    out: Track,
    incoming: Track?,
    positionMs: Long,
    fadeMs: Long,
    flavour: Flavour,
    lengthBeats: Int,
    beatSync: Boolean = true,
    tailRoomMs: Long = 0L,
  ): Plan? {
    val planned = plan(out, incoming, positionMs, fadeMs, beatSync, tailRoomMs) ?: return null
    if (flavour == Flavour.NONE) return planned
    // Its placement only: the automatic kinds bring curves of their own, which were played instead
    // of the style chosen.
    val auto =
      planned.copy(
        underwater = false,
        club = false,
        instead = null,
        crossmix = null,
        crossmixBeats = 0,
        sweep = 0,
        midSwap = false,
        fx = Fx.NONE,
      )
    val beatMs = if (auto.style != Style.SMOOTH) auto.overlapMs * auto.beatFraction.toDouble() else 0.0
    if (beatMs <= 0.0 || incoming == null) {
      // No beat in common: the style over the planner's fade (its length is the user's crossfade
      // length times the preset); a "bar" there is two seconds.
      val bar = (2_000.0 / auto.overlapMs.coerceAtLeast(1)).toFloat().coerceIn(0.02f, 0.25f)
      return auto.copy(
        flavour = flavour,
        bassSwapAt = cueFor(flavour, 4f / bar).coerceIn(0.3f, 0.9f),
        beatFraction = bar / 4f,
        filters = true,
        reason = "${auto.reason}; manual: $flavour",
      )
    }
    val speed = auto.incomingSpeed.toDouble()
    // The landing point: where the songs change hands, on both of their forms.
    val landFrac = auto.bassSwapAt.toDouble()
    val landOut = auto.triggerMs + auto.overlapMs * landFrac
    val landIn = auto.incomingStartMs + auto.overlapMs * landFrac * speed
    val ease = easeNeeded(auto.incomingSpeed)
    val latestEnd = out.audibleEndMs - HANDOVER_ROOM_MS - ease
    val earliest = positionMs + 1_000.0
    var beats = lengthBeats.coerceIn(8, 64)
    while (beats > 8 && beats * beatMs > MAX_LONG_BLEND_MS) beats /= 2
    var shift = 0 // phrases (32 beats) the landing moves back so the blend's tail fits
    fun fits(b: Int, s: Int): Boolean {
      val c = cueFor(flavour, b.toFloat())
      val land = landOut - s * 32 * beatMs
      val start = land - c * b * beatMs
      val inStart = landIn - s * 32 * beatMs * speed - c * b * beatMs * speed
      return start >= earliest && start + b * beatMs <= latestEnd && inStart >= 0.0
    }
    while (!fits(beats, shift)) {
      when {
        beats > 8 -> beats /= 2
        shift < 2 -> {
          shift++
          beats = lengthBeats.coerceIn(8, 64)
        }
        else -> return auto.copy(flavour = flavour, reason = "${auto.reason}; manual: $flavour on the planner's placement")
      }
    }
    val c = cueFor(flavour, beats.toFloat())
    val land = landOut - shift * 32 * beatMs
    val start = land - c * beats * beatMs
    val inStart = landIn - shift * 32 * beatMs * speed - c * beats * beatMs * speed
    return auto.copy(
      style = Style.BEAT_MATCH,
      triggerMs = start.roundToLong(),
      incomingStartMs = inStart.roundToLong().coerceAtLeast(0L),
      overlapMs = (beats * beatMs).roundToLong(),
      bassSwapAt = c,
      beatFraction = 1f / beats,
      filters = true,
      tailFill = 0f,
      tailFillMs = 0L,
      flavour = flavour,
      reason = "manual $flavour, $beats beats, landing on the planner's cue" +
        (if (shift > 0) " a phrase earlier" else "") + " (${auto.reason})",
    )
  }

  /** Where a manual style lands the next song in a blend of [beats] beats (0..1). */
  private fun cueFor(flavour: Flavour, beats: Float): Float =
    when (flavour) {
      Flavour.SMOOTH_BLEND, Flavour.CHILL_DROP -> 0.5f
      // A bar after the landing: the outgoing song leaves (or echoes, or has stopped) within it.
      else -> (1f - 4f / beats).coerceIn(0.5f, 0.95f)
    }

  /** One voice at a time in a club blend: beats over which the next one is let in, and how far a voice is taken out of the mids. */
  internal const val VOICE_IN_BEATS = 3f
  internal const val VOICE_CUT = 0.85f

  /** Length of the filtered blend between two songs with a beat that are not beat-synced. */
  const val FILTERED_BLEND_MS = 16_000L

  /** The fade of a sung song left between two of its parts (see smooth). */
  private const val SUNG_FADE_MS = 6_000.0

  /**
   * @param positionMs where the outgoing song is now: a plan never starts in the past.
   * @param fadeMs the user's crossfade length, used by the smooth style.
   * @param beatSync whether a beat-matched blend may be planned: off, two songs with a beat get a
   *   filtered blend of at least [FILTERED_BLEND_MS] on the outgoing bar grid instead.
   * @param tailRoomMs time the blend must end before the outgoing song does (the mix engine eases
   *   the next song back to its own tempo and hands it over to the player there).
   */
  @Synchronized
  fun plan(
    out: Track,
    incoming: Track?,
    positionMs: Long,
    fadeMs: Long,
    beatSync: Boolean = true,
    tailRoomMs: Long = 0L,
    /**
     * Whether the blend is mixed stem by stem: the next song's vocals are then held back until its
     * first line after the blend, so they need not decide where it starts.
     */
    stems: Boolean = false,
    /** The listener's length preset (see [Length]). */
    length: Length = Length.MEDIUM,
  ): Plan? {
    blendLength = length
    // The same transition wherever the listener is in the song, as long as it is still to come: worked
    // out again from each new position, a seek changed a detail of it, and a blend rendered and ready
    // was thrown away (made twice, or no longer in time).
    val whole = planFrom(out, incoming, 0L, fadeMs, beatSync, tailRoomMs, stems)
    val room = if (whole?.style != Style.SMOOTH) 1_000L else maxOf(if (out.hasBeat) (out.periodMs * 4).roundToLong() else 0L, MIN_BLEND_ROOM_MS)
    if (whole != null && minOf(whole.triggerMs, whole.instead?.triggerMs ?: whole.triggerMs) >= positionMs + room) return whole
    return planFrom(out, incoming, positionMs, fadeMs, beatSync, tailRoomMs, stems)
  }

  private fun planFrom(out: Track, incoming: Track?, positionMs: Long, fadeMs: Long, beatSync: Boolean, tailRoomMs: Long, stems: Boolean): Plan? {
    val placed = place(out, incoming, positionMs, fadeMs, beatSync, tailRoomMs, stems) ?: return null
    // A seek into the last seconds is followed by a re-plan from the new position: a plain filtered
    // fade squeezed in right where the listener landed has nothing to put the two songs in time (it
    // starts at an arbitrary point of the phrase) and is heard as out of tempo — a plain crossfade
    // is the better answer there. A beat-matched blend is placed on the bars and stays in time, so
    // it may still be shrunk to fit.
    if (placed.style == Style.SMOOTH) {
      val room = if (out.hasBeat) out.periodMs * 4 else MIN_BLEND_ROOM_MS.toDouble()
      if (placed.triggerMs - positionMs < maxOf(room, MIN_BLEND_ROOM_MS.toDouble())) return null
    }
    val usual = if (placed.club) clubRecipe(placed, out, incoming).let { if (incoming != null) clubAgain(placed, it, out, incoming, positionMs + 1_000.0) else it } else placed.copy(fx = pickFx(placed, out, incoming))
    val chosen = (if (longMixes && incoming != null) staged(placed, usual, out, incoming, positionMs + 1_000.0) else null) ?: usual
    return chosen.copy(outGrid = out.grid, inGrid = incoming?.grid)
  }

  /** Long mixes in stages between songs that go together ([staged]). Off: every blend as before. */
  @Volatile var longMixes = false

  /**
   * The long mix, for two songs that go together: close tempos on sure grids and keys that sit well.
   * The switch stays exactly where [placed] has it (the end of a section or of the voice, the next
   * song's cue); what comes before it is longer, on whole bars: the next song's opening rises thin
   * under the outgoing song, takes over the bass, and is whole at the switch. An opening too short for
   * it is looped, 8, 4 or 2 bars of it. Null when the two do not go together or there is no opening
   * free of voice to build on.
   */
  private fun staged(placed: Plan, usual: Plan, out: Track, incoming: Track, earliest: Double): Plan? {
    if (placed.style != Style.BEAT_MATCH || !(placed.underwater || placed.club) || placed.pastEnd) return null
    if (minOf(out.confidence, incoming.confidence) < SURE_GRID || !out.gridTrusted || !incoming.gridTrusted) return null
    val dance = placed.club
    val keys = keysCompatible(out, incoming)
    if (if (dance) keys == false else keys != true) return null
    val ratio = foldRatio(out.bpm / incoming.bpm).toDouble()
    if (abs(ratio - 1) > (if (dance) RECORD_TEMPO_CHANGE.toDouble() else LONG_TEMPO_CHANGE)) return null
    val p = out.periodMs
    val bar = barOf(p)
    val inBar = bar * ratio
    val landOut = placed.triggerMs + placed.bassSwapAt.toDouble() * placed.overlapMs
    var landIn = placed.incomingStartMs + placed.bassSwapAt.toDouble() * placed.overlapMs * placed.incomingSpeed
    val sound = (incoming.trustedFirstSoundMs ?: 0L).toDouble()
    val voice = incoming.firstVocalMs?.takeIf { it < BeatAnalyzer.VOICE_HEAD_MS - 1_000 }?.toDouble()
    val outLine = out.lastVocalMs?.takeIf { it > out.durationMs - BeatAnalyzer.VOICE_TAIL_MS + 1_000 }?.toDouble()
    // Two dance tracks: the next one's whole intro under the outgoing one, and the switch on its first
    // drop. A voice in that intro only once the outgoing one has stopped singing.
    var ontoDrop = false
    if (dance) {
      val drop = incoming.sections?.firstOrNull { it.kind == SongStructure.Kind.DROP && it.startMs >= sound + 8 * inBar - inBar / 4 }
        ?.startMs?.toDouble()?.let { snapNearest(it, incoming.headBars, inBar) }?.takeIf { it <= sound + MAX_INTRO_BARS * inBar }
      val sings = voice != null && drop != null && voice < drop - inBar / 2
      if (drop != null && !(sings && outLine != null && outLine > landOut - (drop - voice!!) / ratio)) {
        landIn = drop
        ontoDrop = true
      }
    }
    val after = (Math.round((1 - placed.bassSwapAt) * placed.overlapMs / bar)).coerceIn(1L, if (dance) 8L else 2L).toInt()
    // The opening: its bars counted back from the cue, from where its drums play when that leaves some.
    if (!ontoDrop && voice != null && voice < landIn - inBar / 2) return null
    val whole = floor((landIn - sound + inBar / 8) / inBar).toInt()
    val withDrums = incoming.drumsInMs?.let { floor((landIn - it + inBar / 4) / inBar).toInt() } ?: 0
    val opening = if (withDrums >= (if (ontoDrop) 8 else 2)) minOf(withDrums, whole) else whole
    if (opening < 2) return null
    // Eight bars and more as they are (a dance track's up to sixteen); four or two, played twice.
    val lead = if (opening >= 8) minOf(opening, if (dance) 16 else 8) / 4 * 4 else if (opening >= 4) 8 else 4
    if (landOut - lead * bar < earliest) return null
    val loop = if (opening >= 8) lead else lead / 2
    val from = loop
    val repeats = if (opening >= 8) 0 else 1
    // No longer than the usual one: nothing to gain.
    if (lead * bar <= landOut - placed.triggerMs + bar / 2) return null
    // An even count of bars: the renderer counts the blend in fours of beats, and a slow song has two in a bar.
    val tail = if ((lead + after) % 2 == 0) after else after + 1
    if (landOut + tail * bar + LONG_END_ROOM_MS > out.durationMs) return null
    val overlap = (lead + tail) * bar
    val start = landIn - from * inBar
    return Plan(
      style = Style.BEAT_MATCH,
      triggerMs = (landOut - lead * bar).roundToLong(),
      incomingStartMs = minOf(start, placed.incomingStartMs.toDouble()).roundToLong().coerceAtLeast(0L),
      overlapMs = overlap.roundToLong(),
      incomingSpeed = ratio.toFloat(),
      bassSwapAt = lead.toFloat() / (lead + tail),
      beatFraction = (p / overlap).toFloat(),
      filters = true,
      sung = placed.sung || !dance,
      lineEndsAt = placed.lineEndsAt,
      wholeToSwitch = placed.wholeToSwitch,
      reason = "long mix in stages, $lead bars before the switch and $tail after" +
        (if (ontoDrop) ", on the next song's drop" else "") +
        (if (repeats > 0) ", the next song's first $loop bars looped x${repeats + 1}" else "") + " (instead of: ${placed.reason})",
      staged = Staged(usual, landIn - from * inBar, loop * inBar, repeats, (bar / overlap).toFloat(), lead.toFloat() / (lead + tail), if (dance) 0 else minOf(4, lead / 2), dance, landIn),
    )
  }

  /**
   * The long mix's stages, on whole bars up to the switch ([Plan.bassSwapAt]): the next song's highs
   * come in under the outgoing song, then its mids; the basses swap; over the last two beats before the
   * switch no bass at all, and on it the next song is whole. The outgoing song thins out from the bass
   * swap on, its voice left clear, and goes after the switch.
   */
  private fun stagedMix(plan: Plan, st: Staged, p: Float): Mix {
    val at = plan.bassSwapAt
    val bar = st.bar
    val beat = bar / 4
    fun ss(from: Float, to: Float) = smoothstep(ramp(p, from, to))
    val early = st.bassAt < at - beat
    val swapped = ss(st.bassAt - beat / 2, st.bassAt + beat / 4)
    val held = if (p < at) ss(at - 2 * beat, at - 1.5f * beat) else 0f
    val landed = ss(at - 0.1f * beat, at + 0.1f * beat)
    val half = if (early) st.bassAt else at / 2
    val opened = ss(half - bar, half)
    if (st.easeBars > 0) {
      // Into a quieter part there is no drop to cut for: a full club beat stopped on the bar left
      // the next song 6 dB down, with the hats of the first over it ("Ferrari" into "Paradise").
      // Its bass comes down over some bars to the level of the next one's, they swap on the switch,
      // and it thins out and is gone two bars after.
      val given = ss(at - st.easeBars * bar, at - bar / 2)
      val swap = ss(at - 0.25f * beat, at)
      val left = if (st.dance) ramp(p, at - st.easeBars * bar / 2, minOf(1f, at + 2 * bar)) else ramp(p, at, minOf(1f, at + 1.5f * bar))
      return Mix(
        outGain = kotlin.math.cos(PI / 2 * smoothstep(left)).toFloat(),
        inGain = 0.62f * ss(0f, minOf(2 * bar, half)) + 0.26f * opened + 0.12f * given,
        outBassCut = maxOf(st.easeCut * given, swap),
        inBassCut = 1f - swap,
        inHighPass = 0.8f - 0.3f * ss(0f, half) - 0.5f * opened,
        inMidCut = (if (st.dance) 0.5f else 0.35f) * (1f - given),
        outHighPass = 0.5f * ss(at, at + 2 * bar),
        outMidCut = 0.4f * given,
      )
    }
    val goneFrom = if (st.dance) at + bar else at
    val gone = ramp(p, goneFrom, if (st.dance) 1f else minOf(1f, at + 1.5f * bar))
    return Mix(
      outGain = kotlin.math.cos(PI / 2 * smoothstep(gone)).toFloat(),
      inGain = 0.62f * ss(0f, minOf(2 * bar, half)) + 0.26f * opened + 0.12f * landed,
      outBassCut = if (p >= at) 1f else maxOf(swapped, held),
      inBassCut = if (p >= at) 0f else maxOf(1f - swapped, held),
      inHighPass = if (p >= at) 0f else maxOf(0.8f - 0.3f * ss(0f, half) - 0.5f * opened, 0.45f * held),
      inMidCut = (if (st.dance) 0.5f else 0.35f) * (1f - landed),
      outHighPass = (if (early) 0.35f * swapped else 0f) + 0.45f * ss(at, at + 2 * bar),
      outMidCut = 0.4f * ss(at, at + bar),
      outEcho = if (!st.dance && specialEffects && p in (at - beat)..at) 0.45f else 0f,
    )
  }

  private fun place(
    out: Track,
    incoming: Track?,
    positionMs: Long,
    fadeMs: Long,
    beatSync: Boolean,
    tailRoomMs: Long,
    stems: Boolean,
  ): Plan? {
    val earliest = positionMs + 1_000
    withStems = stems
    // Two ways, and no other: two songs that go in time are laid on each other ([clubBlend]); any
    // other pair, whatever the two are and however far their tempos, is handed over ([underwater]):
    // the outgoing song to the end of a part, the next one under it up to where it starts for good.
    if (incoming != null) {
      val beats = out.hasBeat && incoming.hasBeat
      val ratio = if (beats) unstretched(foldRatio(out.bpm / incoming.bpm)) else 1f
      val close = beatSync && beats && playedOff(ratio) <= MAX_TEMPO_CHANGE && minOf(out.confidence, incoming.confidence) >= BeatAnalyzer.SHAKY_GRID
      val club = close && (out.dance && incoming.dance || !out.sung)
      // Whatever is planned in time has a hand-over planned for the pair out of time, starting no
      // earlier: a long blend kept with its two beats loose was the worst that could be heard.
      fun loose(p: Plan) = if (p.style != Style.BEAT_MATCH) p else p.copy(instead = underwater(out, incoming, maxOf(earliest, p.triggerMs), beatSync = false)?.copy(outGrid = out.grid, inGrid = incoming.grid))
      if (club) clubBlend(out, incoming, ratio, earliest)?.let { return loose(it) }
      if (beats || out.sung || incoming.sung) underwater(out, incoming, earliest, beatSync)?.let { return loose(it) }
    }
    // No beat, or no next song: the plain fade over the user's crossfade length.
    return smooth(out, incoming, earliest, fadeMs, beatSync, tailRoomMs)
  }

  /**
   * How long the next song takes to come back to its own tempo after a blend: none unstretched, 2 s
   * for a stretch under 1 % (about a BPM, not heard), the full release beyond.
   */
  private fun easeNeeded(speed: Float): Double =
    when {
      speed == 1f -> 0.0
      abs(speed - 1f) <= 0.01f -> 2_000.0
      else -> TAIL_FILL_MS.toDouble()
    }

  /** The windows the voices are read in: the first 20 s and the last 30 s of a song. */
  private const val HEAD_WINDOW_MS = 20_000L
  private const val TAIL_WINDOW_MS = 30_000L

  /** Set by [plan] for the call (the planner is single-threaded per call; see [plan]'s stems). */
  @Volatile private var withStems = false
  @Volatile private var blendLength = Length.MEDIUM

  /**
   * A stretch this small is left out: the drift over a blend is a few ms, while the stretcher's
   * splices every 20 ms smear the kicks (heard as lag).
   */
  private fun unstretched(ratio: Float): Float = if (abs(ratio - 1f) < MIN_STRETCH) 1f else ratio

  private const val MIN_STRETCH = 0.0015f

  /** How much faster or slower the outgoing song is played to be at the next one's tempo, [ratio] its own over that. */
  private fun playedOff(ratio: Float): Float = abs(1f / ratio - 1f)

  /** Tempo ratio folded by octaves (a 70 BPM song against a 140 BPM one is a 1:1 match). */
  fun foldRatio(raw: Float): Float {
    var r = raw
    if (!r.isFinite() || r <= 0f) return 1f
    while (r > 1.4f) r /= 2f
    while (r < 0.71f) r *= 2f
    return r
  }

  /** Same key, relative major/minor, or a fifth apart (neighbours on the Camelot wheel). */
  fun keysCompatible(a: Track, b: Track): Boolean? {
    val pa = a.keyPitchClass ?: return null
    val pb = b.keyPitchClass ?: return null
    // Compare on the circle of fifths, minors folded onto their relative major.
    fun fifths(pc: Int, minor: Boolean?): Int {
      val major = if (minor == true) (pc + 3) % 12 else pc
      return (major * 7) % 12
    }
    val d = abs(fifths(pa, a.keyIsMinor) - fifths(pb, b.keyIsMinor)) % 12
    return minOf(d, 12 - d) <= 1
  }

  /** How a song mixes after another (see [match]): the kind of transition first, then how good it is. */
  class Match(val tier: Int, val score: Float) {
    /** The same for a song already [heardToday], or in the last days: less wanted, not left out. */
    fun afterHearing(heardToday: Boolean, heardLately: Boolean): Match =
      if (heardToday) Match(tier, score - 1.5f) else if (heardLately) Match(tier, score - 0.75f) else this
  }

  /**
   * How [candidate] mixes after [out], from the transition the planner would really play at the
   * listener's [length]. Tiers: 2, a beat-matched blend within the renderer's stretch; 1, a sung
   * song's hand-over; 0, neither (a fade at its own tempo at best) or not analyzed.
   *
   * Three transitions in four of the logs are hand-overs of a sung song, and those were chosen by
   * tempo and key like a club blend, though the two songs hardly play together. They are scored on
   * what is heard: where the outgoing song is left, how much room the next one's opening gives and
   * whether it comes in where its beat does ([Plan.fit]). A tempo they can share still counts, the
   * two beats lock then, but no more than a clean exit and entry.
   */
  fun match(out: Track, candidate: Track?, length: Length = Length.MEDIUM): Match {
    if (candidate == null) return Match(0, 0f)
    val p = runCatching { plan(out, candidate, positionMs = 0L, fadeMs = 8_000L, tailRoomMs = 7_000L, length = length) }.getOrNull()
    val beats = out.hasBeat && candidate.hasBeat && minOf(out.confidence, candidate.confidence) >= BeatAnalyzer.SHAKY_GRID
    val off = playedOff(foldRatio(out.bpm / candidate.bpm))
    if (p?.underwater == true) {
      var score = p.fit
      if (!beats) score -= 0.3f
      else if (off <= SUNG_TEMPO_CHANGE) score += 0.8f + 0.7f * (1f - off / SUNG_TEMPO_CHANGE)
      else score -= LOOSE_COST
      if (keysCompatible(out, candidate) == true) score += 0.5f
      return Match(1, score + flow(out, candidate))
    }
    // A tempo that was not found cannot be matched ("Bull Terrier", 80 bpm read as 150 with 0.22 of
    // its beats on it, was moved up as a match for 72 bpm).
    // With a voice in it the blend locks only within its narrower limit: past it, no match either.
    val most = if ((out.sung || candidate.sung) && !(out.dance && candidate.dance)) SUNG_TEMPO_CHANGE else SYNC_TEMPO_CHANGE
    val locks = beats && off <= most && p?.style == Style.BEAT_MATCH
    var score = 0f
    // A tempo match is only worth what the two grids are worth (a shaky grid drifts in a blend),
    // and it falls fast with the stretch: a compatible key at 5.9 % apart beat three songs at
    // under 1 %, and that pair could not be beat-matched on the phone.
    if (beats && off <= SYNC_TEMPO_CHANGE) score += 3f * (1f - off / SYNC_TEMPO_CHANGE) * minOf(out.confidence, candidate.confidence).coerceIn(0.8f, 1f)
    if (keysCompatible(out, candidate) == true) score += 1f
    // Two voices at once is the clash listeners hear first: a verse running to the outgoing song's
    // end into a song that sings from its first seconds.
    val outSingsToTheEnd = out.lastVocalMs?.let { it >= out.durationMs - 15_000 } == true
    val inSingsAtOnce = candidate.firstVocalMs?.let { it <= 8_000 } == true
    if (outSingsToTheEnd && inSingsAtOnce) score -= 0.5f
    return Match(if (locks) 2 else 0, score + flow(out, candidate))
  }

  /** What carries on from one song to the next, whatever the transition: its energy and its style. */
  private fun flow(out: Track, candidate: Track): Float {
    var score = 0f
    // The energy carries on (DJ mix studies: sets ride an energy line, a sudden fall empties the
    // floor): the next song's first drop against the outgoing song's last full-power section.
    val outEnergy = out.sections?.lastOrNull { it.kind == SongStructure.Kind.BODY || it.kind == SongStructure.Kind.DROP }?.energy
    val inEnergy = candidate.sections?.firstOrNull { it.kind == SongStructure.Kind.DROP || it.kind == SongStructure.Kind.BODY }?.energy
    if (outEnergy != null && inEnergy != null) {
      val fall = outEnergy - inEnergy
      if (fall > 25) score -= 0.5f else if (abs(fall) <= 10) score += 0.25f
    }
    // The style carries on (auto-DJ systems weigh it most: djMixer's style 0.5 against key 0.3 and
    // tempo 0.2): a club track into a club track, not into a slow sung one in the middle of a set.
    if (out.sections != null && candidate.sections != null) {
      score += if (out.dance == candidate.dance) 0.5f else -0.5f
    }
    return score
  }

  /**
   * Among the next few songs ([candidates], the first being the one that would play next), the one
   * to move up so it plays next: when it mixes better than that one. Null keeps the order.
   */
  fun pickBestNext(out: Track, candidates: List<Track?>, length: Length = Length.MEDIUM): Int? =
    pickBest(candidates.map { c -> c?.let { match(out, it, length) } })

  /** The same from [matches] already worked out; null: a song not analyzed, never moved up. */
  fun pickBest(matches: List<Match?>): Int? {
    if (matches.size < 2) return null
    val first = matches[0] ?: Match(0, 0f)
    val best = matches.indices.filter { matches[it] != null }
      .maxWithOrNull(compareBy<Int>({ matches[it]!!.tier }, { matches[it]!!.score }, { -it })) ?: return null
    if (best == 0) return null
    val m = matches[best]!!
    return if (m.tier > first.tier || m.score >= first.score + CLEARLY_BETTER) best else null
  }

  /** Tempos apart the renderer still beat-matches (its stretch limit, BlendRenderer.MAX_STRETCH). */
  const val SYNC_TEMPO_CHANGE = 0.06f

  /** Two beats that cannot be laid on each other: any song that can is a better next one. */
  private const val LOOSE_COST = 0.5f

  /** How much better a candidate must mix to be worth moving up: a key, or a closer tempo. */
  private const val CLEARLY_BETTER = 0.75f

  /**
   * Two songs that go in time laid on each other, for the length the listener asked for (see
   * [Length]). Where one is left, where the other takes over and for how long both play are chosen
   * together ([ClubPlace]), the switch half way through the blend or where the songs' own form asks
   * for it. Null when every place has something plainly wrong: the pair is handed over instead.
   */
  private fun clubBlend(out: Track, incoming: Track, speed: Float, earliest: Long): Plan? {
    // The listener's length, one pair in three a step shorter (Medium and Long): not every
    // blend the same length ("different lengths").
    val shorter = clubSweep < 0 && blendLength != Length.SHORT && Math.floorMod(pairSeed(out, incoming, 0x1E9), 3L) == 0L
    val lengths =
      when (blendLength) {
        Length.SHORT -> listOf(16, 8)
        Length.MEDIUM -> listOf(32, 16, 8)
        Length.LONG -> listOf(64, 32, 16, 8)
      }.let { if (shorter) it.drop(1) else it }
    val place = clubPlace(out, incoming, speed, earliest.toDouble())
    // The switch half way, or where the song's own form asks for it: a quarter or three quarters in.
    val shapes = lengths.flatMapIndexed { i, n ->
      listOf(n / 2 to 0.0, n / 4 to 0.08, n * 3 / 4 to 0.08).filter { it.first % 4 == 0 && n - it.first >= 4 }
        .map { (before, cost) -> ClubPlace.Shape(n, before, LENGTH_COST * i + cost) }
    }
    val spot = place.best(shapes)?.takeIf { it.cost <= WORST_CLUB } ?: return null
    return clubPlan(out, spot, speed, place.inLine)
  }

  private fun clubPlace(out: Track, incoming: Track, speed: Float, earliest: Double) =
    // The render rides the outgoing song and never stretches the next one: no room is kept for its
    // tempo to ease back.
    ClubPlace(out, incoming, speed.toDouble(), earliest, minOf(out.audibleEndMs - HANDOVER_ROOM_MS, out.durationMs - CLUB_END_ROOM_MS), withStems)

  private fun clubPlan(out: Track, spot: ClubPlace.Spot, speed: Float, inLine: Double?): Plan {
    val p = out.periodMs
    val inP = p * speed
    val start = spot.landing - spot.before * inP
    return Plan(
      style = Style.BEAT_MATCH,
      triggerMs = (spot.swap - spot.before * p).roundToLong(),
      incomingStartMs = start.roundToLong().coerceAtLeast(0L),
      overlapMs = (spot.beats * p).roundToLong(),
      incomingSpeed = speed,
      restoreMs = if (speed == 1f) 0L else (RESTORE_BEATS * p).roundToLong(),
      bassSwapAt = spot.before.toFloat() / spot.beats,
      beatFraction = (1.0 / spot.beats).toFloat(),
      filters = true,
      club = true,
      // The next song singing in the blend: the mids swap with the basses, one voice at a time even
      // where the outgoing one's is missed.
      midSwap = inLine != null && inLine < start + spot.beats * inP,
      placeCost = spot.cost,
      placeOutCost = spot.outCost,
      reason = "club blend ${spot.beats} beats, the switch at %.1f s, the next song's %.1f s; ${spot.note}".format(java.util.Locale.US, spot.swap / 1000, spot.landing / 1000),
    )
  }

  /**
   * The blend's place again once its look is drawn: a style hands over at a beat of its own, a stunt
   * lands on the next song's full power. A look that has no place as good is left: the plain blend.
   */
  private fun clubAgain(base: Plan, plan: Plan, out: Track, incoming: Track, earliest: Double): Plan {
    val beats = Math.round(1f / plan.beatFraction)
    val before = Math.round(plan.bassSwapAt * beats)
    if (plan.crossmix == null) return plan
    val place = clubPlace(out, incoming, plan.incomingSpeed, earliest)
    val landing = if (plan.crossmix?.entersAtEnd == true) plan.incomingStartMs + before * out.periodMs * plan.incomingSpeed else null
    val spot = place.best(listOf(ClubPlace.Shape(beats, before, 0.0)), landing)
    if (spot == null || (forcedStyle == null && spot.cost > base.placeCost + LOOK_COST)) return base
    // Nor one that has a singing song come in later than the blend itself did: its lines are lost.
    val baseLanding = base.incomingStartMs + base.bassSwapAt * base.overlapMs * base.incomingSpeed
    if (forcedStyle == null && base.midSwap && spot.landing > baseLanding + out.periodMs) return base
    val moved = clubPlan(out, spot, plan.incomingSpeed, place.inLine)
    // A stunt is no reason to leave the outgoing song at a poorer moment (in the middle of a part).
    if (forcedStyle == null && plan.crossmix?.entersAtEnd == true && spot.outCost > base.placeOutCost + 0.2) return base
    return plan.copy(triggerMs = moved.triggerMs, incomingStartMs = moved.incomingStartMs, midSwap = moved.midSwap, reason = moved.reason)
  }

  /**
   * Any other pair handed over: both heard together for as long as the listener asked, the outgoing
   * song filtered under the next one's opening, and the switch for good as the next one starts to
   * sing. Built backwards from there:
   * - the cue in the next song: the bar its first line starts on; a line later than [LATE_VOCAL_MS]
   *   (or none heard) gives way to its first drop or full section before it;
   * - where the outgoing song is left, and how long the two play before and after it: [SongExit].
   * The next song is never stretched (the render rides the outgoing one), so nothing has to ease back
   * after the blend: only the player's hand-over needs room. Null when nothing fits.
   */
  private fun underwater(out: Track, incoming: Track, earliest: Long, beatSync: Boolean): Plan? {
    val matched = beatSync && out.hasBeat && incoming.hasBeat
    val ratio = if (matched) unstretched(foldRatio(out.bpm / incoming.bpm)) else 1f
    val locked = matched && playedOff(ratio) <= SUNG_TEMPO_CHANGE
    val speed = if (locked) ratio else 1f
    // Two steady beats not laid on each other: whatever their tempos, one is never left running under
    // the other. After the switch the outgoing one goes at once, its drums under the next one's drifted
    // apart for seconds ("Whip Whip" -> "Suzuki", 100 and 96 bpm, 70 ms off by the end).
    val clash = out.hasBeat && incoming.hasBeat && !locked
    val p = if (out.hasBeat) out.periodMs else 500.0
    val bar = barOf(p)
    val inBar = barOf(incoming.periodMs)
    val target = when (blendLength) { Length.SHORT -> 10_000.0; Length.MEDIUM -> 18_000.0; Length.LONG -> 28_000.0 }

    val inStart = (incoming.trustedFirstSoundMs ?: 0L).toDouble()
    val entry = underwaterCue(incoming, inStart, inBar, target * speed, clash).let { c ->
      // Out of time the next song takes over where its own beat comes in: its opening without it is
      // heard under the outgoing song for as long as it is, and the two beats never meet.
      val beatIn = incoming.drumsInMs?.takeIf { clash && it >= inStart + UNDERWATER_CLASH_LEAD_MS && it < c.ms - PICKUP_MS }
      if (beatIn == null) c else Cue(snapNearest(beatIn.toDouble(), incoming.headBars, inBar), true)
    }
    val cue = entry.ms
    // Voices over its intro, the song coming in after them ([underwaterCue]): only its last bar is
    // heard under the outgoing song, or two songs sing at once for the length of it.
    val sungIntro = incoming.firstVocalMs != null && incoming.firstVocalMs < cue - 1.1 * inBar
    val intro = (cue - inStart).coerceAtLeast(0.0).let { if (sungIntro) minOf(it, inBar) else it } / speed

    val end = out.audibleEndMs
    val limit = minOf(end - HANDOVER_ROOM_MS, (out.durationMs - UNDERWATER_ROOM_MS).toDouble()) - END_MARGIN_MS
    val inSings = incoming.firstVocalMs?.let { it < BeatAnalyzer.VOICE_HEAD_MS - 1_000 && it < cue + 8_000 } == true
    // Its drums under the outgoing ones drift apart before the switch too ("Paradiso" -> "Bull
    // Terrier", 72 and 80 bpm, 22 s under with its drums in from 11 s). A beatless opening may be as
    // long as asked for; any other one is a pickup, heard for a moment before it takes over.
    val drumsIn = incoming.drumsInMs?.toDouble()
      ?: incoming.sections?.firstOrNull { it.kind != SongStructure.Kind.INTRO }?.startMs?.toDouble()
    val clashLead = maxOf(UNDERWATER_CLASH_LEAD_MS, 2 * bar)
    val clashing = clash && (drumsIn == null || cue - drumsIn > PICKUP_MS + 500)
    val lead = minOf(target, intro).let { if (clashing) minOf(it, clashLead) else it }
    // It goes on under the next song no longer than until that one is there with all it has.
    val power = incoming.sections?.firstOrNull { (it.kind == SongStructure.Kind.DROP || it.kind == SongStructure.Kind.BODY) && it.startMs > cue + inBar }?.startMs
    val exit = SongExit(out, earliest.toDouble())
    val spot = exit.best(
      SongExit.Room(
        lead = lead,
        target = target,
        tail = if (clash) UNDERWATER_CLASH_TAIL_MS else (power?.let { (it - cue) / speed } ?: UNDERWATER_TAIL_MS).coerceIn(UNDERWATER_CLASH_TAIL_MS, UNDERWATER_TAIL_MS),
        limit = limit,
        stretch = maxOf(1.0, speed.toDouble()),
        inTime = locked,
        dance = out.dance && out.confidence >= SURE_GRID,
        nextSings = inSings,
      ),
    ) ?: return null
    // Off the bars the two beats are not laid on each other: each song at its own tempo.
    val inTime = locked && spot.onBar
    val rate = if (inTime) speed else 1f
    val pastEnd = spot.pastEnd
    val len = spot.before + spot.after
    val lastLine = exit.lastLine
    // Where the outgoing voice stops in the blend: the end of the last verse heard before the switch
    // (one running over it: the switch itself; the next part's pickup left out).
    val heard = if (exit.singsIn(spot.swap - bar, spot.swap) == null) null
      else exit.verses.filter { it.first < spot.swap && !(exit.pickup(spot.swap) && it.last > spot.swap) }.maxOfOrNull { it.last }?.toDouble()
    val quietFrom = when {
      lastLine == null -> null
      // A chorus the detector hears only in snatches: one of them shortly after the last line, up to
      // the switch or just over it, and it is still being sung ("PASSI", its last chorus faded 5 s
      // before its end). Snatches further on are the next part's ("WESH POTO", quiet for 6 s).
      lastLine <= spot.swap -> if (!exit.onEdge(spot.swap)) lastLine else {
        var q: Double = lastLine
        for (r in out.tailVoices?.ranges.orEmpty()) if (r.last > q && r.first < spot.swap + bar && r.first - q <= SNATCH_GAP_MS) q = r.last.toDouble()
        minOf(q, spot.swap)
      }
      else -> minOf(heard ?: spot.swap, spot.swap)
    }
    // A voice that only goes on past the switch is faded under it as before: held whole and then
    // dropped in the middle of a word, it was heard as a cut.
    val lineOver = (lastLine != null && lastLine <= spot.swap + p / 2) || (heard != null && heard <= spot.swap + p / 2)
    // The bar grid and the parts can be off the music by a bar: the render has the song itself.
    val sure = exit.edges.any { abs(it - spot.swap) <= bar / 3 } && out.confidence >= SURE_GRID
    val snap = if (inTime || !out.hasBeat || !exit.onEdge(spot.swap)) 0L
      else if (sure || (lineOver && quietFrom != null && spot.swap - quietFrom < p)) (barOf(p) / 3).roundToLong() else SNAP_MS
    val drop = if (!out.dance) null else out.sections.orEmpty().lastOrNull { it.kind == SongStructure.Kind.DROP && it.endMs <= spot.swap + bar / 3 }
    val hushed = drop?.let { minOf(spot.before, it.endMs - UNDER_DROP_BARS * bar - (spot.swap - spot.before)) }?.takeIf { it > p } ?: 0.0
    // The tempos a loop of the outgoing song can be ridden across; one pair in four keeps the plain
    // hand-over or its stunt, for variety.
    val bridge = loopBridges && clash && minOf(out.confidence, incoming.confidence) >= BeatAnalyzer.SHAKY_GRID &&
      foldRatio(out.bpm / incoming.bpm) in 1 / BRIDGE_TEMPO_CHANGE..BRIDGE_TEMPO_CHANGE && Math.floorMod(pairSeed(out, incoming, 0xB41D), 4L) != 0L
    val handOver = Plan(
      style = if (inTime) Style.BEAT_MATCH else Style.SMOOTH,
      heardFrom = (maxOf(hushed, if (clashing) spot.before - PICKUP_MS else 0.0) / len).toFloat(),
      triggerMs = (spot.swap - spot.before).roundToLong(),
      incomingStartMs = (cue - spot.before * rate).roundToLong().coerceAtLeast(0L),
      overlapMs = len.roundToLong(),
      incomingSpeed = rate,
      restoreMs = 0L,
      bassSwapAt = (spot.before / len).toFloat(),
      beatFraction = (p / len).toFloat(),
      filters = true,
      underwater = true,
      sung = true,
      lineEndsAt = quietFrom?.let { ((it - spot.swap + spot.before) / len).toFloat().coerceIn(0f, (spot.before / len).toFloat()) } ?: 0f,
      wholeToSwitch = lineOver,
      pastEnd = pastEnd || (bridge && spot.swap + BRIDGE_MOST_MS > limit),
      bridge = bridge,
      snapMs = if (pastEnd) 0L else snap,
      clashes = clash,
      fit = (2 - spot.cost + (if (entry.sure) 0.5 else 0.0) - (if (clash) 0.4 else 0.0)).toFloat(),
      reason = "underwater %.0f s before the next song's %s (%.1f s), %.0f s after, ".format(java.util.Locale.US, spot.before / 1000, if (inSings) "first line" else "drop", cue / 1000, spot.after / 1000) +
        (if (inTime) "beat-matched" else "at its own tempo") +
        (lastLine?.let { ", the switch %+.1f s from its last line".format(java.util.Locale.US, (spot.swap - it) / 1000) } ?: "") +
        ", cost %.2f".format(java.util.Locale.US, spot.cost) +
        (if (pastEnd) ", going on after its end" else ""),
    )
    return rapStunt(handOver, out, incoming, spot.swap, cue, rate, p, if (pastEnd) end + PAST_END_STUNT_MS else limit, earliest.toDouble(), spot.before < 2 * bar && !sungIntro, quietFrom) ?: handOver
  }

  /**
   * The hand-overs of sung songs (rap above all) were all the same underwater fade. With the special
   * effects on, some end on a stunt, as a DJ leaves a rap record: the long underwater blend as it was,
   * then over its last beats up to the switch the outgoing song plays an echo out, a backspin, a
   * rewind, a tape stop..., and the next song is whole there on its cue. Added to the blend, not in
   * place of it: in place of it the rap mixes came out a few seconds long. The stunts that need no
   * common beat only: these songs are mostly not beat-matched. Always when the next song sings at
   * once (no blend before the switch: the stunt brings it in), otherwise one pair in three, drawn per
   * pair. Null keeps the underwater hand-over.
   */
  private fun rapStunt(
    plan: Plan,
    out: Track,
    incoming: Track,
    swap: Double,
    cue: Double,
    speed: Float,
    p: Double,
    limit: Double,
    earliest: Double,
    noRoomBefore: Boolean,
    quietFrom: Double?,
  ): Plan? {
    if (!specialEffects || !out.hasBeat) return null
    val asked = forcedStyle?.takeIf { f -> RAP_STUNTS.any { it.first == f } }
    // A stunt takes the outgoing song away for the next one to be whole on its cue. Where that one still
    // has seconds of its bare opening there, there was nothing to land on: the hand-over alone, the
    // outgoing song's bass under it till the next one's comes in. An intro with its drums in already is
    // landed on all the same.
    val drumsThere = incoming.drumsInMs?.let { it <= cue + barOf(incoming.periodMs) } == true
    if (asked == null && !(plan.clashes && noRoomBefore && drumsThere) && incoming.sections?.firstOrNull { cue >= it.startMs - p && cue < it.endMs - BARE_LANDING_MS }?.kind == SongStructure.Kind.INTRO) return null
    // One pair in two; two in three of those out of time, which have little else to be heard for.
    if (asked == null && !noRoomBefore && Math.floorMod(pairSeed(out, incoming, 0x5717), 6L) >= (if (plan.clashes) 4L else 3L)) return null
    fun energy(t: Track, ms: Double) = t.sections?.firstOrNull { ms >= it.startMs && ms < it.endMs }?.energy
    val outE = energy(out, swap - 4 * p)
    val inE = energy(incoming, cue + 4 * incoming.periodMs)
    val delta = if (outE != null && inE != null) (inE - outE) / 100f else 0f
    val pool = RAP_STUNTS.filter { (style, _) ->
      if (asked != null) style == asked else when (style.use) {
        StyleUse.Lift -> delta >= 0f
        StyleUse.Fall -> delta <= 0f
        else -> true
      }
    }
    // What a stunt does to the sound (a record pulled back or stopped, a filter closed) starts once
    // the words are over: three seconds of them were allowed under it, and the last words were lost
    // wherever the switch fell ("64 Barre di Terrore", a backspin over its line). One that leaves
    // the voice whole up to the switch (an echo, a room) may be over it.
    val handBefore = swap - plan.triggerMs
    val free = quietFrom?.let { swap - it + STUNT_OVER_VOICE_MS } ?: Double.MAX_VALUE
    fun clear(style: CrossmixStyle) = style.spoilsBeats * p <= free
    fun fitting(style: CrossmixStyle) = style.lengths.filter { it * p <= handBefore + 1 }.maxOrNull()
    // After the switch: its fade and what it leaves ringing, in whole bars of the render's count.
    fun ringing(style: CrossmixStyle, before: Double, least: Double): Double {
      val need = maxOf(4, 2 + style.tailBeats) * p
      if (least >= need - 1) return least
      var after = need
      while (abs(((before + after) / p) / 4 - Math.round((before + after) / p / 4)) > 1e-3) after += p
      return after
    }
    // One that would ring on past the room there is, is not drawn: drawn all the same, there was none.
    fun rings(style: CrossmixStyle): Boolean {
      val inside = fitting(style)
      val after = if (inside != null) ringing(style, handBefore, plan.overlapMs - handBefore) else ringing(style, style.lengths.min() * p, 0.0)
      return after <= plan.overlapMs - handBefore + 1 || swap + after <= limit
    }
    val fit = pool.filter { (style, _) -> clear(style) && rings(style) && (noRoomBefore || fitting(style) != null) }
    if (fit.isEmpty()) return null
    var pick = Math.floorMod(pairSeed(out, incoming, 0x5718), fit.sumOf { it.second }.toLong()).toInt()
    val style = fit.first { (_, weight) -> (pick < weight).also { pick -= weight } }.first
    val inside = fitting(style)
    if (inside != null) {
      // Over the blend's last beats; after the switch, at least its fade and what it leaves ringing.
      val after = ringing(style, handBefore, plan.overlapMs - handBefore)
      if (after > plan.overlapMs - handBefore + 1 && swap + after > limit) return null
      val overlap = handBefore + after
      return plan.copy(
        overlapMs = overlap.roundToLong(),
        heardFrom = (plan.heardFrom * plan.overlapMs / overlap).toFloat(),
        bassSwapAt = (handBefore / overlap).toFloat(),
        beatFraction = (p / overlap).toFloat(),
        crossmix = style,
        crossmixBeats = inside,
        reason = "${plan.reason}; stunt ${style.label} over its last $inside beats",
      )
    }
    // No blend before the switch (the next song sings at once): the stunt's beats before it, the next
    // song heard under them from its own start on.
    val beats = style.lengths
      .filter { it * p * speed <= cue + 1 && swap - it * p >= earliest }
      .maxOrNull() ?: run {
        // It has nothing before its first line to be heard under them: the stunt alone, on the outgoing
        // song before the blend begins, and the next one from its first sound on the switch.
        val alone = if (!plan.clashes) null else style.lengths.filter { swap - it * p >= earliest + STUNT_ALONE_MS && it * p <= STUNT_ALONE_MS }.maxOrNull()
        if (alone == null) return null
        val after = ringing(style, handBefore, plan.overlapMs - handBefore)
        if (after > plan.overlapMs - handBefore + 1 && swap + after > limit) return null
        val overlap = handBefore + after
        return plan.copy(
          overlapMs = overlap.roundToLong(),
          heardFrom = (plan.heardFrom * plan.overlapMs / overlap).toFloat(),
          bassSwapAt = (handBefore / overlap).toFloat(),
          beatFraction = (p / overlap).toFloat(),
          crossmix = style,
          crossmixBeats = alone,
          reason = "${plan.reason}; stunt ${style.label} over the $alone beats before it",
        )
      }
    val before = beats * p
    val after = ringing(style, before, 0.0)
    if (swap + after > limit) return null
    val overlap = before + after
    return plan.copy(
      triggerMs = (swap - before).roundToLong(),
      incomingStartMs = (cue - before * speed).roundToLong().coerceAtLeast(0L),
      overlapMs = overlap.roundToLong(),
      bassSwapAt = (before / overlap).toFloat(),
      beatFraction = (p / overlap).toFloat(),
      crossmix = style,
      crossmixBeats = beats,
      heardFrom = if (plan.clashes) (maxOf(0.0, before - PICKUP_MS) / overlap).toFloat() else 0f,
      midSwap = false,
      lineEndsAt = 0f,
      reason = "${plan.reason}; stunt ${style.label} over its last $beats beats",
    )
  }

  /** Whether a pair out of time may be bridged by a loop ([Plan.bridge]). */
  @Volatile var loopBridges = true
  private const val BRIDGE_TEMPO_CHANGE = 1.25f
  private const val BRIDGE_MOST_MS = 11_000.0

  /** A bar in ms: a song counted at half time (over [SLOW_BEAT_MS] a beat) has two bars in four of its beats. */
  private fun barOf(periodMs: Double): Double = if (periodMs > SLOW_BEAT_MS) 2 * periodMs else 4 * periodMs

  /** The next song's entry, and whether its beat is known to come in there. */
  private class Cue(val ms: Double, val sure: Boolean)

  /** Where the next song takes over for good (see [underwater]); [plain] after its start when nothing marks it. */
  private fun underwaterCue(incoming: Track, start: Double, bar: Double, plain: Double, loose: Boolean): Cue {
    // The bar a moment belongs to: the one it is in, the next when it comes a beat before it (a pickup).
    fun barAt(t: Double): Double =
      if (!incoming.hasBeat) t else snapDown(t + bar / 4, incoming.headBars, bar).let { if (it < start - 1) it + bar else it }
    fun onBar(t: Double) = if (incoming.hasBeat) snapNearest(t, incoming.headBars, bar) else t
    val deepest = minOf(UNDERWATER_DEEPEST_MS, incoming.durationMs * 0.4)
    val line = incoming.firstVocalMs?.takeIf { it < BeatAnalyzer.VOICE_HEAD_MS - 1_000 }?.toDouble()
    val section = incoming.sections?.firstOrNull { it.kind != SongStructure.Kind.INTRO }?.startMs?.toDouble()
    if (line != null && line <= LATE_VOCAL_MS) {
      // The end of its intro, when the first words are a pickup to it (about a bar before) or it is
      // the verse's own start. On the words' bar the switch fell a bar early, on the intro
      // ("SFNAIgRLrIU": 14.7 s, its beat at 16.5).
      if (section != null && section >= start + bar && section >= line - PART_BEFORE_LINE_MS && section <= line + 1.1 * bar) return Cue(onBar(section), true)
      // Words over a long quiet intro, its beat much later: the song starts for good with that. Not
      // when its drums are in well before that section, which is then only its first part at full
      // power ("sdVvp61_M0I": sung from 13.5 s, drums from 17.3, entered at 27.6).
      val drumsFirst = section != null && incoming.drumsInMs?.let { it >= start + bar && section - it > 8 * incoming.periodMs } == true
      if (section != null && !drumsFirst && section - line in QUIET_SUNG_INTRO_MS && section <= deepest && incoming.sections.first().energy <= QUIET_INTRO_ENERGY) {
        return Cue(onBar(section), true)
      }
      // Its beat already going as the voice starts: the voice's bar is the entry.
      val going = incoming.drumsInMs?.let { it <= line + bar / 2 } == true
      // A part that starts just before it is where the verse does: the first words over an intro's
      // sounds are often missed ("Icy Subzero": its verse and its beat come in at 17 s, the voice is
      // sure from 21.2 s, and the switch there fell inside the verse).
      val part = incoming.parts?.lastOrNull { it.startMs >= start + 8_000 && it.startMs <= line && it.startMs >= line - PART_BEFORE_LINE_MS }
      return Cue(if (part == null) barAt(line) else onBar(part.startMs.toDouble()), going)
    }
    // No voice heard near its start (often a voice the detector misses): its first part at full power.
    // Far into a song that is already going, that skipped its first half minute and more: there it is
    // where its drums come in, or its opening played under the outgoing song from the start.
    val quietIntro = (incoming.sections?.firstOrNull()?.energy ?: 0) <= QUIET_INTRO_ENERGY
    val power = incoming.sections
      ?.firstOrNull { (it.kind == SongStructure.Kind.DROP || it.kind == SongStructure.Kind.BODY) && it.startMs >= start + 8_000 }
      ?.startMs?.toDouble()?.takeIf { quietIntro || it <= start + LATE_VOCAL_MS }
      ?: incoming.drumsInMs?.toDouble()?.takeIf { it >= start + 8_000 && it <= start + LATE_VOCAL_MS }
    listOfNotNull(line, power).minOrNull()?.let { barAt(it) }?.takeIf { it <= deepest }?.let { return Cue(it, power != null) }
    // Nothing marks it. Out of time it takes over all at once, so on something: where its first part
    // changes ("Summer Thing", let in at a bar like any other of an intro of 83 s).
    if (loose) (incoming.sections.orEmpty().drop(1).map { it.startMs } + incoming.parts.orEmpty().drop(1).map { it.startMs })
      .filter { it >= start + 8_000 && it <= start + LATE_VOCAL_MS }.minOrNull()?.let { return Cue(onBar(it.toDouble()), true) }
    return Cue(barAt(start + plain), false)
  }

  /**
   * The underwater hand-over's levels and EQ, around the switch at [Plan.bassSwapAt]:
   * - the next song is heard early (a quarter into the overlap) with no bass and its middle held
   *   back, so the outgoing voice has that band; it opens over the last bar and is whole at the switch;
   * - the outgoing song goes under a low-pass that closes slowly (to ~3 kHz), still there at nearly
   *   its level; at the switch it drops to half, dull and with no middle, and fades;
   * - while the outgoing song still sings it is left clear and full, the next one only hinted under
   *   it: the verse is heard out, and the going under starts as its last line ends. Sung up to the
   *   switch, all of it happens in the last beat and a half: spread over the four beats before (the
   *   last third for the low-pass), the change was heard on the last words, wherever the switch was;
   * - one bass at a time: swapped over a beat at the switch. At different tempos two beats would
   *   fight, so the outgoing song gives up its kick and bass in the bar before it, as the next one's
   *   middle opens.
   */
  fun underwaterMix(plan: Plan, p: Float): Mix {
    fun ss(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    fun between(from: Float, to: Float): Float = if (to <= from) (if (p >= to) 1f else 0f) else ss((p - from) / (to - from))
    val c = plan.bassSwapAt
    // A real beat (a song counted at half time has two in one of its own).
    val beat = plan.beatFraction * if (plan.overlapMs * plan.beatFraction > SLOW_BEAT_MS) 0.5f else 1f
    val apart = plan.style != Style.BEAT_MATCH
    // How far into the overlap before the switch (a switch right at the start: all of it).
    // Up to [Plan.heardFrom] the outgoing song is alone.
    val h = plan.heardFrom.coerceIn(0f, c)
    val q = if (c - h > 1e-4f) ((p - h) / (c - h)).coerceIn(0f, 1f) else 1f
    fun along(from: Float, to: Float): Float = ss((q - from) / (to - from))
    // The overlap after its last line (at least the last beat): the outgoing song goes under there.
    val silentFrom = if (c - h <= 1e-4f) 0f else if (plan.wholeToSwitch) ((minOf(plan.lineEndsAt, c - beat) - h) / (c - h)).coerceIn(0f, 1f) else ((plan.lineEndsAt - h) / (c - h)).coerceIn(0f, 0.67f)
    // Sung (nearly) up to the switch: the outgoing song stays whole to it, and goes under just after.
    val late = plan.wholeToSwitch && plan.lineEndsAt > c - 2 * beat && plan.lineEndsAt > 0f
    // The next song opens from here at the earliest: not over the last line.
    fun fromLine(beats: Float): Float = if (!plan.wholeToSwitch) c - beats * beat else maxOf(c - beats * beat, minOf(plan.lineEndsAt, c - 1.5f * beat))
    fun under(from: Float, to: Float): Float = along(silentFrom + (1 - silentFrom) * from, silentFrom + (1 - silentFrom) * to)
    val swap = between(c - beat, c + beat / 4)
    val after = between(if (late) c - beat / 4 else c - beat, c + beat)
    fun outUnder(from: Float, to: Float): Float = if (late) after else under(from, to)
    // Out of time the next song is heard for a moment only: the outgoing one closes over its last eight
    // beats all the same, the change heard coming.
    val closing = if (!plan.clashes || late) 0f else {
      val from = maxOf(c - 8 * beat, if (plan.wholeToSwitch) minOf(plan.lineEndsAt, c) else 0f)
      0.6f * between(from, maxOf(c - beat, from + beat))
    }
    // Nothing jumps at the first frame when the switch comes early.
    val eased = between(h, h + 2 * beat)
    // It opens over the last bar, or at different tempos as the outgoing beat leaves: the two thin
    // at once were a hole of 3 s before the switch (12 dB down), and a jump on it.
    val openBy = if (apart) maxOf(under(0.5f, 1f), between(fromLine(4f), c)) else between(fromLine(4f), c)
    val underGain = 1f - 0.2f * outUnder(0.3f, 1f)
    val tail = if (c >= 1f) 0f else ((p - c) / (if (plan.clashes) minOf(1f - c, 2 * beat) else 1f - c)).coerceIn(0f, 1f)
    val outGain = (underGain + (0.5f - underGain) * after) * cos(tail * PI / 2).toFloat()
    val inThin = if (apart) 0.62f else 0.55f - 0.2f * along(0.3f, 0.8f)
    return Mix(
      outGain = 1f + (outGain - 1f) * eased,
      inGain = (if (silentFrom > 0.2f) 0.5f * along(0f, 0.25f) + 0.3f * under(0f, 0.3f) else 0.8f * along(0f, 0.25f)) + 0.2f * between(fromLine(2f), c),
      outBassCut = maxOf(swap, if (apart) between(fromLine(4f), maxOf(c - beat, fromLine(4f) + beat)) * eased else 0f),
      inBassCut = 1f - swap,
      outLowPass = maxOf((0.55f * outUnder(0.05f, 0.7f) + 0.2f * after + 0.15f * tail) * eased, closing),
      inHighPass = inThin * (1f - openBy),
      outMidCut = 0.5f * after * eased,
      inMidCut = 0.45f * (1f - maxOf(under(0.2f, 0.7f), between(fromLine(3f), c - beat / 2))),
      outEcho = if (plan.clashes && specialEffects && p >= c - beat && p < c) 0.5f else 0f,
    )
  }

  /**
   * YumaPlayer's plain crossfade (MusicServiceCrossfadeMath, Copyright (C) 2026 MuwMix): equal
   * power (the next song sin, the outgoing one cos), the outgoing one ducked a further
   * -6 dB x sin^2: the two in phase peak at 1.21 instead of 1.41 (Yuma's test allows 1.25); the
   * limiter takes the rest.
   */
  fun fadeMix(p: Float): Mix {
    val a = p.coerceIn(0f, 1f) * (PI / 2)
    val s = sin(a)
    val duck = Math.pow(10.0, -6.0 * s * s / 20.0)
    return Mix(outGain = (cos(a) * duck).toFloat().coerceAtLeast(0f), inGain = s.toFloat())
  }

  /**
   * The club blend as ClubCraft's automix plays it (BassSwap, no effects): the next song comes up
   * under the outgoing one with no bass, the basses swap over two beats at [Plan.bassSwapAt] (one
   * bassline at a time, never none), then the outgoing song fades. The outgoing song stays full to
   * the swap: the bass carries most of a club track's energy, so the loudness holds.
   * Before, a three-band EQ routine (highs, mids, a one-beat bass swap) with a high-pass on top on
   * half the pairs: heard as a quick switch "effects everywhere".
   */
  internal fun clubMix(plan: Plan, p: Float): Mix {
    val swap = plan.bassSwapAt
    val beat = plan.beatFraction
    val half = plan.swapBeats * beat
    val s = smoothstep(ramp(p, swap - half, swap + half))
    // The mids over 8 beats around the swap and only half down: a 2-beat swap at 0.7 was heard as
    // "too abrupt and fast".
    val m = smoothstep(ramp(p, swap - 4 * beat, swap + 4 * beat))
    // A next song that sings from its first bars was heard singing all through the blend, and was in
    // the middle of its lines when it took over: only its hats and air until the last beats before
    // that. From there on the outgoing one's is gone, heard by the detector or not.
    val waiting = if (plan.midSwap) 1f - smoothstep(ramp(p, swap - VOICE_IN_BEATS * beat, swap)) else 0f
    val left = if (plan.midSwap) smoothstep(ramp(p, swap, swap + 2 * beat)) else 0f
    val base = Mix(
      outGain = kotlin.math.cos(PI / 2 * ramp(p, swap, 1f)).toFloat(),
      inGain = sin(PI / 2 * ramp(p, 0f, swap)).toFloat(),
      outBassCut = s,
      inBassCut = 1f - s,
      outMidCut = if (plan.midSwap) VOICE_CUT * left else 0f,
      inMidCut = if (plan.midSwap) maxOf(0.5f * (1f - m), VOICE_CUT * waiting) else 0f,
      inHighPass = waiting,
      // An echo out: the outgoing song's last two beats into the echo, ringing on under the next.
      outEcho = if (plan.fx == Fx.ECHO && p >= 1f - 2 * beat) 0.6f else 0f,
    )
    if (plan.sweep == 0) return base
    // Beats into the blend; one cycle closes and reopens (sin^2), on the phrase.
    val b = p / beat
    fun breathe(period: Float, depth: Float) = (depth * sin(PI * b / period).let { it * it }).toFloat()
    val rise = 1f - smoothstep(ramp(p, 0f, swap))
    return when (plan.sweep) {
      1 -> base.copy(outLowPass = breathe(32f, 0.42f))
      2 -> base.copy(outLowPass = breathe(32f, 0.42f), inHighPass = maxOf(waiting, 0.45f * rise))
      3 -> base.copy(outLowPass = breathe(16f, 0.30f))
      4 -> base.copy(outLowPass = breathe(8f, 0.24f))
      5 -> base.copy(outHighPass = breathe(32f, 0.40f))
      else -> base.copy(inHighPass = maxOf(waiting, 0.45f * rise), outHighPass = 0.7f * smoothstep(ramp(p, swap, 1f)))
    }
  }

  /**
   * A club blend's recipe, drawn per pair (the same two songs, the same recipe) so the blends of a
   * session are not all alike ("a bit less predictable, more mixed"): a slow filter or none
   * (see [clubSweep]), the basses swapped over 2, 4 or 8 beats, an echo out one pair in four.
   * Only what fits the blend: 8 beats, a quick swap and nothing else; 16, the shorter filters.
   * A forced [clubSweep] (the bench) gives that filter, a 2-beat swap and no echo.
   */
  private fun clubRecipe(plan: Plan, out: Track, incoming: Track?): Plan {
    val beats = Math.round(1f / plan.beatFraction)
    val variation = if (out.bpm >= 118f) 1 else 0
    // Yuma's swap: two bars before the end (half the blend when shorter), where its curves hand over.
    fun styled(style: CrossmixStyle) =
      plan.copy(fx = Fx.NONE, sweep = 0, crossmix = style, crossmixVariation = variation, bassSwapAt = style.swapAt(beats).toFloat() / beats)
    val handOut = plan.triggerMs + plan.overlapMs * plan.bassSwapAt.toDouble()
    val inP = incoming?.periodMs ?: out.periodMs
    // A stunt ends the blend, it is not in its place: both songs play together as in any other, and
    // over the last beats before the hand-over the outgoing one goes out with it. With the next song
    // silent until there, a blend of 15 s had 4 s of the two ("Rewind wash"): club mixes were changes.
    // The outgoing song is gone after it, so the next one must land on full power (its first drop or
    // full section), never in its thin intro: that sounded like a hole. None in reach: no stunt.
    fun stunt(style: CrossmixStyle): Plan? {
      fun full(s: SongStructure.Section) = s.kind == SongStructure.Kind.DROP || s.kind == SongStructure.Kind.BODY
      // Added to the blend, it does not move it: where that one already lands on full power, it stays.
      val own = Math.round(plan.bassSwapAt * beats)
      val ownLand = plan.incomingStartMs + own * inP
      val ownLen = style.lengths.filter { it <= own }.maxOrNull()
      if (ownLen != null && incoming?.sections?.any { full(it) && abs(it.startMs - ownLand) < inP } == true) {
        return plan.copy(fx = Fx.NONE, sweep = 0, crossmix = style, crossmixVariation = variation, crossmixBeats = ownLen)
      }
      // Any later, a song that sings has lost its first lines to the blend.
      if (plan.midSwap) return null
      for (before in listOf(beats - minOf(8, beats / 2), beats / 2).distinct()) {
        val len = style.lengths.filter { it <= before }.maxOrNull() ?: continue
        val heardBefore = before * inP
        val landNow = plan.incomingStartMs + heardBefore
        val latest = minOf(STUNT_LATEST_LANDING_MS, (incoming?.durationMs ?: 0L) / 4).toDouble()
        val land = incoming?.sections
          ?.firstOrNull { full(it) && it.startMs >= landNow - inP / 2 }
          ?.startMs?.toDouble()?.takeIf { it <= latest } ?: continue
        return plan.copy(
          fx = Fx.NONE, sweep = 0, crossmix = style, crossmixVariation = variation, crossmixBeats = len, bassSwapAt = before.toFloat() / beats,
          incomingStartMs = (land - heardBefore).roundToLong(),
        )
      }
      return null
    }
    forcedStyle?.let { return if (it.entersAtEnd) stunt(it) ?: plan else styled(it) }
    if (clubSweep >= 0) return plan.copy(fx = Fx.NONE, sweep = if (beats >= 32) clubSweep else 0)
    fun draw(salt: Long, n: Int) = Math.floorMod(pairSeed(out, incoming, salt), n.toLong()).toInt()
    // Yuma's rule for its stunts: a lift (backspin, roll, riser...) only into a sharp rise in
    // energy, a fall (tape stop, power down) only into a sharp drop; the everyday ones anywhere.
    fun energy(t: Track?, ms: Double) = t?.sections?.firstOrNull { ms >= it.startMs && ms < it.endMs }?.energy
    val outE = energy(out, handOut - 4 * out.periodMs)
    val inE = energy(incoming, plan.incomingStartMs + 4 * inP)
    val delta = if (outE != null && inE != null) (inE - outE) / 100f else 0f
    val stunts = if (!specialEffects) emptyList() else STUNTS.filter { (style, _) ->
      when (style.use) {
        StyleUse.Lift -> delta >= SHARP_ENERGY_CHANGE
        StyleUse.Fall -> -delta >= SHARP_ENERGY_CHANGE
        else -> true
      } && style.lengths.any { it <= beats }
    }
    // Yuma's styles for a pair: two voices that would meet drift apart (far away, dampen); keys a
    // fifth or a relative apart glide; a drop in energy may go down with a downlifter.
    val voices = if (plan.midSwap) listOf(CrossmixStyle.FarAway to 3, CrossmixStyle.Dampen to 3) else emptyList()
    val harmonic = if (harmonic(out, incoming)) listOf(CrossmixStyle.HarmonicGlide to 3) else emptyList()
    val fall = if (-delta >= SHARP_ENERGY_CHANGE) listOf(CrossmixStyle.Downlifter to 2) else emptyList()
    // One of Yuma's styles that both songs play through and that suits this length, a stunt, or ours.
    // With the special effects off, only the plain ones: levels and filters (see [PLAIN_STYLES]).
    val looks = (CLUB_LOOKS + voices + harmonic + fall)
      .filter { (style, _) -> style == null || specialEffects || style in PLAIN_STYLES }
      .filter { (style, _) -> style == null || beats in style.lengths.min()..style.lengths.max() * 2 } + stunts
    var pick = draw(0x100C, looks.sumOf { it.second })
    val look = looks.first { (_, weight) -> (pick < weight).also { pick -= weight } }.first
    if (look != null) return if (look.entersAtEnd) stunt(look) ?: plan.copy(fx = Fx.NONE, sweep = 0) else styled(look)
    // Ours: the plain bass swap, its length drawn; the variety (filters, echoes...) is Yuma's styles'.
    val swaps = if (beats >= 32) listOf(1f, 2f, 4f) else if (beats >= 16) listOf(1f, 2f) else listOf(1f)
    return plan.copy(fx = Fx.NONE, sweep = 0, swapBeats = swaps[draw(0x5A9, swaps.size)])
  }

  /**
   * The looks of a club blend and their weights: ours (the plain bass swap of [clubMix], null)
   * about one in four, YumaPlayer's everyday hand-overs more often than its flavours. Only styles
   * where both songs play together here; the stunts are in [STUNTS].
   */
  private val CLUB_LOOKS: List<Pair<CrossmixStyle?, Int>> = listOf(
    null to 6,
    CrossmixStyle.BassSwap to 3,
    CrossmixStyle.SilkBlend to 3,
    CrossmixStyle.FilterSweep to 3,
    CrossmixStyle.GateFade to 2,
    CrossmixStyle.StutterGate to 2,
    CrossmixStyle.PhaserGlide to 2,
    CrossmixStyle.SpatialOrbit to 2,
    CrossmixStyle.BreakdownBridge to 2,
    CrossmixStyle.ReverbWash to 2,
    CrossmixStyle.DopplerPass to 1,
    CrossmixStyle.LofiMelt to 1,
  )

  /** The styles made of levels and filters alone: all a club blend draws with [specialEffects] off. */
  private val PLAIN_STYLES = setOf(
    CrossmixStyle.BassSwap,
    CrossmixStyle.SilkBlend,
    CrossmixStyle.FilterSweep,
    CrossmixStyle.HarmonicGlide,
  )

  /** YumaPlayer's stunts and hand-overs at the end, and their weights (see clubRecipe). */
  private val STUNTS: List<Pair<CrossmixStyle, Int>> = listOf(
    CrossmixStyle.EchoOut to 2,
    CrossmixStyle.VocalHandoff to 1,
    CrossmixStyle.DropCut to 2,
    CrossmixStyle.DubThrow to 1,
    CrossmixStyle.RewindWash to 1,
    CrossmixStyle.HighPassLift to 2,
    CrossmixStyle.Backspin to 2,
    CrossmixStyle.LoopRoll to 2,
    CrossmixStyle.RiserBuild to 2,
    CrossmixStyle.ThunderDrop to 2,
    CrossmixStyle.TapeStop to 2,
    CrossmixStyle.PowerDown to 2,
  )

  /** Two keys that sit well together: the same, a fifth apart, or relative major and minor. */
  private fun harmonic(a: Track, b: Track?): Boolean {
    val pa = a.keyPitchClass ?: return false
    val pb = b?.keyPitchClass ?: return false
    val ma = a.keyIsMinor ?: return false
    val mb = b.keyIsMinor ?: return false
    // a minor key as its relative major, so both are counted on the same circle
    val ra = if (ma) (pa + 3) % 12 else pa
    val rb = if (mb) (pb + 3) % 12 else pb
    val d = Math.floorMod(ra - rb, 12)
    return d == 0 || d == 5 || d == 7
  }

  /** The stunts a sung song's hand-over may end on (see [rapStunt]): none needs a common beat. */
  /** A sung intro this long, no louder than this (0..100), is passed over for where the beat comes in. */
  private val QUIET_SUNG_INTRO_MS = 8_000.0..16_000.0
  private const val QUIET_INTRO_ENERGY = 40

  /** How far the render looks for the outgoing beat's return where the edge is only a change of sound. */
  private const val SNAP_MS = 2_200L
  private const val SURE_GRID = 0.6f

  /** Two snatches of voice this close are one chorus, half heard. */
  private const val SNATCH_GAP_MS = 8_000.0



  /** How much of the outgoing song's last word a stunt may change the sound of: its ending. */
  private const val STUNT_OVER_VOICE_MS = 200.0

  private val RAP_STUNTS: List<Pair<CrossmixStyle, Int>> = listOf(
    CrossmixStyle.EchoOut to 3,
    CrossmixStyle.Backspin to 2,
    CrossmixStyle.RewindWash to 2,
    CrossmixStyle.TapeStop to 2,
    CrossmixStyle.VocalHandoff to 2,
    CrossmixStyle.DubThrow to 1,
    CrossmixStyle.PowerDown to 1,
  )

  /** A stunt's next song lands no deeper than this into it (Yuma's latest landing). */
  private const val STUNT_LATEST_LANDING_MS = 60_000L

  /** Yuma's sharp change in energy (0..1) that a lift or a fall marks. */
  private const val SHARP_ENERGY_CHANGE = 0.3f

  /** A crossmix style for every club blend (the bench's -Pmix.style); null: drawn per pair. */
  @Volatile var forcedStyle: CrossmixStyle? = null

  /** A number of the pair (splitmix64 of both lengths and [salt]): the same two songs, the same draw. */
  private fun pairSeed(out: Track, incoming: Track?, salt: Long): Long {
    var z = out.durationMs * 1_000_003L + (incoming?.durationMs ?: 0L) + salt * 0x2545F4914F6CDD1DL + -0x61c8864680b583ebL
    z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
    z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
    return z xor (z ushr 31)
  }

  /**
   * The effect of an automatic transition: varied from one pair to the next (the same pair always
   * gets the same one), among those that suit it. Manual styles keep their own.
   */
  private fun pickFx(plan: Plan, out: Track, incoming: Track?): Fx {
    if (plan.flavour != Flavour.NONE || plan.ownCurves) return Fx.NONE
    val pool = if (plan.club) CLUB_FX else if (specialEffects) EXIT_FX else PLAIN_EXIT_FX
    // Seeded by the pair: the same two songs, the same effect; spread evenly over pairs.
    // The seed scrambled first (splitmix64): pairs of similar lengths drew the same effect (five
    // tape stops in seven rap exits).
    return pool[Math.floorMod(pairSeed(out, incoming, 0L), pool.size.toLong()).toInt()]
  }

  /** A club blend's effect is drawn with its recipe (see clubRecipe). */
  private val CLUB_FX = listOf(Fx.NONE)
  private val EXIT_FX = listOf(Fx.ECHO, Fx.TAPE_STOP, Fx.FILTER, Fx.ROLL)
  /** An exit with the special effects off: none, or the high-pass sweep. */
  private val PLAIN_EXIT_FX = listOf(Fx.NONE, Fx.FILTER)
  private val SPECIAL_FX = setOf(Fx.ECHO, Fx.TAPE_STOP, Fx.ROLL)

  /**
   * The special effects: an exit's (echo, tape stop, beat roll) and a club blend's styles beyond
   * levels and filters (backspin, gate, flanger, reverb...). Off unless the user turns them on.
   * They came in untried on the phone and were heard as the drop in quality before a mix.
   */
  @Volatile var specialEffects = false

  /**
   * The slow filter over a club blend, on whole phrases: -1 (the default) a different one from pair
   * to pair, as streaming automixes vary theirs ("mix all of them in at random"); 0 none; 1..6
   * that one (the bench). Ideas from ClubCraft's FilterOut lane (a low-pass on the outgoing deck)
   * and YumaPlayer's dive curve; no resonance (the strip's filters have none), nothing before the
   * overlap, the next song clean after the bass swap.
   * - 1: the outgoing song breathes under a low-pass (to ~4.5 kHz and back) once per 32 beats;
   * - 2: as 1, and the next song rises through a high-pass that opens by the swap;
   * - 3: the outgoing low-pass closes and reopens every 16 beats, shallower (~7 kHz);
   * - 4: a quicker, light low-pass wobble, every 8 beats;
   * - 5: the outgoing song thins under a high-pass and fills again, once per 32 beats;
   * - 6: the next song rises through a high-pass by the swap, the outgoing one thins out after it.
   */
  @Volatile var clubSweep = -1


  private fun smooth(
    out: Track,
    incoming: Track?,
    earliest: Long,
    fadeMs: Long,
    beatSync: Boolean = true,
    tailRoomMs: Long = 0L,
  ): Plan? {
    val bothBeat = incoming != null && out.hasBeat && incoming.hasBeat
    // Two songs with drums blend longer: the filters keep them from clashing while they overlap.
    // How far their grids are apart decides how long that can hold: past a few percent the kick of
    // one walks over the kick of the other within a bar or two, so the fade gets shorter instead of
    // becoming sixteen seconds of the two drum kits fighting.
    val apart = if (bothBeat) abs(unstretched(foldRatio(out.bpm / incoming!!.bpm)) - 1f) else 0f
    val filtered =
      when {
        apart <= 0.10f -> FILTERED_BLEND_MS
        apart <= 0.20f -> FILTERED_BLEND_MS / 2
        else -> FILTERED_BLEND_MS / 3
      }
    val unknown = incoming == null
    // A next song that is not analysed at all: nothing is known about its voices, so the fade is
    // filtered, the two songs thinned in turn: a plain one laid two verses right over each other on
    // a rap pair. At 4 s it went by as if nothing had been mixed.
    var fade =
      (if (bothBeat) maxOf(fadeMs, filtered) else if (unknown) UNKNOWN_NEXT_FADE_MS else fadeMs)
        .coerceIn(2_000L, FILTERED_BLEND_MS)
        .toDouble()
    val hardEnd = (out.durationMs - END_MARGIN_MS - tailRoomMs).toDouble()
    val audibleEnd = out.audibleEndMs
    // A song whose parts or voice are known is left where any other is ([SongExit]); one that sings, by
    // a short fade: its next verse is not laid under the next song for sixteen seconds.
    val spot = if (out.parts == null) null else {
      val length = if (out.sung) minOf(fade, SUNG_FADE_MS) else fade
      SongExit(out, maxOf(earliest.toDouble(), out.earliestMixOutMs)).best(
        SongExit.Room(lead = length / 2, target = length, tail = length / 2, limit = minOf(audibleEnd, hardEnd), stretch = 1.0, inTime = false, dance = out.dance, nextSings = false),
      )?.takeIf { !it.pastEnd && it.before + it.after >= MIN_SMOOTH_MS }
    }
    if (spot != null) fade = spot.before + spot.after
    var trigger =
      spot?.let { it.swap - it.before }
        ?: out.trustedMixOutMs?.toDouble()?.takeIf { it + fade <= audibleEnd }
        ?: (minOf(audibleEnd, hardEnd) - fade)
    if (spot == null && out.hasBeat) {
      val bar = out.periodMs * 4
      val snapped = snapNearest(trigger, out.tailBars, bar)
      if (snapped + fade <= hardEnd) trigger = snapped
    }
    trigger = maxOf(trigger, out.earliestMixOutMs, earliest.toDouble())
    val overlap = minOf(fade, hardEnd - trigger)
    if (overlap < MIN_SMOOTH_MS) return null
    // The basslines swap on a bar of the outgoing song, as a DJ does it, instead of at an
    // arbitrary point of the fade: with drums that do not line up, that one move is what keeps
    // the low end from sounding like it is being pushed around.
    val bar = out.periodMs * 4
    val bars = (overlap / bar).toInt()
    val bassSwapAt =
      if (spot != null) {
        (spot.before / fade).toFloat().coerceIn(0.25f, 0.75f)
      } else if (out.hasBeat && bars >= 2) {
        ((bars / 2) * bar / overlap).toFloat().coerceIn(0.25f, 0.75f)
      } else {
        0.5f
      }
    return Plan(
      style = Style.SMOOTH,
      triggerMs = trigger.roundToLong(),
      incomingStartMs = incoming?.trustedFirstSoundMs?.coerceIn(0L, 10_000L) ?: 0L,
      overlapMs = overlap.roundToLong(),
      bassSwapAt = bassSwapAt,
      // Two beats that do not line up clash least with the drums of each thinned in turn. A next
      // song nobody measured gets the filters too: thin the outgoing first, so the two voices never
      // sit at full level over each other (that is what a plain fade of a rap pair sounded like).
      filters = bothBeat || unknown,
      reason = when {
        incoming == null -> "smooth: next not analyzed"
        !out.hasBeat || !incoming.hasBeat -> "smooth: no clear beat"
        !beatSync -> "smooth: filtered blend (beat sync off)"
        // The beat-matched blend was refused for one of two reasons, and they read very
        // differently in the log: tempos far apart, or a blend that no longer fits before the end.
        abs(unstretched(foldRatio(out.bpm / incoming.bpm)) - 1f) > MAX_TEMPO_CHANGE ->
          "smooth: tempos too far apart"
        // (The confidences for reading the log: a beat-matched blend needs 0.5 on both grids.)
        else -> "smooth: no beat-matched blend could be placed (tempos %.1f %% apart; grid confidence %.2f/%.2f)".format(
          abs(foldRatio(out.bpm / incoming.bpm) - 1f) * 100, out.confidence, incoming.confidence)
      },
    )
  }

  internal fun snapUp(value: Double, anchor: Double, period: Double): Double =
    anchor + ceil((value - anchor - 1) / period) * period

  internal fun snapDown(value: Double, anchor: Double, period: Double): Double =
    anchor + floor((value - anchor + 1) / period) * period

  internal fun snapNearest(value: Double, anchor: Double, period: Double): Double =
    anchor + floor((value - anchor) / period + 0.5) * period

  /** Volumes and filters of both songs at a point of the blend. */
  data class Mix(
    val outGain: Float,
    val inGain: Float,
    /** Bass cut on the outgoing song, 0..1. */
    val outBassCut: Float = 0f,
    /** Bass cut on the incoming song, 0..1. */
    val inBassCut: Float = 0f,
    /** High-pass sweep on the outgoing song, 0 (open) .. 1 (thin, ~900 Hz). */
    val outHighPass: Float = 0f,
    /** Low-pass sweep on the outgoing song, 0 (open) .. 1 (dull, ~700 Hz): its hi-hats and
     *  sibilance leave instead of piling onto the incoming song's. */
    val outLowPass: Float = 0f,
    /** High-pass on the incoming song, 0 (open) .. 1 (thin). */
    val inHighPass: Float = 0f,
    /** Echo send on the outgoing song (its repeats ring on after it): 0..1. */
    val outEcho: Float = 0f,
    /** Mid and high band cuts of each song's EQ, 0..1 (the bass cut is the low band's). */
    val outMidCut: Float = 0f,
    val outHighCut: Float = 0f,
    val inMidCut: Float = 0f,
    val inHighCut: Float = 0f,
    /** The outgoing song's playback rate, pitch and all (a tape stop): 1 plays, 0 has stopped. */
    val outTapeRate: Float = 1f,
  )

  /** A manual Smart Crossmix style's curves, its cue at [Plan.bassSwapAt]. */
  private fun flavourMix(plan: Plan, p: Float): Mix {
    val c = plan.bassSwapAt
    val beat = plan.beatFraction
    val bar = 4 * beat
    return when (plan.flavour) {
      Flavour.NONE -> mixAt(plan, p)
      Flavour.BASS_SWAP -> dropOnCue(plan, p)
      // The echo is the style itself, not an effect added to it.
      Flavour.ECHO_FADE -> echoMix(plan, p)
      Flavour.CHILL_DROP -> mixAt(plan.copy(style = Style.SMOOTH, filters = true, flavour = Flavour.NONE), p)
      Flavour.SMOOTH_BLEND -> {
        val g = EqualPowerCurve.calculateGains(p)
        val swap = smoothstep(ramp(p, c - bar / 2, c + bar / 2))
        Mix(
          outGain = g.outgoingGain.coerceAtLeast(0f),
          inGain = g.incomingGain.coerceAtLeast(0f),
          outBassCut = swap,
          inBassCut = 1f - swap,
          // Vocal-safe: one voice at a time, by the mids.
          outMidCut = 0.6f * smoothstep(ramp(p, 0.3f, 0.8f)),
          inMidCut = 0.6f * (1f - smoothstep(ramp(p, 0.2f, 0.7f))),
        )
      }
      Flavour.FILTER_SWEEP -> {
        val sweep = smoothstep(ramp(p, 0f, c))
        val land = smoothstep(ramp(p, c - beat, c))
        Mix(
          outGain = kotlin.math.cos(PI / 2 * ramp(p, c, minOf(1f, c + bar))).toFloat(),
          inGain = 0.7f * smoothstep(ramp(p, 0f, c - beat)) + 0.3f * land,
          outHighPass = 0.85f * sweep,
          outBassCut = smoothstep(ramp(p, c - bar, c)),
          inBassCut = 1f - land,
          inHighPass = 0.6f * (1f - smoothstep(ramp(p, c - bar, c))),
          inMidCut = 0.5f * (1f - land),
        )
      }
      Flavour.ENERGY_LIFT -> {
        val build = smoothstep(ramp(p, c - 2 * bar, c))
        val land = smoothstep(ramp(p, c - 0.05f * beat, c + 0.05f * beat))
        Mix(
          outGain = (1f + 0.12f * build) * (1f - smoothstep(ramp(p, c, minOf(1f, c + bar / 2)))),
          inGain = 0.5f * smoothstep(ramp(p, 0f, c - 2 * bar)) + 0.5f * land,
          outBassCut = smoothstep(ramp(p, c - 2 * bar, c - bar)),
          outHighPass = 0.9f * build,
          inBassCut = 1f - land,
          inHighPass = 0.7f * (1f - 0.5f * build) * (1f - land),
          inHighCut = 0.3f * (1f - build),
          inMidCut = 0.6f * (1f - land),
        )
      }
      Flavour.TAPE_STOP -> {
        // A bar before the one the outgoing song starts to slow (a turntable's platter stopping),
        // pitch and all, and has stopped on the one, where the next song lands.
        val stop = ramp(p, c - bar, c)
        val rate = (1f - stop).let { it * it }
        val land = smoothstep(ramp(p, c - 0.03f * beat, c + 0.05f * beat))
        Mix(
          outGain = if (p >= c) 0f else 1f - smoothstep(ramp(p, c - 0.25f * beat, c)),
          inGain = land,
          outTapeRate = if (p >= c) 0f else rate,
          outBassCut = 0.3f * stop,
        )
      }
    }
  }

  const val TAIL_FILL_MS = 6_480L


  /** A drop later than this into a song is not its first drop. */
  private const val MAX_DROP_MS = 75_000L
  /** A breakdown this far into the song may be where a DJ leaves it. */
  private const val LATE_BREAKDOWN_SHARE = 0.5
  /** Room the player needs after a transition that does not stretch the next song. */
  private const val HANDOVER_ROOM_MS = 1_500L
  /** The outgoing song fading under the next one's first lines, at most. */
  private const val UNDERWATER_TAIL_MS = 10_000.0
  /** What the player needs of the outgoing song after the blend (the render's HANDOVER_SLACK_MS). */
  private const val UNDERWATER_ROOM_MS = 4_000L
  /** The outgoing song after the switch at most, when the two beats cannot be locked. */
  private const val UNDERWATER_CLASH_TAIL_MS = 4_000.0
  /** And the most the next song's drums run under it before the switch (two bars of a slow song). */
  private const val UNDERWATER_CLASH_LEAD_MS = 4_000.0
  /** Two beats that are not in time are heard together for no longer than this before the switch. */
  private const val PICKUP_MS = 2_000.0
  /** The longest stunt on the outgoing song alone, before a next song that starts on the switch. */
  private const val STUNT_ALONE_MS = 6_000.0




  /** The next song is heard under no more than this of the outgoing song's drop, and put in time over twice as much. */
  private const val UNDER_DROP_BARS = 2


  /** An opening that goes on for this long after a stunt's landing is too bare to land on. */
  private const val BARE_LANDING_MS = 3_000.0
  /** How far after the outgoing song's end a stunt may ring. */
  private const val PAST_END_STUNT_MS = 4_000.0
  /** A first line past this gives way to the drop before it; nothing past the deepest is a cue. */
  private const val LATE_VOCAL_MS = 30_000L
  /** A part starting this much before the first line at most starts with it. */
  private const val PART_BEFORE_LINE_MS = 4_500L
  private const val UNDERWATER_DEEPEST_MS = 60_000.0
  /** A beat longer than this (under 86 bpm) is counted at half time. */
  private const val SLOW_BEAT_MS = 700.0
  /** Tempos apart for a voice sung over the next song's music: the ride to its tempo moves the pitch too, a third of a semitone here. */
  private const val LONG_TEMPO_CHANGE = 0.02
  /** What the renderer needs after it to move the player before the outgoing song ends. */
  private const val LONG_END_ROOM_MS = 4_100L
  /** The longest intro played whole under the outgoing song. */
  private const val MAX_INTRO_BARS = 33

  /** The club blend ends this long before the outgoing song does: the player is moved after it. */
  private const val CLUB_END_ROOM_MS = 4_500.0
  /** A club blend worse than this ([ClubPlace]) is not made: two voices at once, a drop never played. */
  private const val WORST_CLUB = 2.5
  /** What a blend half as long as asked for costs, and how much a style may cost its place. */
  private const val LENGTH_COST = 0.25
  private const val LOOK_COST = 0.25


  fun mixAt(plan: Plan, progress: Float): Mix {
    val p = progress.coerceIn(0f, 1f)
    plan.staged?.let { return stagedMix(plan, it, p) }
    if (plan.underwater) return underwaterMix(plan, p)
    if (plan.flavour != Flavour.NONE) return flavourMix(plan, p)
    if (plan.club) return clubMix(plan, p)
    if (plan.style == Style.SMOOTH) {
      val g = EqualPowerCurve.calculateGains(p)
      if (!plan.filters) return Mix(g.outgoingGain, g.incomingGain)
      // Two beats that do not line up must not be heard at full range together: the outgoing
      // song dulls first (its drums and highs go under a low-pass), the incoming one comes up
      // after it, thin, and fills out; one bassline at a time, swapped on a bar.
      val swap = smoothstep(ramp(p, plan.bassSwapAt - 0.075f, plan.bassSwapAt + 0.075f))
      // And one voice at a time: the mids (where a voice lives) of the outgoing song drop out as
      // the fade goes on, and the incoming one's stay held back until it has taken over. Two vocals
      // at full level over each other is what made these fades unlistenable on a rap pair.
      val outVoice = smoothstep(ramp(p, 0.15f, 0.75f))
      val inVoice = 1f - smoothstep(ramp(p, 0.45f, 0.95f))
      return Mix(
        outGain = kotlin.math.cos(PI / 2 * ramp(p, 0.35f, 1f)).toFloat(),
        inGain = sin(PI / 2 * ramp(p, 0.25f, 0.85f)).toFloat(),
        outBassCut = swap,
        inBassCut = 1f - swap,
        outLowPass = 0.9f * smoothstep(ramp(p, 0f, 0.5f)),
        inHighPass = 0.55f * (1f - smoothstep(ramp(p, 0.3f, 0.8f))),
        outMidCut = 0.85f * outVoice,
        inMidCut = 0.7f * inVoice,
      )
    }
    return fadeMix(p)
  }

  /** A DJ's echo out: the outgoing song's last beat rings out over the next song's one. */
  private fun echoMix(plan: Plan, p: Float): Mix {
    // Bars 1-3: the next song rises thin under the outgoing phrase, which thins out. The last
    // beat before the one: the outgoing song into the echo, its dry sound gone with it. On the
    // one: the next song whole, the repeats ringing over it, darker each time.
    val beat = plan.beatFraction
    val one = plan.bassSwapAt
    val echoFrom = one - beat
    return Mix(
      outGain = 1f - smoothstep(ramp(p, echoFrom + 0.8f * beat, one + 0.1f * beat)),
      inGain = 0.6f * smoothstep(ramp(p, 0f, echoFrom)) + 0.4f * smoothstep(ramp(p, echoFrom, one + 0.05f * beat)),
      outEcho = if (p in echoFrom..one) 0.8f else 0f,
      outBassCut = smoothstep(ramp(p, 0.3f, echoFrom)),
      inBassCut = 1f - smoothstep(ramp(p, one - 0.02f * beat, one + 0.05f * beat)),
      outHighPass = 0.45f * smoothstep(ramp(p, 0.2f, one)),
      outLowPass = 0.5f * smoothstep(ramp(p, one, 1f)),
      inHighPass = 0.6f * (1f - smoothstep(ramp(p, echoFrom, one + 0.05f * beat))),
      inHighCut = 0.4f * (1f - smoothstep(ramp(p, 0f, one))),
    )
  }

  /**
   * A DJ's hand-over into the next song's drop, with the EQ only (no stems): the next song comes up
   * under the outgoing phrase with its bass killed and its mids down; over the last two bars before
   * the drop the outgoing highs go (the hats pass to the next song) and the next song's mids come
   * up; on the drop the basslines swap within a beat and the outgoing song leaves within a bar.
   */
  private fun dropOnCue(plan: Plan, p: Float): Mix {
    val beat = plan.beatFraction
    val bar = 4 * beat
    val cue = plan.bassSwapAt
    val lead = (cue - 2 * bar).coerceAtLeast(0f)
    val swap = smoothstep(ramp(p, cue - beat, cue))
    val inGain = 0.85f * sin(PI / 2 * ramp(p, 0f, lead)).toFloat() + 0.15f * smoothstep(ramp(p, lead, cue))
    val outGain =
      (1f - 0.15f * smoothstep(ramp(p, lead, cue))) * kotlin.math.cos(PI / 2 * ramp(p, cue, minOf(1f, cue + bar))).toFloat()
    return Mix(
      outGain = outGain,
      inGain = inGain,
      outBassCut = swap,
      inBassCut = 1f - swap,
      outHighCut = 0.7f * smoothstep(ramp(p, lead, cue)),
      // Two voices are never heard at once: the next song's mids stay well down until the lead, the
      // outgoing ones (its voice) go over the last two bars, not only the last one.
      outMidCut = 0.6f * smoothstep(ramp(p, lead, cue)),
      inMidCut = 0.8f * (1f - smoothstep(ramp(p, lead, cue))),
    )
  }

  private fun smoothstep(t: Float): Float = t * t * (3 - 2 * t)

  private fun ramp(x: Float, from: Float, to: Float): Float =
    if (to <= from) (if (x >= to) 1f else 0f) else ((x - from) / (to - from)).coerceIn(0f, 1f)
}
