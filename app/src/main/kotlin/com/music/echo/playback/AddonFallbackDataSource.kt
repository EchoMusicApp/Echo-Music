package echo.music.iad1tya.playback

import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException
import java.io.InterruptedIOException

internal fun isPacingResponse(e: Throwable?): Boolean {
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
 * stream gets two retries, unnoticed since the FLAC is buffered well ahead, then
 * the player reloads the song from YouTube where it is.
 */
internal class AddonFallbackDataSource(
  private val upstream: DataSource,
  private val host: Host,
  private val sleep: (Long) -> Unit = Thread::sleep,
) : DataSource {
  /** The player's side: what it knows of a song's source, and the move to YouTube. */
  interface Host {
    /** Whether [error] is the addon's own, which YouTube would not share. */
    fun isAddonFailure(mediaId: String, error: IOException): Boolean

    /** Whether the song's last resolved source is the addon. */
    fun playsFromAddon(mediaId: String): Boolean

    /** The addon host answered "too many requests". */
    fun onPacing()

    /** The song now resolves to YouTube; whoever opens it next gets that stream. */
    fun onAddonFailed(mediaId: String, paced: Boolean)

    /** The song is to be reloaded from YouTube where it is. */
    fun onHandOver(mediaId: String, paced: Boolean, reason: String)
  }

  private var spec: DataSpec? = null
  private var position = 0L
  /** Whether this source has opened before: its reader has then chosen the format. */
  private var opened = false
  /** Set once this load has been handed to YouTube: its FLAC bytes cannot be continued. */
  private var abandoned = false

  override fun addTransferListener(transferListener: TransferListener) =
    upstream.addTransferListener(transferListener)

  override fun open(dataSpec: DataSpec): Long {
    if (abandoned) throw IOException("Addon stream handed over to YouTube")
    spec = dataSpec
    position = dataSpec.position
    val length =
      try {
        upstream.open(dataSpec)
      } catch (e: IOException) {
        val mediaId = dataSpec.key
        if (mediaId == null || !host.isAddonFailure(mediaId, e)) throw e
        if (isPacingResponse(e)) host.onPacing()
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
  private fun openInPlace(mediaId: String, dataSpec: DataSpec, error: IOException): Long {
    if (isPacingResponse(error)) {
      // A host pacing us often answers the same request a moment later: a FLAC taking a
      // second longer to start beats playing the song from YouTube.
      pause(0)
      try {
        return upstream.open(dataSpec)
      } catch (retry: IOException) {
        runCatching { upstream.close() }
        if (!host.isAddonFailure(mediaId, retry)) throw retry
        if (isPacingResponse(retry)) host.onPacing()
      }
    }
    Log.i(
      "ExtensionManager",
      "Addon stream of $mediaId failed to open (${error.message}): playing it from YouTube",
    )
    host.onAddonFailed(mediaId, isPacingResponse(error))
    return upstream.open(dataSpec)
  }

  override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
    if (abandoned) throw IOException("Addon stream handed over to YouTube")
    val n =
      try {
        upstream.read(buffer, offset, length)
      } catch (e: IOException) {
        val current = spec ?: throw e
        val mediaId = current.key
        if (mediaId == null || !host.isAddonFailure(mediaId, e)) throw e
        if (isPacingResponse(e)) host.onPacing()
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
    firstError: IOException,
    resumeAt: DataSpec,
    attempt: () -> T,
  ): T {
    var error = firstError
    repeat(RETRIES) { index ->
      pause(index)
      try {
        val result = attempt()
        if (!host.playsFromAddon(mediaId)) {
          runCatching { upstream.close() }
          handOver(mediaId, IOException("Reopened from another source"), resumeAt)
        }
        return result
      } catch (retry: IOException) {
        if (abandoned) throw retry
        runCatching { upstream.close() }
        if (!host.isAddonFailure(mediaId, retry)) throw retry
        if (isPacingResponse(retry)) host.onPacing()
        error = retry
      }
    }
    handOver(mediaId, error, resumeAt)
  }

  private fun handOver(mediaId: String, error: IOException, resumeAt: DataSpec): Nothing {
    abandoned = true
    host.onHandOver(
      mediaId,
      isPacingResponse(error),
      "${error.javaClass.simpleName}: ${error.message} at byte ${resumeAt.position}",
    )
    throw error
  }

  private fun pause(attempt: Int) {
    try {
      sleep(RETRY_MS * (attempt + 1))
    } catch (interrupted: InterruptedException) {
      Thread.currentThread().interrupt()
      throw InterruptedIOException("Canceled while waiting for the addon host")
    }
  }

  override fun getUri(): Uri? = upstream.uri

  override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

  override fun close() = upstream.close()

  companion object {
    /** The wait before the first retry; the second waits twice as long. */
    const val RETRY_MS = 1_000L
    const val RETRIES = 2
  }
}
