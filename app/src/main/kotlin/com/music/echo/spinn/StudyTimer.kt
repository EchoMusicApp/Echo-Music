package echo.music.iad1tya.spinn

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import androidx.media3.common.Player
import echo.music.iad1tya.playback.MusicService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Pomodoro timer: music plays during focus and pauses during breaks. It lives outside the screen so
 * that leaving the screen does not stop the session.
 */
object StudyTimer {
  enum class Phase {
    IDLE,
    FOCUS,
    BREAK,
  }

  data class State(
    val phase: Phase = Phase.IDLE,
    val remainingMs: Long = 0L,
    val phaseMs: Long = 0L,
    val round: Int = 0,
    val rounds: Int = 0,
  )

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var job: Job? = null
  private var service: MusicService? = null
  private var wakeLock: PowerManager.WakeLock? = null
  private var skipRequested = false

  private val _state = MutableStateFlow(State())
  val state = _state.asStateFlow()

  fun start(musicService: MusicService, focusMinutes: Int, breakMinutes: Int, rounds: Int) {
    stop()
    service = musicService
    val power = musicService.getSystemService(Context.POWER_SERVICE) as PowerManager
    val maxMs = (focusMinutes + breakMinutes) * rounds * 60_000L + 60_000L
    wakeLock =
      power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "spinn:study").apply { acquire(maxMs) }

    job =
      scope.launch {
        for (round in 1..rounds) {
          play()
          countDown(Phase.FOCUS, focusMinutes * 60_000L, round, rounds)
          pause()
          if (round < rounds) countDown(Phase.BREAK, breakMinutes * 60_000L, round, rounds)
        }
        finish()
      }
  }

  fun skipPhase() {
    skipRequested = true
  }

  fun stop() {
    job?.cancel()
    finish()
  }

  private fun finish() {
    job = null
    service = null
    wakeLock?.let { if (it.isHeld) it.release() }
    wakeLock = null
    _state.value = State()
  }

  private suspend fun countDown(phase: Phase, lengthMs: Long, round: Int, rounds: Int) {
    skipRequested = false
    val end = SystemClock.elapsedRealtime() + lengthMs
    while (!skipRequested) {
      val remaining = end - SystemClock.elapsedRealtime()
      if (remaining <= 0L) break
      _state.value = State(phase, remaining, lengthMs, round, rounds)
      delay(250)
    }
  }

  private fun play() {
    runCatching {
      val player = service?.player ?: return
      if (player.mediaItemCount == 0) return
      if (player.playbackState == Player.STATE_IDLE) player.prepare()
      player.play()
    }
  }

  private fun pause() {
    runCatching { service?.player?.pause() }
  }
}
