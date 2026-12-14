package echo.music.iad1tya.playback

sealed interface CutoffDecision {
  data object AllowEnd : CutoffDecision

  data class RecoverPrematureCutoff(val resumePositionMs: Long, val retryAttempt: Int) :
    CutoffDecision
}

class PlaybackCutoffGuard(
  private val thresholdMs: Long = 3000L,
  private val maxRetriesPerTrack: Int = 2,
) {
  private var retryCount = 0
  private var currentMediaId: String? = null

  fun onTrackChanged(mediaId: String?) {
    currentMediaId = mediaId
    retryCount = 0
  }

  /**
   * Evaluates whether a STATE_ENDED transition is genuine or premature. Returns
   * CutoffDecision.AllowEnd if genuine, or CutoffDecision.RecoverPrematureCutoff if premature.
   */
  fun verifyTrackCompletion(
    currentPositionMs: Long,
    canonicalDurationMs: Long,
    playerDurationMs: Long = -1L,
  ): CutoffDecision {
    // If decoder/player duration is known and positive, and the current position has reached it,
    // the stream has genuinely ended according to the media source container/demuxer.
    val safePosition = currentPositionMs.coerceAtLeast(0L)
    if (playerDurationMs > 0L) {
      val playerDiscrepancy = playerDurationMs - safePosition
      if (playerDiscrepancy <= thresholdMs) {
        return CutoffDecision.AllowEnd
      }
    }

    if (canonicalDurationMs <= 0L) return CutoffDecision.AllowEnd

    val discrepancy = canonicalDurationMs - safePosition
    return if (discrepancy > thresholdMs && retryCount < maxRetriesPerTrack) {
      retryCount++
      CutoffDecision.RecoverPrematureCutoff(
        resumePositionMs = safePosition,
        retryAttempt = retryCount,
      )
    } else {
      CutoffDecision.AllowEnd
    }
  }

  fun getRetryCount(): Int = retryCount

  companion object {
    /**
     * The duration to show for the current track: the longer of the catalog (metadata) duration and
     * what the decoder reports. The catalog value guards against a stream that reports a truncated
     * length while buffering; the decoder value wins when the stream is genuinely longer than the
     * catalog entry (e.g. metadata from a shorter version of the song), which otherwise showed the
     * wrong total and flickered between the two.
     */
    fun computeEffectiveDuration(canonicalDurationSeconds: Int?, playerDurationMs: Long): Long {
      val canonicalMs = (canonicalDurationSeconds ?: 0).coerceAtLeast(0) * 1000L
      val playerMs =
        if (playerDurationMs != androidx.media3.common.C.TIME_UNSET && playerDurationMs > 0L)
          playerDurationMs
        else 0L
      return maxOf(canonicalMs, playerMs)
    }

    /**
     * The length to show for what is playing, not the one the end-of-track guard wants.
     *
     * The player knows the item it decoded: once it reports a length, that is what will be heard,
     * and the song's metadata must not win over it. The metadata (seconds, from the app's model) is
     * only the placeholder until then, and the only length for a stream the player cannot measure
     * (a FLAC without a sample count): it can name another edit of the song, or the one shown last.
     * It also arrives stale for a moment after a song change, which is how a bar kept the previous
     * song's length while the position ran on. 0 when neither is known.
     */
    fun computeDisplayDuration(canonicalDurationSeconds: Int?, playerDurationMs: Long): Long {
      if (playerDurationMs > 0L && playerDurationMs != androidx.media3.common.C.TIME_UNSET) {
        return playerDurationMs
      }
      return (canonicalDurationSeconds ?: 0).takeIf { it > 0 }?.toLong()?.times(1000L) ?: 0L
    }
  }
}
