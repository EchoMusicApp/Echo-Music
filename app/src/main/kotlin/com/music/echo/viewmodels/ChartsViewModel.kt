package echo.music.iad1tya.viewmodels

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.pages.ChartsPage
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import echo.music.iad1tya.constants.ChartsCountryKey
import echo.music.iad1tya.utils.dataStore
import echo.music.iad1tya.utils.get
import echo.music.iad1tya.utils.reportException
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class ChartsViewModel @Inject constructor(@ApplicationContext private val context: Context) :
  ViewModel() {
  private val _chartsPage = MutableStateFlow<ChartsPage?>(null)
  val chartsPage = _chartsPage.asStateFlow()

  private val _isLoading = MutableStateFlow(false)
  val isLoading = _isLoading.asStateFlow()

  private val _error = MutableStateFlow<String?>(null)
  val error = _error.asStateFlow()

  /** ISO code of the charts shown, or null until the first load picks the content country. */
  private val _country = MutableStateFlow<String?>(null)
  val country = _country.asStateFlow()

  /** Songs of the country's Top 100 chart, shown ranked at the top of the screen. */
  private val _topSongs = MutableStateFlow<List<SongItem>>(emptyList())
  val topSongs = _topSongs.asStateFlow()

  private var loadJob: Job? = null

  fun loadCharts() {
    loadJob?.cancel()
    loadJob =
      viewModelScope.launch {
        _isLoading.value = true
        _error.value = null

        val code =
          _country.value
            ?: context.dataStore.get(ChartsCountryKey)?.takeIf { it.isNotBlank() }
            ?: YouTube.locale.gl.uppercase()
        _country.value = code

        YouTube.getChartsPage(country = code)
          .recoverCatching { e ->
            // Keep the screen usable if YouTube rejects the country filter: show the charts it
            // picks from the request locale instead.
            reportException(e)
            YouTube.getChartsPage().getOrThrow()
          }
          .onSuccess { page ->
            if (page.sections.isEmpty()) {
              _error.value = "YouTube Music returned no charts"
              return@onSuccess
            }
            _chartsPage.value = page
            page.selectedCountry?.let { _country.value = it }
            page.topChart?.let { top ->
              YouTube.playlist(top.id)
                .onSuccess { _topSongs.value = it.songs }
                .onFailure(::reportException)
            }
          }
          .onFailure { e ->
            reportException(e)
            _error.value = e.message ?: e.javaClass.simpleName
          }

        _isLoading.value = false
      }
  }

  fun selectCountry(code: String) {
    if (code == _country.value && _chartsPage.value != null) return
    _country.value = code
    _chartsPage.value = null
    _topSongs.value = emptyList()
    viewModelScope.launch { context.dataStore.edit { it[ChartsCountryKey] = code } }
    loadCharts()
  }

  fun loadMore() {
    viewModelScope.launch {
      _chartsPage.value?.continuation?.let { continuation ->
        _isLoading.value = true
        YouTube.getChartsPage(continuation = continuation)
          .onSuccess { newPage ->
            _chartsPage.value =
              _chartsPage.value?.copy(
                sections = _chartsPage.value?.sections.orEmpty() + newPage.sections,
                continuation = newPage.continuation,
              )
          }
          .onFailure { e -> _error.value = "Failed to load more: ${e.message}" }
        _isLoading.value = false
      }
    }
  }
}
