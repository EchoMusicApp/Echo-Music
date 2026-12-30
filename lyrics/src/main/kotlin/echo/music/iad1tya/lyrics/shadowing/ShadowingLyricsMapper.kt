package echo.music.iad1tya.lyrics.shadowing

import echo.music.iad1tya.lyrics.LyricsEntry
import kotlin.math.min

/**
 * Converts Echo Music's shared [LyricsEntry] list (from any of the 9 lyric providers:
 * YouLyPlus, BetterLyrics, LRCLIB, KuGou, Paxsenix, SimpMusic, Unison, YouTube Subtitles,
 * YouTube Music) into bounded [ShadowingLine] clips.
 *
 * Uses word-level timestamps whenever supplied by TTML or enhanced LRC; blank/instrumental
 * entries act as end-time boundaries so guitar solos don't stretch the preceding clip.
 */
object ShadowingLyricsMapper {

  private val instrumentalOnlyRegex = Regex("""^[\s♪♫♩♬*•\-–—.~()\[\]]*$""")

  fun fromLyricsEntries(
    entries: List<LyricsEntry>,
    trackDurationMs: Long? = null,
    maxLineDurationMs: Long = 9_000L,
    endPaddingTrimMs: Long = 60L,
  ): List<ShadowingLine> {
    if (entries.isEmpty()) return emptyList()
    if (entries.none { it.time > 0L }) return emptyList()

    val sorted = entries.sortedBy { it.time }
    val result = mutableListOf<ShadowingLine>()

    for (i in sorted.indices) {
      val current = sorted[i]
      val cleanedText = current.text.trim()
      if (cleanedText.isEmpty() || instrumentalOnlyRegex.matches(cleanedText)) continue
      if (current.isBackground) continue

      val startMs = current.time.coerceAtLeast(0L)
      val nextBoundaryMs = sorted.getOrNull(i + 1)?.time?.takeIf { it > startMs }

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

      val wordDerivedEndMs = words.lastOrNull()?.endMs
      val candidateEndMs =
        when {
          wordDerivedEndMs != null && wordDerivedEndMs > startMs + 400L -> {
            if (nextBoundaryMs != null) {
              min(wordDerivedEndMs + 150L, nextBoundaryMs)
            } else {
              wordDerivedEndMs + 150L
            }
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
}
