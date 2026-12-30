package echo.music.iad1tya.lyrics.shadowing

/**
 * Lightweight, offline detector keeping Shadowing Practice focused on English lines:
 * - Pure non-English / Hindi / Hinglish tracks are paused with a clear message.
 * - Mixed-language songs (e.g. *Waka Waka*, *Despacito*, bilingual pop) keep playing smoothly,
 *   tagging Spanish, chant, and other non-English lines as `PLAY_ONLY_NON_ENGLISH` so TTS never
 *   reads non-English lyrics aloud.
 */
object EnglishLyricsDetector {

  data class DetectionResult(
    val isEnglish: Boolean,
    val reason: String? = null,
  )

  private val commonEnglishWords =
    setOf(
      "the", "a", "an", "and", "or", "but", "if", "so", "because", "cause", "this", "that", "these", "those",
      "i", "me", "my", "mine", "you", "your", "yours", "we", "us", "our", "they", "them", "their", "them",
      "he", "him", "his", "she", "her", "hers", "it", "its", "what", "which", "who", "whom", "whose",
      "is", "am", "are", "was", "were", "be", "been", "being", "there", "here", "where", "when", "why", "how",
      "have", "has", "had", "do", "does", "did", "will", "would", "can", "could", "should", "shall", "may", "might", "must",
      "not", "no", "never", "always", "don't", "dont", "can't", "cant", "won't", "wont", "didn't", "isn't", "aren't",
      "i'm", "im", "i've", "i'll", "i'd", "you're", "you've", "you'll", "we're", "we've", "we'll", "they're", "it's", "that's", "she's", "he's", "there's",
      "to", "of", "in", "on", "at", "for", "with", "from", "by", "about", "into", "over", "under", "up", "down", "out", "off", "back", "away", "through", "again",
      "all", "just", "like", "know", "want", "wanna", "gonna", "gotta", "get", "got", "go", "going", "come", "coming", "make", "take", "give", "keep", "stay", "hold", "let",
      "love", "heart", "night", "day", "time", "life", "eyes", "way", "feel", "need", "see", "look", "say", "tell", "call", "try", "run", "fall", "walk", "dance", "sing",
      "now", "then", "still", "only", "more", "most", "some", "any", "every", "one", "two", "good", "bad", "right", "wrong", "left", "long", "little", "big", "new", "old",
      "baby", "babe", "girl", "boy", "man", "woman", "world", "home", "sky", "fire", "light", "dark", "dusk", "dawn", "sun", "moon", "rain", "star", "stars", "mind", "soul",
      "soldier", "battles", "battle", "africa", "pick", "yourself", "myself", "yourself", "himself", "herself", "dust", "stand", "rise", "pressure", "moment", "believe", "ready",
      "play", "stop", "start", "leave", "turn", "bring", "put", "wait", "think", "thought", "made", "said", "told", "felt", "found", "lost", "done", "real", "true", "close",
      "far", "high", "low", "fast", "slow", "hard", "soft", "sweet", "cold", "hot", "warm", "free", "safe", "alone", "together", "forever", "tonight", "today", "tomorrow", "yesterday",
    )

  // High-confidence Hinglish / romanized Hindi words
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
      "yeh", "woh", "apna", "apni", "apne", "dhadkan", "khushi", "gham", "dua",
      "sajna", "chahun", "chahta", "chahti", "jaise", "waise", "kahan", "yahan", "wahan",
      "main", "tujhse", "mujhse", "humse", "kyunki", "baatein", "baat", "waqt", "khuda",
      "pal", "chalte", "jeena", "marna", "roya", "hansa", "hasna", "milna", "mile",
    )

  // Expanded Spanish / French / Portuguese / German / chant markers (excludes English overlaps)
  private val otherRomanizedNonEnglishWords =
    setOf(
      // Spanish (accented & unaccented forms)
      "que", "como", "pero", "porque", "por", "para", "con", "una", "uno", "unos", "unas",
      "los", "las", "del", "el", "la", "es", "en", "de", "lo", "esto", "esta", "este", "estos", "estas",
      "eso", "esa", "ese", "todo", "toda", "todos", "nada", "algo", "aqui", "alli", "alla", "ahora",
      "nunca", "siempre", "cuando", "donde", "quien", "sin", "mas", "muy", "bien", "mal",
      "voy", "vas", "vamos", "soy", "eres", "somos", "estoy", "estas", "tengo", "tiene", "tienen",
      "quiero", "quiere", "puedo", "puede", "siento", "dame", "dale", "mira", "oye", "ven", "vive",
      "baila", "bailando", "canta", "corazon", "amor", "vida", "noche", "dia", "mundo", "fuego",
      "alma", "cielo", "tiempo", "playa", "calle", "fiesta", "beso", "besos", "cuerpo", "ojos", "manos",
      "solo", "sola", "contigo", "conmigo", "mami", "papi", "chica", "loco", "loca", "bueno", "buena",
      "lindo", "linda", "suave", "lento", "despacito", "cuello", "respirar", "mi", "tu", "su", "te", "se", "nos", "yo",
      "gente", "mismo", "misma", "noche", "verdad", "si", "otra", "otro", "poco", "mucho", "nuestro", "nuestra",
      "llego", "hora", "sigue", "sigueme", "ritmo", "calor", "sol", "luna", "tierra", "sabor", "verano",
      "espera", "escucha", "mueve", "salta", "caminar", "sentir", "amar", "llorar", "olvidar", "recordar",
      "volver", "hablar", "decir", "hacer", "poder", "saber", "querer", "tener", "estar", "ser",
      // Non-English song chants (e.g. Waka Waka / Zangalewa)
      "tsamina", "samina", "mina", "zangalewa", "waka", "anawa", "aawa", "eh", "dja", "waka-waka",
      // French / German / Portuguese
      "je", "nous", "vous", "est", "sont", "avec", "pour", "dans", "pas", "une", "des", "mon", "ton", "oui", "bonjour", "merci",
      "ich", "und", "nicht", "aber", "mein", "dein", "wie", "für", "fur", "bist", "bin",
      "não", "nao", "você", "voce", "meu", "minha", "com", "isso", "mais",
    )

  private val accentedNonEnglishRegex = Regex("""[áéíóúñü¿¡àèìòùâêîôûçãõß]""", RegexOption.IGNORE_CASE)

  /**
   * Returns true if an individual lyric line is predominantly English.
   * Rejects Devanagari/non-Latin, Hinglish, Spanish (even without accents like "Porque esto es Africa"),
   * and foreign chants (like "Tsamina mina, eh, eh" / "Tsamina mina zangalewa") so TTS passes over them.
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

    // Clear Spanish / French / Portuguese / German / chant line (e.g. "Porque esto es Africa", "Tsamina mina zangalewa")
    if (otherHits >= 2 && otherHits >= englishHits) return false
    if (otherHits >= 1 && englishHits == 0) return false
    if (hasStrongAccent && englishHits == 0) return false
    if (hasStrongAccent && otherHits >= 1) return false

    // Positive-English safeguard: if a multi-word line contains zero recognizable English grammar
    // or common vocabulary words (like foreign lyrics/chants without accents), pass over it.
    if (tokens.size >= 3 && englishHits == 0) {
      return false
    }

    return true
  }

  /**
   * Song-level guard:
   * - Allows pure English songs.
   * - Allows mixed English + Spanish/foreign songs (non-English lines play normally as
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

    val substantiveLines = nonEmpty.filter { line ->
      Regex("""[A-Za-z']+""").findAll(line).count() >= 2 || line.any { !it.isWhitespace() }
    }
    val englishLineCount = substantiveLines.count { isEnglishLine(it) }
    val englishLineRatio =
      if (substantiveLines.isEmpty()) 1f else englishLineCount.toFloat() / substantiveLines.size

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

    if ((distinctHindiHits >= 4 || (hindiRatio >= 0.12f && distinctHindiHits >= 2)) && englishLineRatio < 0.35f) {
      return DetectionResult(
        isEnglish = false,
        reason = "This song appears to be in Hindi/Hinglish. Shadowing Practice currently supports English songs only — additional languages will come in future updates.",
      )
    }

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
