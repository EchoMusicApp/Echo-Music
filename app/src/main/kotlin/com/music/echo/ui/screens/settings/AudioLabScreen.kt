package com.music.echo.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.navigation.NavController
import dagger.hilt.android.lifecycle.HiltViewModel
import echo.music.dsp.audio.ReverbPreset
import echo.music.dsp.controller.DspController
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.DspReverbPresetKey
import echo.music.iad1tya.constants.DspReverbRoomSizeKey
import echo.music.iad1tya.constants.DspReverbWetKey
import echo.music.iad1tya.constants.DspSpatial8dDepthKey
import echo.music.iad1tya.constants.DspSpatial8dEnabledKey
import echo.music.iad1tya.constants.DspSpatial8dSpeedKey
import echo.music.iad1tya.constants.EnableBitPerfectUsbDacKey
import echo.music.iad1tya.constants.SpatialAudioKey
import echo.music.iad1tya.ui.component.EchoSwitch
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.utils.rememberPreference
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class AudioLabViewModel @Inject constructor(val dspController: DspController) : ViewModel()

/**
 * Redesigned Audio Lab & Signal Path screen matching Echo Music's Material 3 aesthetics: connected
 * vertical DSP signal chain, Progenitor studio reverb, Spatial 8D orbit, and quick EQ/widener
 * controls.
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
  val (spatialWidener, onSpatialWidenerChange) = rememberPreference(SpatialAudioKey, false)

  val anyLabEffectOn = reverbPreset != ReverbPreset.OFF || spatial8d

  Column(modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection)) {
    TopAppBar(
      title = { Text("Audio Lab & Signal Path") },
      navigationIcon = {
        IconButton(onClick = { navController.navigateUp() }) {
          Icon(painter = painterResource(R.drawable.arrow_back), contentDescription = null)
        }
      },
      actions = {
        if (anyLabEffectOn) {
          TextButton(
            onClick = {
              savePreset(ReverbPreset.OFF.name)
              saveRoom(0f)
              saveWet(0f)
              save8d(false)
              dsp.setReverb(ReverbPreset.OFF, 0f, 0f)
              dsp.setSpatial8d(false, spatialSpeed, spatialDepth)
            },
          ) {
            Text("Reset")
          }
        }
      },
      scrollBehavior = scrollBehavior,
    )

    LazyColumn(
      modifier =
        Modifier.fillMaxSize()
          .windowInsetsPadding(
            LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
          ),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // 1. Live Connected Signal Path Hero Card
      item {
        SignalPathCard(
          eqLabel = if (eqEnabled) (eqProfile?.name ?: "Custom EQ") else "Bypassed",
          eqActive = eqEnabled,
          widenerActive = spatialWidener,
          reverbPreset = reverbPreset,
          reverbWet = reverbWet,
          spatial8dActive = spatial8d,
          spatialSpeed = spatialSpeed,
          bitPerfectDac = bitPerfectDac,
          onOpenEq = { navController.navigate("settings/equalizer") },
        )
      }

      // 2. Progenitor Studio Reverb Card
      item {
        Card(
          colors =
            CardDefaults.cardColors(
              containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
          border =
            BorderStroke(
              1.dp,
              if (reverbPreset != ReverbPreset.OFF)
                MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
              else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            ),
          shape = RoundedCornerShape(22.dp),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
              ) {
                Box(
                  modifier =
                    Modifier.size(40.dp)
                      .clip(CircleShape)
                      .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    painter = painterResource(R.drawable.ic_audio_lab),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                  )
                }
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
                  color =
                    if (reverbPreset != ReverbPreset.OFF)
                      MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
              }
            }

            val activeReverbPresets = ReverbPreset.entries.filter { it != ReverbPreset.OFF }
            Column(
              verticalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              activeReverbPresets.chunked(2).forEach { rowPresets ->
                Row(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                ) {
                  rowPresets.forEach { preset ->
                    val selected = reverbPreset == preset
                    val colors = MaterialTheme.colorScheme
                    Surface(
                      shape = RoundedCornerShape(14.dp),
                      color =
                        if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                      border =
                        if (selected) BorderStroke(1.5.dp, colors.primary)
                        else BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.35f)),
                      modifier =
                        Modifier.weight(1f)
                          .fillMaxHeight()
                          .clip(RoundedCornerShape(14.dp))
                          .clickable {
                            val next = if (selected) ReverbPreset.OFF else preset
                            savePreset(next.name)
                            saveRoom(next.defaultRoomSize)
                            saveWet(next.defaultWet)
                            dsp.setReverb(next, next.defaultRoomSize, next.defaultWet)
                          },
                    ) {
                      Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                      ) {
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.SpaceBetween,
                          modifier = Modifier.fillMaxWidth(),
                        ) {
                          Text(
                            text = preset.title,
                            style =
                              MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                              ),
                            color =
                              if (selected) colors.onPrimaryContainer else colors.onSurface,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                          )
                          if (selected) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                              shape = CircleShape,
                              color = colors.primary,
                              modifier = Modifier.size(16.dp),
                            ) {
                              Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxSize(),
                              ) {
                                Icon(
                                  painter = painterResource(R.drawable.check),
                                  contentDescription = null,
                                  tint = colors.onPrimary,
                                  modifier = Modifier.size(11.dp),
                                )
                              }
                            }
                          }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                          text = preset.subtitle,
                          style = MaterialTheme.typography.bodySmall,
                          color =
                            if (selected) colors.onPrimaryContainer.copy(alpha = 0.85f)
                            else colors.onSurfaceVariant,
                          maxLines = 2,
                          overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                      }
                    }
                  }
                }
              }
            }

            AnimatedVisibility(visible = reverbPreset != ReverbPreset.OFF) {
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SliderRow(
                  label = "Room Size",
                  valueLabel = "${(reverbRoom * 100).roundToInt()}%",
                  value = reverbRoom,
                  valueRange = 0.1f..0.95f,
                  onValueChange = {
                    saveRoom(it)
                    dsp.setReverb(reverbPreset, it, reverbWet)
                  },
                )
                SliderRow(
                  label = "Wet Mix",
                  valueLabel = "${(reverbWet * 100).roundToInt()}%",
                  value = reverbWet,
                  valueRange = 0.05f..0.70f,
                  onValueChange = {
                    saveWet(it)
                    dsp.setReverb(reverbPreset, reverbRoom, it)
                  },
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
          border =
            BorderStroke(
              1.dp,
              if (spatial8d) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
              else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            ),
          shape = RoundedCornerShape(22.dp),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
              ) {
                Box(
                  modifier =
                    Modifier.size(40.dp)
                      .clip(CircleShape)
                      .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    painter = painterResource(R.drawable.spatial_tracking_apple),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                  )
                }
                Column {
                  Text(
                    text = "Spatial 8D Orbit",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(
                    text = "Rotates the soundstage smoothly around your headphones",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              EchoSwitch(
                checked = spatial8d,
                onCheckedChange = {
                  save8d(it)
                  dsp.setSpatial8d(it, spatialSpeed, spatialDepth)
                },
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(if (spatial8d) R.drawable.check else R.drawable.close),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            }

            AnimatedVisibility(visible = spatial8d) {
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SliderRow(
                  label = "Orbit Speed",
                  valueLabel = "${String.format("%.2f", spatialSpeed)} Hz",
                  value = spatialSpeed,
                  valueRange = 0.04f..0.50f,
                  onValueChange = {
                    save8dSpeed(it)
                    dsp.setSpatial8d(true, it, spatialDepth)
                  },
                )
                SliderRow(
                  label = "Orbit Depth",
                  valueLabel = "${(spatialDepth * 100).roundToInt()}%",
                  value = spatialDepth,
                  valueRange = 0.15f..1.0f,
                  onValueChange = {
                    save8dDepth(it)
                    dsp.setSpatial8d(true, spatialSpeed, it)
                  },
                )
              }
            }
          }
        }
      }

      // 4. Quick DSP Links
      item {
        Material3SettingsGroup(
          title = "Related DSP Controls",
          items =
            listOf(
              Material3SettingsItem(
                icon = painterResource(R.drawable.echoequlizer),
                title = { Text("Parametric Equalizer") },
                description = {
                  Text(
                    if (eqEnabled) "Active: ${eqProfile?.name ?: "Custom"}"
                    else "Open EQ & AutoEQ presets",
                  )
                },
                onClick = { navController.navigate("settings/equalizer") },
              ),
              Material3SettingsItem(
                icon = painterResource(R.drawable.graphic_eq),
                title = { Text("Stereo Widener") },
                description = { Text("Widen stereo separation before reverb & 8D") },
                trailingContent = {
                  EchoSwitch(
                    checked = spatialWidener,
                    onCheckedChange = {
                      onSpatialWidenerChange(it)
                      dsp.setStereoWidth(if (it) 1.35f else 1f)
                    },
                    thumbContent = {
                      Icon(
                        painter =
                          painterResource(
                            if (spatialWidener) R.drawable.check else R.drawable.close,
                          ),
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                      )
                    },
                  )
                },
                onClick = {
                  val next = !spatialWidener
                  onSpatialWidenerChange(next)
                  dsp.setStereoWidth(if (next) 1.35f else 1f)
                },
              ),
            ),
        )
      }
      item {
        Spacer(
          Modifier.windowInsetsPadding(
            LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
          ),
        )
      }
    }
  }
}

@Composable
private fun SliderRow(
  label: String,
  valueLabel: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
) {
  Column {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
      )
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(999.dp),
      ) {
        Text(
          text = valueLabel,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
      }
    }
    Slider(
      value = value,
      onValueChange = onValueChange,
      valueRange = valueRange,
    )
  }
}

private data class SignalStage(
  val title: String,
  val detail: String,
  val active: Boolean,
  val onClick: (() -> Unit)? = null,
)

@Composable
private fun SignalPathCard(
  eqLabel: String,
  eqActive: Boolean,
  widenerActive: Boolean,
  reverbPreset: ReverbPreset,
  reverbWet: Float,
  spatial8dActive: Boolean,
  spatialSpeed: Float,
  bitPerfectDac: Boolean,
  onOpenEq: () -> Unit,
) {
  val stages =
    listOf(
      SignalStage("Source Decoder", "Media3 / ExoPlayer PCM", active = true),
      SignalStage("Parametric EQ", eqLabel, active = eqActive, onClick = onOpenEq),
      SignalStage(
        "Stereo Widener",
        if (widenerActive) "1.35× Wide" else "Bypassed",
        active = widenerActive,
      ),
      SignalStage(
        "Progenitor Reverb",
        if (reverbPreset == ReverbPreset.OFF) "Bypassed"
        else "${reverbPreset.title} (${(reverbWet * 100).roundToInt()}%)",
        active = reverbPreset != ReverbPreset.OFF,
      ),
      SignalStage(
        "Spatial 8D Stage",
        if (spatial8dActive) "Orbit ${String.format("%.2f", spatialSpeed)} Hz" else "Bypassed",
        active = spatial8dActive,
      ),
      SignalStage(
        "Output Sink",
        if (bitPerfectDac) "Direct USB-DAC (Bit-Perfect)" else "Android AudioTrack",
        active = true,
      ),
    )

  Card(
    colors =
      CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
      ),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
    shape = RoundedCornerShape(24.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column {
          Text(
            text = "Audio Signal Path",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = "Live ExoPlayer DSP processing chain",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Surface(
          color =
            if (bitPerfectDac) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceContainer,
          shape = RoundedCornerShape(999.dp),
        ) {
          Text(
            text = if (bitPerfectDac) "USB-DAC" else "PCM Chain",
            style = MaterialTheme.typography.labelMedium,
            color =
              if (bitPerfectDac) MaterialTheme.colorScheme.onPrimaryContainer
              else MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      stages.forEachIndexed { index, stage ->
        val isLast = index == stages.lastIndex
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .then(
                if (stage.onClick != null) Modifier.clickable(onClick = stage.onClick)
                else Modifier,
              )
              .padding(horizontal = 4.dp),
          verticalAlignment = Alignment.Top,
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(24.dp),
          ) {
            Spacer(modifier = Modifier.height(6.dp))
            Box(
              modifier =
                Modifier.size(10.dp)
                  .clip(CircleShape)
                  .background(
                    if (stage.active) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant,
                  ),
            )
            if (!isLast) {
              Box(
                modifier =
                  Modifier.width(2.dp)
                    .height(26.dp)
                    .background(
                      if (stage.active) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                      else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    ),
              )
            }
          }

          Spacer(modifier = Modifier.width(10.dp))

          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stage.title,
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = if (stage.active) FontWeight.SemiBold else FontWeight.Normal,
              color =
                if (stage.active) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = stage.detail,
              style = MaterialTheme.typography.labelMedium,
              color =
                if (stage.active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}
