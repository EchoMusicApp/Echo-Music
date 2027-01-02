package echo.music.iad1tya.playback.mix

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AnalysisQueueTest {

  private class Fake {
    val stored = HashSet<String>()
    val analyzed = ArrayList<String>()
    val failing = HashSet<String>()
    val logs = ArrayList<String>()
    var limits = AnalysisQueue.Limits()
    var running = 0
    var maxRunning = 0
    var nowMs = 0L
    var isPaused = false
    var shouldCount = true
    val rough = HashSet<String>()

    fun queue() =
      AnalysisQueue(
        isReady = { it in stored },
        analyze = { id ->
          running++
          maxRunning = maxOf(maxRunning, running)
          delay(1_000)
          running--
          analyzed += id
          if (id in failing) id in stored else { rough -= id; stored += id; true }
        },
        limits = { limits },
        log = { logs += it },
        now = { nowMs },
        paused = { isPaused },
        shouldCountFailure = { shouldCount },
        refinable = { it in rough },
      )
  }

  private fun TestScope.start(q: AnalysisQueue) = backgroundScope.launch { q.run() }

  @Test
  fun aStoredAnalysisWithItsTempoToReadIsGoneThroughInItsTurn() = runTest {
    val f = Fake()
    f.stored += listOf("b", "c", "e")
    f.rough += listOf("b", "c", "e")
    f.failing += "e"
    val q = f.queue()
    start(q)
    q.setUpcoming(listOf("b", "c", "d", "e"))
    advanceTimeBy(300_000)
    // "e", which stays as it was, is given up after two tries.
    assertEquals(listOf("b", "c", "d", "e", "e"), f.analyzed)
    assertEquals(4, q.progress.value.ready)
  }

  @Test
  fun aRoughAnalysisIsLeftAloneOnALowBattery() = runTest {
    val f = Fake()
    f.stored += listOf("b", "c")
    f.rough += "c"
    f.limits = AnalysisQueue.Limits(lowBattery = true)
    val q = f.queue()
    start(q)
    q.setUpcoming(listOf("b", "c"))
    advanceTimeBy(100_000)
    assertEquals(emptyList<String>(), f.analyzed)
  }

  @Test
  fun theSongsToComeAreAnalyzedInOrderOneAtATime() = runTest {
    val f = Fake()
    val q = f.queue()
    start(q)
    q.setUpcoming(listOf("b", "c", "d"))
    advanceTimeBy(10_000)
    assertEquals(listOf("b", "c", "d"), f.analyzed)
    assertEquals(1, f.maxRunning)
    assertTrue(f.logs.toString(), "analysis queue: 3/3 ready" in f.logs)
  }

  @Test
  fun nothingIsAnalyzedWhileNothingPlaysAndItResumesOnPlay() = runTest {
    val f = Fake()
    val q = f.queue()
    q.idle = true
    start(q)
    q.setUpcoming(listOf("b", "c"))
    advanceTimeBy(120_000)
    assertEquals(emptyList<String>(), f.analyzed)
    q.idle = false
    advanceTimeBy(5_000)
    assertEquals(listOf("b", "c"), f.analyzed)
  }

  /** On the charger and Wi-Fi it goes on with nothing playing; a song that fails there is still left after two tries. */
  @Test
  fun nothingIsAnalyzedWhileNothingPlaysOnTheChargerNeither() = runTest {
    val f = Fake()
    f.limits = AnalysisQueue.Limits(plugged = true)
    val q = f.queue()
    q.idle = true
    start(q)
    q.setUpcoming(listOf("b", "c"))
    advanceTimeBy(20_000)
    assertEquals(emptyList<String>(), f.analyzed)
    q.idle = false
    advanceTimeBy(20_000)
    assertEquals(listOf("b", "c"), f.analyzed)
  }

  @Test
  fun songsAlreadyAnalyzedAreSkipped() = runTest {
    val f = Fake()
    f.stored += "c"
    val q = f.queue()
    start(q)
    q.setUpcoming(listOf("b", "c", "d"))
    advanceTimeBy(10_000)
    assertEquals(listOf("b", "d"), f.analyzed)
  }

  @Test
  fun onLowBatteryOnlyNextSongIsAnalyzed() = runTest {
    val f = Fake()
    f.limits = AnalysisQueue.Limits(lowBattery = true)
    val q = f.queue()
    start(q)
    q.setUpcoming(listOf("b", "c", "d"))
    advanceTimeBy(10_000)
    assertEquals(listOf("b"), f.analyzed)
    assertTrue(f.logs.toString(), f.logs.any { "low battery" in it })
  }

  @Test
  fun theLookAheadIsCheckedAgainByItself() = runTest {
    val f = Fake()
    val q = f.queue()
    start(q)
    q.setUpcoming(listOf("b"))
    advanceTimeBy(5_000)
    assertEquals(listOf("b"), f.analyzed)
    // A song that cannot be analysed does not hold the queue back, and the look-ahead keeps going
    // by itself (the periodic re-check picks up whatever is next).
    f.failing += "c"
    q.setUpcoming(listOf("b", "c", "d"))
    advanceTimeBy(AnalysisQueue.RECHECK_MS + 5_000)
    assertTrue(f.analyzed.toString(), "c" in f.analyzed)
  }

  /** A metered network caps the look-ahead to [AnalysisQueue.METERED_AHEAD] tracks. */
  @Test
  fun onMeteredNetworkLookAheadIsBounded() = runTest {
    val f = Fake()
    f.limits = AnalysisQueue.Limits(metered = true)
    val q = f.queue()
    start(q)
    val queue = (1..AnalysisQueue.METERED_AHEAD + 4).map { "t$it" }
    q.setUpcoming(queue)
    advanceTimeBy(30_000)
    assertEquals(queue.take(AnalysisQueue.METERED_AHEAD), f.analyzed)
    assertTrue(f.logs.toString(), f.logs.any { "metered" in it })
  }

  @Test
  fun onUnpluggedWifiLookAheadCapsUntilCharging() = runTest {
    val f = Fake()
    f.limits = AnalysisQueue.Limits(plugged = false)
    val q = f.queue()
    start(q)
    val queue = (1..AnalysisQueue.UNPLUGGED_AHEAD + 4).map { "t$it" }
    q.setUpcoming(queue)
    advanceTimeBy(30_000)
    assertEquals(queue.take(AnalysisQueue.UNPLUGGED_AHEAD), f.analyzed)
    f.limits = AnalysisQueue.Limits(plugged = true)
    q.wake()
    advanceTimeBy(30_000)
    assertEquals(queue, f.analyzed)
  }

  @Test
  fun thermalThrottlingPausesLookAheadUntilCooled() = runTest {
    val f = Fake()
    f.limits = AnalysisQueue.Limits(thermalThrottled = true, plugged = true)
    val q = f.queue()
    start(q)
    q.setUpcoming(listOf("b", "c"))
    advanceTimeBy(20_000)
    assertEquals(emptyList<String>(), f.analyzed)
    f.limits = AnalysisQueue.Limits(thermalThrottled = false, plugged = true)
    q.wake()
    advanceTimeBy(10_000)
    assertEquals(listOf("b", "c"), f.analyzed)
  }

  @Test
  fun progressUpdatesWhilePausedAndPreemptionDoesNotBurnRetries() = runTest {
    val f = Fake()
    val q = f.queue()
    q.idle = true
    start(q)
    q.setUpcoming(listOf("b", "c", "d"))
    runCurrent()
    assertEquals(3, q.progress.value.total)
    assertEquals(0, q.progress.value.ready)

    // Preempted lookahead does not consume retry attempts or log spurious failures.
    q.idle = false
    f.failing += "b"
    f.isPaused = true
    q.wake()
    runCurrent()
    assertEquals(emptyList<String>(), f.analyzed)

    f.isPaused = false
    f.shouldCount = false
    q.wake()
    // Two preempted runs (2s < 10min cooldown): would hit MAX_TRIES=2 ban if retries were charged.
    advanceTimeBy(2_100)
    assertTrue(f.logs.none { "failed (try" in it })

    f.shouldCount = true
    f.failing.clear()
    advanceTimeBy(10_000)
    assertEquals(setOf("b", "c", "d"), f.stored)
    assertTrue(q.progress.value.complete)
  }

  @Test
  fun theProgressTheScreenShowsCountsWhatWasAnalyzed() = runTest {
    val f = Fake()
    val q = f.queue()
    start(q)
    q.setUpcoming(listOf("b", "c", "d"))
    advanceTimeBy(2_500)
    assertEquals(2, q.progress.value.ready)
    assertEquals(3, q.progress.value.total)
    advanceTimeBy(10_000)
    assertEquals(3, q.progress.value.ready)
    assertTrue(q.progress.value.complete)
  }

  @Test
  fun aSkipPutsTheNewNextSongFirst() = runTest {
    val f = Fake()
    val q = f.queue()
    start(q)
    q.setUpcoming(listOf("b", "c", "d", "e"))
    advanceTimeBy(500) // "b" is being analyzed
    q.setUpcoming(listOf("e", "d"))
    advanceTimeBy(10_000)
    // "b" finishes (never cut off mid-fetch), then the new next song comes first.
    assertEquals(listOf("b", "e", "d"), f.analyzed)
  }

  @Test
  fun aFailingSongIsTriedTwiceThenLeft() = runTest {
    val f = Fake()
    f.failing += "c"
    val q = f.queue()
    start(q)
    q.setUpcoming(listOf("b", "c", "d"))
    advanceTimeBy(20_000)
    runCurrent()
    assertEquals(listOf("b", "c", "c", "d"), f.analyzed)
    assertTrue(f.logs.toString(), "analysis queue: 2/3 ready" in f.logs)
  }

  /**
   * A failure used to remove the song from the look-ahead for the rest of the session (a dropped
   * connection or a fetch cut short), so the queue never got analyzed ahead.
   */
  @Test
  fun aSongThatFailedIsTriedAgainAfterTheCooldown() = runTest {
    val f = Fake()
    f.failing += "b"
    val q = f.queue()
    start(q)
    q.setUpcoming(listOf("b"))
    advanceTimeBy(20_000)
    assertEquals(listOf("b", "b"), f.analyzed)
    // Within the cooldown the song is left alone, whatever wakes the queue.
    f.nowMs += AnalysisQueue.RETRY_AFTER_MS / 2
    q.wake()
    advanceTimeBy(5_000)
    assertEquals(listOf("b", "b"), f.analyzed)
    // After it, the song is analyzed again and then counts as ready.
    f.nowMs += AnalysisQueue.RETRY_AFTER_MS
    f.failing -= "b"
    q.wake()
    advanceTimeBy(20_000)
    assertEquals(listOf("b", "b", "b"), f.analyzed)
  }

  @Test
  fun aStoredFailureIsNotAnAnalysis() {
    val version = 8
    // No tempo stored: a failure, whatever its version says.
    assertFalse(AnalysisQueue.analysisIsReady(version, 0f, version, cutShort = false))
    assertFalse(AnalysisQueue.analysisIsReady(version - 1, 128f, version, cutShort = false))
    assertTrue(AnalysisQueue.analysisIsReady(version, 128f, version, cutShort = false))
    // A file cut short still has its grid.
    assertTrue(AnalysisQueue.analysisIsReady(version - 1, 128f, version, cutShort = true))
  }

  /** A blend coming: the song under way is kept, no other one is started until it is over. */
  @Test
  fun suspendedItKeepsTheSongItIsOnAndStartsNoOther() = runTest {
    val f = Fake()
    val q = f.queue()
    start(q)
    q.setUpcoming(listOf("b", "c"))
    advanceTimeBy(500)
    q.suspended = true
    advanceTimeBy(10_000)
    assertEquals(listOf("b"), f.analyzed)
    q.suspended = false
    advanceTimeBy(10_000)
    assertEquals(listOf("b", "c"), f.analyzed)
  }

  @Test
  fun lowMemoryPausesLookaheadAndResumesWhenCleared() = runTest {
    val f = Fake()
    f.limits = AnalysisQueue.Limits(memoryConstrained = true)
    val q = f.queue()
    start(q)
    q.setUpcoming(listOf("b", "c"))
    advanceTimeBy(10_000)
    assertEquals(emptyList<String>(), f.analyzed)
    assertTrue(f.logs.toString(), f.logs.any { "low memory pause" in it })

    f.limits = AnalysisQueue.Limits(memoryConstrained = false)
    q.wake()
    advanceTimeBy(10_000)
    assertEquals(listOf("b", "c"), f.analyzed)
  }

  @Test
  fun interTrackCooldownReusesProgressLimitsWithoutExtraLimitsCalls() = runTest {
    var limitReads = 0
    val seenDelays = ArrayList<Boolean>()
    val stored = HashSet<String>()
    val q =
      AnalysisQueue(
        isReady = { it in stored },
        analyze = { id ->
          stored += id
          true
        },
        limits = {
          limitReads++
          AnalysisQueue.Limits(plugged = false)
        },
        interTrackDelayMs = { lim ->
          seenDelays += lim.plugged
          2_000L
        },
      )
    start(q)
    runCurrent()
    limitReads = 0
    q.setUpcoming(listOf("b", "c"))
    advanceTimeBy(1_000)
    assertEquals(listOf(false), seenDelays)
    advanceTimeBy(5_000)
    assertEquals(setOf("b", "c"), stored)
    assertEquals(listOf(false, false), seenDelays)
    // Only nextToAnalyze() and progress() read limits() — cooldown reuses progress()'s snapshot.
    assertEquals(7, limitReads)
  }

  @Test
  fun staleWakeBeforeCooldownKeepsDelayWhileZeroDelayWakeExitsImmediately() = runTest {
    var plugged = false
    val stored = HashSet<String>()
    val analyzedAt = ArrayList<Long>()
    val q =
      AnalysisQueue(
        isReady = { it in stored },
        analyze = { id ->
          analyzedAt += testScheduler.currentTime
          stored += id
          true
        },
        limits = { AnalysisQueue.Limits(plugged = plugged) },
        interTrackDelayMs = { lim -> if (lim.plugged) 0L else 2_000L },
      )
    start(q)
    q.setUpcoming(listOf("b", "c", "d"))
    q.wake() // Buffered wake during initial scheduling must not skip battery cooldown.
    runCurrent()
    q.wake() // Still unplugged mid-cooldown: must keep waiting the remaining 2s.
    advanceTimeBy(1_500)
    runCurrent()
    assertEquals(listOf(0L), analyzedAt)

    advanceTimeBy(500)
    runCurrent()
    assertEquals(listOf(0L, 2_000L), analyzedAt)

    plugged = true
    q.wake() // Switching to plugged (0ms delay) ends remaining cooldown immediately.
    runCurrent()
    assertEquals(listOf(0L, 2_000L, 2_000L), analyzedAt)
  }

  @Test
  fun preemptionExemptionIsConsumedEvenWhenPausedShortCircuitsFailure() = runTest {
    val f = Fake()
    f.failing += "b"
    var preempted = true
    var attempts = 0
    val q =
      AnalysisQueue(
        isReady = { it in f.stored },
        analyze = { id ->
          attempts++
          delay(100)
          f.analyzed += id
          false
        },
        paused = { f.isPaused },
        log = { f.logs += it },
        shouldCountFailure = {
          val was = preempted
          preempted = false
          !was
        },
      )
    start(q)
    q.setUpcoming(listOf("b"))
    runCurrent()
    // First attempt is mid-flight; pause turns true before analyze() returns false.
    assertEquals(1, attempts)
    f.isPaused = true
    advanceTimeBy(100)
    runCurrent()
    assertFalse("exemption must be consumed even when paused", preempted)

    // Subsequent real failures burn MAX_TRIES = 2 (no extra leaked retry).
    f.isPaused = false
    q.wake()
    advanceTimeBy(5_000)
    runCurrent()
    assertEquals(listOf("b", "b", "b"), f.analyzed)
    assertTrue(
      f.logs.toString(),
      f.logs.any { "failed (try 2 of ${AnalysisQueue.MAX_TRIES})" in it },
    )
  }
}
