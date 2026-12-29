package echo.music.iad1tya.playback.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import java.nio.ByteOrder
import java.util.ArrayDeque
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Decodes a song handing the codec many packets at a time and taking [BATCH_MS] of audio back at
 * once (Android 15 and up). One packet a turn, every turn costs about 2.5 ms whatever it holds, and
 * an Opus packet holds 20 ms: measured on a Pixel 9 Pro, 137 s of Opus took 16 s that way and 6 s
 * in batches, with the same samples.
 */
@android.annotation.TargetApi(35)
internal object BatchedDecoder {
  enum class Outcome {
    /** Decoded to the end. */
    DONE,
    /** Cancelled, or failed after some audio was handed over. */
    STOPPED,
    /** Failed before any audio was handed over: another decode can take over from the start. */
    NOT_STARTED,
  }

  private const val BATCH_MS = 200
  private const val INPUT_BYTES = 64 * 1024
  private const val MAX_PACKETS = 64
  private const val STALL_MS = 15_000L

  /** [onChunk] gets mono audio, its rate and its presentation time, never after this returned. */
  fun decode(
    extractor: MediaExtractor,
    format: MediaFormat,
    shouldCancel: () -> Boolean,
    log: (String) -> Unit,
    onChunk: (FloatArray, Int, Long) -> Unit,
  ): Outcome {
    val mime = format.getString(MediaFormat.KEY_MIME) ?: return Outcome.NOT_STARTED
    val thread = HandlerThread("mix-decode", Process.getThreadPriority(Process.myTid()))
    val finished = CountDownLatch(1)
    val run = Run(extractor, finished, onChunk)
    var codec: MediaCodec? = null
    var handler: Handler? = null
    try {
      val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
      val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
      val batchBytes = rate * channels * 2 / 1000 * BATCH_MS
      val batched =
        MediaFormat(format).apply {
          setInteger(MediaFormat.KEY_BUFFER_BATCH_MAX_OUTPUT_SIZE, batchBytes)
          setInteger(MediaFormat.KEY_BUFFER_BATCH_THRESHOLD_OUTPUT_SIZE, batchBytes * 3 / 4)
          setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, INPUT_BYTES)
        }
      thread.start()
      codec = MediaCodec.createDecoderByType(mime)
      handler = Handler(thread.looper)
      codec.setCallback(run, handler)
      codec.configure(batched, null, null, 0)
      codec.start()
      var lastChunks = -1
      var lastMoveAt = System.nanoTime()
      while (!finished.await(100, TimeUnit.MILLISECONDS)) {
        if (shouldCancel()) {
          run.cancelled = true
          break
        }
        if (run.chunks != lastChunks) {
          lastChunks = run.chunks
          lastMoveAt = System.nanoTime()
        } else if ((System.nanoTime() - lastMoveAt) / 1_000_000 > STALL_MS) {
          run.error = "no audio for ${STALL_MS / 1000} s"
          break
        }
      }
    } catch (e: Exception) {
      run.error = e.toString()
    } finally {
      // Closed on the callbacks' own thread, so never while one of them is using a buffer: released
      // from here in the middle of a read, its memory was gone and the app crashed.
      run.stopped = true
      val open = codec
      if (open != null) {
        val close = {
          runCatching { open.stop() }
          runCatching { open.release() }
          Unit
        }
        val closed = CountDownLatch(1)
        val posted = handler?.post { close(); closed.countDown() } ?: false
        if (posted) closed.await() else close()
      }
      // And none may still be handing audio over once this returns.
      if (thread.isAlive) {
        thread.quit()
        thread.join()
      }
    }
    run.error?.let { log("batched decode of $mime stopped after ${run.chunks} chunks: $it") }
    return when {
      run.cancelled -> Outcome.STOPPED
      run.error == null -> Outcome.DONE
      run.chunks == 0 -> Outcome.NOT_STARTED
      else -> Outcome.STOPPED
    }
  }

  private class Run(
    private val extractor: MediaExtractor,
    private val finished: CountDownLatch,
    private val onChunk: (FloatArray, Int, Long) -> Unit,
  ) : MediaCodec.Callback() {
    @Volatile var stopped = false
    @Volatile var cancelled = false
    @Volatile var error: String? = null
    @Volatile var chunks = 0
    private var inputDone = false

    private fun guarded(block: () -> Unit) {
      if (stopped) return
      try {
        block()
      } catch (e: Exception) {
        if (!stopped) {
          error = e.toString()
          finished.countDown()
        }
      }
    }

    override fun onInputBufferAvailable(codec: MediaCodec, index: Int) = guarded {
      if (inputDone) return@guarded
      val buffer = codec.getInputBuffer(index)!!
      val packets = ArrayDeque<MediaCodec.BufferInfo>()
      var at = 0
      while (packets.size < MAX_PACKETS) {
        val next = extractor.sampleSize
        if (next < 0) break
        if (at + next > buffer.capacity()) {
          check(at > 0) { "a packet of $next bytes does not fit" }
          break
        }
        val size = extractor.readSampleData(buffer, at)
        if (size < 0) break
        packets += MediaCodec.BufferInfo().apply { set(at, size, extractor.sampleTime, 0) }
        at += size
        if (!extractor.advance()) break
      }
      if (packets.isEmpty()) {
        codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        inputDone = true
      } else {
        codec.queueInputBuffers(index, packets)
      }
    }

    override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) =
      take(codec, index, info.offset, info.size, info.presentationTimeUs, info.flags)

    override fun onOutputBuffersAvailable(
      codec: MediaCodec,
      index: Int,
      infos: ArrayDeque<MediaCodec.BufferInfo>,
    ) {
      val first = infos.peekFirst()
      take(
        codec,
        index,
        first?.offset ?: 0,
        infos.sumOf { it.size },
        first?.presentationTimeUs ?: 0L,
        infos.fold(0) { flags, info -> flags or info.flags },
      )
    }

    private fun take(codec: MediaCodec, index: Int, offset: Int, size: Int, ptsUs: Long, flags: Int) = guarded {
      if (size > 0) {
        val out = codec.getOutputFormat(index)
        val channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val buf = codec.getOutputBuffer(index)!!
        buf.position(offset)
        buf.limit(offset + size)
        buf.order(ByteOrder.LITTLE_ENDIAN)
        val pcm = ShortArray(size / 2)
        buf.asShortBuffer().get(pcm)
        val mono = FloatArray(pcm.size / channels)
        for (f in mono.indices) {
          var acc = 0f
          for (c in 0 until channels) acc += pcm[f * channels + c] / 32768f
          mono[f] = acc / channels
        }
        onChunk(mono, out.getInteger(MediaFormat.KEY_SAMPLE_RATE), ptsUs)
        chunks++
      }
      codec.releaseOutputBuffer(index, false)
      if (flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) finished.countDown()
    }

    override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
      if (stopped) return
      error = "${e.diagnosticInfo} $e"
      finished.countDown()
    }

    override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) = Unit
  }
}
