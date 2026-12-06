package com.music.echo.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.navigation.NavController
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import dagger.hilt.android.lifecycle.HiltViewModel
import echo.music.dsp.audio.ReverbPreset
import echo.music.dsp.controller.DspController
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.DspReverbPresetKey
import echo.music.iad1tya.constants.DspReverbRoomSizeKey
import echo.music.iad1tya.constants.DspReverbWetKey
import echo.music.iad1tya.constants.DspSpatial8dDepthKey
import echo.music.iad1tya.constants.DspSpatial8dEnabledKey
import echo.music.iad1tya.constants.DspSpatial8dSpeedKey
import echo.music.iad1tya.constants.EnableBitPerfectUsbDacKey
import echo.music.iad1tya.constants.SpatialAudioKey
import echo.music.iad1tya.utils.rememberPreference
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class AudioLabViewModel @Inject constructor(val dspController: DspController) : ViewModel()

/**
 * Audio Lab screen: Visual Signal Path breakdown, Progenitor-style Stereo Reverb, and Spatial 8D
 * Audio controls wired directly to Echo's ExoPlayer DSP pipeline.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AudioLabScreen(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
  viewModel: AudioLabViewModel = hiltViewModel(),
) {
  val dsp = viewModel.dspController
  val eqEnabled by dsp.isEnabled.collectAsState()
  val eqProfile by dsp.activeProfile.collectAsState()
  val reverbPreset by dsp.reverbPreset.collectAsState()
  val reverbRoom by dsp.reverbRoomSize.collectAsState()
  val reverbWet by dsp.reverbWet.collectAsState()
  val spatial8d by dsp.spatial8dEnabled.collectAsState()
  val spatialSpeed by dsp.spatial8dSpeed.collectAsState()
  val spatialDepth by dsp.spatial8dDepth.collectAsState()

  val (_, savePreset) = rememberPreference(DspReverbPresetKey, ReverbPreset.OFF.name)
  val (_, saveRoom) = rememberPreference(DspReverbRoomSizeKey, 0.65f)
  val (_, saveWet) = rememberPreference(DspReverbWetKey, 0.25f)
  val (_, save8d) = rememberPreference(DspSpatial8dEnabledKey, false)
  val (_, save8dSpeed) = rememberPreference(DspSpatial8dSpeedKey, 0.14f)
  val (_, save8dDepth) = rememberPreference(DspSpatial8dDepthKey, 0.75f)
  val (bitPerfectDac, _) = rememberPreference(EnableBitPerfectUsbDacKey, false)
  val (spatialWidener, _) = rememberPreference(SpatialAudioKey, false)

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("Audio Lab & Signal Path") },
        navigationIcon = {
          IconButton(onClick = { navController.navigateUp() }) {
            Icon(painter = painterResource(R.drawable.arrow_back), contentDescription = null)
          }
        },
        scrollBehavior = scrollBehavior,
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier.fillMaxSize().windowInsetsPadding(LocalPlayerAwareWindowInsets.current),
      contentPadding =
        PaddingValues(
          start = 16.dp,
          end = 16.dp,
          top = innerPadding.calculateTopPadding() + 8.dp,
          bottom = innerPadding.calculateBottomPadding() + 24.dp,
        ),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // 1. Visual Signal Path Card
      item {
        SignalPathCard(
          eqLabel = if (eqEnabled) (eqProfile?.name ?: "Custom EQ") else "Bypassed",
          eqActive = eqEnabled,
          widenerActive = spatialWidener,
          reverbPreset = reverbPreset,
          spatial8dActive = spatial8d,
          bitPerfectDac = bitPerfectDac,
          onOpenEq = { navController.navigate("settings/equalizer") },
        )
      }

      // 2. Progenitor Reverb Card
      item {
        Card(
          colors =
            CardDefaults.cardColors(
              containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
          shape = RoundedCornerShape(20.dp),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column {
                Text(
                  text = "Progenitor Studio Reverb",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = reverbPreset.subtitle,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Surface(
                color =
                  if (reverbPreset != ReverbPreset.OFF) MaterialTheme.colorScheme.primaryContainer
                  else MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(999.dp),
              ) {
                Text(
                  text = reverbPreset.title,
                  style = MaterialTheme.typography.labelMedium,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
              }
            }

            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              ReverbPreset.entries.forEach { preset ->
                FilterChip(
                  selected = reverbPreset == preset,
                  onClick = {
                    savePreset(preset.name)
                    saveRoom(preset.defaultRoomSize)
                    saveWet(preset.defaultWet)
                    dsp.setReverb(preset, preset.defaultRoomSize, preset.defaultWet)
                  },
                  label = { Text(preset.title) },
                )
              }
            }

            if (reverbPreset != ReverbPreset.OFF) {
              Column {
                Text(
                  text = "Room Size (${(reverbRoom * 100).roundToInt()}%)",
                  style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                  value = reverbRoom,
                  onValueChange = {
                    saveRoom(it)
                    dsp.setReverb(reverbPreset, it, reverbWet)
                  },
                  valueRange = 0.1f..0.95f,
                )
              }
              Column {
                Text(
                  text = "Wet Mix (${(reverbWet * 100).roundToInt()}%)",
                  style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                  value = reverbWet,
                  onValueChange = {
                    saveWet(it)
                    dsp.setReverb(reverbPreset, reverbRoom, it)
                  },
                  valueRange = 0.05f..0.70f,
                )
              }
            }
          }
        }
      }

      // 3. Spatial 8D Audio Card
      item {
        Card(
          colors =
            CardDefaults.cardColors(
              containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
          shape = RoundedCornerShape(20.dp),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Spatial 8D Audio",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.SemiBold,
                )
                Text(
                  text = "Smoothly orbits the soundstage around your headphones",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = spatial8d,
                onCheckedChange = {
                  save8d(it)
                  dsp.setSpatial8d(it, spatialSpeed, spatialDepth)
                },
              )
            }

            if (spatial8d) {
              Column {
                Text(
                  text = "Orbit Speed (${String.format("%.2f", spatialSpeed)} Hz)",
                  style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                  value = spatialSpeed,
                  onValueChange = {
                    save8dSpeed(it)
                    dsp.setSpatial8d(true, it, spatialDepth)
                  },
                  valueRange = 0.04f..0.50f,
                )
              }
              Column {
                Text(
                  text = "Orbit Depth (${(spatialDepth * 100).roundToInt()}%)",
                  style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                  value = spatialDepth,
                  onValueChange = {
                    save8dDepth(it)
                    dsp.setSpatial8d(true, spatialSpeed, it)
                  },
                  valueRange = 0.15f..1.0f,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SignalPathCard(
  eqLabel: String,
  eqActive: Boolean,
  widenerActive: Boolean,
  reverbPreset: ReverbPreset,
  spatial8dActive: Boolean,
  bitPerfectDac: Boolean,
  onOpenEq: () -> Unit,
) {
  Card(
    colors =
      CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
      ),
    shape = RoundedCornerShape(20.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Audio Signal Path",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = if (bitPerfectDac) "USB-DAC Mode" else "32/16-bit PCM",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }

      SignalNode("1. Source Decoder", "Media3 / ExoPlayer PCM", active = true)
      SignalNode("2. Parametric EQ", eqLabel, active = eqActive, onClick = onOpenEq)
      SignalNode(
        "3. Stereo Widener",
        if (widenerActive) "Active" else "Bypassed",
        active = widenerActive,
      )
      SignalNode(
        "4. Progenitor Reverb",
        if (reverbPreset == ReverbPreset.OFF) "Bypassed" else reverbPreset.title,
        active = reverbPreset != ReverbPreset.OFF,
      )
      SignalNode(
        "5. Spatial 8D Stage",
        if (spatial8dActive) "Rotating Orbit Active" else "Bypassed",
        active = spatial8dActive,
      )
      SignalNode(
        "6. Output Sink",
        if (bitPerfectDac) "Direct USB-DAC (Bit-Perfect)" else "Android AudioTrack",
        active = true,
      )
    }
  }
}

@Composable
private fun SignalNode(
  stage: String,
  detail: String,
  active: Boolean,
  onClick: (() -> Unit)? = null,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .background(
          if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
          else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
        )
        .padding(horizontal = 12.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
      modifier =
        Modifier.size(8.dp)
          .clip(CircleShape)
          .background(
            if (active) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outline,
          ),
    )
    Spacer(modifier = Modifier.width(10.dp))
    Text(
      text = stage,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.Medium,
      modifier = Modifier.weight(1f),
    )
    Text(
      text = detail,
      style = MaterialTheme.typography.bodySmall,
      color =
        if (active) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
