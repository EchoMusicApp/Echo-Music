package echo.music.iad1tya.playback.mix

/**
 * A song read through a beat loop: up to [loopEndFrame] it is [inner] as is; there the last
 * frames before it are played again, piece by piece (each piece its length and number of repeats,
 * the length shrinking for a roll), and then the song goes on from [loopEndFrame]. Every repeat
 * starts with a 5 ms crossfade from where the song would have gone on, so no seam clicks.
 *
 * Frames are counted on the loop's own timeline: from [loopEndFrame] on, [extraFrames] later than
 * the song's ([toSongFrame] maps back).
 */
class LoopingSource(
  private val inner: PcmSource,
  private val channels: Int,
  /** Song frame the first frame read is. */
  startFrame: Long,
  val loopEndFrame: Long,
  /** (length in frames, repeats) of each piece, in order. */
  private val pieces: List<Pair<Int, Int>>,
) : PcmSource {
  private val maxLen = pieces.maxOfOrNull { it.first } ?: 0
  /** A loop that starts before the first frame read cannot be recorded: none. */
  private val active = maxLen > 0 && startFrame <= loopEndFrame - maxLen
  val extraFrames: Long = if (active) pieces.sumOf { it.first.toLong() * it.second } else 0L
  private val seam = SEAM_FRAMES

  private var position = startFrame
  /** The frames before the loop end (the last [maxLen]), then the continuation after it. */
  private val rec = FloatArray(maxLen * channels)
  private val recStart = loopEndFrame - maxLen
  private val cont = FloatArray(seam * channels)
  private var contFrames = 0
  private var contGiven = 0
  private var piece = 0
  private var repeat = 0
  private var inPiece = 0
  private var phase = if (active) Phase.BEFORE else Phase.AFTER
  private var tmp = FloatArray(0)

  private enum class Phase { BEFORE, CONTINUATION, LOOPING, AFTER }

  override fun read(dst: FloatArray, maxFrames: Int): Int {
    var done = 0
    while (done < maxFrames) {
      val n =
        when (phase) {
          Phase.BEFORE -> readBefore(dst, done, maxFrames - done)
          Phase.CONTINUATION -> readContinuation()
          Phase.LOOPING -> readLoop(dst, done, maxFrames - done)
          Phase.AFTER -> readAfter(dst, done, maxFrames - done)
        }
      if (n < 0) break
      done += n
    }
    return done
  }

  /** The song up to the loop end, recording its last frames. -1: nothing more for now. */
  private fun readBefore(dst: FloatArray, at: Int, want: Int): Int {
    val n = minOf(want.toLong(), loopEndFrame - position).toInt()
    if (n <= 0) {
      phase = Phase.CONTINUATION
      return 0
    }
    val got = inner.read(scratch(n), n)
    if (got <= 0) return -1
    System.arraycopy(tmp, 0, dst, at * channels, got * channels)
    for (i in 0 until got) {
      val r = position + i - recStart
      if (r >= 0) System.arraycopy(tmp, i * channels, rec, (r * channels).toInt(), channels)
    }
    position += got
    return got
  }

  /** The first frames after the loop end, to cross into each repeat from. */
  private fun readContinuation(): Int {
    val want = seam - contFrames
    if (want > 0) {
      val got = inner.read(scratch(want), want)
      if (got > 0) {
        System.arraycopy(tmp, 0, cont, contFrames * channels, got * channels)
        contFrames += got
      }
      if (contFrames < seam && got > 0) return 0
      if (contFrames < seam && got <= 0 && contFrames == 0) return -1
    }
    phase = Phase.LOOPING
    return 0
  }

  private fun readLoop(dst: FloatArray, at: Int, want: Int): Int {
    if (piece >= pieces.size) {
      phase = Phase.AFTER
      return 0
    }
    val (len, repeats) = pieces[piece]
    var n = 0
    val from = maxLen - len
    val seamLen = minOf(contFrames, len / 4)
    while (n < want && inPiece < len) {
      val k = inPiece
      for (c in 0 until channels) {
        var v = rec[(from + k) * channels + c]
        if (k < seamLen) {
          val w = (k + 1).toFloat() / (seamLen + 1)
          v = cont[k * channels + c] * (1 - w) + v * w
        }
        dst[(at + n) * channels + c] = v
      }
      inPiece++
      n++
    }
    position += n
    if (inPiece >= len) {
      inPiece = 0
      if (++repeat >= repeats) {
        repeat = 0
        piece++
      }
    }
    return n
  }

  private fun readAfter(dst: FloatArray, at: Int, want: Int): Int {
    if (contGiven < contFrames) {
      val n = minOf(want, contFrames - contGiven)
      System.arraycopy(cont, contGiven * channels, dst, at * channels, n * channels)
      contGiven += n
      position += n
      return n
    }
    val got = inner.read(scratch(want), want)
    if (got <= 0) return -1
    System.arraycopy(tmp, 0, dst, at * channels, got * channels)
    position += got
    return got
  }

  private fun scratch(frames: Int): FloatArray {
    if (tmp.size < frames * channels) tmp = FloatArray(frames * channels)
    return tmp
  }

  /** The song frame a frame of this source's timeline plays. */
  fun toSongFrame(v: Long): Long =
    when {
      v < loopEndFrame || extraFrames == 0L -> v
      v >= loopEndFrame + extraFrames -> v - extraFrames
      else -> {
        // Inside the loop: which piece, and where in its last frames.
        var k = v - loopEndFrame
        var result = loopEndFrame
        for ((len, repeats) in pieces) {
          val span = len.toLong() * repeats
          if (k < span) {
            result = loopEndFrame - len + k % len
            break
          }
          k -= span
        }
        result
      }
    }

  companion object {
    const val SEAM_FRAMES = 240
  }
}
