package echo.music.iad1tya.lansync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import androidx.media3.common.Player
import com.music.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE
import echo.music.iad1tya.constants.SpotifyAccessTokenKey
import echo.music.iad1tya.constants.SpotifySpDcKey
import echo.music.iad1tya.constants.SpotifySpKeyKey
import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.db.entities.PlaylistEntity
import echo.music.iad1tya.db.entities.PlaylistSongMap
import echo.music.iad1tya.db.entities.SongEntity
import echo.music.iad1tya.extensions.metadata
import echo.music.iad1tya.extensions.toMediaItem
import echo.music.iad1tya.models.MediaMetadata
import echo.music.iad1tya.playback.PlayerConnection
import echo.music.iad1tya.playback.queues.ListQueue
import echo.music.iad1tya.spotify.Spotify
import echo.music.iad1tya.spotify.SpotifyAuth
import echo.music.iad1tya.utils.PodcastProgress
import echo.music.iad1tya.utils.dataStore
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.BindException
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.time.LocalDateTime
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class LanPeer(
  val id: String,
  val name: String,
  val platform: String,
  val host: String,
  val port: Int,
  val lastSeenMs: Long = System.currentTimeMillis(),
)

data class LanTrackDto(
  val videoId: String,
  val title: String,
  val artist: String,
  val album: String? = null,
  val durationSec: Int = 0,
  val thumbnail: String? = null,
  val isPodcast: Boolean = false,
)

data class LanEpisodeDto(
  val videoId: String,
  val positionMs: Long,
  val durationMs: Long = 0L,
  val finished: Boolean = false,
  val updatedAt: Long = 0L,
  val title: String? = null,
  val show: String? = null,
  val thumbnail: String? = null,
)

data class LanPeerState(
  val deviceId: String,
  val deviceName: String,
  val platform: String,
  val playing: Boolean,
  val volume: Float,
  val positionMs: Long,
  val durationMs: Long,
  val current: LanTrackDto?,
  val queue: List<LanTrackDto>,
  val index: Int,
  val source: String? = null,
  val shuffle: Boolean = false,
  val repeat: String = "off",
  val episodes: List<LanEpisodeDto> = emptyList(),
)

/** Uses mDNS for address discovery and mutual TLS for all Echo Connect requests. */
class LanSyncManager private constructor(private val appContext: Context) {

  companion object {
    private const val TAG = "LanSyncManager"
    private const val SERVICE_TYPE = "_echoconnect._tcp."
    private const val ANDROID_PORT = 45870
    private const val DESKTOP_PORT = 45871
    private const val LOOPBACK = "127.0.0.1"
    private const val USB_PROBE_INTERVAL_MS = 5_000L
    private const val SYNC_INTERVAL_MS = 300_000L
    private const val MAX_MESSAGE_BYTES = 4 * 1024 * 1024
    private const val LIBRARY_SYNC_TIMEOUT_MS = 120_000L
    private const val LIBRARY_SYNC_REQUEST_TIMEOUT_SECONDS = 45L
    private const val MAX_HEADER_LINE = 8 * 1024
    private const val PAIRING_SAVED = "Peer card saved. Complete pairing on the other device."
    private const val PEER_UNREACHABLE = "Could not reach the paired device"
    private const val PREFS_NAME = "lan_sync_prefs"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_PAIRED_PEER_CARD = "paired_peer_card"
    private const val KEY_PAIRED_PEER_NAME = "paired_peer_name_v2"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    @Volatile private var instance: LanSyncManager? = null

    fun getInstance(context: Context): LanSyncManager =
      instance
        ?: synchronized(this) {
          instance ?: LanSyncManager(context.applicationContext).also { instance = it }
        }
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val tls by lazy { EchoConnectTls { pairing?.fingerprint?.takeIf { running } } }

  val deviceId: String by lazy {
    prefs.getString(KEY_DEVICE_ID, null)
      ?: UUID.randomUUID().toString().replace("-", "").take(12).also { id ->
        prefs.edit { putString(KEY_DEVICE_ID, id) }
      }
  }

  val deviceName: String
    get() = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android Device"

  @Volatile private var playerConnection: PlayerConnection? = null
  @Volatile private var database: MusicDatabase? = null

  data class SyncDetails(
    val lastSyncAtMs: Long = 0L,
    val localPlaylistsStatus: String = "Not synced yet",
    val spotifyPlaylistsStatus: String = "Not synced yet",
    val episodesStatus: String = "Not synced yet",
  )

  private val prefs by lazy { appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
  @Volatile
  private var pairing =
    prefs.getString(KEY_PAIRED_PEER_CARD, null)?.let { EchoConnectPairingCard.parse(it) }

  private val _pairedPeerId = MutableStateFlow(pairing?.deviceId)
  val pairedPeerId: StateFlow<String?> = _pairedPeerId.asStateFlow()

  private val _pairedPeerName =
    MutableStateFlow(
      pairing?.let { prefs.getString(KEY_PAIRED_PEER_NAME, null) },
    )
  val pairedPeerName: StateFlow<String?> = _pairedPeerName.asStateFlow()

  private val _syncBusy = MutableStateFlow(false)
  val syncBusy: StateFlow<Boolean> = _syncBusy.asStateFlow()

  private val _syncDetails = MutableStateFlow(SyncDetails())
  val syncDetails: StateFlow<SyncDetails> = _syncDetails.asStateFlow()

  private val _syncLogs = MutableStateFlow<List<String>>(emptyList())
  val syncLogs: StateFlow<List<String>> = _syncLogs.asStateFlow()

  private val _peers = MutableStateFlow<List<LanPeer>>(emptyList())
  val peers: StateFlow<List<LanPeer>> = _peers.asStateFlow()

  private val _remoteStates = MutableStateFlow<Map<String, LanPeerState>>(emptyMap())
  val remoteStates: StateFlow<Map<String, LanPeerState>> = _remoteStates.asStateFlow()

  private val _statusMessage = MutableStateFlow<String?>(null)
  val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

  private val _activeRemotePeer = MutableStateFlow<LanPeer?>(null)
  val activeRemotePeer: StateFlow<LanPeer?> = _activeRemotePeer.asStateFlow()

  val isRemoteControlling: StateFlow<Boolean> =
    _activeRemotePeer.map { it != null }.stateIn(scope, SharingStarted.Eagerly, false)

  private val _remotePlaying = MutableStateFlow(false)
  val remotePlaying: StateFlow<Boolean> = _remotePlaying.asStateFlow()

  private val _remotePositionMs = MutableStateFlow(0L)
  val remotePositionMs: StateFlow<Long> = _remotePositionMs.asStateFlow()

  private val _remoteDurationMs = MutableStateFlow(0L)
  val remoteDurationMs: StateFlow<Long> = _remoteDurationMs.asStateFlow()

  private val _remoteMediaMetadata = MutableStateFlow<MediaMetadata?>(null)
  val remoteMediaMetadata: StateFlow<MediaMetadata?> = _remoteMediaMetadata.asStateFlow()

  private val _remoteShuffle = MutableStateFlow(false)
  val remoteShuffle: StateFlow<Boolean> = _remoteShuffle.asStateFlow()

  private val _remoteRepeat = MutableStateFlow("off")
  val remoteRepeat: StateFlow<String> = _remoteRepeat.asStateFlow()

  private var observerJob: Job? = null
  private var failedPeerRefreshes = 0
  private var remotePollJob: Job? = null
  @Volatile private var handoffJob: Job? = null
  private var handoffDelivery: PeerRequestDelivery? = null
  @Volatile private var lastObservedTrackId: String? = null
  @Volatile private var suppressAutoMirrorUntilMs: Long = 0L
  @Volatile private var lastRemoteSeekMs: Long = 0L

  private val peerMap = ConcurrentHashMap<String, LanPeer>()
  @Volatile private var usbPeer: LanPeer? = null
  private var nsdManager: NsdManager? = null
  private var multicastLock: WifiManager.MulticastLock? = null
  @Volatile private var serverSocket: SSLServerSocket? = null
  private val sockets = ConcurrentHashMap.newKeySet<SSLSocket>()
  private val requestSlots = Semaphore(8)

  private data class Authorization(val card: EchoConnectPairingCard, val listener: SSLServerSocket)

  private class RestoreUnsentHandoff : CancellationException("Echo Connect handoff superseded")

  private class MessageTooLarge(val unsentUpload: Boolean) :
    IOException("Echo Connect message exceeds 4 MiB")

  private class IncomingLibrarySync(val id: String) {
    var upload: LibrarySyncBuffer? = LibrarySyncBuffer()
    var reply: ByteArray? = null
    val applying: Boolean
      get() = upload == null && reply == null
  }

  private var client: Pair<Authorization, OkHttpClient>? = null
  private var incomingLibrarySync: IncomingLibrarySync? = null
  private var incomingLibrarySyncExpiry: Job? = null
  private var serverJob: Job? = null
  private var syncLoopJob: Job? = null
  private var registrationListener: NsdManager.RegistrationListener? = null
  private var discoveryListener: NsdManager.DiscoveryListener? = null
  @Volatile private var running = false

  fun attachPlayerConnection(connection: PlayerConnection?) {
    if (connection != null) {
      database = connection.database
    }
    if (playerConnection === connection && observerJob?.isActive == true) return
    if (playerConnection !== connection) handoffJob?.cancel()
    playerConnection = connection
    observerJob?.cancel()
    if (connection == null) return
    lastObservedTrackId = connection.mediaMetadata.value?.id
    observerJob =
      scope.launch(Dispatchers.Main) {
        connection.mediaMetadata.collect { meta ->
          val trackId = meta?.id
          val prev = lastObservedTrackId
          lastObservedTrackId = trackId
          if (trackId.isNullOrBlank() || trackId == prev) return@collect
          val target = _activeRemotePeer.value ?: return@collect
          if (System.currentTimeMillis() < suppressAutoMirrorUntilMs) return@collect
          // Wait briefly for queueWindows to finish updating for the newly selected song.
          delay(180)
          if (
            _activeRemotePeer.value?.id == target.id &&
              System.currentTimeMillis() >= suppressAutoMirrorUntilMs &&
              handoffJob?.isActive != true
          ) {
            handoffToPeer(target)
          }
        }
      }
  }

  fun disconnectRemotePeer() {
    clearRemotePlayback(restoreUnsent = true)
    _statusMessage.value = "Switched back to this phone"
  }

  private fun clearRemotePlayback(restoreUnsent: Boolean = false) {
    if (restoreUnsent) handoffJob?.cancel(RestoreUnsentHandoff()) else handoffJob?.cancel()
    stopRemotePolling()
    _activeRemotePeer.value = null
    _remoteMediaMetadata.value = null
    _remotePlaying.value = false
    _remotePositionMs.value = 0L
    _remoteDurationMs.value = 0L
  }

  private fun attachAsController(peer: LanPeer) {
    if (authorization(peer.id) == null) return
    handoffJob?.cancel()
    _activeRemotePeer.value = peer
    suppressAutoMirrorUntilMs = System.currentTimeMillis() + 1800L
    playerConnection?.player?.pause()
    startRemotePolling(peer)
    _statusMessage.value = "Controlling ${peer.name}"
  }

  private fun attachAsControllerById(peerId: String) {
    val auth = authorization(peerId) ?: return
    attachAsController(peerMap[peerId] ?: usbPeer ?: usbCandidate(auth.card))
  }

  private fun startRemotePolling(peer: LanPeer) {
    remotePollJob?.cancel()
    val auth = authorization(peer.id) ?: return
    remotePollJob = scope.launch {
      var tickCount = 0
      while (isActive && isAuthorized(auth) && _activeRemotePeer.value?.id == peer.id) {
        if (tickCount % 4 == 0) {
          refreshPeerState(peer, auth)?.let {
            if (isAuthorized(auth) && _activeRemotePeer.value?.id == peer.id) applyRemoteState(it)
          }
        } else if (_remotePlaying.value && System.currentTimeMillis() - lastRemoteSeekMs > 1200L) {
          val dur = _remoteDurationMs.value
          val next = _remotePositionMs.value + 250L
          _remotePositionMs.value = if (dur > 0) next.coerceAtMost(dur) else next
        }
        tickCount++
        delay(250)
      }
    }
  }

  private fun stopRemotePolling() {
    remotePollJob?.cancel()
    remotePollJob = null
  }

  private fun applyRemoteState(st: LanPeerState) {
    if (_activeRemotePeer.value?.id != st.deviceId) return
    _remotePlaying.value = st.playing
    _remoteDurationMs.value =
      if (st.durationMs > 0) st.durationMs else ((st.current?.durationSec ?: 0) * 1000L)
    if (System.currentTimeMillis() - lastRemoteSeekMs > 1200L) {
      _remotePositionMs.value = st.positionMs.coerceAtLeast(0L)
    }
    _remoteShuffle.value = st.shuffle
    _remoteRepeat.value = st.repeat
    _remoteMediaMetadata.value = st.current?.let(::dtoToMediaMetadata)
  }

  @Synchronized
  fun start() {
    if (running) return
    running = true
    serverJob = scope.launch {
      val listener =
        try {
          try {
            tls.serverSocket(ANDROID_PORT)
          } catch (_: BindException) {
            tls.serverSocket(0)
          }
        } catch (e: Exception) {
          synchronized(this@LanSyncManager) {
            if (isActive && running) {
              running = false
              _statusMessage.value = "Could not start secure Echo Connect"
              Log.w(TAG, "Echo Connect TLS setup failed", e)
            }
          }
          return@launch
        }
      synchronized(this@LanSyncManager) {
        if (!isActive || !running) {
          listener.close()
          return@launch
        }
        serverSocket = listener
        startDiscoveryAndSync(listener.localPort)
      }
      while (isActive && serverSocket === listener) {
        val socket =
          try {
            listener.accept() as SSLSocket
          } catch (e: Exception) {
            synchronized(this@LanSyncManager) {
              if (isActive && serverSocket === listener) {
                stop()
                _statusMessage.value = "Secure Echo Connect listener stopped"
                Log.w(TAG, "Echo Connect accept failed", e)
              }
            }
            break
          }
        val auth =
          synchronized(this@LanSyncManager) {
            val current = authorization()?.takeIf { it.listener === listener }
            if (current != null && requestSlots.tryAcquire()) {
              sockets.add(socket)
              current
            } else null
          }
        if (auth == null) {
          closeSocket(socket)
          continue
        }
        launch { handleHttpsClient(socket, auth) }
          .invokeOnCompletion {
            closeSocket(socket)
            sockets.remove(socket)
            requestSlots.release()
          }
      }
    }
  }

  private fun startDiscoveryAndSync(port: Int) {
    try {
      val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
      multicastLock =
        wifi?.createMulticastLock("EchoMusicLanSync")?.apply {
          setReferenceCounted(false)
          acquire()
        }
    } catch (e: Exception) {
      Log.w(TAG, "MulticastLock acquire failed", e)
    }

    registerNsdService(port)
    startDiscovery()

    syncLoopJob = scope.launch {
      var nextSync = SystemClock.elapsedRealtime() + SYNC_INTERVAL_MS
      while (isActive && running) {
        authorization()?.let { refreshUsbPeer(it) }
        val now = SystemClock.elapsedRealtime()
        if (now >= nextSync) {
          nextSync = now + SYNC_INTERVAL_MS
          forceSyncNow()
        }
        delay(USB_PROBE_INTERVAL_MS)
      }
    }
    Log.d(TAG, "Started secure Echo Connect on port $port")
  }

  @Synchronized
  fun stop() {
    if (!running) return
    running = false
    clearRemotePlayback()
    syncLoopJob?.cancel()
    syncLoopJob = null
    serverJob?.cancel()
    serverJob = null
    try {
      serverSocket?.close()
    } catch (_: Exception) {}
    serverSocket = null
    closePeerConnections()

    val nsd = nsdManager
    registrationListener?.let {
      try {
        nsd?.unregisterService(it)
      } catch (_: Exception) {}
    }
    discoveryListener?.let {
      try {
        nsd?.stopServiceDiscovery(it)
      } catch (_: Exception) {}
    }
    registrationListener = null
    discoveryListener = null
    try {
      multicastLock?.takeIf { it.isHeld }?.release()
    } catch (_: Exception) {}
    multicastLock = null
    peerMap.clear()
    usbPeer = null
    _remoteStates.value = emptyMap()
    _peers.value = emptyList()
  }

  private fun registerNsdService(port: Int) {
    val nsd = (appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager) ?: return
    nsdManager = nsd
    val info =
      NsdServiceInfo().apply {
        serviceName = "EchoConnect-${deviceId.take(8)}"
        serviceType = SERVICE_TYPE
        setPort(port)
        setAttribute("id", deviceId)
        setAttribute("name", deviceName)
        setAttribute("platform", "android")
        localIPv4Address()?.let { setAttribute("ip", it) }
        setAttribute("version", "2")
      }
    val listener =
      object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
          Log.d(TAG, "Registered NSD service: ${serviceInfo.serviceName}")
        }

        override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
          Log.w(TAG, "NSD registration failed: $errorCode")
        }

        override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}

        override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
      }
    registrationListener = listener
    try {
      nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    } catch (e: Exception) {
      Log.w(TAG, "registerService error", e)
    }
  }

  private fun startDiscovery() {
    val nsd = (appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager) ?: return
    nsdManager = nsd
    val listener =
      object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(regType: String) {}

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
          if (discoveryListener !== this) return
          if (serviceInfo.serviceType.trim('.') != SERVICE_TYPE.trim('.')) return
          resolvePeer(serviceInfo)
        }

        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
          if (discoveryListener !== this) return
          val removed =
            peerMap.entries.removeIf { (_, p) ->
              serviceInfo.serviceName.contains(p.id.take(8)) || p.name == serviceInfo.serviceName
            }
          if (removed) publishPeers()
        }

        override fun onDiscoveryStopped(serviceType: String) {}

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
          Log.w(TAG, "Discovery start failed: $errorCode")
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
      }
    discoveryListener = listener
    try {
      nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
    } catch (e: Exception) {
      Log.w(TAG, "discoverServices error", e)
    }
  }

  @Suppress("DEPRECATION")
  private fun resolvePeer(serviceInfo: NsdServiceInfo) {
    val nsd = nsdManager ?: return
    val listener = serverSocket ?: return
    try {
      nsd.resolveService(
        serviceInfo,
        object : NsdManager.ResolveListener {
          override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
            Log.w(TAG, "Resolve failed for ${info.serviceName}: $errorCode")
          }

          override fun onServiceResolved(resolved: NsdServiceInfo) {
            if (serverSocket !== listener) return
            val host = resolved.host?.hostAddress ?: return
            val port = resolved.port
            if (port !in 1..65535) return
            val attrs = resolved.attributes
            if (attrs["version"]?.toString(StandardCharsets.UTF_8) != "2") return
            val id =
              attrs["id"]?.toString(StandardCharsets.UTF_8)?.takeIf { it.isNotBlank() } ?: return
            if (id == deviceId) return
            val name =
              attrs["name"]?.toString(StandardCharsets.UTF_8)?.takeIf { it.isNotBlank() }
                ?: resolved.serviceName
            val platform =
              attrs["platform"]?.toString(StandardCharsets.UTF_8)?.takeIf { it.isNotBlank() }
                ?: "desktop"
            peerMap[id] =
              LanPeer(id = id, name = name, platform = platform, host = host, port = port)
            publishPeers()
            scope.launch { refreshPeerState(peerMap[id] ?: return@launch) }
          }
        },
      )
    } catch (e: Exception) {
      Log.w(TAG, "resolveService error", e)
    }
  }

  private fun publishPeers() {
    _peers.value =
      (peerMap.values + listOfNotNull(usbPeer?.takeUnless { peerMap.containsKey(it.id) }))
        .sortedBy { it.name.lowercase() }
  }

  // --- Client RPCs ---

  private fun localIPv4Address(): String? {
    return try {
      java.net.NetworkInterface.getNetworkInterfaces()?.toList()?.firstNotNullOfOrNull { iface ->
        if (!iface.isUp || iface.isLoopback) return@firstNotNullOfOrNull null
        iface.inetAddresses
          ?.toList()
          ?.firstOrNull { addr ->
            addr is java.net.Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress
          }
          ?.hostAddress
      }
    } catch (_: Exception) {
      null
    }
  }

  private fun authorization(peerId: String? = null): Authorization? {
    val card = pairing ?: return null
    val listener = serverSocket ?: return null
    return if (running && (peerId == null || peerId == card.deviceId)) {
      Authorization(card, listener)
    } else null
  }

  private fun isAuthorized(auth: Authorization): Boolean =
    running && pairing === auth.card && serverSocket === auth.listener

  @Synchronized
  private fun clientFor(auth: Authorization): OkHttpClient? {
    if (!isAuthorized(auth)) return null
    client?.let { (current, client) ->
      if (current == auth) return client
    }
    val pinned = EchoConnectTls {
      auth.card.fingerprint.takeIf { isAuthorized(auth) }
    }
      .createClient(
        OkHttpClient.Builder()
          .connectTimeout(900, TimeUnit.MILLISECONDS)
          .readTimeout(4, TimeUnit.SECONDS)
          .writeTimeout(4, TimeUnit.SECONDS),
      )
    client = auth to pinned
    return pinned
  }

  private fun closeSocket(socket: Socket) {
    runCatching { socket.close() }
  }

  private fun closePeerConnections() {
    clearIncomingLibrarySync()
    val previousClient = client?.second
    client = null
    val previousSockets = sockets.toTypedArray()
    // Revocation is already visible to handlers. TLS teardown can write to the network.
    scope.launch {
      runCatching { previousClient?.dispatcher?.cancelAll() }
        .onFailure { Log.d(TAG, "Echo Connect call cleanup failed: ${it.javaClass.simpleName}") }
      runCatching { previousClient?.connectionPool?.evictAll() }
        .onFailure { Log.d(TAG, "Echo Connect pool cleanup failed: ${it.javaClass.simpleName}") }
      previousSockets.forEach(::closeSocket)
    }
  }

  private fun peerUrls(peer: LanPeer, path: String, auth: Authorization): List<HttpUrl> =
    buildList {
      fun addHost(host: String) {
        val url = runCatching {
          HttpUrl.Builder().scheme("https").host(host).port(peer.port).encodedPath(path).build()
        }
          .getOrNull()
        if (url != null) add(url)
      }
      if (peer.host != LOOPBACK) addHost(peer.host)
      // USB forwarding preserves TLS and must never connect to this device's listener.
      if (peer.port != auth.listener.localPort) addHost(LOOPBACK)
    }

  private suspend fun requestPeer(
    peer: LanPeer,
    auth: Authorization,
    path: String,
    jsonBody: String? = null,
    delivery: PeerRequestDelivery? = if (jsonBody != null) PeerRequestDelivery() else null,
  ): String? {
    if (peer.id != auth.card.deviceId) return null
    val pinned = clientFor(auth) ?: return null
    val paged = path == LIBRARY_SYNC_PAGE_PATH
    val httpClient =
      if (paged) {
        pinned
          .newBuilder()
          .callTimeout(LIBRARY_SYNC_REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
          .readTimeout(LIBRARY_SYNC_REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
          .writeTimeout(LIBRARY_SYNC_REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS)
          .build()
      } else {
        pinned
      }
    val encoded = jsonBody?.toByteArray(StandardCharsets.UTF_8)
    if (encoded != null && encoded.size > MAX_MESSAGE_BYTES) {
      throw MessageTooLarge(unsentUpload = true)
    }
    val body = encoded?.toRequestBody(JSON_MEDIA)
    var lastError: Exception? = null
    for (url in peerUrls(peer, path, auth)) {
      currentCoroutineContext().ensureActive()
      if (!isAuthorized(auth)) return null
      try {
        val req =
          Request.Builder()
            .url(url)
            .apply {
              if (body != null) {
                tag(PeerRequestDelivery::class.java, delivery)
                post(body)
              }
            }
            .build()
        val response = awaitPeerResponse(httpClient.newCall(req), auth, delivery, paged)
        lastError = null
        if (response != null) return response
      } catch (e: CancellationException) {
        throw e
      } catch (e: MessageTooLarge) {
        throw e
      } catch (e: LibrarySyncPageError) {
        throw e
      } catch (e: Exception) {
        lastError = e
      }
      // A reply can be lost after the peer applies a command.
      if (delivery?.mayHaveReachedPeer == true) break
    }
    if (lastError != null) throw lastError
    return null
  }

  private suspend fun awaitPeerResponse(
    call: Call,
    auth: Authorization,
    delivery: PeerRequestDelivery?,
    paged: Boolean,
  ): String? = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation {
      delivery?.cancelBeforeWrite()
      // Closing an established TLS socket can block. Seal delivery here and close it on IO.
      scope.launch { call.cancel() }
    }
    call.enqueue(
      object : Callback {
        override fun onFailure(call: Call, e: IOException) {
          continuation.resumeWith(Result.failure(e))
        }

        override fun onResponse(call: Call, response: Response) {
          continuation.resumeWith(
            runCatching {
              response.use {
                if (!continuation.isActive || !isAuthorized(auth)) return@use null
                if (paged && !it.isSuccessful) throw LibrarySyncPageError(it.code)
                if (it.code == 413) throw MessageTooLarge(unsentUpload = false)
                if (!it.isSuccessful) return@use null
                val body = it.peekBody(MAX_MESSAGE_BYTES.toLong() + 1L)
                if (body.contentLength() > MAX_MESSAGE_BYTES) {
                  throw MessageTooLarge(unsentUpload = false)
                }
                body.string().takeIf { isAuthorized(auth) }
              }
            },
          )
        }
      },
    )
  }

  suspend fun refreshPeerState(peer: LanPeer): LanPeerState? =
    authorization(peer.id)?.let { refreshPeerState(peer, it) }

  private suspend fun refreshPeerState(peer: LanPeer, auth: Authorization): LanPeerState? =
    withContext(Dispatchers.IO) {
      val state =
        try {
          requestPeer(peer, auth, "/v1/state")?.let { parsePeerState(JSONObject(it)) }
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          null
        }
      synchronized(this@LanSyncManager) {
        if (!isAuthorized(auth)) return@withContext null
        if (state?.deviceId != auth.card.deviceId) {
          failedPeerRefreshes = (failedPeerRefreshes + 1).coerceAtMost(2)
          if (failedPeerRefreshes == 2 && _remoteStates.value.containsKey(peer.id)) {
            _remoteStates.value = _remoteStates.value - peer.id
            if (_activeRemotePeer.value?.id == peer.id) _remotePlaying.value = false
            _statusMessage.value = PEER_UNREACHABLE
          }
          return@withContext null
        }
        failedPeerRefreshes = 0
        _remoteStates.value = _remoteStates.value + (peer.id to state)
        val name = state.deviceName.trim().take(128)
        if (name.isNotBlank() && name != _pairedPeerName.value) {
          _pairedPeerName.value = name
          prefs.edit { putString(KEY_PAIRED_PEER_NAME, name) }
        }
        if (_statusMessage.value == PAIRING_SAVED || _statusMessage.value == PEER_UNREACHABLE) {
          _statusMessage.value = "Securely connected to ${_pairedPeerName.value ?: peer.name}"
        }
        state
      }
    }

  private fun usbCandidate(card: EchoConnectPairingCard): LanPeer =
    LanPeer(
      card.deviceId,
      _pairedPeerName.value ?: "Echo Music Desktop",
      "desktop",
      LOOPBACK,
      DESKTOP_PORT,
    )

  private suspend fun refreshUsbPeer(auth: Authorization) {
    val discovered = peerMap[auth.card.deviceId]
    if (discovered != null) {
      synchronized(this) {
        if (isAuthorized(auth) && usbPeer != null) {
          usbPeer = null
          publishPeers()
        }
      }
      refreshPeerState(discovered, auth)
      return
    }
    val candidate = usbCandidate(auth.card)
    val state = refreshPeerState(candidate, auth)
    synchronized(this) {
      if (!isAuthorized(auth)) return
      usbPeer = state?.let { candidate.copy(name = _pairedPeerName.value ?: candidate.name) }
      publishPeers()
    }
  }

  fun sendControl(
    peer: LanPeer,
    action: String,
    positionMs: Long? = null,
    volume: Float? = null,
    index: Int? = null,
    shuffle: Boolean? = null,
    repeat: String? = null,
    controllerPeerId: String? = null,
  ) {
    val auth = authorization(peer.id) ?: return
    scope.launch {
      try {
        val json =
          JSONObject().apply {
            put("action", action)
            if (positionMs != null) put("positionMs", positionMs)
            if (volume != null) put("volume", volume.toDouble())
            if (index != null) put("index", index)
            if (shuffle != null) put("shuffle", shuffle)
            if (repeat != null) put("repeat", repeat)
            if (!controllerPeerId.isNullOrBlank()) put("controllerPeerId", controllerPeerId)
          }
        val body = requestPeer(peer, auth, "/v1/control", json.toString())
        if (body != null) {
          val st = parsePeerState(JSONObject(body))
          synchronized(this@LanSyncManager) {
            if (st.deviceId != auth.card.deviceId || !isAuthorized(auth)) return@launch
            _remoteStates.value = _remoteStates.value + (peer.id to st)
            if (_activeRemotePeer.value?.id == peer.id) applyRemoteState(st)
            _statusMessage.value = null
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        synchronized(this@LanSyncManager) {
          if (isAuthorized(auth)) _statusMessage.value = "Could not reach the paired device"
        }
        Log.d(TAG, "Echo Connect control failed: ${e.javaClass.simpleName}")
      }
    }
  }

  fun togglePlayRemote() {
    val peer = _activeRemotePeer.value ?: return
    _remotePlaying.value = !_remotePlaying.value
    sendControl(peer, "toggle")
  }

  fun playRemote() {
    val peer = _activeRemotePeer.value ?: return
    _remotePlaying.value = true
    sendControl(peer, "play")
  }

  fun pauseRemote() {
    val peer = _activeRemotePeer.value ?: return
    _remotePlaying.value = false
    sendControl(peer, "pause")
  }

  fun seekRemote(positionMs: Long) {
    val peer = _activeRemotePeer.value ?: return
    val clamped = positionMs.coerceAtLeast(0L)
    lastRemoteSeekMs = System.currentTimeMillis()
    _remotePositionMs.value = clamped
    sendControl(peer, "seek", positionMs = clamped)
  }

  fun nextRemote() {
    val peer = _activeRemotePeer.value ?: return
    sendControl(peer, "next")
  }

  fun previousRemote() {
    val peer = _activeRemotePeer.value ?: return
    sendControl(peer, "previous")
  }

  fun setVolumeRemote(volume: Float) {
    val peer = _activeRemotePeer.value ?: return
    sendControl(peer, "volume", volume = volume)
  }

  fun setShuffleRemote(enabled: Boolean) {
    val peer = _activeRemotePeer.value ?: return
    _remoteShuffle.value = enabled
    sendControl(peer, "shuffle", shuffle = enabled)
  }

  fun setRepeatRemote(mode: String) {
    val peer = _activeRemotePeer.value ?: return
    _remoteRepeat.value = mode
    sendControl(peer, "repeat", repeat = mode)
  }

  fun playIndexRemote(index: Int) {
    val peer = _activeRemotePeer.value ?: return
    sendControl(peer, "play_index", index = index)
  }

  @Synchronized
  private fun startHandoff(block: suspend (PeerRequestDelivery) -> Unit) {
    val previous = handoffJob
    // An in-flight handoff may have reached the peer. Let its reply settle before changing
    // direction.
    if (previous?.isActive == true && handoffDelivery?.cancelBeforeWrite() == false) return
    previous?.cancel(RestoreUnsentHandoff())
    val delivery = PeerRequestDelivery()
    handoffDelivery = delivery
    handoffJob =
      scope.launchAfterHandoffCleanup(Dispatchers.Main, previous) {
        block(delivery)
      }
  }

  fun handoffToPeer(peer: LanPeer) {
    val auth = authorization(peer.id) ?: return
    startHandoff { delivery ->
      if (!isAuthorized(auth)) return@startHandoff
      val reachableState = refreshPeerState(peer, auth)
      if (!isAuthorized(auth)) return@startHandoff
      if (reachableState == null) {
        _statusMessage.value = "Could not reach the paired device"
        return@startHandoff
      }
      val state = buildLocalState()
      val items = state.queue.ifEmpty { listOfNotNull(state.current) }
      val connection = playerConnection
      var resumeSource: (() -> Unit)? = null
      fun restoreSource() {
        if (isAuthorized(auth) && playerConnection === connection) resumeSource?.invoke()
      }
      val remoteState =
        try {
          if (items.isEmpty()) {
            reachableState
          } else {
            if (connection == null) return@startHandoff
            sendHandoffAfterPause({ resumeSource = connection.pauseForHandoff() }) {
              val positionMs = connection.player.currentPosition.coerceAtLeast(0L)
              withContext(Dispatchers.IO) {
                val payload =
                  JSONObject().apply {
                    put("items", JSONArray().apply { items.forEach { put(trackToJson(it)) } })
                    put("index", state.index.coerceIn(0, items.lastIndex))
                    put("positionMs", positionMs)
                    put("source", state.source ?: "android_handoff")
                    put("playImmediately", true)
                    put(
                      "episodes",
                      JSONArray().apply { state.episodes.forEach { put(episodeToJson(it)) } },
                    )
                  }
                requestPeer(peer, auth, "/v1/handoff", payload.toString(), delivery)?.let {
                  parsePeerState(JSONObject(it))
                }
              }
            }
          }
        } catch (e: CancellationException) {
          if (e is RestoreUnsentHandoff && delivery.cancelBeforeWrite()) {
            synchronized(this@LanSyncManager) { restoreSource() }
          }
          throw e
        } catch (_: Exception) {
          null
        }
      if (!isAuthorized(auth)) return@startHandoff
      if (remoteState == null || remoteState.deviceId != auth.card.deviceId) {
        synchronized(this@LanSyncManager) {
          if (!isAuthorized(auth)) return@startHandoff
          _statusMessage.value =
            if (delivery.cancelBeforeWrite()) {
              restoreSource()
              "Could not send the playback handoff"
            } else {
              "Could not confirm the playback handoff"
            }
        }
        return@startHandoff
      }

      suppressAutoMirrorUntilMs = System.currentTimeMillis() + 1800L
      lastObservedTrackId = playerConnection?.mediaMetadata?.value?.id
      _activeRemotePeer.value = peer
      _remoteStates.value = _remoteStates.value + (peer.id to remoteState)
      applyRemoteState(remoteState)
      startRemotePolling(peer)
      _statusMessage.value =
        if (items.isEmpty()) {
          "Connected to ${peer.name} (play a song to send)"
        } else {
          "Live Sync active on ${peer.name}"
        }
    }
  }

  fun continueFromPeer(peer: LanPeer) {
    val auth = authorization(peer.id) ?: return
    startHandoff { delivery ->
      if (!isAuthorized(auth) || playerConnection == null) return@startHandoff
      val st = refreshPeerState(peer, auth)
      if (!isAuthorized(auth)) return@startHandoff
      if (st == null) {
        _statusMessage.value = "Could not reach ${peer.name}"
        return@startHandoff
      }
      if (st.queue.isEmpty() && st.current == null) {
        _statusMessage.value = "${peer.name} has nothing playing"
        return@startHandoff
      }
      val pausedState =
        withContext(Dispatchers.IO) {
          try {
            val command = JSONObject().put("action", "pause").put("controllerPeerId", deviceId)
            val response = requestPeer(peer, auth, "/v1/control", command.toString(), delivery)
            response?.let {
              val json = JSONObject(it)
              if (json.getBoolean("playing")) null else parsePeerState(json)
            }
          } catch (e: CancellationException) {
            throw e
          } catch (_: Exception) {
            null
          }
        }
      if (!isAuthorized(auth)) return@startHandoff
      if (pausedState?.deviceId != auth.card.deviceId) {
        _statusMessage.value = "Could not confirm ${peer.name} paused"
        return@startHandoff
      }
      val items = pausedState.queue.ifEmpty { listOfNotNull(pausedState.current) }
      if (items.isEmpty()) {
        _statusMessage.value = "${peer.name} has nothing playing"
        return@startHandoff
      }
      applyLocalHandoff(
        items = items,
        index = pausedState.index,
        positionMs = pausedState.positionMs,
        source = pausedState.source,
        playImmediately = true,
        episodes = pausedState.episodes,
      ) ?: return@startHandoff
      _statusMessage.value = "Continuing from ${peer.name}"
    }
  }

  // --- HTTP/1.1 over mutual TLS ---

  private suspend fun handleHttpsClient(sock: SSLSocket, auth: Authorization) {
    try {
      if (!isAuthorized(auth)) return
      sock.soTimeout = 1_500
      sock.startHandshake()
      if (!isAuthorized(auth) || !tls.isPairedPeer(sock.session, auth.card.fingerprint)) return
      sock.soTimeout = 5_000

      val input = BufferedInputStream(sock.getInputStream())
      val parts = readLine(input)?.split(' ', limit = 3) ?: return
      if (parts.size != 3 || parts[2] != "HTTP/1.1") return
      val method = parts[0]
      val path = parts[1].substringBefore('?')
      var contentLength: Int? = null
      var headerBytes = 0
      while (true) {
        val header = readLine(input) ?: return
        if (header.isEmpty()) break
        headerBytes += header.length + 2
        if (headerBytes > MAX_HEADER_LINE * 4) return
        when (header.substringBefore(':').lowercase(Locale.ROOT)) {
          "content-length" -> {
            if (contentLength != null) return
            contentLength = header.substringAfter(':').trim().toIntOrNull() ?: return
            if (contentLength < 0) return
            if (contentLength > MAX_MESSAGE_BYTES) {
              if (isAuthorized(auth)) writeSizeLimitResponse(sock)
              return
            }
          }
          "transfer-encoding" -> return
        }
      }
      val body = ByteArray(contentLength ?: 0)
      var offset = 0
      while (offset < body.size) {
        val count = input.read(body, offset, body.size - offset)
        if (count <= 0) return
        offset += count
      }
      if (!isAuthorized(auth)) return
      val bodyStr = String(body, StandardCharsets.UTF_8)
      val response =
        when {
          method == "GET" && path == "/v1/state" -> {
            withContext(Dispatchers.Main) {
              if (isAuthorized(auth)) stateToJson(buildLocalState()) else null
            }
          }
          method == "POST" && path == "/v1/control" -> {
            val obj = JSONObject(bodyStr)
            val controller = obj.optString("controllerPeerId")
            if (controller.isNotBlank() && controller != auth.card.deviceId) return
            withContext(Dispatchers.Main) {
              if (!isAuthorized(auth)) return@withContext null
              if (
                obj.optString("action") == "pause" &&
                  controller.isNotBlank() &&
                  playerConnection == null
              )
                return@withContext null
              stateToJson(applyLocalControl(obj))
            }
          }
          method == "POST" && path == "/v1/handoff" -> {
            val obj = JSONObject(bodyStr)
            val items = parseTracks(obj.optJSONArray("items"))
            val episodes = parseEpisodes(obj.optJSONArray("episodes"))
            withContext(Dispatchers.Main) {
              if (!isAuthorized(auth) || playerConnection == null || items.isEmpty()) {
                return@withContext null
              }
              handoffJob?.cancel()
              applyLocalHandoff(
                  items,
                  obj.optInt("index", 0),
                  obj.optLong("positionMs", 0L),
                  obj.optString("source", ""),
                  obj.optBoolean("playImmediately", true),
                  episodes,
                )
                ?.let(::stateToJson)
            }
          }
          method == "POST" && path == "/v1/episodes/sync" -> {
            val episodes = parseEpisodes(JSONObject(bodyStr).optJSONArray("episodes"))
            if (!isAuthorized(auth)) return
            mergeRemoteEpisodes(episodes)
            JSONObject()
              .put(
                "episodes",
                JSONArray().apply {
                  localEpisodes().forEach { put(episodeToJson(it)) }
                },
              )
          }
          method == "POST" && path == LIBRARY_SYNC_PAGE_PATH -> {
            val page =
              try {
                LibrarySyncPage.parse(JSONObject(bodyStr))
              } catch (_: JSONException) {
                throw LibrarySyncPageError(400)
              }
            receiveLibrarySyncPage(page, auth).toJson()
          }
          method == "POST" && path == "/v1/sync" -> {
            val incoming = JSONObject(bodyStr)
            if (incoming.optString("senderId") != auth.card.deviceId || !isAuthorized(auth)) return
            applyIncomingSyncBundle(incoming, auth)
            if (!isAuthorized(auth)) return
            buildLocalSyncBundle()
          }
          else -> {
            if (isAuthorized(auth)) {
              writeHttpResponse(sock, 404, "Not Found", """{"error":"not found"}""")
            }
            return
          }
        } ?: return
      if (isAuthorized(auth)) writeHttpResponse(sock, 200, "OK", response.toString())
    } catch (e: CancellationException) {
      throw e
    } catch (e: LibrarySyncPageError) {
      if (isAuthorized(auth)) {
        writeHttpResponse(sock, e.status, "Sync Error", """{"error":"paged sync request failed"}""")
      }
    } catch (_: Exception) {
      Log.d(TAG, "Echo Connect TLS request closed")
    }
  }

  private fun readLine(input: BufferedInputStream): String? {
    val out = ByteArrayOutputStream()
    while (out.size() < MAX_HEADER_LINE) {
      when (val byte = input.read()) {
        -1 -> return null
        '\n'.code -> return out.toString(StandardCharsets.US_ASCII.name())
        '\r'.code -> {
          if (input.read() != '\n'.code) return null
          return out.toString(StandardCharsets.US_ASCII.name())
        }
        else -> out.write(byte)
      }
    }
    return null
  }

  private fun writeHttpResponse(socket: Socket, code: Int, status: String, json: String) {
    val body = json.toByteArray(StandardCharsets.UTF_8)
    if (body.size > MAX_MESSAGE_BYTES) {
      writeSizeLimitResponse(socket)
      return
    }
    val header =
      "HTTP/1.1 $code $status\r\n" +
        "Content-Type: application/json\r\n" +
        "Content-Length: ${body.size}\r\n" +
        "Connection: close\r\n\r\n"
    val out = BufferedOutputStream(socket.getOutputStream())
    out.write(header.toByteArray(StandardCharsets.US_ASCII))
    out.write(body)
    out.flush()
  }

  private fun writeSizeLimitResponse(socket: Socket) {
    writeHttpResponse(socket, 413, "Content Too Large", """{"error":"message exceeds 4 MiB"}""")
  }

  // --- PlayerConnection & PodcastProgress Bridge ---

  private fun buildLocalState(): LanPeerState {
    val conn = playerConnection
    val player = conn?.player
    val meta = conn?.mediaMetadata?.value
    val windows = conn?.queueWindows?.value.orEmpty()
    val queueTracks = windows.mapNotNull { w ->
      val m = w.mediaItem.metadata ?: return@mapNotNull null
      metadataToDto(m)
    }
    val currentIndex =
      player?.currentMediaItemIndex?.coerceIn(0, (queueTracks.size - 1).coerceAtLeast(0)) ?: 0
    val repeatStr =
      when (player?.repeatMode) {
        Player.REPEAT_MODE_ONE -> "one"
        Player.REPEAT_MODE_ALL -> "all"
        else -> "off"
      }
    return LanPeerState(
      deviceId = deviceId,
      deviceName = deviceName,
      platform = "android",
      playing = player?.isPlaying == true,
      volume = player?.volume ?: 1f,
      positionMs = player?.currentPosition?.coerceAtLeast(0L) ?: 0L,
      durationMs = player?.duration?.takeIf { it > 0 } ?: ((meta?.duration ?: 0) * 1000L),
      current = meta?.let(::metadataToDto),
      queue = queueTracks,
      index = currentIndex,
      source = conn?.queueTitle?.value,
      shuffle = player?.shuffleModeEnabled == true,
      repeat = repeatStr,
      episodes = localEpisodes(),
    )
  }

  private fun applyLocalControl(obj: JSONObject): LanPeerState {
    val conn = playerConnection
    val player = conn?.player
    if (conn != null && player != null) {
      when (obj.optString("action")) {
        "play" -> {
          if (player.playbackState == Player.STATE_IDLE) player.prepare()
          player.play()
        }
        "pause" -> {
          val ctrlId = obj.optString("controllerPeerId")
          if (ctrlId.isNotBlank()) {
            conn.pauseForHandoff()
            attachAsControllerById(ctrlId)
          } else {
            player.pause()
          }
        }
        "toggle" -> {
          if (player.isPlaying) player.pause()
          else {
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
          }
        }
        "next" -> conn.seekToNext()
        "previous" -> conn.seekToPrevious()
        "seek" -> conn.seekTo(obj.optLong("positionMs", 0L).coerceAtLeast(0L))
        "volume" -> {
          val v = obj.optDouble("volume", 1.0).toFloat()
          player.volume = if (v > 1f) (v / 100f).coerceIn(0f, 1f) else v.coerceIn(0f, 1f)
        }
        "shuffle" -> {
          player.shuffleModeEnabled = obj.optBoolean("shuffle", false)
        }
        "repeat" -> {
          player.repeatMode =
            when (obj.optString("repeat")) {
              "one" -> Player.REPEAT_MODE_ONE
              "all" -> Player.REPEAT_MODE_ALL
              else -> Player.REPEAT_MODE_OFF
            }
        }
        "play_index" -> {
          val idx = obj.optInt("index", 0)
          if (idx in 0 until player.mediaItemCount) {
            player.seekToDefaultPosition(idx)
            player.play()
          }
        }
      }
    }
    return buildLocalState()
  }

  private fun applyLocalHandoff(
    items: List<LanTrackDto>,
    index: Int,
    positionMs: Long,
    source: String?,
    playImmediately: Boolean,
    episodes: List<LanEpisodeDto>,
  ): LanPeerState? {
    val conn = playerConnection ?: return null
    if (items.isEmpty()) return null
    stopRemotePolling()
    _activeRemotePeer.value = null
    _remoteMediaMetadata.value = null
    _remotePlaying.value = false
    suppressAutoMirrorUntilMs = System.currentTimeMillis() + 2500L
    if (episodes.isNotEmpty()) {
      mergeRemoteEpisodes(episodes)
    }
    val mediaItems = items.map { dtoToMediaMetadata(it).toMediaItem() }
    conn.playQueue(
      ListQueue(
        title = source?.takeIf { it.isNotBlank() } ?: "Echo Connect",
        items = mediaItems,
        startIndex = index.coerceIn(0, mediaItems.lastIndex),
        position = positionMs.coerceAtLeast(0L),
      ),
      playWhenReady = playImmediately,
    )
    if (!playImmediately) {
      conn.player.pause()
    }
    return buildLocalState()
  }

  private fun localEpisodes(): List<LanEpisodeDto> =
    PodcastProgress.entries.value.values.map { ep ->
      LanEpisodeDto(
        videoId = ep.id,
        positionMs = ep.positionMs,
        durationMs = ep.durationMs,
        finished = ep.finished,
        updatedAt = ep.updatedAt,
        title = ep.title,
        show = ep.show,
        thumbnail = ep.thumbnailUrl,
      )
    }

  private fun mergeRemoteEpisodes(remote: List<LanEpisodeDto>) {
    remote.forEach { ep ->
      PodcastProgress.mergeLanEpisode(
        id = ep.videoId,
        positionMs = ep.positionMs,
        durationMs = ep.durationMs,
        finished = ep.finished,
        updatedAt = ep.updatedAt,
        title = ep.title,
        show = ep.show,
        thumbnailUrl = ep.thumbnail,
      )
    }
  }

  // --- JSON Codecs ---

  private fun metadataToDto(m: MediaMetadata) =
    LanTrackDto(
      videoId = m.id,
      title = m.title,
      artist = m.artists.joinToString(", ") { it.name },
      album = m.album?.title,
      durationSec = m.duration,
      thumbnail = m.thumbnailUrl,
      isPodcast = m.musicVideoType == MUSIC_VIDEO_TYPE_PODCAST_EPISODE,
    )

  private fun dtoToMediaMetadata(dto: LanTrackDto) =
    MediaMetadata(
      id = dto.videoId,
      title = dto.title,
      artists = listOf(MediaMetadata.Artist(id = null, name = dto.artist)),
      duration = dto.durationSec,
      thumbnailUrl = dto.thumbnail,
      musicVideoType = if (dto.isPodcast) MUSIC_VIDEO_TYPE_PODCAST_EPISODE else null,
    )

  private fun trackToJson(t: LanTrackDto) =
    JSONObject().apply {
      put("videoId", t.videoId)
      put("title", t.title)
      put("artist", t.artist)
      t.album?.let { put("album", it) }
      put("durationSec", t.durationSec)
      t.thumbnail?.let { put("thumbnail", it) }
      put("isPodcast", t.isPodcast)
    }

  private fun episodeToJson(e: LanEpisodeDto) =
    JSONObject().apply {
      put("videoId", e.videoId)
      put("positionMs", e.positionMs)
      put("durationMs", e.durationMs)
      put("finished", e.finished)
      put("updatedAt", e.updatedAt)
      e.title?.let { put("title", it) }
      e.show?.let { put("show", it) }
      e.thumbnail?.let { put("thumbnail", it) }
    }

  private fun stateToJson(s: LanPeerState) =
    JSONObject().apply {
      put("deviceId", s.deviceId)
      put("deviceName", s.deviceName)
      put("platform", s.platform)
      put("playing", s.playing)
      put("volume", s.volume.toDouble())
      put("positionMs", s.positionMs)
      put("durationMs", s.durationMs)
      s.current?.let { put("current", trackToJson(it)) }
      put("queue", JSONArray().apply { s.queue.forEach { put(trackToJson(it)) } })
      put("index", s.index)
      s.source?.let { put("source", it) }
      put("shuffle", s.shuffle)
      put("repeat", s.repeat)
      put("episodes", JSONArray().apply { s.episodes.forEach { put(episodeToJson(it)) } })
      put("updatedAt", System.currentTimeMillis())
    }

  private fun parseTracks(arr: JSONArray?): List<LanTrackDto> {
    if (arr == null) return emptyList()
    return List(arr.length()) { i ->
        val o = arr.getJSONObject(i)
        LanTrackDto(
          videoId = o.optString("videoId"),
          title = o.optString("title"),
          artist = o.optString("artist"),
          album = o.optString("album").takeIf { it.isNotBlank() },
          durationSec = o.optInt("durationSec", 0),
          thumbnail = o.optString("thumbnail").takeIf { it.isNotBlank() },
          isPodcast = o.optBoolean("isPodcast", false),
        )
      }
      .filter { it.videoId.isNotBlank() }
  }

  private fun parseEpisodes(arr: JSONArray?): List<LanEpisodeDto> {
    if (arr == null) return emptyList()
    return List(arr.length()) { i ->
        val o = arr.getJSONObject(i)
        LanEpisodeDto(
          videoId = o.optString("videoId"),
          positionMs = o.optLong("positionMs", 0L),
          durationMs = o.optLong("durationMs", 0L),
          finished = o.optBoolean("finished", false),
          updatedAt = o.optLong("updatedAt", 0L),
          title = o.optString("title").takeIf { it.isNotBlank() },
          show = o.optString("show").takeIf { it.isNotBlank() },
          thumbnail = o.optString("thumbnail").takeIf { it.isNotBlank() },
        )
      }
      .filter { it.videoId.isNotBlank() }
  }

  private fun parsePeerState(o: JSONObject): LanPeerState {
    val curObj = o.optJSONObject("current")
    val current = curObj?.let {
      LanTrackDto(
        videoId = it.optString("videoId"),
        title = it.optString("title"),
        artist = it.optString("artist"),
        album = it.optString("album").takeIf { s -> s.isNotBlank() },
        durationSec = it.optInt("durationSec", 0),
        thumbnail = it.optString("thumbnail").takeIf { s -> s.isNotBlank() },
        isPodcast = it.optBoolean("isPodcast", false),
      )
    }
    return LanPeerState(
      deviceId = o.optString("deviceId"),
      deviceName = o.optString("deviceName"),
      platform = o.optString("platform", "desktop"),
      playing = o.optBoolean("playing", false),
      volume = o.optDouble("volume", 1.0).toFloat(),
      positionMs = o.optLong("positionMs", 0L),
      durationMs = o.optLong("durationMs", 0L),
      current = current,
      queue = parseTracks(o.optJSONArray("queue")),
      index = o.optInt("index", 0),
      source = o.optString("source").takeIf { it.isNotBlank() },
      shuffle = o.optBoolean("shuffle", false),
      repeat = o.optString("repeat", "off"),
      episodes = parseEpisodes(o.optJSONArray("episodes")),
    )
  }

  // --- Local pairing and playlist / podcast sync ---

  fun pairingCode(): String? = runCatching {
    EchoConnectPairingCard.create(deviceId, tls.fingerprint)?.encode()
  }
    .getOrNull()

  @Synchronized
  fun pairWith(code: String): Boolean {
    val card = EchoConnectPairingCard.parse(code) ?: return false
    if (card.deviceId == deviceId) return false
    if (pairing?.encode() == card.encode()) return true
    val name = peerMap[card.deviceId]?.name ?: "Echo Music Desktop"
    pairing = card
    resetPeerState()
    prefs.edit {
      putString(KEY_PAIRED_PEER_CARD, card.encode())
      putString(KEY_PAIRED_PEER_NAME, name)
    }
    _pairedPeerId.value = card.deviceId
    _pairedPeerName.value = name
    _statusMessage.value = PAIRING_SAVED
    authorization(card.deviceId)?.let { auth ->
      scope.launch {
        val discovered = peerMap[card.deviceId]
        if (discovered != null) refreshPeerState(discovered, auth) else refreshUsbPeer(auth)
      }
    }
    return true
  }

  @Synchronized
  fun unpair() {
    pairing = null
    resetPeerState()
    prefs.edit {
      remove(KEY_PAIRED_PEER_CARD)
      remove(KEY_PAIRED_PEER_NAME)
    }
    _pairedPeerId.value = null
    _pairedPeerName.value = null
    _statusMessage.value = "Unpaired"
    appendSyncLog("Unpaired")
  }

  private fun resetPeerState() {
    closePeerConnections()
    clearRemotePlayback()
    usbPeer = null
    failedPeerRefreshes = 0
    _remoteStates.value = emptyMap()
    publishPeers()
  }

  private fun clearIncomingLibrarySync() {
    incomingLibrarySyncExpiry?.cancel()
    incomingLibrarySyncExpiry = null
    incomingLibrarySync = null
  }

  // Called with the manager lock held, as are the pairing changes that discard this transfer.
  private fun keepIncomingLibrarySync(transfer: IncomingLibrarySync) {
    incomingLibrarySyncExpiry?.cancel()
    incomingLibrarySync = transfer
    incomingLibrarySyncExpiry = scope.launch {
      delay(LIBRARY_SYNC_TIMEOUT_MS)
      synchronized(this@LanSyncManager) {
        if (incomingLibrarySync === transfer && !transfer.applying) clearIncomingLibrarySync()
      }
    }
  }

  private suspend fun receiveLibrarySyncPage(
    page: LibrarySyncPage,
    auth: Authorization,
  ): LibrarySyncPage {
    if (page.senderId != auth.card.deviceId) throw LibrarySyncPageError(403)
    if (page.operation == LibrarySyncOperation.Download) {
      if (page.data != null || page.last) throw LibrarySyncPageError(400)
      val snapshot =
        synchronized(this) {
          if (!isAuthorized(auth)) throw LibrarySyncPageError(403)
          val transfer = incomingLibrarySync?.takeIf { it.id == page.transferId }
          val reply = transfer?.reply ?: throw LibrarySyncPageError(409)
          if (page.index == (reply.size - 1) / LIBRARY_SYNC_PAGE_BYTES) clearIncomingLibrarySync()
          reply
        }
      return LibrarySyncPage.fromBundle(
        deviceId,
        page.transferId,
        page.operation,
        page.index,
        snapshot,
      )
    }

    val bytes = page.decodeData()
    val (transfer, complete) =
      synchronized(this) {
        if (!isAuthorized(auth)) throw LibrarySyncPageError(403)
        val current = incomingLibrarySync
        val transfer =
          if (current?.id == page.transferId) {
            current
          } else {
            if (page.index != 0 || current?.applying == true) throw LibrarySyncPageError(409)
            IncomingLibrarySync(page.transferId).also(::keepIncomingLibrarySync)
          }
        val buffer = transfer.upload ?: throw LibrarySyncPageError(409)
        val complete = buffer.append(page, bytes)
        if (complete != null) {
          transfer.upload = null
          incomingLibrarySyncExpiry?.cancel()
          incomingLibrarySyncExpiry = null
        }
        transfer to complete
      }
    if (complete != null) {
      try {
        val incoming = decodeLibrarySyncBundle(complete, auth.card.deviceId)
        // Save the peer's independent reply before importing the uploaded library.
        val reply = buildLocalSyncBundle().toString().toByteArray(StandardCharsets.UTF_8)
        if (reply.size > MAX_LIBRARY_SYNC_BYTES) throw LibrarySyncPageError(413)
        applyIncomingSyncBundle(incoming, auth)
        synchronized(this) {
          if (!isAuthorized(auth) || incomingLibrarySync !== transfer)
            throw LibrarySyncPageError(403)
          transfer.reply = reply
          keepIncomingLibrarySync(transfer)
        }
      } finally {
        synchronized(this) {
          if (incomingLibrarySync === transfer && transfer.applying) clearIncomingLibrarySync()
        }
      }
    }
    return page.copy(senderId = deviceId, data = null)
  }

  private suspend fun exchangeLibrarySync(
    peer: LanPeer,
    auth: Authorization,
    outgoing: JSONObject,
  ): JSONObject {
    val json = outgoing.toString()
    val bytes = json.toByteArray(StandardCharsets.UTF_8)
    if (bytes.size > MAX_LIBRARY_SYNC_BYTES) throw LibrarySyncPageError(413)
    val transferId = UUID.randomUUID().toString().replace("-", "")
    val pages = (bytes.size + LIBRARY_SYNC_PAGE_BYTES - 1) / LIBRARY_SYNC_PAGE_BYTES
    for (index in 0 until pages) {
      val page =
        LibrarySyncPage.fromBundle(deviceId, transferId, LibrarySyncOperation.Upload, index, bytes)
      val reply =
        try {
          exchangeLibrarySyncPage(peer, auth, page)
        } catch (e: LibrarySyncPageError) {
          if (index != 0 || e.status != 404) throw e
          val legacyReply =
            requestPeer(peer, auth, "/v1/sync", json)
              ?: throw IOException("Missing library sync reply")
          return decodeLibrarySyncBundle(
            legacyReply.toByteArray(StandardCharsets.UTF_8),
            auth.card.deviceId,
          )
        }
      if (reply.data != null || reply.last != page.last) throw LibrarySyncPageError(400)
    }

    val downloaded = LibrarySyncBuffer()
    for (index in 0 until MAX_LIBRARY_SYNC_PAGES) {
      val page = LibrarySyncPage(deviceId, transferId, LibrarySyncOperation.Download, index)
      val reply = exchangeLibrarySyncPage(peer, auth, page)
      val complete = downloaded.append(reply, reply.decodeData())
      if (complete != null) return decodeLibrarySyncBundle(complete, auth.card.deviceId)
    }
    throw LibrarySyncPageError(400)
  }

  private suspend fun exchangeLibrarySyncPage(
    peer: LanPeer,
    auth: Authorization,
    page: LibrarySyncPage,
  ): LibrarySyncPage {
    val body =
      requestPeer(peer, auth, LIBRARY_SYNC_PAGE_PATH, page.toJson().toString())
        ?: throw IOException("Missing library sync page reply")
    val reply = LibrarySyncPage.parse(JSONObject(body))
    if (
      reply.senderId != auth.card.deviceId ||
        reply.transferId != page.transferId ||
        reply.operation != page.operation ||
        reply.index != page.index
    )
      throw LibrarySyncPageError(400)
    return reply
  }

  fun forceSyncNow(peerOverride: LanPeer? = null) {
    val target = peerOverride ?: _peers.value.firstOrNull { it.id == _pairedPeerId.value } ?: return
    val auth = authorization(target.id) ?: return
    if (!_syncBusy.compareAndSet(false, true)) return
    scope.launch {
      try {
        val complete =
          withTimeoutOrNull(LIBRARY_SYNC_TIMEOUT_MS) {
            val response = exchangeLibrarySync(target, auth, buildLocalSyncBundle())
            applyIncomingSyncBundle(response, auth)
            true
          } ?: false
        synchronized(this@LanSyncManager) {
          if (isAuthorized(auth)) {
            _statusMessage.value =
              if (complete) "Sync complete with ${target.name}" else "Library sync timed out"
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: LibrarySyncPageError) {
        synchronized(this@LanSyncManager) {
          if (isAuthorized(auth)) {
            _statusMessage.value =
              if (e.status == 413) "The library exceeds the 32 MiB Echo Connect sync limit"
              else "Could not sync with the paired device"
          }
        }
      } catch (e: MessageTooLarge) {
        synchronized(this@LanSyncManager) {
          if (isAuthorized(auth)) {
            _statusMessage.value =
              if (e.unsentUpload) {
                "The local sync bundle exceeds 4 MiB and was not sent"
              } else {
                "Could not confirm sync within the 4 MiB limit. The peer may have applied the upload."
              }
          }
        }
      } catch (_: Exception) {
        synchronized(this@LanSyncManager) {
          if (isAuthorized(auth)) _statusMessage.value = "Could not sync with the paired device"
        }
      } finally {
        _syncBusy.value = false
      }
    }
  }

  private suspend fun buildLocalSyncBundle(): JSONObject {
    val now = System.currentTimeMillis()
    val prefsData = appContext.dataStore.data.first()

    // Local playlists from Room DB (excluding system playlists).
    val localPlaylistsArr = JSONArray()
    val db = database
    var localCount = 0
    if (db != null) {
      val allPlaylists = runCatching {
        db.playlistsByCreateDateAsc().first()
      }
        .getOrDefault(emptyList())
      for (pl in allPlaylists) {
        val e = pl.playlist
        if (
          e.id == PlaylistEntity.LIKED_PLAYLIST_ID || e.id == PlaylistEntity.DOWNLOADED_PLAYLIST_ID
        ) {
          continue
        }
        if (!e.isLocal && !e.browseId.isNullOrBlank()) continue
        val songs = runCatching { db.playlistSongs(e.id).first() }.getOrDefault(emptyList())
        val tracksArr = JSONArray()
        for (ps in songs) {
          val s = ps.song.song
          tracksArr.put(
            trackToJson(
              LanTrackDto(
                videoId = s.id,
                title = s.title,
                artist = ps.song.artists.joinToString(", ") { it.name },
                album = ps.song.album?.title,
                durationSec = s.duration,
                thumbnail = s.thumbnailUrl,
              ),
            ),
          )
        }
        localPlaylistsArr.put(
          JSONObject().apply {
            put("syncId", "local:${e.id}")
            put("title", e.name)
            e.thumbnailUrl?.let { put("thumbnail", it) }
            put("isSpotify", false)
            put("updatedAtMs", now)
            put("tracks", tracksArr)
          },
        )
        localCount++
      }
    }

    // Spotify playlists, if the user is signed into Spotify.
    val spotifyPlaylistsArr = JSONArray()
    var spotifyCount = 0
    val spDc = prefsData[SpotifySpDcKey].orEmpty()
    val spKey = prefsData[SpotifySpKeyKey].orEmpty()
    var spToken = prefsData[SpotifyAccessTokenKey].orEmpty()
    if (spToken.isBlank() && spDc.isNotBlank()) {
      spToken = SpotifyAuth.fetchAccessToken(spDc, spKey).getOrNull()?.accessToken.orEmpty()
    }
    if (spToken.isNotBlank()) {
      Spotify.accessToken = spToken
      val myPlaylists = runCatching {
        Spotify.myPlaylists(limit = 50, offset = 0).getOrNull()?.items
      }
        .getOrNull()
        .orEmpty()
      for (sp in myPlaylists) {
        val spTracks = runCatching {
          Spotify.playlistTracks(sp.id, limit = 100, offset = 0).getOrNull()?.items
        }
          .getOrNull()
          .orEmpty()
        val tracksArr = JSONArray()
        for (item in spTracks) {
          val tr = item.track ?: continue
          tracksArr.put(
            trackToJson(
              LanTrackDto(
                videoId = "",
                title = tr.name,
                artist = tr.artists.joinToString(", ") { it.name },
                album = tr.album?.name,
                durationSec = (tr.durationMs / 1000L).toInt(),
                thumbnail = tr.album?.images?.firstOrNull()?.url,
              ),
            ),
          )
        }
        spotifyPlaylistsArr.put(
          JSONObject().apply {
            put("syncId", "spotify:${sp.id}")
            put("title", sp.name)
            sp.images.firstOrNull()?.url?.let { put("thumbnail", it) }
            put("isSpotify", true)
            put("updatedAtMs", now)
            put("tracks", tracksArr)
          },
        )
        spotifyCount++
      }
    }

    val eps = localEpisodes()
    _syncDetails.value =
      _syncDetails.value.copy(
        lastSyncAtMs = now,
        localPlaylistsStatus = "$localCount playlists sent",
        spotifyPlaylistsStatus =
          if (spToken.isNotBlank()) "$spotifyCount playlists sent" else "Spotify not connected",
        episodesStatus = "${eps.size} episodes",
      )

    return JSONObject().apply {
      put("senderId", deviceId)
      put("senderName", deviceName)
      put("sentAtMs", now)
      put("localPlaylists", localPlaylistsArr)
      put("spotifyPlaylists", spotifyPlaylistsArr)
      put("episodes", JSONArray().apply { eps.forEach { put(episodeToJson(it)) } })
    }
  }

  private suspend fun applyIncomingSyncBundle(obj: JSONObject, auth: Authorization) {
    if (!isAuthorized(auth)) throw LibrarySyncPageError(403)
    val now = System.currentTimeMillis()

    val localArr = obj.optJSONArray("localPlaylists")
    var mergedPlaylists = 0
    if (localArr != null && localArr.length() > 0) {
      val db = database ?: throw LibrarySyncPageError(503)
      db.withTransaction {
        val bookmarkedAt = LocalDateTime.now()
        val existing =
          localPlaylistsForSync()
            .filterNot {
              it.id == PlaylistEntity.LIKED_PLAYLIST_ID ||
                it.id == PlaylistEntity.DOWNLOADED_PLAYLIST_ID
            }
            .toMutableList()
        for (i in 0 until localArr.length()) {
          if (!isAuthorized(auth)) throw LibrarySyncPageError(403)
          val plObj = localArr.optJSONObject(i) ?: continue
          val title = plObj.optString("title").trim()
          if (title.isBlank()) continue
          val playlist =
            existing.firstOrNull { it.name.equals(title, ignoreCase = true) }
              ?: PlaylistEntity(
                  id = PlaylistEntity.generatePlaylistId(),
                  name = title,
                  thumbnailUrl = plObj.optString("thumbnail").takeIf { it.isNotBlank() },
                  bookmarkedAt = bookmarkedAt,
                  isLocal = true,
                )
                .also {
                  insert(it)
                  existing.add(it)
                }
          if (playlist.bookmarkedAt == null) {
            // An older sync may have stored the playlist without making it visible in Library.
            update(playlist.copy(bookmarkedAt = bookmarkedAt))
          }

          val tracksArr = plObj.optJSONArray("tracks")
          if (tracksArr != null) {
            val current = playlistSongMaps(playlist.id, from = 0)
            val existingIds = current.map { it.songId }.toMutableSet()
            var position = (current.lastOrNull()?.position ?: -1) + 1
            val songs = mutableListOf<SongEntity>()
            val maps = mutableListOf<PlaylistSongMap>()
            for (j in 0 until tracksArr.length()) {
              currentCoroutineContext().ensureActive()
              if (!isAuthorized(auth)) throw LibrarySyncPageError(403)
              val track = tracksArr.optJSONObject(j) ?: continue
              val id = track.optString("videoId")
              if (id.isBlank() || !existingIds.add(id)) continue
              songs.add(
                SongEntity(
                  id = id,
                  title = track.optString("title"),
                  duration = track.optInt("durationSec", 0),
                  thumbnailUrl = track.optString("thumbnail").takeIf { it.isNotBlank() },
                ),
              )
              maps.add(
                PlaylistSongMap(playlistId = playlist.id, songId = id, position = position++),
              )
            }
            if (songs.isNotEmpty()) {
              insertSongs(songs)
              insertPlaylistSongs(maps)
            }
          }
          mergedPlaylists++
        }
        if (!isAuthorized(auth)) throw LibrarySyncPageError(403)
      }
    }

    if (!isAuthorized(auth)) throw LibrarySyncPageError(403)
    val eps = parseEpisodes(obj.optJSONArray("episodes"))
    if (eps.isNotEmpty()) {
      mergeRemoteEpisodes(eps)
    }

    _syncDetails.value =
      _syncDetails.value.copy(
        lastSyncAtMs = now,
        localPlaylistsStatus =
          if (mergedPlaylists > 0) "$mergedPlaylists playlists merged"
          else _syncDetails.value.localPlaylistsStatus,
        episodesStatus = "${localEpisodes().size} episodes synced",
      )
    appendSyncLog("Synced with ${obj.optString("senderName").ifBlank { "Desktop" }}")
  }

  private fun appendSyncLog(message: String) {
    val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    val line = "[${fmt.format(Date())}] $message"
    _syncLogs.value = (listOf(line) + _syncLogs.value).take(20)
  }
}
