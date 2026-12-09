package echo.music.iad1tya.data.sources.extra

/**
 * Picks the search result that actually matches the requested track.
 *
 * The extra sources return a ranked list for a free-text query, and the top hit is not always the
 * song we asked for: JioSaavn ranks karaoke/instrumental uploads first, Monochrome can rank a remix
 * or cover above the original. Playing the first hit therefore plays the wrong track, so only a
 * candidate whose title and artist match is accepted. Covers/remixes/instrumentals are ignored
 * unless the requested title explicitly asks for one.
 */
internal object ExtraSourceMatcher {

  data class Candidate<T>(
    val title: String,
    val artists: List<String> = emptyList(),
    val variant: Boolean = false,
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

  private val BRACKET = Regex("""[(\[【「].*?[)\]】」]""")
  private val DASH_SUFFIX = Regex("""\s+-\s+.*$""")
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
    val wantsVariant = containsVariantWord(requestedTitle)

    val titleMatches =
      candidates.filter { candidate ->
        baseTitle(candidate.title) == wantedTitle &&
          (wantsVariant || (!candidate.variant && !containsVariantWord(candidate.title)))
      }
    if (titleMatches.isEmpty()) return null

    // When the request itself names a variant (e.g. a remix), prefer that variant over the
    // plain original instead of the other way around.
    val preferred =
      if (wantsVariant) {
        titleMatches.filter { containsVariantWord(it.title) }.ifEmpty { titleMatches }
      } else {
        titleMatches
      }

    if (wantedArtists.isEmpty()) return preferred.first().value

    fun artistOverlaps(candidate: Candidate<T>): Boolean =
      candidate.artists.any { candidateArtist ->
        val normalized = normalize(candidateArtist)
        normalized.isNotBlank() &&
          wantedArtists.any { wanted ->
            normalized == wanted || normalized.contains(wanted) || wanted.contains(normalized)
          }
      }

    return (preferred.firstOrNull(::artistOverlaps)
        ?: preferred.firstOrNull { it.artists.isEmpty() })
      ?.value
  }

  private fun baseTitle(raw: String): String =
    normalize(raw.replace(BRACKET, " ").replace(DASH_SUFFIX, " "))

  private fun normalize(raw: String): String =
    raw.lowercase().replace(NON_WORD, " ").replace(WHITESPACE, " ").trim()

  private fun splitArtists(raw: String): List<String> =
    raw
      .split(",", ";", "/", "&", " feat. ", " feat ", " ft. ", " ft ", " featuring ")
      .map { it.trim() }
      .filter { it.isNotEmpty() }

  private fun containsVariantWord(raw: String): Boolean {
    val padded = " ${normalize(raw)} "
    return VARIANT_WORDS.any { padded.contains(" $it ") }
  }
}
