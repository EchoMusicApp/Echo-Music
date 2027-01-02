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
import echo.music.iad1tya.constants.CrossmixStuntsKey
import echo.music.iad1tya.constants.CrossmixStyleKey
import echo.music.iad1tya.playback.smart.CrossmixLength
import echo.music.iad1tya.playback.smart.CrossmixPlanner
import echo.music.iad1tya.playback.smart.CrossmixSettings
import echo.music.iad1tya.playback.smart.CrossmixStyle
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
import echo.music.iad1tya.constants.MediaSessionConstants.CommandToggleMix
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
import echo.music.iad1tya.playback.audio.CacheMediaDataSource
import echo.music.iad1tya.playback.crossfade.AutomixPlanner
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
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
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
  @Volatile private var currentUsbDacVolumeMultiplier = 1.0
  private val usbDacSinks = java.util.concurrent.CopyOnWriteArrayList<UsbDacAudioSink>()
  private val usbDacVolumeController =
    echo.music.usbaudio.VolumeController(
      hasHardwareVolume = false,
      volumeMode = echo.music.usbaudio.model.VolumeMode.SOFTWARE_64BIT,
    )

  private fun computeUsbDacVolumeMultiplier(volume: Int? = null, muted: Boolean? = null): Double {
    val dacConnected =
      usbDacManager.activeDacFlow.value is echo.music.usbaudio.DacDeviceState.Connected
    if (!isBitPerfectEnabled || !dacConnected) return 1.0
    if (!::audioManager.isInitialized) return 1.0
    val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    if (maxVolume <= 0) return 1.0
    val currentVolume = volume ?: audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
    val isStreamMuted = muted ?: audioManager.isStreamMute(AudioManager.STREAM_MUSIC)
    if (isStreamMuted || currentVolume <= 0) return 0.0
    val ratio = (currentVolume.toFloat() / maxVolume.toFloat()).coerceIn(0f, 1f)
    if (ratio >= 1f) return 1.0
    usbDacVolumeController.setVolume(ratio)
    return usbDacVolumeController.getEffectiveSoftwareMultiplier()
  }

  private fun syncUsbDacVolume(volume: Int? = null, muted: Boolean? = null) {
    val multiplier = computeUsbDacVolumeMultiplier(volume, muted)
    currentUsbDacVolumeMultiplier = multiplier
    usbDacSinks.forEach { it.setDeviceVolumeMultiplier(multiplier) }
  }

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
  /** Opt-in: in radio queues, move the best-mixing of the next songs up to play next. */
  @Volatile private var automixPickBestNext = false
  /** The song whose next one was already chosen, so the choice is made once per song. */
  private var bestNextPickedFor: String? = null
  private var activeAutomixPlan: AutomixPlan? = null

  /** A secondary player buffered ahead of the trigger so the blend doesn't cold-start. */
  private data class PrebufferedTransition(
    val player: ExoPlayer,
    val plan: AutomixPlan?,
    val targetMediaId: String,
    val prepStartTimeMs: Long = System.currentTimeMillis(),
    /** Incoming position it is buffered from: before the plan's start when it pre-rolls. */
    val startMs: Long = plan?.incomingStartMs ?: 0L,
  )

  /** The last plan logged, so a plan made again unchanged is not logged again. */
  private var lastLoggedPlan: String? = null

  private var prebuffered: PrebufferedTransition? = null
  private val analysisDataSourceFactory by lazy { createAnalysisDataSourceFactory() }
  /**
   * Where the beat analysis and the blend's alignment run: two threads below normal priority.
   * On Dispatchers.IO/Default they competed with the audio path as equals, and a neural beat
   * tracker decoding megabytes is heard as a glitch in the song playing ("glitches whenever the
   * analysis runs"). One step above THREAD_PRIORITY_BACKGROUND: Android moves a thread at
   * background priority into the background group (little cores, a few percent of the CPU), and
   * a song's analysis took 25-45 s there against 3.6 s on the PC, so at the start of a Mix the
   * songs ended before the next ones were analysed. The audio threads still come well first.
   */
  private fun singleThreadMixDispatcher(name: String) =
    java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(
          {
            android.os.Process.setThreadPriority(
              android.os.Process.THREAD_PRIORITY_BACKGROUND + android.os.Process.THREAD_PRIORITY_MORE_FAVORABLE
            )
            r.run()
          },
          name,
        ).apply { isDaemon = true }
      }
      .asCoroutineDispatcher()

  private val analysisDispatcher by lazy { singleThreadMixDispatcher("mix-analysis") }
  private val renderDispatcher by lazy { singleThreadMixDispatcher("mix-render") }

  private val beatAnalysisJobs =
    java.util.Collections.synchronizedMap(mutableMapOf<String, BeatAnalysisHandle>())
  private val beatAnalysisMutex = kotlinx.coroutines.sync.Mutex()
  private val preemptedLookahead =
    java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
  @Volatile private var memoryPressureUntilMs = 0L
  private var memoryRecoveryJob: Job? = null
  @Volatile private var beatModelLoadJob: Job? = null
  @Volatile private var beatTrackerDisabledByCrashes = false
  @Volatile private var mixBlendArmed = false
  private val beatModelLock = Any()

  private fun isMemoryConstrained(): Boolean =
    android.os.SystemClock.elapsedRealtime() < memoryPressureUntilMs

  private enum class BeatAnalysisPriority {
    IMMEDIATE,
    LOOKAHEAD,
  }

  private data class BeatAnalysisHandle(
    val priority: BeatAnalysisPriority,
    val job: Job,
    /** The line it waits in, kept when [priority] is raised in place. */
    val startedAs: BeatAnalysisPriority = priority,
  )

  private fun hasActiveImmediateAnalysis(): Boolean =
    synchronized(beatAnalysisJobs) {
      beatAnalysisJobs.any { (_, handle) ->
        handle.priority == BeatAnalysisPriority.IMMEDIATE && handle.job.isActive
      }
    }

  private fun shouldYieldLookahead(mediaId: String): Boolean =
    synchronized(beatAnalysisJobs) {
      val targetImmediate = beatAnalysisJobs[mediaId]?.priority == BeatAnalysisPriority.IMMEDIATE
      MixAnalysisPolicy.shouldYieldLookahead(
        targetId = mediaId,
        targetIsImmediate = targetImmediate,
        activeImmediateIds =
          beatAnalysisJobs.entries
            .filter { (_, h) -> h.priority == BeatAnalysisPriority.IMMEDIATE && h.job.isActive }
            .map { (id, _) -> id },
        pausedOrConstrained = isMemoryConstrained(),
      )
    }

  /** Set while nothing plays (a call, a stop): the look-ahead's song waits for the music. */
  @Volatile private var lookaheadIdle = false

  /** Whether the look-ahead's [mediaId] waits where it is: a mix is rendered or played, or nothing plays. */
  private fun lookaheadWaits(mediaId: String): Boolean =
    (analysisQueue.suspended || lookaheadIdle) &&
      synchronized(beatAnalysisJobs) { beatAnalysisJobs[mediaId]?.priority != BeatAnalysisPriority.IMMEDIATE }

  private fun cancelAllBeatAnalysisJobs() {
    val jobs =
      synchronized(beatAnalysisJobs) {
        val all = beatAnalysisJobs.values.map { it.job }
        beatAnalysisJobs.clear()
        all
      }
    preemptedLookahead.clear()
    jobs.forEach { it.cancel() }
  }

  private fun cancelLookaheadBeatAnalysisJobs() {
    val jobs =
      synchronized(beatAnalysisJobs) {
        val lookaheads =
          beatAnalysisJobs.entries.filter { (_, h) -> h.priority == BeatAnalysisPriority.LOOKAHEAD }
        val toCancel = lookaheads.map { (id, h) -> id to h.job }
        toCancel.forEach { (id, _) ->
          beatAnalysisJobs.remove(id)
          preemptedLookahead.add(id)
        }
        toCancel.map { it.second }
      }
    jobs.forEach { it.cancel() }
  }

  private fun ensureBeatModelsLoaded(): Job? =
    synchronized(beatModelLock) {
      if (BeatAnalyzer.tracker != null || beatTrackerDisabledByCrashes) {
        return beatModelLoadJob?.takeIf { it.isActive }
      }
      beatModelLoadJob?.takeIf { it.isActive }?.let { return it }
      val job =
        scope.launch(Dispatchers.IO) {
          // A native crash inside the model cannot be caught: it ends the process. Each track call is
          // marked with a timestamp, and only a death right after one of them is taken for the
          // model's own: the system (or the user) killing the app later looks exactly the same, and
          // that is what used to turn Beat This! off for good. Three deaths inside the model do.
          val guard = getSharedPreferences("automix_tracker", MODE_PRIVATE)
          val since = guard.getLong("runningSince", 0L)
          var crashes = guard.getInt("crashes", 0)
          if (since != 0L) {
            val lasted = System.currentTimeMillis() - since
            if (lasted in 0..TRACKER_CRASH_WINDOW_MS) crashes++
            guard.edit().putLong("runningSince", 0L).putInt("crashes", crashes).commit()
          }
          if (crashes >= MAX_TRACKER_CRASHES) {
            beatTrackerDisabledByCrashes = true
            automixLog("beat tracker: Beat This! off ($crashes deaths inside the model), onset statistics instead")
            return@launch
          }
          try {
            val model =
              echo.music.iad1tya.playback.audio.BeatThisTracker(
                assets.open("beatthis/mel_spectrogram.onnx").use { it.readBytes() },
                assets.open("beatthis/beat_this_small.onnx").use { it.readBytes() },
              )
            val publishedTracker =
              synchronized(beatModelLock) {
                if (!coroutineContext.isActive) {
                  false
                } else {
                  BeatAnalyzer.tracker =
                    object : echo.music.iad1tya.playback.audio.BeatTracker, java.io.Closeable {
                      override fun track(
                        pcm: echo.music.iad1tya.playback.audio.MonoPcm,
                        shouldCancel: () -> Boolean,
                      ): echo.music.iad1tya.playback.audio.TrackedBeats? {
                        guard.edit().putLong("runningSince", System.currentTimeMillis()).commit()
                        return try {
                          model.track(pcm, shouldCancel)
                        } catch (e: Throwable) {
                          // A window the model refuses (a bad tensor shape, an out of memory) must not fail
                          // the whole analysis: the onset statistics of that song still stand.
                          automixLog("beat tracker: Beat This! failed on a window (${e.javaClass.simpleName}: ${e.message})")
                          null
                        } finally {
                          // It survived this window: whatever it was, the model is not what kills the app.
                          guard.edit().putLong("runningSince", 0L).putInt("crashes", 0).apply()
                        }
                      }

                      override fun close() = model.close()
                    }
                  true
                }
              }
            if (!publishedTracker) {
              try {
                model.close()
              } catch (_: Throwable) {}
              return@launch
            }
            automixLog("beat tracker: Beat This! loaded")
            try {
              val vad =
                echo.music.iad1tya.playback.audio.SileroVocalDetector(
                  assets.open("silero/silero_vad.onnx").use { it.readBytes() }
                )
              val publishedVad =
                synchronized(beatModelLock) {
                  if (!coroutineContext.isActive) {
                    false
                  } else {
                    BeatAnalyzer.vocals = vad
                    true
                  }
                }
              if (publishedVad) {
                automixLog("voice detector: Silero VAD loaded")
              } else {
                vad.close()
              }
            } catch (e: Throwable) {
              automixLog("voice detector: Silero VAD not loaded (${e.message})")
            }
            if (automixEnabled) {
              pruneStaleAnalyses()
              analysisQueue.wake()
            }
          } catch (e: Throwable) {
            automixLog("beat tracker: Beat This! not loaded (${e.message}), onset statistics instead")
          }
        }
      beatModelLoadJob = job
      job
    }

  private fun releaseBeatModels(force: Boolean = false) {
    val (tracker, vocals) =
      synchronized(beatModelLock) {
        if (!force && (automixEnabled || beatAnalysisMutex.isLocked || blendRender?.job?.isActive == true)) return
        beatModelLoadJob?.cancel()
        beatModelLoadJob = null
        val t = BeatAnalyzer.tracker
        val v = BeatAnalyzer.vocals
        BeatAnalyzer.tracker = null
        BeatAnalyzer.vocals = null
        t to v
      }
    if (tracker == null && vocals == null) return
    // Close off the main thread so wait for any active ReadWriteLock inference finishes without ANR.
    Thread(
      {
        try {
          (tracker as? java.io.Closeable)?.close()
        } catch (_: Throwable) {}
        try {
          (vocals as? java.io.Closeable)?.close()
        } catch (_: Throwable) {}
      },
      "mix-model-close",
    )
      .apply {
        isDaemon = true
        start()
      }
  }

  // Single generous budget for both priorities: a lookahead fetch can be promoted to
  // immediate mid-download (see maybeAnalyzeBeat), so it must not have been started on a
  // shorter deadline that expires right when the track finally needs its beat data. At 45 s most
  // analyses at the start of a Mix ran out of time and were thrown away and started again
  // ("failed" exactly 45 s after "starting"): none was ready for minutes.
  private fun beatAnalysisTimeoutMs(priority: BeatAnalysisPriority): Long = 150_000L

  private data class AutomixPair(
    val currentId: String,
    val nextId: String,
  )

  /** A transition planned from the beat analysis of both tracks (see [AutomixPlanner]). */
  private data class AutomixPlan(
    val currentId: String,
    val nextId: String,
    val transition: AutomixPlanner.Plan,
    /** Speed and pitch the user plays at; the blend's time stretch applies on top. */
    val baseParameters: PlaybackParameters,
    /**
     * The incoming grid comes from the YouTube analysis because the next song was not known to
     * play lossless when planned: checked again once its stream is resolved.
     */
    val incomingAssumedYouTube: Boolean = false,
  ) {
    val triggerTimeMs: Long
      get() = transition.triggerMs

    /** Where the next song takes over, in the outgoing one. */
    val switchTimeMs: Long
      get() = transition.triggerMs + (transition.bassSwapAt * transition.overlapMs).toLong()

    val incomingStartMs: Long
      get() = transition.incomingStartMs

    val overlapMs: Long
      get() = transition.overlapMs

    val isBeatMatch: Boolean
      get() = transition.style == AutomixPlanner.Style.BEAT_MATCH

    /** What the incoming player starts with: the user's speed, stretched to the outgoing tempo. */
    val incomingParameters: PlaybackParameters
      get() =
        PlaybackParameters(baseParameters.speed * transition.incomingSpeed, baseParameters.pitch)
  }

  private data class AutomixPlanResult(
    val plan: AutomixPlan?,
    val pairAnalyzed: Boolean,
    /** Outgoing position from which planning again may find more (a lossless tail now cached). */
    val replanAtMs: Long? = null,
  )

  /** Stream measurements of lossless files, by "mediaId:head" / "mediaId:tail". */
  private val streamProbes =
    java.util.concurrent.ConcurrentHashMap<String, Pair<Long, BeatAnalyzer.Result?>>()

  /**
   * Automix decisions, in logcat under "Automix" also in release builds (Timber logs only in debug
   * builds): what each song's analysis found and why each transition went the way it did.
   */
  private fun automixLog(message: String) {
    android.util.Log.i("Automix", message)
    echo.music.iad1tya.playback.mix.MixDiagLog.log("mix", message)
  }

  private fun diagLog(tag: String, message: String) = echo.music.iad1tya.playback.mix.MixDiagLog.log(tag, message)

  /**
   * What the mix's diagnostic log needs to hear from each player: underruns, audio tracks lost and
   * made again, decoders taken back, errors, focus and suppression. Logs only; changes nothing.
   */
  private val diagAnalytics =
    object : AnalyticsListener {
      override fun onAudioUnderrun(eventTime: AnalyticsListener.EventTime, bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) =
        diagLog("audio", "underrun: buffer ${bufferSizeMs} ms, ${elapsedSinceLastFeedMs} ms since last feed")

      override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) =
        diagLog("audio", "sink error: ${audioSinkError.javaClass.simpleName}: ${audioSinkError.message}")

      override fun onAudioCodecError(eventTime: AnalyticsListener.EventTime, audioCodecError: Exception) =
        diagLog("audio", "codec error: ${codecErrorText(audioCodecError)}")

      override fun onAudioTrackInitialized(eventTime: AnalyticsListener.EventTime, audioTrackConfig: androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig) =
        diagLog("audio", "track made: ${audioTrackConfig.sampleRate} Hz, encoding ${audioTrackConfig.encoding}, buffer ${audioTrackConfig.bufferSize} B, offload ${audioTrackConfig.offload}")

      override fun onAudioTrackReleased(eventTime: AnalyticsListener.EventTime, audioTrackConfig: androidx.media3.exoplayer.audio.AudioSink.AudioTrackConfig) =
        diagLog("audio", "track released")

      override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: androidx.media3.common.PlaybackException) =
        diagLog("player", "error ${error.errorCodeName}: ${error.cause?.let { codecErrorText(it) } ?: error.message}")

      override fun onPlayWhenReadyChanged(eventTime: AnalyticsListener.EventTime, playWhenReady: Boolean, reason: Int) =
        diagLog("player", "playWhenReady $playWhenReady (reason $reason)")

      override fun onPlaybackSuppressionReasonChanged(eventTime: AnalyticsListener.EventTime, playbackSuppressionReason: Int) =
        diagLog("player", "suppression reason $playbackSuppressionReason")
    }

  /** A codec error with what Android says of it (a decoder taken back by the resource manager is recoverable/transient). */
  private fun codecErrorText(e: Throwable): String {
    val ce = generateSequence(e) { it.cause }.filterIsInstance<android.media.MediaCodec.CodecException>().firstOrNull()
    return "${e.javaClass.simpleName}: ${e.message}" +
      (ce?.let { " [CodecException ${it.errorCode}, transient ${it.isTransient}, recoverable ${it.isRecoverable}: ${it.diagnosticInfo}]" } ?: "")
  }

  private val diagReceiver =
    object : android.content.BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
          Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED -> {
            val plug =
              registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, -1)
            val kind = when (plug) {
              android.os.BatteryManager.BATTERY_PLUGGED_AC -> "AC"
              android.os.BatteryManager.BATTERY_PLUGGED_USB -> "USB"
              android.os.BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless"
              0 -> "none"
              else -> "$plug"
            }
            // The charger changes how far ahead the songs are analyzed.
            if (automixEnabled) analysisQueue.wake()
            diagLog("power", "${if (intent.action == Intent.ACTION_POWER_CONNECTED) "charger plugged" else "charger unplugged"} (plug: $kind)")
          }
          AudioManager.ACTION_AUDIO_BECOMING_NOISY -> diagLog("route", "audio becoming noisy")
          android.app.UiModeManager.ACTION_ENTER_CAR_MODE -> diagLog("car", "car mode on")
          android.app.UiModeManager.ACTION_EXIT_CAR_MODE -> diagLog("car", "car mode off")
        }
      }
    }

  private fun deviceText(d: AudioDeviceInfo) = "${d.productName} (type ${d.type}${if (d.isSink) ", out" else ", in"})"

  /** Songs analyzed again once this session because their end was never measured. */
  private val tailRetried =
    java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

  /** Songs analyzed from a file cut short in this session: not fetched again until restart. */
  private val partiallyAnalyzed = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())


  private fun userPlaybackParameters(): PlaybackParameters =
    try {
        player.playbackParameters
      } catch (e: Exception) {
        PlaybackParameters.DEFAULT
      }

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
    /** Beat drift measured during the blend and corrected, in ms. */
    val phaseErrorMs: Long? = null,
    /** How the last transition went, in words. */
    val lastVerdict: String? = null,
    /** [VERDICT_BEAT_MATCH], [VERDICT_SMOOTH] or [VERDICT_FALLBACK]. */
    val lastVerdictLevel: Int = VERDICT_SMOOTH,
  ) {
    companion object {
      const val VERDICT_BEAT_MATCH = 0
      const val VERDICT_SMOOTH = 1
      const val VERDICT_FALLBACK = 2
    }
  }

  /** How the last transition went, kept across songs for the debug overlay. */
  private var lastTransitionVerdict: Pair<String, Int>? = null

  private fun reportVerdict(text: String, level: Int) {
    lastTransitionVerdict = text to level
    automixDebugInfo.value = automixDebugInfo.value?.copy(lastVerdict = text, lastVerdictLevel = level)
    automixLog("result: $text")
  }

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
      runCatching { ((mediaSession as MediaSession).player as? SessionArtworkPlayer)?.detachMixDisplay() }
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
  /** The mix sink of the player being built (its renderers are made in ExoPlayer.Builder.build). */
  private var lastBuiltMixSink: echo.music.iad1tya.playback.mix.MixAudioSink? = null

  /** Each player's mix output (the one-clock mix engine sits in it). */
  private val playerMixSinks = HashMap<Player, echo.music.iad1tya.playback.mix.MixAudioSink>()

  /**
   * The mix is an action, like Play: the queue started with "Mix" plays mixed, for as long as it
   * plays. Started normally, the same playlist or radio plays without it. Nothing is stored.
   */
  private var mixQueue: Queue? = null

  /** Mix pressed: the next queue to start is the mixed one ([startMixSession]). */
  @Volatile private var mixStartPending: Boolean? = null
  /** When Mix was pressed: a press no queue followed is forgotten (see [MIX_PENDING_MS]). */
  private var mixStartPendingAt = 0L

  /** Whether the queue playing now is mixed, and whether it picks the best next song. */
  val mixOn = MutableStateFlow(false)

  /**
   * What the player shows of the mix coming up or playing: set when a transition is armed, updated
   * through its blend, cleared when it is over. The screen reads only this, not the engine.
   */
  data class MixStatus(
    val outgoingId: String,
    val nextTitle: String?,
    val nextArtist: String?,
    val nextArtworkUri: String?,
    /** Where the blend starts, in the outgoing song (ms). */
    val triggerMs: Long,
    val overlapMs: Long,
    val bpm: Float?,
    val blending: Boolean = false,
    /** 0..1 through the blend. */
    val progress: Float = 0f,
  )

  val mixStatus = MutableStateFlow<MixStatus?>(null)
  val mixPickBest = MutableStateFlow(false)

  /**
   * "Mix" pressed on a playlist, album or radio: the queue about to start plays mixed, its first
   * song already in the mix format. [pickBest] moves the best-mixing next song up.
   */
  fun startMixSession(pickBest: Boolean) {
    mixStartPending = pickBest
    val at = android.os.SystemClock.elapsedRealtime()
    mixStartPendingAt = at
    ensureBeatModelsLoaded()
    playerMixSinks.values.forEach { it.mixMode = true }
    // A press that started no new queue (the same playlist already playing, a load that failed)
    // must not stay armed: the next queue the user starts, minutes later, would play mixed (and
    // only from YouTube). Mix on the queue playing now, if it is the one Mix was pressed on, is
    // the queue sheet's switch.
    scope.launch {
      delay(MIX_PENDING_MS)
      if (mixStartPending != null && mixStartPendingAt == at) {
        mixStartPending = null
        automixLog("mix: Mix was pressed but no queue started, forgotten")
        applyMixState()
        if (!automixEnabled && mixStartPending == null) releaseBeatModels()
      }
    }
  }

  /** The queue becomes [next] (its own continuation, like the radio after a playlist): a mix goes on. */
  private fun continueQueueAs(next: Queue) {
    if (mixQueue != null && mixQueue === currentQueue) mixQueue = next
    currentQueue = next
  }

  /** The queue sheet's switches, for the queue playing now. */
  fun setMixForCurrentQueue(on: Boolean, pickBest: Boolean = false) {
    mixQueue = if (on) currentQueue else null
    // What the listener answered when turning it on; the toggle right under the switch changes it.
    mixPickBest.value = on && pickBest
    applyMixState()
  }

  fun setPickBestForCurrentQueue(on: Boolean) {
    mixPickBest.value = on
    applyMixState()
  }

  private fun applyMixState() {
    val on = mixQueue != null && mixQueue === currentQueue
    mixOn.value = on
    automixPickBestNext = on && mixPickBest.value
    playerMixSinks.values.forEach { it.mixMode = on || mixStartPending != null }
    if (on) ensureBeatModelsLoaded()
    if (on == automixEnabled) return
    automixEnabled = on
    analyzeUpcomingTracks()
    if (on) {
      prepareAutomixForCurrentPair()
      scheduleCrossfade()
    } else {
      crossfadeTriggerJob?.cancel()
      crossfadeTriggerJob = null
      blendRender?.job?.cancel()
      blendRender = null
      activeAutomixPlan = null
      automixDebugInfo.value = null
      // A mix not heard yet is called off; one under way is heard out.
      val engine = playerMixSinks[player]?.engine
      val heard =
        engine != null &&
          synchronized(engine) {
            engine.isActive && engine.state != echo.music.iad1tya.playback.mix.MixEngine.State.WAITING
          }
      if (!heard) {
        engine?.let { synchronized(it) { it.reset() } }
        val unarmed = mixJob?.also { mixJob = null }
        unarmed?.cancel()
        if (unarmed != null) {
          scope.launch {
            unarmed.join()
            scheduleCrossfade()
          }
        } else {
          scheduleCrossfade()
        }
      } else {
        scheduleCrossfade()
      }
      if (mixStartPending == null) releaseBeatModels()
    }
  }

  /** A transition's render, kept (by its mix point) so a re-plan can pick it up. */
  private class BlendRenderJob(
    val key: String,
    val job: kotlinx.coroutines.Deferred<echo.music.iad1tya.playback.mix.RenderedBlend?>,
    val startedAt: Long,
    val plan: AutomixPlan,
  )

  @Volatile private var blendRender: BlendRenderJob? = null

  /** The next song being decoded for the mix running now. */
  private var mixDecoder: echo.music.iad1tya.playback.mix.IncomingDecoder? = null

  /**
   * The transition (from, to) that could not be mixed this time, e.g. the next song was not ready.
   * Forgotten when a song starts or is seeked, so it is tried again: kept, a song skipped once was
   * never mixed again when it came back.
   */
  private var mixSkippedPair: Pair<String, String>? = null

  /** The transition whose "not mixed this time" was already written to the log. */
  private var mixSkipReported: Pair<String, String>? = null

  /** Set for the seek [runMix] moves the player with, which is not the listener's. */
  private var mixHandingOver = false

  private fun forgetMixSkip() {
    mixSkippedPair = null
    mixSkipReported = null
    mixLaterPair = null
  }

  /** The transition running on the mix engine, apart from the crossfade scheduler's job. */
  private var mixJob: Job? = null

  /**
   * Set while [mixJob] only waits for the blend to come near, with a plan made before both songs
   * were analyzed: the analysis landing then plans it again (the phone kept a 4 s fade, "next not
   * analyzed", though the next song's analysis was ready minutes before the blend).
   */
  @Volatile private var mixWaitingUnanalyzed = false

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
   * Songs whose download could not be read (a file cut short or damaged, still marked downloaded):
   * they play from the stream for the rest of the session. Their download was read again on every
   * retry, and the car was left on a source error until the song was skipped by hand.
   */
  private val brokenDownloads = java.util.Collections.synchronizedSet(mutableSetOf<String>())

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
  /**
   * With the mix on, no lossless stream from an addon: a FLAC is too heavy to prefetch for the
   * render in time (whole transitions were lost waiting for it). Songs only an addon has still use
   * it; a song already playing keeps its source (the render reads whatever the player plays).
   */
  private fun mixAvoidsLossless(mediaId: String): Boolean =
    (automixEnabled || mixStartPending != null) && hasYouTubeFallback(mediaId)

  private fun addonAllowedFor(mediaId: String): Boolean {
    if (mixAvoidsLossless(mediaId)) return false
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

  private val addonFallbackHost =
    object : AddonFallbackDataSource.Host {
      override fun isAddonFailure(mediaId: String, error: java.io.IOException) =
        this@MusicService.isAddonFailure(mediaId, error)

      override fun playsFromAddon(mediaId: String) = resolvedFromAddon[mediaId] == true

      override fun onPacing() = noteAddonPacing()

      override fun onAddonFailed(mediaId: String, paced: Boolean) = markAddonFailed(mediaId, paced)

      override fun onHandOver(mediaId: String, paced: Boolean, reason: String) =
        fallBackToYouTube(mediaId, paced, reason)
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
      override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
        super.onAudioDevicesRemoved(removedDevices)
        removedDevices?.filter { it.isSink }?.forEach { diagLog("route", "output removed: ${deviceText(it)}") }
      }

      override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
        super.onAudioDevicesAdded(addedDevices)
        addedDevices?.filter { it.isSink }?.forEach { diagLog("route", "output added: ${deviceText(it)}") }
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
    echo.music.iad1tya.playback.mix.MixDiagLog.init(java.io.File(filesDir, "mixlog"))
    diagLog("service", "created")
    runCatching {
      // System broadcasts only: not exported (required from Android 14), the system still sends them.
      androidx.core.content.ContextCompat.registerReceiver(
        this,
        diagReceiver,
        android.content.IntentFilter().apply {
          addAction(Intent.ACTION_POWER_CONNECTED)
          addAction(Intent.ACTION_POWER_DISCONNECTED)
          addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
          addAction(android.app.UiModeManager.ACTION_ENTER_CAR_MODE)
          addAction(android.app.UiModeManager.ACTION_EXIT_CAR_MODE)
        },
        androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
      )
    }.onFailure { diagLog("service", "charger/car receiver not registered: $it") }
    // A song shown by a mix of a previous instance is not the one this player is on.
    MixDisplay.clear()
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
      // From the car there is no question to answer: turned on, it also picks the best next song.
      toggleMix = { setMixForCurrentQueue(!mixOn.value, pickBest = true) }
      toggleLibrary = ::toggleLibrary
      onAutomotiveConnected = {
        prefetchQueueArtwork()
        // Once the session counts the car among its controllers (after this call returns).
        scope.launch {
          delay(500)
          refreshCarTags()
        }
      }
      onAutomotiveDisconnected = { refreshCarTags() }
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
            ::carTags,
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
        .map { it[ScreenOffVolumeKeyControlsKey] ?: false }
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
          syncUsbDacVolume()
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
          syncUsbDacVolume()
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
        if (isConnected && automixEnabled) {
          analysisQueue.wake()
        }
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

    // The car's Mix button and the "· Mix" after the artist follow the switch, wherever it was turned.
    mixOn.drop(1).collect(scope) {
      updateNotification()
      refreshCarTags()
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

    // The mix follows the queue it was started with (see startMixSession).
    activeQueue.collect(scope) { queue ->
      mixStartPending?.let { pick ->
        if (queue !is EmptyQueue && android.os.SystemClock.elapsedRealtime() - mixStartPendingAt <= MIX_PENDING_MS) {
          mixQueue = queue
          mixPickBest.value = pick
          mixStartPending = null
        }
      }
      applyMixState()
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
              // The queue was playing mixed: it goes on mixed, as if Mix had been pressed on it.
              val mixState = runCatching { filesDir.resolve(PERSISTENT_MIX_FILE).readText().trim() }.getOrNull()
              if (mixState?.startsWith("on") == true) {
                automixLog("mix: the queue restored was playing mixed, the Mix goes on")
                startMixSession(pickBest = mixState.endsWith("best"))
              }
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
    // A controller (Android Auto, a voice request) starts its own queue: not the mixed one.
    mixQueue = null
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
    lastBuiltMixSink?.let { playerMixSinks[player] = it }
    lastBuiltMixSink = null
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
      addAnalyticsListener(diagAnalytics)
      // A lossless stream starting or ending changes what the car shows after the artist.
      addAnalyticsListener(
        object : AnalyticsListener {
          override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: androidx.media3.common.Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
          ) = refreshCarTags()
        },
      )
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
    diagLog("focus", "audio focus change $focusChange")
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

  /**
   * What the car shows after the artist, as a car player does (Spotify's "Lossless"): whether the
   * song plays lossless and whether the Mix is on. Only while a car is connected: the phone's
   * notification and lock screen show the song as it is.
   */
  private fun carTags(): String? {
    if (!isCarConnected()) return null
    val mime = player.audioFormat?.sampleMimeType
    val lossless = mime == androidx.media3.common.MimeTypes.AUDIO_FLAC || mime == androidx.media3.common.MimeTypes.AUDIO_ALAC
    return listOfNotNull(
      getString(R.string.car_tag_lossless).takeIf { lossless },
      getString(R.string.mix_source).takeIf { mixOn.value },
    ).joinToString(" · ").ifEmpty { null }
  }

  /** Sends the session's song again, its car tags changed (see [carTags]). */
  private fun refreshCarTags() {
    if (::mediaSession.isInitialized) (mediaSession.player as? SessionArtworkPlayer)?.refreshMetadata()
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
   * and radio come first, then the Mix switch.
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
        // Radio next to like: the car's small player shows only the first buttons.
        CommandButton.Builder()
          .setDisplayName(getString(R.string.start_radio))
          .setIconResId(R.drawable.radio)
          .setSessionCommand(CommandToggleStartRadio)
          .setEnabled(currentSong.value != null)
          .build(),
        CommandButton.Builder()
          .setDisplayName(getString(if (mixOn.value) R.string.car_mix_turn_off else R.string.car_mix_turn_on))
          .setIconResId(if (mixOn.value) R.drawable.ic_mix_beta else R.drawable.ic_mix_off)
          .setSessionCommand(CommandToggleMix)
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
        continueQueueAs(radioQueue)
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

        val finalOrder =
          playNextOrder(
            played = prevList,
            current = currentIndex,
            inserted = insertIndex until (insertIndex + items.size),
            upcoming = orderAfter,
            size = size,
          )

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

  /**
   * While a rendered mix plays, the song being normalized is the outgoing one until the player's
   * audio of the next song has taken over in the output; there the mix sink moves to the next
   * song's level by itself, on the sample.
   */
  private class NormalizationHold(val outgoingId: String, val nextId: String)

  /** Held by the mix that is armed or playing; each mix lets go only of its own hold. */
  @Volatile private var normalizationHold: NormalizationHold? = null

  /** The latest [setupLoudnessEnhancer] call: an earlier one still reading its gain must not win. */
  private val loudnessSetup = java.util.concurrent.atomic.AtomicInteger()

  private fun releaseNormalizationHold(hold: NormalizationHold) {
    if (normalizationHold !== hold) return
    normalizationHold = null
    setupLoudnessEnhancer()
  }

  private fun setupLoudnessEnhancer() {
    val setup = loudnessSetup.incrementAndGet()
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
        // With a mix armed this still runs, for the outgoing song: a pause releases the effect, and
        // skipped here the song came back without normalization, then dropped when it was set again.
        fun songHeard(): String? =
          normalizationHold?.outgoingId?.takeIf { playerMixSinks[player]?.hasJoined != true }
            ?: player.currentMediaItem?.mediaId
        val currentMediaId = withContext(Dispatchers.Main) { songHeard() }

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

          val loudness = format?.relativeLoudnessDb

          withContext(Dispatchers.Main) {
            if (setup != loudnessSetup.get()) return@withContext
            // A mix handed over while the gain was read: it is the outgoing song's, and the sink
            // already plays the next one at its own.
            if (songHeard() != currentMediaId) return@withContext
            // Normalization gain (0 when off or no metadata) plus the user's flat
            // preset offset — Quiet/Loud/Aggressive apply even without metadata.
            val normalizationGain = loudness?.let { (-it.toFloat() * 100).toInt() } ?: 0
            val targetGain = normalizationGain + presetOffsetMb
            val songGain = targetGain.coerceIn(MIN_GAIN_MB, MAX_GAIN_MB)
            // In the mix format the mix sink levels each song on its own samples, and the effect
            // only keeps what is the same for all of them (a louder preset): moved from one song's
            // gain to the next one's it landed off the join, heard as the volume going up and down.
            val mixSink = playerMixSinks[player]?.takeIf { it.isMixFormat }
            mixSink?.setSongGain(mixGain(songGain, presetOffsetMb))
            val clampedGain = if (mixSink != null) maxOf(0, presetOffsetMb) else songGain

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
            if (setup != loudnessSetup.get()) return@withContext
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
    retryCarArtwork(mediaItem)
    // Our own Next/Previous skips (runWithSkipFade) handle their fade themselves. The mix's move to
    // the song already heard is no skip: faded as one, the volume went to 0 and back up over half a
    // second right at the end of every blend.
    if (!inOwnSkip && !mixHandingOver) {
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
    cutoffGuard.onTrackChanged(mediaItem?.mediaId)
    resetInstantSilenceSkip()
    if (automixEnabled) {
      analyzeUpcomingTracks()
      // The plan shown belongs to the song that just ended: its mix time means nothing on this
      // one (the player showed 4:19 while the overlay still said "mix @ 5:48" of the previous
      // song). The next plan fills it again; the last transition's verdict stays.
      automixDebugInfo.value =
        automixDebugInfo.value?.copy(
          status = "planning…",
          triggerTimeMs = null,
          incomingStartMs = null,
          tempoRatio = null,
          phaseErrorMs = null,
          outBpm = null,
          outConfidence = null,
          outMixOutMs = null,
          inBpm = null,
          inConfidence = null,
          inMixInMs = null,
        )
    }
    val prevItem = trackedMediaItem
    if (mediaItem != null && mediaItem.mediaId == reloadingMediaId && prevItem?.mediaId == mediaItem.mediaId) {
      // The same song reloaded from another source (the addon failing over to YouTube): keep its play
      // tracking, only its reader changed.
      reloadingMediaId = null
      trackedMediaItem = mediaItem
      lastPlaybackJumpAtMs = System.currentTimeMillis()
      readySinceJump = false
      return
    }
    forgetMixSkip()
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

  /**
   * With a car connected, the new song's cover fetched into the car's cache, then offered to it again
   * (see [SessionArtworkPlayer.retryArtwork]): the cockpit's request may have come before it was there.
   */
  private fun retryCarArtwork(mediaItem: MediaItem?) {
    if (!isCarConnected()) return
    val id = mediaItem?.mediaId ?: return
    val url = mediaItem.mediaMetadata.artworkUri?.toString()?.takeIf { it.startsWith("http") } ?: return
    scope.launch {
      val cached = withContext(Dispatchers.IO) { echo.music.iad1tya.utils.AutomotiveArtwork.artworkFile(this@MusicService, url) } != null
      // Still the song playing, with its cover in the cache: once more, a moment after the car's first try.
      if (!cached || player.currentMediaItem?.mediaId != id) return@launch
      delay(1_500)
      if (player.currentMediaItem?.mediaId == id) (mediaSession.player as? SessionArtworkPlayer)?.retryArtwork()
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
        continueQueueAs(radioQueue)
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
    playerMixSinks[player]?.pausedByUser = !playWhenReady
    pauseAnalysisWhileIdle(playWhenReady)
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
    if (
      events.containsAny(
        EVENT_TIMELINE_CHANGED,
        EVENT_POSITION_DISCONTINUITY,
        Player.EVENT_MEDIA_ITEM_TRANSITION,
      )
    ) {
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

  override fun onTimelineChanged(timeline: Timeline, reason: Int) {
    if (automixEnabled) analyzeUpcomingTracks()
  }

  override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
    updateNotification()
    if (automixEnabled) analyzeUpcomingTracks()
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

    // A downloaded song that cannot be read: its file is cut short or damaged. It plays from the
    // stream instead, once, right away; every other recovery below would read the same file again.
    if (
      mediaId != null &&
        mediaId !in brokenDownloads &&
        isNetworkConnected.value &&
        !isAudioRendererError(error) &&
        !isRateLimitedError(error) &&
        runCatching { downloadCache.getCachedSpans(mediaId).isNotEmpty() }.getOrDefault(false)
    ) {
      brokenDownloads += mediaId
      android.util.Log.i("Automix", "playback: the download of $mediaId could not be read (${error.message}), streaming it instead")
      invalidateSongUrls(mediaId)
      retryJob?.cancel()
      retryJob = scope.launch {
        player.seekTo(player.currentMediaItemIndex, player.currentPosition)
        player.prepare()
        if (player.playWhenReady) player.play()
      }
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
    syncUsbDacVolume(volume = volume, muted = muted)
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

  private fun resetInstantSilenceSkip() {
    silenceSkipJob?.cancel()
    silenceSkipJob = null
    playerSilenceProcessors.values.forEach { it.resetTracking() }
  }

  private fun handleLongSilenceDetected() {
    if (!instantSilenceSkipEnabled.value) return
    if (silenceSkipJob?.isActive == true) return

    silenceSkipJob = scope.launch {
      delay(200)
      performInstantSilenceSkip()
    }
  }

  private suspend fun performInstantSilenceSkip() {
    val targetMediaId = player.currentMediaItem?.mediaId ?: return
    val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
    if (duration <= INSTANT_SILENCE_SKIP_STEP_MS) return

    isSilenceSkipping = true
    try {
      var hops = 0
      val silenceProcessor = playerSilenceProcessors[player] ?: return
      while (
        coroutineContext.isActive &&
          instantSilenceSkipEnabled.value &&
          player.currentMediaItem?.mediaId == targetMediaId &&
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
    return DataSource.Factory {
      AddonFallbackDataSource(resolving.createDataSource(), addonFallbackHost)
    }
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

      var shouldBypassCache = bypassCacheForQualityChange.contains(mediaId) || mediaId in brokenDownloads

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
            mixAvoidsLossless(mediaId) -> "the mix is on (lossless is too heavy to prefetch for it)"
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
                      durationMs = knownDuration,
                      enableMonochrome = dataStore.get(MonochromeSourceEnabledKey, false),
                      enableJioSaavn = dataStore.get(JioSaavnSourceEnabledKey, false),
                    )
                } finally {
                  pendingAddonLookups.remove(mediaId)
                }
                  // A lookup that answered after the load timeout moved the song to YouTube.
                  ?.takeIf { addonAllowedFor(mediaId) }
              } else null
            if (extStream == null && canUseAddon && hasEnabledAddons && extensionManager.isPacing()) {
              // The add-on host answered "too many requests": this song plays from YouTube now,
              // and skips the addon for a while, instead of failing its playback.
              markAddonFailed(mediaId, paced = true)
              android.util.Log.i(
                "ExtensionManager",
                "Add-on lookup for $mediaId hit host pacing: playing it from YouTube",
              )
            }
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
            } else if (cachedStream != null && !cachedStream.isFromExtension) {
              // Extension didn't have this song or failed, but we already have valid cached YouTube
              // stream!
              // Use it directly with zero network delay.
              // Only a YouTube link here: an extension link kept from the prefetch is a FLAC that
              // must not be played as this song's YouTube stream (it would be read as webm, and
              // neither fallback would know it is an addon stream: the host's 429 then failed the
              // song instead of sending it to YouTube).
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
              // A deeper output buffer (~0.75-1.2 s instead of ~0.25): the analysis and the render
              // allocate tens of megabytes, and a garbage collection held the playback thread for
              // 270 ms, heard as a gap of a fraction of a second several times an evening.
              .setAudioTrackBufferSizeProvider(
                androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider.Builder()
                  .setMinPcmBufferDurationUs(750_000)
                  .setMaxPcmBufferDurationUs(1_200_000)
                  .build()
              )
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

          val mixSink =
            echo.music.iad1tya.playback.mix.MixAudioSink(
                defaultSink,
                echo.music.iad1tya.playback.mix.MixEngine(echo.music.iad1tya.playback.mix.MixAudioSink.MIX_RATE),
              )
              .also {
                it.mixMode = automixEnabled
                it.onEvent = { event -> automixLog(event) }
                // Who normalizes the songs changes with it (see setupLoudnessEnhancer).
                it.onMixFormat = { scope.launch { setupLoudnessEnhancer() } }
                lastBuiltMixSink = it
              }

          val usbSink =
            UsbDacAudioSink(
              driver = usbAudioDriver,
              dacConnectionProvider = {
                usbDacManager.activeDacFlow.value as? echo.music.usbaudio.DacDeviceState.Connected
              },
            )
              .also {
                it.setDeviceVolumeMultiplier(computeUsbDacVolumeMultiplier())
                usbDacSinks.add(it)
              }

          return AudioSinkSelector.createRoutingSink(
            defaultAudioSink = mixSink,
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

      // Whether this queue plays mixed: an interruption (the app closed by the system, the car
      // turned off) restored the queue but not the Mix, and it went on with plain crossfades.
      runCatching {
        filesDir.resolve(PERSISTENT_MIX_FILE).writeText(
          if (mixOn.value) "on ${if (mixPickBest.value) "best" else "order"}" else "off"
        )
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
    MixDisplay.clear()
    instanceRef = null
    savePodcastPosition()
    crossfadeTriggerJob?.cancel()
    analysisQueueJob?.cancel()
    idleAnalysisJob?.cancel()
    memoryRecoveryJob?.cancel()
    cancelAllBeatAnalysisJobs()
    mixJob?.cancel()
    blendRender?.job?.cancel()
    blendRender = null
    crossfadeJob?.cancel()
    releaseBeatModels(force = true)
    releasePrebuffered()
    secondaryPlayer?.release()
    secondaryPlayer = null
    if (fadingPlayer != null) cleanupCrossfade()

    try {
      unregisterReceiver(screenStateReceiver)
    } catch (e: Exception) {}

    audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
    runCatching { unregisterReceiver(diagReceiver) }
    diagLog("service", "destroyed")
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

  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    if (!MixAnalysisPolicy.isLowMemoryTrimLevel(level)) return
    memoryPressureUntilMs = android.os.SystemClock.elapsedRealtime() + ANALYSIS_LOW_MEMORY_PAUSE_MS
    cancelLookaheadBeatAnalysisJobs()
    streamProbes.clear()
    if (blendRender?.job?.isCompleted == true) blendRender = null
    if (!automixEnabled && mixStartPending == null) releaseBeatModels()
    memoryRecoveryJob?.cancel()
    memoryRecoveryJob =
      scope.launch {
        delay(ANALYSIS_LOW_MEMORY_PAUSE_MS + 100L)
        if (automixEnabled) analysisQueue.wake()
      }
    if (automixEnabled) analysisQueue.wake()
    diagLog("memory", "onTrimMemory level=$level (paused lookahead ${ANALYSIS_LOW_MEMORY_PAUSE_MS / 1000}s)")
  }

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
    analysisQueueJob?.cancel()
    idleAnalysisJob?.cancel()
    cancelAllBeatAnalysisJobs()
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
                durationMs = knownDuration,
                enableMonochrome = monoEnabled,
                enableJioSaavn = saavnEnabled,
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
      // The mix's own move to the next song: it goes on to the join. Cancelled here, the analysis
      // and the plan of the next transition started on the very moment the player took over.
      if (mixHandingOver) return
      // A blend lined up for where the song was is not where it is now: plan it again from here.
      // (The engine cancels an armed mix on the seek's flush; this covers the one still waiting,
      // which otherwise armed at a blend point the song had already passed.)
      mixJob?.cancel()
      mixJob = null
      forgetMixSkip()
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
    if (!automixEnabled || isCrossfading.value) return
    // While a mix moves the player to its next song nothing else is started: it plans the next
    // transition, and asks for its analyses, once the player has taken over (see runMix).
    if (mixJob?.isActive == true && player.currentMediaItem?.mediaId == normalizationHold?.nextId) return
    val pair = currentAutomixPair() ?: return
    analyzePairNow(pair)
  }

  /**
   * The songs of [pair] go before the look-ahead, but only when there is something to analyze: this
   * runs on every seek, play and plan, and a request for two songs already analyzed, which had
   * nothing to do, still threw away the look-ahead's song each time.
   */
  private fun analyzePairNow(pair: AutomixPair) {
    scope.launch {
      val wanted =
        withContext(Dispatchers.IO) {
          listOf(pair.currentId, pair.nextId).distinct().filter {
            // A song only an addon has is never analyzed (see runBeatAnalysis).
            (it.isLocalMediaId() || hasYouTubeFallback(it)) &&
              needsAnalysis(it, database.beatInfo(it), BeatAnalysisPriority.IMMEDIATE)
          }
        }
      if (!automixEnabled || currentAutomixPair() != pair) return@launch
      wanted.forEach { maybeAnalyzeBeat(it, BeatAnalysisPriority.IMMEDIATE) }
      dropStaleAnalyses(pair)
    }
  }

  private fun needsAnalysis(mediaId: String, row: BeatInfoEntity?, priority: BeatAnalysisPriority): Boolean =
    MixAnalysisPolicy.needsAnalysis(
      bpm = row?.bpm,
      isCurrent = row != null && BeatAnalyzer.isCurrent(row.analysisVersion, expectedAnalysisVersion),
      ageMs = System.currentTimeMillis() - (row?.analyzedAt ?: 0L),
      cutShort = mediaId in partiallyAnalyzed,
      immediate = priority == BeatAnalysisPriority.IMMEDIATE,
      retryAfterMs = ANALYSIS_RETRY_FAILED_MS,
      refinable = row?.analysisVersion == BeatAnalyzer.KEPT_VERSION,
    )

  /**
   * Takes the songs that are no longer the current or the next one out of the immediate line, when
   * one of those two waits in it. After a skip the song playing waited for long songs left behind:
   * its own analysis started when it was about to end. The look-ahead analyzes them later if they
   * are still in the queue.
   */
  private fun dropStaleAnalyses(pair: AutomixPair) {
    synchronized(beatAnalysisJobs) {
      val wanted = setOf(pair.currentId, pair.nextId)
      val line =
        beatAnalysisJobs.filterValues { it.startedAs == BeatAnalysisPriority.IMMEDIATE }.toMap()
      if (line.keys.none { it in wanted }) return
      for ((id, handle) in line) {
        if (id in wanted) continue
        beatAnalysisJobs.remove(id)
        handle.job.cancel()
        automixLog("analysis $id: dropped, the song playing comes first")
      }
    }
  }

  private fun isAutomixPlanCurrent(plan: AutomixPlan): Boolean {
    val pair = currentAutomixPair() ?: return false
    return pair.currentId == plan.currentId && pair.nextId == plan.nextId
  }

  /** What the mix sink applies of a song's gain of [songMb]: all but a louder preset's part. */
  private fun mixGain(songMb: Int, presetMb: Int): Float =
    Math.pow(10.0, (songMb - maxOf(0, presetMb)) / 2000.0).toFloat()

  /** The level the mix sink gives [mediaId] (see [mixGain]), 1 with the normalization off. */
  private suspend fun mixLevel(mediaId: String): Float =
    try {
      val normalize = dataStore.data.map { it[AudioNormalizationKey] ?: true }.first()
      val preset =
        dataStore.data
          .map { it[echo.music.iad1tya.constants.AudioLoudnessPresetKey] }
          .first()
          .toEnum(echo.music.iad1tya.constants.AudioLoudnessPreset.NORMAL)
      val format = if (normalize) withContext(Dispatchers.IO) { database.format(mediaId).first() } else null
      val loudness = format?.relativeLoudnessDb
      val songMb =
        ((loudness?.let { (-it.toFloat() * 100).toInt() } ?: 0) + preset.gainOffsetMb)
          .coerceIn(MIN_GAIN_MB, MAX_GAIN_MB)
      mixGain(songMb, preset.gainOffsetMb)
    } catch (e: kotlinx.coroutines.CancellationException) {
      throw e
    } catch (e: Exception) {
      1f
    }

  /** The song shown while a mix runs, before the player moves to it; with where it is heard. */
  @Volatile var mixShownNext: MediaItem? = null
    private set
  @Volatile private var mixShownSink: echo.music.iad1tya.playback.mix.MixAudioSink? = null

  /** Where the next song shown during a mix is heard, in ms; null when no mix shows one. */
  fun mixShownPositionMs(): Long? = mixShownSink?.heardNextSongUs()?.div(1000)

  private fun showMixedNext(nextIndex: Int, sink: echo.music.iad1tya.playback.mix.MixAudioSink) {
    val item = runCatching { player.getMediaItemAt(nextIndex) }.getOrNull() ?: return
    mixShownSink = sink
    mixShownNext = item
    item.metadata?.let { currentMediaMetadata.value = it }
    MixDisplay.show(item) { mixShownPositionMs() }
  }

  private fun clearMixedNext() {
    val shown = mixShownNext ?: return
    // The player may still be on the outgoing song for a moment after the blend: clearing now would
    // put that song back on screen and then jump forward again (the flash the user saw). Wait for
    // the player to be on the song shown, briefly, before taking it off the screen.
    if (runCatching { player.currentMediaItem?.mediaId }.getOrNull() != shown.mediaId) {
      scope.launch {
        withTimeoutOrNull(MIX_DISPLAY_SETTLE_MS) {
          while (runCatching { player.currentMediaItem?.mediaId }.getOrNull() != shown.mediaId) delay(20)
        }
        if (mixShownNext?.mediaId == shown.mediaId) clearMixedNextNow(shown)
      }
      return
    }
    clearMixedNextNow(shown)
  }

  private fun clearMixedNextNow(shown: MediaItem) {
    mixShownNext = null
    mixShownSink = null
    // Only what this mix put on screen: another one may have shown its own song meanwhile.
    MixDisplay.clearIfShowing(shown)
    currentMediaMetadata.value = player.currentMetadata
  }

  /**
   * One transition on the one-clock engine: decodes the next song ahead, arms the engine in this
   * player's output (it mixes at the plan's sample by itself), then, once the blend is over and the
   * next song plays at its own tempo, moves the player to the next song at the engine's sample:
   * the output joins the player's audio there without a seam.
   */
  /**
   * The Smart Crossmix style chosen in the settings, as this engine renders it: "Auto" (the
   * default) leaves the transition to the planner; with DJ stunts off a stunt style (Tape Stop) falls
   * back to Smooth Blend, as Smart Crossmix's own resolution does.
   */
  private suspend fun crossmixFlavour(): AutomixPlanner.Flavour {
    val styleName = dataStore.get(CrossmixStyleKey, CrossmixStyle.AUTO.name)
    val style = runCatching { CrossmixStyle.valueOf(styleName) }.getOrDefault(CrossmixStyle.AUTO)
    if (style == CrossmixStyle.AUTO) return AutomixPlanner.Flavour.NONE
    val stunts = dataStore.get(CrossmixStuntsKey, true)
    val resolved = CrossmixPlanner.resolveStyle(CrossmixSettings(style = style, stunts = stunts))
    return runCatching { AutomixPlanner.Flavour.valueOf(resolved.name) }.getOrDefault(AutomixPlanner.Flavour.NONE)
  }

  /**
   * Logs how far the next song's beats fell from the outgoing ones in the blend as it was mixed
   * (both songs as the engine took them, before their EQ): the alignment's result, measured.
   */
  private fun logBlendCheck(
    plan: AutomixPlan,
    check: Triple<echo.music.iad1tya.playback.audio.MonoPcm, echo.music.iad1tya.playback.audio.MonoPcm, Double>,
  ) {
    val (out, inc, beatMs) = check
    val ms = out.samples.size * 1000.0 / out.sampleRate
    val r =
      runCatching {
          echo.music.iad1tya.playback.mix.MixAlign.lagMs(
            echo.music.iad1tya.playback.audio.BeatAnalyzer.tracker,
            out, 0.0, inc, 0.0, 0.0, 0.0, 1.0, ms - 500.0, beatMs,
          )
        }
        .getOrNull()
    automixLog(
      "blend check ${plan.currentId} -> ${plan.nextId} (${(ms / 1000).toInt()} s): as mixed, " +
        (r?.let { "the next song's beats fell $it" } ?: "too few beats to tell"),
    )
  }

  private suspend fun runMix(
    planned: AutomixPlan,
    sink: echo.music.iad1tya.playback.mix.MixAudioSink,
    outgoingId: String?,
    pairAnalyzed: Boolean = true,
  ) {
    var plan = planned
    val engine = sink.engine
    try {
    // Start decoding the next song well before the blend.
    mixWaitingUnanalyzed = !pairAnalyzed
    try {
      while (true) {
        if (!automixEnabled || player.currentMediaItem?.mediaId != outgoingId || !isAutomixPlanCurrent(plan)) return
        if (plan.triggerTimeMs - player.currentPosition <= mixDecodeLeadMs()) break
        delay(250)
      }
    } finally {
      // Kept while the render is made and armed too: on a new playlist the first blends come within
      // the decode lead, and an analysis landing then must still be able to plan them again.
    }
    // From here the audio path has the phone to itself until the blend is over: the analysis (a
    // neural beat tracker, megabytes of decodes) starves it, and an underrun is heard as a glitch in
    // the blend. Not before: the wait above can last most of the song, and the look-ahead must run.
    // The song being analyzed waits where it is and goes on afterwards: thrown away at every plan,
    // seek and blend, its work was done over and over (one song started 17 times) and the queue got
    // nowhere.
    analysisQueue.suspended = true
    val nextIndex = player.nextMediaItemIndex
    if (nextIndex == C.INDEX_UNSET || player.getMediaItemAt(nextIndex).mediaId != plan.nextId) return
    if (plan.triggerTimeMs - player.currentPosition < 1_000) {
      automixLog("mix: too late to arm (pos ${player.currentPosition}, mix at ${plan.triggerTimeMs})")
      return
    }
    // Planned on the next song's YouTube grid, but it plays from a lossless file (another encode,
    // often another master with another start): plan again on the file itself, measured from what
    // the player cached, or its beats land off the outgoing ones.
    if (plan.incomingAssumedYouTube && streamIsLossless(plan.nextId)) {
      val again = computeAutomixPlan(player.duration).plan
      if (again == null || again.nextId != plan.nextId || again.triggerTimeMs - player.currentPosition < 1_500) {
        automixLog("mix: the next song plays lossless and could not be planned on it in time, plain transition")
        mixSkippedPair = plan.currentId to plan.nextId
        scope.launch { scheduleCrossfade() }
        return
      }
      automixLog("mix: planned again on the next song's lossless file: ${again.transition.reason}")
      plan = again
    }
    // The next song exactly as the player will play it: its own cached bytes (the player reads far
    // ahead), the same stream (YouTube during a mix, a lossless file otherwise), under the same
    // key. Another stream of the same song can be another master, which would not join.
    val nextCache =
      if (downloadCache.getCachedSpans(plan.nextId).isNotEmpty()) {
        downloadCache
      } else {
        playerCache
      }
    var buffered =
      runCatching {
          echo.music.iad1tya.playback.audio.CacheMediaDataSource(nextCache, plan.nextId).use {
            it.isUsable
          }
        }
        .getOrDefault(false)
    if (!buffered) {
      // The prefetcher may not have reached this song (a skip, a slow network): the mixer needs
      // its first seconds in the player's cache, so they are fetched here, within a bounded wait,
      // instead of falling back to a plain crossfade.
      automixLog("mix: the next song is not in the player's cache yet, fetching it for the blend")
      withTimeoutOrNull(MIX_PREPARE_TIMEOUT_MS) { prepareNextForMix(plan.nextId) }
      buffered =
        runCatching {
            echo.music.iad1tya.playback.audio.CacheMediaDataSource(nextCache, plan.nextId).use {
              it.isUsable
            }
          }
          .getOrDefault(false)
    }
    if (!buffered) {
      automixLog("mix: the next song could not be buffered in time, plain transition this time")
      mixSkippedPair = plan.currentId to plan.nextId
      scope.launch { scheduleCrossfade() }
      return
    }
    // The whole transition rendered ahead, on the exact samples the mix plays: both songs decoded by
    // the mix's own decoder from the streams the player plays, their beats found and lined up on
    // those samples (the next song at its own tempo from its first sample, the outgoing one brought
    // to it), handed over at their own tempos when they cannot be
    // made to lock. The look-ahead analysis (of whatever encode) only planned where and how long.
    // During the blend the audio thread only copies the render.
    plan = inReach(plan)
    val t = plan.transition
    val mixRate = echo.music.iad1tya.playback.mix.MixAudioSink.MIX_RATE
    val budget = plan.triggerTimeMs - player.currentPosition - MIX_ARM_MARGIN_MS - 1_000
    // One render per transition: a re-plan that keeps the same mix point picks up the render
    // already running (or done) instead of starting a second one beside it (two at once took 48 s
    // and both missed the blend); a different mix point cancels the old one. A render already armed
    // is kept too, until the song is over: a seek takes the mix out of the player, and the same
    // transition was rendered from scratch after every one.
    val renderKey = renderKeyOf(plan)
    val previous = blendRender
    val reused = previous != null && previous.key == renderKey && !previous.job.isCancelled
    val made = reused && previous!!.job.isCompleted
    if (!made && budget < MIX_ALIGN_MIN_LEAD_MS) {
      automixLog("mix: the blend is ${plan.triggerTimeMs - player.currentPosition} ms away, too late to render it: plain transition this time")
      mixSkippedPair = plan.currentId to plan.nextId
      scope.launch { scheduleCrossfade() }
      return
    }
    val outCache =
      if (downloadCache.getCachedSpans(plan.currentId).isNotEmpty()) downloadCache else playerCache
    val songEndMs = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
    if (!reused) previous?.job?.cancel()
    val renderStartedAt = if (reused) previous!!.startedAt else android.os.SystemClock.elapsedRealtime()
    if (reused) automixLog("mix: the render of this transition is already ${if (made) "made, used again" else "under way, picked up"}")
    val rendering =
      if (reused) previous!!.job else scope.async(renderDispatcher) {
        runCatching {
            val cancelled = { !isActive || !automixEnabled }
            val outFrom = (t.triggerMs - echo.music.iad1tya.playback.mix.BlendRenderer.preMs(t)).coerceAtLeast(0)
            val incFrom = (t.incomingStartMs - echo.music.iad1tya.playback.mix.BlendRenderer.incLeadMs(t)).coerceAtLeast(0)
            // A decode that fails (its bytes not cached yet, a stream URL that expired) is tried
            // again after fetching the song's start once more, rather than losing the transition.
            val late = HashMap<String, Int>()
            suspend fun decode(cache: androidx.media3.datasource.cache.Cache, id: String, fromMs: Long, lenMs: Long): FloatArray? {
              for (attempt in 0 until MIX_DECODE_TRIES) {
                // Fetched again and still not to be opened: the player, loading the same song, keeps
                // the cache from storing what is fetched beside it (three downloads of one song, and
                // no blend). Read through to the stream then.
                val stream = if (attempt > 0 && cache === playerCache) mixStream(id) else null
                if (stream != null) automixLog("mix: reading $id from its stream, ${playerCache.getCachedBytes(id, 0, C.LENGTH_UNSET.toLong()) / 1024} KB of it cached")
                echo.music.iad1tya.playback.mix.IncomingDecoder.stereo(
                  { echo.music.iad1tya.playback.audio.CacheMediaDataSource(cache, id, stream?.invoke()) }, fromMs, lenMs, mixRate, cancelled, onLate = { late[id] = it },
                )?.let { pcm ->
                  // Noise or silence where the song plays (a file read in the wrong sample format)
                  // must not become the blend: it played the next song as silence for seconds.
                  val problem = decodeProblem(pcm)
                  if (problem == null) return pcm
                  automixLog("mix: the decode of $id for the render is $problem, not used")
                  return null
                }
                if (!isActive) return null
                automixLog("mix: decoding $id for the render failed (try ${attempt + 1}), fetching it again")
                // The outgoing song too: just handed over to, the player has buffered only its start,
                // and its blend is near its end ("the outgoing song could not be decoded").
                withTimeoutOrNull(MIX_PREPARE_TIMEOUT_MS) {
                  prepareNextForMix(id, if (id == plan.nextId) MIX_PREFETCH_BYTES else MIX_OUTGOING_FETCH_BYTES)
                }
                delay(1_500)
              }
              return null
            }
            val outPcm = decode(outCache, plan.currentId, outFrom, echo.music.iad1tya.playback.mix.BlendRenderer.outLengthMs(t))
            val incPcm = outPcm?.let { decode(nextCache, plan.nextId, incFrom, echo.music.iad1tya.playback.mix.BlendRenderer.incLengthMs(t)) }
            if (outPcm == null || incPcm == null) {
              automixLog("mix: ${if (outPcm == null) "the outgoing" else "the next"} song could not be decoded for the render")
              null
            } else {
              // Both songs at the level the mix sink plays them at, before and after the blend.
              val outLevel = mixLevel(plan.currentId)
              val nextLevel = mixLevel(plan.nextId)
              automixLog(
                "mix: levels %.1f dB, next %.1f dB (normalization)"
                  .format(20 * kotlin.math.log10(outLevel), 20 * kotlin.math.log10(nextLevel)),
              )
              if (!automixEnabled) return@async null
              ensureBeatModelsLoaded()?.join()
              if (!automixEnabled || !isActive) return@async null
              echo.music.iad1tya.playback.mix.BlendRenderer.render(
                echo.music.iad1tya.playback.mix.BlendSources(outPcm, outFrom * mixRate / 1000, incPcm, incFrom * mixRate / 1000, mixRate, nextLevel / outLevel, outLevel, late[plan.currentId] ?: 0, late[plan.nextId] ?: 0),
                t, echo.music.iad1tya.playback.audio.BeatAnalyzer.tracker, songEndMs,
                log = { automixLog("mix: $it") },
                shouldCancel = cancelled,
              )
            }
          }
          .onFailure { automixLog("mix: the render failed (${it.javaClass.simpleName}: ${it.message})") }
          .getOrNull()
      }.also { job ->
        job.invokeOnCompletion {
          if (!automixEnabled && mixStartPending == null) releaseBeatModels()
        }
        blendRender = BlendRenderJob(renderKey, job, renderStartedAt, plan)
      }
    val blend = if (made) rendering.await() else withTimeoutOrNull(budget) { rendering.await() }
    val late = !rendering.isCompleted
    if (late) {
      rendering.cancel()
      blendRender = null
    }
    val renderMs = android.os.SystemClock.elapsedRealtime() - renderStartedAt
    if (late) mixRenderMs = renderMs * 4 / 3 else if (!reused && blend != null) mixRenderMs = renderMs
    if (blend == null) {
      // A failed render is not kept for a re-plan to pick up: the next try renders again.
      if (blendRender?.key == renderKey) blendRender = null
      if (late && mixLaterPair != plan.currentId to plan.nextId) {
        mixLaterPair = plan.currentId to plan.nextId
        automixLog("mix: not rendered in time (${renderMs} ms), planned again further on")
        scope.launch { scheduleCrossfade() }
        return
      }
      automixLog("mix: the transition could not be rendered (${renderMs} ms): plain transition this time")
      mixSkippedPair = plan.currentId to plan.nextId
      scope.launch { scheduleCrossfade() }
      return
    }
    if (!made) automixLog("mix: rendered in ${renderMs} ms: ${blend.report}")
    // The player stays at 1x: the render is played one frame per frame it hands over.
    val playerSpeed = player.playbackParameters.speed
    if (kotlin.math.abs(playerSpeed - 1f) > 0.001f) {
      automixLog("mix: the player is at ${playerSpeed}x, plain transition this time")
      mixSkippedPair = plan.currentId to plan.nextId
      scope.launch { scheduleCrossfade() }
      return
    }
    // Last check: the song may have been seeked while the transition was rendered; the player must
    // still be before the blend to be joined to the render.
    // What announces the switch on the outgoing song (out of time) starts before the blend point: the
    // player is joined to the song as it is, before that.
    val announcedMs = if (blend.synced) 0L else (blend.triggerIndex - blend.rawFrames) * 1000L / blend.rate
    if (player.currentMediaItem?.mediaId != outgoingId || plan.triggerTimeMs - announcedMs - player.currentPosition < MIX_ARM_MARGIN_MS) {
      automixLog(
        "mix: not armed, the blend point is ${plan.triggerTimeMs - player.currentPosition} ms away " +
          "(pos ${player.currentPosition}, mix at ${plan.triggerTimeMs})",
      )
      // Planned once again from where the listener is now; too late for that one as well: its fade,
      // not another render that comes too late again.
      if (isAutomixPlanCurrent(plan)) {
        if (mixLaterPair != plan.currentId to plan.nextId) mixLaterPair = plan.currentId to plan.nextId
        else mixSkippedPair = plan.currentId to plan.nextId
      }
      scope.launch { scheduleCrossfade() }
      return
    }
    mixDecoder?.stop()
    mixDecoder = null
    sink.clearJoin()
    val hold = NormalizationHold(plan.currentId, plan.nextId)
    normalizationHold = hold
    var handedOver = false
    if (!automixEnabled || !coroutineContext.isActive) return
    synchronized(engine) {
      mixBlendArmed = true
      engine.armRendered(plan.currentId, plan.nextId, t, blend)
      engine.setLevels(1f, 1f)
      sink.setNextGain(blend.nextLevel)
      sink.markOutgoingStream()
    }
    activeAutomixPlan = plan
    isAutomixing.value = plan.isBeatMatch && blend.synced
    automixDebugInfo.value =
      automixDebugInfo.value?.copy(status = if (blend.synced) "mix rendered, beats checked" else "mix rendered (no common beat)")
    automixLog("mix armed: ${plan.transition.reason}, at ${plan.triggerTimeMs} ms for ${plan.overlapMs} ms, next from ${plan.incomingStartMs} ms")
    // Rendered well ahead now: the look-ahead goes on until the blend is near.
    if (plan.triggerTimeMs - player.currentPosition > MIX_QUIET_LEAD_MS) {
      analysisQueue.suspended = false
    }
    val nextMeta = runCatching { player.getMediaItemAt(nextIndex).mediaMetadata }.getOrNull()
    mixStatus.value =
      MixStatus(
        outgoingId = outgoingId.orEmpty(),
        nextTitle = nextMeta?.title?.toString(),
        nextArtist = nextMeta?.artist?.toString(),
        nextArtworkUri = nextMeta?.artworkUri?.toString(),
        triggerMs = plan.triggerTimeMs,
        overlapMs = plan.overlapMs,
        bpm = automixDebugInfo.value?.outBpm,
      )
    // The blend's progress for the screen, a few times a second (not at the engine's pace).
    fun publishBlend() {
      val (state, progress) = synchronized(engine) { engine.state to engine.blendProgress }
      val blending =
        state != echo.music.iad1tya.playback.mix.MixEngine.State.WAITING &&
          state != echo.music.iad1tya.playback.mix.MixEngine.State.IDLE
      val current = mixStatus.value ?: return
      val p = progress.toFloat().coerceIn(0f, 1f)
      if (current.blending != blending || kotlin.math.abs(current.progress - p) >= 0.02f) {
        mixStatus.value = current.copy(blending = blending, progress = if (blending) p else 0f)
      }
    }
    var shown = false
    try {
      // The engine mixes on its own; a few bars in, the player moves to the next song.
      while (true) {
        val state = synchronized(engine) { engine.state }
        if (state == echo.music.iad1tya.playback.mix.MixEngine.State.IDLE) {
          automixLog("mix: cancelled (${engine.note})")
          return
        }
        // The engine laid both songs over and is done without a hand-over (its own decode of the
        // outgoing song could not be matched): nothing would ever move the player. Leaving the wait
        // is what clears the shown song and lets the next transition be scheduled.
        if (state == echo.music.iad1tya.playback.mix.MixEngine.State.DONE) {
          automixLog("mix: the engine finished without a hand-over (${engine.note})")
          return
        }
        if (state == echo.music.iad1tya.playback.mix.MixEngine.State.BLENDING) {
          automixDebugInfo.value = automixDebugInfo.value?.copy(status = "mixing (one clock)")
        }
        // Another song was put next while the blend waits: it would play the one planned and then
        // move the player to the other.
        if (
          state == echo.music.iad1tya.playback.mix.MixEngine.State.WAITING &&
            player.currentMediaItem?.mediaId == outgoingId &&
            (!isAutomixPlanCurrent(plan) || sleepTimer.pauseWhenSongEnd)
        ) {
          automixLog("mix: the next song changed (or the sleep timer ends with this one), planning again")
          synchronized(engine) { engine.reset() }
          return
        }
        if (!analysisQueue.suspended && plan.triggerTimeMs - player.currentPosition <= MIX_QUIET_LEAD_MS) {
          analysisQueue.suspended = true
        }
        // Halfway through the blend the screen shows the next song (the player moves later).
        if (!shown && synchronized(engine) { engine.blendProgress } >= MIX_SHOW_NEXT_AT) {
          shown = true
          plannedIndex(plan)?.let { showMixedNext(it, sink) }
        }
        publishBlend()
        if (synchronized(engine) { engine.handoverDue }) break
        // A blend planned to go on after the outgoing song's end: the player is moved before the
        // song runs out (its last second is already written ahead), the render playing on.
        if (
          plan.transition.pastEnd &&
            player.duration > 0 &&
            player.currentPosition > player.duration - MIX_PAST_END_MOVE_MS &&
            player.currentMediaItem?.mediaId == outgoingId &&
            synchronized(engine) { engine.renderPlaying }
        ) {
          automixLog("mix: the song ends under the blend, the player is moved now")
          break
        }
        // Safety only, when the outgoing song is about to end: the engine asks for the hand-over a
        // few seconds after the blend (it eases the next song to its own tempo first), and moving the
        // player before that is heard as a lag at the end of the blend. But if the song ends first,
        // the player jumps to the next one from its start, so here it is moved.
        if (
          state != echo.music.iad1tya.playback.mix.MixEngine.State.WAITING &&
            player.duration > 0 &&
            player.currentPosition > player.duration - 1_500
        ) {
          automixLog("mix: the song is about to end, the player is moved now (${engine.note})")
          break
        }
        if (player.currentMediaItem?.mediaId != outgoingId) {
          automixLog("mix: the song changed before the handover (${engine.note})")
          return
        }
        delay(10)
      }
      val frame = synchronized(engine) { engine.handoverFrame ?: engine.incomingPositionFrame } ?: return
      // Where the song being heard is now: the queue may have changed during the blend.
      val handoverIndex = plannedIndex(plan)
      if (handoverIndex == null) {
        automixLog("mix: the next song is no longer in the queue, the mix is dropped")
        synchronized(engine) { engine.reset() }
        return
      }
      // How far ahead the player must land is measured at every hand-over (its seek, the new
      // stream's resolution and its decoder): a fixed lead was a guess, and when the phone took
      // longer the blend ran out of audio right as the real track took over.
      val leadMs = sink.handoverLeadMs
      val targetMs =
        (frame * 1000 / echo.music.iad1tya.playback.mix.MixAudioSink.MIX_RATE) + leadMs
      automixLog("mix: the player moves to the next song at $targetMs ms (engine frame $frame, lead $leadMs ms)")
      sink.expectHandover()
      handedOver = true
      // The player tells its listeners of the seek before it returns.
      mixHandingOver = true
      try {
        player.seekTo(handoverIndex, targetMs)
      } finally {
        mixHandingOver = false
      }
      // The rest of the blend runs in the output; wait for it, for the log and the tempo.
      val until = android.os.SystemClock.elapsedRealtime() + plan.overlapMs + 10_000
      while (android.os.SystemClock.elapsedRealtime() < until) {
        if (sink.joinHeard()) releaseNormalizationHold(hold)
        publishBlend()
        val state = synchronized(engine) { engine.state }
        if (state == echo.music.iad1tya.playback.mix.MixEngine.State.DONE) {
          // What was heard, not what was planned: how long both songs actually sounded together.
          val heardMs = engine.bothAudibleMs
          // A render is played whole, however briefly it lets the two sound together: a stunt, a loop
          // bridge or a next song kept to its pickup do so on purpose, and read "fallback". What does
          // fail is the join, when the player's audio is not found in the render.
          val stunt = blend.played.let { if (it != null) it.crossmix else plan.transition.crossmix }
          val matched = "did not match the render" !in engine.note
          // Planned on one beat, and played on two: the club blend that was not one.
          val locked = blend.synced || blend.bridged || plan.transition.style != AutomixPlanner.Style.BEAT_MATCH
          val whole = matched && locked
          val lengthMs = blend.played?.overlapMs ?: plan.overlapMs
          reportVerdict(
            (if (!matched) "FALLBACK weak join: " else if (!locked) "FALLBACK beats not locked: " else if (blend.bridged) "LOOP BRIDGE ok: " else if (stunt != null) "STUNT ${stunt.label} ok: " else if (blend.synced) "BEAT MATCH ok (one clock): " else "SMOOTH mix (one clock): ") +
              "both songs heard together %.1f s of a %.1f s blend; ${engine.note}".format(heardMs / 1000.0, lengthMs / 1000.0),
            when {
              !whole -> AutomixDebugInfo.VERDICT_FALLBACK
              blend.synced -> AutomixDebugInfo.VERDICT_BEAT_MATCH
              else -> AutomixDebugInfo.VERDICT_SMOOTH
            },
          )
          return
        }
        if (state == echo.music.iad1tya.playback.mix.MixEngine.State.IDLE) break
        delay(50)
      }
      reportVerdict("FALLBACK the player did not take over in time: ${engine.note}", AutomixDebugInfo.VERDICT_FALLBACK)
    } finally {
      // The shown song goes before anything else can throw: a leftover show keeps the screen and
      // the car on a song that is not the one playing.
      clearMixedNext()
      mixStatus.value = null
      activeAutomixPlan = null
      isAutomixing.value = false
      if (!handedOver) {
        // Cancelled before the hand-over (a seek, a skip): there is no join to wait for.
        releaseNormalizationHold(hold)
      } else if (normalizationHold === hold) {
        // The engine is done when the player's audio is written, a second before it is heard.
        scope.launch {
          val until = android.os.SystemClock.elapsedRealtime() + 3_000
          while (
            normalizationHold === hold &&
              !sink.joinHeard() &&
              android.os.SystemClock.elapsedRealtime() < until
          ) delay(10)
          releaseNormalizationHold(hold)
        }
      }
      // How far apart the beats really were in the blend just mixed: the one measure of the result.
      val check = runCatching { synchronized(engine) { engine.takeBlendCheck() } }.getOrNull()
      if (check != null) {
        val checked = plan
        scope.launch(Dispatchers.Default) { logBlendCheck(checked, check) }
      }
      // Plan the next transition once this one is over (scheduling waits while a mix runs).
      val self = mixJob
      scope.launch {
        self?.join()
        scheduleCrossfade()
      }
    }
    } finally {
      mixBlendArmed = false
      mixWaitingUnanalyzed = false
      // Whatever happened (an early return, an abort), the analysis starts again.
      analysisQueue.suspended = false
      // The song is over (mixed, skipped): its render is of no more use, and it is tens of megabytes.
      if (blendRender?.job?.isCompleted == true && player.currentMediaItem?.mediaId != outgoingId) blendRender = null
    }
  }

  private suspend fun renderKeyOf(plan: AutomixPlan): String =
    "${plan.currentId}>${plan.nextId}@${plan.transition}/" +
      "%.3f/%.3f".format(java.util.Locale.US, mixLevel(plan.currentId), mixLevel(plan.nextId))

  /** How long the last render took, and a margin: a blend nearer than that cannot be ready. */
  private var mixRenderMs = 20_000L
  private val mixLeadMs: Long
    get() = (mixRenderMs * 5 / 4).coerceIn(12_000L, 75_000L)

  /** The pair whose render came too late once: planned further on, and the next time only faded. */
  private var mixLaterPair: Pair<String, String>? = null

  /**
   * How far ahead a blend is rendered. While the songs to come are still being analyzed, only as
   * early as it must: a better next song may turn up, and the render stops the analysis meanwhile.
   */
  private fun mixDecodeLeadMs(): Long {
    val p = analysisQueue.progress.value
    val choosing = automixPickBestNext && p.ready < minOf(p.total, BEST_NEXT_CHOICES)
    return if (choosing) MIX_DECODE_LEAD_CHOOSING_MS else MIX_DECODE_LEAD_MS
  }

  /**
   * [plan], or one starting further on when it can no longer be rendered in time (a seek to just
   * before it): the last seconds of a song have another place to leave it, and the plain fade played
   * instead was the poorest change there is.
   */
  private suspend fun inReach(plan: AutomixPlan): AutomixPlan {
    fun room(p: AutomixPlan) = p.triggerTimeMs - player.currentPosition - MIX_ARM_MARGIN_MS - 1_000
    val made = blendRender?.takeIf { !it.job.isCancelled }
    val madeLeft = if (made == null) 0L else if (made.job.isCompleted) 0L else mixLeadMs - (android.os.SystemClock.elapsedRealtime() - made.startedAt)
    if (room(plan) >= (if (made?.key == renderKeyOf(plan)) madeLeft else mixLeadMs)) return plan
    // One made for these two songs a moment ago, or being made, and still to come.
    made?.plan?.takeIf { it.currentId == plan.currentId && it.nextId == plan.nextId && room(it) >= madeLeft && made.key == renderKeyOf(it) }?.let { return it }
    val later = computeAutomixPlan(player.duration, player.currentPosition + mixLeadMs + MIX_ARM_MARGIN_MS + 1_000).plan
    if (later == null || later.currentId != plan.currentId || later.nextId != plan.nextId || room(later) < mixLeadMs - 1_000) return plan
    automixLog("mix: the blend at ${plan.triggerTimeMs} ms is too near to render, one further on: ${later.transition.reason}")
    return later
  }

  /** The queue position of the song [plan] mixes into, the nearest to come; null when it is gone. */
  private fun plannedIndex(plan: AutomixPlan): Int? {
    // Repeat one mixes a song into itself; turned on during a mix into another, that one still comes.
    if (cachedRepeatMode == REPEAT_MODE_ONE && player.currentMediaItem?.mediaId == plan.nextId) {
      return player.currentMediaItemIndex
    }
    val next = player.nextMediaItemIndex
    if (next != C.INDEX_UNSET && player.getMediaItemAt(next).mediaId == plan.nextId) return next
    return upcomingIndices(BEST_NEXT_SCAN).firstOrNull { player.getMediaItemAt(it).mediaId == plan.nextId }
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
    // A mix running on the engine is not interrupted: it schedules the next one when done.
    if (mixJob?.isActive == true) return
    crossfadeTriggerJob?.cancel()
    crossfadeTriggerJob = null
    releasePrebuffered()
    if (pauseAtEndOwner != null && pauseAtEndOwner === currentQueue) return
    if (
      !(crossfadeEnabled || automixEnabled) ||
        player.duration == C.TIME_UNSET ||
        player.duration <= crossfadeDuration
    )
      return
    // Fading would cut speech, and the swap would skip an episode's resume and speed.
    if (isCurrentEpisode || isNextItemEpisode()) return
    if (!automixEnabled && crossfadeGapless && isNextItemGapless()) return
    if (!player.hasNextMediaItem() && player.repeatMode != REPEAT_MODE_ONE) return

    val baseTriggerTime = player.duration - crossfadeDuration.toLong()
    if (baseTriggerTime - player.currentPosition <= 0) return

    val targetMediaId = player.currentMediaItem?.mediaId
    val trackDuration = player.duration

    crossfadeTriggerJob = scope.launch {
      if (!automixEnabled) automixDebugInfo.value = null
      // Choosing the next song changes the pair: before any planning.
      if (automixEnabled && pickBestNextSong()) {
        scheduleCrossfade()
        return@launch
      }
      // Plan first: it enqueues analysis for current+next, which must not wait
      // behind slower far-queue lookahead fetches.
      val planResult =
        if (automixEnabled) {
          computeAutomixPlan(trackDuration)
        } else {
          AutomixPlanResult(plan = null, pairAnalyzed = false)
        }
      if (automixEnabled) analyzeUpcomingTracks()
      // A mix source: the transition runs on the one-clock engine, inside this player's output.
      val mixSink = playerMixSinks[player]
      // With the sleep timer stopping at the end of this song there is no next one to mix into.
      if (automixEnabled && sleepTimer.pauseWhenSongEnd) return@launch
      val mixPlan = planResult.plan
      // The mix could not run this time: a long fade at its point instead of the quick crossfade at
      // the very end (on a techno record that came a few beats from the end and sounded awful).
      var fallbackFade: Pair<Long, Long>? = null
      if (mixPlan != null && automixEnabled && mixSink != null) {
        if (mixSkippedPair == mixPlan.currentId to mixPlan.nextId) {
          fallbackFade = fallbackFadeFor(mixPlan.switchTimeMs - MIX_FALLBACK_FADE_MS / 2, trackDuration)
          // A plain crossfade is coming: say why, or the log looks like the mix ignored the pair.
          if (mixSkipReported != mixSkippedPair) {
            mixSkipReported = mixSkippedPair
            automixLog("mix: ${mixPlan.currentId} is not mixed this time (reloaded, or the next song was not ready)")
          }
          // Nor may the screen advertise a mix that will not run.
          automixDebugInfo.value =
            automixDebugInfo.value?.copy(
              status = "not mixed this time (the song was reloaded from YouTube, or the next one was not ready)",
              triggerTimeMs = null,
              incomingStartMs = null,
              tempoRatio = null,
            )
        } else if (mixSink.isMixFormat) {
          mixJob = scope.launch { runMix(mixPlan, mixSink, targetMediaId, planResult.pairAnalyzed) }
          return@launch
        } else {
          automixLog("mix: this song started before the mix was on, plain crossfade this time")
          fallbackFade = fallbackFadeFor(mixPlan.switchTimeMs - MIX_FALLBACK_FADE_MS / 2, trackDuration)
        }
      } else if (mixPlan == null && automixEnabled && !crossfadeEnabled) {
        // No plan, e.g. this song is not analyzed yet: with the crossfade off nothing was played
        // and the songs changed with a cut. Its analysis landing later schedules the mix again.
        fallbackFade = fallbackFadeFor(trackDuration, trackDuration, MIX_UNPLANNED_FADE_MS)
      }
      if (!crossfadeEnabled && fallbackFade == null) return@launch
      fallbackFade?.let { (at, fade) -> automixLog("mix: a ${fade / 1000} s fade instead, at $at ms") }
      // Two players: a plain fade (the beat mix runs on the engine, above).
      val triggerTime = fallbackFade?.first ?: baseTriggerTime
      if (triggerTime - player.currentPosition <= 0) return@launch
      // Poll playback position instead of a wall-clock delay: position freezes on
      // pause, so the trigger can't misfire while paused and get lost.
      var prebufferStarted = false
      while (isActive) {
        if (player.currentMediaItem?.mediaId != targetMediaId) return@launch
        val remaining = triggerTime - player.currentPosition
        if (remaining <= 0) break
        if (!prebufferStarted && remaining <= preArmManager.currentLeadTimeMs) {
          prebufferStarted = true
          prebufferSecondaryPlayer(null)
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
          // The fade standing in for a mix plays with the crossfade off too (its default).
          (crossfadeEnabled || fallbackFade != null) &&
          player.isPlaying &&
          player.currentMediaItem?.mediaId == targetMediaId &&
          !sleepTimer.pauseWhenSongEnd
      ) {
        crossfadeFadeOverrideMs = fallbackFade?.second
        startCrossfade(null)
      }
    }
  }

  /** The length of the next two-player fade when it is not the user's crossfade (a mix fallback). */
  private var crossfadeFadeOverrideMs: Long? = null

  /**
   * Where and how long a mix that could not run fades instead: at its planned point, over up to
   * [maxFadeMs], ending a second before the song does; later when the point has passed.
   */
  private fun fallbackFadeFor(
    mixAtMs: Long,
    durationMs: Long,
    maxFadeMs: Long = MIX_FALLBACK_FADE_MS,
  ): Pair<Long, Long>? {
    if (durationMs <= 0) return null
    val pos = player.currentPosition
    val fade = minOf(maxFadeMs, durationMs - 1_000 - pos - 1_000)
    if (fade < 4_000) return null
    val latest = durationMs - 1_000 - fade
    val at = if (mixAtMs in (pos + 1_000)..latest) mixAtMs else latest
    return if (at < pos + 1_000) null else at to fade
  }

  /**
   * Plans the transition from the beat analysis of the outgoing and incoming tracks (see
   * [AutomixPlanner]): a beat-matched blend when both have a clear beat at close tempos, else a
   * smooth crossfade placed at musical points. Returns no plan (plain crossfade) only while the
   * outgoing track has no analysis yet; kicks off the analysis in that case. [fromMs]: the blend
   * starts after it (now, or once a render can be ready).
   */
  private suspend fun computeAutomixPlan(trackDuration: Long, fromMs: Long = player.currentPosition): AutomixPlanResult {
    val pair = currentAutomixPair() ?: return AutomixPlanResult(plan = null, pairAnalyzed = false)
    val currentId = pair.currentId
    val nextId = pair.nextId

    val (outBeat, inBeat) =
      withContext(Dispatchers.IO) { database.beatInfo(currentId) to database.beatInfo(nextId) }
    // One whose tempo is still to be read is planned on as it is, and again when it has been.
    val measured = listOf(outBeat, inBeat).all { it != null && it.analysisVersion != BeatAnalyzer.KEPT_VERSION }
    if (!measured) analyzePairNow(pair)
    val partialDebug =
      AutomixDebugInfo(
        status = "",
        lastVerdict = lastTransitionVerdict?.first,
        lastVerdictLevel = lastTransitionVerdict?.second ?: AutomixDebugInfo.VERDICT_SMOOTH,
        outBpm = outBeat?.bpm,
        outConfidence = outBeat?.confidence,
        outMixOutMs = outBeat?.mixOutPointMs,
        inBpm = inBeat?.bpm,
        inConfidence = inBeat?.confidence,
        inMixInMs = inBeat?.mixInPointMs,
      )
    if (
      outBeat != null &&
        outBeat.bpm > 0f &&
        outBeat.tailAnchorMs == null &&
        outBeat.lastSoundMs == null &&
        !currentId.isLocalMediaId() &&
        !streamIsLossless(currentId) &&
        tailRetried.add(currentId)
    ) {
      // Analyzed ahead (a lookahead fetch can fall short): now that it plays, measure its end.
      automixLog("plan $currentId: its end was never measured, analyzing it again")
      partiallyAnalyzed.remove(currentId)
      maybeAnalyzeBeat(currentId, BeatAnalysisPriority.IMMEDIATE, force = true)
    }
    if (outBeat == null) {
      automixDebugInfo.value = partialDebug.copy(status = "fallback: analysis pending (current)")
      automixLog("plan $currentId -> $nextId: plain crossfade, current song not analyzed yet")
      return AutomixPlanResult(plan = null, pairAnalyzed = false)
    }

    // A lossless file plays a different encode than the one analyzed (YouTube's): measure its
    // start and end from what the cache already holds before trusting the beat positions.
    var replanAtMs: Long? = null
    // The stream can end before the length the player reports (its container's estimate): the blend
    // must fit in the shorter of the two, or the song ends inside the blend and the player jumps to
    // the next one from its start — the next song "restarted" that way.
    val analysedMs = outBeat.analyzedDurationMs?.takeIf { it > 0 }
    val safeDuration =
      listOfNotNull(trackDuration.takeIf { it > 0 }, analysedMs).minOrNull() ?: trackDuration
    val outTrack = automixTrack(outBeat, safeDuration, currentId, tail = true)
    if (outTrack.durationMs > 0 && trackDuration > 0 && kotlin.math.abs(outTrack.durationMs - trackDuration) > 3_000) {
      automixLog("plan $currentId: analysis says ${outTrack.durationMs} ms long, player $trackDuration ms")
    }
    if (!outTrack.gridTrusted && streamIsLossless(currentId)) {
      // The tail is usually cached a little later: plan again before the blend.
      replanAtMs = (trackDuration - 45_000).coerceAtLeast(player.currentPosition + 5_000)
    }
    val inTrack =
      inBeat?.let { entity ->
        val nextIndex = player.nextMediaItemIndex
        val metadataDuration =
          if (nextIndex == C.INDEX_UNSET) null
          else player.getMediaItemAt(nextIndex).metadata?.duration?.takeIf { it > 0 }?.times(1000L)
        val duration = entity.analyzedDurationMs?.takeIf { it > 0 } ?: metadataDuration ?: 0L
        automixTrack(entity, duration, nextId, tail = false)
      }

    // The engine moves the player only once it has eased the next song back to its own tempo and
    // faded the outgoing floor (up to [AutomixPlanner.TAIL_FILL_MS]): the blend must end that long
    // before the stream does, or the song ends under the blend, the player jumps to the next one
    // from its start and the mixer gives up ("mix dropped", the next song "restarting").
    val outBeatMs = if (outBeat.bpm > 0f) 60_000.0 / outBeat.bpm else 500.0
    val handoverRoom =
      maxOf(MIX_TAIL_ROOM_MS, (maxOf(MIX_EASE_BEATS * outBeatMs, AutomixPlanner.TAIL_FILL_MS.toDouble()) + 1_500).toLong())
    // Smart Crossmix: "Auto" is this planner's own choice; any other style is the listener's, over
    // the length preset, placed and beat-aligned by the same planner and rendered by the engine.
    val flavour = crossmixFlavour()
    AutomixPlanner.specialEffects = dataStore.get(echo.music.iad1tya.constants.AutomixSpecialEffectsKey, false)
    val transition =
      if (flavour == AutomixPlanner.Flavour.NONE) {
        AutomixPlanner.plan(
          out = outTrack,
          incoming = inTrack,
          positionMs = fromMs,
          fadeMs = crossfadeDuration.toLong(),
          beatSync = AUTOMIX_BEAT_SYNC,
          // Room for the engine's hand-over: it eases the next song back to its tempo after the blend.
          tailRoomMs = handoverRoom,
          // The length preset applies to the automatic mix too (a target: the longest that fits).
          length = AutomixPlanner.lengthOf(dataStore.get(CrossmixLengthKey, CrossmixLength.MEDIUM.name)),
        )
      } else {
        AutomixPlanner.planStyled(
          out = outTrack,
          incoming = inTrack,
          positionMs = fromMs,
          fadeMs = crossfadeDuration.toLong(),
          flavour = flavour,
          lengthBeats = AutomixPlanner.beatsForLength(dataStore.get(CrossmixLengthKey, CrossmixLength.MEDIUM.name)),
          beatSync = AUTOMIX_BEAT_SYNC,
          tailRoomMs = handoverRoom,
        )
      }
    if (transition == null) {
      automixDebugInfo.value = partialDebug.copy(status = "fallback: trigger out of range")
      automixLog("plan $currentId -> $nextId: plain crossfade, too late to plan (pos ${player.currentPosition})")
      return AutomixPlanResult(plan = null, pairAnalyzed = measured)
    }
    val incomingAssumedYouTube =
      inBeat != null && !nextId.isLocalMediaId() && !streamIsLossless(nextId)
    val plan =
      AutomixPlan(currentId, nextId, transition, userPlaybackParameters(), incomingAssumedYouTube)
    fun describe(t: AutomixPlanner.Track?): String =
      t?.let {
        "%.2f bpm conf %.2f tailBar %s headBar %s mixIn %s mixOut %s end %s dur %d %s, %s".format(
          it.bpm,
          it.confidence,
          it.tailAnchorMs,
          it.headAnchorMs,
          it.mixInMs,
          it.mixOutMs,
          it.lastSoundMs,
          it.durationMs,
          if (it.gridTrusted) "grid ok" else "grid NOT measured on this stream",
          // The entry point the plan can use: a drop, else the end of the intro, else the first bar.
          (if (it.sections == null) "no sections" else "sections ${it.sections?.size ?: 0}") +
            (it.parts?.let { p -> ", parts " + p.joinToString(" ") { q -> "${q.startMs / 1000}-${q.endMs / 1000}:${q.repeat}" } } ?: ", no parts"),
        )
      } ?: "not analyzed"
    val planKey = "$currentId>$nextId:$transition:$incomingAssumedYouTube"
    if (planKey != lastLoggedPlan) {
    lastLoggedPlan = planKey
    automixLog(
      "plan $currentId -> $nextId: ${transition.reason} | mix at %d ms (pos %d) for %d ms, next from %d ms, speed x%.4f, bass swap at %.2f, filters %s | out: %s | in: %s%s"
        .format(
          plan.triggerTimeMs,
          player.currentPosition,
          plan.overlapMs,
          plan.incomingStartMs,
          transition.incomingSpeed,
          transition.bassSwapAt,
          transition.filters,
          describe(outTrack),
          describe(inTrack),
          if (incomingAssumedYouTube) " | next assumed YouTube" else "",
        )
    )
    }
    automixDebugInfo.value =
      partialDebug.copy(
        status = "plan ready: ${transition.reason}",
        triggerTimeMs = plan.triggerTimeMs,
        incomingStartMs = plan.incomingStartMs,
        tempoRatio = transition.incomingSpeed,
      )
    return AutomixPlanResult(plan = plan, pairAnalyzed = measured, replanAtMs = replanAtMs)
  }

  /**
   * "Pick the best next song": moves the song of the queue that mixes best with this one (same
   * tempo, compatible key) up to play next, when it mixes clearly better than the one queued. The
   * whole queue is looked at, not the few songs after this one: a radio of hundreds has its tempo
   * neighbours far down, and what the setting promises is the transition, not the order. Once per
   * song (and again as the analysis lands, see [reconsiderBestNext]); waits for the next song's
   * analysis until a minute and a half before the end. Returns true when it moved a song.
   */
  private suspend fun pickBestNextSong(): Boolean {
    if (!automixPickBestNext) return false
    val currentId = player.currentMediaItem?.mediaId ?: return false
    if (bestNextPickedFor == currentId) return false
    // Shuffle is no reason to skip it: the queue is already in random order, so choosing among it
    // the song that mixes best keeps the listening random and still mixes.
    if (player.repeatMode == REPEAT_MODE_ONE) {
      bestNextPickedFor = currentId
      automixLog("best next for $currentId: skipped, repeat one")
      return false
    }
    if (isCurrentEpisode || isNextItemEpisode()) return false
    val toCome = upcomingIndices(BEST_NEXT_CHOICES)
    if (toCome.size < 2) return false
    val ids = toCome.map { player.getMediaItemAt(it).mediaId }
    var heardToday = emptySet<String>()
    var heardLately = emptySet<String>()
    val (outBeat, candidates) =
      withContext(Dispatchers.IO) {
        val nowHere = java.time.LocalDateTime.now()
        heardToday = database.songsHeardSince(ids, nowHere.minusHours(24)).toSet()
        heardLately = database.songsHeardSince(ids, nowHere.minusDays(3)).toSet()
        val rows =
          database.beatInfos(ids).associateBy { it.songId }
        database.beatInfo(currentId) to ids.map { rows[it] }
      }
    // The queue may have changed meanwhile: what was scored is not what is there. Next time.
    // The positions are read again: a song removed before this one moves them, not the songs to come.
    val toComeNow = upcomingIndices(BEST_NEXT_CHOICES)
    if (
      player.currentMediaItem?.mediaId != currentId ||
        toComeNow.map { player.getMediaItemAt(it).mediaId } != ids
    ) {
      return false
    }
    val decideBy = player.duration.takeIf { it > 0 }?.minus(90_000) ?: 0L
    if (outBeat == null || candidates[0] == null) {
      if (player.currentPosition < decideBy) return false // analysis still coming
    }
    bestNextPickedFor = currentId
    if (outBeat == null) {
      automixLog("best next for $currentId: skipped, current song not analyzed")
      return false
    }
    val outTrack = trackFromEntity(outBeat, player.duration)
    val tracks = candidates.map { it?.let { e -> trackFromEntity(e, 0L) } }
    if (tracks.all { it == null }) {
      automixLog("best next for $currentId: skipped, none of the next ${ids.size} songs analyzed")
      return false
    }
    // Each candidate's transition is planned at the listener's own length, off the main thread:
    // up to [BEST_NEXT_CHOICES] of them. A song heard lately counts for less: only analyzed songs can
    // be moved up, so the ones of the last days came back before the rest of the queue.
    val length = AutomixPlanner.lengthOf(dataStore.get(CrossmixLengthKey, CrossmixLength.MEDIUM.name))
    val matches =
      try {
        withContext(Dispatchers.Default) { tracks.mapIndexed { i, t ->
          t?.let { AutomixPlanner.match(outTrack, it, length).afterHearing(ids[i] in heardToday, ids[i] in heardLately) }
        } }
      } catch (e: kotlinx.coroutines.CancellationException) {
        // Stopped before choosing: this song has not had its choice yet.
        if (bestNextPickedFor == currentId) bestNextPickedFor = null
        throw e
      }
    // The song or the queue may have changed while they were planned: the next call chooses again.
    val toComeAfter = upcomingIndices(BEST_NEXT_CHOICES)
    if (player.currentMediaItem?.mediaId != currentId || toComeAfter.map { player.getMediaItemAt(it).mediaId } != ids) {
      if (bestNextPickedFor == currentId) bestNextPickedFor = null
      return false
    }
    // Tier: 2 a beat-matched blend, 1 a sung song's hand-over, 0 neither.
    fun describe(i: Int) = "${ids[i]} " + "%.0f bpm t%d %.1f".format(tracks[i]!!.bpm, matches[i]!!.tier, matches[i]!!.score)
    val scores =
      ids.indices.filter { matches[it] != null }
        .sortedWith(compareByDescending<Int> { matches[it]!!.tier }.thenByDescending { matches[it]!!.score })
        .take(4).joinToString(", ") { describe(it) } + (matches[0]?.let { "; first in the queue " + describe(0) } ?: "; first in the queue not analyzed")
    val best = AutomixPlanner.pickBest(matches)
    if (best == null) {
      automixLog(
        "best next for $currentId (%.0f bpm) out of ${ids.size}: order kept [%s]".format(outTrack.bpm, scores),
      )
      return false
    }
    automixLog(
      "best next for $currentId (%.0f bpm): ${ids[best]} moved up to play next from #${best + 1} [%s]"
        .format(outTrack.bpm, scores),
    )
    playNext(toComeAfter[best])
    return true
  }

  /** The queue positions of the next songs, at most [most], in the order they will play. */
  private fun upcomingIndices(most: Int): List<Int> {
    val timeline = player.currentTimeline
    if (timeline.isEmpty || player.currentMediaItemIndex == C.INDEX_UNSET) return emptyList()
    val order = ArrayList<Int>()
    var index = player.currentMediaItemIndex
    while (order.size < most) {
      index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
      if (index == C.INDEX_UNSET) break
      order += index
    }
    return order
  }

  /** Makes the song at [index] the next one: with shuffle on that is a place in its order. */
  private fun playNext(index: Int) {
    val current = player.currentMediaItemIndex
    if (!player.shuffleModeEnabled) {
      player.moveMediaItem(index, if (index > current) current + 1 else current)
      return
    }
    val timeline = player.currentTimeline
    val order = ArrayList<Int>(timeline.windowCount)
    var i = timeline.getFirstWindowIndex(true)
    while (i != C.INDEX_UNSET && order.size < timeline.windowCount) {
      order += i
      i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
    }
    if (order.size != timeline.windowCount) return
    order.remove(index)
    order.add(order.indexOf(current) + 1, index)
    player.setShuffleOrder(
      androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(
        order.toIntArray(),
        System.currentTimeMillis(),
      ),
    )
  }

  /** Whether [mediaId] plays (or will play, its start prefetched) from an addon's lossless file. */
  private fun streamIsLossless(mediaId: String): Boolean =
    isPlayingFromAddon(mediaId) ||
      runCatching {
          // The key the song is actually read under: a mix's own key never holds a FLAC.
          playerCache.getContentMetadata(mediaId).get(CACHE_SOURCE_KEY, null as String?) ==
            CACHE_SOURCE_ADDON
        }
        .getOrDefault(false)

  /**
   * The planner's view of a track. For a lossless stream the beat positions come from measuring
   * that stream's cached start ([tail] false) or end ([tail] true); without that measurement only
   * the tempo is kept, and the mix points too when the two encodes have the same length.
   */
  private suspend fun automixTrack(
    entity: BeatInfoEntity,
    durationMs: Long,
    mediaId: String,
    tail: Boolean,
  ): AutomixPlanner.Track {
    val base = trackFromEntity(entity, durationMs)
    if (mediaId.isLocalMediaId() || !streamIsLossless(mediaId) || entity.bpm <= 0f) return base
    return measuredTrack(base, entity, durationMs, mediaId, tail)
  }

  private fun trackFromEntity(entity: BeatInfoEntity, durationMs: Long): AutomixPlanner.Track {
    fun Long?.valid(): Long? = this?.takeIf { it >= 0 }
    return AutomixPlanner.Track(
        bpm = entity.bpm,
        confidence = entity.confidence,
        firstBeatOffsetMs = entity.firstBeatOffsetMs,
        durationMs = durationMs.takeIf { it > 0 } ?: entity.analyzedDurationMs ?: 0L,
        downbeatOffsetMs = entity.downbeatOffsetMs,
        headAnchorMs = entity.headAnchorMs,
        tailAnchorMs = entity.tailAnchorMs,
        mixInMs = entity.mixInPointMs.valid(),
        mixOutMs = entity.mixOutPointMs.valid(),
        firstSoundMs = entity.firstSoundMs,
        lastSoundMs = entity.lastSoundMs,
        keyPitchClass = entity.keyPitchClass,
        keyIsMinor = entity.keyIsMinor,
        firstVocalMs = entity.firstVocalMs,
        lastVocalMs = entity.lastVocalMs,
        sections = echo.music.iad1tya.playback.audio.SongStructure.decode(entity.sections),
        parts = echo.music.iad1tya.playback.audio.SongStructure.decodeParts(entity.sections),
        drumsInMs = echo.music.iad1tya.playback.audio.SongStructure.decodeDrumsIn(entity.sections),
        tailVoices = echo.music.iad1tya.playback.audio.SongStructure.decodeVoices(entity.sections),
      )
  }

  private suspend fun measuredTrack(
    base: AutomixPlanner.Track,
    entity: BeatInfoEntity,
    durationMs: Long,
    mediaId: String,
    tail: Boolean,
  ): AutomixPlanner.Track {
    val probe = probeLosslessStream(mediaId, entity.bpm, tail, if (tail) durationMs else 0L)
    val anchor = if (tail) probe?.tailAnchorMs else probe?.headAnchorMs
    // A file whose header misstates its length (a stream without a sample count) would put the
    // end mid-song: such a probe is not believed.
    val lengthAgrees =
      !tail || durationMs <= 0 || probe == null || kotlin.math.abs(probe.durationMs - durationMs) <= 3_000
    if (!lengthAgrees) {
      automixLog("lossless $mediaId: file says ${probe?.durationMs} ms long, player $durationMs ms: not used")
    }
    if (probe != null && anchor != null && lengthAgrees) {
      automixLog("lossless $mediaId: ${if (tail) "end" else "start"} measured from cache, bar at $anchor ms; ${probe.phaseNote}")
      return if (tail) {
        base.copy(
          tailAnchorMs = anchor,
          downbeatOffsetMs = null,
          mixOutMs = probe.mixOutPointMs,
          lastSoundMs = probe.lastSoundMs,
          durationMs = durationMs.takeIf { it > 0 } ?: probe.durationMs,
        )
      } else {
        base.copy(
          headAnchorMs = anchor,
          downbeatOffsetMs = null,
          mixInMs = probe.mixInPointMs,
          firstSoundMs = probe.firstSoundMs,
        )
      }
    }
    automixLog("lossless $mediaId: ${if (tail) "end" else "start"} not measurable from cache yet, beat sync off")
    val analyzed = entity.analyzedDurationMs
    val sameEdit = analyzed != null && durationMs > 0 && kotlin.math.abs(analyzed - durationMs) <= 1_500
    return if (sameEdit) {
      base.copy(gridTrusted = false)
    } else {
      base.copy(
        gridTrusted = false,
        mixInMs = null,
        mixOutMs = null,
        firstSoundMs = null,
        lastSoundMs = null,
      )
    }
  }

  /**
   * Measures the start or end of a lossless stream from the cache alone, never the network. A
   * failure is tried again after a while, as more of the file gets cached.
   */
  private suspend fun probeLosslessStream(
    mediaId: String,
    bpm: Float,
    tail: Boolean,
    durationHintMs: Long = 0L,
  ): BeatAnalyzer.Result? {
    val key = "$mediaId:${if (tail) "tail" else "head"}"
    val now = System.currentTimeMillis()
    streamProbes[key]?.let { (at, result) ->
      if (result != null || now - at < 20_000) return result
    }
    val result =
      withContext(Dispatchers.IO) {
        runCatching {
            val cache =
              if (downloadCache.getCachedSpans(mediaId).isNotEmpty()) downloadCache else playerCache
            val source = CacheMediaDataSource(cache, mediaId)
            if (!source.isUsable) {
              null
            } else {
              source.use {
                BeatAnalyzer.probe(it, bpm, head = !tail, tail = tail, durationHintMs = durationHintMs)
              }
            }
          }
          .getOrNull()
      }
    streamProbes[key] = now to result
    return result
  }

  /**
   * Analysis ahead of playback for a Mix: every song still to come in the queue, the next one first,
   * one at a time in the background (see [echo.music.iad1tya.playback.mix.AnalysisQueue]), so each
   * transition finds both songs analyzed. The fetch goes through the player's own cache, so the next
   * songs are buffered for the mixer too.
   */
  private val analysisQueue by lazy {
    echo.music.iad1tya.playback.mix.AnalysisQueue(
      isReady = { id -> withContext(Dispatchers.IO) { isAnalysisReady(id) } },
      analyze = { id ->
        maybeAnalyzeBeat(id, BeatAnalysisPriority.LOOKAHEAD)
        beatAnalysisJobs[id]?.job?.join()
        withContext(Dispatchers.IO) { isAnalysisReady(id) }
      },
      limits = ::analysisLimits,
      log = { automixLog(it) },
      paused = ::hasActiveImmediateAnalysis,
      interTrackDelayMs = { lim -> if (lim.plugged) 0L else ANALYSIS_BATTERY_PAUSE_MS },
      shouldCountFailure = { id -> !preemptedLookahead.remove(id) },
      refinable = { id ->
        withContext(Dispatchers.IO) { database.beatInfo(id)?.analysisVersion == BeatAnalyzer.KEPT_VERSION }
      },
    )
  }
  private var analysisQueueJob: Job? = null

  /** What the look-ahead is doing, for the queue sheet: songs analyzed out of those to come. */
  val analysisProgress: kotlinx.coroutines.flow.StateFlow<
      echo.music.iad1tya.playback.mix.AnalysisQueue.Progress
    >
    get() = analysisQueue.progress

  /**
   * The analysis version expected for a song: Beat This!'s grids (the ones the PC bench mixes on)
   * once the model is loaded, the stored one otherwise. A grid from the onset statistics (the model
   * was off) is measured again, so the whole queue ends up on the model's grids.
   */
  private val expectedAnalysisVersion: Int
    get() =
      if (BeatAnalyzer.tracker != null || beatModelLoadJob?.isActive == true) {
        BeatAnalyzer.TRACKED_VERSION
      } else {
        BeatAnalyzer.VERSION
      }

  private fun isAnalysisReady(mediaId: String): Boolean {
    val row = database.beatInfo(mediaId) ?: return false
    // A song whose fetch was cut short has a grid, but a partial one: it counts as analysed only
    // for the stored version, so the look-ahead fetches it again and measures it whole. It used to
    // count as ready ("cutShort"), so the mix planned on a grid measured from a piece of the song.
    return echo.music.iad1tya.playback.mix.AnalysisQueue.analysisIsReady(
      analysisVersion =
        expectedAnalysisVersion.takeIf { BeatAnalyzer.isCurrent(row.analysisVersion, it) }
          ?: row.analysisVersion,
      bpm = row.bpm,
      currentVersion = expectedAnalysisVersion,
      cutShort = false,
    )
  }

  /**
   * Low battery or battery saver, mobile data: the queue analyzes less ahead. The app's own
   * background-data restriction is not a reason: the Mix fetches inside the foreground playback
   * service, and analyzing the songs still to come is what makes its transitions beat-matched and
   * its "best next" choice possible. On this phone a per-app "restrict background data" made
   * `restrictBackgroundStatus` report data saver on, and the look-ahead stopped at one song.
   */
  private fun analysisLimits(): echo.music.iad1tya.playback.mix.AnalysisQueue.Limits {
    val battery =
      runCatching {
          registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        }
        .getOrNull()
    val level = battery?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = battery?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
    val plugged = (battery?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    val pm = getSystemService(android.os.PowerManager::class.java)
    val powerSave = pm?.isPowerSaveMode == true
    val thermalStatus =
      if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        runCatching { pm?.currentThermalStatus ?: android.os.PowerManager.THERMAL_STATUS_NONE }
          .getOrDefault(android.os.PowerManager.THERMAL_STATUS_NONE)
      } else {
        android.os.PowerManager.THERMAL_STATUS_NONE
      }
    val cm = getSystemService(android.net.ConnectivityManager::class.java)
    val metered = runCatching { cm?.isActiveNetworkMetered == true }.getOrDefault(false)
    return MixAnalysisPolicy.limits(
      batteryLevel = level,
      batteryScale = scale,
      plugged = plugged,
      powerSave = powerSave,
      metered = metered,
      thermalStatus = thermalStatus,
      lowBatteryPercent = ANALYSIS_LOW_BATTERY_PERCENT,
      memoryConstrained = isMemoryConstrained(),
    )
  }

  /** Starts or stops the analysis queue with the Mix, and gives it the songs to come. */
  /** Whether the grids measured without Beat This! have already been dropped this run. */
  private var staleAnalysesPruned = false

  /**
   * Drops the grids measured by the onset statistics once the model is there. Two grids for the
   * same song are what made a blend land a fraction of a beat off: a song is either analysed by
   * Beat This! — the same analysis the PC bench mixes on — or not analysed, and it is measured
   * again. It happens once per run, and only for the Mix.
   */
  private fun pruneStaleAnalyses() {
    if (staleAnalysesPruned || BeatAnalyzer.tracker == null) return
    staleAnalysesPruned = true
    // The songs known to be analyzed were, by the old measure.
    analysisQueue.forgetReady()
    scope.launch(Dispatchers.IO) {
      runCatching { putAnalysesOnSongClock() }.onFailure { reportException(it) }
      analysisQueue.forgetReady()
      val removed =
        runCatching { database.deleteBeatInfoBelow(BeatAnalyzer.KEPT_VERSION) }
          .getOrElse {
            reportException(it)
            staleAnalysesPruned = false // tried again the next time
            return@launch
          }
      if (removed > 0) {
        automixLog(
          "analysis: $removed grids of an older measure dropped (their songs are measured again)",
        )
      }
    }
  }

  /**
   * The analyses made before the clock of their file was looked at (AacClock), put on the song's
   * own: most songs of a library were read from the light AAC, 74 ms late against what plays. Each
   * row changes its version with its times, so it is done once, whenever it is interrupted.
   */
  private fun putAnalysesOnSongClock() {
    var moved = 0
    var right = 0
    for (row in database.beatInfosBelow(BeatAnalyzer.VERSION)) {
      val by = BeatAnalyzer.onSongClock(row.analysisVersion, row.confidence, row.analyzedDurationMs ?: 0L, row.songId.isLocalMediaId()) ?: continue
      if (row.bpm <= 0f) continue
      // (-1: looked for and not found.)
      fun Long.on() = if (this <= 0L) this else (this - by).coerceAtLeast(0L)
      val period = 60_000.0 / row.bpm
      database.upsert(
        row.copy(
          analysisVersion = BeatAnalyzer.KEPT_VERSION,
          firstBeatOffsetMs = row.firstBeatOffsetMs.let { if (it < by) (it - by + period).toLong() else it - by },
          mixInPointMs = row.mixInPointMs?.on(),
          mixOutPointMs = row.mixOutPointMs?.on(),
          downbeatOffsetMs = row.downbeatOffsetMs?.let { if (it < by) (it - by + 4 * period).toLong() else it - by },
          headAnchorMs = row.headAnchorMs?.let { if (it < by) (it - by + 4 * period).toLong() else it - by },
          tailAnchorMs = row.tailAnchorMs?.on(),
          firstSoundMs = row.firstSoundMs?.on(),
          lastSoundMs = row.lastSoundMs?.on(),
          firstVocalMs = row.firstVocalMs?.on(),
          lastVocalMs = row.lastVocalMs?.on(),
          sections = echo.music.iad1tya.playback.audio.SongStructure.earlier(row.sections, by),
        )
      )
      if (by > 0) moved++ else right++
    }
    if (moved + right > 0) automixLog("analysis: $moved songs put on their own clock (they were read ${echo.music.iad1tya.playback.audio.AacClock.HE_LATE_MS} ms late), $right already on it")
  }

  private var idleAnalysisJob: Job? = null

  /** What is wrong with a decode for a render (not a number, silent), or null when it sounds. */
  private fun decodeProblem(pcm: FloatArray): String? {
    var sum = 0.0
    var n = 0
    var i = 0
    while (i < pcm.size) {
      val v = pcm[i]
      if (!v.isFinite() || kotlin.math.abs(v) > 8f) return "not audio (values out of range)"
      sum += v * v
      n++
      i += 7
    }
    if (n == 0 || kotlin.math.sqrt(sum / n) < 1e-4) return "silent"
    return null
  }

  /**
   * Nothing playing (paused, stopped): the look-ahead starts no new song, and the one being
   * analysed waits, then is dropped after [ANALYSIS_IDLE_KEEP_MS]. It was still fetching and decoding songs in the background
   * after the user had stopped listening, and on the charger dozens of them one after the other. Play resumes it where it was.
   */
  private fun pauseAnalysisWhileIdle(playing: Boolean) {
    analysisQueue.idle = !playing
    lookaheadIdle = false
    idleAnalysisJob?.cancel()
    idleAnalysisJob = null
    if (playing) return
    idleAnalysisJob = scope.launch {
      delay(ANALYSIS_IDLE_GRACE_MS)
      if (player.playWhenReady) return@launch
      // Kept for a while: a call or a stop at the shop threw away the song it was on every time.
      lookaheadIdle = true
      delay(ANALYSIS_IDLE_KEEP_MS)
      val running = synchronized(beatAnalysisJobs) { beatAnalysisJobs.values.map { it.job } }
      if (running.isNotEmpty()) automixLog("analysis: nothing playing for a while, ${running.size} analysis stopped")
      running.forEach { it.cancel() }
      lookaheadIdle = false
    }
  }

  private fun analyzeUpcomingTracks() {
    analysisQueue.idle = !player.playWhenReady
    if (!automixEnabled) {
      analysisQueueJob?.cancel()
      analysisQueueJob = null
      idleAnalysisJob?.cancel()
      idleAnalysisJob = null
      lookaheadIdle = false
      cancelAllBeatAnalysisJobs()
      analysisQueue.setUpcoming(emptyList())
      return
    }
    pruneStaleAnalyses()
    if (analysisQueueJob?.isActive != true) {
      analysisQueueJob = scope.launch(Dispatchers.IO) { analysisQueue.run() }
    }
    val timeline = player.currentTimeline
    val ids = ArrayList<String>()
    if (!timeline.isEmpty && player.currentMediaItemIndex != C.INDEX_UNSET) {
      var index = player.currentMediaItemIndex
      while (ids.size < ANALYSIS_QUEUE_MAX) {
        index = timeline.getNextWindowIndex(index, REPEAT_MODE_OFF, player.shuffleModeEnabled)
        if (index == C.INDEX_UNSET) break
        ids += player.getMediaItemAt(index).mediaId
      }
    }
    analysisQueue.setUpcoming(ids)
    analysisQueue.wake()
  }

  /**
   * Lazy per-track beat analysis; fetches audio through the playback data-source chain
   * (cache-first, network otherwise) and stores the result permanently. Serialized so lookahead
   * doesn't stack up parallel downloads.
   */
  private fun maybeAnalyzeBeat(
    mediaId: String,
    priority: BeatAnalysisPriority = BeatAnalysisPriority.IMMEDIATE,
    /** Analyze again even when a current analysis is stored. */
    force: Boolean = false,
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
      if (priority == BeatAnalysisPriority.LOOKAHEAD && (!automixEnabled || shouldYieldLookahead(mediaId))) {
        if (automixEnabled) preemptedLookahead.add(mediaId)
        return
      }

      val job =
        scope.launch(analysisDispatcher) {
          try {
            beatAnalysisMutex.withLock {
              runBeatAnalysis(mediaId, priority, force)
            }
          } catch (e: kotlinx.coroutines.CancellationException) {
            Timber.tag(TAG).d("Beat analysis cancelled for %s (%s)", mediaId, priority)
            throw e
          } catch (e: Exception) {
            Timber.tag(TAG).w(e, "Beat analysis failed for $mediaId")
          } finally {
            var wakeLookahead = false
            val myJob = coroutineContext[Job]
            synchronized(beatAnalysisJobs) {
              val current = beatAnalysisJobs[mediaId]
              if (current != null && current.job == myJob) {
                beatAnalysisJobs.remove(mediaId)
                wakeLookahead = current.priority == BeatAnalysisPriority.IMMEDIATE
              }
            }
            if (wakeLookahead && automixEnabled && !hasActiveImmediateAnalysis()) {
              analysisQueue.wake()
            }
            if (!automixEnabled && mixStartPending == null) releaseBeatModels()
          }
        }
      // Stopped by the app itself (nothing playing, another song wanted first, little memory): not a
      // failure of the song's. Two of those kept a song out of the analysis for ten minutes.
      if (priority == BeatAnalysisPriority.LOOKAHEAD) {
        job.invokeOnCompletion { if (it is kotlinx.coroutines.CancellationException) preemptedLookahead.add(mediaId) }
      }
      beatAnalysisJobs[mediaId] = BeatAnalysisHandle(priority, job)
    }
  }

  private suspend fun runBeatAnalysis(
    mediaId: String,
    priority: BeatAnalysisPriority,
    force: Boolean = false,
  ) {
    if (!automixEnabled) return
    val startedAt = android.os.SystemClock.elapsedRealtime()
    val analysisContext = coroutineContext
    var waitedMs = 0L
    fun timedOutOrCancelled(): Boolean =
      !analysisContext.isActive ||
        !automixEnabled ||
        android.os.SystemClock.elapsedRealtime() - startedAt - waitedMs > beatAnalysisTimeoutMs(priority) ||
        shouldYieldLookahead(mediaId)
    // On the analysis' own thread: it stands still while a mix is rendered or played, and goes on
    // from there. Left at once when it is dropped or another song is wanted now.
    fun waitTurn() {
      if (!lookaheadWaits(mediaId)) return
      val from = android.os.SystemClock.elapsedRealtime()
      val before = waitedMs
      while (lookaheadWaits(mediaId) && !timedOutOrCancelled()) {
        Thread.sleep(ANALYSIS_WAIT_STEP_MS)
        waitedMs = before + android.os.SystemClock.elapsedRealtime() - from
      }
      if (waitedMs - before >= 1_000) automixLog("analysis $mediaId: waited %.0f s".format((waitedMs - before) / 1000.0))
    }
    if (timedOutOrCancelled()) {
      if (shouldYieldLookahead(mediaId)) preemptedLookahead.add(mediaId)
      return
    }
    if (automixEnabled) ensureBeatModelsLoaded()?.join()
    if (timedOutOrCancelled()) {
      if (shouldYieldLookahead(mediaId)) preemptedLookahead.add(mediaId)
      return
    }
    val existing = database.beatInfo(mediaId)
    if (if (force) existing != null && mediaId in partiallyAnalyzed else !needsAnalysis(mediaId, existing, priority)) return
    Timber.tag(TAG).d("Beat analysis starting for %s (%s)", mediaId, priority)
    automixLog("analysis $mediaId: starting ($priority)")

    // A downloaded song is on the phone: its whole file is read, not the network's 12 MB cap.
    // A 6-minute 24-bit FLAC is ~100 MB, and cut at 12 MB it had no end, no last voice and no
    // sections ("complete false; no data at 204997 ms; sections none"): its transitions could
    // only use the head grid.
    val localLength =
      androidx.media3.datasource.cache.ContentMetadata.getContentLength(downloadCache.getContentMetadata(mediaId))
    val maxBytes =
      if (localLength > 0 && downloadCache.isCached(mediaId, 0, localLength)) MAX_LOCAL_ANALYSIS_BYTES else MAX_FETCH_BYTES_FOR_ANALYSIS

    if (!force && existing?.analysisVersion == BeatAnalyzer.KEPT_VERSION && (mediaId.isLocalMediaId() || hasYouTubeFallback(mediaId))) {
      val song =
        if (mediaId.isLocalMediaId()) {
          BeatAnalyzer.listenUri(this@MusicService, android.net.Uri.parse(mediaId)) { waitTurn(); timedOutOrCancelled() }
        } else {
          BeatAnalyzer.listenStream(analysisDataSourceFactory, mediaId, cacheDir, { !analysisContext.isActive || timedOutOrCancelled() }, maxBytes, ::waitTurn)
        }
      if (!analysisContext.isActive) throw kotlinx.coroutines.CancellationException("dropped")
      if (shouldYieldLookahead(mediaId)) preemptedLookahead.add(mediaId)
      if (timedOutOrCancelled()) return
      if (song?.complete != true) {
        automixLog("analysis $mediaId: its tempo could not be read (${song?.note ?: "no stream"}), kept as it is")
        if (song != null) partiallyAnalyzed.add(mediaId)
        return
      }
      val now = existing.run { BeatAnalyzer.retimed(bpm, firstBeatOffsetMs, downbeatOffsetMs, headAnchorMs, tailAnchorMs, sections, song) }
      automixLog("analysis $mediaId: the whole song at " + (now?.let { "%.2f bpm, not %.2f".format(it.bpm, existing.bpm) } ?: "%.2f bpm, as stored".format(existing.bpm)) + "; ${song.note}")
      val row =
        if (now == null) existing
        else existing.copy(bpm = now.bpm, firstBeatOffsetMs = now.firstBeatOffsetMs, downbeatOffsetMs = now.downbeatOffsetMs, headAnchorMs = now.headAnchorMs, tailAnchorMs = now.tailAnchorMs, sections = now.sections)
      withContext(Dispatchers.IO) { database.upsert(row.copy(analysisVersion = BeatAnalyzer.TRACKED_VERSION)) }
      if (now != null) planOnAnalysis(mediaId)
      return
    }

    val result: BeatAnalyzer.Result?
    val dataComplete: Boolean
    if (mediaId.isLocalMediaId()) {
      result =
        BeatAnalyzer.analyzeUri(
          this@MusicService,
          android.net.Uri.parse(mediaId),
          shouldCancel = { waitTurn(); timedOutOrCancelled() },
        )
      dataComplete = true
    } else if (!hasYouTubeFallback(mediaId)) {
      // A song only an addon has: the analysis reads YouTube's encode, which does not exist for it,
      // and pulling its whole FLAC ahead from the addon host is what earned 429s. Its beat grid
      // stays unknown, so its transitions are smooth rather than beat-matched.
      automixLog("analysis $mediaId: no YouTube encode (addon-only), beat grid not measured")
      return
    } else {
      val fetched =
        BeatAnalyzer.analyzeStream(
          analysisDataSourceFactory,
          mediaId,
          cacheDir,
          shouldCancel = { !analysisContext.isActive || timedOutOrCancelled() },
          maxBytes = maxBytes,
          waitTurn = ::waitTurn,
        )
          ?: run {
            if (!analysisContext.isActive) throw kotlinx.coroutines.CancellationException("dropped")
            if (shouldYieldLookahead(mediaId)) {
              preemptedLookahead.add(mediaId)
              return
            }
            if (!automixEnabled) return
            // Visible in release builds too (the Timber lines are not): a song whose stream could
            // not be resolved is never analyzed, and its transitions fall back for no visible reason.
            automixLog("analysis $mediaId: its stream could not be resolved, not analyzed")
            return // retry on a later transition
          }
      result = fetched.result
      dataComplete = fetched.complete
    }
    // Dropped or yielded meanwhile: what it got so far is neither a failure nor a song cut short.
    if (!analysisContext.isActive) throw kotlinx.coroutines.CancellationException("dropped")
    if (shouldYieldLookahead(mediaId)) {
      preemptedLookahead.add(mediaId)
      return
    }
    if (timedOutOrCancelled()) return
    automixLog(
      "analysis $mediaId: " +
        (result?.let {
          "%.2f bpm conf %.2f beat %d bar %s headBar %s tailBar %s mixIn %s mixOut %s vocal %s..%s sound %s..%s dur %d key %s%s complete %s; %s; sections %s"
            .format(
              it.bpm,
              it.confidence,
              it.firstBeatOffsetMs,
              it.downbeatOffsetMs,
              it.headAnchorMs,
              it.tailAnchorMs,
              it.mixInPointMs,
              it.mixOutPointMs,
              it.firstVocalMs,
              it.lastVocalMs,
              it.firstSoundMs,
              it.lastSoundMs,
              it.durationMs,
              it.keyPitchClass,
              if (it.keyIsMinor == true) "m" else "",
              dataComplete,
              it.phaseNote,
              it.sections ?: "none",
            )
        } ?: "failed (complete=$dataComplete)")
    )
    if (!dataComplete) partiallyAnalyzed.add(mediaId)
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
          // A file cut short has no real end measured: analyze it again when it comes back. A grid
          // found by Beat This! is marked as its own version: it is the one the PC bench mixes on,
          // and a grid from the onset statistics is measured again once the model is back.
          analysisVersion =
            when {
              !dataComplete -> BeatAnalyzer.VERSION - 1
              it.tracked -> BeatAnalyzer.TRACKED_VERSION
              else -> BeatAnalyzer.VERSION
            },
          downbeatOffsetMs = it.downbeatOffsetMs,
          headAnchorMs = it.headAnchorMs,
          tailAnchorMs = it.tailAnchorMs,
          firstSoundMs = it.firstSoundMs,
          lastSoundMs = it.lastSoundMs,
          analyzedDurationMs = it.durationMs.takeIf { d -> d > 0 },
          firstVocalMs = it.firstVocalMs,
          lastVocalMs = it.lastVocalMs,
          sections = it.sections,
        )
      }
        ?: BeatInfoEntity(
          mediaId,
          0f,
          0L,
          0f,
          mixInPointMs = -1L,
          mixOutPointMs = -1L,
          // Not an analysis: one version behind, so the song is tried again (see isAnalysisReady
          // and the cooldown in runBeatAnalysis) instead of counting as analyzed with no tempo.
          analysisVersion = BeatAnalyzer.VERSION - 1,
        )
    withContext(Dispatchers.IO) { database.upsert(entity) }
    planOnAnalysis(mediaId)
  }

  /**
   * Fresh data may unlock a beat-aligned plan for the ongoing transition: re-arms the scheduler if
   * this track is the current or next item.
   */
  private suspend fun planOnAnalysis(mediaId: String) {
    withContext(Dispatchers.Main) {
      val currentId = player.currentMediaItem?.mediaId
      val nextIndex = player.nextMediaItemIndex
      val nextId =
        if (nextIndex != C.INDEX_UNSET) player.getMediaItemAt(nextIndex).mediaId else null
      val isCandidate =
        automixPickBestNext &&
          upcomingIndices(BEST_NEXT_CHOICES).any { player.getMediaItemAt(it).mediaId == mediaId }
      when {
        mediaId == currentId || mediaId == nextId -> {
          // A blend still waiting on a plan made without this analysis: planned again now, or the
          // whole transition stays the short fade it had before the analysis landed.
          // Or one already rendered as the plain fade, while its blend is still far enough to render
          // it again: on a new playlist the first songs were never mixed, their analysis landing a
          // minute after the fade was rendered.
          val armed = activeAutomixPlan
          val sink = playerMixSinks[player]
          val replanArmed =
            armed != null && sink != null &&
              synchronized(sink.engine) { sink.engine.state == echo.music.iad1tya.playback.mix.MixEngine.State.WAITING } &&
              armed.triggerTimeMs - player.currentPosition > MIX_REPLAN_ARMED_MS
          if (mixJob?.isActive == true && mixWaitingUnanalyzed && (armed == null || replanArmed)) {
            automixLog("mix: $mediaId was just analyzed, planning the transition again" + if (armed != null) " (the fade rendered is dropped)" else "")
            if (armed != null) synchronized(sink!!.engine) { sink.engine.reset() }
            mixJob?.cancel()
            mixJob = null
          }
          scheduleCrossfade()
        }
        // A candidate just analysed may be a better next song than the one queued: choose again, so
        // the queue follows the analysis instead of freezing what it knew when the song began.
        isCandidate -> reconsiderBestNext(analysedId = mediaId, currentId = currentId)
      }
    }
  }

  /** How many times per song the next song may be chosen again as the analysis lands. */
  private var bestNextRechecks = 0
  private var bestNextRechecksFor: String? = null

  /**
   * Chooses the next song again once a candidate has been analysed, as long as another blend can still
   * be rendered: also with one ready and waiting. On a new playlist only two or three songs are
   * analysed when the first blend is planned; frozen there, the next song was the best of those, with
   * dozens more analysed before it came. Never while a blend is running.
   * The decision comes first: a re-check that changes nothing must not touch the mix already lined
   * up for this song — cancelling it put the outgoing song back on screen for a moment.
   */
  private suspend fun reconsiderBestNext(analysedId: String, currentId: String?) {
    if (currentId == null) return
    if (bestNextRechecksFor != currentId) {
      bestNextRechecksFor = currentId
      bestNextRechecks = 0
    }
    if (bestNextRechecks >= MAX_BEST_NEXT_RECHECKS) return
    val armed = activeAutomixPlan
    val sink = playerMixSinks[player]
    fun waiting() = sink != null && synchronized(sink.engine) { sink.engine.state == echo.music.iad1tya.playback.mix.MixEngine.State.WAITING }
    if (if (armed != null) !waiting() else isAutomixing.value) return
    // Too near the change a new next one could not be rendered in time: it is left for the transition
    // after, unless the next song is not analyzed either, and would only be faded into anyway.
    val lined = armed ?: blendRender?.plan?.takeIf { it.currentId == currentId }
    val left = (lined?.triggerTimeMs ?: player.duration.takeIf { it != C.TIME_UNSET })?.minus(player.currentPosition)
    // One lined up is never given up without the time to make another.
    if (left != null && lined != null && left < maxOf(BEST_NEXT_ARMED_MS, mixLeadMs + BEST_NEXT_FETCH_MS)) return
    if (left != null && left < BEST_NEXT_LATEST_MS && lined == null) {
      val nextIndex = player.nextMediaItemIndex
      val nextId = if (nextIndex == C.INDEX_UNSET) null else player.getMediaItemAt(nextIndex).mediaId
      if (nextId != null && withContext(Dispatchers.IO) { isAnalysisReady(nextId) }) return
    }
    bestNextRechecks++
    automixLog("best next for $currentId: looking again, $analysedId was just analyzed")
    bestNextPickedFor = null
    if (!pickBestNextSong()) return
    // The queue moved: the blend lined up for the old next song is planned again for the new one.
    if (armed != null && activeAutomixPlan === armed) {
      val dropped = synchronized(sink!!.engine) {
        (sink.engine.state == echo.music.iad1tya.playback.mix.MixEngine.State.WAITING).also { if (it) sink.engine.reset() }
      }
      // It has begun meanwhile (a seek onto it): it goes to its end.
      if (!dropped) return
      automixLog("mix: a better next song, the blend made is dropped")
    }
    mixJob?.cancel()
    mixJob = null
    scheduleCrossfade()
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
    playerMixSinks.remove(pb.player)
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

    val startMs = plan?.incomingStartMs ?: 0L
    secPlayer.seekTo(targetIndex, startMs)
    if (plan != null) {
      val base =
        try {
          player.playbackParameters
        } catch (e: Exception) {
          PlaybackParameters.DEFAULT
        }
      if (base != PlaybackParameters.DEFAULT) secPlayer.playbackParameters = base
      // A plan carries the user's speed plus the stretch to the outgoing tempo.
      secPlayer.playbackParameters = plan.incomingParameters
    }
    secPlayer.volume = 0f
    secPlayer.repeatMode = savedRepeatMode
    secPlayer.shuffleModeEnabled = savedShuffleEnabled
    secPlayer.prepare() // playWhenReady left false: buffers ahead without playing.

    prebuffered = PrebufferedTransition(secPlayer, plan, targetMediaId, startTime, startMs)
  }

  private fun startCrossfade(plan: AutomixPlan? = null) {
    if (isCrossfading.value) return
    automixLog(
      "start: plain crossfade at pos ${player.currentPosition}"
    )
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
        // A plan carries the user's speed plus the stretch to the outgoing tempo.
        secPlayer.playbackParameters = plan.incomingParameters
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
    isAutomixing.value = activeAutomixPlan?.isBeatMatch == true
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
      ((mediaSession as MediaSession).player as? SessionArtworkPlayer)?.detachMixDisplay()
      (mediaSession as MediaSession).player =
        SessionArtworkPlayer(
          this,
          player,
          sessionLyricInfo,
          ::runWithSkipFade,
          ::settlePendingSkip,
          ::carTags,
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
    resetInstantSilenceSkip()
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

    val fadeOverride = crossfadeFadeOverrideMs
    crossfadeFadeOverrideMs = null
    crossfadeJob = scope.launch {
      val duration = fadeOverride ?: crossfadeDuration.toLong()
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

      fun waitWhilePaused(): Boolean = !player.isPlaying &&
        player.playerError == null &&
        fadingPlayer?.playbackState != Player.STATE_ENDED

      fun outgoingGone(): Boolean =
        fadingPlayer?.playbackState == Player.STATE_ENDED ||
          fadingPlayer?.playbackState == Player.STATE_IDLE

      try {
        run {
          for (i in 0..steps) {
            if (!isActive) break
            while (isActive && waitWhilePaused()) delay(15)
            if (!isActive || player.playerError != null) break
            if (outgoingGone()) {
              player.volume = startVolume
              break
            }
            val gains =
              echo.music.iad1tya.playback.crossfade.EqualPowerCurve.calculateGains(
                (i / steps.toFloat()).coerceIn(0f, 1f)
              )
            try {
              player.volume = startVolume * gains.incomingGain
              fadingPlayer?.volume = startVolume * gains.outgoingGain
            } catch (e: Exception) {
              break
            }
            delay(stepTime)
          }
        }
      } finally {
        try {
          fadingPlayer?.volume = 0f
          player.volume = startVolume
        } catch (e: Exception) {
          Timber.tag(TAG).d(e, "Crossfade volume reset skipped, player likely released")
        }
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
    fadingPlayer?.let { playerMixSinks.remove(it) }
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
    internal const val CACHE_SOURCE_KEY = "echo-source"
    /** The mix engine starts decoding the next song this long before the blend. */
    /**
   * How long before the blend the preparation starts: fetching the next song's first megabytes and
   * decoding both songs' windows to line the beats up takes seconds (measured ~25 s on the phone).
   * With 25 s of lead the blend was armed too late and skipped every time. The whole render (both
   * decodes, Beat This! on both, up to five checked tries) took 20-67 s on the phone, and with 70 s
   * two blends in an evening were still rendering when they came ("could not be rendered").
   */
  private const val MIX_DECODE_LEAD_MS = 150_000L
  /** The same while the songs the next one is chosen from are still being analyzed. */
  private const val MIX_DECODE_LEAD_CHOOSING_MS = 90_000L
  /**
   * After the render the look-ahead may run again while the blend is further than this: one
   * analysis waits in place within a step of its model (a few seconds at most), so it need not be over
   * by the blend: with the 25 s one takes, and 25 s more with none started, a song skipped through
   * left no time for any.
   */
  private const val MIX_QUIET_LEAD_MS = 10_000L
  /** The next song, analyzed, is not chosen again once the song playing has less than this left. */
  private const val BEST_NEXT_LATEST_MS = 90_000L
  /**
   * The fade when a mix could not be rendered, around where the songs would have changed: not at the
   * very end of the song, nor so long that two beats out of time go on together (it was 16 s).
   */
  private const val MIX_FALLBACK_FADE_MS = 6_000L
  /** The fade at the end of a song that could not be planned: nothing is known about its voices. */
  private const val MIX_UNPLANNED_FADE_MS = 8_000L
  /** With less than this before the blend, lining the beats up is skipped (it takes seconds). */
  private const val MIX_ALIGN_MIN_LEAD_MS = 3_000L

  /** Without its beats lined up, a blend longer than this drifts: it is not run (a short one holds). */
  private const val MIX_UNALIGNED_MAX_OVERLAP_MS = 16_000L
    /** Beats after the blend over which the engine brings the next song back to its own tempo. */
    private const val MIX_EASE_BEATS = 8
    private const val ANALYSIS_QUEUE_MAX = 300
    private const val ANALYSIS_IDLE_GRACE_MS = 15_000L
    /** How long an analysis is kept waiting with nothing playing, before it is dropped. */
    private const val ANALYSIS_IDLE_KEEP_MS = 10 * 60_000L
    private const val ANALYSIS_BATTERY_PAUSE_MS = 2_000L
    private const val ANALYSIS_LOW_MEMORY_PAUSE_MS = 60_000L
    const val PERSISTENT_MIX_FILE = "persistent_mix.data"
    /** A song whose analysis failed (no tempo stored) is tried again after this. */
    private const val ANALYSIS_RETRY_FAILED_MS = 10 * 60_000L
    /** Resolution of the stream the analysis reads: a resolution that hangs must not freeze it. */
    private const val ANALYSIS_RESOLVE_TIMEOUT_MS = 20_000L
    /** The head of the next song fetched for a blend the prefetcher had not reached yet. */
    private const val MIX_PREFETCH_BYTES = 6L * 1024 * 1024
    /** The end of a song fetched for a blend: a WebM's cues, which its decoder reads first. */
    private const val MIX_TAIL_BYTES = 512L * 1024
    /** An armed render is planned again on a new analysis only this far from its blend (a render takes ~20 s). */
    private const val MIX_REPLAN_ARMED_MS = 45_000L
    /** The outgoing song fetched for its render: its blend is near its end, past what the player buffered. */
    private const val MIX_OUTGOING_FETCH_BYTES = 24L * 1024 * 1024
    /** How long a blend waits for those bytes before falling back to a plain transition. */
    private const val MIX_PREPARE_TIMEOUT_MS = 20_000L
    /** Decodes of a song for a render before the transition goes plain. */
    private const val MIX_DECODE_TRIES = 3
    /** How much of a song is fetched for its analysis when it is not downloaded (network). */
    private const val MAX_FETCH_BYTES_FOR_ANALYSIS = 12L * 1024 * 1024
    /** A downloaded song is read from the phone: its whole file, whatever its size. */
    private const val MAX_LOCAL_ANALYSIS_BYTES = 512L * 1024 * 1024
    /** How long a Mix press waits for its queue to start. */
    private const val MIX_PENDING_MS = 10_000L
    private const val ANALYSIS_LOW_BATTERY_PERCENT = 20
    /** Blend progress from which the screen shows the next song. */
    private const val MIX_SHOW_NEXT_AT = 0.5f
    /** Room after the blend (the tempo ramp, the player taking over) before the outgoing song ends. */
    /**
   * Room the blend keeps before the outgoing stream ends. Enough for a stream that proves a little
   * shorter than the length the player reports: with less, the song ended inside the blend, the
   * player jumped to the next one from its start and the mixer gave up ("mix dropped").
   */
  private const val MIX_TAIL_ROOM_MS = 4_000L

  /** How long before the outgoing song's end the player leaves it when the blend goes on after it. */
  private const val MIX_PAST_END_MOVE_MS = 2_500L
    /** Beat-matched blends between the two players (off: filtered blends only). */
    private const val AUTOMIX_BEAT_SYNC = true
    /** How many of the next songs "Pick the best next song" chooses from. */
    /** How much of the queue "pick the best next song" looks at: all of a normal one, up to this. */
    private const val BEST_NEXT_SCAN = 200
    /**
     * And how many of the next songs one is moved up from: from the whole queue it was always one of
     * the few already analyzed (#74, #37 and #25 in a row), and the next ones were passed over again
     * and again. As many as are analyzed ahead on battery.
     */
    private const val BEST_NEXT_CHOICES = 20
    /** How often an analysis waiting for a mix looks whether it may go on. */
    private const val ANALYSIS_WAIT_STEP_MS = 100L
    /** Times per song the next song may be chosen again as the analysis lands. */
    private const val MAX_BEST_NEXT_RECHECKS = 20
    /** With a blend ready, the next song may still change this long before it: a fetch and a render. */
    private const val BEST_NEXT_ARMED_MS = 50_000L
    /** On top of a render's time: the next song's start fetched and decoded. */
    private const val BEST_NEXT_FETCH_MS = 15_000L
    /** A death this soon after a track call is taken for a crash inside Beat This!, not the system. */
    private const val TRACKER_CRASH_WINDOW_MS = 60_000L
    /** Deaths inside the model after which it is left off (it would kill the app every time). */
    private const val MAX_TRACKER_CRASHES = 3
    /**
     * How far before the blend point the engine must still be to arm: less and the decoder's start
     * lands past it, which left the engine no hand-over to ask for and started the next song at 0:00.
     */
    private const val MIX_ARM_MARGIN_MS = 1_500L
    /** How long the song a mix showed may stay up while the player catches up with it. */
    private const val MIX_DISPLAY_SETTLE_MS = 1_500L
    private const val CACHE_SOURCE_ADDON = "addon"
    internal const val CACHE_SOURCE_YOUTUBE = "youtube"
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
  private suspend fun prefetchStreamBytes(stream: ResolvedStream, mediaId: String, maxBytes: Long): Boolean {
    try {
      // Unbounded, and stopped after [maxBytes]: a bounded request never tells the cache the
      // file's length, and without it a FLAC with no seek table cannot be seeked.
      val dataSpec =
        DataSpec.Builder()
          .setUri(stream.url.toUri())
          .setHttpRequestHeaders(stream.headers)
          // The key the player reads under: a mix's own, so these YouTube bytes do not land in
          // (or get answered from) the downloaded file's cache entry.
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
      return true
    } catch (e: kotlinx.coroutines.CancellationException) {
      throw e
    } catch (e: Exception) {
      val paced =
        e is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException &&
          (e.responseCode == 429 || e.responseCode == 503)
      if (paced) {
        lastAddonRateLimitAtMs = System.currentTimeMillis()
        Timber.tag(TAG).i("Host paced the prefetch of $mediaId (429/503): pausing prefetch")
        automixLog("mix: the host paced the prefetch of $mediaId (429/503)")
      } else {
        Timber.tag(TAG).e(e, "Prefetching bytes failed for $mediaId")
        // In the release log too: a prefetch that fails in milliseconds is an expired link, and
        // without this line it only shows up as "the next song could not be buffered in time".
        automixLog(
          "mix: prefetching $mediaId failed (${e.javaClass.simpleName}: ${e.message})",
        )
      }
      return false
    }
  }

  /** The stream of a song just fetched by [prepareNextForMix], for a decode the cache alone could not serve. */
  private fun mixStream(mediaId: String): (() -> echo.music.iad1tya.playback.audio.CacheMediaDataSource.Stream)? {
    if (mediaId.isLocalMediaId()) return null
    val stream = songUrlCache["${mediaId}_${getEffectiveAudioQuality().name}"]
      ?.takeIf { it.expiresAtMs > System.currentTimeMillis() && !it.isFromExtension } ?: return null
    return {
      echo.music.iad1tya.playback.audio.CacheMediaDataSource.Stream(createCacheDataSource().createDataSource(), stream.url.toUri(), stream.headers)
    }
  }

  /**
   * Fetches the first seconds of the next song into the player's cache, for a blend that is about
   * to be armed: the mixer decodes the bytes the player will play, and a song the prefetcher has
   * not reached yet would otherwise leave it nothing to decode (a plain crossfade).
   */
  private suspend fun prepareNextForMix(mediaId: String, bytes: Long = MIX_PREFETCH_BYTES) {
    if (mediaId.isLocalMediaId()) return
    if (!hasYouTubeFallback(mediaId)) return
    val quality = getEffectiveAudioQuality()
    val key = "${mediaId}_${quality.name}"
    suspend fun resolveNow(): ResolvedStream? =
      withContext(Dispatchers.IO) {
        echo.music.iad1tya.utils.YTPlayerUtils.playerResponseForPlayback(
            videoId = mediaId,
            audioQuality = quality,
            connectivityManager = connectivityManager,
          )
          .getOrNull()
          ?.let(ResolvedStream::from)
      }
    val cached =
      songUrlCache[key]?.takeIf {
        it.expiresAtMs > System.currentTimeMillis() && !it.isFromExtension
      }
    val resolved =
      cached
        ?: run {
          val playback =
            withContext(Dispatchers.IO) {
                echo.music.iad1tya.utils.YTPlayerUtils.playerResponseForPlayback(
                  videoId = mediaId,
                  audioQuality = quality,
                  connectivityManager = connectivityManager,
                )
              }
              .getOrNull() ?: return
          ResolvedStream.from(playback).also {
            cacheStreamIfCurrentPreferredAddonGeneration(preferredAddonGeneration.get(), key, it)
          }
        }
    automixLog(
      "mix: fetching the first ${bytes / (1024 * 1024)} MB of $mediaId for the blend",
    )
    // The reads block: off the main thread (runMix runs on the service's main scope).
    val ok = withContext(Dispatchers.IO) { prefetchStreamBytes(resolved, mediaId, bytes) }
    // A link kept from an earlier resolution can be expired, and YouTube answers it with a 403 at
    // once: the player would resolve it again anyway, so this is done once here too.
    val fetched = ok || resolveNow()?.let { fresh ->
      automixLog("mix: fetching $mediaId again on a fresh link, the cached one was refused")
      withContext(Dispatchers.IO) { prefetchStreamBytes(fresh, mediaId, bytes) }
    } == true
    // The end of the file too: a WebM keeps its index (its cues) at its end, and the decoder reads it
    // before any audio. A song longer than the bytes fetched could not be opened ("Failed to
    // instantiate extractor"): 15 club blends of an evening turned into plain fades for it.
    if (fetched) withContext(Dispatchers.IO) { prefetchStreamTail(resolved, mediaId) }
  }

  /** The last [MIX_TAIL_BYTES] of a song already started in the player's cache (see prepareNextForMix). */
  private fun prefetchStreamTail(stream: ResolvedStream, mediaId: String) {
    val length = androidx.media3.datasource.cache.ContentMetadata.getContentLength(playerCache.getContentMetadata(mediaId))
    if (length <= 0) return
    val from = maxOf(0L, length - MIX_TAIL_BYTES)
    if (playerCache.isCached(mediaId, from, length - from)) return
    try {
      val source = createCacheDataSource().createDataSource()
      try {
        source.open(
          DataSpec.Builder().setUri(stream.url.toUri()).setHttpRequestHeaders(stream.headers).setKey(mediaId).setPosition(from).build(),
        )
        val buffer = ByteArray(64 * 1024)
        while (source.read(buffer, 0, buffer.size) != C.RESULT_END_OF_INPUT) Unit
      } finally {
        runCatching { source.close() }
      }
    } catch (e: Exception) {
      automixLog("mix: fetching the end of $mediaId failed (${e.javaClass.simpleName}: ${e.message})")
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
              if (canUseAddon && hasEnabledAddons && !extensionManager.isPacing()) {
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
                      durationMs = addonDuration,
                      enableMonochrome = monoPreload,
                      enableJioSaavn = saavnPreload,
                    )
                // A pacing host pauses this prefetch too: the next song's head would only keep it
                // pacing, and the song plays from YouTube meanwhile.
                if (extStream == null && extensionManager.isPacing()) {
                  noteAddonPacing()
                  return@runCatching
                }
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
            // A cancelled prefetch is not a failure to report: the job must stop here.
            .onFailure { e ->
              if (e is kotlinx.coroutines.CancellationException) throw e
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
