package echo.music.iad1tya.playback.smart

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/** Transition length preset for Smart Crossmix. */
enum class CrossmixLength(val label: String, val multiplier: Float, val defaultSeconds: Float) {
  SHORT("Short", 0.65f, 3f),
  MEDIUM("Medium", 1.0f, 5f),
  LONG("Long", 1.45f, 8f),
}

/** Curated transition styles adapted from Mochy's Smart Crossmix planner. */
enum class CrossmixStyle(
  val title: String,
  val subtitle: String,
  val category: StyleUse,
) {
  AUTO("Auto (Smart)", "Beat-matched DJ mix, chosen from both songs' beats, phrases and voices", StyleUse.Everyday),
  SMOOTH_BLEND("Smooth Blend", "Equal-power vocal-safe crossfade", StyleUse.Everyday),
  BASS_SWAP("Bass Swap", "Swaps low-end cleanly on the drop", StyleUse.Everyday),
  ECHO_FADE("Echo Fade", "Soft delay tail on the outgoing track", StyleUse.Fall),
  FILTER_SWEEP("Filter Sweep", "High-pass sweep into incoming beat", StyleUse.Lift),
  ENERGY_LIFT("Energy Lift", "Builds tension into high-energy tracks", StyleUse.Lift),
  CHILL_DROP("Chill Drop", "Gentle roll-off for calmer tracks", StyleUse.Fall),
  TAPE_STOP("Tape Stop", "Classic vinyl/tape slowdown handoff", StyleUse.Flavour),
}

enum class StyleUse {
  Everyday,
  Lift,
  Fall,
  Flavour,
}

/** Listener preferences for Smart Crossmix transitions. */
data class CrossmixSettings(
  val length: CrossmixLength = CrossmixLength.MEDIUM,
  val style: CrossmixStyle = CrossmixStyle.AUTO,
  val stunts: Boolean = true,
) {
  companion object {
    val Default = CrossmixSettings()
  }
}

/** Planned gain/filter curve for a crossmix transition at normalized progress t in [0, 1]. */
data class CrossmixEnvelope(
  val outgoingGain: Float,
  val incomingGain: Float,
  val duckFactor: Float,
)

object CrossmixPlanner {
  /** Resolves effective crossfade duration in milliseconds given base slider seconds and length preset. */
  fun effectiveDurationMs(baseSeconds: Float, length: CrossmixLength): Long {
    val clamped = (baseSeconds * length.multiplier).coerceIn(1.5f, 18f)
    return (clamped * 1000f).toLong()
  }

  /** Selects the concrete style when AUTO is active based on outgoing/incoming energy ratio. */
  fun resolveStyle(
    settings: CrossmixSettings,
    outgoingLoudness: Double? = null,
    incomingLoudness: Double? = null,
  ): CrossmixStyle {
    if (settings.style != CrossmixStyle.AUTO) {
      if (!settings.stunts && settings.style.category == StyleUse.Flavour) {
        return CrossmixStyle.SMOOTH_BLEND
      }
      return settings.style
    }
    if (outgoingLoudness != null && incomingLoudness != null) {
      val diff = incomingLoudness - outgoingLoudness
      return when {
        diff > 0.12 -> if (settings.stunts) CrossmixStyle.ENERGY_LIFT else CrossmixStyle.FILTER_SWEEP
        diff < -0.12 -> CrossmixStyle.CHILL_DROP
        else -> CrossmixStyle.BASS_SWAP
      }
    }
    return CrossmixStyle.SMOOTH_BLEND
  }

  /** Computes outgoing/incoming gains at normalized progress [t] in 0f..1f for the given style. */
  fun sampleEnvelope(style: CrossmixStyle, t: Float): CrossmixEnvelope {
    val p = t.coerceIn(0f, 1f)
    return when (style) {
      CrossmixStyle.AUTO,
      CrossmixStyle.SMOOTH_BLEND -> {
        val out = cos(p * (PI / 2.0)).toFloat()
        val inn = sin(p * (PI / 2.0)).toFloat()
        CrossmixEnvelope(out, inn, duckFactor = 0.15f * sin(p * PI).toFloat())
      }
      CrossmixStyle.BASS_SWAP -> {
        val out = (1f - p.pow(1.3f)).coerceIn(0f, 1f)
        val inn = p.pow(0.75f).coerceIn(0f, 1f)
        CrossmixEnvelope(out, inn, duckFactor = 0.25f * sin(p * PI).toFloat())
      }
      CrossmixStyle.ECHO_FADE -> {
        val out = (1f - p).pow(1.6f)
        val inn = sin(p * (PI / 2.0)).toFloat()
        CrossmixEnvelope(out, inn, duckFactor = 0.2f * (1f - p))
      }
      CrossmixStyle.FILTER_SWEEP,
      CrossmixStyle.ENERGY_LIFT -> {
        val out = cos(p * (PI / 2.0)).toFloat()
        val inn = p.pow(0.65f).coerceIn(0f, 1f)
        CrossmixEnvelope(out, inn, duckFactor = 0.1f)
      }
      CrossmixStyle.CHILL_DROP -> {
        val out = (1f - p).pow(1.2f)
        val inn = p.pow(1.2f)
        CrossmixEnvelope(out, inn, duckFactor = 0.3f * sin(p * PI).toFloat())
      }
      CrossmixStyle.TAPE_STOP -> {
        val out = if (p < 0.55f) (1f - (p / 0.55f)).pow(2f) else 0f
        val inn = if (p < 0.45f) 0f else ((p - 0.45f) / 0.55f).pow(0.8f)
        CrossmixEnvelope(out, inn, duckFactor = 0.35f * sin(p * PI).toFloat())
      }
    }
  }
}
