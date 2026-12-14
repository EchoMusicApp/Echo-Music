package com.music.echo.extensions

/**
 * Shared strict track-matching helper used by both [ExtensionManager] and
 * [echo.music.iad1tya.data.sources.extra.ExtraAudioSources] so catalogue searches never substitute
 * an unrelated song for the requested track.
 */
object TrackMatcher {
  data class MatchCandidate<T>(
    val item: T,
    val title: String,
    val artist: String,
    val durationSec: Int? = null,
  )

  private const val MIN_TOKEN_MATCH_LEN = 3
  private const val MAX_PREFIX_SUFFIX_LEN = 4

  private val QUALIFIER_TOKENS =
    setOf(
      "remix",
      "rmx",
      "remaster",
      "remastered",
      "live",
      "instrumental",
      "acoustic",
      "extended",
      "radio",
      "edit",
      "demo",
      "deluxe",
      "version",
      "sped",
      "slowed",
      "reverb",
      "cover",
      "karaoke",
      "mix",
      "unplugged",
    )

  private val VOCAL_ALTERING_QUALIFIERS = setOf("instrumental", "karaoke", "acapella", "cover")

  private val CREDIT_TOKENS = setOf("feat", "ft", "featuring", "prod")

  private val ALTERNATE_VERSION_TOKENS =
    setOf("instrumental", "karaoke", "cover", "slowed", "reverb", "sped")

  private val ARTIST_STOP_TOKENS =
    setOf("the", "and", "of", "with", "feat", "ft", "featuring", "prod", "vs")

  fun cleanTitleForSearch(title: String): String {
    return title
      .replace(Regex("(?i)\\s*\\((feat\\.|ft\\.|featuring)\\s+[^)]+\\)"), "")
      .replace(Regex("(?i)\\s*\\[(feat\\.|ft\\.|featuring)\\s+[^]]+\\]"), "")
      .replace(
        Regex(
          "(?i)\\s*-\\s*(official\\s+video|official\\s+audio|audio|video|lyric\\s+video)",
          RegexOption.IGNORE_CASE,
        ),
        "",
      )
      .replace(
        Regex(
          "(?i)\\s*\\((official\\s+video|official\\s+audio|audio|video|lyrics?)\\)",
          RegexOption.IGNORE_CASE,
        ),
        "",
      )
      .replace(
        Regex(
          "(?i)\\s*\\[(official\\s+video|official\\s+audio|audio|video|lyrics?)\\]",
          RegexOption.IGNORE_CASE,
        ),
        "",
      )
      .trim()
  }

  /**
   * Title and artist of an upload titled "Artist - Title", such as a fan upload under its channel's
   * name: the channel is not the artist, so matching it as given always fails.
   */
  fun uploadIdentity(title: String): Pair<String, String>? {
    val parts = cleanTitleForSearch(title).split(Regex("\\s+[-–—]\\s+"), limit = 2)
    if (parts.size != 2) return null
    val left = parts[0].trim()
    val right = parts[1].trim()
    if (left.isEmpty() || right.isEmpty()) return null
    return right to left
  }

  /**
   * Builds `(searchQuery, matchTitle, matchArtist)` triples for catalogue search, prioritizing the
   * cleaned title + primary artist, then the full title + artist, and finally swapped "Artist -
   * Title" upload identities.
   */
  fun buildSearchQueries(title: String, artist: String): List<Triple<String, String, String>> {
    val identities = buildList {
      add(title to artist)
      uploadIdentity(title)?.let { if (it !in this) add(it) }
    }
    return buildList {
      for ((wantTitle, wantArtist) in identities) {
        val cleanTitle = cleanTitleForSearch(wantTitle)
        val primaryArtist =
          wantArtist.split(",", "&", "•", ";", "/").firstOrNull()?.trim() ?: wantArtist
        val q1 = "$cleanTitle $primaryArtist".trim()
        add(Triple(q1, wantTitle, wantArtist))
        val q2 = "$wantTitle $wantArtist".trim()
        if (q2 != q1) add(Triple(q2, wantTitle, wantArtist))
      }
    }
  }

  fun <T> selectBestMatch(
    candidates: List<MatchCandidate<T>>,
    title: String,
    artist: String,
    durationMs: Long?,
  ): T? {
    if (candidates.isEmpty()) return null
    val wantQualifiers = tokenize(title).filter { it in QUALIFIER_TOKENS }.toSet()
    val wantClean = cleanTitleForSearch(title)
    val wantTokens = tokenize(wantClean)
    if (wantTokens.isEmpty()) return null
    val wantBase = wantTokens.filterNot { it in QUALIFIER_TOKENS || it in CREDIT_TOKENS }
    if (wantBase.isEmpty()) return null
    val wantCoreBase = coreTitleTokens(wantClean).ifEmpty { wantBase }
    val artistTokens = tokenize(artist)

    var best: T? = null
    var bestScore = Int.MIN_VALUE
    for (candidate in candidates) {
      if (candidate.title.isBlank()) continue
      val gotQualifiers = tokenize(candidate.title).filter { it in QUALIFIER_TOKENS }.toSet()
      val gotClean = cleanTitleForSearch(candidate.title)
      val gotTokens = tokenize(gotClean)
      if (gotTokens.isEmpty()) continue
      val gotBase = gotTokens.filterNot { it in QUALIFIER_TOKENS || it in CREDIT_TOKENS }
      if (gotBase.isEmpty()) continue
      val gotCoreBase = coreTitleTokens(gotClean).ifEmpty { gotBase }
      if (gotBase != wantBase && !wantCoreBase.all { core -> gotCoreBase.any { tokensMatch(core, it) } }) {
        continue
      }
      if (!coversAllTokens(gotBase, wantBase)) continue
      if (!wantQualifiers.all { wanted -> gotQualifiers.any { tokensMatch(it, wanted) } }) {
        continue
      }
      // Never substitute a vocal-less or cover rendition (e.g. instrumental, karaoke)
      // when the requested title did not ask for one.
      val unwantedVocalAltering =
        gotQualifiers.any { got ->
          got in VOCAL_ALTERING_QUALIFIERS && wantQualifiers.none { tokensMatch(got, it) }
        }
      if (unwantedVocalAltering) continue
      if (
        (gotQualifiers - wantQualifiers).any { got ->
          ALTERNATE_VERSION_TOKENS.any { tokensMatch(got, it) }
        }
      ) {
        continue
      }
      val artistMatched = artistMatches(artistTokens, tokenize(candidate.artist))
      if (artistTokens.isNotEmpty() && !artistMatched) continue

      var score =
        if (gotBase == wantBase) 100
        else
          (gotBase.count { got -> wantBase.any { tokensMatch(got, it) } }.toFloat() /
              maxOf(gotBase.size, wantBase.size) * 60)
            .toInt()
      if (artistMatched) score += 60
      if (gotQualifiers == wantQualifiers) score += 20
      else if (wantQualifiers.isEmpty()) score -= gotQualifiers.size * 5
      val dur = candidate.durationSec
      if (durationMs != null && durationMs > 0 && dur != null && dur > 0) {
        val diffMs = kotlin.math.abs(dur * 1000L - durationMs)
        if (diffMs <= 8_000L) score += 10 else if (diffMs <= 20_000L) score += 3
      }
      if (score > bestScore) {
        bestScore = score
        best = candidate.item
      }
    }
    return best
  }

  private fun normalizeForMatch(value: String): String =
    value.lowercase().replace(Regex("[\\p{Punct}]"), " ").replace(Regex("\\s+"), " ").trim()

  private fun tokenize(value: String): List<String> =
    normalizeForMatch(value).split(" ").filter { it.isNotBlank() }

  private fun coreTitleTokens(cleanTitle: String): List<String> {
    val stripped =
      cleanTitle.replace(Regex("(?:\\s*(?:\\([^)]*\\)|\\[[^]]*\\]))+\\s*$"), "").trim()
    return tokenize(stripped).filterNot { it in QUALIFIER_TOKENS || it in CREDIT_TOKENS }
  }

  private fun artistMatches(want: List<String>, got: List<String>): Boolean {
    val wantSig = want.filter { it.length >= 2 && it !in ARTIST_STOP_TOKENS }
    val gotSig = got.filter { it.length >= 2 && it !in ARTIST_STOP_TOKENS }
    if (wantSig.isEmpty() || gotSig.isEmpty()) return false
    return wantSig.any { it in gotSig }
  }

  private fun coversAllTokens(shorter: List<String>, longer: List<String>): Boolean {
    if (shorter.isEmpty() || longer.isEmpty()) return false
    val (fewer, more) = if (shorter.size <= longer.size) shorter to longer else longer to shorter
    return fewer.all { token -> more.any { tokensMatch(token, it) } }
  }

  private fun tokensMatch(a: String, b: String): Boolean {
    if (a == b) return true
    val shorter = if (a.length <= b.length) a else b
    val longer = if (a.length <= b.length) b else a
    if (shorter.length < MIN_TOKEN_MATCH_LEN) return false
    return longer.startsWith(shorter) && longer.length - shorter.length <= MAX_PREFIX_SUFFIX_LEN
  }
}
