package echo.music.iad1tya.playback.queues

import androidx.media3.common.MediaItem
import com.music.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE
import echo.music.iad1tya.extensions.metadata
import echo.music.iad1tya.models.MediaMetadata

interface Queue {
  val preloadItem: MediaMetadata?

  /**
   * What this queue plays from, to remember settings for it (the DJ mix): "yt-playlist:<id>",
   * "local-playlist:<id>", "album:<id>", "radio:<videoId>"... Null for a queue of no lasting source.
   */
  val sourceKey: String?
    get() = null

  suspend fun getInitialStatus(): Status

  fun hasNextPage(): Boolean

  suspend fun nextPage(): List<MediaItem>

  data class Status(
    val title: String?,
    val items: List<MediaItem>,
    val mediaItemIndex: Int,
    val position: Long = 0L,
  ) {
    fun filterExplicit(enabled: Boolean = true): Status {
      val currentMediaId = items.getOrNull(mediaItemIndex)?.mediaId
      return if (enabled) {
        withFilteredItems(items.filterExplicit(true, keepMediaId = currentMediaId))
      } else {
        this
      }
    }

    fun filterBlockedArtists(blockedArtists: Set<String>, keepMediaId: String? = null): Status {
      if (blockedArtists.isEmpty()) return this
      val filtered =
        withFilteredItems(items.filterBlockedArtists(blockedArtists, keepMediaId = keepMediaId))
      val currentMediaId = items.getOrNull(mediaItemIndex)?.mediaId
      if (filtered.items.any { it.mediaId == currentMediaId }) return filtered
      // The selected song is gone: start the next allowed one from its beginning.
      val allowedBefore =
        items.take(mediaItemIndex.coerceAtLeast(0))
          .filterBlockedArtists(blockedArtists, keepMediaId = keepMediaId)
          .size
      return filtered.copy(
        mediaItemIndex = allowedBefore.coerceAtMost((filtered.items.size - 1).coerceAtLeast(0)),
        position = 0L,
      )
    }

    fun filterVideoSongs(disableVideos: Boolean = false): Status {
      val currentMediaId = items.getOrNull(mediaItemIndex)?.mediaId
      return if (disableVideos) {
        withFilteredItems(items.filterVideoSongs(true, keepMediaId = currentMediaId))
      } else {
        this
      }
    }

    /**
     * Re-points [mediaItemIndex] at the item it originally selected (matched by mediaId) after
     * [newItems] has had entries removed, instead of leaving it as a raw position into a
     * now-shorter list — which would silently select and play a different song than the one the
     * user tapped.
     *
     * Matches by occurrence rather than the first same-mediaId hit, so a queue with the same song
     * listed more than once still re-points at the exact occurrence that was selected instead of
     * always snapping to the first one.
     */
    private fun withFilteredItems(newItems: List<MediaItem>): Status {
      val currentItem = items.getOrNull(mediaItemIndex)
      val newIndex =
        if (currentItem != null) {
          val occurrence =
            items.take(mediaItemIndex + 1).count { it.mediaId == currentItem.mediaId } - 1
          newItems
            .withIndex()
            .filter { (_, item) -> item.mediaId == currentItem.mediaId }
            .getOrNull(occurrence)
            ?.index ?: -1
        } else {
          -1
        }
      return copy(
        items = newItems,
        mediaItemIndex =
          if (newIndex >= 0) newIndex
          else mediaItemIndex.coerceIn(0, (newItems.size - 1).coerceAtLeast(0)),
      )
    }
  }
}

fun List<MediaItem>.filterExplicit(enabled: Boolean = true, keepMediaId: String? = null) =
  if (enabled) {
    filterNot { it.mediaId != keepMediaId && it.metadata?.explicit == true }
  } else {
    this
  }

fun List<MediaItem>.filterVideoSongs(disableVideos: Boolean = false, keepMediaId: String? = null) =
  if (disableVideos) {
    // Podcast episodes are video-typed but are audio content, so keep them.
    filterNot {
      it.mediaId != keepMediaId &&
        it.metadata?.isVideoSong == true &&
        it.metadata?.musicVideoType != MUSIC_VIDEO_TYPE_PODCAST_EPISODE
    }
  } else {
    this
  }

/** Whether any of this song's artists is in [blockedArtists], whose entries are "id" or "id||name". */
fun MediaItem.isByBlockedArtist(blockedArtists: Set<String>): Boolean {
  val artists = metadata?.artists ?: return false
  return blockedArtists.any { entry ->
    val id = entry.substringBefore("||")
    val name = entry.substringAfter("||", missingDelimiterValue = "")
    artists.any { it.id == id || (name.isNotEmpty() && it.name == name) }
  }
}

fun List<MediaItem>.filterBlockedArtists(
  blockedArtists: Set<String>,
  keepMediaId: String? = null,
) =
  if (blockedArtists.isEmpty()) {
    this
  } else {
    filterNot { it.mediaId != keepMediaId && it.isByBlockedArtist(blockedArtists) }
  }
