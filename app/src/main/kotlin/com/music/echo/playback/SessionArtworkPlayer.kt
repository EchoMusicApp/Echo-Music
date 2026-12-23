package echo.music.iad1tya.playback

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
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
import androidx.media3.exoplayer.source.ForwardingTimeline
import echo.music.iad1tya.R
import echo.music.iad1tya.utils.AutomotiveArtwork.withAutomotiveArtworkUri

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
class SessionArtworkPlayer(
  private val context: Context,
  player: Player,
  private val lyricInfo: SessionLyricInfo? = null,
  /** Wraps notification/lock-screen/headset skips so they can fade (see MusicService). */
  private val skipWithFade: ((Boolean, () -> Unit) -> Unit)? = null,
  /** Runs a skip still waiting on its fade-out right away (see MusicService.settlePendingSkip). */
  private val settlePendingSkip: (() -> Unit)? = null,
  /** Shown after the artist in the car ("Lossless · Mix"); null shows the artist alone. */
  private val carTags: (() -> String?)? = null,
) : ForwardingPlayer(player) {

  private val listeners = HashMap<Player.Listener, Player.Listener>()

  /** Last timeline seen and its wrapper, so repeated reads reuse mapped items. */
  private var lastSourceTimeline: Timeline? = null
  private var lastMappedTimeline: Timeline? = null

  override fun getMediaMetadata(): MediaMetadata =
    sessionMetadata(MixDisplay.item?.mediaMetadata ?: super.getMediaMetadata())

  // During a mix the session shows the next song (see [MixDisplay]): its position and length.
  override fun getCurrentPosition(): Long = MixDisplay.item?.let { MixDisplay.positionMs() } ?: super.getCurrentPosition()

  override fun getContentPosition(): Long = MixDisplay.item?.let { MixDisplay.positionMs() } ?: super.getContentPosition()

  override fun getDuration(): Long =
    MixDisplay.item?.mediaMetadata?.durationMs?.takeIf { it > 0 } ?: super.getDuration()

  override fun getContentDuration(): Long =
    MixDisplay.item?.mediaMetadata?.durationMs?.takeIf { it > 0 } ?: super.getContentDuration()

  private val mixDisplayListener = {
    android.os.Handler(android.os.Looper.getMainLooper()).post {
      val metadata = getMediaMetadata()
      listeners.keys.forEach { runCatching { it.onMediaMetadataChanged(metadata) } }
    }
    Unit
  }

  init {
    MixDisplay.addListener(mixDisplayListener)
  }

  /** Stops following [MixDisplay] (the session moved to another player). */
  fun detachMixDisplay() = MixDisplay.removeListener(mixDisplayListener)

  /**
   * ExoPlayer merges the item's metadata with the metadata inside the stream, and Media3 prefers
   * embedded artwork bytes over the artwork URI. Addon streams often embed a cover, so a few
   * seconds into a track the session switched from the item's cover to the stream's: the head unit
   * and cluster redrew it, and an undecodable embedded image left the track with no cover. When the
   * item has its own cover, the stream's is dropped; local files without a URI keep theirs.
   */
  private fun sessionMetadata(metadata: MediaMetadata): MediaMetadata {
    val mapped = withArtworkRetry(withCarTags(withHttpsArtworkExtra(metadata, metadata.withAutomotiveArtworkUri(context))))
    if (mapped.artworkUri == null || mapped.artworkData == null) return withLyricInfo(mapped)
    return withLyricInfo(mapped.buildUpon().setArtworkData(null, null).build())
  }

  /**
   * vivo Origin Player (Atomic Island) reads the cover of a `com.spotify.music` session from this
   * String extra, an https URL, instead of the bitmap. Media3 copies String extras into the
   * platform session metadata; other systems ignore the unknown key.
   */
  private fun withHttpsArtworkExtra(original: MediaMetadata, mapped: MediaMetadata): MediaMetadata {
    val url = original.artworkUri?.toString() ?: return mapped
    if (!url.startsWith("https://")) return mapped
    val extras = Bundle(mapped.extras ?: Bundle()).apply { putString(SPOTIFY_ART_HTTPS_URI, url) }
    return mapped.buildUpon().setExtras(extras).build()
  }

  /**
   * Media3 copies String extras into the platform session metadata, where ColorOS SystemUI reads
   * `lyricInfo`. [MediaMetadata.equals] ignores extras, so the session would not republish an
   * extras-only change (lyrics usually arrive after the track started); the station field takes
   * part in equals, is not exported to the platform session and gets an invisible suffix (appended
   * to any existing station) that alternates with every new payload.
   */
  private fun withLyricInfo(metadata: MediaMetadata): MediaMetadata {
    val info = lyricInfo?.current(super.getCurrentMediaItem()?.mediaId) ?: return metadata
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

  private fun playerMediaMetadata(): MediaMetadata = super.getMediaMetadata()

  /**
   * "Lossless" and "Mix" after the artist, the line the car shows under the title (as Spotify does):
   * the car has no other place for them. The subtitle too, which some head units show instead.
   */
  private fun withCarTags(metadata: MediaMetadata): MediaMetadata {
    val tags = carTags?.invoke()?.takeIf { it.isNotBlank() } ?: return metadata
    val artist = metadata.artist?.toString()?.takeIf { it.isNotBlank() } ?: return metadata
    val builder = metadata.buildUpon().setArtist("$artist · $tags")
    metadata.subtitle?.toString()?.takeIf { it.isNotBlank() }?.let { builder.setSubtitle("$it · $tags") }
    return builder.build()
  }

  /** Bumped by [retryArtwork]: the cover's address the car reads changes, so it is loaded again. */
  @Volatile private var artworkRetry = 0

  private fun withArtworkRetry(metadata: MediaMetadata): MediaMetadata {
    val uri = metadata.artworkUri ?: return metadata
    if (artworkRetry == 0 || uri.scheme != "content") return metadata
    return metadata.buildUpon().setArtworkUri(uri.buildUpon().clearQuery().appendQueryParameter("r", artworkRetry.toString()).build()).build()
  }

  /**
   * The song's cover offered to the car again under a new address, once it is in the cache: after a
   * skip the car's cockpit asked for it before it was there and never asked again ("Flashmob": the
   * full screen had its photo, the cockpit none), while the full screen got it another way.
   */
  fun retryArtwork() {
    artworkRetry++
    refreshMetadata()
  }

  /** Sends the song shown again: what [carTags] adds to it changed (the Mix switched, a lossless stream). */
  fun refreshMetadata() {
    val dispatch = Runnable {
      val metadata = getMediaMetadata()
      listeners.keys.toList().forEach { runCatching { it.onMediaMetadataChanged(metadata) } }
    }
    if (Looper.myLooper() == applicationLooper) dispatch.run()
    else Handler(applicationLooper).post(dispatch)
  }

  /** Republishes the session metadata after [SessionLyricInfo] changed. */
  fun onLyricInfoChanged() {
    val dispatch = Runnable {
      val metadata = playerMediaMetadata()
      listeners.values.toList().forEach { it.onMediaMetadataChanged(metadata) }
    }
    if (Looper.myLooper() == applicationLooper) dispatch.run()
    else Handler(applicationLooper).post(dispatch)
  }

  override fun getCurrentMediaItem(): MediaItem? =
    super.getCurrentMediaItem()?.withAutomotiveArtworkUri(context)

  override fun getMediaItemAt(index: Int): MediaItem =
    super.getMediaItemAt(index).withAutomotiveArtworkUri(context)

  override fun getCurrentTimeline(): Timeline = mapTimeline(super.getCurrentTimeline())

  // After a playback error the player is idle, and a skip from Android Auto only
  // moved the position: the next track never started and Auto kept showing the
  // error. Skips from the session restart playback in that case.
  override fun seekToNext() = withSkipFade(towardNext = true) {
    seekRecoveringFromError { super.seekToNext() }
  }

  override fun seekToNextMediaItem() = withSkipFade(towardNext = true) {
    seekRecoveringFromError { super.seekToNextMediaItem() }
  }

  override fun seekToPrevious() {
    settlePendingSkip?.invoke()
    // Decide now, as the player would, between the previous song and restarting this one: the
    // fade-out's short wait must not change the answer (the position passing the restart point,
    // or the song ending on its own and moving the queue on).
    val unseekableLive = isCurrentMediaItemLive && !isCurrentMediaItemSeekable
    val toPreviousItem =
      hasPreviousMediaItem() && (unseekableLive || currentPosition <= maxSeekToPreviousPosition)
    when {
      // The player ignores these; nothing to fade.
      currentTimeline.isEmpty || isPlayingAd || (unseekableLive && !toPreviousItem) ->
        seekRecoveringFromError { super.seekToPrevious() }
      toPreviousItem -> fadeToPreviousItem()
      else -> {
        // Restart this queue entry, found again after the wait in case the queue was reordered.
        // If it was removed meanwhile, playback has already moved on to another song: leave that.
        val current = currentMediaItemIndex
        val currentUid = wrappedPlayer.windowUidAt(current)
        withSkipFade(towardNext = false) {
          seekRecoveringFromError {
            val index = wrappedPlayer.queueIndexOf(currentUid, current)
            if (index != C.INDEX_UNSET) super.seekTo(index, 0L)
          }
        }
      }
    }
  }

  override fun seekToPreviousMediaItem() {
    settlePendingSkip?.invoke()
    fadeToPreviousItem()
  }

  /**
   * Fades to the previous song, picked now so the wait (the song ending on its own, the queue
   * being edited) can't change where it lands.
   */
  private fun fadeToPreviousItem() {
    val target = previousMediaItemIndex
    // No previous song, or it is this one again (repeat): keep the player's own handling.
    if (target == C.INDEX_UNSET || target == currentMediaItemIndex) {
      withSkipFade(towardNext = false) {
        seekRecoveringFromError { super.seekToPreviousMediaItem() }
      }
      return
    }
    val targetUid = wrappedPlayer.windowUidAt(target)
    withSkipFade(towardNext = false) {
      seekRecoveringFromError {
        val index = wrappedPlayer.queueIndexOf(targetUid, target)
        when {
          index != C.INDEX_UNSET -> super.seekToDefaultPosition(index)
          // That song was removed meanwhile: go to whatever is before the current song now.
          hasPreviousMediaItem() -> super.seekToPreviousMediaItem()
        }
      }
    }
  }

  private fun withSkipFade(towardNext: Boolean, skip: () -> Unit) {
    val wrapper = skipWithFade
    if (wrapper != null) wrapper(towardNext, skip) else skip()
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
    if (timeline.isEmpty) return timeline
    if (timeline === lastSourceTimeline) return lastMappedTimeline ?: timeline
    val mapped = ArtworkTimeline(timeline)
    lastSourceTimeline = timeline
    lastMappedTimeline = mapped
    return mapped
  }

  /** Rewrites the artwork of every window's item; mapped items are cached per index. */
  private inner class ArtworkTimeline(timeline: Timeline) : ForwardingTimeline(timeline) {
    private val mappedItems = arrayOfNulls<MediaItem>(timeline.windowCount)

    override fun getWindow(
      windowIndex: Int,
      window: Window,
      defaultPositionProjectionUs: Long,
    ): Window {
      super.getWindow(windowIndex, window, defaultPositionProjectionUs)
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
    override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) =
      delegate.onMediaMetadataChanged(sessionMetadata(mediaMetadata))

    // Every timeline change must reach the session: source updates carry the
    // duration of a manually chosen track, which Auto needs for its progress bar.
    override fun onTimelineChanged(timeline: Timeline, reason: Int) =
      delegate.onTimelineChanged(mapTimeline(timeline), reason)

    override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) =
      delegate.onPlaylistMetadataChanged(playlistMetadata)

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) =
      delegate.onMediaItemTransition(mediaItem?.withAutomotiveArtworkUri(context), reason)

    override fun onEvents(player: Player, events: Player.Events) = delegate.onEvents(player, events)

    override fun onTracksChanged(tracks: Tracks) = delegate.onTracksChanged(tracks)

    override fun onIsLoadingChanged(isLoading: Boolean) = delegate.onIsLoadingChanged(isLoading)

    override fun onLoadingChanged(isLoading: Boolean) = delegate.onLoadingChanged(isLoading)

    override fun onAvailableCommandsChanged(availableCommands: Player.Commands) =
      delegate.onAvailableCommandsChanged(availableCommands)

    override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) =
      delegate.onTrackSelectionParametersChanged(parameters)

    override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) =
      delegate.onPlayerStateChanged(playWhenReady, playbackState)

    override fun onPlaybackStateChanged(playbackState: Int) =
      delegate.onPlaybackStateChanged(playbackState)

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
      delegate.onPlayWhenReadyChanged(playWhenReady, reason)

    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) =
      delegate.onPlaybackSuppressionReasonChanged(playbackSuppressionReason)

    override fun onIsPlayingChanged(isPlaying: Boolean) = delegate.onIsPlayingChanged(isPlaying)

    override fun onRepeatModeChanged(repeatMode: Int) = delegate.onRepeatModeChanged(repeatMode)

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) =
      delegate.onShuffleModeEnabledChanged(shuffleModeEnabled)

    override fun onPlayerError(error: PlaybackException) = delegate.onPlayerError(error)

    override fun onPlayerErrorChanged(error: PlaybackException?) =
      delegate.onPlayerErrorChanged(error)

    override fun onPositionDiscontinuity(reason: Int) = delegate.onPositionDiscontinuity(reason)

    override fun onPositionDiscontinuity(
      oldPosition: Player.PositionInfo,
      newPosition: Player.PositionInfo,
      reason: Int,
    ) = delegate.onPositionDiscontinuity(oldPosition.mapped(), newPosition.mapped(), reason)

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

  private companion object {
    const val SPOTIFY_ART_HTTPS_URI = "com.spotify.music.extra.ART_HTTPS_URI"
  }
}

/**
 * Where the queue entry [windowUid] is now: [expectedIndex] if it is still there, else wherever it
 * was moved, or [C.INDEX_UNSET] if it was removed. Matching the entry rather than the song keeps
 * the right copy when the same song is in the queue more than once.
 */
internal fun Player.queueIndexOf(windowUid: Any, expectedIndex: Int): Int {
  val timeline = currentTimeline
  val window = Timeline.Window()
  if (
    expectedIndex in 0 until timeline.windowCount &&
      timeline.getWindow(expectedIndex, window).uid == windowUid
  ) {
    return expectedIndex
  }
  for (i in 0 until timeline.windowCount) {
    if (timeline.getWindow(i, window).uid == windowUid) return i
  }
  return C.INDEX_UNSET
}

/** The identity of the queue entry at [index], stable while the queue is reordered. */
internal fun Player.windowUidAt(index: Int): Any =
  currentTimeline.getWindow(index, Timeline.Window()).uid
