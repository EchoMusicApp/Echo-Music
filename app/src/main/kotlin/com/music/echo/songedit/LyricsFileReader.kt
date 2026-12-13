package com.music.echo.songedit

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class PickedLyrics(val fileName: String, val text: String, val lineCount: Int)

/**
 * Reads local lyrics or subtitle files (.lrc, .srt, .vtt, .ttml, .txt) and normalizes them into
 * LRC / plain text ready for Echo's LyricsEntity.
 */
object LyricsFileReader {
  private const val MAX_BYTES = 1_000_000
  private val TTML_LINE =
    Regex(
      "<p\\b([^>]*)\\bbegin=\"([^\"]+)\"([^>]*)>(.*?)</p>",
      setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
  private val TAG = Regex("<[^>]+>")
  private val LINE_BREAK_TAG = Regex("<br\\b[^>]*>", RegexOption.IGNORE_CASE)
  private val WHITESPACE = Regex("\\s+")
  private val SUBTITLE_TIME =
    Regex("(?:(\\d+):)?(\\d{1,2}):(\\d{2})[,.](\\d{1,3})\\s*-->")

  suspend fun read(context: Context, uri: Uri): PickedLyrics? =
    withContext(Dispatchers.IO) {
      try {
        val rawBytes = readBytes(context, uri) ?: return@withContext null
        val text = parse(rawBytes) ?: return@withContext null
        val count = text.lines().count { it.isNotBlank() }
        PickedLyrics(fileName(context, uri), text, count)
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        null
      }
    }

  fun parse(bytes: ByteArray): String? {
    val raw = decodeText(bytes).trim()
    if (raw.isBlank()) return null
    val normalized =
      when {
        raw.contains("<tt", ignoreCase = true) -> fromTtml(raw)
        SUBTITLE_TIME.containsMatchIn(raw) -> fromSrt(raw)
        else -> raw
      }.trim()
    return normalized.takeIf { it.isNotBlank() }
  }

  private fun decodeText(bytes: ByteArray): String {
    if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
      return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
    }
    if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
      return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
    }
    val utf8 =
      if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
        String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
      } else {
        String(bytes, Charset.forName("UTF-8"))
      }
    return utf8.replace("\r\n", "\n").replace('\r', '\n')
  }

  private fun readBytes(context: Context, uri: Uri): ByteArray? {
    val input = context.contentResolver.openInputStream(uri) ?: return null
    val out = ByteArrayOutputStream()
    input.use {
      val buffer = ByteArray(8 * 1024)
      while (true) {
        val read = it.read(buffer)
        if (read < 0) break
        if (out.size() + read > MAX_BYTES) return null
        out.write(buffer, 0, read)
      }
    }
    return out.toByteArray()
  }

  private fun fileName(context: Context, uri: Uri): String =
    context.contentResolver
      .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
      ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
      ?: uri.lastPathSegment.orEmpty()

  private fun fromTtml(raw: String): String =
    TTML_LINE.findAll(raw)
      .mapNotNull { match ->
        val ms = parseTimestampMs(match.groupValues[2]) ?: return@mapNotNull null
        // A pretty-printed <p> spans several source lines, and <br/> breaks a line visually; keep
        // the cue on one LRC line so the words after a line break are not lost.
        val text =
          match.groupValues[4]
            .replace(LINE_BREAK_TAG, " ")
            .replace(TAG, "")
            .replace(WHITESPACE, " ")
            .trim()
        if (text.isEmpty()) null else "${formatLrcTimestamp(ms)}$text"
      }
      .joinToString("\n")

  private fun fromSrt(raw: String): String {
    val blocks = raw.split(Regex("\\n\\s*\\n"))
    val out = mutableListOf<String>()
    for (block in blocks) {
      val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
      val timeLineIdx = lines.indexOfFirst { SUBTITLE_TIME.containsMatchIn(it) }
      if (timeLineIdx < 0) continue
      val match = SUBTITLE_TIME.find(lines[timeLineIdx]) ?: continue
      val hours = match.groupValues[1].toLongOrNull() ?: 0L
      val mins = match.groupValues[2].toLongOrNull() ?: 0L
      val secs = match.groupValues[3].toLongOrNull() ?: 0L
      val millis = match.groupValues[4].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
      val totalMs = ((hours * 3600) + (mins * 60) + secs) * 1000L + millis
      val body =
        lines
          .drop(timeLineIdx + 1)
          .joinToString(" ")
          .replace(TAG, "")
          .trim()
      if (body.isNotEmpty()) {
        out += "${formatLrcTimestamp(totalMs)}$body"
      }
    }
    return out.joinToString("\n")
  }

  private fun parseTimestampMs(raw: String): Long? {
    val clean = raw.trim().removeSuffix("s")
    if (clean.contains(':')) {
      val parts = clean.split(':')
      if (parts.size == 3) {
        val h = parts[0].toDoubleOrNull() ?: return null
        val m = parts[1].toDoubleOrNull() ?: return null
        val s = parts[2].toDoubleOrNull() ?: return null
        return ((h * 3600 + m * 60 + s) * 1000).toLong()
      }
      if (parts.size == 2) {
        val m = parts[0].toDoubleOrNull() ?: return null
        val s = parts[1].toDoubleOrNull() ?: return null
        return ((m * 60 + s) * 1000).toLong()
      }
    }
    return clean.toDoubleOrNull()?.let { (it * 1000).toLong() }
  }

  private fun formatLrcTimestamp(ms: Long): String {
    val totalCs = (ms.coerceAtLeast(0L)) / 10L
    val mins = totalCs / 6000L
    val secs = (totalCs % 6000L) / 100L
    val cs = totalCs % 100L
    return String.format(Locale.US, "[%02d:%02d.%02d]", mins, secs, cs)
  }
}
