package echo.music.iad1tya.db.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "format")
data class FormatEntity(
  @PrimaryKey val id: String,
  val itag: Int,
  val mimeType: String,
  val codecs: String,
  val bitrate: Int,
  val sampleRate: Int?,
  val contentLength: Long,
  val loudnessDb: Double?,
  val perceptualLoudnessDb: Double? = null,
  @Deprecated("playbackTrackingUrl should be retrieved from a fresh player request")
  val playbackUrl: String?,
) {
  /**
   * The song's loudness against YouTube's reference, what normalization takes off. The two figures
   * YouTube gives are not the same measure: [loudnessDb] is already relative (6.89 on a loud song),
   * [perceptualLoudnessDb] is absolute (-7.11 LKFS on the same one). Read as relative, a loud song
   * with only the second one was raised by 7 dB instead of lowered, and clipped.
   */
  val relativeLoudnessDb: Double?
    get() = loudnessDb ?: perceptualLoudnessDb?.let { it - LOUDNESS_TARGET_LKFS }

  companion object {
    /** YouTube's loudnessTargetLkfs. */
    const val LOUDNESS_TARGET_LKFS = -14.0
  }
}
