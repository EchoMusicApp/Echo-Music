package echo.music.iad1tya.playback

import android.content.Context
import android.net.ConnectivityManager
import androidx.core.content.getSystemService
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.scheduler.Requirements
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.music.innertube.YouTube
import com.music.innertube.models.IpVersion
import dagger.hilt.android.qualifiers.ApplicationContext
import echo.music.iad1tya.constants.AudioQuality
import echo.music.iad1tya.constants.DownloadOnWifiOnlyKey
import echo.music.iad1tya.constants.DownloadQuality
import echo.music.iad1tya.constants.DownloadQualityKey
import echo.music.iad1tya.constants.DownloadWithMetadataKey
import echo.music.iad1tya.constants.IpVersionKey
import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.db.entities.FormatEntity
import echo.music.iad1tya.db.entities.LyricsEntity
import echo.music.iad1tya.db.entities.SongEntity
import echo.music.iad1tya.di.DownloadCache
import echo.music.iad1tya.di.PlayerCache
import echo.music.iad1tya.lyrics.LyricsProviderRegistry
import echo.music.iad1tya.lyrics.LyricsUtils
import echo.music.iad1tya.ui.utils.resize
import echo.music.iad1tya.utils.YTPlayerUtils
import echo.music.iad1tya.utils.dataStore
import echo.music.iad1tya.utils.enumPreference
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient

@Singleton
class DownloadUtil
@Inject
constructor(
  @ApplicationContext context: Context,
  val database: MusicDatabase,
  val databaseProvider: DatabaseProvider,
  @DownloadCache val downloadCache: SimpleCache,
  @PlayerCache val playerCache: SimpleCache,
) {
  private val connectivityManager = context.getSystemService<ConnectivityManager>()!!
  private val downloadQuality by
    enumPreference(
      context,
      DownloadQualityKey,
      DownloadQuality.YOUTUBE,
    )
  private val ipVersion by enumPreference(context, IpVersionKey, IpVersion.AUTO)
  private val songUrlCache = ConcurrentHashMap<String, ResolvedStream>()
  private val resolvedContentLengths = ConcurrentHashMap<String, Long>()

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  val downloads = MutableStateFlow<Map<String, Download>>(emptyMap())

  private val upstreamDataSourceFactory: androidx.media3.datasource.DataSource.Factory =
    // Same ranged fetch as playback: googlevideo only reliably serves ~1 MB per range
    // (512 KB for some clients, see PlayerClient.rangeBytesFor), and larger ranges get
    // refused. It also reports refusals to InnerTubeX so the next resolve picks a
    // different client.
    com.music.echo.playback.ChunkedDataSource.Factory(
      OkHttpDataSource.Factory(
        OkHttpClient.Builder()
          .dns(
            object : Dns {
              override fun lookup(hostname: String): List<InetAddress> {
                val addresses = Dns.SYSTEM.lookup(hostname)
                return when (this@DownloadUtil.ipVersion) {
                  IpVersion.IPV4 ->
                    addresses.filter { it is Inet4Address }.ifEmpty { addresses }
                  IpVersion.IPV6 ->
                    addresses.filter { it is Inet6Address }.ifEmpty { addresses }
                  IpVersion.AUTO -> addresses
                }
              }
            },
          )
          .proxy(YouTube.proxy)
          .proxyAuthenticator { _, response ->
            YouTube.proxyAuth?.let { auth ->
              response.request.newBuilder().header("Proxy-Authorization", auth).build()
            } ?: response.request
          }
          .build(),
      ),
      1024L * 1024L,
    )

  private val playerCacheDataSourceFactory: androidx.media3.datasource.DataSource.Factory =
    // Read already-streamed bytes from playerCache only when they came from YouTube at the
    // same content length; mixing addon/320kbps or mismatched-quality bytes corrupts the file.
    CacheDataSource.Factory()
      .setCache(playerCache)
      .setUpstreamDataSourceFactory(upstreamDataSourceFactory)
      .setCacheWriteDataSinkFactory(null)
      .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

  private val guardedBaseDataSourceFactory: androidx.media3.datasource.DataSource.Factory =
    androidx.media3.datasource.DataSource.Factory {
      object : androidx.media3.datasource.DataSource {
        private var active: androidx.media3.datasource.DataSource? = null
        private var activeMediaId: String? = null
        private var activeExpectedLength: Long = -1L
        private var usingPlayerCache: Boolean = false
        private val transferListeners =
          mutableListOf<androidx.media3.datasource.TransferListener>()

        override fun addTransferListener(
          transferListener: androidx.media3.datasource.TransferListener,
        ) {
          transferListeners += transferListener
          active?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
          val mediaId = dataSpec.key
          val expectedLength = mediaId?.let { resolvedContentLengths[it] } ?: -1L
          val usePlayerCache =
            mediaId != null &&
              !mediaId.endsWith("_canvas") &&
              canReusePlayerCache(playerCache, mediaId, expectedLength)
          val source =
            if (usePlayerCache) playerCacheDataSourceFactory.createDataSource()
            else upstreamDataSourceFactory.createDataSource()
          transferListeners.forEach { source.addTransferListener(it) }
          active = source
          activeMediaId = mediaId
          activeExpectedLength = expectedLength
          usingPlayerCache = usePlayerCache
          return source.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
          if (usingPlayerCache) {
            val id = activeMediaId
            if (id == null || !canReusePlayerCache(playerCache, id, activeExpectedLength)) {
              throw java.io.IOException("playerCache invalidated mid-download; retrying from upstream")
            }
          }
          return active?.read(buffer, offset, length)
            ?: androidx.media3.common.C.RESULT_END_OF_INPUT
        }

        override fun getUri(): android.net.Uri? = active?.uri

        override fun getResponseHeaders(): Map<String, List<String>> =
          active?.responseHeaders ?: emptyMap()

        override fun close() {
          try {
            active?.close()
          } finally {
            active = null
            activeMediaId = null
            activeExpectedLength = -1L
            usingPlayerCache = false
          }
        }
      }
    }

  private val resolvingDataSourceFactory: androidx.media3.datasource.DataSource.Factory =
    ResolvingDataSource.Factory(guardedBaseDataSourceFactory) { dataSpec ->
      // If this is a Canvas request (e.g., Apple Music or Tidal), bypass YouTube resolution!
      if (
        dataSpec.uri.toString().contains("apple.com") ||
          dataSpec.uri.toString().contains("music.apple") ||
          dataSpec.uri.toString().contains(".m3u8") ||
          dataSpec.uri.toString().contains(".mp4") ||
          dataSpec.key?.endsWith("_canvas") == true
      ) {
        return@Factory dataSpec
      }

      val mediaId = dataSpec.key ?: error("No media id")

      songUrlCache["${mediaId}_${downloadQuality.name}"]
        ?.takeIf { it.expiresAtMs > System.currentTimeMillis() }
        ?.let {
          return@Factory it.resolve(dataSpec)
        }

      val playbackData =
        runBlocking(Dispatchers.IO) {
            YTPlayerUtils.playerResponseForPlayback(
              videoId = mediaId,
              audioQuality = AudioQuality.AUTO,
              connectivityManager = connectivityManager,
            )
          }
          .getOrThrow()
      val format = playbackData.format
      val resolvedLen = format.contentLength?.takeIf { it > 0L }
      if (resolvedLen != null) {
        resolvedContentLengths[mediaId] = resolvedLen
      } else {
        resolvedContentLengths.remove(mediaId)
      }

      database.query {
        upsert(
          FormatEntity(
            id = mediaId,
            itag = format.itag,
            mimeType = format.mimeType.split(";")[0],
            codecs =
              format.mimeType.split("codecs=").getOrNull(1)?.removeSurrounding("\"") ?: "opus",
            bitrate = format.bitrate,
            sampleRate = format.audioSampleRate,
            contentLength = format.contentLength ?: 0L,
            loudnessDb = playbackData.audioConfig?.loudnessDb,
            perceptualLoudnessDb = playbackData.audioConfig?.perceptualLoudnessDb,
            playbackUrl = playbackData.playbackTracking?.videostatsPlaybackUrl?.baseUrl,
          ),
        )

        val now = LocalDateTime.now()
        val existingSongInfo = getSongByIdBlocking(mediaId)
        val existing = existingSongInfo?.song

        val downloadMetadata = runBlocking {
          context.dataStore.data.first()[DownloadWithMetadataKey] ?: true
        }
        if (downloadMetadata) {
          scope.launch(Dispatchers.IO) {
            try {
              val title = existingSongInfo?.title ?: playbackData.videoDetails?.title ?: ""
              val artist =
                existingSongInfo?.artists?.joinToString { it.name }
                  ?: playbackData.videoDetails?.author
                  ?: ""
              val albumName = existingSongInfo?.album?.title ?: title
              val duration = playbackData.videoDetails?.lengthSeconds?.toIntOrNull() ?: 0

              // 2. Fetch Lyrics
              val providers =
                LyricsProviderRegistry.getDefaultProviderOrder().mapNotNull {
                  LyricsProviderRegistry.getProviderByName(it)
                }
              var foundLyrics: String? = null
              var foundProvider: String? = null

              for (provider in providers) {
                if (!provider.isEnabled(context)) continue
                val res = provider.getLyrics(mediaId, title, artist, duration, null).getOrNull()
                if (res != null && res != LyricsEntity.LYRICS_NOT_FOUND && res.isNotBlank()) {
                  foundLyrics = res
                  foundProvider = provider.name
                  if (LyricsUtils.hasSyncedLyrics(res)) {
                    break // Synced lyrics, stop searching
                  }
                }
              }
              if (foundLyrics != null && foundProvider != null) {
                database.query {
                  upsert(LyricsEntity(id = mediaId, lyrics = foundLyrics, provider = foundProvider))
                }
              }
            } catch (e: Exception) {
              e.printStackTrace()
            }
          }
        }

        val updatedSong =
          if (existing != null) {
            existing.copy(
              thumbnailUrl =
                existing.thumbnailUrl
                  ?: playbackData.videoDetails
                    ?.thumbnail
                    ?.thumbnails
                    ?.lastOrNull()
                    ?.url
                    ?.resize(1200, 1200),
            )
          } else {
            SongEntity(
              id = mediaId,
              title = playbackData.videoDetails?.title ?: "Unknown",
              duration = playbackData.videoDetails?.lengthSeconds?.toIntOrNull() ?: 0,
              thumbnailUrl =
                playbackData.videoDetails
                  ?.thumbnail
                  ?.thumbnails
                  ?.lastOrNull()
                  ?.url
                  ?.resize(1200, 1200),
              dateDownload = null,
              isDownloaded = false,
            )
          }

        upsert(updatedSong)

        updatedSong.thumbnailUrl?.let { url ->
          val request =
            ImageRequest.Builder(context)
              .data(url)
              .memoryCachePolicy(CachePolicy.ENABLED)
              .diskCachePolicy(CachePolicy.ENABLED)
              .build()
          SingletonImageLoader.get(context).enqueue(request)
        }
      }

      val stream = ResolvedStream.from(playbackData)
      songUrlCache["${mediaId}_${downloadQuality.name}"] = stream
      stream.resolve(dataSpec)
    }

  /**
   * Download source that forgets a stream URL googlevideo refused. DownloadManager retries a failed
   * download several times; without this every retry reused the same refused URL from
   * [songUrlCache] until it expired, so the download always ended in STATE_FAILED. Dropping it
   * makes the retry resolve a fresh URL (InnerTubeX has already been told to avoid the client).
   */
  private val dataSourceFactory: androidx.media3.datasource.DataSource.Factory =
    androidx.media3.datasource.DataSource.Factory {
      val upstream = resolvingDataSourceFactory.createDataSource()
      object : androidx.media3.datasource.DataSource by upstream {
        private var mediaId: String? = null

        override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
          mediaId = dataSpec.key
          return evictOnRefusal { upstream.open(dataSpec) }
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
          evictOnRefusal { upstream.read(buffer, offset, length) }

        private inline fun <T> evictOnRefusal(block: () -> T): T =
          try {
            block()
          } catch (e: java.io.IOException) {
            if (isRefusal(e)) {
              mediaId?.let { id -> songUrlCache.keys.removeIf { it.startsWith("${id}_") } }
            } else if (isTruncation(e)) {
              // The URL kept serving empty ranges; don't hand it to the retry again.
              mediaId?.let { id -> songUrlCache.keys.removeIf { it.startsWith("${id}_") } }
            }
            throw e
          }
      }
    }

  private fun isTruncation(error: Throwable): Boolean {
    var current: Throwable? = error
    val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Throwable, Boolean>())
    while (current != null && seen.add(current)) {
      if (current is com.music.echo.playback.ChunkedDataSource.StreamTruncatedException) return true
      current = current.cause
    }
    return false
  }

  private fun isRefusal(error: Throwable): Boolean {
    var current: Throwable? = error
    val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Throwable, Boolean>())
    while (current != null && seen.add(current)) {
      if (current is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
        return true
      }
      current = current.cause
    }
    return false
  }

  val downloadNotificationHelper =
    DownloadNotificationHelper(context, ExoDownloadService.CHANNEL_ID)

  @OptIn(DelicateCoroutinesApi::class)
  val downloadManager: DownloadManager =
    DownloadManager(
        context,
        databaseProvider,
        downloadCache,
        dataSourceFactory,
        Executors.newFixedThreadPool(3),
      )
      .apply {
        maxParallelDownloads = 3
        addListener(
          object : DownloadManager.Listener {
            override fun onDownloadChanged(
              downloadManager: DownloadManager,
              download: Download,
              finalException: Exception?,
            ) {
              downloads.update { map ->
                map.toMutableMap().apply { set(download.request.id, download) }
              }

              scope.launch {
                when (download.state) {
                  Download.STATE_COMPLETED -> {
                    val timestamp = if (download.updateTimeMs > 0) download.updateTimeMs else System.currentTimeMillis()
                    val downloadDate = LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneOffset.UTC)
                    val title = decodeDownloadTitle(download.request.data)
                    database.withTransaction {
                      val rowId =
                        insert(
                          SongEntity(
                            id = download.request.id,
                            title = title,
                            dateDownload = downloadDate,
                            isDownloaded = true,
                          ),
                        )
                      if (rowId == -1L) {
                        updateDownloadedInfo(download.request.id, true, downloadDate)
                      }
                    }
                  }
                  Download.STATE_FAILED,
                  Download.STATE_REMOVING -> {
                    database.updateDownloadedInfo(download.request.id, false, null)
                  }
                  else -> {}
                }
              }
            }

            override fun onDownloadRemoved(
              downloadManager: DownloadManager,
              download: Download,
            ) {
              downloads.update { map ->
                map.toMutableMap().apply { remove(download.request.id) }
              }
              scope.launch {
                database.updateDownloadedInfo(download.request.id, false, null)
              }
            }
          },
        )
      }

  init {
    val result = mutableMapOf<String, Download>()
    downloadManager.downloadIndex.getDownloads().use { cursor ->
      while (cursor.moveToNext()) {
        result[cursor.download.request.id] = cursor.download
      }
    }
    downloads.value = result

    scope.launch(Dispatchers.IO) {
      result.values.forEach { download ->
        if (download.state == Download.STATE_COMPLETED) {
          val timestamp = if (download.updateTimeMs > 0) download.updateTimeMs else System.currentTimeMillis()
          val downloadDate = LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneOffset.UTC)
          val title = decodeDownloadTitle(download.request.data)
          database.withTransaction {
            val rowId =
              insert(
                SongEntity(
                  id = download.request.id,
                  title = title,
                  dateDownload = downloadDate,
                  isDownloaded = true,
                ),
              )
            if (rowId == -1L) {
              updateDownloadedInfo(download.request.id, true, downloadDate)
            }
          }
        }
      }
    }

    // Wi-Fi-only downloads: DownloadManager pauses queued downloads whenever the
    // active requirements aren't met, so flipping this pref mid-download stops it
    // on mobile data without losing progress.
    scope.launch {
      context.dataStore.data
        .map { it[DownloadOnWifiOnlyKey] ?: false }
        .distinctUntilChanged()
        .collectLatest { wifiOnly ->
          downloadManager.requirements =
            Requirements(if (wifiOnly) Requirements.NETWORK_UNMETERED else Requirements.NETWORK)
        }
    }
  }

  fun getDownload(songId: String): Flow<Download?> = downloads.map { it[songId] }

  fun release() {
    scope.cancel()
  }

  companion object {
    /** Prefix stored in DownloadRequest.data to distinguish auto-downloads from manual ones. */
    const val AUTO_DOWNLOAD_DATA_PREFIX = "echomusic:auto-download:"

    /**
     * Returns true only when [playerCache] holds a YouTube stream for [mediaId] whose recorded
     * content length matches [expectedContentLength] (when known). Prevents splicing addon/320kbps
     * or mismatched-quality cache spans into a YouTube download.
     */
    internal fun canReusePlayerCache(
      playerCache: androidx.media3.datasource.cache.Cache,
      mediaId: String,
      expectedContentLength: Long,
    ): Boolean {
      if (expectedContentLength <= 0L) return false
      val metadata = playerCache.getContentMetadata(mediaId)
      val source = metadata.get(MusicService.CACHE_SOURCE_KEY, null as String?)
      if (source != MusicService.CACHE_SOURCE_YOUTUBE) return false
      val cachedLength =
        androidx.media3.datasource.cache.ContentMetadata.getContentLength(metadata)
      return cachedLength > 0L && cachedLength == expectedContentLength
    }

    fun autoDownloadData(title: String): ByteArray =
      (AUTO_DOWNLOAD_DATA_PREFIX + title).toByteArray(Charsets.UTF_8)

    fun isAutomaticDownload(download: Download): Boolean =
      androidx.media3.common.util.Util.fromUtf8Bytes(download.request.data)
        .startsWith(AUTO_DOWNLOAD_DATA_PREFIX)

    /**
     * Count queued, paused, downloading, completed and removing auto-downloads, excluding failed
     * ones. A removing entry keeps its slot until DownloadManager reports the removal finished
     * (onDownloadRemoved drops it from the map), so the cap can't be exceeded in the meantime.
     */
    fun automaticDownloadCount(downloads: Map<String, Download>): Int =
      downloads.values.count { isAutomaticDownload(it) && it.state != Download.STATE_FAILED }

    fun decodeDownloadTitle(data: ByteArray): String =
      androidx.media3.common.util.Util.fromUtf8Bytes(data)
        .removePrefix(AUTO_DOWNLOAD_DATA_PREFIX)
        .takeIf { it.isNotBlank() } ?: "Unknown"

    /**
     * Computes the aggregated download state for a collection of song IDs.
     * - [Download.STATE_COMPLETED] if all songs are completed.
     * - [Download.STATE_DOWNLOADING] if at least one song is currently queued or downloading.
     * - [Download.STATE_STOPPED] otherwise (idle, stopped, or empty).
     */
    fun computeDownloadState(
      songIds: Collection<String>?,
      downloads: Map<String, Download>,
    ): Int {
      if (songIds.isNullOrEmpty()) return Download.STATE_STOPPED
      return if (songIds.all { downloads[it]?.state == Download.STATE_COMPLETED }) {
        Download.STATE_COMPLETED
      } else if (
        songIds.any {
          downloads[it]?.state == Download.STATE_QUEUED ||
            downloads[it]?.state == Download.STATE_DOWNLOADING
        }
      ) {
        Download.STATE_DOWNLOADING
      } else {
        Download.STATE_STOPPED
      }
    }

    /** Returns true if the song is currently completed, queued, or downloading. */
    fun hasDownload(songId: String, downloads: Map<String, Download>): Boolean {
      val state = downloads[songId]?.state
      return state == Download.STATE_COMPLETED ||
        state == Download.STATE_QUEUED ||
        state == Download.STATE_DOWNLOADING
    }
  }
}
