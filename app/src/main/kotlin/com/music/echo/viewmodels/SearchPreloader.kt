package echo.music.iad1tya.viewmodels

import com.music.innertube.YouTube
import com.music.innertube.models.YTItem
import com.music.innertube.pages.SearchSummaryPage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * What the search box already knows when a search is confirmed: the results are asked for as soon
 * as the typing pauses, so the results page finds them ready or on their way, and shows meanwhile
 * the suggestions of the same words.
 */
object SearchPreloader {
  private const val KEPT = 12
  private const val FRESH_MS = 5 * 60_000L

  private class Page(val result: Deferred<Result<SearchSummaryPage>>, val at: Long)

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val pages = LinkedHashMap<String, Page>()
  private val suggestions = LinkedHashMap<String, List<YTItem>>()

  private fun key(query: String) = query.trim().lowercase()

  /** The results for [query]: the ones already asked for, unless they failed or are old. */
  fun results(query: String): Deferred<Result<SearchSummaryPage>> =
    synchronized(pages) {
      val now = System.currentTimeMillis()
      pages[key(query)]
        ?.takeIf { now - it.at < FRESH_MS && !(it.result.isCompleted && it.failed()) }
        ?.let {
          return it.result
        }
      val page = Page(scope.async { YouTube.searchSummary(query.trim()) }, now)
      pages.remove(key(query))
      pages[key(query)] = page
      while (pages.size > KEPT) pages.remove(pages.keys.first())
      page.result
    }

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  private fun Page.failed(): Boolean =
    result.isCancelled || result.getCompletionExceptionOrNull() != null || result.getCompleted().isFailure

  fun suggested(query: String): List<YTItem>? = synchronized(suggestions) { suggestions[key(query)] }

  fun keepSuggested(query: String, items: List<YTItem>) {
    synchronized(suggestions) {
      suggestions.remove(key(query))
      suggestions[key(query)] = items
      while (suggestions.size > KEPT * 4) suggestions.remove(suggestions.keys.first())
    }
  }
}
