package echo.music.iad1tya.data.sources.extra

/**
 * What a probe of Monochrome's stream endpoint proved about the source.
 *
 * Monochrome's search API answers anonymously, but since December 2026 the stream endpoint
 * (`/track/<id>`) answers `401 {"error":"SESSION_REQUIRED"}` unless the request carries a
 * Monochrome session. Search working is therefore no evidence that a track can be played, which is
 * why the reachability test probes the stream itself.
 */
internal enum class MonochromeStreamAccess {
  /** Audio bytes came back, so a lossless stream is playable. */
  Available,

  /** The endpoint answered 401/403: it wants a Monochrome session, so no stream is coming. */
  SessionRequired,

  /** Anything else: the host is down, blocking us, or serving something unexpected. */
  Unreachable,
}

/** @param httpCode the stream probe's status, or null when the request never got an answer. */
internal fun classifyMonochromeProbe(httpCode: Int?): MonochromeStreamAccess =
  when (httpCode) {
    null -> MonochromeStreamAccess.Unreachable
    in 200..299 -> MonochromeStreamAccess.Available
    401,
    403 -> MonochromeStreamAccess.SessionRequired
    else -> MonochromeStreamAccess.Unreachable
  }

/** The line "Test Extra Sources" shows for Monochrome, saying what the probe proved. */
internal fun monochromeStatus(access: MonochromeStreamAccess, httpCode: Int? = null): String =
  when (access) {
    MonochromeStreamAccess.Available -> "Monochrome reachable (Lossless FLAC)"
    MonochromeStreamAccess.SessionRequired ->
      "Monochrome search works, but its stream endpoint wants a Monochrome session " +
        "(HTTP ${httpCode ?: 401}), so FLAC falls back to the next source"
    MonochromeStreamAccess.Unreachable ->
      "Monochrome: ${httpCode?.let { "HTTP $it" } ?: "no response"}"
  }

/**
 * Remembers a probe that came back "session required" so the source is skipped instead of costing a
 * search plus a probe on every song while it is gated.
 */
internal class MonochromeStreamGate(private val windowMs: Long = DEFAULT_WINDOW_MS) {
  @Volatile private var closedUntilMs = 0L

  /** False while the stream endpoint is known to be gated. */
  fun isOpen(nowMs: Long): Boolean = nowMs >= closedUntilMs

  /** Records what the latest probe proved; anything but a session gate reopens the source. */
  fun record(access: MonochromeStreamAccess, nowMs: Long) {
    closedUntilMs = if (access == MonochromeStreamAccess.SessionRequired) nowMs + windowMs else 0L
  }

  companion object {
    /** Long enough to stop probing every song, short enough to notice the gate lifting. */
    const val DEFAULT_WINDOW_MS = 10 * 60 * 1000L
  }
}
