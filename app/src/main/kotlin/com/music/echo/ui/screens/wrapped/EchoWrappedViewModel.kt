package com.music.echo.ui.screens.wrapped

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import echo.music.iad1tya.constants.ContentCountryKey
import echo.music.iad1tya.constants.CountryCodeToName
import echo.music.iad1tya.constants.HideVideoSongsKey
import echo.music.iad1tya.constants.LastFMUsernameKey
import echo.music.iad1tya.constants.SpotifyAccountNameKey
import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.db.entities.PlaylistEntity
import echo.music.iad1tya.db.entities.PlaylistSongMap
import echo.music.iad1tya.db.entities.Song
import echo.music.iad1tya.generate.GenresRepository
import echo.music.iad1tya.generate.TasteProfileProvider
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.PlayerConnection
import echo.music.iad1tya.playback.queues.YouTubeQueue
import echo.music.iad1tya.utils.AppContextHolder
import echo.music.iad1tya.utils.PodcastProgress
import echo.music.iad1tya.utils.PodcastShowStore
import echo.music.iad1tya.utils.dataStore
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@HiltViewModel
class EchoWrappedViewModel
internal constructor(
  @ApplicationContext private val context: Context,
  val database: MusicDatabase,
  private val genresRepository: GenresRepository,
  private val tasteProfileProvider: TasteProfileProvider,
  private val podcastShowStore: PodcastShowStore,
  private val nowProvider: () -> LocalDateTime,
) : ViewModel() {

  @Inject
  constructor(
    @ApplicationContext context: Context,
    database: MusicDatabase,
    genresRepository: GenresRepository,
    tasteProfileProvider: TasteProfileProvider,
    podcastShowStore: PodcastShowStore,
  ) : this(
    context = context,
    database = database,
    genresRepository = genresRepository,
    tasteProfileProvider = tasteProfileProvider,
    podcastShowStore = podcastShowStore,
    nowProvider = { LocalDateTime.now() },
  )

  private val _selectedRange = MutableStateFlow(WrappedTimeRange.THIS_YEAR)
  val selectedRange: StateFlow<WrappedTimeRange> = _selectedRange.asStateFlow()

  private val _uiState = MutableStateFlow<WrappedUiState>(WrappedUiState.Loading)
  val uiState: StateFlow<WrappedUiState> = _uiState.asStateFlow()

  private val _isPlaylistSaving = MutableStateFlow(false)
  val isPlaylistSaving: StateFlow<Boolean> = _isPlaylistSaving.asStateFlow()

  private val _playlistSaved = MutableStateFlow(false)
  val playlistSaved: StateFlow<Boolean> = _playlistSaved.asStateFlow()

  private val _savedPlaylistId = MutableStateFlow<String?>(null)
  val savedPlaylistId: StateFlow<String?> = _savedPlaylistId.asStateFlow()

  private val _samplingGenre = MutableStateFlow<String?>(null)
  val samplingGenre: StateFlow<String?> = _samplingGenre.asStateFlow()

  private val _samplingTrackLabel = MutableStateFlow<String?>(null)
  val samplingTrackLabel: StateFlow<String?> = _samplingTrackLabel.asStateFlow()

  private val _listeningAgeGuessEvaluation = MutableStateFlow<ListeningAgeGuessEvaluation?>(null)
  val listeningAgeGuessEvaluation: StateFlow<ListeningAgeGuessEvaluation?> =
    _listeningAgeGuessEvaluation.asStateFlow()

  private var activeSampleToken: Long = 0L
  private var activeSampleJob: Job? = null

  init {
    loadWrappedData(WrappedTimeRange.THIS_YEAR)
  }

  fun cancelPendingSamples() {
    activeSampleToken++
    activeSampleJob?.cancel()
    activeSampleJob = null
    _samplingGenre.value = null
  }

  fun setTimeRange(range: WrappedTimeRange) {
    if (_selectedRange.value == range) return
    _selectedRange.value = range
    _playlistSaved.value = false
    _savedPlaylistId.value = null
    _listeningAgeGuessEvaluation.value = null
    loadWrappedData(range)
  }

  fun submitListeningAgeGuess(guess: ListeningAgeGuess) {
    val current = (_uiState.value as? WrappedUiState.Ready)?.data ?: return
    val prev = current.listeningAge.previousAge ?: return
    val currentLabel =
      if (current.timeRange == WrappedTimeRange.ALL_TIME) "All-Time" else current.yearLabel
    _listeningAgeGuessEvaluation.value =
      WrappedAnalytics.evaluateListeningAgeGuess(
        guess = guess,
        actualAge = current.listeningAge.age,
        previousAge = prev,
        currentPeriodLabel = currentLabel,
        previousPeriodLabel = current.listeningAge.previousYearLabel,
      )
  }

  fun sampleGenre(genre: WrappedGenreItem, playerConnection: PlayerConnection?) {
    if (playerConnection == null) return
    val token = ++activeSampleToken
    activeSampleJob?.cancel()
    activeSampleJob = viewModelScope.launch {
      if (_samplingGenre.value == genre.name && playerConnection.isPlaying.value) {
        playerConnection.pause()
        _samplingGenre.value = null
        _samplingTrackLabel.value = null
        return@launch
      }
      _samplingGenre.value = genre.name
      val localSong = genre.sampleSong
      if (localSong != null) {
        if (token != activeSampleToken) return@launch
        _samplingTrackLabel.value = "${localSong.title} · ${localSong.artistsText}"
        playerConnection.playQueue(
          YouTubeQueue(
            endpoint = WatchEndpoint(localSong.id),
            preloadItem = localSong.toMediaMetadata(),
          ),
        )
        return@launch
      }

      // Remote search fallback when no local/event song mapped to the genre
      val searched =
        withContext(Dispatchers.IO) {
          withTimeoutOrNull(3500L) {
            YouTube.search(genre.sampleQuery, YouTube.SearchFilter.FILTER_SONG)
              .getOrNull()
              ?.items
              ?.filterIsInstance<SongItem>()
              ?.firstOrNull()
          }
        }
      if (token != activeSampleToken) return@launch
      if (searched != null) {
        _samplingTrackLabel.value =
          "${searched.title} · ${searched.artists.joinToString(", ") { it.name }}"
        playerConnection.playQueue(
          YouTubeQueue(
            endpoint = WatchEndpoint(searched.id),
            preloadItem = searched.toMediaMetadata(),
          ),
        )
      } else {
        _samplingGenre.value = null
        _samplingTrackLabel.value = null
      }
    }
  }

  fun sampleSong(song: Song, playerConnection: PlayerConnection?) {
    if (playerConnection == null) return
    activeSampleToken++
    activeSampleJob?.cancel()
    activeSampleJob = null
    _samplingGenre.value = null
    _samplingTrackLabel.value = "${song.title} · ${song.artistsText}"
    playerConnection.playQueue(
      YouTubeQueue(
        endpoint = WatchEndpoint(song.id),
        preloadItem = song.toMediaMetadata(),
      ),
    )
  }

  fun sampleSongById(songId: String, title: String, playerConnection: PlayerConnection?) {
    if (playerConnection == null || songId.isBlank()) return
    val token = ++activeSampleToken
    activeSampleJob?.cancel()
    activeSampleJob = viewModelScope.launch {
      val dbSong = withContext(Dispatchers.IO) { database.getSongById(songId) }
      if (token != activeSampleToken) return@launch
      if (dbSong != null) {
        _samplingGenre.value = null
        _samplingTrackLabel.value = "${dbSong.title} · ${dbSong.artistsText}"
        playerConnection.playQueue(
          YouTubeQueue(
            endpoint = WatchEndpoint(dbSong.id),
            preloadItem = dbSong.toMediaMetadata(),
          ),
        )
      } else {
        _samplingGenre.value = null
        _samplingTrackLabel.value = title
        playerConnection.playQueue(YouTubeQueue(endpoint = WatchEndpoint(songId)))
      }
    }
  }

  fun loadWrappedData(range: WrappedTimeRange) {
    viewModelScope.launch(Dispatchers.IO) {
      val loadClearEpoch = WrappedHistoryStore.currentClearEpoch()
      _uiState.value = WrappedUiState.Loading

      val now = nowProvider()
      val (fromTimeStamp, toTimeStamp, yearLabel, referenceYear) = computeRangeBounds(range, now)

      val uniqueSongsCount = database.getUniqueSongCountInRange(fromTimeStamp, toTimeStamp).first()

      // Fallback cleanly to All Time if current year doesn't have enough listens yet
      if (uniqueSongsCount < 3) {
        val allTimeSongs = database.getUniqueSongCountInRange(0L, Long.MAX_VALUE).first()
        if (range != WrappedTimeRange.ALL_TIME && allTimeSongs >= 3) {
          _selectedRange.value = WrappedTimeRange.ALL_TIME
          loadWrappedData(WrappedTimeRange.ALL_TIME)
          return@launch
        }
        _uiState.value =
          WrappedUiState.InsufficientData(
            songsPlayed = uniqueSongsCount,
            minSongsRequired = 3,
          )
        return@launch
      }

      val prefs: Preferences? =
        withTimeoutOrNull(1000L) { runCatching { context.dataStore.data.first() }.getOrNull() }
      val hideVideoSongs = runCatching { prefs?.get(HideVideoSongsKey) }.getOrNull() ?: false

      val totalPlayTimeMs =
        database.getTotalPlayTimeInRange(fromTimeStamp, toTimeStamp).first() ?: 0L
      val uniqueArtistsCount =
        database.getUniqueArtistCountInRange(fromTimeStamp, toTimeStamp).first()
      val uniqueAlbumsCount =
        database.getUniqueAlbumCountInRange(fromTimeStamp, toTimeStamp).first()

      val events = database.eventsInRange(fromTimeStamp, toTimeStamp).first()
      val firstEventInRange =
        database.firstSongEventInRange(fromTimeStamp, toTimeStamp).first() ?: events.firstOrNull()

      val topSongsStats =
        database
          .mostPlayedSongsStats(
            fromTimeStamp = fromTimeStamp,
            limit = 50,
            toTimeStamp = toTimeStamp,
          )
          .first()
          .let { list -> if (hideVideoSongs) list.filter { !it.isVideo } else list }

      val topSongs =
        database
          .mostPlayedSongs(
            fromTimeStamp = fromTimeStamp,
            limit = 50,
            toTimeStamp = toTimeStamp,
            hideVideoSongs = hideVideoSongs,
          )
          .first()

      val topArtists =
        database
          .mostPlayedArtists(
            fromTimeStamp = fromTimeStamp,
            limit = 10,
            toTimeStamp = toTimeStamp,
          )
          .first()

      val artistStatsRows =
        database
          .mostPlayedArtistStatsInRange(
            fromTimeStamp = fromTimeStamp,
            toTimeStamp = toTimeStamp,
            limit = 10,
          )
          .first()

      val topAlbums =
        database
          .mostPlayedAlbums(
            fromTimeStamp = fromTimeStamp,
            limit = 10,
            toTimeStamp = toTimeStamp,
          )
          .first()

      val topSong = topSongs.firstOrNull()
      val topSongStat =
        topSongsStats.firstOrNull { it.id == topSong?.id } ?: topSongsStats.firstOrNull()
      val topArtist = topArtists.firstOrNull()
      val topAlbum = topAlbums.firstOrNull()

      val dateFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
      val monthFmt = DateTimeFormatter.ofPattern("MMMM", Locale.US)

      // Slide 1: Intro Track
      val introTrack = firstEventInRange?.song ?: topSongs.lastOrNull() ?: topSong
      val introTrackDateLabel = firstEventInRange?.event?.timestamp?.format(dateFmt)

      // Slide 2: Habit & circadian stats
      val totalMinutes = totalPlayTimeMs / 60_000L
      val circadian = WrappedAnalytics.computeCircadianSummary(events)
      val eventsBySongId = events.groupBy { it.song.id }

      // Slide 7: Top 3 Song Journey (lifetime discovery + range stats + peak month)
      val top3Ids = topSongs.take(3).map { it.id }
      val lifetimeSpans =
        if (top3Ids.isNotEmpty()) database.lifetimeSongPlaySpans(top3Ids).associateBy { it.songId }
        else emptyMap()
      val top3Journeys =
        topSongs.take(3).mapIndexed { idx, song ->
          val stat = topSongsStats.firstOrNull { it.id == song.id }
          val songEvents = eventsBySongId[song.id].orEmpty()
          val plays = stat?.songCountListened ?: songEvents.size
          val mins = (stat?.timeListened ?: songEvents.sumOf { it.event.playTime }) / 60_000L
          val earliestTs =
            lifetimeSpans[song.id]?.firstPlayedAt
              ?: songEvents.minOfOrNull {
                it.event.timestamp.toInstant(ZoneOffset.UTC).toEpochMilli()
              }
          val discoveredStr =
            earliestTs?.let {
              LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneOffset.UTC).format(dateFmt)
            } ?: yearLabel
          val peakMonth =
            songEvents
              .groupBy { it.event.timestamp.month }
              .maxByOrNull { (_, list) -> list.sumOf { it.event.playTime } }
              ?.key
              ?.let { m -> LocalDateTime.of(referenceYear, m, 1, 0, 0).format(monthFmt) }
              ?: circadian.peakMonthLabel
          SongJourneyItem(
            rank = idx + 1,
            song = song,
            playCount = plays.coerceAtLeast(1),
            minutesListened = mins,
            discoveredDateLabel = discoveredStr,
            peakMonthLabel = peakMonth,
          )
        }

      // Slide 8: Album Stats + Flippable Top Album Crate
      val top5AlbumEntries =
        topAlbums.take(5).map { album ->
          AlbumEntry(
            album = album,
            playCount = album.songCountListened ?: 0,
            minutesListened = (album.timeListened ?: 0L) / 60_000L,
          )
        }
      val topAlbumWithSongs = topAlbum?.let { database.albumWithSongs(it.id).first() }
      val crateTracks =
        topAlbumWithSongs?.songs?.ifEmpty { null }
          ?: topAlbum?.let { album -> topSongs.filter { it.song.albumId == album.id } }.orEmpty()
      val topAlbumCrate = topAlbum?.let { album ->
        AlbumCrateInfo(
          album = album,
          tracks = crateTracks,
          releaseYear = topAlbumWithSongs?.album?.year ?: album.album.year,
          playCount = album.songCountListened ?: crateTracks.size,
          minutesListened = (album.timeListened ?: 0L) / 60_000L,
          totalTracksCount = maxOf(album.album.songCount, crateTracks.size, 1),
        )
      }

      // Slide 9: Top Playlists (strictly within the active range; never substitute lifetime stats)
      val podcastIds = podcastShowStore.ids.value
      val playlistRows =
        database
          .mostPlayedPlaylistsInRange(fromTimeStamp, toTimeStamp, limit = 15)
          .first()
          .filterNot { it.playlistId in podcastIds || it.browseId in podcastIds }
      val allPlaylistMaps = database.allPlaylistSongMaps().first()
      val sampleSongByPlaylist = allPlaylistMaps.groupBy { it.playlistId }
      val top5Playlists =
        playlistRows.take(5).map { row ->
          WrappedPlaylistEntry(
            id = row.playlistId,
            browseId = row.browseId,
            name = row.name,
            thumbnailUrl = row.thumbnailUrl,
            songCount = row.songCount,
            songsPlayed = row.songsPlayed.coerceAtLeast(if (row.playCount > 0) 1 else 0),
            playCount = row.playCount,
            minutesListened = row.totalPlayTimeMs / 60_000L,
            isUserMix = row.isLocal || row.isEditable || row.browseId == null,
            sampleSongId = sampleSongByPlaylist[row.playlistId]?.firstOrNull()?.songId,
          )
        }

      // Slide 10: Podcasts
      val allPodcastEntries = runCatching {
        AppContextHolder.initialize(context)
        PodcastProgress.entries.value.values
      }
        .getOrDefault(emptyList())
      val rangedPodcasts = allPodcastEntries.filter { ep ->
        when (range) {
          WrappedTimeRange.ALL_TIME -> true
          WrappedTimeRange.THIS_YEAR ->
            ep.updatedAt == 0L || ep.updatedAt in fromTimeStamp..toTimeStamp
          WrappedTimeRange.LAST_YEAR -> ep.updatedAt in fromTimeStamp..toTimeStamp
        }
      }
      val groupedPodcasts =
        rangedPodcasts
          .groupBy { ep -> ep.showBrowseId ?: ep.show ?: ep.id }
          .map { (_, eps) ->
            val primary = eps.maxByOrNull { it.updatedAt } ?: eps.first()
            val listenedMs = eps.sumOf { ep ->
              if (ep.finished && ep.durationMs > 0L) ep.durationMs else ep.positionMs
            }
            WrappedPodcastEntry(
              id = primary.id,
              title = primary.title,
              showName = primary.show ?: primary.title,
              showBrowseId = primary.showBrowseId,
              thumbnailUrl = primary.thumbnailUrl,
              minutesListened = listenedMs / 60_000L,
              episodeCount = eps.size,
              completedEpisodes = eps.count { it.finished },
            )
          }
          .sortedByDescending { it.minutesListened }
      val totalPodcastMinutes = groupedPodcasts.sumOf { it.minutesListened }
      val totalPodcastEpisodes = rangedPodcasts.size

      // Slide 5: Genres (Last.fm / TasteProfile + offline deterministic inference)
      val tasteProfile =
        withTimeoutOrNull(1800L) { runCatching { tasteProfileProvider.get() }.getOrNull() }
      val fetchedTagsByArtist = fetchArtistGenreTags(topArtists.take(6).map { it.title })
      val songsWithTime =
        topSongs.take(25).map { song ->
          val timeMs =
            topSongsStats.firstOrNull { it.id == song.id }?.timeListened
              ?: eventsBySongId[song.id]?.sumOf { it.event.playTime }
              ?: song.song.totalPlayTime
          song to timeMs.coerceAtLeast(30_000L)
        }
      val (totalGenresCount, top5Genres) =
        WrappedAnalytics.resolveGenres(
          songsWithTime = songsWithTime,
          fetchedTagsByArtist = fetchedTagsByArtist,
          profileGenres = tasteProfile?.topGenres.orEmpty(),
        )

      // Slide 11 & 12: Rich Artist Stats & Trading Cards
      val topArtistsMap = topArtists.associateBy { it.id }
      val richArtists =
        if (artistStatsRows.isNotEmpty()) {
          artistStatsRows.take(5).map { row ->
            val artistObj =
              topArtistsMap[row.artistId]
                ?: echo.music.iad1tya.db.entities.Artist(
                  artist =
                    echo.music.iad1tya.db.entities.ArtistEntity(
                      id = row.artistId,
                      name = row.name,
                      thumbnailUrl = row.thumbnailUrl,
                    ),
                  songCount = row.playCount,
                  timeListened = row.totalPlayTimeMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                )
            val isNew =
              range != WrappedTimeRange.ALL_TIME && row.firstPlayedAt in fromTimeStamp..toTimeStamp
            val artistShare =
              if (totalPlayTimeMs > 0L) row.totalPlayTimeMs.toFloat() / totalPlayTimeMs.toFloat()
              else 0f
            val mins = row.totalPlayTimeMs / 60_000L
            val sharePct = (artistShare * 100f).roundToInt().coerceIn(0, 100)
            val shareText =
              if (sharePct > 0) "$sharePct% of your listening" else "<1% of your listening"
            val fanTierLabel =
              when {
                artistShare >= 0.30f || mins >= 600L -> "Headliner · $shareText"
                artistShare >= 0.15f || mins >= 240L -> "Heavy Rotation · $shareText"
                artistShare >= 0.08f || mins >= 90L -> "Core Favorite · $shareText"
                else -> "In Rotation · $shareText"
              }
            val artistTopSong = topSongs.firstOrNull { song ->
              song.artists.any { it.id == row.artistId }
            }
            val discDate =
              if (row.firstPlayedAt > 0L) {
                LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(row.firstPlayedAt),
                    ZoneOffset.UTC,
                  )
                  .format(dateFmt)
              } else null
            WrappedArtistEntry(
              artist = artistObj,
              playCount = row.playCount,
              minutesListened = mins,
              uniqueSongsPlayed = row.uniqueSongsPlayed,
              isNewlyDiscovered = isNew,
              fanPercentileLabel = fanTierLabel,
              discoveredDateLabel = discDate,
              topSongForArtist = artistTopSong,
            )
          }
        } else {
          topArtists.take(5).map { artist ->
            val mins = (artist.timeListened ?: 0) / 60_000L
            WrappedArtistEntry(
              artist = artist,
              playCount = artist.songCount,
              minutesListened = mins,
              uniqueSongsPlayed = artist.songCount.coerceAtLeast(1),
              isNewlyDiscovered = false,
              fanPercentileLabel = "In Rotation",
              topSongForArtist =
                topSongs.firstOrNull { song -> song.artists.any { it.id == artist.id } },
            )
          }
        }
      val newArtistsDiscoveredCount =
        if (range == WrappedTimeRange.ALL_TIME) {
          uniqueArtistsCount
        } else {
          database.countFirstPlayedArtistsInRange(fromTimeStamp, toTimeStamp).first()
        }

      val tradingCards = richArtists.mapIndexed { index, entry ->
        val artistTags = fetchedTagsByArtist[entry.artist.title.trim().lowercase()].orEmpty()
        val genre =
          artistTags.firstOrNull()?.replaceFirstChar { it.titlecase(Locale.US) }
            ?: top5Genres.firstOrNull()?.name
            ?: "Signature Sound"
        ArtistTradingCardData(
          rank = index + 1,
          artistId = entry.artist.id,
          artistName = entry.artist.title,
          thumbnailUrl =
            entry.artist.thumbnailUrl?.ifBlank { null } ?: entry.topSongForArtist?.thumbnailUrl,
          minutesListened = entry.minutesListened,
          playCount = entry.playCount,
          uniqueSongsPlayed = entry.uniqueSongsPlayed,
          signatureTrackTitle =
            entry.topSongForArtist?.title ?: "${entry.uniqueSongsPlayed} tracks in rotation",
          signatureTrackId = entry.topSongForArtist?.id,
          fanTierLabel = entry.fanPercentileLabel,
          rarityLabel =
            when (index) {
              0 -> "HEADLINER · 1 OF 1"
              1 -> "PLATINUM FOIL"
              2 -> "GOLD PRESSING"
              else -> "COLLECTOR'S CUT"
            },
          discoveryLabel =
            if (entry.isNewlyDiscovered && entry.discoveredDateLabel != null) {
              "Discovered ${entry.discoveredDateLabel}"
            } else if (entry.discoveredDateLabel != null) {
              "In rotation since ${entry.discoveredDateLabel}"
            } else {
              "${entry.uniqueSongsPlayed} tracks spun"
            },
          primaryGenre = genre,
        )
      }

      // Slide 3: Listening Age (#1006) — combine stored previous snapshot or prior DB year
      val persistedPrev = WrappedHistoryStore.findPreviousSnapshot(context, referenceYear)
      val priorDbAge =
        if (persistedPrev == null && range != WrappedTimeRange.ALL_TIME) {
          computePreviousYearDbAge(referenceYear)
        } else null
      val previousAge = persistedPrev?.listeningAge ?: priorDbAge?.first
      val previousYearLabel = persistedPrev?.year?.toString() ?: priorDbAge?.second

      val initialTrackSignals = songsWithTime.map { (song, weightMs) ->
        TrackReleaseSignal(
          title = song.title,
          artistName = song.artistsText,
          releaseYear = resolveUsableReleaseYear(song, referenceYear),
          playTimeMs = weightMs,
        )
      }
      val listeningAge =
        WrappedAnalytics.computeListeningAge(
          tracks = initialTrackSignals,
          referenceYear = referenceYear,
          previousAge = previousAge,
          previousYearLabel = previousYearLabel,
          fallbackGenres = top5Genres.map { it.name },
        )

      // Slide 4: Sound Status (6 statuses)
      val skipStats = runCatching {
        database.songPlayStatsDao.mostPlayedSince(0L, 40)
      }
        .getOrNull()
        .orEmpty()
      val totalStatsPlays = skipStats.sumOf { it.playCount + it.skipCount }
      val skipRatio =
        if (totalStatsPlays > 0) skipStats.sumOf { it.skipCount }.toFloat() / totalStatsPlays
        else 0.1f
      val topArtistPlayMs = artistStatsRows.firstOrNull()?.totalPlayTimeMs ?: 0L
      val topArtistShare =
        if (totalPlayTimeMs > 0L) (topArtistPlayMs.toFloat() / totalPlayTimeMs).coerceIn(0f, 1f)
        else 0f
      val top3SongsPlayMs = top3Journeys.sumOf { it.minutesListened * 60_000L }
      val top3Share =
        if (totalPlayTimeMs > 0L) (top3SongsPlayMs.toFloat() / totalPlayTimeMs).coerceIn(0f, 1f)
        else 0f

      val soundStatus =
        WrappedAnalytics.assignSoundStatus(
          ListeningHabitMetrics(
            totalMinutes = totalMinutes,
            totalPlays =
              events.size.coerceAtLeast(topSongsStats.sumOf { it.songCountListened ?: 0 }),
            uniqueSongsCount = uniqueSongsCount,
            uniqueArtistsCount = uniqueArtistsCount,
            uniqueAlbumsCount = uniqueAlbumsCount,
            totalGenresCount = totalGenresCount,
            activeDaysCount = circadian.activeDaysCount,
            longestStreakDays = circadian.longestStreakDays,
            peakHour = circadian.peakHour,
            nightShare = circadian.nightShare,
            morningShare = circadian.morningShare,
            topArtistShare = topArtistShare,
            top3SongsShare = top3Share,
            newArtistsCount = newArtistsDiscoveredCount,
            skipRatio = skipRatio,
            podcastMinutes = totalPodcastMinutes,
          ),
        )

      // Slide 13: Listening Place
      val countryCode = prefs?.get(ContentCountryKey)
      val countryName = countryCode?.let { CountryCodeToName[it] }
      val listeningPlace =
        WrappedAnalytics.resolveListeningPlace(
          topGenres = top5Genres,
          circadian = circadian,
          countryName = countryName,
        )

      // Slide 15: Time Machine (all years since first join)
      val firstEverEvent = database.firstEvent().first()
      val yearlyRows = database.yearlyListeningEvolution().first()
      val timeMachineYears = yearlyRows.map { row ->
        val yStart = LocalDateTime.of(row.year, 1, 1, 0, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val yEnd =
          LocalDateTime.of(row.year, 12, 31, 23, 59, 59).toInstant(ZoneOffset.UTC).toEpochMilli()
        val yearTopSong =
          database.mostPlayedSongs(yStart, limit = 1, toTimeStamp = yEnd).first().firstOrNull()
        val yearTopArtist =
          database.mostPlayedArtistStatsInRange(yStart, yEnd, limit = 1).first().firstOrNull()
        TimeMachineYear(
          year = row.year,
          totalMinutes = row.totalPlayTimeMs / 60_000L,
          uniqueSongs = row.uniqueSongs,
          uniqueArtists = row.uniqueArtists,
          topSongTitle = yearTopSong?.title,
          topArtistName = yearTopArtist?.name,
        )
      }
      val memberSinceLabel =
        firstEverEvent?.event?.timestamp?.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.US))
          ?: yearLabel
      val currentYearMinutes = timeMachineYears.lastOrNull()?.totalMinutes ?: totalMinutes
      val priorYearMinutes = timeMachineYears.dropLast(1).lastOrNull()?.totalMinutes
      val growthLabel =
        when {
          priorYearMinutes != null && priorYearMinutes > 0L -> {
            val pct =
              (((currentYearMinutes - priorYearMinutes).toDouble() / priorYearMinutes) * 100.0)
                .roundToInt()
            if (pct >= 0) "+$pct% listening vs ${timeMachineYears.dropLast(1).last().year}"
            else "$pct% shift vs ${timeMachineYears.dropLast(1).last().year}"
          }
          timeMachineYears.size <= 1 -> "Year One · Origin Chapter"
          else -> "${timeMachineYears.size} years on Echo"
        }
      val timeMachine =
        TimeMachineSummary(
          memberSinceLabel = memberSinceLabel,
          years = timeMachineYears,
          growthLabel = growthLabel,
          isSingleYearOrigin = timeMachineYears.size <= 1,
        )

      // Slide 16: Listening Receipts
      val playlistMetaMap =
        database.allPlaylistsWithThumbnails().first().associate { pl ->
          pl.id to (pl.title to (pl.playlist.thumbnailUrl ?: pl.thumbnails.firstOrNull()))
        }
      val targetYearForReceipts =
        when (range) {
          WrappedTimeRange.THIS_YEAR -> referenceYear
          WrappedTimeRange.LAST_YEAR -> referenceYear
          WrappedTimeRange.ALL_TIME -> null
        }
      val monthlyReceipts =
        WrappedAnalytics.buildMonthlyReceipts(
          events = events,
          playlistSongMaps = allPlaylistMaps,
          playlistNamesById = playlistMetaMap,
          podcastEpisodes = allPodcastEntries,
          targetYear = targetYearForReceipts,
        )

      // Slide 14: Year as a Book
      val userDisplayName =
        prefs?.get(SpotifyAccountNameKey)?.takeIf { it.isNotBlank() }
          ?: prefs?.get(LastFMUsernameKey)?.takeIf { it.isNotBlank() }
      val activeMonthsCount = monthlyReceipts.itemsFor(ReceiptCategory.SONGS).size.coerceAtLeast(1)
      val yearBook =
        WrappedAnalytics.generateYearBook(
          yearLabel = yearLabel,
          topGenres = top5Genres,
          soundStatus = soundStatus,
          topArtistName = topArtist?.title,
          topSongTitle = topSong?.title,
          peakMonthLabel = circadian.peakMonthLabel,
          activeMonthsCount = activeMonthsCount,
          uniqueSongsCount = uniqueSongsCount,
          totalMinutes = totalMinutes,
          listeningAge = listeningAge,
          authorName = userDisplayName,
        )

      // Slide 17: Thank You Message
      val topPod = groupedPodcasts.firstOrNull()
      val topArtistEntry = richArtists.firstOrNull()
      val thankYouNote =
        ThankYouProfile(
          topArtistName = topArtist?.title ?: "Your Favorite Artists",
          topArtistAvatarUrl = topArtist?.thumbnailUrl ?: topSong?.thumbnailUrl,
          artistMinutes = topArtistEntry?.minutesListened ?: totalMinutes,
          artistMessage =
            if (topArtist != null) {
              "Thank you for spinning ${topArtist.title} for ${topArtistEntry?.minutesListened ?: 0} minutes this year — every late-night queue and full-volume chorus meant everything."
            } else {
              "Thank you for pressing play on Echo Music every day this year."
            },
          runnerUpArtistNames = topArtists.drop(1).take(3).map { it.title },
          topPodcastShowName = topPod?.showName,
          podcastHostAvatarUrl = topPod?.thumbnailUrl,
          podcastMinutes = totalPodcastMinutes,
          podcastMessage =
            if (topPod != null) {
              "\"Thanks for tuning into ${topPod.showName} (${totalPodcastMinutes}m tracked episode progress) — see you on the next episode.\""
            } else {
              "Ready for deeper stories next year? Explore podcast shows inside Echo Music whenever you want a break between tracks."
            },
        )

      val wrappedData =
        WrappedData(
          timeRange = range,
          yearLabel = yearLabel,
          totalPlayTimeMs = totalPlayTimeMs,
          totalMinutes = totalMinutes,
          uniqueSongsCount = uniqueSongsCount,
          uniqueArtistsCount = uniqueArtistsCount,
          uniqueAlbumsCount = uniqueAlbumsCount,
          topSong = topSong,
          topSongStats = topSongStat,
          top5Songs = topSongs.take(5),
          top5SongsStats = topSongsStats.take(5),
          topArtist = topArtist,
          top5Artists = topArtists.take(5),
          topAlbum = topAlbum,
          top5Albums = topAlbums.take(5),
          dominantVibe = soundStatus.headline,
          introTrack = introTrack,
          introTrackDateLabel = introTrackDateLabel,
          totalPlaysCount = events.size,
          activeDaysCount = circadian.activeDaysCount,
          longestStreakDays = circadian.longestStreakDays,
          peakHour = circadian.peakHour,
          peakTimeOfDayLabel = circadian.peakTimeOfDayLabel,
          peakMonthLabel = circadian.peakMonthLabel,
          isLowListeningUser = totalMinutes in 0L until 300L,
          listeningAge = listeningAge,
          soundStatus = soundStatus,
          totalGenresCount = totalGenresCount,
          top5Genres = top5Genres,
          top3SongJourneys = top3Journeys,
          top5AlbumEntries = top5AlbumEntries,
          topAlbumCrate = topAlbumCrate,
          top5Playlists = top5Playlists,
          totalPodcastMinutes = totalPodcastMinutes,
          totalPodcastEpisodes = totalPodcastEpisodes,
          topPodcasts = groupedPodcasts.take(5),
          top5ArtistEntries = richArtists,
          newArtistsDiscoveredCount = newArtistsDiscoveredCount,
          tradingCards = tradingCards,
          listeningPlace = listeningPlace,
          yearBook = yearBook,
          timeMachine = timeMachine,
          monthlyReceipts = monthlyReceipts,
          thankYouNote = thankYouNote,
        )

      if (WrappedHistoryStore.currentClearEpoch() != loadClearEpoch) {
        _uiState.value = WrappedUiState.InsufficientData(songsPlayed = 0, minSongsRequired = 3)
        return@launch
      }

      if (range == WrappedTimeRange.THIS_YEAR) {
        WrappedHistoryStore.saveSnapshot(
          context = context,
          year = referenceYear,
          snapshot =
            SavedWrappedSnapshot(
              year = referenceYear,
              listeningAge = listeningAge.age,
              totalMinutes = totalMinutes,
              topArtistName = topArtist?.title,
              topSongTitle = topSong?.title,
              soundStatusName = soundStatus.headline,
              savedAtMillis = System.currentTimeMillis(),
            ),
          expectedClearEpoch = loadClearEpoch,
        )
      }

      _uiState.value = WrappedUiState.Ready(wrappedData)

      // Opportunistically enrich missing release years in background and refresh Listening Age
      hydrateMissingYearsAndUpdate(
        wrappedData = wrappedData,
        topSongs = topSongs.take(8),
        songsWithTime = songsWithTime,
        referenceYear = referenceYear,
        range = range,
        loadClearEpoch = loadClearEpoch,
      )
    }
  }

  private fun resolveUsableReleaseYear(
    song: Song,
    referenceYear: Int,
    fallbackYear: Int? = null,
  ): Int? =
    listOf(song.song.year, song.album?.year, song.song.date?.year, fallbackYear).firstOrNull {
      candidate ->
      candidate != null && candidate in 1945..referenceYear
    }

  private suspend fun computePreviousYearDbAge(currentYear: Int): Pair<Int, String>? {
    val prevYear = currentYear - 1
    val start = LocalDateTime.of(prevYear, 1, 1, 0, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    val end =
      LocalDateTime.of(prevYear, 12, 31, 23, 59, 59).toInstant(ZoneOffset.UTC).toEpochMilli()
    val prevSongs = database.mostPlayedSongs(start, limit = 15, toTimeStamp = end).first()
    if (prevSongs.size < 2) return null
    val stats = database.mostPlayedSongsStats(start, limit = 15, toTimeStamp = end).first()
    val signals = prevSongs.map { s ->
      val w = stats.firstOrNull { it.id == s.id }?.timeListened ?: s.song.totalPlayTime
      TrackReleaseSignal(
        title = s.title,
        artistName = s.artistsText,
        releaseYear = resolveUsableReleaseYear(s, prevYear),
        playTimeMs = w.coerceAtLeast(30_000L),
      )
    }
    val ageRes = WrappedAnalytics.computeListeningAge(signals, prevYear)
    return ageRes.age to prevYear.toString()
  }

  private suspend fun fetchArtistGenreTags(artistNames: List<String>): Map<String, List<String>> =
    coroutineScope {
      artistNames
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .map { artist ->
          async {
            val tags =
              withTimeoutOrNull(1500L) {
                  runCatching { genresRepository.genresForTrack("wrapped|$artist") }.getOrNull()
                }
                .orEmpty()
            artist.lowercase() to tags
          }
        }
        .map { it.await() }
        .toMap()
    }

  private suspend fun hydrateMissingYearsAndUpdate(
    wrappedData: WrappedData,
    topSongs: List<Song>,
    songsWithTime: List<Pair<Song, Long>>,
    referenceYear: Int,
    range: WrappedTimeRange,
    loadClearEpoch: Long,
  ) {
    val missing = topSongs.filter { resolveUsableReleaseYear(it, referenceYear) == null }.take(5)
    if (missing.isEmpty()) return

    val verifiedYears = mutableMapOf<String, Int>()
    val estimatedUploadYears = mutableMapOf<String, Int>()
    for (song in missing) {
      val (verifiedYear, uploadYear) =
        withTimeoutOrNull(1800L) {
          val albumYear =
            song.song.albumId?.let { albumId ->
              YouTube.album(albumId, withSongs = false).getOrNull()?.album?.year
            }
          if (albumYear != null && albumYear in 1945..referenceYear) {
            song.song.albumId?.let { database.updateAlbumYearIfMissing(it, albumYear) }
            albumYear to null
          } else {
            val mediaInfo = YouTube.getMediaInfo(song.id).getOrNull()
            val parsedUpload =
              mediaInfo?.uploadDate?.let { raw ->
                Regex("(19|20)\\d{2}").find(raw)?.value?.toIntOrNull()?.takeIf {
                  it in 1945..referenceYear
                }
              }
            null to parsedUpload
          }
        } ?: (null to null)

      if (verifiedYear != null) {
        database.updateSongYearIfMissing(song.id, verifiedYear)
        verifiedYears[song.id] = verifiedYear
      } else if (uploadYear != null) {
        // Keep upload-year heuristics in memory only; never persist uploadDate as release year.
        estimatedUploadYears[song.id] = uploadYear
      }
    }

    if (verifiedYears.isEmpty() && estimatedUploadYears.isEmpty()) return
    if (WrappedHistoryStore.currentClearEpoch() != loadClearEpoch) return

    val refreshedSignals = songsWithTime.map { (song, weightMs) ->
      TrackReleaseSignal(
        title = song.title,
        artistName = song.artistsText,
        releaseYear =
          resolveUsableReleaseYear(
            song = song,
            referenceYear = referenceYear,
            fallbackYear = verifiedYears[song.id] ?: estimatedUploadYears[song.id],
          ),
        playTimeMs = weightMs,
      )
    }
    val updatedAge =
      WrappedAnalytics.computeListeningAge(
        tracks = refreshedSignals,
        referenceYear = referenceYear,
        previousAge = wrappedData.listeningAge.previousAge,
        previousYearLabel = wrappedData.listeningAge.previousYearLabel,
        fallbackGenres = wrappedData.top5Genres.map { it.name },
      )
    val latest = (_uiState.value as? WrappedUiState.Ready)?.data ?: return
    if (
      latest.timeRange == wrappedData.timeRange &&
        _listeningAgeGuessEvaluation.value == null &&
        WrappedHistoryStore.currentClearEpoch() == loadClearEpoch
    ) {
      _uiState.value = WrappedUiState.Ready(latest.copy(listeningAge = updatedAge))
      if (range == WrappedTimeRange.THIS_YEAR) {
        WrappedHistoryStore.saveSnapshot(
          context = context,
          year = referenceYear,
          snapshot =
            SavedWrappedSnapshot(
              year = referenceYear,
              listeningAge = updatedAge.age,
              totalMinutes = latest.totalMinutes,
              topArtistName = latest.topArtist?.title,
              topSongTitle = latest.topSong?.title,
              soundStatusName = latest.soundStatus.headline,
              savedAtMillis = System.currentTimeMillis(),
            ),
          expectedClearEpoch = loadClearEpoch,
        )
      }
    }
  }

  fun createWrappedPlaylist(data: WrappedData, onComplete: (Boolean) -> Unit) {
    if (_isPlaylistSaving.value) return
    _isPlaylistSaving.value = true

    viewModelScope.launch(Dispatchers.IO) {
      try {
        val now = nowProvider()
        val playlistName = "My Top Songs ${data.yearLabel}"
        val coverUrl = data.topSong?.thumbnailUrl ?: data.top5Songs.firstOrNull()?.thumbnailUrl
        val playlistEntity =
          PlaylistEntity(
            name = playlistName,
            thumbnailUrl = coverUrl,
            bookmarkedAt = now,
            isLocal = true,
            isEditable = true,
          )
        database.insert(playlistEntity)
        val playlistId = playlistEntity.id

        val (fromMs, toMs, _, _) = computeRangeBounds(data.timeRange, now)
        val prefs: Preferences? =
          withTimeoutOrNull(1000L) { runCatching { context.dataStore.data.first() }.getOrNull() }
        val hideVideoSongs = runCatching { prefs?.get(HideVideoSongsKey) }.getOrNull() ?: false
        val songsToInsert =
          database
            .mostPlayedSongs(
              fromTimeStamp = fromMs,
              limit = 50,
              toTimeStamp = toMs,
              hideVideoSongs = hideVideoSongs,
            )
            .first()
            .ifEmpty { data.top5Songs }

        songsToInsert.take(50).forEachIndexed { index, song ->
          database.insert(
            PlaylistSongMap(playlistId = playlistId, songId = song.id, position = index),
          )
        }

        _isPlaylistSaving.value = false
        if (_selectedRange.value == data.timeRange) {
          _savedPlaylistId.value = playlistId
          _playlistSaved.value = true
        }
        withContext(Dispatchers.Main) {
          onComplete(true)
        }
      } catch (e: Exception) {
        _isPlaylistSaving.value = false
        withContext(Dispatchers.Main) {
          onComplete(false)
        }
      }
    }
  }

  private data class RangeBounds(
    val fromMs: Long,
    val toMs: Long,
    val label: String,
    val referenceYear: Int,
  )

  private fun computeRangeBounds(range: WrappedTimeRange, now: LocalDateTime): RangeBounds =
    when (range) {
      WrappedTimeRange.THIS_YEAR -> {
        val startOfYear = now.withDayOfYear(1).withHour(0).withMinute(0).withSecond(0)
        RangeBounds(
          fromMs = startOfYear.toInstant(ZoneOffset.UTC).toEpochMilli(),
          toMs = now.toInstant(ZoneOffset.UTC).toEpochMilli(),
          label = now.year.toString(),
          referenceYear = now.year,
        )
      }
      WrappedTimeRange.LAST_YEAR -> {
        val lastYear = now.minusYears(1)
        val startOfYear = lastYear.withDayOfYear(1).withHour(0).withMinute(0).withSecond(0)
        val endOfYear =
          lastYear.withMonth(12).withDayOfMonth(31).withHour(23).withMinute(59).withSecond(59)
        RangeBounds(
          fromMs = startOfYear.toInstant(ZoneOffset.UTC).toEpochMilli(),
          toMs = endOfYear.toInstant(ZoneOffset.UTC).toEpochMilli(),
          label = lastYear.year.toString(),
          referenceYear = lastYear.year,
        )
      }
      WrappedTimeRange.ALL_TIME -> {
        RangeBounds(
          fromMs = 0L,
          toMs = now.toInstant(ZoneOffset.UTC).toEpochMilli(),
          label = "All-Time",
          referenceYear = now.year,
        )
      }
    }
}
