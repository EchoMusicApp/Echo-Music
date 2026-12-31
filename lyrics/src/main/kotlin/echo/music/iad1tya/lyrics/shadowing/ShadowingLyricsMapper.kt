package echo.music.iad1tya.lyrics.shadowing

import echo.music.iad1tya.lyrics.LyricsEntry
import kotlin.math.min

/**
 * Converts Echo Music's shared [LyricsEntry] list OR raw LRC/TTML text into bounded [ShadowingLine]
 * clips.
 *
 * Resiliently handles the real-world edge cases that previously caused false "no synced lyrics"
 * messages:
 * - Tracks whose lyrics are mostly or wholly tagged `isBackground`
 * - Escaped `\n` / `\r\n` strings or HTML entities
 * - Non-standard timestamps like `[0:12.5]`, `[00:12,340]`, `[00:12]`, or multi-timestamp lines
 * - Blank/instrumental timestamp lines acting as end boundaries so solos don't stretch clips
 */
object ShadowingLyricsMapper {

  private val instrumentalOnlyRegex = Regex("""^[\s♪♫♩♬*•\-–—.~()\[\]]*$""")
  private val instrumentalLabelRegex =
    Regex(
      """^[\[(]\s*(?:instrumental|music|intro|outro|interlude|solo|guitar\s+solo|beat|applause|break|end)\s*[\])]$""",
      RegexOption.IGNORE_CASE,
    )
  private val inlineMetaTagRegex = Regex("""\{[^}]*\}""")
  private val offsetTagRegex = Regex("""\[offset\s*:\s*([+-]?\d+)\s*\]""", RegexOption.IGNORE_CASE)
  private val leadingTimestampsRegex = Regex("""^(?:\[\d{1,3}:\d{2}(?:[.:,]\d{1,3})?\])+""")
  private val lineTimestampRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:,](\d{1,3}))?\]""")
  private val wordTimestampRegex = Regex("""<(\d{1,3}):(\d{2})(?:[.:,](\d{1,3}))?>""")
  private val metadataTagRegex = Regex("""^\[[a-zA-Z]{1,12}\s*:.*\]$""")

  data class RawFallbackEntry(
    val timeMs: Long,
    val text: String,
    val words: List<ShadowingWord>,
    val isBoundaryOnly: Boolean,
  )

  fun fromRawOrEntries(
    rawLyrics: String?,
    parsedEntries: List<LyricsEntry>,
    trackDurationMs: Long? = null,
    maxLineDurationMs: Long = 9_000L,
    endPaddingTrimMs: Long = 60L,
  ): List<ShadowingLine> {
    // 1. Try primary entries without background vocals
    val primary =
      fromLyricsEntries(
        entries = parsedEntries,
        trackDurationMs = trackDurationMs,
        maxLineDurationMs = maxLineDurationMs,
        endPaddingTrimMs = endPaddingTrimMs,
        includeBackground = false,
      )
    if (primary.isNotEmpty()) return primary

    // 2. Retry keeping background vocals (some providers tag chorus lines as background)
    val withBg =
      fromLyricsEntries(
        entries = parsedEntries,
        trackDurationMs = trackDurationMs,
        maxLineDurationMs = maxLineDurationMs,
        endPaddingTrimMs = endPaddingTrimMs,
        includeBackground = true,
      )
    if (withBg.isNotEmpty()) return withBg

    // 3. Fallback tolerant LRC parser directly against raw text
    if (!rawLyrics.isNullOrBlank()) {
      val fallback =
        parseFallbackLrc(
          rawLrc = rawLyrics,
          trackDurationMs = trackDurationMs,
          maxLineDurationMs = maxLineDurationMs,
          endPaddingTrimMs = endPaddingTrimMs,
        )
      if (fallback.isNotEmpty()) return fallback
    }

    return emptyList()
  }

  fun fromLyricsEntries(
    entries: List<LyricsEntry>,
    trackDurationMs: Long? = null,
    maxLineDurationMs: Long = 9_000L,
    endPaddingTrimMs: Long = 60L,
    includeBackground: Boolean = false,
  ): List<ShadowingLine> {
    if (entries.isEmpty()) return emptyList()
    if (entries.none { it.time > 0L }) return emptyList()

    val sorted = entries.sortedBy { it.time }
    val result = mutableListOf<ShadowingLine>()

    for (i in sorted.indices) {
      val current = sorted[i]
      val cleanedText =
        current.text
          .replace(wordTimestampRegex, "")
          .replace(inlineMetaTagRegex, "")
          .replace(Regex("""\s+"""), " ")
          .trim()
      if (cleanedText.isEmpty() || instrumentalOnlyRegex.matches(cleanedText) || instrumentalLabelRegex.matches(cleanedText)) {
        continue
      }
      if (!includeBackground && current.isBackground) continue

      val startMs = current.time.coerceAtLeast(0L)
      val nextBoundaryMs =
        sorted.subList(i + 1, sorted.size).firstOrNull { it.time > startMs }?.time

      val words =
        current.words
          ?.mapNotNull { w ->
            val token = w.text.trim()
            if (token.isEmpty()) {
              null
            } else {
              ShadowingWord(
                text = token,
                startMs = (w.startTime * 1000.0).toLong().coerceAtLeast(0L),
                endMs = (w.endTime * 1000.0).toLong().takeIf { it > 0L },
              )
            }
          }
          .orEmpty()

      // Note: rich-sync providers sometimes set the last word's endMs equal to the next line's
      // startMs, so only trust wordDerivedEndMs when it's strictly shorter than nextBoundaryMs.
      val wordDerivedEndMs = words.lastOrNull()?.endMs
      val candidateEndMs =
        when {
          wordDerivedEndMs != null &&
            wordDerivedEndMs > startMs + 400L &&
            (nextBoundaryMs == null || wordDerivedEndMs < nextBoundaryMs - 200L) -> {
            wordDerivedEndMs + 150L
          }
          nextBoundaryMs != null -> (nextBoundaryMs - endPaddingTrimMs).coerceAtLeast(startMs + 500L)
          trackDurationMs != null && trackDurationMs > startMs -> trackDurationMs
          else -> startMs + 4_000L
        }

      val cappedEndMs =
        candidateEndMs
          .coerceAtMost(startMs + maxLineDurationMs)
          .let { end ->
            if (trackDurationMs != null && trackDurationMs > startMs) min(end, trackDurationMs) else end
          }
          .coerceAtLeast(startMs + 500L)

      result.add(
        ShadowingLine(
          text = cleanedText,
          startMs = startMs,
          endMs = cappedEndMs,
          words = words,
        ),
      )
    }

    return result
  }

  fun parseFallbackLrc(
    rawLrc: String,
    trackDurationMs: Long? = null,
    maxLineDurationMs: Long = 9_000L,
    endPaddingTrimMs: Long = 60L,
  ): List<ShadowingLine> {
    val trimmed = rawLrc.trim().removePrefix("\uFEFF")
    val unquoted =
      if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
        trimmed.substring(1, trimmed.length - 1)
      } else {
        trimmed
      }
    val unescaped =
      unquoted
        .replace("\\r\\n", "\n")
        .replace("\\n", "\n")
        .replace("\\r", "\n")

    var globalOffsetMs = 0L
    val rawEntries = mutableListOf<RawFallbackEntry>()

    for (rawLine in unescaped.lineSequence()) {
      val line = rawLine.trim()
      if (line.isEmpty()) continue

      offsetTagRegex.matchEntire(line)?.let { match ->
        globalOffsetMs = match.groupValues[1].toLongOrNull() ?: 0L
        continue
      }

      val prefixMatch = leadingTimestampsRegex.find(line)
      if (prefixMatch == null) {
        if (metadataTagRegex.matches(line)) continue
        continue
      }
      val matches = lineTimestampRegex.findAll(prefixMatch.value).toList()
      if (matches.isEmpty()) continue

      val contentStart = prefixMatch.range.last + 1
      val rawContent = if (contentStart <= line.length) line.substring(contentStart).trim() else ""
      val words = parseEnhancedWords(rawContent, globalOffsetMs)
      val displayText =
        if (words.isNotEmpty()) {
          words.joinToString(" ") { it.text }.trim()
        } else {
          rawContent
            .replace(wordTimestampRegex, "")
            .replace(inlineMetaTagRegex, "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        }

      val isBoundaryOnly =
        displayText.isEmpty() ||
          instrumentalOnlyRegex.matches(displayText) ||
          instrumentalLabelRegex.matches(displayText)

      for (match in matches) {
        val baseTimeMs =
          parseTimeToken(
            minutes = match.groupValues[1],
            seconds = match.groupValues[2],
            fraction = match.groupValues[3],
          )
        val adjusted = (baseTimeMs - globalOffsetMs).coerceAtLeast(0L)
        rawEntries.add(
          RawFallbackEntry(
            timeMs = adjusted,
            text = displayText,
            words = words,
            isBoundaryOnly = isBoundaryOnly,
          ),
        )
      }
    }

    if (rawEntries.isEmpty() || rawEntries.none { it.timeMs > 0L }) return emptyList()

    val sorted = rawEntries.sortedBy { it.timeMs }
    val result = mutableListOf<ShadowingLine>()

    for (i in sorted.indices) {
      val current = sorted[i]
      if (current.isBoundaryOnly) continue

      val nextBoundaryMs =
        sorted.subList(i + 1, sorted.size).firstOrNull { it.timeMs > current.timeMs }?.timeMs
      val wordEndMs = current.words.lastOrNull()?.endMs
      val candidateEndMs =
        when {
          wordEndMs != null && wordEndMs > current.timeMs + 400L && (nextBoundaryMs == null || wordEndMs < nextBoundaryMs - 200L) ->
            wordEndMs + 150L
          nextBoundaryMs != null -> (nextBoundaryMs - endPaddingTrimMs).coerceAtLeast(current.timeMs + 500L)
          trackDurationMs != null && trackDurationMs > current.timeMs -> trackDurationMs
          else -> current.timeMs + 4_000L
        }

      val cappedEndMs =
        candidateEndMs
          .coerceAtMost(current.timeMs + maxLineDurationMs)
          .let { end ->
            if (trackDurationMs != null && trackDurationMs > current.timeMs) min(end, trackDurationMs) else end
          }
          .coerceAtLeast(current.timeMs + 500L)

      result.add(
        ShadowingLine(
          text = current.text,
          startMs = current.timeMs,
          endMs = cappedEndMs,
          words = current.words,
        ),
      )
    }

    return result
  }

  fun hasPotentialTimestamps(rawLyrics: String?): Boolean {
    if (rawLyrics.isNullOrBlank()) return false
    return lineTimestampRegex.containsMatchIn(rawLyrics) ||
      rawLyrics.contains("<p begin", ignoreCase = true)
  }

  private fun parseEnhancedWords(rawContent: String, globalOffsetMs: Long = 0L): List<ShadowingWord> {
    val matches = wordTimestampRegex.findAll(rawContent).toList()
    if (matches.isEmpty()) return emptyList()
    return buildList {
      for (i in matches.indices) {
        val m = matches[i]
        val start = (parseTimeToken(m.groupValues[1], m.groupValues[2], m.groupValues[3]) - globalOffsetMs).coerceAtLeast(0L)
        val textStart = m.range.last + 1
        val textEnd = matches.getOrNull(i + 1)?.range?.first ?: rawContent.length
        val token = rawContent.substring(textStart, textEnd).replace(inlineMetaTagRegex, "").trim()
        if (token.isEmpty()) continue
        val nextStart =
          matches.getOrNull(i + 1)?.let { n ->
            (parseTimeToken(n.groupValues[1], n.groupValues[2], n.groupValues[3]) - globalOffsetMs).coerceAtLeast(0L)
          }
        add(ShadowingWord(text = token, startMs = start, endMs = nextStart))
      }
    }
  }

  private fun parseTimeToken(minutes: String, seconds: String, fraction: String): Long {
    val minVal = minutes.toLongOrNull() ?: 0L
    val secVal = seconds.toLongOrNull() ?: 0L
    val fracMs =
      when (fraction.length) {
        0 -> 0L
        1 -> (fraction.toLongOrNull() ?: 0L) * 100L
        2 -> (fraction.toLongOrNull() ?: 0L) * 10L
        else -> fraction.take(3).toLongOrNull() ?: 0L
      }
    return (minVal * 60_000L) + (secVal * 1_000L) + fracMs
  }
}
