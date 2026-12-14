package echo.music.iad1tya.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.AutomixDebugOverlayKey
import echo.music.iad1tya.constants.CrossfadeDurationKey
import echo.music.iad1tya.constants.CrossfadeEnabledKey
import echo.music.iad1tya.constants.CrossfadeGaplessKey
import echo.music.iad1tya.constants.CrossmixLengthKey
import echo.music.iad1tya.constants.CrossmixStuntsKey
import echo.music.iad1tya.constants.CrossmixStyleKey
import echo.music.iad1tya.playback.smart.CrossmixLength
import echo.music.iad1tya.playback.smart.CrossmixStyle
import echo.music.iad1tya.playback.smart.StyleUse
import echo.music.iad1tya.ui.component.DefaultDialog
import echo.music.iad1tya.ui.component.IconButton
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.ui.utils.backToMain
import echo.music.iad1tya.utils.rememberPreference

/**
 * Everything about how one song turns into the next, in one place: the crossfade every song gets,
 * and the Mix a playlist, album or radio gets when it is started with its Mix button. Before, these
 * were scattered through the player settings next to unrelated options, with Smart Crossmix and the
 * Mix as two features that set the same thing.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransitionsSettings(navController: NavController, scrollBehavior: TopAppBarScrollBehavior) {
  val scrollState = rememberScrollState()

  val (crossfadeEnabled, onCrossfadeEnabledChange) =
    rememberPreference(CrossfadeEnabledKey, defaultValue = false)
  val (crossfadeDuration, onCrossfadeDurationChange) =
    rememberPreference(CrossfadeDurationKey, defaultValue = 5f)
  val (crossfadeGapless, onCrossfadeGaplessChange) =
    rememberPreference(CrossfadeGaplessKey, defaultValue = true)
  val (crossfadeManualSkip, onCrossfadeManualSkipChange) =
    rememberPreference(echo.music.iad1tya.constants.CrossfadeManualSkipKey, defaultValue = false)
  val (styleName, onStyleChange) =
    rememberPreference(CrossmixStyleKey, defaultValue = CrossmixStyle.AUTO.name)
  val (lengthName, onLengthChange) =
    rememberPreference(CrossmixLengthKey, defaultValue = CrossmixLength.MEDIUM.name)
  val (stunts, onStuntsChange) = rememberPreference(CrossmixStuntsKey, defaultValue = true)
  val (debugOverlay, onDebugOverlayChange) =
    rememberPreference(AutomixDebugOverlayKey, defaultValue = false)
  val (specialEffects, onSpecialEffectsChange) =
    rememberPreference(echo.music.iad1tya.constants.AutomixSpecialEffectsKey, defaultValue = false)
  val context = androidx.compose.ui.platform.LocalContext.current

  val style = runCatching { CrossmixStyle.valueOf(styleName) }.getOrDefault(CrossmixStyle.AUTO)
  val length = runCatching { CrossmixLength.valueOf(lengthName) }.getOrDefault(CrossmixLength.MEDIUM)
  val automatic = style == CrossmixStyle.AUTO
  var showBetaDialog by remember { mutableStateOf(false) }

  if (showBetaDialog) {
    DefaultDialog(
      onDismiss = { showBetaDialog = false },
      title = { Text(stringResource(R.string.crossfade_beta_title)) },
      buttons = {
        TextButton(onClick = { showBetaDialog = false }) { Text(stringResource(R.string.cancel)) }
        TextButton(
          onClick = {
            showBetaDialog = false
            onCrossfadeEnabledChange(true)
          }
        ) {
          Text(stringResource(R.string.enable))
        }
      },
    ) {
      Text(stringResource(R.string.crossfade_beta_message))
    }
  }

  Column(
    Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal)
      )
      .verticalScroll(scrollState)
      .padding(horizontal = 16.dp)
  ) {
    Spacer(
      Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top))
    )
    Spacer(Modifier.height(16.dp))

    Material3SettingsGroup(
      scrollState = scrollState,
      title = stringResource(R.string.transitions_crossfade_group),
      items =
        buildList {
          add(
            Material3SettingsItem(
              icon = painterResource(R.drawable.linear_scale),
              title = { Text(stringResource(R.string.crossfade)) },
              description = { Text(stringResource(R.string.crossfade_desc)) },
              showBadge = true,
              trailingContent = {
                Switch(
                  checked = crossfadeEnabled,
                  onCheckedChange = {
                    if (!crossfadeEnabled) showBetaDialog = true else onCrossfadeEnabledChange(false)
                  },
                )
              },
              onClick = {
                if (!crossfadeEnabled) showBetaDialog = true else onCrossfadeEnabledChange(false)
              },
            )
          )
          if (crossfadeEnabled) {
            add(
              Material3SettingsItem(
                icon = painterResource(R.drawable.timer),
                title = { Text(stringResource(R.string.crossfade_duration)) },
                description = {
                  Column {
                    Text(
                      pluralStringResource(
                        R.plurals.seconds,
                        crossfadeDuration.toInt(),
                        crossfadeDuration.toInt(),
                      )
                    )
                    Slider(
                      value = crossfadeDuration,
                      onValueChange = onCrossfadeDurationChange,
                      valueRange = 1f..15f,
                      steps = 13,
                    )
                  }
                },
              )
            )
            add(
              Material3SettingsItem(
                icon = painterResource(R.drawable.album),
                title = { Text(stringResource(R.string.crossfade_gapless)) },
                description = { Text(stringResource(R.string.crossfade_gapless_desc)) },
                trailingContent = {
                  Switch(checked = crossfadeGapless, onCheckedChange = onCrossfadeGaplessChange)
                },
                onClick = { onCrossfadeGaplessChange(!crossfadeGapless) },
              )
            )
            add(
              Material3SettingsItem(
                icon = painterResource(R.drawable.skip_next),
                title = { Text(stringResource(R.string.crossfade_manual_skip)) },
                description = { Text(stringResource(R.string.crossfade_manual_skip_desc)) },
                trailingContent = {
                  Switch(checked = crossfadeManualSkip, onCheckedChange = onCrossfadeManualSkipChange)
                },
                onClick = { onCrossfadeManualSkipChange(!crossfadeManualSkip) },
              )
            )
          }
        },
    )

    Spacer(Modifier.height(24.dp))

    // The Mix: how it sounds. It is started from a playlist, album or radio, never globally.
    SectionTitle(stringResource(R.string.mix_source_beta))
    MixIntroCard()
    Spacer(Modifier.height(12.dp))

    Text(
      stringResource(R.string.transitions_mode),
      style = MaterialTheme.typography.titleSmall,
      modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
      SegmentedButton(
        selected = automatic,
        onClick = { onStyleChange(CrossmixStyle.AUTO.name) },
        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
        icon = {
          SegmentedButtonDefaults.Icon(active = automatic) {
            Icon(
              painterResource(R.drawable.ic_mix_beta),
              contentDescription = null,
              modifier = Modifier.size(SegmentedButtonDefaults.IconSize),
            )
          }
        },
      ) {
        Text(stringResource(R.string.transitions_mode_auto))
      }
      SegmentedButton(
        selected = !automatic,
        onClick = { if (automatic) onStyleChange(CrossmixStyle.SMOOTH_BLEND.name) },
        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
        icon = {
          SegmentedButtonDefaults.Icon(active = !automatic) {
            Icon(
              painterResource(R.drawable.tune),
              contentDescription = null,
              modifier = Modifier.size(SegmentedButtonDefaults.IconSize),
            )
          }
        },
      ) {
        Text(stringResource(R.string.transitions_mode_manual))
      }
    }
    Text(
      stringResource(
        if (automatic) R.string.transitions_mode_auto_desc else R.string.transitions_mode_manual_desc
      ),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(start = 4.dp, top = 8.dp, end = 4.dp),
    )

    AnimatedVisibility(
      visible = !automatic,
      enter = expandVertically() + fadeIn(),
      exit = shrinkVertically() + fadeOut(),
    ) {
      Column {
        Spacer(Modifier.height(16.dp))
        Text(
          stringResource(R.string.transitions_style),
          style = MaterialTheme.typography.titleSmall,
          modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        val manualStyles =
          CrossmixStyle.entries
            .filter { it != CrossmixStyle.AUTO }
            .filter { stunts || it.category != StyleUse.Flavour }
        Column(
          verticalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          manualStyles.chunked(2).forEach { rowStyles ->
            Row(
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            ) {
              rowStyles.forEach { option ->
                StyleCard(
                  style = option,
                  selected = option == style,
                  onClick = { onStyleChange(option.name) },
                  modifier = Modifier.weight(1f).fillMaxHeight(),
                )
              }
              if (rowStyles.size == 1) {
                Spacer(Modifier.weight(1f))
              }
            }
          }
        }
      }
    }

    // In both modes: how long the Mix tries to make its blends (shorter when the songs leave less room).
    Spacer(Modifier.height(16.dp))
    Text(
      stringResource(R.string.transitions_length),
      style = MaterialTheme.typography.titleSmall,
      modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
      CrossmixLength.entries.forEachIndexed { index, option ->
        SegmentedButton(
          selected = option == length,
          onClick = { onLengthChange(option.name) },
          shape = SegmentedButtonDefaults.itemShape(index, CrossmixLength.entries.size),
        ) {
          Text(
            stringResource(
              when (option) {
                CrossmixLength.SHORT -> R.string.transitions_length_short
                CrossmixLength.MEDIUM -> R.string.transitions_length_medium
                CrossmixLength.LONG -> R.string.transitions_length_long
              }
            )
          )
        }
      }
    }

    Spacer(Modifier.height(16.dp))
    Material3SettingsGroup(
      scrollState = scrollState,
      items =
        listOf(
          Material3SettingsItem(
            icon = painterResource(R.drawable.sparks),
            title = { Text(stringResource(R.string.transitions_effects)) },
            description = { Text(stringResource(R.string.transitions_effects_desc)) },
            trailingContent = { Switch(checked = stunts, onCheckedChange = onStuntsChange) },
            onClick = { onStuntsChange(!stunts) },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.discover_tune),
            title = { Text(stringResource(R.string.mix_special_effects)) },
            description = { Text(stringResource(R.string.mix_special_effects_desc)) },
            trailingContent = {
              Switch(checked = specialEffects, onCheckedChange = onSpecialEffectsChange)
            },
            onClick = { onSpecialEffectsChange(!specialEffects) },
          ),
        ),
    )

    Spacer(Modifier.height(24.dp))
    Material3SettingsGroup(
      scrollState = scrollState,
      title = stringResource(R.string.transitions_advanced),
      items =
        listOf(
          Material3SettingsItem(
            icon = painterResource(R.drawable.bug_report),
            title = { Text(stringResource(R.string.automix_debug)) },
            description = { Text(stringResource(R.string.automix_debug_desc)) },
            trailingContent = {
              Switch(checked = debugOverlay, onCheckedChange = onDebugOverlayChange)
            },
            onClick = { onDebugOverlayChange(!debugOverlay) },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.share),
            title = { Text(stringResource(R.string.mix_export_log)) },
            description = { Text(stringResource(R.string.mix_export_log_desc)) },
            onClick = { echo.music.iad1tya.playback.MixLogExport.share(context) },
          ),
        ),
    )

    Spacer(Modifier.height(16.dp))
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom)
      )
    )
  }

  TopAppBar(
    title = { Text(stringResource(R.string.transitions)) },
    navigationIcon = {
      IconButton(onClick = navController::navigateUp, onLongClick = navController::backToMain) {
        Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
      }
    },
  )
}

@Composable
private fun SectionTitle(text: String) {
  Text(
    text = text.uppercase(),
    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
  )
}

/** What the Mix is and where it starts: it has no switch here, it is pressed on what to play. */
@Composable
private fun MixIntroCard() {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.secondaryContainer,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(16.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(44.dp),
      ) {
        Icon(
          painterResource(R.drawable.ic_mix_beta),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onPrimary,
          modifier = Modifier.padding(10.dp),
        )
      }
      Spacer(Modifier.width(14.dp))
      Text(
        stringResource(R.string.mix_source_settings_desc),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
      )
    }
  }
}

@Composable
private fun StyleCard(
  style: CrossmixStyle,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
    border =
      if (selected) BorderStroke(1.5.dp, colors.primary)
      else BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.35f)),
    modifier = modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick),
  ) {
    Column(
      verticalArrangement = Arrangement.SpaceBetween,
      modifier = Modifier.fillMaxSize().padding(14.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = style.title,
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
          color = if (selected) colors.onPrimaryContainer else colors.onSurface,
          maxLines = 1,
          overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        if (selected) {
          Spacer(Modifier.width(6.dp))
          Surface(
            shape = CircleShape,
            color = colors.primary,
            modifier = Modifier.size(18.dp),
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
              Icon(
                painter = painterResource(R.drawable.check),
                contentDescription = null,
                tint = colors.onPrimary,
                modifier = Modifier.size(12.dp),
              )
            }
          }
        }
      }
      Spacer(Modifier.height(4.dp))
      Text(
        text = style.subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = if (selected) colors.onPrimaryContainer.copy(alpha = 0.85f) else colors.onSurfaceVariant,
        maxLines = 2,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
      )
    }
  }
}
