package echo.music.iad1tya.playback.mix

import echo.music.iad1tya.playback.crossfade.AutomixPlanner
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * A song's audio, decoded ahead, at the mixer's rate and channel count, from a known frame.
 * [read] never blocks: it returns what is decoded so far (0 if nothing yet).
 */
fun interface PcmSource {
  fun read(dst: FloatArray, maxFrames: Int): Int
}

/**
 * The beat mix on one clock: everything here counts samples, so two songs line up to the sample
 * whatever the phone's audio latency. Pure: the Android side feeds it the playing song's samples
 * (with their song position) and gets the mixed samples back; unit tests and the PC test bench
 * feed it files.
 *
 * One transition, in order:
 * 1. Before the plan's trigger the outgoing song's samples ([processOutgoing]) come back untouched.
 * 2. From the trigger the next song (decoded ahead, time-stretched to the outgoing tempo, started
 *    at the plan's incoming frame exactly on the trigger frame) is mixed in with the plan's gains,
 *    bass swap and filters.
 * 3. A few bars in ([handoverDue]) the player is moved to the next song, so the app shows it while
 *    the blend goes on; the player then plays the next song at the blend's tempo (its own speed is
 *    set to the stretch, which applies after this mixer). [switchToNext] marks that moment, sample
 *    exact: from it the outgoing song's tail comes from its own decode ([arm]'s outgoing source,
 *    matched by correlation to the player's last samples), pre-stretched by the inverse so it keeps
 *    its tempo; our decode of the next song plays raw until the player's audio of it arrives
 *    ([processIncoming]) and is joined on its sample.
 * 4. When the blend is over the output is the player's own audio: [State.DONE].
 */
class MixEngine(val rate: Int, val channels: Int = 2) {

  enum class State {
    IDLE,
    /** Armed, before the trigger. */
    WAITING,
    /** The blend, the player on the outgoing song. */
    BLENDING,
    /** The blend is over: the next song alone, its stretch easing back to its own tempo. */
    EASING,
    /** The next song at its own tempo, sample exact: time to move the player to it. */
    READY,
    /** The player moved to the next song; its audio not joined yet. */
    SWITCHING,
    /** The blend, the player on the next song, the outgoing tail from our decode. */
    MIXING,
    DONE,
  }

  var state = State.IDLE
    private set

  /** What happened, for the log. */
  var note: String = ""
    private set

  private var plan: AutomixPlanner.Plan? = null
  var outgoingId: String? = null
    private set
  var incomingId: String? = null
    private set

  private var earlyHandover = false
  /** After the blend the outgoing song lingers at the plan's floor this long, fading. */
  private var fillFrames = 0L
  private var easeFrames = 0L
  private var easedFrames = 0L
  private var triggerFrame = 0L
  private var blendFrames = 1L
  private var handoverAtFrame = 0L
  private var speed = 1.0
  private lateinit var stripA: ChannelStrip
  private lateinit var stripB: ChannelStrip

  /** The next song: its decode, stretched while the player is on the outgoing one. */
  private val inc = Stream()
  /** The outgoing song's own decode, for its tail once the player is on the next song. */
  private val out = Stream()
  private var outSource: PcmSource? = null

  /** The player's last outgoing samples, to match our decode of it at the switch. */
  private val playerA = Ring()
  /** Outgoing song frame the next of the player's samples is. */
  private var nextA = 0L
  /** Outgoing song frame (of our decode) the next output sample is, after the switch. */
  private var outPosition = 0.0

  // The outgoing song's loop (see [AutomixPlanner.Plan.outLoop]): its last frames before the loop
  // end are recorded as the player gives them; at the loop end the player is held ([holdingPlayer])
  // and the loop plays from the recording, then the held frames, and the player goes on.
  private var loopEndF = Long.MAX_VALUE
  private var loopPieces: List<Pair<Int, Int>> = emptyList()
  private var loopMaxLen = 0
  private var loopExtra = 0L
  private var loopRec = FloatArray(0)
  private var loopRecFrom = Long.MAX_VALUE
  private var loopDone = false
  private var holding = false
  private var held = FloatArray(0)
  private var heldFrames = 0
  private var loopPiece = 0
  private var loopRepeat = 0
  private var loopIn = 0
  private var loopPlayed = 0L
  /** The next song's loop, when its intro is looped. */
  private var incLoop: LoopingSource? = null
  /** The stem mix of the outgoing song, when the transition has stems. */
  private var stemOut: StemOutgoing? = null
  private var stemBars = 8f
  /** The transition's loudness corrections, per [StemLoudness.STEP] frames from the trigger. */
  private var loudness: FloatArray? = null

  // What the blend really mixed, both songs before their EQ, mono at [CHECK_RATE]: checked after the
  // blend for how far apart the beats were as heard (the grids, the decoders and the alignment all
  // come before; this is the one measure of the result).
  private var checkOut = FloatArray(0)
  private var checkIn = FloatArray(0)
  private var checkLen = 0
  private var checkAccOut = 0f
  private var checkAccIn = 0f
  private var checkAccN = 0
  private var checkBeatMs = 0.0

  // Reused audio-thread buffers: the live mixer runs for the whole queue, and allocations on the
  // audio thread become GC pauses heard as dropouts. The public process* methods still return
  // exact-size arrays; the *Reuse ones return these buffers with the valid frames in [lastOutFrames].
  private var outScratch = FloatArray(0)
  private var nextBuf = FloatArray(0)
  private var rawBuf = FloatArray(0)
  private var subA = FloatArray(0)
  private var subB = FloatArray(0)
  private var stemReplBuf = FloatArray(0)
  private var tapeBuf = FloatArray(0)
  private var heldSrcBuf = FloatArray(0)
  private val mixScratch = AutomixPlanner.Mix(0f, 0f)
  private var curvePlan: AutomixPlanner.Plan? = null

  /** Valid frames in the array returned by a *Reuse call (use it before the next call). */
  var lastOutFrames = 0
    private set

  private fun scratch(frames: Int): FloatArray {
    val need = frames * channels
    if (outScratch.size < need) outScratch = FloatArray(need)
    return outScratch
  }

  private fun ensure(buffer: FloatArray, samples: Int): FloatArray =
    if (buffer.size < samples) FloatArray(maxOf(samples, buffer.size * 2)) else buffer

  /**
   * The blend as it was mixed: the outgoing and the next song (mono, [CHECK_RATE]) from the trigger
   * on, and the beat in ms. Taken once; null when no blend was recorded.
   */
  fun takeBlendCheck(): Triple<echo.music.iad1tya.playback.audio.MonoPcm, echo.music.iad1tya.playback.audio.MonoPcm, Double>? {
    if (checkLen < CHECK_RATE * 4) return null
    val r =
      Triple(
        echo.music.iad1tya.playback.audio.MonoPcm(checkOut.copyOf(checkLen), CHECK_RATE),
        echo.music.iad1tya.playback.audio.MonoPcm(checkIn.copyOf(checkLen), CHECK_RATE),
        checkBeatMs,
      )
    checkLen = 0
    checkOut = FloatArray(0)
    checkIn = FloatArray(0)
    return r
  }

  private fun recordCheck(a: FloatArray, aOff: Int, b: FloatArray, frames: Int) {
    val step = rate / CHECK_RATE
    if (step < 1) return
    if (checkOut.isEmpty()) {
      val cap = (blendFrames / step + 16).toInt().coerceAtMost(CHECK_RATE * 60)
      checkOut = FloatArray(cap)
      checkIn = FloatArray(cap)
      checkLen = 0
      checkAccN = 0
      checkAccOut = 0f
      checkAccIn = 0f
      checkBeatMs = (plan?.let { it.overlapMs * it.beatFraction.toDouble() } ?: 0.0)
    }
    for (i in 0 until frames) {
      var va = 0f
      var vb = 0f
      for (c in 0 until channels) {
        va += a[aOff + i * channels + c]
        vb += b.getOrElse(i * channels + c) { 0f }
      }
      checkAccOut += va
      checkAccIn += vb
      if (++checkAccN == step) {
        if (checkLen < checkOut.size) {
          checkOut[checkLen] = checkAccOut / (step * channels)
          checkIn[checkLen] = checkAccIn / (step * channels)
          checkLen++
        }
        checkAccN = 0
        checkAccOut = 0f
        checkAccIn = 0f
      }
    }
  }

  // A tape stop (Smart Crossmix's Tape Stop): from its start the outgoing song's frames are kept and
  // read back at [tapeRate] (1 plays, 0 has stopped), pitch and all, like a platter slowing down.
  // It reads behind the player, never ahead, so what it needs has always arrived.
  private var tapeRate = 1f
  private var tapeStartFrame = -1L
  private var tapePos = 0.0
  private var tapeHist = FloatArray(0)
  private var tapeHistFrames = 0

  private fun tapeBlock(src: FloatArray, off: Int, frames: Int, t: Long): FloatArray {
    if (tapeStartFrame < 0) {
      tapeStartFrame = t
      tapePos = 0.0
      tapeHistFrames = 0
    }
    val need = (tapeHistFrames + frames) * channels
    if (need > tapeHist.size) tapeHist = tapeHist.copyOf(maxOf(need, tapeHist.size * 2, rate * channels))
    System.arraycopy(src, off, tapeHist, tapeHistFrames * channels, frames * channels)
    tapeHistFrames += frames
    tapeBuf = ensure(tapeBuf, frames * channels)
    val out = tapeBuf
    for (i in 0 until frames) {
      val ip = tapePos.toInt()
      val fr = (tapePos - ip).toFloat()
      if (ip + 1 < tapeHistFrames) {
        for (c in 0 until channels) {
          val a = tapeHist[ip * channels + c]
          val b = tapeHist[(ip + 1) * channels + c]
          out[i * channels + c] = a + (b - a) * fr
        }
      } else {
        for (c in 0 until channels) out[i * channels + c] = 0f
      }
      tapePos += tapeRate
    }
    return out
  }

  /** The next song's frame by which its vocals are in: the handover waits for it. */
  private var revealUntil = Long.MIN_VALUE

  /** Whether this transition is mixed stem by stem. */
  val usesStems: Boolean
    get() = stemOut != null

  /**
   * While the outgoing song's loop plays the player must wait: its next samples are not taken
   * (the sink returns them unconsumed) and the output comes from [processHeld].
   */
  val holdingPlayer: Boolean
    get() = holding

  /** Player frames of the next song received after the switch, waiting to be matched. */
  private var playerBuffer = FloatArray(0)
  private var playerBufferStart = 0L
  private var playerBufferFrames = 0
  private var lastMatchScore = 0.0
  private var differentAudio = false
  /** Whether the player landing behind at the hand-over was already noted. */
  private var behindNoted = false
  private var firstPlayerQ = 0L
  private var matchOffset: Long? = null

  /**
   * @param incoming the next song from [AutomixPlanner.Plan.incomingStartMs].
   * @param outgoing the outgoing song from [outgoingFromMs] (before the handover).
   * @param handoverAfterMs how long into the blend the player moves to the next song.
   */
  fun arm(
    outgoingId: String,
    incomingId: String,
    plan: AutomixPlanner.Plan,
    incoming: PcmSource,
    outgoing: PcmSource?,
    outgoingFromMs: Long,
    handoverAfterMs: Long,
    easeMs: Long = 0L,
    earlyHandover: Boolean = false,
    /** Both songs' transition windows split into stems: the blend is mixed stem by stem. */
    stems: Pair<StemWindow, StemWindow>? = null,
    /** The outgoing song's last line, in ms of it (its vocals fade after it). */
    outLastLineMs: Long? = null,
  ) {
    this.earlyHandover = earlyHandover && outgoing != null
    easeFrames = if (plan.incomingSpeed == 1f) 0L else msToFrames(easeMs)
    fillFrames = if (plan.tailFill > 0f) msToFrames(plan.tailFillMs) else 0L
    reset()
    this.outgoingId = outgoingId
    this.incomingId = incomingId
    this.plan = plan
    curvePlan = AutomixPlanner.curvePlan(plan)
    triggerFrame = msToFrames(plan.triggerMs)
    blendFrames = msToFrames(plan.overlapMs).coerceAtLeast(1)
    handoverAtFrame = triggerFrame + msToFrames(handoverAfterMs).coerceIn(0L, blendFrames - 1)
    speed = plan.incomingSpeed.toDouble()
    val incStart = msToFrames(plan.incomingStartMs)
    val nextSong =
      plan.inLoop?.let { l ->
        LoopingSource(
          incoming,
          channels,
          incStart,
          (l.endMs * rate / 1000.0).roundToLong(),
          l.pieces.map { (it.lenMs * rate / 1000.0).roundToLong().toInt() to it.repeats },
        ).also { incLoop = it }
      } ?: incoming
    val bars = 0.25f / plan.beatFraction
    // The stem curves are those of the long blend; other styles mix as they are.
    val stemCurves =
      stems?.takeIf { plan.style == AutomixPlanner.Style.BEAT_MATCH && plan.outLoop == null }?.let {
        StemCurves(
          bars,
          plan.bassSwapAt * bars,
          outLastLineMs?.let { ms -> ((ms - plan.triggerMs).toFloat() / plan.overlapMs * bars).takeIf { b -> b > 0f } },
          plan.tailFill,
        )
      }
    stemBars = bars
    stemOut = if (stems != null && stemCurves != null) StemOutgoing(stems.first, stemCurves, rate, channels) else null
    val stemIn =
      if (stems != null && stemCurves != null && plan.inLoop == null) {
        StemMixSource(nextSong, stems.second, stemCurves, incStart, msToFrames(plan.overlapMs) * speed, rate, channels)
      } else null
    revealUntil = stemIn?.revealEnd ?: Long.MIN_VALUE
    loudness =
      if (stems != null && stemCurves != null && stemIn != null) {
        StemLoudness.plan(
          stems.first, stems.second, stemCurves, stemIn,
          triggerFrame, blendFrames, maxOf(fillFrames, easeFrames),
          incStart, speed,
        )
      } else null
    inc.start(stemIn ?: nextSong, incStart, speed)
    plan.outLoop?.let { l ->
      loopEndF = (l.endMs * rate / 1000.0).roundToLong()
      loopPieces = l.pieces.map { (it.lenMs * rate / 1000.0).roundToLong().toInt() to it.repeats }
      loopMaxLen = loopPieces.maxOf { it.first }
      loopExtra = loopPieces.sumOf { it.first.toLong() * it.second }
      loopRec = FloatArray(loopMaxLen * channels)
    }
    outSource = outgoing
    out.start(outgoing, msToFrames(outgoingFromMs), 1.0 / speed)
    stripA = ChannelStrip(rate, channels).apply { gain = 1f }
    if (plan.style == AutomixPlanner.Style.ECHO_OUT || plan.flavour == AutomixPlanner.Flavour.ECHO_FADE) {
      // Repeats every half beat of the outgoing song, each at 55 %.
      val beatFrames = (blendFrames * plan.beatFraction).toInt()
      stripA.setEchoDelay(beatFrames / 2, 0.55f)
    }
    stripB = ChannelStrip(rate, channels)
    state = State.WAITING
    tapeStartFrame = -1L
    tapeRate = 1f
    tapeHistFrames = 0
    // A new blend records its own check (one not taken from before is dropped).
    checkOut = FloatArray(0)
    checkIn = FloatArray(0)
    checkLen = 0
    note = "armed: mix at frame $triggerFrame, next from frame ${inc.startFrame}, speed ${plan.incomingSpeed}"
  }

  /** The transition rendered ahead, when it is played from a render (see [armRendered]). */
  private var rendered: RenderedMix? = null

  /** A render was limited ahead of time ([BlendRenderer.limit]): the output's soft clip stays off. */
  val limitedAhead: Boolean
    get() = rendered != null

  /**
   * Arms a transition rendered ahead ([BlendRenderer]): the output is the render from the sample
   * the player's outgoing song is matched to it, the audio thread only copies, and the player is
   * joined again on the next song after the blend. Both songs' beats were lined up and checked on
   * the render itself, the next song at its own tempo.
   */
  fun armRendered(outgoingId: String, incomingId: String, plan: AutomixPlanner.Plan, blend: RenderedBlend) {
    reset()
    this.outgoingId = outgoingId
    this.incomingId = incomingId
    this.plan = plan
    curvePlan = AutomixPlanner.curvePlan(plan)
    speed = 1.0
    triggerFrame = blend.outStartFrame + blend.triggerIndex
    blendFrames = (blend.blendEndIndex - blend.triggerIndex).toLong().coerceAtLeast(1)
    bothAudibleFrames = blend.bothAudibleFrames
    val co = blend.checkOut
    val ci = blend.checkIn
    if (co != null && ci != null && co.sampleRate == CHECK_RATE) {
      checkOut = co.samples
      checkIn = ci.samples
      checkLen = minOf(co.samples.size, ci.samples.size)
      checkBeatMs = blend.beatMs
    } else {
      checkOut = FloatArray(0)
      checkIn = FloatArray(0)
      checkLen = 0
    }
    rendered = RenderedMix(blend, channels)
    state = State.WAITING
    note = "armed (rendered): ${blend.report}"
  }

  private fun syncRendered(r: RenderedMix) {
    state = r.state
    if (r.note.isNotEmpty()) note = r.note
  }

  fun reset() {
    rendered = null
    state = State.IDLE
    plan = null
    curvePlan = null
    outgoingId = null
    incomingId = null
    inc.clear()
    out.clear()
    outSource = null
    outMatch = null
    outMatchGaveUp = false
    easedFrames = 0L
    bothAudibleFrames = 0L
    playerA.clear()
    playerBufferFrames = 0
    matchOffset = null
    differentAudio = false
    behindNoted = false
    loopEndF = Long.MAX_VALUE
    loopPieces = emptyList()
    loopMaxLen = 0
    loopExtra = 0L
    loopRecFrom = Long.MAX_VALUE
    loopDone = false
    holding = false
    heldFrames = 0
    loopPiece = 0
    loopRepeat = 0
    loopIn = 0
    loopPlayed = 0L
    incLoop = null
    stemOut = null
    loudness = null
    revealUntil = Long.MIN_VALUE
  }

  val isActive: Boolean
    get() = state != State.IDLE && state != State.DONE

  /**
   * Time to move the player to the next song: a few bars into the blend, once our own decode of
   * the outgoing song is ready and matched to the player's (it carries the outgoing tail from
   * then on). Without it the player stays on the outgoing song to the end of the blend: the screen
   * changes later, but the blend is heard whole.
   */
  val handoverDue: Boolean
    get() {
      if (rendered != null) return state == State.READY
      if (!earlyHandover) return state == State.READY
      if (state == State.READY) return true
      if (state != State.BLENDING || nextA < handoverAtFrame) return false
      if (progressAt(nextA.toDouble()) >= 1f) return true
      if (outMatch == null && !outMatchGaveUp) {
        outMatch = out.matchOffset(playerA, nextA, channels)
        if (outMatch == null && progressAt(nextA.toDouble()) > 0.5f) {
          outMatchGaveUp = true
          note += "; outgoing decode not ready or not matching: the player stays on it to the end of the blend"
        }
      }
      return outMatch != null
    }

  private var outMatch: Pair<Long, Double>? = null
  private var outMatchGaveUp = false

  /** Output frames in which both songs were heard (each above -20 dB), for the log. */
  var bothAudibleFrames = 0L
    private set

  val bothAudibleMs: Long
    get() = bothAudibleFrames * 1000 / rate

  /** The next song's frame our next output sample is of (exact once it plays raw). */
  val incomingPositionFrame: Long?
    get() =
      if (rendered != null) rendered?.incomingFrame
      else when (state) {
        State.BLENDING, State.EASING -> incSong(inc.nominalPosition().toLong())
        State.READY, State.SWITCHING -> incSong(inc.exactPosition())
        else -> null
      }

  /** The next song's own frame for a frame of its (maybe looped) timeline here. */
  private fun incSong(v: Long): Long = incLoop?.toSongFrame(v) ?: v

  /** A frame of the next song as the player plays it, on its timeline here. */
  private fun incVirtual(songFrame: Long): Long =
    incLoop?.let { if (songFrame >= it.loopEndFrame) songFrame + it.extraFrames else songFrame } ?: songFrame

  /** Where the player should be sent: the next song's frame now (null before the blend). */
  val handoverFrame: Long?
    get() =
      if (rendered != null) rendered?.incomingFrame
      else when (state) {
        State.BLENDING -> incSong(inc.nominalPosition().toLong())
        State.READY -> incSong(inc.exactPosition())
        else -> null
      }

  /** How far the blend is (0..1), for the screen to show the next song from halfway. */
  val blendProgress: Float
    get() =
      rendered?.progress ?: when (state) {
        State.WAITING -> 0f
        State.BLENDING -> progressAt(nextA.toDouble())
        State.IDLE -> 0f
        else -> 1f
      }

  /** The blend's stretch of the next song: the player's speed from the switch on. */
  val incomingSpeed: Double
    get() = speed

  /**
   * The outgoing song's [frames] interleaved frames from [block], the first at [songFrame] of it.
   * Returns as many frames, mixed. Before the trigger they come back unchanged. After the switch
   * the player may still hand over a few of them: they stand for frames of our own decode.
   */
  fun processOutgoing(block: FloatArray, frames: Int, songFrame: Long): FloatArray {
    val out = processOutgoingReuse(block, frames, songFrame)
    val n = lastOutFrames
    return if (out === block && n == frames) block else out.copyOf(n * channels)
  }

  /** As [processOutgoing], returning a reused buffer with the valid frames in [lastOutFrames]. */
  fun processOutgoingReuse(block: FloatArray, frames: Int, songFrame: Long): FloatArray {
    rendered?.let { r ->
      val out = scratch(frames)
      r.processOutgoingInto(block, frames, songFrame, out)
      lastOutFrames = frames
      syncRendered(r)
      return out
    }
    val p = plan
    if (p == null) {
      lastOutFrames = frames
      return block
    }
    if (state == State.SWITCHING || state == State.MIXING) return fillReuse(frames)
    if (state == State.DONE || state == State.IDLE) {
      lastOutFrames = frames
      return block
    }
    if (holding) {
      // Given while held (should not be): it plays after the loop, with the rest held.
      appendHeld(block, 0, frames)
      lastOutFrames = 0
      return outScratch
    }
    playerA.add(block, frames, songFrame, channels)
    if (loopPieces.isNotEmpty() && !loopDone) {
      if (loopRecFrom == Long.MAX_VALUE) loopRecFrom = songFrame
      if (loopRecFrom > loopEndF - loopMaxLen || songFrame > loopEndF) {
        // Armed too late to record the loop: the blend goes on without it.
        note += "; the outgoing loop could not be recorded, skipped"
        loopPieces = emptyList()
        loopEndF = Long.MAX_VALUE
      } else {
        record(block, frames, songFrame)
        if (songFrame + frames > loopEndF) {
          // The loop end is in this block: mixed up to it, the rest held until the loop has played.
          val k = (loopEndF - songFrame).toInt()
          val dest = scratch(maxOf(frames, k))
          mixOutgoingInto(p, block, 0, k, songFrame, dest, 0)
          heldFrames = 0
          appendHeld(block, k, frames - k)
          holding = true
          note += "; outgoing loop from frame $loopEndF"
          lastOutFrames = k
          return dest
        }
      }
    }
    val v = if (loopDone && songFrame >= loopEndF) songFrame + loopExtra else songFrame
    val dest = scratch(frames)
    mixOutgoingInto(p, block, 0, frames, v, dest, 0)
    lastOutFrames = frames
    return dest
  }

  /**
   * The outgoing loop while the player is held: [frames] frames of it, mixed. At its end the held
   * frames follow and [holdingPlayer] goes false.
   */
  fun processHeld(frames: Int): FloatArray {
    val out = processHeldReuse(frames)
    return out.copyOf(lastOutFrames * channels)
  }

  /** As [processHeld], returning a reused buffer with the valid frames in [lastOutFrames]. */
  fun processHeldReuse(frames: Int): FloatArray {
    val p = plan
    if (p == null || !holding) {
      lastOutFrames = 0
      return outScratch
    }
    heldSrcBuf = ensure(heldSrcBuf, frames * channels)
    val src = heldSrcBuf
    var n = 0
    while (n < frames && loopPiece < loopPieces.size) {
      val (len, repeats) = loopPieces[loopPiece]
      val from = loopMaxLen - len
      val seam = minOf(LoopingSource.SEAM_FRAMES, heldFrames, len / 4)
      val k = loopIn
      for (c in 0 until channels) {
        var v = loopRec[(from + k) * channels + c]
        if (k < seam) {
          // Into each repeat from where the song would have gone on: no seam.
          val w = (k + 1).toFloat() / (seam + 1)
          v = held[k * channels + c] * (1 - w) + v * w
        }
        src[n * channels + c] = v
      }
      n++
      if (++loopIn >= len) {
        loopIn = 0
        if (++loopRepeat >= repeats) {
          loopRepeat = 0
          loopPiece++
        }
      }
    }
    val dest = scratch(frames + heldFrames)
    mixOutgoingInto(p, src, 0, n, loopEndF + loopPlayed, dest, 0)
    loopPlayed += n
    if (loopPiece < loopPieces.size) {
      lastOutFrames = n
      return dest
    }
    holding = false
    loopDone = true
    note += "; outgoing loop played (${loopPlayed * 1000 / rate} ms)"
    val rest = heldFrames
    mixOutgoingInto(p, held, 0, rest, loopEndF + loopExtra, dest, n * channels)
    heldFrames = 0
    lastOutFrames = n + rest
    return dest
  }

  private fun record(block: FloatArray, frames: Int, songFrame: Long) {
    val recStart = loopEndF - loopMaxLen
    val from = maxOf(songFrame, recStart)
    val to = minOf(songFrame + frames, loopEndF)
    if (to <= from) return
    System.arraycopy(
      block,
      ((from - songFrame) * channels).toInt(),
      loopRec,
      ((from - recStart) * channels).toInt(),
      ((to - from) * channels).toInt(),
    )
  }

  private fun appendHeld(x: FloatArray, from: Int, frames: Int) {
    if (frames <= 0) return
    val need = (heldFrames + frames) * channels
    if (need > held.size) held = held.copyOf(maxOf(need, held.size * 2))
    System.arraycopy(x, from * channels, held, heldFrames * channels, frames * channels)
    heldFrames += frames
  }

  /**
   * [frames] frames of the outgoing song from [src] at [srcFrame], the first one at [vStart] of the
   * transition's timeline (the song's, later by the loop once it has played), mixed.
   */
  private fun mixOutgoing(p: AutomixPlanner.Plan, src: FloatArray, srcFrame: Int, frames: Int, vStart: Long): FloatArray {
    val result = FloatArray(frames * channels)
    mixOutgoingInto(p, src, srcFrame, frames, vStart, result, 0)
    return result
  }

  /** As [mixOutgoing], writing into [dest] at [destOff] (samples), no allocation. */
  private fun mixOutgoingInto(
    p: AutomixPlanner.Plan,
    src: FloatArray,
    srcFrame: Int,
    frames: Int,
    vStart: Long,
    dest: FloatArray,
    destOff: Int,
  ) {
    nextA = vStart + frames
    java.util.Arrays.fill(dest, destOff, destOff + frames * channels, 0f)
    subB = ensure(subB, SUB_BLOCK * channels)
    var f = 0
    while (f < frames) {
      val t = vStart + f
      val n = minOf(SUB_BLOCK, frames - f).let { if (t < triggerFrame) minOf(it, (triggerFrame - t).toInt()) else it }
      val o = (srcFrame + f) * channels
      val d = destOff + f * channels
      if (t < triggerFrame) {
        stripA.gain = 1f
        stripA.processAdd(src, o, dest, d, n)
      } else {
        if (state == State.WAITING) {
          state = State.BLENDING
          note = "blend started at frame $t"
        }
        if (state == State.BLENDING && progressAt(t.toDouble()) >= 1f && !earlyHandover) {
          state = if (easeFrames > 0 || fillFrames > 0) State.EASING else State.READY
          if (state == State.READY) inc.goRaw()
        }
        var fillGain = -1f
        if (state == State.EASING) {
          // The next song settles: its stretch eases back to its own tempo inside this mixer, the
          // outgoing song's floor fades under it.
          val u = if (easeFrames > 0) (easedFrames.toDouble() / easeFrames).coerceIn(0.0, 1.0) else 1.0
          val sm = u * u * (3 - 2 * u)
          if (easeFrames > 0) inc.setSpeed(speed + (1.0 - speed) * sm)
          if (fillFrames > 0) {
            val w = (easedFrames.toDouble() / fillFrames).coerceIn(0.0, 1.0)
            fillGain = (p.tailFill * (1 - w * w * (3 - 2 * w))).toFloat()
          }
          easedFrames += n
          // Never longer than the settling plus 2 s: the outgoing song (the player) must not run out.
          val revealed = inc.exactPosition() >= revealUntil || easedFrames >= maxOf(easeFrames, fillFrames) + 2 * rate
          if (u >= 1.0 && easedFrames >= fillFrames && revealed) {
            inc.goRaw()
            state = State.READY
            note += if (easeFrames > 0) "; eased to its own tempo" else "; the outgoing floor faded"
          }
        }
        applyMix(p, progressAt(t.toDouble()))
        val so = stemOut
        if (so != null) {
          // Stem by stem: the gains and filters are in the stems' mix, the strips only level.
          val bar = ((t - triggerFrame).toDouble() / blendFrames * stemBars).toFloat()
          val fillLeft = if (fillFrames > 0) (1f - (easedFrames.toFloat() / fillFrames).coerceIn(0f, 1f)).let { it * it * (3 - 2 * it) } else 0f
          stemReplBuf = ensure(stemReplBuf, SUB_BLOCK * channels)
          val repl = stemReplBuf
          System.arraycopy(src, o, repl, 0, n * channels)
          // Past its window the outgoing song is over: nothing of the player's audio comes back.
          so.block(t, n, bar, fillLeft, repl, 0)
          stemStrips(t - triggerFrame)
          if (stripA.gain > AUDIBLE && stripB.gain > AUDIBLE) bothAudibleFrames += n
          stripA.processAdd(repl, 0, dest, d, n)
          inc.takeInto(n, channels, subB, 0)
          stripB.processAdd(subB, 0, dest, d, n)
          f += n
          continue
        }
        if (fillGain >= 0f) {
          stripA.gain = fillGain
          stripA.bassCut = 1f
          stripA.midCut = 0f
          stripA.lowPass = 0f
        }
        if (stripA.gain > AUDIBLE && stripB.gain > AUDIBLE) bothAudibleFrames += n
        inc.takeInto(n, channels, subB, 0)
        // A tape stop plays the outgoing song slowed down, from what it gave since the stop began.
        val tape = tapeRate < 1f || tapeStartFrame >= 0
        val aSrc = if (tape) tapeBlock(src, o, n, t) else src
        val aOff = if (tape) 0 else o
        // Before the strips: they may filter in place.
        if (state == State.BLENDING) recordCheck(aSrc, aOff, subB, n)
        stripA.processAdd(aSrc, aOff, dest, d, n)
        stripB.processAdd(subB, 0, dest, d, n)
      }
      f += n
    }
  }

  /**
   * The player was moved to the next song (its speed set to [incomingSpeed]): what comes out from
   * now on is the outgoing tail from our decode, pre-stretched to keep its tempo, and the next song
   * raw. Called once, at the exact point the output's speed changes (or the flush, at speed 1).
   */
  fun switchToNext() {
    rendered?.let { r ->
      r.switchToNext()
      syncRendered(r)
      return
    }
    if (state != State.BLENDING && state != State.WAITING && state != State.READY) return
    if (state == State.WAITING) {
      note = "switched before the blend"
    }
    // Our decode of the outgoing song, matched to the player's last samples of it (at the end of
    // the blend it is no longer needed).
    val d = if (progressAt(nextA.toDouble()) >= 1f) null else out.matchOffset(playerA, nextA, channels)
    if (d == null && progressAt(nextA.toDouble()) >= 1f) {
      out.disable()
    } else if (d == null) {
      note += "; outgoing decode not matched, its tail fades out"
      out.disable()
    } else {
      out.seekRaw(nextA + d.first, channels)
      note += "; outgoing tail matched at offset ${d.first} (score ${"%.3f".format(d.second)})"
    }
    outPosition = nextA.toDouble()
    inc.goRaw()
    state = State.SWITCHING
  }

  /** Mixed output when the player gives nothing of the next song yet (its seek, a gap). */
  fun fill(frames: Int): FloatArray {
    val out = fillReuse(frames)
    return out.copyOf(lastOutFrames * channels)
  }

  /** As [fill], returning a reused buffer with the valid frames in [lastOutFrames]. */
  fun fillReuse(frames: Int): FloatArray {
    rendered?.let { r ->
      val out = scratch(frames)
      r.fillInto(frames, out)
      lastOutFrames = frames
      syncRendered(r)
      return out
    }
    if (state != State.SWITCHING && state != State.MIXING) {
      val out = scratch(frames)
      java.util.Arrays.fill(out, 0, frames * channels, 0f)
      lastOutFrames = frames
      return out
    }
    nextBuf = ensure(nextBuf, frames * channels)
    inc.takeInto(frames, channels, nextBuf, 0)
    val out = scratch(frames)
    mixAfterSwitchInto(nextBuf, frames, out, 0)
    lastOutFrames = frames
    return out
  }

  /**
   * The player's own audio of the next song, the first frame at [songFrame], after the switch.
   * Returns what to output: the outgoing tail over our next song until the player's matches, then
   * over the player's. The frame count can differ from [frames]: fewer (even none) while a player
   * that landed behind catches up, more when the player's audio is joined after ours.
   */
  fun processIncoming(block: FloatArray, frames: Int, songFrame: Long, starving: Boolean = true): FloatArray {
    val out = processIncomingReuse(block, frames, songFrame, starving)
    val n = lastOutFrames
    return if (out === block && n == frames) block else out.copyOf(n * channels)
  }

  /** As [processIncoming], returning a reused buffer with the valid frames in [lastOutFrames]. */
  fun processIncomingReuse(block: FloatArray, frames: Int, songFrame: Long, starving: Boolean = true): FloatArray {
    rendered?.let { r ->
      val out = r.processIncomingReuse(block, frames, songFrame, starving)
      lastOutFrames = r.lastFrames
      syncRendered(r)
      return out
    }
    when (state) {
      State.MIXING -> {
        val dest = scratch(frames)
        mixAfterSwitchInto(block, frames, dest, 0)
        lastOutFrames = frames
        return dest
      }
      State.SWITCHING -> Unit
      else -> {
        lastOutFrames = frames
        return block
      }
    }
    appendPlayer(block, frames, incVirtual(songFrame))
    if (matchOffset == null) {
      if (playerBufferFrames < MATCH_FRAMES + MATCH_RANGE) return fillReuse(frames)
      inc.readAheadTo(playerBufferStart + MATCH_FRAMES + MATCH_RANGE + 1, channels)
      val m = inc.findOffset(playerBuffer, playerBufferStart, channels)
      matchOffset = m.first
      lastMatchScore = m.second
      note += "; player matched at offset ${m.first} frames (score ${"%.3f".format(m.second)})"
      if (lastMatchScore < MIN_MATCH_SCORE) {
        differentAudio = true
        note += ": the player plays different audio, crossfaded over to it"
      }
    }
    if (differentAudio && playerBufferFrames < WEAK_FADE_FRAMES) return fillReuse(frames)
    val offset = matchOffset!!
    val q = inc.exactPosition()
    val wantPlayer = if (differentAudio) playerBufferStart + (q - firstPlayerQ) else q - offset
    // The next song's raw frames to output now: ours until the player's, then the player's.
    rawBuf = ensure(rawBuf, (playerBufferFrames + frames) * channels)
    val raw = rawBuf
    var produced = 0
    if (wantPlayer < playerBufferStart) {
      val gap = (playerBufferStart - wantPlayer).toInt().coerceAtMost(frames)
      inc.takeInto(gap, channels, raw, 0)
      produced = gap
      if (gap == frames) {
        val dest = scratch(produced)
        mixAfterSwitchInto(raw, produced, dest, 0)
        lastOutFrames = produced
        return dest
      }
    } else {
      val behind = wantPlayer - playerBufferStart
      if (behind > playerBufferFrames - rate / 100) {
        // The player landed behind: not enough of its audio has arrived yet to skip what it
        // missed, so nothing is written for this block until it has caught up (a short hole).
        // Playing our own decode here instead would move the engine further ahead of the player
        // at the same rate as the player's buffer grows, so the two could never line up again.
        // The hand-over lead is what keeps this case rare (it is measured on the phone, where a
        // fixed one left the blend short of audio right as the real track took over).
        if (!behindNoted) {
          behindNoted = true
          note += "; the player landed ${behind - playerBufferFrames} frames behind, waiting for it"
        }
        lastOutFrames = 0
        return outScratch
      }
      dropPlayer(behind.toInt())
    }
    val fade = (if (differentAudio) WEAK_FADE_FRAMES else rate / 200).coerceAtMost(playerBufferFrames)
    nextBuf = ensure(nextBuf, maxOf(fade, 1) * channels)
    val ours = nextBuf
    inc.takeInto(fade, channels, ours, 0)
    for (i in 0 until fade) {
      val t = (i + 1).toFloat() / (fade + 1)
      val wIn = if (differentAudio) kotlin.math.sin(t * Math.PI / 2).toFloat() else t
      val wOut = if (differentAudio) kotlin.math.cos(t * Math.PI / 2).toFloat() else 1 - t
      for (c in 0 until channels) {
        val k = i * channels + c
        raw[(produced + i) * channels + c] = ours[k] * wOut + playerBuffer[k] * wIn
      }
    }
    val rest = playerBufferFrames - fade
    System.arraycopy(playerBuffer, fade * channels, raw, (produced + fade) * channels, rest * channels)
    produced += fade + rest
    playerBufferFrames = 0
    state = State.MIXING
    note += "; joined the player"
    val dest = scratch(produced)
    mixAfterSwitchInto(raw, produced, dest, 0)
    lastOutFrames = produced
    return dest
  }

  // ---------------------------------------------------------------------------------------------

  private fun progressAt(outgoingFrame: Double): Float =
    ((outgoingFrame - triggerFrame) / blendFrames).coerceIn(0.0, 1.0).toFloat()

  /**
   * Each song plays at its own loudness level: the output's normalization follows the song the
   * player is on, so before the switch the next song is brought to its level relative to the
   * outgoing one's, and after it the outgoing tail relative to the next one's. No jump at either
   * end of the blend.
   */
  fun setLevels(nextBeforeSwitch: Float, outgoingAfterSwitch: Float) {
    nextLevel = nextBeforeSwitch
    outgoingLevel = outgoingAfterSwitch
  }

  private var nextLevel = 1f
  private var outgoingLevel = 1f

  private val switched: Boolean
    get() = state == State.SWITCHING || state == State.MIXING || state == State.DONE

  private fun applyMix(p: AutomixPlanner.Plan, progress: Float) {
    val mix = AutomixPlanner.mixAt(curvePlan ?: p, progress, mixScratch)
    stripA.gain = (if (progress >= 1f) 0f else mix.outGain) * (if (switched) outgoingLevel else 1f)
    stripA.bassCut = mix.outBassCut
    stripA.midCut = mix.outMidCut
    stripA.highCut = mix.outHighCut
    stripA.highPass = mix.outHighPass
    stripA.lowPass = mix.outLowPass
    stripA.echo = mix.outEcho
    tapeRate = mix.outTapeRate
    stripB.gain = mix.inGain * (if (switched) 1f else nextLevel)
    stripB.bassCut = mix.inBassCut
    stripB.midCut = mix.inMidCut
    stripB.highCut = mix.inHighCut
    stripB.highPass = mix.inHighPass
    stripB.lowPass = 0f
  }

  /** With stems the strips only carry each song's level (and no EQ or filters). */
  private fun stemStrips(sinceTrigger: Long) {
    val corr = loudness?.let { l -> l.getOrElse((sinceTrigger / StemLoudness.STEP).toInt()) { 1f } } ?: 1f
    stripA.gain = (if (switched) outgoingLevel else 1f) * corr
    stripB.gain = (if (switched) 1f else nextLevel) * corr
    stripA.bassCut = 0f
    stripA.midCut = 0f
    stripA.highCut = 0f
    stripA.highPass = 0f
    stripA.lowPass = 0f
    stripA.echo = 0f
    stripB.bassCut = 0f
    stripB.midCut = 0f
    stripB.highCut = 0f
    stripB.highPass = 0f
    stripB.lowPass = 0f
    stripB.echo = 0f
  }

  /** [nextSong] (raw, [frames]) through its strip, with the outgoing tail over it. */
  private fun mixAfterSwitch(nextSong: FloatArray, frames: Int): FloatArray {
    val result = FloatArray(frames * channels)
    mixAfterSwitchInto(nextSong, frames, result, 0)
    return result
  }

  /** As [mixAfterSwitch], writing into [dest] at [destOff] (samples), no allocation. */
  private fun mixAfterSwitchInto(nextSong: FloatArray, frames: Int, dest: FloatArray, destOff: Int) {
    val p = plan
    if (p == null) {
      System.arraycopy(nextSong, 0, dest, destOff, frames * channels)
      return
    }
    java.util.Arrays.fill(dest, destOff, destOff + frames * channels, 0f)
    subA = ensure(subA, SUB_BLOCK * channels)
    var f = 0
    var tailDone = false
    while (f < frames) {
      val n = minOf(SUB_BLOCK, frames - f)
      val progress = progressAt(outPosition)
      applyMix(p, progress)
      stripB.processAdd(nextSong, f * channels, dest, destOff + f * channels, n)
      if (progress < 1f && out.enabled) {
        if (stripA.gain > AUDIBLE && stripB.gain > AUDIBLE) bothAudibleFrames += n
        out.takeInto(n, channels, subA, 0)
        stripA.processAdd(subA, 0, dest, destOff + f * channels, n)
      } else if (progress >= 1f) {
        tailDone = true
      }
      outPosition += n / speed
      f += n
    }
    if ((tailDone || !out.enabled && progressAt(outPosition) >= 1f) && state == State.MIXING) {
      state = State.DONE
      out.clear()
      note += "; blend over"
    }
  }

  private fun appendPlayer(x: FloatArray, frames: Int, songFrame: Long) {
    if (playerBufferFrames == 0) {
      playerBufferStart = songFrame
      firstPlayerQ = inc.exactPosition()
    }
    val need = (playerBufferFrames + frames) * channels
    if (need > playerBuffer.size) playerBuffer = playerBuffer.copyOf(maxOf(need, playerBuffer.size * 2))
    System.arraycopy(x, 0, playerBuffer, playerBufferFrames * channels, frames * channels)
    playerBufferFrames += frames
  }

  private fun dropPlayer(n: Int) {
    val d = n.coerceIn(0, playerBufferFrames)
    System.arraycopy(playerBuffer, d * channels, playerBuffer, 0, (playerBufferFrames - d) * channels)
    playerBufferFrames -= d
    playerBufferStart += d
  }

  private fun msToFrames(ms: Long): Long = (ms * rate / 1000.0).roundToLong()

  /** The last frames the player gave of a song, with the song frame of the first one. */
  private inner class Ring {
    var data = FloatArray(0)
    var start = 0L
    var frames = 0

    fun add(x: FloatArray, n: Int, songFrame: Long, ch: Int) {
      if (frames == 0 || kotlin.math.abs(songFrame - (start + frames)) > 2) {
        frames = 0
        start = songFrame
      }
      val need = (frames + n) * ch
      if (need > data.size) data = data.copyOf(maxOf(need, data.size * 2))
      System.arraycopy(x, 0, data, frames * ch, n * ch)
      frames += n
      val max = RING_FRAMES
      if (frames > max) {
        val drop = frames - max
        System.arraycopy(data, drop * ch, data, 0, max * ch)
        frames = max
        start += drop
      }
    }

    fun clear() {
      frames = 0
    }
  }

  /**
   * One song's decode through a time stretcher: raw frames from [PcmSource] (kept a few seconds
   * for matching), stretched at [speed] (input frames per output frame) or raw.
   */
  private inner class Stream {
    var source: PcmSource? = null
    var startFrame = 0L
    var enabled = false
    private var stretcher: TimeStretcher? = null
    private var history = FloatArray(0)
    private var historyStart = 0L
    private var historyFrames = 0
    private var nextRawFrame = 0L
    /** Raw frames read but not yet given to the stretcher (from [feedFrom] on). */
    private var feedFrom = 0L
    private var pending = FloatArray(0)
    private var pendingFrames = 0
    private var chunk = FloatArray(0)
    private var underrun = false

    fun start(src: PcmSource?, from: Long, speed: Double) {
      clear()
      source = src
      startFrame = from
      historyStart = from
      nextRawFrame = from
      feedFrom = from
      enabled = src != null
      stretcher = TimeStretcher(channels, rate, from).also { it.speed = speed }
    }

    fun clear() {
      source = null
      enabled = false
      stretcher = null
      historyFrames = 0
      pendingFrames = 0
      underrun = false
    }

    fun disable() {
      enabled = false
    }

    fun nominalPosition(): Double {
      val s = stretcher ?: return 0.0
      return s.nominalInputPosition - pendingFrames * s.speed
    }

    fun exactPosition(): Long = (stretcher?.exactInputPosition ?: 0L) - pendingFrames

    fun setSpeed(v: Double) {
      stretcher?.speed = v
    }

    /** From now on raw (speed 1, sample exact). */
    fun goRaw() {
      stretcher?.let {
        it.speed = 1.0
        it.exact = true
      }
    }

    /** Starts the stretched output over at raw frame [frame], dropping what was produced. */
    fun seekRaw(frame: Long, ch: Int) {
      readAheadTo(frame + rate, ch)
      val s = TimeStretcher(channels, rate, frame).also { it.speed = stretcher?.speed ?: 1.0 }
      stretcher = s
      pendingFrames = 0
      feedFrom = frame
    }

    fun take(frames: Int, ch: Int): FloatArray {
      val result = FloatArray(frames * ch)
      takeInto(frames, ch, result, 0)
      return result
    }

    /** As [take], writing into [dest] at [destOff] (samples), no allocation. */
    fun takeInto(frames: Int, ch: Int, dest: FloatArray, destOff: Int) {
      java.util.Arrays.fill(dest, destOff, destOff + frames * ch, 0f)
      val s = stretcher
      if (!enabled || s == null) return
      while (pendingFrames < frames) {
        // Feed the stretcher from the history first (read ahead), then fresh from the source.
        var fed = false
        if (feedFrom < historyStart + historyFrames) {
          val from = maxOf(feedFrom, historyStart)
          val n = minOf(PULL_FRAMES.toLong(), historyStart + historyFrames - from).toInt()
          val o = ((from - historyStart) * ch).toInt()
          val stretched = s.processReuse(history, o, n)
          feedFrom = from + n
          appendPending(stretched, s.lastFrames, ch)
          fed = true
        } else if (readMore(ch) > 0) {
          continue
        }
        if (!fed) break
      }
      val n = minOf(frames, pendingFrames)
      System.arraycopy(pending, 0, dest, destOff, n * ch)
      System.arraycopy(pending, n * ch, pending, 0, (pendingFrames - n) * ch)
      pendingFrames -= n
      if (n < frames && !underrun) {
        underrun = true
        note += "; a song was not decoded in time (underrun)"
      }
    }

    fun readAheadTo(until: Long, ch: Int) {
      while (nextRawFrame <= until) if (readMore(ch) <= 0) break
    }

    private fun readMore(ch: Int): Int {
      val src = source ?: return 0
      if (chunk.size < PULL_FRAMES * ch) chunk = FloatArray(PULL_FRAMES * ch)
      val got = src.read(chunk, PULL_FRAMES)
      if (got <= 0) return 0
      val need = (historyFrames + got) * ch
      if (need > history.size) history = history.copyOf(maxOf(need, history.size * 2))
      System.arraycopy(chunk, 0, history, historyFrames * ch, got * ch)
      historyFrames += got
      nextRawFrame += got
      // Keep a few seconds behind what was fed.
      val keepFrom = minOf(feedFrom, nextRawFrame) - HISTORY_FRAMES
      val drop = (keepFrom - historyStart).toInt().coerceIn(0, historyFrames)
      if (drop > 0) {
        System.arraycopy(history, drop * ch, history, 0, (historyFrames - drop) * ch)
        historyFrames -= drop
        historyStart += drop
      }
      return got
    }

    private fun appendPending(x: FloatArray, frames: Int, ch: Int) {
      val need = (pendingFrames + frames) * ch
      if (need > pending.size) pending = pending.copyOf(maxOf(need, pending.size * 2))
      System.arraycopy(x, 0, pending, pendingFrames * ch, frames * ch)
      pendingFrames += frames
    }

    /**
     * Offset between another decode of this song ([other], its first frame at song frame [otherStart])
     * and ours: other's frame f sounds like our raw frame f + offset. With the match score.
     */
    fun findOffset(other: FloatArray, otherStart: Long, ch: Int): Pair<Long, Double> {
      var best = 0L
      var bestScore = Double.NEGATIVE_INFINITY
      for (d in -MATCH_RANGE..MATCH_RANGE) {
        val ourStart = otherStart + d - historyStart
        if (ourStart < 0 || ourStart + MATCH_FRAMES > historyFrames) continue
        var dot = 0.0
        var e1 = 1e-12
        var e2 = 1e-12
        for (i in 0 until MATCH_FRAMES step 2) {
          var a = 0f
          var b = 0f
          for (c in 0 until ch) {
            a += other[i * ch + c]
            b += history[((ourStart + i) * ch + c).toInt()]
          }
          dot += a * b
          e1 += a * a
          e2 += b * b
        }
        val score = dot / sqrt(e1 * e2)
        if (score > bestScore) {
          bestScore = score
          best = d.toLong()
        }
      }
      return best to bestScore
    }

    /** The match of the player's last samples ([ring], up to frame [end]) with our decode. */
    private val matchSlice = FloatArray(MATCH_FRAMES * channels)

    fun matchOffset(ring: Ring, end: Long, ch: Int): Pair<Long, Double>? {
      if (!enabled || ring.frames < MATCH_FRAMES) return null
      readAheadTo(end + MATCH_RANGE + 1, ch)
      val from = end - MATCH_FRAMES
      val o = ((from - ring.start) * ch).toInt()
      if (o < 0) return null
      System.arraycopy(ring.data, o, matchSlice, 0, MATCH_FRAMES * ch)
      val m = findOffset(matchSlice, from, ch)
      return if (m.second >= MIN_MATCH_SCORE) m else null
    }
  }

  companion object {
    private const val SUB_BLOCK = 64
    /** The blend check's rate (see [takeBlendCheck]): enough for the kicks and for Beat This!. */
    const val CHECK_RATE = 16_000
    private const val PULL_FRAMES = 2048
    private const val HISTORY_FRAMES = 6 * 48_000L
    private const val RING_FRAMES = 8192
    /** Frames compared, and how far either way (~25 ms at 48 kHz). */
    const val MATCH_FRAMES = 2048
    const val MATCH_RANGE = 1200
    /**
     * Below this two decodes are not the same samples (the same decode scores about 1, two
     * decoders of one file over 0.95): not spliced, crossfaded.
     */
    const val MIN_MATCH_SCORE = 0.8
    private const val WEAK_FADE_FRAMES = 14_400
    /** A gain above this (-20 dB) counts as heard. */
    private const val AUDIBLE = 0.1f
  }
}
