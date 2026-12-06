package com.music.echo.spotify

import androidx.lifecycle.SavedStateHandle
import com.music.innertube.models.SongItem
import echo.music.iad1tya.spotify.models.SpotifyPaging
import echo.music.iad1tya.spotify.models.SpotifySimpleArtist
import echo.music.iad1tya.spotify.models.SpotifyTrack
import echo.music.iad1tya.spotifyimport.paginateSpotifyTracks
import echo.music.iad1tya.ui.screens.playlist.SpotifyPlaylistDetailViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SpotifyPlaylistDetailViewModelTest {

  private val testDispatcher = StandardTestDispatcher()

  private val noopResolver =
    object : SpotifyPlaybackResolver() {
      override fun getCached(trackId: String): SongItem? = null

      override suspend fun resolveTrack(track: SpotifyTrack, hideExplicit: Boolean): SongItem? =
        null

      override suspend fun resolveTracks(
        tracks: List<SpotifyTrack>,
        hideExplicit: Boolean,
      ): Map<String, SongItem> = emptyMap()
    }

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun track(index: Int): SpotifyTrack =
    SpotifyTrack(
      id = "sp_$index",
      name = "Track $index",
      artists = listOf(SpotifySimpleArtist(id = "art_$index", name = "Artist $index")),
      durationMs = 180_000,
    )

  private fun createViewModel(
    playlistId: String,
    restoreSpotifySession: suspend () -> Unit = {},
    fetchPagedTracks:
      suspend (
        playlistId: String,
        onPageLoaded: suspend (tracks: List<SpotifyTrack>, total: Int, hasMore: Boolean) -> Unit,
      ) -> List<SpotifyTrack>,
  ): SpotifyPlaylistDetailViewModel =
    SpotifyPlaylistDetailViewModel(
      savedStateHandle = SavedStateHandle(mapOf("playlistId" to playlistId, "title" to "Test")),
      spotifyPlaybackResolver = noopResolver,
      restoreSpotifySession = restoreSpotifySession,
      fetchPagedTracks = fetchPagedTracks,
      ioDispatcher = testDispatcher,
    )

  @Test
  fun paginateSpotifyTracksLoadsAllLikedSongsBeyond50() =
    runTest(testDispatcher) {
      val allTracks = (1..135).map(::track)
      val requestedOffsets = mutableListOf<Pair<Int, Int>>()

      val result =
        paginateSpotifyTracks(
          pageSize = 50,
          fetchPage = { limit, offset ->
            requestedOffsets += limit to offset
            val slice = allTracks.drop(offset).take(limit)
            SpotifyPaging(
              items = slice,
              total = allTracks.size,
              limit = limit,
              offset = offset,
              rawItemCount = slice.size,
            )
          },
        )

      assertEquals(listOf(50 to 0, 50 to 50, 50 to 100), requestedOffsets)
      assertEquals(135, result.size)
      assertEquals("sp_1", result.first().id)
      assertEquals("sp_135", result.last().id)
    }

  @Test
  fun paginateSpotifyTracksContinuesWhenRawPageHasSkippedEntries() =
    runTest(testDispatcher) {
      val requestedOffsets = mutableListOf<Int>()

      val result =
        paginateSpotifyTracks(
          pageSize = 50,
          fetchPage = { limit, offset ->
            requestedOffsets += offset
            when (offset) {
              0 ->
                SpotifyPaging(
                  // 2 unavailable entries filtered out before constructing SpotifyPaging
                  items = (1..48).map(::track),
                  total = 110,
                  limit = limit,
                  offset = offset,
                  rawItemCount = 50,
                )
              50 ->
                SpotifyPaging(
                  // Entire page of unavailable entries should not halt pagination
                  items = emptyList(),
                  total = 110,
                  limit = limit,
                  offset = offset,
                  rawItemCount = 50,
                )
              100 ->
                SpotifyPaging(
                  items = (101..110).map(::track),
                  total = 110,
                  limit = limit,
                  offset = offset,
                  rawItemCount = 10,
                )
              else ->
                SpotifyPaging(items = emptyList(), total = 110, limit = limit, offset = offset)
            }
          },
        )

      assertEquals(listOf(0, 50, 100), requestedOffsets)
      assertEquals(58, result.size)
      assertEquals("sp_110", result.last().id)
    }

  @Test
  fun paginateSpotifyTracksHandlesEmptyAndUnknownTotalSafely() =
    runTest(testDispatcher) {
      val emptyResult =
        paginateSpotifyTracks(
          pageSize = 50,
          fetchPage = { limit, offset ->
            SpotifyPaging(items = emptyList(), total = 0, limit = limit, offset = offset)
          },
        )
      assertTrue(emptyResult.isEmpty())

      val staleTotalCalls = mutableListOf<Int>()
      val unknownTotalResult =
        paginateSpotifyTracks(
          pageSize = 50,
          fetchPage = { limit, offset ->
            staleTotalCalls += offset
            when (offset) {
              0 ->
                SpotifyPaging(
                  items = (1..50).map(::track),
                  total = 0,
                  limit = limit,
                  offset = offset,
                  rawItemCount = 50,
                )
              50 ->
                SpotifyPaging(
                  items = (51..70).map(::track),
                  total = 0,
                  limit = limit,
                  offset = offset,
                  rawItemCount = 20,
                )
              else -> SpotifyPaging(items = emptyList(), total = 0, limit = limit, offset = offset)
            }
          },
        )

      assertEquals(listOf(0, 50), staleTotalCalls)
      assertEquals(70, unknownTotalResult.size)
    }

  @Test
  fun paginateSpotifyTracksEmitsTerminalCallbackAfterFilteredEmptyPage() =
    runTest(testDispatcher) {
      val callbacks = mutableListOf<Triple<Int, Int, Boolean>>()

      val result =
        paginateSpotifyTracks(
          pageSize = 50,
          fetchPage = { limit, offset ->
            when (offset) {
              0 ->
                SpotifyPaging(
                  items = emptyList(),
                  total = 0,
                  limit = limit,
                  offset = offset,
                  rawItemCount = 50,
                )
              else ->
                SpotifyPaging(
                  items = emptyList(),
                  total = 0,
                  limit = limit,
                  offset = offset,
                  rawItemCount = 0,
                )
            }
          },
          onPageLoaded = { tracks, total, hasMore ->
            callbacks += Triple(tracks.size, total, hasMore)
          },
        )

      assertTrue(result.isEmpty())
      assertEquals(listOf(Triple(0, 0, true), Triple(0, 0, false)), callbacks)
    }

  @Test
  fun viewModelLoadsAllLikedSongsAcrossPagesProgressively() =
    runTest(testDispatcher) {
      val catalog = (1..125).map(::track)
      val secondPageGate = CompletableDeferred<Unit>()
      val seenIds = mutableListOf<String>()

      val viewModel =
        createViewModel(playlistId = "liked") { requestedId, onPageLoaded ->
          seenIds += requestedId
          paginateSpotifyTracks(
            pageSize = 50,
            fetchPage = { limit, offset ->
              if (offset > 0) secondPageGate.await()
              val slice = catalog.drop(offset).take(limit)
              SpotifyPaging(
                items = slice,
                total = catalog.size,
                limit = limit,
                offset = offset,
                rawItemCount = slice.size,
              )
            },
            onPageLoaded = onPageLoaded,
          )
        }

      // Advance until page 1 finishes and page 2 suspends on secondPageGate
      testDispatcher.scheduler.runCurrent()

      val midState = viewModel.uiState.value
      assertEquals(listOf("liked"), seenIds)
      assertEquals(50, midState.tracks.size)
      assertEquals(125, midState.totalCount)
      assertTrue(midState.isLoading)
      assertNull(midState.error)

      // Allow remaining pages to complete
      secondPageGate.complete(Unit)
      advanceUntilIdle()

      val finalState = viewModel.uiState.value
      assertEquals(125, finalState.tracks.size)
      assertEquals(125, finalState.totalCount)
      assertEquals("sp_125", finalState.tracks.last().id)
      assertFalse(finalState.isLoading)
      assertNull(finalState.error)
    }

  @Test
  fun viewModelLoadsLargeRegularPlaylistAndCancelsPriorFetchOnRefresh() =
    runTest(testDispatcher) {
      val firstGate = CompletableDeferred<Unit>()
      var callCount = 0

      val viewModel =
        createViewModel(playlistId = "playlist_abc") { _, onPageLoaded ->
          callCount++
          if (callCount == 1) {
            onPageLoaded((1..50).map(::track), 110, true)
            firstGate.await()
          }
          val all = (1..110).map(::track)
          onPageLoaded(all, 110, false)
          all
        }

      testDispatcher.scheduler.runCurrent()
      assertEquals(50, viewModel.uiState.value.tracks.size)
      assertTrue(viewModel.uiState.value.isLoading)

      val refreshed = viewModel.refreshAndAwait()
      advanceUntilIdle()

      assertTrue(refreshed)
      assertEquals(2, callCount)
      assertEquals(110, viewModel.uiState.value.tracks.size)
      assertFalse(viewModel.uiState.value.isLoading)
      assertNull(viewModel.uiState.value.error)
    }

  @Test
  fun viewModelRetainsLoadedTracksAndReportsErrorIfLaterPageFails() =
    runTest(testDispatcher) {
      val viewModel =
        createViewModel(playlistId = "liked") { _, onPageLoaded ->
          paginateSpotifyTracks(
            pageSize = 50,
            fetchPage = { limit, offset ->
              if (offset == 0) {
                val slice = (1..50).map(::track)
                SpotifyPaging(items = slice, total = 120, limit = limit, offset = offset)
              } else {
                throw IllegalStateException("Network timeout on page 2")
              }
            },
            onPageLoaded = onPageLoaded,
          )
        }

      advanceUntilIdle()

      val state = viewModel.uiState.value
      assertEquals(50, state.tracks.size)
      assertEquals(120, state.totalCount)
      assertFalse(state.isLoading)
      assertEquals("Network timeout on page 2", state.error)
    }

  @Test
  fun refreshAndAwaitReturnsFalseWhenSessionRestoreOrFirstPageFails() =
    runTest(testDispatcher) {
      val viewModel =
        createViewModel(
          playlistId = "liked",
          restoreSpotifySession = { throw IllegalStateException("Session expired") },
        ) { _, _ ->
          emptyList()
        }

      advanceUntilIdle()
      val refreshed = viewModel.refreshAndAwait()

      assertFalse(refreshed)
      val state = viewModel.uiState.value
      assertTrue(state.tracks.isEmpty())
      assertFalse(state.isLoading)
      assertEquals("Session expired", state.error)
    }
}
