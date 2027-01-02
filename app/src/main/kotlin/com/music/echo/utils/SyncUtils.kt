package echo.music.iad1tya.utils

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.echo.utils.LibrarySyncHistory
import com.music.echo.utils.LibrarySyncPolicy
import com.music.echo.utils.PendingLikeAction
import com.music.echo.utils.PlaylistSyncMerge
import com.music.echo.utils.likedDateAfterPass
import com.music.echo.utils.likedSongsPassCompleted
import com.music.echo.utils.pendingLikeAction
import com.music.innertube.utils.completed
import com.music.innertube.utils.parseCookieString
import dagger.hilt.android.qualifiers.ApplicationContext
import echo.music.iad1tya.constants.InnerTubeCookieKey
import echo.music.iad1tya.constants.LastFMUseSendLikes
import echo.music.iad1tya.constants.LastFullSyncKey
import echo.music.iad1tya.constants.SYNC_COOLDOWN
import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.db.entities.ArtistEntity
import echo.music.iad1tya.db.entities.PlaylistEntity
import echo.music.iad1tya.db.entities.PlaylistSongMap
import echo.music.iad1tya.db.entities.SongEntity
import echo.music.iad1tya.extensions.collectLatest
import echo.music.iad1tya.extensions.isInternetConnected
import echo.music.iad1tya.extensions.isSyncEnabled
import echo.music.iad1tya.models.toMediaMetadata
import java.time.LocalDateTime
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

sealed class SyncOperation {
  data object FullSync : SyncOperation()

  data object LikedSongs : SyncOperation()

  data object LibrarySongs : SyncOperation()

  data object UploadedSongs : SyncOperation()

  data object LikedAlbums : SyncOperation()

  data object UploadedAlbums : SyncOperation()

  data object ArtistsSubscriptions : SyncOperation()

  data object SavedPlaylists : SyncOperation()

  data object AutoSyncPlaylists : SyncOperation()

  data class SinglePlaylist(val browseId: String, val playlistId: String) : SyncOperation()

  data class LikeSong(val song: SongEntity) : SyncOperation()

  data object CleanupDuplicates : SyncOperation()

  data object ClearAllSynced : SyncOperation()
}

sealed class SyncStatus {
  data object Idle : SyncStatus()

  data object Syncing : SyncStatus()

  data class Error(val message: String) : SyncStatus()

  data object Completed : SyncStatus()
}

data class SyncState(
  val overallStatus: SyncStatus = SyncStatus.Idle,
  val likedSongs: SyncStatus = SyncStatus.Idle,
  val librarySongs: SyncStatus = SyncStatus.Idle,
  val uploadedSongs: SyncStatus = SyncStatus.Idle,
  val likedAlbums: SyncStatus = SyncStatus.Idle,
  val uploadedAlbums: SyncStatus = SyncStatus.Idle,
  val artists: SyncStatus = SyncStatus.Idle,
  val playlists: SyncStatus = SyncStatus.Idle,
  val currentOperation: String = "",
)

@Singleton
class SyncUtils
@Inject
constructor(
  @ApplicationContext private val context: Context,
  private val database: MusicDatabase,
) {
  private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
    if (throwable !is CancellationException) {
      Timber.e(throwable, "Sync coroutine exception")
    }
  }

  private val syncJob = SupervisorJob()
  private val syncScope = CoroutineScope(Dispatchers.IO + syncJob + exceptionHandler)

  private val syncChannel = Channel<SyncOperation>(Channel.BUFFERED)
  private var processingJob: Job? = null

  private val _syncState = MutableStateFlow(SyncState())
  val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

  private var lastfmSendLikes = false

  // What the last believable fetch of each library collection returned. A complete but far smaller
  // list is only believed once it comes back twice, so one bad page cannot empty a library on its
  // own.
  private val libraryFetchHistory = LibrarySyncHistory()

  /**
   * Whether this pass may un-mark the stored entries the fetch did not return.
   *
   * Refusals are logged in release builds: a library that silently stops syncing is as confusing as
   * one that empties itself.
   */
  private fun mayRemoveFromLibrary(
    collection: String,
    fetched: Int,
    truncated: Boolean,
    local: Int,
  ): Boolean {
    val decision =
      LibrarySyncPolicy.decide(
        fetched = fetched,
        truncated = truncated,
        local = local,
        previousFetched = libraryFetchHistory.previous(collection),
      )
    libraryFetchHistory.record(collection, decision, fetched)
    val allowed = LibrarySyncPolicy.mayRemove(decision)
    if (!allowed) {
      android.util.Log.i(
        "LibrarySync",
        "$collection: ${LibrarySyncPolicy.reason(decision, fetched, local)}",
      )
    }
    return allowed
  }

  companion object {
    private const val MAX_RETRIES = 3
    private const val INITIAL_RETRY_DELAY_MS = 1000L
    private const val DB_OPERATION_DELAY_MS = 50L
  }

  init {
    context.dataStore.data
      .map {
        (try {
          it[LastFMUseSendLikes]
        } catch (e: Exception) {
          null
        }) ?: false
      }
      .distinctUntilChanged()
      .collectLatest(syncScope) { lastfmSendLikes = it }

    startProcessingQueue()
  }

  private fun startProcessingQueue() {
    processingJob = syncScope.launch {
      for (operation in syncChannel) {
        try {
          processOperation(operation)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Timber.e(e, "Error processing sync operation: $operation")
        }
      }
    }
  }

  private suspend fun processOperation(operation: SyncOperation) {
    when (operation) {
      is SyncOperation.FullSync -> executeFullSync()
      is SyncOperation.LikedSongs -> executeSyncLikedSongs()
      is SyncOperation.LibrarySongs -> executeSyncLibrarySongs()
      is SyncOperation.UploadedSongs -> executeSyncUploadedSongs()
      is SyncOperation.LikedAlbums -> executeSyncLikedAlbums()
      is SyncOperation.UploadedAlbums -> executeSyncUploadedAlbums()
      is SyncOperation.ArtistsSubscriptions -> executeSyncArtistsSubscriptions()
      is SyncOperation.SavedPlaylists -> executeSyncSavedPlaylists()
      is SyncOperation.AutoSyncPlaylists -> executeSyncAutoSyncPlaylists()
      is SyncOperation.SinglePlaylist ->
        executeSyncPlaylist(operation.browseId, operation.playlistId)
      is SyncOperation.LikeSong -> executeLikeSong(operation.song)
      is SyncOperation.CleanupDuplicates -> executeCleanupDuplicatePlaylists()
      is SyncOperation.ClearAllSynced -> executeClearAllSyncedContent()
    }
  }

  private suspend fun isLoggedIn(): Boolean {
    return try {
      val cookie =
        context.dataStore.data
          .map {
            (try {
              it[InnerTubeCookieKey]
            } catch (e: Exception) {
              null
            })
          }
          .first()
      cookie?.let { "SAPISID" in parseCookieString(it) } ?: false
    } catch (e: Exception) {
      Timber.e(e, "Error checking login status")
      false
    }
  }

  private suspend fun <T> withRetry(
    maxRetries: Int = MAX_RETRIES,
    initialDelay: Long = INITIAL_RETRY_DELAY_MS,
    block: suspend () -> T,
  ): Result<T> {
    var currentDelay = initialDelay
    repeat(maxRetries) { attempt ->
      try {
        return Result.success(block())
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Timber.w(e, "Attempt ${attempt + 1}/$maxRetries failed")
        if (attempt == maxRetries - 1) {
          return Result.failure(e)
        }
        delay(currentDelay)
        currentDelay *= 2
      }
    }
    return Result.failure(Exception("Max retries exceeded"))
  }

  private fun updateState(update: SyncState.() -> SyncState) {
    _syncState.value = _syncState.value.update()
  }

  fun performFullSync() {
    syncScope.launch { syncChannel.send(SyncOperation.FullSync) }
  }

  suspend fun performFullSyncSuspend() {
    if (!isLoggedIn()) {
      Timber.w("Skipping full sync - user not logged in")
      return
    }
    executeFullSync()
  }

  fun tryAutoSync() {
    syncScope.launch {
      if (!isLoggedIn()) {
        Timber.d("Skipping auto sync - user not logged in")
        return@launch
      }

      if (!context.isSyncEnabled() || !context.isInternetConnected()) {
        return@launch
      }

      val lastSync = context.dataStore.get(LastFullSyncKey, 0L)
      val currentTime = LocalDateTime.now().toEpochSecond(ZoneOffset.UTC)
      if (lastSync > 0 && (currentTime - lastSync) < SYNC_COOLDOWN) {
        return@launch
      }

      syncChannel.send(SyncOperation.FullSync)
    }
  }

  fun runAllSyncs() {
    performFullSync()
  }

  fun likeSong(s: SongEntity) {
    syncScope.launch { syncChannel.send(SyncOperation.LikeSong(s)) }
  }

  fun syncLikedSongs() {
    syncScope.launch { syncChannel.send(SyncOperation.LikedSongs) }
  }

  fun syncLibrarySongs() {
    syncScope.launch { syncChannel.send(SyncOperation.LibrarySongs) }
  }

  fun syncUploadedSongs() {
    syncScope.launch { syncChannel.send(SyncOperation.UploadedSongs) }
  }

  fun syncLikedAlbums() {
    syncScope.launch { syncChannel.send(SyncOperation.LikedAlbums) }
  }

  fun syncUploadedAlbums() {
    syncScope.launch { syncChannel.send(SyncOperation.UploadedAlbums) }
  }

  fun syncArtistsSubscriptions() {
    syncScope.launch { syncChannel.send(SyncOperation.ArtistsSubscriptions) }
  }

  fun syncSavedPlaylists() {
    syncScope.launch { syncChannel.send(SyncOperation.SavedPlaylists) }
  }

  fun syncAutoSyncPlaylists() {
    syncScope.launch { syncChannel.send(SyncOperation.AutoSyncPlaylists) }
  }

  fun syncPlaylist(browseId: String, playlistId: String) {
    syncScope.launch { executeSyncPlaylist(browseId, playlistId) }
  }

  fun syncAllAlbums() {
    syncScope.launch {
      syncChannel.send(SyncOperation.LikedAlbums)
      syncChannel.send(SyncOperation.UploadedAlbums)
    }
  }

  fun syncAllArtists() {
    syncScope.launch { syncChannel.send(SyncOperation.ArtistsSubscriptions) }
  }

  fun cleanupDuplicatePlaylists() {
    syncScope.launch { syncChannel.send(SyncOperation.CleanupDuplicates) }
  }

  fun clearAllSyncedContent() {
    syncScope.launch { syncChannel.send(SyncOperation.ClearAllSynced) }
  }

  suspend fun syncLikedSongsSuspend() = executeSyncLikedSongs()

  suspend fun syncLibrarySongsSuspend() = executeSyncLibrarySongs()

  suspend fun syncUploadedSongsSuspend() = executeSyncUploadedSongs()

  suspend fun syncLikedAlbumsSuspend() = executeSyncLikedAlbums()

  suspend fun syncUploadedAlbumsSuspend() = executeSyncUploadedAlbums()

  suspend fun syncArtistsSubscriptionsSuspend() = executeSyncArtistsSubscriptions()

  suspend fun syncSavedPlaylistsSuspend() = executeSyncSavedPlaylists()

  suspend fun syncAutoSyncPlaylistsSuspend() = executeSyncAutoSyncPlaylists()

  suspend fun cleanupDuplicatePlaylistsSuspend() = executeCleanupDuplicatePlaylists()

  suspend fun clearAllSyncedContentSuspend() = executeClearAllSyncedContent()

  suspend fun syncAllAlbumsSuspend() {
    executeSyncLikedAlbums()
    executeSyncUploadedAlbums()
  }

  suspend fun syncAllArtistsSuspend() {
    executeSyncArtistsSubscriptions()
  }

  private suspend fun executeFullSync() =
    withContext(Dispatchers.IO) {
      if (!isLoggedIn()) {
        Timber.w("Skipping full sync - user not logged in")
        return@withContext
      }

      updateState {
        copy(overallStatus = SyncStatus.Syncing, currentOperation = "Starting full sync")
      }

      try {

        val likedSongsSynced = executeSyncLikedSongs()
        delay(DB_OPERATION_DELAY_MS)

        executeSyncLibrarySongs()
        delay(DB_OPERATION_DELAY_MS)

        executeSyncUploadedSongs()
        delay(DB_OPERATION_DELAY_MS)

        executeSyncLikedAlbums()
        delay(DB_OPERATION_DELAY_MS)

        executeSyncUploadedAlbums()
        delay(DB_OPERATION_DELAY_MS)

        executeSyncArtistsSubscriptions()
        delay(DB_OPERATION_DELAY_MS)

        executeSyncSavedPlaylists()
        delay(DB_OPERATION_DELAY_MS)

        executeSyncAutoSyncPlaylists()

        if (likedSongsSynced) {
          context.dataStore.edit { settings ->
            settings[LastFullSyncKey] = LocalDateTime.now().toEpochSecond(ZoneOffset.UTC)
          }
        }

        updateState { copy(overallStatus = SyncStatus.Completed, currentOperation = "") }
        Timber.d("Full sync completed successfully")
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Timber.e(e, "Error during full sync")
        updateState {
          copy(
            overallStatus = SyncStatus.Error(e.message ?: "Unknown error"),
            currentOperation = "",
          )
        }
      }
    }

  private suspend fun executeLikeSong(s: SongEntity) =
    withContext(Dispatchers.IO) {
      if (!isLoggedIn()) {
        Timber.w("Skipping likeSong - user not logged in")
        return@withContext
      }

      withRetry { YouTube.likeVideo(s.id, s.liked) }
        .onFailure { e -> Timber.e(e, "Failed to like song on YouTube: ${s.id}") }
    }

  private suspend fun executeSyncLikedSongs(): Boolean =
    withContext(Dispatchers.IO) {
      if (!isLoggedIn()) {
        Timber.w("Skipping syncLikedSongs - user not logged in")
        return@withContext false
      }

      updateState {
        copy(likedSongs = SyncStatus.Syncing, currentOperation = "Syncing liked songs")
      }

      var allLikesPushed = true
      var passTrusted = true

      withRetry { YouTube.playlist("LM").completed() }
        .onSuccess { result ->
          result
            .onSuccess { page ->
              try {
                val remoteSongs = page.songs
                val remoteIds = remoteSongs.map { it.id }.toSet()
                val localSongs = database.likedSongsByNameAsc().first()

                val lastSync = context.dataStore.get(LastFullSyncKey, 0L)
                // A song the first refused pass sees has no stored date to keep, and a null date
                // counts as a pending like. The watermark is the newest date that cannot be read
                // as a like made on the phone, so that is what a refused pass stamps instead.
                val watermark =
                  if (lastSync > 0) LocalDateTime.ofEpochSecond(lastSync, 0, ZoneOffset.UTC)
                  else null

                val mayRemove =
                  mayRemoveFromLibrary(
                    collection = "liked songs on YouTube",
                    fetched = remoteSongs.size,
                    truncated = page.truncated,
                    local = localSongs.size,
                  )
                if (!mayRemove) {
                  // Nothing is removed on a fetch that cannot be trusted to say what YouTube still
                  // has, but likes that have not reached the account yet are still uploaded below:
                  // skipping them here and moving the watermark would make the next pass read them
                  // as old likes and drop them.
                  passTrusted = false
                  Timber.w(
                    "syncLikedSongs: Remote LM returned ${remoteSongs.size} of ${localSongs.size} liked songs; keeping local likes, still uploading the pending ones",
                  )
                }

                localSongs
                  .filterNot { it.id in remoteIds || it.song.isLocal }
                  .forEach { song ->
                    try {
                      val likedDate = song.song.likedDate
                      val pendingUpload =
                        lastSync == 0L ||
                          likedDate == null ||
                          likedDate.toEpochSecond(ZoneOffset.UTC) > lastSync
                      when (pendingLikeAction(pendingUpload = pendingUpload, mayRemove = mayRemove)) {
                        PendingLikeAction.Upload -> {
                          withRetry { YouTube.likeVideo(song.id, true) }
                            .onFailure { e ->
                              allLikesPushed = false
                              Timber.e(e, "Failed to like song on YouTube: ${song.id}")
                            }
                          if (likedDate == null) {
                            database.update(song.song.copy(likedDate = LocalDateTime.now()))
                          }
                        }
                        PendingLikeAction.Remove -> database.update(song.song.localToggleLike())
                        PendingLikeAction.Keep -> Unit
                      }
                      delay(DB_OPERATION_DELAY_MS)
                    } catch (e: Exception) {
                      allLikesPushed = false
                      Timber.e(e, "Failed to update song: ${song.id}")
                    }
                  }

                val now = LocalDateTime.now()
                remoteSongs.forEachIndexed { index, song ->
                  try {
                    val dbSong = database.song(song.id).firstOrNull()
                    val timestamp = now.minusSeconds(index.toLong())
                    val isVideoSong = song.isVideoSong

                    database.transaction {
                      if (dbSong == null) {
                        insert(song.toMediaMetadata()) {
                          it.copy(
                            liked = true,
                            likedDate =
                              likedDateAfterPass(
                                current = null,
                                fetchOrderStamp = timestamp,
                                passTrusted = passTrusted,
                                watermark = watermark,
                              ),
                            isVideo = isVideoSong,
                          )
                        }
                      } else {
                        // A refused pass leaves the stored date alone: restamping it would make a
                        // song the user unlikes on YouTube afterwards look like a like made on the
                        // phone, and the next pass would upload it again.
                        val likedDate =
                          likedDateAfterPass(
                            current = dbSong.song.likedDate,
                            fetchOrderStamp = timestamp,
                            passTrusted = passTrusted,
                            watermark = watermark,
                          )
                        if (
                          !dbSong.song.liked ||
                            dbSong.song.likedDate != likedDate ||
                            dbSong.song.isVideo != isVideoSong
                        ) {
                          update(
                            dbSong.song.copy(
                              liked = true,
                              likedDate = likedDate,
                              isVideo = isVideoSong,
                            ),
                          )
                        }
                      }
                    }
                    delay(DB_OPERATION_DELAY_MS)
                  } catch (e: Exception) {
                    Timber.e(e, "Failed to process song: ${song.id}")
                  }
                }

                updateState { copy(likedSongs = SyncStatus.Completed) }
                Timber.d("Synced ${remoteSongs.size} liked songs")
              } catch (e: Exception) {
                allLikesPushed = false
                Timber.e(e, "Error processing liked songs")
                updateState { copy(likedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
              }
            }
            .onFailure { e ->
              allLikesPushed = false
              Timber.e(e, "Failed to fetch liked songs from YouTube")
              updateState { copy(likedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }
        .onFailure { e ->
          allLikesPushed = false
          Timber.e(e, "Failed to sync liked songs after retries")
          updateState { copy(likedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
        }

      likedSongsPassCompleted(passTrusted = passTrusted, allLikesPushed = allLikesPushed)
    }

  private suspend fun executeSyncLibrarySongs() =
    withContext(Dispatchers.IO) {
      if (!isLoggedIn()) {
        Timber.w("Skipping syncLibrarySongs - user not logged in")
        return@withContext
      }

      updateState {
        copy(librarySongs = SyncStatus.Syncing, currentOperation = "Syncing library songs")
      }

      withRetry { YouTube.library("FEmusic_liked_videos").completed() }
        .onSuccess { result ->
          result
            .onSuccess { page ->
              try {
                val remoteSongs = page.items.filterIsInstance<SongItem>().reversed()
                val remoteIds = remoteSongs.map { it.id }.toSet()
                val localSongs = database.songsByNameAsc().first()

                val removals =
                  if (
                    mayRemoveFromLibrary(
                      collection = "liked songs",
                      fetched = remoteSongs.size,
                      truncated = page.truncated,
                      local = localSongs.size,
                    )
                  ) {
                    localSongs.filterNot { it.id in remoteIds }
                  } else {
                    emptyList()
                  }
                removals.forEach { song ->
                  try {
                    database.update(song.song.toggleLibrary())
                    delay(DB_OPERATION_DELAY_MS)
                  } catch (e: Exception) {
                    Timber.e(e, "Failed to update song: ${song.id}")
                  }
                }

                remoteSongs.forEach { song ->
                  try {
                    val dbSong = database.song(song.id).firstOrNull()
                    database.transaction {
                      if (dbSong == null) {
                        insert(song.toMediaMetadata()) { it.toggleLibrary() }
                      } else if (dbSong.song.inLibrary == null) {
                        update(dbSong.song.toggleLibrary())
                      }
                    }
                    delay(DB_OPERATION_DELAY_MS)
                  } catch (e: Exception) {
                    Timber.e(e, "Failed to process song: ${song.id}")
                  }
                }

                updateState { copy(librarySongs = SyncStatus.Completed) }
                Timber.d("Synced ${remoteSongs.size} library songs")
              } catch (e: Exception) {
                Timber.e(e, "Error processing library songs")
                updateState { copy(librarySongs = SyncStatus.Error(e.message ?: "Unknown error")) }
              }
            }
            .onFailure { e ->
              Timber.e(e, "Failed to fetch library songs from YouTube")
              updateState { copy(librarySongs = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }
        .onFailure { e ->
          Timber.e(e, "Failed to sync library songs after retries")
          updateState { copy(librarySongs = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

  private suspend fun executeSyncUploadedSongs() =
    withContext(Dispatchers.IO) {
      Timber.d("[UPLOAD_DEBUG] executeSyncUploadedSongs() started")
      if (!isLoggedIn()) {
        Timber.w("[UPLOAD_DEBUG] Skipping syncUploadedSongs - user not logged in")
        return@withContext
      }
      Timber.d("[UPLOAD_DEBUG] User is logged in, proceeding with sync")

      updateState {
        copy(uploadedSongs = SyncStatus.Syncing, currentOperation = "Syncing uploaded songs")
      }

      withRetry {
        Timber.d(
          "[UPLOAD_DEBUG] Calling YouTube.library(FEmusic_library_privately_owned_tracks, tabIndex=1)",
        )

        YouTube.library("FEmusic_library_privately_owned_tracks", tabIndex = 1).completed()
      }
        .onSuccess { result ->
          Timber.d("[UPLOAD_DEBUG] withRetry succeeded, result isSuccess=${result.isSuccess}")
          result
            .onSuccess { page ->
              try {
                Timber.d("[UPLOAD_DEBUG] Page received, total items: ${page.items.size}")
                page.items.forEachIndexed { index, item ->
                  Timber.d(
                    "[UPLOAD_DEBUG] Page item $index: type=${item::class.simpleName}, id=${(item as? SongItem)?.id ?: "N/A"}",
                  )
                }
                val remoteSongs = page.items.filterIsInstance<SongItem>().reversed()
                Timber.d("[UPLOAD_DEBUG] Filtered to ${remoteSongs.size} SongItems")
                remoteSongs.forEachIndexed { index, song ->
                  Timber.d(
                    "[UPLOAD_DEBUG] Remote song $index: id=${song.id}, title=${song.title}, artists=${song.artists.map { it.name }}",
                  )
                }
                val remoteIds = remoteSongs.map { it.id }.toSet()
                val localSongs = database.uploadedSongsByNameAsc().first()
                Timber.d("[UPLOAD_DEBUG] Local uploaded songs count: ${localSongs.size}")

                val songsToRemove =
                  if (
                    mayRemoveFromLibrary(
                      collection = "uploaded songs",
                      fetched = remoteSongs.size,
                      truncated = page.truncated,
                      local = localSongs.size,
                    )
                  ) {
                    localSongs.filterNot { it.id in remoteIds }
                  } else {
                    emptyList()
                  }
                Timber.d("[UPLOAD_DEBUG] Songs to remove from uploaded: ${songsToRemove.size}")
                songsToRemove.forEach { song ->
                  try {
                    Timber.d("[UPLOAD_DEBUG] Removing uploaded flag from: ${song.id}")
                    database.update(song.song.toggleUploaded())
                    delay(DB_OPERATION_DELAY_MS)
                  } catch (e: Exception) {
                    Timber.e(e, "[UPLOAD_DEBUG] Failed to update song: ${song.id}")
                  }
                }

                remoteSongs.forEach { song ->
                  try {
                    val dbSong = database.song(song.id).firstOrNull()
                    Timber.d(
                      "[UPLOAD_DEBUG] Processing remote song ${song.id}: exists in db=${dbSong != null}, isUploaded=${dbSong?.song?.isUploaded}",
                    )
                    database.transaction {
                      if (dbSong == null) {
                        Timber.d("[UPLOAD_DEBUG] Inserting new song: ${song.id}")
                        insert(song.toMediaMetadata()) { it.toggleUploaded() }
                      } else if (!dbSong.song.isUploaded) {
                        Timber.d("[UPLOAD_DEBUG] Updating existing song to uploaded: ${song.id}")
                        update(dbSong.song.toggleUploaded())
                      } else {
                        Timber.d("[UPLOAD_DEBUG] Song already marked as uploaded: ${song.id}")
                      }
                    }
                    delay(DB_OPERATION_DELAY_MS)
                  } catch (e: Exception) {
                    Timber.e(e, "[UPLOAD_DEBUG] Failed to process song: ${song.id}")
                  }
                }

                updateState { copy(uploadedSongs = SyncStatus.Completed) }
                Timber.d("[UPLOAD_DEBUG] Synced ${remoteSongs.size} uploaded songs successfully")
              } catch (e: Exception) {
                Timber.e(e, "[UPLOAD_DEBUG] Error processing uploaded songs")
                updateState { copy(uploadedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
              }
            }
            .onFailure { e ->
              Timber.e(e, "[UPLOAD_DEBUG] Failed to fetch uploaded songs from YouTube")
              updateState { copy(uploadedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }
        .onFailure { e ->
          Timber.e(e, "[UPLOAD_DEBUG] Failed to sync uploaded songs after retries")
          updateState { copy(uploadedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

  private suspend fun executeSyncLikedAlbums() =
    withContext(Dispatchers.IO) {
      if (!isLoggedIn()) {
        Timber.w("Skipping syncLikedAlbums - user not logged in")
        return@withContext
      }

      updateState {
        copy(likedAlbums = SyncStatus.Syncing, currentOperation = "Syncing liked albums")
      }

      withRetry { YouTube.library("FEmusic_liked_albums").completed() }
        .onSuccess { result ->
          result
            .onSuccess { page ->
              try {
                val remoteAlbums = page.items.filterIsInstance<AlbumItem>().reversed()
                val remoteIds = remoteAlbums.map { it.id }.toSet()
                val localAlbums = database.albumsLikedByNameAsc().first()

                val removals =
                  if (
                    mayRemoveFromLibrary(
                      collection = "liked albums",
                      fetched = remoteAlbums.size,
                      truncated = page.truncated,
                      local = localAlbums.size,
                    )
                  ) {
                    localAlbums.filterNot { it.id in remoteIds }
                  } else {
                    emptyList()
                  }
                removals.forEach { album ->
                  try {
                    database.update(album.album.localToggleLike())
                    delay(DB_OPERATION_DELAY_MS)
                  } catch (e: Exception) {
                    Timber.e(e, "Failed to update album: ${album.id}")
                  }
                }

                remoteAlbums.forEach { album ->
                  try {
                    val dbAlbum = database.album(album.id).firstOrNull()
                    YouTube.album(album.browseId).onSuccess { albumPage ->
                      if (dbAlbum == null) {
                        database.insert(albumPage)
                        database.album(album.id).firstOrNull()?.let { newDbAlbum ->
                          database.update(newDbAlbum.album.localToggleLike())
                        }
                      } else if (dbAlbum.album.bookmarkedAt == null) {
                        database.update(dbAlbum.album.localToggleLike())
                      }
                    }
                    delay(DB_OPERATION_DELAY_MS)
                  } catch (e: Exception) {
                    Timber.e(e, "Failed to process album: ${album.id}")
                  }
                }

                updateState { copy(likedAlbums = SyncStatus.Completed) }
                Timber.d("Synced ${remoteAlbums.size} liked albums")
              } catch (e: Exception) {
                Timber.e(e, "Error processing liked albums")
                updateState { copy(likedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
              }
            }
            .onFailure { e ->
              Timber.e(e, "Failed to fetch liked albums from YouTube")
              updateState { copy(likedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }
        .onFailure { e ->
          Timber.e(e, "Failed to sync liked albums after retries")
          updateState { copy(likedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

  private suspend fun executeSyncUploadedAlbums() =
    withContext(Dispatchers.IO) {
      if (!isLoggedIn()) {
        Timber.w("Skipping syncUploadedAlbums - user not logged in")
        return@withContext
      }

      updateState {
        copy(uploadedAlbums = SyncStatus.Syncing, currentOperation = "Syncing uploaded albums")
      }

      withRetry { YouTube.library("FEmusic_library_privately_owned_releases").completed() }
        .onSuccess { result ->
          result
            .onSuccess { page ->
              try {
                val remoteAlbums = page.items.filterIsInstance<AlbumItem>().reversed()
                val remoteIds = remoteAlbums.map { it.id }.toSet()
                val localAlbums = database.albumsUploadedByNameAsc().first()

                val removals =
                  if (
                    mayRemoveFromLibrary(
                      collection = "uploaded albums",
                      fetched = remoteAlbums.size,
                      truncated = page.truncated,
                      local = localAlbums.size,
                    )
                  ) {
                    localAlbums.filterNot { it.id in remoteIds }
                  } else {
                    emptyList()
                  }
                removals.forEach { album ->
                  try {
                    database.update(album.album.toggleUploaded())
                    delay(DB_OPERATION_DELAY_MS)
                  } catch (e: Exception) {
                    Timber.e(e, "Failed to update album: ${album.id}")
                  }
                }

                remoteAlbums.forEach { album ->
                  try {
                    val dbAlbum = database.album(album.id).firstOrNull()
                    YouTube.album(album.browseId)
                      .onSuccess { albumPage ->
                        if (dbAlbum == null) {
                          database.insert(albumPage)
                          database.album(album.id).firstOrNull()?.let { newDbAlbum ->
                            database.update(newDbAlbum.album.toggleUploaded())
                          }
                        } else if (!dbAlbum.album.isUploaded) {
                          database.update(dbAlbum.album.toggleUploaded())
                        }
                      }
                      .onFailure { reportException(it) }
                    delay(DB_OPERATION_DELAY_MS)
                  } catch (e: Exception) {
                    Timber.e(e, "Failed to process album: ${album.id}")
                  }
                }

                updateState { copy(uploadedAlbums = SyncStatus.Completed) }
                Timber.d("Synced ${remoteAlbums.size} uploaded albums")
              } catch (e: Exception) {
                Timber.e(e, "Error processing uploaded albums")
                updateState {
                  copy(uploadedAlbums = SyncStatus.Error(e.message ?: "Unknown error"))
                }
              }
            }
            .onFailure { e ->
              Timber.e(e, "Failed to fetch uploaded albums from YouTube")
              updateState { copy(uploadedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }
        .onFailure { e ->
          Timber.e(e, "Failed to sync uploaded albums after retries")
          updateState { copy(uploadedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

  private suspend fun executeSyncArtistsSubscriptions() =
    withContext(Dispatchers.IO) {
      if (!isLoggedIn()) {
        Timber.w("Skipping syncArtistsSubscriptions - user not logged in")
        return@withContext
      }

      updateState {
        copy(artists = SyncStatus.Syncing, currentOperation = "Syncing artist subscriptions")
      }

      withRetry { YouTube.library("FEmusic_library_corpus_artists").completed() }
        .onSuccess { result ->
          result
            .onSuccess { page ->
              try {
                val remoteArtists = page.items.filterIsInstance<ArtistItem>()
                val remoteIds = remoteArtists.map { it.id }.toSet()
                val localArtists = database.artistsBookmarkedByNameAsc().first()

                val removals =
                  if (
                    mayRemoveFromLibrary(
                      collection = "artist subscriptions",
                      fetched = remoteArtists.size,
                      truncated = page.truncated,
                      local = localArtists.size,
                    )
                  ) {
                    localArtists.filterNot { it.id in remoteIds }
                  } else {
                    emptyList()
                  }
                removals.forEach { artist ->
                  try {
                    database.update(artist.artist.localToggleLike())
                    delay(DB_OPERATION_DELAY_MS)
                  } catch (e: Exception) {
                    Timber.e(e, "Failed to update artist: ${artist.id}")
                  }
                }

                remoteArtists.forEach { artist ->
                  try {
                    val dbArtist = database.artist(artist.id).firstOrNull()
                    val channelId =
                      artist.channelId
                        ?: if (artist.id.startsWith("UC")) {
                          try {
                            YouTube.getChannelId(artist.id).takeIf { it.isNotEmpty() }
                          } catch (e: Exception) {
                            null
                          }
                        } else null

                    database.transaction {
                      if (dbArtist == null) {
                        insert(
                          ArtistEntity(
                            id = artist.id,
                            name = artist.title,
                            thumbnailUrl = artist.thumbnail,
                            channelId = channelId,
                            bookmarkedAt = LocalDateTime.now(),
                          ),
                        )
                      } else {
                        val existing = dbArtist.artist
                        val needsChannelIdUpdate = existing.channelId == null && channelId != null
                        if (
                          existing.bookmarkedAt == null ||
                            needsChannelIdUpdate ||
                            existing.name != artist.title ||
                            existing.thumbnailUrl != artist.thumbnail
                        ) {
                          update(
                            existing.copy(
                              name = artist.title,
                              thumbnailUrl = artist.thumbnail,
                              channelId = channelId ?: existing.channelId,
                              bookmarkedAt = existing.bookmarkedAt ?: LocalDateTime.now(),
                              lastUpdateTime = LocalDateTime.now(),
                            ),
                          )
                        }
                      }
                    }
                    delay(DB_OPERATION_DELAY_MS)
                  } catch (e: Exception) {
                    Timber.e(e, "Failed to process artist: ${artist.id}")
                  }
                }

                updateState { copy(artists = SyncStatus.Completed) }
                Timber.d("Synced ${remoteArtists.size} artist subscriptions")
              } catch (e: Exception) {
                Timber.e(e, "Error processing artist subscriptions")
                updateState { copy(artists = SyncStatus.Error(e.message ?: "Unknown error")) }
              }
            }
            .onFailure { e ->
              Timber.e(e, "Failed to fetch artist subscriptions from YouTube")
              updateState { copy(artists = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }
        .onFailure { e ->
          Timber.e(e, "Failed to sync artist subscriptions after retries")
          updateState { copy(artists = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

  private suspend fun executeSyncSavedPlaylists() =
    withContext(Dispatchers.IO) {
      if (!isLoggedIn()) {
        Timber.w("Skipping syncSavedPlaylists - user not logged in")
        return@withContext
      }

      updateState {
        copy(playlists = SyncStatus.Syncing, currentOperation = "Syncing saved playlists")
      }

      withRetry { YouTube.library("FEmusic_liked_playlists").completed() }
        .onSuccess { result ->
          result
            .onSuccess { page ->
              try {
                val remotePlaylists =
                  page.items
                    .filterIsInstance<PlaylistItem>()
                    .filterNot { it.id == "LM" || it.id == "SE" }
                    .reversed()
                val remoteIds = remotePlaylists.map { it.id }.toSet()

                val localPlaylists = database.playlistsByNameAsc().first()
                if (
                  mayRemoveFromLibrary(
                    collection = "saved playlists",
                    fetched = remotePlaylists.size,
                    truncated = page.truncated,
                    local = localPlaylists.size,
                  )
                ) {
                  localPlaylists
                    .filterNot { it.playlist.browseId in remoteIds }
                    .filterNot { it.playlist.browseId == null }
                    .forEach { playlist ->
                      try {
                        database.update(playlist.playlist.localToggleLike())
                        delay(DB_OPERATION_DELAY_MS)
                      } catch (e: Exception) {
                        Timber.e(e, "Failed to update playlist: ${playlist.id}")
                      }
                    }
                }

                for (playlist in remotePlaylists) {
                  try {
                    var playlistEntity =
                      localPlaylists.find { it.playlist.browseId == playlist.id }?.playlist

                    if (playlistEntity == null) {
                      playlistEntity =
                        PlaylistEntity(
                          name = playlist.title,
                          browseId = playlist.id,
                          thumbnailUrl = playlist.thumbnail,
                          isEditable = playlist.isEditable,
                          bookmarkedAt = LocalDateTime.now(),
                          remoteSongCount =
                            playlist.songCountText?.let {
                              Regex("""\d+""").find(it)?.value?.toIntOrNull()
                            },
                          playEndpointParams = playlist.playEndpoint?.params,
                          shuffleEndpointParams = playlist.shuffleEndpoint?.params,
                          radioEndpointParams = playlist.radioEndpoint?.params,
                        )
                      database.insert(playlistEntity)
                      Timber.d(
                        "syncSavedPlaylists: Created new playlist ${playlist.title} (${playlist.id})",
                      )
                    } else {
                      database.update(playlistEntity, playlist)
                      Timber.d(
                        "syncSavedPlaylists: Updated existing playlist ${playlist.title} (${playlist.id})",
                      )
                    }

                    executeSyncPlaylist(playlist.id, playlistEntity.id)
                    delay(DB_OPERATION_DELAY_MS)
                  } catch (e: Exception) {
                    Timber.e(e, "Failed to sync playlist ${playlist.title}")
                  }
                }

                updateState { copy(playlists = SyncStatus.Completed) }
                Timber.d("Synced ${remotePlaylists.size} saved playlists")
              } catch (e: Exception) {
                Timber.e(e, "Error processing saved playlists")
                updateState { copy(playlists = SyncStatus.Error(e.message ?: "Unknown error")) }
              }
            }
            .onFailure { e ->
              Timber.e(e, "syncSavedPlaylists: Failed to fetch playlists from YouTube")
              updateState { copy(playlists = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }
        .onFailure { e ->
          Timber.e(e, "Failed to sync saved playlists after retries")
          updateState { copy(playlists = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

  private suspend fun executeSyncAutoSyncPlaylists() =
    withContext(Dispatchers.IO) {
      if (!isLoggedIn()) {
        Timber.w("Skipping syncAutoSyncPlaylists - user not logged in")
        return@withContext
      }

      try {
        val autoSyncPlaylists =
          database.playlistsByNameAsc().first().filter {
            it.playlist.isAutoSync && it.playlist.browseId != null
          }

        Timber.d("syncAutoSyncPlaylists: Found ${autoSyncPlaylists.size} playlists to sync")

        autoSyncPlaylists.forEach { playlist ->
          try {
            executeSyncPlaylist(playlist.playlist.browseId!!, playlist.playlist.id)
            delay(DB_OPERATION_DELAY_MS)
          } catch (e: Exception) {
            Timber.e(e, "Failed to sync playlist ${playlist.playlist.name}")
          }
        }
      } catch (e: Exception) {
        Timber.e(e, "Error syncing auto-sync playlists")
      }
    }

  private suspend fun executeSyncPlaylist(browseId: String, playlistId: String) =
    withContext(Dispatchers.IO) {
      Timber.d("syncPlaylist: Starting sync for browseId=$browseId, playlistId=$playlistId")

      withRetry { YouTube.playlist(browseId).completed() }
        .onSuccess { result ->
          result
            .onSuccess { page ->
              try {
                val songs = page.songs.map(SongItem::toMediaMetadata)
                Timber.d("syncPlaylist: Fetched ${songs.size} songs from remote")

                if (songs.isEmpty()) {
                  // Remote returned empty — could be a transient API hiccup.
                  // Don't clear local songs to avoid data loss.
                  Timber.w(
                    "syncPlaylist: Remote playlist returned empty, skipping clear to preserve local songs",
                  )
                  return@onSuccess
                }

                val remoteIds = songs.map { it.id }
                val remoteTokens = songs.map { it.setVideoId }
                val songsById = songs.associateBy { it.id }
                // completed() can stop early (request cap, a repeated token, two empty pages) and
                // still report success, so a short list is not proof that songs were removed.
                // YouTube's own count for the playlist, from this same response, is the check:
                // fetch fewer than it says and this sync adds but never removes.
                val fetchedCount =
                  page.playlist.songCountText?.let {
                    Regex("""\d+""").find(it)?.value?.toIntOrNull()
                  }
                val expectedCount =
                  fetchedCount ?: database.playlist(playlistId).first()?.playlist?.remoteSongCount
                val dropMissing =
                  !page.truncated &&
                    (expectedCount == null || expectedCount <= 0 || songs.size >= expectedCount)
                var wrote = false

                database.withTransaction {
                  // Read inside the transaction: a song added while the fetch was in flight is part
                  // of the plan instead of being wiped by the rebuild below.
                  val localMaps = database.playlistSongMaps(playlistId, 0)
                  val localTokens =
                    localMaps.groupBy { it.songId }.mapValues { entry ->
                      entry.value.map { it.setVideoId }
                    }
                  val plan =
                    PlaylistSyncMerge.plan(
                      local =
                        localMaps.map {
                          PlaylistSyncMerge.Entry(
                            id = it.songId,
                            // A row YouTube gave a setVideoId to is its song; one without came from
                            // the app and must survive a sync that does not know about it yet.
                            fromRemote = it.setVideoId != null,
                          )
                        },
                      remoteIds = remoteIds,
                      dropMissing = dropMissing,
                    )

                  if (plan == null) {
                    // The order needs no write, but the mapping tokens can still be stale: a song
                    // added in the app that YouTube now has needs its setVideoId, or it can never
                    // be removed from YouTube again.
                    val tokens =
                      PlaylistSyncMerge.assignTokens(
                        order = localMaps.map { it.songId },
                        remoteIds = remoteIds,
                        remoteTokens = remoteTokens,
                        localTokens = localTokens,
                      )
                    localMaps.forEachIndexed { index, map ->
                      val token = tokens.getOrNull(index)
                      if (token != map.setVideoId) {
                        database.update(map.copy(setVideoId = token))
                        wrote = true
                      }
                    }
                    return@withTransaction
                  }

                  // One token per occurrence: the same song can sit in the playlist twice, and a
                  // row the fetch did not return keeps the token it already had.
                  val tokens =
                    PlaylistSyncMerge.assignTokens(
                      order = plan,
                      remoteIds = remoteIds,
                      remoteTokens = remoteTokens,
                      localTokens = localTokens,
                    )
                  database.clearPlaylist(playlistId)
                  plan.forEachIndexed { position, songId ->
                    val song = songsById[songId]
                    if (song != null && database.song(songId).firstOrNull() == null) {
                      database.insert(song)
                    }
                    database.insert(
                      PlaylistSongMap(
                        songId = songId,
                        playlistId = playlistId,
                        position = position,
                        setVideoId = tokens.getOrNull(position),
                      ),
                    )
                  }
                  wrote = true
                }

                if (wrote) {
                  Timber.d("syncPlaylist: Successfully synced playlist")
                } else {
                  Timber.d("syncPlaylist: Local and remote already match, no changes needed")
                }
              } catch (e: Exception) {
                Timber.e(e, "Error processing playlist sync")
              }
            }
            .onFailure { e -> Timber.e(e, "syncPlaylist: Failed to fetch playlist from YouTube") }
        }
        .onFailure { e -> Timber.e(e, "syncPlaylist: Failed after retries") }
    }

  private suspend fun executeCleanupDuplicatePlaylists() =
    withContext(Dispatchers.IO) {
      try {
        val allPlaylists = database.playlistsByNameAsc().first()
        val browseIdGroups =
          allPlaylists.filter { it.playlist.browseId != null }.groupBy { it.playlist.browseId }

        for ((browseId, playlists) in browseIdGroups) {
          if (playlists.size > 1) {
            Timber.w("Found ${playlists.size} duplicate playlists for browseId: $browseId")
            val toKeep = playlists.maxByOrNull { it.songCount } ?: playlists.first()

            playlists
              .filter { it.id != toKeep.id }
              .forEach { duplicate ->
                try {
                  Timber.d(
                    "Removing duplicate playlist: ${duplicate.playlist.name} (${duplicate.id})",
                  )
                  database.clearPlaylist(duplicate.id)
                  database.delete(duplicate.playlist)
                  delay(DB_OPERATION_DELAY_MS)
                } catch (e: Exception) {
                  Timber.e(e, "Failed to remove duplicate playlist: ${duplicate.id}")
                }
              }
          }
        }
      } catch (e: Exception) {
        Timber.e(e, "Error cleaning up duplicate playlists")
      }
    }

  private suspend fun executeClearAllSyncedContent() =
    withContext(Dispatchers.IO) {
      Timber.d("clearAllSyncedContent: Starting cleanup")

      updateState {
        copy(overallStatus = SyncStatus.Syncing, currentOperation = "Clearing synced content")
      }

      try {
        database.withTransaction {
          val likedSongs = database.likedSongsByNameAsc().first()
          likedSongs.forEach { database.update(it.song.copy(liked = false, likedDate = null)) }

          val librarySongs = database.songsByNameAsc().first()
          librarySongs.forEach {
            if (it.song.inLibrary != null) {
              database.update(it.song.copy(inLibrary = null))
            }
          }

          val likedAlbums = database.albumsLikedByNameAsc().first()
          likedAlbums.forEach { database.update(it.album.copy(bookmarkedAt = null)) }

          val subscribedArtists = database.artistsBookmarkedByNameAsc().first()
          subscribedArtists.forEach { database.update(it.artist.copy(bookmarkedAt = null)) }

          val savedPlaylists = database.playlistsByNameAsc().first()
          savedPlaylists.forEach {
            if (it.playlist.browseId != null) {
              database.clearPlaylist(it.playlist.id)
              database.delete(it.playlist)
            }
          }

          val uploadedSongs = database.uploadedSongsByNameAsc().first()
          uploadedSongs.forEach { database.update(it.song.copy(isUploaded = false)) }

          val uploadedAlbums = database.albumsUploadedByCreateDateAsc().first()
          uploadedAlbums.forEach { database.update(it.album.copy(isUploaded = false)) }
        }

        context.dataStore.edit { settings ->
          settings[LastFullSyncKey] = LocalDateTime.now().toEpochSecond(ZoneOffset.UTC)
        }

        updateState { copy(overallStatus = SyncStatus.Completed, currentOperation = "") }
        Timber.d("clearAllSyncedContent: Cleanup completed successfully")
      } catch (e: Exception) {
        Timber.e(e, "clearAllSyncedContent: Error during cleanup")
        updateState {
          copy(
            overallStatus = SyncStatus.Error(e.message ?: "Unknown error"),
            currentOperation = "",
          )
        }
      }
    }

  fun cancelAllSyncs() {
    processingJob?.cancel()
    startProcessingQueue()
    updateState { SyncState() }
  }
}
