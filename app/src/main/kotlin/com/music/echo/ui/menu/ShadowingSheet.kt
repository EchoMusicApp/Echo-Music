package echo.music.iad1tya.ui.menu

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import echo.music.iad1tya.LocalListenTogetherManager
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.ShadowingAutoAdvanceKey
import echo.music.iad1tya.constants.ShadowingExpandContractionsKey
import echo.music.iad1tya.constants.ShadowingGroupSentencesKey
import echo.music.iad1tya.constants.ShadowingOriginalSpeedKey
import echo.music.iad1tya.constants.ShadowingPauseMsKey
import echo.music.iad1tya.constants.ShadowingReplaySpeedKey
import echo.music.iad1tya.constants.ShadowingTtsRateKey
import echo.music.iad1tya.constants.ShadowingVoiceNameKey
import echo.music.iad1tya.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import echo.music.iad1tya.lyrics.LyricsUtils.parseLyrics
import echo.music.iad1tya.lyrics.shadowing.ShadowingConfig
import echo.music.iad1tya.lyrics.shadowing.ShadowingController
import echo.music.iad1tya.lyrics.shadowing.ShadowingLyricsMapper
import echo.music.iad1tya.lyrics.shadowing.ShadowingPhase
import echo.music.iad1tya.lyrics.shadowing.ShadowingSentence
import echo.music.iad1tya.shadowing.AndroidTtsSpeaker
import echo.music.iad1tya.shadowing.EchoMusicClipPlayer
import echo.music.iad1tya.shadowing.TtsVoiceOption
import echo.music.iad1tya.ui.component.EchoSwitch
import echo.music.iad1tya.ui.theme.NothingRed
import echo.music.iad1tya.ui.theme.NothingTextStyles
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.utils.rememberPreference
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * In-player Shadowing Mode bottom sheet following Echo Music's translucent / Nothing OS styling.
 *
 * Uses the active track's synced lyrics (from any of the 9 providers), respects the saved
 * per-song `lyricsOffset`, plays clips through the existing Media3 ExoPlayer, speaks normalized
 * English via Android TextToSpeech, and always restores the user's normal playback speed on close.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShadowingSheet(onDismiss: () -> Unit) {
  val playerConnection = LocalPlayerConnection.current ?: return
  val listenTogetherManager = LocalListenTogetherManager.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  val isNothing = MaterialTheme.isNothingTheme
  val nothingTokens = MaterialTheme.nothing
  val cardShape = RoundedCornerShape(24.dp)
  val cardBg =
    if (isNothing) nothingTokens.surface1
    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
  val cardBorder = if (isNothing) nothingTokens.border else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
  val primaryAccent = if (isNothing) NothingRed else MaterialTheme.colorScheme.primary

  val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
  val lyricsEntity by playerConnection.currentLyrics.collectAsState(initial = null)
  val currentSong by playerConnection.currentSong.collectAsState(initial = null)
  val trackDurationMs by playerConnection.duration.collectAsState()

  var originalSpeed by rememberPreference(ShadowingOriginalSpeedKey, 1.0f)
  var replaySpeed by rememberPreference(ShadowingReplaySpeedKey, 0.85f)
  var ttsRate by rememberPreference(ShadowingTtsRateKey, 0.90f)
  var shadowPauseMs by rememberPreference(ShadowingPauseMsKey, 2_500L)
  var groupSentences by rememberPreference(ShadowingGroupSentencesKey, true)
  var expandContractions by rememberPreference(ShadowingExpandContractionsKey, true)
  var autoAdvance by rememberPreference(ShadowingAutoAdvanceKey, true)
  var selectedVoiceName by rememberPreference(ShadowingVoiceNameKey, "")

  val savedLyricsOffsetMs = currentSong?.song?.lyricsOffset?.toLong() ?: 0L

  val clipPlayer = remember(playerConnection) {
    EchoMusicClipPlayer(
      playerConnection = playerConnection,
      isRestricted = {
        listenTogetherManager?.isGuestPlaybackRestricted == true ||
          playerConnection.service.castConnectionHandler?.isCasting?.value == true
      },
    )
  }
  val ttsSpeaker = remember(context) { AndroidTtsSpeaker(context) }
  val controller = remember(clipPlayer, ttsSpeaker, scope) {
    ShadowingController(
      scope = scope,
      clipPlayer = clipPlayer,
      speaker = ttsSpeaker,
      initialConfig =
        ShadowingConfig(
          originalSpeed = originalSpeed,
          replaySpeed = replaySpeed,
          ttsRate = ttsRate,
          shadowPauseMs = shadowPauseMs,
          timingOffsetMs = savedLyricsOffsetMs,
          groupSentences = groupSentences,
          expandContractionsForTts = expandContractions,
          autoAdvance = autoAdvance,
          selectedVoiceName = selectedVoiceName.takeIf { it.isNotBlank() },
        ),
    )
  }

  val shadowState by controller.state.collectAsState()
  val config by controller.config.collectAsState()
  val voices by ttsSpeaker.availableVoices.collectAsState()
  val ttsReady by ttsSpeaker.isReady.collectAsState()
  val ttsInitError by ttsSpeaker.initError.collectAsState()

  var showSettings by remember { mutableStateOf(false) }

  // Keep controller config synced with persisted preferences & per-song lyricsOffset
  LaunchedEffect(
    originalSpeed,
    replaySpeed,
    ttsRate,
    shadowPauseMs,
    savedLyricsOffsetMs,
    groupSentences,
    expandContractions,
    autoAdvance,
    selectedVoiceName,
  ) {
    controller.updateConfig {
      it.copy(
        originalSpeed = originalSpeed,
        replaySpeed = replaySpeed,
        ttsRate = ttsRate,
        shadowPauseMs = shadowPauseMs,
        timingOffsetMs = savedLyricsOffsetMs,
        groupSentences = groupSentences,
        expandContractionsForTts = expandContractions,
        autoAdvance = autoAdvance,
        selectedVoiceName = selectedVoiceName.takeIf { name -> name.isNotBlank() },
      )
    }
  }

  // Load / reload synced lines when song or lyrics change
  val rawLyrics = lyricsEntity?.lyrics?.trim()
  val providerName = lyricsEntity?.provider ?: "Synced"
  LaunchedEffect(mediaMetadata?.id, rawLyrics, trackDurationMs) {
    val lines =
      if (rawLyrics.isNullOrBlank() || rawLyrics == LYRICS_NOT_FOUND) {
        emptyList()
      } else {
        ShadowingLyricsMapper.fromLyricsEntries(
          entries = parseLyrics(rawLyrics),
          trackDurationMs = trackDurationMs.takeIf { it > 0L },
        )
      }
    controller.setLines(lines)
    if (lines.isNotEmpty()) {
      val currentPos = runCatching { playerConnection.player.currentPosition }.getOrDefault(0L)
      controller.selectSentenceForPosition(currentPos)
    }
  }

  // Always stop TTS and restore original playback speed when closing the sheet
  DisposableEffect(controller, clipPlayer, ttsSpeaker) {
    onDispose {
      controller.stop()
      clipPlayer.restorePlaybackSpeed()
      ttsSpeaker.release()
    }
  }

  val listState = rememberLazyListState()
  LaunchedEffect(shadowState.currentIndex, shadowState.sentences.size) {
    if (shadowState.sentences.isNotEmpty() && shadowState.currentIndex in shadowState.sentences.indices) {
      listState.animateScrollToItem((shadowState.currentIndex - 1).coerceAtLeast(0))
    }
  }

  Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
    // Header
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = if (isNothing) stringResource(R.string.shadowing_practice).uppercase()
          else stringResource(R.string.shadowing_practice),
          style = if (isNothing) NothingTextStyles.displayHeader else MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text =
            listOfNotNull(
              mediaMetadata?.title,
              providerName.takeIf { shadowState.sentences.isNotEmpty() },
              if (savedLyricsOffsetMs != 0L) "Offset ${if (savedLyricsOffsetMs > 0) "+" else ""}${savedLyricsOffsetMs}ms" else null,
            ).joinToString(" • "),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(onClick = { showSettings = !showSettings }) {
        Icon(
          imageVector = Icons.Rounded.Tune,
          contentDescription = stringResource(R.string.shadowing_settings),
          tint = if (showSettings) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      IconButton(onClick = onDismiss) {
        Icon(
          imageVector = Icons.Rounded.Close,
          contentDescription = stringResource(android.R.string.cancel),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    Spacer(Modifier.height(10.dp))

    // Error / TTS state notice
    val errorText = shadowState.errorMessage ?: ttsInitError
    if (!errorText.isNullOrBlank()) {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = errorText,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.weight(1f),
        )
        if (shadowState.errorMessage != null) {
          IconButton(onClick = controller::clearError, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
          }
        }
      }
    }

    if (showSettings) {
      ShadowingSettingsPanel(
        originalSpeed = originalSpeed,
        onOriginalSpeedChange = { originalSpeed = it },
        replaySpeed = replaySpeed,
        onReplaySpeedChange = { replaySpeed = it },
        ttsRate = ttsRate,
        onTtsRateChange = { ttsRate = it },
        shadowPauseMs = shadowPauseMs,
        onShadowPauseMsChange = { shadowPauseMs = it },
        groupSentences = groupSentences,
        onGroupSentencesChange = { groupSentences = it },
        expandContractions = expandContractions,
        onExpandContractionsChange = { expandContractions = it },
        autoAdvance = autoAdvance,
        onAutoAdvanceChange = { autoAdvance = it },
        voices = voices,
        selectedVoiceName = selectedVoiceName,
        onVoiceSelected = { selectedVoiceName = it },
        onTestVoice = {
          scope.launch {
            try {
              ttsSpeaker.speak(
                text = "I want to hear every word clearly when I listen to music.",
                rate = ttsRate,
                voiceName = selectedVoiceName.takeIf { it.isNotBlank() },
              )
            } catch (_: Exception) {}
          }
        },
        cardShape = cardShape,
        cardBg = cardBg,
        cardBorder = cardBorder,
        accent = primaryAccent,
      )
      Spacer(Modifier.height(10.dp))
    }

    if (shadowState.sentences.isEmpty()) {
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .clip(cardShape)
            .background(cardBg)
            .border(1.dp, cardBorder, cardShape)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = stringResource(R.string.shadowing_no_synced_lyrics),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      return@Column
    }

    // Active sentence flat card (Echo Music / Nothing OS style)
    val sentence = shadowState.currentSentence
    val phaseAccent by animateColorAsState(
      targetValue =
        when {
          isNothing -> NothingRed
          shadowState.phase == ShadowingPhase.SPEAK_NORMAL -> MaterialTheme.colorScheme.tertiary
          shadowState.phase == ShadowingPhase.SHADOW_PAUSE -> MaterialTheme.colorScheme.secondary
          shadowState.phase == ShadowingPhase.REPLAY_ORIGINAL -> MaterialTheme.colorScheme.primary
          else -> MaterialTheme.colorScheme.primary
        },
      label = "shadowPhaseAccent",
    )

    Column(
      modifier =
        Modifier.fillMaxWidth()
          .clip(cardShape)
          .background(cardBg)
          .border(1.dp, if (shadowState.isRunning) phaseAccent.copy(alpha = 0.65f) else cardBorder, cardShape)
          .padding(16.dp),
    ) {
      PhaseStepperRow(
        activePhase = shadowState.phase,
        shadowPauseEnabled = shadowPauseMs > 0L,
        accent = phaseAccent,
      )

      Spacer(Modifier.height(12.dp))

      if (sentence != null) {
        val statusLabel =
          when (shadowState.phase) {
            ShadowingPhase.IDLE -> if (ttsReady) "Tap Play to start loop" else "Starting Android TTS…"
            ShadowingPhase.PLAY_ORIGINAL -> "Listening (${formatRate(config.originalSpeed)})"
            ShadowingPhase.SPEAK_NORMAL -> "Normal English (${formatRate(config.ttsRate)})"
            ShadowingPhase.SHADOW_PAUSE -> "Your turn • ${String.format(Locale.US, "%.1fs", shadowState.shadowPauseRemainingMs / 1000f)}"
            ShadowingPhase.REPLAY_ORIGINAL -> "Replay (${formatRate(config.replaySpeed)})"
            ShadowingPhase.COMPLETED -> "Track complete"
          }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = statusLabel,
            style = MaterialTheme.typography.labelMedium,
            color = phaseAccent,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "${formatMs(sentence.startMs)} – ${formatMs(sentence.endMs)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Spacer(Modifier.height(8.dp))

        Text(
          text = sentence.sungText,
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )

        if (expandContractions && sentence.replacements.isNotEmpty()) {
          Spacer(Modifier.height(10.dp))
          Column(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(phaseAccent.copy(alpha = 0.08f))
                .padding(10.dp),
          ) {
            Text(
              text = stringResource(R.string.shadowing_spoken_clearly),
              style = MaterialTheme.typography.labelSmall,
              color = phaseAccent,
              fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
              text = sentence.spokenText,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              sentence.replacements.forEach { rep ->
                Text(
                  text = "${rep.sungForm} → ${rep.normalForm}",
                  style = MaterialTheme.typography.labelSmall,
                  color = phaseAccent,
                  modifier =
                    Modifier.clip(CircleShape)
                      .background(phaseAccent.copy(alpha = 0.14f))
                      .padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }
            }
          }
        }
      }

      Spacer(Modifier.height(12.dp))

      LinearProgressIndicator(
        progress = {
          if (shadowState.phase == ShadowingPhase.SPEAK_NORMAL) 1f else shadowState.clipProgress
        },
        modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
        color = phaseAccent,
        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
      )
    }

    Spacer(Modifier.height(12.dp))

    // Transport controls
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .clip(cardShape)
          .background(cardBg)
          .border(1.dp, cardBorder, cardShape)
          .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      IconButton(
        onClick = { controller.updateConfig { it.copy(loopCurrentSentence = !it.loopCurrentSentence) } },
      ) {
        Icon(
          imageVector = Icons.Rounded.RepeatOne,
          contentDescription = "Loop sentence",
          tint = if (config.loopCurrentSentence) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      IconButton(onClick = controller::previous) {
        Icon(
          imageVector = Icons.Rounded.SkipPrevious,
          contentDescription = "Previous sentence",
          tint = MaterialTheme.colorScheme.onSurface,
        )
      }
      Box(
        modifier =
          Modifier.size(52.dp)
            .clip(CircleShape)
            .background(primaryAccent)
            .clickable(onClick = controller::togglePlayPause),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = if (shadowState.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
          contentDescription = if (shadowState.isRunning) "Pause" else "Play",
          tint = if (isNothing) Color.White else MaterialTheme.colorScheme.onPrimary,
          modifier = Modifier.size(30.dp),
        )
      }
      IconButton(onClick = controller::next) {
        Icon(
          imageVector = Icons.Rounded.SkipNext,
          contentDescription = "Next sentence",
          tint = MaterialTheme.colorScheme.onSurface,
        )
      }
      IconButton(onClick = controller::replayCurrent) {
        Icon(
          imageVector = Icons.Rounded.Replay,
          contentDescription = "Replay sentence",
          tint = MaterialTheme.colorScheme.onSurface,
        )
      }
    }

    Spacer(Modifier.height(12.dp))

    // Scrollable clickable sentence queue
    LazyColumn(
      state = listState,
      modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 260.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      itemsIndexed(
        items = shadowState.sentences,
        key = { _, item -> item.id },
      ) { index, item ->
        SentenceItemRow(
          sentence = item,
          index = index,
          isActive = index == shadowState.currentIndex,
          accent = phaseAccent,
          cardBg = cardBg,
          cardBorder = cardBorder,
          onClick = { controller.playFrom(index) },
        )
      }
    }
  }
}

@Composable
private fun PhaseStepperRow(
  activePhase: ShadowingPhase,
  shadowPauseEnabled: Boolean,
  accent: Color,
) {
  val steps =
    buildList {
      add(Triple(ShadowingPhase.PLAY_ORIGINAL, stringResource(R.string.shadowing_phase_listen), Icons.Rounded.GraphicEq))
      add(Triple(ShadowingPhase.SPEAK_NORMAL, stringResource(R.string.shadowing_phase_speak), Icons.AutoMirrored.Rounded.VolumeUp))
      if (shadowPauseEnabled) {
        add(Triple(ShadowingPhase.SHADOW_PAUSE, stringResource(R.string.shadowing_phase_repeat), Icons.Rounded.RecordVoiceOver))
      }
      add(
        Triple(
          ShadowingPhase.REPLAY_ORIGINAL,
          stringResource(if (shadowPauseEnabled) R.string.shadowing_phase_replay else R.string.shadowing_phase_replay_short),
          Icons.Rounded.Replay,
        ),
      )
    }

  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    steps.forEach { (phase, label, icon) ->
      val active = activePhase == phase
      Row(
        modifier =
          Modifier.weight(1f)
            .clip(CircleShape)
            .background(if (active) accent.copy(alpha = 0.18f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .border(1.dp, if (active) accent else Color.Transparent, CircleShape)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(12.dp),
        )
        Spacer(Modifier.width(3.dp))
        Text(
          text = label,
          color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
          fontSize = 10.sp,
          fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
          maxLines = 1,
        )
      }
    }
  }
}

@Composable
private fun SentenceItemRow(
  sentence: ShadowingSentence,
  index: Int,
  isActive: Boolean,
  accent: Color,
  cardBg: Color,
  cardBorder: Color,
  onClick: () -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .background(if (isActive) accent.copy(alpha = 0.12f) else cardBg)
        .border(1.dp, if (isActive) accent.copy(alpha = 0.55f) else cardBorder, RoundedCornerShape(16.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.Top,
  ) {
    Text(
      text = String.format(Locale.US, "%02d", index + 1),
      style = MaterialTheme.typography.labelSmall,
      color = if (isActive) accent else MaterialTheme.colorScheme.onSurfaceVariant,
      fontWeight = FontWeight.Bold,
      modifier = Modifier.width(26.dp),
    )
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = sentence.sungText,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = "${formatMs(sentence.startMs)} – ${formatMs(sentence.endMs)}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ShadowingSettingsPanel(
  originalSpeed: Float,
  onOriginalSpeedChange: (Float) -> Unit,
  replaySpeed: Float,
  onReplaySpeedChange: (Float) -> Unit,
  ttsRate: Float,
  onTtsRateChange: (Float) -> Unit,
  shadowPauseMs: Long,
  onShadowPauseMsChange: (Long) -> Unit,
  groupSentences: Boolean,
  onGroupSentencesChange: (Boolean) -> Unit,
  expandContractions: Boolean,
  onExpandContractionsChange: (Boolean) -> Unit,
  autoAdvance: Boolean,
  onAutoAdvanceChange: (Boolean) -> Unit,
  voices: List<TtsVoiceOption>,
  selectedVoiceName: String,
  onVoiceSelected: (String) -> Unit,
  onTestVoice: () -> Unit,
  cardShape: RoundedCornerShape,
  cardBg: Color,
  cardBorder: Color,
  accent: Color,
) {
  var expanded by remember { mutableStateOf(false) }

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .clip(cardShape)
        .background(cardBg)
        .border(1.dp, cardBorder, cardShape)
        .padding(14.dp),
  ) {
    Text(
      text = "Original speed (${formatRate(originalSpeed)}) & Replay (${formatRate(replaySpeed)})",
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
    )
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      Text("Listen:", style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.CenterVertically))
      listOf(0.75f, 0.85f, 1.0f).forEach { speed ->
        PillOption(formatRate(speed), originalSpeed == speed, accent) { onOriginalSpeedChange(speed) }
      }
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      Text("Replay:", style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.CenterVertically))
      listOf(0.75f, 0.85f, 1.0f).forEach { speed ->
        PillOption(formatRate(speed), replaySpeed == speed, accent) { onReplaySpeedChange(speed) }
      }
    }

    Spacer(Modifier.height(10.dp))
    Text(
      text = "TTS speed (${formatRate(ttsRate)})",
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
    )
    Slider(
      value = ttsRate,
      onValueChange = onTtsRateChange,
      valueRange = 0.65f..1.20f,
      colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
    )

    Text(
      text = "Your turn pause",
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
    )
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      listOf(0L to "Off", 2_000L to "2s", 3_000L to "3s", 5_000L to "5s").forEach { (ms, label) ->
        PillOption(label, shadowPauseMs == ms, accent) { onShadowPauseMsChange(ms) }
      }
    }

    Spacer(Modifier.height(8.dp))
    SettingToggleRow(stringResource(R.string.shadowing_group_sentences), groupSentences, onGroupSentencesChange)
    SettingToggleRow(stringResource(R.string.shadowing_expand_contractions), expandContractions, onExpandContractionsChange)
    SettingToggleRow(stringResource(R.string.shadowing_auto_advance), autoAdvance, onAutoAdvanceChange)

    if (voices.isNotEmpty()) {
      Spacer(Modifier.height(8.dp))
      val label =
        voices.firstOrNull { it.name == selectedVoiceName }?.displayLabel ?: "System Default (English US)"
      ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
          value = label,
          onValueChange = {},
          readOnly = true,
          trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
          modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
          textStyle = MaterialTheme.typography.bodySmall,
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
          DropdownMenuItem(
            text = { Text("System Default (English US)") },
            onClick = {
              onVoiceSelected("")
              expanded = false
            },
          )
          voices.forEach { voice ->
            DropdownMenuItem(
              text = { Text(voice.displayLabel, style = MaterialTheme.typography.bodySmall) },
              onClick = {
                onVoiceSelected(voice.name)
                expanded = false
              },
            )
          }
        }
      }
    }

    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = onTestVoice, modifier = Modifier.fillMaxWidth()) {
      Text(stringResource(R.string.shadowing_test_voice))
    }
  }
}

@Composable
private fun PillOption(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
  Text(
    text = label,
    style = MaterialTheme.typography.labelSmall,
    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
    color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
    modifier =
      Modifier.clip(CircleShape)
        .background(if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
        .border(1.dp, if (selected) accent else Color.Transparent, CircleShape)
        .clickable(onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 5.dp),
  )
}

@Composable
private fun SettingToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    EchoSwitch(checked = checked, onCheckedChange = onCheckedChange)
  }
}

private fun formatMs(ms: Long): String {
  val totalSec = (ms / 1000L).coerceAtLeast(0L)
  return String.format(Locale.US, "%02d:%02d", totalSec / 60L, totalSec % 60L)
}

private fun formatRate(rate: Float): String = String.format(Locale.US, "%.2fx", rate)
