package echo.music.iad1tya.playback

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The metadata lookups of downloads. A lookup that failed is not taken as done: [isDue] turns true
 * once [retryAfterMs] has passed, so the song's next stream request looks again even while its
 * stream URL is still cached, and a placeholder row ("Unknown 0:00") gets its details after all.
 */
internal class MetadataLookups(
  private val retryAfterMs: Long,
  private val now: () -> Long = System::currentTimeMillis,
) {
  private val running = ConcurrentHashMap.newKeySet<String>()

  /** When the last failed lookup of each song ended. */
  private val failedAt = ConcurrentHashMap<String, Long>()

  /** Whether the last lookup of [mediaId] failed, long enough ago to try again. */
  fun isDue(mediaId: String): Boolean =
    failedAt[mediaId]?.let { now() - it >= retryAfterMs } ?: false

  /**
   * Runs [lookup] for [mediaId] in [scope], unless one is already running for it. [lookup] returns
   * whether it got the metadata; when it did not, or threw, the song is due again later.
   */
  fun launch(scope: CoroutineScope, mediaId: String, lookup: suspend (String) -> Boolean) {
    if (!running.add(mediaId)) return
    scope.launch {
      var done = false
      try {
        done = lookup(mediaId)
      } finally {
        if (done) failedAt.remove(mediaId) else failedAt[mediaId] = now()
        running.remove(mediaId)
      }
    }
  }
}
