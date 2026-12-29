package echo.music.iad1tya.playback.mix

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Analysis ahead of playback for a Mix: the songs still to come are analyzed in the background, one
 * at a time and the next one first, so every transition finds both songs' beat grid, key, phrases
 * and voices ready (stored with the analysis, so a song is analyzed once).
 *
 * It spares the battery and cellular data: under thermal pressure look-ahead pauses; on low battery
 * or Battery Saver only the next song is analyzed; on metered networks the next [METERED_AHEAD];
 * and while unplugged on Wi-Fi the next [UNPLUGGED_AHEAD] (checked again every [RECHECK_MS], or on
 * [wake]). A song that fails is tried [MAX_TRIES] times a session.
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
  /** Optional pause predicate (e.g. while an immediate playback track analyzes ahead). */
  private val paused: () -> Boolean = { false },
  /** Optional cooling pause (ms) between consecutive look-ahead analyses given latest [Limits]. */
  private val interTrackDelayMs: (Limits) -> Long = { 0L },
  /** Optional predicate to skip charging a failure retry when an external preemption occurred. */
  private val shouldCountFailure: (String) -> Boolean = { true },
  /** Whether a song's analysis, though ready, still has its tempo to be read (seconds, not a minute). */
  private val refinable: suspend (String) -> Boolean = { false },
) {
  data class Limits(
    val lowBattery: Boolean = false,
    val dataSaver: Boolean = false,
    val metered: Boolean = false,
    val plugged: Boolean = false,
    val thermalThrottled: Boolean = false,
    val memoryConstrained: Boolean = false,
  ) {
    /**
     * How many upcoming tracks may be pre-analyzed now: bounded on battery, metered networks, low
     * battery, severe thermal pressure, and low OS memory; unbounded while charging unmetered.
     */
    val ahead: Int
      get() =
        when {
          thermalThrottled || memoryConstrained -> 0
          lowBattery -> LOW_BATTERY_AHEAD
          metered -> METERED_AHEAD
          !plugged -> UNPLUGGED_AHEAD
          else -> Int.MAX_VALUE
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
  @Volatile private var progressDirty = false
  private val wakeUp = Channel<Unit>(Channel.CONFLATED)
  private val ready = HashSet<String>()
  private val tries = HashMap<String, Int>()
  /** Songs whose analysis has nothing left to be read, and the times it was tried. */
  private val settled = HashSet<String>()
  private val refineTries = HashMap<String, Int>()
  private val failedAt = HashMap<String, Long>()
  private var lastProgress: String? = null

  /** The songs still to come, in play order, the next one first. */
  fun setUpcoming(ids: List<String>) {
    val distinct = ids.distinct()
    if (distinct == upcoming) return
    upcoming = distinct
    progressDirty = true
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
    wakeUp.trySend(Unit)
  }

  /**
   * Set while a transition is being prepared or running: the analysis (a neural beat tracker and a
   * decode of megabytes) starves the audio path, and an underrun is heard as a glitch right in the
   * blend. No song is started; the one under way waits where it is and goes on afterwards.
   */
  @Volatile
  var suspended = false
    set(value) {
      field = value
      if (!value) wakeUp.trySend(Unit)
    }

  /**
   * Set while nothing plays (paused, stopped): no song is started, so the phone is not fetching and
   * decoding in the background once the user has stopped listening, on the charger neither. It
   * resumes on play.
   */
  @Volatile
  var idle = false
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
        settled.clear()
      }
      val id = nextToAnalyze()
      if (id == null) {
        withTimeoutOrNull(RECHECK_MS) { wakeUp.receive() }
        continue
      }
      // The queue sheet shows the bar as soon as the look-ahead starts, not once the first song is
      // done: that takes a minute on the phone, and Mix looked as if it had not started at all.
      if (_progress.value.total != upcoming.size) progress()
      val ok = runCatching {
        analyze(id)
      }
        .getOrElse { e ->
          if (e is kotlinx.coroutines.CancellationException) throw e
          false
        }
      // Consume per-attempt failure/preemption tracking regardless of pause state so stale
      // exemption marks never leak.
      val countFailure = shouldCountFailure(id)
      if (ok) {
        ready += id
        if (countFailure) refineTries[id] = (refineTries[id] ?: 0) + 1
      } else if (suspended) {
        // Put off for a blend, not failed: it is the first one again when that is over.
        continue
      } else if (!paused() && countFailure) {
        tries[id] = (tries[id] ?: 0) + 1
        failedAt[id] = now()
        log("analysis queue: $id failed (try ${tries[id]} of $MAX_TRIES)")
      }
      val lim = progress()
      val cooldown = interTrackDelayMs(lim)
      if (cooldown > 0L && !idle && !suspended && !paused()) {
        // Drain any wake queued while analyze() ran so timeline churn doesn't skip battery cooling;
        // still allow wakes that switch to a zero-delay policy (e.g. charger plugged in) to exit
        // early.
        wakeUp.tryReceive()
        withTimeoutOrNull(cooldown) {
          while (!idle && !suspended && !paused()) {
            wakeUp.receive()
            if (interTrackDelayMs(limits()) <= 0L) break
          }
        }
      }
    }
  }

  /** The first song to come, within the limits, not analyzed yet and not given up on. */
  internal suspend fun nextToAnalyze(): String? {
    if (progressDirty || _progress.value.total != upcoming.size) progress()
    // A transition is being prepared/running or an immediate pair track is busy: look-ahead waits.
    if (suspended || paused() || idle) return null
    val list = upcoming
    val allowed = list.take(limits().ahead)
    for (id in allowed) {
      if (id in ready || isReady(id)) {
        ready += id
        if (hasMoreToRead(id)) return id
        continue
      }
      if ((tries[id] ?: 0) >= MAX_TRIES) {
        // A dropped connection, a fetch cut short or a song that took too long must not keep it
        // unanalyzed for the whole session: after the cooldown it is tried again.
        if (now() - (failedAt[id] ?: 0L) < RETRY_AFTER_MS) continue
        tries[id] = 0
      }
      return id
    }
    progress()
    return null
  }

  private suspend fun hasMoreToRead(id: String): Boolean {
    if (id in settled) return false
    if ((refineTries[id] ?: 0) < MAX_TRIES && refinable(id)) return true
    settled += id
    return false
  }

  private suspend fun progress(): Limits {
    progressDirty = false
    val list = upcoming
    // Counted against the stored analyses, not just this session's: the screen's "N of M" must say
    // how much of the queue is analysed, and a song analysed in a previous session is analysed.
    var readyNow = 0
    for (id in list) {
      if (id in ready || isReady(id)) {
        ready += id
        readyNow++
      }
    }
    _progress.value = Progress(readyNow, list.size)
    val lim = limits()
    val limitNote =
      when {
        lim.thermalThrottled -> " (thermal pause)"
        lim.memoryConstrained -> " (low memory pause)"
        lim.lowBattery -> " (low battery: ${lim.ahead} ahead)"
        lim.metered && list.size > lim.ahead -> " (metered: ${lim.ahead} ahead)"
        !lim.plugged && list.size > lim.ahead -> " (on battery: ${lim.ahead} ahead)"
        else -> ""
      }
    val line = "analysis queue: $readyNow/${list.size} ready$limitNote"
    if (line != lastProgress) {
      lastProgress = line
      log(line)
    }
    return lim
  }

  companion object {
    const val LOW_BATTERY_AHEAD = 1
    /**
     * As many as the next song is chosen from: with 8, in the car, the queue stood still with 70
     * songs to go and the choice was always among the same few. About 1 MB a song, fetched once.
     */
    const val METERED_AHEAD = 20
    const val UNPLUGGED_AHEAD = 20
    const val MAX_TRIES = 2
    const val RECHECK_MS = 60_000L
    /**
     * How long a song that failed waits before it is tried again (still once per session rounds).
     */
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
