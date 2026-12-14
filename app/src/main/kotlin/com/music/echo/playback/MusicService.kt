@file:Suppress("DEPRECATION")

package echo.music.iad1tya.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.SQLException
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import android.net.ConnectivityManager
import android.os.Binder
import android.os.Build
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.datastore.preferences.core.edit
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Player.EVENT_POSITION_DISCONTINUITY
import androidx.media3.common.Player.EVENT_TIMELINE_CHANGED
import androidx.media3.common.Player.REPEAT_MODE_ALL
import androidx.media3.common.Player.REPEAT_MODE_OFF
import androidx.media3.common.Player.REPEAT_MODE_ONE
import androidx.media3.common.Player.STATE_IDLE
import androidx.media3.common.Timeline
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.cronet.CronetDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlaybackStats
import androidx.media3.exoplayer.analytics.PlaybackStatsListener
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.music.echo.spotify.SpotifyQueue
import com.music.innertube.YouTube
import com.music.innertube.models.IpVersion
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.response.PlayerResponse
import com.music.innertube.pages.PodcastPage
import dagger.hilt.android.AndroidEntryPoint
import echo.music.dsp.audio.AutomixDuckAudioProcessor
import echo.music.dsp.audio.CustomEqualizerAudioProcessor
import echo.music.dsp.audio.ReverbPreset
import echo.music.dsp.audio.SpatialReverbAudioProcessor
import echo.music.dsp.audio.StereoWidenerAudioProcessor
import echo.music.dsp.controller.DspController
import echo.music.dsp.data.EQProfileRepository
import echo.music.iad1tya.MainActivity
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.AudioNormalizationKey
import echo.music.iad1tya.constants.AudioOffload
import echo.music.iad1tya.constants.AudioQuality
import echo.music.iad1tya.constants.AutoDownloadOnListenKey
import echo.music.iad1tya.constants.AutoDownloadOnLikeKey
import echo.music.iad1tya.constants.AutoDownloadLimitKey
import echo.music.iad1tya.constants.AutoLoadMoreKey
import echo.music.iad1tya.constants.AutoSkipNextOnErrorKey
import echo.music.iad1tya.constants.AutomixCrossfadeKey
import echo.music.iad1tya.constants.CrossfadeDurationKey
import echo.music.iad1tya.constants.CrossfadeEnabledKey
import echo.music.iad1tya.constants.CrossfadeManualSkipKey
import echo.music.iad1tya.constants.CrossfadeGaplessKey
import echo.music.iad1tya.constants.CrossmixLengthKey
import echo.music.iad1tya.playback.smart.CrossmixLength
import echo.music.iad1tya.playback.smart.CrossmixPlanner
import echo.music.iad1tya.constants.DisableLoadMoreWhenRepeatAllKey
import echo.music.iad1tya.constants.DiscordTokenKey
import echo.music.iad1tya.constants.DspReverbPresetKey
import echo.music.iad1tya.constants.DspReverbRoomSizeKey
import echo.music.iad1tya.constants.DspReverbWetKey
import echo.music.iad1tya.constants.DspSpatial8dDepthKey
import echo.music.iad1tya.constants.DspSpatial8dEnabledKey
import echo.music.iad1tya.constants.DspSpatial8dSpeedKey
import echo.music.iad1tya.constants.JioSaavnSourceEnabledKey
import echo.music.iad1tya.constants.MonochromeSourceEnabledKey
import echo.music.iad1tya.data.sources.extra.ExtraAudioSources
import echo.music.iad1tya.constants.EnableBitPerfectUsbDacKey
import echo.music.iad1tya.constants.EnableDiscordRPCKey
import echo.music.iad1tya.constants.EnableLastFMScrobblingKey
import echo.music.iad1tya.constants.ForceOpusKey
import echo.music.iad1tya.constants.HideExplicitKey
import echo.music.iad1tya.constants.HideVideoSongsKey
import echo.music.iad1tya.constants.HistoryDuration
import echo.music.iad1tya.constants.IpVersionKey
import echo.music.iad1tya.constants.LastFMSessionKey
import echo.music.iad1tya.constants.LastFMUseNowPlaying
import echo.music.iad1tya.constants.LastFMUseSendLikes
import echo.music.iad1tya.constants.MediaSessionConstants
import echo.music.iad1tya.constants.MediaSessionConstants.CommandToggleLike
import echo.music.iad1tya.constants.MediaSessionConstants.CommandToggleRepeatMode
import echo.music.iad1tya.constants.MediaSessionConstants.CommandToggleShuffle
import echo.music.iad1tya.constants.MediaSessionConstants.CommandToggleStartRadio
import echo.music.iad1tya.constants.PauseListenHistoryKey
import echo.music.iad1tya.constants.PauseOnMute
import echo.music.iad1tya.constants.PersistentQueueKey
import echo.music.iad1tya.constants.PersistentShuffleAcrossQueuesKey
import echo.music.iad1tya.constants.PlayerVolumeKey
import echo.music.iad1tya.constants.ScreenOffVolumeKeyControlsKey
import echo.music.iad1tya.constants.PreferExtensionAudioKey
import echo.music.iad1tya.constants.PreferredAudioAddonIdKey
import echo.music.iad1tya.constants.PreloadLyricsEnabledKey
import echo.music.iad1tya.constants.PreloadNextSongEnabledKey
import echo.music.iad1tya.constants.PreloadNextSongLimitKey
import echo.music.iad1tya.constants.PreventDuplicateTracksInQueueKey
import echo.music.iad1tya.constants.RememberShuffleAndRepeatKey
import echo.music.iad1tya.constants.RepeatModeKey
import echo.music.iad1tya.constants.ResumeOnBluetoothConnectKey
import echo.music.iad1tya.constants.ShowLyricsKey
import echo.music.iad1tya.constants.ShuffleModeKey
import echo.music.iad1tya.constants.ShufflePlaylistFirstKey
import echo.music.iad1tya.constants.SimilarContent
import echo.music.iad1tya.constants.SkipSilenceInstantKey
import echo.music.iad1tya.constants.SkipSilenceKey
import echo.music.iad1tya.constants.SpatialAudioKey
import echo.music.iad1tya.constants.StopMusicOnTaskClearKey
import echo.music.iad1tya.db.MusicDatabase
import echo.music.iad1tya.db.entities.BeatInfoEntity
import echo.music.iad1tya.db.entities.Event
import echo.music.iad1tya.db.entities.FormatEntity
import echo.music.iad1tya.db.entities.LyricsEntity
import echo.music.iad1tya.db.entities.RelatedSongMap
import echo.music.iad1tya.db.entities.Song
import echo.music.iad1tya.di.DownloadCache
import echo.music.iad1tya.di.PlayerCache
import echo.music.iad1tya.echomusic.updater.downloadmanager.EchoNotificationProvider
import echo.music.iad1tya.extensions.SilentHandler
import echo.music.iad1tya.extensions.collect
import echo.music.iad1tya.extensions.collectLatest
import echo.music.iad1tya.extensions.currentMetadata
import echo.music.iad1tya.extensions.findNextMediaItemById
import echo.music.iad1tya.extensions.mediaItems
import echo.music.iad1tya.extensions.metadata
import echo.music.iad1tya.extensions.setOffloadEnabled
import echo.music.iad1tya.extensions.toEnum
import echo.music.iad1tya.extensions.toMediaItem
import echo.music.iad1tya.generate.SongPlayStatsRepository
import echo.music.iad1tya.lyrics.LyricsHelper
import echo.music.iad1tya.models.PersistPlayerState
import echo.music.iad1tya.models.PersistQueue
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.musicflow.MusicFlowQueue
import echo.music.iad1tya.playback.audio.BeatAnalyzer
import echo.music.iad1tya.playback.audio.SilenceDetectorAudioProcessor
import echo.music.iad1tya.playback.queues.EmptyQueue
import echo.music.iad1tya.playback.queues.ListQueue
import echo.music.iad1tya.playback.queues.Queue
import echo.music.iad1tya.playback.queues.YouTubePlaylistQueue
import echo.music.iad1tya.playback.queues.YouTubeQueue
import echo.music.iad1tya.playback.queues.filterExplicit
import echo.music.iad1tya.playback.queues.filterVideoSongs
import echo.music.iad1tya.ui.screens.settings.DiscordPresenceManager
import echo.music.iad1tya.utils.CoilBitmapLoader
import echo.music.iad1tya.utils.NetworkConnectivityObserver
import echo.music.iad1tya.utils.PodcastProgress
import echo.music.iad1tya.utils.ScrobbleManager
import echo.music.iad1tya.utils.YTPlayerUtils
import echo.music.iad1tya.utils.YTPlayerUtils.PlaybackData
import echo.music.iad1tya.utils.dataStore
import echo.music.iad1tya.utils.get
import echo.music.iad1tya.utils.isLocalMediaId
import echo.music.iad1tya.utils.reportException
import echo.music.iad1tya.widget.EchoMusicWidgetManager
import echo.music.iad1tya.widget.MusicWidgetReceiver
import echo.music.iad1tya.widget.WidgetQueueItem
import echo.music.iad1tya.widget.resolveWidgetTrackDisplay
import echo.music.usbaudio.UsbAudioDriver
import echo.music.usbaudio.UsbDacAudioSink
import echo.music.usbaudio.UsbDacManager
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.chromium.net.CronetEngine
import timber.log.Timber

private const val INSTANT_SILENCE_SKIP_STEP_MS = 15_000L
private const val INSTANT_SILENCE_SKIP_SETTLE_MS = 350L

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@androidx.annotation.OptIn(UnstableApi::class)
@AndroidEntryPoint
class MusicService : MediaLibraryService(), Player.Listener, PlaybackStatsListener.Callback {
  @Inject lateinit var database: MusicDatabase
  @Inject lateinit var downloadUtil: DownloadUtil
  @Inject lateinit var extensionManager: com.music.echo.extensions.ExtensionManager

  @Inject lateinit var lyricsHelper: echo.music.iad1tya.lyrics.LyricsHelper

  @Inject lateinit var syncUtils: echo.music.iad1tya.utils.SyncUtils

  @Inject lateinit var mediaLibrarySessionCallback: MediaLibrarySessionCallback

  @Inject lateinit var dspController: DspController

  @Inject lateinit var eqProfileRepository: EQProfileRepository

  @Inject lateinit var widgetManager: echo.music.iad1tya.widget.EchoMusicWidgetManager

  @Inject
  lateinit var listenTogetherManager: echo.music.iad1tya.listentogether.ListenTogetherManager

  @Inject lateinit var songPlayStatsRepository: SongPlayStatsRepository

  @Inject lateinit var navidromeRepository: com.music.echo.cloud.NavidromeRepository

  @Inject lateinit var jellyfinRepository: com.music.echo.cloud.JellyfinRepository

  private var trackedMediaItem: MediaItem? = null
  private var trackedDurationMs: Long = 0L
  private var trackedAccumulatedPlayMs: Long = 0L
  private var trackedPlayStartTs: Long = 0L

  /** Resolves and embeds the current cover; cancelled when the track changes. */
  private val sessionBitmapLoader by lazy { CoilBitmapLoader(this, scope) }

  private lateinit var audioManager: AudioManager
  // Wi-Fi Lock: Prevents modern Wi-Fi 6/7 routers from putting the Wi-Fi chip into
  // low-power sleep mode while music is actively streaming in the background.
  // Without this, the router's power-saving protocol (Target Wake Time) causes
  // packet delays, leading to audio buffering or playback stopping after the screen turns off.
  private var wifiLock: android.net.wifi.WifiManager.WifiLock? = null
  private var audioFocusRequest: AudioFocusRequest? = null
  private var lastAudioFocusState = AudioManager.AUDIOFOCUS_NONE
  private var wasPlayingBeforeAudioFocusLoss = false
  private var hasAudioFocus = false
  private var reentrantFocusGain = false
  private var wasPlayingBeforeVolumeMute = false
  private var isPausedByVolumeMute = false
  var preferredDeviceId: Int? = null
    private set

  val usbAudioDriver by lazy { UsbAudioDriver() }
  val usbDacManager by lazy {
    UsbDacManager(this, usbAudioDriver).apply {
      onDeviceDetachedCallback = {
        if (isBitPerfectEnabled) {
          player.pause()
        }
      }
    }
  }

  @Volatile private var isBitPerfectEnabled = false

  private var crossfadeEnabled = false
  /** "Smooth transition on manual skip": only effective while crossfade itself is on. */
  private var crossfadeManualSkip = false
  private var skipFadeJob: Job? = null
  /** The skip waiting on a running fade-out; null once it ran or was dropped. */
  private var pendingSkip: (() -> Unit)? = null
  /** Whether the pending skip goes forward, and the song it is expected to land on. */
  private var skipFadePendingNext = false
  private var skipFadePendingTarget = C.INDEX_UNSET
  /** True while one of our own Next/Previous skips runs, so its transition isn't a queue pick. */
  private var inOwnSkip = false
  private var crossfadeDuration = 5000f
  private var crossfadeGapless = true
  private var crossfadeTriggerJob: Job? = null
  private val preArmManager by lazy {
    echo.music.iad1tya.playback.crossfade.AdaptivePreArmManager()
  }

  private var automixEnabled = false
  private var activeAutomixPlan: AutomixPlan? = null

  /** A secondary player buffered ahead of the trigger so the blend doesn't cold-start. */
  private data class PrebufferedTransition(
    val player: ExoPlayer,
    val plan: AutomixPlan?,
    val targetMediaId: String,
    val prepStartTimeMs: Long = System.currentTimeMillis(),
  )

  private var prebuffered: PrebufferedTransition? = null
  private val analysisDataSourceFactory by lazy { createAnalysisDataSourceFactory() }
  private val beatAnalysisJobs =
    java.util.Collections.synchronizedMap(mutableMapOf<String, BeatAnalysisHandle>())
  private val immediateBeatAnalysisMutex = kotlinx.coroutines.sync.Mutex()
  private val lookaheadBeatAnalysisMutex = kotlinx.coroutines.sync.Mutex()

  private enum class BeatAnalysisPriority {
    IMMEDIATE,
    LOOKAHEAD,
  }

  private data class BeatAnalysisHandle(
    val priority: BeatAnalysisPriority,
    val job: Job,
  )

  // Single generous budget for both priorities: a lookahead fetch can be promoted to
  // immediate mid-download (see maybeAnalyzeBeat), so it must not have been started on a
  // shorter deadline that expires right when the track finally needs its beat data.
  private fun beatAnalysisTimeoutMs(priority: BeatAnalysisPriority): Long = 45_000L

  private data class AutomixPair(
    val currentId: String,
    val nextId: String,
  )

  /** Beat-aligned transition computed from cached BeatInfoEntity of both tracks. */
  private data class AutomixPlan(
    val currentId: String,
    val nextId: String,
    val triggerTimeMs: Long,
    val incomingStartMs: Long,
    val tempoRatio: Float,
    /** Harmonic correction on the incoming track's pitch, capped at ±3 semitones. */
    val pitchRatio: Float = 1f,
    /** DJ blend length: 16 beats of the outgoing track, clamped to sane bounds. */
    val overlapMs: Long,
  )

  private data class AutomixPlanResult(
    val plan: AutomixPlan?,
    val pairAnalyzed: Boolean,
  )

  /** Live state of the automix engine, surfaced in the player debug overlay. */
  data class AutomixDebugInfo(
    val status: String,
    val outBpm: Float? = null,
    val outConfidence: Float? = null,
    val outMixOutMs: Long? = null,
    val inBpm: Float? = null,
    val inConfidence: Float? = null,
    val inMixInMs: Long? = null,
    val triggerTimeMs: Long? = null,
    val incomingStartMs: Long? = null,
    val tempoRatio: Float? = null,
  )

  val automixDebugInfo = MutableStateFlow<AutomixDebugInfo?>(null)

  private val secondaryPlayerListener =
    object : Player.Listener {
      override fun onPlayerError(error: PlaybackException) {
        Timber.tag(TAG).e(error, "Secondary player error")
        secondaryPlayer?.stop()
        secondaryPlayer?.clearMediaItems()
        secondaryPlayer = null
      }
    }

  private var scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
  private val autoDownloadMutex = Mutex()
  private val pendingAutoDownloads = mutableSetOf<String>()
  /** Retries scheduled per liked song whose automatic download failed; only touched by its collector. */
  private val likedAutoDownloadRetryAttempts = mutableMapOf<String, Int>()
  /** Song IDs with a retry currently waiting or running; main-thread only, like the collector. */
  private val pendingLikedAutoDownloadRetries = mutableSetOf<String>()
  private val maxLikedAutoDownloadRetries = 3
  private val likedAutoDownloadRetryBaseDelayMs = 30_000L

  private val binder = MusicBinder()

  inner class MusicBinder : Binder() {
    val service: MusicService
      get() = this@MusicService
  }

  private lateinit var connectivityManager: ConnectivityManager
  lateinit var connectivityObserver: NetworkConnectivityObserver
  val waitingForNetworkConnection = MutableStateFlow(false)
  private val isNetworkConnected = MutableStateFlow(false)

  private lateinit var audioQuality: echo.music.iad1tya.constants.AudioQuality
  private lateinit var ipVersion: IpVersion

  fun getEffectiveAudioQuality(): echo.music.iad1tya.constants.AudioQuality {
    val dataSaver = runCatching {
      dataStore.get(echo.music.iad1tya.constants.DataSaverEnabledKey, false)
    }
      .getOrDefault(false)
    if (dataSaver) return echo.music.iad1tya.constants.AudioQuality.LOW

    val isMetered = runCatching { connectivityManager.isActiveNetworkMetered }.getOrDefault(false)
    val wifiQuality =
      dataStore
        .get(echo.music.iad1tya.constants.AudioQualityWifiKey)
        .toEnum(echo.music.iad1tya.constants.AudioQuality.LOSSLESS)
    val cellularQuality =
      dataStore
        .get(echo.music.iad1tya.constants.AudioQualityCellularKey)
        .toEnum(echo.music.iad1tya.constants.AudioQuality.MEDIUM)

    return if (isMetered) cellularQuality else wifiQuality
  }

  private val activeQueueState = MutableStateFlow<Queue>(EmptyQueue)
  val activeQueue: StateFlow<Queue> = activeQueueState.asStateFlow()
  private var pauseAtEndOwner: Queue? = null
  private var currentQueue: Queue
    get() = activeQueueState.value
    set(value) {
      if (pauseAtEndOwner != null && value !== pauseAtEndOwner) {
        pauseAtEndOwner = null
        player.pauseAtEndOfMediaItems = false
      }
      activeQueueState.value = value
    }

  /**
   * Title of the current queue (e.g. the radio mix). Mirrored into the player's playlist metadata
   * so Android Auto shows it on the queue screen; without it a started radio gave no visible
   * feedback in the car.
   */
  var queueTitle: String? = null
    set(value) {
      field = value
      if (!::player.isInitialized) return
      val update = {
        player.playlistMetadata =
          androidx.media3.common.MediaMetadata.Builder().setTitle(value).build()
      }
      if (android.os.Looper.myLooper() == player.applicationLooper) update()
      else android.os.Handler(player.applicationLooper).post(update)
    }

  val currentMediaMetadata = MutableStateFlow<echo.music.iad1tya.models.MediaMetadata?>(null)
  private val currentSong =
    currentMediaMetadata
      .flatMapLatest { mediaMetadata -> database.song(mediaMetadata?.id) }
      .stateIn(scope, SharingStarted.Lazily, null)
  private val currentFormat = currentMediaMetadata.flatMapLatest { mediaMetadata ->
    database.format(mediaMetadata?.id)
  }

  lateinit var playerVolume: MutableStateFlow<Float>
  val isMuted = MutableStateFlow(false)

  private fun restorePlayerVolume(volume: Float): Float =
    if (volume.isNaN() || volume <= 0f) 1f else volume.coerceAtMost(1f)

  fun toggleMute() {
    val newMutedState = !isMuted.value
    isMuted.value = newMutedState

    player.volume = if (newMutedState) 0f else playerVolume.value
    if (::player.isInitialized) {
      updateWidgetUI(player.isPlaying)
    }
  }

  fun setMuted(muted: Boolean) {
    isMuted.value = muted

    player.volume = if (muted) 0f else playerVolume.value
    if (::player.isInitialized) {
      updateWidgetUI(player.isPlaying)
    }
  }

  fun setPreferredAudioDevice(deviceId: Int?) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
      val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
      val deviceInfo = devices.find { it.id == deviceId }
      player.setPreferredAudioDevice(deviceInfo)
      preferredDeviceId = deviceId
    }
  }

  lateinit var sleepTimer: SleepTimer

  @Inject @PlayerCache lateinit var playerCache: SimpleCache

  @Inject @DownloadCache lateinit var downloadCache: SimpleCache

  lateinit var player: ExoPlayer
    private set

  private var secondaryPlayer: ExoPlayer? = null
  private var fadingPlayer: ExoPlayer? = null
  val isCrossfading = MutableStateFlow(false)
  val isAutomixing = MutableStateFlow(false)
  private var crossfadeJob: Job? = null

  private lateinit var mediaSession: MediaLibrarySession
  private val sessionLyricInfo = SessionLyricInfo()
  private var isSessionReleased = false
  private var screenOffVolumeKeyController: ScreenOffVolumeKeyController? = null

  private fun releaseMediaSessionSafely() {
    if (::mediaSession.isInitialized && !isSessionReleased) {
      isSessionReleased = true
      runCatching { mediaSession.release() }
    }
  }

  private val playerInitialized = MutableStateFlow(false)
  val isPlayerReady: kotlinx.coroutines.flow.StateFlow<Boolean> = playerInitialized.asStateFlow()
  private var queueRestored = false

  private val _playerFlow = MutableStateFlow<ExoPlayer?>(null)
  val playerFlow = _playerFlow.asStateFlow()

  private val playerSilenceProcessors = HashMap<Player, SilenceDetectorAudioProcessor>()
  private val playerDuckProcessors = HashMap<Player, AutomixDuckAudioProcessor>()
  private val playerStereoWideners = HashMap<Player, StereoWidenerAudioProcessor>()
  private val playerEqProcessors = HashMap<Player, CustomEqualizerAudioProcessor>()
  private val cutoffGuard = PlaybackCutoffGuard()

  private val instantSilenceSkipEnabled = MutableStateFlow(false)

  private var isAudioEffectSessionOpened = false
  private var loudnessEnhancer: LoudnessEnhancer? = null
  // Holds the outgoing track's enhancer alive through the crossfade so its normalization
  // isn't stripped mid-fade (which would make a heavily-cut track jump louder as it fades).
  private var fadingLoudnessEnhancer: LoudnessEnhancer? = null
  private var lastPresenceToken: String? = null

  private var lastPlaybackSpeed = 1.0f
  private var discordUpdateJob: kotlinx.coroutines.Job? = null

  private var scrobbleManager: ScrobbleManager? = null

  private var listenBrainzEnabled = false
  private var listenBrainzToken = ""
  private var listenBrainzCurrentStartTs: Long = 0L
  private var listenBrainzCurrentMediaId: String? = null

  // Cached playback preferences kept in sync with DataStore.
  private var cachedRepeatMode: Int = REPEAT_MODE_OFF
  private var cachedShuffleEnabled: Boolean = false
  private var cachedPreloadEnabled: Boolean = true
  private var cachedPreloadLimit: Int = 1
  private var cachedPreloadLyrics: Boolean = true

  val automixItems = MutableStateFlow<List<MediaItem>>(emptyList())

  private var originalQueueSize: Int = 0
  private var queueGeneration = 0L
  private var loadMoreJob: Job? = null
  /** Queue [loadMoreJob] is loading the next page of. */
  private var loadMoreQueue: Queue? = null

  private var consecutivePlaybackErr = 0
  private var retryJob: Job? = null
  private var retryCount = 0
  private var silenceSkipJob: Job? = null

  private val songUrlCache = ConcurrentHashMap<String, ResolvedStream>()

  private val bypassCacheForQualityChange = mutableSetOf<String>()

  /**
   * When the addon's file host last answered 429/503, "too many requests right now". Prefetching
   * pauses so it does not keep the host pacing us; the song being played is not affected (a
   * failing one plays from YouTube, see [AddonFallbackDataSource]).
   */
  @Volatile private var lastAddonRateLimitAtMs = 0L
  /** Per-song 429/503 attempts: server pacing must not count as a broken song. */
  private val rateLimitRetryCount = mutableMapOf<String, Int>()
  /** Seeks and track changes rebuffer by design; only stalls after them count. */
  @Volatile private var lastPlaybackJumpAtMs = 0L
  /** Whether the current song has played since it started or was seeked. */
  @Volatile private var readySinceJump = false

  /** Songs whose addon stream failed: they play from YouTube for a while. */
  private val addonFallbackUntil = java.util.concurrent.ConcurrentHashMap<String, Long>()

  /** The source each song was last resolved to, as the player's data source sees it. */
  private val resolvedFromAddon = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

  /** When playback recently stalled in the middle of an addon stream. */
  private val addonStallTimes = java.util.concurrent.ConcurrentLinkedDeque<Long>()

  /** Until when lossless is paused after repeated stalls. */
  @Volatile private var losslessPausedUntilMs = 0L

  /** When the last stall was counted: one buffering episode counts once. */
  @Volatile private var lastStallCountedAtMs = 0L

  /** When each song's addon stream was resolved: its load timeout starts there. */
  private val addonStreamOpenedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

  /** Songs whose addon lookup is still running: the load timeout covers it too. */
  private val pendingAddonLookups = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

  /**
   * Whether [mediaId] may use the addon: not for a song whose addon stream just failed. A 429 on
   * one song says nothing about the next one, so it no longer turns the addon off for every song.
   */
  private fun addonAllowedFor(mediaId: String): Boolean {
    val until = addonFallbackUntil[mediaId] ?: return true
    if (until > System.currentTimeMillis()) return false
    addonFallbackUntil.remove(mediaId)
    return true
  }

  /**
   * Whether lossless suits the connection now. "Lossless" chosen in the settings always gets it.
   * Otherwise, two checks:
   * - the bandwidth Android estimates for the network, from its type and signal: below
   *   [LOSSLESS_MIN_LINK_KBPS] songs come from YouTube. The player's own throughput measure is
   *   not used: while songs play from YouTube it only sees YouTube's small requests, so it stayed
   *   under any lossless threshold and every song kept playing as Opus;
   * - how lossless actually plays: a FLAC taking a moment to start is expected and does not
   *   count, but after [ADDON_STALLS_TO_PAUSE] stalls within [ADDON_STALL_WINDOW_MS], songs come
   *   from YouTube for [ADDON_STALL_COOLDOWN_MS], then lossless is tried again.
   */
  private fun losslessFitsNetwork(quality: echo.music.iad1tya.constants.AudioQuality): Boolean {
    if (quality == echo.music.iad1tya.constants.AudioQuality.LOSSLESS) return true
    val linkKbps = networkLinkKbps()
    if (linkKbps != null && linkKbps < LOSSLESS_MIN_LINK_KBPS) return false
    return !losslessPausedForStalls()
  }

  /** Android's downstream bandwidth estimate for the active network, when it has one. */
  private fun networkLinkKbps(): Int? =
    runCatching {
        connectivityManager
          .getNetworkCapabilities(connectivityManager.activeNetwork)
          ?.linkDownstreamBandwidthKbps
          ?.takeIf { it > 0 }
      }
      .getOrNull()

  /**
   * The pause has its own deadline: computed from the stall window, it ended as soon as the
   * first of the two stalls left the window, which could be a second after it started.
   */
  private fun losslessPausedForStalls(): Boolean = System.currentTimeMillis() < losslessPausedUntilMs

  private fun recordAddonStall(now: Long) {
    lastStallCountedAtMs = now
    addonStallTimes.addLast(now)
    while (addonStallTimes.peekFirst()?.let { now - it > ADDON_STALL_WINDOW_MS } == true) {
      addonStallTimes.pollFirst()
    }
    if (addonStallTimes.size >= ADDON_STALLS_TO_PAUSE) {
      losslessPausedUntilMs = now + ADDON_STALL_COOLDOWN_MS
      addonStallTimes.clear()
    }
  }

  /** Songs that exist only in an addon or a server: there is no YouTube stream to fall back to. */
  private fun hasYouTubeFallback(mediaId: String): Boolean =
    !mediaId.startsWith("addon_") &&
      !mediaId.startsWith("navidrome_") &&
      !mediaId.startsWith("jellyfin_") &&
      !mediaId.isLocalMediaId()

  /**
   * Whether the last load of [mediaId] opened its addon stream. A cached addon link is not
   * enough: the player can be reading YouTube while a FLAC link is cached for the same song.
   */
  private fun isPlayingFromAddon(mediaId: String): Boolean = resolvedFromAddon[mediaId] == true

  /** [mediaId] plays from YouTube from now on, for [ADDON_FALLBACK_MS]. */
  private fun markAddonFailed(mediaId: String, paced: Boolean) {
    addonFallbackUntil[mediaId] = System.currentTimeMillis() + ADDON_FALLBACK_MS
    if (paced) noteAddonPacing()
    songUrlCache.keys.filter { it.startsWith("${mediaId}_") }.forEach { songUrlCache.remove(it) }
    resolvedFromAddon.remove(mediaId)
  }

  /**
   * The addon stream of [mediaId] failed past its start: the song reloads where it is, and
   * resolves to YouTube. A seek is not enough: the song keeps its FLAC reader, which cannot read
   * YouTube's format. Stopping the player rebuilt it, but Android Auto took the stop for the end
   * of playback and closed its player. The song is instead replaced in the queue by the same item
   * under a new address, which makes the player build a new reader without stopping. Its cached
   * FLAC bytes are dropped when the YouTube stream claims the cache.
   */
  private fun fallBackToYouTube(mediaId: String, paced: Boolean, reason: String? = null) {
    android.util.Log.i(
      "ExtensionManager",
      "Addon stream of $mediaId failed (paced=$paced${reason?.let { ", $it" } ?: ""}): playing it from YouTube",
    )
    markAddonFailed(mediaId, paced)
    retryJob?.cancel()
    retryJob =
      scope.launch(Dispatchers.Main) {
        if (!playerInitialized.value) return@launch
        val current = player.currentMediaItemIndex
        if (current == C.INDEX_UNSET) return@launch
        // The failing song is the current one or one read ahead, which with shuffle on can sit
        // anywhere in the queue. A song no longer in the queue needs nothing reloaded.
        val index =
          if (player.currentMediaItem?.mediaId == mediaId) current
          else nextOccurrence(mediaId) ?: return@launch
        val item = player.getMediaItemAt(index)
        val uri = item.localConfiguration?.uri ?: return@launch
        val reloaded =
          item.buildUpon()
            .setUri(
              uri.toString().replace(Regex("[?&]echo_reload=\\d+"), "").let { base ->
                base + (if ('?' in base) "&" else "?") + "echo_reload=${System.currentTimeMillis()}"
              }
            )
            .build()
        // Replacing an item gives it a new random place in the shuffle order: the order is read
        // from the timeline beforehand and put back, so the songs after it play as planned.
        val shuffleOrder = currentShuffleOrder()
        if (index == current) {
          val position = player.currentPosition
          reloadingMediaId = mediaId
          player.replaceMediaItem(index, reloaded)
          shuffleOrder?.let { runCatching { player.setShuffleOrder(it) } }
          player.seekTo(index, position)
        } else {
          player.replaceMediaItem(index, reloaded)
          shuffleOrder?.let { runCatching { player.setShuffleOrder(it) } }
        }
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
      }
  }

  /**
   * Where [mediaId] comes next, in the order the songs play: the player reads ahead in that order,
   * and the same song can be in the queue more than once.
   */
  private fun nextOccurrence(mediaId: String): Int? {
    val timeline = player.currentTimeline
    val current = player.currentMediaItemIndex
    var index = current
    repeat(timeline.windowCount) {
      index =
        timeline.getNextWindowIndex(index, Player.REPEAT_MODE_ALL, player.shuffleModeEnabled)
      if (index == C.INDEX_UNSET) return null
      if (index != current && player.getMediaItemAt(index).mediaId == mediaId) return index
    }
    return null
  }

  /** The player's shuffle order as it stands, read from the timeline; null with shuffle off. */
  private fun currentShuffleOrder(): androidx.media3.exoplayer.source.ShuffleOrder? {
    if (!player.shuffleModeEnabled) return null
    val timeline = player.currentTimeline
    if (timeline.isEmpty) return null
    val order = ArrayList<Int>(timeline.windowCount)
    var index = timeline.getFirstWindowIndex(true)
    while (index != C.INDEX_UNSET && order.size < timeline.windowCount) {
      order.add(index)
      index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
    }
    if (order.size != timeline.windowCount) return null
    return androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(
      order.toIntArray(),
      System.currentTimeMillis(),
    )
  }

  /** The addon host answered 429/503: prefetching pauses; playback asks for one file at a time. */
  private fun noteAddonPacing() {
    lastAddonRateLimitAtMs = System.currentTimeMillis()
  }

  /** A song being reloaded in place: its replacement is not a change of song nor a skip. */
  @Volatile private var reloadingMediaId: String? = null

  private fun isPacingResponse(e: Throwable?): Boolean {
    var cause = e
    while (cause != null) {
      if (cause is HttpDataSource.InvalidResponseCodeException) {
        return cause.responseCode == 429 || cause.responseCode == 503
      }
      cause = cause.cause
    }
    return false
  }

  /**
   * Plays a song from YouTube when its addon stream fails, without the player seeing the error:
   * an error reached Android Auto as "source error" and stopped playback there.
   *
   * At the start of a song nothing has been read, so the YouTube stream opens in its place right
   * away. Further in, the bytes already played are FLAC and cannot go on as another format: the
   * stream gets one retry a second later, unnoticed since the FLAC is buffered well ahead, then
   * the player reloads the song from YouTube where it is.
   */
  private inner class AddonFallbackDataSource(private val upstream: DataSource) : DataSource {
    private var spec: DataSpec? = null
    private var position = 0L
    /** Whether this source has opened before: its reader has then chosen the format. */
    private var opened = false
    /** Set once this load has been handed to YouTube: its FLAC bytes cannot be continued. */
    private var abandoned = false

    override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) =
      upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
      if (abandoned) throw java.io.IOException("Addon stream handed over to YouTube")
      spec = dataSpec
      position = dataSpec.position
      val length =
        try {
          upstream.open(dataSpec)
        } catch (e: java.io.IOException) {
          val mediaId = dataSpec.key
          if (mediaId == null || !isAddonFailure(mediaId, e)) throw e
          if (isPacingResponse(e)) noteAddonPacing()
          runCatching { upstream.close() }
          // In place only before the reader has chosen a format: a seek back to the start of a
          // song already playing keeps its FLAC reader, which cannot read YouTube's bytes.
          if (dataSpec.position == 0L && !opened) {
            openInPlace(mediaId, dataSpec, e)
          } else {
            retryAddon(mediaId, e, dataSpec) { upstream.open(dataSpec) }
          }
        }
      opened = true
      return length
    }

    /** At the very start of a song: a short retry if the host was pacing us, then YouTube. */
    private fun openInPlace(mediaId: String, dataSpec: DataSpec, error: java.io.IOException): Long {
      if (isPacingResponse(error)) {
        // A host pacing us often answers the same request a moment later: a FLAC taking a
        // second longer to start beats playing the song from YouTube.
        pause(0)
        try {
          return upstream.open(dataSpec)
        } catch (retry: java.io.IOException) {
          runCatching { upstream.close() }
          if (!isAddonFailure(mediaId, retry)) throw retry
          if (isPacingResponse(retry)) noteAddonPacing()
        }
      }
      android.util.Log.i(
        "ExtensionManager",
        "Addon stream of $mediaId failed to open (${error.message}): playing it from YouTube",
      )
      markAddonFailed(mediaId, isPacingResponse(error))
      return upstream.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
      if (abandoned) throw java.io.IOException("Addon stream handed over to YouTube")
      val n =
        try {
          upstream.read(buffer, offset, length)
        } catch (e: java.io.IOException) {
          val current = spec ?: throw e
          val mediaId = current.key
          if (mediaId == null || !isAddonFailure(mediaId, e)) throw e
          if (isPacingResponse(e)) noteAddonPacing()
          runCatching { upstream.close() }
          val consumed = position - current.position
          val rest =
            if (current.length == C.LENGTH_UNSET.toLong()) C.LENGTH_UNSET.toLong()
            else current.length - consumed
          val resumeAt = current.buildUpon().setPosition(position).setLength(rest).build()
          // The first read after reopening is part of the attempt: a stream reset right after
          // the reconnect is retried too, instead of reaching the player.
          retryAddon(mediaId, e, resumeAt) {
            upstream.open(resumeAt)
            upstream.read(buffer, offset, length)
          }
        }
      if (n > 0) position += n
      return n
    }

    /**
     * Retries [attempt] after short pauses, from the same addon stream; then hands the song
     * over to YouTube. A reopen that resolves to another source, its link having expired or the
     * addon no longer allowed, is handed over too: its bytes cannot continue a FLAC.
     */
    private fun <T> retryAddon(
      mediaId: String,
      firstError: java.io.IOException,
      resumeAt: DataSpec,
      attempt: () -> T,
    ): T {
      var error = firstError
      repeat(ADDON_MID_STREAM_RETRIES) { index ->
        pause(index)
        try {
          val result = attempt()
          if (resolvedFromAddon[mediaId] != true) {
            runCatching { upstream.close() }
            handOver(mediaId, java.io.IOException("Reopened from another source"), resumeAt)
          }
          return result
        } catch (retry: java.io.IOException) {
          if (abandoned) throw retry
          runCatching { upstream.close() }
          if (!isAddonFailure(mediaId, retry)) throw retry
          if (isPacingResponse(retry)) noteAddonPacing()
          error = retry
        }
      }
      handOver(mediaId, error, resumeAt)
    }

    private fun handOver(mediaId: String, error: java.io.IOException, resumeAt: DataSpec): Nothing {
      abandoned = true
      fallBackToYouTube(
        mediaId,
        isPacingResponse(error),
        "${error.javaClass.simpleName}: ${error.message} at byte ${resumeAt.position}",
      )
      throw error
    }

    private fun pause(attempt: Int) {
      try {
        Thread.sleep(ADDON_PACING_RETRY_MS * (attempt + 1))
      } catch (interrupted: InterruptedException) {
        Thread.currentThread().interrupt()
        throw java.io.InterruptedIOException("Canceled while waiting for the addon host")
      }
    }

    override fun getUri(): android.net.Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() = upstream.close()
  }

  /** An addon stream failing for a reason YouTube would not share: not a canceled load, nor no network. */
  private fun isAddonFailure(mediaId: String, e: java.io.IOException): Boolean =
    hasYouTubeFallback(mediaId) &&
      resolvedFromAddon[mediaId] == true &&
      !isCanceledLoad(e) &&
      isNetworkConnected.value

  /**
   * A load canceled by a seek or a song change, often wrapped by the HTTP source: not a failure
   * of the addon. A timeout is one, although it is an interruption too.
   */
  private fun isCanceledLoad(e: Throwable): Boolean {
    if (Thread.currentThread().isInterrupted) return true
    var cause: Throwable? = e
    while (cause != null) {
      if (cause is java.io.InterruptedIOException && cause !is java.net.SocketTimeoutException) {
        return true
      }
      cause = cause.cause
    }
    return false
  }

  /**
   * The player cache keeps a song's bytes under its media id whichever source they came from.
   * Lossless and YouTube bytes of one song must not mix: cached YouTube bytes kept playing in place
   * of the lossless stream, and a mix of both cannot be decoded. The cache records which source its
   * bytes came from, and they are dropped when the song now plays from the other. Entries older
   * than the record are judged by the format saved for the song.
   */
  private fun claimPlayerCache(
    mediaId: String,
    fromAddon: Boolean,
    savedCodec: String?,
    addonUrl: String? = null,
    quality: echo.music.iad1tya.constants.AudioQuality? = null,
  ) {
    // An addon cache also records which addon track it holds: once a better match replaces a
    // wrong one, its cached bytes would otherwise keep playing the wrong song.
    val wanted =
      if (fromAddon) {
        addonUrl?.substringBefore('?')?.let { "$CACHE_SOURCE_ADDON:$it" } ?: CACHE_SOURCE_ADDON
      } else {
        CACHE_SOURCE_YOUTUBE
      }
    runCatching {
      // YouTube bytes are cached under the media id whatever quality they were fetched at, so a
      // changed quality setting kept replaying the old bitrate. Drop them when the tier differs.
      val tier = if (!fromAddon) quality?.name else null
      val recordedTier =
        if (tier != null) {
          playerCache.getContentMetadata(mediaId).get(CACHE_QUALITY_KEY, null as String?)
        } else {
          null
        }
      if (
        tier != null &&
          isYoutubeCacheStale(recordedTier, tier) &&
          playerCache.getCachedSpans(mediaId).isNotEmpty()
      ) {
        Timber.tag(TAG).i("Dropping $recordedTier cache of $mediaId: quality is now $tier")
        playerCache.removeResource(mediaId)
      }
      // Bytes cached before the tier was recorded stay untagged: their tier is unknown, so the
      // record must not claim the requested one for them. This runs after the source check, which
      // can empty the cache, so bytes fetched next are tagged.
      fun recordTier() {
        if (tier != null && (recordedTier != null || playerCache.getCachedSpans(mediaId).isEmpty())) {
          playerCache.applyContentMetadataMutations(
            mediaId,
            androidx.media3.datasource.cache.ContentMetadataMutations().set(CACHE_QUALITY_KEY, tier),
          )
        }
      }
      val recorded = playerCache.getContentMetadata(mediaId).get(CACHE_SOURCE_KEY, null as String?)
      val cached = playerCache.getCachedSpans(mediaId).isNotEmpty()
      // A FLAC without a seek table can only be seeked when its length is known: cached bytes
      // stored without it made every seek restart the song.
      if (
        fromAddon &&
          cached &&
          androidx.media3.datasource.cache.ContentMetadata.getContentLength(
            playerCache.getContentMetadata(mediaId),
          ) == C.LENGTH_UNSET.toLong()
      ) {
        Timber.tag(TAG).i("Dropping cached head of $mediaId: its length is unknown")
        playerCache.removeResource(mediaId)
      } else if (recorded == wanted) {
        recordTier()
        return
      }
      val previous =
        recorded
          ?: savedCodec?.let {
            if (it.equals("flac", true) || it.equals("alac", true)) CACHE_SOURCE_ADDON
            else CACHE_SOURCE_YOUTUBE
          }
      if (cached && previous != wanted && playerCache.getCachedSpans(mediaId).isNotEmpty()) {
        Timber.tag(TAG).i("Dropping $previous cache of $mediaId: it now plays from $wanted")
        playerCache.removeResource(mediaId)
      }
      playerCache.applyContentMetadataMutations(
        mediaId,
        androidx.media3.datasource.cache.ContentMetadataMutations().set(CACHE_SOURCE_KEY, wanted),
      )
      recordTier()
    }
      .onFailure { Timber.tag(TAG).w(it, "Could not mark the cache source of $mediaId") }
  }

  private var currentMediaIdRetryCount = mutableMapOf<String, Int>()
  private val MAX_RETRY_PER_SONG = 3
  private val RETRY_DELAY_MS = 1000L

  private val recentlyFailedSongs = mutableSetOf<String>()
  private var failedSongsClearJob: Job? = null

  var castConnectionHandler: CastConnectionHandler? = null
    private set

  private val screenStateReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
          Intent.ACTION_SCREEN_OFF -> {
            screenOffVolumeKeyController?.update(
              playWhenReady = player.playWhenReady,
              playbackState = player.playbackState,
            )
            if (!player.isPlaying) {
              scope.launch(Dispatchers.IO) { DiscordPresenceManager.stop() }
            }
          }
          Intent.ACTION_SCREEN_ON -> {
            screenOffVolumeKeyController?.update(
              playWhenReady = player.playWhenReady,
              playbackState = player.playbackState,
            )
            if (player.isPlaying) {
              scope.launch { currentSong.value?.let { song -> ensurePresenceManager() } }
            }
          }
        }
      }
    }

  private val audioDeviceCallback =
    object : AudioDeviceCallback() {
      override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
        super.onAudioDevicesAdded(addedDevices)
        val hasBluetooth =
          addedDevices?.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
              it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
          } == true

        if (hasBluetooth) {
          if (dataStore.get(ResumeOnBluetoothConnectKey, false)) {
            if (player.playbackState == Player.STATE_READY && !player.isPlaying) {
              player.play()
            }
          }
        }
      }
    }

  override fun startForegroundService(service: Intent): android.content.ComponentName? {
    return try {
      super.startForegroundService(service)
    } catch (e: Exception) {
      if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
          e is android.app.ForegroundServiceStartNotAllowedException
      ) {
        Timber.e(e, "Suppressed ForegroundServiceStartNotAllowedException in MusicService")
        null
      } else {
        throw e
      }
    }
  }

  override fun onCreate() {
    super.onCreate()
    isRunning = true
    instanceRef = java.lang.ref.WeakReference(this)

    // Workaround for ForegroundServiceStartNotAllowedException
    setListener(
      object : Listener {
        override fun onForegroundServiceStartNotAllowedException() {
          Timber.tag(TAG)
            .e("ForegroundServiceStartNotAllowedException caught by MediaSessionService listener")
          reportException(
            Exception(
              "ForegroundServiceStartNotAllowedException caught by MediaSessionService listener",
            ),
          )
        }
      },
    )

    playerInitialized.value = false

    scrobbleManager = ScrobbleManager(scope)

    scope.launch {
      dataStore.data
        .map {
          (try {
            it[EnableLastFMScrobblingKey]
          } catch (e: Exception) {
            null
          }) ?: false
        }
        .distinctUntilChanged()
        .collect { scrobbleManager?.enableScrobbling = it }
    }
    scope.launch {
      dataStore.data
        .map {
          (try {
            it[LastFMUseNowPlaying]
          } catch (e: Exception) {
            null
          }) ?: false
        }
        .distinctUntilChanged()
        .collect { scrobbleManager?.useNowPlaying = it }
    }
    scope.launch {
      dataStore.data
        .map {
          (try {
            it[LastFMUseSendLikes]
          } catch (e: Exception) {
            null
          }) ?: false
        }
        .distinctUntilChanged()
        .collect { scrobbleManager?.useSendLikes = it }
    }
    scope.launch {
      dataStore.data
        .map {
          (try {
            it[LastFMSessionKey]
          } catch (e: Exception) {
            null
          })
        }
        .distinctUntilChanged()
        .collect { sessionKey -> echo.music.iad1tya.utils.lastfm.LastFM.sessionKey = sessionKey }
    }

    try {
      val nm = getSystemService(NotificationManager::class.java)
      nm?.createNotificationChannel(
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.music_player),
          NotificationManager.IMPORTANCE_LOW,
        ),
      )
    } catch (e: Exception) {
      Timber.tag(TAG).e(e, "Failed to create notification channel")
      reportException(e)
    }

    setMediaNotificationProvider(
      EchoNotificationProvider(this, { NOTIFICATION_ID }, CHANNEL_ID, R.string.music_player).apply {
        setSmallIcon(R.drawable.ic_launcher_nobg)
      },
    )
    player = createExoPlayer()
    _playerFlow.value = player
    player.addListener(this@MusicService)
    sleepTimer = SleepTimer(scope, player)
    player.addListener(sleepTimer)
    playerInitialized.value = true
    Timber.tag(TAG).d("Player successfully initialized")

    audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    abandonAudioFocus()
    setupAudioFocusRequest()

    mediaLibrarySessionCallback.apply {
      service = this@MusicService
      toggleLike = ::toggleLike
      toggleStartRadio = ::toggleStartRadio
      toggleLibrary = ::toggleLibrary
      onAutomotiveConnected = { prefetchQueueArtwork() }
    }
    mediaSession =
      MediaLibrarySession.Builder(
          this,
          SessionArtworkPlayer(
            this,
            player,
            sessionLyricInfo,
            ::runWithSkipFade,
            ::settlePendingSkip,
          ),
          mediaLibrarySessionCallback,
        )
        .setSessionActivity(
          PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
          ),
        )
        .setBitmapLoader(sessionBitmapLoader)
        .setCommandButtonsForMediaItems(automotiveItemActions())
        .build()
    screenOffVolumeKeyController =
      ScreenOffVolumeKeyController(
        context = this,
        audioManager = audioManager,
        isPlaybackRequested = { player.playWhenReady },
        onPlayRequested = { player.play() },
        onPauseRequested = { player.pause() },
        onNextTrack = { player.seekToNext() },
        onPreviousTrack = { player.seekToPrevious() },
        onLongPressPreviousTrack = { player.seekToPreviousMediaItem() },
        onFastForwardRequested = { player.seekForward() },
        onRewindRequested = { player.seekBack() },
        onStopRequested = { player.stop() },
      )
    observeFailedLikedAutoDownloads()
    scope.launch {
      dataStore.data
        .map { it[ScreenOffVolumeKeyControlsKey] ?: true }
        .distinctUntilChanged()
        .collect { screenOffVolumeKeyController?.setUserEnabled(it) }
    }
    player.repeatMode = dataStore.get(RepeatModeKey, REPEAT_MODE_OFF)

    if (dataStore.get(RememberShuffleAndRepeatKey, true)) {
      player.shuffleModeEnabled = dataStore.get(ShuffleModeKey, false)
    }

    val sessionToken = SessionToken(this, ComponentName(this, MusicService::class.java))
    val controllerFuture = MediaController.Builder(this, sessionToken).buildAsync()
    controllerFuture.addListener({ controllerFuture.get() }, MoreExecutors.directExecutor())

    connectivityManager = getSystemService()!!
    connectivityObserver = NetworkConnectivityObserver(this)

    val screenStateFilter =
      IntentFilter().apply {
        addAction(Intent.ACTION_SCREEN_ON)
        addAction(Intent.ACTION_SCREEN_OFF)
      }
    registerReceiver(screenStateReceiver, screenStateFilter)

    audioManager.registerAudioDeviceCallback(audioDeviceCallback, null)

    audioQuality = getEffectiveAudioQuality()
    ipVersion = dataStore.get(IpVersionKey).toEnum(IpVersion.AUTO)
    playerVolume = MutableStateFlow(restorePlayerVolume(dataStore.get(PlayerVolumeKey, 1f)))

    initializeCast()

    scope.launch {
      eqProfileRepository.activeProfile.collect { profile ->
        if (profile != null) {
          val result = dspController.applyProfile(profile)
          if (result.isSuccess && player.playbackState == Player.STATE_READY && player.isPlaying) {

            player.seekTo(player.currentPosition)
          }
        } else {
          dspController.disableEqualizer()
          if (player.playbackState == Player.STATE_READY && player.isPlaying) {
            player.seekTo(player.currentPosition)
          }
        }
      }
    }

    scope.launch {
      usbDacManager.activeDacFlow
        .map { it as? echo.music.usbaudio.DacDeviceState.Connected }
        .distinctUntilChanged { old, new -> old === new }
        .drop(1)
        .collect {
          // Seek on both connect and disconnect (even while paused) so RoutingAudioSink
          // flushes/reselects between UsbDacAudioSink and DefaultAudioSink and resets stream
          // timing while preserving paused state.
          if (player.playbackState == Player.STATE_READY) {
            player.seekTo(player.currentPosition)
          }
        }
    }

    scope.launch {
      dataStore.data
        .map { it[EnableBitPerfectUsbDacKey] ?: false }
        .distinctUntilChanged()
        .collect { enabled ->
          val wasEnabled = isBitPerfectEnabled
          isBitPerfectEnabled = enabled
          if (enabled) {
            usbDacManager.register()
          } else {
            usbDacManager.unregister()
          }
          // Refresh the sink even when paused so RoutingAudioSink/UsbDacAudioSink rebases its
          // stream timing on resume while preserving the paused state.
          if (wasEnabled != enabled && player.playbackState == Player.STATE_READY) {
            player.seekTo(player.currentPosition)
          }
        }
    }

    scope.launch {
      connectivityObserver.networkStatus.collect { isConnected ->
        isNetworkConnected.value = isConnected
        if (isConnected && waitingForNetworkConnection.value) {
          triggerRetry()
        }

        if (isConnected && player.isPlaying) {
          val mediaId = player.currentMetadata?.id
          if (mediaId != null) {
            database.song(mediaId).first()?.let { song -> ensurePresenceManager() }
          }
        }
      }
    }

    scope.launch {
      dataStore.data
        .map {
          val listenBrainz = it[echo.music.iad1tya.constants.ListenBrainzEnabledKey] ?: false
          val dataSaver = it[echo.music.iad1tya.constants.DataSaverEnabledKey] ?: false
          if (dataSaver) false else listenBrainz
        }
        .distinctUntilChanged()
        .collect { listenBrainzEnabled = it }
    }

    scope.launch {
      dataStore.data
        .map { it[echo.music.iad1tya.constants.ListenBrainzTokenKey] ?: "" }
        .distinctUntilChanged()
        .collect { listenBrainzToken = it }
    }

    var isFirstPreferredAddonEmit = true
    scope.launch {
      dataStore.data
        .map { it[PreferredAudioAddonIdKey].orEmpty() }
        .distinctUntilChanged()
        .collect {
          if (isFirstPreferredAddonEmit) {
            isFirstPreferredAddonEmit = false
            return@collect
          }

          // Invalidate resolutions started with the previous audio source.
          // Include every queued item because player-cache bytes can outlive URL entries.
          preloadJob?.cancel()
          val mediaItem = player.currentMediaItem
          val cachedMediaIds =
            synchronized(preferredAddonCacheLock) {
              val ids = songUrlCache.keys.map { it.substringBeforeLast("_") }.toMutableSet()
              preferredAddonGeneration.incrementAndGet()
              songUrlCache.clear()
              ids
            }
          (0 until player.mediaItemCount).mapTo(cachedMediaIds) {
            player.getMediaItemAt(it).mediaId
          }
          mediaItem?.mediaId?.let(cachedMediaIds::add)
          cachedMediaIds.forEach { cachedMediaId ->
            runCatching { playerCache.removeResource(cachedMediaId) }
              .onFailure {
                Timber.tag(TAG).w(it, "Could not clear cached audio for %s", cachedMediaId)
              }
          }

          val currentIndex = player.currentMediaItemIndex
          if (mediaItem != null && currentIndex != C.INDEX_UNSET) {
            val currentPosition = player.currentPosition
            val wasPlaying = player.playWhenReady
            player.stop()
            player.seekTo(currentIndex, currentPosition)
            player.prepare()
            player.playWhenReady = wasPlaying
          }

          preloadUpcomingItems()
        }
    }

    var isFirstQualityEmit = true
    scope.launch {
      dataStore.data
        .map { getEffectiveAudioQuality() }
        .distinctUntilChanged()
        .collect { newQuality ->
          val oldQuality = audioQuality
          audioQuality = newQuality

          if (isFirstQualityEmit) {
            isFirstQualityEmit = false
            Timber.tag("MusicService").i("QUALITY INIT: $newQuality")
            return@collect
          }

          Timber.tag("MusicService").i("QUALITY CHANGED: $oldQuality -> $newQuality")

          Timber.tag("MusicService")
            .i(
              "QUALITY CHANGED: $oldQuality -> $newQuality. Will take effect starting from the next song.",
            )

          // Clear cache for upcoming songs so they fetch the new quality, keeping the currently
          // playing track's URL cache entry intact.
          synchronized(preferredAddonCacheLock) {
            val currentMediaId = player.currentMediaItem?.mediaId
            val currentCachedEntry = currentMediaId?.let { mediaId ->
              songUrlCache.filter { it.key.startsWith("${mediaId}_") }
            }
            songUrlCache.clear()
            if (currentCachedEntry != null) {
              songUrlCache.putAll(currentCachedEntry)
            }
          }

          // Re-trigger prefetch to fetch the next songs in the new quality
          preloadUpcomingItems()
        }
    }

    scope.launch {
      dataStore.data
        .map {
          (try {
              it[IpVersionKey]
            } catch (e: Exception) {
              null
            })
            ?.toEnum(IpVersion.AUTO) ?: IpVersion.AUTO
        }
        .distinctUntilChanged()
        .collect { newIpVersion ->
          val oldIpVersion = ipVersion
          ipVersion = newIpVersion

          if (isFirstQualityEmit) return@collect

          Timber.tag("MusicService").i("IP VERSION CHANGED: $oldIpVersion -> $newIpVersion")

          val mediaId = player.currentMediaItem?.mediaId ?: return@collect
          val currentPosition = player.currentPosition
          val currentIndex = player.currentMediaItemIndex
          val wasPlaying = player.isPlaying

          songUrlCache.remove("${mediaId}_${audioQuality.name}")

          player.stop()
          player.seekTo(currentIndex, currentPosition)
          player.prepare()
          if (player.playWhenReady) {
            player.play()
          }
          if (wasPlaying) {
            player.play()
          }
        }
    }

    combine(playerVolume, isMuted) { volume, muted -> if (muted) 0f else volume }
      .collectLatest(scope) { player.volume = it }

    dataStore.data
      .map { it[CrossfadeManualSkipKey] ?: false }
      .distinctUntilChanged()
      .collect(scope) { crossfadeManualSkip = it }

    currentSong.debounce(1000).collect(scope) { song ->
      updateNotification()
      updateWidgetUI(player.isPlaying)
    }

    combine(
        currentMediaMetadata.distinctUntilChangedBy { it?.id },
        dataStore.data
          .map {
            val showLyrics =
              (try {
                it[ShowLyricsKey]
              } catch (e: Exception) {
                null
              }) ?: false
            val dataSaver = it[echo.music.iad1tya.constants.DataSaverEnabledKey] ?: false
            if (dataSaver) false else showLyrics
          }
          .distinctUntilChanged(),
      ) { mediaMetadata, showLyrics ->
        mediaMetadata to showLyrics
      }
      .collectLatest(scope) { (mediaMetadata, showLyrics) ->
        if (
          showLyrics && mediaMetadata != null && database.lyrics(mediaMetadata.id).first() == null
        ) {
          val lyricsWithProvider = lyricsHelper.getLyrics(mediaMetadata)
          database.query {
            upsert(
              LyricsEntity(
                id = mediaMetadata.id,
                lyrics = lyricsWithProvider.lyrics ?: "",
                provider = lyricsWithProvider.providerName,
              ),
            )
          }
        }
      }

    // ColorOS / OxygenOS lock-screen and AOD lyrics: publish the current song's synced
    // lyrics as MediaMetadata["lyricInfo"] on the session. Other systems ignore it.
    currentMediaMetadata
      .distinctUntilChangedBy { it?.id }
      .flatMapLatest { metadata ->
        if (metadata == null) {
          flowOf<Pair<echo.music.iad1tya.models.MediaMetadata?, String?>>(null to null)
        } else {
          database.lyrics(metadata.id).map { metadata to it?.lyrics }.distinctUntilChanged()
        }
      }
      .collectLatest(scope) { (metadata, lyrics) ->
        if (metadata == null) return@collectLatest
        val generation = sessionLyricInfo.generationFor(metadata.id)
        val json =
          withContext(Dispatchers.Default) {
            OplusLyricInfo.build(
              packageName = packageName,
              songId = metadata.id,
              title = metadata.title,
              artist = metadata.artists.joinToString { it.name },
              durationSec = metadata.duration,
              lyrics = lyrics,
              generation = generation,
            )
          }
        if (sessionLyricInfo.set(metadata.id, json) && ::mediaSession.isInitialized) {
          (mediaSession.player as? SessionArtworkPlayer)?.onLyricInfoChanged()
        }
      }

    dataStore.data
      .map {
        (try {
          it[SpatialAudioKey]
        } catch (e: Exception) {
          null
        }) ?: false
      }
      .distinctUntilChanged()
      .collectLatest(scope) { spatialAudioEnabled ->
        val width = if (spatialAudioEnabled) SPATIAL_AUDIO_WIDTH else 1f
        playerStereoWideners.values.forEach { it.width = width }
      }

    dataStore.data
      .map {
        ((try {
          it[SkipSilenceKey]
        } catch (e: Exception) {
          null
        }) ?: false) to
          ((try {
            it[SkipSilenceInstantKey]
          } catch (e: Exception) {
            null
          }) ?: false)
      }
      .distinctUntilChanged()
      .collectLatest(scope) { (skipSilence, instantSkip) ->
        player.skipSilenceEnabled = skipSilence
        secondaryPlayer?.skipSilenceEnabled = skipSilence

        val enableInstant = skipSilence && instantSkip
        instantSilenceSkipEnabled.value = enableInstant

        playerSilenceProcessors.values.forEach { processor ->
          processor.instantModeEnabled = enableInstant
          if (!enableInstant) {
            processor.resetTracking()
          }
        }

        if (!enableInstant) {
          silenceSkipJob?.cancel()
        }
      }

    combine(
        currentFormat,
        dataStore.data
          .map {
            (try {
              it[AudioNormalizationKey]
            } catch (e: Exception) {
              null
            }) ?: true
          }
          .distinctUntilChanged(),
        dataStore.data
          .map {
            (try {
              it[echo.music.iad1tya.constants.AudioLoudnessPresetKey]
            } catch (e: Exception) {
              null
            })
          }
          .distinctUntilChanged(),
      ) { format, normalizeAudio, loudnessPreset ->
        Triple(format, normalizeAudio, loudnessPreset)
      }
      .collectLatest(scope) { setupLoudnessEnhancer() }

    combine(
        dataStore.data.map {
          (try {
            it[AudioOffload]
          } catch (e: Exception) {
            null
          }) ?: false
        },
        dataStore.data.map {
          (try {
            it[CrossfadeEnabledKey]
          } catch (e: Exception) {
            null
          }) ?: false
        },
      ) { offloadPref, crossfadeEnabled ->
        if (crossfadeEnabled) false else offloadPref
      }
      .distinctUntilChanged()
      .collectLatest(scope) { useOffload ->
        player.setOffloadEnabled(useOffload)
        secondaryPlayer?.setOffloadEnabled(useOffload)
      }

    combine(
        dataStore.data.map { prefs ->
          val baseDuration = prefs[CrossfadeDurationKey] ?: 5f
          val lengthName = prefs[CrossmixLengthKey] ?: CrossmixLength.MEDIUM.name
          val length = runCatching { CrossmixLength.valueOf(lengthName) }.getOrDefault(CrossmixLength.MEDIUM)
          Triple(
            prefs[CrossfadeEnabledKey] ?: false,
            CrossmixPlanner.effectiveDurationMs(baseDuration, length) / 1000f,
            prefs[CrossfadeGaplessKey] ?: true,
          )
        },
        listenTogetherManager.roomState,
      ) { (enabled, duration, gapless), roomState ->
        Triple(enabled && roomState == null, duration, gapless)
      }
      .distinctUntilChanged()
      .collect(scope) { (enabled, duration, gapless) ->
        crossfadeEnabled = enabled
        crossfadeDuration = duration * 1000f
        crossfadeGapless = gapless
        if (enabled) {
          prepareAutomixForCurrentPair()
          scheduleCrossfade()
        } else {
          crossfadeTriggerJob?.cancel()
          crossfadeTriggerJob = null
          automixDebugInfo.value = null
        }
      }

    dataStore.data
      .map {
        (try {
          it[ForceOpusKey]
        } catch (e: Exception) {
          null
        }) ?: true
      }
      .distinctUntilChanged()
      .collect(scope) { YTPlayerUtils.forceOpusEnabled = it }

    dataStore.data
      .map {
        (try {
          it[AutomixCrossfadeKey]
        } catch (e: Exception) {
          null
        }) ?: false
      }
      .distinctUntilChanged()
      .collect(scope) {
        automixEnabled = it
        if (it) {
          prepareAutomixForCurrentPair()
          scheduleCrossfade()
        } else {
          crossfadeTriggerJob?.cancel()
          crossfadeTriggerJob = null
          activeAutomixPlan = null
          automixDebugInfo.value = null
          scheduleCrossfade()
        }
      }

    // Keep cached preferences in sync so Player.Listener callbacks can read
    // them without blocking the main thread.
    dataStore.data
      .map {
        (try {
          it[RepeatModeKey]
        } catch (e: Exception) {
          null
        }) ?: REPEAT_MODE_OFF
      }
      .distinctUntilChanged()
      .collect(scope) { cachedRepeatMode = it }

    dataStore.data
      .map {
        (try {
          it[ShuffleModeKey]
        } catch (e: Exception) {
          null
        }) ?: false
      }
      .distinctUntilChanged()
      .collect(scope) { cachedShuffleEnabled = it }

    dataStore.data
      .map {
        val preload =
          (try {
            it[PreloadNextSongEnabledKey]
          } catch (e: Exception) {
            null
          }) ?: true
        val dataSaver = it[echo.music.iad1tya.constants.DataSaverEnabledKey] ?: false
        if (dataSaver) false else preload
      }
      .distinctUntilChanged()
      .collect(scope) { cachedPreloadEnabled = it }

    dataStore.data
      .map {
        (try {
          it[PreloadNextSongLimitKey]
        } catch (e: Exception) {
          null
        }) ?: 1
      }
      .distinctUntilChanged()
      .collect(scope) { cachedPreloadLimit = it }

    dataStore.data
      .map {
        (try {
          it[PreloadLyricsEnabledKey]
        } catch (e: Exception) {
          null
        }) ?: true
      }
      .distinctUntilChanged()
      .collect(scope) { cachedPreloadLyrics = it }

    if (dataStore.get(PersistentQueueKey, true)) {
      scope.launch(Dispatchers.IO) {
        playerInitialized.first { it }
        if (!isActive) return@launch

        val queueFile = filesDir.resolve(PERSISTENT_QUEUE_FILE)
        val automixFile = filesDir.resolve(PERSISTENT_AUTOMIX_FILE)
        val playerStateFile = filesDir.resolve(PERSISTENT_PLAYER_STATE_FILE)

        val persistQueue =
          if (queueFile.exists()) {
            runCatching {
              queueFile.inputStream().use { fis ->
                ObjectInputStream(fis).use { oos -> oos.readObject() as PersistQueue }
              }
            }
              .onFailure { error ->
                Timber.tag(TAG).w(error, "Failed to read persisted queue, deleting corrupted file")
                runCatching { queueFile.delete() }
              }
              .getOrNull()
          } else null

        val persistAutomix =
          if (automixFile.exists()) {
            runCatching {
              automixFile.inputStream().use { fis ->
                ObjectInputStream(fis).use { oos -> oos.readObject() as PersistQueue }
              }
            }
              .onFailure { error ->
                Timber.tag(TAG).w(error, "Failed to read automix queue, deleting corrupted file")
                runCatching { automixFile.delete() }
              }
              .getOrNull()
          } else null

        val persistPlayerState =
          if (playerStateFile.exists()) {
            runCatching {
              playerStateFile.inputStream().use { fis ->
                ObjectInputStream(fis).use { oos -> oos.readObject() as PersistPlayerState }
              }
            }
              .onFailure { error ->
                Timber.tag(TAG).w(error, "Failed to read player state, deleting corrupted file")
                runCatching { playerStateFile.delete() }
              }
              .getOrNull()
          } else null

        withContext(Dispatchers.Main) {
          if (!isActive) return@withContext

          if (persistAutomix != null) {
            runCatching { automixItems.value = persistAutomix.items.map { it.toMediaItem() } }
          }

          if (persistPlayerState != null) {
            playerVolume.value = restorePlayerVolume(persistPlayerState.volume)
          }

          if (persistQueue != null && !queueTakenOver) {
            runCatching {
              val restoredQueue = persistQueue.toQueue()
              this@MusicService.restoredQueue = restoredQueue
              val playJob =
                playQueue(
                  queue = restoredQueue,
                  playWhenReady = false,
                  restoredShuffledIndices = persistQueue.shuffledIndices,
                )
              playJob.join()

              if (
                !queueTakenOver &&
                  persistPlayerState != null &&
                  persistPlayerState.currentMediaItemIndex < player.mediaItemCount
              ) {
                player.seekTo(
                  persistPlayerState.currentMediaItemIndex,
                  persistPlayerState.currentPosition,
                )
              }
              currentMediaMetadata.value = player.currentMetadata
            }
              .onFailure { error ->
                Timber.tag(TAG).w(error, "Failed to restore persisted queue into player")
              }
          }

          queueRestored = true
        }
      }
    } else {
      queueRestored = true
    }

    scope.launch {
      while (isActive) {
        delay(30.seconds)
        if (dataStore.get(PersistentQueueKey, true)) {
          saveQueueToDisk()
        }
      }
    }

    scope.launch {
      while (isActive) {
        delay(10.seconds)
        if (dataStore.get(PersistentQueueKey, true) && player.isPlaying) {
          saveQueueToDisk()
        }
      }
    }

    scope.launch {
      while (isActive) {
        delay(PODCAST_SAVE_INTERVAL_MS)
        if (player.isPlaying) {
          savePodcastPosition()
          reportEpisodeProgress(paused = false)
        }
      }
    }

    scope.launch { PodcastProgress.speed.collect { applyEpisodeSpeed() } }
  }

  /** Waits for the saved queue to be back in the player, within a bound. */
  internal suspend fun awaitQueueRestored() {
    withTimeoutOrNull(QUEUE_RESTORE_WAIT_MS) { while (!queueRestored) delay(100) }
  }

  /** Set once a controller replaced the queue, so a late restore does not undo it. */
  @Volatile private var queueTakenOver = false

  /**
   * A controller (Android Auto, a voice request) is about to set its own items: the app's queue no
   * longer owns the player, so it must not append its next pages to them.
   */
  internal fun releaseQueueToSession() {
    queueTakenOver = true
    automixItems.value = emptyList()
    loadMoreJob?.cancel()
    queueGeneration++
    currentQueue = EmptyQueue
  }

  /**
   * The queue a controller's items came from, such as a mix started from Android Auto: its next
   * pages then follow those items, as they do for a queue started in the app. Called after
   * [releaseQueueToSession].
   */
  internal fun adoptSessionQueue(queue: Queue) {
    currentQueue = queue
  }

  /** The queue restored at startup, which may still hold songs after an episode. */
  private var restoredQueue: Queue? = null

  internal val isCurrentEpisode: Boolean
    get() {
      val metadata = player.currentMetadata ?: return false
      return PodcastProgress.get(metadata.id) != null ||
        PodcastProgress.isEpisode(metadata, maxOf(player.duration, metadata.duration * 1000L))
    }

  private fun isNextItemEpisode(): Boolean {
    val index = player.nextMediaItemIndex
    if (index == C.INDEX_UNSET) return false
    val metadata = player.getMediaItemAt(index).metadata ?: return false
    return PodcastProgress.get(metadata.id) != null ||
      PodcastProgress.isEpisode(metadata, metadata.duration * 1000L)
  }

  /** Music speed to go back to once an episode is over. */
  private var speedBeforeEpisode: PlaybackParameters? = null

  /** Episodes play at the podcast speed, and music goes back to its own afterwards. */
  private fun applyEpisodeSpeed() {
    if (isCurrentEpisode) {
      if (speedBeforeEpisode == null) speedBeforeEpisode = player.playbackParameters
      val speed = PodcastProgress.speed.value
      if (player.playbackParameters.speed != speed) {
        player.playbackParameters = PlaybackParameters(speed, 1f)
      }
    } else {
      speedBeforeEpisode?.let { player.playbackParameters = it }
      speedBeforeEpisode = null
    }
    if (::mediaSession.isInitialized) updateNotification()
  }

  private class EpisodeReport(
    val id: String,
    val cpn: String,
    val watchtimeUrl: String,
    var lastPositionMs: Long,
  ) {
    val startedAtMs = android.os.SystemClock.elapsedRealtime()
  }

  private var episodeReport: EpisodeReport? = null
  @Volatile private var episodeReportRetryAtMs = 0L
  /** The episode [episodeReportRetryAtMs] applies to: another one may have its links. */
  @Volatile private var episodeReportRetryId: String? = null
  private val reportingEpisode = java.util.concurrent.atomic.AtomicBoolean(false)
  /** A pause that arrived during a report, sent once that report is done. */
  @Volatile private var pendingPausedReport = false

  /**
   * Tells YouTube how far the playing episode got, so the account's progress follows what is
   * listened here. Only signed in, and not while listening history is paused.
   */
  private fun reportEpisodeProgress(paused: Boolean) {
    val metadata = player.currentMetadata ?: return
    if (!isCurrentEpisode || YouTube.cookie.isNullOrEmpty()) return
    if (dataStore.get(PauseListenHistoryKey, false)) return
    val positionMs = player.currentPosition
    val durationMs = player.duration
    if (durationMs <= 0) return
    val known = episodeReport?.takeIf { it.id == metadata.id }
    if (
      known == null &&
        episodeReportRetryId == metadata.id &&
        android.os.SystemClock.elapsedRealtime() < episodeReportRetryAtMs
    ) {
      return
    }
    if (
      !paused && known != null && positionMs - known.lastPositionMs < EPISODE_REPORT_INTERVAL_MS
    ) {
      return
    }
    if (!reportingEpisode.compareAndSet(false, true)) {
      if (paused) pendingPausedReport = true
      return
    }
    scope.launch(Dispatchers.IO + SilentHandler) {
      try {
        val report =
          known
            ?: run {
              val response = YTPlayerUtils.playerResponseForMetadata(metadata.id, null)
              val tracking = response.getOrNull()?.playbackTracking
              // The player answer can come without tracking links; the stream's saved one
              // shares its parameters with the watchtime link.
              val playbackUrl =
                tracking?.videostatsPlaybackUrl?.baseUrl
                  ?: database.format(metadata.id).first()?.playbackUrl
              val watchtimeUrl =
                tracking?.videostatsWatchtimeUrl?.baseUrl
                  ?: playbackUrl?.replace("/api/stats/playback", "/api/stats/watchtime")
              if (watchtimeUrl == null) {
                // YouTube often refuses this request for a while; do not ask at every tick.
                episodeReportRetryId = metadata.id
                episodeReportRetryAtMs =
                  android.os.SystemClock.elapsedRealtime() + EPISODE_REPORT_RETRY_MS
                return@launch
              }
              val cpn = YouTube.newPlaybackNonce()
              playbackUrl?.let { YouTube.registerPlayback(null, it, cpn) }
              EpisodeReport(
                  metadata.id,
                  cpn,
                  watchtimeUrl,
                  (positionMs - EPISODE_REPORT_INTERVAL_MS).coerceAtLeast(0),
                )
                .also { episodeReport = it }
            }
        YouTube.reportWatchtime(
            report.watchtimeUrl,
            report.cpn,
            // The stretch listened since the last report: an empty one counts for nothing.
            report.lastPositionMs.coerceAtMost(positionMs) / 1000.0,
            positionMs / 1000.0,
            durationMs / 1000.0,
            (android.os.SystemClock.elapsedRealtime() - report.startedAtMs) / 1000.0,
            paused,
          )
          // A refused report is sent again on the next tick.
          .onSuccess { status -> if (status in 200..299) report.lastPositionMs = positionMs }
      } finally {
        reportingEpisode.set(false)
        if (pendingPausedReport) {
          pendingPausedReport = false
          scope.launch { reportEpisodeProgress(paused = true) }
        }
      }
    }
  }

  private fun queueNextEpisodeIfLast() {
    if (!isCurrentEpisode) return
    dropSongsAfterEpisode()
    if (
      player.repeatMode == REPEAT_MODE_OFF &&
        !currentQueue.hasNextPage() &&
        remainingInPlayOrder(1) == 0
    ) {
      queueNextEpisode()
    }
  }

  /**
   * What follows an episode is another episode. Songs after it came from a YouTube radio, which
   * mixes them in, or from a queue saved by an older build. A YouTube playlist the user started
   * keeps its order.
   */
  private fun dropSongsAfterEpisode() {
    // Only queues the app built itself: a radio, Android Auto's lists, or a queue saved by an
    // older build. A playlist or list the user chose keeps its songs.
    if (
      currentQueue !is YouTubeQueue && currentQueue !== EmptyQueue && currentQueue !== restoredQueue
    ) {
      return
    }
    val current = player.currentMediaItemIndex
    if (current == C.INDEX_UNSET) return
    for (index in player.mediaItemCount - 1 downTo current + 1) {
      val metadata = player.getMediaItemAt(index).metadata ?: continue
      if (
        PodcastProgress.get(metadata.id) == null &&
          !PodcastProgress.isEpisode(metadata, metadata.duration * 1000L)
      ) {
        player.removeMediaItem(index)
      }
    }
  }

  /**
   * When an episode is the last in the queue, the next one of its show follows, not related music.
   * A show lists its newest episode first, so the next one comes just before it.
   */
  private fun queueNextEpisode() {
    val metadata = player.currentMetadata ?: return
    val showId =
      metadata.artists.firstNotNullOfOrNull { artist ->
        artist.id?.takeIf(PodcastPage::isShowBrowseId)?.let(PodcastPage::showId)
      } ?: return
    if (extendingQueue || pauseAtEndOwner != null) return
    extendingQueue = true
    val startGeneration = queueGeneration
    scope.launch(SilentHandler) {
      try {
        val next =
          withContext(Dispatchers.IO) {
            var page = YouTube.podcast(showId).getOrNull() ?: return@withContext null
            var episodes = page.songs
            var continuation = page.songsContinuation
            var pages = 1
            while (
              episodes.none { it.id == metadata.id } &&
                continuation != null &&
                pages < NEXT_EPISODE_MAX_PAGES
            ) {
              val more = YouTube.playlistContinuation(continuation).getOrNull() ?: break
              episodes = episodes + more.songs
              continuation = more.continuation
              pages++
            }
            val index = episodes.indexOfFirst { it.id == metadata.id }
            // Later pages do not name their show, which the episode needs to stay tracked.
            if (index > 0) {
              episodes[index - 1].let { episode ->
                if (episode.artists.isNotEmpty()) episode
                else
                  episode.copy(
                    artists =
                      listOf(
                        com.music.innertube.models.Artist(
                          name = page.playlist.title,
                          id = PodcastPage.showBrowseId(showId),
                        ),
                      ),
                  )
              }
            } else {
              null
            }
          } ?: return@launch
        if (queueGeneration != startGeneration || player.playbackState == STATE_IDLE) return@launch
        // Another episode was chosen during the lookup: this successor is not for it.
        if (player.currentMetadata?.id != metadata.id) return@launch
        // Right after the episode, whatever else reached the queue during the lookup.
        val queued = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        if (next.id !in queued) {
          player.addMediaItem(player.currentMediaItemIndex + 1, next.toMediaItem())
        }
        // A random slot could fall before the current episode, and playback would end there.
        if (player.shuffleModeEnabled) {
          applyShuffleOrder(
            player.currentMediaItemIndex,
            player.mediaItemCount,
            dataStore.get(ShufflePlaylistFirstKey, false),
          )
        }
      } finally {
        extendingQueue = false
      }
    }
  }

  /** Remembers the current podcast episode's position (see [PodcastProgress]). */
  private fun savePodcastPosition() {
    val metadata = player.currentMetadata ?: return
    if (
      PodcastProgress.get(metadata.id) == null &&
        !PodcastProgress.isEpisode(metadata, player.duration)
    ) {
      return
    }
    PodcastProgress.update(metadata, player.currentPosition, player.duration)
  }

  /**
   * Continues an episode where it was left. Saved positions exist only for episodes, so this also
   * works for items whose episode type was lost (e.g. restored from the database).
   */
  private fun resumePodcastPosition(mediaItem: MediaItem?, previous: MediaItem?, reason: Int) {
    // An episode that played to its end is done.
    if (previous != null && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
      PodcastProgress.markFinished(previous.mediaId)
    }
    val progress = mediaItem?.mediaId?.let(PodcastProgress::get) ?: return
    PodcastProgress.restore(progress.id)
    if (progress.isInProgress && player.currentPosition < RESUME_START_WINDOW_MS) {
      player.seekTo(progress.positionMs)
    }
  }

  private fun createExoPlayer(): ExoPlayer {
    val eqProcessor = CustomEqualizerAudioProcessor()
    dspController.addAudioProcessor(eqProcessor)

    val duckProcessor = AutomixDuckAudioProcessor()

    val silenceProcessor = SilenceDetectorAudioProcessor { handleLongSilenceDetected() }

    val stereoWidener = StereoWidenerAudioProcessor()
    val spatialReverb = SpatialReverbAudioProcessor()

    runBlocking {
      val skipSilence = dataStore.get(SkipSilenceKey, false)
      val instantSkip = dataStore.get(SkipSilenceInstantKey, false)
      silenceProcessor.instantModeEnabled = skipSilence && instantSkip
      stereoWidener.width = if (dataStore.get(SpatialAudioKey, false)) SPATIAL_AUDIO_WIDTH else 1f
      val preset =
        runCatching { ReverbPreset.valueOf(dataStore.get(DspReverbPresetKey, ReverbPreset.OFF.name)) }
          .getOrDefault(ReverbPreset.OFF)
      val roomSize = dataStore.get(DspReverbRoomSizeKey, preset.defaultRoomSize)
      val wet = dataStore.get(DspReverbWetKey, preset.defaultWet)
      val spatial8d = dataStore.get(DspSpatial8dEnabledKey, false)
      val speed8d = dataStore.get(DspSpatial8dSpeedKey, 0.14f)
      val depth8d = dataStore.get(DspSpatial8dDepthKey, 0.75f)
      dspController.setReverb(preset, roomSize, wet)
      dspController.setSpatial8d(spatial8d, speed8d, depth8d)
    }
    dspController.addSpatialReverb(spatialReverb)

    val player =
      ExoPlayer.Builder(this)
        .setMediaSourceFactory(createMediaSourceFactory())
        .setRenderersFactory(
          createRenderersFactory(eqProcessor, silenceProcessor, duckProcessor, stereoWidener, spatialReverb),
        )
        .setLoadControl(
          DefaultLoadControl.Builder()
            .setBufferDurationsMs(
              360_000, // min buffer: 6 minutes (will fetch heavily ahead)
              360_000, // max buffer: 6 minutes
              150, // bufferForPlaybackMs: 150ms for near-instant zero-latency startup
              500, // bufferForPlaybackAfterRebufferMs: 500ms
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build(),
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setAudioAttributes(
          AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build(),
          false,
        )
        .setSeekBackIncrementMs(5000)
        .setSeekForwardIncrementMs(5000)
        .setDeviceVolumeControlEnabled(true)
        .build()

    playerSilenceProcessors[player] = silenceProcessor
    playerDuckProcessors[player] = duckProcessor
    playerStereoWideners[player] = stereoWidener
    playerEqProcessors[player] = eqProcessor

    player.apply {
      runBlocking {
        val offload = dataStore.get(AudioOffload, false)
        val crossfade = dataStore.get(CrossfadeEnabledKey, false)
        setOffloadEnabled(if (crossfade) false else offload)
        skipSilenceEnabled = dataStore.get(SkipSilenceKey, false)
      }
      addAnalyticsListener(PlaybackStatsListener(false, this@MusicService))
    }
    return player
  }

  private fun setupAudioFocusRequest() {
    audioFocusRequest =
      AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
          android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
            .build(),
        )
        .setOnAudioFocusChangeListener { focusChange -> handleAudioFocusChange(focusChange) }
        .setAcceptsDelayedFocusGain(true)
        .build()
  }

  private fun handleAudioFocusChange(focusChange: Int) {
    when (focusChange) {
      AudioManager.AUDIOFOCUS_GAIN,
      AudioManager.AUDIOFOCUS_GAIN_TRANSIENT -> {
        hasAudioFocus = true

        if (wasPlayingBeforeAudioFocusLoss && !player.isPlaying && !reentrantFocusGain) {
          reentrantFocusGain = true
          scope.launch {
            delay(300)
            if (hasAudioFocus && wasPlayingBeforeAudioFocusLoss && !player.isPlaying) {

              if (castConnectionHandler?.isCasting?.value != true) {
                player.play()
              }
              wasPlayingBeforeAudioFocusLoss = false
            }
            reentrantFocusGain = false
          }
        }

        player.volume = if (isMuted.value) 0f else playerVolume.value
        lastAudioFocusState = focusChange
      }
      AudioManager.AUDIOFOCUS_LOSS -> {
        hasAudioFocus = false
        wasPlayingBeforeAudioFocusLoss = player.isPlaying
        if (player.isPlaying) {
          player.pause()
        }
        abandonAudioFocus()
        lastAudioFocusState = focusChange
      }
      AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
        hasAudioFocus = false
        wasPlayingBeforeAudioFocusLoss = player.isPlaying
        if (player.isPlaying) {
          player.pause()
        }
        lastAudioFocusState = focusChange
      }
      AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
        hasAudioFocus = false
        wasPlayingBeforeAudioFocusLoss = player.isPlaying
        if (player.isPlaying) {
          player.volume = if (isMuted.value) 0f else (playerVolume.value * 0.2f)
        }
        lastAudioFocusState = focusChange
      }
      AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK -> {
        hasAudioFocus = true
        player.volume = if (isMuted.value) 0f else playerVolume.value
        lastAudioFocusState = focusChange
      }
    }
  }

  private fun requestAudioFocus(): Boolean {
    if (hasAudioFocus) return true

    audioFocusRequest?.let { request ->
      val result = audioManager.requestAudioFocus(request)
      hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
      return hasAudioFocus
    }
    return false
  }

  private fun abandonAudioFocus() {
    if (hasAudioFocus) {
      audioFocusRequest?.let { request ->
        audioManager.abandonAudioFocusRequest(request)
        hasAudioFocus = false
      }
    }
  }

  /**
   * Acquires a high-performance Wi-Fi lock when playback starts.
   *
   * WIFI_MODE_FULL_HIGH_PERF tells the system to keep the Wi-Fi chip fully active with minimal
   * latency — disabling power-saving sleep cycles. This is called every time [player.isPlaying]
   * becomes true.
   */
  private fun acquireWifiLock() {
    if (wifiLock == null) {
      val wifiManager =
        applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)
      wifiLock =
        wifiManager?.createWifiLock(
          android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF,
          "echo_music:wifi_lock",
        )
    }
    if (wifiLock?.isHeld == false) {
      wifiLock?.acquire()
      Timber.tag(TAG).d("Wi-Fi lock acquired")
    }
  }

  /**
   * Releases the Wi-Fi lock when playback is paused, stopped, or the service is destroyed.
   *
   * Releasing the lock allows the device to return to normal Wi-Fi power-saving behaviour,
   * preserving battery when music is not playing.
   */
  private fun releaseWifiLock() {
    if (wifiLock?.isHeld == true) {
      wifiLock?.release()
      Timber.tag(TAG).d("Wi-Fi lock released")
    }
  }

  fun clearPersistedQueueFiles(): Boolean {
    val queueDeleted = runCatching {
      val file = filesDir.resolve(PERSISTENT_QUEUE_FILE)
      if (!file.exists()) true else file.delete()
    }
      .getOrDefault(false)

    runCatching {
      val file = filesDir.resolve(PERSISTENT_AUTOMIX_FILE)
      if (file.exists()) file.delete()
    }

    runCatching {
      val file = filesDir.resolve(PERSISTENT_PLAYER_STATE_FILE)
      if (file.exists()) file.delete()
    }

    if (!queueDeleted) {
      runCatching { filesDir.resolve(PERSISTENT_QUEUE_FILE).writeBytes(byteArrayOf()) }
    }

    return queueDeleted
  }

  fun hasAudioFocusForPlayback(): Boolean {
    return hasAudioFocus
  }

  private fun waitOnNetworkError() {
    if (waitingForNetworkConnection.value) return

    // While driving, coverage gaps are expected: keep waiting for the network
    // (the delay is capped below) instead of giving up after a few attempts.
    if (retryCount >= MAX_RETRY_COUNT && !isCarConnected()) {
      Timber.tag(TAG).w("Max retry count ($MAX_RETRY_COUNT) reached, stopping playback")
      stopOnError()
      retryCount = 0
      return
    }

    waitingForNetworkConnection.value = true

    retryJob?.cancel()
    retryJob = scope.launch {
      val delayMs = minOf(3000L * (1 shl retryCount.coerceAtMost(4)), 30000L)
      Timber.tag(TAG)
        .d("Waiting ${delayMs}ms before retry attempt ${retryCount + 1}/$MAX_RETRY_COUNT")
      delay(delayMs)

      if (isNetworkConnected.value && waitingForNetworkConnection.value) {
        retryCount++
        triggerRetry()
      }
    }
  }

  private fun triggerRetry() {
    waitingForNetworkConnection.value = false
    retryJob?.cancel()

    if (player.currentMediaItem != null) {

      if (retryCount > 3) {
        Timber.tag(TAG).d("Retry count > 3, attempting to refresh stream URL")
        val currentPosition = player.currentPosition
        player.seekTo(player.currentMediaItemIndex, currentPosition)
      }
      player.prepare()
      if (player.playWhenReady) {
        player.play()
      }
    }
  }

  private fun skipOnError() {

    consecutivePlaybackErr += 2
    val nextWindowIndex = player.nextMediaItemIndex

    if (consecutivePlaybackErr <= MAX_CONSECUTIVE_ERR && nextWindowIndex != C.INDEX_UNSET) {
      player.seekTo(nextWindowIndex, C.TIME_UNSET)
      player.prepare()
      if (player.playWhenReady) {
        player.play()
      }

      if (castConnectionHandler?.isCasting?.value != true) {
        player.play()
      }
      return
    }

    player.pause()
    consecutivePlaybackErr = 0
  }

  private fun stopOnError() {
    // In the car a stopped player leaves Auto on "source error" with no way to
    // continue but browsing for another song; move on to the next track instead.
    if (isCarConnected()) {
      skipOnError()
      return
    }
    player.pause()
  }

  /** Whether Android Auto / Automotive OS is currently connected to the session. */
  private fun isCarConnected(): Boolean =
    ::mediaSession.isInitialized &&
      mediaSession.connectedControllers.any { it.packageName in AUTOMOTIVE_PACKAGES }

  /** Browse actions Android Auto shows next to each song (see [MediaLibrarySessionCallback]). */
  private fun automotiveItemActions(): List<CommandButton> =
    listOf(
      CommandButton.Builder(CommandButton.ICON_HEART_UNFILLED)
        .setDisplayName(getString(R.string.action_like))
        .setIconUri(resourceUri(R.drawable.favorite_border))
        .setSessionCommand(MediaSessionConstants.CommandItemLike)
        .build(),
      CommandButton.Builder(CommandButton.ICON_PLAYLIST_ADD)
        .setDisplayName(getString(R.string.play_next))
        .setIconUri(resourceUri(R.drawable.playlist_play))
        .setSessionCommand(MediaSessionConstants.CommandItemPlayNext)
        .build(),
      CommandButton.Builder(CommandButton.ICON_UNDEFINED)
        .setDisplayName(getString(R.string.remove_from_continue_listening))
        .setIconUri(resourceUri(R.drawable.close))
        .setSessionCommand(MediaSessionConstants.CommandItemDismiss)
        .build(),
      CommandButton.Builder(CommandButton.ICON_UNDEFINED)
        .setDisplayName(getString(R.string.follow))
        .setIconUri(resourceUri(R.drawable.favorite_border))
        .setSessionCommand(MediaSessionConstants.CommandItemFollow)
        .build(),
      CommandButton.Builder(CommandButton.ICON_UNDEFINED)
        .setDisplayName(getString(R.string.unfollow))
        .setIconUri(resourceUri(R.drawable.favorite))
        .setSessionCommand(MediaSessionConstants.CommandItemUnfollow)
        .build(),
    )

  private fun resourceUri(@androidx.annotation.DrawableRes id: Int): android.net.Uri =
    android.net.Uri.Builder()
      .scheme(android.content.ContentResolver.SCHEME_ANDROID_RESOURCE)
      .authority(resources.getResourcePackageName(id))
      .appendPath(resources.getResourceTypeName(id))
      .appendPath(resources.getResourceEntryName(id))
      .build()

  /**
   * Player buttons for the notification, Android Auto and the cluster. Order matters: Auto shows
   * the first ones next to the transport controls and moves the rest to its overflow menu, so like
   * and shuffle come first.
   */
  private fun updateNotification() {
    if (isCurrentEpisode) {
      mediaSession.setCustomLayout(episodePlayerButtons())
      return
    }
    mediaSession.setCustomLayout(
      listOf(
        CommandButton.Builder()
          .setDisplayName(
            getString(
              if (currentSong.value?.song?.liked == true) {
                R.string.action_remove_like
              } else {
                R.string.action_like
              },
            ),
          )
          .setIconResId(
            if (currentSong.value?.song?.liked == true) R.drawable.ic_heart
            else R.drawable.ic_heart_outline,
          )
          .setSessionCommand(CommandToggleLike)
          .setEnabled(currentSong.value != null)
          .build(),
        CommandButton.Builder()
          .setDisplayName(
            getString(
              if (player.shuffleModeEnabled) R.string.action_shuffle_off
              else R.string.action_shuffle_on,
            ),
          )
          .setIconResId(
            if (player.shuffleModeEnabled) R.drawable.shuffle_on else R.drawable.shuffle,
          )
          .setSessionCommand(CommandToggleShuffle)
          .build(),
        CommandButton.Builder()
          .setDisplayName(
            getString(
              when (player.repeatMode) {
                REPEAT_MODE_OFF -> R.string.repeat_mode_off
                REPEAT_MODE_ONE -> R.string.repeat_mode_one
                REPEAT_MODE_ALL -> R.string.repeat_mode_all
                else -> throw IllegalStateException()
              },
            ),
          )
          .setIconResId(
            when (player.repeatMode) {
              REPEAT_MODE_OFF -> R.drawable.repeat
              REPEAT_MODE_ONE -> R.drawable.repeat_one_on
              REPEAT_MODE_ALL -> R.drawable.repeat_on
              else -> throw IllegalStateException()
            },
          )
          .setSessionCommand(CommandToggleRepeatMode)
          .build(),
        CommandButton.Builder()
          .setDisplayName(getString(R.string.start_radio))
          .setIconResId(R.drawable.radio)
          .setSessionCommand(CommandToggleStartRadio)
          .setEnabled(currentSong.value != null)
          .build(),
      ),
    )
  }

  /**
   * Skip buttons and speed while an episode plays; next and previous episode remain on the regular
   * transport controls.
   */
  private fun episodePlayerButtons(): List<CommandButton> =
    listOf(
      CommandButton.Builder()
        .setDisplayName(getString(R.string.episode_skip_back))
        .setIconResId(R.drawable.replay)
        .setSessionCommand(MediaSessionConstants.CommandEpisodeSkipBack)
        .build(),
      CommandButton.Builder()
        .setDisplayName(getString(R.string.episode_skip_forward))
        .setIconResId(R.drawable.fast_forward)
        .setSessionCommand(MediaSessionConstants.CommandEpisodeSkipForward)
        .build(),
      CommandButton.Builder()
        .setDisplayName(PodcastProgress.speedLabel(PodcastProgress.speed.value))
        // Android Auto shows only the icon, so the icon carries the speed itself.
        .setIconResId(speedIcon(PodcastProgress.speed.value))
        .setSessionCommand(MediaSessionConstants.CommandEpisodeSpeed)
        .build(),
    )

  private fun speedIcon(speed: Float): Int =
    when (speed) {
      0.75f -> R.drawable.speed_0_75x
      1f -> R.drawable.speed_1x
      1.25f -> R.drawable.speed_1_25x
      1.5f -> R.drawable.speed_1_5x
      1.75f -> R.drawable.speed_1_75x
      2f -> R.drawable.speed_2x
      else -> R.drawable.speed
    }

  private suspend fun recoverSong(
    mediaId: String,
    playbackData: YTPlayerUtils.PlaybackData? = null,
    isOfflinePlayback: Boolean = false,
  ) {
    val song = database.song(mediaId).first()
    val mediaMetadata =
      withContext(Dispatchers.Main) { player.findNextMediaItemById(mediaId)?.metadata } ?: return
    val duration =
      song?.song?.duration?.takeIf { it != -1 }
        ?: mediaMetadata.duration.takeIf { it != -1 }
        ?: if (isOfflinePlayback) -1
        else
          (playbackData?.videoDetails
              ?: YTPlayerUtils.playerResponseForMetadata(mediaId, null).getOrNull()?.videoDetails)
            ?.lengthSeconds
            ?.toInt() ?: -1
    database.query {
      if (song == null) insert(mediaMetadata.copy(duration = duration))
      else {
        var updatedSong = song.song
        if (song.song.duration == -1) {
          updatedSong = updatedSong.copy(duration = duration)
        }

        if (song.song.isVideo != mediaMetadata.isVideoSong) {
          updatedSong = updatedSong.copy(isVideo = mediaMetadata.isVideoSong)
        }
        if (updatedSong != song.song) {
          update(updatedSong)
        }
      }
    }
    if (!isOfflinePlayback && !database.hasRelatedSongs(mediaId)) {
      val relatedEndpoint =
        YouTube.next(WatchEndpoint(videoId = mediaId)).getOrNull()?.relatedEndpoint ?: return
      val relatedPage = YouTube.related(relatedEndpoint).getOrNull() ?: return
      database.query {
        relatedPage.songs
          .map(SongItem::toMediaMetadata)
          .onEach(::insert)
          .map { RelatedSongMap(songId = mediaId, relatedSongId = it.id) }
          .forEach(::insert)
      }
    }
  }

  fun playQueue(
    queue: Queue,
    playWhenReady: Boolean = true,
    restoredShuffledIndices: List<Int>? = null,
  ): Job {
    if (!scope.isActive) scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    if (!playerInitialized.value) {
      Timber.tag(TAG).w("playQueue called before player initialization, queuing request")
      return scope.launch {
        playerInitialized.first { it }
        playQueue(queue, playWhenReady, restoredShuffledIndices).join()
      }
    }

    queueGeneration++
    loadMoreJob?.cancel()
    loadMoreJob = null
    currentQueue = queue
    queueTitle = null
    // Songs picked to follow the previous queue: kept, one of them landed right after a song
    // just searched for, before its own radio.
    automixItems.value = emptyList()
    val persistShuffleAcrossQueues = dataStore.get(PersistentShuffleAcrossQueuesKey, false)
    val previousShuffleEnabled = player.shuffleModeEnabled
    if (!persistShuffleAcrossQueues) {
      player.shuffleModeEnabled = false
    }

    originalQueueSize = 0
    // The queue's own songs are on their way: a radio of the started song must not get in first.
    val pendingGeneration = queueGeneration
    pendingStatusGeneration = if (queue.preloadItem != null) pendingGeneration else -1L
    if (queue.preloadItem != null) {
      player.setMediaItem(queue.preloadItem!!.toMediaItem())
      player.prepare()
      if (player.playWhenReady) {
        player.play()
      }
      player.playWhenReady = playWhenReady
    }
    return scope.launch(SilentHandler) {
      try {
        loadInitialStatus(queue, playWhenReady, restoredShuffledIndices)
      } finally {
        if (queueGeneration == pendingGeneration && queueStatusPending) {
          pendingStatusGeneration = -1L
          // Nothing came: continue the started song with related ones, as any short queue.
          if (
            player.mediaItemCount > 0 &&
              dataStore.get(AutoLoadMoreKey, true) &&
              !currentQueue.hasNextPage() &&
              remainingInPlayOrder(QUEUE_EXTEND_THRESHOLD + 1) <= QUEUE_EXTEND_THRESHOLD
          ) {
            extendQueueWithRelated()
          }
        }
      }
    }
  }

  /**
   * The queue generation whose first page is loading, after it started from one song. Tied to the
   * generation, so a queue replaced in the meantime (by the car, say) leaves nothing pending.
   */
  @Volatile private var pendingStatusGeneration = -1L

  private val queueStatusPending: Boolean
    get() = pendingStatusGeneration == queueGeneration

  private suspend fun loadInitialStatus(
    queue: Queue,
    playWhenReady: Boolean,
    restoredShuffledIndices: List<Int>?,
  ) {
    val initialStatus =
      withContext(Dispatchers.IO) {
        queue
          .getInitialStatus()
          .filterExplicit(dataStore.get(HideExplicitKey, false))
          .filterVideoSongs(
            dataStore.get(HideVideoSongsKey, false) ||
              dataStore.get(echo.music.iad1tya.constants.DataSaverEnabledKey, false),
          )
      }
    if (queue.preloadItem != null && player.playbackState == STATE_IDLE) return
    if (initialStatus.title != null) {
      queueTitle = initialStatus.title
    }
    if (initialStatus.items.isEmpty()) return

    originalQueueSize = initialStatus.items.size
    pendingStatusGeneration = -1L
    if (queue.preloadItem != null) {
      val safeIndex =
        initialStatus.mediaItemIndex.coerceIn(0, (initialStatus.items.size - 1).coerceAtLeast(0))
      player.addMediaItems(0, initialStatus.items.subList(0, safeIndex))
      player.addMediaItems(
        initialStatus.items.subList(
          (safeIndex + 1).coerceAtMost(initialStatus.items.size),
          initialStatus.items.size,
        ),
      )
      resyncCastQueueIfCasting()
    } else {
      val safeIndex =
        initialStatus.mediaItemIndex.coerceIn(0, (initialStatus.items.size - 1).coerceAtLeast(0))
      player.setMediaItems(
        initialStatus.items,
        safeIndex,
        initialStatus.position,
      )
      player.prepare()
      if (player.playWhenReady) {
        player.play()
      }
      player.playWhenReady = playWhenReady
    }

    if (player.shuffleModeEnabled) {
      if (
        restoredShuffledIndices != null && restoredShuffledIndices.size == player.mediaItemCount
      ) {
        player.setShuffleOrder(
          androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(
            restoredShuffledIndices.toIntArray(),
            System.currentTimeMillis(),
          ),
        )
      } else {
        val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
        applyShuffleOrder(
          player.currentMediaItemIndex,
          player.mediaItemCount,
          shufflePlaylistFirst,
        )
      }
    }
    // The transition came before the queue was known when it started from a preloaded item.
    queueNextEpisodeIfLast()
  }

  /**
   * Re-load the Cast queue from the local player when casting. Called after the full radio queue
   * has been loaded into the player.
   */
  private fun resyncCastQueueIfCasting() {
    if (castConnectionHandler?.isCasting?.value == true) {
      castConnectionHandler?.loadCurrentMedia()
    }
  }

  /**
   * Replaces what follows the current song with a radio based on it.
   *
   * @param jumpToFirst start the first radio song right away. The car and the notification use
   *   this: there the radio button otherwise had no visible effect, since the current song kept
   *   playing and the queue is not shown.
   */
  fun startRadioSeamlessly(jumpToFirst: Boolean = false) {

    if (!playerInitialized.value) {
      Timber.tag(TAG).w("startRadioSeamlessly called before player initialization")
      return
    }

    val currentMediaMetadata = player.currentMetadata ?: return

    val currentIndex = player.currentMediaItemIndex
    val currentMediaId = currentMediaMetadata.id

    scope.launch(SilentHandler) {
      val radioQueue = YouTubeQueue(endpoint = WatchEndpoint(videoId = currentMediaId))

      try {
        val initialStatus =
          withContext(Dispatchers.IO) {
            radioQueue
              .getInitialStatus()
              .filterExplicit(dataStore.get(HideExplicitKey, false))
              .filterVideoSongs(
                dataStore.get(HideVideoSongsKey, false) ||
                  dataStore.get(echo.music.iad1tya.constants.DataSaverEnabledKey, false),
              )
          }

        if (initialStatus.title != null) {
          queueTitle = initialStatus.title
        }

        val radioItems = initialStatus.items.filter { item -> item.mediaId != currentMediaId }

        if (radioItems.isNotEmpty()) {
          val itemCount = player.mediaItemCount

          if (itemCount > currentIndex + 1) {
            player.removeMediaItems(currentIndex + 1, itemCount)
          }

          player.addMediaItems(currentIndex + 1, radioItems)
          if (player.shuffleModeEnabled) {
            val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
            applyShuffleOrder(
              player.currentMediaItemIndex,
              player.mediaItemCount,
              shufflePlaylistFirst,
            )
          }
          if (jumpToFirst) {
            player.seekToDefaultPosition(currentIndex + 1)
            player.play()
          }
        }

        queueGeneration++
        loadMoreJob?.cancel()
        loadMoreJob = null
        currentQueue = radioQueue
      } catch (e: Exception) {

        try {
          val nextResult =
            withContext(Dispatchers.IO) {
              YouTube.next(WatchEndpoint(videoId = currentMediaId)).getOrNull()
            }
          nextResult?.relatedEndpoint?.let { relatedEndpoint ->
            val relatedPage =
              withContext(Dispatchers.IO) { YouTube.related(relatedEndpoint).getOrNull() }
            relatedPage?.songs?.let { songs ->
              val radioItems =
                songs
                  .filter { it.id != currentMediaId }
                  .map { it.toMediaItem() }
                  .filterExplicit(dataStore.get(HideExplicitKey, false))
                  .filterVideoSongs(
                    dataStore.get(HideVideoSongsKey, false) ||
                      dataStore.get(echo.music.iad1tya.constants.DataSaverEnabledKey, false),
                  )

              if (radioItems.isNotEmpty()) {
                val itemCount = player.mediaItemCount
                if (itemCount > currentIndex + 1) {
                  player.removeMediaItems(currentIndex + 1, itemCount)
                }
                player.addMediaItems(currentIndex + 1, radioItems)
                if (player.shuffleModeEnabled) {
                  val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
                  applyShuffleOrder(
                    player.currentMediaItemIndex,
                    player.mediaItemCount,
                    shufflePlaylistFirst,
                  )
                }
                if (jumpToFirst) {
                  player.seekToDefaultPosition(currentIndex + 1)
                  player.play()
                }
              }
            }
          }
        } catch (_: Exception) {}
      }
    }
  }

  fun getAutomixAlbum(albumId: String) {
    scope.launch(SilentHandler) {
      YouTube.album(albumId).onSuccess { getAutomix(it.album.playlistId) }
    }
  }

  fun getAutomix(playlistId: String) {
    if (
      dataStore.get(SimilarContent, true) &&
        !(dataStore.get(DisableLoadMoreWhenRepeatAllKey, false) &&
          player.repeatMode == REPEAT_MODE_ALL)
    ) {
      scope.launch(SilentHandler) {
        try {

          YouTube.next(WatchEndpoint(playlistId = playlistId))
            .onSuccess { firstResult ->
              YouTube.next(WatchEndpoint(playlistId = firstResult.endpoint.playlistId))
                .onSuccess { secondResult ->
                  automixItems.value = secondResult.items.map { song -> song.toMediaItem() }
                }
                .onFailure {
                  if (firstResult.items.isNotEmpty()) {
                    automixItems.value = firstResult.items.map { song -> song.toMediaItem() }
                  }
                }
            }
            .onFailure {
              val currentSong = player.currentMetadata
              if (currentSong != null) {

                YouTube.next(WatchEndpoint(videoId = currentSong.id))
                  .onSuccess { radioResult ->
                    val filteredItems =
                      radioResult.items.filter { it.id != currentSong.id }.map { it.toMediaItem() }
                    if (filteredItems.isNotEmpty()) {
                      automixItems.value = filteredItems
                    }
                  }
                  .onFailure {
                    YouTube.next(WatchEndpoint(videoId = currentSong.id))
                      .getOrNull()
                      ?.relatedEndpoint
                      ?.let { relatedEndpoint ->
                        YouTube.related(relatedEndpoint).onSuccess { relatedPage ->
                          val relatedItems =
                            relatedPage.songs
                              .filter { it.id != currentSong.id }
                              .map { it.toMediaItem() }
                          if (relatedItems.isNotEmpty()) {
                            automixItems.value = relatedItems
                          }
                        }
                      }
                  }
              }
            }
        } catch (_: Exception) {}
      }
    }
  }

  fun addToQueueAutomix(
    item: MediaItem,
    position: Int,
  ) {
    automixItems.value = automixItems.value.toMutableList().apply { removeAt(position) }
    addToQueue(listOf(item))
  }

  fun playNextAutomix(
    item: MediaItem,
    position: Int,
  ) {
    automixItems.value = automixItems.value.toMutableList().apply { removeAt(position) }
    playNext(listOf(item))
  }

  fun clearAutomix() {
    automixItems.value = emptyList()
  }

  data class ClearedQueueState(
    val removedItems: List<MediaItem>,
    val startIndex: Int,
    val previousQueue: Queue,
    val previousQueueTitle: String?,
    val originalQueueSize: Int,
    val currentMediaId: String?,
    val queueGeneration: Long,
    val wasShuffled: Boolean,
    val preservedPlaybackOrder: List<Int>?,
  )

  fun clearQueue(): ClearedQueueState? {
    if (!playerInitialized.value) return null
    val timeline = player.currentTimeline
    if (timeline.isEmpty) return null
    val currentIndex = player.currentMediaItemIndex
    if (currentIndex == C.INDEX_UNSET) return null

    val isShuffled = player.shuffleModeEnabled

    val upcomingIndices = mutableListOf<Int>()
    var nextIdx = timeline.getNextWindowIndex(currentIndex, Player.REPEAT_MODE_OFF, isShuffled)
    while (nextIdx != C.INDEX_UNSET) {
      upcomingIndices.add(nextIdx)
      nextIdx = timeline.getNextWindowIndex(nextIdx, Player.REPEAT_MODE_OFF, isShuffled)
    }

    if (upcomingIndices.isEmpty()) return null

    val removedItems = upcomingIndices.map { player.getMediaItemAt(it) }

    loadMoreJob?.cancel()
    loadMoreJob = null

    val prevQueue = currentQueue
    val prevQueueTitle = queueTitle
    val currentMediaId = player.currentMediaItem?.mediaId
    val currentGen = queueGeneration
    val savedOriginalQueueSize = originalQueueSize

    val preservedOrder: List<Int>? =
      if (isShuffled) {
        val prevIndices = mutableListOf<Int>()
        var pIdx = currentIndex
        while (true) {
          pIdx = timeline.getPreviousWindowIndex(pIdx, Player.REPEAT_MODE_OFF, true)
          if (pIdx == C.INDEX_UNSET) break
          prevIndices.add(pIdx)
        }
        prevIndices.reverse()
        val originalPlaybackOrder = prevIndices + listOf(currentIndex)

        val toRemove = upcomingIndices.toSet()
        for (idx in toRemove.sortedDescending()) {
          player.removeMediaItem(idx)
        }

        val newOrder = originalPlaybackOrder.map { oldIdx ->
          oldIdx - toRemove.count { it < oldIdx }
        }
        player.setShuffleOrder(
          DefaultShuffleOrder(newOrder.toIntArray(), System.currentTimeMillis()),
        )
        newOrder
      } else {
        player.removeMediaItems(currentIndex + 1, player.mediaItemCount)
        null
      }

    currentQueue = EmptyQueue
    originalQueueSize = originalQueueSize.coerceAtMost(player.mediaItemCount)

    resyncCastQueueIfCasting()

    if (dataStore.get(PersistentQueueKey, true)) {
      saveQueueToDisk()
    }

    return ClearedQueueState(
      removedItems = removedItems,
      startIndex = currentIndex + 1,
      previousQueue = prevQueue,
      previousQueueTitle = prevQueueTitle,
      originalQueueSize = savedOriginalQueueSize,
      currentMediaId = currentMediaId,
      queueGeneration = currentGen,
      wasShuffled = isShuffled,
      preservedPlaybackOrder = preservedOrder,
    )
  }

  fun restoreQueue(state: ClearedQueueState) {
    if (!playerInitialized.value || state.removedItems.isEmpty()) return

    if (
      queueGeneration != state.queueGeneration ||
        currentQueue != EmptyQueue ||
        player.currentMediaItem?.mediaId != state.currentMediaId
    ) {
      Timber.tag(TAG).d("restoreQueue declined: queue has changed or was replaced")
      return
    }

    if (state.wasShuffled && state.preservedPlaybackOrder != null) {
      val currentCount = player.mediaItemCount
      player.addMediaItems(currentCount, state.removedItems)

      val restoredOrder = IntArray(currentCount + state.removedItems.size)
      var pos = 0
      state.preservedPlaybackOrder.forEach { restoredOrder[pos++] = it }
      for (i in currentCount until (currentCount + state.removedItems.size)) {
        restoredOrder[pos++] = i
      }
      player.setShuffleOrder(DefaultShuffleOrder(restoredOrder, System.currentTimeMillis()))
    } else {
      val insertIndex = state.startIndex.coerceAtMost(player.mediaItemCount)
      player.addMediaItems(insertIndex, state.removedItems)
      if (player.shuffleModeEnabled) {
        val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
        applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
      }
    }

    currentQueue = state.previousQueue
    queueTitle = state.previousQueueTitle
    originalQueueSize = state.originalQueueSize

    resyncCastQueueIfCasting()

    if (dataStore.get(PersistentQueueKey, true)) {
      saveQueueToDisk()
    }
  }

  data class QueueSnapshot(
    val items: List<MediaItem>,
    val mediaItemIndex: Int,
    val positionMs: Long,
    val queue: Queue,
    val title: String?,
  )

  fun snapshotQueue(): QueueSnapshot? {
    if (!playerInitialized.value || player.mediaItemCount == 0) return null
    return QueueSnapshot(
      items = List(player.mediaItemCount) { player.getMediaItemAt(it) },
      mediaItemIndex = player.currentMediaItemIndex.coerceAtLeast(0),
      positionMs = player.currentPosition.coerceAtLeast(0L),
      queue = currentQueue,
      title = queueTitle,
    )
  }

  fun restoreQueueSnapshot(snapshot: QueueSnapshot, playWhenReady: Boolean) {
    if (!playerInitialized.value) {
      if (!scope.isActive) scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
      scope.launch {
        playerInitialized.first { it }
        restoreQueueSnapshot(snapshot, playWhenReady)
      }
      return
    }
    playQueue(
      ListQueue(snapshot.title, snapshot.items, snapshot.mediaItemIndex, snapshot.positionMs),
      playWhenReady,
    )
    // Re-attach the original queue so its continuation keeps paging after the restore.
    currentQueue = snapshot.queue
  }

  fun setPauseAtEndOfItems(queue: Queue, pause: Boolean) {
    if (!playerInitialized.value || currentQueue !== queue) return
    pauseAtEndOwner = if (pause) queue else null
    player.pauseAtEndOfMediaItems = pause
  }

  fun playNext(items: List<MediaItem>) {
    val isCasting = castConnectionHandler?.isCasting?.value == true
    Timber.d(
      "CastFlow.playNext: items=${items.size}, isCasting=$isCasting, playerItemCount=${player.mediaItemCount}",
    )

    if ((player.mediaItemCount == 0 || player.playbackState == STATE_IDLE) && !isCasting) {
      Timber.d("CastFlow.playNext: empty queue, setting items directly")
      player.setMediaItems(items)
      player.prepare()
      if (player.playWhenReady) {
        player.play()
      }
      player.play()
      return
    }

    if (dataStore.get(PreventDuplicateTracksInQueueKey, false)) {
      val itemIds = items.map { it.mediaId }.toSet()
      val indicesToRemove = mutableListOf<Int>()
      val currentIndex = player.currentMediaItemIndex

      for (i in 0 until player.mediaItemCount) {
        if (i != currentIndex && player.getMediaItemAt(i).mediaId in itemIds) {
          indicesToRemove.add(i)
        }
      }

      indicesToRemove.sortedDescending().forEach { index -> player.removeMediaItem(index) }
    }

    val insertIndex = player.currentMediaItemIndex + 1
    val shuffleEnabled = player.shuffleModeEnabled

    player.addMediaItems(insertIndex, items)
    player.prepare()
    if (player.playWhenReady) {
      player.play()
    }

    // Sync new items to Cast queue after current item
    if (isCasting) {
      Timber.d("CastFlow.playNext: dispatching insertItemsAfterCurrent to Cast")
      scope.launch { castConnectionHandler?.insertItemsAfterCurrent(items) }
    }

    if (shuffleEnabled) {

      val timeline = player.currentTimeline
      if (!timeline.isEmpty) {
        val size = timeline.windowCount
        val currentIndex = player.currentMediaItemIndex

        val newIndices = (insertIndex until (insertIndex + items.size)).toSet()

        val orderAfter = mutableListOf<Int>()
        var idx = currentIndex
        while (true) {
          idx = timeline.getNextWindowIndex(idx, Player.REPEAT_MODE_OFF, true)
          if (idx == C.INDEX_UNSET) break
          if (idx != currentIndex) orderAfter.add(idx)
        }

        val prevList = mutableListOf<Int>()
        var pIdx = currentIndex
        while (true) {
          pIdx = timeline.getPreviousWindowIndex(pIdx, Player.REPEAT_MODE_OFF, true)
          if (pIdx == C.INDEX_UNSET) break
          if (pIdx != currentIndex) prevList.add(pIdx)
        }
        prevList.reverse()

        val existingOrder =
          (prevList + orderAfter).filter { it != currentIndex && it !in newIndices }

        val nextBlock = (insertIndex until (insertIndex + items.size)).toList()
        val finalOrder = IntArray(size)
        var pos = 0
        finalOrder[pos++] = currentIndex
        nextBlock.forEach { if (it in 0 until size) finalOrder[pos++] = it }
        existingOrder.forEach { if (pos < size) finalOrder[pos++] = it }

        if (pos < size) {
          for (i in 0 until size) {
            if (!finalOrder.contains(i)) {
              finalOrder[pos++] = i
              if (pos == size) break
            }
          }
        }

        player.setShuffleOrder(DefaultShuffleOrder(finalOrder, System.currentTimeMillis()))
      }
    }
  }

  fun addToQueue(items: List<MediaItem>) {
    val isCasting = castConnectionHandler?.isCasting?.value == true
    Timber.d(
      "CastFlow.addToQueue: items=${items.size}, isCasting=$isCasting, playerItemCount=${player.mediaItemCount}",
    )

    if (dataStore.get(PreventDuplicateTracksInQueueKey, false)) {
      val itemIds = items.map { it.mediaId }.toSet()
      val indicesToRemove = mutableListOf<Int>()
      val currentIndex = player.currentMediaItemIndex

      for (i in 0 until player.mediaItemCount) {
        if (i != currentIndex && player.getMediaItemAt(i).mediaId in itemIds) {
          indicesToRemove.add(i)
        }
      }

      indicesToRemove.sortedDescending().forEach { index -> player.removeMediaItem(index) }
    }

    // Suppress onTimelineChanged Cast sync — we handle it directly below
    player.addMediaItems(items)

    // Sync new items to end of Cast queue
    if (isCasting) {
      Timber.d("CastFlow.addToQueue: dispatching appendItemsToCastQueue to Cast")
      scope.launch { castConnectionHandler?.appendItemsToCastQueue(items) }
    }

    if (player.shuffleModeEnabled) {
      val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
      applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
    }
    player.prepare()
    if (player.playWhenReady) {
      player.play()
    }
  }

  fun toggleLibrary() {
    scope.launch {
      val songToToggle = currentSong.first()
      songToToggle?.let {
        val isInLibrary = it.song.inLibrary != null
        val token = if (isInLibrary) it.song.libraryRemoveToken else it.song.libraryAddToken

        token?.let { feedbackToken -> YouTube.feedback(listOf(feedbackToken)) }

        database.query { update(it.song.toggleLibrary()) }
        currentMediaMetadata.value = player.currentMetadata
      }
    }
  }

  fun toggleLike() {
    scope.launch { toggleLike(currentSong.first()) }
  }

  /** Likes or unlikes [songId], e.g. from an Android Auto browse action. */
  fun toggleLike(songId: String) {
    scope.launch { toggleLike(database.song(songId).first()) }
  }

  private suspend fun toggleLike(songToToggle: echo.music.iad1tya.db.entities.Song?) {
    songToToggle?.let {
      val song = it.song.toggleLike()
      database.query {
        update(song)
        syncUtils.likeSong(song)
      }
      if (song.liked && dataStore.get(AutoDownloadOnLikeKey, false)) {
        enqueueAutomaticDownload(song.id, song.title)
      }
      currentMediaMetadata.value = player.currentMetadata
    }
  }

  /**
   * Queues a frequently played song while the automatic-download collection is below its cap.
   * Manual downloads are neither counted nor removed; an already-downloaded song is left alone.
   */
  private suspend fun enqueueAutomaticDownload(songId: String, title: String): Boolean {
    if (!YOUTUBE_VIDEO_ID.matches(songId)) {
      Timber.tag(TAG).d("Skipping automatic download for non-YouTube media ID: $songId")
      return false
    }

    return autoDownloadMutex.withLock {
      val currentDownloads = downloadUtil.downloads.value
      val existingDownload = currentDownloads[songId]
      // Only a failed *automatic* download may be retried here. Any manual entry (even a failed
      // one) belongs to the user: re-adding it with automatic metadata would turn it into an
      // auto-download and count it toward the cap.
      val canRetryExisting =
        existingDownload != null &&
          existingDownload.state == androidx.media3.exoplayer.offline.Download.STATE_FAILED &&
          DownloadUtil.isAutomaticDownload(existingDownload)
      if (
        (existingDownload != null && !canRetryExisting) || songId in pendingAutoDownloads
      ) {
        return@withLock false
      }

      val limit = dataStore.get(AutoDownloadLimitKey, 25).coerceAtLeast(0)
      // Reservations not already in automaticDownloadCount, so overlapping entries count once:
      // a removing automatic entry is counted there and must not be counted again here.
      val pendingNotYetCounted =
        pendingAutoDownloads.count { pendingId ->
          val download = currentDownloads[pendingId]
          download == null ||
            download.state == androidx.media3.exoplayer.offline.Download.STATE_FAILED ||
            !DownloadUtil.isAutomaticDownload(download)
        }
      val currentAutoDownloads =
        DownloadUtil.automaticDownloadCount(currentDownloads) + pendingNotYetCounted
      if (limit != 0 && currentAutoDownloads >= limit) {
        Timber.tag(TAG).d("Auto-download limit reached ($limit); skipping $songId")
        return@withLock false
      }

      pendingAutoDownloads.add(songId)
      try {
        val downloadRequest =
          androidx.media3.exoplayer.offline.DownloadRequest.Builder(songId, songId.toUri())
            .setCustomCacheKey(songId)
            .setData(DownloadUtil.autoDownloadData(title))
            .build()
        androidx.media3.exoplayer.offline.DownloadService.sendAddDownload(
          this@MusicService,
          ExoDownloadService::class.java,
          downloadRequest,
          false
        )
      } catch (error: Exception) {
        pendingAutoDownloads.remove(songId)
        Timber.tag(TAG).w(error, "Could not queue auto-download for $songId")
        return@withLock false
      }

      // Release the reservation as soon as ExoPlayer's DownloadManager reports the request.
      // A retried FAILED entry is already present in the map, so wait for a newer Download
      // instance (DownloadManager publishes a fresh object for every state change) instead of
      // releasing the reservation on the stale failed entry.
      val isAcknowledged: (Map<String, androidx.media3.exoplayer.offline.Download>) -> Boolean =
        { downloads ->
          val download = downloads[songId]
          download != null &&
            download !== existingDownload &&
            download.state != androidx.media3.exoplayer.offline.Download.STATE_REMOVING
        }
      scope.launch {
        val acknowledged = withTimeoutOrNull(15_000) {
          downloadUtil.downloads.first { isAcknowledged(it) }
        }
        if (acknowledged == null) {
          Timber.tag(TAG).w("Auto-download acknowledgement timed out; retaining reservation for $songId")
          // Keep the reservation until a late acknowledgement or a removal/absence is observed.
          // The add request was sent successfully; absence now means the manager did not retain it.
          var requestWasObserved = true
          downloadUtil.downloads.first { downloads ->
            val current = downloads[songId]
            when {
              isAcknowledged(downloads) -> true
              current?.state == androidx.media3.exoplayer.offline.Download.STATE_REMOVING -> true
              current != null -> {
                if (current !== existingDownload) requestWasObserved = true
                false
              }
              else -> requestWasObserved
            }
          }
        }
        autoDownloadMutex.withLock { pendingAutoDownloads.remove(songId) }
      }
      true
    }
  }

  /**
   * Retries automatic downloads of liked songs that end in STATE_FAILED, without waiting for
   * another like toggle or for listen-based downloads. Each song gets at most
   * [maxLikedAutoDownloadRetries] retries per service lifetime, with exponential backoff, and every
   * retry goes through [enqueueAutomaticDownload] so the limit and pending-request guards apply.
   */
  private fun observeFailedLikedAutoDownloads() {
    scope.launch {
      combine(
        downloadUtil.downloads.map { downloads ->
          val failedIds = downloads.values
            .filter { it.state == androidx.media3.exoplayer.offline.Download.STATE_FAILED && DownloadUtil.isAutomaticDownload(it) }
            .map { it.request.id }
            .toSet()
          failedIds to DownloadUtil.automaticDownloadCount(downloads)
        }.distinctUntilChanged(),
        dataStore.data.map { preferences ->
          (preferences[AutoDownloadOnLikeKey] == true) to (preferences[AutoDownloadLimitKey] ?: 25)
        }.distinctUntilChanged(),
      ) { downloadState, settings ->
        Triple(downloadState.first, downloadState.second, settings)
      }
        .distinctUntilChanged()
        .collect { (failedIds, _, settings) ->
          val autoDownloadOnLike = settings.first
          if (failedIds.isEmpty() || !autoDownloadOnLike) return@collect
          failedIds.forEach { songId ->
            // One retry per song at a time; don't count an attempt while one is still pending.
            if (songId in pendingLikedAutoDownloadRetries) return@forEach
            val attempts = likedAutoDownloadRetryAttempts[songId] ?: 0
            if (attempts >= maxLikedAutoDownloadRetries) return@forEach
            val song = database.song(songId).first()?.song ?: return@forEach
            if (!song.liked) return@forEach
            pendingLikedAutoDownloadRetries.add(songId)
            scope.launch {
              try {
                delay(likedAutoDownloadRetryBaseDelayMs shl attempts)
                // Re-check after the wait: the song may have been unliked or deleted meanwhile,
                // and the user may have removed the failed download, which must not be recreated.
                val current = database.song(songId).first()?.song
                val download = downloadUtil.downloads.value[songId]
                if (
                  current != null &&
                    current.liked &&
                    download != null &&
                    download.state == androidx.media3.exoplayer.offline.Download.STATE_FAILED &&
                    DownloadUtil.isAutomaticDownload(download) &&
                    dataStore.get(AutoDownloadOnLikeKey, false)
                ) {
                  if (enqueueAutomaticDownload(songId, current.title)) {
                    likedAutoDownloadRetryAttempts[songId] = attempts + 1
                  }
                }
              } finally {
                // Runs on completion and cancellation, so later failures can retry again.
                pendingLikedAutoDownloadRetries.remove(songId)
              }
            }
          }
        }
    }
  }

  fun toggleStartRadio() {
    startRadioSeamlessly(jumpToFirst = true)
  }

  private fun setupLoudnessEnhancer() {
    val audioSessionId = player.audioSessionId

    if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) {
      Timber.tag(TAG)
        .w(
          "setupLoudnessEnhancer: invalid audioSessionId ($audioSessionId), cannot create effect yet",
        )
      return
    }

    scope.launch {
      try {
        val currentMediaId = withContext(Dispatchers.Main) { player.currentMediaItem?.mediaId }

        val normalizeAudio =
          withContext(Dispatchers.IO) {
            dataStore.data
              .map {
                (try {
                  it[AudioNormalizationKey]
                } catch (e: Exception) {
                  null
                }) ?: true
              }
              .first()
          }
        val loudnessPreset =
          withContext(Dispatchers.IO) {
            dataStore.data
              .map {
                (try {
                    it[echo.music.iad1tya.constants.AudioLoudnessPresetKey]
                  } catch (e: Exception) {
                    null
                  })
                  .toEnum(echo.music.iad1tya.constants.AudioLoudnessPreset.NORMAL)
              }
              .first()
          }
        val presetOffsetMb = loudnessPreset.gainOffsetMb

        if (currentMediaId != null) {
          val format =
            if (normalizeAudio) {
              withContext(Dispatchers.IO) { database.format(currentMediaId).first() }
            } else null

          Timber.tag(TAG).d("Audio normalization enabled: $normalizeAudio, preset: $loudnessPreset")
          Timber.tag(TAG)
            .d(
              "Format loudnessDb: ${format?.loudnessDb}, perceptualLoudnessDb: ${format?.perceptualLoudnessDb}",
            )

          val loudness = format?.loudnessDb ?: format?.perceptualLoudnessDb

          withContext(Dispatchers.Main) {
            // Normalization gain (0 when off or no metadata) plus the user's flat
            // preset offset — Quiet/Loud/Aggressive apply even without metadata.
            val normalizationGain = loudness?.let { (-it.toFloat() * 100).toInt() } ?: 0
            val targetGain = normalizationGain + presetOffsetMb
            val clampedGain = targetGain.coerceIn(MIN_GAIN_MB, MAX_GAIN_MB)

            if (clampedGain != 0) {
              Timber.tag(TAG)
                .d(
                  "Calculated gain: $targetGain mB (normalization: $normalizationGain, preset: $presetOffsetMb)",
                )
              if (loudnessEnhancer == null) {
                try {
                  loudnessEnhancer = LoudnessEnhancer(audioSessionId)
                  Timber.tag(TAG).d("LoudnessEnhancer created for sessionId=$audioSessionId")
                } catch (e: Exception) {
                  reportException(e)
                  loudnessEnhancer = null
                }
              }
              try {
                loudnessEnhancer?.setTargetGain(clampedGain)
                loudnessEnhancer?.enabled = true
                Timber.tag(TAG).i("LoudnessEnhancer gain applied: $clampedGain mB")
              } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Failed to apply loudness enhancement")
                reportException(e)
                releaseLoudnessEnhancer()
              }
            } else {
              Timber.tag(TAG).d("Target gain is 0 mB, releasing LoudnessEnhancer completely")
              releaseLoudnessEnhancer()
            }
          }
        } else {
          withContext(Dispatchers.Main) {
            Timber.tag(TAG)
              .d("setupLoudnessEnhancer: mediaId unavailable, releasing LoudnessEnhancer")
            releaseLoudnessEnhancer()
          }
        }
      } catch (e: Exception) {
        reportException(e)
        releaseLoudnessEnhancer()
      }
    }
  }

  private fun releaseLoudnessEnhancer() {
    try {
      loudnessEnhancer?.release()
      Timber.tag(TAG).d("LoudnessEnhancer released")
    } catch (e: Exception) {
      reportException(e)
      Timber.tag(TAG).e(e, "Error releasing LoudnessEnhancer: ${e.message}")
    } finally {
      loudnessEnhancer = null
    }
  }

  private fun openAudioEffectSession() {
    if (isAudioEffectSessionOpened) return
    isAudioEffectSessionOpened = true
    setupLoudnessEnhancer()
    sendBroadcast(
      Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
        putExtra(AudioEffect.EXTRA_AUDIO_SESSION, player.audioSessionId)
        putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
        putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
      },
    )
  }

  private fun closeAudioEffectSession() {
    if (!isAudioEffectSessionOpened) return
    isAudioEffectSessionOpened = false
    releaseLoudnessEnhancer()
    sendBroadcast(
      Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
        putExtra(AudioEffect.EXTRA_AUDIO_SESSION, player.audioSessionId)
        putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
      },
    )
  }

  private var previousMediaItemIndex = C.INDEX_UNSET

  override fun onMediaItemTransition(
    mediaItem: MediaItem?,
    reason: Int,
  ) {
    // Our own Next/Previous skips (runWithSkipFade) handle their fade themselves.
    if (!inOwnSkip) {
      val skipPending = pendingSkip != null && skipFadeJob?.isActive == true
      when (reason) {
        Player.MEDIA_ITEM_TRANSITION_REASON_SEEK,
        Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED -> {
          if (skipPending) {
            // The user picked another song while a skip was fading out: drop that pending skip
            // so the chosen song plays instead of being skipped past.
            pendingSkip = null
            fadeInAfterSkip()
          } else if (
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && isManualSkipFadeEnabled()
          ) {
            // A manual jump (e.g. tapping a song in the queue) gets its own wait and full fade-in,
            // even if an earlier fade-in is still running.
            fadeInAfterSkip()
          }
        }
        else -> {
          if (
            skipPending &&
              skipFadePendingNext &&
              player.currentMediaItemIndex == skipFadePendingTarget
          ) {
            // The song ended on its own during the fade-out and already reached the song Next was
            // heading to: running the pending Next now would skip one more.
            pendingSkip = null
            fadeInAfterSkip()
          }
        }
      }
    }
    val prevItem = trackedMediaItem
    if (
      mediaItem != null &&
        mediaItem.mediaId == reloadingMediaId &&
        prevItem?.mediaId == mediaItem.mediaId
    ) {
      // The same song reloaded from another source (see fallBackToYouTube): keep its play
      // tracking, only its reader changed.
      reloadingMediaId = null
      trackedMediaItem = mediaItem
      lastPlaybackJumpAtMs = System.currentTimeMillis()
      readySinceJump = false
      return
    }
    cutoffGuard.onTrackChanged(mediaItem?.mediaId)
    resumePodcastPosition(mediaItem, prevItem, reason)
    applyEpisodeSpeed()
    if (prevItem != null) {
      if (trackedPlayStartTs > 0L) {
        trackedAccumulatedPlayMs += (System.currentTimeMillis() - trackedPlayStartTs)
        trackedPlayStartTs = 0L
      }
      val durationMs =
        if (trackedDurationMs > 0L) trackedDurationMs
        else (prevItem.metadata?.duration?.takeIf { it > 0 }?.times(1000L) ?: 0L)
      val wasAutoTransition = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
      val completionRatio =
        if (durationMs > 0L) trackedAccumulatedPlayMs.toFloat() / durationMs else 0f
      val wasSkip = !wasAutoTransition && completionRatio < 0.85f
      val wasFlowBrowse =
        currentQueue is MusicFlowQueue &&
          trackedAccumulatedPlayMs < MusicFlowQueue.BROWSE_SKIP_THRESHOLD_MS

      if (wasSkip && !wasFlowBrowse && trackedAccumulatedPlayMs > 0L) {
        val prevMeta = prevItem.metadata
        val title = prevMeta?.title ?: prevItem.mediaMetadata.title?.toString().orEmpty()
        val artist =
          prevMeta?.artists?.joinToString(", ") { it.name }
            ?: prevItem.mediaMetadata.artist?.toString().orEmpty()
        val artworkUrl = prevMeta?.thumbnailUrl ?: prevItem.mediaMetadata.artworkUri?.toString()
        val videoId = prevItem.mediaId
        scope.launch(Dispatchers.IO) {
          songPlayStatsRepository.recordSkip(
            title = title,
            artist = artist,
            videoId = videoId,
            artworkUrl = artworkUrl,
            listenedMs = 0L,
          )
        }
      }
    }

    trackedMediaItem = mediaItem
    lastPlaybackJumpAtMs = System.currentTimeMillis()
    readySinceJump = false
    trackedDurationMs =
      player.duration.takeIf { it > 0 && it != C.TIME_UNSET }
        ?: (mediaItem?.metadata?.duration?.takeIf { it > 0 }?.times(1000L) ?: 0L)
    trackedAccumulatedPlayMs = 0L
    trackedPlayStartTs = if (player.isPlaying) System.currentTimeMillis() else 0L
    // Stale plan belongs to the previous track; planner re-arms when the new one is READY.
    if (!isCrossfading.value) automixDebugInfo.value = null
    prepareAutomixForCurrentPair()

    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
      if (
        cachedRepeatMode == REPEAT_MODE_ONE &&
          previousMediaItemIndex != C.INDEX_UNSET &&
          previousMediaItemIndex != player.currentMediaItemIndex
      ) {

        player.seekTo(previousMediaItemIndex, 0)
      }
    }
    previousMediaItemIndex = player.currentMediaItemIndex

    lastPlaybackSpeed = -1.0f

    preloadUpcomingItems()
    setupLoudnessEnhancer()

    discordUpdateJob?.cancel()

    scrobbleManager?.onSongStop()
    checkAndSubmitListenBrainzFinished()

    if (player.playWhenReady && player.playbackState == Player.STATE_READY) {
      val canonicalDur = (player.currentMetadata?.duration ?: 0) * 1000L
      val safeDur = if (canonicalDur > 0L) canonicalDur else player.duration
      scrobbleManager?.onSongStart(player.currentMetadata, duration = safeDur)
      player.currentMediaItem?.mediaId?.let { mediaId ->
        if (listenBrainzCurrentMediaId != mediaId) {
          listenBrainzCurrentMediaId = mediaId
          listenBrainzCurrentStartTs = System.currentTimeMillis()
        }
        checkAndSubmitListenBrainzPlayingNow(mediaId)
      }
    }

    if (
      castConnectionHandler?.isCasting?.value == true &&
        castConnectionHandler?.isSyncingFromCast != true &&
        mediaItem != null
    ) {
      val metadata = mediaItem.metadata
      if (metadata != null) {
        Timber.d("CastFlow.onMediaItemTransition: mediaId=${metadata.id}, reason=$reason")
        val navigated = castConnectionHandler?.navigateToMediaIfInQueue(metadata.id) ?: false
        Timber.d("CastFlow.onMediaItemTransition: navigated=$navigated")
        if (!navigated) {
          Timber.d("CastFlow.onMediaItemTransition: item not in Cast queue, calling loadMedia")
          castConnectionHandler?.loadMedia(metadata)
        }
      }
    }

    val hasPendingSongs =
      (currentQueue as? YouTubePlaylistQueue)?.hasPendingSongs() == true ||
        (currentQueue as? SpotifyQueue)?.hasPendingSongs() == true
    if (
      reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT &&
        player.mediaItemCount - player.currentMediaItemIndex <= 5 &&
        currentQueue.hasNextPage() &&
        (hasPendingSongs ||
          (dataStore.get(AutoLoadMoreKey, true) &&
            !(dataStore.get(DisableLoadMoreWhenRepeatAllKey, false) &&
              player.repeatMode == REPEAT_MODE_ALL))) &&
        // A page already on its way for this queue is kept: cancelling it could
        // drop songs the queue has already handed out.
        !(loadMoreJob?.isActive == true && loadMoreQueue === currentQueue)
    ) {
      loadMoreJob?.cancel()
      val queueAtStart = currentQueue
      val startGeneration = queueGeneration
      loadMoreQueue = queueAtStart
      loadMoreJob =
        scope.launch(SilentHandler) {
          val mediaItems =
            withContext(Dispatchers.IO) {
              queueAtStart
                .nextPage()
                .filterExplicit(dataStore.get(HideExplicitKey, false))
                .filterVideoSongs(
                  dataStore.get(HideVideoSongsKey, false) ||
                    dataStore.get(echo.music.iad1tya.constants.DataSaverEnabledKey, false),
                )
            }
          if (
            isActive &&
              player.playbackState != STATE_IDLE &&
              mediaItems.isNotEmpty() &&
              queueGeneration == startGeneration &&
              currentQueue === queueAtStart &&
              currentQueue != EmptyQueue
          ) {
            player.addMediaItems(mediaItems)
            if (player.shuffleModeEnabled) {
              val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
              applyShuffleOrder(
                player.currentMediaItemIndex,
                player.mediaItemCount,
                shufflePlaylistFirst,
              )
            }
          }
        }
    }

    if (isCurrentEpisode) {
      queueNextEpisodeIfLast()
    } else
    // Queues without further pages (most of those started from Android Auto are
    // fixed lists) used to simply run out: continue them with related songs.
    // Active Spotify playlist queues must not be overridden by YouTube radio recommendations.
    if (
      dataStore.get(AutoLoadMoreKey, true) &&
        reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT &&
        player.repeatMode == REPEAT_MODE_OFF &&
        currentQueue !is SpotifyQueue &&
        !queueStatusPending &&
        !currentQueue.hasNextPage() &&
        remainingInPlayOrder(QUEUE_EXTEND_THRESHOLD + 1) <= QUEUE_EXTEND_THRESHOLD
    ) {
      extendQueueWithRelated()
    }

    if (dataStore.get(PersistentQueueKey, true)) {
      saveQueueToDisk()
    }

    prefetchQueueArtwork()
  }

  /**
   * Android Auto also loads the cover URI itself, through the artwork provider, which keeps its own
   * file cache. Filling it ahead of the transition keeps those loads instant: when tracks are
   * skipped quickly, slow loads finishing out of order made the car show a previous track's cover.
   */
  private fun warmProviderArtwork(artworkUri: android.net.Uri?) {
    // Only Android Auto reads that cache: no network or disk work without a car.
    if (!isCarConnected()) return
    val url = artworkUri?.toString()?.takeIf { it.startsWith("http") } ?: return
    scope.launch(Dispatchers.IO) {
      echo.music.iad1tya.utils.AutomotiveArtwork.artworkFile(this@MusicService, url)
    }
  }

  /** Items after the current one in play order (shuffle aware), counting up to [limit]. */
  private fun remainingInPlayOrder(limit: Int): Int {
    val timeline = player.currentTimeline
    var index = player.currentMediaItemIndex
    if (timeline.isEmpty || index == C.INDEX_UNSET) return 0
    var count = 0
    while (count < limit) {
      index = timeline.getNextWindowIndex(index, REPEAT_MODE_OFF, player.shuffleModeEnabled)
      if (index == C.INDEX_UNSET) break
      count++
    }
    return count
  }

  private var extendingQueue = false

  /**
   * Appends songs related to the last queued one and makes that radio the current queue, so the
   * regular load-more keeps extending it afterwards.
   */
  private fun extendQueueWithRelated() {
    // Pause at end of the queue asks to stop there, not to continue it.
    // Also, active Spotify playlist queues must not be overridden by YouTube radio recommendations.
    if (
      extendingQueue ||
        player.mediaItemCount == 0 ||
        pauseAtEndOwner != null ||
        currentQueue is SpotifyQueue
    )
      return
    val seed = player.getMediaItemAt(player.mediaItemCount - 1)
    // A radio from an episode is music; episodes are followed by queueNextEpisode.
    if (
      seed.metadata?.musicVideoType ==
        com.music.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs
          .WatchEndpointMusicConfig
          .MUSIC_VIDEO_TYPE_PODCAST_EPISODE
    )
      return
    // Restored episodes can lose their type but keep their progress.
    if (PodcastProgress.get(seed.mediaId) != null) return
    val seedId = seed.mediaId
    // The radio needs a YouTube video id; local, addon and cloud songs have none.
    if (!YOUTUBE_VIDEO_ID.matches(seedId)) return
    extendingQueue = true
    val startGeneration = queueGeneration
    val queueAtStart = currentQueue
    scope.launch(SilentHandler) {
      try {
        val radioQueue = YouTubeQueue(endpoint = WatchEndpoint(videoId = seedId))
        val items =
          withContext(Dispatchers.IO) {
            radioQueue
              .getInitialStatus()
              .filterExplicit(dataStore.get(HideExplicitKey, false))
              .filterVideoSongs(
                dataStore.get(HideVideoSongsKey, false) ||
                  dataStore.get(echo.music.iad1tya.constants.DataSaverEnabledKey, false),
              )
              .items
          }
        if (
          queueGeneration != startGeneration ||
            currentQueue !== queueAtStart ||
            player.playbackState == STATE_IDLE
        )
          return@launch
        val queued =
          (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toHashSet()
        val newItems = items.filter { it.mediaId !in queued }
        if (newItems.isEmpty()) return@launch
        player.addMediaItems(newItems)
        currentQueue = radioQueue
        if (player.shuffleModeEnabled) {
          applyShuffleOrder(
            player.currentMediaItemIndex,
            player.mediaItemCount,
            dataStore.get(ShufflePlaylistFirstKey, false),
          )
        }
      } finally {
        extendingQueue = false
      }
    }
  }

  /**
   * Warms the session artwork cache for the current item and the next ones.
   *
   * Media3 sends the car the metadata of a new track immediately; the cover is part of that first
   * update only if [sessionBitmapLoader] can return it synchronously. The instrument cluster often
   * ignores the follow-up update that adds the cover, so having it ready before the transition is
   * what makes it appear there consistently.
   */
  /**
   * Loads [artworkUri] before playback starts. The first metadata update for a new queue goes out
   * at once, and without a cached cover it has no bitmap: the car's thumbnail then stayed empty
   * even after the head unit loaded the cover. Bounded, so playback never waits long.
   */
  internal suspend fun warmArtwork(artworkUri: android.net.Uri?) {
    if (artworkUri == null) return
    warmProviderArtwork(artworkUri)
    withTimeoutOrNull(ARTWORK_WARM_TIMEOUT_MS) {
      runCatching { sessionBitmapLoader.loadBitmap(artworkUri).await() }
    }
  }

  private fun prefetchQueueArtwork() {
    if (!::player.isInitialized) return
    val timeline = player.currentTimeline
    var index = player.currentMediaItemIndex
    if (timeline.isEmpty || index == C.INDEX_UNSET) return
    repeat(ARTWORK_PREFETCH_COUNT + 1) {
      if (index == C.INDEX_UNSET || index >= player.mediaItemCount) return
      val artworkUri = player.getMediaItemAt(index).mediaMetadata.artworkUri
      sessionBitmapLoader.prefetch(artworkUri)
      warmProviderArtwork(artworkUri)
      index = timeline.getNextWindowIndex(index, player.repeatMode, player.shuffleModeEnabled)
    }
  }

  override fun onPlaybackStateChanged(
    @Player.State playbackState: Int,
  ) {
    noteAddonStall(playbackState)

    if (playbackState == Player.STATE_ENDED) {
      // The queue ran out: no transition will tell the last episode is done.
      savePodcastPosition()
      val isCasting = castConnectionHandler?.isCasting?.value == true
      val isSleepTimerStopping = ::sleepTimer.isInitialized && sleepTimer.pauseWhenSongEnd
      val currentItem = player.currentMediaItem
      val canonicalDurationMs = (currentItem?.metadata?.duration ?: 0) * 1000L
      val currentPos = player.currentPosition
      val playerDur = player.duration

      val decision =
        if (!isCasting && !isSleepTimerStopping) {
          cutoffGuard.verifyTrackCompletion(
            currentPositionMs = currentPos,
            canonicalDurationMs = canonicalDurationMs,
            playerDurationMs = playerDur,
          )
        } else {
          CutoffDecision.AllowEnd
        }

      if (decision is CutoffDecision.RecoverPrematureCutoff) {
        Timber.tag(TAG)
          .w(
            "Premature cutoff detected for ${currentItem?.mediaId}: pos=$currentPos ms, canonical=$canonicalDurationMs ms (retry #${decision.retryAttempt}). Recovering...",
          )
        val shouldPlay = player.playWhenReady
        player.seekTo(decision.resumePositionMs)
        player.prepare()
        if (player.playWhenReady) {
          player.play()
        }
        if (shouldPlay) {
          player.play()
        }
        return
      }

      if (cachedRepeatMode == REPEAT_MODE_ALL && player.mediaItemCount > 0) {
        player.seekTo(0, 0)
        player.prepare()
        if (player.playWhenReady) {
          player.play()
        }
        player.play()
      }
    }

    if (dataStore.get(PersistentQueueKey, true) && !isSilenceSkipping) {
      saveQueueToDisk()
    }

    if (playbackState == Player.STATE_READY) {
      consecutivePlaybackErr = 0
      retryCount = 0
      waitingForNetworkConnection.value = false
      retryJob?.cancel()

      player.currentMediaItem?.mediaId?.let { mediaId ->
        resetRetryCount(mediaId)
        Timber.tag(TAG).d("Playback successful for $mediaId, reset retry count")
      }
      scheduleCrossfade()
      prepareAutomixForCurrentPair()
    }

    if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
      scrobbleManager?.onSongStop()
      checkAndSubmitListenBrainzFinished()
    }
  }

  override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
    // Play pressed on a song still loading: the load timeout starts now.
    if (playWhenReady && player.playbackState == Player.STATE_BUFFERING) watchAddonLoading()
    if (!playWhenReady) {
      savePodcastPosition()
      reportEpisodeProgress(paused = true)
    }

    if (playWhenReady && castConnectionHandler?.isCasting?.value == true) {
      player.pause()
      return
    }

    if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
      if (playWhenReady) {
        isPausedByVolumeMute = false
      }

      if (!playWhenReady && !isPausedByVolumeMute) {
        wasPlayingBeforeVolumeMute = false
      }
    }

    if (playWhenReady) {
      setupLoudnessEnhancer()
    }
  }

  override fun onEvents(
    player: Player,
    events: Player.Events,
  ) {
    screenOffVolumeKeyController?.update(
      playWhenReady = player.playWhenReady,
      playbackState = player.playbackState,
      refreshPriority = events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION),
    )
    if (
      events.containsAny(
        Player.EVENT_PLAYBACK_STATE_CHANGED,
        Player.EVENT_PLAY_WHEN_READY_CHANGED,
        Player.EVENT_MEDIA_ITEM_TRANSITION,
        EVENT_TIMELINE_CHANGED,
        EVENT_POSITION_DISCONTINUITY,
      )
    ) {
      prepareAutomixForCurrentPair()
      scheduleCrossfade()
      val isBufferingOrReady =
        player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_READY
      if (isBufferingOrReady && player.playWhenReady) {
        val focusGranted = requestAudioFocus()
        if (focusGranted) {
          openAudioEffectSession()
        }
      } else {
        closeAudioEffectSession()
      }
    }
    if (events.containsAny(EVENT_TIMELINE_CHANGED, EVENT_POSITION_DISCONTINUITY)) {
      currentMediaMetadata.value = player.currentMetadata
    }

    if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
      updateWidgetUI(player.isPlaying)
    }

    if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED)) {
      updateWidgetUI(player.isPlaying)
      if (player.isPlaying) {
        startWidgetUpdates()
        acquireWifiLock()
      } else {
        stopWidgetUpdates()
        releaseWifiLock()
      }
      if (
        !player.isPlaying &&
          !events.containsAny(
            Player.EVENT_POSITION_DISCONTINUITY,
            Player.EVENT_MEDIA_ITEM_TRANSITION,
          )
      ) {
        scope.launch { DiscordPresenceManager.stop() }
      }
    }

    if (
      events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED) &&
        player.isPlaying
    ) {
      val mediaId = player.currentMetadata?.id
      if (mediaId != null) {
        scope.launch { database.song(mediaId).first()?.let { song -> ensurePresenceManager() } }
      }
    }

    if (events.containsAny(Player.EVENT_PLAYBACK_STATE_CHANGED)) {
      if (
        player.playbackState == Player.STATE_READY &&
          trackedDurationMs <= 0L &&
          player.duration > 0 &&
          player.duration != C.TIME_UNSET
      ) {
        trackedDurationMs = player.duration
      }
    }

    if (
      events.containsAny(
        Player.EVENT_IS_PLAYING_CHANGED,
        Player.EVENT_PLAYBACK_STATE_CHANGED,
        Player.EVENT_MEDIA_ITEM_TRANSITION,
      )
    ) {
      val canonicalDur = (player.currentMetadata?.duration ?: 0) * 1000L
      val safeDur = if (canonicalDur > 0L) canonicalDur else player.duration
      if (player.isPlaying) {
        if (trackedPlayStartTs == 0L) {
          trackedPlayStartTs = System.currentTimeMillis()
        }
      } else {
        if (trackedPlayStartTs > 0L) {
          trackedAccumulatedPlayMs += (System.currentTimeMillis() - trackedPlayStartTs)
          trackedPlayStartTs = 0L
        }
      }
      scrobbleManager?.onPlayerStateChanged(
        player.isPlaying,
        player.currentMetadata,
        duration = safeDur,
      )

      if (player.isPlaying) {
        player.currentMediaItem?.mediaId?.let { mediaId ->
          if (listenBrainzCurrentMediaId != mediaId) {
            checkAndSubmitListenBrainzFinished()
            listenBrainzCurrentMediaId = mediaId
            listenBrainzCurrentStartTs = System.currentTimeMillis()
            scrobbleManager?.onSongStart(player.currentMetadata, duration = safeDur)
          }
          checkAndSubmitListenBrainzPlayingNow(mediaId)
        }
      }
    }
  }

  override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
    updateNotification()
    if (shuffleModeEnabled) {

      if (player.mediaItemCount == 0) return

      val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
      val currentIndex = player.currentMediaItemIndex
      val totalCount = player.mediaItemCount

      applyShuffleOrder(currentIndex, totalCount, shufflePlaylistFirst)
    }

    if (dataStore.get(RememberShuffleAndRepeatKey, true)) {
      scope.launch { dataStore.edit { settings -> settings[ShuffleModeKey] = shuffleModeEnabled } }
    }

    if (dataStore.get(PersistentQueueKey, true)) {
      saveQueueToDisk()
    }
    updateWidgetUI(player.isPlaying)
  }

  override fun onRepeatModeChanged(repeatMode: Int) {
    updateNotification()
    scope.launch { dataStore.edit { settings -> settings[RepeatModeKey] = repeatMode } }

    if (dataStore.get(PersistentQueueKey, true)) {
      saveQueueToDisk()
    }
    updateWidgetUI(player.isPlaying)
  }

  private fun applyShuffleOrder(currentIndex: Int, totalCount: Int, shufflePlaylistFirst: Boolean) {
    if (totalCount == 0) return

    if (shufflePlaylistFirst && originalQueueSize > 0 && originalQueueSize < totalCount) {

      val originalIndices =
        (0 until originalQueueSize).filter { it != currentIndex }.toMutableList()
      val addedIndices =
        (originalQueueSize until totalCount).filter { it != currentIndex }.toMutableList()

      originalIndices.shuffle()
      addedIndices.shuffle()

      val shuffledIndices = IntArray(totalCount)
      var pos = 0
      shuffledIndices[pos++] = currentIndex

      if (currentIndex < originalQueueSize) {
        originalIndices.forEach { shuffledIndices[pos++] = it }
        addedIndices.forEach { shuffledIndices[pos++] = it }
      } else {
        (0 until originalQueueSize).shuffled().forEach { shuffledIndices[pos++] = it }
        addedIndices.forEach { shuffledIndices[pos++] = it }
      }
      player.setShuffleOrder(DefaultShuffleOrder(shuffledIndices, System.currentTimeMillis()))
    } else {
      val shuffledIndices = IntArray(totalCount) { it }
      shuffledIndices.shuffle()

      val currentItemIndexInShuffled = shuffledIndices.indexOf(currentIndex)
      if (currentItemIndexInShuffled != -1) {
        val temp = shuffledIndices[0]
        shuffledIndices[0] = shuffledIndices[currentItemIndexInShuffled]
        shuffledIndices[currentItemIndexInShuffled] = temp
      }
      player.setShuffleOrder(DefaultShuffleOrder(shuffledIndices, System.currentTimeMillis()))
    }
  }

  override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
    super.onPlaybackParametersChanged(playbackParameters)
    if (playbackParameters.speed != lastPlaybackSpeed) {
      lastPlaybackSpeed = playbackParameters.speed
      discordUpdateJob?.cancel()

      discordUpdateJob = scope.launch {
        delay(1000)
        if (player.playWhenReady && player.playbackState == Player.STATE_READY) {
          currentSong.value?.let { song -> ensurePresenceManager() }
        }
      }
    }
  }

  private fun getHttpResponseCode(error: PlaybackException): Int? {
    var cause: Throwable? = error.cause
    while (cause != null) {
      if (cause is HttpDataSource.InvalidResponseCodeException) {
        return cause.responseCode
      }
      cause = cause.cause
    }
    return null
  }

  private fun isExpiredUrlError(error: PlaybackException): Boolean {
    val responseCode = getHttpResponseCode(error)
    return responseCode == 403
  }

  /**
   * Flow control from the streaming host, not a broken stream: 429 Too Many Requests is what a
   * lossless CDN answers when several files are pulled at once, and 503 is a cold or busy edge.
   * Treated as a retryable condition, never as an unplayable track.
   */
  private fun isRateLimitedError(error: PlaybackException): Boolean {
    val responseCode = getHttpResponseCode(error)
    return responseCode == 429 || responseCode == 503
  }

  /** True while the stream host is still pacing us after a 429/503. */
  private fun isRateLimitedRecently(): Boolean =
    System.currentTimeMillis() - lastAddonRateLimitAtMs < RATE_LIMIT_COOLDOWN_MS

  private fun isRangeNotSatisfiableError(error: PlaybackException): Boolean {
    val responseCode = getHttpResponseCode(error)
    return responseCode == 416
  }

  private fun isPageReloadError(error: PlaybackException): Boolean {
    val errorMessage = error.message?.lowercase() ?: ""
    val causeMessage = error.cause?.message?.lowercase() ?: ""
    val innerCauseMessage = error.cause?.cause?.message?.lowercase() ?: ""

    val reloadKeywords =
      listOf(
        "page needs to be reloaded",
        "pagina deve essere ricaricata",
        "la pagina deve essere ricaricata",
        "page must be reloaded",
        "reload",
        "ricaricata",
      )

    return reloadKeywords.any { keyword ->
      errorMessage.contains(keyword) ||
        causeMessage.contains(keyword) ||
        innerCauseMessage.contains(keyword)
    }
  }

  private fun isNetworkRelatedError(error: PlaybackException): Boolean {

    if (isExpiredUrlError(error) || isRangeNotSatisfiableError(error) || isPageReloadError(error)) {
      return false
    }
    return error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
      error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
      error.errorCode == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ||
      error.cause is java.net.ConnectException ||
      error.cause is java.net.UnknownHostException ||
      (error.cause as? PlaybackException)?.errorCode ==
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
  }

  private fun isAudioRendererError(error: PlaybackException): Boolean {
    return error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
      error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
      (error.cause as? PlaybackException)?.errorCode ==
        PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
      (error.cause as? PlaybackException)?.errorCode ==
        PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
      error.errorCode == PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK
  }

  private fun isCacheOrStreamCorruptionError(error: PlaybackException): Boolean {
    return error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
      error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ||
      error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED
  }

  override fun onAudioSessionIdChanged(audioSessionId: Int) {
    super.onAudioSessionIdChanged(audioSessionId)
    Timber.tag(TAG).d("onAudioSessionIdChanged: $audioSessionId")
    if (isAudioEffectSessionOpened) {
      releaseLoudnessEnhancer()
      setupLoudnessEnhancer()
      sendBroadcast(
        android.content
          .Intent(android.media.audiofx.AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
          .apply {
            putExtra(android.media.audiofx.AudioEffect.EXTRA_AUDIO_SESSION, audioSessionId)
            putExtra(android.media.audiofx.AudioEffect.EXTRA_PACKAGE_NAME, packageName)
            putExtra(
              android.media.audiofx.AudioEffect.EXTRA_CONTENT_TYPE,
              android.media.audiofx.AudioEffect.CONTENT_TYPE_MUSIC,
            )
          },
      )
    }
  }

  override fun onPlayerError(error: PlaybackException) {
    super.onPlayerError(error)

    if (!playerInitialized.value) {
      Timber.tag(TAG).e(error, "Player error occurred but player not initialized")
      return
    }

    val mediaId = player.currentMediaItem?.mediaId
    Timber.tag(TAG)
      .w(
        error,
        "Player error occurred for $mediaId: errorCode=${error.errorCode}, message=${error.message}",
      )
    val isFallbackError = error.message?.contains("fallback", ignoreCase = true) == true
    if (!isFallbackError) {
      reportException(error)
    }

    // An addon stream that still fails here plays from YouTube instead: retrying the addon kept
    // failing on a pacing host and left the car on a source error with nothing playing. The
    // failing song can be the next one, read ahead while this one plays.
    val failedId = failedMediaId(error) ?: mediaId
    if (
      failedId != null &&
        hasYouTubeFallback(failedId) &&
        isNetworkConnected.value &&
        isPlayingFromAddon(failedId) &&
        !isAudioRendererError(error)
    ) {
      fallBackToYouTube(
        failedId,
        paced = isRateLimitedError(error),
        "player error ${error.errorCodeName}: ${error.cause?.javaClass?.simpleName} ${error.cause?.message}",
      )
      return
    }

    // Host pacing (429/503) comes before every other recovery path: it is neither a broken song
    // nor a bad cache entry, so it must not consume the song's retry budget nor clear cached
    // bytes. This is the error that used to surface as "unplayable or age-restricted" on a track
    // that played fine a minute later.
    if (isRateLimitedError(error)) {
      handleRateLimitedError(mediaId)
      return
    }

    if (mediaId != null && hasExceededRetryLimit(mediaId)) {
      Timber.tag(TAG).w("Song $mediaId has exceeded retry limit, skipping")
      markSongAsFailed(mediaId)
      handleFinalFailure()
      return
    }

    if (mediaId != null) {
      performAggressiveCacheClear(mediaId)
    }

    when {
      isAudioRendererError(error) -> {
        Timber.tag(TAG)
          .d("AudioTrack error detected (${error.errorCode}), performing safe recovery")
        handleAudioRendererError(mediaId)
        return
      }
      isRangeNotSatisfiableError(error) -> {
        Timber.tag(TAG).d("Range Not Satisfiable (416) detected, performing strict recovery")
        handleRangeNotSatisfiableError(mediaId)
        return
      }
      isCacheOrStreamCorruptionError(error) -> {
        Timber.tag(TAG).d("Cache or stream corruption detected, clearing cache and refreshing URL")
        handleExpiredUrlError(mediaId)
        return
      }
      isPageReloadError(error) -> {
        Timber.tag(TAG).d("Page reload error detected, performing strict recovery")
        handlePageReloadError(mediaId)
        return
      }
      isExpiredUrlError(error) -> {
        Timber.tag(TAG).d("Expired URL (403) detected, refreshing stream URL")

        var cause: Throwable? = error.cause
        while (cause != null) {
          if (cause is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) {
            val urlStr = cause.dataSpec.uri.toString()
            Timber.tag(TAG).d("Extracted 403 URL: $urlStr")
            echo.music.iad1tya.utils.InnerTubeXResolver.onRefused(urlStr)
            break
          }
          cause = cause.cause
        }

        handleExpiredUrlError(mediaId)
        return
      }
      !isNetworkConnected.value -> {
        Timber.tag(TAG).d("Network disconnected, waiting for connection")
        waitOnNetworkError()
        return
      }
      isNetworkRelatedError(error) -> {
        Timber.tag(TAG).d("Network-related error detected, handling as generic IO error")
        handleGenericIOError(mediaId)
        return
      }
    }

    if (
      error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
        error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
    ) {
      Timber.tag(TAG).d("IO error detected (${error.errorCode}), attempting recovery")
      handleGenericIOError(mediaId)
      return
    }

    if (dataStore.get(AutoSkipNextOnErrorKey, false)) {
      Timber.tag(TAG).d("Auto-skipping to next track due to unrecoverable error")
      skipOnError()
    } else {
      Timber.tag(TAG).d("Stopping playback due to unrecoverable error")
      stopOnError()
    }
  }

  /** The song whose media failed, from the error's period: not always the one playing. */
  private fun failedMediaId(error: PlaybackException): String? =
    runCatching {
        val periodUid =
          (error as? androidx.media3.exoplayer.ExoPlaybackException)?.mediaPeriodId?.periodUid
            ?: return@runCatching null
        val timeline = player.currentTimeline
        val window = timeline.getPeriodByUid(periodUid, androidx.media3.common.Timeline.Period())
        timeline
          .getWindow(window.windowIndex, androidx.media3.common.Timeline.Window())
          .mediaItem
          .mediaId
      }
      .getOrNull()

  private fun performAggressiveCacheClear(mediaId: String) {
    Timber.tag(TAG).d("Performing aggressive cache clear for $mediaId")

    invalidateSongUrls(mediaId)

    try {
      playerCache.removeResource(mediaId)
      Timber.tag(TAG).d("Cleared player cache for $mediaId")
    } catch (e: Exception) {
      Timber.tag(TAG).e(e, "Failed to clear player cache for $mediaId")
    }

    try {
      YTPlayerUtils.forceRefreshForVideo(mediaId)
      Timber.tag(TAG).d("Cleared decryption caches for $mediaId")
    } catch (e: Exception) {
      Timber.tag(TAG).e(e, "Failed to clear decryption caches for $mediaId")
    }
  }

  private fun hasExceededRetryLimit(mediaId: String): Boolean {
    val currentRetries = currentMediaIdRetryCount[mediaId] ?: 0
    return currentRetries >= MAX_RETRY_PER_SONG
  }

  private fun incrementRetryCount(mediaId: String) {
    val currentRetries = currentMediaIdRetryCount[mediaId] ?: 0
    currentMediaIdRetryCount[mediaId] = currentRetries + 1
    Timber.tag(TAG).d("Retry count for $mediaId: ${currentRetries + 1}/$MAX_RETRY_PER_SONG")
  }

  private fun resetRetryCount(mediaId: String) {
    currentMediaIdRetryCount.remove(mediaId)
    recentlyFailedSongs.remove(mediaId)
    rateLimitRetryCount.remove(mediaId)
  }

  private fun markSongAsFailed(mediaId: String) {
    recentlyFailedSongs.add(mediaId)
    currentMediaIdRetryCount.remove(mediaId)

    failedSongsClearJob?.cancel()
    failedSongsClearJob = scope.launch {
      delay(5 * 60 * 1000L)
      recentlyFailedSongs.clear()
      Timber.tag(TAG).d("Cleared recently failed songs list")
    }
  }

  private fun handleAudioRendererError(mediaId: String?) {
    if (mediaId == null) {
      handleFinalFailure()
      return
    }

    incrementRetryCount(mediaId)

    retryJob?.cancel()
    retryJob = scope.launch {
      try {

        val wasPlaying = player.playWhenReady
        player.pause()
        Timber.tag(TAG).d("Paused playback due to AudioTrack error")

        delay(RETRY_DELAY_MS * 3)

        if (!playerInitialized.value) {
          Timber.tag(TAG).w("Player no longer initialized, aborting AudioTrack recovery")
          return@launch
        }

        val currentIndex = player.currentMediaItemIndex
        if (currentIndex != C.INDEX_UNSET) {

          val currentPosition = player.currentPosition
          player.seekTo(currentIndex, currentPosition)
          player.prepare()
          if (player.playWhenReady) {
            player.play()
          }

          Timber.tag(TAG).d("Retrying playback for $mediaId after AudioTrack error")

          if (wasPlaying) {
            delay(500)
            if (hasAudioFocus && playerInitialized.value) {
              if (castConnectionHandler?.isCasting?.value != true) {
                player.play()
              }
            }
          }
        } else {
          Timber.tag(TAG).w("Invalid media item index during AudioTrack recovery")
          handleFinalFailure()
        }
      } catch (e: Exception) {
        Timber.tag(TAG).e(e, "Error during AudioTrack error recovery")
        handleFinalFailure()
      }
    }
  }

  private fun handleRangeNotSatisfiableError(mediaId: String?) {
    if (mediaId == null) {
      handleFinalFailure()
      return
    }

    incrementRetryCount(mediaId)

    retryJob?.cancel()
    retryJob = scope.launch {
      performAggressiveCacheClear(mediaId)

      val currentIndex = player.currentMediaItemIndex
      player.seekTo(currentIndex, 0)
      player.prepare()
      if (player.playWhenReady) {
        player.play()
      }

      Timber.tag(TAG).d("Retrying playback for $mediaId after 416 error (from position 0)")
    }
  }

  private fun handlePageReloadError(mediaId: String?) {
    if (mediaId == null) {
      handleFinalFailure()
      return
    }

    incrementRetryCount(mediaId)

    retryJob?.cancel()
    retryJob = scope.launch {
      Timber.tag(TAG).d("Handling page reload error for $mediaId")

      performAggressiveCacheClear(mediaId)

      val currentPosition = player.currentPosition
      val currentIndex = player.currentMediaItemIndex
      player.seekTo(currentIndex, currentPosition)
      player.prepare()
      if (player.playWhenReady) {
        player.play()
      }

      Timber.tag(TAG).d("Retrying playback for $mediaId after page reload error")
    }
  }

  private fun handleExpiredUrlError(mediaId: String?) {
    if (mediaId == null) {
      handleFinalFailure()
      return
    }

    incrementRetryCount(mediaId)

    invalidateSongUrls(mediaId)
    Timber.tag(TAG).d("Cleared cached URL for $mediaId")

    try {
      YTPlayerUtils.forceRefreshForVideo(mediaId)
    } catch (e: Exception) {
      Timber.tag(TAG).e(e, "Failed to clear decryption caches")
    }

    retryJob?.cancel()
    retryJob = scope.launch {
      val currentPosition = player.currentPosition
      val currentIndex = player.currentMediaItemIndex
      player.seekTo(currentIndex, currentPosition)
      player.prepare()
      if (player.playWhenReady) {
        player.play()
      }

      Timber.tag(TAG).d("Retrying playback for $mediaId after 403 error")
    }
  }

  /**
   * The host answered 429/503: waiting is the fix, because the same URL starts working again once
   * the pacing window passes. The song keeps its cached bytes and its resolved URL; only the retry
   * delay grows (3s, 6s, 12s, 24s) and finally gives up, so a permanently refusing host still ends
   * up skipping instead of retrying forever.
   */
  private fun handleRateLimitedError(mediaId: String?) {
    if (mediaId == null) {
      handleFinalFailure()
      return
    }

    // An addon-only song paced by its host pauses prefetching from it, as a fallback would.
    if (!hasYouTubeFallback(mediaId)) noteAddonPacing()
    val attempts = (rateLimitRetryCount[mediaId] ?: 0) + 1
    rateLimitRetryCount[mediaId] = attempts

    if (attempts > MAX_RATE_LIMIT_RETRIES) {
      Timber.tag(TAG).w("Stream host still pacing $mediaId after $attempts attempts, giving up")
      rateLimitRetryCount.remove(mediaId)
      markSongAsFailed(mediaId)
      handleFinalFailure()
      return
    }

    val waitMs = RATE_LIMIT_BACKOFF_MS * attempts
    retryJob?.cancel()
    retryJob = scope.launch {
      delay(waitMs)
      if (!playerInitialized.value) return@launch
      val currentIndex = player.currentMediaItemIndex
      if (currentIndex == C.INDEX_UNSET) {
        handleFinalFailure()
        return@launch
      }
      val currentPosition = player.currentPosition
      player.seekTo(currentIndex, currentPosition)
      player.prepare()
      if (player.playWhenReady) {
        player.play()
      }

      Timber.tag(TAG)
        .i("Retrying $mediaId after ${waitMs}ms: the stream host paced us (attempt $attempts)")
    }
  }

  private fun handleGenericIOError(mediaId: String?) {
    if (mediaId == null) {
      handleFinalFailure()
      return
    }

    incrementRetryCount(mediaId)

    retryJob?.cancel()
    retryJob = scope.launch {
      performAggressiveCacheClear(mediaId)

      val currentPosition = player.currentPosition
      val currentIndex = player.currentMediaItemIndex
      player.seekTo(currentIndex, currentPosition)
      player.prepare()
      if (player.playWhenReady) {
        player.play()
      }

      Timber.tag(TAG).d("Retrying playback for $mediaId after generic IO error")
    }
  }

  private fun handleFinalFailure() {
    if (dataStore.get(AutoSkipNextOnErrorKey, false)) {
      Timber.tag(TAG).d("All recovery attempts exhausted, auto-skipping to next track")
      skipOnError()
    } else {
      Timber.tag(TAG).d("All recovery attempts exhausted, stopping playback")
      stopOnError()
    }
  }

  override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
    super.onDeviceVolumeChanged(volume, muted)
    val pauseOnMute = dataStore.get(PauseOnMute, false)

    if ((volume == 0 || muted) && pauseOnMute) {
      if (player.isPlaying) {
        wasPlayingBeforeVolumeMute = true
        isPausedByVolumeMute = true
        player.pause()
      }
    } else if (volume > 0 && !muted && pauseOnMute) {
      if (
        wasPlayingBeforeVolumeMute &&
          !player.isPlaying &&
          castConnectionHandler?.isCasting?.value != true
      ) {
        wasPlayingBeforeVolumeMute = false
        isPausedByVolumeMute = false
        player.play()
      }
    }
  }

  private fun createCacheDataSource(): CacheDataSource.Factory {
    val useCronet = false

    val upstreamFactory =
      if (useCronet) {
        try {
          Timber.tag(TAG).d("Initializing CronetEngine for HTTP/3 QUIC streaming")
          val cronetEngine =
            CronetEngine.Builder(this).enableQuic(true).enableHttp2(true).enableBrotli(true).build()
          CronetDataSource.Factory(
            cronetEngine,
            java.util.concurrent.Executors.newSingleThreadExecutor(),
          )
        } catch (e: Exception) {
          Timber.tag(TAG).e(e, "Failed to initialize Cronet, falling back to OkHttp")
          com.music.echo.playback.ChunkedDataSource.Factory(createOkHttpFactory(), 1024 * 1024L)
        }
      } else {
        com.music.echo.playback.ChunkedDataSource.Factory(createOkHttpFactory(), 1024 * 1024L)
      }

    return CacheDataSource.Factory()
      .setCache(downloadCache)
      .setUpstreamDataSourceFactory(
        CacheDataSource.Factory()
          .setCache(playerCache)
          .setUpstreamDataSourceFactory(upstreamFactory),
      )
      .setCacheWriteDataSinkFactory(null)
      .setFlags(androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
  }

  private fun createOkHttpFactory(): androidx.media3.datasource.DataSource.Factory {
    return OkHttpDataSource.Factory(
      OkHttpClient.Builder()
        .connectionPool(okhttp3.ConnectionPool(15, 10, java.util.concurrent.TimeUnit.MINUTES))
        .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .dns(
          object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
              val addresses = Dns.SYSTEM.lookup(hostname)
              return when (this@MusicService.ipVersion) {
                IpVersion.IPV4 -> addresses.filter { it is Inet4Address }.ifEmpty { addresses }
                IpVersion.IPV6 -> addresses.filter { it is Inet6Address }.ifEmpty { addresses }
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
    )
  }

  private var isSilenceSkipping = false

  private fun handleLongSilenceDetected() {
    if (!instantSilenceSkipEnabled.value) return
    if (silenceSkipJob?.isActive == true) return

    silenceSkipJob = scope.launch {
      delay(200)
      performInstantSilenceSkip()
    }
  }

  private suspend fun performInstantSilenceSkip() {
    val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
    if (duration <= INSTANT_SILENCE_SKIP_STEP_MS) return

    isSilenceSkipping = true
    try {
      var hops = 0
      val silenceProcessor = playerSilenceProcessors[player] ?: return
      while (
        coroutineContext.isActive &&
          instantSilenceSkipEnabled.value &&
          silenceProcessor.isCurrentlySilent()
      ) {
        val current = player.currentPosition
        val target = (current + INSTANT_SILENCE_SKIP_STEP_MS).coerceAtMost(duration - 500)

        if (target <= current) break

        silenceProcessor.resetTracking()
        player.seekTo(target)
        hops++

        if (hops >= 80 || target >= duration - 500) break

        delay(INSTANT_SILENCE_SKIP_SETTLE_MS)
      }
      if (hops > 0) {
        Timber.tag(TAG).d("Silence skip: jumped $hops times")
      }
    } finally {
      isSilenceSkipping = false
    }
  }

  private fun updateListenBrainz(
    title: String,
    artistNames: String,
    releaseName: String,
    durationMs: Long,
    isFinished: Boolean,
    startMs: Long = 0,
    endMs: Long = 0,
    positionMs: Long = 0,
  ) {
    val cleanToken = listenBrainzToken.trim()
    if (!listenBrainzEnabled || cleanToken.isBlank()) return
    scope.launch {
      if (isFinished) {
        echo.music.iad1tya.ui.screens.settings.ListenBrainzManager.submitFinished(
          context = this@MusicService,
          token = cleanToken,
          title = title,
          artistNames = artistNames,
          releaseName = releaseName,
          durationMs = durationMs,
          startMs = startMs,
          endMs = endMs,
        )
      } else {
        echo.music.iad1tya.ui.screens.settings.ListenBrainzManager.submitPlayingNow(
          context = this@MusicService,
          token = cleanToken,
          title = title,
          artistNames = artistNames,
          releaseName = releaseName,
          durationMs = durationMs,
          positionMs = positionMs,
        )
      }
    }
  }

  private fun currentPresenceSong(): Song? {
    val mediaId = player.currentMediaItem?.mediaId ?: return null
    return runBlocking(Dispatchers.IO) { database.song(mediaId).firstOrNull() }
  }

  private fun ensurePresenceManager() {
    if (DiscordPresenceManager.lastRpcStartTime != null && lastPresenceToken != null) {
      if (
        dataStore.get(EnableDiscordRPCKey, true) && dataStore.get(DiscordTokenKey, "").isNotBlank()
      ) {
        DiscordPresenceManager.restart()
      }
      return
    }

    scope.launch {
      if (!dataStore.get(EnableDiscordRPCKey, true)) {
        if (DiscordPresenceManager.lastRpcStartTime != null) {
          try {
            DiscordPresenceManager.stop()
          } catch (_: Exception) {}
          lastPresenceToken = null
        }
        return@launch
      }

      val key = dataStore.get(DiscordTokenKey, "")
      if (key.isBlank()) {
        if (DiscordPresenceManager.lastRpcStartTime != null) {
          try {
            DiscordPresenceManager.stop()
          } catch (_: Exception) {}
          lastPresenceToken = null
        }
        return@launch
      }

      if (DiscordPresenceManager.lastRpcStartTime != null && lastPresenceToken == key) {
        return@launch
      }

      try {
        DiscordPresenceManager.stop()
        DiscordPresenceManager.start(
          context = this@MusicService,
          token = key,
          songProvider = { currentPresenceSong() },
          positionProvider = { player.currentPosition },
          isPausedProvider = { !player.isPlaying },
        )
        lastPresenceToken = key
      } catch (ex: Exception) {
        Timber.tag(TAG).e(ex, "Failed to start presence manager")
      }
    }
  }

  /**
   * The player's data sources: a failing addon stream plays from YouTube instead of failing the
   * player (see [AddonFallbackDataSource]).
   */
  private fun createDataSourceFactory(): DataSource.Factory {
    val resolving = createResolvingDataSourceFactory()
    return DataSource.Factory { AddonFallbackDataSource(resolving.createDataSource()) }
  }

  /**
   * What the beat analysis reads: always YouTube. It reads whole songs, the one playing and the
   * next, and through the addon that meant full FLACs pulled from its host alongside playback,
   * which then answered 429 to the song being played and sent it to YouTube. Tempo needs no
   * lossless. A song already playing from YouTube shares its cached bytes; otherwise the analysis
   * keeps its own, so YouTube bytes never mix into a FLAC's cache.
   */
  private fun createAnalysisDataSourceFactory(): DataSource.Factory {
    return ResolvingDataSource.Factory(DefaultDataSource.Factory(this, createCacheDataSource())) {
      dataSpec ->
      val mediaId = dataSpec.key ?: error("No media id")
      // Only a complete download is read as is: a partial one would reach the network with the
      // bare media id as its address.
      val downloadedLength =
        androidx.media3.datasource.cache.ContentMetadata.getContentLength(
          downloadCache.getContentMetadata(mediaId)
        )
      val downloaded =
        downloadedLength > 0 && downloadCache.isCached(mediaId, 0, downloadedLength)
      val youtubeStream =
        songUrlCache.entries
          .firstOrNull { it.key.startsWith("${mediaId}_") && !it.value.isFromExtension }
          ?.value
          ?.takeIf { it.expiresAtMs > System.currentTimeMillis() }
      when {
        mediaId.isLocalMediaId() || downloaded -> dataSpec
        // Its own cache key even for a link the player uses: playback can claim the song's key
        // for its FLAC at any moment, and the two must not share bytes.
        youtubeStream != null ->
          youtubeStream.resolve(
            dataSpec.buildUpon().setKey(analysisCacheKey(mediaId, youtubeStream.url)).build(),
          )
        mediaId.startsWith("addon_") ||
          mediaId.startsWith("navidrome_") ||
          mediaId.startsWith("jellyfin_") -> error("No YouTube stream for $mediaId")
        else -> {
          val playback =
            runBlocking(Dispatchers.IO) {
                echo.music.iad1tya.utils.YTPlayerUtils.playerResponseForPlayback(
                  videoId = mediaId,
                  audioQuality = AudioQuality.LOW,
                  connectivityManager = connectivityManager,
                )
              }
              .getOrThrow()
          ResolvedStream.from(playback).let { stream ->
            stream.resolve(
              dataSpec.buildUpon().setKey(analysisCacheKey(mediaId, stream.url)).build(),
            )
          }
        }
      }
    }
  }

  /**
   * Of one encode: an analysis cut short on one and taken up again on another would read the
   * start of the first and the rest of the second.
   */
  private fun analysisCacheKey(mediaId: String, url: String): String {
    val itag = runCatching { url.toUri().getQueryParameter("itag") }.getOrNull() ?: "other"
    return "${mediaId}_analysis_$itag"
  }

  private fun createResolvingDataSourceFactory(): DataSource.Factory {
    return ResolvingDataSource.Factory(DefaultDataSource.Factory(this, createCacheDataSource())) {
      dataSpec ->
      val mediaId = dataSpec.key ?: error("No media id")
      val resolutionGeneration = preferredAddonGeneration.get()
      resolvedFromAddon.remove(mediaId)
      val urlGeneration = songUrlGeneration(mediaId)
      if (mediaId.isLocalMediaId()) {
        val localUri = android.net.Uri.parse(mediaId)
        try {
          contentResolver.openFileDescriptor(localUri, "r")?.close()
        } catch (e: java.io.FileNotFoundException) {
          throw androidx.media3.common.PlaybackException(
            "Local file deleted",
            e,
            androidx.media3.common.PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
          )
        }
        return@Factory dataSpec
      }

      var shouldBypassCache = bypassCacheForQualityChange.contains(mediaId)

      val dbFormat = runBlocking(Dispatchers.IO) { database.format(mediaId).firstOrNull() }
      val dbSong = runBlocking(Dispatchers.IO) { database.song(mediaId).firstOrNull() }

      val cachedLength =
        androidx.media3.datasource.cache.ContentMetadata.getContentLength(
            downloadCache.getContentMetadata(mediaId),
          )
          .takeIf { it != androidx.media3.common.C.LENGTH_UNSET.toLong() }
          ?: dbFormat?.contentLength
          ?: -1L
      val isFullyDownloaded =
        (cachedLength > 0 && downloadCache.isCached(mediaId, 0, cachedLength)) ||
          (dbSong?.song?.isDownloaded == true &&
            downloadCache.getCachedSpans(mediaId).isNotEmpty()) ||
          (downloadCache.getCachedSpans(mediaId).isNotEmpty() &&
            (!isNetworkConnected.value || cachedLength <= 0))

      val activeQualityInCache =
        songUrlCache.keys
          .find { it.startsWith("${mediaId}_") }
          ?.substringAfterLast("_")
          ?.let {
            runCatching { AudioQuality.valueOf(it) }.getOrNull()
          }
      val lockedQuality = activeQualityInCache ?: getEffectiveAudioQuality()

      val preferExtensionAudio = runCatching {
        dataStore.get(PreferExtensionAudioKey, true)
      }
        .getOrDefault(true)
      val isDataSaver = runCatching {
        dataStore.get(echo.music.iad1tya.constants.DataSaverEnabledKey, false)
      }
        .getOrDefault(false)
      val canUseAddon =
        !isDataSaver &&
          (preferExtensionAudio || lockedQuality.permitsAddons()) &&
          addonAllowedFor(mediaId) &&
          losslessFitsNetwork(lockedQuality)
      val hasExtraSources =
        runBlocking(Dispatchers.IO) {
          dataStore.get(MonochromeSourceEnabledKey, false) ||
            dataStore.get(JioSaavnSourceEnabledKey, false)
        }
      val hasEnabledAddons =
        runBlocking(Dispatchers.IO) { extensionManager.hasEnabledAddons() } || hasExtraSources
      val canBypassForAddon = canUseAddon && hasEnabledAddons
      if (hasEnabledAddons && !canUseAddon) {
        // Logged in release builds too: why a song plays from YouTube is otherwise invisible.
        val reason =
          when {
            isDataSaver -> "data saver"
            !(preferExtensionAudio || lockedQuality.permitsAddons()) -> "quality $lockedQuality"
            addonFallbackUntil.containsKey(mediaId) -> "its addon stream failed recently"
            (networkLinkKbps() ?: Int.MAX_VALUE) < LOSSLESS_MIN_LINK_KBPS ->
              "network estimated at ${networkLinkKbps()} kbit/s, below lossless"
            else -> "lossless stalled $ADDON_STALLS_TO_PAUSE times lately, paused for a while"
          }
        android.util.Log.i("ExtensionManager", "Not using the addon for $mediaId: $reason")
      }

      val cachedStream =
        songUrlCache["${mediaId}_${lockedQuality.name}"]?.takeIf {
          it.expiresAtMs > System.currentTimeMillis()
        }

      if (!shouldBypassCache) {
        if (isFullyDownloaded) {
          if (hasEnabledAddons) {
            android.util.Log.i(
              "ExtensionManager",
              "Not using the addon for $mediaId: it is downloaded",
            )
          }
          scope.launch(Dispatchers.IO) { recoverSong(mediaId, isOfflinePlayback = true) }
          resolvedFromAddon[mediaId] = false
          return@Factory dataSpec
        }

        // If a cached stream exists, we only short-circuit if:
        // 1. It is already an addon stream, OR
        // 2. Addons are not active (so YouTube was expected)
        // A cached link is used only when it is from the source this song should play from now.
        if (
          cachedStream != null &&
            cachedStream.isFromExtension == canBypassForAddon &&
            (!mediaId.startsWith("addon_") || cachedStream.isFromExtension) &&
            isPreferredAddonGenerationCurrent(resolutionGeneration)
        ) {
          resolvedFromAddon[mediaId] = cachedStream.isFromExtension
          if (
            downloadCache.isCached(
              mediaId,
              dataSpec.position,
              if (dataSpec.length >= 0) dataSpec.length else 1,
            )
          ) {
            scope.launch(Dispatchers.IO) { recoverSong(mediaId, isOfflinePlayback = true) }
            return@Factory cachedStream.resolve(dataSpec)
          }

          if (playerCache.isCached(mediaId, dataSpec.position, CHUNK_LENGTH)) {
            scope.launch(Dispatchers.IO) { recoverSong(mediaId, isOfflinePlayback = true) }
            return@Factory cachedStream.resolve(dataSpec)
          }

          scope.launch(Dispatchers.IO) { recoverSong(mediaId, isOfflinePlayback = true) }
          return@Factory cachedStream.resolve(dataSpec)
        }
      } else {
        Timber.tag("MusicService").i("BYPASSING CACHE for $mediaId due to quality change")
      }

      Timber.tag("MusicService").i("FETCHING STREAM: $mediaId | quality=$lockedQuality")
      var isAddonStream = false
      val playbackData =
        runBlocking(Dispatchers.IO) {
            if (mediaId.startsWith("navidrome_")) {
              val rawId = mediaId.removePrefix("navidrome_")
              val streamUrl = navidromeRepository.getStreamUrl(rawId)
              if (streamUrl != null) {
                isAddonStream = true
                return@runBlocking Result.success(
                  PlaybackData(
                    audioConfig = null,
                    videoDetails = null,
                    playbackTracking = null,
                    format =
                      PlayerResponse.StreamingData.Format(
                        itag = 0,
                        url = streamUrl,
                        mimeType = "audio/flac",
                        bitrate = 1411000,
                        width = null,
                        height = null,
                        contentLength = null,
                        quality = "Lossless (Subsonic)",
                        fps = null,
                        qualityLabel = null,
                        averageBitrate = 1411000,
                        audioQuality = "AUDIO_QUALITY_LOSSLESS",
                        approxDurationMs = null,
                        audioSampleRate = 44100,
                        audioChannels = 2,
                        loudnessDb = null,
                        lastModified = null,
                        signatureCipher = null,
                        cipher = null,
                        audioTrack = null,
                      ),
                    streamUrl = streamUrl,
                    streamExpiresInSeconds = 86400,
                    headers = mapOf(),
                  ),
                )
              }
            } else if (mediaId.startsWith("jellyfin_")) {
              val rawId = mediaId.removePrefix("jellyfin_")
              val streamUrl = jellyfinRepository.getStreamUrl(rawId)
              if (streamUrl != null) {
                isAddonStream = true
                return@runBlocking Result.success(
                  PlaybackData(
                    audioConfig = null,
                    videoDetails = null,
                    playbackTracking = null,
                    format =
                      PlayerResponse.StreamingData.Format(
                        itag = 0,
                        url = streamUrl,
                        mimeType = "audio/flac",
                        bitrate = 1411000,
                        width = null,
                        height = null,
                        contentLength = null,
                        quality = "Lossless (Jellyfin)",
                        fps = null,
                        qualityLabel = null,
                        averageBitrate = 1411000,
                        audioQuality = "AUDIO_QUALITY_LOSSLESS",
                        approxDurationMs = null,
                        audioSampleRate = 44100,
                        audioChannels = 2,
                        loudnessDb = null,
                        lastModified = null,
                        signatureCipher = null,
                        cipher = null,
                        audioTrack = null,
                      ),
                    streamUrl = streamUrl,
                    streamExpiresInSeconds = 86400,
                    headers = mapOf(),
                  ),
                )
              }
            }

            val dbSong = database.song(mediaId).firstOrNull()
            // Use metadata of the item actually being resolved, not the global
            // trackedMediaItem: ExoPlayer resolves N+1 while trackedMediaItem is
            // still N, which used to search/addon-resolve the wrong song and cache
            // its URL under N+1 (same audio repeated, metadata correct).
            // Player getters must run on the application (main) thread.
            val queueItem = runCatching {
              kotlinx.coroutines.withContext(Dispatchers.Main) {
                player.findNextMediaItemById(mediaId)
                  ?: player.mediaItems.find { it.mediaId == mediaId }
              }
            }
              .getOrNull()
            val queueMeta = queueItem?.metadata
            val queueMediaMetadata = queueItem?.mediaMetadata
            // Last resort only when it really is the same track.
            val trackedMeta = trackedMediaItem?.takeIf { it.mediaId == mediaId }?.mediaMetadata
            val knownTitle =
              dbSong?.song?.title
                ?: queueMeta?.title?.takeIf { it.isNotBlank() }
                ?: queueMediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() }
                ?: trackedMeta?.title?.toString()
            val knownArtist =
              dbSong?.artists?.joinToString { it.name }?.replace(" - Topic", "")
                ?: queueMeta?.artists?.joinToString(", ") { it.name }?.takeIf { it.isNotBlank() }
                ?: queueMediaMetadata?.artist?.toString()?.takeIf { it.isNotBlank() }
                ?: trackedMeta?.artist?.toString()
            val knownDuration =
              dbSong?.song?.duration?.let { if (it > 0) it * 1000L else null }
                ?: queueMeta?.duration?.takeIf { it > 0 }?.times(1000L)
                ?: trackedDurationMs.takeIf { trackedMediaItem?.mediaId == mediaId && it > 0 }

            val extStream =
              if (canUseAddon && hasEnabledAddons) {
                pendingAddonLookups.add(mediaId)
                try {
                  (if (extensionManager.hasEnabledAddons()) {
                    extensionManager.resolveStream(
                      knownTitle,
                      knownArtist,
                      knownDuration,
                      mediaId,
                      dataStore.get(PreferredAudioAddonIdKey, "").takeIf { it.isNotBlank() },
                    )
                  } else null)
                    ?: ExtraAudioSources.resolveAsAddonStream(
                      title = knownTitle,
                      artist = knownArtist,
                      enableMonochrome = dataStore.get(MonochromeSourceEnabledKey, false),
                      enableJioSaavn = dataStore.get(JioSaavnSourceEnabledKey, false),
                      query = extensionManager.searchQueryFor(knownTitle, knownArtist),
                      pick = { extensionManager.pickTrack(it, knownTitle.orEmpty(), knownArtist.orEmpty(), knownDuration) },
                    )
                } finally {
                  pendingAddonLookups.remove(mediaId)
                }
                  // A lookup that answered after the load timeout moved the song to YouTube.
                  ?.takeIf { addonAllowedFor(mediaId) }
              } else null
            Timber.tag("MusicService")
              .e(
                "ADDON STREAM RESULT: url=${extStream?.url} format=${extStream?.format} quality=${extStream?.quality} audioQuality=${extStream?.audioQuality}",
              )
            if (extStream != null) {
              isAddonStream = true
              val flac = extStream.format.contains("flac", ignoreCase = true)
              Result.success(
                PlaybackData(
                  audioConfig = null,
                  videoDetails = null,
                  playbackTracking = null,
                  format =
                    PlayerResponse.StreamingData.Format(
                      itag = 0,
                      url = extStream.url,
                      mimeType = if (flac) "audio/flac" else "audio/mpeg",
                      bitrate = if (flac) 1411000 else 320000,
                      width = null,
                      height = null,
                      contentLength = null,
                      quality = extStream.quality,
                      fps = null,
                      qualityLabel = null,
                      averageBitrate = if (flac) 1411000 else 320000,
                      audioQuality = "AUDIO_QUALITY_LOSSLESS",
                      approxDurationMs = null,
                      audioSampleRate = if (flac) 44100 else 48000,
                      audioChannels = 2,
                      loudnessDb = null,
                      lastModified = null,
                      signatureCipher = null,
                      cipher = null,
                      audioTrack = null,
                    ),
                  streamUrl = extStream.url,
                  streamExpiresInSeconds = 3600,
                  headers = mapOf(),
                ),
              )
            } else if (mediaId.startsWith("addon_")) {
              throw PlaybackException(
                "This add-on track could not be resolved. Enable its audio extension or choose another source.",
                null,
                PlaybackException.ERROR_CODE_REMOTE_ERROR,
              )
            } else if (cachedStream != null) {
              // Extension didn't have this song or failed, but we already have valid cached YouTube
              // stream!
              // Use it directly with zero network delay
              Result.success(
                PlaybackData(
                  audioConfig = null,
                  videoDetails = null,
                  playbackTracking = null,
                  format =
                    PlayerResponse.StreamingData.Format(
                      itag = 0,
                      url = cachedStream.url,
                      mimeType = "audio/webm",
                      bitrate = 160000,
                      width = null,
                      height = null,
                      contentLength = null,
                      quality = lockedQuality.name,
                      fps = null,
                      qualityLabel = null,
                      averageBitrate = 160000,
                      audioQuality = "AUDIO_QUALITY_MEDIUM",
                      approxDurationMs = null,
                      audioSampleRate = 48000,
                      audioChannels = 2,
                      loudnessDb = null,
                      lastModified = null,
                      signatureCipher = null,
                      cipher = null,
                      audioTrack = null,
                    ),
                  streamUrl = cachedStream.url,
                  streamExpiresInSeconds =
                    ((cachedStream.expiresAtMs - System.currentTimeMillis()) / 1000L)
                      .coerceAtLeast(60L)
                      .toInt(),
                  headers = cachedStream.headers,
                ),
              )
            } else {
              YTPlayerUtils.playerResponseForPlayback(
                videoId = mediaId,
                audioQuality = lockedQuality,
                connectivityManager = connectivityManager
              )
            }
          }
          .getOrElse { throwable ->
            when (throwable) {
              is PlaybackException -> throw throwable
              is java.net.ConnectException,
              is java.net.UnknownHostException -> {
                throw PlaybackException(
                  getString(R.string.error_no_internet),
                  throwable,
                  PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                )
              }
              is java.net.SocketTimeoutException -> {
                throw PlaybackException(
                  getString(R.string.error_timeout),
                  throwable,
                  PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                )
              }
              else ->
                throw PlaybackException(
                  getString(R.string.error_unknown),
                  throwable,
                  PlaybackException.ERROR_CODE_REMOTE_ERROR,
                )
            }
          }

      if (!isPreferredAddonGenerationCurrent(resolutionGeneration)) {
        throw PlaybackException(
          "Audio source changed while resolving the stream.",
          null,
          PlaybackException.ERROR_CODE_REMOTE_ERROR,
        )
      }
      val nonNullPlayback = requireNotNull(playbackData) { getString(R.string.error_unknown) }
      run {
        val format = nonNullPlayback.format

        var targetCacheKey = mediaId

        if (dbFormat != null && shouldBypassCache) {
          Timber.tag(TAG).i("Bypassed cache. Using custom cache key to prevent intercept.")
          targetCacheKey = "${mediaId}_diff"
        }

        val loudnessDb = nonNullPlayback.audioConfig?.loudnessDb
        val perceptualLoudnessDb = nonNullPlayback.audioConfig?.perceptualLoudnessDb

        Timber.tag(TAG)
          .d(
            "Storing format for $mediaId with loudnessDb: $loudnessDb, perceptualLoudnessDb: $perceptualLoudnessDb",
          )
        if (loudnessDb == null && perceptualLoudnessDb == null) {
          Timber.tag(TAG).w("No loudness data available from YouTube for video: $mediaId")
        }

        if (!isFullyDownloaded || targetCacheKey == mediaId) {
          database.query {
            upsert(
              FormatEntity(
                id = mediaId,
                itag = format.itag,
                mimeType = format.mimeType.split(";")[0],
                codecs =
                  if (format.mimeType.contains("flac", ignoreCase = true)) "flac"
                  else if (format.mimeType.contains("alac", ignoreCase = true)) "alac"
                  else
                    format.mimeType
                      .substringAfter("codecs=", "\"\"")
                      .substringBefore(";")
                      .removeSurrounding("\"")
                      .takeIf { it.isNotEmpty() } ?: "unknown",
                bitrate = format.bitrate,
                sampleRate = format.audioSampleRate,
                contentLength = format.contentLength ?: 0L,
                loudnessDb = loudnessDb,
                perceptualLoudnessDb = perceptualLoudnessDb,
                playbackUrl = nonNullPlayback.playbackTracking?.videostatsPlaybackUrl?.baseUrl,
              ),
            )
          }
        }
        scope.launch(Dispatchers.IO) { recoverSong(mediaId, nonNullPlayback) }

        if (bypassCacheForQualityChange.remove(mediaId)) {
          Timber.tag("MusicService").d("Cleared bypass cache flag for $mediaId after fresh fetch")
        }

        val stream = ResolvedStream.from(nonNullPlayback, isFromExtension = isAddonStream)
        if (
          !cacheStreamIfCurrentPreferredAddonGeneration(
            resolutionGeneration,
            "${mediaId}_${lockedQuality.name}",
            stream,
            mediaId,
            urlGeneration,
          )
        ) {
          throw PlaybackException(
            "Audio source changed while resolving the stream.",
            null,
            PlaybackException.ERROR_CODE_REMOTE_ERROR,
          )
        }
        resolvedFromAddon[mediaId] = isAddonStream
        if (isAddonStream) addonStreamOpenedAt[mediaId] = System.currentTimeMillis()
        if (targetCacheKey == mediaId && !isFullyDownloaded) {
          claimPlayerCache(mediaId, isAddonStream, dbFormat?.codecs, stream.url, lockedQuality)
        }
        return@Factory stream.resolve(dataSpec.buildUpon().setKey(targetCacheKey).build())
      }
    }
  }

  private fun createMediaSourceFactory() =
    DefaultMediaSourceFactory(
      createDataSourceFactory(),
      androidx.media3.extractor.DefaultExtractorsFactory(),
    )

  private fun createRenderersFactory(
    eqProcessor: CustomEqualizerAudioProcessor,
    silenceProcessor: SilenceDetectorAudioProcessor,
    duckProcessor: AutomixDuckAudioProcessor,
    stereoWidener: StereoWidenerAudioProcessor,
    spatialReverb: SpatialReverbAudioProcessor,
  ) =
    object : DefaultRenderersFactory(this) {
        override fun buildAudioSink(
          context: Context,
          enableFloatOutput: Boolean,
          enableAudioTrackPlaybackParams: Boolean,
        ): androidx.media3.exoplayer.audio.AudioSink {
          val defaultSink =
            DefaultAudioSink.Builder(this@MusicService)
              .setEnableFloatOutput(enableFloatOutput)
              .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
              .setAudioProcessorChain(
                DefaultAudioSink.DefaultAudioProcessorChain(
                  arrayOf(
                    eqProcessor,
                    duckProcessor,
                    silenceProcessor,
                    stereoWidener,
                    spatialReverb,
                  ),
                  SilenceSkippingAudioProcessor(2_000_000, 20_000, 256),
                  SonicAudioProcessor(),
                ),
              )
              .build()

          val usbSink =
            UsbDacAudioSink(
              driver = usbAudioDriver,
              dacConnectionProvider = {
                usbDacManager.activeDacFlow.value as? echo.music.usbaudio.DacDeviceState.Connected
              },
            )

          return AudioSinkSelector.createRoutingSink(
            defaultAudioSink = defaultSink,
            usbDacAudioSink = usbSink,
            isBitPerfectActive = {
              val dacConnected =
                usbDacManager.activeDacFlow.value is echo.music.usbaudio.DacDeviceState.Connected
              isBitPerfectEnabled && dacConnected
            },
          )
        }
      }
      .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

  override fun onPlaybackStatsReady(
    eventTime: AnalyticsListener.EventTime,
    playbackStats: PlaybackStats,
  ) {
    val mediaItem = eventTime.timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem
    val historyDurationMs = dataStore[HistoryDuration]?.times(1000f) ?: 30000f

    if (
      playbackStats.totalPlayTimeMs >= historyDurationMs &&
        !dataStore.get(PauseListenHistoryKey, false)
    ) {
      database.query {
        incrementTotalPlayTime(mediaItem.mediaId, playbackStats.totalPlayTimeMs)
        try {
          insert(
            Event(
              songId = mediaItem.mediaId,
              timestamp = LocalDateTime.now(),
              playTime = playbackStats.totalPlayTimeMs,
            ),
          )
        } catch (_: SQLException) {}
      }

      val meta = mediaItem.metadata
      val title = meta?.title ?: mediaItem.mediaMetadata.title?.toString().orEmpty()
      val artist =
        meta?.artists?.joinToString(", ") { it.name }
          ?: mediaItem.mediaMetadata.artist?.toString().orEmpty()
      val window = eventTime.timeline.getWindow(eventTime.windowIndex, Timeline.Window())
      val durationMs =
        if (window.durationMs > 0 && window.durationMs != C.TIME_UNSET) {
          window.durationMs
        } else {
          meta?.duration?.takeIf { it > 0 }?.toLong()?.times(1000L) ?: 0L
        }
      val completed =
        if (durationMs > 0L) {
          (playbackStats.totalPlayTimeMs.toFloat() / durationMs.toFloat()) >= 0.85f
        } else {
          playbackStats.totalPlayTimeMs >= historyDurationMs
        }
      scope.launch(Dispatchers.IO) {
        songPlayStatsRepository.recordListenedMs(
          title = title,
          artist = artist,
          videoId = mediaItem.mediaId,
          artworkUrl = meta?.thumbnailUrl ?: mediaItem.mediaMetadata.artworkUri?.toString(),
          listenedMs = playbackStats.totalPlayTimeMs,
          completed = completed,
        )
        if (completed && dataStore.get(AutoDownloadOnListenKey, false)) {
          // Only cache tracks with repeated completed listens and recent activity.
          // Failed *automatic* downloads stay eligible so enqueueAutomaticDownload can retry them.
          // Every other existing entry is excluded: queued, downloading, paused, completed and
          // removing ones, and any manual download (failed or not), which stays the user's own.
          // A removed song becomes eligible again on a later listen once the removal has completed.
          val downloads = downloadUtil.downloads.value
          val candidates =
            songPlayStatsRepository.automaticDownloadCandidates(
              sinceMillis = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L,
              isExcluded = { songId ->
                // Non-YouTube IDs (e.g. local tracks) can never be downloaded, so keep them from
                // filling the candidate window; enqueueAutomaticDownload still checks as a guard.
                val download = downloads[songId]
                val retryableAutomatic =
                  download != null &&
                    download.state == androidx.media3.exoplayer.offline.Download.STATE_FAILED &&
                    DownloadUtil.isAutomaticDownload(download)
                !YOUTUBE_VIDEO_ID.matches(songId) || (download != null && !retryableAutomatic)
              },
              // Unlimited cap (0): return every eligible candidate. A configured cap keeps the
              // bounded window; enqueueAutomaticDownload enforces the cap itself.
              limit =
                if (dataStore.get(AutoDownloadLimitKey, 25) <= 0) Int.MAX_VALUE else 1000,
            )
          candidates.forEach { candidate ->
            candidate.videoId?.takeIf { it.isNotBlank() }?.let { songId ->
              enqueueAutomaticDownload(songId, candidate.title)
            }
          }
        }
      }
    }

    if (
      playbackStats.totalPlayTimeMs >= historyDurationMs &&
        !dataStore.get(PauseListenHistoryKey, false) &&
        !YouTube.cookie.isNullOrEmpty()
    ) {
      scope.launch(Dispatchers.IO) {
        val playbackUrl =
          database.format(mediaItem.mediaId).first()?.playbackUrl
            ?: YTPlayerUtils.playerResponseForMetadata(mediaItem.mediaId, null)
              .getOrNull()
              ?.playbackTracking
              ?.videostatsPlaybackUrl
              ?.baseUrl
        playbackUrl?.let {
          YouTube.registerPlayback(null, it).onFailure { reportException(it) }
        }
      }
    }
  }

  private fun saveQueueToDisk() {
    if (!queueRestored) {
      Timber.tag(TAG).d("Skipping saveQueueToDisk - queue has not been restored yet")
      return
    }

    if (player.mediaItemCount == 0) {
      Timber.tag(TAG).d("Skipping saveQueueToDisk - no media items in player")
      return
    }

    try {

      val timeline = player.currentTimeline
      val shuffledIndicesList =
        if (!timeline.isEmpty && player.shuffleModeEnabled) {
          val indices = mutableListOf<Int>()
          var index = timeline.getFirstWindowIndex(true)
          while (index != androidx.media3.common.C.INDEX_UNSET) {
            indices.add(index)
            index =
              timeline.getNextWindowIndex(
                index,
                androidx.media3.common.Player.REPEAT_MODE_OFF,
                true,
              )
          }
          indices
        } else null

      val persistQueue =
        currentQueue
          .toPersistQueue(
            title = queueTitle,
            items = player.mediaItems.mapNotNull { it.metadata },
            mediaItemIndex = player.currentMediaItemIndex,
            position = player.currentPosition,
          )
          .copy(shuffledIndices = shuffledIndicesList)

      val persistAutomix =
        PersistQueue(
          title = "automix",
          items = automixItems.value.mapNotNull { it.metadata },
          mediaItemIndex = 0,
          position = 0,
        )

      val persistPlayerState =
        PersistPlayerState(
          playWhenReady = player.playWhenReady,
          repeatMode = player.repeatMode,
          shuffleModeEnabled = player.shuffleModeEnabled,
          volume = restorePlayerVolume(playerVolume.value),
          currentPosition = player.currentPosition,
          currentMediaItemIndex = player.currentMediaItemIndex,
          playbackState = player.playbackState,
        )

      runCatching {
        filesDir.resolve(PERSISTENT_QUEUE_FILE).outputStream().use { fos ->
          ObjectOutputStream(fos).use { oos -> oos.writeObject(persistQueue) }
        }
        Timber.tag(TAG).d("Queue saved successfully")
      }
        .onFailure {
          Timber.tag(TAG).e(it, "Failed to save queue")
          reportException(it)
        }

      runCatching {
        filesDir.resolve(PERSISTENT_AUTOMIX_FILE).outputStream().use { fos ->
          ObjectOutputStream(fos).use { oos -> oos.writeObject(persistAutomix) }
        }
        Timber.tag(TAG).d("Automix saved successfully")
      }
        .onFailure {
          Timber.tag(TAG).e(it, "Failed to save automix")
          reportException(it)
        }

      runCatching {
        filesDir.resolve(PERSISTENT_PLAYER_STATE_FILE).outputStream().use { fos ->
          ObjectOutputStream(fos).use { oos -> oos.writeObject(persistPlayerState) }
        }
        Timber.tag(TAG).d("Player state saved successfully")
      }
        .onFailure {
          Timber.tag(TAG).e(it, "Failed to save player state")
          reportException(it)
        }
    } catch (e: Exception) {
      Timber.tag(TAG).e(e, "Error during queue save operation")
      reportException(e)
    }
  }

  override fun onDestroy() {
    isRunning = false
    instanceRef = null
    savePodcastPosition()
    crossfadeTriggerJob?.cancel()
    crossfadeJob?.cancel()
    releasePrebuffered()
    secondaryPlayer?.release()
    secondaryPlayer = null
    if (fadingPlayer != null) cleanupCrossfade()

    try {
      unregisterReceiver(screenStateReceiver)
    } catch (e: Exception) {}

    audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
    usbDacManager.unregister()
    castConnectionHandler?.release()
    if (dataStore.get(PersistentQueueKey, true)) {
      saveQueueToDisk()
    }
    DiscordPresenceManager.stop()
    connectivityObserver.unregister()
    releaseWifiLock()
    abandonAudioFocus()
    releaseLoudnessEnhancer()
    try {
      fadingLoudnessEnhancer?.release()
    } catch (e: Exception) {
      Timber.tag(TAG).d(e, "Failed releasing fading enhancer on destroy")
    } finally {
      fadingLoudnessEnhancer = null
    }
    screenOffVolumeKeyController?.release()
    screenOffVolumeKeyController = null
    releaseMediaSessionSafely()
    player.removeListener(this)
    player.removeListener(sleepTimer)
    playerSilenceProcessors.remove(player)
    playerStereoWideners.remove(player)
    playerEqProcessors.remove(player)?.let { dspController.removeAudioProcessor(it) }

    player.release()
    discordUpdateJob?.cancel()
    scope.cancel()
    super.onDestroy()
  }

  override fun onBind(intent: Intent?) = super.onBind(intent) ?: binder

  override fun onTaskRemoved(rootIntent: Intent?) {
    super.onTaskRemoved(rootIntent)
    if (!::player.isInitialized) return

    if (dataStore.get(PersistentQueueKey, true)) {
      saveQueueToDisk()
    }
    if (
      !shouldStopPlaybackOnTaskRemoval(
        dataStore.get(echo.music.iad1tya.constants.StopMusicOnTaskClearKey, true),
        player.playWhenReady,
        player.playbackState,
      )
    )
      return

    Timber.tag(TAG).d("App task removed while playback is inactive; stopping service")

    crossfadeTriggerJob?.cancel()
    crossfadeJob?.cancel()
    releasePrebuffered()
    fadingPlayer?.pause()
    secondaryPlayer?.pause()
    player.playWhenReady = false
    player.stop()

    stopForeground(STOP_FOREGROUND_REMOVE)
    getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)

    releaseMediaSessionSafely()
    stopSelf()
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) =
    if (::mediaSession.isInitialized && !isSessionReleased) mediaSession else null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      MusicWidgetReceiver.ACTION_PLAY_PAUSE -> {
        if (player.isPlaying) player.pause() else player.play()
        updateWidgetUI(player.isPlaying)
      }
      MusicWidgetReceiver.ACTION_LIKE -> {
        toggleLike()
      }
      MusicWidgetReceiver.ACTION_NEXT -> {
        player.seekToNext()
        updateWidgetUI(player.isPlaying)
      }
      MusicWidgetReceiver.ACTION_PREVIOUS -> {
        player.seekToPrevious()
        updateWidgetUI(player.isPlaying)
      }
      MusicWidgetReceiver.ACTION_SHUFFLE -> {
        player.shuffleModeEnabled = !player.shuffleModeEnabled
        updateWidgetUI(player.isPlaying)
      }
      MusicWidgetReceiver.ACTION_REPEAT -> {
        val nextRepeat =
          when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
          }
        player.repeatMode = nextRepeat
        updateWidgetUI(player.isPlaying)
      }
      MusicWidgetReceiver.ACTION_MUTE -> {
        toggleMute()
        updateWidgetUI(player.isPlaying)
      }
      MusicWidgetReceiver.ACTION_SKIP_TO_QUEUE_ITEM -> {
        val targetIndex = intent.getIntExtra(MusicWidgetReceiver.EXTRA_QUEUE_INDEX, -1)
        if (targetIndex in 0 until player.mediaItemCount) {
          player.seekToDefaultPosition(targetIndex)
          if (!player.isPlaying) player.play()
          updateWidgetUI(true)
        }
      }
      MusicWidgetReceiver.ACTION_UPDATE_WIDGET -> {
        updateWidgetUI(player.isPlaying)
      }
      "echo.music.iad1tya.ACTION_CLEAR_SONG_CACHE" -> {
        val songId = intent.getStringExtra("songId")
        if (songId != null) {
          songUrlCache.keys
            .filter { it.startsWith("${songId}_") }
            .forEach { songUrlCache.remove(it) }
        }
      }
    }

    return super.onStartCommand(intent, flags, startId)
  }

  private fun updateWidgetUI(
    isPlaying: Boolean,
    skipUnchangedAdaptive: Boolean = false,
  ) {
    scope.launch {
      try {
        val activeMeta =
          (if (::player.isInitialized) player.currentMetadata else null) ?: currentMediaMetadata.value
        val songData = currentSong.value?.takeIf { activeMeta == null || it.song.id == activeMeta.id }
        val display =
          resolveWidgetTrackDisplay(
            songTitle = songData?.song?.title,
            songArtist = songData?.artists?.joinToString(", ") { it.name },
            songThumbnailUrl = songData?.song?.thumbnailUrl,
            metadataTitle = activeMeta?.title,
            metadataArtist = activeMeta?.artists?.joinToString(", ") { it.name },
            metadataThumbnailUrl = activeMeta?.thumbnailUrl,
            fallbackTitle = getString(R.string.no_song_playing),
            fallbackArtist = getString(R.string.tap_to_open),
          )
        val songTitle = display.title
        val artistName = display.artist
        val artworkUri = display.artworkUri
        val isLiked = songData?.song?.liked == true

        val queueItems = mutableListOf<WidgetQueueItem>()
        if (::player.isInitialized && player.mediaItemCount > 0) {
          val currentIndex = player.currentMediaItemIndex
          val timeline = player.currentTimeline
          val visited = mutableSetOf<Int>()
          if (!timeline.isEmpty) {
            val repeatForQueue =
              if (player.repeatMode == Player.REPEAT_MODE_ALL) Player.REPEAT_MODE_ALL
              else Player.REPEAT_MODE_OFF
            var nextIdx =
              timeline.getNextWindowIndex(currentIndex, repeatForQueue, player.shuffleModeEnabled)
            while (
              nextIdx != C.INDEX_UNSET &&
                nextIdx != currentIndex &&
                nextIdx !in visited &&
                queueItems.size < 50
            ) {
              visited.add(nextIdx)
              val mediaItem = player.getMediaItemAt(nextIdx)
              val title = mediaItem.mediaMetadata.title?.toString() ?: "Track ${nextIdx + 1}"
              val artist = mediaItem.mediaMetadata.artist?.toString() ?: ""
              queueItems.add(WidgetQueueItem(nextIdx, title, artist, false))
              nextIdx =
                timeline.getNextWindowIndex(nextIdx, repeatForQueue, player.shuffleModeEnabled)
            }
          }
          if (queueItems.isEmpty() && player.mediaItemCount > 1) {
            val count = player.mediaItemCount
            val upcomingCount = minOf(50, count - 1)
            for (i in 1..upcomingCount) {
              val itemIndex = (currentIndex + i) % count
              val mediaItem = player.getMediaItemAt(itemIndex)
              val title = mediaItem.mediaMetadata.title?.toString() ?: "Track ${itemIndex + 1}"
              val artist = mediaItem.mediaMetadata.artist?.toString() ?: ""
              queueItems.add(WidgetQueueItem(itemIndex, title, artist, false))
            }
          }
        }

        widgetManager.updateWidgets(
          title = songTitle,
          artist = artistName,
          artworkUri = artworkUri,
          isPlaying = isPlaying,
          isLiked = isLiked,
          duration = if (player.duration != C.TIME_UNSET) player.duration else 0,
          currentPosition = player.currentPosition,
          isShuffle = if (::player.isInitialized) player.shuffleModeEnabled else false,
          repeatMode = if (::player.isInitialized) player.repeatMode else Player.REPEAT_MODE_OFF,
          isMuted = isMuted.value,
          queueItems = queueItems,
          skipUnchangedAdaptive = skipUnchangedAdaptive,
        )
      } catch (e: Exception) {
        Timber.tag(TAG).w(e, "Failed to update home screen widgets")
      }
    }
  }

  private var widgetUpdateJob: Job? = null

  private fun startWidgetUpdates() {
    widgetUpdateJob?.cancel()
    widgetUpdateJob = scope.launch {
      while (isActive) {
        if (player.isPlaying) {
          updateWidgetUI(true, skipUnchangedAdaptive = true)
        }
        // Each tick fully rebuilds and re-sends the widget's RemoteViews (album art
        // included) over binder IPC to the launcher. At 200ms that's 5 full widget
        // rebuilds/sec, well past what the platform's RemoteViews update pipeline
        // renders smoothly — the progress bar visibly stutters instead of animating.
        // 1s keeps it live without saturating that pipeline.
        delay(1000)
      }
    }
  }

  private fun stopWidgetUpdates() {
    widgetUpdateJob?.cancel()
    widgetUpdateJob = null
  }

  private fun shareSong() {
    val songData = currentSong.value
    val songId = songData?.song?.id ?: return

    val shareIntent =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "https://share.echomusic.fun/watch?v=$songId")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    startActivity(
      Intent.createChooser(shareIntent, null).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
    )
  }

  suspend fun getStreamUrl(
    mediaId: String,
    title: String? = null,
    artist: String? = null,
  ): String? =
    withContext(Dispatchers.IO) {
      val resolutionGeneration = preferredAddonGeneration.get()
      try {
        val dbSong = database.song(mediaId).firstOrNull()
        val knownTitle = title?.takeIf { it.isNotBlank() } ?: dbSong?.song?.title
        val knownArtist =
          artist?.takeIf { it.isNotBlank() }
            ?: dbSong?.artists?.joinToString(", ") { it.name }?.replace(" - Topic", "")
        val knownDuration = dbSong?.song?.duration?.takeIf { it > 0 }?.times(1000L)
        val preferExtensionAudio = runCatching {
          dataStore.get(PreferExtensionAudioKey, true)
        }
          .getOrDefault(true)
        val isDataSaver = runCatching {
          dataStore.get(echo.music.iad1tya.constants.DataSaverEnabledKey, false)
        }
          .getOrDefault(false)
        val canUseAddon = !isDataSaver && (preferExtensionAudio || audioQuality.permitsAddons())

        val monoEnabled = dataStore.get(MonochromeSourceEnabledKey, false)
        val saavnEnabled = dataStore.get(JioSaavnSourceEnabledKey, false)
        if (canUseAddon && (extensionManager.hasEnabledAddons() || monoEnabled || saavnEnabled)) {
          val extensionStream =
            (if (extensionManager.hasEnabledAddons()) {
              extensionManager.resolveStream(
                knownTitle,
                knownArtist,
                knownDuration,
                mediaId,
                dataStore.get(PreferredAudioAddonIdKey, "").takeIf { it.isNotBlank() },
              )
            } else null)
              ?: ExtraAudioSources.resolveAsAddonStream(
                title = knownTitle,
                artist = knownArtist,
                enableMonochrome = monoEnabled,
                enableJioSaavn = saavnEnabled,
                query = extensionManager.searchQueryFor(knownTitle, knownArtist),
                pick = { extensionManager.pickTrack(it, knownTitle.orEmpty(), knownArtist.orEmpty(), knownDuration) },
              )
          if (!isPreferredAddonGenerationCurrent(resolutionGeneration)) return@withContext null
          if (extensionStream != null) return@withContext extensionStream.url
        }

        // Add-on IDs are provider-specific synthetic IDs, not YouTube video IDs.
        if (mediaId.startsWith("addon_")) return@withContext null
        if (!isPreferredAddonGenerationCurrent(resolutionGeneration)) return@withContext null

        YTPlayerUtils.playerResponseForPlayback(
            videoId = mediaId,
            audioQuality = audioQuality,
            connectivityManager = connectivityManager,
          )
          .getOrNull()
          ?.streamUrl
          ?.takeIf { isPreferredAddonGenerationCurrent(resolutionGeneration) }
      } catch (e: Exception) {
        timber.log.Timber.e(e, "Failed to get stream URL for Cast")
        null
      }
    }

  private fun initializeCast() {
    if (dataStore.get(echo.music.iad1tya.constants.EnableGoogleCastKey, true)) {
      try {
        castConnectionHandler = CastConnectionHandler(this, scope, this)
        if (castConnectionHandler?.initialize() != true) {
          castConnectionHandler?.release()
          castConnectionHandler = null
          timber.log.Timber.w("Google Cast not available on this device")
        } else {
          timber.log.Timber.d("Google Cast initialized")
        }
      } catch (e: RuntimeException) {
        timber.log.Timber.e(e, "Google Play Services not available for Cast")
        castConnectionHandler?.release()
        castConnectionHandler = null
      } catch (e: Exception) {
        timber.log.Timber.e(e, "Failed to initialize Google Cast")
        castConnectionHandler?.release()
        castConnectionHandler = null
      }
    }
  }

  override fun onPositionDiscontinuity(
    oldPosition: Player.PositionInfo,
    newPosition: Player.PositionInfo,
    reason: Int,
  ) {
    if (reason == Player.DISCONTINUITY_REASON_SEEK) {
      lastPlaybackJumpAtMs = System.currentTimeMillis()
      readySinceJump = false
      prepareAutomixForCurrentPair()
      scheduleCrossfade()
    }
  }

  /**
   * Playback waiting for data in the middle of an addon stream: repeated, it means the connection
   * cannot keep up with lossless (see [losslessFitsNetwork]). Waits right after a seek or a track
   * change are expected and do not count.
   */
  private fun noteAddonStall(@Player.State playbackState: Int) {
    if (playbackState == Player.STATE_BUFFERING && player.playWhenReady) watchAddonLoading()
    if (playbackState == Player.STATE_READY) {
      readySinceJump = true
      return
    }
    if (playbackState != Player.STATE_BUFFERING || !player.playWhenReady) return
    // A song still loading has not stalled: the addon lookup and the first bytes of a FLAC can
    // take longer than the grace below, and counting that turned lossless off for every song.
    if (!readySinceJump) return
    if (System.currentTimeMillis() - lastPlaybackJumpAtMs < STALL_GRACE_MS) return
    val mediaId = player.currentMediaItem?.mediaId ?: return
    if (!isPlayingFromAddon(mediaId)) return
    recordAddonStall(System.currentTimeMillis())
    android.util.Log.i(
      "ExtensionManager",
      "Lossless stream stalled on $mediaId" +
        if (losslessPausedForStalls()) ": next songs from YouTube for a while" else "",
    )
  }

  private var addonLoadWatchdog: Job? = null

  /**
   * A song from the addon still loading after [ADDON_LOAD_TIMEOUT_MS], at its start or in the
   * middle, plays from YouTube from where it is: on a weak signal a FLAC took 20 seconds to
   * start. The wait counts as a stall towards pausing lossless. With "Lossless" chosen in the
   * settings the song waits for its FLAC instead.
   */
  private fun watchAddonLoading() {
    if (addonLoadWatchdog?.isActive == true) return
    if (getEffectiveAudioQuality() == AudioQuality.LOSSLESS) return
    addonLoadWatchdog =
      scope.launch(Dispatchers.Main) {
        var watchedId: String? = null
        var since = 0L
        while (playerInitialized.value) {
          if (player.playbackState != Player.STATE_BUFFERING || !player.playWhenReady) return@launch
          val mediaId = player.currentMediaItem?.mediaId ?: return@launch
          val now = System.currentTimeMillis()
          if (mediaId != watchedId) {
            watchedId = mediaId
            since = now
          } else if (hasYouTubeFallback(mediaId) && addonLoadTimedOut(mediaId, since, now)) {
            // A stall already counted when this wait began is not counted again.
            if (lastStallCountedAtMs < since) recordAddonStall(now)
            fallBackToYouTube(mediaId, paced = false, "still loading after ${(now - since) / 1000} s")
            watchedId = null
          }
          delay(500L)
        }
      }
  }

  /**
   * The lookup and the stream have their own time: the addon search (up to three queries and a
   * link request) took most of a shared 8 seconds, so FLACs found in time went to YouTube.
   */
  private fun addonLoadTimedOut(mediaId: String, since: Long, now: Long): Boolean {
    if (mediaId in pendingAddonLookups) return now - since >= ADDON_LOOKUP_TIMEOUT_MS
    if (!isPlayingFromAddon(mediaId)) return false
    val streamSince = maxOf(since, addonStreamOpenedAt[mediaId] ?: since)
    return now - streamSince >= ADDON_LOAD_TIMEOUT_MS
  }

  private fun currentAutomixPair(): AutomixPair? {
    val currentId = player.currentMediaItem?.mediaId ?: return null
    val repeatOne = cachedRepeatMode == REPEAT_MODE_ONE
    val nextId =
      if (repeatOne) {
        currentId
      } else {
        val nextIndex = player.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return null
        player.getMediaItemAt(nextIndex).mediaId
      }
    return AutomixPair(currentId, nextId)
  }

  private fun prepareAutomixForCurrentPair() {
    if (!automixEnabled || !crossfadeEnabled || isCrossfading.value) return
    val pair = currentAutomixPair() ?: return
    maybeAnalyzeBeat(pair.currentId, BeatAnalysisPriority.IMMEDIATE)
    if (pair.nextId != pair.currentId) {
      maybeAnalyzeBeat(pair.nextId, BeatAnalysisPriority.IMMEDIATE)
    }
  }

  private fun isAutomixPlanCurrent(plan: AutomixPlan): Boolean {
    val pair = currentAutomixPair() ?: return false
    return pair.currentId == plan.currentId && pair.nextId == plan.nextId
  }

  private fun isManualSkipFadeEnabled(): Boolean =
    crossfadeEnabled &&
      crossfadeManualSkip &&
      !isCrossfading.value &&
      castConnectionHandler?.isCasting?.value != true

  /** The volume the player should be at right now (mute and focus ducking included). */
  private fun skipFadeTargetVolume(): Float =
    when {
      isMuted.value -> 0f
      lastAudioFocusState == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
        playerVolume.value * 0.2f
      else -> playerVolume.value
    }

  /**
   * Runs a manual skip (Next/Previous) with a short fade: the current song fades out quickly,
   * then [skip] runs and the next song fades in once it is actually playing. Unlike the end-of-song
   * crossfade there is no overlap, so the skip still responds immediately. Skips right away (no
   * fade-out) when the option is off, nothing is playing, or a fade is already in progress, so
   * repeated presses still skip every time; with the option on, the new song still fades in.
   */
  fun runWithSkipFade(towardNext: Boolean, skip: () -> Unit) {
    // A skip still waiting on its fade-out goes first, so this one starts from where it lands.
    settlePendingSkip()
    if (!isManualSkipFadeEnabled() || !player.isPlaying || skipFadeJob?.isActive == true) {
      runOwnSkip(skip)
      // Restarts a running fade-in too, so this song gets its own wait and full ramp.
      if (isManualSkipFadeEnabled()) fadeInAfterSkip()
      return
    }
    pendingSkip = skip
    skipFadePendingNext = towardNext
    skipFadePendingTarget = if (towardNext) player.nextMediaItemIndex else C.INDEX_UNSET
    skipFadeJob = scope.launch {
      val start = player.volume
      try {
        for (step in 1..SKIP_FADE_STEPS) {
          // `start` shapes the fade; the cap keeps a mute or focus duck effective mid-fade.
          player.volume =
            minOf(start * (1f - step.toFloat() / SKIP_FADE_STEPS), skipFadeTargetVolume())
          delay(SKIP_FADE_OUT_MS / SKIP_FADE_STEPS)
        }
      } finally {
        // Never leave the old song silent if this was cancelled before the skip.
        if (!isActive) {
          if (pendingSkip === skip) pendingSkip = null
          player.volume = skipFadeTargetVolume()
        }
      }
      pendingSkip = null
      runOwnSkip(skip)
      // Crossfade was held off during the fade; re-arm it for whatever is playing now (track
      // changes re-arm it too, this covers a skip that had nowhere to go).
      scheduleCrossfade()
      awaitPlayingThenFadeIn()
    }
  }

  /**
   * Runs a skip still waiting on its fade-out right now, so a command that follows (Previous
   * deciding whether to restart, another skip) sees where it lands and isn't undone by it later.
   */
  fun settlePendingSkip() {
    val skip = pendingSkip ?: return
    pendingSkip = null
    if (skipFadeJob?.isActive != true) return
    skipFadeJob?.cancel()
    runOwnSkip(skip)
    scheduleCrossfade()
    fadeInAfterSkip()
  }

  /** Runs [skip] marked as ours, so the transition it causes isn't taken for a queue pick. */
  private fun runOwnSkip(skip: () -> Unit) {
    inOwnSkip = true
    try {
      skip()
    } finally {
      inOwnSkip = false
    }
  }

  private fun fadeInAfterSkip() {
    // Cancel right away so a pending fade-out can't still run its skip before this starts.
    val previous = skipFadeJob?.also { it.cancel() }
    skipFadeJob = scope.launch {
      // Let the cancelled job finish its cleanup before this fade-in takes over the volume.
      previous?.join()
      awaitPlayingThenFadeIn()
    }
  }

  /** Holds the new song silent until it really plays, then ramps up; always restores volume. */
  private suspend fun awaitPlayingThenFadeIn() {
    try {
      player.volume = 0f
      var waited = 0L
      while (
        !(player.isPlaying && player.playbackState == Player.STATE_READY) &&
          waited < SKIP_FADE_MAX_WAIT_MS
      ) {
        delay(50L)
        waited += 50L
      }
      for (step in 1..SKIP_FADE_STEPS) {
        player.volume = skipFadeTargetVolume() * step / SKIP_FADE_STEPS
        delay(SKIP_FADE_IN_MS / SKIP_FADE_STEPS)
      }
    } finally {
      player.volume = skipFadeTargetVolume()
    }
  }

  private fun scheduleCrossfade() {
    crossfadeTriggerJob?.cancel()
    crossfadeTriggerJob = null
    releasePrebuffered()
    if (pauseAtEndOwner != null && pauseAtEndOwner === currentQueue) return
    if (
      !crossfadeEnabled || player.duration == C.TIME_UNSET || player.duration <= crossfadeDuration
    )
      return
    // Fading would cut speech, and the swap would skip an episode's resume and speed.
    if (isCurrentEpisode || isNextItemEpisode()) return
    if (crossfadeGapless && isNextItemGapless()) return
    if (!player.hasNextMediaItem() && player.repeatMode != REPEAT_MODE_ONE) return

    val baseTriggerTime = player.duration - crossfadeDuration.toLong()
    if (baseTriggerTime - player.currentPosition <= 0) return

    val targetMediaId = player.currentMediaItem?.mediaId
    val trackDuration = player.duration

    crossfadeTriggerJob = scope.launch {
      if (!automixEnabled) automixDebugInfo.value = null
      // Plan first: it enqueues analysis for current+next, which must not wait
      // behind slower far-queue lookahead fetches.
      val planResult =
        if (automixEnabled) {
          computeAutomixPlan(baseTriggerTime, trackDuration)
        } else {
          AutomixPlanResult(plan = null, pairAnalyzed = false)
        }
      val plan = planResult.plan
      if (automixEnabled && planResult.pairAnalyzed) analyzeUpcomingTracks()
      val triggerTime = plan?.triggerTimeMs ?: baseTriggerTime
      if (triggerTime - player.currentPosition <= 0) return@launch

      // Poll playback position instead of a wall-clock delay: position freezes on
      // pause, so the trigger can't misfire while paused and get lost.
      var prebufferStarted = false
      while (isActive) {
        if (player.currentMediaItem?.mediaId != targetMediaId) return@launch
        val remaining = triggerTime - player.currentPosition
        if (remaining <= 0) break
        val leadTime = preArmManager.currentLeadTimeMs
        if (!prebufferStarted && remaining <= leadTime) {
          prebufferStarted = true
          prebufferSecondaryPlayer(plan)
        }
        delay(minOf(remaining, 100L))
      }
      // A manual skip fade owns the volume right now: wait for it to finish instead of dropping
      // the trigger, then recheck below that the same song is still playing.
      while (isActive) {
        val fade = skipFadeJob?.takeIf { it.isActive } ?: break
        fade.join()
      }
      if (
        isActive &&
          crossfadeEnabled &&
          player.isPlaying &&
          player.currentMediaItem?.mediaId == targetMediaId &&
          !sleepTimer.pauseWhenSongEnd
      ) {
        if (plan != null && !isAutomixPlanCurrent(plan)) {
          scheduleCrossfade()
          return@launch
        }
        startCrossfade(plan)
      }
    }
  }

  /**
   * Builds a beat-aligned transition from cached beat analysis of the outgoing and incoming tracks.
   * Returns null (plain crossfade fallback) when either track lacks usable analysis; kicks off lazy
   * analysis in that case so a later transition can align.
   */
  private suspend fun computeAutomixPlan(
    baseTriggerTime: Long,
    trackDuration: Long,
  ): AutomixPlanResult {
    val pair = currentAutomixPair() ?: return AutomixPlanResult(plan = null, pairAnalyzed = false)
    val currentId = pair.currentId
    val nextId = pair.nextId

    val (outBeat, inBeat) =
      withContext(Dispatchers.IO) { database.beatInfo(currentId) to database.beatInfo(nextId) }
    if (outBeat == null) maybeAnalyzeBeat(currentId, BeatAnalysisPriority.IMMEDIATE)
    if (inBeat == null && nextId != currentId)
      maybeAnalyzeBeat(nextId, BeatAnalysisPriority.IMMEDIATE)
    val partialDebug =
      AutomixDebugInfo(
        status = "",
        outBpm = outBeat?.bpm,
        outConfidence = outBeat?.confidence,
        outMixOutMs = outBeat?.mixOutPointMs,
        inBpm = inBeat?.bpm,
        inConfidence = inBeat?.confidence,
        inMixInMs = inBeat?.mixInPointMs,
      )
    if (outBeat == null || inBeat == null) {
      Timber.tag(TAG)
        .d(
          "Automix fallback: beat info missing (current=%s next=%s)",
          outBeat != null,
          inBeat != null,
        )
      automixDebugInfo.value =
        partialDebug.copy(
          status =
            "fallback: analysis pending (" +
              (if (outBeat == null) "current" else "") +
              (if (outBeat == null && inBeat == null) "+" else "") +
              (if (inBeat == null) "next" else "") +
              ")",
        )
      return AutomixPlanResult(plan = null, pairAnalyzed = false)
    }
    if (
      outBeat.confidence < 0.3f || inBeat.confidence < 0.3f || outBeat.bpm <= 0f || inBeat.bpm <= 0f
    ) {
      Timber.tag(TAG)
        .d(
          "Automix fallback: low confidence (out=%.2f/%.0fbpm in=%.2f/%.0fbpm)",
          outBeat.confidence,
          outBeat.bpm,
          inBeat.confidence,
          inBeat.bpm,
        )
      automixDebugInfo.value = partialDebug.copy(status = "fallback: low confidence")
      return AutomixPlanResult(plan = null, pairAnalyzed = true)
    }

    val periodMs = (60_000f / outBeat.bpm).toDouble()

    // DJ blend: 16 beats of the outgoing track (4 bars), 6-16s bounds.
    val overlapMs = (16 * periodMs).toLong().coerceIn(6_000L, 16_000L)

    // Dynamic mix-out: start the transition where the song's body ends (outro begins)
    // rather than a fixed distance from the end. Sentinel <= 0 means "no outro found".
    val latestTrigger = trackDuration - overlapMs
    val mixOut = outBeat.mixOutPointMs?.takeIf { it > 0 }
    val effectiveTrigger = mixOut?.coerceAtMost(latestTrigger) ?: latestTrigger

    // Snap the fade start onto an 8-beat phrase boundary of the outgoing track's grid.
    // Anchor past the current position so re-planning late (pause/seek near the end)
    // still lands on the next musical boundary instead of giving up.
    val phraseMs = periodMs * 8
    val anchor = maxOf(effectiveTrigger, player.currentPosition + 1000)
    val k = ((anchor - outBeat.firstBeatOffsetMs) / phraseMs).toLong()
    var triggerTime = (outBeat.firstBeatOffsetMs + k * phraseMs).toLong()
    if (triggerTime < anchor)
      triggerTime = (outBeat.firstBeatOffsetMs + (k + 1) * phraseMs).toLong()
    // Phrase-snapping can push triggerTime past latestTrigger by up to ~1 phrase.
    // The outgoing player keeps its own playlist and keeps advancing in real time
    // during the fade, so the full overlap must fit before its natural end or it
    // auto-advances on its own mid-fade — playing the next track a second time (or
    // wrapping to track 1 on repeat-all). Rather than discarding the whole plan for
    // a few seconds of overshoot, shrink the overlap to whatever room is actually
    // left; only fall back if that leaves too little room to blend at all.
    val roomMs = trackDuration - 500 - triggerTime
    val effectiveOverlapMs = overlapMs.coerceAtMost(roomMs)
    if (effectiveOverlapMs < 3000L || triggerTime >= trackDuration - 3000) {
      Timber.tag(TAG)
        .d(
          "Automix fallback: trigger %d out of range (pos=%d dur=%d overlap=%d)",
          triggerTime,
          player.currentPosition,
          trackDuration,
          overlapMs,
        )
      automixDebugInfo.value = partialDebug.copy(status = "fallback: trigger out of range")
      return AutomixPlanResult(plan = null, pairAnalyzed = true)
    }

    // Fold octave errors, then cap pitch-preserving stretch at ±8%.
    var tempoRatio = outBeat.bpm / inBeat.bpm
    while (tempoRatio > 1.5f) tempoRatio /= 2f
    while (tempoRatio < 0.667f) tempoRatio *= 2f
    if (tempoRatio !in 0.92f..1.08f) tempoRatio = 1f

    // Harmonic correction: compare keys via their relative-major pitch class (a minor
    // key's relative major sits 3 semitones up), then pitch-shift the incoming track
    // the minimal circular distance to align. Skip when either key is unknown, when
    // they already match, or when the shift would be large enough to sound worse than
    // the clash it's fixing (>3 semitones).
    var pitchRatio = 1f
    val outKeyClass = outBeat.keyPitchClass
    val inKeyClass = inBeat.keyPitchClass
    if (outKeyClass != null && inKeyClass != null) {
      val outEffective = if (outBeat.keyIsMinor == true) (outKeyClass + 3) % 12 else outKeyClass
      val inEffective = if (inBeat.keyIsMinor == true) (inKeyClass + 3) % 12 else inKeyClass
      var semitoneShift = (outEffective - inEffective) % 12
      if (semitoneShift > 6) semitoneShift -= 12
      if (semitoneShift < -6) semitoneShift += 12
      if (semitoneShift != 0 && kotlin.math.abs(semitoneShift) <= 3) {
        pitchRatio = Math.pow(2.0, semitoneShift / 12.0).toFloat()
      }
    }

    // Dynamic mix-in: skip the incoming track's intro, snapped onto its own 8-beat grid.
    val inPeriodMs = (60_000f / inBeat.bpm).toDouble()
    val rawStart = inBeat.mixInPointMs?.takeIf { it > 0 } ?: inBeat.firstBeatOffsetMs
    val inPhraseMs = inPeriodMs * 8
    val inK =
      kotlin.math.ceil((rawStart - inBeat.firstBeatOffsetMs) / inPhraseMs).toLong().coerceAtLeast(0)
    val incomingStart = (inBeat.firstBeatOffsetMs + inK * inPhraseMs).toLong()

    val plan =
      AutomixPlan(
        currentId = currentId,
        nextId = nextId,
        triggerTimeMs = triggerTime,
        incomingStartMs = incomingStart,
        tempoRatio = tempoRatio,
        pitchRatio = pitchRatio,
        overlapMs = effectiveOverlapMs,
      )
    Timber.tag(TAG)
      .d(
        "Automix plan: trigger=%dms incomingStart=%dms tempoRatio=%.3f pitchRatio=%.3f overlap=%dms",
        plan.triggerTimeMs,
        plan.incomingStartMs,
        plan.tempoRatio,
        plan.pitchRatio,
        plan.overlapMs,
      )
    automixDebugInfo.value =
      partialDebug.copy(
        status = "plan ready",
        triggerTimeMs = plan.triggerTimeMs,
        incomingStartMs = plan.incomingStartMs,
        tempoRatio = plan.tempoRatio,
      )
    return AutomixPlanResult(plan = plan, pairAnalyzed = true)
  }

  /**
   * Queue lookahead: analyze the next few upcoming tracks while the current one plays, so beat data
   * is ready by the time their transition is planned.
   */
  private fun analyzeUpcomingTracks() {
    val timeline = player.currentTimeline
    if (timeline.isEmpty) return
    // Skip the immediate next item: the transition planner already enqueues it
    // (with priority over this far-queue lookahead).
    var index =
      timeline.getNextWindowIndex(
        player.currentMediaItemIndex,
        REPEAT_MODE_OFF,
        player.shuffleModeEnabled,
      )
    if (index == C.INDEX_UNSET) return
    repeat(2) {
      index = timeline.getNextWindowIndex(index, REPEAT_MODE_OFF, player.shuffleModeEnabled)
      if (index == C.INDEX_UNSET) return
      maybeAnalyzeBeat(player.getMediaItemAt(index).mediaId, BeatAnalysisPriority.LOOKAHEAD)
    }
  }

  /**
   * Lazy per-track beat analysis; fetches audio through the playback data-source chain
   * (cache-first, network otherwise) and stores the result permanently. Serialized so lookahead
   * doesn't stack up parallel downloads.
   */
  private fun maybeAnalyzeBeat(
    mediaId: String,
    priority: BeatAnalysisPriority = BeatAnalysisPriority.IMMEDIATE,
  ) {
    synchronized(beatAnalysisJobs) {
      val existing = beatAnalysisJobs[mediaId]
      if (existing != null) {
        // A fetch is already running for this track. Never cancel-and-restart it:
        // that throws away the bytes already downloaded (often megabytes) right when
        // the track is about to be needed. Promote its priority in place instead so
        // the in-flight download finishes and its result is reused.
        if (
          priority == BeatAnalysisPriority.IMMEDIATE &&
            existing.priority == BeatAnalysisPriority.LOOKAHEAD
        ) {
          Timber.tag(TAG).d("Beat analysis priority promoted in place for %s", mediaId)
          beatAnalysisJobs[mediaId] = existing.copy(priority = BeatAnalysisPriority.IMMEDIATE)
        }
        return
      }

      val job =
        scope.launch(Dispatchers.IO) {
          val mutex =
            when (priority) {
              BeatAnalysisPriority.IMMEDIATE -> immediateBeatAnalysisMutex
              BeatAnalysisPriority.LOOKAHEAD -> lookaheadBeatAnalysisMutex
            }
          mutex.withLock {
            try {
              runBeatAnalysis(mediaId, priority)
            } catch (e: kotlinx.coroutines.CancellationException) {
              Timber.tag(TAG).d("Beat analysis cancelled for %s (%s)", mediaId, priority)
              throw e
            } catch (e: Exception) {
              Timber.tag(TAG).w(e, "Beat analysis failed for $mediaId")
            } finally {
              synchronized(beatAnalysisJobs) {
                val current = beatAnalysisJobs[mediaId]
                if (current?.job == coroutineContext[Job]) {
                  beatAnalysisJobs.remove(mediaId)
                }
              }
            }
          }
        }
      beatAnalysisJobs[mediaId] = BeatAnalysisHandle(priority, job)
    }
  }

  private suspend fun runBeatAnalysis(mediaId: String, priority: BeatAnalysisPriority) {
    val existing = database.beatInfo(mediaId)
    // Skip when analyzed with mix points (null mixOut = pre-mix-point row, rescan once).
    if (existing != null && !(existing.bpm > 0f && existing.mixOutPointMs == null)) return
    Timber.tag(TAG).d("Beat analysis starting for %s (%s)", mediaId, priority)

    val result: BeatAnalyzer.Result?
    val dataComplete: Boolean
    val startedAt = android.os.SystemClock.elapsedRealtime()
    val analysisContext = coroutineContext
    fun timedOutOrCancelled(): Boolean =
      !analysisContext.isActive ||
        android.os.SystemClock.elapsedRealtime() - startedAt > beatAnalysisTimeoutMs(priority)
    if (mediaId.isLocalMediaId()) {
      result =
        BeatAnalyzer.analyzeUri(
          this@MusicService,
          android.net.Uri.parse(mediaId),
          shouldCancel = ::timedOutOrCancelled,
        )
      dataComplete = true
    } else {
      val fetched =
        BeatAnalyzer.analyzeStream(
          analysisDataSourceFactory,
          mediaId,
          cacheDir,
          shouldCancel = { !analysisContext.isActive || timedOutOrCancelled() },
        )
          ?: run {
            Timber.tag(TAG).d("Beat analysis skipped for %s: fetch failed", mediaId)
            return // retry on a later transition
          }
      result = fetched.result
      dataComplete = fetched.complete
    }
    Timber.tag(TAG)
      .d(
        "Beat analysis done for %s: %s",
        mediaId,
        result?.let {
          "bpm=%.1f conf=%.2f mixIn=%s mixOut=%s"
            .format(it.bpm, it.confidence, it.mixInPointMs, it.mixOutPointMs)
        } ?: "failed (complete=$dataComplete)",
      )
    if (result == null && !dataComplete) return // partial data; retry when fully cached

    val entity =
      result?.let {
        BeatInfoEntity(
          mediaId,
          it.bpm,
          it.firstBeatOffsetMs,
          it.confidence,
          mixInPointMs = it.mixInPointMs ?: -1L, // -1 sentinel: scanned, none found
          mixOutPointMs = it.mixOutPointMs ?: -1L,
          keyPitchClass = it.keyPitchClass,
          keyIsMinor = it.keyIsMinor,
        )
      } ?: BeatInfoEntity(mediaId, 0f, 0L, 0f, mixInPointMs = -1L, mixOutPointMs = -1L)
    withContext(Dispatchers.IO) { database.upsert(entity) }

    // Fresh data may unlock a beat-aligned plan for the ongoing transition:
    // re-arm the scheduler if this track is the current or next item.
    withContext(Dispatchers.Main) {
      val currentId = player.currentMediaItem?.mediaId
      val nextIndex = player.nextMediaItemIndex
      val nextId =
        if (nextIndex != C.INDEX_UNSET) player.getMediaItemAt(nextIndex).mediaId else null
      if (mediaId == currentId || mediaId == nextId) scheduleCrossfade()
    }
  }

  private fun isNextItemGapless(): Boolean {
    val currentMediaItem = player.currentMediaItem ?: return false
    if (currentMediaItem.mediaId.isLocalMediaId()) {
      return false // Allow crossfade/automix for local media
    }
    val current = currentMediaItem.mediaMetadata
    val nextIndex = player.nextMediaItemIndex
    if (nextIndex == C.INDEX_UNSET) return false
    val next = player.getMediaItemAt(nextIndex).mediaMetadata
    return current.albumTitle != null && current.albumTitle == next.albumTitle
  }

  private fun releasePrebuffered() {
    val pb = prebuffered ?: return
    prebuffered = null
    playerDuckProcessors.remove(pb.player)
    playerSilenceProcessors.remove(pb.player)
    playerStereoWideners.remove(pb.player)
    playerEqProcessors.remove(pb.player)?.let { dspController.removeAudioProcessor(it) }
    try {
      pb.player.removeListener(secondaryPlayerListener)
      pb.player.stop()
      pb.player.clearMediaItems()
      pb.player.release()
    } catch (e: Exception) {
      Timber.tag(TAG).d(e, "Failed to release prebuffered crossfade player")
    }
  }

  /**
   * Builds and prepares the secondary player ahead of the actual trigger, muted and not yet
   * playing, so the blend doesn't have to cold-start a fresh decode/buffer right when it needs to
   * be audible. Adopted by [startCrossfade] if it's still valid by then.
   */
  private fun prebufferSecondaryPlayer(plan: AutomixPlan?) {
    if (isCrossfading.value || secondaryPlayer != null || prebuffered != null) return

    val savedRepeatMode = player.repeatMode
    val savedShuffleEnabled = player.shuffleModeEnabled
    if (
      isBitPerfectEnabled &&
        usbDacManager.activeDacFlow.value is echo.music.usbaudio.DacDeviceState.Connected
    ) {
      return
    }
    val targetIndex =
      if (savedRepeatMode == REPEAT_MODE_ONE) {
        player.currentMediaItemIndex
      } else {
        player.nextMediaItemIndex
      }
    if (targetIndex == C.INDEX_UNSET) return
    val targetMediaId = player.getMediaItemAt(targetIndex).mediaId

    val startTime = android.os.SystemClock.elapsedRealtime()
    val secPlayer = createExoPlayer()
    secPlayer.addListener(secondaryPlayerListener)
    secPlayer.addListener(
      object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
          if (playbackState == Player.STATE_READY) {
            val bufferTime = android.os.SystemClock.elapsedRealtime() - startTime
            if (bufferTime > 0) {
              preArmManager.recordPreparationDuration(bufferTime)
            }
            secPlayer.removeListener(this)
          }
        }
      },
    )

    val itemCount = player.mediaItemCount
    val items = mutableListOf<MediaItem>()
    for (i in 0 until itemCount) items.add(player.getMediaItemAt(i))
    secPlayer.setMediaItems(items)

    secPlayer.seekTo(targetIndex, plan?.incomingStartMs ?: 0)
    if (plan != null) {
      val base =
        try {
          player.playbackParameters
        } catch (e: Exception) {
          PlaybackParameters.DEFAULT
        }
      if (base != PlaybackParameters.DEFAULT) secPlayer.playbackParameters = base
    }
    secPlayer.volume = 0f
    secPlayer.repeatMode = savedRepeatMode
    secPlayer.shuffleModeEnabled = savedShuffleEnabled
    secPlayer.prepare() // playWhenReady left false: buffers ahead without playing.

    prebuffered = PrebufferedTransition(secPlayer, plan, targetMediaId, startTime)
  }

  private fun startCrossfade(plan: AutomixPlan? = null) {
    if (isCrossfading.value) return
    // Safety net only: the trigger above already waits for a manual skip fade to finish.
    if (skipFadeJob?.isActive == true) return
    if (
      isBitPerfectEnabled &&
        usbDacManager.activeDacFlow.value is echo.music.usbaudio.DacDeviceState.Connected
    ) {
      return
    }

    val savedRepeatMode = player.repeatMode
    val savedShuffleEnabled = player.shuffleModeEnabled

    val targetIndex =
      if (savedRepeatMode == REPEAT_MODE_ONE) {
        player.currentMediaItemIndex
      } else {
        player.nextMediaItemIndex
      }
    if (targetIndex == C.INDEX_UNSET) return
    val targetMediaId = player.getMediaItemAt(targetIndex).mediaId

    activeAutomixPlan = plan

    val pb = prebuffered
    val secPlayer: ExoPlayer
    if (pb != null && pb.targetMediaId == targetMediaId) {
      // Already buffered ahead of time — adopt it instead of cold-starting a new one.
      secPlayer = pb.player
      activeAutomixPlan = pb.plan
      prebuffered = null
    } else {
      releasePrebuffered() // stale — buffered for a track that's no longer next.

      secPlayer = createExoPlayer()
      secPlayer.addListener(secondaryPlayerListener)

      val itemCount = player.mediaItemCount
      val items = mutableListOf<MediaItem>()
      for (i in 0 until itemCount) items.add(player.getMediaItemAt(i))
      secPlayer.setMediaItems(items)

      // Beat-aligned: start the incoming track on its first downbeat.
      secPlayer.seekTo(targetIndex, plan?.incomingStartMs ?: 0)
      if (plan != null) {
        val base =
          try {
            player.playbackParameters
          } catch (e: Exception) {
            PlaybackParameters.DEFAULT
          }
        if (base != PlaybackParameters.DEFAULT) secPlayer.playbackParameters = base
      }
      secPlayer.volume = 0f
      secPlayer.repeatMode = savedRepeatMode
      secPlayer.shuffleModeEnabled = savedShuffleEnabled
      secPlayer.prepare()
    }

    secondaryPlayer = secPlayer
    secPlayer.playWhenReady = true

    performCrossfadeSwap()

    if (savedShuffleEnabled) {
      val shufflePlaylistFirst = dataStore.get(ShufflePlaylistFirstKey, false)
      applyShuffleOrder(player.currentMediaItemIndex, player.mediaItemCount, shufflePlaylistFirst)
    }
  }

  private fun performCrossfadeSwap() {
    isCrossfading.value = true
    isAutomixing.value = activeAutomixPlan != null
    if (activeAutomixPlan != null) {
      automixDebugInfo.value = automixDebugInfo.value?.copy(status = "automixing now")
    }
    val nextPlayer = secondaryPlayer ?: return
    val currentPlayer = player

    fadingPlayer = currentPlayer
    player = nextPlayer
    player.playlistMetadata = currentPlayer.playlistMetadata
    player.pauseAtEndOfMediaItems = pauseAtEndOwner != null && pauseAtEndOwner === currentQueue
    _playerFlow.value = player
    secondaryPlayer = null

    currentPlayer.removeListener(this)
    currentPlayer.removeListener(sleepTimer)

    // The outgoing player keeps its full playlist and keeps advancing in real time
    // while it fades out. If it reaches its own natural end before cleanupCrossfade
    // stops it (trigger-time math off, or the fade loop lagging behind due to a
    // scheduling hiccup), it would auto-advance on its own — playing the next track
    // a second time, or wrapping to track 1 on repeat-all. Truncate its playlist so
    // it has nowhere to advance to; worst case it just stops.
    try {
      val idx = currentPlayer.currentMediaItemIndex
      if (idx != C.INDEX_UNSET && idx + 1 < currentPlayer.mediaItemCount) {
        currentPlayer.removeMediaItems(idx + 1, currentPlayer.mediaItemCount)
      }
      currentPlayer.repeatMode = REPEAT_MODE_OFF
    } catch (e: Exception) {
      Timber.tag(TAG).d(e, "Failed to truncate fading player's playlist")
    }

    player.addListener(
      object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
          syncFadingPlayerState(isPlaying)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
          syncFadingPlayerState(player.isPlaying)
        }

        private fun syncFadingPlayerState(isPlaying: Boolean) {
          if (isCrossfading.value && fadingPlayer != null) {
            try {
              if (isPlaying) {
                fadingPlayer?.play()
              } else if (
                !player.playWhenReady ||
                  player.playbackSuppressionReason !=
                    androidx.media3.common.Player.PLAYBACK_SUPPRESSION_REASON_NONE
              ) {
                fadingPlayer?.pause()
              }
            } catch (e: Exception) {
              Timber.tag(TAG).e(e, "Error syncing fadingPlayer play state")
            }
          } else {
            player.removeListener(this)
          }
        }
      },
    )

    nextPlayer.removeListener(secondaryPlayerListener)
    nextPlayer.addListener(this)
    nextPlayer.addListener(sleepTimer)

    sleepTimer.player = player

    try {
      (mediaSession as MediaSession).player =
        SessionArtworkPlayer(
          this,
          player,
          sessionLyricInfo,
          ::runWithSkipFade,
          ::settlePendingSkip,
        )
    } catch (e: Exception) {
      timber.log.Timber.e(e, "Failed to swap player in MediaSession")
    }

    trackedMediaItem = player.currentMediaItem
    trackedDurationMs =
      player.duration.takeIf { it > 0 && it != C.TIME_UNSET }
        ?: (player.currentMediaItem?.metadata?.duration?.takeIf { it > 0 }?.times(1000L) ?: 0L)
    trackedAccumulatedPlayMs = 0L
    trackedPlayStartTs = if (player.isPlaying) System.currentTimeMillis() else 0L

    // The crossfade swap moves playback to a brand-new ExoPlayer with its own
    // audio session id, but this player's listener was attached after the
    // seek/prepare already happened, so no EVENT_MEDIA_ITEM_TRANSITION fires for
    // it. Without this, the LoudnessEnhancer and system-EQ session stay bound to
    // the outgoing (soon-to-be-released) session, so the incoming track plays
    // without normalization/EQ.
    currentMediaMetadata.value = player.currentMetadata
    // Same reason: no transition fires for the incoming player, so warm the
    // covers of what follows it here.
    prefetchQueueArtwork()
    val oldSessionId = fadingPlayer?.audioSessionId
    // Keep the current enhancer (still bound to the outgoing session) alive and attached
    // through the fade instead of releasing it, so the outgoing track stays normalized
    // while it fades out. A fresh enhancer for the incoming session is created below.
    // cleanupCrossfade releases this once the fade is done.
    try {
      fadingLoudnessEnhancer?.release()
    } catch (e: Exception) {
      Timber.tag(TAG).d(e, "Failed releasing stale fading enhancer")
    }
    fadingLoudnessEnhancer = loudnessEnhancer
    loudnessEnhancer = null
    if (isAudioEffectSessionOpened) {
      if (oldSessionId != null && oldSessionId != C.AUDIO_SESSION_ID_UNSET && oldSessionId > 0) {
        sendBroadcast(
          Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
            putExtra(AudioEffect.EXTRA_AUDIO_SESSION, oldSessionId)
            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
          },
        )
      }
      isAudioEffectSessionOpened = false
      openAudioEffectSession()
    } else {
      setupLoudnessEnhancer()
    }

    crossfadeJob = scope.launch {
      val djPlan = activeAutomixPlan
      val duration = djPlan?.overlapMs ?: crossfadeDuration.toLong()
      // Fine-grained ramp: aim for ~15ms per volume step so each gain increment is
      // below the threshold of audibility. Coarse steps (the old 100ms) make the fade
      // a stepped "zipper"/click; at 15ms the ramp sounds continuous. Volume writes are
      // near-free, so the extra steps cost nothing meaningful.
      val steps = (duration / 15L).toInt().coerceIn(50, 800)
      val stepTime = duration / steps
      val startVolume =
        try {
          fadingPlayer?.volume ?: 1f
        } catch (e: Exception) {
          1f
        }

      // Bass-swap ducking (DJ blend only): cut the outgoing track's low end as it
      // drops and hold the incoming track's low end back until it takes over, so
      // two full basslines don't sum into mud during the overlap.
      val outDuck = fadingPlayer?.let { playerDuckProcessors[it] }
      val inDuck = playerDuckProcessors[player]

      // Equal-power curve: delegate to EqualPowerCurve for constant acoustic power
      fun equalPowerIn(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return echo.music.iad1tya.playback.crossfade.EqualPowerCurve.calculateGains(t).incomingGain
      }
      fun equalPowerOut(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return echo.music.iad1tya.playback.crossfade.EqualPowerCurve.calculateGains(t).outgoingGain
      }

      try {
        for (i in 0..steps) {
          if (!isActive) break

          while (
            !player.isPlaying &&
              isActive &&
              player.playerError == null &&
              fadingPlayer?.playbackState != Player.STATE_ENDED
          ) {
            delay(15)
          }
          if (!isActive || player.playerError != null) break

          if (
            fadingPlayer?.playbackState == androidx.media3.common.Player.STATE_ENDED ||
              fadingPlayer?.playbackState == androidx.media3.common.Player.STATE_IDLE
          ) {
            player.volume = startVolume
            break
          }

          val progress = (i / steps.toFloat()).coerceIn(0f, 1f)
          val gains = echo.music.iad1tya.playback.crossfade.EqualPowerCurve.calculateGains(progress)

          try {
            player.volume = startVolume * gains.incomingGain
            fadingPlayer?.volume = startVolume * gains.outgoingGain
          } catch (e: Exception) {
            break
          }

          if (djPlan != null) {
            // Outgoing bass cuts through the same 0.45-1.0 window it fades
            // out in; incoming bass fills back in through 0-0.55.
            outDuck?.setMix(equalPowerIn(0.45f, 1f, progress))
            inDuck?.setMix(1f - equalPowerIn(0f, 0.55f, progress))
          }

          delay(stepTime)
        }
      } finally {
        try {
          fadingPlayer?.volume = 0f
          player.volume = startVolume
        } catch (e: Exception) {
          Timber.tag(TAG).d(e, "Crossfade volume reset skipped, player likely released")
        }
        outDuck?.resetGain()
        inDuck?.resetGain()
        cleanupCrossfade()
        activeAutomixPlan = null
      }
    }
  }

  private fun cleanupCrossfade() {
    try {
      fadingLoudnessEnhancer?.release()
    } catch (e: Exception) {
      Timber.tag(TAG).d(e, "Failed releasing fading enhancer")
    } finally {
      fadingLoudnessEnhancer = null
    }
    fadingPlayer?.let { playerDuckProcessors.remove(it) }
    fadingPlayer?.let { playerStereoWideners.remove(it) }
    fadingPlayer?.let {
      playerEqProcessors.remove(it)?.let { eq -> dspController.removeAudioProcessor(eq) }
    }
    fadingPlayer?.stop()
    fadingPlayer?.clearMediaItems()
    fadingPlayer?.release()
    fadingPlayer = null
    isCrossfading.value = false
    isAutomixing.value = false
    if (isRunning) sleepTimer.notifySongTransition()
  }

  companion object {
    /** Android Auto controllers (systemui is left out: on phones it is always connected). */
    private val AUTOMOTIVE_PACKAGES =
      setOf("com.google.android.projection.gearhead", "com.google.android.gms.car")

    /** Songs left in a page-less queue at which related songs are appended. */
    private const val QUEUE_EXTEND_THRESHOLD = 3
    private const val SKIP_FADE_OUT_MS = 250L
    private const val SKIP_FADE_IN_MS = 500L
    private const val SKIP_FADE_STEPS = 10
    private const val SKIP_FADE_MAX_WAIT_MS = 5_000L
    /**
     * Network bandwidth, as Android estimates it, from which lossless is used: a FLAC averages
     * about 1 Mbit/s, so this leaves room for the rest of the traffic and for a weaker signal.
     */
    private const val LOSSLESS_MIN_LINK_KBPS = 3_000
    /** How long lossless pauses after playback kept stalling on it. */
    private const val ADDON_STALL_COOLDOWN_MS = 3 * 60_000L
    /** Stalls within [ADDON_STALL_WINDOW_MS] that pause lossless: one hiccup is not enough. */
    private const val ADDON_STALLS_TO_PAUSE = 2
    private const val ADDON_STALL_WINDOW_MS = 5 * 60_000L
    /** Wait before asking the addon host again when its stream fails. */
    private const val ADDON_PACING_RETRY_MS = 1_000L
    /** Retries of an addon stream failing in the middle of a song, before it plays from YouTube. */
    private const val ADDON_MID_STREAM_RETRIES = 2
    /** How long a song whose addon stream failed plays from YouTube. */
    private const val ADDON_FALLBACK_MS = 30 * 60_000L
    /** 429/503 retries for one song before it counts as failed, and the base backoff. */
    private const val MAX_RATE_LIMIT_RETRIES = 4
    private const val RATE_LIMIT_BACKOFF_MS = 3_000L
    /** How long prefetching of addon files stays off after their host answered 429/503. */
    private const val RATE_LIMIT_COOLDOWN_MS = 2 * 60_000L
    /**
     * How much of an upcoming lossless file is pulled ahead. A four-minute FLAC is ~40 MB, so
     * caching whole files for several upcoming songs was what got the host to answer 429; 8 MB is
     * roughly a minute of audio, enough for an instant start.
     */
    private const val ADDON_PREFETCH_MAX_BYTES = 8L * 1024L * 1024L
    /** How long a song from the addon may keep loading before it plays from YouTube. */
    private const val ADDON_LOAD_TIMEOUT_MS = 8_000L
    /** How long a song may wait for the addon's lookup before it plays from YouTube. */
    private const val ADDON_LOOKUP_TIMEOUT_MS = 15_000L
    /** Waiting for data this soon after a seek or a track change is not a stall. */
    private const val STALL_GRACE_MS = 3_000L
    private const val CACHE_SOURCE_KEY = "echo-source"
    private const val CACHE_SOURCE_ADDON = "addon"
    private const val CACHE_SOURCE_YOUTUBE = "youtube"
    private const val CACHE_QUALITY_KEY = "echo-quality"

    /**
     * Cached YouTube bytes are stale when they were stored at another quality tier. Bytes cached
     * before the tier was recorded (null) are kept, as their quality is unknown.
     */
    internal fun isYoutubeCacheStale(recordedTier: String?, wantedTier: String): Boolean =
      recordedTier != null && recordedTier != wantedTier
    /** A saved episode position is applied only while the episode is still at its start. */
    private const val RESUME_START_WINDOW_MS = 5_000L
    private const val PODCAST_SAVE_INTERVAL_MS = 5_000L
    private const val EPISODE_REPORT_INTERVAL_MS = 30_000L
    private const val EPISODE_REPORT_RETRY_MS = 60_000L
    private const val QUEUE_RESTORE_WAIT_MS = 8_000L
    private const val ARTWORK_WARM_TIMEOUT_MS = 2_000L
    private const val NEXT_EPISODE_MAX_PAGES = 20

    private val YOUTUBE_VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

    /** Upcoming queue items whose covers are kept ready for the car. */
    private const val ARTWORK_PREFETCH_COUNT = 2
    const val ROOT = "root"
    const val SONG = "song"
    const val ARTIST = "artist"
    const val ALBUM = "album"
    const val PLAYLIST = "playlist"
    const val YOUTUBE_PLAYLIST = "youtube_playlist"
    const val YOUTUBE_ARTIST = "youtube_artist"
    const val HOME = "home"
    const val HOME_SECTION = "home_section"
    const val LIBRARY = "library"
    const val HISTORY = "history"
    const val PODCAST = "podcast"
    const val SEARCH = "search"
    const val SHUFFLE_ACTION = "__shuffle__"

    const val CHANNEL_ID = "music_channel_01"
    const val NOTIFICATION_ID = 888
    const val ERROR_CODE_NO_STREAM = 1000001
    const val CHUNK_LENGTH = 512 * 1024L
    const val PERSISTENT_QUEUE_FILE = "persistent_queue.data"
    const val PERSISTENT_AUTOMIX_FILE = "persistent_automix.data"
    const val PERSISTENT_PLAYER_STATE_FILE = "persistent_player_state.data"
    const val MAX_CONSECUTIVE_ERR = 5
    const val MAX_RETRY_COUNT = 10

    // Wide enough for AGGRESSIVE preset (+700mB) stacked on top of positive
    // loudness-normalization gain, without letting the two combine into distortion.
    private const val MAX_GAIN_MB = 1000
    private const val MIN_GAIN_MB = -1500

    /** Fixed side-channel boost applied when the spatial-audio toggle is on. */
    private const val SPATIAL_AUDIO_WIDTH = 1.4f

    private const val TAG = "MusicService"

    @Volatile
    var isRunning = false
      private set

    /** The running service, held weakly so the companion can't leak it. */
    @Volatile private var instanceRef: java.lang.ref.WeakReference<MusicService>? = null

    /**
     * True when a media button can actually start playback: the service is running and has a
     * queue. Otherwise Media3 would start the service in the foreground and wait for playback
     * resumption, which Echo deliberately never provides outside Android Auto, so no notification
     * appears and Android raises an ANR ("did not then call Service.startForeground()").
     * Must be called on the main thread (the player is main-looper bound).
     */
    fun canHandleMediaButton(): Boolean {
      if (!isRunning) return false
      val service = instanceRef?.get() ?: return false
      return runCatching { service.player.mediaItemCount > 0 }.getOrDefault(false)
    }
  }

  private var preloadJob: kotlinx.coroutines.Job? = null
  private val preferredAddonCacheLock = Any()
  private val preferredAddonGeneration = java.util.concurrent.atomic.AtomicLong(0L)

  private fun isPreferredAddonGenerationCurrent(generation: Long): Boolean =
    synchronized(preferredAddonCacheLock) { preferredAddonGeneration.get() == generation }

  /**
   * Per-song invalidation counter for [songUrlCache]. Clearing a song's URLs bumps it, so a
   * resolution that started before the clear can't write its (possibly refused) URL back in.
   */
  private val songUrlGenerations = java.util.concurrent.ConcurrentHashMap<String, Long>()

  // Read under the same lock as invalidateSongUrls so a read can't interleave with a clear.
  // The lock is reentrant, so cacheStreamIfCurrentPreferredAddonGeneration can call this too.
  private fun songUrlGeneration(mediaId: String): Long =
    synchronized(preferredAddonCacheLock) { songUrlGenerations[mediaId] ?: 0L }

  /** Drops every cached URL of [mediaId], whatever quality it was cached under. */
  private fun invalidateSongUrls(mediaId: String) {
    synchronized(preferredAddonCacheLock) {
      songUrlGenerations.merge(mediaId, 1L, Long::plus)
      songUrlCache.keys.filter { it.startsWith("${mediaId}_") }.forEach { songUrlCache.remove(it) }
    }
  }

  /**
   * Caches [stream] unless the preferred addon changed during resolution (returns false). When
   * [mediaId]'s URLs were invalidated after [mediaGeneration] was taken, the stale result is simply
   * not cached; that is not an error, so it still returns true.
   */
  private fun cacheStreamIfCurrentPreferredAddonGeneration(
    generation: Long,
    cacheKey: String,
    stream: ResolvedStream,
    mediaId: String? = null,
    mediaGeneration: Long = 0L,
  ): Boolean =
    synchronized(preferredAddonCacheLock) {
      if (preferredAddonGeneration.get() != generation) {
        false
      } else {
        if (mediaId == null || songUrlGeneration(mediaId) == mediaGeneration) {
          songUrlCache[cacheKey] = stream
        }
        true
      }
    }

  /**
   * Pulls the head of [stream] into the player cache so the song starts without waiting, bounded to
   * [maxBytes]. The bound matters for lossless: a four-minute FLAC is ~40 MB, and caching whole
   * files for the next songs on every track change is what got the CDN to answer 429 — which then
   * failed playback of the song already playing. A 429/503 here marks the host as pacing, so
   * prefetching pauses instead of extending the window.
   */
  private suspend fun prefetchStreamBytes(stream: ResolvedStream, mediaId: String, maxBytes: Long) {
    try {
      // Unbounded, and stopped after [maxBytes]: a bounded request never tells the cache the
      // file's length, and without it a FLAC with no seek table cannot be seeked.
      val dataSpec =
        DataSpec.Builder()
          .setUri(stream.url.toUri())
          .setHttpRequestHeaders(stream.headers)
          .setKey(mediaId)
          .build()
      val source = createCacheDataSource().createDataSource()
      try {
        source.open(dataSpec)
        val buffer = ByteArray(64 * 1024)
        var read = 0L
        while (read < maxBytes) {
          kotlinx.coroutines.yield()
          val n = source.read(buffer, 0, buffer.size)
          if (n == C.RESULT_END_OF_INPUT) break
          read += n
        }
      } finally {
        runCatching { source.close() }
      }
      Timber.tag(TAG).d("Prefetched the first $maxBytes bytes of $mediaId")
    } catch (e: kotlinx.coroutines.CancellationException) {
      throw e
    } catch (e: Exception) {
      val paced =
        e is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException &&
          (e.responseCode == 429 || e.responseCode == 503)
      if (paced) {
        lastAddonRateLimitAtMs = System.currentTimeMillis()
        Timber.tag(TAG).i("Host paced the prefetch of $mediaId (429/503): pausing prefetch")
      } else {
        Timber.tag(TAG).e(e, "Prefetching bytes failed for $mediaId")
      }
    }
  }

  private fun preloadUpcomingItems() {
    val preloadEnabled = cachedPreloadEnabled
    if (!preloadEnabled) return

    val preloadLimit = cachedPreloadLimit
    val preloadLyrics = cachedPreloadLyrics

    val currentIndex = player.currentMediaItemIndex
    if (currentIndex == androidx.media3.common.C.INDEX_UNSET) return
    val playingMediaId = player.currentMediaItem?.mediaId

    // The songs that play next, in play order: with shuffle on they are not the ones after
    // the current song in the list, and preloading those fetched songs that never played.
    val upcomingMediaIds = mutableListOf<String>()
    val timeline = player.currentTimeline
    var index = currentIndex
    while (upcomingMediaIds.size < preloadLimit && !timeline.isEmpty) {
      index = timeline.getNextWindowIndex(index, REPEAT_MODE_OFF, player.shuffleModeEnabled)
      if (index == C.INDEX_UNSET || index == currentIndex) break
      val upcomingId = player.getMediaItemAt(index).mediaId
      // A repeat of the playing song shares its cache key, so it must not be preloaded.
      if (upcomingId != playingMediaId) upcomingMediaIds.add(upcomingId)
    }
    if (upcomingMediaIds.isEmpty()) {
      // A job still waiting for the old list must not run against a queue that has moved on.
      preloadJob?.cancel()
      return
    }

    preloadJob?.cancel()
    preloadJob =
      scope.launch(kotlinx.coroutines.Dispatchers.IO) {
        kotlinx.coroutines.delay(8000L) // 8-second grace period before prefetching
        for ((position, mediaId) in upcomingMediaIds.withIndex()) {
          if (isRateLimitedRecently()) {
            // The host is pacing us: asking for more files now would only extend the window,
            // and YouTube bytes fetched here would be dropped anyway if the song plays as FLAC.
            Timber.tag(TAG).d("Skipping prefetch of $mediaId: the stream host is pacing requests")
            continue
          }
          val resolutionGeneration = preferredAddonGeneration.get()
          val urlGeneration = songUrlGeneration(mediaId)
          val isFullyDownloaded = downloadCache.getCachedSpans(mediaId).isNotEmpty()
          val effectivePreloadQuality = getEffectiveAudioQuality()
          val cachedPreload = songUrlCache["${mediaId}_${effectivePreloadQuality.name}"]

          // A song whose addon link was prepared while it was further down the queue gets its
          // head now that it is next: a ready link skips the lookup, not the head.
          if (
            position == 0 &&
              cachedPreload?.isFromExtension == true &&
              cachedPreload.expiresAtMs > System.currentTimeMillis() &&
              !isFullyDownloaded &&
              // Not one that would play from YouTube now (it failed, or lossless is paused).
              addonAllowedFor(mediaId) &&
              losslessFitsNetwork(effectivePreloadQuality) &&
              playerCache.getCachedSpans(mediaId).isEmpty()
          ) {
            prefetchStreamBytes(cachedPreload, mediaId, ADDON_PREFETCH_MAX_BYTES)
          }

          if (
            !mediaId.isLocalMediaId() &&
              (cachedPreload == null || !cachedPreload.isFromExtension) &&
              !isFullyDownloaded
          ) {
            Timber.tag(TAG).d("Preloading stream for $mediaId")
            kotlin.runCatching {
              val preferExtensionAudio = runCatching {
                dataStore.get(PreferExtensionAudioKey, true)
              }
                .getOrDefault(true)
              val isDataSaver = runCatching {
                dataStore.get(echo.music.iad1tya.constants.DataSaverEnabledKey, false)
              }
                .getOrDefault(false)
              val canUseAddon =
                !isDataSaver &&
                  (preferExtensionAudio || effectivePreloadQuality.permitsAddons()) &&
                  addonAllowedFor(mediaId) &&
                  losslessFitsNetwork(effectivePreloadQuality)
              val monoPreload = dataStore.get(MonochromeSourceEnabledKey, false)
              val saavnPreload = dataStore.get(JioSaavnSourceEnabledKey, false)
              val hasEnabledAddons = extensionManager.hasEnabledAddons() || monoPreload || saavnPreload

              // Try extension first
              var extStream: com.music.echo.extensions.AddonStreamResponse? = null
              if (canUseAddon && hasEnabledAddons) {
                val queueItem = runCatching {
                  kotlinx.coroutines.withContext(Dispatchers.Main) {
                    player.findNextMediaItemById(mediaId)
                      ?: player.mediaItems.find { it.mediaId == mediaId }
                  }
                }
                  .getOrNull()
                val queueMeta = queueItem?.metadata
                val queueMediaMetadata = queueItem?.mediaMetadata
                val dbSongForAddon = database.song(mediaId).firstOrNull()
                val addonTitle =
                  dbSongForAddon?.song?.title
                    ?: queueMeta?.title?.takeIf { it.isNotBlank() }
                    ?: queueMediaMetadata?.title?.toString()?.takeIf { it.isNotBlank() }
                val addonArtist =
                  dbSongForAddon
                    ?.artists
                    ?.joinToString(", ") { artist -> artist.name }
                    ?.replace(" - Topic", "")
                    ?: queueMeta
                      ?.artists
                      ?.joinToString(", ") { it.name }
                      ?.takeIf { it.isNotBlank() }
                    ?: queueMediaMetadata?.artist?.toString()?.takeIf { it.isNotBlank() }
                val addonDuration =
                  dbSongForAddon?.song?.duration?.let { if (it > 0) it * 1000L else null }
                    ?: queueMeta?.duration?.takeIf { it > 0 }?.times(1000L)

                extStream =
                  (if (extensionManager.hasEnabledAddons()) {
                    extensionManager.resolveStream(
                      addonTitle,
                      addonArtist,
                      addonDuration,
                      mediaId,
                      dataStore.get(PreferredAudioAddonIdKey, "").takeIf { it.isNotBlank() },
                    )
                  } else null)
                    ?: ExtraAudioSources.resolveAsAddonStream(
                      title = addonTitle,
                      artist = addonArtist,
                      enableMonochrome = monoPreload,
                      enableJioSaavn = saavnPreload,
                      query = extensionManager.searchQueryFor(addonTitle, addonArtist),
                      pick = { extensionManager.pickTrack(it, addonTitle.orEmpty(), addonArtist.orEmpty(), addonDuration) },
                    )
              }

              if (extStream != null) {
                val flac = extStream.format.contains("flac", ignoreCase = true)
                val playback =
                  PlaybackData(
                    audioConfig = null,
                    videoDetails = null,
                    playbackTracking = null,
                    format =
                      PlayerResponse.StreamingData.Format(
                        itag = 0,
                        url = extStream.url,
                        mimeType = if (flac) "audio/flac" else "audio/mpeg",
                        bitrate = if (flac) 1411000 else 320000,
                        width = null,
                        height = null,
                        contentLength = null,
                        quality = extStream.quality,
                        fps = null,
                        qualityLabel = null,
                        averageBitrate = if (flac) 1411000 else 320000,
                        audioQuality = "AUDIO_QUALITY_LOSSLESS",
                        approxDurationMs = null,
                        audioSampleRate = if (flac) 44100 else 48000,
                        audioChannels = 2,
                        loudnessDb = null,
                        lastModified = null,
                        signatureCipher = null,
                        cipher = null,
                        audioTrack = null,
                      ),
                    streamUrl = extStream.url,
                    streamExpiresInSeconds = 3600,
                    headers = mapOf(),
                  )
                val stream = ResolvedStream.from(playback, isFromExtension = true)
                if (
                  !cacheStreamIfCurrentPreferredAddonGeneration(
                    resolutionGeneration,
                    "${mediaId}_${effectivePreloadQuality.name}",
                    stream,
                    mediaId,
                    urlGeneration,
                  )
                ) return@runCatching
                claimPlayerCache(
                  mediaId,
                  fromAddon = true,
                  database.format(mediaId).firstOrNull()?.codecs,
                  stream.url,
                )
                Timber.tag(TAG).d("Preloaded addon stream for $mediaId")

                if (!isPreferredAddonGenerationCurrent(resolutionGeneration)) return@runCatching
                // Only the next song's head: pulling several FLACs while one plays is what got
                // the host to answer 429, the later ones only get their link ready.
                if (position == 0) prefetchStreamBytes(stream, mediaId, ADDON_PREFETCH_MAX_BYTES)
                return@runCatching
              }

              if (mediaId.startsWith("addon_")) {
                return@runCatching
              }

              // Fallback to YouTube Music prefetch
              val dbSong = database.song(mediaId).firstOrNull()
              val knownArtist =
                dbSong
                  ?.artists
                  ?.joinToString(separator = ", ") { artist -> artist.name }
                  ?.replace(" - Topic", "")

              val playbackData =
                echo.music.iad1tya.utils.YTPlayerUtils.playerResponseForPlayback(
                  videoId = mediaId,
                  audioQuality = effectivePreloadQuality,
                  connectivityManager = connectivityManager
                )

              playbackData.getOrNull()?.let { playback ->
                val stream = ResolvedStream.from(playback, isFromExtension = false)
                if (
                  !cacheStreamIfCurrentPreferredAddonGeneration(
                    resolutionGeneration,
                    "${mediaId}_${effectivePreloadQuality.name}",
                    stream,
                    mediaId,
                    urlGeneration,
                  )
                )
                  return@runCatching
                claimPlayerCache(
                  mediaId,
                  fromAddon = false,
                  database.format(mediaId).firstOrNull()?.codecs,
                  quality = effectivePreloadQuality,
                )
                Timber.tag(TAG).d("Preloaded stream for $mediaId")

                if (!isPreferredAddonGenerationCurrent(resolutionGeneration)) return@runCatching
                kotlin
                  .runCatching {
                    Timber.tag(TAG).d("AOT Preloading bytes for $mediaId")
                    val dataSpec =
                      DataSpec.Builder()
                        .setUri(stream.url.toUri())
                        .setHttpRequestHeaders(stream.headers)
                        .setKey(mediaId)
                        .build()
                    val cacheDataSource = createCacheDataSource().createDataSource()
                    val cacheWriter =
                      CacheWriter(
                        cacheDataSource,
                        dataSpec,
                        null,
                        null,
                      )
                    cacheWriter.cache()
                    Timber.tag(TAG).d("AOT Preloading bytes for $mediaId completed")
                  }
                  .onFailure { e ->
                    if (e !is kotlinx.coroutines.CancellationException) {
                      Timber.tag(TAG).e(e, "AOT Preloading bytes failed for $mediaId")
                    }
                  }
              }
            }
          }

          if (preloadLyrics) {
            val dbLyrics = database.lyrics(mediaId).firstOrNull()
            if (dbLyrics == null) {
              Timber.tag(TAG).d("Preloading lyrics for $mediaId")
              val dbSong = database.song(mediaId).firstOrNull()
              if (dbSong != null) {
                kotlin.runCatching {
                  val metadata =
                    echo.music.iad1tya.models.MediaMetadata(
                      id = dbSong.song.id,
                      title = dbSong.song.title,
                      artists =
                        dbSong.artists.map { artist ->
                          echo.music.iad1tya.models.MediaMetadata.Artist(artist.id, artist.name)
                        },
                      duration = dbSong.song.duration,
                      thumbnailUrl = dbSong.thumbnailUrl,
                    )
                  val lyricsResult = lyricsHelper.getLyrics(metadata)
                  database.query {
                    upsert(
                      echo.music.iad1tya.db.entities.LyricsEntity(
                        id = mediaId,
                        lyrics = lyricsResult.lyrics ?: "",
                      ),
                    )
                  }
                  Timber.tag(TAG).d("Preloaded lyrics for $mediaId")
                }
              }
            }
          }
        }
      }
  }

  private fun checkAndSubmitListenBrainzFinished() {
    listenBrainzCurrentMediaId?.let { mediaId ->
      val startTs = listenBrainzCurrentStartTs
      if (startTs > 0) {
        scope.launch {
          val mediaMetadata = player.mediaItems.find { it.mediaId == mediaId }?.metadata
          val dbSong = if (mediaMetadata == null) database.song(mediaId).firstOrNull() else null

          val title = mediaMetadata?.title ?: dbSong?.song?.title ?: return@launch
          val artistNames =
            mediaMetadata?.artists?.joinToString(" & ") { it.name }
              ?: dbSong?.artists?.joinToString(" & ") { it.name }
              ?: ""
          val releaseName = mediaMetadata?.album?.title ?: dbSong?.album?.title ?: ""
          val durationMs =
            mediaMetadata?.duration?.takeIf { it != -1 }?.times(1000L)
              ?: dbSong?.song?.duration?.takeIf { it != -1 }?.times(1000L)
              ?: 0L

          updateListenBrainz(
            title,
            artistNames,
            releaseName,
            durationMs,
            isFinished = true,
            startMs = startTs,
            endMs = System.currentTimeMillis(),
          )
        }
      }
    }
    listenBrainzCurrentStartTs = 0L
    listenBrainzCurrentMediaId = null
  }

  private fun checkAndSubmitListenBrainzPlayingNow(mediaId: String) {
    scope.launch {
      val mediaMetadata = player.mediaItems.find { it.mediaId == mediaId }?.metadata
      val dbSong = if (mediaMetadata == null) database.song(mediaId).firstOrNull() else null

      val title = mediaMetadata?.title ?: dbSong?.song?.title ?: return@launch
      val artistNames =
        mediaMetadata?.artists?.joinToString(" & ") { it.name }
          ?: dbSong?.artists?.joinToString(" & ") { it.name }
          ?: ""
      val releaseName = mediaMetadata?.album?.title ?: dbSong?.album?.title ?: ""
      val durationMs =
        mediaMetadata?.duration?.takeIf { it != -1 }?.times(1000L)
          ?: dbSong?.song?.duration?.takeIf { it != -1 }?.times(1000L)
          ?: 0L

      updateListenBrainz(title, artistNames, releaseName, durationMs, isFinished = false)
    }
  }
}
