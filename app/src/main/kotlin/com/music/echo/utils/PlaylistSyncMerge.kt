package com.music.echo.utils

/**
 * Plans how a synced playlist changes when its remote copy is fetched.
 *
 * Three things have to survive a sync: songs the user added in the app, the order they see, and a
 * song they deliberately added twice ("Add anyway"). A row that came from YouTube carries a
 * `setVideoId`; a song added in the app does not. So a row with a `setVideoId` that the remote list
 * no longer has was removed on YouTube and goes, while a row without one was added here and stays.
 * Everything else keeps its place, new remote songs land next to the remote song they follow, and
 * nothing is written when the content did not change, which is what stops a playlist from
 * reshuffling on its own.
 */
object PlaylistSyncMerge {
  /** One row of the local playlist: [fromRemote] is true when YouTube gave it a `setVideoId`. */
  data class Entry(val id: String, val fromRemote: Boolean)

  /**
   * @param local the playlist as it is stored, in display order
   * @param remoteIds song ids the remote playlist returned, in its order, duplicates included
   * @param dropMissing false when the fetch may be incomplete, so nothing is removed for being
   *   absent from it
   * @return the new order, or null when the playlist already matches and must not be written
   */
  fun plan(
    local: List<Entry>,
    remoteIds: List<String>,
    dropMissing: Boolean = true,
  ): List<String>? {
    if (remoteIds.isEmpty()) return null

    val remoteCount = remoteIds.groupingBy { it }.eachCount()
    val result = mutableListOf<String>()
    val remoteKept = mutableMapOf<String, Int>()

    // Keep the local order. A row YouTube owns goes when the remote list has fewer copies of that
    // song than the playlist does; a row the app added is always kept, every copy of it.
    for (row in local) {
      if (row.fromRemote) {
        val allowed = if (dropMissing) remoteCount[row.id] ?: 0 else Int.MAX_VALUE
        val kept = remoteKept[row.id] ?: 0
        if (kept < allowed) {
          result += row.id
          remoteKept[row.id] = kept + 1
        }
      } else {
        result += row.id
      }
    }

    // Walk the remote order so every song it has and the playlist does not lands where the remote
    // puts it: right after the previous song of the remote list, and at the front for the first.
    val remotePositions = IntArray(remoteIds.size) { -1 }
    val seen = mutableMapOf<String, Int>()
    for ((index, id) in remoteIds.withIndex()) {
      val occurrence = (seen[id] ?: 0) + 1
      seen[id] = occurrence
      var count = 0
      for ((position, id2) in result.withIndex()) {
        if (id2 == id) {
          count++
          if (count == occurrence) {
            remotePositions[index] = position
            break
          }
        }
      }
    }
    for (index in remoteIds.indices) {
      if (remotePositions[index] >= 0) continue
      val anchor = if (index == 0) -1 else remotePositions[index - 1]
      val at = if (anchor < 0) 0 else anchor + 1
      result.add(at, remoteIds[index])
      for (other in remotePositions.indices) {
        if (remotePositions[other] >= at) remotePositions[other]++
      }
      remotePositions[index] = at
    }

    return if (result == local.map { it.id }) null else result
  }

  /**
   * Hands out YouTube's per-occurrence tokens for a planned playlist.
   *
   * A playlist can hold the same song twice and YouTube gives each copy its own `setVideoId`, so
   * tokens are consumed in order, one per occurrence. A row the fetch did not return keeps the
   * token it already had, which is what keeps it a YouTube song rather than turning it into an
   * app-added one.
   *
   * @param order the planned playlist, in display order
   * @param remoteIds the remote list, in its order, duplicates included
   * @param remoteTokens the token for each entry of [remoteIds], same indexes
   * @param localTokens the tokens the playlist rows have now, per song id, in their order
   */
  fun assignTokens(
    order: List<String>,
    remoteIds: List<String>,
    remoteTokens: List<String?>,
    localTokens: Map<String, List<String?>>,
  ): List<String?> {
    val remoteQueue = mutableMapOf<String, ArrayDeque<String?>>()
    remoteIds.forEachIndexed { index, id ->
      remoteQueue.getOrPut(id) { ArrayDeque() }.addLast(remoteTokens.getOrNull(index))
    }
    val localQueue = localTokens.mapValues { ArrayDeque(it.value) }
    return order.map { id ->
      remoteQueue[id]?.removeFirstOrNull() ?: localQueue[id]?.removeFirstOrNull()
    }
  }
}
