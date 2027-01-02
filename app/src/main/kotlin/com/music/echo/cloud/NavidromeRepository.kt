package com.music.echo.cloud

import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.db.entities.ArtistEntity
import echo.music.iad1tya.db.entities.PlaylistEntity
import echo.music.iad1tya.db.entities.PlaylistSongMap
import echo.music.iad1tya.db.entities.SongArtistMap
import echo.music.iad1tya.db.entities.SongEntity
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import timber.log.Timber

@Singleton
class NavidromeRepository
@Inject
constructor(
  @ApplicationContext private val context: Context,
  private val database: MusicDatabase,
  val api: NavidromeApiService,
) {
  companion object {
    private const val TAG = "NavidromeRepo"
    private const val PREFS_NAME = "navidrome_prefs"
    private const val KEY_SERVER_URL = "server_url"
    private const val KEY_USERNAME = "username"
    private const val KEY_PASSWORD = "password"
    private const val KEY_AUTH_METHOD = "auth_method"
    private const val KEY_CONNECTED = "connected"
    private const val KEYSTORE_ALIAS = "echo_navidrome_password_key"
    private const val ENC_PREFIX = "enc:v1:"
  }

  private val prefs: SharedPreferences =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val _isLoggedInFlow = MutableStateFlow(false)
  val isLoggedInFlow: StateFlow<Boolean> = _isLoggedInFlow.asStateFlow()

  private val _serverUrlFlow = MutableStateFlow<String?>(null)
  val serverUrlFlow: StateFlow<String?> = _serverUrlFlow.asStateFlow()

  private val _usernameFlow = MutableStateFlow<String?>(null)
  val usernameFlow: StateFlow<String?> = _usernameFlow.asStateFlow()

  private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val credentialLock = Any()
  private val credentialGeneration = AtomicLong(0L)
  private val credentialsReady = CompletableDeferred<Unit>()
  @Volatile private var cachedCredentials: NavidromeCredentials? = null

  init {
    val connected = prefs.getBoolean(KEY_CONNECTED, false)
    val server = prefs.getString(KEY_SERVER_URL, null)
    val user = prefs.getString(KEY_USERNAME, null)
    _isLoggedInFlow.value = connected && !server.isNullOrBlank() && !user.isNullOrBlank()
    _serverUrlFlow.value = server
    _usernameFlow.value = user
    if (_isLoggedInFlow.value) {
      val generation = credentialGeneration.get()
      ioScope.launch {
        try {
          val restored = loadCredentialsFromStorage(generation)
          synchronized(credentialLock) {
            if (credentialGeneration.get() == generation && _isLoggedInFlow.value) {
              cachedCredentials = restored
            }
          }
        } finally {
          credentialsReady.complete(Unit)
        }
      }
    } else {
      credentialsReady.complete(Unit)
    }
  }

  private fun getOrCreateKey(): SecretKey {
    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
    if (existing != null) return existing
    val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    gen.init(
      KeyGenParameterSpec.Builder(
          KEYSTORE_ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build(),
    )
    return gen.generateKey()
  }

  private fun encryptPassword(plain: String): String {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
    val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
    val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
    val ctB64 = Base64.encodeToString(ct, Base64.NO_WRAP)
    return "$ENC_PREFIX$ivB64:$ctB64"
  }

  private fun decryptPassword(stored: String): String? {
    if (!stored.startsWith(ENC_PREFIX)) return stored
    val parts = stored.removePrefix(ENC_PREFIX).split(":", limit = 2)
    if (parts.size != 2) return null
    val iv = Base64.decode(parts[0], Base64.NO_WRAP)
    val ct = Base64.decode(parts[1], Base64.NO_WRAP)
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
    return String(cipher.doFinal(ct), StandardCharsets.UTF_8)
  }

  fun getCredentials(): NavidromeCredentials? = cachedCredentials

  private suspend fun awaitCredentials(): NavidromeCredentials? {
    credentialsReady.await()
    return cachedCredentials.takeIf { _isLoggedInFlow.value }
  }

  private fun credentialsForSynchronousAccess(): NavidromeCredentials? {
    cachedCredentials?.let { return it }
    // Never block the main thread while Android Keystore restoration is pending.
    if (Looper.myLooper() == Looper.getMainLooper()) return null
    return runBlocking(Dispatchers.IO) { awaitCredentials() }
  }

  private fun loadCredentialsFromStorage(generation: Long): NavidromeCredentials? {
    val server = prefs.getString(KEY_SERVER_URL, null) ?: return null
    val user = prefs.getString(KEY_USERNAME, null) ?: return null
    val storedPass = prefs.getString(KEY_PASSWORD, null) ?: return null
    val pass = runCatching { decryptPassword(storedPass) }.getOrNull() ?: return null
    if (!storedPass.startsWith(ENC_PREFIX)) {
      runCatching { encryptPassword(pass) }.getOrNull()?.let { encrypted ->
        synchronized(credentialLock) {
          val stillSameAccount =
            credentialGeneration.get() == generation &&
              prefs.getBoolean(KEY_CONNECTED, false) &&
              prefs.getString(KEY_SERVER_URL, null) == server &&
              prefs.getString(KEY_USERNAME, null) == user &&
              prefs.getString(KEY_PASSWORD, null) == storedPass
          if (stillSameAccount) {
            prefs.edit().putString(KEY_PASSWORD, encrypted).apply()
          }
        }
      }
    }
    val methodStr = prefs.getString(KEY_AUTH_METHOD, NavidromeAuthMethod.TOKEN.name)
    val method =
      try {
        NavidromeAuthMethod.valueOf(methodStr ?: NavidromeAuthMethod.TOKEN.name)
      } catch (e: Exception) {
        NavidromeAuthMethod.TOKEN
      }
    return NavidromeCredentials(
      serverUrl = server,
      username = user,
      password = pass,
      authMethod = method,
    )
  }

  suspend fun login(serverUrl: String, username: String, password: String): Result<Unit> =
    withContext(Dispatchers.IO) {
      val requestedGeneration = credentialGeneration.get()
      val initialCreds =
        NavidromeCredentials(
          serverUrl = serverUrl.trim().trimEnd('/'),
          username = username.trim(),
          password = password,
          authMethod = NavidromeAuthMethod.TOKEN,
        )
      val pingResult = api.ping(initialCreds)
      pingResult.fold(
        onSuccess = { verifiedCreds ->
          val storedPassword =
            runCatching { encryptPassword(verifiedCreds.password) }
              .getOrElse {
                Timber.e(it, "$TAG: Failed to encrypt password with AndroidKeyStore")
                return@fold Result.failure(it)
              }
          val published =
            synchronized(credentialLock) {
              if (credentialGeneration.get() != requestedGeneration) {
                false
              } else {
                credentialGeneration.incrementAndGet()
                prefs
                  .edit()
                  .putString(KEY_SERVER_URL, verifiedCreds.serverUrl)
                  .putString(KEY_USERNAME, verifiedCreds.username)
                  .putString(KEY_PASSWORD, storedPassword)
                  .putString(KEY_AUTH_METHOD, verifiedCreds.authMethod.name)
                  .putBoolean(KEY_CONNECTED, true)
                  .apply()

                cachedCredentials = verifiedCreds
                _isLoggedInFlow.value = true
                _serverUrlFlow.value = verifiedCreds.serverUrl
                _usernameFlow.value = verifiedCreds.username
                credentialsReady.complete(Unit)
                true
              }
            }
          if (!published) {
            Result.failure(IllegalStateException("Login was superseded by an account change"))
          } else {
            Timber.d(
              "$TAG: Connected to Subsonic server: ${verifiedCreds.serverUrl} as ${verifiedCreds.username}",
            )
            Result.success(Unit)
          }
        },
        onFailure = {
          Timber.e(it, "$TAG: Connection failed to $serverUrl")
          Result.failure(it)
        },
      )
    }

  fun logout() {
    synchronized(credentialLock) {
      credentialGeneration.incrementAndGet()
      cachedCredentials = null
      prefs.edit().clear().apply()
      _isLoggedInFlow.value = false
      _serverUrlFlow.value = null
      _usernameFlow.value = null
      credentialsReady.complete(Unit)
    }
    Timber.d("$TAG: Logged out from Subsonic")
  }

  suspend fun ping(): Result<String> =
    withContext(Dispatchers.IO) {
      val creds = awaitCredentials() ?: return@withContext Result.failure(Exception("Not logged in"))
      api.ping(creds).map { "Subsonic Server Online (${it.serverUrl})" }
    }

  suspend fun getPlaylists(): Result<List<NavidromePlaylist>> =
    withContext(Dispatchers.IO) {
      val creds = awaitCredentials() ?: return@withContext Result.failure(Exception("Not logged in"))
      api.getPlaylists(creds)
    }

  suspend fun getPlaylistSongs(playlistId: String): Result<List<NavidromeSong>> =
    withContext(Dispatchers.IO) {
      val creds = awaitCredentials() ?: return@withContext Result.failure(Exception("Not logged in"))
      api.getPlaylistSongs(creds, playlistId)
    }

  suspend fun getRandomSongs(size: Int = 50): Result<List<NavidromeSong>> =
    withContext(Dispatchers.IO) {
      val creds = awaitCredentials() ?: return@withContext Result.failure(Exception("Not logged in"))
      api.getRandomSongs(creds, size)
    }

  fun getStreamUrl(songId: String): String? {
    val creds = credentialsForSynchronousAccess() ?: return null
    return api.getStreamUrl(creds, songId)
  }

  fun getCoverArtUrl(coverArtId: String): String? {
    val creds = credentialsForSynchronousAccess() ?: return null
    return api.getCoverArtUrl(creds, coverArtId)
  }

  suspend fun awaitCoverArtUrl(coverArtId: String): String? =
    withContext(Dispatchers.IO) {
      val creds = awaitCredentials() ?: return@withContext null
      api.getCoverArtUrl(creds, coverArtId)
    }

  suspend fun syncPlaylistsAndSongs(): Result<Int> =
    withContext(Dispatchers.IO) {
      val creds = awaitCredentials() ?: return@withContext Result.failure(Exception("Not logged in"))
      try {
        var syncedSongsCount = 0
        val playlistsResult = api.getPlaylists(creds)
        val playlists = playlistsResult.getOrNull() ?: emptyList()

        for (pl in playlists) {
          val playlistId = "navidrome_pl_${pl.id}"
          database.query {
            val plEntity =
              PlaylistEntity(
                id = playlistId,
                name = "[Subsonic] ${pl.name}",
                thumbnailUrl = pl.coverArt?.let { api.getCoverArtUrl(creds, it) },
                bookmarkedAt = LocalDateTime.now(),
                createdAt = LocalDateTime.now(),
                lastUpdateTime = LocalDateTime.now(),
                isEditable = false,
              )
            insert(plEntity)
            update(plEntity)
          }

          val songsResult = api.getPlaylistSongs(creds, pl.id)
          val songs = songsResult.getOrNull() ?: emptyList()

          songs.forEachIndexed { index, song ->
            val mediaId = "navidrome_${song.id}"
            val coverUrl = song.coverArt?.let { api.getCoverArtUrl(creds, it) }

            database.query {
              insert(
                SongEntity(
                  id = mediaId,
                  title = song.title,
                  duration = song.duration.toInt(),
                  thumbnailUrl = coverUrl,
                  albumName = song.album,
                  year = song.year,
                  inLibrary = LocalDateTime.now(),
                ),
              )

              val artistId = "navidrome_artist_${song.artist.hashCode()}"
              insert(
                ArtistEntity(
                  id = artistId,
                  name = song.artist,
                ),
              )

              insert(
                SongArtistMap(
                  songId = mediaId,
                  artistId = artistId,
                  position = 0,
                ),
              )

              insert(
                PlaylistSongMap(
                  playlistId = playlistId,
                  songId = mediaId,
                  position = index,
                ),
              )
            }
            syncedSongsCount++
          }
        }

        // Also fetch a batch of library songs if no playlists existed
        if (playlists.isEmpty()) {
          val randomResult = api.getRandomSongs(creds, 50)
          val randomSongs = randomResult.getOrNull() ?: emptyList()
          val playlistId = "navidrome_pl_library"
          database.query {
            val plEntity =
              PlaylistEntity(
                id = playlistId,
                name = "[Subsonic] Library",
                bookmarkedAt = LocalDateTime.now(),
                createdAt = LocalDateTime.now(),
                lastUpdateTime = LocalDateTime.now(),
                isEditable = false,
              )
            insert(plEntity)
            update(plEntity)
          }
          randomSongs.forEachIndexed { index, song ->
            val mediaId = "navidrome_${song.id}"
            val coverUrl = song.coverArt?.let { api.getCoverArtUrl(creds, it) }
            database.query {
              insert(
                SongEntity(
                  id = mediaId,
                  title = song.title,
                  duration = song.duration.toInt(),
                  thumbnailUrl = coverUrl,
                  albumName = song.album,
                  year = song.year,
                  inLibrary = LocalDateTime.now(),
                ),
              )
              val artistId = "navidrome_artist_${song.artist.hashCode()}"
              insert(ArtistEntity(id = artistId, name = song.artist))
              insert(SongArtistMap(songId = mediaId, artistId = artistId, position = 0))
              insert(PlaylistSongMap(playlistId = playlistId, songId = mediaId, position = index))
            }
            syncedSongsCount++
          }
        }

        Result.success(syncedSongsCount)
      } catch (e: Exception) {
        Timber.e(e, "$TAG: Failed to sync Subsonic playlists")
        Result.failure(e)
      }
    }
}
