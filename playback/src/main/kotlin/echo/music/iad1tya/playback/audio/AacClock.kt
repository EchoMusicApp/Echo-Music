package echo.music.iad1tya.playback.audio

import android.media.MediaFormat
import kotlin.math.ceil

/**
 * Where an AAC file's audio stands on the song's own clock. An AAC encoder writes some silence
 * before the song, and YouTube's files do not say how much: decoded, everything in them comes
 * later than in the same song's Opus, which is what plays. Analysed from the light AAC (what a song
 * not cached yet is fetched as) and played from the Opus, a song had its beats, its words and its
 * sections 70 to 80 ms late (35 songs analysed from both on a Pixel 9 Pro), a sixth of a beat: 93 %
 * of those songs were "not on their beat" when a blend was rendered, against 10 % of the others.
 *
 * Files with an edit list (their length is not a whole number of AAC frames) have that silence
 * taken out by the decode, but their timestamps run behind the audio after it: there the samples
 * are to be counted, as they are here for all of AAC.
 */
object AacClock {
  /** The encoder's silence, as MediaCodec leaves it, in ms: AAC-LC, and HE-AAC. */
  const val LC_LATE_MS = 36
  const val HE_LATE_MS = 74

  private const val LC_FRAME = 1024
  private const val HE_FRAME = 2048

  /** How late the audio of this AAC file is, in ms (0 when its decode starts on the song); null when it is not AAC. */
  fun lateMs(format: MediaFormat): Int? {
    if (format.getString(MediaFormat.KEY_MIME) != MediaFormat.MIMETYPE_AUDIO_AAC) return null
    if (!format.containsKey(MediaFormat.KEY_DURATION) || !format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) return 0
    val config = format.getByteBuffer("csd-0")?.let { b -> b.duplicate().run { ByteArray(remaining()).also { get(it) } } }
    val high = isHighEfficiency(config)
    val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).let { if (high && it <= 24_000) it * 2 else it }
    return lateMs(format.getLong(MediaFormat.KEY_DURATION), rate, high)
  }

  /** [durationUs]: as the file states it; [rate]: of the decoded audio. */
  internal fun lateMs(durationUs: Long, rate: Int, high: Boolean): Int =
    if (!wholeFrames(durationUs * rate / 1e6, if (high) HE_FRAME else LC_FRAME, 0.0006 * rate)) 0 else if (high) HE_LATE_MS else LC_LATE_MS

  /** From the AudioSpecificConfig: SBR said outright (object types 5 and 29), or a core at half rate. */
  internal fun isHighEfficiency(config: ByteArray?): Boolean {
    if (config == null || config.size < 2) return false
    val type = (config[0].toInt() and 0xff) shr 3
    val rateIndex = ((config[0].toInt() and 7) shl 1) or ((config[1].toInt() and 0xff) shr 7)
    return type == 5 || type == 29 || (type == 2 && rateIndex in 6..11)
  }

  private fun wholeFrames(samples: Double, frame: Int, slack: Double): Boolean = (samples % frame).let { minOf(it, frame - it) } <= slack

  /** What a stored analysis was made from, by the length it states: nothing else of it was kept. */
  enum class StoredFrom { OPUS, LATE_AAC, UNKNOWN }

  /**
   * YouTube's Opus lasts whole packets of 20 ms and a header's one more; its light AAC, whole
   * frames of 2048 samples at 44.1 kHz. (Of 678 light analyses in the phone's log 65 % read so, the
   * others having an edit list; of 253 from Opus, 95 % and 3 %.)
   */
  fun storedFrom(durationMs: Long): StoredFrom {
    val frames = durationMs * 44.1 / HE_FRAME
    // Stored cut to the ms below: 0 to 1 ms short of whole frames.
    val short = (ceil(frames - 1e-6) - frames) * HE_FRAME / 44.1
    return when {
      durationMs <= 0 -> StoredFrom.UNKNOWN
      durationMs % 20 == 1L -> StoredFrom.OPUS
      short < 1.0 -> StoredFrom.LATE_AAC
      else -> StoredFrom.UNKNOWN
    }
  }
}
