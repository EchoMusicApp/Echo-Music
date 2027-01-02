package echo.music.iad1tya.playback

import android.content.ComponentCallbacks2
import android.os.Build
import android.os.PowerManager
import echo.music.iad1tya.playback.mix.AnalysisQueue

/** Pure Mix look-ahead policy rules for throttling limits and immediate-pair preemption. */
internal object MixAnalysisPolicy {
  fun limits(
    batteryLevel: Int,
    batteryScale: Int,
    plugged: Boolean,
    powerSave: Boolean,
    metered: Boolean,
    thermalStatus: Int,
    sdkInt: Int = Build.VERSION.SDK_INT,
    lowBatteryPercent: Int = 20,
    memoryConstrained: Boolean = false,
  ): AnalysisQueue.Limits {
    val safeScale = batteryScale.coerceAtLeast(1)
    val lowBattery =
      !plugged &&
        ((batteryLevel >= 0 && batteryLevel * 100 / safeScale < lowBatteryPercent) || powerSave)
    val thermalThrottled =
      sdkInt >= Build.VERSION_CODES.Q && thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
    return AnalysisQueue.Limits(
      lowBattery = lowBattery,
      dataSaver = false,
      metered = metered,
      plugged = plugged,
      thermalThrottled = thermalThrottled,
      memoryConstrained = memoryConstrained,
    )
  }

  /**
   * Whether a song with the stored analysis described here is to be analyzed (again). [bpm] is null
   * with nothing stored and 0 for a stored failure.
   */
  fun needsAnalysis(
    bpm: Float?,
    isCurrent: Boolean,
    ageMs: Long,
    cutShort: Boolean,
    immediate: Boolean,
    retryAfterMs: Long,
    refinable: Boolean = false,
  ): Boolean =
    when {
      bpm == null -> true
      // Rows of an older analysis are redone once: they lack the bars measured at the edges. A row
      // with no tempo is a stored failure, whatever version it claims: rows written before the
      // failure was kept one version behind stayed at the current version with bpm = 0, and those
      // songs were never analyzed again.
      // One with its tempo still to be read is gone through once more, seconds of work.
      bpm > 0f && isCurrent -> refinable && !cutShort
      // A stored failure is retried, but a transition must not start it on every state change. The
      // look-ahead queue has its own retry cooldown (one song at a time) and gets the attempt.
      bpm <= 0f && immediate && ageMs < retryAfterMs -> false
      // Analyzed from a file cut short already in this session: wait for a later one.
      else -> !cutShort
    }

  /**
   * Whether a lookahead job for [targetId] should yield to immediate work, blend rendering, or
   * memory pressure.
   */
  fun shouldYieldLookahead(
    targetId: String?,
    targetIsImmediate: Boolean,
    activeImmediateIds: Iterable<String>,
    pausedOrConstrained: Boolean = false,
  ): Boolean =
    !targetIsImmediate && (pausedOrConstrained || activeImmediateIds.any { it != targetId })

  /**
   * True when OS memory pressure warrants pausing background Mix lookahead (ignores UI_HIDDEN
   * alone).
   */
  @Suppress("DEPRECATION")
  fun isLowMemoryTrimLevel(level: Int): Boolean =
    level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
      level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
      level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
}
