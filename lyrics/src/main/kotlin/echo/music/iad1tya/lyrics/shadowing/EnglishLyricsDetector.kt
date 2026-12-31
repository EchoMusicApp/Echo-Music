package echo.music.iad1tya.lyrics.shadowing

import java.text.Normalizer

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
      "i", "me", "my", "mine", "you", "your", "yours", "we", "us", "our", "they", "them", "their",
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
      "soldier", "battles", "battle", "africa", "pick", "yourself", "myself", "himself", "herself", "dust", "stand", "rise", "pressure", "moment", "believe", "ready",
      "play", "stop", "start", "leave", "turn", "bring", "put", "wait", "think", "thought", "made", "said", "told", "felt", "found", "lost", "done", "real", "true", "close",
      "far", "high", "low", "fast", "slow", "hard", "soft", "sweet", "cold", "hot", "warm", "free", "safe", "alone", "together", "forever", "tonight", "today", "tomorrow", "yesterday",
      "gold", "golden", "silver", "california", "arizona", "fade", "fades", "dream", "dreams", "shadow", "shadows", "broken", "sleep", "memories", "remember", "forget", "breath", "breathe",
      "touch", "kiss", "miss", "wish", "hope", "hurt", "cry", "smile", "laugh", "fly", "shine", "burn", "wild", "young", "beautiful", "better", "nothing", "everything", "something", "someone", "anyone", "everyone",
    )

  // High-confidence Hinglish / romanized Hindi words
  private val romanizedHindiWords =
    setOf(
      "hai", "hain", "nahi", "nahin", "mera", "meri", "mere", "tera", "teri", "tere",
      "kya", "kyun", "kyon", "dil", "pyaar", "pyar", "zindagi", "yaad", "yaadein",
      "aankhein", "aankhon", "tum", "tumhe", "tumko", "tujhe", "tujhko", "mujhe", "mujhko",
      "humein", "koi", "kuch", "aur", "bahut", "bohat", "saath", "sath",
      "jaan", "jaanu", "duniya", "khwab", "khwaab", "sapne", "raat", "mohabbat", "ishq",
      "bewafa", "sanam", "yaara", "yaar", "kaise", "kaisi", "aaja", "jaana", "raho", "raha", "rahi",
      "hua", "hui", "kabhi", "abhi", "hona", "karna", "karte", "lagta", "lagti", "suno",
      "dekho", "sirf", "magar", "lekin", "phir", "fir", "bhi", "toh", "mein",
      "yeh", "woh", "apna", "apni", "apne", "dhadkan", "khushi", "gham", "dua",
      "sajna", "chahun", "chahta", "chahti", "jaise", "waise", "kahan", "yahan", "wahan",
      "tujhse", "mujhse", "humse", "kyunki", "baatein", "baat", "waqt", "khuda",
      "chalte", "jeena", "marna", "roya", "hansa", "hasna", "milna",
    )

  // Words that are also valid English words ("main", "mile", "par", "pal", "hum") — only count with another Hindi hit
  private val weakHindiWords = setOf("main", "mile", "par", "pal", "hum")

  // Expanded Spanish / French / Portuguese / German / chant markers (ascii-folded; excludes English homographs)
  private val otherRomanizedNonEnglishWords =
    setOf(
      // Spanish (matched after diacritic folding so corazón->corazon, qué->que, estás->estas)
      "que", "como", "pero", "porque", "por", "para", "una", "uno", "unos", "unas",
      "los", "las", "del", "el", "es", "en", "de", "lo", "esto", "esta", "este", "estos", "estas",
      "eso", "esa", "ese", "todo", "toda", "todos", "nada", "algo", "aqui", "alli", "alla", "ahora",
      "nunca", "siempre", "cuando", "donde", "quien", "mas", "muy", "bien",
      "voy", "vas", "vamos", "soy", "eres", "somos", "estoy", "tengo", "tiene", "tienen",
      "quiero", "quiere", "puedo", "puede", "siento", "dame", "dale", "mira", "oye", "ven", "vive",
      "baila", "bailando", "canta", "corazon", "amor", "vida", "noche", "dia", "mundo", "fuego",
      "alma", "cielo", "tiempo", "calle", "fiesta", "beso", "besos", "cuerpo", "ojos", "manos",
      "contigo", "conmigo", "mami", "papi", "chica", "loco", "loca", "bueno", "buena", "bonito", "bonita",
      "lindo", "linda", "suave", "lento", "despacito", "cuello", "respirar", "tu", "su", "te", "se", "nos",
      "gente", "mismo", "misma", "verdad", "otra", "otro", "poco", "mucho", "nuestro", "nuestra",
      "llego", "hora", "sigue", "sigueme", "ritmo", "calor", "sol", "luna", "tierra", "sabor", "verano",
      "espera", "escucha", "mueve", "salta", "caminar", "sentir", "amar", "llorar", "olvidar", "recordar",
      "volver", "hablar", "decir", "hacer", "poder", "saber", "querer", "tener", "estar", "ser", "manana",
      // Non-English song chants (e.g. Waka Waka / Zangalewa)
      "tsamina", "samina", "mina", "zangalewa", "waka", "anawa", "aawa", "dja", "waka-waka",
      // French / German / Portuguese
      "je", "nous", "vous", "est", "sont", "avec", "pour", "dans", "pas", "une", "des", "mon", "ton", "oui", "bonjour", "merci",
      "ich", "und", "nicht", "aber", "mein", "dein", "wie", "bist",
      "nao", "voce", "meu", "minha", "com", "isso", "mais",
    )

  // Words that can appear in English lyrics/slang — only count when paired with a strong foreign marker
  private val weakForeignMarkers = setOf("solo", "sola", "eh", "si", "yo", "mal", "mi", "la", "playa")

  private val accentedNonEnglishRegex = Regex("""[áéíóúñü¿¡àèìòùâêîôûçãõß]""", RegexOption.IGNORE_CASE)
  private val combiningMarksRegex = Regex("""\p{Mn}+""")
  private val englishSuffixRegex = Regex("""^[a-z]+(ing|ed|ly|tion|sion|ment|ness|ful|less|n't|'ll|'ve|'re|'m|'d)$""")

  private fun foldAccents(input: String): String =
    Normalizer.normalize(input, Normalizer.Form.NFD).replace(combiningMarksRegex, "")

  private fun tokenizeFolded(text: String): List<String> =
    Regex("""[A-Za-z']+""")
      .findAll(foldAccents(text).lowercase())
      .map { it.value.trim('\'') }
      .filter { it.isNotEmpty() }
      .toList()

  private fun countEnglishHits(tokens: List<String>): Int =
    tokens.count { it in commonEnglishWords || (it.length >= 5 && englishSuffixRegex.matches(it)) }

  /**
   * Returns true if an individual lyric line is predominantly English.
   * Rejects Devanagari/non-Latin, Hinglish, Spanish (both accented like "Baby, qué bonito" and
   * unaccented like "Porque esto es Africa"), and foreign chants (like "Tsamina mina, eh, eh")
   * so TTS passes over them while allowing English lines containing "solo", "eh", "main", or "pal".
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

    val tokens = tokenizeFolded(trimmed)
    if (tokens.isEmpty()) return true

    val englishHits = countEnglishHits(tokens)
    val strongHindiHits = tokens.count { it in romanizedHindiWords }
    val weakHindiHits = tokens.count { it in weakHindiWords }
    val hindiHits = strongHindiHits + weakHindiHits
    val strongOtherHits = tokens.count { it in otherRomanizedNonEnglishWords }
    val weakOtherHits = tokens.count { it in weakForeignMarkers }
    val otherHits = strongOtherHits + weakOtherHits
    val hasStrongAccent = accentedNonEnglishRegex.containsMatchIn(trimmed)

    // Clear Hinglish / Hindi line (ambiguous English words like "main"/"pal" require a strong Hindi marker too)
    if (strongHindiHits >= 2 || (hindiHits >= 2 && strongHindiHits >= 1) || (strongHindiHits >= 1 && englishHits == 0)) {
      return false
    }

    // Clear Spanish / French / Portuguese / German / chant line
    // (including accented mixed lines like "Baby, qué bonito" where strongOtherHits >= 1 + accent)
    if (strongOtherHits >= 2 && strongOtherHits >= englishHits) return false
    if (otherHits >= 2 && strongOtherHits >= 1 && otherHits >= englishHits) return false
    if (strongOtherHits >= 1 && englishHits == 0) return false
    if (hasStrongAccent && englishHits == 0) return false
    if (hasStrongAccent && strongOtherHits >= 1) return false

    // Positive-English safeguard for longer unaccented foreign lines without common English words or suffixes
    if (tokens.size >= 4 && englishHits == 0) {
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

    val tokens = tokenizeFolded(joined)

    // Exclude symbol-only and pure Latin filler lines (so two "Oh yeah" / "♪" lines cannot bypass blocking),
    // while keeping non-Latin script lines (Devanagari/CJK/Cyrillic/etc.) as substantive non-English lines.
    val substantiveLines = nonEmpty.filter { line ->
      val lineTokens = tokenizeFolded(line)
      val letterCount = line.count { it.isLetter() }
      letterCount >= 2 && (lineTokens.isEmpty() || !SentenceGrouper.isVocalizationOnly(line))
    }
    val positiveEnglishLines = substantiveLines.count { line ->
      val lineTokens = tokenizeFolded(line)
      lineTokens.isNotEmpty() && isEnglishLine(line) && countEnglishHits(lineTokens) >= 1
    }
    val englishLineRatio =
      if (substantiveLines.isEmpty()) 1f else positiveEnglishLines.toFloat() / substantiveLines.size

    if ((devanagariCount >= 8 || (totalLetters > 0 && nonLatinLetters.toFloat() / totalLetters >= 0.45f)) &&
      englishLineRatio < 0.25f
    ) {
      return DetectionResult(
        isEnglish = false,
        reason = "This song is not in English. Future updates will support additional languages.",
      )
    }

    val hindiHits = tokens.filter { it in romanizedHindiWords || it in weakHindiWords }
    val distinctStrongHindi = tokens.filter { it in romanizedHindiWords }.toSet().size
    val englishHits = countEnglishHits(tokens)
    val otherHits = tokens.filter { it in otherRomanizedNonEnglishWords || it in weakForeignMarkers }
    val distinctOtherHits = otherHits.toSet().size
    val distinctStrongOther = tokens.count { it in otherRomanizedNonEnglishWords }

    if (substantiveLines.isEmpty() || (tokens.size < 3 && distinctStrongHindi == 0 && distinctStrongOther == 0)) {
      return DetectionResult(isEnglish = true)
    }

    val hindiRatio = hindiHits.size.toFloat() / tokens.size
    val englishRatio = englishHits.toFloat() / tokens.size
    val otherRatio = otherHits.size.toFloat() / tokens.size

    if ((distinctStrongHindi >= 4 || (hindiRatio >= 0.12f && distinctStrongHindi >= 2)) && englishLineRatio < 0.35f) {
      return DetectionResult(
        isEnglish = false,
        reason = "This song appears to be in Hindi/Hinglish. Shadowing Practice currently supports English songs only — additional languages will come in future updates.",
      )
    }

    if (
      (distinctOtherHits >= 4 && otherRatio >= 0.18f && positiveEnglishLines < 2 && englishRatio < 0.15f) ||
        (tokens.size in 3..10 && distinctStrongOther >= 2 && englishHits == 0 && positiveEnglishLines == 0)
    ) {
      return DetectionResult(
        isEnglish = false,
        reason = "This song does not appear to be in English. Future updates will support additional languages.",
      )
    }

    if (tokens.size >= 18 && englishRatio < 0.10f && positiveEnglishLines < 2) {
      return DetectionResult(
        isEnglish = false,
        reason = "This song does not appear to be in English. Future updates will support additional languages.",
      )
    }

    return DetectionResult(isEnglish = true)
  }
}
