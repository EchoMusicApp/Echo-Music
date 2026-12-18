package echo.music.iad1tya.playback.mix

import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import timber.log.Timber

/**
 * Puts the [MixEngine] in the player's audio path, between its decoder and its real audio output.
 *
 * In mix mode (a source with the mix on) every song is converted to one fixed format (48 kHz
 * stereo), so the output never restarts between songs, and passes through the engine: the
 * outgoing song is mixed with the next one decoded ahead, on the output's own sample clock. The
 * output gets its own continuous timeline; positions are mapped back to the songs' for the player.
 *
 * The handover: when the engine is ready, the player is moved to the next song at the engine's
 * sample. That seek would flush the output and silence it while the player gets there; announced
 * with [expectHandover], the flush and pause are not passed on and the engine's own audio keeps
 * the output fed until the player's audio of the next song arrives and is joined on its sample.
 *
 * Off mix mode it is a plain pass-through.
 */
@UnstableApi
class MixAudioSink(private val delegate: AudioSink, val engine: MixEngine) : ForwardingAudioSink(delegate) {

  /** Whether songs are brought to the mix format (takes effect from the next song). */
  @Volatile var mixMode = false

  /** Whether the stream playing now is in the mix format (a mix can be armed on it). */
  @Volatile var isMixFormat = false
    private set

  /** The stream whose songs the engine treats as the outgoing one. */
  @Volatile private var outgoingStream = -1
  @Volatile private var handoverExpected = false

  /**
   * How far ahead of the engine the player's next song is seeked at a hand-over. That seek has to
   * land the player's first buffer of the next song after the engine's own decode, or the blend
   * runs out of audio while the player gets there (heard as a lag right at the hand-over). How
   * long that takes on the phone is not a constant: it includes the player's seek, the new
   * stream's resolution and its decoder, so it is measured at every hand-over.
   */
  @Volatile var handoverLeadMs = DEFAULT_HANDOVER_LEAD_MS
    private set
  /** When the hand-over seek was asked for; 0 once its audio has arrived. */
  private var handoverAskedAt = 0L

  /** Something worth logging happened (the engine's notes, a fallback). */
  var onEvent: ((String) -> Unit)? = null

  private var inRate = 0
  private var inChannels = 0
  private var inEncoding = C.ENCODING_INVALID
  private var resampler: Resampler? = null
  /** Song time (us) of the resampler's output frame 0. */
  private var resamplerBaseUs = Long.MIN_VALUE
  private var streamOffsetUs = 0L
  private var streamId = 0
  private var lastInputEndUs = Long.MIN_VALUE
  private var offsetWarned = false

  private var pendingOut: ByteBuffer? = null
  private var pendingPtsUs = 0L
  /** Continuous timeline of what is written to the real output. */
  private var outputUs = 0L

  // Audio-thread scratch buffers: the decode, resample and mix of every buffer must not allocate
  // (a mix session runs them for the whole queue, and GC pauses on the audio thread are heard).
  private var stereoBuf = FloatArray(0)
  private var resampleBuf = FloatArray(0)
  /** Rotating direct buffers for the output; a buffer still pending is never reused. */
  private val outBufs = arrayOfNulls<ByteBuffer>(3)
  private var outBufNext = 0

  /**
   * Output timeline -> player timeline, one entry per write: (output us, player us, next song us,
   * epoch). The next song's time is known for what the engine plays of it in sample-exact mode;
   * after a handover (a new epoch) the not yet heard output is reported in the next song's time,
   * so the player's clock moves to the next song at once and never runs on the old one's.
   *
   * A primitive ring (no per-write LongArray): the audio thread adds one entry per buffer.
   */
  private val segmentsLock = Any()
  private var segOut = LongArray(16)
  private var segPlayer = LongArray(16)
  private var segNext = LongArray(16)
  private var segEpoch = LongArray(16)
  private var segHead = 0
  private var segCount = 0
  private var epoch = 0L
  /** Stream offset of the song playing since the last handover (the next one's). */
  private var nextOffsetUs = 0L

  private var inHandover = false
  private var handoverStartedAt = 0L
  private var handler: Handler? = null
  private val filler =
    object : Runnable {
      override fun run() = fillDuringHandover()
    }

  /**
   * The volume normalization of the song playing and of the next one (linear), applied here to the
   * player's audio while in the mix format: on the sample where one song takes over from the other.
   * A platform effect changed from outside landed some tenths of a second off, and the volume went
   * up and down at the end of every mix of two songs with different gains.
   */
  @Volatile private var songGain = 1f
  @Volatile private var nextGain = 1f
  private var gainNow = 1f
  /** Frames for which a new gain is taken up at once (a song just started), not eased in. */
  private var quickGainFrames = 0

  fun setSongGain(gain: Float) {
    songGain = gain
  }

  /** The level the render brings the next song to; the player's audio of it goes on at it. */
  fun setNextGain(gain: Float) {
    nextGain = gain
  }

  /** Told when the output enters or leaves the mix format (whose volume is set here). */
  var onMixFormat: (() -> Unit)? = null

  private fun applySongGain(x: FloatArray, frames: Int) {
    val target = songGain
    val step = 1f / (MIX_RATE * if (quickGainFrames > 0) QUICK_GAIN_S else SLOW_GAIN_S)
    // Also with nothing to change: the window is the start of the song, not its first new gain.
    quickGainFrames = (quickGainFrames - frames).coerceAtLeast(0)
    if (gainNow == 1f && target == 1f) return
    for (f in 0 until frames) {
      gainNow += (target - gainNow).coerceIn(-step, step)
      x[f * 2] = amplified(x[f * 2], gainNow)
      x[f * 2 + 1] = amplified(x[f * 2 + 1], gainNow)
    }
  }

  private fun amplified(v: Float, gain: Float): Float = amplifiedSample(v, gain)

  fun markOutgoingStream() {
    outgoingStream = streamId
  }

  /** The next seek is the handover: keep the output going through its flush. */
  fun expectHandover() {
    handoverExpected = true
    handoverAskedAt = android.os.SystemClock.elapsedRealtime()
  }

  /**
   * The player's audio of the next song arrived: how long the seek took, which is how far ahead
   * the next one must land. Smoothed over the last few hand-overs, with a margin so the player is
   * ahead of the engine and never behind it.
   */
  private fun noteHandoverArrival() {
    val askedAt = handoverAskedAt
    if (askedAt == 0L) return
    handoverAskedAt = 0L
    val tookMs = (android.os.SystemClock.elapsedRealtime() - askedAt).coerceAtLeast(0L)
    val wanted =
      (tookMs + HANDOVER_LEAD_MARGIN_MS).coerceIn(MIN_HANDOVER_LEAD_MS, MAX_HANDOVER_LEAD_MS)
    // Toward [wanted] over the last few hand-overs, so one slow seek does not overshoot for good.
    handoverLeadMs = (handoverLeadMs * 3 + wanted) / 4
    onEvent?.invoke("handover: the player's audio arrived after $tookMs ms, the next seek leads by $handoverLeadMs ms")
  }

  override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
    val pcm = MimeTypes.AUDIO_RAW == inputFormat.sampleMimeType
    val supported =
      pcm &&
        inputFormat.channelCount in 1..2 &&
        inputFormat.pcmEncoding in
          setOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT)
    if (!mixMode || !supported) {
      if (isMixFormat) {
        // Leaving the mix format: the output is reconfigured for the song's own format.
        isMixFormat = false
        resetMixState()
        onMixFormat?.invoke()
      }
      super.configure(inputFormat, specifiedBufferSize, outputChannels)
      return
    }
    if (inputFormat.sampleRate != inRate || inputFormat.channelCount != inChannels || inputFormat.pcmEncoding != inEncoding) {
      inRate = inputFormat.sampleRate
      inChannels = inputFormat.channelCount
      inEncoding = inputFormat.pcmEncoding
      resampler = null
      // Which PCM the decoder really hands over (a 24-bit FLAC read as 32-bit, or the reverse,
      // would sound like noise during a mix only: off a mix the song bypasses this sink).
      onEvent?.invoke(
        "mix sink: ${inputFormat.sampleMimeType} ${inRate} Hz ${inChannels} ch pcm ${inEncoding}",
      )
    }
    if (!isMixFormat) {
      super.configure(MIX_FORMAT, 0, null)
      isMixFormat = true
      quickGainFrames = QUICK_GAIN_FRAMES
      onMixFormat?.invoke()
    }
  }

  override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
    // ExoPlayer may tell the same offset again (the same song): only a new one is a new stream,
    // or an armed mix would take its own song for the next one and drop itself.
    val changed = outputStreamOffsetUs != streamOffsetUs
    streamOffsetUs = outputStreamOffsetUs
    nextOffsetUs = outputStreamOffsetUs
    if (changed) {
      streamId++
      quickGainFrames = QUICK_GAIN_FRAMES
      // Only then: the frames it holds belong to the song going on when the same offset comes again.
      resampler = null
    }
    if (!isMixFormat) super.setOutputStreamOffsetUs(outputStreamOffsetUs)
  }

  override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
    if (!isMixFormat) return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    if (handler == null) Looper.myLooper()?.let { handler = Handler(it) }
    pendingOut?.let {
      if (!super.handleBuffer(it, pendingPtsUs, 1)) return false
      pendingOut = null
    }
    if (synchronized(engine) { engine.holdingPlayer }) {
      // The outgoing song's loop: the player waits (this buffer is not taken), the engine plays the
      // loop meanwhile, as fast as the output plays it.
      val played = super.getCurrentPositionUs(false)
      val buffered = if (played == AudioSink.CURRENT_POSITION_NOT_SET) 0L else outputUs - played
      if (buffered < FILL_AHEAD_US) {
        var nextUs: Long? = null
        var heldFrames = 0
        val chunk =
          synchronized(engine) {
            nextUs = engine.incomingPositionFrame?.let { it * 1_000_000L / MIX_RATE }
            val c = engine.processHeldReuse(MIX_RATE / 100)
            heldFrames = engine.lastOutFrames
            c
          }
        if (heldFrames > 0) {
          writeOut(chunk, heldFrames, null, nextUs, limitingNow())
          pendingOut?.let { if (super.handleBuffer(it, pendingPtsUs, 1)) pendingOut = null }
        }
      }
      return false
    }
    if (!buffer.hasRemaining()) return true
    val songUs = presentationTimeUs - streamOffsetUs
    if (songUs > MAX_SONG_US && !offsetWarned) {
      // No stream offset reached this sink: positions would be nonsense, so no mixing.
      offsetWarned = true
      onEvent?.invoke("mix sink: no stream offset (buffer at $presentationTimeUs us): mixing off")
    }
    if (songUs > MAX_SONG_US) {
      synchronized(engine) { if (engine.isActive) engine.reset() }
    }
    val frames = buffer.remaining() / (inChannels * bytesPerSample(inEncoding))
    val stereo = toStereoFloat(buffer, frames)
    buffer.position(buffer.limit())

    // A new resampler at each stream change or jump in time: its frame 0 is this buffer's time.
    if (resampler == null || abs(songUs - lastInputEndUs) > 2_000) {
      resampler = Resampler(inRate, MIX_RATE, 2)
      resamplerBaseUs = songUs
    }
    lastInputEndUs = songUs + frames * 1_000_000L / inRate
    val r = resampler!!
    val firstOutFrame = r.produced
    val needResampled = (if (r.inRate == r.outRate) frames else r.maxOutputFrames(frames)) * 2
    if (resampleBuf.size < needResampled) resampleBuf = FloatArray(needResampled)
    val n = r.processInto(stereo, 0, frames, resampleBuf)
    if (n == 0) return true
    val resampled = resampleBuf
    val firstSongUs = resamplerBaseUs + firstOutFrame * 1_000_000L / MIX_RATE
    // Counted in frames from the resampler's start, so consecutive buffers are exactly contiguous.
    val songFrame = resamplerBaseUs * MIX_RATE / 1_000_000L + firstOutFrame

    var playerUs: Long? = firstSongUs + streamOffsetUs
    // The next song's sample this output starts with, while the engine plays it sample-exact.
    var nextSongUs: Long? = null
    // Whether two songs may sound together in this buffer (the blend and what follows it): only
    // then can the sum pass full scale and need the limiter. A single song passes as it is.
    var limiting = false
    var mixedFrames = n
    val mixed =
      synchronized(engine) {
        engine.incomingPositionFrame?.let { nextSongUs = it * 1_000_000L / MIX_RATE }
        val state = engine.state
        val nextSong = engine.isActive && streamId != outgoingStream
        if (nextSong) for (i in 0 until n * 2) resampled[i] = amplified(resampled[i], nextGain)
        else applySongGain(resampled, n)
        when {
          !engine.isActive -> {
            mixedFrames = n
            resampled
          }
          // The outgoing song: before the switch it is mixed; the few buffers it still gives after
          // the switch stand for frames of the engine's own decode of it.
          streamId == outgoingStream -> {
            val out = engine.processOutgoingReuse(resampled, n, songFrame)
            mixedFrames = engine.lastOutFrames
            out
          }
          state == MixEngine.State.SWITCHING || state == MixEngine.State.MIXING -> {
            if (handoverAskedAt != 0L) noteHandoverArrival()
            if (inHandover) endFiller("the player's audio arrived")
            // Ours then the player's, from the next song's sample [nextSongUs] on, continuously.
            if (state == MixEngine.State.SWITCHING) playerUs = nextSongUs?.let { it + streamOffsetUs }
            val out =
              engine.processIncomingReuse(resampled, n, songFrame, starving = handler == null || bufferedUs() < FILL_AHEAD_US / 2)
            mixedFrames = engine.lastOutFrames
            if (engine.state == MixEngine.State.DONE) {
              onEvent?.invoke("handover: ${engine.note}")
              // From this buffer on the output is the player's own audio.
              takeNextGain()
              if (joinOutputUs == null) joinOutputUs = outputUs
            }
            out
          }
          else -> {
            // The player's own audio arrived: the hand-over is done, whatever the engine was doing
            // (it may have played the whole blend by itself). The filler is closed here, not left to
            // run out — timing out was heard as a glitch and a lag at the very end of the blend.
            if (handoverAskedAt != 0L) noteHandoverArrival()
            if (inHandover) endFiller("the player's audio arrived")
            onEvent?.invoke("mix dropped: another stream (${streamId} vs ${outgoingStream}) before the handover, state $state (${engine.note})")
            engine.reset()
            takeNextGain()
            mixedFrames = n
            resampled
          }
        }
      }
    limiting = limitingNow()
    if (mixedFrames <= 0) return true
    writeOut(mixed, mixedFrames, playerUs, nextSongUs, limiting)
    pendingOut?.let {
      if (!super.handleBuffer(it, pendingPtsUs, 1)) return true
      pendingOut = null
    }
    return true
  }

  private fun takeNextGain() {
    songGain = nextGain
    gainNow = nextGain
  }

  /** How much written audio is still to be heard. */
  private fun bufferedUs(): Long {
    val played = super.getCurrentPositionUs(false)
    return if (played == AudioSink.CURRENT_POSITION_NOT_SET) 0L else outputUs - played
  }

  override fun flush() {
    // The handover's seek can flush more than once (the renderer is reset for the new song):
    // every flush until the player's audio of the next song arrives belongs to it.
    if (isMixFormat && inHandover) return
    if (isMixFormat && handoverExpected) {
      // The handover's seek: the output keeps playing the engine's audio meanwhile.
      handoverExpected = false
      resampler = null
      lastInputEndUs = Long.MIN_VALUE
      // What follows is the next song: a new stream (its offset may not even change) and a new
      // epoch for the positions.
      streamId++
      epoch++
      nextOffsetUs = streamOffsetUs
      // At speed 1 the switch is here (otherwise it came with the speed change, just before).
      synchronized(engine) { engine.switchToNext() }
      startFiller()
      return
    }
    if (isMixFormat) {
      synchronized(engine) {
        if (engine.isActive) {
          onEvent?.invoke("mix cancelled by a seek (${engine.state})")
          engine.reset()
        }
      }
    }
    endFiller(null)
    pendingOut = null
    resampler = null
    lastInputEndUs = Long.MIN_VALUE
    synchronized(segmentsLock) { segHead = 0; segCount = 0 }
    quickGainFrames = QUICK_GAIN_FRAMES
    super.flush()
  }

  /**
   * The renderer announces a discontinuity with every new song. The real output answers by draining
   * and restarting its whole effects chain, which was heard as a jump right where the player took
   * over from a blend: here one song goes on into the other, on one timeline, so it is not told.
   */
  override fun handleDiscontinuity() {
    if (!isMixFormat) super.handleDiscontinuity()
  }

  override fun setPlaybackParameters(playbackParameters: androidx.media3.common.PlaybackParameters) {
    // The handover sets the player's speed to the blend's stretch just before its seek: what is
    // written from here on plays at it, so the engine switches here, sample exact.
    if (isMixFormat && handoverExpected) synchronized(engine) { engine.switchToNext() }
    // Set again to what they are, they would restart the effects chain for nothing.
    if (isMixFormat && playbackParameters == super.getPlaybackParameters()) return
    super.setPlaybackParameters(playbackParameters)
  }

  /** Whether the player is being moved to the next song: the output must sound through it. */
  private fun handoverUnderWay(): Boolean =
    isMixFormat &&
      (inHandover ||
        handoverExpected ||
        synchronized(engine) { engine.state == MixEngine.State.SWITCHING })

  /** Whether the hand-over to the next song has started (asked for or under way). */
  val handoverStarted: Boolean
    get() = handoverExpected || handoverUnderWay()

  /** Whether playback itself is paused, told apart from the renderer stopping for a hand-over. */
  @Volatile var pausedByUser = false

  override fun pause() {
    // The handover's seek stops the renderer for a moment (even before its flush): keep sounding.
    if (handoverUnderWay() && !pausedByUser) return
    super.pause()
  }

  override fun play() {
    super.play()
    if (inHandover || switching()) {
      handoverStartedAt = android.os.SystemClock.elapsedRealtime()
      handler?.removeCallbacks(filler)
      handler?.post(filler)
    }
  }

  /**
   * Where the next song is heard now (us of it), while the engine plays it during a mix, for the
   * screen to show it before the player moves to it. Null when not known.
   */
  /** Where (output us) the player's own audio took over from the render; null before. */
  @Volatile private var joinOutputUs: Long? = null

  /** Whether the player's own audio has taken over since the last [clearJoin], heard yet or not. */
  val hasJoined: Boolean
    get() = joinOutputUs != null

  /** Arms [joinHeard] for the next hand-over. */
  fun clearJoin() {
    joinOutputUs = null
  }

  /**
   * Whether the player's own audio, after a render, is what is heard now: the normalization of the
   * next song applies from there (the render had it already), not from the player's switch, which
   * is a second of output earlier.
   */
  fun joinHeard(): Boolean {
    val j = joinOutputUs ?: return false
    val out = super.getCurrentPositionUs(false)
    return out != AudioSink.CURRENT_POSITION_NOT_SET && out >= j
  }

  fun heardNextSongUs(): Long? {
    if (!isMixFormat) return null
    val out = super.getCurrentPositionUs(false)
    if (out == AudioSink.CURRENT_POSITION_NOT_SET) return null
    synchronized(segmentsLock) {
      val cap = segOut.size
      for (i in segCount - 1 downTo 0) {
        val idx = (segHead + i) % cap
        if (segOut[idx] <= out) {
          if (segNext[idx] == UNKNOWN) return null
          return segNext[idx] + (out - segOut[idx])
        }
      }
      return null
    }
  }

  override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
    if (!isMixFormat) return super.getCurrentPositionUs(sourceEnded)
    val out = super.getCurrentPositionUs(sourceEnded)
    if (out == AudioSink.CURRENT_POSITION_NOT_SET) return out
    synchronized(segmentsLock) {
      val cap = segOut.size
      while (segCount > 1 && segOut[(segHead + 1) % cap] <= out) {
        segHead = (segHead + 1) % cap
        segCount--
      }
      if (segCount == 0) return AudioSink.CURRENT_POSITION_NOT_SET
      val idx = segHead
      if (segOut[idx] > out) return AudioSink.CURRENT_POSITION_NOT_SET
      val since = out - segOut[idx]
      return when {
        // Written in this epoch with the player's own time.
        segEpoch[idx] == epoch && segPlayer[idx] != UNKNOWN -> segPlayer[idx] + since
        // The next song's audio: in its time, once it is the one playing.
        segNext[idx] != UNKNOWN && (segEpoch[idx] < epoch || segPlayer[idx] == UNKNOWN) ->
          nextOffsetUs + segNext[idx] + since
        else -> AudioSink.CURRENT_POSITION_NOT_SET
      }
    }
  }

  override fun hasPendingData(): Boolean =
    if (!isMixFormat) super.hasPendingData()
    else pendingOut != null || inHandover || engine.holdingPlayer || super.hasPendingData()

  override fun isEnded(): Boolean = if (!isMixFormat) super.isEnded() else pendingOut == null && super.isEnded()

  override fun playToEndOfStream() {
    if (isMixFormat) {
      pendingOut?.let { if (super.handleBuffer(it, pendingPtsUs, 1)) pendingOut = null }
      if (pendingOut != null) return
    }
    super.playToEndOfStream()
  }

  override fun reset() {
    // The handover's seek may reset the renderer: the output keeps playing through it.
    if (isMixFormat && (inHandover || handoverExpected)) return
    synchronized(engine) { engine.reset() }
    resetMixState()
    isMixFormat = false
    super.reset()
  }

  // -----------------------------------------------------------------------------------------------

  private fun resetMixState() {
    endFiller(null)
    pendingOut = null
    resampler = null
    lastInputEndUs = Long.MIN_VALUE
    synchronized(segmentsLock) { segHead = 0; segCount = 0 }
    inRate = 0
    inChannels = 0
    inEncoding = C.ENCODING_INVALID
  }

  /**
   * Queues the first [frames] frames of [x] (48 kHz stereo float) for the output; [playerUs] is its
   * first frame's player time, [nextSongUs] its time in the next song when it is the next song's
   * audio.
   */
  private fun writeOut(x: FloatArray, frames: Int, playerUs: Long?, nextSongUs: Long? = null, limit: Boolean = true) {
    if (frames <= 0) return
    val bytes = frames * 4
    var buf: ByteBuffer? = null
    for (k in outBufs.indices) {
      val i = (outBufNext + k) % outBufs.size
      val c = outBufs[i]
      if (c != null && c !== pendingOut) {
        if (c.capacity() < bytes) {
          val nb = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
          outBufs[i] = nb
          buf = nb
        } else {
          buf = c
        }
        outBufNext = (i + 1) % outBufs.size
        break
      }
    }
    if (buf == null) {
      for (i in outBufs.indices) {
        if (outBufs[i] == null) {
          val nb = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
          outBufs[i] = nb
          outBufNext = (i + 1) % outBufs.size
          buf = nb
          break
        }
      }
    }
    val b = buf ?: ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
    b.clear()
    // The limiter only where two songs are summed: on one mastered song alone its knee (0.85) would
    // bend every loud peak of the whole listening, a saturation heard all session long.
    val n = frames * 2
    if (limit) {
      for (i in 0 until n) b.putShort((bend(x[i]).coerceIn(-1f, 1f) * 32767f).toInt().toShort())
    } else {
      for (i in 0 until n) b.putShort((x[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort())
    }
    b.flip()
    synchronized(segmentsLock) {
      if (segCount == segOut.size) growSegments()
      val tail = (segHead + segCount) % segOut.size
      segOut[tail] = outputUs
      segPlayer[tail] = playerUs ?: UNKNOWN
      segNext[tail] = nextSongUs ?: UNKNOWN
      segEpoch[tail] = epoch
      segCount++
    }
    pendingOut = b
    pendingPtsUs = outputUs
    outputUs += frames * 1_000_000L / MIX_RATE
  }

  /** Grows the segment ring, keeping the entries in order from [segHead]. */
  private fun growSegments() {
    val oldSize = segOut.size
    val newSize = oldSize * 2
    val no = LongArray(newSize)
    val np = LongArray(newSize)
    val nn = LongArray(newSize)
    val ne = LongArray(newSize)
    for (i in 0 until segCount) {
      val src = (segHead + i) % oldSize
      no[i] = segOut[src]
      np[i] = segPlayer[src]
      nn[i] = segNext[src]
      ne[i] = segEpoch[src]
    }
    segOut = no
    segPlayer = np
    segNext = nn
    segEpoch = ne
    segHead = 0
  }

  /**
   * Two mastered songs laid over each other sum to ~1.8 of full scale, and the output is signed
   * 16-bit: clamping the sum there saturated every transition ("distorto e glitchato, come
   * saturato, poi normale a fine mix" — the bench keeps its render in float, so it never heard
   * this). Quiet audio passes untouched; above the knee the peak is bent smoothly toward 1.0.
   */
  private fun bend(v: Float): Float {
    val a = abs(v)
    if (a <= LIMIT_KNEE) return v
    val over = (a - LIMIT_KNEE) / (1f - LIMIT_KNEE)
    val bent = LIMIT_KNEE + (1f - LIMIT_KNEE) * kotlin.math.tanh(over)
    return if (v < 0f) -bent else bent
  }

  private fun startFiller() {
    inHandover = true
    handoverStartedAt = android.os.SystemClock.elapsedRealtime()
    handler?.post(filler)
  }

  private fun endFiller(reason: String?) {
    if (!inHandover) return
    inHandover = false
    // With the player's audio here but not joined yet, the output is still fed from the render.
    if (reason == null || !switching()) handler?.removeCallbacks(filler)
    reason?.let { Timber.tag("Automix").d("handover filler ended: %s", it) }
  }

  private fun switching(): Boolean = synchronized(engine) { engine.state == MixEngine.State.SWITCHING }

  /**
   * Whether the output goes through the sink's own limiter: only where two songs are summed and no
   * render (already limited by its own gain envelope) is playing. The filler during a hand-over
   * writes the render's tail too, so it asks the same question.
   */
  private fun limitingNow(): Boolean =
    synchronized(engine) { engine.state in MIXED_STATES && !engine.limitedAhead }

  private fun fillDuringHandover() {
    if (!inHandover && !switching()) return
    if (pausedByUser) {
      // Paused in the middle of a hand-over: it goes on from here with play.
      super.pause()
      return
    }
    if (android.os.SystemClock.elapsedRealtime() - handoverStartedAt > MAX_FILL_MS) {
      onEvent?.invoke("handover: the player took too long, mix dropped")
      synchronized(engine) { engine.reset() }
      endFiller(null)
      return
    }
    try {
      pendingOut?.let {
        if (super.handleBuffer(it, pendingPtsUs, 1)) pendingOut = null
      }
      val played = super.getCurrentPositionUs(false)
      val buffered = if (played == AudioSink.CURRENT_POSITION_NOT_SET) 0L else outputUs - played
      if (pendingOut == null && buffered < FILL_AHEAD_US) {
        var nextUs: Long? = null
        var fillFrames = 0
        val chunk =
          synchronized(engine) {
            nextUs = engine.incomingPositionFrame?.let { it * 1_000_000L / MIX_RATE }
            val c = engine.fillReuse(MIX_RATE / 100)
            fillFrames = engine.lastOutFrames
            c
          }
        if (fillFrames > 0) writeOut(chunk, fillFrames, null, nextUs, limitingNow())
        pendingOut?.let { if (super.handleBuffer(it, pendingPtsUs, 1)) pendingOut = null }
      }
    } catch (e: Exception) {
      Timber.tag("Automix").w(e, "handover filler failed")
    }
    handler?.postDelayed(filler, 5)
  }

  private fun bytesPerSample(encoding: Int) =
    when (encoding) {
      C.ENCODING_PCM_16BIT -> 2
      C.ENCODING_PCM_24BIT -> 3
      else -> 4
    }

  private fun toStereoFloat(buffer: ByteBuffer, frames: Int): FloatArray {
    val need = frames * 2
    if (stereoBuf.size < need) stereoBuf = FloatArray(need)
    val out = stereoBuf
    // Order is a view setting on this buffer (no copy): the whole buffer is consumed here.
    val b = buffer.order(ByteOrder.LITTLE_ENDIAN)
    for (f in 0 until frames) {
      for (c in 0 until inChannels) {
        val v =
          when (inEncoding) {
            C.ENCODING_PCM_16BIT -> b.short / 32768f
            C.ENCODING_PCM_FLOAT -> b.float
            C.ENCODING_PCM_24BIT -> {
              val lo = b.get().toInt() and 0xFF
              val mid = b.get().toInt() and 0xFF
              val hi = b.get().toInt()
              ((hi shl 16) or (mid shl 8) or lo) / 8_388_608f
            }
            else -> b.int / 2_147_483_648f
          }
        out[f * 2 + c] = v
      }
      if (inChannels == 1) out[f * 2 + 1] = out[f * 2]
    }
    return out
  }

  companion object {
    const val MIX_RATE = 48_000
    private const val UNKNOWN = Long.MIN_VALUE
    /** The lead the first hand-over of a session uses, before one is measured. */
    private const val DEFAULT_HANDOVER_LEAD_MS = 150L
    private const val MIN_HANDOVER_LEAD_MS = 150L
    /** A player taking seconds to get to the next song: the blend cannot wait longer than this. */
    private const val MAX_HANDOVER_LEAD_MS = 2_000L
    /** How far ahead of the measured arrival the player is kept, so it is never behind. */
    private const val HANDOVER_LEAD_MARGIN_MS = 80L
    /** The engine's states in which both songs can sound. */
    private val MIXED_STATES =
      setOf(MixEngine.State.BLENDING, MixEngine.State.EASING, MixEngine.State.READY, MixEngine.State.SWITCHING, MixEngine.State.MIXING)
    private const val FILL_AHEAD_US = 150_000L
    /** Full scale of gain change: in 20 ms for a song just started, in 2 s in the middle of one. */
    private const val QUICK_GAIN_S = 0.02f
    private const val SLOW_GAIN_S = 2f
    private const val QUICK_GAIN_FRAMES = 2 * 48_000
    private const val MAX_FILL_MS = 3_000L
    /** No song is a day long: a position past this means the stream offset is missing. */
    private const val MAX_SONG_US = 86_400_000_000L
    val MIX_FORMAT: Format =
      Format.Builder()
        .setSampleMimeType(MimeTypes.AUDIO_RAW)
        .setPcmEncoding(C.ENCODING_PCM_16BIT)
        .setChannelCount(2)
        .setSampleRate(MIX_RATE)
        .build()
  }
}

/** Below this a sample passes untouched; above it the soft bend applies (a raised song, or the output limiter). */
internal const val LIMIT_KNEE = 0.85f

/**
 * One song's samples at its normalization [gain] (linear): linear up to full scale, and above unity
 * bent smoothly so a raised song stays under full scale sample by sample. The mix sink applies it
 * to the player's own audio and the render to the rendered songs (see [BlendRenderer]), so a solo
 * song sounds the same on either side of a join.
 */
internal fun amplifiedSample(v: Float, gain: Float): Float {
  // Past full scale (a float decoder's overshoot) the sample is clamped here too: the law then
  // meets the bend branch at unity instead of stepping, and never leaves the output above full scale.
  if (gain <= 1f) return v.coerceIn(-1f, 1f) * gain
  val x = v * gain
  val a = abs(x)
  // A gain ramp crossing 1.0 must not step the waveform: above unity the knee moves from full
  // scale (linear) to LIMIT_KNEE over a short window. Moving the knee rather than mixing the
  // linear and bent outputs keeps the result below full scale for every input.
  val w = ((gain - 1f) / GAIN_BEND_WINDOW).coerceAtMost(1f)
  val knee = 1f - w * (1f - LIMIT_KNEE)
  if (a <= knee) return x
  val over = (a - knee) / (1f - knee)
  val bent = knee + (1f - knee) * kotlin.math.tanh(over)
  return if (x < 0f) -bent else bent
}

/** Gain above unity over which [amplifiedSample] moves its knee from full scale to [LIMIT_KNEE]. */
private const val GAIN_BEND_WINDOW = 0.05f
