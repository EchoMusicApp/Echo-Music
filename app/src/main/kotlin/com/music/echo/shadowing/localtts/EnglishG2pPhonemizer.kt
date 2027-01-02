package echo.music.iad1tya.shadowing.localtts

import java.io.File

/**
 * Pure-Kotlin English grapheme-to-phoneme (G2P) phonemizer backed by the downloaded CMUdict
 * pronunciation dictionary (`cmudict.dict`, ~135k words) with a lightweight rule-based fallback
 * for slang, contractions, or out-of-vocabulary words.
 *
 * Avoids bundling native `espeak-ng` C++ libraries while producing accurate IPA strings compatible
 * with both Piper (`en_US-lessac-medium`, etc.) and Kokoro-82M ONNX models.
 */
class EnglishG2pPhonemizer(private val dictFile: File) {

  @Volatile private var dictionary: Map<String, List<String>>? = null

  private val arpabetToPiperIpa =
    mapOf(
      "AA" to "ɑ",
      "AE" to "æ",
      "AH0" to "ə",
      "AH1" to "ʌ",
      "AH2" to "ʌ",
      "AH" to "ʌ",
      "AO" to "ɔ",
      "AW" to "aʊ",
      "AY" to "aɪ",
      "B" to "b",
      "CH" to "tʃ",
      "D" to "d",
      "DH" to "ð",
      "EH" to "ɛ",
      "ER0" to "ɚ",
      "ER1" to "ɜː",
      "ER2" to "ɜː",
      "ER" to "ɚ",
      "EY" to "eɪ",
      "F" to "f",
      "G" to "ɡ",
      "HH" to "h",
      "IH" to "ɪ",
      "IY" to "iː",
      "JH" to "dʒ",
      "K" to "k",
      "L" to "l",
      "M" to "m",
      "N" to "n",
      "NG" to "ŋ",
      "OW" to "oʊ",
      "OY" to "ɔɪ",
      "P" to "p",
      "R" to "ɹ",
      "S" to "s",
      "SH" to "ʃ",
      "T" to "t",
      "TH" to "θ",
      "UH" to "ʊ",
      "UW" to "uː",
      "V" to "v",
      "W" to "w",
      "Y" to "j",
      "Z" to "z",
      "ZH" to "ʒ",
    )

  private val arpabetToKokoroIpa =
    mapOf(
      "AA" to "ɑ",
      "AE" to "æ",
      "AH0" to "ə",
      "AH1" to "ʌ",
      "AH2" to "ʌ",
      "AH" to "ʌ",
      "AO" to "ɔ",
      "AW" to "W",
      "AY" to "I",
      "B" to "b",
      "CH" to "ʧ",
      "D" to "d",
      "DH" to "ð",
      "EH" to "ɛ",
      "ER0" to "ᵊr",
      "ER1" to "ɜɹ",
      "ER2" to "ɜɹ",
      "ER" to "ᵊr",
      "EY" to "A",
      "F" to "f",
      "G" to "ɡ",
      "HH" to "h",
      "IH" to "ɪ",
      "IY" to "i",
      "JH" to "ʤ",
      "K" to "k",
      "L" to "l",
      "M" to "m",
      "N" to "n",
      "NG" to "ŋ",
      "OW" to "O",
      "OY" to "Y",
      "P" to "p",
      "R" to "ɹ",
      "S" to "s",
      "SH" to "ʃ",
      "T" to "t",
      "TH" to "θ",
      "UH" to "ʊ",
      "UW" to "u",
      "V" to "v",
      "W" to "w",
      "Y" to "j",
      "Z" to "z",
      "ZH" to "ʒ",
    )

  private val tokenRegex = Regex("""[A-Za-z']+|[.,!?;:—\-()]""")

  fun ensureLoaded() {
    if (dictionary != null) return
    synchronized(this) {
      if (dictionary != null) return
      if (!dictFile.exists()) return
      val map = HashMap<String, List<String>>(135_000)
      runCatching {
        dictFile.forEachLine(Charsets.UTF_8) { raw ->
          val line = raw.trim()
          if (line.isEmpty() || line.startsWith(";;;")) return@forEachLine
          val spaceIdx = line.indexOf(' ')
          if (spaceIdx <= 0) return@forEachLine
          val wordRaw = line.substring(0, spaceIdx).lowercase()
          // Skip alternate pronunciations like "word(2)"
          if (wordRaw.contains('(')) return@forEachLine
          val phones = line.substring(spaceIdx + 1).trim().split(' ').filter { it.isNotEmpty() }
          if (phones.isNotEmpty()) {
            map.putIfAbsent(wordRaw, phones)
          }
        }
      }
      if (map.isNotEmpty()) {
        dictionary = map
      }
    }
  }

  private fun expandSymbolsAndNumbers(input: String): String {
    var s =
      input
        .replace(Regex("""\$([0-9,]+(?:\.[0-9]+)?)""")) { m ->
          val rawNum = m.groupValues[1].replace(",", "").toDoubleOrNull()
          if (rawNum != null) "${numberToWords(rawNum.toLong())} ${if (rawNum == 1.0) "dollar" else "dollars"}"
          else m.value
        }
        .replace(Regex("""(\d+)%""")) { m ->
          val n = m.groupValues[1].toLongOrNull()
          if (n != null) "${numberToWords(n)} percent" else m.value
        }
        .replace(Regex("""\b(\d{1,2})/(\d{1,2})\b""")) { m ->
          val a = m.groupValues[1].toLongOrNull()
          val b = m.groupValues[2].toLongOrNull()
          if (a != null && b != null) "${numberToWords(a)} ${numberToWords(b)}" else m.value
        }
        .replace("&", " and ")
    s =
      Regex("""\b\d{1,6}\b""").replace(s) { m ->
        val raw = m.value
        val n = raw.toLongOrNull() ?: return@replace raw
        if (raw.length == 4 && n in 1100L..2099L && n % 100L != 0L && n !in 2001L..2009L) {
          val hi = n / 100L
          val lo = n % 100L
          val loWords = if (lo < 10L) "oh ${numberToWords(lo)}" else numberToWords(lo)
          "${numberToWords(hi)} $loWords"
        } else {
          numberToWords(n)
        }
      }
    return s
  }

  private fun numberToWords(n: Long): String {
    if (n == 0L) return "zero"
    if (n < 0L) return "minus ${numberToWords(-n)}"
    val ones =
      arrayOf(
        "", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
        "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
        "seventeen", "eighteen", "nineteen",
      )
    val tens = arrayOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
    fun below1000(v: Long): String {
      val rem = v % 100L
      val h = v / 100L
      val tail =
        when {
          rem == 0L -> ""
          rem < 20L -> ones[rem.toInt()]
          rem % 10L == 0L -> tens[(rem / 10L).toInt()]
          else -> "${tens[(rem / 10L).toInt()]} ${ones[(rem % 10L).toInt()]}"
        }
      return when {
        h == 0L -> tail
        tail.isEmpty() -> "${ones[h.toInt()]} hundred"
        else -> "${ones[h.toInt()]} hundred $tail"
      }
    }
    return if (n >= 1000L) {
      val th = n / 1000L
      val rem = n % 1000L
      if (rem == 0L) "${below1000(th)} thousand" else "${below1000(th)} thousand ${below1000(rem)}"
    } else {
      below1000(n)
    }
  }

  fun toIpa(text: String, forKokoro: Boolean): String {
    ensureLoaded()
    val dict = dictionary.orEmpty()
    val cleaned =
      expandSymbolsAndNumbers(
        text
          .replace('’', '\'')
          .replace('“', '"')
          .replace('”', '"'),
      )
        .replace(Regex("""\s+"""), " ")
        .trim()
    if (cleaned.isEmpty()) return ""

    val out = StringBuilder()
    var prevWasWord = false

    for (match in tokenRegex.findAll(cleaned)) {
      val token = match.value
      val isPunct = token.length == 1 && !token[0].isLetter() && token[0] != '\''
      if (isPunct) {
        if (token == "-") {
          out.append(' ')
        } else {
          out.append(token)
        }
        prevWasWord = false
        continue
      }
      if (token.none { it.isLetter() }) continue

      if (out.isNotEmpty() && (prevWasWord || out.last().let { it != ' ' && it != '(' })) {
        out.append(' ')
      }

      val lower = token.lowercase().trim('-')
      val ipaWord =
        lookupWord(lower, dict, forKokoro)
          ?: lookupCompoundOrApostrophe(lower, dict, forKokoro)
          ?: fallbackRuleIpa(lower, forKokoro)
      out.append(ipaWord)
      prevWasWord = true
    }

    return out.toString().trim()
  }

  private fun lookupWord(
    word: String,
    dict: Map<String, List<String>>,
    forKokoro: Boolean,
  ): String? {
    val phones = dict[word] ?: return null
    return convertArpabet(phones, forKokoro)
  }

  private fun lookupCompoundOrApostrophe(
    word: String,
    dict: Map<String, List<String>>,
    forKokoro: Boolean,
  ): String? {
    if (word.endsWith("'s")) {
      val stem = word.dropLast(2)
      dict[stem]?.let { return convertArpabet(it, forKokoro) + "z" }
    }
    if (word.endsWith("in'")) {
      dict[word.dropLast(1) + "g"]?.let { return convertArpabet(it, forKokoro) }
    }
    if (word.startsWith("'")) {
      dict[word.drop(1)]?.let { return convertArpabet(it, forKokoro) }
    }
    return null
  }

  private fun convertArpabet(phones: List<String>, forKokoro: Boolean): String {
    val table = if (forKokoro) arpabetToKokoroIpa else arpabetToPiperIpa
    val sb = StringBuilder()
    for (p in phones) {
      val stress = p.lastOrNull()?.takeIf { it == '0' || it == '1' || it == '2' }
      val base = if (stress != null) p.dropLast(1) else p
      if (stress == '1') sb.append('ˈ')
      else if (stress == '2') sb.append('ˌ')
      val symbol = table[p] ?: table[base] ?: ""
      sb.append(symbol)
    }
    return sb.toString()
  }

  /**
   * Lightweight letter-to-sound fallback for rare slang or proper nouns absent from CMUdict.
   */
  private fun fallbackRuleIpa(word: String, forKokoro: Boolean): String {
    val sb = StringBuilder()
    var i = 0
    while (i < word.length) {
      val rem = word.substring(i)
      when {
        rem.startsWith("ch") -> { sb.append(if (forKokoro) "ʧ" else "tʃ"); i += 2 }
        rem.startsWith("sh") -> { sb.append("ʃ"); i += 2 }
        rem.startsWith("th") -> { sb.append("θ"); i += 2 }
        rem.startsWith("ng") -> { sb.append("ŋ"); i += 2 }
        rem.startsWith("ee") || rem.startsWith("ea") -> { sb.append(if (forKokoro) "i" else "iː"); i += 2 }
        rem.startsWith("oo") -> { sb.append(if (forKokoro) "u" else "uː"); i += 2 }
        rem.startsWith("qu") -> { sb.append("kw"); i += 2 }
        rem.startsWith("ph") -> { sb.append("f"); i += 2 }
        else -> {
          val ch = word[i]
          sb.append(
            when (ch) {
              'a' -> "æ"
              'c' -> if (i + 1 < word.length && word[i + 1] in "eiy") "s" else "k"
              'e' -> if (i == word.lastIndex && word.length > 2) "" else "ɛ"
              'g' -> "ɡ"
              'i' -> "ɪ"
              'j' -> if (forKokoro) "ʤ" else "dʒ"
              'o' -> "ɑ"
              'q' -> "k"
              'r' -> "ɹ"
              'u' -> "ʌ"
              'x' -> "ks"
              'y' -> if (i == 0) "j" else "i"
              '\'' -> ""
              else -> ch.toString()
            },
          )
          i += 1
        }
      }
    }
    return sb.toString()
  }

  fun clearMemory() {
    dictionary = null
  }
}
