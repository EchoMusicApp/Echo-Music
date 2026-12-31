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
    val nonEnglishFlowCount: Int = 0,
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
    if (lines.isEmpty()) return GroupingResult(emptyList(), 0, 0, 0)

    val preset = config.sentenceLengthPreset
    val maxLines = if (config.groupSentences) preset.maxLines else 1
    val maxWords = preset.maxWords
    val maxDurationMs = preset.maxDurationMs

    val rawSentences = mutableListOf<ShadowingSentence>()
    if (!config.groupSentences || maxLines <= 1) {
      lines.forEachIndexed { index, line ->
        rawSentences.add(buildSentence(index, listOf(line), config.expandContractionsForTts))
      }
    } else {
      var buffer = mutableListOf<ShadowingLine>()
      for (line in lines) {
        val lineIsVocal = config.skipVocalizations && isVocalizationOnly(line.text)
        val lineIsNonEnglish = !lineIsVocal && !EnglishLyricsDetector.isEnglishLine(line.text)

        if (lineIsVocal || lineIsNonEnglish) {
          if (buffer.isNotEmpty()) {
            rawSentences.add(buildSentence(rawSentences.size, buffer, config.expandContractionsForTts))
            buffer = mutableListOf()
          }
          // Keep vocalizations and non-English lines in exact chronological flow as standalone items
          rawSentences.add(buildSentence(rawSentences.size, listOf(line), config.expandContractionsForTts))
          continue
        }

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

    val seenKeys = mutableSetOf<String>()
    var vocalFlowCount = 0
    var duplicateFlowCount = 0
    var nonEnglishFlowCount = 0

    val tagged =
      rawSentences.mapIndexed { idx, sentence ->
        val isVocal = config.skipVocalizations && isVocalizationOnly(sentence.sungText)
        val isNonEnglish = !isVocal && !EnglishLyricsDetector.isEnglishLine(sentence.sungText)
        val key = dedupeKey(sentence.sungText)
        val isRepeat =
          config.skipRepeatedLines &&
            !isVocal &&
            !isNonEnglish &&
            key.isNotEmpty() &&
            !seenKeys.add(key)

        val mode =
          when {
            isVocal -> {
              vocalFlowCount++
              SentencePracticeMode.PLAY_ONLY_VOCALIZATION
            }
            isNonEnglish -> {
              nonEnglishFlowCount++
              SentencePracticeMode.PLAY_ONLY_NON_ENGLISH
            }
            isRepeat -> {
              duplicateFlowCount++
              SentencePracticeMode.PLAY_ONLY_REPEAT
            }
            else -> SentencePracticeMode.PRACTICE
          }

        sentence.copy(id = idx, practiceMode = mode)
      }

    // Safety: if every single sentence became vocalization-only, treat them as normal practice
    val finalSentences =
      if (tagged.isNotEmpty() && tagged.all { it.practiceMode == SentencePracticeMode.PLAY_ONLY_VOCALIZATION }) {
        vocalFlowCount = 0
        tagged.map { it.copy(practiceMode = SentencePracticeMode.PRACTICE) }
      } else {
        tagged
      }

    return GroupingResult(
      sentences = finalSentences,
      skippedVocalizationsCount = vocalFlowCount,
      skippedDuplicatesCount = duplicateFlowCount,
      nonEnglishFlowCount = nonEnglishFlowCount,
    )
  }

  fun group(lines: List<ShadowingLine>, config: ShadowingConfig): List<ShadowingSentence> =
    groupWithStats(lines, config).sentences

  fun isVocalizationOnly(text: String): Boolean {
    // Keep meaningful numeric lines such as "1999" or "24/7" as practice sentences
    if (text.any { it.isDigit() }) return false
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

    // Single short non-meaningful token repeated 3+ times (e.g. "ay ay ay"), keeping real English words
    // like "stay, stay, stay", "cry, cry, cry", "try, try, try", "home, home, home".
    if (cleanedTokens.size >= 3 && cleanedTokens.toSet().size == 1) {
      val word = cleanedTokens.first()
      if (word in vocalizationTokens || isElongatedFiller(word) || word.length <= 2) {
        return true
      }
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
