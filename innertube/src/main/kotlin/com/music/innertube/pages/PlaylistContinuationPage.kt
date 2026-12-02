package com.music.innertube.pages

import com.music.innertube.models.MusicShelfRenderer
import com.music.innertube.models.SongItem

data class PlaylistContinuationPage(
  val songs: List<SongItem>,
  val continuation: String?,
  internal val hasOnlyExcludedRows: Boolean = false,
) {
  companion object {
    internal fun fromContents(
      contents: List<MusicShelfRenderer.Content>,
      nextContinuation: String?,
      requireComplete: Boolean,
    ): PlaylistContinuationPage {
      val songs = contents.mapNotNull { content ->
        content.musicResponsiveListItemRenderer?.let {
          PlaylistPage.parseSong(it, requireComplete)
        } ?: content.musicMultiRowListItemRenderer?.let { PodcastPage.episode(it) }
      }
      // A strict parse returns no song for an explicitly excluded responsive row.
      val hasOnlyExcludedRows =
        requireComplete &&
          songs.isEmpty() &&
          contents.any { it.musicResponsiveListItemRenderer != null } &&
          contents.all {
            it.musicResponsiveListItemRenderer != null ||
              (it.continuationItemRenderer != null &&
                it.musicMultiRowListItemRenderer == null &&
                !nextContinuation.isNullOrBlank())
          }
      return PlaylistContinuationPage(
        songs = songs,
        continuation = nextContinuation.takeIf { songs.isNotEmpty() || hasOnlyExcludedRows },
        hasOnlyExcludedRows = hasOnlyExcludedRows,
      )
    }
  }
}
