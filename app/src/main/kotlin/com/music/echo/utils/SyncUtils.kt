package echo.music.iad1tya.utils

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.music.innertube.YouTube
import com.music.innertube.YouTubeAccountSession
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.utils.completed
import com.music.innertube.utils.parseCookieString
import com.music.innertube.utils.toHex
import dagger.hilt.android.qualifiers.ApplicationContext
import echo.music.iad1tya.constants.DataSyncIdKey
import echo.music.iad1tya.constants.InnerTubeCookieKey
import echo.music.iad1tya.constants.LastFMUseSendLikes
import echo.music.iad1tya.constants.LastFullSyncKey
import echo.music.iad1tya.constants.SYNC_COOLDOWN
import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.db.entities.ArtistEntity
import echo.music.iad1tya.db.entities.LikedSongAcknowledgement
import echo.music.iad1tya.db.entities.PlaylistEntity
import echo.music.iad1tya.db.entities.PlaylistSongMap
import echo.music.iad1tya.db.entities.SongEntity
import echo.music.iad1tya.extensions.collectLatest
import echo.music.iad1tya.extensions.isInternetConnected
import echo.music.iad1tya.extensions.isSyncEnabled
import echo.music.iad1tya.models.toMediaMetadata
import java.security.MessageDigest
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

  data class LikeSong(val song: SongEntity, val session: YouTubeAccountSession) : SyncOperation()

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

internal data class LikedSongsSnapshot(
  val ids: Set<String>,
  val capturedAtMillis: Long?,
  val capturedAtWallMillis: Long,
) {
  fun confirms(song: SongEntity): Boolean =
    song.id in ids && song.liked && song.likedDate != null && likePredatesSnapshot(song) == true

  fun canImport(song: SongEntity, likedAtStart: Boolean): Boolean =
    !song.isLocal &&
      (song.liked || !likedAtStart) &&
      likePredatesSnapshot(song) != false

  private fun likePredatesSnapshot(song: SongEntity): Boolean? {
    val editTime = song.likedEditTimeMs
    return if (editTime != null) {
      capturedAtMillis?.let { editTime < it } ?: false
    } else {
      song.likedDate?.let { it.wallTimeMillis() <= capturedAtWallMillis }
    }
  }

  companion object {
    fun capture(
      ids: Set<String>,
      capturedAtMillis: Long,
      capturedAtWallTime: LocalDateTime,
      hasLocalLikes: Boolean,
    ): LikedSongsSnapshot? =
      if (ids.isEmpty() && hasLocalLikes) null
      else LikedSongsSnapshot(ids, capturedAtMillis, capturedAtWallTime.wallTimeMillis())
  }
}

private fun LocalDateTime.wallTimeMillis() = toInstant(ZoneOffset.UTC).toEpochMilli()

internal fun SongEntity.likeWriteKey(): String? {
  if (!liked) return null
  return likedEditTimeMs?.let { "edit:$it" } ?: likedDate?.let { "date:${it.wallTimeMillis()}" }
}

private fun SongEntity.hasSameLikeEdit(other: SongEntity): Boolean =
  liked == other.liked && likedEditTimeMs == other.likedEditTimeMs && likeWriteKey() == other.likeWriteKey()

internal fun SongEntity.wasReimportedAfter(unlike: SongEntity): Boolean =
  liked && !unlike.liked && unlike.likedEditTimeMs != null && likedEditTimeMs == unlike.likedEditTimeMs

private fun likedSongsSessionHash(cookie: String, dataSyncId: String?): String =
  MessageDigest.getInstance("SHA-256").digest("$dataSyncId\u0000$cookie".toByteArray()).toHex()

private fun String?.accountDataSyncId() =
  this?.let { if (it.endsWith("||")) it.substringBefore("||") else it.substringAfter("||") }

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
  private val likedSongsSyncMutex = Mutex()
  private var processingJob: Job? = null

  private val _syncState = MutableStateFlow(SyncState())
  val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

  private var lastfmSendLikes = false

  companion object {
    private const val MAX_RETRIES = 3
    private const val INITIAL_RETRY_DELAY_MS = 1000L
    private const val DB_OPERATION_DELAY_MS = 50L
    private val LikedSongsSessionKey = stringPreferencesKey("liked_songs_sync_session")
    private val LikedSongsConfirmedIdsKey = stringSetPreferencesKey("liked_songs_confirmed_ids")
    private val LikedSongsSnapshotTimeKey = longPreferencesKey("liked_songs_snapshot_time")
    private val LikedSongsSnapshotEpochKey = longPreferencesKey("liked_songs_snapshot_epoch")
    private val LikedSongsWritesSessionKey = stringPreferencesKey("liked_songs_writes_session")
    private val LikedSongsWritesKey = stringSetPreferencesKey("liked_songs_acknowledged_writes")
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
      is SyncOperation.LikeSong -> executeLikeSong(operation.song, operation.session)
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
    shouldRetry: () -> Boolean = { true },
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
        if (attempt == maxRetries - 1 || !shouldRetry()) {
          return Result.failure(e)
        }
        delay(currentDelay)
        currentDelay *= 2
      }
    }
    return Result.failure(Exception("Max retries exceeded"))
  }

  private fun updateState(update: SyncState.() -> SyncState) {
    _syncState.update { it.update() }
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

  fun likeSong(s: SongEntity, session: YouTubeAccountSession) {
    syncScope.launch { syncChannel.send(SyncOperation.LikeSong(s, session)) }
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

  suspend fun syncLikedSongsSuspend() = executeSyncLikedSongs() == SyncStatus.Completed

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

        val likedSongsResult = executeSyncLikedSongs()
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

        if (likedSongsResult == SyncStatus.Completed) {
          context.dataStore.edit { settings ->
            settings[LastFullSyncKey] = LocalDateTime.now().toEpochSecond(ZoneOffset.UTC)
          }
        }

        updateState {
          copy(
            overallStatus = likedSongsResult,
            currentOperation = "",
          )
        }
        if (likedSongsResult == SyncStatus.Completed) Timber.d("Full sync completed successfully")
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

  private suspend fun executeLikeSong(s: SongEntity, session: YouTubeAccountSession) =
    withContext(Dispatchers.IO) {
      likedSongsSyncMutex.withLock {
        val preferences = context.dataStore.data.first()
        val cookie = preferences[InnerTubeCookieKey].orEmpty()
        val dataSyncId = preferences[DataSyncIdKey].accountDataSyncId()
        if ("SAPISID" !in parseCookieString(cookie) || !session.matches(cookie, dataSyncId)) {
          Timber.w("Skipping likeSong because its YouTube Music account is unavailable")
          return@withLock
        }

        withRetry(shouldRetry = { YouTube.isCurrentSession(session) }) {
            // Bulk edits can queue their writes before the enclosing Room transaction commits.
            var matches = false
            database.withTransaction {
              val current = song(s.id).first()?.song ?: return@withTransaction
              if (current.isLocal) return@withTransaction
              if (current.wasReimportedAfter(s)) {
                // A fetch ahead of this write may still contain the song the user unliked.
                updateLikedStatus(s.id, liked = false, likedDate = null)
                matches = true
              } else {
                matches = current.hasSameLikeEdit(s)
              }
            }
            if (!matches) return@withRetry false
            YouTube.likeVideo(s.id, s.liked, session).getOrThrow()
            true
          }
          .onFailure { e -> Timber.e(e, "Failed to like song on YouTube: ${s.id}") }
          .onSuccess { written ->
            if (written) {
              s.likeWriteKey()?.let { version ->
                database.acknowledgeLikedSong(
                  LikedSongAcknowledgement(likedSongsSessionHash(cookie, dataSyncId), s.id, version),
                )
              }
            }
          }
      }
    }

  private suspend fun importLegacyLikedSongAcknowledgements(
    preferences: Preferences,
    sessionHash: String,
    songs: Collection<SongEntity>,
  ) {
    if (preferences[LikedSongsWritesSessionKey] != sessionHash) return
    val versions = preferences[LikedSongsWritesKey].orEmpty()
    val acknowledgements =
      songs.mapNotNull { song ->
        if (song.likedEditTimeMs != null) return@mapNotNull null
        val date = song.likedDate?.wallTimeMillis() ?: return@mapNotNull null
        val oldVersion = "$date:${song.likedEditedAt?.wallTimeMillis()}:${song.id}"
        val version = song.likeWriteKey() ?: return@mapNotNull null
        if (oldVersion !in versions) return@mapNotNull null
        LikedSongAcknowledgement(sessionHash, song.id, version)
      }
    database.importLikedSongAcknowledgements(acknowledgements)
    context.dataStore.edit { settings ->
      settings.remove(LikedSongsWritesSessionKey)
      settings.remove(LikedSongsWritesKey)
    }
  }

  private suspend fun executeSyncLikedSongs(): SyncStatus =
    withContext(Dispatchers.IO) {
      likedSongsSyncMutex.withLock {
        updateState {
          copy(likedSongs = SyncStatus.Syncing, currentOperation = "Syncing liked songs")
        }

        try {
          val preferences = context.dataStore.data.first()
          val cookie = preferences[InnerTubeCookieKey].orEmpty()
          val savedDataSyncId = preferences[DataSyncIdKey]
          val dataSyncId = savedDataSyncId.accountDataSyncId()
          val account = YouTube.accountSession()
          fun sessionIsCurrent() = YouTube.isCurrentSession(account)

          check(
            "SAPISID" in parseCookieString(cookie) &&
              account.matches(cookie, dataSyncId) &&
              sessionIsCurrent(),
          ) {
            "YouTube Music account is not ready to sync"
          }
          fun checkSavedSession(settings: Preferences) {
            check(
              settings[InnerTubeCookieKey] == cookie &&
                settings[DataSyncIdKey] == savedDataSyncId &&
                sessionIsCurrent(),
            ) {
              "YouTube Music account changed during sync"
            }
          }
          val session = likedSongsSessionHash(cookie, dataSyncId)

          // Older full-sync timestamps cannot prove which likes YouTube has seen.
          val previousSnapshot =
            preferences[LikedSongsSnapshotTimeKey]
              ?.takeIf { preferences[LikedSongsSessionKey] == session }
              ?.let {
                LikedSongsSnapshot(
                  preferences[LikedSongsConfirmedIdsKey].orEmpty(),
                  preferences[LikedSongsSnapshotEpochKey],
                  it,
                )
              }
          val capturedAtMillis = System.currentTimeMillis()
          val capturedAtWallTime = LocalDateTime.now()
          val localLikes =
            database
              .likedSongsByNameAsc()
              .first()
              .filterNot { it.song.isLocal }
              .associateBy { it.id }
          importLegacyLikedSongAcknowledgements(preferences, session, localLikes.values.map { it.song })
          val acknowledgedWrites =
            database.likedSongAcknowledgements(session).associate { it.songId to it.likeVersion }
          val remoteSongs =
            withRetry(shouldRetry = ::sessionIsCurrent) {
                check(sessionIsCurrent()) { "YouTube Music account changed during sync" }
                YouTube.likedSongs(account).getOrThrow()
              }
              .getOrThrow()
          check(sessionIsCurrent()) { "YouTube Music account changed during sync" }

          val snapshot =
            LikedSongsSnapshot.capture(
              remoteSongs.map { it.id }.toSet(),
              capturedAtMillis,
              capturedAtWallTime,
              localLikes.isNotEmpty(),
            ) ?: error("YouTube Music returned an empty liked songs list. Local likes were kept.")

          var fullyReconciled = true
          for (localLike in localLikes.values) {
            if (localLike.id in snapshot.ids) continue
            check(sessionIsCurrent()) { "YouTube Music account changed during sync" }
            try {
              val localWriteKey = localLike.song.likeWriteKey()
              if (
                previousSnapshot?.confirms(localLike.song) == true ||
                  (localWriteKey != null && localWriteKey == acknowledgedWrites[localLike.id])
              ) {
                database.withTransaction {
                  val current = song(localLike.id).first()?.song
                  check(sessionIsCurrent()) { "YouTube Music account changed during sync" }
                  if (
                    current?.liked == true &&
                      !current.isLocal &&
                      current.hasSameLikeEdit(localLike.song)
                  ) {
                    updateLikedStatus(localLike.id, liked = false, likedDate = null)
                  }
                }
              } else {
                val acknowledged =
                  withRetry(shouldRetry = ::sessionIsCurrent) {
                      val current = database.song(localLike.id).first()?.song
                      check(sessionIsCurrent()) { "YouTube Music account changed during sync" }
                      if (
                        current?.liked == true &&
                          !current.isLocal &&
                          current.hasSameLikeEdit(localLike.song)
                      ) {
                        YouTube.likeVideo(localLike.id, true, account).getOrThrow()
                        localWriteKey
                      } else {
                        null
                      }
                    }
                    .getOrThrow()
                if (acknowledged != null) {
                  // Record successful writes even if a later song fails reconciliation.
                  database.acknowledgeLikedSong(
                    LikedSongAcknowledgement(session, localLike.id, acknowledged),
                  )
                }
              }
              delay(DB_OPERATION_DELAY_MS)
            } catch (e: CancellationException) {
              throw e
            } catch (e: Exception) {
              fullyReconciled = false
              Timber.e(e, "Failed to reconcile liked song: ${localLike.id}")
            }
          }

          remoteSongs.forEachIndexed { index, remoteSong ->
            check(sessionIsCurrent()) { "YouTube Music account changed during sync" }
            try {
              val timestamp = capturedAtWallTime.minusSeconds(index.toLong())
              val isVideo = remoteSong.isVideoSong
              database.withTransaction {
                val current = song(remoteSong.id).first()?.song
                check(sessionIsCurrent()) { "YouTube Music account changed during sync" }
                // Keep local like changes made while the remote snapshot was being fetched.
                if (current != null && !snapshot.canImport(current, remoteSong.id in localLikes)) {
                  return@withTransaction
                }
                if (current == null) {
                  insert(remoteSong.toMediaMetadata()) {
                    it.copy(liked = true, likedDate = timestamp, isVideo = isVideo)
                  }
                } else if (
                  !current.liked || current.likedDate == null || current.isVideo != isVideo
                ) {
                  val likedDate = current.likedDate?.takeIf { current.liked } ?: timestamp
                  update(current.copy(liked = true, likedDate = likedDate, isVideo = isVideo))
                }
              }
              delay(DB_OPERATION_DELAY_MS)
            } catch (e: CancellationException) {
              throw e
            } catch (e: Exception) {
              fullyReconciled = false
              Timber.e(e, "Failed to process liked song: ${remoteSong.id}")
            }
          }

          check(fullyReconciled) { "Some liked songs could not be synced" }
          context.dataStore.edit { settings ->
            checkSavedSession(settings)
            settings[LikedSongsSessionKey] = session
            settings[LikedSongsConfirmedIdsKey] = snapshot.ids
            settings[LikedSongsSnapshotTimeKey] = snapshot.capturedAtWallMillis
            settings[LikedSongsSnapshotEpochKey] = capturedAtMillis
          }
          database.pruneLikedSongAcknowledgements()
          updateState { copy(likedSongs = SyncStatus.Completed) }
          Timber.d("Synced ${remoteSongs.size} liked songs")
          SyncStatus.Completed
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Timber.w(e, "Error syncing liked songs")
          val error = SyncStatus.Error(e.message ?: "Unknown error")
          updateState { copy(likedSongs = error) }
          error
        }
      }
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

                localSongs
                  .filterNot { it.id in remoteIds }
                  .forEach { song ->
                    try {
                      database.inLibrary(song.id, null)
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
                        insert(song.toMediaMetadata()) { it.copy(inLibrary = LocalDateTime.now()) }
                      } else if (dbSong.song.inLibrary == null) {
                        inLibrary(song.id, LocalDateTime.now())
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

                val songsToRemove = localSongs.filterNot { it.id in remoteIds }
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

                localAlbums
                  .filterNot { it.id in remoteIds }
                  .forEach { album ->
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

                localAlbums
                  .filterNot { it.id in remoteIds }
                  .forEach { album ->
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

                localArtists
                  .filterNot { it.id in remoteIds }
                  .forEach { artist ->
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
                if (remotePlaylists.isNotEmpty()) {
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

                val remoteIds = songs.map { it.id }.toSet()
                val localSongs =
                  database.playlistSongs(playlistId).first().sortedBy { it.map.position }
                val localIds = localSongs.map { it.song.id }

                if (
                  remoteIds.containsAll(localIds) &&
                    localIds.toSet() == remoteIds &&
                    localIds == songs.map { it.id }
                ) {
                  Timber.d("syncPlaylist: Local and remote are in sync, no changes needed")
                  return@onSuccess
                }

                // Check if local has songs that remote doesn't have.
                // This means the user has added songs locally that haven't propagated to YouTube
                // yet.
                // In this case, do an additive-only sync: only add remote songs missing locally,
                // but DO NOT wipe songs that exist locally but not remotely.
                val localIdSet = localIds.toSet()
                val localOnlySongs = localIdSet - remoteIds
                if (localOnlySongs.isNotEmpty()) {
                  Timber.d(
                    "syncPlaylist: Local has ${localOnlySongs.size} song(s) not in remote (freshly added). " +
                      "Performing additive-only sync to preserve local songs.",
                  )
                  // Only insert remote songs that are missing from local
                  val missingSongsFromLocal = songs.filter { it.id !in localIdSet }
                  if (missingSongsFromLocal.isNotEmpty()) {
                    val nextPosition = localSongs.maxOfOrNull { it.map.position + 1 } ?: 0
                    database.withTransaction {
                      missingSongsFromLocal.forEachIndexed { idx, song ->
                        if (database.song(song.id).firstOrNull() == null) {
                          database.insert(song)
                        }
                        database.insert(
                          PlaylistSongMap(
                            songId = song.id,
                            playlistId = playlistId,
                            position = nextPosition + idx,
                            setVideoId = song.setVideoId,
                          ),
                        )
                      }
                    }
                  }
                  return@onSuccess
                }

                Timber.d(
                  "syncPlaylist: Updating local playlist (remote: ${remoteIds.size}, local: ${localIds.size})",
                )

                database.withTransaction {
                  database.clearPlaylist(playlistId)
                  songs.forEachIndexed { idx, song ->
                    if (database.song(song.id).firstOrNull() == null) {
                      database.insert(song)
                    }
                    database.insert(
                      PlaylistSongMap(
                        songId = song.id,
                        playlistId = playlistId,
                        position = idx,
                        setVideoId = song.setVideoId,
                      ),
                    )
                  }
                }
                Timber.d("syncPlaylist: Successfully synced playlist")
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
        likedSongsSyncMutex.withLock {
          database.withTransaction {
            clearLikedSongAcknowledgements()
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
            settings.remove(LikedSongsSessionKey)
            settings.remove(LikedSongsConfirmedIdsKey)
            settings.remove(LikedSongsSnapshotTimeKey)
            settings.remove(LikedSongsSnapshotEpochKey)
            settings.remove(LikedSongsWritesSessionKey)
            settings.remove(LikedSongsWritesKey)
            settings[LastFullSyncKey] = LocalDateTime.now().toEpochSecond(ZoneOffset.UTC)
          }
        }

        updateState { copy(overallStatus = SyncStatus.Completed, currentOperation = "") }
        Timber.d("clearAllSyncedContent: Cleanup completed successfully")
      } catch (e: CancellationException) {
        throw e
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
