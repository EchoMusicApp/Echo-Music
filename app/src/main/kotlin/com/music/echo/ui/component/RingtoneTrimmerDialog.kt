package echo.music.iad1tya.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import echo.music.iad1tya.utils.RingtoneTrimSelection
import echo.music.iad1tya.utils.makeTimeString
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val WAVEFORM_BAR_COUNT = 48
private val PRESET_DURATIONS_SEC = listOf(15, 20, 30)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RingtoneTrimmerDialog(
    isVisible: Boolean,
    songId: String?,
    songTitle: String?,
    duration: Long,
    onDismiss: () -> Unit,
    onResolveStreamUrl: suspend (String) -> String?,
    onConfirm: (Long, Long) -> Unit,
) {
    if (!isVisible) return

    val context = LocalContext.current
    val totalDurationSec = remember(duration) {
        max(1f, RingtoneTrimSelection.sliderDurationSeconds(duration))
    }
    val maxPresetLimit = remember(totalDurationSec) {
        min(30f, totalDurationSec)
    }

    var rangeSec by remember(songId, totalDurationSec) {
        mutableStateOf(0f..maxPresetLimit)
    }
    var isLoading by remember(songId) { mutableStateOf(true) }
    var loadError by remember(songId) { mutableStateOf<String?>(null) }
    var isPlaying by remember(songId) { mutableStateOf(false) }
    var playbackPosMs by remember(songId) { mutableLongStateOf(0L) }
    var streamUrl by remember(songId) { mutableStateOf<String?>(null) }

    val exoPlayer = remember(songId) {
        ExoPlayer.Builder(context).build()
    }

    val waveformBars = remember(songId) {
        val seed = (songId ?: songTitle ?: "echo").hashCode().toFloat()
        List(WAVEFORM_BAR_COUNT) { idx ->
            val t = idx.toFloat() / WAVEFORM_BAR_COUNT.toFloat()
            val wave1 = abs(sin(t * 9.5f + seed * 0.01f))
            val wave2 = abs(sin(t * 21.0f - seed * 0.03f))
            (0.22f + 0.55f * wave1 + 0.23f * wave2).coerceIn(0.18f, 1f)
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(songId) {
        isLoading = true
        loadError = null
        streamUrl = null
        isPlaying = false
        playbackPosMs = (rangeSec.start * 1000f).toLong()

        val resolved = if (songId != null) {
            runCatching { onResolveStreamUrl(songId) }.getOrNull()
        } else {
            null
        }

        if (resolved.isNullOrBlank()) {
            loadError = "Unable to load audio preview"
            isLoading = false
        } else {
            streamUrl = resolved
            exoPlayer.setMediaItem(MediaItem.fromUri(resolved))
            exoPlayer.prepare()
            isLoading = false
        }
    }

    LaunchedEffect(isPlaying, rangeSec) {
        while (isPlaying) {
            val currentMs = exoPlayer.currentPosition
            playbackPosMs = currentMs
            val endMs = (rangeSec.endInclusive * 1000f).toLong()
            if (currentMs >= endMs) {
                exoPlayer.pause()
                val startMs = (rangeSec.start * 1000f).toLong()
                exoPlayer.seekTo(startMs)
                playbackPosMs = startMs
                isPlaying = false
            }
            delay(50)
        }
    }

    val selectedDurationSec = (rangeSec.endInclusive - rangeSec.start).coerceAtLeast(1f)
    val (startMs, endMs) =
        RingtoneTrimSelection.toMilliseconds(rangeSec.start, rangeSec.endInclusive)

    Dialog(
        onDismissRequest = {
            exoPlayer.pause()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Trim Ringtone",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!songTitle.isNullOrBlank()) {
                            Text(
                                text = songTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            exoPlayer.pause()
                            onDismiss()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Main Content
                if (isLoading) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            ContainedLoadingIndicator()
                            Text(
                                text = "Preparing audio preview...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    // Waveform + Playback Card
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                FilledIconButton(
                                    onClick = {
                                        if (streamUrl == null) return@FilledIconButton
                                        if (isPlaying) {
                                            exoPlayer.pause()
                                            isPlaying = false
                                        } else {
                                            val currentPos = exoPlayer.currentPosition
                                            if (currentPos < startMs || currentPos >= endMs) {
                                                exoPlayer.seekTo(startMs)
                                                playbackPosMs = startMs
                                            }
                                            exoPlayer.play()
                                            isPlaying = true
                                        }
                                    },
                                    enabled = streamUrl != null,
                                    modifier = Modifier.size(48.dp),
                                    shape = CircleShape,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                                        modifier = Modifier.size(26.dp),
                                    )
                                }

                                // Stylized waveform with selected window & live playhead
                                val activeColor = MaterialTheme.colorScheme.primary
                                val inactiveColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                                val highlightBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                val playheadColor = MaterialTheme.colorScheme.tertiary

                                Canvas(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(56.dp),
                                ) {
                                    val startRatio = (rangeSec.start / totalDurationSec).coerceIn(0f, 1f)
                                    val endRatio = (rangeSec.endInclusive / totalDurationSec).coerceIn(0f, 1f)
                                    val playRatio = ((playbackPosMs / 1000f) / totalDurationSec).coerceIn(0f, 1f)

                                    val leftX = startRatio * size.width
                                    val rightX = endRatio * size.width
                                    if (rightX > leftX) {
                                        drawRoundRect(
                                            color = highlightBg,
                                            topLeft = Offset(leftX, 0f),
                                            size = Size(rightX - leftX, size.height),
                                            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                                        )
                                    }

                                    val totalSlot = size.width / waveformBars.size
                                    val barWidth = (totalSlot * 0.56f).coerceAtLeast(2.dp.toPx())
                                    val maxBarHeight = size.height * 0.78f

                                    waveformBars.forEachIndexed { index, amplitude ->
                                        val centerRatio = (index + 0.5f) / waveformBars.size
                                        val inRange = centerRatio in startRatio..endRatio
                                        val barHeight = maxBarHeight * amplitude
                                        val topY = (size.height - barHeight) / 2f
                                        val x = index * totalSlot + (totalSlot - barWidth) / 2f

                                        drawRoundRect(
                                            color = if (inRange) activeColor else inactiveColor,
                                            topLeft = Offset(x, topY),
                                            size = Size(barWidth, barHeight),
                                            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                                        )
                                    }

                                    if (isPlaying || (playRatio >= startRatio && playRatio <= endRatio)) {
                                        val playX = playRatio * size.width
                                        drawLine(
                                            color = playheadColor,
                                            start = Offset(playX, 2.dp.toPx()),
                                            end = Offset(playX, size.height - 2.dp.toPx()),
                                            strokeWidth = 2.5.dp.toPx(),
                                        )
                                    }
                                }
                            }

                            // Range Slider
                            RangeSlider(
                                value = rangeSec,
                                onValueChange = { newRange ->
                                    val clampedStart = newRange.start.coerceIn(0f, max(0f, totalDurationSec - 1f))
                                    val clampedEnd = newRange.endInclusive.coerceIn(clampedStart + 1f, totalDurationSec)
                                    rangeSec = clampedStart..clampedEnd
                                },
                                onValueChangeFinished = {
                                    val newStartMs = (rangeSec.start * 1000f).toLong()
                                    exoPlayer.seekTo(newStartMs)
                                    playbackPosMs = newStartMs
                                },
                                valueRange = 0f..totalDurationSec,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )

                            // Start / Selected Duration / End Pills
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TimeStatPill(
                                    label = "Start",
                                    value = makeTimeString(startMs),
                                    modifier = Modifier.weight(1f),
                                )
                                TimeStatPill(
                                    label = "Length",
                                    value = "${selectedDurationSec.toInt()}s",
                                    highlighted = true,
                                    modifier = Modifier.weight(1f),
                                )
                                TimeStatPill(
                                    label = "End",
                                    value = makeTimeString(endMs),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    // Quick Length Presets
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Preset",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                        PRESET_DURATIONS_SEC.forEach { presetSec ->
                            if (totalDurationSec >= presetSec.toFloat()) {
                                val isSelected = abs(selectedDurationSec - presetSec) < 0.75f
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        val currentStart = rangeSec.start
                                        val targetEnd = currentStart + presetSec
                                        val updatedRange = if (targetEnd <= totalDurationSec) {
                                            currentStart..targetEnd
                                        } else {
                                            max(0f, totalDurationSec - presetSec)..totalDurationSec
                                        }
                                        rangeSec = updatedRange
                                        val seekMs = (updatedRange.start * 1000f).toLong()
                                        exoPlayer.seekTo(seekMs)
                                        playbackPosMs = seekMs
                                    },
                                    label = {
                                        Text(
                                            text = "${presetSec}s",
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    ),
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = loadError != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        loadError?.let { errorMsg ->
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                // Footer Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            exoPlayer.pause()
                            onDismiss()
                        },
                    ) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            exoPlayer.pause()
                            onConfirm(startMs, endMs)
                        },
                        enabled = !isLoading,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) {
                        Text(
                            text = "Set as Ringtone",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeStatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlighted) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (highlighted) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}
