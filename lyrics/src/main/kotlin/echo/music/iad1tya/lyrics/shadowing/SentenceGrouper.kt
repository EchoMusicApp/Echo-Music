package echo.music.iad1tya.lyrics.shadowing

/**
 * Groups short consecutive [ShadowingLine] entries into fuller lyrical sentences so learners hear
 * complete thoughts instead of chopped phrases.
 */
object SentenceGrouper {

  private val strongEndingRegex = Regex("""[.!?…]["')\]”’]*$""")
  private val continuationStartRegex =
    Regex(
      """^(and|but|or|so|that|which|who|where|when|like|to|of|in|on|at|for|with|from|into|until|cause|'cause|because)\b""",
      RegexOption.IGNORE_CASE,
    )

  fun group(lines: List<ShadowingLine>, config: ShadowingConfig): List<ShadowingSentence> {
    if (lines.isEmpty()) return emptyList()

    if (!config.groupSentences) {
      return lines.mapIndexed { index, line ->
        buildSentence(index, listOf(line), config.expandContractionsForTts)
      }
    }

    val sentences = mutableListOf<ShadowingSentence>()
    var buffer = mutableListOf<ShadowingLine>()

    for (line in lines) {
      if (buffer.isEmpty()) {
        buffer.add(line)
        continue
      }

      val prev = buffer.last()
      val gapMs = (line.startMs - prev.endMs).coerceAtLeast(0L)
      val proposedDurationMs = line.endMs - buffer.first().startMs
      val prevEndsSentence = strongEndingRegex.containsMatchIn(prev.text.trim())
      val prevTextHasPunctuation = prev.text.trim().endsWith(',') || prev.text.trim().endsWith(';')
      val nextLooksLikeContinuation = continuationStartRegex.containsMatchIn(line.text.trim())
      val bufferWordCount = buffer.sumOf { it.text.split(Regex("\\s+")).count { w -> w.isNotEmpty() } }
      val currentWordCount = line.text.split(Regex("\\s+")).count { it.isNotEmpty() }

      val shouldSplit =
        prevEndsSentence ||
          gapMs > config.maxSentenceGapMs ||
          buffer.size >= config.maxLinesPerSentence ||
          proposedDurationMs > config.maxSentenceDurationMs ||
          (bufferWordCount + currentWordCount > 20) ||
          (buffer.size >= 2 && !prevTextHasPunctuation && !nextLooksLikeContinuation)

      if (shouldSplit) {
        sentences.add(buildSentence(sentences.size, buffer, config.expandContractionsForTts))
        buffer = mutableListOf(line)
      } else {
        buffer.add(line)
      }
    }

    if (buffer.isNotEmpty()) {
      sentences.add(buildSentence(sentences.size, buffer, config.expandContractionsForTts))
    }

    return sentences
  }

  private fun buildSentence(
    id: Int,
    lines: List<ShadowingLine>,
    expandContractions: Boolean,
  ): ShadowingSentence {
    val sungText = lines.joinToString(" ") { it.text.trim() }.replace(Regex("""\s+"""), " ").trim()
    val normalized = SpokenTextNormalizer.normalize(sungText, expandContractions)
    val startMs = lines.first().startMs
    val endMs = lines.last().endMs.coerceAtLeast(startMs + 500L)

    return ShadowingSentence(
      id = id,
      lines = lines.toList(),
      sungText = sungText,
      spokenText = normalized.spokenText,
      replacements = normalized.replacements,
      startMs = startMs,
      endMs = endMs,
    )
  }
}
