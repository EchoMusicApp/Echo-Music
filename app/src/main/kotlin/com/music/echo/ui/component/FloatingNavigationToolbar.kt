@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package echo.music.iad1tya.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarScrollBehavior
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.MiniPlayerHeight
import echo.music.iad1tya.constants.NavigationBarHeight
import echo.music.iad1tya.ui.screens.Screens
import echo.music.iad1tya.ui.theme.CyberpunkTextStyles
import echo.music.iad1tya.ui.theme.NothingRed
import echo.music.iad1tya.ui.theme.NothingTextStyles
import echo.music.iad1tya.ui.theme.cyberpunk
import echo.music.iad1tya.ui.theme.isCyberpunkTheme
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FloatingNavigationToolbar(
  items: List<Screens>,
  pureBlack: Boolean,
  modifier: Modifier = Modifier,
  onFabClick: (() -> Unit)? = null,
  fabIconRes: Int? = null,
  fabContentDescription: String = "",
  onMusicFlowClick: (() -> Unit)? = null,
  musicFlowIconRes: Int? = R.drawable.swipe_vertical,
  musicFlowContentDescription: String = "",
  onShuffleClick: (() -> Unit)? = null,
  shuffleEnabled: Boolean = false,
  shuffleIconRes: Int? = null,
  shuffleContentDescription: String = "",
  onMusicRecognitionClick: (() -> Unit)? = null,
  musicRecognitionContentDescription: String = "",
  onAiHubClick: (() -> Unit)? = null,
  aiHubIconRes: Int? = null,
  aiHubContentDescription: String = "",
  onWrappedClick: (() -> Unit)? = null,
  scrollBehavior: FloatingToolbarScrollBehavior? = null,
  onSearchLongClick: (() -> Unit)? = null,
  isCollapsed: Boolean = false,
  onExpandClick: () -> Unit = {},
  isSelected: (Screens) -> Boolean,
  onItemClick: (Screens, Boolean) -> Unit,
) {
  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  val isCyberpunk = MaterialTheme.isCyberpunkTheme
  val cyber = MaterialTheme.cyberpunk
  val toolbarContainerColor =
    when {
      isCyberpunk -> cyber.surface1
      isNothing -> tokens.surface1
      pureBlack -> Color.Black
      else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
  val toolbarColors =
    FloatingToolbarDefaults.standardFloatingToolbarColors(
      toolbarContainerColor = androidx.compose.ui.graphics.Color.Transparent,
    )

  val outlineColor =
    when {
      isCyberpunk -> cyber.glowBorder
      isNothing -> tokens.border
      else -> MaterialTheme.colorScheme.outline
    }
  val toolbarShape =
    if (isCyberpunk) cyber.cardShape
    else androidx.compose.foundation.shape.RoundedCornerShape(percent = 50)
  val glassConfig = LocalGlassEffectConfig.current
  val useGlass = !isNothing && !isCyberpunk && glassConfig.isEnabledFor(GlassComponent.NAV_BAR)

  val toolbarModifier =
    if (useGlass) {
        androidx.compose.ui.Modifier.clip(toolbarShape)
          .liquidGlass(
            config = glassConfig,
            shape = toolbarShape,
          )
      } else {
        androidx.compose.ui.Modifier.then(
            if (isCyberpunk) Modifier.cyberpunkNeonBorder(toolbarShape, highlighted = true)
            else Modifier,
          )
          .clip(toolbarShape)
          .background(toolbarContainerColor)
      }
      .then(
        if (!isCyberpunk) {
          Modifier.border(
            1.dp,
            if (isNothing) outlineColor else outlineColor.copy(alpha = 0.3f),
            toolbarShape,
          )
        } else {
          Modifier
        },
      )

  val hasOverflowMenu =
    onMusicFlowClick != null ||
      (onShuffleClick != null && shuffleIconRes != null) ||
      (onAiHubClick != null && aiHubIconRes != null) ||
      onMusicRecognitionClick != null
  val hasFabAction = onFabClick != null && fabIconRes != null

  val activeScreen = items.find { isSelected(it) } ?: items.firstOrNull()
  val density = LocalDensity.current
  var measuredFullWidth by remember { mutableStateOf(0.dp) }
  val collapseProgress by
    animateFloatAsState(
      targetValue = if (isCollapsed && activeScreen != null) 1f else 0f,
      animationSpec =
        androidx.compose.animation.core.spring(
          stiffness = 500f,
          dampingRatio = 0.9f,
        ),
      visibilityThreshold = 0.001f,
      label = "navCollapseProgress",
    )

  BoxWithConstraints(
    modifier = modifier.fillMaxWidth(),
    contentAlignment = Alignment.BottomStart,
  ) {
    val showSelectedLabels = true
    val maxAvailableWidth = maxWidth.coerceAtMost(480.dp)
    val effectiveFullWidth =
      if (measuredFullWidth > 0.dp) measuredFullWidth.coerceAtMost(maxAvailableWidth)
      else maxAvailableWidth

    val isMorphing = collapseProgress > 0f
    val currentWidth = lerp(effectiveFullWidth, MiniPlayerHeight, collapseProgress)
    val currentHeight = lerp(NavigationBarHeight, MiniPlayerHeight, collapseProgress)
    val expandedXOffset = ((maxWidth - effectiveFullWidth) / 2f).coerceAtLeast(0.dp)
    val currentXOffset = lerp(expandedXOffset, 0.dp, collapseProgress)

    Box(
      modifier = Modifier.fillMaxSize(),
      contentAlignment = Alignment.BottomStart,
    ) {
      Box(
        modifier =
          (if (isMorphing) {
              Modifier.graphicsLayer { translationX = currentXOffset.toPx() }
                .width(currentWidth)
                .height(currentHeight)
            } else {
              Modifier.graphicsLayer { translationX = expandedXOffset.toPx() }.widthIn(max = 480.dp)
            })
            .then(toolbarModifier),
        contentAlignment = Alignment.CenterStart,
      ) {
        val expandedAlpha = (1f - collapseProgress * 2.2f).coerceIn(0f, 1f)
        HorizontalFloatingToolbar(
          expanded = true,
          modifier =
            (if (isMorphing && measuredFullWidth > 0.dp) {
                Modifier.requiredWidth(effectiveFullWidth)
              } else {
                Modifier.widthIn(max = 480.dp)
              })
              .onGloballyPositioned { coordinates ->
                val widthDp = with(density) { coordinates.size.width.toDp() }
                if (!isMorphing && widthDp > MiniPlayerHeight) {
                  measuredFullWidth = widthDp
                }
              }
              .graphicsLayer { alpha = expandedAlpha },
          colors = toolbarColors,
          scrollBehavior = scrollBehavior,
        ) {
          ToolbarItemsContainer(
            items = items,
            pureBlack = pureBlack,
            showSelectedLabels = showSelectedLabels,
            onMusicRecognitionClick = onMusicRecognitionClick,
            musicRecognitionContentDescription = musicRecognitionContentDescription,
            isSelected = isSelected,
            onItemClick = onItemClick,
            hasOverflowMenu = hasOverflowMenu,
            onMusicFlowClick = onMusicFlowClick,
            musicFlowIconRes = musicFlowIconRes,
            musicFlowContentDescription = musicFlowContentDescription,
            onShuffleClick = onShuffleClick,
            shuffleEnabled = shuffleEnabled,
            shuffleIconRes = shuffleIconRes,
            onAiHubClick = onAiHubClick,
            aiHubIconRes = aiHubIconRes,
            aiHubContentDescription = aiHubContentDescription,
            onWrappedClick = onWrappedClick,
            hasFabAction = hasFabAction,
            onFabClick = onFabClick,
            fabIconRes = fabIconRes,
            fabContentDescription = fabContentDescription,
            onSearchLongClick = onSearchLongClick,
          )
        }

        val collapsedAlpha = ((collapseProgress - 0.35f) / 0.65f).coerceIn(0f, 1f)
        if (activeScreen != null && collapsedAlpha > 0.01f) {
          Box(
            modifier =
              Modifier.fillMaxSize()
                .then(
                  if (isCollapsed) {
                    Modifier.clickable(
                      interactionSource = remember { MutableInteractionSource() },
                      indication = LocalIndication.current,
                      role = Role.Button,
                      onClick = onExpandClick,
                    )
                  } else {
                    Modifier
                  },
                )
                .graphicsLayer {
                  alpha = collapsedAlpha
                  val s = 0.78f + 0.22f * collapsedAlpha
                  scaleX = s
                  scaleY = s
                },
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              painter = painterResource(activeScreen.iconIdActive),
              contentDescription = stringResource(activeScreen.titleId),
              tint = floatingToolbarSelectedItemContentColor(pureBlack),
              modifier = Modifier.size(24.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ToolbarItemsContainer(
  items: List<Screens>,
  pureBlack: Boolean,
  showSelectedLabels: Boolean,
  onMusicRecognitionClick: (() -> Unit)?,
  musicRecognitionContentDescription: String,
  isSelected: (Screens) -> Boolean,
  onItemClick: (Screens, Boolean) -> Unit,
  hasOverflowMenu: Boolean = false,
  onMusicFlowClick: (() -> Unit)? = null,
  musicFlowIconRes: Int? = null,
  musicFlowContentDescription: String = "",
  onShuffleClick: (() -> Unit)? = null,
  shuffleEnabled: Boolean = false,
  shuffleIconRes: Int? = null,
  onAiHubClick: (() -> Unit)? = null,
  aiHubIconRes: Int? = null,
  aiHubContentDescription: String = "",
  onWrappedClick: (() -> Unit)? = null,
  hasFabAction: Boolean = false,
  onFabClick: (() -> Unit)? = null,
  fabIconRes: Int? = null,
  fabContentDescription: String = "",
  onSearchLongClick: (() -> Unit)? = null,
) {
  val density = LocalDensity.current
  val itemWidths = remember { mutableStateMapOf<Screens, Dp>() }
  val itemPositions = remember { mutableStateMapOf<Screens, Dp>() }

  val activeScreen = items.find { isSelected(it) }
  val targetWidth = itemWidths[activeScreen] ?: 0.dp
  val targetPosition = itemPositions[activeScreen] ?: 0.dp

  val slidingPillWidth by
    animateDpAsState(
      targetValue = targetWidth,
      animationSpec =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
      label = "pillWidth",
    )

  val slidingPillOffset by
    animateDpAsState(
      targetValue = targetPosition,
      animationSpec =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
      label = "pillOffset",
    )

  Box(modifier = Modifier.height(IntrinsicSize.Min)) {
    Box(modifier = Modifier.matchParentSize()) {
      if (targetWidth > 0.dp) {
        Box(
          modifier =
            Modifier.offset(x = slidingPillOffset)
              .width(slidingPillWidth)
              .fillMaxHeight()
              .background(
                color = floatingToolbarSelectedItemContainerColor(pureBlack),
                shape = RoundedCornerShape(24.dp),
              ),
        )
      }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
      val compactItems = items.size >= 5
      items.forEach { screen ->
        val selected = isSelected(screen)
        FloatingNavigationToolbarItem(
          screen = screen,
          selected = selected,
          showSelectedLabel = showSelectedLabels,
          compact = compactItems,
          pureBlack = pureBlack,
          onClick = { onItemClick(screen, selected) },
          onLongClick = if (screen == Screens.Search) onSearchLongClick else null,
          modifier =
            Modifier.onGloballyPositioned { coordinates ->
              itemWidths[screen] = with(density) { coordinates.size.width.toDp() }
              itemPositions[screen] = with(density) { coordinates.positionInParent().x.toDp() }
            },
        )
      }

      if (hasOverflowMenu) {
        FloatingToolbarOverflowMenuButton(
          pureBlack = pureBlack,
          onMusicFlowClick = onMusicFlowClick,
          musicFlowIconRes = musicFlowIconRes,
          musicFlowContentDescription = musicFlowContentDescription,
          onShuffleClick = onShuffleClick,
          shuffleEnabled = shuffleEnabled,
          shuffleIconRes = shuffleIconRes,
          onAiHubClick = onAiHubClick,
          aiHubIconRes = aiHubIconRes,
          aiHubContentDescription = aiHubContentDescription,
          onMusicRecognitionClick = onMusicRecognitionClick,
          musicRecognitionContentDescription = musicRecognitionContentDescription,
          onWrappedClick = onWrappedClick,
        )
      } else if (hasFabAction && fabIconRes != null && onFabClick != null) {
        FloatingToolbarFabAction(
          pureBlack = pureBlack,
          onClick = onFabClick,
          iconRes = fabIconRes,
          contentDescription = fabContentDescription,
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FloatingToolbarOverflowMenuButton(
  pureBlack: Boolean,
  onMusicFlowClick: (() -> Unit)? = null,
  musicFlowIconRes: Int? = null,
  musicFlowContentDescription: String = "",
  onShuffleClick: (() -> Unit)?,
  shuffleEnabled: Boolean,
  shuffleIconRes: Int?,
  onAiHubClick: (() -> Unit)?,
  aiHubIconRes: Int?,
  aiHubContentDescription: String,
  onMusicRecognitionClick: (() -> Unit)? = null,
  musicRecognitionContentDescription: String = "",
  onWrappedClick: (() -> Unit)? = null,
) {
  var showSheet by rememberSaveable { mutableStateOf(false) }
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val scope = rememberCoroutineScope()

  Box {
    FloatingNavigationToolbarActionItem(
      iconRes = R.drawable.more_horiz,
      contentDescription = stringResource(R.string.more_label),
      pureBlack = pureBlack,
      onClick = { showSheet = true },
    )

    if (showSheet) {
      val isNothingSheet = MaterialTheme.isNothingTheme
      val sheetTokens = MaterialTheme.nothing
      ModalBottomSheet(
        onDismissRequest = { showSheet = false },
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor =
          if (isNothingSheet) sheetTokens.surface1 else MaterialTheme.colorScheme.surfaceContainer,
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 32.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text =
              if (isNothingSheet) stringResource(R.string.more_options).uppercase()
              else stringResource(R.string.more_options),
            style =
              if (isNothingSheet) {
                NothingTextStyles.sectionHeader.copy(fontSize = 16.sp)
              } else {
                MaterialTheme.typography.headlineSmall.copy(
                  fontWeight = FontWeight.Bold,
                  letterSpacing = 0.5.sp,
                )
              },
            color =
              if (isNothingSheet) sheetTokens.textPrimary else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
          )

          Material3SettingsGroup(
            compact = true,
            items =
              buildList {
                if (onMusicFlowClick != null && musicFlowIconRes != null) {
                  add(
                    Material3SettingsItem(
                      title = {
                        Text(
                          musicFlowContentDescription.ifEmpty {
                            stringResource(R.string.music_flow_discover)
                          },
                        )
                      },
                      icon = painterResource(musicFlowIconRes),
                      onClick = {
                        scope.launch {
                          sheetState.hide()
                          showSheet = false
                          onMusicFlowClick()
                        }
                      },
                    ),
                  )
                }

                if (onAiHubClick != null && aiHubIconRes != null) {
                  add(
                    Material3SettingsItem(
                      title = { Text(aiHubContentDescription) },
                      icon = painterResource(aiHubIconRes),
                      tintIcon = false,
                      iconShape = androidx.compose.foundation.shape.CircleShape,
                      onClick = {
                        scope.launch {
                          sheetState.hide()
                          showSheet = false
                          onAiHubClick()
                        }
                      },
                    ),
                  )
                }

                if (onMusicRecognitionClick != null) {
                  add(
                    Material3SettingsItem(
                      title = {
                        Text(
                          musicRecognitionContentDescription.ifEmpty {
                            stringResource(R.string.recognition)
                          },
                        )
                      },
                      icon = painterResource(R.drawable.mic),
                      onClick = {
                        scope.launch {
                          sheetState.hide()
                          showSheet = false
                          onMusicRecognitionClick()
                        }
                      },
                    ),
                  )
                }

                if (onShuffleClick != null && shuffleIconRes != null) {
                  add(
                    Material3SettingsItem(
                      title = { Text(stringResource(R.string.shuffle)) },
                      icon = painterResource(shuffleIconRes),
                      trailingContent = {
                        EchoSwitch(
                          checked = shuffleEnabled,
                          onCheckedChange = { onShuffleClick() },
                          modifier = Modifier.scale(0.85f),
                        )
                      },
                      onClick = { onShuffleClick() },
                    ),
                  )
                }
              },
          )
        }
      }
    }
  }
}

@Composable
private fun FloatingToolbarFabAction(
  pureBlack: Boolean,
  onClick: (() -> Unit)?,
  iconRes: Int?,
  contentDescription: String,
) {
  if (onClick == null || iconRes == null) return

  FloatingNavigationToolbarActionItem(
    iconRes = iconRes,
    contentDescription = contentDescription.ifEmpty { stringResource(R.string.create_playlist) },
    pureBlack = pureBlack,
    onClick = onClick,
  )
}

@Composable
private fun FloatingNavigationToolbarItem(
  screen: Screens,
  selected: Boolean,
  showSelectedLabel: Boolean,
  compact: Boolean = false,
  pureBlack: Boolean,
  onClick: () -> Unit,
  onLongClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(24.dp)
  val showLabel = selected && showSelectedLabel && !compact
  val transition = updateTransition(targetState = selected, label = "navItem_${screen.route}")

  val contentColor by
    transition.animateColor(
      transitionSpec = { spring(stiffness = Spring.StiffnessMedium) },
      label = "contentColor",
    ) { isSelected ->
      if (isSelected) floatingToolbarSelectedItemContentColor(pureBlack)
      else floatingToolbarItemContentColor(pureBlack)
    }

  val iconScale by
    transition.animateFloat(
      transitionSpec = {
        spring(
          dampingRatio = Spring.DampingRatioMediumBouncy,
          stiffness = Spring.StiffnessMediumLow,
        )
      },
      label = "iconScale",
    ) { isSelected ->
      if (isSelected) 1.12f else 1.0f
    }

  val horizontalPadding by
    transition.animateDp(
      transitionSpec = {
        spring(
          dampingRatio = Spring.DampingRatioNoBouncy,
          stiffness = Spring.StiffnessMediumLow,
        )
      },
      label = "horizontalPadding",
    ) { isSelected ->
      when {
        isSelected && showLabel -> 14.dp
        compact -> 8.dp
        else -> 12.dp
      }
    }

  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val pressScale by
    animateFloatAsState(
      targetValue = if (isPressed) 0.91f else 1f,
      animationSpec =
        spring(
          dampingRatio = Spring.DampingRatioMediumBouncy,
          stiffness = Spring.StiffnessMedium,
        ),
      label = "pressScale",
    )

  Row(
    modifier =
      modifier
        .scale(pressScale)
        .clip(shape)
        .combinedClickable(
          interactionSource = interactionSource,
          indication = LocalIndication.current,
          role = Role.Tab,
          onClick = onClick,
          onLongClick = onLongClick,
        )
        .widthIn(min = if (compact) 42.dp else 48.dp)
        .padding(
          horizontal = horizontalPadding,
          vertical = if (MaterialTheme.isNothingTheme) 8.dp else 12.dp,
        ),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Crossfade(
        targetState = selected,
        animationSpec =
          spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
          ),
        label = "iconCrossfade",
        modifier = Modifier.scale(iconScale),
      ) { isSelected ->
        Icon(
          painter = painterResource(if (isSelected) screen.iconIdActive else screen.iconIdInactive),
          contentDescription = stringResource(screen.titleId),
          tint = contentColor,
        )
      }
      if (MaterialTheme.isCyberpunkTheme && selected) {
        Spacer(modifier = Modifier.size(2.dp))
        Box(
          modifier =
            Modifier.size(width = 10.dp, height = 2.dp)
              .background(MaterialTheme.cyberpunk.accentCyan),
        )
      } else if (MaterialTheme.isNothingTheme && selected) {
        Spacer(modifier = Modifier.size(2.dp))
        Box(
          modifier = Modifier.size(4.dp).clip(CircleShape).background(NothingRed),
        )
      }
    }

    AnimatedVisibility(
      visible = showLabel,
      enter =
        fadeIn(
          spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
          ),
        ) +
          expandHorizontally(
            animationSpec =
              spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
              ),
            expandFrom = Alignment.Start,
          ),
      exit =
        fadeOut(
          spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
          ),
        ) +
          shrinkHorizontally(
            animationSpec =
              spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
              ),
            shrinkTowards = Alignment.Start,
          ),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(modifier = Modifier.size(8.dp))
        Text(
          text =
            if (MaterialTheme.isNothingTheme || MaterialTheme.isCyberpunkTheme)
              stringResource(screen.titleId).uppercase()
            else stringResource(screen.titleId),
          color = contentColor,
          style =
            when {
              MaterialTheme.isCyberpunkTheme -> CyberpunkTextStyles.monoBadge.copy(fontSize = 11.sp)
              MaterialTheme.isNothingTheme -> NothingTextStyles.monoBadge.copy(fontSize = 11.sp)
              else -> MaterialTheme.typography.labelLarge
            },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun floatingToolbarContainerColor(pureBlack: Boolean): Color {
  return when {
    MaterialTheme.isCyberpunkTheme -> MaterialTheme.cyberpunk.surface1
    MaterialTheme.isNothingTheme -> MaterialTheme.nothing.surface1
    pureBlack -> Color.Black
    else -> MaterialTheme.colorScheme.surfaceContainer
  }
}

@Composable
private fun floatingToolbarFabContainerColor(pureBlack: Boolean): Color {
  return when {
    MaterialTheme.isCyberpunkTheme -> MaterialTheme.cyberpunk.surface2
    MaterialTheme.isNothingTheme -> MaterialTheme.nothing.surface2
    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
  }
}

@Composable
private fun floatingToolbarFabContentColor(pureBlack: Boolean): Color {
  return when {
    MaterialTheme.isCyberpunkTheme -> MaterialTheme.cyberpunk.accentCyan
    MaterialTheme.isNothingTheme -> MaterialTheme.nothing.textPrimary
    else -> MaterialTheme.colorScheme.onSurface
  }
}

@Composable
private fun floatingToolbarSelectedItemContainerColor(pureBlack: Boolean): Color {
  return when {
    MaterialTheme.isCyberpunkTheme -> MaterialTheme.cyberpunk.accentCyan.copy(alpha = 0.16f)
    MaterialTheme.isNothingTheme -> MaterialTheme.nothing.surface2
    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
  }
}

@Composable
private fun floatingToolbarSelectedItemContentColor(pureBlack: Boolean): Color {
  return when {
    MaterialTheme.isCyberpunkTheme -> MaterialTheme.cyberpunk.accentCyan
    MaterialTheme.isNothingTheme -> MaterialTheme.nothing.textPrimary
    else -> MaterialTheme.colorScheme.onSurface
  }
}

@Composable
private fun floatingToolbarItemContentColor(pureBlack: Boolean): Color {
  return when {
    MaterialTheme.isCyberpunkTheme -> MaterialTheme.cyberpunk.textSecondary
    MaterialTheme.isNothingTheme -> MaterialTheme.nothing.textSecondary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
  }
}

@Composable
private fun FloatingNavigationToolbarActionItem(
  iconRes: Int,
  contentDescription: String,
  pureBlack: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val pressScale by
    animateFloatAsState(
      targetValue = if (isPressed) 0.91f else 1f,
      animationSpec =
        spring(
          dampingRatio = Spring.DampingRatioMediumBouncy,
          stiffness = Spring.StiffnessMedium,
        ),
      label = "pressScale",
    )

  Row(
    modifier =
      modifier
        .scale(pressScale)
        .clip(RoundedCornerShape(24.dp))
        .clickable(
          interactionSource = interactionSource,
          indication = LocalIndication.current,
          role = Role.Button,
          onClick = onClick,
        )
        .widthIn(min = 48.dp)
        .padding(horizontal = 12.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      painter = painterResource(iconRes),
      contentDescription = contentDescription,
      tint = floatingToolbarItemContentColor(pureBlack),
    )
  }
}
