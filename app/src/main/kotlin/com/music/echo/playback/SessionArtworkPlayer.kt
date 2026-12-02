package echo.music.iad1tya.playback

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import echo.music.iad1tya.R
import echo.music.iad1tya.utils.AutomotiveArtwork.withAutomotiveArtworkUri

/** Narrow proxy allowing [SessionArtworkPlayer] to expose an active remote device session. */
interface RemotePlaybackProxy {
  val isActive: Boolean
  val currentMediaItem: MediaItem?
  val mediaMetadata: MediaMetadata?
  val isPlaying: Boolean
  val positionMs: Long
  val durationMs: Long

  fun play()

  fun pause()

  fun next()

  fun previous()

  fun seekTo(positionMs: Long)
}

/**
 * The player exposed through the [androidx.media3.session.MediaSession].
 *
 * Android Auto and the instrument cluster read the now-playing cover and the queue from the legacy
 * session, which Media3 builds from this player's getters and listener callbacks. The items carry
 * `https://` cover URLs, which those surfaces do not load, so this swaps them for the local
 * [echo.music.iad1tya.utils.AutomotiveArtworkProvider] ones at the session boundary only: the app
 * UI keeps using the ExoPlayer directly and is unaffected.
 *
 * It also gives the queue a title when the app has not set one, so Auto shows the queue with a
 * header instead of an unnamed list, and adds the current song's synced lyrics as `lyricInfo` for
 * ColorOS / OxygenOS lock-screen and AOD lyrics (see [OplusLyricInfo]).
 */
@OptIn(UnstableApi::class)
class SessionArtworkPlayer(
  private val context: Context,
  player: Player,
  private val lyricInfo: SessionLyricInfo? = null,
  private val remoteProxy: RemotePlaybackProxy? = null,
) : ForwardingPlayer(player) {

  private val listeners = HashMap<Player.Listener, Player.Listener>()

  /** Last timeline seen and its wrapper, so repeated reads reuse mapped items. */
  private var lastSourceTimeline: Timeline? = null
  private var lastMappedTimeline: Timeline? = null
  private var lastMappedRemoteMediaId: String? = null
  private var lastMappedRemoteActive: Boolean = false

  private fun activeRemote(): RemotePlaybackProxy? = remoteProxy?.takeIf { it.isActive }

  override fun getMediaMetadata(): MediaMetadata {
    val remote = activeRemote()
    val raw = remote?.mediaMetadata ?: super.getMediaMetadata()
    return sessionMetadata(raw)
  }

  /**
   * ExoPlayer merges the item's metadata with the metadata inside the stream, and Media3 prefers
   * embedded artwork bytes over the artwork URI. Addon streams often embed a cover, so a few
   * seconds into a track the session switched from the item's cover to the stream's: the head unit
   * and cluster redrew it, and an undecodable embedded image left the track with no cover. When the
   * item has its own cover, the stream's is dropped; local files without a URI keep theirs.
   */
  private fun sessionMetadata(metadata: MediaMetadata): MediaMetadata {
    val mapped = metadata.withAutomotiveArtworkUri(context)
    if (mapped.artworkUri == null || mapped.artworkData == null) return withLyricInfo(mapped)
    return withLyricInfo(mapped.buildUpon().setArtworkData(null, null).build())
  }

  /**
   * Media3 copies String extras into the platform session metadata, where ColorOS SystemUI reads
   * `lyricInfo`. [MediaMetadata.equals] ignores extras, so the session would not republish an
   * extras-only change (lyrics usually arrive after the track started); the station field takes
   * part in equals, is not exported to the platform session and gets an invisible suffix (appended
   * to any existing station) that alternates with every new payload.
   */
  private fun withLyricInfo(metadata: MediaMetadata): MediaMetadata {
    val mediaId = (activeRemote()?.currentMediaItem ?: super.getCurrentMediaItem())?.mediaId
    val info = lyricInfo?.current(mediaId) ?: return metadata
    val extras =
      Bundle(metadata.extras ?: Bundle()).apply {
        putString(OplusLyricInfo.METADATA_KEY, info.json)
      }
    return metadata
      .buildUpon()
      .setExtras(extras)
      .setStation("${metadata.station ?: ""}${info.stamp}")
      .build()
  }

  private fun playerMediaMetadata(): MediaMetadata =
    activeRemote()?.mediaMetadata ?: super.getMediaMetadata()

  /** Republishes the session metadata after [SessionLyricInfo] changed. */
  fun onLyricInfoChanged() {
    val dispatch = Runnable {
      val metadata = playerMediaMetadata()
      listeners.keys.toList().forEach { it.onMediaMetadataChanged(sessionMetadata(metadata)) }
    }
    if (Looper.myLooper() == applicationLooper) dispatch.run()
    else Handler(applicationLooper).post(dispatch)
  }

  /** Republishes metadata, playback state, and commands when remote control state changes. */
  fun onRemotePlaybackChanged() {
    val dispatch = Runnable {
      lastMappedTimeline = null
      val mappedMeta = mediaMetadata
      val mappedItem = currentMediaItem
      val mappedTimeline = currentTimeline
      val playing = isPlaying
      val state = playbackState
      val cmds = availableCommands
      val events =
        Player.Events(
          FlagSet.Builder()
            .addAll(
              Player.EVENT_MEDIA_METADATA_CHANGED,
              Player.EVENT_MEDIA_ITEM_TRANSITION,
              Player.EVENT_TIMELINE_CHANGED,
              Player.EVENT_PLAY_WHEN_READY_CHANGED,
              Player.EVENT_PLAYBACK_STATE_CHANGED,
              Player.EVENT_IS_PLAYING_CHANGED,
              Player.EVENT_AVAILABLE_COMMANDS_CHANGED,
              Player.EVENT_POSITION_DISCONTINUITY,
            )
            .build(),
        )
      listeners.keys.toList().forEach { delegate ->
        delegate.onAvailableCommandsChanged(cmds)
        delegate.onTimelineChanged(mappedTimeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
        delegate.onMediaItemTransition(mappedItem, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        delegate.onMediaMetadataChanged(mappedMeta)
        delegate.onPlaybackStateChanged(state)
        delegate.onPlayWhenReadyChanged(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
        delegate.onIsPlayingChanged(playing)
        delegate.onEvents(this, events)
      }
    }
    if (Looper.myLooper() == applicationLooper) dispatch.run()
    else Handler(applicationLooper).post(dispatch)
  }

  override fun getCurrentMediaItem(): MediaItem? =
    (activeRemote()?.currentMediaItem ?: super.getCurrentMediaItem())?.withAutomotiveArtworkUri(
      context,
    )

  override fun getMediaItemAt(index: Int): MediaItem {
    val remoteItem = activeRemote()?.currentMediaItem
    val isCurrentRemoteSlot =
      remoteItem != null &&
        ((super.getCurrentTimeline().isEmpty && index == 0) ||
          index == super.getCurrentMediaItemIndex())
    return if (isCurrentRemoteSlot) {
      remoteItem!!.withAutomotiveArtworkUri(context)
    } else {
      super.getMediaItemAt(index).withAutomotiveArtworkUri(context)
    }
  }

  override fun getMediaItemCount(): Int =
    if (activeRemote()?.currentMediaItem != null && super.getMediaItemCount() == 0) 1
    else super.getMediaItemCount()

  override fun getCurrentMediaItemIndex(): Int =
    if (activeRemote()?.currentMediaItem != null && super.getCurrentMediaItemIndex() == C.INDEX_UNSET) 0
    else super.getCurrentMediaItemIndex()

  override fun getCurrentTimeline(): Timeline = mapTimeline(super.getCurrentTimeline())

  override fun getPlayWhenReady(): Boolean = activeRemote()?.isPlaying ?: super.getPlayWhenReady()

  override fun getPlaybackState(): Int =
    if (activeRemote() != null) Player.STATE_READY else super.getPlaybackState()

  override fun isPlaying(): Boolean = activeRemote()?.isPlaying ?: super.isPlaying()

  override fun getDuration(): Long =
    activeRemote()?.let { it.durationMs.takeIf { d -> d > 0 } ?: C.TIME_UNSET }
      ?: super.getDuration()

  override fun getCurrentPosition(): Long = activeRemote()?.positionMs ?: super.getCurrentPosition()

  override fun getContentPosition(): Long = activeRemote()?.positionMs ?: super.getContentPosition()

  override fun getBufferedPosition(): Long =
    activeRemote()?.positionMs ?: super.getBufferedPosition()

  override fun getContentBufferedPosition(): Long =
    activeRemote()?.positionMs ?: super.getContentBufferedPosition()

  override fun getAvailableCommands(): Player.Commands {
    val base = super.getAvailableCommands()
    if (activeRemote() == null) return base
    return base
      .buildUpon()
      .addAll(
        Player.COMMAND_PLAY_PAUSE,
        Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
        Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
        Player.COMMAND_SEEK_BACK,
        Player.COMMAND_SEEK_FORWARD,
        Player.COMMAND_SEEK_TO_PREVIOUS,
        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
        Player.COMMAND_SEEK_TO_NEXT,
        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
        Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
        Player.COMMAND_GET_TIMELINE,
        Player.COMMAND_GET_METADATA,
      )
      .build()
  }

  override fun isCommandAvailable(command: Int): Boolean =
    if (activeRemote() != null) availableCommands.contains(command)
    else super.isCommandAvailable(command)

  override fun hasNextMediaItem(): Boolean =
    if (activeRemote() != null) true else super.hasNextMediaItem()

  override fun hasPreviousMediaItem(): Boolean =
    if (activeRemote() != null) true else super.hasPreviousMediaItem()

  override fun play() {
    activeRemote()?.play() ?: super.play()
  }

  override fun pause() {
    activeRemote()?.pause() ?: super.pause()
  }

  override fun setPlayWhenReady(playWhenReady: Boolean) {
    val remote = activeRemote()
    if (remote != null) {
      if (playWhenReady) remote.play() else remote.pause()
    } else {
      super.setPlayWhenReady(playWhenReady)
    }
  }

  override fun seekTo(positionMs: Long) {
    activeRemote()?.seekTo(positionMs) ?: super.seekTo(positionMs)
  }

  override fun seekToDefaultPosition() {
    activeRemote()?.seekTo(0L) ?: super.seekToDefaultPosition()
  }

  override fun seekBack() {
    val remote = activeRemote()
    if (remote != null) {
      remote.seekTo((remote.positionMs - seekBackIncrement).coerceAtLeast(0L))
    } else {
      super.seekBack()
    }
  }

  override fun seekForward() {
    val remote = activeRemote()
    if (remote != null) {
      val max = remote.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
      remote.seekTo((remote.positionMs + seekForwardIncrement).coerceAtMost(max))
    } else {
      super.seekForward()
    }
  }

  // After a playback error the player is idle, and a skip from Android Auto only
  // moved the position: the next track never started and Auto kept showing the
  // error. Skips from the session restart playback in that case.
  override fun seekToNext() {
    activeRemote()?.next() ?: seekRecoveringFromError { super.seekToNext() }
  }

  override fun seekToNextMediaItem() {
    activeRemote()?.next() ?: seekRecoveringFromError { super.seekToNextMediaItem() }
  }

  override fun seekToPrevious() {
    activeRemote()?.previous() ?: seekRecoveringFromError { super.seekToPrevious() }
  }

  override fun seekToPreviousMediaItem() {
    activeRemote()?.previous() ?: seekRecoveringFromError { super.seekToPreviousMediaItem() }
  }

  override fun seekTo(mediaItemIndex: Int, positionMs: Long) = seekRecoveringFromError {
    super.seekTo(mediaItemIndex, positionMs)
  }

  /** Restarts only when idle because of an error: a stopped player stays stopped. */
  private inline fun seekRecoveringFromError(seek: () -> Unit) {
    val afterError = playbackState == Player.STATE_IDLE && playerError != null
    seek()
    if (afterError && mediaItemCount > 0) {
      prepare()
      play()
    }
  }

  override fun getPlaylistMetadata(): MediaMetadata {
    val metadata = super.getPlaylistMetadata()
    if (metadata.title != null) return metadata
    return metadata.buildUpon().setTitle(context.getString(R.string.queue)).build()
  }

  override fun addListener(listener: Player.Listener) {
    val mapping = MappingListener(listener)
    listeners[listener] = mapping
    super.addListener(mapping)
  }

  override fun removeListener(listener: Player.Listener) {
    listeners.remove(listener)?.let { super.removeListener(it) }
  }

  private fun mapTimeline(timeline: Timeline): Timeline {
    val remote = activeRemote()
    val remoteItem = remote?.currentMediaItem?.withAutomotiveArtworkUri(context)
    val remoteActive = remote != null && remoteItem != null
    val remoteMediaId = remoteItem?.mediaId
    if (timeline.isEmpty) {
      if (!remoteActive) return timeline
      val durationUs = remote!!.durationMs.takeIf { it > 0 }?.let { it * 1000L } ?: C.TIME_UNSET
      return SinglePeriodTimeline(durationUs, true, false, false, null, remoteItem!!)
    }
    if (
      timeline === lastSourceTimeline &&
        lastMappedTimeline != null &&
        lastMappedRemoteActive == remoteActive &&
        lastMappedRemoteMediaId == remoteMediaId
    ) {
      return lastMappedTimeline!!
    }
    val mapped = ArtworkTimeline(timeline, if (remoteActive) remoteItem else null)
    lastSourceTimeline = timeline
    lastMappedTimeline = mapped
    lastMappedRemoteActive = remoteActive
    lastMappedRemoteMediaId = remoteMediaId
    return mapped
  }

  /** Rewrites the artwork of every window's item; mapped items are cached per index. */
  private inner class ArtworkTimeline(
    timeline: Timeline,
    private val activeRemoteItem: MediaItem?,
  ) : ForwardingTimeline(timeline) {
    private val mappedItems = arrayOfNulls<MediaItem>(timeline.windowCount)

    override fun getWindow(
      windowIndex: Int,
      window: Window,
      defaultPositionProjectionUs: Long,
    ): Window {
      super.getWindow(windowIndex, window, defaultPositionProjectionUs)
      if (activeRemoteItem != null && windowIndex == currentWindowIndexSafe()) {
        window.mediaItem = activeRemoteItem
        return window
      }
      val source = window.mediaItem
      val cached = mappedItems[windowIndex]
      window.mediaItem =
        if (cached != null && cached.mediaId == source.mediaId) {
          cached
        } else {
          source.withAutomotiveArtworkUri(context).also { mappedItems[windowIndex] = it }
        }
      return window
    }

    private fun currentWindowIndexSafe(): Int =
      try {
        this@SessionArtworkPlayer.currentMediaItemIndex
      } catch (_: Exception) {
        C.INDEX_UNSET
      }
  }

  /**
   * Media3 copies listener payloads (metadata, timeline) straight into what it sends controllers,
   * so they need the same mapping as the getters.
   *
   * Every callback is forwarded explicitly: Kotlin's `by` delegation does not forward Java default
   * methods, and all of [Player.Listener]'s are defaults, so a delegated listener would silently
   * drop playback-state updates.
   */
  @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
  private inner class MappingListener(private val delegate: Player.Listener) : Player.Listener {
    private fun suppressLocal(): Boolean = activeRemote() != null

    override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
      if (!suppressLocal()) delegate.onMediaMetadataChanged(sessionMetadata(mediaMetadata))
    }

    // Every timeline change must reach the session: source updates carry the
    // duration of a manually chosen track, which Auto needs for its progress bar.
    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
      if (!suppressLocal()) delegate.onTimelineChanged(mapTimeline(timeline), reason)
    }

    override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) =
      delegate.onPlaylistMetadataChanged(playlistMetadata)

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
      if (!suppressLocal()) {
        delegate.onMediaItemTransition(mediaItem?.withAutomotiveArtworkUri(context), reason)
      }
    }

    override fun onEvents(player: Player, events: Player.Events) {
      if (!suppressLocal()) delegate.onEvents(player, events)
    }

    override fun onTracksChanged(tracks: Tracks) = delegate.onTracksChanged(tracks)

    override fun onIsLoadingChanged(isLoading: Boolean) = delegate.onIsLoadingChanged(isLoading)

    override fun onLoadingChanged(isLoading: Boolean) = delegate.onLoadingChanged(isLoading)

    override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
      if (!suppressLocal()) delegate.onAvailableCommandsChanged(availableCommands)
    }

    override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) =
      delegate.onTrackSelectionParametersChanged(parameters)

    override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
      if (!suppressLocal()) delegate.onPlayerStateChanged(playWhenReady, playbackState)
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
      if (!suppressLocal()) delegate.onPlaybackStateChanged(playbackState)
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
      if (!suppressLocal()) delegate.onPlayWhenReadyChanged(playWhenReady, reason)
    }

    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) =
      delegate.onPlaybackSuppressionReasonChanged(playbackSuppressionReason)

    override fun onIsPlayingChanged(isPlaying: Boolean) {
      if (!suppressLocal()) delegate.onIsPlayingChanged(isPlaying)
    }

    override fun onRepeatModeChanged(repeatMode: Int) = delegate.onRepeatModeChanged(repeatMode)

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) =
      delegate.onShuffleModeEnabledChanged(shuffleModeEnabled)

    override fun onPlayerError(error: PlaybackException) = delegate.onPlayerError(error)

    override fun onPlayerErrorChanged(error: PlaybackException?) =
      delegate.onPlayerErrorChanged(error)

    override fun onPositionDiscontinuity(reason: Int) {
      if (!suppressLocal()) delegate.onPositionDiscontinuity(reason)
    }

    override fun onPositionDiscontinuity(
      oldPosition: Player.PositionInfo,
      newPosition: Player.PositionInfo,
      reason: Int,
    ) {
      if (!suppressLocal()) {
        delegate.onPositionDiscontinuity(oldPosition.mapped(), newPosition.mapped(), reason)
      }
    }

    private fun Player.PositionInfo.mapped(): Player.PositionInfo =
      Player.PositionInfo(
        windowUid,
        mediaItemIndex,
        mediaItem?.withAutomotiveArtworkUri(context),
        periodUid,
        periodIndex,
        positionMs,
        contentPositionMs,
        adGroupIndex,
        adIndexInAdGroup,
      )

    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) =
      delegate.onPlaybackParametersChanged(playbackParameters)

    override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) =
      delegate.onSeekBackIncrementChanged(seekBackIncrementMs)

    override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) =
      delegate.onSeekForwardIncrementChanged(seekForwardIncrementMs)

    override fun onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs: Long) =
      delegate.onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs)

    override fun onAudioSessionIdChanged(audioSessionId: Int) =
      delegate.onAudioSessionIdChanged(audioSessionId)

    override fun onAudioAttributesChanged(audioAttributes: AudioAttributes) =
      delegate.onAudioAttributesChanged(audioAttributes)

    override fun onVolumeChanged(volume: Float) = delegate.onVolumeChanged(volume)

    override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) =
      delegate.onSkipSilenceEnabledChanged(skipSilenceEnabled)

    override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) =
      delegate.onDeviceInfoChanged(deviceInfo)

    override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) =
      delegate.onDeviceVolumeChanged(volume, muted)

    override fun onVideoSizeChanged(videoSize: VideoSize) = delegate.onVideoSizeChanged(videoSize)

    override fun onSurfaceSizeChanged(width: Int, height: Int) =
      delegate.onSurfaceSizeChanged(width, height)

    override fun onRenderedFirstFrame() = delegate.onRenderedFirstFrame()

    override fun onCues(cues: List<Cue>) = delegate.onCues(cues)

    override fun onCues(cueGroup: CueGroup) = delegate.onCues(cueGroup)

    override fun onMetadata(metadata: Metadata) = delegate.onMetadata(metadata)

    override fun equals(other: Any?): Boolean =
      other is MappingListener && other.delegate == delegate

    override fun hashCode(): Int = delegate.hashCode()
  }
}
