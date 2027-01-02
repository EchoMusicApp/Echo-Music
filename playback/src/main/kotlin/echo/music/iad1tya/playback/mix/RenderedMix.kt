package echo.music.iad1tya.playback.mix

import kotlin.math.sqrt

/**
 * Plays a [RenderedBlend]: the audio thread only copies samples out of it.
 *
 * - Before the blend the player's outgoing song passes through, until it is matched (by
 *   correlation, whatever its labels) to the render's untouched part; from that sample on, the
 *   output is the render, one frame per frame the player hands over (its clock), with a 10 ms
 *   crossfade at the join.
 * - After the blend ([MixEngine.State.READY]) the player is moved to the next song; its audio is
 *   matched to the render's unmixed next song and joined on the same sample over 30 ms, once its
 *   decoder has settled: the first frames after a seek are not yet the song's (Opus and AAC need
 *   some packets), and joined on them the volume went up and down at the end of the mix.
 */
internal class RenderedMix(val blend: RenderedBlend, private val channels: Int) {
  var state = MixEngine.State.WAITING
    private set
  var note = ""
    private set

  /** The next buffer frame to output. */
  private var pos = 0
  private var joined = false
  /** Buffer frame = player frame + [outDelta], once matched. */
  private var outDelta: Long? = null
  private var outTries = 0
  private var weakOut = false

  // The player's last outgoing frames, for the first match.
  private var ring = FloatArray(MATCH_FRAMES * 2 * channels)
  private var ringStart = 0L
  private var ringFrames = 0

  // The player's next-song frames after the switch, until joined.
  private var queue = FloatArray(0)
  private var queueStart = 0L
  private var queueFrames = 0
  /** Next-song frame (as decoded) = player frame + [incDelta], once matched. */
  private var incDelta: Long? = null
  private var weakIn = false

  val position: Int
    get() = pos

  val progress: Float
    get() =
      when (state) {
        MixEngine.State.WAITING -> 0f
        MixEngine.State.BLENDING ->
          ((pos - blend.triggerIndex).toFloat() / (blend.blendEndIndex - blend.triggerIndex).coerceAtLeast(1)).coerceIn(0f, 1f)
        else -> 1f
      }

  /** The next song's frame (as decoded) at the next output frame. */
  val incomingFrame: Long?
    get() = if (joined && state != MixEngine.State.DONE) blend.incomingFrameAt(pos) else null

  /**
   * Where the player is to be sent: the frame heard now, but when the outgoing song ends under the
   * blend not before the last [HANDOVER_TAIL_S] of it: joined after it, on the next song alone, which
   * is all there is to match the player's audio to.
   */
  val handoverFrame: Long?
    get() = incomingFrame?.let { maxOf(it, blend.incomingFrameAt(blend.blendEndIndex) - blend.rate * HANDOVER_TAIL_S / 10).coerceAtLeast(0) }

  /** Whether what is heard is the render already: the player may be moved from here on. */
  val playing: Boolean
    get() = joined

  fun processOutgoing(block: FloatArray, frames: Int, songFrame: Long): FloatArray {
    if (state == MixEngine.State.SWITCHING || state == MixEngine.State.MIXING) return fill(frames)
    if (state == MixEngine.State.DONE) return block
    if (joined) return take(frames, block)
    addRing(block, frames, songFrame)
    val labelled = songFrame - blend.outStartFrame
    if (outDelta == null && ringFrames >= MATCH_FRAMES && labelled - MATCH_FRAMES - RANGE >= 0) {
      outTries++
      val m = match(ring, ringFrames, ringStart - blend.outStartFrame, blend.pcm, blend.rawFrames)
      if (m != null && m.second >= MIN_SCORE) {
        outDelta = m.first - ringStart
        note = "joined the render: the player's sample matched at %+d frames (score %.3f)".format(m.first - (ringStart - blend.outStartFrame), m.second)
      } else if (outTries >= 4) {
        outDelta = -blend.outStartFrame
        weakOut = true
        note = "the player's audio did not match the render (score %.2f): joined on its labels, crossfaded".format(m?.second ?: 0.0)
      }
    }
    val d = outDelta
    if (d == null) {
      // Not matched yet: the player's song as it is, unless the blend is about to start.
      if (labelled + frames + JOIN_GUARD < blend.rawFrames) return block
      outDelta = -blend.outStartFrame
      weakOut = true
      note = "the render was joined unmatched (the player's audio came too late to match)"
    }
    val i0 = songFrame + outDelta!!
    if (i0 < 0) return block
    if (i0 + frames > blend.frames) return block
    // The join: the player's frames into the render's (the same samples when matched).
    val fade = if (weakOut) minOf(frames, WEAK_FADE) else minOf(frames, FADE)
    pos = i0.toInt()
    val ours = take(frames, block)
    for (i in 0 until fade) {
      val w = (i + 1).toFloat() / (fade + 1)
      for (c in 0 until channels) {
        val k = i * channels + c
        ours[k] = block[k] * (1 - w) + ours[k] * w
      }
    }
    joined = true
    return ours
  }

  /** [frames] frames of the render from [pos]; past its end, [fallback] (the player's own). */
  private fun take(frames: Int, fallback: FloatArray?): FloatArray {
    val out = FloatArray(frames * channels)
    val n = (blend.frames - pos).coerceIn(0, frames)
    if (n > 0) System.arraycopy(blend.pcm, pos * channels, out, 0, n * channels)
    if (n < frames && fallback != null) System.arraycopy(fallback, n * channels, out, n * channels, (frames - n) * channels)
    pos += n
    if (state == MixEngine.State.WAITING && pos >= blend.triggerIndex) {
      state = MixEngine.State.BLENDING
      note += "; blend started"
    }
    if (state == MixEngine.State.BLENDING && pos >= blend.blendEndIndex) {
      state = MixEngine.State.READY
      note += "; blend over, the next song alone"
    }
    return out
  }

  fun switchToNext() {
    if (state == MixEngine.State.SWITCHING || state == MixEngine.State.MIXING || state == MixEngine.State.DONE) return
    if (!joined) {
      // Never joined (should not happen): the player goes on its own.
      state = MixEngine.State.DONE
      note += "; switched before the render was joined"
      return
    }
    state = MixEngine.State.SWITCHING
    note += "; the player moves to the next song"
  }

  fun fill(frames: Int): FloatArray =
    if (state == MixEngine.State.SWITCHING || state == MixEngine.State.MIXING) take(frames, null) else FloatArray(frames * channels)

  /**
   * The player's audio of the next song, its first frame at [songFrame]. Nothing is given back until
   * it can be joined, unless the output is [starving] (then the render goes on): the render must not
   * advance with every block, or a player that landed behind could never catch up and the render ran
   * out before the join. Then all at once: the render up to the join, and the player's from there.
   */
  fun processIncoming(block: FloatArray, frames: Int, songFrame: Long, starving: Boolean = true): FloatArray {
    if (state != MixEngine.State.SWITCHING) return block
    addQueue(block, frames, songFrame)
    fun wait() = if (starving) fill(frames) else FloatArray(0)
    if (incDelta == null) {
      if (queueFrames < SETTLE_FRAMES + MATCH_FRAMES) return wait()
      val guess = queueStart + SETTLE_FRAMES - blend.incTailStartFrame
      val settled = queue.copyOfRange(SETTLE_FRAMES * channels, (SETTLE_FRAMES + MATCH_FRAMES) * channels)
      val m = match(settled, MATCH_FRAMES, guess, blend.incTail, blend.incTail.size / channels)
      if (m != null && m.second >= MIN_SCORE) {
        incDelta = m.first - guess
        note += "; the player's next song matched at %+d frames (score %.3f)".format(m.first - guess, m.second)
      } else {
        incDelta = 0L
        weakIn = true
        note += "; the player's next song did not match the render (score %.2f): crossfaded on its labels".format(m?.second ?: 0.0)
      }
    }
    // The player's first queued frame, in the render; joined on its settled audio, after the blend.
    val b0 = queueStart + incDelta!! + blend.incIndexOffset
    var joinAt = maxOf(b0 + SETTLE_FRAMES, pos.toLong(), blend.blendEndIndex.toLong())
    if (joinAt + WEAK_FADE > blend.frames) joinAt = maxOf(b0, pos.toLong(), minOf(joinAt, blend.frames.toLong() - WEAK_FADE))
    if (b0 + queueFrames < joinAt + (if (weakIn) WEAK_FADE else JOIN_FADE)) return wait()
    val result = ArrayList<FloatArray>()
    note += "; joined %+d ms after the render's place".format((joinAt - pos) * 1000 / blend.rate)
    if (joinAt > pos) result += take((joinAt - pos).toInt(), null)
    dropQueue((joinAt - b0).toInt())
    if (pos >= blend.frames) weakIn = true
    val fade = minOf(queueFrames, if (weakIn) WEAK_FADE else JOIN_FADE)
    val ours = take(fade, null)
    val joinedOut = FloatArray(queueFrames * channels)
    for (i in 0 until queueFrames) {
      for (c in 0 until channels) {
        val k = i * channels + c
        joinedOut[k] =
          if (i < fade) {
            val w = (i + 1).toFloat() / (fade + 1)
            ours[k] * (1 - w) + queue[k] * w
          } else {
            queue[k]
          }
      }
    }
    queueFrames = 0
    state = MixEngine.State.DONE
    note += "; joined the player"
    result += joinedOut
    val total = result.sumOf { it.size }
    val all = FloatArray(total)
    var o = 0
    for (r in result) {
      System.arraycopy(r, 0, all, o, r.size)
      o += r.size
    }
    return all
  }

  private fun addRing(x: FloatArray, n: Int, songFrame: Long) {
    if (ringFrames == 0 || songFrame != ringStart + ringFrames) {
      ringFrames = 0
      ringStart = songFrame
    }
    val cap = ring.size / channels
    if (n >= cap) {
      System.arraycopy(x, (n - cap) * channels, ring, 0, cap * channels)
      ringStart = songFrame + n - cap
      ringFrames = cap
      return
    }
    if (ringFrames + n > cap) {
      val drop = ringFrames + n - cap
      System.arraycopy(ring, drop * channels, ring, 0, (ringFrames - drop) * channels)
      ringFrames -= drop
      ringStart += drop
    }
    System.arraycopy(x, 0, ring, ringFrames * channels, n * channels)
    ringFrames += n
  }

  private fun addQueue(x: FloatArray, n: Int, songFrame: Long) {
    if (queueFrames == 0) queueStart = songFrame
    val need = (queueFrames + n) * channels
    if (need > queue.size) queue = queue.copyOf(maxOf(need, queue.size * 2))
    System.arraycopy(x, 0, queue, queueFrames * channels, n * channels)
    queueFrames += n
  }

  private fun dropQueue(n: Int) {
    val d = n.coerceIn(0, queueFrames)
    System.arraycopy(queue, d * channels, queue, 0, (queueFrames - d) * channels)
    queueFrames -= d
    queueStart += d
  }

  /**
   * Where in [ref] (frames) the first [MATCH_FRAMES] of [x] sound, searched [RANGE] either side of
   * [guess]: every 4th frame on the mono sum, then each frame around the best. With the score
   * (normalized correlation, 1 = the same samples).
   */
  private fun match(x: FloatArray, xFrames: Int, guess: Long, ref: FloatArray, refFrames: Int): Pair<Long, Double>? {
    val n = minOf(MATCH_FRAMES, xFrames)
    if (n < MATCH_FRAMES / 2) return null
    val a = FloatArray(n) { i -> var v = 0f; for (c in 0 until channels) v += x[i * channels + c]; v }
    fun score(at: Long, stride: Int): Double {
      if (at < 0 || at + n > refFrames) return Double.NEGATIVE_INFINITY
      var dot = 0.0
      var e1 = 1e-12
      var e2 = 1e-12
      var i = 0
      while (i < n) {
        var b = 0f
        val o = ((at + i) * channels).toInt()
        for (c in 0 until channels) b += ref[o + c]
        dot += a[i] * b
        e1 += a[i] * a[i]
        e2 += b * b
        i += stride
      }
      return dot / sqrt(e1 * e2)
    }
    var best = Long.MIN_VALUE
    var bestScore = Double.NEGATIVE_INFINITY
    var d = -RANGE.toLong()
    while (d <= RANGE) {
      val s = score(guess + d, 4)
      if (s > bestScore) {
        bestScore = s
        best = guess + d
      }
      d += 4
    }
    if (best == Long.MIN_VALUE) return null
    val coarse = best
    bestScore = Double.NEGATIVE_INFINITY
    for (q in coarse - 4..coarse + 4) {
      val s = score(q, 1)
      if (s > bestScore) {
        bestScore = s
        best = q
      }
    }
    return best to bestScore
  }

  companion object {
    /** Frames compared (~170 ms) and how far either way (150 ms at 48 kHz). */
    const val MATCH_FRAMES = 8_192
    const val RANGE = 7_200
    const val MIN_SCORE = 0.9
    private const val FADE = 480
    /** The join to the player's next song: the same samples, so it only hides a decoder's rounding. */
    private const val JOIN_FADE = 1_440
    /** 150 ms: what a decoder is given to settle after the seek before its audio is heard. */
    const val SETTLE_FRAMES = 7_200
    private const val WEAK_FADE = 14_400
    /** In tenths of a second. */
    private const val HANDOVER_TAIL_S = 15
    /** Unmatched this close to the blend, the render is joined on the labels. */
    private const val JOIN_GUARD = 4_800
  }
}
