package com.music.echo.ui.screens.wrapped

import androidx.compose.runtime.Immutable
import echo.music.iad1tya.db.entities.Album
import echo.music.iad1tya.db.entities.Artist
import echo.music.iad1tya.db.entities.Song
import echo.music.iad1tya.db.entities.SongWithStats

enum class WrappedTimeRange(val label: String) {
  THIS_YEAR("This Year"),
  LAST_YEAR("Last Year"),
  ALL_TIME("All Time"),
}

enum class WrappedSlideKind(val title: String) {
  INTRO_TRACK("Intro Track"),
  TOTAL_MINUTES("Total Minutes"),
  LISTENING_AGE("Listening Age"),
  SOUND_STATUS("Sound Status"),
  GENRE_STATS("Top Genres"),
  SONG_STATS("Song Stats"),
  TOP_SONG_JOURNEY("Song Journey"),
  ALBUM_STATS("Album Crate"),
  TOP_PLAYLISTS("Top Playlists"),
  PODCAST_STATS("Podcast Stats"),
  ARTIST_STATS("Artist Stats"),
  ARTIST_TRADING_CARDS("Trading Cards"),
  LISTENING_PLACE("Listening Place"),
  YEAR_AS_BOOK("Year as a Book"),
  TIME_MACHINE("Time Machine"),
  LISTENING_RECEIPTS("Receipts"),
  THANK_YOU("Thank You"),
  SUMMARY_POSTER("Your Poster"),
}

enum class ListeningAgeGuess {
  OLDER,
  SAME,
  YOUNGER,
}

enum class SoundStatusType(
  val title: String,
  val subtitle: String,
  val badgeLabel: String,
) {
  NIGHT_FREQUENCY(
    title = "The Night Frequency",
    subtitle = "Most alive after midnight",
    badgeLabel = "LATE NIGHT",
  ),
  DEEP_CRATE_DIGGER(
    title = "The Deep Crate Digger",
    subtitle = "Chasing hidden gems across scenes",
    badgeLabel = "EXPLORER",
  ),
  INFINITE_LOOPER(
    title = "The Infinite Looper",
    subtitle = "When a track hits, it stays on repeat",
    badgeLabel = "HIGH REPLAY",
  ),
  DAYBREAK_VOYAGER(
    title = "The Daybreak Voyager",
    subtitle = "Soundtracking early mornings & streaks",
    badgeLabel = "SUNRISE",
  ),
  STORY_SEEKER(
    title = "The Story Seeker",
    subtitle = "Full albums, long episodes, deep listening",
    badgeLabel = "LONG-FORM",
  ),
  MAINSTAGE_DEVOTEE(
    title = "The Mainstage Devotee",
    subtitle = "Ride-or-die loyalty to your favorites",
    badgeLabel = "SUPERFAN",
  ),
}

enum class ReceiptCategory(val label: String) {
  SONGS("Songs"),
  ARTISTS("Artists"),
  ALBUMS("Albums"),
  PLAYLISTS("Playlists"),
  PODCASTS("Podcasts"),
}

enum class ListeningPlaceAtmosphere {
  NEON_CITY,
  COASTAL_HORIZON,
  MIDNIGHT_LOFT,
  FOREST_CABIN,
  UNDERGROUND_CLUB,
  SUNLIT_CAFE,
}

@Immutable
data class DecadeBucket(
  val decadeLabel: String,
  val sharePercent: Int,
)

@Immutable
data class ListeningAgeResult(
  val age: Int,
  val weightedReleaseYear: Int,
  val eraLabel: String,
  val eraSharePercent: Int,
  val decadeBreakdown: List<DecadeBucket>,
  val tracksWithYearCount: Int,
  val isEstimatedFromFallback: Boolean,
  val previousAge: Int? = null,
  val previousYearLabel: String? = null,
  val ageDelta: Int? = null,
  val ageInsight: String = "",
)

@Immutable
data class ListeningAgeGuessEvaluation(
  val guess: ListeningAgeGuess,
  val actualDirection: ListeningAgeGuess,
  val isCorrect: Boolean,
  val headline: String,
  val detail: String,
)

@Immutable
data class SoundStatusTrait(
  val label: String,
  val percent: Int,
)

@Immutable
data class SoundStatusProfile(
  val type: SoundStatusType,
  val headline: String,
  val description: String,
  val reasonLine: String,
  val traits: List<SoundStatusTrait>,
)

@Immutable
data class WrappedGenreItem(
  val name: String,
  val sharePercent: Int,
  val songCount: Int,
  val sampleSong: Song? = null,
  val sampleQuery: String = name,
)

@Immutable
data class SongJourneyItem(
  val rank: Int,
  val song: Song,
  val playCount: Int,
  val minutesListened: Long,
  val discoveredDateLabel: String,
  val peakMonthLabel: String,
)

@Immutable
data class AlbumEntry(
  val album: Album,
  val playCount: Int,
  val minutesListened: Long,
)

@Immutable
data class AlbumCrateInfo(
  val album: Album,
  val tracks: List<Song>,
  val releaseYear: Int?,
  val playCount: Int,
  val minutesListened: Long,
  val totalTracksCount: Int,
)

@Immutable
data class WrappedPlaylistEntry(
  val id: String,
  val browseId: String? = null,
  val name: String,
  val thumbnailUrl: String? = null,
  val songCount: Int,
  val songsPlayed: Int,
  val playCount: Int,
  val minutesListened: Long,
  val isUserMix: Boolean,
  val sampleSongId: String? = null,
)

@Immutable
data class WrappedPodcastEntry(
  val id: String,
  val title: String,
  val showName: String,
  val showBrowseId: String? = null,
  val thumbnailUrl: String? = null,
  val minutesListened: Long,
  val episodeCount: Int,
  val completedEpisodes: Int,
)

@Immutable
data class WrappedArtistEntry(
  val artist: Artist,
  val playCount: Int,
  val minutesListened: Long,
  val uniqueSongsPlayed: Int,
  val isNewlyDiscovered: Boolean,
  val fanPercentileLabel: String,
  val discoveredDateLabel: String? = null,
  val topSongForArtist: Song? = null,
)

@Immutable
data class ArtistTradingCardData(
  val rank: Int,
  val artistId: String,
  val artistName: String,
  val thumbnailUrl: String? = null,
  val minutesListened: Long,
  val playCount: Int,
  val uniqueSongsPlayed: Int,
  val signatureTrackTitle: String,
  val signatureTrackId: String? = null,
  val fanTierLabel: String,
  val rarityLabel: String,
  val discoveryLabel: String,
  val primaryGenre: String,
)

@Immutable
data class ListeningPlaceProfile(
  val placeName: String,
  val regionLabel: String,
  val vibeTagline: String,
  val description: String,
  val matchedSignals: List<String>,
  val atmosphere: ListeningPlaceAtmosphere,
  val provenanceNote: String,
)

@Immutable
data class YearBookSummary(
  val title: String,
  val subtitle: String,
  val editionLabel: String,
  val authorLabel: String,
  val chapterCount: Int,
  val pageCount: Int,
  val blurb: String,
  val chapters: List<String>,
)

@Immutable
data class TimeMachineYear(
  val year: Int,
  val totalMinutes: Long,
  val uniqueSongs: Int,
  val uniqueArtists: Int,
  val topSongTitle: String? = null,
  val topArtistName: String? = null,
)

@Immutable
data class TimeMachineSummary(
  val memberSinceLabel: String,
  val years: List<TimeMachineYear>,
  val growthLabel: String,
  val isSingleYearOrigin: Boolean,
)

@Immutable
data class ReceiptLineItem(
  val monthNumber: Int,
  val monthShort: String,
  val monthFull: String,
  val primaryLabel: String,
  val secondaryLabel: String,
  val quantityLabel: String,
  val minutesListened: Long,
  val thumbnailUrl: String? = null,
)

@Immutable
data class MonthlyReceiptsData(
  val byCategory: Map<ReceiptCategory, List<ReceiptLineItem>>,
) {
  fun itemsFor(category: ReceiptCategory): List<ReceiptLineItem> = byCategory[category].orEmpty()
}

@Immutable
data class ThankYouProfile(
  val topArtistName: String,
  val topArtistAvatarUrl: String? = null,
  val artistMinutes: Long,
  val artistMessage: String,
  val runnerUpArtistNames: List<String> = emptyList(),
  val topPodcastShowName: String? = null,
  val podcastHostAvatarUrl: String? = null,
  val podcastMinutes: Long = 0L,
  val podcastMessage: String,
)

@Immutable
data class WrappedData(
  val timeRange: WrappedTimeRange,
  val yearLabel: String,
  val totalPlayTimeMs: Long,
  val totalMinutes: Long = totalPlayTimeMs / 60000L,
  val uniqueSongsCount: Int,
  val uniqueArtistsCount: Int,
  val uniqueAlbumsCount: Int,
  val topSong: Song?,
  val topSongStats: SongWithStats?,
  val top5Songs: List<Song>,
  val top5SongsStats: List<SongWithStats>,
  val topArtist: Artist?,
  val top5Artists: List<Artist>,
  val topAlbum: Album?,
  val top5Albums: List<Album>,
  val dominantVibe: String = "Sonic Explorer",
  // Slide 1: Intro Track
  val introTrack: Song? = topSong,
  val introTrackDateLabel: String? = null,
  // Slide 2: Total Minutes extra habits
  val totalPlaysCount: Int = 0,
  val activeDaysCount: Int = 0,
  val longestStreakDays: Int = 0,
  val peakHour: Int = 21,
  val peakTimeOfDayLabel: String = "Evening Unwinder",
  val peakMonthLabel: String = yearLabel,
  val isLowListeningUser: Boolean = totalMinutes in 1L until 300L,
  // Slide 3: Listening Age (#1006)
  val listeningAge: ListeningAgeResult =
    ListeningAgeResult(
      age = 21,
      weightedReleaseYear = 2023,
      eraLabel = "2020s",
      eraSharePercent = 100,
      decadeBreakdown = emptyList(),
      tracksWithYearCount = 0,
      isEstimatedFromFallback = true,
    ),
  // Slide 4: Sound Status
  val soundStatus: SoundStatusProfile =
    SoundStatusProfile(
      type = SoundStatusType.DEEP_CRATE_DIGGER,
      headline = SoundStatusType.DEEP_CRATE_DIGGER.title,
      description = SoundStatusType.DEEP_CRATE_DIGGER.subtitle,
      reasonLine = "Balanced mix of repeat favorites and new discoveries.",
      traits = emptyList(),
    ),
  // Slide 5: Genres
  val totalGenresCount: Int = 0,
  val top5Genres: List<WrappedGenreItem> = emptyList(),
  // Slide 7: Top Song Journey
  val top3SongJourneys: List<SongJourneyItem> = emptyList(),
  // Slide 8: Album Crate & top 5 albums w/ stats
  val top5AlbumEntries: List<AlbumEntry> = emptyList(),
  val topAlbumCrate: AlbumCrateInfo? = null,
  // Slide 9: Top Playlists
  val top5Playlists: List<WrappedPlaylistEntry> = emptyList(),
  // Slide 10: Podcasts
  val totalPodcastMinutes: Long = 0L,
  val totalPodcastEpisodes: Int = 0,
  val topPodcasts: List<WrappedPodcastEntry> = emptyList(),
  // Slide 11 & 12: Rich Artist Stats & Trading Cards
  val top5ArtistEntries: List<WrappedArtistEntry> = emptyList(),
  val newArtistsDiscoveredCount: Int = 0,
  val tradingCards: List<ArtistTradingCardData> = emptyList(),
  // Slide 13: Listening Place
  val listeningPlace: ListeningPlaceProfile =
    ListeningPlaceProfile(
      placeName = "Spinn Sound Studio",
      regionLabel = "Global Rotation",
      vibeTagline = "Late-night sessions & open horizons",
      description = "Matched from your genres, listening hours, and content region.",
      matchedSignals = emptyList(),
      atmosphere = ListeningPlaceAtmosphere.MIDNIGHT_LOFT,
      provenanceNote = "Inferred from listening hours, top genres, and content region settings.",
    ),
  // Slide 14: Year as a Book
  val yearBook: YearBookSummary =
    YearBookSummary(
      title = "Soundtracks of $yearLabel",
      subtitle = "Twelve Chapters on Repeat",
      editionLabel = "$yearLabel Edition",
      authorLabel = "Spinn Listener",
      chapterCount = 1,
      pageCount = uniqueSongsCount,
      blurb = "",
      chapters = emptyList(),
    ),
  // Slide 15: Time Machine
  val timeMachine: TimeMachineSummary =
    TimeMachineSummary(
      memberSinceLabel = yearLabel,
      years = emptyList(),
      growthLabel = "First Wrapped Chapter",
      isSingleYearOrigin = true,
    ),
  // Slide 16: Listening Receipts
  val monthlyReceipts: MonthlyReceiptsData = MonthlyReceiptsData(emptyMap()),
  // Slide 17: Thank You
  val thankYouNote: ThankYouProfile =
    ThankYouProfile(
      topArtistName = topArtist?.title ?: "Your Favorite Artists",
      topArtistAvatarUrl = topArtist?.thumbnailUrl,
      artistMinutes = 0L,
      artistMessage = "Thank you for making Spinn part of your everyday soundtrack.",
      podcastMessage = "Keep exploring stories and voices that keep you company.",
    ),
)

sealed interface WrappedUiState {
  object Loading : WrappedUiState

  data class InsufficientData(
    val songsPlayed: Int,
    val minSongsRequired: Int = 3,
  ) : WrappedUiState

  data class Ready(val data: WrappedData) : WrappedUiState
}
