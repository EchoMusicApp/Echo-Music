package echo.music.iad1tya.ui.screens.playlist

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.echo.spotify.SpotifyPlaybackResolver
import com.music.echo.spotify.SpotifyQueue
import com.music.innertube.models.SongItem
import dagger.hilt.android.lifecycle.HiltViewModel
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.spotify.models.SpotifyTrack
import echo.music.iad1tya.spotifyimport.SpotifyImportRepository
import echo.music.iad1tya.utils.reportException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SpotifyPlaylistDetailUiState(
  val playlistId: String = "",
  val title: String = "",
  val coverUrl: String? = null,
  val tracks: List<SpotifyTrack> = emptyList(),
  val totalCount: Int = 0,
  val isLoading: Boolean = false,
  val resolvingTrackId: String? = null,
  val error: String? = null,
)

@HiltViewModel
class SpotifyPlaylistDetailViewModel
internal constructor(
  savedStateHandle: SavedStateHandle,
  private val spotifyPlaybackResolver: SpotifyPlaybackResolver,
  private val restoreSpotifySession: suspend () -> Unit,
  private val fetchPagedTracks:
    suspend (
      playlistId: String,
      onPageLoaded: suspend (tracks: List<SpotifyTrack>, total: Int, hasMore: Boolean) -> Unit,
    ) -> List<SpotifyTrack>,
  private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

  @Inject
  constructor(
    savedStateHandle: SavedStateHandle,
    spotifyImportRepository: SpotifyImportRepository,
    spotifyPlaybackResolver: SpotifyPlaybackResolver,
  ) : this(
    savedStateHandle = savedStateHandle,
    spotifyPlaybackResolver = spotifyPlaybackResolver,
    restoreSpotifySession = { spotifyImportRepository.restoreSession() },
    fetchPagedTracks = { id, onPageLoaded ->
      spotifyImportRepository.fetchPlaylistTracks(id, onPageLoaded)
    },
  )

  private val playlistId: String = savedStateHandle.get<String>("playlistId").orEmpty()
  private val initialTitle: String = savedStateHandle.get<String>("title") ?: "Playlist"
  private val initialCover: String? =
    savedStateHandle.get<String>("cover")?.takeIf { it.isNotBlank() }

  private val _uiState =
    MutableStateFlow(
      SpotifyPlaylistDetailUiState(
        playlistId = playlistId,
        title = initialTitle,
        coverUrl = initialCover,
        isLoading = true,
      ),
    )
  val uiState: StateFlow<SpotifyPlaylistDetailUiState> = _uiState.asStateFlow()

  private var activeFetchJob: Deferred<Boolean>? = null

  init {
    loadTracks()
  }

  fun refresh() {
    loadTracks()
  }

  fun loadTracks() {
    startFetch()
  }

  suspend fun refreshAndAwait(): Boolean = startFetch().await()

  private fun startFetch(): Deferred<Boolean> {
    val previous = activeFetchJob
    return viewModelScope
      .async {
        previous?.cancelAndJoin()
        fetchTracks()
      }
      .also { activeFetchJob = it }
  }

  private suspend fun fetchTracks(): Boolean =
    withContext(ioDispatcher) {
      _uiState.update { it.copy(isLoading = true, error = null) }
      var prewarmed = false
      try {
        restoreSpotifySession()

        fetchPagedTracks(playlistId) { tracks, total, hasMore ->
          _uiState.update {
            it.copy(
              tracks = tracks,
              totalCount = total,
              isLoading = hasMore,
              error = null,
            )
          }
          if (!prewarmed && tracks.isNotEmpty()) {
            prewarmed = true
            prewarmTracks(tracks)
          }
        }
        true
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        reportException(e)
        _uiState.update {
          it.copy(
            isLoading = false,
            error = e.message ?: "Failed to load tracks",
          )
        }
        false
      }
    }

  private fun prewarmTracks(tracks: List<SpotifyTrack>) {
    viewModelScope.launch(ioDispatcher) {
      val toPrewarm = tracks.take(15)
      for (t in toPrewarm) {
        if (!isActive) break
        if (spotifyPlaybackResolver.getCached(t.id) == null) {
          spotifyPlaybackResolver.resolveTrack(t)
        }
      }
    }
  }

  fun playTrack(
    track: SpotifyTrack,
    tracks: List<SpotifyTrack> = _uiState.value.tracks,
    startIndex: Int? = null,
    onQueueReady: (SpotifyQueue) -> Unit,
    onError: () -> Unit = {},
  ) {
    val effectiveIndex = startIndex ?: tracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
    viewModelScope.launch {
      _uiState.update { it.copy(resolvingTrackId = track.id) }
      val nextTrack = tracks.getOrNull(effectiveIndex + 1)
      val prevTrack = if (effectiveIndex > 0) tracks.getOrNull(effectiveIndex - 1) else null

      val resolved: SongItem? =
        withContext(Dispatchers.IO) {
          if (nextTrack != null && spotifyPlaybackResolver.getCached(nextTrack.id) == null) {
            async { spotifyPlaybackResolver.resolveTrack(nextTrack) }
          }
          if (prevTrack != null && spotifyPlaybackResolver.getCached(prevTrack.id) == null) {
            async { spotifyPlaybackResolver.resolveTrack(prevTrack) }
          }
          spotifyPlaybackResolver.resolveTrack(track)
        }
      _uiState.update { it.copy(resolvingTrackId = null) }

      if (resolved != null) {
        val queue =
          SpotifyQueue(
            title = _uiState.value.title.ifBlank { initialTitle },
            tracks = tracks,
            startIndex = effectiveIndex,
            preloadItem = resolved.toMediaMetadata(),
            resolver = spotifyPlaybackResolver,
          )
        onQueueReady(queue)
      } else {
        onError()
      }
    }
  }

  fun playTrack(
    track: SpotifyTrack,
    onSuccess: (SongItem) -> Unit,
    onError: () -> Unit = {},
  ) {
    viewModelScope.launch {
      _uiState.update { it.copy(resolvingTrackId = track.id) }
      val resolved =
        withContext(Dispatchers.IO) {
          spotifyPlaybackResolver.resolveTrack(track)
        }
      _uiState.update { it.copy(resolvingTrackId = null) }

      if (resolved != null) {
        onSuccess(resolved)
      } else {
        onError()
      }
    }
  }
}
