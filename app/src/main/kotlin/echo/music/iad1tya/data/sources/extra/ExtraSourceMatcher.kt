package echo.music.iad1tya.data.sources.extra

/**
 * Picks the search result that actually matches the requested track.
 *
 * The extra sources return a ranked list for a free-text query, and the top hit is not always the
 * song we asked for: JioSaavn ranks karaoke/instrumental uploads first, Monochrome can rank a remix
 * or cover above the original. Playing the first hit therefore plays the wrong track, so only a
 * candidate whose title and artist match is accepted. Covers/remixes/instrumentals are ignored
 * unless the requested title explicitly asks for one.
 *
 * Version qualifiers are only read from the bracketed or dash-suffixed part of a title. A word that
 * is part of the song name, such as "Live" in "Live Your Life", is not treated as a live version.
 */
internal object ExtraSourceMatcher {

  data class Candidate<T>(
    val title: String,
    val artists: List<String> = emptyList(),
    val variantWords: Set<String> = emptySet(),
    val value: T,
  )

  private val VARIANT_WORDS =
    listOf(
      "instrumental",
      "karaoke",
      "cover",
      "remix",
      "reprise",
      "lofi",
      "lo fi",
      "slowed",
      "reverb",
      "sped up",
      "nightcore",
      "8d",
      "dance mix",
      "club mix",
      "extended",
      "acoustic",
      "live",
      "session",
      "demo",
      "tribute",
    )

  private val STOP_WORDS =
    setOf("the", "a", "an", "and", "feat", "ft", "featuring", "with", "from", "version", "of")

  private val BRACKET = Regex("""[(\[【「](.*?)[)\]】」]""")
  private val DASH_SUFFIX = Regex("""\s+-\s+(.+)$""")
  private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
  private val WHITESPACE = Regex("""\s+""")

  fun <T> pick(
    requestedTitle: String,
    requestedArtist: String,
    candidates: List<Candidate<T>>,
  ): T? {
    val wantedTitle = baseTitle(requestedTitle)
    if (wantedTitle.isBlank()) return null
    val wantedArtists = splitArtists(requestedArtist).map(::normalize).filter { it.isNotBlank() }
    val requestedFullArtist = normalize(requestedArtist)
    val requestedSegments = qualifierSegments(requestedTitle)
    val requestedQualifiers = requestedSegments.joinToString(" ")
    val requestedVariantWords = variantWordsIn(requestedQualifiers)
    val requestedDistinctive =
      distinctiveQualifierTokens(requestedSegments, requestedVariantWords)

    val preferred =
      candidates.filter { candidate ->
        if (baseTitle(candidate.title) != wantedTitle) return@filter false
        val candidateQualifiers = qualifierText(candidate.title)
        val candidateVariantWords =
          variantWordsIn(candidateQualifiers) + candidate.variantWords
        if (requestedVariantWords.isEmpty()) {
          candidateVariantWords.isEmpty()
        } else {
          candidateVariantWords.containsAll(requestedVariantWords) &&
            requestedDistinctive.all { token ->
              containsToken(
                "$candidateQualifiers ${candidateVariantWords.joinToString(" ")}",
                token,
              )
            }
        }
      }
    if (preferred.isEmpty()) return null
    if (wantedArtists.isEmpty()) return preferred.first().value

    fun artistMatches(candidate: Candidate<T>): Boolean {
      val candidateArtists = candidate.artists.map(::normalize).filter { it.isNotBlank() }
      if (candidateArtists.isEmpty()) return false
      return candidateArtists.any { it in wantedArtists || it == requestedFullArtist } ||
        candidateArtists.joinToString(" ") == requestedFullArtist
    }

    return (preferred.firstOrNull(::artistMatches)
        ?: preferred.firstOrNull { it.artists.isEmpty() })
      ?.value
  }

  private fun baseTitle(raw: String): String =
    normalize(raw.replace(BRACKET, " ").replace(DASH_SUFFIX, " "))

  private fun qualifierSegments(raw: String): List<String> {
    val bracketed = BRACKET.findAll(raw).map { it.groupValues[1] }
    val dashed = listOfNotNull(DASH_SUFFIX.find(raw)?.groupValues?.get(1)).asSequence()
    return (bracketed + dashed).map(::normalize).filter { it.isNotBlank() }.toList()
  }

  private fun qualifierText(raw: String): String = qualifierSegments(raw).joinToString(" ")

  private fun variantWordsIn(qualifier: String): Set<String> {
    if (qualifier.isBlank()) return emptySet()
    val padded = " $qualifier "
    return VARIANT_WORDS.filter { padded.contains(" $it ") }.toSet()
  }

  private fun distinctiveQualifierTokens(
    segments: List<String>,
    variantWords: Set<String>,
  ): Set<String> {
    val variantTokens = variantWords.flatMap { it.split(" ") }.toSet()
    // Credit-only segments such as "From <film>" describe the release, not the version.
    val qualifier = segments.filterNot { it.startsWith("from ") }.joinToString(" ")
    return qualifier.split(" ").filter {
      it.isNotBlank() && it !in variantTokens && it !in STOP_WORDS
    }.toSet()
  }

  private fun containsToken(text: String, token: String): Boolean =
    text.split(" ").contains(token)

  private fun normalize(raw: String): String =
    raw.lowercase().replace(NON_WORD, " ").replace(WHITESPACE, " ").trim()

  private fun splitArtists(raw: String): List<String> =
    raw
      .split(",", ";", "/", "&", " feat. ", " feat ", " ft. ", " ft ", " featuring ")
      .map { it.trim() }
      .filter { it.isNotEmpty() }
}
