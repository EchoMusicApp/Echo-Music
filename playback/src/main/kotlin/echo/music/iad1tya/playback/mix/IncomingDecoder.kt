package echo.music.iad1tya.playback.mix

import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import java.nio.ByteOrder
import timber.log.Timber

/**
 * Decodes the next song ahead of its blend, on its own thread, from [startMs] on: MediaExtractor
 * and MediaCodec (Opus from YouTube, FLAC from the lossless addon, anything the phone decodes),
 * brought to stereo at [outRate]. The first frame [read] returns is the song's sample at [startMs]
 * exactly. Up to [bufferSeconds] are kept decoded ahead of what the mixer has taken.
 */
class IncomingDecoder(
  private val openSource: () -> MediaDataSource,
  private val startMs: Long,
  private val outRate: Int,
  private val bufferSeconds: Int = 20,
  private val maxSeconds: Int = 120,
) : PcmSource {

  companion object {
    /** AudioFormat.ENCODING_PCM_24BIT_PACKED and ENCODING_PCM_32BIT (API 31; their values). */
    private const val PCM_24BIT_PACKED = 21
    private const val PCM_32BIT = 22

    /**
     * The song from [startMs] for [lengthMs], decoded exactly as the mix decodes it (the same seek,
     * the same timestamps, the first frame the song's sample at [startMs]), stereo interleaved at
     * [rate]. A blend is rendered from these ([BlendRenderer]). Null when fewer than 4 s could be
     * read.
     */
    fun stereo(
      openSource: () -> MediaDataSource,
      startMs: Long,
      lengthMs: Long,
      rate: Int,
      shouldCancel: () -> Boolean = { false },
      /** Told how late the file's audio is against the song's analysis (ms): see AacClock. */
      onLate: (Int) -> Unit = {},
    ): FloatArray? {
      val frames = (lengthMs * rate / 1000).toInt()
      if (frames <= 0) return null
      val seconds = (lengthMs / 1000).toInt() + 2
      val decoder = IncomingDecoder(openSource, startMs.coerceAtLeast(0L), rate, bufferSeconds = seconds, maxSeconds = seconds).start()
      try {
        val out = FloatArray(frames * 2)
        val chunk = FloatArray(4096 * 2)
        var got = 0
        val deadline = android.os.SystemClock.elapsedRealtime() + WINDOW_TIMEOUT_MS
        while (got < frames) {
          if (shouldCancel() || decoder.failed != null) return null
          val n = decoder.read(chunk, minOf(4096, frames - got))
          if (n == 0) {
            if (decoder.finished && decoder.available == 0) break
            if (android.os.SystemClock.elapsedRealtime() > deadline) return null
            Thread.sleep(5)
            continue
          }
          System.arraycopy(chunk, 0, out, got * 2, n * 2)
          got += n
        }
        if (got < rate * 4) return null
        onLate(decoder.lateMs)
        return if (got == frames) out else out.copyOf(got * 2)
      } finally {
        decoder.stop()
      }
    }

    private const val WINDOW_TIMEOUT_MS = 30_000L
  }

  private val lock = Object()
  private val ring = FloatArray(outRate * 2 * bufferSeconds)
  private var readPos = 0L
  private var writePos = 0L

  @Volatile private var stopped = false
  @Volatile var failed: String? = null
    private set
  @Volatile var finished = false
    private set

  /** How late the file's audio is against the song's analysis, once it is open. */
  @Volatile private var lateMs = 0

  /** Frames decoded and waiting. */
  val available: Int
    get() = synchronized(lock) { (writePos - readPos).toInt() }

  private val thread = Thread({ run() }, "MixIncomingDecoder").apply { isDaemon = true }

  fun start(): IncomingDecoder {
    thread.start()
    return this
  }

  fun stop() {
    stopped = true
    synchronized(lock) { lock.notifyAll() }
  }

  override fun read(dst: FloatArray, maxFrames: Int): Int =
    synchronized(lock) {
      val n = minOf(maxFrames.toLong(), writePos - readPos).toInt()
      val cap = ring.size / 2
      for (i in 0 until n) {
        val r = ((readPos + i) % cap).toInt()
        dst[i * 2] = ring[r * 2]
        dst[i * 2 + 1] = ring[r * 2 + 1]
      }
      readPos += n
      if (n > 0) lock.notifyAll()
      n
    }

  private fun push(x: FloatArray, frames: Int) {
    var off = 0
    val cap = ring.size / 2
    while (off < frames && !stopped) {
      synchronized(lock) {
        while (!stopped && writePos - readPos >= cap) lock.wait(50)
        val room = (cap - (writePos - readPos)).toInt()
        val n = minOf(room, frames - off)
        for (i in 0 until n) {
          val w = ((writePos + i) % cap).toInt()
          ring[w * 2] = x[(off + i) * 2]
          ring[w * 2 + 1] = x[(off + i) * 2 + 1]
        }
        writePos += n
        off += n
      }
    }
  }

  private fun run() {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    var source: MediaDataSource? = null
    try {
      source = openSource()
      extractor.setDataSource(source)
      var track = -1
      for (i in 0 until extractor.trackCount) {
        if (extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
          track = i
          break
        }
      }
      check(track >= 0) { "no audio track" }
      extractor.selectTrack(track)
      val format = extractor.getTrackFormat(track)
      lateMs = echo.music.iad1tya.playback.audio.AacClock.lateMs(format) ?: 0
      val startUs = startMs * 1000
      extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
      // A file without a seek index lands back at its start: walk the compressed samples, without
      // decoding them, to just before the start (decoding the whole song first takes too long).
      if (extractor.sampleTime in 0 until startUs - 3_000_000) {
        while (extractor.sampleTime in 0 until startUs - 500_000) {
          if (!extractor.advance() || stopped) break
        }
      }
      val mime = format.getString(MediaFormat.KEY_MIME)!!
      codec = MediaCodec.createDecoderByType(mime)
      // Float out of a real decoder. Not on a PCM file (a WAV: the "raw" decoder only passes its
      // samples on): there the key says what the INPUT is, and a 16-bit file declared float was read
      // as noise. The 17:48 blend into such a download had no beat in it and played the next song
      // as silence for seconds.
      if (Build.VERSION.SDK_INT >= 24 && mime != MediaFormat.MIMETYPE_AUDIO_RAW) {
        format.setInteger(MediaFormat.KEY_PCM_ENCODING, android.media.AudioFormat.ENCODING_PCM_FLOAT)
      }
      codec.configure(format, null, null, 0)
      codec.start()

      val info = MediaCodec.BufferInfo()
      var inputDone = false
      var resampler: Resampler? = null
      var rate = 0
      var channels = 0
      var float = false
      var encoding = android.media.AudioFormat.ENCODING_PCM_16BIT
      var skipped = false
      val endUs = startUs + maxSeconds * 1_000_000L
      var decodedUs = 0L
      while (!stopped) {
        if (!inputDone) {
          val inIndex = codec.dequeueInputBuffer(5_000)
          if (inIndex >= 0) {
            val buf = codec.getInputBuffer(inIndex)!!
            val size = extractor.readSampleData(buf, 0)
            if (size < 0 || extractor.sampleTime > endUs) {
              codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
              inputDone = true
            } else {
              codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
              extractor.advance()
            }
          }
        }
        val outIndex = codec.dequeueOutputBuffer(info, 5_000)
        if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED || (outIndex >= 0 && rate == 0)) {
          val f = codec.outputFormat
          rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
          channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
          encoding =
            if (Build.VERSION.SDK_INT >= 24 && f.containsKey(MediaFormat.KEY_PCM_ENCODING)) f.getInteger(MediaFormat.KEY_PCM_ENCODING)
            else android.media.AudioFormat.ENCODING_PCM_16BIT
          float = encoding == android.media.AudioFormat.ENCODING_PCM_FLOAT
          resampler = Resampler(rate, outRate, 2)
        }
        if (outIndex < 0) continue
        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
          codec.releaseOutputBuffer(outIndex, false)
          break
        }
        val buf = codec.getOutputBuffer(outIndex)!!
        buf.position(info.offset)
        buf.limit(info.offset + info.size)
        buf.order(ByteOrder.nativeOrder())
        // A WAV passed through as it is can be 8, 24 or 32-bit as well.
        val bytes =
          when (encoding) {
            android.media.AudioFormat.ENCODING_PCM_FLOAT, PCM_32BIT -> 4
            PCM_24BIT_PACKED -> 3
            android.media.AudioFormat.ENCODING_PCM_8BIT -> 1
            else -> 2
          }
        val frames = info.size / (channels * bytes)
        val stereo = FloatArray(frames * 2)
        if (!float && bytes != 2) {
          fun sample(i: Int): Float {
            val at = info.offset + i * bytes
            return when (bytes) {
              1 -> ((buf.get(at).toInt() and 0xff) - 128) / 128f
              3 -> ((buf.get(at).toInt() and 0xff) or ((buf.get(at + 1).toInt() and 0xff) shl 8) or (buf.get(at + 2).toInt() shl 16)) / 8_388_608f
              else -> buf.getInt(at) / 2_147_483_648f
            }
          }
          for (i in 0 until frames) {
            val l = sample(i * channels)
            stereo[i * 2] = l
            stereo[i * 2 + 1] = if (channels > 1) sample(i * channels + 1) else l
          }
        } else if (float) {
          val fb = buf.asFloatBuffer()
          for (i in 0 until frames) {
            val l = fb.get(i * channels)
            stereo[i * 2] = l
            stereo[i * 2 + 1] = if (channels > 1) fb.get(i * channels + 1) else l
          }
        } else {
          val sb = buf.asShortBuffer()
          for (i in 0 until frames) {
            val l = sb.get(i * channels) / 32768f
            stereo[i * 2] = l
            stereo[i * 2 + 1] = if (channels > 1) sb.get(i * channels + 1) / 32768f else l
          }
        }
        codec.releaseOutputBuffer(outIndex, false)
        // Drop what comes before the start exactly: the seek lands on the sync sample before it.
        var from = 0
        if (!skipped) {
          val skip = ((startUs - info.presentationTimeUs) * rate / 1_000_000L).toInt()
          if (skip >= frames) continue
          from = skip.coerceAtLeast(0)
          skipped = true
        }
        val out = resampler!!.process(stereo, from * 2, frames - from)
        push(out, out.size / 2)
        decodedUs += (frames - from) * 1_000_000L / rate
      }
      finished = true
    } catch (e: Exception) {
      failed = e.message ?: e.javaClass.simpleName
      Timber.tag("Automix").w(e, "Next song decode failed")
      MixDiagLog.log("codec", "mix decode failed: ${MixDiagLog.codecText(e)}")
    } finally {
      runCatching { codec?.stop() }
      runCatching { codec?.release() }
      runCatching { extractor.release() }
      runCatching { source?.close() }
    }
  }
}
