package com.music.innertube

import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs
import com.music.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig
import com.music.innertube.models.BrowseEndpoint.BrowseEndpointContextSupportedConfigs.BrowseEndpointContextMusicConfig.Companion.MUSIC_PAGE_TYPE_ALBUM
import com.music.innertube.models.MusicResponsiveListItemRenderer
import com.music.innertube.models.MusicShelfRenderer
import com.music.innertube.models.NavigationEndpoint
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.pages.PlaylistContinuationPage
import com.music.innertube.pages.PlaylistPage
import com.music.innertube.utils.completed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistCompletionTest {
  private val song = SongItem(id = "track", title = "Song", artists = emptyList(), thumbnail = "")
  private val firstPage =
    Result.success(
      PlaylistPage(
        playlist = PlaylistItem("LM", "Liked songs", null, null, null, null, null, null),
        songs = listOf(song),
        songsContinuation = "first",
        continuation = null,
      ),
    )
  private val unreadableSong =
    MusicResponsiveListItemRenderer(
      badges = null,
      fixedColumns = null,
      flexColumns = emptyList(),
      thumbnail = null,
      menu = null,
      playlistItemData = MusicResponsiveListItemRenderer.PlaylistItemData(null, "unreadable"),
      overlay = null,
      navigationEndpoint = null,
    )
  private val album =
    unreadableSong.copy(
      playlistItemData = null,
      navigationEndpoint =
        NavigationEndpoint(
          browseEndpoint =
            BrowseEndpoint(
              browseId = "album",
              browseEndpointContextSupportedConfigs =
                BrowseEndpointContextSupportedConfigs(
                  BrowseEndpointContextMusicConfig(MUSIC_PAGE_TYPE_ALBUM),
                ),
            ),
        ),
    )
  private val albumRow = MusicShelfRenderer.Content(album, continuationItemRenderer = null)

  @Test
  fun strictCompletionMergesPagesThroughTheEnd() = runBlocking {
    val result =
      firstPage.completed(requireComplete = true) {
        Result.success(
          PlaylistContinuationPage(listOf(song.copy(id = "last")), continuation = null),
        )
      }
    assertEquals(listOf("track", "last"), result.getOrThrow().songs.map { it.id })
  }

  @Test
  fun strictCompletionRejectsAnEmptyContinuation() = runBlocking {
    val result =
      firstPage.completed(requireComplete = true) {
        Result.success(PlaylistContinuationPage(emptyList(), continuation = null))
      }
    assertTrue(result.isFailure)
  }

  @Test
  fun strictCompletionContinuesPastAnExcludedOnlyPage() = runBlocking {
    val result =
      firstPage.completed(requireComplete = true) { token ->
        Result.success(
          when (token) {
            "first" -> PlaylistContinuationPage.fromContents(listOf(albumRow), "last", true)
            "last" -> PlaylistContinuationPage(listOf(song.copy(id = "last")), continuation = null)
            else -> error("Unexpected continuation: $token")
          },
        )
      }
    assertEquals(listOf("track", "last"), result.getOrThrow().songs.map { it.id })
  }

  @Test
  fun strictCompletionAcceptsAnExcludedOnlyFinalPage() = runBlocking {
    val result =
      firstPage.completed(requireComplete = true) {
        Result.success(PlaylistContinuationPage.fromContents(listOf(albumRow), null, true))
      }
    assertEquals(listOf(song), result.getOrThrow().songs)
  }

  @Test
  fun strictCompletionRejectsAnUnparseableRowAlongsideAnExcludedRow() = runBlocking {
    val unknown = MusicShelfRenderer.Content(null, continuationItemRenderer = null)
    val result =
      firstPage.completed(requireComplete = true) {
        Result.success(PlaylistContinuationPage.fromContents(listOf(albumRow, unknown), null, true))
      }
    assertTrue(result.isFailure)
  }

  @Test
  fun strictSongParsingRejectsAnUnreadableInitialRow() {
    assertThrows(IllegalStateException::class.java) {
      PlaylistPage.parseSong(unreadableSong, requireComplete = true)
    }
    assertNull(PlaylistPage.parseSong(unreadableSong, requireComplete = false))
  }

  @Test
  fun strictCompletionRejectsAnUnreadableRowOnTheFinalPage() = runBlocking {
    val result =
      firstPage.completed(requireComplete = true) {
        runCatching {
          PlaylistContinuationPage(
            songs =
              listOfNotNull(song, PlaylistPage.parseSong(unreadableSong, requireComplete = true)),
            continuation = null,
          )
        }
      }
    assertTrue(result.isFailure)
  }

  @Test
  fun strictSongParsingSkipsAnExplicitNonSongRow() {
    assertNull(PlaylistPage.parseSong(album, requireComplete = true))
  }

  @Test
  fun strictCompletionRejectsRepeatedContinuationWhileDefaultReturnsPartialSongs() = runBlocking {
    val fetch: suspend (String) -> Result<PlaylistContinuationPage> = { continuation ->
      Result.success(PlaylistContinuationPage(listOf(song.copy(id = "next")), continuation))
    }
    assertTrue(firstPage.completed(true, fetch).isFailure)
    assertEquals(
      listOf("track", "next"),
      firstPage.completed(false, fetch).getOrThrow().songs.map { it.id },
    )
  }

  @Test
  fun strictCompletionRejectsPagesBeyondTheRequestLimit() = runBlocking {
    var requests = 0
    val result =
      firstPage.completed(requireComplete = true) {
        requests++
        Result.success(PlaylistContinuationPage(listOf(song), requests.toString()))
      }
    assertTrue(result.isFailure)
    assertEquals(50, requests)
  }

  @Test
  fun cancellationEscapesTheResult() = runBlocking {
    val thrown = runCatching {
      firstPage.completed(requireComplete = true) {
        Result.failure(CancellationException("cancelled"))
      }
    }
      .exceptionOrNull()
    assertTrue(thrown is CancellationException)
  }
}
