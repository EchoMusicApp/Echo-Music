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

  // Reused audio-thread buffers: the live render playback must not allocate per block.
  private var outBuf = FloatArray(0)
  private val settleBuf = FloatArray(MATCH_FRAMES * channels)
  private val matchMono = FloatArray(MATCH_FRAMES)

  /** Valid frames of the buffer returned by [processIncomingReuse] / [fillReuse]. */
  var lastFrames = 0
    private set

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

  fun processOutgoing(block: FloatArray, frames: Int, songFrame: Long): FloatArray {
    val out = FloatArray(frames * channels)
    processOutgoingInto(block, frames, songFrame, out)
    return out
  }

  /** As [processOutgoing], writing exactly [frames] frames into [dest] (no allocation). */
  fun processOutgoingInto(block: FloatArray, frames: Int, songFrame: Long, dest: FloatArray) {
    if (state == MixEngine.State.SWITCHING || state == MixEngine.State.MIXING) {
      fillInto(frames, dest)
      return
    }
    if (state == MixEngine.State.DONE) {
      System.arraycopy(block, 0, dest, 0, frames * channels)
      return
    }
    if (joined) {
      takeInto(frames, block, dest, 0)
      return
    }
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
      if (labelled + frames + JOIN_GUARD < blend.rawFrames) {
        System.arraycopy(block, 0, dest, 0, frames * channels)
        return
      }
      outDelta = -blend.outStartFrame
      weakOut = true
      note = "the render was joined unmatched (the player's audio came too late to match)"
    }
    val i0 = songFrame + outDelta!!
    if (i0 < 0 || i0 + frames > blend.frames) {
      System.arraycopy(block, 0, dest, 0, frames * channels)
      return
    }
    // The join: the player's frames into the render's (the same samples when matched).
    val fade = if (weakOut) minOf(frames, WEAK_FADE) else minOf(frames, FADE)
    pos = i0.toInt()
    takeInto(frames, block, dest, 0)
    for (i in 0 until fade) {
      val w = (i + 1).toFloat() / (fade + 1)
      for (c in 0 until channels) {
        val k = i * channels + c
        dest[k] = block[k] * (1 - w) + dest[k] * w
      }
    }
    joined = true
  }

  /** [frames] frames of the render from [pos] into [dest] at [destOff]; past its end, [fallback]. */
  private fun takeInto(frames: Int, fallback: FloatArray?, dest: FloatArray, destOff: Int) {
    val n = (blend.frames - pos).coerceIn(0, frames)
    if (n > 0) System.arraycopy(blend.pcm, pos * channels, dest, destOff, n * channels)
    val rest = frames - n
    if (rest > 0) {
      val o = destOff + n * channels
      if (fallback != null) {
        System.arraycopy(fallback, n * channels, dest, o, rest * channels)
      } else {
        java.util.Arrays.fill(dest, o, o + rest * channels, 0f)
      }
    }
    pos += n
    if (state == MixEngine.State.WAITING && pos >= blend.triggerIndex) {
      state = MixEngine.State.BLENDING
      note += "; blend started"
    }
    if (state == MixEngine.State.BLENDING && pos >= blend.blendEndIndex) {
      state = MixEngine.State.READY
      note += "; blend over, the next song alone"
    }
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

  fun fill(frames: Int): FloatArray {
    val out = FloatArray(frames * channels)
    fillInto(frames, out)
    return out
  }

  /** As [fill], writing exactly [frames] frames into [dest] (no allocation). */
  fun fillInto(frames: Int, dest: FloatArray) {
    if (state == MixEngine.State.SWITCHING || state == MixEngine.State.MIXING) {
      takeInto(frames, null, dest, 0)
    } else {
      java.util.Arrays.fill(dest, 0, frames * channels, 0f)
    }
  }

  /**
   * The player's audio of the next song, its first frame at [songFrame]. Nothing is given back until
   * it can be joined, unless the output is [starving] (then the render goes on): the render must not
   * advance with every block, or a player that landed behind could never catch up and the render ran
   * out before the join. Then all at once: the render up to the join, and the player's from there.
   */
  fun processIncoming(block: FloatArray, frames: Int, songFrame: Long, starving: Boolean = true): FloatArray {
    if (state != MixEngine.State.SWITCHING) return block
    val out = processIncomingReuse(block, frames, songFrame, starving)
    return out.copyOf(lastFrames * channels)
  }

  /**
   * As [processIncoming], returning a reused buffer whose valid frames are in [lastFrames] (use it
   * before the next call). Off the switch, returns [block] itself.
   */
  fun processIncomingReuse(block: FloatArray, frames: Int, songFrame: Long, starving: Boolean = true): FloatArray {
    if (state != MixEngine.State.SWITCHING) {
      lastFrames = frames
      return block
    }
    addQueue(block, frames, songFrame)
    fun wait(): FloatArray {
      if (!starving) {
        lastFrames = 0
        return outBuf
      }
      if (outBuf.size < frames * channels) outBuf = FloatArray(frames * channels)
      fillInto(frames, outBuf)
      lastFrames = frames
      return outBuf
    }
    if (incDelta == null) {
      if (queueFrames < SETTLE_FRAMES + MATCH_FRAMES) return wait()
      val guess = queueStart + SETTLE_FRAMES - blend.incTailStartFrame
      System.arraycopy(queue, SETTLE_FRAMES * channels, settleBuf, 0, MATCH_FRAMES * channels)
      val m = match(settleBuf, MATCH_FRAMES, guess, blend.incTail, blend.incTail.size / channels)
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
    note += "; joined %+d ms after the render's place".format((joinAt - pos) * 1000 / blend.rate)
    val before = if (joinAt > pos) (joinAt - pos).toInt() else 0
    dropQueue((joinAt - b0).toInt())
    if (pos >= blend.frames) weakIn = true
    val qFrames = queueFrames
    val fade = minOf(qFrames, if (weakIn) WEAK_FADE else JOIN_FADE)
    val total = before + qFrames
    if (outBuf.size < total * channels) outBuf = FloatArray(total * channels)
    val out = outBuf
    if (before > 0) takeInto(before, null, out, 0)
    if (fade > 0) takeInto(fade, null, out, before * channels)
    // The fade: the render's last frames into the player's; then the player's own audio.
    for (i in 0 until qFrames) {
      for (c in 0 until channels) {
        val k = i * channels + c
        val o = before * channels + k
        out[o] =
          if (i < fade) {
            val w = (i + 1).toFloat() / (fade + 1)
            out[o] * (1 - w) + queue[k] * w
          } else {
            queue[k]
          }
      }
    }
    queueFrames = 0
    state = MixEngine.State.DONE
    note += "; joined the player"
    lastFrames = total
    return out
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
    val a = matchMono
    for (i in 0 until n) {
      var v = 0f
      for (c in 0 until channels) v += x[i * channels + c]
      a[i] = v
    }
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
    /** Unmatched this close to the blend, the render is joined on the labels. */
    private const val JOIN_GUARD = 4_800
  }
}
