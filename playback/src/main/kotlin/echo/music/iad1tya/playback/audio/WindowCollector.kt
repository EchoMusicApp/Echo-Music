package echo.music.iad1tya.playback.audio

/**
 * The analysis windows of a song (its start, its middle, its end) taken from one decode of the
 * whole song, as it streams by: the song is decoded once for its sections and its windows, instead
 * of once per window and once more for the sections. On the phone the windows took a median 4.6 s
 * (up to 15 s) of a 26 s analysis; the whole-song decode, 14 s (up to 48 s), is the one kept.
 *
 * The middle window is cut by frame count, placed by the stated length ([durationMs]); the tail is
 * the last [tailMs] decoded, kept in a ring. Where they start is told by the decoder's presentation
 * times when given (as the separate decodes took it from the extractor's sample time): priming or a
 * dropped packet would otherwise shift the tail's grid against the song.
 */
class WindowCollector(
  private val durationMs: Long,
  private val headMs: Long,
  private val middleMs: Long,
  private val tailMs: Long,
  /** The longer start and end the voice is looked for in, kept at about 16 kHz (0: none). */
  private val voiceHeadMs: Long = 0L,
  private val voiceTailMs: Long = 0L,
) {
  private var rate = 0
  private var frames = 0L
  private var head: FloatArray? = null
  private var headFill = 0
  private var middle: FloatArray? = null
  private var middleFill = 0
  private var middleFrom = 0L
  private var middleStartMs = -1.0
  private var ring: FloatArray? = null
  private var ringAt = 0
  private var endMs = 0.0

  // The voice windows: every [step] samples averaged into one (about 16 kHz: the voice detector's
  // rate, a quarter of the memory of the full rate for the 90 s end).
  private var step = 1
  private var voiceHead: FloatArray? = null
  private var voiceHeadFill = 0
  private var voiceRing: FloatArray? = null
  private var voiceRingAt = 0
  private var voiceSamples = 0L
  private var acc = 0f
  private var accN = 0

  /**
   * One decoded block, mono, at [sampleRate] (which must not change within a song); [ptsUs] its
   * presentation time, or negative for "right after the last block".
   */
  fun add(mono: FloatArray, sampleRate: Int, ptsUs: Long = -1L) {
    if (rate == 0) {
      rate = sampleRate
      head = FloatArray((headMs * rate / 1000).toInt())
      middle = FloatArray((middleMs * rate / 1000).toInt())
      middleFrom = maxOf(0L, durationMs / 2 - middleMs / 2) * rate / 1000
      ring = FloatArray((tailMs * rate / 1000).toInt().coerceAtLeast(1))
      step = maxOf(1, rate / 16_000)
      if (voiceHeadMs > 0) voiceHead = FloatArray((voiceHeadMs * rate / step / 1000).toInt())
      if (voiceTailMs > 0) voiceRing = FloatArray((voiceTailMs * rate / step / 1000).toInt().coerceAtLeast(1))
    }
    if (sampleRate != rate) return
    val blockMs = if (ptsUs >= 0) ptsUs / 1000.0 else frames * 1000.0 / rate
    val h = head!!
    val m = middle!!
    val r = ring!!
    for (i in mono.indices) {
      val x = mono[i]
      if (headFill < h.size) h[headFill++] = x
      val at = frames + i
      if (at >= middleFrom && middleFill < m.size) {
        if (middleFill == 0) middleStartMs = blockMs + i * 1000.0 / rate
        m[middleFill++] = x
      }
      r[ringAt] = x
      ringAt = if (ringAt + 1 == r.size) 0 else ringAt + 1
      acc += x
      if (++accN == step) {
        val v = acc / step
        acc = 0f
        accN = 0
        voiceHead?.let { if (voiceHeadFill < it.size) it[voiceHeadFill++] = v }
        voiceRing?.let {
          it[voiceRingAt] = v
          voiceRingAt = if (voiceRingAt + 1 == it.size) 0 else voiceRingAt + 1
        }
        voiceSamples++
      }
    }
    frames += mono.size
    endMs = blockMs + mono.size * 1000.0 / rate
  }

  /** How much was decoded, in ms. */
  val decodedMs: Long
    get() = if (rate == 0) 0L else frames * 1000 / rate

  /** Where the decode ended on the song's clock (presentation times), in ms. */
  val endedAtMs: Long
    get() = endMs.toLong()

  /** The start, when it was decoded whole. */
  fun head(): MonoPcm? = head?.takeIf { headFill == it.size }?.let { MonoPcm(it, rate) }

  /** The middle and where it starts (ms), when it was decoded whole. */
  fun middle(): Pair<MonoPcm, Long>? =
    middle?.takeIf { middleFill == it.size && it.isNotEmpty() }?.let { MonoPcm(it, rate) to middleStartMs.toLong() }

  /** The voice start: up to [voiceHeadMs], as much as was decoded; starts at 0 ms. */
  fun voiceHead(): MonoPcm? =
    voiceHead?.takeIf { voiceHeadFill > 0 }?.let { MonoPcm(it.copyOf(voiceHeadFill), rate / step) }

  /** The voice end: the last [voiceTailMs] decoded (or all of it when less) and where it starts (ms). */
  fun voiceTail(): Pair<MonoPcm, Long>? {
    val r = voiceRing ?: return null
    if (voiceSamples == 0L) return null
    val n = minOf(voiceSamples, r.size.toLong()).toInt()
    val out = FloatArray(n)
    // The n newest, oldest first: they end just before the write position.
    for (i in 0 until n) out[i] = r[Math.floorMod(voiceRingAt - n + i, r.size)]
    val vRate = rate / step
    return MonoPcm(out, vRate) to maxOf(0L, (endMs - n * 1000.0 / vRate).toLong())
  }

  /** The last [tailMs] decoded and where it starts (ms); null when less than that was decoded. */
  fun tail(): Pair<MonoPcm, Long>? {
    val r = ring ?: return null
    if (frames < r.size) return null
    val out = FloatArray(r.size)
    // Oldest first: from the write position round to it.
    System.arraycopy(r, ringAt, out, 0, r.size - ringAt)
    System.arraycopy(r, 0, out, r.size - ringAt, ringAt)
    return MonoPcm(out, rate) to maxOf(0L, (endMs - r.size * 1000.0 / rate).toLong())
  }
}
