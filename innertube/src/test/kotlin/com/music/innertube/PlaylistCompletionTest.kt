package com.music.innertube

import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.pages.PlaylistContinuationPage
import com.music.innertube.pages.PlaylistPage
import com.music.innertube.utils.completed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
