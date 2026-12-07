package echo.music.dsp.controller

import androidx.annotation.OptIn
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import echo.music.dsp.audio.AutomixDuckAudioProcessor
import echo.music.dsp.audio.CustomEqualizerAudioProcessor
import echo.music.dsp.audio.ReverbPreset
import echo.music.dsp.audio.SpatialReverbAudioProcessor
import echo.music.dsp.audio.StereoWidenerAudioProcessor
import echo.music.dsp.core.models.SavedEQProfile
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber

@Singleton
@OptIn(UnstableApi::class)
class DspControllerImpl @Inject constructor() : DspController {

  private val eqProcessors = CopyOnWriteArrayList<CustomEqualizerAudioProcessor>()
  private val widenerProcessors = CopyOnWriteArrayList<StereoWidenerAudioProcessor>()
  private val duckProcessors = CopyOnWriteArrayList<AutomixDuckAudioProcessor>()
  private val spatialReverbProcessors = CopyOnWriteArrayList<SpatialReverbAudioProcessor>()

  private val _activeProfile = MutableStateFlow<SavedEQProfile?>(null)
  override val activeProfile: StateFlow<SavedEQProfile?> = _activeProfile.asStateFlow()

  private val _isEnabled = MutableStateFlow(false)
  override val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

  private val _stereoWidth = MutableStateFlow(1f)
  override val stereoWidth: StateFlow<Float> = _stereoWidth.asStateFlow()

  private val _reverbPreset = MutableStateFlow(ReverbPreset.OFF)
  override val reverbPreset: StateFlow<ReverbPreset> = _reverbPreset.asStateFlow()

  private val _reverbRoomSize = MutableStateFlow(0.65f)
  override val reverbRoomSize: StateFlow<Float> = _reverbRoomSize.asStateFlow()

  private val _reverbWet = MutableStateFlow(0.25f)
  override val reverbWet: StateFlow<Float> = _reverbWet.asStateFlow()

  private val _spatial8dEnabled = MutableStateFlow(false)
  override val spatial8dEnabled: StateFlow<Boolean> = _spatial8dEnabled.asStateFlow()

  private val _spatial8dSpeed = MutableStateFlow(0.14f)
  override val spatial8dSpeed: StateFlow<Float> = _spatial8dSpeed.asStateFlow()

  private val _spatial8dDepth = MutableStateFlow(0.75f)
  override val spatial8dDepth: StateFlow<Float> = _spatial8dDepth.asStateFlow()

  @Volatile private var pendingProfile: SavedEQProfile? = null
  @Volatile private var shouldDisable: Boolean = false

  companion object {
    private const val TAG = "DspController"
  }

  override fun getAudioProcessors(): List<AudioProcessor> {
    if (eqProcessors.isEmpty() && widenerProcessors.isEmpty() && duckProcessors.isEmpty()) {
      return emptyList()
    }
    val processors = mutableListOf<AudioProcessor>()
    eqProcessors.firstOrNull()?.let { processors.add(it) }
    duckProcessors.firstOrNull()?.let { processors.add(it) }
    widenerProcessors.firstOrNull()?.let { processors.add(it) }
    spatialReverbProcessors.firstOrNull()?.let { processors.add(it) }
    return processors
  }

  override fun createProcessors(): PlayerDspProcessors {
    val eq = CustomEqualizerAudioProcessor()
    val duck = AutomixDuckAudioProcessor()
    val widener = StereoWidenerAudioProcessor().apply { width = _stereoWidth.value }
    val spatialReverb =
      SpatialReverbAudioProcessor().apply {
        reverbPreset = _reverbPreset.value
        reverbRoomSize = _reverbRoomSize.value
        reverbWet = _reverbWet.value
        reverbDamping = _reverbPreset.value.damping
        spatial8dEnabled = _spatial8dEnabled.value
        spatial8dSpeedHz = _spatial8dSpeed.value
        spatial8dDepth = _spatial8dDepth.value
      }

    addAudioProcessor(eq)
    addDuckProcessor(duck)
    addStereoWidener(widener)
    spatialReverbProcessors.add(spatialReverb)

    return PlayerDspProcessors(
      equalizer = eq,
      duckProcessor = duck,
      stereoWidener = widener,
      spatialReverb = spatialReverb,
    )
  }

  override fun releaseProcessors(processors: PlayerDspProcessors) {
    removeAudioProcessor(processors.equalizer)
    removeDuckProcessor(processors.duckProcessor)
    removeStereoWidener(processors.stereoWidener)
    spatialReverbProcessors.remove(processors.spatialReverb)
  }

  override fun addAudioProcessor(processor: CustomEqualizerAudioProcessor) {
    eqProcessors.add(processor)
    Timber.tag(TAG).d("CustomEqualizerAudioProcessor added. Total: ${eqProcessors.size}")

    if (shouldDisable) {
      processor.disable()
    } else if (pendingProfile != null) {
      processor.applyProfile(pendingProfile!!.parametricEQ)
    }
  }

  override fun removeAudioProcessor(processor: CustomEqualizerAudioProcessor) {
    eqProcessors.remove(processor)
  }

  override fun addStereoWidener(processor: StereoWidenerAudioProcessor) {
    processor.width = _stereoWidth.value
    widenerProcessors.add(processor)
  }

  override fun removeStereoWidener(processor: StereoWidenerAudioProcessor) {
    widenerProcessors.remove(processor)
  }

  override fun addSpatialReverb(processor: SpatialReverbAudioProcessor) {
    processor.reverbPreset = _reverbPreset.value
    processor.reverbRoomSize = _reverbRoomSize.value
    processor.reverbWet = _reverbWet.value
    processor.reverbDamping = _reverbPreset.value.damping
    processor.spatial8dEnabled = _spatial8dEnabled.value
    processor.spatial8dSpeedHz = _spatial8dSpeed.value
    processor.spatial8dDepth = _spatial8dDepth.value
    spatialReverbProcessors.add(processor)
  }

  override fun removeSpatialReverb(processor: SpatialReverbAudioProcessor) {
    spatialReverbProcessors.remove(processor)
  }

  override fun addDuckProcessor(processor: AutomixDuckAudioProcessor) {
    duckProcessors.add(processor)
  }

  override fun removeDuckProcessor(processor: AutomixDuckAudioProcessor) {
    duckProcessors.remove(processor)
  }

  override fun applyProfile(profile: SavedEQProfile): Result<Unit> {
    pendingProfile = profile
    shouldDisable = false
    _activeProfile.value = profile
    _isEnabled.value = true

    if (eqProcessors.isEmpty()) {
      Timber.tag(TAG)
        .w("No audio processors registered yet. Storing profile as pending: ${profile.name}")
      return Result.success(Unit)
    }

    var success = true
    var lastError: Exception? = null

    eqProcessors.forEach { processor ->
      try {
        processor.applyProfile(profile.parametricEQ)
      } catch (e: Exception) {
        success = false
        lastError = e
        Timber.tag(TAG).e(e, "Failed to apply profile to processor")
      }
    }

    return if (success) Result.success(Unit)
    else Result.failure(lastError ?: Exception("Unknown error applying EQ profile"))
  }

  override fun disable() {
    disableEqualizer()
  }

  override fun disableEqualizer() {
    shouldDisable = true
    pendingProfile = null
    _activeProfile.value = null
    _isEnabled.value = false

    if (eqProcessors.isEmpty()) {
      Timber.tag(TAG).w("No audio processors registered yet. Storing disable as pending")
      return
    }

    eqProcessors.forEach { processor ->
      try {
        processor.disable()
      } catch (e: Exception) {
        Timber.tag(TAG).e(e, "Failed to disable equalizer on processor")
      }
    }
    Timber.tag(TAG).d("Equalizer disabled on all processors")
  }

  override fun setStereoWidth(width: Float) {
    val clamped = width.coerceIn(1f, 2f)
    _stereoWidth.value = clamped
    widenerProcessors.forEach { it.width = clamped }
  }

  override fun setAutoMixDuck(duckFactor: Float) {
    val clamped = duckFactor.coerceIn(0f, 1f)
    duckProcessors.forEach { it.setMix(clamped) }
  }

  override fun setReverb(preset: ReverbPreset, roomSize: Float, wet: Float) {
    val clampedRoom = roomSize.coerceIn(0f, 0.96f)
    val clampedWet = wet.coerceIn(0f, 0.75f)
    _reverbPreset.value = preset
    _reverbRoomSize.value = clampedRoom
    _reverbWet.value = clampedWet
    spatialReverbProcessors.forEach {
      it.reverbPreset = preset
      it.reverbRoomSize = clampedRoom
      it.reverbWet = clampedWet
      it.reverbDamping = preset.damping
    }
  }

  override fun setSpatial8d(enabled: Boolean, speedHz: Float, depth: Float) {
    val clampedSpeed = speedHz.coerceIn(0.04f, 0.60f)
    val clampedDepth = depth.coerceIn(0f, 1f)
    _spatial8dEnabled.value = enabled
    _spatial8dSpeed.value = clampedSpeed
    _spatial8dDepth.value = clampedDepth
    spatialReverbProcessors.forEach {
      it.spatial8dEnabled = enabled
      it.spatial8dSpeedHz = clampedSpeed
      it.spatial8dDepth = clampedDepth
    }
  }

  override fun isInitialized(): Boolean = eqProcessors.isNotEmpty()

  override fun release() {
    eqProcessors.clear()
    widenerProcessors.clear()
    duckProcessors.clear()
    spatialReverbProcessors.clear()
    Timber.tag(TAG).d("All DSP processors released")
  }
}
