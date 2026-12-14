package echo.music.iad1tya.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.YTItem
import com.music.innertube.models.filterExplicit
import com.music.innertube.models.filterVideoSongs
import com.music.innertube.pages.SearchRanking
import com.music.innertube.utils.YouTubeUrlParser
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import echo.music.iad1tya.constants.DislikedSongsKey
import echo.music.iad1tya.constants.HideExplicitKey
import echo.music.iad1tya.constants.HideVideoSongsKey
import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.db.entities.SearchHistory
import echo.music.iad1tya.utils.dataStore
import echo.music.iad1tya.utils.get
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class OnlineSearchSuggestionViewModel
@Inject
constructor(
  @ApplicationContext val context: Context,
  database: MusicDatabase,
) : ViewModel() {
  val query = MutableStateFlow("")
  private val _viewState = MutableStateFlow(SearchSuggestionViewState())
  val viewState = _viewState.asStateFlow()

  // Before init, which may use them at once.
  @Volatile private var newest = ""
  private var asked = 0
  private var shown = 0
  private val running = ArrayDeque<Job>()
  private var preload: Job? = null

  init {
    viewModelScope.launch {
      combine(query, context.dataStore.data.map { it[DislikedSongsKey].orEmpty() }) { q, disliked ->
          q to
            disliked
              .mapNotNull { it.split("||").getOrNull(1)?.trim()?.lowercase() }
              .filter { it.isNotBlank() }
              .toSet()
        }
        .flatMapLatest { (query, dislikedTitles) ->
          newest = query
          val filterHistory: (List<SearchHistory>) -> List<SearchHistory> = { history ->
            if (dislikedTitles.isEmpty()) history
            else
              history.filterNot { h ->
                val qLower = h.query.trim().lowercase()
                dislikedTitles.any { title ->
                  qLower == title ||
                    (title.length >= 3 && (qLower.contains(title) || title.contains(qLower)))
                }
              }
          }
          if (query.isEmpty()) {
            database.searchHistory().map { history ->
              SearchSuggestionViewState(history = filterHistory(history))
            }
          } else {
            val parsedUrl = YouTubeUrlParser.parse(query)
            if (parsedUrl != null) {
              flowOf(
                SearchSuggestionViewState(
                  items = listOfNotNull(fetchParsedUrlItem(parsedUrl)),
                  isFromLink = true,
                ),
              )
            } else {
              suggest(query)
              emptyFlow()
            }
          }
        }
        .collect { _viewState.value = it }
    }
  }

  /**
   * Asks for the suggestions of [query] without cancelling the ones asked for before: typing fast,
   * every letter cancelled the request of the previous one and nothing was shown until the typing
   * stopped. An answer is shown unless a later one already is, or the box has been emptied.
   */
  private fun suggest(query: String) {
    val number = ++asked
    running.removeAll { !it.isActive }
    while (running.size >= MAX_RUNNING) running.removeFirst().cancel()
    running +=
      viewModelScope.launch {
        val items =
          SearchPreloader.suggested(query)
            ?: YouTube.searchSuggestions(query)
              .getOrNull()
              ?.recommendedItems
              ?.distinctBy { it.id }
              ?.also { SearchPreloader.keepSuggested(query, it) }
            ?: return@launch
        // Nothing for these letters: what was found for the ones before stays.
        if (number < shown || newest.isEmpty() || (items.isEmpty() && query != newest)) return@launch
        shown = number
        // While typing, only results, as in Spotify: past searches and query suggestions filled
        // the list ahead of what was being looked for.
        _viewState.value =
          SearchSuggestionViewState(
            items =
              SearchRanking.bestFirst(newest, items)
                .filterExplicit(context.dataStore.get(HideExplicitKey, false))
                .filterVideoSongs(context.dataStore.get(HideVideoSongsKey, false)),
          )
      }
    // The results page, asked for when the typing pauses (see SearchPreloader).
    preload?.cancel()
    if (query.trim().length >= MIN_PRELOAD_LENGTH) {
      preload =
        viewModelScope.launch {
          delay(PRELOAD_AFTER_MS)
          SearchPreloader.results(query)
        }
    }
  }

  private companion object {
    const val MAX_RUNNING = 4
    const val MIN_PRELOAD_LENGTH = 3
    const val PRELOAD_AFTER_MS = 350L
  }

  private suspend fun fetchParsedUrlItem(parsedUrl: YouTubeUrlParser.ParsedUrl): YTItem? {
    return try {
      when (parsedUrl) {
        is YouTubeUrlParser.ParsedUrl.Video -> {
          YouTube.queue(listOf(parsedUrl.id)).getOrNull()?.firstOrNull()
        }
        is YouTubeUrlParser.ParsedUrl.Artist -> {
          YouTube.artist(parsedUrl.id).getOrNull()?.artist
        }
      }
    } catch (e: Exception) {
      null
    }
  }
}

data class SearchSuggestionViewState(
  val history: List<SearchHistory> = emptyList(),
  val suggestions: List<String> = emptyList(),
  val items: List<YTItem> = emptyList(),
  val isFromLink: Boolean = false,
)
