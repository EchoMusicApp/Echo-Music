package echo.music.iad1tya.playback

import android.content.ComponentCallbacks2
import android.os.Build
import android.os.PowerManager
import echo.music.iad1tya.playback.mix.AnalysisQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MixAnalysisPolicyTest {

  /** Asked for on every seek and plan: a song already analyzed must not stop the look-ahead's. */
  @Test
  fun onlyASongWithoutACurrentAnalysisIsAnalyzed() {
    fun needs(bpm: Float?, current: Boolean = true, age: Long = 0, cut: Boolean = false, now: Boolean = true, rough: Boolean = false) =
      MixAnalysisPolicy.needsAnalysis(bpm, current, age, cut, now, retryAfterMs = 600_000, refinable = rough)
    assertTrue(needs(null))
    assertFalse(needs(120f))
    assertTrue(needs(120f, current = false))
    assertFalse(needs(120f, current = false, cut = true))
    // A stored failure: the look-ahead tries it again, a transition only after a while.
    assertFalse(needs(0f, age = 1_000))
    assertTrue(needs(0f, age = 700_000))
    assertTrue(needs(0f, age = 1_000, now = false))
    // One with its tempo still to be read: for the transition at hand too.
    assertTrue(needs(120f, rough = true))
    assertTrue(needs(120f, rough = true, now = false))
    assertFalse(needs(120f, rough = true, now = false, cut = true))
  }

  @Test
  fun limitsRespectBatteryPowerSaveMeteredPluggedAndThermalStatus() {
    val chargingWifi =
      MixAnalysisPolicy.limits(
        batteryLevel = 10,
        batteryScale = 100,
        plugged = true,
        powerSave = true,
        metered = false,
        thermalStatus = PowerManager.THERMAL_STATUS_MODERATE,
        sdkInt = Build.VERSION_CODES.Q,
      )
    assertFalse(chargingWifi.lowBattery)
    assertFalse(chargingWifi.thermalThrottled)
    assertEquals(Int.MAX_VALUE, chargingWifi.ahead)

    val lowBat =
      MixAnalysisPolicy.limits(
        batteryLevel = 15,
        batteryScale = 100,
        plugged = false,
        powerSave = false,
        metered = false,
        thermalStatus = PowerManager.THERMAL_STATUS_NONE,
        sdkInt = Build.VERSION_CODES.Q,
      )
    assertTrue(lowBat.lowBattery)
    assertEquals(AnalysisQueue.LOW_BATTERY_AHEAD, lowBat.ahead)

    val powerSave =
      MixAnalysisPolicy.limits(
        batteryLevel = 80,
        batteryScale = 100,
        plugged = false,
        powerSave = true,
        metered = false,
        thermalStatus = PowerManager.THERMAL_STATUS_NONE,
        sdkInt = Build.VERSION_CODES.Q,
      )
    assertTrue(powerSave.lowBattery)
    assertEquals(AnalysisQueue.LOW_BATTERY_AHEAD, powerSave.ahead)

    val cellular5g =
      MixAnalysisPolicy.limits(
        batteryLevel = 75,
        batteryScale = 100,
        plugged = false,
        powerSave = false,
        metered = true,
        thermalStatus = PowerManager.THERMAL_STATUS_NONE,
        sdkInt = Build.VERSION_CODES.Q,
      )
    assertEquals(AnalysisQueue.METERED_AHEAD, cellular5g.ahead)

    val thermalQ =
      MixAnalysisPolicy.limits(
        batteryLevel = 90,
        batteryScale = 100,
        plugged = true,
        powerSave = false,
        metered = false,
        thermalStatus = PowerManager.THERMAL_STATUS_SEVERE,
        sdkInt = Build.VERSION_CODES.Q,
      )
    assertTrue(thermalQ.thermalThrottled)
    assertEquals(0, thermalQ.ahead)

    val thermalPreQ =
      MixAnalysisPolicy.limits(
        batteryLevel = 90,
        batteryScale = 100,
        plugged = true,
        powerSave = false,
        metered = false,
        thermalStatus = PowerManager.THERMAL_STATUS_SEVERE,
        sdkInt = Build.VERSION_CODES.P,
      )
    assertFalse(thermalPreQ.thermalThrottled)
    assertEquals(Int.MAX_VALUE, thermalPreQ.ahead)
  }

  @Test
  fun shouldYieldLookaheadRespectsInPlacePromotion() {
    assertTrue(MixAnalysisPolicy.shouldYieldLookahead("c", targetIsImmediate = false, listOf("a")))
    assertFalse(
      MixAnalysisPolicy.shouldYieldLookahead("a", targetIsImmediate = true, listOf("a", "b")),
    )
    assertFalse(MixAnalysisPolicy.shouldYieldLookahead("c", targetIsImmediate = false, emptyList()))
    assertTrue(
      MixAnalysisPolicy.shouldYieldLookahead(
        "c",
        targetIsImmediate = false,
        emptyList(),
        pausedOrConstrained = true,
      ),
    )
    assertFalse(
      MixAnalysisPolicy.shouldYieldLookahead(
        "a",
        targetIsImmediate = true,
        emptyList(),
        pausedOrConstrained = true,
      ),
    )
  }

  @Suppress("DEPRECATION")
  @Test
  fun memoryPressurePausesLookaheadWithoutMistakingUiHidden() {
    val constrained =
      MixAnalysisPolicy.limits(
        batteryLevel = 100,
        batteryScale = 100,
        plugged = true,
        powerSave = false,
        metered = false,
        thermalStatus = PowerManager.THERMAL_STATUS_NONE,
        memoryConstrained = true,
      )
    assertTrue(constrained.memoryConstrained)
    assertEquals(0, constrained.ahead)

    assertFalse(MixAnalysisPolicy.isLowMemoryTrimLevel(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
    assertFalse(
      MixAnalysisPolicy.isLowMemoryTrimLevel(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE),
    )
    assertTrue(MixAnalysisPolicy.isLowMemoryTrimLevel(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
    assertTrue(
      MixAnalysisPolicy.isLowMemoryTrimLevel(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL),
    )
    assertTrue(MixAnalysisPolicy.isLowMemoryTrimLevel(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND))
    assertTrue(MixAnalysisPolicy.isLowMemoryTrimLevel(ComponentCallbacks2.TRIM_MEMORY_COMPLETE))
  }
}
