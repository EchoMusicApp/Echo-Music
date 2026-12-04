package echo.music.iad1tya.db

/** Result of merging two or more playlists into a newly created playlist. */
data class PlaylistMergeResult(
  val playlistId: String,
  val songIds: List<String>,
  val syncableSongIds: List<String>,
)

/** Pure helpers for combining playlist track lists and generating merged playlist names. */
object PlaylistMergeUtils {
  /**
   * Combines ordered per-playlist song ID lists into a single ordered list. When [skipDuplicates]
   * is true, only the first occurrence of each song ID is kept.
   */
  fun mergeSongIds(
    playlistSongsInOrder: List<List<String>>,
    skipDuplicates: Boolean = true,
  ): List<String> {
    if (playlistSongsInOrder.isEmpty()) return emptyList()
    val flattened = playlistSongsInOrder.flatten()
    return if (skipDuplicates) flattened.distinct() else flattened
  }

  /**
   * Builds a default merged playlist name from the selected source [playlistNames], bounded to
   * [maxLength] characters.
   */
  fun defaultMergedName(
    playlistNames: List<String>,
    maxLength: Int = 80,
  ): String {
    val cleanNames = playlistNames.map { it.trim() }.filter { it.isNotEmpty() }
    if (cleanNames.isEmpty()) return "Merged Playlist"
    if (cleanNames.size <= 2) {
      val joined = cleanNames.joinToString(" + ")
      return if (joined.length <= maxLength) joined else joined.take(maxLength - 1).trimEnd() + "…"
    }
    val head = "${cleanNames[0]} + ${cleanNames[1]} + ${cleanNames.size - 2} more"
    return if (head.length <= maxLength) head else head.take(maxLength - 1).trimEnd() + "…"
  }
}
