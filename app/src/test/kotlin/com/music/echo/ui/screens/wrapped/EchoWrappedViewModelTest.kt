package com.music.echo.ui.screens.wrapped

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.room.Room
import echo.music.iad1tya.db.InternalDatabase
import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.db.entities.AlbumArtistMap
import echo.music.iad1tya.db.entities.AlbumEntity
import echo.music.iad1tya.db.entities.ArtistEntity
import echo.music.iad1tya.db.entities.Event
import echo.music.iad1tya.db.entities.PlaylistEntity
import echo.music.iad1tya.db.entities.PlaylistSongMap
import echo.music.iad1tya.db.entities.SongAlbumMap
import echo.music.iad1tya.db.entities.SongArtistMap
import echo.music.iad1tya.db.entities.SongEntity
import echo.music.iad1tya.generate.FakePreferencesDataStore
import echo.music.iad1tya.generate.FakeSongPlayStatsDao
import echo.music.iad1tya.generate.FakeTasteProfileDao
import echo.music.iad1tya.generate.GenresRepository
import echo.music.iad1tya.generate.TasteProfile
import echo.music.iad1tya.generate.TasteProfileProvider
import echo.music.iad1tya.utils.PodcastShowStore
import echo.music.iad1tya.utils.lastfm.LastFmTasteApi
import echo.music.iad1tya.utils.lastfm.SimilarArtist
import echo.music.iad1tya.utils.lastfm.SimilarTrack
import echo.music.iad1tya.utils.lastfm.Tag
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private class NoOpTasteApi : LastFmTasteApi {
  override suspend fun getSimilarTracks(artist: String, track: String): Result<List<SimilarTrack>> =
    Result.success(emptyList())

  override suspend fun getSimilarArtists(artist: String): Result<List<SimilarArtist>> =
    Result.success(emptyList())

  override suspend fun getTopTags(artist: String): Result<List<Tag>> =
    Result.success(listOf(Tag("synthwave", 100), Tag("electronic", 80)))

  override suspend fun getUserTopArtists(user: String, limit: Int): Result<List<String>> =
    Result.success(emptyList())

  override suspend fun getUserTopTracks(user: String, limit: Int): Result<List<SimilarTrack>> =
    Result.success(emptyList())

  override suspend fun getUserTopTags(user: String, limit: Int): Result<List<Tag>> =
    Result.success(listOf(Tag("synthwave", 95), Tag("indie", 70)))
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EchoWrappedViewModelTest {
  private val testDispatcher = StandardTestDispatcher()
  private lateinit var internalDb: InternalDatabase
  private lateinit var database: MusicDatabase
  private lateinit var genresRepository: GenresRepository
  private lateinit var tasteProfileProvider: TasteProfileProvider
  private lateinit var podcastShowStore: PodcastShowStore

  @Before
  fun setup() {
    Dispatchers.setMain(testDispatcher)
    val context = RuntimeEnvironment.getApplication()
    echo.music.iad1tya.utils.AppContextHolder.initialize(context)
    WrappedHistoryStore.clearAll(context)
    internalDb =
      Room.inMemoryDatabaseBuilder(context, InternalDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    database = MusicDatabase(internalDb)
    val api = NoOpTasteApi()
    val provider =
      object :
        TasteProfileProvider(
          tasteProfileDao = FakeTasteProfileDao(),
          lastFmTasteApi = api,
          dataStore = FakePreferencesDataStore(mutablePreferencesOf()),
          songPlayStatsDao = FakeSongPlayStatsDao(),
        ) {
        override suspend fun get(forceRefresh: Boolean): TasteProfile =
          TasteProfile(
            topArtistNames = listOf("the midnight"),
            topTrackKeys = listOf("sunset|the midnight"),
            topGenres = listOf("synthwave", "electronic"),
            fetchedAtMillis = System.currentTimeMillis(),
          )
      }
    tasteProfileProvider = provider
    genresRepository =
      GenresRepository(
        database = database,
        tasteApi = api,
        tasteProfileProvider = provider,
      )
    podcastShowStore = PodcastShowStore(context)
  }

  @After
  fun teardown() {
    WrappedHistoryStore.clearAll(RuntimeEnvironment.getApplication())
    internalDb.close()
    Dispatchers.resetMain()
  }

  private val fixedNow: LocalDateTime = LocalDateTime.of(2026, 6, 15, 18, 0)

  private fun createViewModel(now: LocalDateTime = fixedNow): EchoWrappedViewModel =
    EchoWrappedViewModel(
      context = RuntimeEnvironment.getApplication(),
      database = database,
      genresRepository = genresRepository,
      tasteProfileProvider = tasteProfileProvider,
      podcastShowStore = podcastShowStore,
      nowProvider = { now },
    )

  private fun awaitReadyOrInsufficient(
    vm: EchoWrappedViewModel,
    timeoutMs: Long = 8_000L,
  ): WrappedUiState {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (vm.uiState.value is WrappedUiState.Loading && System.currentTimeMillis() < deadline) {
      Thread.sleep(25)
    }
    return vm.uiState.value
  }

  @Test
  fun emptyDatabaseTransitionsToInsufficientDataWithoutCrashing() =
    runTest(testDispatcher) {
      val vm = createViewModel()
      advanceUntilIdle()
      val state = awaitReadyOrInsufficient(vm)
      assertTrue("Expected InsufficientData, got $state", state is WrappedUiState.InsufficientData)
      val insufficient = state as WrappedUiState.InsufficientData
      assertEquals(0, insufficient.songsPlayed)
      assertEquals(3, insufficient.minSongsRequired)
    }

  @Test
  fun populatesAllSlidesDataForReturningMultiYearUserAndSavesTopSongsPlaylist() =
    runTest(testDispatcher) {
      val thisYear = fixedNow.year
      val prevYear = thisYear - 1

      val dao = internalDb.dao
      dao.insert(ArtistEntity(id = "UC_A1", name = "The Midnight"))
      dao.insert(ArtistEntity(id = "UC_A2", name = "Gunship"))
      dao.insert(ArtistEntity(id = "UC_A3", name = "FM-84"))

      dao.insert(
        AlbumEntity(
          id = "AL_1",
          title = "Endless Summer",
          year = 2016,
          songCount = 3,
          duration = 700,
        ),
      )
      dao.insert(AlbumArtistMap(albumId = "AL_1", artistId = "UC_A1", order = 0))

      val tracks =
        listOf(
          SongEntity(
            id = "s1",
            title = "Sunset",
            year = 2016,
            albumId = "AL_1",
            albumName = "Endless Summer",
          ),
          SongEntity(
            id = "s2",
            title = "Jason",
            year = 2016,
            albumId = "AL_1",
            albumName = "Endless Summer",
          ),
          SongEntity(id = "s3", title = "Tech Noir", year = 2015, albumId = null),
          SongEntity(id = "s4", title = "Running in the Night", year = 2016, albumId = null),
        )
      tracks.forEachIndexed { idx, s ->
        dao.insert(s)
        dao.insert(
          SongArtistMap(songId = s.id, artistId = if (idx < 2) "UC_A1" else "UC_A2", position = 0),
        )
        if (s.albumId != null) {
          dao.insert(SongAlbumMap(songId = s.id, albumId = s.albumId!!, index = idx))
        }
      }

      dao.insert(PlaylistEntity(id = "PL_SYNTH", name = "Night Drive Synthwave", isLocal = true))
      dao.insert(PlaylistSongMap(playlistId = "PL_SYNTH", songId = "s1", position = 0))
      dao.insert(PlaylistSongMap(playlistId = "PL_SYNTH", songId = "s3", position = 1))

      // Prior year events so user qualifies as a returning user with prior Listening Age
      dao.insert(
        Event(
          songId = "s3",
          timestamp = LocalDateTime.of(prevYear, 5, 10, 22, 0),
          playTime = 400_000L,
        ),
      )
      dao.insert(
        Event(
          songId = "s4",
          timestamp = LocalDateTime.of(prevYear, 6, 12, 23, 0),
          playTime = 350_000L,
        ),
      )

      // Current year events (intro track = s1 in Jan)
      dao.insert(
        Event(
          songId = "s1",
          timestamp = LocalDateTime.of(thisYear, 1, 5, 22, 15),
          playTime = 600_000L,
        ),
      )
      dao.insert(
        Event(
          songId = "s2",
          timestamp = LocalDateTime.of(thisYear, 2, 14, 23, 0),
          playTime = 300_000L,
        ),
      )
      dao.insert(
        Event(
          songId = "s3",
          timestamp = LocalDateTime.of(thisYear, 2, 15, 21, 0),
          playTime = 240_000L,
        ),
      )
      dao.insert(
        Event(
          songId = "s4",
          timestamp = LocalDateTime.of(thisYear, 3, 2, 23, 45),
          playTime = 180_000L,
        ),
      )

      val vm = createViewModel()
      val state = awaitReadyOrInsufficient(vm)

      val ready = state as? WrappedUiState.Ready
      assertNotNull("Expected WrappedUiState.Ready, got $state", ready)
      val data = ready!!.data

      // Slide 1: Intro track
      assertEquals("s1", data.introTrack?.id)
      // Slide 2: Low listening (< 300 min) flagged cleanly
      assertTrue(data.isLowListeningUser)
      assertTrue(data.totalMinutes >= 20L)
      // Slide 3: Listening Age + returning-user prior age from 2025 history
      assertNotNull(data.listeningAge.previousAge)
      assertNull(vm.listeningAgeGuessEvaluation.value)
      vm.submitListeningAgeGuess(ListeningAgeGuess.SAME)
      assertNotNull(vm.listeningAgeGuessEvaluation.value)
      // Slide 4: Sound Status
      assertTrue(data.soundStatus.traits.isNotEmpty())
      // Slide 5: Genres
      assertTrue(data.totalGenresCount >= 1)
      assertTrue(data.top5Genres.isNotEmpty())
      // Slide 6 & 7: Top 3 Song Journeys
      assertEquals(3, data.top3SongJourneys.size)
      // Slide 8: Album Crate
      assertEquals("AL_1", data.topAlbumCrate?.album?.id)
      assertTrue(data.topAlbumCrate!!.tracks.isNotEmpty())
      // Slide 9: Playlists
      assertEquals("PL_SYNTH", data.top5Playlists.first().id)
      // Slide 11 & 12: Artist Stats & Trading Cards
      assertTrue(data.top5ArtistEntries.isNotEmpty())
      assertTrue(data.tradingCards.isNotEmpty())
      // Slide 15: Time Machine spans both prevYear and thisYear
      assertTrue(data.timeMachine.years.size >= 2)
      // Slide 16: Monthly Receipts populated
      assertTrue(data.monthlyReceipts.itemsFor(ReceiptCategory.SONGS).isNotEmpty())
      assertTrue(data.monthlyReceipts.itemsFor(ReceiptCategory.PLAYLISTS).isNotEmpty())

      // Save Top Songs Playlist flow
      var savedResult: Boolean? = null
      vm.createWrappedPlaylist(data) { ok -> savedResult = ok }
      var saveAttempts = 0
      while (savedResult == null && saveAttempts < 120) {
        testDispatcher.scheduler.advanceUntilIdle()
        if (savedResult == null) Thread.sleep(25)
        saveAttempts++
      }
      assertEquals(true, savedResult)
      assertTrue(vm.playlistSaved.value)
      assertNotNull(vm.savedPlaylistId.value)
      val savedSongs = dao.playlistSongs(vm.savedPlaylistId.value!!).first()
      assertEquals(4, savedSongs.size)

      // Verify EchoWrappedViewModel persisted the current-year snapshot itself
      val ctx = RuntimeEnvironment.getApplication()
      val persisted = WrappedHistoryStore.findPreviousSnapshot(ctx, thisYear + 1)
      assertNotNull(persisted)
      assertEquals(thisYear, persisted?.year)
      assertEquals(data.listeningAge.age, persisted?.listeningAge)
    }

  @Test
  fun historyStoreRoundTripsClearsAllAndBlocksStaleWrites() {
    val ctx = RuntimeEnvironment.getApplication()
    val epochBeforeClear = WrappedHistoryStore.currentClearEpoch()
    WrappedHistoryStore.saveSnapshot(
      ctx,
      2024,
      SavedWrappedSnapshot(
        year = 2024,
        listeningAge = 29,
        totalMinutes = 400L,
        topArtistName = "FM-84",
        topSongTitle = "Running in the Night",
        soundStatusName = SoundStatusType.NIGHT_FREQUENCY.title,
        savedAtMillis = 1_700_000_000_000L,
      ),
      expectedClearEpoch = epochBeforeClear,
    )
    val restored = WrappedHistoryStore.findPreviousSnapshot(ctx, 2025)
    assertNotNull(restored)
    assertEquals(29, restored?.listeningAge)

    WrappedHistoryStore.clearAll(ctx)
    assertNull(WrappedHistoryStore.findPreviousSnapshot(ctx, 2025))

    // Stale write carrying pre-clear epoch must be discarded
    WrappedHistoryStore.saveSnapshot(
      ctx,
      2026,
      SavedWrappedSnapshot(
        year = 2026,
        listeningAge = 31,
        totalMinutes = 500L,
        topArtistName = "The Midnight",
        topSongTitle = "Sunset",
        soundStatusName = SoundStatusType.NIGHT_FREQUENCY.title,
        savedAtMillis = 1_750_000_000_000L,
      ),
      expectedClearEpoch = epochBeforeClear,
    )
    assertNull(WrappedHistoryStore.findPreviousSnapshot(ctx, 2027))
  }
}
