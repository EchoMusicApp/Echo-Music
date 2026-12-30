package echo.music.iad1tya.lyrics.shadowing

/**
 * Groups short consecutive [ShadowingLine] entries into learner-friendly sentences while
 * optionally filtering out:
 * - Vocalization / ad-lib filler lines (e.g., "Ooh, ooh, ooh, ooh", "Aye, aye, aye")
 * - Duplicate / repeated lines & choruses (so learners aren't grilled on the exact same line 5x)
 */
object SentenceGrouper {

  data class GroupingResult(
    val sentences: List<ShadowingSentence>,
    val skippedVocalizationsCount: Int,
    val skippedDuplicatesCount: Int,
  )

  private val strongEndingRegex = Regex("""[.!?…]["')\]”’]*$""")
  private val continuationStartRegex =
    Regex(
      """^(and|but|or|so|that|which|who|where|when|like|to|of|in|on|at|for|with|from|into|until|cause|'cause|because)\b""",
      RegexOption.IGNORE_CASE,
    )

  private val vocalizationTokens =
    setOf(
      "ooh", "oh", "oooh", "ooo", "ah", "aah", "ahh", "eh", "ehh", "uh", "uhh", "um", "umm",
      "mm", "mmm", "hm", "hmm", "hmmm", "ha", "haa", "hah", "hey", "aye", "ay", "ayy", "ey",
      "yeah", "yea", "ya", "yah", "nah", "na", "la", "laa", "da", "doo", "ba", "bop", "sha",
      "woah", "whoa", "oohs", "whoaoh", "ohoh", "ohhh", "skrrt", "brr", "bow", "pow",
    )

  fun groupWithStats(lines: List<ShadowingLine>, config: ShadowingConfig): GroupingResult {
    if (lines.isEmpty()) return GroupingResult(emptyList(), 0, 0)

    val preset = config.sentenceLengthPreset
    val maxLines = if (config.groupSentences) preset.maxLines else 1
    val maxWords = preset.maxWords
    val maxDurationMs = preset.maxDurationMs

    var skippedVocalizations = 0
    val filteredLines =
      if (config.skipVocalizations) {
        lines.filter { line ->
          val isVocal = isVocalizationOnly(line.text)
          if (isVocal) skippedVocalizations++
          !isVocal
        }
      } else {
        lines
      }

    // Safety: if EVERY line looked like vocalization, keep original lines rather than showing blank
    val usableLines = if (filteredLines.isEmpty()) {
      skippedVocalizations = 0
      lines
    } else {
      filteredLines
    }

    val rawSentences = mutableListOf<ShadowingSentence>()
    if (!config.groupSentences || maxLines <= 1) {
      usableLines.forEachIndexed { index, line ->
        rawSentences.add(buildSentence(index, listOf(line), config.expandContractionsForTts))
      }
    } else {
      var buffer = mutableListOf<ShadowingLine>()
      for (line in usableLines) {
        if (buffer.isEmpty()) {
          buffer.add(line)
          continue
        }

        val prev = buffer.last()
        val gapMs = (line.startMs - prev.endMs).coerceAtLeast(0L)
        val proposedDurationMs = line.endMs - buffer.first().startMs
        val prevEndsSentence = strongEndingRegex.containsMatchIn(prev.text.trim())
        val prevHasComma = prev.text.trim().endsWith(',') || prev.text.trim().endsWith(';')
        val nextContinues = continuationStartRegex.containsMatchIn(line.text.trim())
        val bufferWordCount = countWords(buffer.joinToString(" ") { it.text })
        val currentWordCount = countWords(line.text)

        val shouldSplit =
          prevEndsSentence ||
            gapMs > config.maxSentenceGapMs ||
            buffer.size >= maxLines ||
            proposedDurationMs > maxDurationMs ||
            (bufferWordCount + currentWordCount > maxWords) ||
            (buffer.size >= 2 && !prevHasComma && !nextContinues)

        if (shouldSplit) {
          rawSentences.add(buildSentence(rawSentences.size, buffer, config.expandContractionsForTts))
          buffer = mutableListOf(line)
        } else {
          buffer.add(line)
        }
      }
      if (buffer.isNotEmpty()) {
        rawSentences.add(buildSentence(rawSentences.size, buffer, config.expandContractionsForTts))
      }
    }

    if (!config.skipRepeatedLines) {
      return GroupingResult(rawSentences, skippedVocalizations, 0)
    }

    val seenKeys = mutableSetOf<String>()
    val deduped = mutableListOf<ShadowingSentence>()
    var skippedDuplicates = 0

    for (sentence in rawSentences) {
      val key = dedupeKey(sentence.sungText)
      if (key.isEmpty()) continue
      if (seenKeys.add(key)) {
        deduped.add(sentence.copy(id = deduped.size))
      } else {
        skippedDuplicates++
      }
    }

    val finalSentences = if (deduped.isEmpty()) rawSentences else deduped
    return GroupingResult(
      sentences = finalSentences,
      skippedVocalizationsCount = skippedVocalizations,
      skippedDuplicatesCount = if (deduped.isEmpty()) 0 else skippedDuplicates,
    )
  }

  fun group(lines: List<ShadowingLine>, config: ShadowingConfig): List<ShadowingSentence> =
    groupWithStats(lines, config).sentences

  fun isVocalizationOnly(text: String): Boolean {
    val cleanedTokens =
      Regex("""[A-Za-z']+""")
        .findAll(text.lowercase())
        .map { it.value.trim('\'') }
        .filter { it.isNotEmpty() }
        .toList()
    if (cleanedTokens.isEmpty()) return true

    val vocalCount = cleanedTokens.count { token ->
      token in vocalizationTokens || isElongatedFiller(token)
    }
    if (vocalCount.toFloat() / cleanedTokens.size >= 0.75f) return true

    // Single short word repeated 3+ times (e.g. "run, run, run, run" or "ay ay ay")
    if (cleanedTokens.size >= 3 && cleanedTokens.toSet().size == 1 && cleanedTokens.first().length <= 4) {
      return true
    }

    return false
  }

  private fun isElongatedFiller(token: String): Boolean {
    // Matches "ooooh", "ahhhh", "ayeee", "yeahhh", "mmmm", etc.
    val collapsed = token.replace(Regex("""(.)\1+"""), "$1")
    return collapsed in setOf("oh", "ah", "eh", "uh", "hm", "m", "o", "a", "aye", "ay", "ey", "hey", "na", "la", "da", "wo", "wha")
  }

  private fun dedupeKey(text: String): String =
    text.lowercase()
      .replace(Regex("""[^a-z0-9'\s]"""), " ")
      .replace(Regex("""\s+"""), " ")
      .trim()

  private fun countWords(text: String): Int =
    text.split(Regex("""\s+""")).count { it.isNotBlank() }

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
