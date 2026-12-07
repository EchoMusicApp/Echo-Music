package com.music.echo.ui.screens.wrapped

import echo.music.iad1tya.db.entities.EventWithSong
import echo.music.iad1tya.db.entities.PlaylistSongMap
import echo.music.iad1tya.db.entities.Song
import echo.music.iad1tya.utils.EpisodeProgress
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Release-year signal attached to a streamed song for Listening Age (#1006). */
data class TrackReleaseSignal(
  val title: String,
  val artistName: String,
  val releaseYear: Int?,
  val playTimeMs: Long,
)

/** Behavioral metrics computed over a user's Wrapped range. */
data class ListeningHabitMetrics(
  val totalMinutes: Long,
  val totalPlays: Int,
  val uniqueSongsCount: Int,
  val uniqueArtistsCount: Int,
  val uniqueAlbumsCount: Int,
  val totalGenresCount: Int,
  val activeDaysCount: Int,
  val longestStreakDays: Int,
  val peakHour: Int,
  val nightShare: Float,
  val morningShare: Float,
  val topArtistShare: Float,
  val top3SongsShare: Float,
  val newArtistsCount: Int,
  val skipRatio: Float,
  val podcastMinutes: Long,
)

data class CircadianSummary(
  val activeDaysCount: Int,
  val longestStreakDays: Int,
  val peakHour: Int,
  val peakTimeOfDayLabel: String,
  val peakMonthLabel: String,
  val nightShare: Float,
  val morningShare: Float,
)

/**
 * Pure JVM analytics engine for Echo Music Wrapped (#1010) and Listening Age (#1006). No Android
 * framework dependencies so all logic can be deterministically verified in unit tests.
 */
object WrappedAnalytics {

  private const val MIN_VALID_RELEASE_YEAR = 1945
  private const val FORMATIVE_AGE = 19
  private const val MIN_LISTENING_AGE = 16
  private const val MAX_LISTENING_AGE = 85

  private val IGNORED_LASTFM_TAGS =
    setOf(
      "seen live",
      "favorites",
      "favourite",
      "favorite",
      "awesome",
      "under 2000 listeners",
      "spotify",
      "youtube",
      "all",
      "music",
      "good music",
      "love",
      "amazing",
      "best",
      "beautiful",
    )

  private val GENRE_KEYWORD_RULES: List<Pair<String, List<String>>> =
    listOf(
      "Lo-Fi Chill" to listOf("lofi", "lo-fi", "chillhop", "chillout", "study beats", "slowed"),
      "Phonk" to listOf("phonk", "drift phonk", "memphis"),
      "Hip-Hop & Rap" to listOf("hip hop", "hip-hop", "rap", "trap", "drill", "boom bap", "grime"),
      "Synthwave" to listOf("synthwave", "retrowave", "vaporwave", "cyberpunk", "outrun"),
      "Electronic" to
        listOf(
          "electronic",
          "edm",
          "house",
          "techno",
          "trance",
          "dubstep",
          "dnb",
          "drum and bass",
          "electro",
          "dance",
        ),
      "Indie & Alt" to
        listOf("indie", "alternative", "alt rock", "shoegaze", "dream pop", "bedroom pop"),
      "Rock" to listOf("rock", "punk", "metal", "grunge", "hard rock", "classic rock", "post-rock"),
      "R&B & Soul" to listOf("r&b", "rnb", "soul", "neo-soul", "funk", "motown"),
      "Jazz" to listOf("jazz", "blues", "bebop", "bossa nova", "swing"),
      "Classical" to listOf("classical", "orchestra", "symphony", "piano", "violin", "baroque"),
      "Acoustic & Folk" to listOf("acoustic", "folk", "singer-songwriter", "unplugged", "country"),
      "K-Pop" to listOf("k-pop", "kpop", "korean pop"),
      "J-Pop & OST" to listOf("j-pop", "jpop", "anime", "soundtrack", "ost", "city pop"),
      "Desi & Bollywood" to listOf("bollywood", "hindi", "punjabi", "desi", "tollywood", "sufi"),
      "Latin" to listOf("latin", "reggaeton", "salsa", "bachata", "corridos"),
      "Afrobeats" to listOf("afrobeats", "afrobeat", "amapiano", "afropop"),
      "Pop" to listOf("pop", "synthpop", "electropop", "dance pop"),
    )

  /**
   * Computes Spotify-style Listening Age (#1006) by weighting song release years against listening
   * duration and mapping the listener's weighted era to formative musical years.
   */
  fun computeListeningAge(
    tracks: List<TrackReleaseSignal>,
    referenceYear: Int,
    previousAge: Int? = null,
    previousYearLabel: String? = null,
    fallbackGenres: List<String> = emptyList(),
  ): ListeningAgeResult {
    val valid = tracks.filter { signal ->
      val y = signal.releaseYear
      y != null && y in MIN_VALID_RELEASE_YEAR..referenceYear
    }

    if (valid.isEmpty()) {
      val (estimatedYear, eraLabel) = estimateEraFromGenres(fallbackGenres, referenceYear)
      val estAge =
        ((referenceYear - estimatedYear) + FORMATIVE_AGE).coerceIn(
          MIN_LISTENING_AGE,
          MAX_LISTENING_AGE,
        )
      val delta = previousAge?.let { estAge - it }
      return ListeningAgeResult(
        age = estAge,
        weightedReleaseYear = estimatedYear,
        eraLabel = eraLabel,
        eraSharePercent = 100,
        decadeBreakdown = listOf(DecadeBucket(eraLabel, 100)),
        tracksWithYearCount = 0,
        isEstimatedFromFallback = true,
        previousAge = previousAge,
        previousYearLabel = previousYearLabel,
        ageDelta = delta,
        ageInsight =
          "Estimated from your $eraLabel taste profile (release years missing from local metadata).",
      )
    }

    val totalWeight = valid.sumOf { max(it.playTimeMs, 30_000L).toDouble() }
    val weightedYearDouble =
      valid.sumOf { (it.releaseYear!! * max(it.playTimeMs, 30_000L).toDouble()) } / totalWeight
    val weightedYear =
      weightedYearDouble.roundToInt().coerceIn(MIN_VALID_RELEASE_YEAR, referenceYear)

    val byDecade =
      valid
        .groupBy { (it.releaseYear!! / 10) * 10 }
        .map { (decade, items) ->
          val decadeWeight = items.sumOf { max(it.playTimeMs, 30_000L).toDouble() }
          val share = ((decadeWeight / totalWeight) * 100.0).roundToInt().coerceIn(1, 100)
          decade to share
        }
        .sortedByDescending { it.second }

    val peakDecade = byDecade.first()
    val eraLabel = "${peakDecade.first}s"
    val eraShare = peakDecade.second

    // Formative-age formula blended slightly toward peak decade midpoint for nostalgic anchors.
    val decadeAnchorYear = (peakDecade.first + 5).coerceAtMost(referenceYear)
    val blendedEraYear = ((weightedYearDouble * 0.72) + (decadeAnchorYear * 0.28)).roundToInt()
    val age =
      ((referenceYear - blendedEraYear) + FORMATIVE_AGE).coerceIn(
        MIN_LISTENING_AGE,
        MAX_LISTENING_AGE,
      )
    val delta = previousAge?.let { age - it }

    val insight =
      when {
        age <= 22 ->
          "Right on the current wave — your rotation leans $eraLabel releases ($eraShare%)."
        age <= 32 -> "Blending modern hits with $eraLabel staples keeps your ear timeless."
        age <= 45 -> "Classic soul at heart — $eraLabel tracks anchor $eraShare% of your listening."
        else -> "True timeless collector — vintage $eraLabel records lead your rotation."
      }

    return ListeningAgeResult(
      age = age,
      weightedReleaseYear = weightedYear,
      eraLabel = eraLabel,
      eraSharePercent = eraShare,
      decadeBreakdown = byDecade.take(4).map { DecadeBucket("${it.first}s", it.second) },
      tracksWithYearCount = valid.size,
      isEstimatedFromFallback = false,
      previousAge = previousAge,
      previousYearLabel = previousYearLabel,
      ageDelta = delta,
      ageInsight = insight,
    )
  }

  private fun estimateEraFromGenres(genres: List<String>, referenceYear: Int): Pair<Int, String> {
    val joined = genres.joinToString(" ").lowercase()
    return when {
      listOf("60s", "70s", "classic rock", "disco", "motown", "blues").any { it in joined } ->
        1976 to "1970s"
      listOf("80s", "synthwave", "new wave", "glam").any { it in joined } -> 1985 to "1980s"
      listOf("90s", "grunge", "boom bap", "britpop").any { it in joined } -> 1995 to "1990s"
      listOf("00s", "emo", "nu metal").any { it in joined } -> 2006 to "2000s"
      listOf("10s", "edm", "dubstep", "indie", "jazz", "rock").any { it in joined } ->
        2016 to "2010s"
      else -> (referenceYear - 2).coerceAtLeast(2020) to "${(referenceYear / 10) * 10}s"
    }
  }

  /**
   * Evaluates a returning user's guess of whether their Listening Age got older, stayed the same,
   * or younger.
   */
  fun evaluateListeningAgeGuess(
    guess: ListeningAgeGuess,
    actualAge: Int,
    previousAge: Int,
    currentPeriodLabel: String = "Current",
    previousPeriodLabel: String? = null,
  ): ListeningAgeGuessEvaluation {
    val diff = actualAge - previousAge
    val actualDirection =
      when {
        diff > 2 -> ListeningAgeGuess.OLDER
        diff < -2 -> ListeningAgeGuess.YOUNGER
        else -> ListeningAgeGuess.SAME
      }
    val correct = guess == actualDirection
    val deltaText =
      when {
        diff > 0 -> "+$diff years older"
        diff < 0 -> "${abs(diff)} years younger"
        else -> "unchanged at $actualAge"
      }
    val prevLabel = previousPeriodLabel?.takeIf { it.isNotBlank() } ?: "Prior"
    val headline = if (correct) "You nailed it!" else "Plot twist in your crate!"
    val detail = "$prevLabel: $previousAge  ·  $currentPeriodLabel: $actualAge ($deltaText)."
    return ListeningAgeGuessEvaluation(
      guess = guess,
      actualDirection = actualDirection,
      isCorrect = correct,
      headline = headline,
      detail = detail,
    )
  }

  /** Computes circadian hours, streaks, and peak month from event timestamps. */
  fun computeCircadianSummary(events: List<EventWithSong>): CircadianSummary {
    if (events.isEmpty()) {
      return CircadianSummary(
        activeDaysCount = 0,
        longestStreakDays = 0,
        peakHour = 21,
        peakTimeOfDayLabel = "Evening Unwinder",
        peakMonthLabel = "N/A",
        nightShare = 0f,
        morningShare = 0f,
      )
    }

    val hourPlayMs = LongArray(24)
    val monthPlayMs = mutableMapOf<Month, Long>()
    val activeDates = sortedSetOf<LocalDate>()
    var totalPlayMs = 0L

    for (ev in events) {
      val dt = ev.event.timestamp
      val play = ev.event.playTime.coerceAtLeast(1L)
      hourPlayMs[dt.hour] += play
      monthPlayMs[dt.month] = (monthPlayMs[dt.month] ?: 0L) + play
      activeDates += dt.toLocalDate()
      totalPlayMs += play
    }

    val peakHour = hourPlayMs.indices.maxByOrNull { hourPlayMs[it] } ?: 21
    val peakTimeOfDayLabel =
      when (peakHour) {
        in 5..10 -> "Early Bird — morning starter"
        in 11..16 -> "Daytime Cruiser — afternoon soundtrack"
        in 17..21 -> "Golden Hour — evening unwinder"
        else -> "Night Owl — most listening after 10 PM"
      }

    val nightMs = (22..23).sumOf { hourPlayMs[it] } + (0..4).sumOf { hourPlayMs[it] }
    val morningMs = (5..11).sumOf { hourPlayMs[it] }
    val denom = totalPlayMs.coerceAtLeast(1L).toFloat()

    val peakMonth =
      monthPlayMs.maxByOrNull { it.value }?.key?.getDisplayName(TextStyle.FULL, Locale.US) ?: "N/A"

    // Longest streak of consecutive days
    var longestStreak = 0
    var currentStreak = 0
    var prevDate: LocalDate? = null
    for (date in activeDates) {
      currentStreak = if (prevDate != null && date == prevDate.plusDays(1)) currentStreak + 1 else 1
      if (currentStreak > longestStreak) longestStreak = currentStreak
      prevDate = date
    }

    return CircadianSummary(
      activeDaysCount = activeDates.size,
      longestStreakDays = longestStreak,
      peakHour = peakHour,
      peakTimeOfDayLabel = peakTimeOfDayLabel,
      peakMonthLabel = peakMonth,
      nightShare = (nightMs / denom).coerceIn(0f, 1f),
      morningShare = (morningMs / denom).coerceIn(0f, 1f),
    )
  }

  /** Assigns one of the 6 Spotify-like Sound Statuses deterministically from listening metrics. */
  fun assignSoundStatus(habits: ListeningHabitMetrics): SoundStatusProfile {
    val replayRatio =
      habits.totalPlays.toFloat() / habits.uniqueSongsCount.coerceAtLeast(1).toFloat()
    val diversityRatio =
      (habits.uniqueArtistsCount.toFloat() / habits.uniqueSongsCount.coerceAtLeast(1)).coerceIn(
        0f,
        1f,
      )
    val streakScore = (habits.longestStreakDays / 14f).coerceIn(0f, 1f)

    val scores =
      mapOf(
        SoundStatusType.NIGHT_FREQUENCY to
          (habits.nightShare * 1.8f +
            (if (habits.peakHour >= 22 || habits.peakHour <= 3) 0.45f else 0f)),
        SoundStatusType.DEEP_CRATE_DIGGER to
          (diversityRatio * 1.1f +
            (habits.totalGenresCount.coerceAtMost(12) / 15f) +
            (habits.newArtistsCount.coerceAtMost(20) / 30f)),
        SoundStatusType.INFINITE_LOOPER to
          ((replayRatio / 6f).coerceIn(0f, 1.3f) + habits.top3SongsShare * 1.4f -
            habits.skipRatio * 0.4f),
        SoundStatusType.DAYBREAK_VOYAGER to (habits.morningShare * 1.6f + streakScore * 0.9f),
        SoundStatusType.STORY_SEEKER to
          ((habits.podcastMinutes / 90f).coerceIn(0f, 1.2f) +
            (habits.uniqueAlbumsCount.coerceAtMost(20) / 25f)),
        SoundStatusType.MAINSTAGE_DEVOTEE to
          (habits.topArtistShare * 1.9f + (1f - habits.skipRatio) * 0.45f),
      )

    val chosen = scores.maxByOrNull { it.value }?.key ?: SoundStatusType.DEEP_CRATE_DIGGER
    val replayPct = ((replayRatio / 8f) * 100f).roundToInt().coerceIn(24, 99)
    val discoveryPct =
      (((habits.newArtistsCount.toFloat() / habits.uniqueArtistsCount.coerceAtLeast(1)) * 75f) +
          diversityRatio * 25f)
        .roundToInt()
        .coerceIn(22, 99)
    val loyaltyPct = ((habits.topArtistShare * 180f) + 35f).roundToInt().coerceIn(25, 99)

    val reasonLine =
      when (chosen) {
        SoundStatusType.NIGHT_FREQUENCY ->
          "${(habits.nightShare * 100).roundToInt()}% of your listening happened after 10 PM."
        SoundStatusType.DEEP_CRATE_DIGGER ->
          "You explored ${habits.uniqueArtistsCount} artists across ${max(habits.totalGenresCount, 1)} genres."
        SoundStatusType.INFINITE_LOOPER ->
          "You averaged ${String.format(Locale.US, "%.1f", replayRatio)} plays per song and kept favorites on lock."
        SoundStatusType.DAYBREAK_VOYAGER ->
          "You built a ${max(habits.longestStreakDays, 1)}-day listening streak with strong morning energy."
        SoundStatusType.STORY_SEEKER ->
          if (habits.podcastMinutes > 0) {
            "You paired ${habits.podcastMinutes}m tracked episode progress with ${habits.uniqueAlbumsCount} full album dives."
          } else {
            "You gravitated toward ${habits.uniqueAlbumsCount} albums and immersive long sessions."
          }
        SoundStatusType.MAINSTAGE_DEVOTEE ->
          "Your #1 artist captured ${(habits.topArtistShare * 100).roundToInt()}% of your total listening."
      }

    return SoundStatusProfile(
      type = chosen,
      headline = chosen.title,
      description = chosen.subtitle,
      reasonLine = reasonLine,
      traits =
        listOf(
          SoundStatusTrait("Replay", replayPct),
          SoundStatusTrait("Discovery", discoveryPct),
          SoundStatusTrait("Devotion", loyaltyPct),
        ),
    )
  }

  /**
   * Builds ranked genres + total unique genres explored + picks a real playable signature track
   * from the listener's own library/top songs for each genre.
   */
  fun resolveGenres(
    songsWithTime: List<Pair<Song, Long>>,
    fetchedTagsByArtist: Map<String, List<String>>,
    profileGenres: List<String>,
  ): Pair<Int, List<WrappedGenreItem>> {
    val genreWeights = mutableMapOf<String, Long>()
    val genreSongCounts = mutableMapOf<String, MutableSet<String>>()
    val bestSongPerGenre = mutableMapOf<String, Pair<Song, Long>>()

    fun addCanonicalGenreHit(canonical: String, weightMs: Long, song: Song?) {
      genreWeights[canonical] = (genreWeights[canonical] ?: 0L) + weightMs.coerceAtLeast(60_000L)
      if (song != null) {
        genreSongCounts.getOrPut(canonical) { mutableSetOf() }.add(song.id)
        val currentBest = bestSongPerGenre[canonical]
        if (currentBest == null || weightMs > currentBest.second) {
          bestSongPerGenre[canonical] = song to weightMs
        }
      }
    }

    for ((song, timeMs) in songsWithTime) {
      val canonicalGenresForSong = linkedSetOf<String>()
      // 1. Real Last.fm / Spotify artist tags fetched for this song's artists
      for (artist in song.artists) {
        val tags = fetchedTagsByArtist[artist.name.trim().lowercase()].orEmpty()
        for (tag in tags.take(3)) {
          normalizeGenreTag(tag)?.let(canonicalGenresForSong::add)
        }
      }

      // 2. Deterministic offline metadata classification from title, album & artist names
      val text = buildString {
        append(song.title).append(' ')
        append(song.artists.joinToString(" ") { it.name }).append(' ')
        append(song.album?.title.orEmpty())
      }
        .lowercase()

      for ((genreName, keywords) in GENRE_KEYWORD_RULES) {
        if (keywords.any { kw -> containsWholeTerm(text, kw) }) {
          canonicalGenresForSong.add(genreName)
        }
      }

      if (canonicalGenresForSong.isEmpty() && songsWithTime.size <= 12) {
        // Ensure small offline libraries still map tracks cleanly when zero keywords hit.
        canonicalGenresForSong.add("Modern Mix")
      }

      for (canonical in canonicalGenresForSong) {
        addCanonicalGenreHit(canonical, timeMs, song)
      }
    }

    val seenProfileGenres = linkedSetOf<String>()
    profileGenres.forEachIndexed { index, raw ->
      val canonical = normalizeGenreTag(raw) ?: return@forEachIndexed
      if (seenProfileGenres.add(canonical)) {
        addCanonicalGenreHit(
          canonical,
          ((profileGenres.size - index).coerceAtLeast(1) * 180_000L),
          song = null,
        )
      }
    }

    if (genreWeights.isEmpty() && songsWithTime.isNotEmpty()) {
      addCanonicalGenreHit(
        "Contemporary Pop",
        songsWithTime.first().second,
        songsWithTime.first().first,
      )
    }

    val sorted = genreWeights.entries.sortedByDescending { it.value }
    val totalWeight = sorted.sumOf { it.value }.coerceAtLeast(1L)
    val totalGenresCount = sorted.size

    val top5 =
      sorted.take(5).map { (genre, weight) ->
        val pct = ((weight.toDouble() / totalWeight) * 100.0).roundToInt().coerceIn(1, 100)
        val sample = bestSongPerGenre[genre]?.first
        WrappedGenreItem(
          name = genre,
          sharePercent = pct,
          songCount = genreSongCounts[genre]?.size ?: 1,
          sampleSong = sample,
          sampleQuery = "$genre essential song",
        )
      }

    return totalGenresCount to top5
  }

  private fun containsWholeTerm(haystack: String, term: String): Boolean {
    if (' ' in term || '-' in term || '&' in term) return haystack.contains(term)
    val regex = Regex("""\b${Regex.escape(term)}\b""")
    return regex.containsMatchIn(haystack)
  }

  private fun normalizeGenreTag(raw: String): String? {
    val clean = raw.trim().lowercase()
    if (clean.isBlank() || clean.length > 28) return null
    if (clean in IGNORED_LASTFM_TAGS || clean.all { it.isDigit() }) return null
    for ((genreName, keywords) in GENRE_KEYWORD_RULES) {
      if (clean == genreName.lowercase() || keywords.any { clean == it || clean.contains(it) }) {
        return genreName
      }
    }
    return clean
      .split(' ', '-')
      .filter { it.isNotBlank() }
      .joinToString(" ") { part ->
        part.replaceFirstChar { ch ->
          if (ch.isLowerCase()) ch.titlecase(Locale.US) else ch.toString()
        }
      }
  }

  /**
   * Resolves a Spotify-style "Listening Place" vibe from genres, listening hours, and Echo's region
   * settings (explicitly documenting why real GPS history is not claimed).
   */
  fun resolveListeningPlace(
    topGenres: List<WrappedGenreItem>,
    circadian: CircadianSummary,
    countryName: String?,
  ): ListeningPlaceProfile {
    val genreText = topGenres.joinToString(" ") { it.name.lowercase() }
    val regionLabel = countryName?.takeIf { it.isNotBlank() } ?: "Echo Global Rotation"

    val (placeName, vibeTagline, description, atmosphere) =
      when {
        ("lofi" in genreText || "jazz" in genreText || "classical" in genreText) &&
          circadian.nightShare >= 0.25f ->
          Quadruple(
            "Kyoto Late-Night Tea House",
            "Warm analog calm after dusk",
            "Rain tapping the windowpane while lo-fi textures, jazz chords, and hushed beats anchor your night.",
            ListeningPlaceAtmosphere.FOREST_CABIN,
          )
        ("electronic" in genreText || "phonk" in genreText || "synthwave" in genreText) &&
          (circadian.peakHour >= 21 || circadian.peakHour <= 3) ->
          Quadruple(
            "Tokyo Neon Arcade",
            "High-voltage basslines in city lights",
            "Synths, driving tempo, and late-night sessions give your rotation unmistakable neon momentum.",
            ListeningPlaceAtmosphere.NEON_CITY,
          )
        ("rock" in genreText || "hip-hop" in genreText || "indie" in genreText) &&
          circadian.nightShare >= 0.22f ->
          Quadruple(
            "London Underground Loft",
            "Raw guitar riffs & heavyweight verses",
            "Late-evening deep cuts and genre-bending energy put you in a basement venue with zero skips.",
            ListeningPlaceAtmosphere.UNDERGROUND_CLUB,
          )
        ("acoustic" in genreText || "folk" in genreText || "classical" in genreText) ->
          Quadruple(
            "Reykjavik Glass Cabin",
            "Crisp acoustics & clear mountain air",
            "Patient melodies, acoustic textures, and unhurried focus turned your headphones into a retreat.",
            ListeningPlaceAtmosphere.FOREST_CABIN,
          )
        circadian.morningShare >= 0.25f || circadian.peakHour in 6..15 ->
          Quadruple(
            "Los Angeles Sunlit Coastline",
            "Windows down at golden morning speed",
            "Bright hooks and steady daytime grooves turned commutes and mornings into an open-road montage.",
            ListeningPlaceAtmosphere.COASTAL_HORIZON,
          )
        else ->
          Quadruple(
            "Stockholm Velvet Studio",
            "Intimate sessions & curated playlists",
            "Balanced mixes from dusk till dawn made your headphones feel like a private listening room.",
            ListeningPlaceAtmosphere.MIDNIGHT_LOFT,
          )
      }

    val signals = buildList {
      topGenres.firstOrNull()?.let { add(it.name) }
      add(
        if (circadian.nightShare >= 0.30f) "After 10 PM"
        else if (circadian.morningShare >= 0.25f) "Morning Wave"
        else "Peak at ${formatHour(circadian.peakHour)}",
      )
      add(regionLabel)
    }

    return ListeningPlaceProfile(
      placeName = placeName,
      regionLabel = regionLabel,
      vibeTagline = vibeTagline,
      description = description,
      matchedSignals = signals,
      atmosphere = atmosphere,
      provenanceNote =
        "Echo Music does not track GPS history — destination matched from your genres, peak hours, and $regionLabel setting.",
    )
  }

  /** Generates a unique editorial book title & chapter breakdown summarizing the user's year. */
  fun generateYearBook(
    yearLabel: String,
    topGenres: List<WrappedGenreItem>,
    soundStatus: SoundStatusProfile,
    topArtistName: String?,
    topSongTitle: String?,
    peakMonthLabel: String,
    activeMonthsCount: Int,
    uniqueSongsCount: Int,
    totalMinutes: Long,
    listeningAge: ListeningAgeResult,
    authorName: String?,
  ): YearBookSummary {
    val leadGenre = topGenres.firstOrNull()?.name ?: "Eclectic"
    val secondGenre = topGenres.getOrNull(1)?.name ?: "Daydream"

    val title =
      when (soundStatus.type) {
        SoundStatusType.NIGHT_FREQUENCY -> "Midnight in $leadGenre"
        SoundStatusType.DEEP_CRATE_DIGGER -> "Field Notes from the ${listeningAge.eraLabel} Crate"
        SoundStatusType.INFINITE_LOOPER -> "The Track That Never Ended"
        SoundStatusType.DAYBREAK_VOYAGER -> "Morning Chapters of $leadGenre"
        SoundStatusType.STORY_SEEKER -> "Voices Between the Choruses"
        SoundStatusType.MAINSTAGE_DEVOTEE ->
          topArtistName?.let { "Letters to $it" } ?: "A Year on the Front Row"
      }

    val subtitle =
      "An Unabridged Anthology of $leadGenre, $secondGenre & ${formatThousands(totalMinutes)} Minutes"
    val chapters =
      listOfNotNull(
        topSongTitle?.let { "Ch. 1 · Prologue: \"$it\"" },
        "Ch. 2 · Turning Point in $peakMonthLabel (${listeningAge.eraLabel} Soul)",
        topArtistName?.let { "Ch. 3 · Heavy Rotation with $it" },
      )

    return YearBookSummary(
      title = title,
      subtitle = subtitle,
      editionLabel = "${yearLabel.uppercase()} COLLECTOR'S EDITION",
      authorLabel = authorName?.takeIf { it.isNotBlank() } ?: "You & Echo Music",
      chapterCount = activeMonthsCount.coerceAtLeast(1),
      pageCount = uniqueSongsCount.coerceAtLeast(1),
      blurb =
        "${formatThousands(totalMinutes)} minutes folded into ${chapters.size} unforgettable arcs — starring ${topArtistName ?: "your favorites"} and peaking every stereo in $peakMonthLabel.",
      chapters = chapters,
    )
  }

  /**
   * Builds synchronized Jan–Dec monthly breakdowns across all 5 categories (Songs, Artists, Albums,
   * Playlists, Podcasts) for both Slide 16 and interactive per-story Receipts.
   */
  fun buildMonthlyReceipts(
    events: List<EventWithSong>,
    playlistSongMaps: List<PlaylistSongMap>,
    playlistNamesById: Map<String, Pair<String, String?>>,
    podcastEpisodes: Collection<EpisodeProgress>,
    targetYear: Int?,
  ): MonthlyReceiptsData {
    val filteredEvents =
      if (targetYear != null) events.filter { it.event.timestamp.year == targetYear } else events
    val byMonth = filteredEvents.groupBy { it.event.timestamp.month }

    val songToPlaylists = mutableMapOf<String, LinkedHashSet<String>>()
    for (entry in playlistSongMaps) {
      if (entry.playlistId in playlistNamesById) {
        songToPlaylists.getOrPut(entry.songId) { linkedSetOf() }.add(entry.playlistId)
      }
    }

    val episodesByMonth = mutableMapOf<Month, MutableList<EpisodeProgress>>()
    for (ep in podcastEpisodes) {
      val millis = ep.updatedAt
      val month =
        if (millis > 0L) {
          val dt = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDateTime()
          if (targetYear == null || dt.year == targetYear) dt.month else null
        } else {
          null
        }
      if (month != null) {
        episodesByMonth.getOrPut(month) { mutableListOf() }.add(ep)
      }
    }

    val songRows = mutableListOf<ReceiptLineItem>()
    val artistRows = mutableListOf<ReceiptLineItem>()
    val albumRows = mutableListOf<ReceiptLineItem>()
    val playlistRows = mutableListOf<ReceiptLineItem>()
    val podcastRows = mutableListOf<ReceiptLineItem>()

    for (month in Month.entries) {
      val monthEvents = byMonth[month].orEmpty()
      val monthShort = month.getDisplayName(TextStyle.SHORT, Locale.US).uppercase()
      val monthFull = month.getDisplayName(TextStyle.FULL, Locale.US)

      // 1. Songs receipt
      if (monthEvents.isNotEmpty()) {
        val groupedSongs = monthEvents.groupBy { it.song.id }
        val topSongEntry =
          groupedSongs.maxByOrNull { (_, list) -> list.sumOf { it.event.playTime } }?.value
        val topSong = topSongEntry?.firstOrNull()?.song
        val plays = topSongEntry?.size ?: 0
        val totalMins = monthEvents.sumOf { it.event.playTime } / 60_000L
        songRows +=
          ReceiptLineItem(
            monthNumber = month.value,
            monthShort = monthShort,
            monthFull = monthFull,
            primaryLabel = topSong?.title ?: "Untitled Track",
            secondaryLabel =
              topSong
                ?.artists
                ?.joinToString(", ") { it.name }
                .orEmpty()
                .ifBlank { "Various Artists" },
            quantityLabel = "$plays plays · ${groupedSongs.size} tracks",
            minutesListened = totalMins,
            thumbnailUrl = topSong?.thumbnailUrl,
          )
      }

      // 2. Artists receipt
      if (monthEvents.isNotEmpty()) {
        val artistMap = mutableMapOf<String, Pair<String, Long>>()
        val artistThumbs = mutableMapOf<String, String?>()
        val artistCount = mutableMapOf<String, Int>()
        for (ev in monthEvents) {
          for (a in ev.song.artists) {
            val prev = artistMap[a.id]?.second ?: 0L
            artistMap[a.id] = a.name to (prev + ev.event.playTime)
            artistCount[a.id] = (artistCount[a.id] ?: 0) + 1
            if (artistThumbs[a.id] == null) {
              artistThumbs[a.id] = a.thumbnailUrl ?: ev.song.thumbnailUrl
            }
          }
        }
        val bestArtist = artistMap.maxByOrNull { it.value.second }
        if (bestArtist != null) {
          artistRows +=
            ReceiptLineItem(
              monthNumber = month.value,
              monthShort = monthShort,
              monthFull = monthFull,
              primaryLabel = bestArtist.value.first,
              secondaryLabel =
                "${artistCount[bestArtist.key] ?: 1} plays · ${artistMap.size} artists",
              quantityLabel = "${bestArtist.value.second / 60_000L}m top artist",
              minutesListened = bestArtist.value.second / 60_000L,
              thumbnailUrl = artistThumbs[bestArtist.key],
            )
        }
      }

      // 3. Albums receipt
      val albumEvents = monthEvents.filter { it.song.album != null }
      if (albumEvents.isNotEmpty()) {
        val groupedAlbums = albumEvents.groupBy { it.song.album!!.id }
        val topAlbumEvents =
          groupedAlbums
            .maxByOrNull { (_, list) -> list.sumOf { it.event.playTime } }
            ?.value
            .orEmpty()
        val topAlbum = topAlbumEvents.firstOrNull()?.song?.album
        if (topAlbum != null) {
          val mins = topAlbumEvents.sumOf { it.event.playTime } / 60_000L
          albumRows +=
            ReceiptLineItem(
              monthNumber = month.value,
              monthShort = monthShort,
              monthFull = monthFull,
              primaryLabel = topAlbum.title,
              secondaryLabel = "${topAlbumEvents.size} spins · ${groupedAlbums.size} albums",
              quantityLabel = "${mins}m album time",
              minutesListened = mins,
              thumbnailUrl =
                topAlbum.thumbnailUrl ?: topAlbumEvents.firstOrNull()?.song?.thumbnailUrl,
            )
        }
      }

      // 4. Playlists receipt
      if (monthEvents.isNotEmpty() && songToPlaylists.isNotEmpty()) {
        val playlistTime = mutableMapOf<String, Long>()
        val playlistPlays = mutableMapOf<String, Int>()
        for (ev in monthEvents) {
          for (pid in songToPlaylists[ev.song.id].orEmpty()) {
            playlistTime[pid] = (playlistTime[pid] ?: 0L) + ev.event.playTime
            playlistPlays[pid] = (playlistPlays[pid] ?: 0) + 1
          }
        }
        val topPl = playlistTime.maxByOrNull { it.value }
        if (topPl != null) {
          val (plName, plThumb) = playlistNamesById[topPl.key] ?: ("Saved Mix" to null)
          playlistRows +=
            ReceiptLineItem(
              monthNumber = month.value,
              monthShort = monthShort,
              monthFull = monthFull,
              primaryLabel = plName,
              secondaryLabel = "${playlistPlays[topPl.key] ?: 1} playlist-track plays",
              quantityLabel = "${topPl.value / 60_000L}m",
              minutesListened = topPl.value / 60_000L,
              thumbnailUrl = plThumb,
            )
        }
      }

      // 5. Podcasts receipt
      val monthEps = episodesByMonth[month].orEmpty()
      if (monthEps.isNotEmpty()) {
        val totalPodMs = monthEps.sumOf { ep ->
          if (ep.finished && ep.durationMs > 0) ep.durationMs else ep.positionMs
        }
        val topShowGroup =
          monthEps
            .groupBy { it.show ?: it.title }
            .maxByOrNull { (_, eps) ->
              eps.sumOf { if (it.finished && it.durationMs > 0) it.durationMs else it.positionMs }
            }
        val topEp = topShowGroup?.value?.firstOrNull()
        podcastRows +=
          ReceiptLineItem(
            monthNumber = month.value,
            monthShort = monthShort,
            monthFull = monthFull,
            primaryLabel = topShowGroup?.key ?: "Podcast Show",
            secondaryLabel =
              "${monthEps.size} ${if (monthEps.size == 1) "episode" else "episodes"} tracked · ${topEp?.title.orEmpty()}",
            quantityLabel = "${totalPodMs / 60_000L}m progress",
            minutesListened = totalPodMs / 60_000L,
            thumbnailUrl = topEp?.thumbnailUrl,
          )
      }
    }

    return MonthlyReceiptsData(
      byCategory =
        mapOf(
          ReceiptCategory.SONGS to songRows,
          ReceiptCategory.ARTISTS to artistRows,
          ReceiptCategory.ALBUMS to albumRows,
          ReceiptCategory.PLAYLISTS to playlistRows,
          ReceiptCategory.PODCASTS to podcastRows,
        ),
    )
  }

  private fun formatHour(hour: Int): String =
    when {
      hour == 0 -> "12 AM"
      hour < 12 -> "$hour AM"
      hour == 12 -> "12 PM"
      else -> "${hour - 12} PM"
    }

  private data class Quadruple<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
