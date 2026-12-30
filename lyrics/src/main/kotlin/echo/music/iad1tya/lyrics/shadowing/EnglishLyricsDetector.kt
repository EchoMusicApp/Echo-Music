package echo.music.iad1tya.lyrics.shadowing

/**
 * Lightweight, offline detector ensuring Shadowing Practice runs strictly on English songs
 * (rejecting Hindi/Devanagari, other non-Latin scripts, Hinglish, and romanized non-English songs).
 */
object EnglishLyricsDetector {

  data class DetectionResult(
    val isEnglish: Boolean,
    val reason: String? = null,
  )

  private val commonEnglishWords =
    setOf(
      "the", "a", "an", "and", "or", "but", "if", "so", "because", "cause",
      "i", "me", "my", "mine", "you", "your", "yours", "we", "us", "our", "they", "them", "their",
      "he", "him", "his", "she", "her", "it", "its", "this", "that", "these", "those",
      "is", "am", "are", "was", "were", "be", "been", "being",
      "have", "has", "had", "do", "does", "did", "will", "would", "can", "could", "should",
      "not", "no", "don't", "dont", "can't", "cant", "won't", "wont", "i'm", "im", "you're", "we're", "it's",
      "to", "of", "in", "on", "at", "for", "with", "from", "up", "out", "into", "over", "under", "about",
      "what", "when", "where", "why", "who", "how", "all", "just", "like", "know", "want", "wanna", "gonna",
      "love", "heart", "night", "day", "time", "life", "eyes", "way", "feel", "need", "go", "get", "got",
      "never", "always", "now", "here", "there", "down", "away", "back", "come", "see", "look", "say", "tell",
      "let", "make", "take", "keep", "stay", "hold", "baby", "one", "more", "too", "only", "still", "right",
    )

  // High-confidence Hinglish / romanized Hindi words that rarely occur in English songs
  private val romanizedHindiWords =
    setOf(
      "hai", "hain", "nahi", "nahin", "mera", "meri", "mere", "tera", "teri", "tere",
      "kya", "kyun", "kyon", "dil", "pyaar", "pyar", "zindagi", "yaad", "yaadein",
      "aankhein", "aankhon", "tum", "tumhe", "tumko", "tujhe", "tujhko", "mujhe", "mujhko",
      "hum", "humein", "koi", "kuch", "aur", "bahut", "bohat", "saath", "sath",
      "jaan", "jaanu", "duniya", "khwab", "khwaab", "sapne", "raat", "mohabbat", "ishq",
      "bewafa", "sanam", "yaara", "yaar", "kaise", "kaisi", "aaja", "jaana", "raho", "raha", "rahi",
      "hua", "hui", "kabhi", "abhi", "hona", "karna", "karte", "lagta", "lagti", "suno",
      "dekho", "sirf", "magar", "lekin", "phir", "fir", "bhi", "toh", "mein", "par",
      "yeh", "woh", "tera", "apna", "apni", "apne", "dhadkan", "khushi", "gham", "dua",
      "sajna", "chahun", "chahta", "chahti", "jaise", "waise", "kahan", "yahan", "wahan",
      "main", "tujhse", "mujhse", "humse", "kyunki", "baatein", "baat", "waqt", "khuda",
      "pal", "chalte", "jeena", "marna", "roya", "hansa", "hasna", "milna", "mile",
    )

  // Common Spanish / French / Portuguese / German markers to catch romanized non-English songs
  private val otherRomanizedNonEnglishWords =
    setOf(
      "que", "como", "pero", "porque", "por", "para", "con", "una", "uno", "los", "las", "corazon", "amor",
      "te", "quiero", "estoy", "eres", "noche", "vida", "sin", "mas", "muy", "mi", "tu", "su",
      "je", "tu", "nous", "vous", "est", "sont", "avec", "pour", "dans", "pas", "une", "des", "mon", "ton",
      "ich", "und", "nicht", "aber", "mein", "dein", "wie", "für", "fur", "bist", "bin",
      "não", "nao", "você", "voce", "meu", "minha", "com", "isso", "mais",
    )

  private val accentedNonEnglishRegex = Regex("""[áéíóúñü¿¡àèìòùâêîôûçãõß]""", RegexOption.IGNORE_CASE)

  /**
   * Returns true if an individual lyric line is predominantly English (or a short neutral phrase),
   * false when it is clearly Spanish/Hindi/French/non-Latin so mixed-language songs can play those
   * lines smoothly without English TTS or explanations.
   */
  fun isEnglishLine(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return true

    var totalLetters = 0
    var nonLatinLetters = 0
    var devanagariCount = 0
    for (ch in trimmed) {
      if (ch.isLetter()) {
        totalLetters++
        val block = Character.UnicodeBlock.of(ch)
        val isBasicLatin = ch in 'A'..'Z' || ch in 'a'..'z'
        if (!isBasicLatin) {
          if (block == Character.UnicodeBlock.DEVANAGARI) {
            devanagariCount++
            nonLatinLetters++
          } else if (
            block != Character.UnicodeBlock.LATIN_1_SUPPLEMENT &&
              block != Character.UnicodeBlock.LATIN_EXTENDED_A &&
              block != Character.UnicodeBlock.LATIN_EXTENDED_B
          ) {
            nonLatinLetters++
          }
        }
      }
    }

    if (devanagariCount >= 2 || (totalLetters > 0 && nonLatinLetters.toFloat() / totalLetters >= 0.25f)) {
      return false
    }

    val tokens =
      Regex("""[A-Za-z']+""")
        .findAll(trimmed.lowercase())
        .map { it.value.trim('\'') }
        .filter { it.isNotEmpty() }
        .toList()
    if (tokens.isEmpty()) return true

    val englishHits = tokens.count { it in commonEnglishWords }
    val hindiHits = tokens.count { it in romanizedHindiWords }
    val otherHits = tokens.count { it in otherRomanizedNonEnglishWords }
    val hasStrongAccent = accentedNonEnglishRegex.containsMatchIn(trimmed)

    // Clear Hinglish / Hindi line
    if (hindiHits >= 2 || (hindiHits >= 1 && englishHits == 0)) return false

    // Clear Spanish / French / Portuguese / German line (e.g., "Despacito, quiero respirar tu cuello")
    if (otherHits >= 2 && otherHits >= englishHits) return false
    if (otherHits >= 1 && englishHits == 0 && (hasStrongAccent || tokens.size <= 4)) return false
    if (hasStrongAccent && englishHits == 0) return false

    return true
  }

  /**
   * Song-level guard:
   * - Allows pure English songs.
   * - Allows mixed English + Spanish/foreign songs (non-English lines are played normally as
   *   `PLAY_ONLY_NON_ENGLISH` while English lines get full shadowing & explanations!).
   * - Blocks songs that are purely/overwhelmingly non-English (Hindi/Devanagari, Hinglish,
   *   pure Spanish/French/non-Latin) with a clear message.
   */
  fun evaluate(lines: List<String>): DetectionResult {
    val nonEmpty = lines.map { it.trim() }.filter { it.isNotEmpty() }
    if (nonEmpty.isEmpty()) return DetectionResult(isEnglish = true)

    val joined = nonEmpty.joinToString(" ")
    var totalLetters = 0
    var nonLatinLetters = 0
    var devanagariCount = 0

    for (ch in joined) {
      if (ch.isLetter()) {
        totalLetters++
        val block = Character.UnicodeBlock.of(ch)
        val isBasicLatin = ch in 'A'..'Z' || ch in 'a'..'z'
        if (!isBasicLatin) {
          if (block == Character.UnicodeBlock.DEVANAGARI) {
            devanagariCount++
            nonLatinLetters++
          } else if (
            block != Character.UnicodeBlock.LATIN_1_SUPPLEMENT &&
              block != Character.UnicodeBlock.LATIN_EXTENDED_A &&
              block != Character.UnicodeBlock.LATIN_EXTENDED_B
          ) {
            nonLatinLetters++
          }
        }
      }
    }

    val tokens =
      Regex("""[A-Za-z']+""")
        .findAll(joined.lowercase())
        .map { it.value.trim('\'') }
        .filter { it.isNotEmpty() }
        .toList()

    // Count substantive lines that look English vs non-English
    val substantiveLines = nonEmpty.filter { line ->
      Regex("""[A-Za-z']+""").findAll(line).count() >= 2 || line.any { !it.isWhitespace() }
    }
    val englishLineCount = substantiveLines.count { isEnglishLine(it) }
    val englishLineRatio =
      if (substantiveLines.isEmpty()) 1f else englishLineCount.toFloat() / substantiveLines.size

    // Pure / mostly non-Latin script (e.g. Hindi Devanagari, Korean, Japanese, Arabic)
    if ((devanagariCount >= 8 || (totalLetters > 0 && nonLatinLetters.toFloat() / totalLetters >= 0.45f)) &&
      englishLineRatio < 0.25f
    ) {
      return DetectionResult(
        isEnglish = false,
        reason = "This song is not in English. Future updates will support additional languages.",
      )
    }

    if (tokens.size < 6) {
      return DetectionResult(isEnglish = true)
    }

    val hindiHits = tokens.filter { it in romanizedHindiWords }
    val distinctHindiHits = hindiHits.toSet().size
    val englishHits = tokens.count { it in commonEnglishWords }
    val otherHits = tokens.filter { it in otherRomanizedNonEnglishWords }
    val distinctOtherHits = otherHits.toSet().size

    val hindiRatio = hindiHits.size.toFloat() / tokens.size
    val englishRatio = englishHits.toFloat() / tokens.size
    val otherRatio = otherHits.size.toFloat() / tokens.size

    // Only reject Hinglish if it dominates the song (not a song with 1-2 borrowed words)
    if ((distinctHindiHits >= 4 || (hindiRatio >= 0.12f && distinctHindiHits >= 2)) && englishLineRatio < 0.35f) {
      return DetectionResult(
        isEnglish = false,
        reason = "This song appears to be in Hindi/Hinglish. Shadowing Practice currently supports English songs only — additional languages will come in future updates.",
      )
    }

    // Only reject Spanish/French/etc. if there are practically NO English lines to practice
    if (distinctOtherHits >= 4 && otherRatio >= 0.18f && englishLineCount < 2 && englishRatio < 0.15f) {
      return DetectionResult(
        isEnglish = false,
        reason = "This song does not appear to be in English. Future updates will support additional languages.",
      )
    }

    if (tokens.size >= 18 && englishRatio < 0.10f && englishLineCount < 2) {
      return DetectionResult(
        isEnglish = false,
        reason = "This song does not appear to be in English. Future updates will support additional languages.",
      )
    }

    return DetectionResult(isEnglish = true)
  }
}
