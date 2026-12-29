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
  const val SUNG_TEMPO_CHANGE = 0.035f
  /**
   * The least confidence a grid needs to be mixed on. The analyser caps it at 0.2 when the beats
   * are right but it cannot tell the beat from the off-beat (a half-beat ambiguity); those songs
   * have a real grid, and the blend's own beat alignment measures them again where the mix is, so
   * refusing them left most of a techno playlist as plain crossfades.
   */
  const val MIN_CONFIDENCE = 0.2f
  /** Club tempos (house, EDM, techno): a dance track has one and a drop. */
  private val DANCE_BPM = 115f..140f
  private const val MAX_BLEND_MS = 32_000.0
  /** A long blend (16 bars) when the outgoing song's outro holds one. */
  private const val MAX_LONG_BLEND_MS = 48_000.0
  /**
   * The shortest a beat-matched blend may be: four bars. Below that it is not a blend but a snatch
   * (three seconds of the two songs together, heard as "the change was very fast"), and a cut or an
   * echo — both planned by [choose] — say the same thing on the beat.
   */
  private const val MIN_BLEND_BEATS = 16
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
    /**
     * Two songs with a beat that would clash if laid over each other (keys apart, tempos too far):
     * the outgoing song's last beat goes into a beat-synced echo while the incoming one drops in on
     * the first beat of its bar; the repeats ring out over it. A DJ's echo out.
     */
    ECHO_OUT,
    /**
     * Straight from one to the other on the first beat of a phrase: the outgoing song stops on the
     * one (its last beat ringing a moment, filtered), the next one starts there, often on its drop.
     */
    CUT,
    /**
     * The outgoing song's last beat rolled in ever shorter loops (a beat, half, a quarter...) while
     * its bass and highs go, then the next song lands on the one.
     */
    LOOP_ROLL,
  }

  /**
   * A beat loop: the [Piece]s before song position [endMs] played again, in order, before the song
   * goes on from [endMs] (on the outgoing song the player waits meanwhile).
   */
  data class Loop(val endMs: Double, val pieces: List<Piece>) {
    data class Piece(val lenMs: Double, val repeats: Int)

    val extraMs: Double
      get() = pieces.sumOf { it.lenMs * it.repeats }
  }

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
    /** The next song's beat (ms, at its own tempo), where known: an exit's renderer moves its entry by its bars. */
    val incomingBeatMs: Double = 0.0,
    /** An echo out between tempos too far apart to sound together (see [echoOut]). */
    val apartTempos: Boolean = false,
    /** Blend progress (0..1) where the basslines swap, on a bar. */
    val bassSwapAt: Float = 0.5f,
    /** One beat as a fraction of the blend: how fast the bass swap goes. */
    val beatFraction: Float = 0.05f,
    /** Whether the blend filters the songs (high-pass sweeps, bass swap). */
    val filters: Boolean = false,
    val reason: String = "",
    /** A loop on the outgoing song inside the blend (its length counts in [overlapMs]). */
    val outLoop: Loop? = null,
    /** A loop on the next song's intro, to make it last the blend. */
    val inLoop: Loop? = null,
    /**
     * The outgoing song's level at the end of the blend (0..1): it does not vanish there but lingers
     * quietly under the next song, fading over [tailFillMs] while that one settles at its own tempo.
     */
    val tailFill: Float = 0f,
    val tailFillMs: Long = 0L,
    /** How long the next song takes to return to its own tempo after the blend; -1: the caller's. */
    val easeMs: Long = -1L,
    /** The next song builds under the outgoing phrase and drops on the cue (a DJ's EQ hand-over). */
    val dropOnCue: Boolean = false,
    /** A style the listener chose (Smart Crossmix, manual): its curves instead of the planner's. */
    val flavour: Flavour = Flavour.NONE,
    /** The club blend's curves (see clubBlend). */
    val club: Boolean = false,
    /** The long hand-over under the next song's intro (see underwater and underwaterMix): a sung song's exit. */
    val underwater: Boolean = false,
    /** Where in the overlap the outgoing song stops singing (0: before it): [underwaterMix] leaves it clear until there. */
    val lineEndsAt: Float = 0f,
    /** One of the two songs sings: a blend that cannot be put in time goes [underwater], not to an echo cut. */
    val sung: Boolean = false,
    /** YumaPlayer's plain fade (see fadeOut and fadeMix): two songs whose tempos are apart. */
    val fade: Boolean = false,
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
  ) {
    /**
     * A hand-over with curves of its own, synced or not: one that keeps the two songs apart, or
     * the manual style chosen, never replaced by an automatic fallback.
     */
    val ownCurves: Boolean
      get() = underwater || fade || flavour != Flavour.NONE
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
   * - fade (C): 6 / 9 / 12 s.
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
        fade = false,
        club = false,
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
        dropOnCue = false,
        reason = "${auto.reason}; manual: $flavour",
      )
    }
    val speed = auto.incomingSpeed.toDouble()
    // The landing point: where the next song's drop meets the outgoing phrase boundary (a phrase
    // blend ends there), or the one of an echo out (its cue).
    val landFrac = if (auto.dropOnCue || auto.style == Style.BEAT_MATCH) 1.0 else auto.bassSwapAt.toDouble()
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
      outLoop = null,
      inLoop = null,
      tailFill = 0f,
      tailFillMs = 0L,
      dropOnCue = false,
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
  fun plan(
    out: Track,
    incoming: Track?,
    positionMs: Long,
    fadeMs: Long,
    beatSync: Boolean = true,
    tailRoomMs: Long = 0L,
    /** Only this style if it can be planned (the PC bench, to hear each one). */
    force: Style? = null,
    /**
     * Whether the blend is mixed stem by stem: the next song's vocals are then held back until its
     * first line after the blend, so they need not decide where it starts.
     */
    stems: Boolean = false,
    /** The listener's length preset (see [Length]). */
    length: Length = Length.MEDIUM,
  ): Plan? {
    blendLength = length
    val placed = place(out, incoming, positionMs, fadeMs, beatSync, tailRoomMs, force, stems) ?: return null
    // A seek into the last seconds is followed by a re-plan from the new position: a plain filtered
    // fade squeezed in right where the listener landed has nothing to put the two songs in time (it
    // starts at an arbitrary point of the phrase) and is heard as out of tempo — a plain crossfade
    // is the better answer there. A beat-matched blend is placed on the bars and stays in time, so
    // it may still be shrunk to fit.
    if (placed.style == Style.SMOOTH) {
      val room = if (out.hasBeat) out.periodMs * 4 else MIN_BLEND_ROOM_MS.toDouble()
      if (placed.triggerMs - positionMs < maxOf(room, MIN_BLEND_ROOM_MS.toDouble())) return null
    }
    if (placed.club) return clubRecipe(placed, out, incoming)
    return placed.copy(fx = pickFx(placed, out, incoming))
  }

  private fun place(
    out: Track,
    incoming: Track?,
    positionMs: Long,
    fadeMs: Long,
    beatSync: Boolean,
    tailRoomMs: Long,
    force: Style?,
    stems: Boolean,
  ): Plan? {
    val earliest = positionMs + 1_000
    withStems = stems
    if (force != null) return forced(out, incoming, earliest, fadeMs, beatSync, tailRoomMs, force)
    // Three families, in a fixed order (ClubCraft, YumaPlayer):
    // - B, two songs with a beat at close tempos: the club blend, synced, the basses swapped (the
    //   long blend from the outro mark where the sections are not known);
    // - A, a song that sings: YumaPlayer's underwater hand-over in its last 30 s;
    // - C, the rest with a beat: YumaPlayer's plain 9 s fade, each at its own tempo.
    // A sung song that is not a dance track goes under water before a club blend is tried.
    if (incoming != null) {
      val beats = out.hasBeat && incoming.hasBeat
      val ratio = if (beats) unstretched(foldRatio(out.bpm / incoming.bpm)) else 1f
      val close = beatSync && beats && abs(ratio - 1f) <= MAX_TEMPO_CHANGE
      val clubPair = out.dance && incoming.dance
      if (out.sung && !clubPair) underwater(out, incoming, earliest, beatSync)?.let { return it }
      if (close && out.sections != null) clubBlend(out, incoming, ratio, earliest)?.let { return it.copy(reason = "${it.reason}: no voices over each other") }
      if (out.sung || incoming.sung) underwater(out, incoming, earliest, beatSync)?.let { return it }
      // No sections known (or no club line left, after a seek near the end): the blend placed from
      // the outro mark, shrunk in whole bars to what is left.
      if (close) beatMatch(out, incoming, ratio, earliest, tailRoomMs)?.let { return it.copy(sung = out.sung || incoming.sung) }
      if (beats) fadeOut(out, incoming, earliest, tailRoomMs)?.let { return it }
    }
    // No beat, or no next song: the plain fade over the user's crossfade length.
    return smooth(out, incoming, earliest, fadeMs, beatSync, tailRoomMs)
  }

  /**
   * Where the outgoing song's last full-power phrase ends, on its bar grid: a CUT, roll or echo
   * goes there. Never past what the player still has, never before 60 % of the song.
   */
  private fun exitPoint(out: Track, earliest: Long, room: Double, chorusBack: Boolean = false): Double? {
    val bar = out.periodMs * 4
    val end = out.audibleEndMs - room
    if (chorusBack) partExit(out, earliest.toDouble(), end)?.let { return it }
    if (chorusBack) {
      // A sung song is left right after its second-to-last chorus (its loud block), not at its very
      // end: the next song takes over where a new verse would start, and the mix means something
      // instead of an echo on the song's last seconds. Only where it is late enough (half the song).
      val ends = ArrayList<Double>()
      out.sections
        ?.filter { it.kind != SongStructure.Kind.OUTRO && it.energy >= 65 }
        ?.forEach { s -> if (ends.isNotEmpty() && abs(ends.last() - s.startMs) < bar) ends[ends.lastIndex] = s.endMs.toDouble() else ends += s.endMs.toDouble() }
      ends
        .getOrNull(ends.size - 2)
        ?.let { snapNearest(it, out.tailBars, bar) }
        ?.takeIf { it <= end && it >= earliest && it >= out.durationMs * 0.5 }
        ?.let { return it }
    }
    // The end of the last chorus (its loudest part, where a DJ leaves the song — a rap verse is
    // quiet and long, and leaving inside it is a line chopped off), when the structure knows the
    // sections; otherwise where the song's last power section or its measured outro ends.
    val lastLoud = out.sections
      ?.filter { it.kind != SongStructure.Kind.OUTRO && it.energy >= 65 }
      ?.maxOfOrNull { it.endMs }
    val e =
      lastLoud?.toDouble()
        ?: out.lastPowerEndMs?.toDouble()
        ?: out.trustedMixOutMs?.toDouble()
        ?: return null
    var at = snapNearest(e, out.tailBars, bar)
    // A cut, a roll or an echo leaves on a bar: never through a sung line. The song's last line may
    // run past where its last section ends (a verse to the end), and cutting it in half is heard as
    // a line chopped off — the cut goes after it, on the bar.
    out.lastVocalMs?.toDouble()?.let { line ->
      if (at < line + out.periodMs) at = snapUp(line, out.tailBars, bar)
    }
    if (at > end) at = snapDown(end, out.tailBars, bar * 2)
    if (at < earliest || at < out.durationMs * 0.6) return null
    return at
  }

  /**
   * Where a sung song (rap above all) is left: between two of its parts, never inside a verse or a
   * chorus (the user heard exits in the middle of both: the loudness sections saw one long body).
   * The end of its second-to-last chorus (parts that repeat), else of its last one, else its last
   * change of sound; from half the song on, by [end]. Null when its parts are not known.
   */
  private fun partExit(out: Track, earliest: Double, end: Double): Double? {
    val parts = out.parts ?: return null
    // From 70 % of the song: the exits at 40-50 % were heard as the song cut in half.
    val from = maxOf(earliest, out.durationMs * 0.7)
    fun ok(t: Double) = t in from..end
    // Choruses: parts that come back closely and last 10 s at least, touching ones one block.
    val blocks = ArrayList<Double>()
    var open = false
    for (p in parts) {
      val chorus = p.repeat >= SongStructure.CHORUS_REPEAT && p.endMs - p.startMs >= 10_000
      if (chorus && open) blocks[blocks.lastIndex] = p.endMs.toDouble()
      else if (chorus) blocks += p.endMs.toDouble()
      open = chorus
    }
    val bar = out.periodMs * 4
    fun onBar(t: Double) = if (out.hasBeat) snapNearest(t, out.tailBars, bar) else t
    // The second-to-last chorus may end a little before half the song (rap: 42-49 % in the songs
    // measured): from 40 % on.
    blocks.getOrNull(blocks.size - 2)?.let(::onBar)?.takeIf(::ok)?.let { return it }
    blocks.lastOrNull()?.let(::onBar)?.takeIf(::ok)?.let { return it }
    return parts.dropLast(1).map { onBar(it.endMs.toDouble()) }.lastOrNull(::ok)
  }

  /**
   * Where the next song comes in on a cut, roll or echo: its drop, else the end of its intro (the
   * first sustained-energy downbeat the analysis found), else its first bar. The intro's end is
   * the entry point a DJ uses on a song with no drop to land on (a rap verse, a plain body), and
   * it is measured: without it a song the structure analysis could not section came in at 0 s.
   */
  private fun entryPoint(incoming: Track): Double {
    val bar = incoming.periodMs * 4
    val first = snapUp((incoming.trustedFirstSoundMs ?: 0L).toDouble(), incoming.headBars, bar)
    val target = incoming.dropMs?.toDouble() ?: incoming.trustedMixInMs?.toDouble() ?: return first
    // A drop (or intro end) more than 32 beats / 30 s in is a song that is not built for DJs (pop,
    // rap, rock): started there it comes in mid-song. It starts from its first bar instead.
    if (target - first > minOf(MAX_ENTRY_MS, 32 * incoming.periodMs)) return first
    return snapNearest(target, incoming.headBars, bar).coerceAtLeast(first)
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

  /** Room the engine needs after the transition: little when the next song is not stretched. */
  private fun roomAfter(speed: Float, tailRoomMs: Long): Double =
    (if (speed == 1f) minOf(tailRoomMs, HANDOVER_ROOM_MS) else tailRoomMs).toDouble() + END_MARGIN_MS

  private fun cut(out: Track, incoming: Track, earliest: Long): Plan? {
    val e = exitPoint(out, earliest, roomAfter(1f, HANDOVER_ROOM_MS)) ?: return null
    val beat = out.periodMs
    return Plan(
      style = Style.CUT,
      triggerMs = e.roundToLong(),
      incomingStartMs = entryPoint(incoming).roundToLong(),
      overlapMs = beat.roundToLong(),
      beatFraction = 1f,
      bassSwapAt = 0f,
      filters = true,
      reason = "cut on the one",
    )
  }

  /**
   * The outgoing song's last beat rolled (1, 1/2, 1/4, 1/8 beat loops: one bar) at the end of its
   * last full-power phrase, the next song coming up thin a bar before and landing its drop on the
   * one after the roll.
   */
  private fun loopRoll(out: Track, incoming: Track, speed: Float, earliest: Long, tailRoomMs: Long): Plan? {
    val drop = incoming.dropMs ?: return null
    val beat = out.periodMs
    val e = exitPoint(out, earliest + (4 * beat).toLong(), roomAfter(speed, tailRoomMs)) ?: return null
    val inBeat = incoming.periodMs
    val dropAt = snapNearest(drop.toDouble(), incoming.headBars, inBeat * 4)
    // A bar of lead-in, a bar of roll: the next song's last 8 beats before its drop.
    val start = dropAt - 8 * inBeat
    if (start < (incoming.trustedFirstSoundMs ?: 0L) - inBeat) return null
    val roll =
      Loop(
        e,
        listOf(Loop.Piece(beat, 2), Loop.Piece(beat / 2, 2), Loop.Piece(beat / 4, 2), Loop.Piece(beat / 8, 4)),
      )
    return Plan(
      style = Style.LOOP_ROLL,
      triggerMs = (e - 4 * beat).roundToLong(),
      incomingStartMs = start.roundToLong().coerceAtLeast(0L),
      overlapMs = (8 * beat).roundToLong(),
      incomingSpeed = speed,
      restoreMs = if (speed == 1f) 0L else (RESTORE_BEATS * beat).roundToLong(),
      bassSwapAt = 1f,
      beatFraction = 1f / 8,
      filters = true,
      reason = "loop roll",
      outLoop = roll,
    )
  }

  /**
   * A long blend whose outgoing side is the song's clean outro (after its last voice) looped:
   * its last 4 voice-free bars (or 2) played again until the blend fits.
   */
  private fun loopedBlend(out: Track, incoming: Track, speed: Float, earliest: Long, tailRoomMs: Long): Plan? {
    val lastVoice = out.lastVocalMs?.toDouble() ?: return null
    val beat = out.periodMs
    val bar = 4 * beat
    val room = roomAfter(speed, tailRoomMs)
    // Only music is looped, never a fade to silence: the loop ends by the last section with power.
    val loudEnd = out.sections?.lastOrNull { it.energy >= MIN_LOOP_ENERGY }?.endMs?.toDouble() ?: Double.MAX_VALUE
    val end = snapDown(minOf(out.audibleEndMs - room, loudEnd + 1), out.tailBars, bar)
    val cleanFrom = snapUp(lastVoice, out.tailBars, bar)
    val cleanBeats = ((end - cleanFrom) / beat).roundToLong().toInt()
    if (cleanBeats < 8 || end < out.durationMs * 0.6 || cleanFrom < earliest) return null
    val loopBeats = if (cleanBeats >= 16) 16 else 8
    val beats = 32
    // The blend from the clean part; its swap halfway: the loop makes up what the end lacks.
    val trigger = cleanFrom
    val missing = trigger + beats * beat - end
    if (missing <= 0) return null
    val repeats = ceil(missing / (loopBeats * beat)).toInt()
    if (repeats > 4) return null
    val overlap = (end - trigger) + repeats * loopBeats * beat
    val usedBeats = (overlap / beat).roundToLong().toInt()
    val inPeriod = incoming.periodMs
    val inBar = 4 * inPeriod
    val inFirstBar = snapUp((incoming.trustedFirstSoundMs ?: 0L).toDouble(), incoming.headBars, inBar)
    val target = (incoming.dropMs ?: incoming.trustedMixInMs)?.toDouble()
    var incomingStart = target?.let { (it - usedBeats * inPeriod).coerceAtLeast(inFirstBar) } ?: inFirstBar
    incoming.firstVocalMs?.toDouble()?.let { firstLine ->
      if (firstLine < incomingStart + usedBeats / 2 * inPeriod) {
        incomingStart = snapDown(firstLine - usedBeats * inPeriod, incoming.headBars, inBar).coerceAtLeast(inFirstBar)
      }
    }
    val phrase = if (usedBeats >= 32) 16 else 8
    val swapBeat = (Math.round(usedBeats / 2.0 / phrase) * phrase).toInt().coerceIn(4, maxOf(4, usedBeats - 4))
    return Plan(
      style = Style.BEAT_MATCH,
      triggerMs = trigger.roundToLong(),
      incomingStartMs = incomingStart.roundToLong().coerceAtLeast(0L),
      overlapMs = overlap.roundToLong(),
      incomingSpeed = speed,
      restoreMs = if (speed == 1f) 0L else (RESTORE_BEATS * beat).roundToLong(),
      bassSwapAt = swapBeat.toFloat() / usedBeats,
      beatFraction = 1f / usedBeats,
      filters = true,
      reason = "beat match $usedBeats beats, outro looped ${loopBeats} beats x$repeats",
      outLoop = Loop(end, listOf(Loop.Piece(loopBeats * beat, repeats))),
    )
  }

  /** Set by [plan] for the call (the planner is single-threaded per call; see [plan]'s stems). */
  /** The windows the voices are read in: the first 20 s and the last 30 s of a song. */
  private const val HEAD_WINDOW_MS = 20_000L
  private const val TAIL_WINDOW_MS = 30_000L

  @Volatile private var withStems = false
  @Volatile private var blendLength = Length.MEDIUM

  /**
   * A stretch this small is left out: the drift over a blend is a few ms, while the stretcher's
   * splices every 20 ms smear the kicks (heard as lag).
   */
  private fun unstretched(ratio: Float): Float = if (abs(ratio - 1f) < MIN_STRETCH) 1f else ratio

  private const val MIN_STRETCH = 0.0015f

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

  /**
   * How well [candidate] mixes after [out]: 0 = only a smooth crossfade, up to 2 for the same tempo
   * (a beat match), +1 for a compatible key. Null candidates (not analyzed) score nothing.
   */
  fun mixScore(out: Track, candidate: Track?): Float {
    if (candidate == null) return 0f
    var score = 0f
    if (out.hasBeat && candidate.hasBeat) {
      val off = abs(foldRatio(out.bpm / candidate.bpm) - 1f)
      // A tempo match is only worth what the two grids are worth (a shaky grid drifts in a blend),
      // and it falls fast with the stretch: a compatible key at 5.9 % apart beat three songs at
      // under 1 %, and that pair could not be beat-matched on the phone.
      val sure = minOf(out.confidence, candidate.confidence).let { if (it < BeatAnalyzer.SHAKY_GRID) 0f else it.coerceIn(0.8f, 1f) }
      if (off <= SYNC_TEMPO_CHANGE) score += 3f * (1f - off / SYNC_TEMPO_CHANGE) * sure
    }
    if (keysCompatible(out, candidate) == true) score += 1f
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
    // Two voices at once is the clash listeners hear first: a verse running to the outgoing song's
    // end into a song that sings from its first seconds.
    val outSingsToTheEnd = out.lastVocalMs?.let { it >= out.durationMs - 15_000 } == true
    val inSingsAtOnce = candidate.firstVocalMs?.let { it <= 8_000 } == true
    if (outSingsToTheEnd && inSingsAtOnce) score -= 0.5f
    return score
  }

  /**
   * Among the next few songs ([candidates], the first being the one that would play next), the one
   * to move up so it plays next: when it mixes better than that one. A compatible key over a closer
   * tempo (or the other way round) is enough: both are the difference between a mix that lands and
   * one that fights, and the queue is the place to fix it. Null keeps the order.
   */
  fun pickBestNext(out: Track, candidates: List<Track?>): Int? {
    if (candidates.size < 2) return null
    // What the engine can actually do comes first (a beat-matched transition the planner places
    // and the renderer can lock), then how well it fits (tempo, key, energy).
    val tiers = candidates.map { mixTier(out, it) }
    val scores = candidates.map { mixScore(out, it) }
    val best = candidates.indices.maxWithOrNull(compareBy<Int>({ tiers[it] }, { scores[it] })) ?: return null
    if (best == 0) return null
    return if (tiers[best] > tiers[0] || scores[best] >= scores[0] + CLEARLY_BETTER) best else null
  }

  /** Tempos apart the renderer still beat-matches (its stretch limit, BlendRenderer.MAX_STRETCH). */
  const val SYNC_TEMPO_CHANGE = 0.06f

  /**
   * What the engine can do with [candidate] after [out]: 2, a beat-matched transition the planner
   * places (a blend, or a sung song's exit on the beat) within the renderer's stretch; 1, tempos
   * that close but nothing placed; 0, neither (a fade or an echo at its own tempo at best).
   */
  fun mixTier(out: Track, candidate: Track?): Int {
    if (candidate == null || !out.hasBeat || !candidate.hasBeat) return 0
    // A tempo that was not found cannot be matched ("Bull Terrier", 80 bpm read as 150 with 0.22 of
    // its beats on it, was moved up as a match for 72 bpm).
    if (minOf(out.confidence, candidate.confidence) < BeatAnalyzer.SHAKY_GRID) return 0
    // With a voice in it the blend locks only within its narrower limit: past it, no match either.
    val most = if ((out.sung || candidate.sung) && !(out.dance && candidate.dance)) SUNG_TEMPO_CHANGE else SYNC_TEMPO_CHANGE
    if (abs(foldRatio(out.bpm / candidate.bpm) - 1f) > most) return 0
    val p = runCatching { plan(out, candidate, positionMs = 0L, fadeMs = 8_000L, tailRoomMs = 7_000L) }.getOrNull()
    return if (p != null && (p.style == Style.BEAT_MATCH || p.style == Style.ECHO_OUT)) 2 else 1
  }

  /** How much better a candidate must mix to be worth moving up: a key, or a closer tempo. */
  private const val CLEARLY_BETTER = 0.75f

  private fun beatMatch(
    out: Track,
    incoming: Track,
    speed: Float,
    earliest: Long,
    tailRoomMs: Long = 0L,
  ): Plan? {
    val outPeriod = out.periodMs
    val outBar = outPeriod * 4
    // A beat of the blend in the next song: two of its own (or half of one) when the two are counted
    // an octave apart. "Mambolosco" at 64 over "Icy Subzero" at 125 was counted on 480 ms beats over
    // a blend of 943 ms ones, and the next song took over 6 s into its first verse.
    val inPeriod = incoming.periodMs * Math.pow(2.0, Math.round(Math.log(outPeriod / incoming.periodMs) / Math.log(2.0)).toDouble())
    val inBar = incoming.periodMs * 4
    val audibleEnd = out.audibleEndMs
    val hardEnd = (out.durationMs - END_MARGIN_MS - tailRoomMs).toDouble()

    val inFirstBar = snapUp((incoming.trustedFirstSoundMs ?: 0L).toDouble(), incoming.headBars, inBar)

    // 8 bars when the tempo allows, 4 when the keys clash (two harmonies at once).
    var beats = if (32 * outPeriod <= MAX_BLEND_MS) 32 else 16
    // Keys that clash keep the long blend: the incoming song stays thin (no bass, filtered) until
    // the swap, so the harmonies barely meet, and a short blend sounded rushed.
    while (beats > MIN_BLEND_BEATS && beats * outPeriod > MAX_BLEND_MS) beats -= 4

    // The long blend the bench's previews ran: 16 bars when the song can carry them, else 12. It
    // starts where the measured outro (or the OUTRO section) starts — a DJ rides that out — or,
    // when neither is known, as far back from the end as the song allows, never from before its
    // last 40 %. Two things still veto it: the incoming song must have at least half the blend
    // before its first line (or its voice would come over the outgoing one) and the whole blend must
    // end before the stream does.
    val outroStart =
      out.trustedMixOutMs
        ?: out.sections?.lastOrNull { it.kind == SongStructure.Kind.OUTRO }?.startMs
    fun longBlendFits(b: Int, from: Double): Boolean {
      if (b * outPeriod > MAX_LONG_BLEND_MS) return false
      if (from + b * outPeriod > hardEnd) return false
      if (from < out.durationMs * 0.6) return false
      // Sixteen bars is the exception (a long techno outro, solid grids): eight bars is the DJ
      // standard the reference systems fix the transition region at, and it drifts and muddles less.
      if (b > 32 && minOf(out.confidence, incoming.confidence) < 0.95f) return false
      val firstLine = incoming.firstVocalMs ?: return true
      // Its first line must come after it has taken over: the swap is at half the blend at the
      // earliest, so there must be half the blend plus a bar before that line.
      return firstLine >= (b / 2 + 4) * incoming.periodMs
    }
    if (outroStart != null) {
      val fromOutro = snapNearest(outroStart.toDouble(), out.tailBars, outBar)
      beats = listOf(64, 48).firstOrNull { b -> b > beats && longBlendFits(b, fromOutro) } ?: beats
    }
    if (beats == 32 || outroStart == null) {
      // No outro that can hold them (or none at all): as far back from the end as the song allows.
      for (b in listOf(64, 48)) {
        if (b <= beats) continue
        val from = snapDown(minOf(out.audibleEndMs, hardEnd) - b * outPeriod, out.tailBars, outBar)
        if (longBlendFits(b, from) && from >= earliest) {
          beats = b
          break
        }
      }
    }
    // The outgoing song's drop into its outro must be heard at full power: when the blend that would
    // be long does not fit from that drop to the stream's end, the blend is shortened, not started
    // before the drop. Started early, the swap takes its bass and drums out exactly as the drop lands
    // ("it was about to drop and it switched to the next song's intro").
    out.trustedMixOutMs?.toDouble()?.let { mo ->
      if (mo + beats * outPeriod > hardEnd) {
        while (beats > MIN_BLEND_BEATS && mo + beats * outPeriod > hardEnd) beats -= 4
        // An outro too short to hold eight bars: the blend left there is a snatch — a few seconds of
        // the next song's intro over the outgoing song's last bars, heard as "a very fast transition".
        // It keeps eight bars and ends where the stream still carries it (the trigger below falls
        // back to "as late as a whole blend fits"). It used to give up here for the echo out or the
        // cut, but those no longer play for a clean pair: two solid beats ended in a plain fade
        // ("smooth: no room left for a beat-matched blend").
        if (beats < 4 * 8) beats = 4 * 8
      }
    }
    // A blend holds the two tempos against each other for its whole length, and a grid measured with
    // less confidence has a less exact tempo: the two drift apart by the end ("aligned at the start,
    // completely off at the end"). Its length follows the worse of the two confidences, and a beat
    // too uncertain for a blend is not blended at all — the echo out and the cut are on the beat and
    // need no common tempo, so they say it better than a six-second snatch.
    // The rendered blend measures both songs' beats on the decoded audio, corrects the drift and
    // checks the lock (a long fade when it cannot): a grid of 0.62 on steady 4/4 techno left a pair
    // 0.7 % apart to a plain fade. Only a grid this shaky is not blended.
    val beatConfidence = minOf(out.confidence, incoming.confidence)
    if (beatConfidence < 0.5f) return null
    if (beatConfidence < 0.9f) beats = minOf(beats, 32)
    // Start on the outro if there is one, else as late as a whole blend still fits; never
    // before the song's last minute.
    var trigger =
      out.trustedMixOutMs
        ?.toDouble()
        ?.takeIf { it + beats * outPeriod <= hardEnd }
        ?.let { snapNearest(it, out.tailBars, outBar) }
        ?: snapDown(minOf(audibleEnd, hardEnd) - beats * outPeriod, out.tailBars, outBar)
    // Never before the song's last minute (or quarter), unless a whole 8-bar blend only fits a
    // little earlier: a short blend sounds rushed. Never before 60 % of the song either.
    val wholeBlendFrom = snapDown(hardEnd - beats * outPeriod, out.tailBars, outBar)
    val floor =
      maxOf(earliest.toDouble(), minOf(out.earliestMixOutMs, maxOf(wholeBlendFrom, out.durationMs * 0.6)))
    if (trigger < floor) trigger = snapUp(floor, out.tailBars, outBar)
    // Late (a seek near the end): shrink the blend by whole bars to what is left.
    while (beats > MIN_BLEND_BEATS && trigger + beats * outPeriod > hardEnd) beats -= 4
    if (trigger + beats * outPeriod > hardEnd) return null

    // Two voices never over each other, and no voice faded mid-line: the outgoing song fades
    // after the swap, so its last line should end by then; later if the outro leaves room.
    out.lastVocalMs?.toDouble()?.let { lastLine ->
      if (lastLine > trigger + beats / 2 * outPeriod) {
        // Later, as far as the end allows; a 16-bar blend gives way to 8 bars sooner than to a
        // voice faded mid-line.
        val options = listOf(beats, 32, 24, 16).filter { it <= beats }.distinct()
        for ((i, b) in options.withIndex()) {
          val latest = snapDown(hardEnd - b * outPeriod, out.tailBars, outBar)
          val want = snapUp(lastLine - b / 2 * outPeriod, out.tailBars, outBar)
          if (want <= latest) {
            beats = b
            trigger = maxOf(trigger, want)
            break
          }
          if (i == options.lastIndex) {
            beats = b
            trigger = maxOf(trigger, latest)
          }
        }
      }
    }
    // The cue (after automix-engine, LGPL-2.1): the beat where the next song takes over, its drop
    // there: the first beat after the outgoing song's last line, between half and 7/8 of the blend.
    val cueBeat =
      (out.lastVocalMs?.let { ceil((it - trigger) / outPeriod).toInt() } ?: (beats / 2))
        .coerceIn(beats / 2, beats * 7 / 8)
        .let { (it + 3) / 4 * 4 }
        .coerceAtMost(beats * 7 / 8)
    val swapBeatGuess = cueBeat

    val overlapMs = beats * outPeriod
    // The next song's drop lands on the cue: its build plays under the outgoing song before it.
    var incomingStart =
      (incoming.dropMs ?: incoming.trustedMixInMs)?.let { (it - cueBeat * inPeriod).coerceAtLeast(inFirstBar) }
        ?.coerceAtMost(MAX_MIX_IN_MS.toDouble()) ?: inFirstBar
    // Its first voice only once it has taken over (after the swap), at best after the blend
    // (with stems its vocals wait for their line anyway).
    incoming.firstVocalMs?.toDouble()?.takeIf { !withStems }?.let { firstLine ->
      if (firstLine < incomingStart + swapBeatGuess * inPeriod) {
        incomingStart = snapDown(firstLine - beats * inPeriod, incoming.headBars, inBar).coerceAtLeast(inFirstBar)
      }
    }

    return Plan(
      style = Style.BEAT_MATCH,
      triggerMs = trigger.roundToLong(),
      incomingStartMs = incomingStart.roundToLong().coerceAtLeast(0L),
      overlapMs = overlapMs.roundToLong(),
      incomingSpeed = speed,
      restoreMs = if (speed == 1f) 0L else (RESTORE_BEATS * outPeriod).roundToLong(),
      bassSwapAt = cueBeat.toFloat() / beats,
      beatFraction = 1f / beats,
      filters = true,
      reason = "beat match ${beats} beats, the next song in on beat $cueBeat",
      tailFill = tailFill(speed),
      tailFillMs = TAIL_FILL_MS,
    )
  }

  /**
   * A long echo out (8 bars): the next song comes up thin under the outgoing song's last phrase
   * while that one thins out (high-pass rising, bass gone); its last beat goes into a beat-synced
   * echo, and on the next one the next song opens up, bass and all, the repeats ringing over it.
   * Beat-matched when the tempos are close.
   */
  private fun echoOut(out: Track, incoming: Track, speed: Float, earliest: Long, tailRoomMs: Long): Plan? {
    val period = out.periodMs
    val inBeat = if (speed == 1f) period else incoming.periodMs
    // The next song's entry point (its drop, else the end of its intro) lands on the one after
    // the echoed beat. The lead-in is as many whole bars as the next song actually has before
    // that point: a 28-beat lead on a slow song (a beat is ~900 ms) or on a short intro was
    // longer than the song, so it started at 0 s and its entry fell a few bars past the one. A
    // song that starts hot has no intro: it keeps the full echo, which is the outgoing's.
    val entry = entryPoint(incoming)
    val bar = incoming.periodMs * 4
    val firstBar = snapUp((incoming.trustedFirstSoundMs ?: 0L).toDouble(), incoming.headBars, bar)
    val room = entry - firstBar
    // A sung outgoing song: left after its second-to-last chorus, and the next song under it only
    // for that chorus's last bar (never under the chorus itself).
    val sung = out.sung
    // Two bars of the next song under it when its intro has no voice before its entry (its beat
    // only, under the outgoing chorus's last bars); one bar when it sings straight away.
    val inVoiceLate = incoming.firstVocalMs?.let { it >= entry - 500 } ?: false
    val maxLead = if (sung) (if (inVoiceLate) 8 else 4) else ECHO_LEAD_BEATS
    val leadBeats =
      if (room < inBeat) {
        maxLead
      } else {
        minOf(maxLead, (floor(room / inBeat / 4) * 4).toInt()).coerceAtLeast(4)
      }
    val echoBeats = leadBeats + (ECHO_BEATS - ECHO_LEAD_BEATS)
    val e =
      exitPoint(
        out,
        earliest + (leadBeats * period).toLong(),
        roomAfter(speed, tailRoomMs) + (echoBeats - leadBeats) * period,
        // A dance track is not left halfway: its second-to-last chorus was Keloke's 80th second of
        // 182, half the song gone ("sounds awful").
        chorusBack = sung && !out.dance,
      ) ?: return null
    // A song that starts hot has no bars before its entry: at tempos apart (nothing to line up)
    // it just starts at its beginning.
    val start = entry - leadBeats * inBeat
    if (start < 0 && speed != 1f) return null
    return Plan(
      style = Style.ECHO_OUT,
      triggerMs = (e - leadBeats * period).roundToLong(),
      incomingStartMs = start.roundToLong().coerceAtLeast(0L),
      overlapMs = (echoBeats * period).roundToLong(),
      incomingSpeed = speed,
      restoreMs = if (speed == 1f) 0L else (RESTORE_BEATS * period).roundToLong(),
      incomingBeatMs = incoming.periodMs,
      // A four-on-the-floor kick against another tempo is a train wreck: the two never overlap.
      apartTempos = (out.dance || incoming.dance) && speed == 1f && abs(incoming.periodMs / period - 1) > 0.06,
      bassSwapAt = leadBeats.toFloat() / echoBeats,
      beatFraction = 1f / echoBeats,
      filters = true,
      reason = "echo out ${leadBeats}/${echoBeats} beats",
    )
  }

  /** One style asked for by name (the PC bench, to hear each one): null if it cannot be placed. */
  private fun forced(out: Track, incoming: Track?, earliest: Long, fadeMs: Long, beatSync: Boolean, tailRoomMs: Long, force: Style): Plan? {
    if (incoming == null || !out.hasBeat || !incoming.hasBeat) return if (force == Style.SMOOTH) smooth(out, incoming, earliest, fadeMs, beatSync, tailRoomMs) else null
    val ratio = unstretched(foldRatio(out.bpm / incoming.bpm))
    val speed = if (abs(ratio - 1f) <= MAX_TEMPO_CHANGE) ratio else 1f
    return when (force) {
      Style.BEAT_MATCH -> if (speed == 1f && ratio != 1f) null else clubBlend(out, incoming, ratio, earliest) ?: beatMatch(out, incoming, ratio, earliest, tailRoomMs)
      Style.ECHO_OUT -> echoOut(out, incoming, speed, earliest, tailRoomMs) ?: echoOut(out, incoming, 1f, earliest, tailRoomMs)
      Style.CUT -> cut(out, incoming, earliest)
      Style.LOOP_ROLL -> if (speed == 1f && ratio != 1f) null else loopRoll(out, incoming, ratio, earliest, tailRoomMs) ?: loopedBlend(out, incoming, ratio, earliest, tailRoomMs)
      Style.SMOOTH -> smooth(out, incoming, earliest, fadeMs, beatSync, tailRoomMs)
    }?.let { it.copy(reason = "${it.reason}: asked for") }
  }

  /**
   * The club blend, placed the way ClubCraft (MIT/Apache-2.0, cues.rs and planner.rs) places a
   * mix-out, with pulsegrid's rule that a drop is never cut before it has played out:
   * - Beat 0 is the first downbeat with music; the blend starts on a 16-beat line.
   * - An outro of 8 to 64 bars: the blend starts with it.
   * - Otherwise one of the 16-beat lines of the last 160 beats of music at least 16 beats into a
   *   drop with the basses swapped at least 32 beats into it, and none of its own drops starting
   *   during the blend (or within 8 beats of its end): a build-up is not cut short, a drop is
   *   heard out.
   * - Length: the listener's (see [Length]: 16, 32 or 64 beats), halved (to 8) until it fits before
   *   the hand-over room and before the next song's first drop; a line in or after the song's
   *   last drop first, then the longest, then the latest.
   * Before, the blend was 64 beats placed on a phrase start inside the full-power part right after
   * a drop: on the bench 3 of 16 blends started within 32 beats of a drop and one ran over the
   * song's own next drop ("it changes right after a drop"); with this rule none do.
   */
  private fun clubBlend(out: Track, incoming: Track, speed: Float, earliest: Long): Plan? {
    val p = out.periodMs
    val limitMs = minOf(out.audibleEndMs - HANDOVER_ROOM_MS - easeNeeded(speed), out.durationMs - CLUB_END_ROOM_MS)
    val first = (out.trustedFirstSoundMs ?: 0L).toDouble()
    var anchor = out.headBars
    while (anchor < first - p) anchor += 4 * p
    while (anchor - 4 * p >= first - p) anchor -= 4 * p
    fun beat(t: Double) = (t - anchor) / p
    fun time(b: Double) = anchor + b * p
    val musicEnd = beat(out.audibleEndMs)
    val endLine = Math.round(musicEnd / 16.0) * 16.0
    val limit = beat(limitMs)
    val drops = out.sections?.filter { it.kind == SongStructure.Kind.DROP }?.map { beat(it.startMs.toDouble()) }.orEmpty()
    // A drop is heard out: the blend starts at least 16 beats into it and the basses swap at least
    // 32 beats into it (the next song comes in low and with no bass under its second half), and
    // none of the outgoing song's drops starts during the blend or within 8 beats of its end.
    fun resolved(b: Double, len: Double) =
      drops.none { b >= it - 0.1 && (b - it < 15.9 || b + len / 2 - it < 31.9) } && drops.none { it > b && it <= b + len + 8 }
    val inFirstBar = snapUp((incoming.trustedFirstSoundMs ?: 0L).toDouble(), incoming.headBars, incoming.periodMs * 4)
    val firstPeak = incoming.sections?.firstOrNull { it.kind == SongStructure.Kind.DROP && it.startMs > inFirstBar + 1_000 }
      ?.startMs?.toDouble() ?: incoming.durationMs.toDouble()
    val inStart = clubMixIn(incoming, inFirstBar, firstPeak)
    // Room in the next song before its first drop: the blend should not run into it.
    val roomIn = maxOf((firstPeak - inStart) / incoming.periodMs, 16.0)
    // The listener's length, one pair in three a step shorter (Medium and Long): not every
    // blend the same length ("different lengths").
    val shorter = clubSweep < 0 && blendLength != Length.SHORT && Math.floorMod(pairSeed(out, incoming, 0x1E9), 3L) == 0L
    val lengths =
      when (blendLength) {
        Length.SHORT -> listOf(16.0, 8.0)
        Length.MEDIUM -> listOf(32.0, 16.0, 8.0)
        Length.LONG -> listOf(64.0, 32.0, 16.0, 8.0)
      }.let { if (shorter) it.drop(1) else it }
    fun length(b: Double, guard: Boolean): Double? =
      lengths.firstOrNull { len ->
        b + len <= limit - 1 && len <= roomIn + 0.5 && time(b) >= earliest && (!guard || resolved(b, len))
      }
    val outro = out.sections?.firstOrNull { it.kind == SongStructure.Kind.OUTRO && it.startMs > out.durationMs * 0.5 }
    val atOutro = outro?.let { o ->
      val ob = Math.round(beat(o.startMs.toDouble()) / 4.0) * 4.0
      val l16 = Math.round(ob / 16.0) * 16.0
      val b = if (abs(l16 - ob) <= 4) l16 else ob
      if ((musicEnd - ob) / 4 in 8.0..64.0) length(b, guard = false)?.let { b to it } else null
    }
    // After the last drop when the blend fits there, even at 16 or 8 beats: a longer blend before
    // it left on the build-up into that drop and never played it ("Dimitri Vegas & Like Mike ->
    // Grey": 32 beats at 150.8 s, over the dip and the rise before the last drop at 171.4 s).
    val lastDrop = drops.lastOrNull() ?: Double.NEGATIVE_INFINITY
    val lines =
      generateSequence(Math.floor(minOf(limit - 8, endLine) / 16) * 16) { it - 16 }
        .takeWhile { it >= endLine - 160 }
        .mapNotNull { b -> length(b, guard = true)?.let { b to it } }
        .toList()
    val (startBeat, beats) =
      atOutro
        ?: (lines.filter { it.first >= lastDrop }.ifEmpty { lines })
          .maxWithOrNull(compareBy<Pair<Double, Double>> { it.second }.thenBy { it.first })
        ?: return null
    val trigger = time(startBeat)
    val blend = beats * p
    val swapOut = trigger + blend / 2
    // One voice at a time: the outgoing song's last line before the swap, the next one's first after it.
    // No line in the analysed end reads as a last line at the window's start: no voice there at all.
    // The voice is looked for over the last 90 s: all of where the blend can start.
    val outLine = out.lastVocalMs?.takeIf { it > out.durationMs - BeatAnalyzer.VOICE_TAIL_MS + 1_000 }
    // Two voices over each other only if both sing in the blend: a voice on one side over the other's
    // instrumental is just a song with a vocal.
    val outSings = outLine?.let { it > trigger + p } == true
    val inSings = !withStems && incoming.firstVocalMs?.let { it < inStart + beats * incoming.periodMs } == true
    if (outSings && inSings) return null
    if (outLine?.let { it > swapOut + p } == true) return null
    // The next song singing in the blend: the mids swap with the basses, one voice at a time even
    // where the outgoing one's is missed ("Axwell -> Runaway": the next song's intro line, 5 s in,
    // over the outgoing song at full level, "an ugly overlap of voices"). Shortening the
    // blend instead left 8 beats there, 4 s.
    val inLine = incoming.firstVocalMs?.takeIf { !withStems && it < BeatAnalyzer.VOICE_HEAD_MS - 1_000 }
    val midSwap = inLine != null && inLine < inStart + beats * incoming.periodMs
    return Plan(
      style = Style.BEAT_MATCH,
      triggerMs = trigger.roundToLong(),
      incomingStartMs = inStart.roundToLong().coerceAtLeast(0L),
      overlapMs = blend.roundToLong(),
      incomingSpeed = speed,
      restoreMs = if (speed == 1f) 0L else (RESTORE_BEATS * p).roundToLong(),
      bassSwapAt = 0.5f,
      beatFraction = (1.0 / beats).toFloat(),
      filters = true,
      club = true,
      midSwap = midSwap,
      reason = "club blend ${beats.toInt()} beats " + (if (atOutro != null) "on the outro" else "after the drop has played out") +
        if (inStart > inFirstBar + 1) ", from the next song's drums (${(inStart / 1000).roundToLong()} s)" else ", from the next song's first bar",
    )
  }

  /**
   * A song that sings handed over to the next one (family A), the way the listener asked for it:
   * both heard together for long, the outgoing one filtered under the next one's instrumental
   * opening, and the switch for good as the next one starts to sing. Built backwards from there:
   * - the cue in the next song: the bar its first line starts on; a line later than [LATE_VOCAL_MS]
   *   (or none heard) gives way to its first drop or full section before it;
   * - the hand-over in the outgoing song: the best bar of its last 30 s, scored on the phrase line
   *   (8 bars 0.9, 4 bars 0.54, 2 bars 0.22; a change between two parts counts as one), on the
   *   music dropping away there, on the seconds left unplayed (past 4 s), and above all on its last
   *   line being over, so the two voices do not meet;
   * - before it, as much overlap as the length preset asks (10 / 18 / 28 s) and the next song has
   *   before its line: an early line shortens it;
   * - after it, one bar of the outgoing song fading; more, up to the same length, when the overlap
   *   before came out short and the outgoing song has stopped singing.
   * The next song is never stretched (the render rides the outgoing one), so nothing has to ease
   * back after the blend: only the player's hand-over needs room. Asking for the easing's room left
   * no bar at all on a 64 bpm song, which then went to an echo cut. Null when nothing fits.
   */
  private fun underwater(out: Track, incoming: Track, earliest: Long, beatSync: Boolean): Plan? {
    val matched = beatSync && out.hasBeat && incoming.hasBeat
    val ratio = if (matched) unstretched(foldRatio(out.bpm / incoming.bpm)) else 1f
    // Played faster like a record, a voice changes key: a sung hand-over keeps within a third of a semitone.
    val locked = matched && abs(ratio - 1f) <= SUNG_TEMPO_CHANGE
    val speed = if (locked) ratio else 1f
    // Two steady beats at tempos too far apart to lock with a voice in it: after the switch the
    // outgoing one goes within 4 s, its drums under the next one's drifted apart for seconds ("Whip
    // Whip" -> "Suzuki", 100 and 96 bpm, 6 s after the switch, 70 ms off by the end).
    val clash = beatSync && out.hasBeat && incoming.hasBeat && !locked && abs(foldRatio(out.bpm / incoming.bpm) - 1f) > 0.005f
    val p = if (out.hasBeat) out.periodMs else 500.0
    val bar = barOf(p)
    val inBar = barOf(incoming.periodMs)
    val target = when (blendLength) { Length.SHORT -> 10_000.0; Length.MEDIUM -> 18_000.0; Length.LONG -> 28_000.0 }

    val inStart = (incoming.trustedFirstSoundMs ?: 0L).toDouble()
    val cue = underwaterCue(incoming, inStart, inBar, target * speed)
    val intro = (cue - inStart).coerceAtLeast(0.0) / speed

    val end = out.audibleEndMs
    val limit = minOf(end - HANDOVER_ROOM_MS, (out.durationMs - UNDERWATER_ROOM_MS).toDouble()) - END_MARGIN_MS
    val near = maxOf(earliest.toDouble(), end - maxOf(UNDERWATER_WINDOW_MS, target + 12_000.0))
    var from = near
    val sections = out.sections.orEmpty()
    // Where the voice is known (its last 90 s): its verses, the lines with breaths under a beat
    // between them joined. A switch inside one cuts the verse, part edge or not ("Biblioteca": a
    // change of part at 133.6 s, its last verse rapped on from 123.6 s to 148.3 s).
    val voices = out.tailVoices
    val verses = voices?.let { v ->
      val gap = maxOf(p, 700.0)
      val joined = ArrayList<LongRange>()
      for (r in v.ranges.sortedBy { it.first }) {
        val last = joined.lastOrNull()
        if (last != null && r.first - last.last < gap) joined[joined.lastIndex] = last.first..maxOf(last.last, r.last) else joined += r
      }
      // One heard from where the voice was first looked for may have started before it.
      joined.map { if (it.first <= v.fromMs + 300) Long.MIN_VALUE..it.last else it }
    }
    // The last line: the analysis keeps the last voice of 1.5 s or more, so a chorus of short shouted
    // lines after it was not counted ("Malamente", left 3 s after it, inside its last chorus); with the
    // voice known, the end of its last verse (short lines joined) of 1.5 s or more.
    val heardLast = voices?.let { v -> verses?.filter { it.last - maxOf(it.first, v.fromMs) >= 1_500 }?.maxOfOrNull { it.last }?.toDouble() }
    val lastLine = listOfNotNull(out.lastVocalMs?.toDouble(), heardLast).maxOrNull()
      ?.takeIf { it > out.durationMs - BeatAnalyzer.VOICE_TAIL_MS + 1_000 }
    fun energyAt(t: Double) = sections.firstOrNull { t >= it.startMs && t < it.endMs }?.energy?.div(100.0)
    // A change between two parts (a verse ending, a chorus starting) counts as a phrase line: the
    // user heard exits in the middle of verses.
    val parts = out.parts.orEmpty()
    fun phrase(swap: Double): Double {
      if (parts.dropLast(1).any { abs(it.endMs - swap) <= bar / 3 }) return 1.0
      // Inside a verse or a chorus, however round the bar: worth half a change of part.
      parts.firstOrNull { swap > it.startMs && swap < it.endMs }?.let { part ->
        val k = Math.round((swap - part.startMs) / bar).toInt()
        val onIt = abs(swap - (part.startMs + k * bar)) <= bar / 3
        return if (!onIt) 0.0 else if (k % 8 == 0) 0.5 else if (k % 4 == 0) 0.3 else 0.0
      }
      if (!out.hasBeat) return 0.0
      val lineStart = sections.lastOrNull { it.startMs <= swap + bar / 3 }?.startMs?.toDouble() ?: out.tailBars
      val k = Math.round((swap - lineStart) / bar).toInt()
      return when {
        abs(swap - (lineStart + k * bar)) > bar / 3 -> 0.0
        k % 8 == 0 -> 1.0
        k % 4 == 0 -> 0.6
        k % 2 == 0 -> 0.25
        else -> 0.0
      }
    }
    val inSings = incoming.firstVocalMs?.let { it < BeatAnalyzer.VOICE_HEAD_MS - 1_000 && it < cue + 8_000 } == true
    // Where the song's parts are known, a switch made while it still sings is only taken between two
    // of them: the rest of the song may be left out, never the rest of a verse or a chorus (a quarter
    // of the hand-overs of a rap evening came before the last line, 15 of those inside a part).
    val knownParts = parts.size >= 2
    fun onPartEdge(swap: Double) = parts.dropLast(1).any { abs(it.endMs - swap) <= bar / 3 }
    /**
     * Whether a voice is heard between [a] and [b]: null when not known there. A "verse" of over
     * [VOICE_BLOCK_MS] with not one pause is the detector hearing the whole mix as a voice, not a
     * verse: it says nothing about where the pauses are, and the song's parts decide ("Sipario", its
     * voice heard without a break from 37 s to its end, had no place to leave and went to a fade in
     * the middle of a verse, its outro starting at 92 s).
     */
    fun sungIn(a: Double, b: Double): Boolean? {
      if (verses == null || a < voices.fromMs) return null
      val heard = verses.filter { it.first < b && it.last > a }
      if (heard.any { it.last - maxOf(it.first, voices.fromMs) > VOICE_BLOCK_MS }) return null
      return heard.isNotEmpty()
    }
    fun inVerse(swap: Double) = sungIn(swap - p / 4, swap + p / 2)

    class Spot(val swap: Double, val before: Double, val after: Double, val score: Double)
    // In half bars before the hand-over and after it; four whole beats in all (the render's count).
    val step = bar / 2
    // Two beats that cannot lock: the next song's drums under the outgoing ones drift apart before the
    // switch too ("Paradiso" -> "Bull Terrier", 72 and 80 bpm, 22 s under with its drums in from 11 s).
    // Its beatless opening may be as long as asked for, and so may one whose drums are not known.
    val drumsIn = incoming.drumsInMs?.toDouble()
      ?: incoming.sections?.firstOrNull { it.kind != SongStructure.Kind.INTRO }?.startMs?.toDouble()
    val clashing = clash && drumsIn != null && cue - drumsIn > UNDERWATER_CLASH_LEAD_MS
    val lead = minOf(target, intro).let { if (clashing) minOf(it, UNDERWATER_CLASH_LEAD_MS) else it }
    val mostBefore = floor(lead / step + 1e-6).toInt()
    fun best(maxSkippedS: Double, afterLine: Boolean, least: Double = UNDERWATER_LEAST_MS, leastBefore: Double = 0.0, wholeParts: Boolean = true, pauses: Boolean = false): Spot? {
      var found: Spot? = null
      // The bars, and the part edges themselves: an edge off the bar grid was missed by up to half a bar.
      val swaps = sortedSetOf<Double>()
      var g = if (out.hasBeat) snapUp(from, out.tailBars, bar) else from
      while (g <= limit) { swaps += g; g += if (out.hasBeat) bar else 1_000.0 }
      parts.dropLast(1).forEach { if (it.endMs >= from && it.endMs <= limit) swaps += it.endMs.toDouble() }
      for (swap in swaps) {
        if (afterLine && lastLine != null && swap < lastLine - 200) {
          continue
        }
        // After the last line, not inside the part it is in: its chorus may go on in words the voice
        // detector does not hear ("Malamente", left 3 s after its last line heard, 6 s before the end
        // of its last chorus), so the switch waits for the part's end or comes at the one before.
        if (wholeParts && knownParts && lastLine != null && swap >= lastLine - 200 &&
          parts.any { it.startMs < lastLine && swap > it.startMs + bar / 3 && swap < it.endMs - bar / 3 }) {
          continue
        }
        // While it still sings: at the end of a part (a verse, a chorus), and not across a line there.
        // A pause between two lines inside a chorus is still the middle of it, to the ear ("Malamente"):
        // taken only when no part's end fits ([pauses]).
        val midPart = knownParts && !onPartEdge(swap)
        if (lastLine != null && swap < lastLine - 200 && (if (pauses) inVerse(swap) ?: midPart else midPart || inVerse(swap) == true)) {
          continue
        }
        // The outgoing song is done singing here (known, not just not measured).
        val quiet = out.lastVocalMs != null && (lastLine == null || lastLine <= swap + p)
        val lyric = lastLine?.let { line ->
          if (swap < line - 200) (if (inSings) -0.8 else -0.35) else if (swap - line in 0.0..2_500.0) 0.15 else 0.0
        } ?: 0.0
        val drop = ((energyAt(swap - 3_000) ?: 0.0) - (energyAt(swap + 3_000) ?: 0.0)).coerceIn(-0.3, 0.5)
        val base = phrase(swap) * 0.9 + drop * 0.6 + lyric
        for (b in mostBefore downTo 0) {
          val before = b * step
          if (swap - before < from || before < leastBefore) continue
          // The next song singing at once leaves no overlap before the switch: one bar of the outgoing
          // song after it was a cut, heard as abrupt ("Spie -> Te cacho", 2 s). It fades for longer,
          // low and dulled, under the next song's first words.
          val shortFade = if (before < 2 * bar) ceil(UNDERWATER_SHORT_FADE_MS / step).toInt() else 2
          val mostAfter = (if (quiet) maxOf(2, floor(minOf(target - before, UNDERWATER_TAIL_MS) / step).toInt()) else maxOf(2, shortFade + 1))
            .let { if (clash) minOf(it, maxOf(2, floor(UNDERWATER_CLASH_TAIL_MS / step).toInt())) else it }
          // At a part's end, the outgoing song may also leave in two beats: the end of its last chorus
          // with seconds of the song left only for that ("Malamente": its chorus ends 2 s before the room).
          val edge = knownParts && onPartEdge(swap)
          for (a in mostAfter downTo 1) {
            val after = a * step
            // Its fade after the switch must end before its next line: in a pause between two lines,
            // a 3 s fade cut the next one's first words ("Malamente", switched 1.8 s before a line).
            if (sungIn(swap + p / 2, swap + after) == true) continue
            val beats = (before + after) / p
            val whole = if (edge) 2.0 else 4.0
            if (abs(beats / whole - Math.round(beats / whole)) > 1e-3 || before + after < least) continue
            // Rendered at the next song's tempo, the blend lasts longer when that one is slower.
            if (swap - before + (before + after) * maxOf(1f, speed) > limit) continue
            val skipped = (end - (swap + after)) / 1000
            if (skipped > maxSkippedS) continue
            // The overlap before the hand-over is what was asked for; the one after only makes up for it.
            val length = minOf(1.0, (before + 0.6 * (after - 2 * step)) / target)
            val score = base + length - maxOf(0.0, skipped - 4) * 0.06
            if (found == null || score > found.score + 1e-9) found = Spot(swap, before, after, score)
          }
        }
      }
      return found
    }
    // Never in the middle of a verse: the switch waits for the last line, however much shorter the
    // blend gets; only a song that sings to its very end is left on a change of part before it.
    // The next song comes in under the outgoing one whenever it has an intro to do it with.
    val under = lead / 2 - step
    // The part its last line is in has no end the switch could wait for (it runs to the song's end).
    val lastPartRunsOut = lastLine != null && parts.none { it.endMs >= lastLine - 200 && it.endMs <= limit }
    var spot = best(12.0, true, leastBefore = under) ?: best(20.0, true, leastBefore = under) ?: best(12.0, true) ?: best(20.0, true) ?: best(20.0, true, least = bar) ?: best(20.0, true, least = 0.0) ?: best(20.0, false, least = bar) ?: best(40.0, false, least = bar)
      // No part's end fits: in a pause between two lines, as long as the fade is over before the next.
      ?: best(12.0, true, pauses = true) ?: best(20.0, true, least = bar, pauses = true) ?: best(20.0, false, least = bar, pauses = true)
      // Its last line over, in a part that runs to the end of the song: there, rather than a part's
      // end up to 70 s before ("Modelle & Delinquenti", left half way through, its voice over at 114 s).
      ?: (if (lastPartRunsOut) best(20.0, true, least = bar, wholeParts = false) else null)
      // A song that raps to its end with no pause in its last 30 s: left in the pause before its
      // last verse, when that leaves out no more than the verse. Farther back it was a song cut half
      // way ("Bull Terrier", a minute of it left out): the closing fade is better.
      ?: voices?.let { v ->
        from = maxOf(earliest.toDouble(), v.fromMs.toDouble() + bar)
        best(UNDERWATER_MOST_SKIPPED_S, false, least = bar) ?: best(UNDERWATER_MOST_SKIPPED_S, false, least = bar, pauses = true)
      }
      // Nothing between two parts at all: after the last line heard, as before.
      ?: run { from = near; best(20.0, true, least = bar, wholeParts = false) }
      ?: return null
    // Still singing at a part's end: the line may run past where the music changes ("Sipario", its
    // part over at 92.2 s, its phrase at 94.3 s: the last words went under). The switch moves to the
    // breath nearest after it (within four beats; two before), the whole blend with it, so the next
    // song's first line keeps its place. Beat-matched, by whole bars only, the grids staying locked.
    val onBreath = voices?.breaths.orEmpty().takeIf { lastLine != null && spot.swap < lastLine - 200 && knownParts && onPartEdge(spot.swap) }
      ?.map { it.toDouble() }?.filter { it >= spot.swap - 2 * p && it <= spot.swap + maxOf(bar, 4 * p) }
      ?.sortedBy { if (it >= spot.swap) it - spot.swap else 2 * (spot.swap - it) }
      ?.firstNotNullOfOrNull { b ->
        val unit = if (locked) bar else 1.0
        val s = spot.swap + Math.round((b - spot.swap) / unit) * unit
        if (abs(s - b) > 150 || s - spot.before < earliest || s - spot.before + (spot.before + spot.after) * maxOf(1f, speed) > limit) null
        else Spot(s, spot.before, spot.after, spot.score)
      }
    val moved = onBreath?.swap?.minus(spot.swap)
    if (onBreath != null) spot = onBreath
    val len = spot.before + spot.after
    val handOver = Plan(
      style = if (locked) Style.BEAT_MATCH else Style.SMOOTH,
      triggerMs = (spot.swap - spot.before).roundToLong(),
      incomingStartMs = (cue - spot.before * speed).roundToLong().coerceAtLeast(0L),
      overlapMs = len.roundToLong(),
      incomingSpeed = speed,
      restoreMs = 0L,
      bassSwapAt = (spot.before / len).toFloat(),
      beatFraction = (p / len).toFloat(),
      filters = true,
      underwater = true,
      sung = true,
      lineEndsAt = lastLine?.let { ((it - spot.swap + spot.before) / len).toFloat().coerceIn(0f, (spot.before / len).toFloat()) } ?: 0f,
      reason = "underwater %.0f s before the next song's %s (%.1f s), %.0f s after, ".format(java.util.Locale.US, spot.before / 1000, if (inSings) "first line" else "drop", cue / 1000, spot.after / 1000) +
        (if (locked) "beat-matched" else "at its own tempo") +
        (lastLine?.let { ", the switch %+.1f s from its last line".format(java.util.Locale.US, (spot.swap - it) / 1000) } ?: "") +
        (moved?.let { ", on a breath %+.1f s from its part's end".format(java.util.Locale.US, it / 1000) } ?: ""),
    )
    return rapStunt(handOver, out, incoming, spot.swap, cue, speed, p, limit, earliest.toDouble(), spot.before < 2 * bar) ?: handOver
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
  ): Plan? {
    if (!specialEffects || !out.hasBeat) return null
    if (!noRoomBefore && Math.floorMod(pairSeed(out, incoming, 0x5717), 3L) != 0L) return null
    fun energy(t: Track, ms: Double) = t.sections?.firstOrNull { ms >= it.startMs && ms < it.endMs }?.energy
    val outE = energy(out, swap - 4 * p)
    val inE = energy(incoming, cue + 4 * incoming.periodMs)
    val delta = if (outE != null && inE != null) (inE - outE) / 100f else 0f
    val pool = RAP_STUNTS.filter { (style, _) ->
      when (style.use) {
        StyleUse.Lift -> delta >= 0f
        StyleUse.Fall -> delta <= 0f
        else -> true
      }
    }
    var pick = Math.floorMod(pairSeed(out, incoming, 0x5718), pool.sumOf { it.second }.toLong()).toInt()
    val style = pool.first { (_, weight) -> (pick < weight).also { pick -= weight } }.first
    // It may start over the last words, as a DJ throws a rewind over a line: what must not cut a
    // verse is the switch it lands on, already between two sections or after the last line.
    val handBefore = swap - plan.triggerMs
    val inside = style.lengths.filter { it * p <= handBefore + 1 }.maxOrNull()
    if (inside != null) {
      // Over the blend's last beats; after the switch, at least its fade and what it leaves ringing.
      var after = plan.overlapMs - handBefore
      val need = maxOf(4, 2 + style.tailBeats) * p
      if (after < need - 1) {
        after = need
        while (abs(((handBefore + after) / p) / 4 - Math.round((handBefore + after) / p / 4)) > 1e-3) after += p
        if (swap + after > limit) return null
      }
      val overlap = handBefore + after
      return plan.copy(
        overlapMs = overlap.roundToLong(),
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
      .maxOrNull() ?: return null
    val before = beats * p
    // After it: its fade and what it leaves ringing, in whole bars of the render's count.
    var after = maxOf(4, 2 + style.tailBeats) * p
    while (abs(((before + after) / p) / 4 - Math.round((before + after) / p / 4)) > 1e-3) after += p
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
      midSwap = false,
      lineEndsAt = 0f,
      reason = "${plan.reason}; stunt ${style.label} over its last $beats beats",
    )
  }

  /** A bar in ms: a song counted at half time (over [SLOW_BEAT_MS] a beat) has two bars in four of its beats. */
  private fun barOf(periodMs: Double): Double = if (periodMs > SLOW_BEAT_MS) 2 * periodMs else 4 * periodMs

  /** Where the next song takes over for good (see [underwater]); [plain] after its start when nothing marks it. */
  private fun underwaterCue(incoming: Track, start: Double, bar: Double, plain: Double): Double {
    // The bar a moment belongs to: the one it is in, the next when it comes a beat before it (a pickup).
    fun barAt(t: Double): Double =
      if (!incoming.hasBeat) t else snapDown(t + bar / 4, incoming.headBars, bar).let { if (it < start - 1) it + bar else it }
    val deepest = minOf(UNDERWATER_DEEPEST_MS, incoming.durationMs * 0.4)
    val line = incoming.firstVocalMs?.takeIf { it < BeatAnalyzer.VOICE_HEAD_MS - 1_000 }?.toDouble()
    if (line != null && line <= LATE_VOCAL_MS) {
      // A part that starts just before it is where the verse does: the first words over an intro's
      // sounds are often missed ("Icy Subzero": its verse and its beat come in at 17 s, the voice is
      // sure from 21.2 s, and the switch there fell inside the verse).
      val part = incoming.parts?.lastOrNull { it.startMs >= start + 8_000 && it.startMs <= line && it.startMs >= line - PART_BEFORE_LINE_MS }
      return if (part == null) barAt(line) else if (incoming.hasBeat) snapNearest(part.startMs.toDouble(), incoming.headBars, bar) else part.startMs.toDouble()
    }
    val power = incoming.sections
      ?.firstOrNull { (it.kind == SongStructure.Kind.DROP || it.kind == SongStructure.Kind.BODY) && it.startMs >= start + 8_000 }
      ?.startMs?.toDouble()
    return listOfNotNull(line, power).minOrNull()?.let { barAt(it) }?.takeIf { it <= deepest } ?: barAt(start + plain)
  }

  /**
   * The underwater hand-over's levels and EQ, around the switch at [Plan.bassSwapAt]:
   * - the next song is heard early (a quarter into the overlap) with no bass and its middle held
   *   back, so the outgoing voice has that band; it opens over the last bar and is whole at the switch;
   * - the outgoing song goes under a low-pass that closes slowly (to ~3 kHz), still there at nearly
   *   its level; at the switch it drops to half, dull and with no middle, and fades;
   * - while the outgoing song still sings it is left nearly clear and full, the next one only hinted
   *   under it: the verse is heard out, and the going under starts as its last line ends;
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
    val q = if (c > 1e-4f) (p / c).coerceIn(0f, 1f) else 1f
    fun along(from: Float, to: Float): Float = ss((q - from) / (to - from))
    // The overlap after its last line (at least its last third): the outgoing song goes under there.
    val silentFrom = if (c > 1e-4f) (plan.lineEndsAt / c).coerceIn(0f, 0.67f) else 0f
    fun under(from: Float, to: Float): Float = along(silentFrom + (1 - silentFrom) * from, silentFrom + (1 - silentFrom) * to)
    val swap = between(c - beat, c + beat / 4)
    val after = between(c - beat, c + beat)
    // Nothing jumps at the first frame when the switch comes early.
    val eased = between(0f, 2 * beat)
    // It opens over the last bar, or at different tempos as the outgoing beat leaves: the two thin
    // at once were a hole of 3 s before the switch (12 dB down), and a jump on it.
    val openBy = if (apart) maxOf(under(0.5f, 1f), between(c - 4 * beat, c)) else between(c - 4 * beat, c)
    val underGain = 1f - 0.2f * under(0.3f, 1f)
    val tail = if (c >= 1f) 0f else ((p - c) / (1f - c)).coerceIn(0f, 1f)
    val outGain = (underGain + (0.5f - underGain) * after) * cos(tail * PI / 2).toFloat()
    val inThin = if (apart) 0.62f else 0.55f - 0.2f * along(0.3f, 0.8f)
    return Mix(
      outGain = 1f + (outGain - 1f) * eased,
      inGain = (if (silentFrom > 0.2f) 0.5f * along(0f, 0.25f) + 0.3f * under(0f, 0.3f) else 0.8f * along(0f, 0.25f)) + 0.2f * between(c - 2 * beat, c),
      outBassCut = maxOf(swap, if (apart) between(c - 4 * beat, c - beat) * eased else 0f),
      inBassCut = 1f - swap,
      outLowPass = (0.55f * under(0.05f, 0.7f) + 0.2f * after + 0.15f * tail) * eased,
      inHighPass = inThin * (1f - openBy),
      outMidCut = 0.5f * after * eased,
      inMidCut = 0.45f * (1f - maxOf(under(0.2f, 0.7f), between(c - 3 * beat, c - beat / 2))),
    )
  }

  /**
   * Two songs whose tempos are too far apart to lay one over the other, as YumaPlayer (GPL-3.0,
   * CrossmixPlanner.smoothFade, Copyright (C) 2026 MuwMix) hands them over: a 9 s fade in the last
   * 30 s of the music, starting as the last line ends when that fits, else as late as it can (the
   * player's hand-over room kept), on a bar; the next song from its first sound. Curves: [fadeMix].
   */
  private fun fadeOut(out: Track, incoming: Track, earliest: Long, tailRoomMs: Long): Plan? {
    val fadeLen = when (blendLength) { Length.SHORT -> 6_000.0; Length.MEDIUM -> FADE_MS; Length.LONG -> 12_000.0 }
    val end = out.audibleEndMs
    val latest = end - roomAfter(1f, tailRoomMs) - fadeLen
    val first = maxOf(earliest.toDouble(), end - UNDERWATER_WINDOW_MS)
    if (latest < first) return null
    val lastLine = out.lastVocalMs?.takeIf { it > out.durationMs - BeatAnalyzer.VOICE_TAIL_MS + 1_000 }?.toDouble()
    var start = lastLine?.takeIf { it in first..latest } ?: latest
    // The song's sections first: the fade starts where one ends (after the last line if one does),
    // not at whatever moment is latest, in the middle of a verse ("Sipario", faded at 104 s inside
    // its rap, its outro starting at 92 s).
    val edges = out.parts.orEmpty().dropLast(1).map { it.endMs.toDouble() }.filter { it in first..latest }
    val onEdge = lastLine?.let { line -> edges.filter { it >= line - 200 }.minOrNull() } ?: edges.maxOrNull()
    if (onEdge != null) start = onEdge
    else if (out.hasBeat) {
      val bar = 4 * out.periodMs
      start = snapUp(start, out.tailBars, bar).takeIf { it <= latest } ?: snapDown(start, out.tailBars, bar)
      if (start < first) return null
    }
    return Plan(
      style = Style.SMOOTH,
      triggerMs = start.roundToLong(),
      incomingStartMs = (incoming.trustedFirstSoundMs ?: 0L).coerceAtLeast(0L),
      overlapMs = fadeLen.roundToLong(),
      incomingSpeed = 1f,
      restoreMs = 0L,
      bassSwapAt = 0.5f,
      beatFraction = 1f / 16,
      fade = true,
      reason = "fade ${(fadeLen / 1000).roundToLong()} s in the last 30 s, tempos apart" + if (lastLine != null && start >= lastLine) ", after the last line" else "",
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
   * Where the club blend starts the next song, as ClubCraft (MIT/Apache-2.0, cues.rs) places its
   * mix-in: the 8-bar line (counted from its first bar with sound) where its drums are established
   * (drums coming in up to 2 bars after a line count from that line), at least 32 beats before
   * its first drop and its first voice, so the blend plays over intro material and the drop
   * comes after it. Its first bar when the drums are not known, or the line would be past 40 %
   * of the song.
   */
  private fun clubMixIn(incoming: Track, inFirstBar: Double, firstPeak: Double): Double {
    val p = incoming.periodMs
    val drumsIn = incoming.drumsInMs?.toDouble() ?: return inFirstBar
    val rel = (drumsIn - inFirstBar) / p
    val line = Math.floor(rel / 32 + 1e-6) * 32
    var m = if (rel - line <= 8 + 1e-6) line else line + 32
    // A first line only where one was heard: "none in the window" is stored as the window's end.
    val firstLine = incoming.firstVocalMs?.takeIf { it < BeatAnalyzer.VOICE_HEAD_MS - 1_000 }?.toDouble() ?: Double.MAX_VALUE
    val limit = (minOf(firstPeak, firstLine) - inFirstBar) / p - 32
    if (m > limit) m = Math.floor(maxOf(limit, 0.0) / 32) * 32
    val at = inFirstBar + maxOf(m, 0.0) * p
    // ClubCraft's only cap: 40 % of the song. The drums are measured on the whole song here, not
    // guessed from its first 20 s, so [MAX_MIX_IN_MS] (an intro-end sanity cap) does not apply.
    return if (at > incoming.durationMs * 0.4) inFirstBar else at
  }

  /**
   * The club blend as ClubCraft's automix plays it (BassSwap, no effects): the next song comes up
   * under the outgoing one with no bass, the basses swap over two beats at [Plan.bassSwapAt] (one
   * bassline at a time, never none), then the outgoing song fades. The outgoing song stays full to
   * the swap: the bass carries most of a club track's energy, so the loudness holds.
   * Before, a three-band EQ routine (highs, mids, a one-beat bass swap) with a high-pass on top on
   * half the pairs: heard as a quick switch "effects everywhere".
   */
  private fun clubMix(plan: Plan, p: Float): Mix {
    val swap = plan.bassSwapAt
    val beat = plan.beatFraction
    val half = plan.swapBeats * beat
    val s = smoothstep(ramp(p, swap - half, swap + half))
    // The mids over 8 beats around the swap and only half down: a 2-beat swap at 0.7 was heard as
    // "too abrupt and fast".
    val m = smoothstep(ramp(p, swap - 4 * beat, swap + 4 * beat))
    val base = Mix(
      outGain = kotlin.math.cos(PI / 2 * ramp(p, swap, 1f)).toFloat(),
      inGain = sin(PI / 2 * ramp(p, 0f, swap)).toFloat(),
      outBassCut = s,
      inBassCut = 1f - s,
      outMidCut = if (plan.midSwap) 0.5f * m else 0f,
      inMidCut = if (plan.midSwap) 0.5f * (1f - m) else 0f,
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
      2 -> base.copy(outLowPass = breathe(32f, 0.42f), inHighPass = 0.45f * rise)
      3 -> base.copy(outLowPass = breathe(16f, 0.30f))
      4 -> base.copy(outLowPass = breathe(8f, 0.24f))
      5 -> base.copy(outHighPass = breathe(32f, 0.40f))
      else -> base.copy(inHighPass = 0.45f * rise, outHighPass = 0.7f * smoothstep(ramp(p, swap, 1f)))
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
    // A stunt: the outgoing song plays the style alone up to the blend's hand-over and the next
    // song comes in right there (YumaPlayer's styles that enter at the end). The blend keeps its
    // length and place, so it is put in time like any other.
    // The outgoing song stops dead there, so the next one must land on full power (its first drop
    // or full section), never in its thin intro: that sounded like a hole. None in reach: no stunt.
    fun stunt(style: CrossmixStyle): Plan? {
      val len = style.lengths.filter { it <= beats * plan.bassSwapAt }.maxOrNull() ?: return null
      val heardBefore = beats * plan.bassSwapAt * inP
      val landNow = plan.incomingStartMs + heardBefore
      val latest = minOf(STUNT_LATEST_LANDING_MS, (incoming?.durationMs ?: 0L) / 4).toDouble()
      val land = incoming?.sections
        ?.firstOrNull { (it.kind == SongStructure.Kind.DROP || it.kind == SongStructure.Kind.BODY) && it.startMs >= landNow - inP / 2 }
        ?.startMs?.toDouble()?.takeIf { it <= latest } ?: return null
      return plan.copy(
        fx = Fx.NONE, sweep = 0, crossmix = style, crossmixVariation = variation, midSwap = false, crossmixBeats = len,
        incomingStartMs = (land - heardBefore).roundToLong(),
      )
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
    // A sung song with its parts known fades from between two of them, short: its next verse is
    // not laid under the next song for sixteen seconds.
    val partAt = if (out.sung) partExit(out, earliest.toDouble(), minOf(audibleEnd, hardEnd) - minOf(fade, SUNG_FADE_MS)) else null
    if (partAt != null) fade = minOf(fade, SUNG_FADE_MS)
    var trigger =
      partAt
        ?: out.trustedMixOutMs?.toDouble()?.takeIf { it + fade <= audibleEnd }
        ?: (minOf(audibleEnd, hardEnd) - fade)
    if (out.hasBeat) {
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
      if (out.hasBeat && bars >= 2) {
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
      Flavour.ECHO_FADE -> mixAt(plan.copy(style = Style.ECHO_OUT, flavour = Flavour.NONE, fx = Fx.ECHO), p)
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

  /** 3.6 kHz on the outgoing low-pass, 320 Hz on the incoming high-pass (their scales). */
  private const val OUT_DARK = 0.51f
  private const val IN_BED_HIGH_PASS = 0.73f
  /** How far the outgoing song's tail is taken out of the body once the cue has passed (air only). */
  private const val OUT_LEAVE = 0.4f
  /** The lows are pulled out of both songs for half a beat at the cue: the drop has the room. */
  private const val BASS_DIP = 0.6f
  /** The outgoing floor (automix-engine measures 0.28..0.65; a fixed middle here), and its fade. */
  private const val TAIL_FILL = 0.35f
  const val TAIL_FILL_MS = 6_480L

  /** The furthest into the next song a cut, roll or echo brings it in (its drop, its intro's end). */
  private const val MAX_ENTRY_MS = 30_000.0

  /** A drop later than this into a song is not its first drop. */
  private const val MAX_DROP_MS = 75_000L
  /** A breakdown this far into the song may be where a DJ leaves it. */
  private const val LATE_BREAKDOWN_SHARE = 0.5
  /** The shortest breakdown blend. */
  private const val MIN_BREAKDOWN_BLEND_MS = 24_000.0
  /** Sections quieter than this (of 100) are not looped. */
  private const val MIN_LOOP_ENERGY = 30
  /** Room the player needs after a transition that does not stretch the next song. */
  private const val HANDOVER_ROOM_MS = 1_500L
  /** The underwater hand-over: within the last 30 s (more for the long preset). */
  private const val UNDERWATER_WINDOW_MS = 30_000.0
  /** Both songs together less than this is no hand-over. */
  private const val UNDERWATER_LEAST_MS = 5_000.0
  /** The outgoing song fading under the next one's first lines, at most. */
  private const val UNDERWATER_TAIL_MS = 10_000.0
  /** The least the outgoing song fades for after a switch with almost nothing heard together before it. */
  private const val UNDERWATER_SHORT_FADE_MS = 4_000.0
  /** What the player needs of the outgoing song after the blend (the render's HANDOVER_SLACK_MS). */
  private const val UNDERWATER_ROOM_MS = 4_000L
  /** The outgoing song after the switch at most, when the two beats cannot be locked. */
  private const val UNDERWATER_CLASH_TAIL_MS = 4_000.0
  /** And the most the next song's drums run under it before the switch. */
  private const val UNDERWATER_CLASH_LEAD_MS = 8_000.0
  /** A voice heard for longer than this without a pause is not a verse (see underwater's sungIn). */
  private const val VOICE_BLOCK_MS = 45_000L
  /** The most of a song (s) left out to end it before its last verse. */
  private const val UNDERWATER_MOST_SKIPPED_S = 32.0
  /** A first line past this gives way to the drop before it; nothing past the deepest is a cue. */
  private const val LATE_VOCAL_MS = 30_000L
  /** A part starting this much before the first line at most starts with it. */
  private const val PART_BEFORE_LINE_MS = 4_500L
  private const val UNDERWATER_DEEPEST_MS = 60_000.0
  /** A beat longer than this (under 86 bpm) is counted at half time. */
  private const val SLOW_BEAT_MS = 700.0
  /** Yuma's plain fade: 9 s. */
  private const val FADE_MS = 9_000.0

  /** Length of an echo out, in outgoing beats: 7 bars of lead-in, a bar of repeats. */
  /** The club blend ends this long before the outgoing song does: the player is moved after it. */
  private const val CLUB_END_ROOM_MS = 4_500.0
  private const val ECHO_BEATS = 32
  /** Beats from its start to the next song's one (the echoed beat is the one before). */
  private const val ECHO_LEAD_BEATS = 28

  /** Incoming high-pass before the bass swap: about 200 Hz, its kick and bass held back. */
  private const val IN_HIGH_PASS = 0.6f

  fun mixAt(plan: Plan, progress: Float): Mix {
    val p = progress.coerceIn(0f, 1f)
    if (plan.underwater) return underwaterMix(plan, p)
    if (plan.fade) return fadeMix(p)
    if (plan.flavour != Flavour.NONE) return flavourMix(plan, p)
    if (plan.club) return clubMix(plan, p)
    if (plan.style == Style.BEAT_MATCH && plan.dropOnCue) return dropOnCue(plan, p)
    if (plan.style == Style.ECHO_OUT) {
      // Bars 1-3: the next song rises thin under the outgoing phrase, which thins out. The last
      // beat before the one: the outgoing song into the echo, its dry sound gone with it. On the
      // one: the next song whole, the repeats ringing over it, darker each time.
      val beat = plan.beatFraction
      val one = plan.bassSwapAt
      val echoFrom = one - beat
      return Mix(
        outGain = 1f - smoothstep(ramp(p, echoFrom + 0.8f * beat, one + 0.1f * beat)),
        inGain = 0.6f * smoothstep(ramp(p, 0f, echoFrom)) + 0.4f * smoothstep(ramp(p, echoFrom, one + 0.05f * beat)),
        // The echo only as a special effect (see [specialEffects]): otherwise it leaves dry on the one.
        outEcho = if (plan.fx in SPECIAL_FX && p in echoFrom..one) 0.8f else 0f,
        outBassCut = smoothstep(ramp(p, 0.3f, echoFrom)),
        inBassCut = 1f - smoothstep(ramp(p, one - 0.02f * beat, one + 0.05f * beat)),
        outHighPass = 0.45f * smoothstep(ramp(p, 0.2f, one)),
        outLowPass = 0.5f * smoothstep(ramp(p, one, 1f)),
        inHighPass = 0.6f * (1f - smoothstep(ramp(p, echoFrom, one + 0.05f * beat))),
        inHighCut = 0.4f * (1f - smoothstep(ramp(p, 0f, one))),
      )
    }
    if (plan.style == Style.CUT) {
      // On the one: the outgoing song stops (a few ms, no click), the next one starts.
      return Mix(
        outGain = 1f - smoothstep(ramp(p, 0f, 0.06f)),
        inGain = smoothstep(ramp(p, 0f, 0.02f)),
      )
    }
    if (plan.style == Style.LOOP_ROLL) {
      // Bar 1: the next song's build comes up thin under the outgoing phrase's last bar.
      // Bar 2 (the roll): the outgoing song thins out (bass gone, high-pass rising), the next one
      // rises, and lands whole, bass and all, on the one after the roll.
      val roll = ramp(p, 0.5f, 1f)
      return Mix(
        outGain = 1f - 0.45f * smoothstep(roll),
        inGain = 0.55f * smoothstep(ramp(p, 0f, 0.5f)) + 0.45f * smoothstep(ramp(p, 0.5f, 1f)),
        outBassCut = smoothstep(ramp(p, 0.5f, 0.7f)),
        inBassCut = if (p < 0.995f) 1f else 0f,
        outHighPass = 0.85f * smoothstep(roll),
        inHighPass = if (p < 0.995f) 0.7f * (1f - 0.6f * smoothstep(roll)) else 0f,
        inHighCut = 0.4f * (1f - smoothstep(ramp(p, 0.2f, 0.99f))),
      )
    }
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
    return handOver(plan, p)
  }

  /**
   * The long blend's hand-over, after automix-engine's stem curves (LGPL-2.1; there per stem, here
   * per band with the EQ and filters). Over the blend's bars, the cue being where the next song
   * takes over (its drop):
   * - the next song comes in in layers: its mids first, high-passed (320 Hz) until shortly before
   *   the cue, its drums, then its bass from bar 2, all of it whole by the cue;
   * - the outgoing song's mids start to go at bar 2, its drums and bass from a bar or so before the
   *   cue, down to a floor ([Plan.tailFill]), then the rest of the way after the cue; its highs are
   *   dulled (3.6 kHz low-pass) in the second half and open again by the end;
   * - one bassline at a time around the cue.
   */
  private fun handOver(plan: Plan, p: Float): Mix {
    val total = 0.25f / plan.beatFraction // bars
    val k = total / 8f
    val bars = p * total
    val cue = plan.bassSwapAt * total
    val tail = minOf(7.5f * k, cue + 0.45f * k)
    fun fi(s: Float, e: Float) = sin(PI / 2 * smoothstep(ramp(bars, s, e))).toFloat()
    fun fo(s: Float, e: Float) = kotlin.math.cos(PI / 2 * smoothstep(ramp(bars, s, e))).toFloat()
    val fill = plan.tailFill
    fun floor(x: Float) = fill + (1 - fill) * x
    val outMids = floor(0.72f * fo(tail, total) + 0.28f * fo(2f * k, tail))
    val outDrums = floor(0.68f * fo(tail, total) + 0.32f * fo(maxOf(3f * k, cue - 2.5f * k), tail))
    // The basslines cross over a bar at the cue (there over ~1.5 bars): one at a time, as asked.
    val outBass = fo(maxOf(2f * k, cue - 1f * k), minOf(7.7f * k, cue + 0.15f * k))
    val outGain = maxOf(outMids, outDrums)
    val inMids = fi(0.35f * k, minOf(7.5f * k, cue + 0.25f * k))
    val inDrums = fi(0.75f * k, minOf(7.7f * k, cue + 0.15f * k))
    val inBass = fi(maxOf(2f * k, cue - 1f * k), minOf(7.7f * k, cue + 0.15f * k))
    val inGain = maxOf(inMids, inDrums)
    // A DJ's hand-over: the lows are pulled out of both songs for half a beat either side of the
    // cue, so the next song's drop lands with the bass to itself — the room, and one bassline.
    val dip =
      BASS_DIP *
        smoothstep(ramp(bars, cue - 0.3f * k, cue - 0.05f * k)) *
        (1f - smoothstep(ramp(bars, cue + 0.05f * k, cue + 0.3f * k)))
    // No echo throw here: its repeats are beat-synced but they ring over the next song's first
    // bars, and the blend reads as out of time. The echo-out style keeps it for its own effect.
    // The last bar before the cue: its body lifts away (a high-pass), so the hand-over is a build
    // rather than a level going down; after the cue what is left of it is air over the next song.
    val lift = 0.35f * smoothstep(ramp(bars, cue - 1.2f * k, cue - 0.15f * k))
    val leave = OUT_LEAVE * fi(cue + 0.1f * k, minOf(cue + 2.5f * k, total))
    return Mix(
      outGain = outGain,
      inGain = inGain,
      // The bass band as a share of each song's gain: one bassline at a time, none under the floor.
      outBassCut = maxOf((1f - outBass / outGain.coerceAtLeast(1e-3f)).coerceIn(0f, 1f), dip),
      inBassCut = maxOf((1f - inBass / inGain.coerceAtLeast(1e-3f)).coerceIn(0f, 1f), dip),
      outMidCut = (1f - outMids / outGain.coerceAtLeast(1e-3f)).coerceIn(0f, 1f),
      // The same band on the next song, the other way round: its mids (its voice) are held back
      // until it has taken over. One mid band, one voice at a time — the EQ a DJ rides.
      inMidCut = (1f - inMids / inGain.coerceAtLeast(1e-3f)).coerceIn(0f, 1f),
      // Its drums are dulled a bar earlier than they used to be, then its highs close: what is left
      // of it by the cue is air over the next song, not a second drum kit.
      outLowPass = OUT_DARK * fi(3f * k, 6.5f * k) * fo(7f * k, total),
      outHighPass = maxOf(lift, leave),
      inHighPass = IN_BED_HIGH_PASS * (1f - fi(1.5f * k, cue + 0.25f * k)),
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

  /** The outgoing song's floor at the end of a blend: only when nothing is stretched (no drift). */
  private fun tailFill(speed: Float): Float = if (withStems && abs(speed - 1f) < 0.015f) TAIL_FILL else 0f

  /** The old band-by-band hand-over (kept for reference in tests of other styles). */
  @Suppress("unused")
  private fun legacyHandOver(plan: Plan, p: Float): Mix {
    // A DJ's hand-over, band by band, so no band ever sounds twice:
    // - highs: the outgoing song's go (low-pass sweep) while the incoming one comes up, by the swap;
    // - bass: one bassline at a time, swapped over one bar on the phrase boundary;
    // - mids: the incoming song is thin (high-pass) until the swap, the outgoing one fades after it.
    val bar = 4 * plan.beatFraction
    val swapAt = plan.bassSwapAt
    val swap = smoothstep(ramp(p, swapAt, swapAt + bar))
    val open = smoothstep(ramp(p, swapAt / 2, swapAt + bar))
    // The incoming song rises to full by the swap; the outgoing one holds, then fades out after it.
    val inGain = sin(PI / 2 * ramp(p, 0f, swapAt)).toFloat()
    val outGain = kotlin.math.cos(PI / 2 * (0.25f * ramp(p, 0f, swapAt) + 0.75f * ramp(p, swapAt, 1f))).toFloat()
    // Its highs out by the swap (cutoff about 2 kHz), then the rest of the way.
    val outLowPass = 0.65f * smoothstep(ramp(p, 0.1f * swapAt, swapAt)) + 0.35f * smoothstep(ramp(p, swapAt, 1f))
    return Mix(
      outGain = outGain,
      inGain = inGain,
      outBassCut = swap,
      inBassCut = 1f - swap,
      outLowPass = outLowPass,
      inHighPass = IN_HIGH_PASS * (1f - open),
      // The mids handed over around the swap, like a DJ's mid knobs: one lead, one voice at a time.
      outMidCut = 0.7f * smoothstep(ramp(p, swapAt, swapAt + 2 * bar)),
      inMidCut = 0.5f * (1f - smoothstep(ramp(p, swapAt - bar, swapAt + bar))),
    )
  }

  private fun smoothstep(t: Float): Float = t * t * (3 - 2 * t)

  private fun ramp(x: Float, from: Float, to: Float): Float =
    if (to <= from) (if (x >= to) 1f else 0f) else ((x - from) / (to - from)).coerceIn(0f, 1f)
}
