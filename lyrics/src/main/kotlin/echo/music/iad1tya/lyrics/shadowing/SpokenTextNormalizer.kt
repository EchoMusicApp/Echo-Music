package echo.music.iad1tya.lyrics.shadowing

/**
 * Expands informal sung English contractions and reductions into standard English so Android TTS
 * pronounces them clearly and learners can see what the singer compressed.
 */
object SpokenTextNormalizer {

  private data class PhraseRule(
    val regex: Regex,
    val replacement: String,
    val displayNormal: String,
  )

  private val phraseRules =
    listOf(
      PhraseRule(Regex("""\b(wanna)\b""", RegexOption.IGNORE_CASE), "want to", "want to"),
      PhraseRule(Regex("""\b(gonna)\b""", RegexOption.IGNORE_CASE), "going to", "going to"),
      PhraseRule(Regex("""\b(gotta)\b""", RegexOption.IGNORE_CASE), "got to", "got to"),
      PhraseRule(Regex("""\b(kinda)\b""", RegexOption.IGNORE_CASE), "kind of", "kind of"),
      PhraseRule(Regex("""\b(sorta)\b""", RegexOption.IGNORE_CASE), "sort of", "sort of"),
      PhraseRule(Regex("""\b(outta)\b""", RegexOption.IGNORE_CASE), "out of", "out of"),
      PhraseRule(Regex("""\b(lemme)\b""", RegexOption.IGNORE_CASE), "let me", "let me"),
      PhraseRule(Regex("""\b(gimme)\b""", RegexOption.IGNORE_CASE), "give me", "give me"),
      PhraseRule(Regex("""\b(dunno)\b""", RegexOption.IGNORE_CASE), "do not know", "don't know"),
      PhraseRule(Regex("""\b(tryna)\b""", RegexOption.IGNORE_CASE), "trying to", "trying to"),
      PhraseRule(Regex("""\b(shoulda)\b""", RegexOption.IGNORE_CASE), "should have", "should have"),
      PhraseRule(Regex("""\b(woulda)\b""", RegexOption.IGNORE_CASE), "would have", "would have"),
      PhraseRule(Regex("""\b(coulda)\b""", RegexOption.IGNORE_CASE), "could have", "could have"),
      PhraseRule(Regex("""\b(musta)\b""", RegexOption.IGNORE_CASE), "must have", "must have"),
      PhraseRule(Regex("""\b(i'ma|imma)\b""", RegexOption.IGNORE_CASE), "I am going to", "I'm going to"),
      PhraseRule(Regex("""(?<!\w)(?:'cause|’cause|cuz|'cos|’cos)\b""", RegexOption.IGNORE_CASE), "because", "because"),
      PhraseRule(Regex("""(?<!\w)(?:'bout|’bout)\b""", RegexOption.IGNORE_CASE), "about", "about"),
      PhraseRule(Regex("""\b(y'all|y’all|ya'll|ya’ll|ya)\b""", RegexOption.IGNORE_CASE), "you", "you / you all"),
      PhraseRule(Regex("""(?<!\w)(?:'n'|’n’|n')(?!\w)""", RegexOption.IGNORE_CASE), "and", "and"),
      PhraseRule(Regex("""(?<!\w)('em|’em)(?!\w)""", RegexOption.IGNORE_CASE), "them", "them"),
      PhraseRule(Regex("""(?<!\w)(lil'|lil’)(?!\w)""", RegexOption.IGNORE_CASE), "little", "little"),
      PhraseRule(Regex("""(?<!\w)(til|’til|'til)(?!\w)""", RegexOption.IGNORE_CASE), "until", "until"),
    )

  private val aintAdverbs = "(?:just|really|still|even|never|also|already|sure|probably|always|definitely|certainly|honestly|truly)"
  private val aintWithISubjectRegex =
    Regex("""\b(I(?:\s+$aintAdverbs){0,2}\s+)(ain['’]t)(?!\w)""", RegexOption.IGNORE_CASE)
  private val aintWithPluralSubjectRegex =
    Regex("""\b((?:you|we|they)(?:\s+$aintAdverbs){0,2}\s+)(ain['’]t)(?!\w)""", RegexOption.IGNORE_CASE)
  private val aintFallbackRegex = Regex("""(?<!\w)(ain['’]t)(?!\w)""", RegexOption.IGNORE_CASE)

  private val gDroppingRegex = Regex("""\b([A-Za-z]{2,})in['’](?=\s|[.,!?;:\-]|$)""")
  private val musicSymbolsRegex = Regex("""[♪♫♩♬★☆]+""")
  private val repeatTagRegex = Regex("""\s*\(\s*x\s*\d+\s*\)\s*""", RegexOption.IGNORE_CASE)
  private val multiSpaceRegex = Regex("""\s+""")

  fun normalize(rawText: String, expandContractions: Boolean = true): NormalizedSpeech {
    val cleaned =
      rawText
        .replace(musicSymbolsRegex, " ")
        .replace(repeatTagRegex, " ")
        .replace('’', '\'')
        .replace(multiSpaceRegex, " ")
        .trim()

    if (!expandContractions || cleaned.isEmpty()) {
      return NormalizedSpeech(
        originalText = rawText.trim(),
        spokenText = cleaned,
        replacements = emptyList(),
      )
    }

    val replacements = linkedMapOf<String, String>()
    var result = cleaned

    for (rule in phraseRules) {
      result =
        rule.regex.replace(result) { match ->
          val sung = match.value
          val isYouAll = sung.equals("y'all", ignoreCase = true) || sung.equals("ya'll", ignoreCase = true)
          val normalDisplay =
            when {
              isYouAll -> "you all"
              sung.equals("ya", ignoreCase = true) -> "you"
              else -> rule.displayNormal
            }
          val replacementText =
            when {
              isYouAll -> "you all"
              sung.equals("ya", ignoreCase = true) -> "you"
              else -> rule.replacement
            }
          replacements.putIfAbsent(sung.lowercase(), "$sung→$normalDisplay")
          preserveLeadingCase(sung, replacementText)
        }
    }

    // Subject-aware "ain't" using capturing groups (avoids Java Pattern unbounded-lookbehind error)
    result =
      aintWithISubjectRegex.replace(result) { match ->
        val prefix = match.groupValues[1]
        val sung = match.groupValues[2]
        replacements.putIfAbsent(sung.lowercase(), "$sung→am not")
        prefix + preserveLeadingCase(sung, "am not")
      }
    result =
      aintWithPluralSubjectRegex.replace(result) { match ->
        val prefix = match.groupValues[1]
        val sung = match.groupValues[2]
        replacements.putIfAbsent(sung.lowercase(), "$sung→are not")
        prefix + preserveLeadingCase(sung, "are not")
      }
    result =
      aintFallbackRegex.replace(result) { match ->
        val sung = match.groupValues[1]
        replacements.putIfAbsent(sung.lowercase(), "$sung→isn't / am not / aren't")
        preserveLeadingCase(sung, "is not")
      }

    result =
      gDroppingRegex.replace(result) { match ->
        val stem = match.groupValues[1]
        val sung = match.value
        val expanded = "${stem}ing"
        replacements.putIfAbsent(sung.lowercase(), "$sung→$expanded")
        expanded
      }

    result = result.replace(multiSpaceRegex, " ").trim()

    val replacementList =
      replacements.values.map { encoded ->
        val parts = encoded.split("→", limit = 2)
        SpokenReplacement(sungForm = parts[0], normalForm = parts.getOrElse(1) { "" })
      }

    return NormalizedSpeech(
      originalText = rawText.trim(),
      spokenText = result,
      replacements = replacementList,
    )
  }

  private fun preserveLeadingCase(source: String, replacement: String): String {
    val firstLetter = source.firstOrNull { it.isLetter() } ?: return replacement
    return if (firstLetter.isUpperCase() && replacement.isNotEmpty()) {
      replacement.replaceFirstChar { it.uppercaseChar() }
    } else {
      replacement
    }
  }
}
