package echo.music.iad1tya.spinn

import android.content.Context
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlin.math.sqrt

object ShakeSettings {
  private const val PREFS = "spinn_shake"
  private val thresholds = floatArrayOf(3.2f, 2.6f, 2.0f)
  val levels = listOf("Low", "Medium", "High")

  fun prefs(context: Context): SharedPreferences =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

  fun isEnabled(context: Context) = prefs(context).getBoolean("enabled", false)

  fun setEnabled(context: Context, enabled: Boolean) =
    prefs(context).edit().putBoolean("enabled", enabled).apply()

  fun level(context: Context) = prefs(context).getInt("level", 1).coerceIn(0, 2)

  fun setLevel(context: Context, level: Int) = prefs(context).edit().putInt("level", level).apply()

  fun threshold(context: Context) = thresholds[level(context)]
}

/** Reports a shake: two hard jolts close together, so a single bump does not count. */
class ShakeDetector(private val context: Context, private val onShake: () -> Unit) :
  SensorEventListener {
  private val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
  private var listening = false
  private var firstJolt = 0L
  private var lastShake = 0L

  fun start() {
    if (listening) return
    val sensor = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
    listening = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
  }

  fun stop() {
    if (listening) manager.unregisterListener(this)
    listening = false
  }

  override fun onSensorChanged(event: SensorEvent) {
    val (x, y, z) = event.values
    val force = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
    if (force < ShakeSettings.threshold(context)) return
    val now = SystemClock.elapsedRealtime()
    if (now - lastShake < 1500) return
    val gap = now - firstJolt
    if (gap > 600) {
      firstJolt = now
    } else if (gap > 100) {
      lastShake = now
      firstJolt = 0L
      onShake()
    }
  }

  override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

/** Keeps the detector running in the music service only while the setting is on. */
class ShakeToSkip(private val context: Context, onShake: () -> Unit) {
  private val detector = ShakeDetector(context, onShake)

  // SharedPreferences holds listeners weakly, so this reference has to be kept.
  private val listener =
    SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> sync() }

  fun start() {
    ShakeSettings.prefs(context).registerOnSharedPreferenceChangeListener(listener)
    sync()
  }

  fun release() {
    ShakeSettings.prefs(context).unregisterOnSharedPreferenceChangeListener(listener)
    detector.stop()
  }

  private fun sync() {
    if (ShakeSettings.isEnabled(context)) detector.start() else detector.stop()
  }
}
