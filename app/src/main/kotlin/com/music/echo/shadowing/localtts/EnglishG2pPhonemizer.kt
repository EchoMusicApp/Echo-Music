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
      val map = HashMap<String, List<String>>(135_000)
      if (dictFile.exists()) {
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
      dictionary = map
    }
  }

  fun toIpa(text: String, forKokoro: Boolean): String {
    ensureLoaded()
    val dict = dictionary.orEmpty()
    val cleaned =
      text
        .replace('’', '\'')
        .replace('“', '"')
        .replace('”', '"')
        .replace(Regex("""\s+"""), " ")
        .trim()
    if (cleaned.isEmpty()) return ""

    val out = StringBuilder()
    var prevWasWord = false

    for (match in tokenRegex.findAll(cleaned)) {
      val token = match.value
      val isPunct = token.length == 1 && !token[0].isLetter() && token[0] != '\''
      if (isPunct) {
        out.append(token)
        prevWasWord = false
        continue
      }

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
