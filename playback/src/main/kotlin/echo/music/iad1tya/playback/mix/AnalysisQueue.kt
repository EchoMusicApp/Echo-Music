package echo.music.iad1tya.playback.mix

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Analysis ahead of playback for a Mix: the songs still to come are analyzed in the background,
 * one at a time and the next one first, so every transition finds both songs' beat grid, key,
 * phrases and voices ready (stored with the analysis, so a song is analyzed once).
 *
 * It spares the phone: on low battery or with data saver on only the next song is analyzed, on a
 * metered network the next [METERED_AHEAD]; the rest waits for the limits to lift (checked again
 * every [RECHECK_MS], or at once on [wake]). A song that fails is tried [MAX_TRIES] times a session.
 */
class AnalysisQueue(
  /** Whether a song already has a current analysis stored. */
  private val isReady: suspend (String) -> Boolean,
  /** Analyzes a song (fetching it if needed); true once its analysis is stored. */
  private val analyze: suspend (String) -> Boolean,
  private val limits: () -> Limits = { Limits() },
  private val log: (String) -> Unit = {},
  /** Time source: a failure cooldown is measured, and tested, on it. */
  private val now: () -> Long = { System.currentTimeMillis() },
) {
  data class Limits(
    val lowBattery: Boolean = false,
    val dataSaver: Boolean = false,
    val metered: Boolean = false,
  ) {
    /**
     * How many of the songs to come may be analyzed now: the next few even when the phone is
     * charging on an unmetered network, fewer when power or data is short. Analyzing a song decodes
     * megabytes and runs a neural beat tracker for a minute, so pre-analyzing a whole queue drained
     * the battery and starved the audio path even on a charger; the queue moves forward as playback
     * advances and the next songs are analyzed on demand well before they play.
     */
    val ahead: Int
      get() =
        when {
          lowBattery || dataSaver -> LOW_POWER_AHEAD
          metered -> METERED_AHEAD
          else -> UNMETERED_AHEAD
        }
  }

  /** How far the look-ahead has got, for the screen: the songs still to come and those analyzed. */
  data class Progress(val ready: Int, val total: Int) {
    val complete: Boolean
      get() = total == 0 || ready >= total
  }

  private val _progress = kotlinx.coroutines.flow.MutableStateFlow(Progress(0, 0))

  /** The songs analyzed out of those still to come, as a state the screen can collect. */
  val progress: kotlinx.coroutines.flow.StateFlow<Progress> = _progress

  @Volatile private var upcoming: List<String> = emptyList()
  private val wakeUp = Channel<Unit>(Channel.CONFLATED)
  private val ready = HashSet<String>()
  /**
   * Songs looked up and not ready yet: avoids a database lookup per song per queue pass. Read and
   * cleared from caller threads too ([setUpcoming], [wake]), so it must be thread-safe.
   */
  private val notReady: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
  private val tries = HashMap<String, Int>()
  private val failedAt = HashMap<String, Long>()
  /** Attempts cancelled by a blend suspension, deferred even if suspension ends first. */
  private val deferredIds: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
  private var lastProgress: String? = null

  /** The songs still to come, in play order, the next one first. */
  fun setUpcoming(ids: List<String>) {
    val distinct = ids.distinct()
    if (distinct == upcoming) return
    upcoming = distinct
    notReady.clear()
    wakeUp.trySend(Unit)
  }

  /** What counts as analyzed has changed: every song is looked up again. */
  fun forgetReady() {
    readyOutdated = true
    wakeUp.trySend(Unit)
  }

  /** Set from any thread, acted on by the queue's own. */
  @Volatile private var readyOutdated = false

  /** The limits may have changed (charger plugged in, network changed): look again now. */
  fun wake() {
    notReady.clear()
    wakeUp.trySend(Unit)
  }

  /**
   * Set while a transition is being prepared or running: the analysis (a neural beat tracker and a
   * decode of megabytes) starves the audio path, and an underrun is heard as a glitch right in the
   * blend. It resumes where it left off.
   */
  @Volatile var suspended = false
    set(value) {
      field = value
      if (!value) wakeUp.trySend(Unit)
    }

  /**
   * Set while nothing plays (paused, stopped): no song is started, so the phone is not fetching
   * and decoding in the background once the user has stopped listening. It resumes on play.
   */
  @Volatile var idle = false
    set(value) {
      field = value
      if (!value) wakeUp.trySend(Unit)
    }

  /** Runs until cancelled. */
  suspend fun run() {
    while (true) {
      if (readyOutdated) {
        readyOutdated = false
        ready.clear()
        notReady.clear()
      }
      val id = nextToAnalyze()
      if (id == null) {
        withTimeoutOrNull(RECHECK_MS) { wakeUp.receive() }
        continue
      }
      // The queue sheet shows the bar as soon as the look-ahead starts, not once the first song is
      // done: that takes a minute on the phone, and Mix looked as if it had not started at all.
      if (_progress.value.total != upcoming.size) progress()
      val ok = runCatching { analyze(id) }.getOrElse { e ->
        if (e is kotlinx.coroutines.CancellationException) {
          // A blend put the analysis off: the attempt is deferred, not failed.
          if (suspended) {
            deferredIds += id
            false
          } else throw e
        } else false
      }
      if (ok) {
        ready += id
        notReady -= id
      } else if (suspended || deferredIds.remove(id)) {
        // Put off for a blend, not failed: it is the first one again when that is over.
        continue
      } else {
        tries[id] = (tries[id] ?: 0) + 1
        failedAt[id] = now()
      }
      if (!ok) log("analysis queue: $id failed (try ${tries[id]} of $MAX_TRIES)")
      progress()
    }
  }

  /** The first song to come, within the limits, not analyzed yet and not given up on. */
  internal suspend fun nextToAnalyze(): String? {
    // A transition is being prepared or is running: the audio path has the phone to itself.
    if (suspended || idle) return null
    val list = upcoming
    val allowed = list.take(limits().ahead)
    for (id in allowed) {
      if (id in ready) continue
      if ((tries[id] ?: 0) >= MAX_TRIES) {
        // A dropped connection, a fetch cut short or a song that took too long must not keep it
        // unanalyzed for the whole session: after the cooldown it is tried again.
        if (now() - (failedAt[id] ?: 0L) < RETRY_AFTER_MS) continue
        tries[id] = 0
      }
      if (id in notReady) return id
      if (isReady(id)) {
        ready += id
        notReady -= id
        continue
      }
      notReady += id
      return id
    }
    progress()
    return null
  }

  private suspend fun progress() {
    val list = upcoming
    // Counted against the stored analyses, not just this session's: the screen's "N of M" must say
    // how much of the queue is analysed, and a song analysed in a previous session is analysed.
    var readyNow = 0
    for (id in list) {
      if (id in ready) {
        readyNow++
        continue
      }
      if (id in notReady) continue
      if (isReady(id)) {
        ready += id
        readyNow++
      } else {
        notReady += id
      }
    }
    _progress.value = Progress(readyNow, list.size)
    val current = limits()
    val line =
      "analysis queue: $readyNow/${list.size} ready" +
        when {
          current.lowBattery || current.dataSaver -> " (low battery/data saver: next ${current.ahead} only)"
          current.metered -> " (mobile data: next ${current.ahead} only)"
          else -> ""
        }
    if (line != lastProgress) {
      lastProgress = line
      log(line)
    }
  }

  companion object {
    const val MAX_TRIES = 2
    const val RECHECK_MS = 60_000L
    /** On a low battery or with data saver on only the next song is analyzed. */
    const val LOW_POWER_AHEAD = 1
    /** On a metered network the next few songs are analyzed; the rest waits for Wi-Fi. */
    const val METERED_AHEAD = 2
    /**
     * Even charging on Wi-Fi the look-ahead stays finite: the queue moves forward as playback
     * advances, so the next songs are still ready before they play without decoding the whole queue.
     */
    const val UNMETERED_AHEAD = 5
    /** How long a song that failed waits before it is tried again (still once per session rounds). */
    const val RETRY_AFTER_MS = 10 * 60_000L

    /**
     * Whether a stored row counts as a finished analysis. A stored failure (no tempo) never does:
     * it would keep the song out of every analysis for good. A song whose fetch was cut short has
     * its grid already, so it counts.
     */
    fun analysisIsReady(
      analysisVersion: Int,
      bpm: Float,
      currentVersion: Int,
      cutShort: Boolean,
    ): Boolean = bpm > 0f && (analysisVersion >= currentVersion || cutShort)
  }
}
