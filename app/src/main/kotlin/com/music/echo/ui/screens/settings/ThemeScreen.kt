@file:OptIn(
  ExperimentalMaterial3ExpressiveApi::class,
  ExperimentalLayoutApi::class,
  ExperimentalMaterial3Api::class,
)

package echo.music.iad1tya.ui.screens.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.AppFont
import echo.music.iad1tya.constants.DarkModeKey
import echo.music.iad1tya.constants.IsCyberpunkThemeKey
import echo.music.iad1tya.constants.IsMonochromeThemeKey
import echo.music.iad1tya.constants.IsNothingThemeKey
import echo.music.iad1tya.constants.PureBlackKey
import echo.music.iad1tya.constants.PureBlackMiniPlayerKey
import echo.music.iad1tya.constants.SelectedFontKey
import echo.music.iad1tya.constants.SelectedThemeColorKey
import echo.music.iad1tya.ui.component.CyberpunkDivider
import echo.music.iad1tya.ui.component.CyberpunkSectionHeader
import echo.music.iad1tya.ui.component.NothingDottedDivider
import echo.music.iad1tya.ui.component.NothingSectionHeader
import echo.music.iad1tya.ui.component.NothingSwitch
import echo.music.iad1tya.ui.theme.CyberCyan
import echo.music.iad1tya.ui.theme.CyberMagenta
import echo.music.iad1tya.ui.theme.CyberYellow
import echo.music.iad1tya.ui.theme.CyberpunkDarkTokens
import echo.music.iad1tya.ui.theme.CyberpunkLightTokens
import echo.music.iad1tya.ui.theme.CyberpunkTextStyles
import echo.music.iad1tya.ui.theme.DefaultThemeColor
import echo.music.iad1tya.ui.theme.NothingDarkTokens
import echo.music.iad1tya.ui.theme.NothingFonts
import echo.music.iad1tya.ui.theme.NothingLightTokens
import echo.music.iad1tya.ui.theme.NothingRed
import echo.music.iad1tya.ui.theme.NothingTextStyles
import echo.music.iad1tya.ui.theme.cyberpunk
import echo.music.iad1tya.ui.theme.isCyberpunkTheme
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.utils.rememberEnumPreference
import echo.music.iad1tya.utils.rememberPreference

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ThemeScreen(navController: NavController, highlightKey: String? = null) {
  val (darkMode, onDarkModeChange) = rememberEnumPreference(DarkModeKey, DarkMode.AUTO)
  val (pureBlack, onPureBlackChangeRaw) = rememberPreference(PureBlackKey, defaultValue = false)
  val (_, onPureBlackMiniPlayerChange) =
    rememberPreference(PureBlackMiniPlayerKey, defaultValue = false)
  val (isMonochrome, onMonochromeChange) =
    rememberPreference(IsMonochromeThemeKey, defaultValue = false)
  val (isNothingTheme, onNothingThemeChange) =
    rememberPreference(IsNothingThemeKey, defaultValue = false)
  val (isCyberpunkTheme, onCyberpunkThemeChange) =
    rememberPreference(IsCyberpunkThemeKey, defaultValue = false)
  val (_, onSelectedFontChange) =
    rememberPreference(SelectedFontKey, defaultValue = AppFont.SYSTEM.value)

  val onPureBlackChange: (Boolean) -> Unit = { enabled ->
    onPureBlackChangeRaw(enabled)
    onPureBlackMiniPlayerChange(enabled)
  }
  val (selectedThemeColorInt, onSelectedThemeColorChange) =
    rememberPreference(SelectedThemeColorKey, DefaultThemeColor.toArgb())

  val selectedThemeColor = Color(selectedThemeColorInt)

  val handleColorSelection: (Color) -> Unit = { color ->
    onNothingThemeChange(false)
    onCyberpunkThemeChange(false)
    onMonochromeChange(false)
    onSelectedThemeColorChange(color.toArgb())
  }

  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  val isCyberpunk = MaterialTheme.isCyberpunkTheme
  val cyber = MaterialTheme.cyberpunk

  Scaffold(
    containerColor =
      when {
        isCyberpunk -> cyber.canvas
        isNothing -> tokens.canvas
        else -> MaterialTheme.colorScheme.surface
      },
    topBar = {
      TopAppBar(
        title = {
          Text(
            text =
              if (isNothing || isCyberpunk) stringResource(R.string.theme_colors).uppercase()
              else stringResource(R.string.theme_colors),
            style =
              when {
                isCyberpunk -> CyberpunkTextStyles.screenTitle
                isNothing -> NothingTextStyles.screenTitle
                else -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
              },
          )
        },
        navigationIcon = {
          IconButton(onClick = { navController.navigateUp() }) {
            Icon(
              painterResource(R.drawable.arrow_back),
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor =
              when {
                isCyberpunk -> cyber.canvas
                isNothing -> tokens.canvas
                else -> Color.Transparent
              },
            scrolledContainerColor =
              when {
                isCyberpunk -> cyber.canvas
                isNothing -> tokens.canvas
                else -> MaterialTheme.colorScheme.surface
              },
          ),
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier =
        Modifier.fillMaxSize()
          .then(
            when {
              isCyberpunk -> Modifier.background(cyber.canvas)
              isNothing -> Modifier.background(tokens.canvas)
              else ->
                Modifier.background(
                  Brush.verticalGradient(
                    colors =
                      listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.1f),
                        MaterialTheme.colorScheme.surface,
                      ),
                  ),
                )
            },
          )
          .padding(innerPadding),
      contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 120.dp),
      verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
      item {
        when {
          isCyberpunk ->
            CyberpunkSectionHeader(
              title = stringResource(R.string.theme_mode),
              showLiveDot = true,
              modifier = Modifier.padding(bottom = 14.dp),
            )
          isNothing ->
            NothingSectionHeader(
              title = stringResource(R.string.theme_mode),
              showLiveDot = true,
              modifier = Modifier.padding(bottom = 14.dp),
            )
          else ->
            Text(
              text = stringResource(R.string.theme_mode),
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(bottom = 12.dp, start = 4.dp),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            CyberpunkThemeModeCard(
              modifier = Modifier.weight(1f),
              title = stringResource(R.string.theme_mode_cyberpunk),
              darkPreview = true,
              isSelected = isCyberpunkTheme && darkMode != DarkMode.OFF,
              onClick = {
                onCyberpunkThemeChange(true)
                onNothingThemeChange(false)
                onDarkModeChange(DarkMode.ON)
                onPureBlackChange(true)
                onMonochromeChange(false)
                onSelectedFontChange(AppFont.SHARE_TECH_MONO.value)
              },
            )
            CyberpunkThemeModeCard(
              modifier = Modifier.weight(1f),
              title = stringResource(R.string.theme_mode_cyberpunk_light),
              darkPreview = false,
              isSelected = isCyberpunkTheme && darkMode == DarkMode.OFF,
              onClick = {
                onCyberpunkThemeChange(true)
                onNothingThemeChange(false)
                onDarkModeChange(DarkMode.OFF)
                onPureBlackChange(false)
                onMonochromeChange(false)
                onSelectedFontChange(AppFont.SHARE_TECH_MONO.value)
              },
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            NothingThemeModeCard(
              modifier = Modifier.weight(1f),
              title = stringResource(R.string.theme_mode_nothing),
              darkPreview = true,
              isSelected = !isCyberpunkTheme && isNothingTheme && darkMode != DarkMode.OFF,
              onClick = {
                onCyberpunkThemeChange(false)
                onNothingThemeChange(true)
                onDarkModeChange(DarkMode.ON)
                onPureBlackChange(true)
                onMonochromeChange(false)
              },
            )
            NothingThemeModeCard(
              modifier = Modifier.weight(1f),
              title = stringResource(R.string.theme_mode_nothing_light),
              darkPreview = false,
              isSelected = !isCyberpunkTheme && isNothingTheme && darkMode == DarkMode.OFF,
              onClick = {
                onCyberpunkThemeChange(false)
                onNothingThemeChange(true)
                onDarkModeChange(DarkMode.OFF)
                onPureBlackChange(false)
                onMonochromeChange(false)
              },
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            ThemeModeCard(
              modifier = Modifier.weight(1f),
              title = stringResource(R.string.dark_theme_follow_system),
              icon = Icons.Rounded.BrightnessAuto,
              isSelected =
                !isCyberpunkTheme && !isNothingTheme && darkMode == DarkMode.AUTO && !isMonochrome,
              onClick = {
                onCyberpunkThemeChange(false)
                onNothingThemeChange(false)
                onDarkModeChange(DarkMode.AUTO)
                onPureBlackChange(false)
                onMonochromeChange(false)
              },
            )
            ThemeModeCard(
              modifier = Modifier.weight(1f),
              title = "Light",
              icon = Icons.Rounded.LightMode,
              isSelected =
                !isCyberpunkTheme && !isNothingTheme && darkMode == DarkMode.OFF && !isMonochrome,
              onClick = {
                onCyberpunkThemeChange(false)
                onNothingThemeChange(false)
                onDarkModeChange(DarkMode.OFF)
                onPureBlackChange(false)
                onMonochromeChange(false)
              },
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            ThemeModeCard(
              modifier = Modifier.weight(1f),
              title = "Dark",
              icon = Icons.Rounded.DarkMode,
              isSelected =
                !isCyberpunkTheme &&
                  !isNothingTheme &&
                  darkMode == DarkMode.ON &&
                  !pureBlack &&
                  !isMonochrome,
              onClick = {
                onCyberpunkThemeChange(false)
                onNothingThemeChange(false)
                onDarkModeChange(DarkMode.ON)
                onPureBlackChange(false)
                onMonochromeChange(false)
              },
            )
            ThemeModeCard(
              modifier = Modifier.weight(1f),
              title = "AMOLED",
              icon = Icons.Rounded.Contrast,
              isSelected = !isCyberpunkTheme && !isNothingTheme && pureBlack && !isMonochrome,
              onClick = {
                onCyberpunkThemeChange(false)
                onNothingThemeChange(false)
                onDarkModeChange(DarkMode.ON)
                onPureBlackChange(true)
                onMonochromeChange(false)
              },
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            ThemeModeCard(
              modifier = Modifier.weight(1f),
              title = stringResource(R.string.theme_mode_monochrome),
              painter = painterResource(R.drawable.ic_monochrome_mode),
              isSelected = !isCyberpunkTheme && !isNothingTheme && isMonochrome && !pureBlack,
              onClick = {
                onCyberpunkThemeChange(false)
                onNothingThemeChange(false)
                onMonochromeChange(true)
                onPureBlackChange(false)
              },
            )
            ThemeModeCard(
              modifier = Modifier.weight(1f),
              title = "Monochrome OLED",
              painter = painterResource(R.drawable.ic_monochrome_mode),
              isSelected = !isCyberpunkTheme && !isNothingTheme && isMonochrome && pureBlack,
              onClick = {
                onCyberpunkThemeChange(false)
                onNothingThemeChange(false)
                onDarkModeChange(DarkMode.ON)
                onMonochromeChange(true)
                onPureBlackChange(true)
              },
            )
          }
        }
      }

      item {
        when {
          isCyberpunk ->
            CyberpunkDivider(color = cyber.border, modifier = Modifier.padding(vertical = 8.dp))
          isNothing ->
            NothingDottedDivider(color = tokens.border, modifier = Modifier.padding(vertical = 8.dp))
          else ->
            HorizontalDivider(
              modifier = Modifier.padding(vertical = 12.dp, horizontal = 16.dp),
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
            )
        }
      }

      item {
        when {
          isCyberpunk ->
            CyberpunkSectionHeader(
              title = "${stringResource(R.string.color_palette)} // ${stringResource(R.string.theme_locked_label)}",
              modifier = Modifier.padding(bottom = 14.dp),
            )
          isNothing ->
            NothingSectionHeader(
              title = stringResource(R.string.color_palette),
              subtitle = "LOCKED IN NOTHING",
              modifier = Modifier.padding(bottom = 14.dp),
            )
          else ->
            Text(
              text = stringResource(R.string.color_palette),
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.padding(bottom = 16.dp, start = 4.dp),
            )
        }

        Card(
          modifier = Modifier.fillMaxWidth(),
          shape =
            when {
              isCyberpunk -> cyber.cardShape
              isNothing -> RoundedCornerShape(tokens.cardRadius)
              else -> RoundedCornerShape(32.dp)
            },
          colors =
            CardDefaults.cardColors(
              containerColor =
                when {
                  isCyberpunk -> cyber.surface1
                  isNothing -> tokens.surface1
                  else -> MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f)
                },
            ),
          elevation = CardDefaults.cardElevation(0.dp),
          border =
            BorderStroke(
              1.dp,
              when {
                isCyberpunk -> cyber.border
                isNothing -> tokens.border
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f)
              },
            ),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
          ) {
            if (isNothing) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(NothingRed))
                Text(
                  text = stringResource(R.string.theme_mode_nothing_desc),
                  style = NothingTextStyles.body,
                  color = tokens.textSecondary,
                )
              }
            }
            val isDynamic = selectedThemeColor == DefaultThemeColor
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(16.dp))
                  .clickable {
                    if (!isDynamic) {
                      handleColorSelection(DefaultThemeColor)
                    } else {
                      handleColorSelection(Color(0xFF1E88E5))
                    }
                  }
                  .padding(8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
              ) {
                Box(
                  modifier =
                    Modifier.size(40.dp)
                      .clip(RoundedCornerShape(12.dp))
                      .background(
                        if (isNothing) tokens.surface2
                        else MaterialTheme.colorScheme.primaryContainer,
                      ),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    painter = painterResource(R.drawable.palette),
                    contentDescription = null,
                    tint =
                      if (isNothing) tokens.textPrimary
                      else MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(24.dp),
                  )
                }
                Text(
                  text = stringResource(R.string.palette_dynamic),
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Medium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
              if (isNothing) {
                NothingSwitch(
                  checked = isDynamic && !isNothingTheme,
                  onCheckedChange = { checked ->
                    if (checked) {
                      handleColorSelection(DefaultThemeColor)
                    } else {
                      handleColorSelection(Color(0xFF1E88E5))
                    }
                  },
                )
              } else {
                Switch(
                  checked = isDynamic,
                  onCheckedChange = { checked ->
                    if (checked) {
                      handleColorSelection(DefaultThemeColor)
                    } else {
                      handleColorSelection(Color(0xFF1E88E5))
                    }
                  },
                )
              }
            }

            AnimatedVisibility(visible = !isDynamic && !isNothingTheme) {
              HsvColorPicker(
                initialColor =
                  if (selectedThemeColor == DefaultThemeColor) Color(0xFF1E88E5)
                  else selectedThemeColor,
                onColorCommit = { handleColorSelection(it) },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CyberpunkThemeModeCard(
  modifier: Modifier = Modifier,
  title: String,
  darkPreview: Boolean,
  isSelected: Boolean,
  onClick: () -> Unit,
) {
  val preview = if (darkPreview) CyberpunkDarkTokens else CyberpunkLightTokens
  val shape = preview.cardShape
  val scale by
    animateFloatAsState(
      targetValue = if (isSelected) 1.02f else 1f,
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "cyberCardScale",
    )

  Box(
    modifier =
      modifier
        .graphicsLayer {
          scaleX = scale
          scaleY = scale
        }
        .clip(shape)
        .background(preview.surface1)
        .border(
          width = if (isSelected) 2.dp else 1.dp,
          brush =
            if (isSelected) Brush.horizontalGradient(listOf(CyberCyan, CyberMagenta))
            else Brush.horizontalGradient(listOf(preview.border, preview.glowBorder)),
          shape = shape,
        )
        .clickable(onClick = onClick)
        .padding(vertical = 22.dp, horizontal = 12.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier =
          Modifier.clip(CutCornerShape(6.dp))
            .background(preview.canvas)
            .border(1.dp, preview.accentCyan.copy(alpha = 0.65f), CutCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
      ) {
        Box(modifier = Modifier.size(6.dp).background(preview.accentCyan))
        Box(modifier = Modifier.size(6.dp).background(preview.accentMagenta))
        Box(modifier = Modifier.size(6.dp).background(preview.accentYellow))
        Text(
          text = "HUD",
          style = CyberpunkTextStyles.monoBadge,
          color = preview.accentCyan,
        )
      }
      Text(
        text = title.uppercase(),
        style = CyberpunkTextStyles.monoBadge.copy(fontSize = 13.sp, letterSpacing = 1.sp),
        color = preview.textPrimary,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun NothingThemeModeCard(
  modifier: Modifier = Modifier,
  title: String,
  darkPreview: Boolean,
  isSelected: Boolean,
  onClick: () -> Unit,
) {
  val previewTokens = if (darkPreview) NothingDarkTokens else NothingLightTokens
  val scale by
    animateFloatAsState(
      targetValue = if (isSelected) 1.02f else 1f,
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "nothingCardScale",
    )

  Box(
    modifier =
      modifier
        .graphicsLayer {
          scaleX = scale
          scaleY = scale
        }
        .clip(RoundedCornerShape(22.dp))
        .background(previewTokens.surface1)
        .border(
          width = if (isSelected) 2.dp else 1.dp,
          color = if (isSelected) NothingRed else previewTokens.border,
          shape = RoundedCornerShape(22.dp),
        )
        .clickable(onClick = onClick)
        .padding(vertical = 22.dp, horizontal = 12.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Hardware dot-matrix badge preview
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier =
          Modifier.clip(CircleShape)
            .background(previewTokens.canvas)
            .border(1.dp, previewTokens.border, CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
      ) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(NothingRed))
        Text(
          text = "OS",
          fontFamily = NothingFonts.DotMatrix,
          fontSize = 13.sp,
          letterSpacing = 1.4.sp,
          color = previewTokens.textPrimary,
        )
      }
      Text(
        text = title.uppercase(),
        fontFamily = NothingFonts.DotMatrix,
        fontSize = 14.sp,
        letterSpacing = 1.2.sp,
        color = previewTokens.textPrimary,
      )
    }
  }
}

@Composable
fun ThemeModeCard(
  modifier: Modifier = Modifier,
  title: String,
  icon: ImageVector? = null,
  painter: androidx.compose.ui.graphics.painter.Painter? = null,
  isSelected: Boolean,
  onClick: () -> Unit,
) {
  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  val scale by
    animateFloatAsState(
      targetValue = if (isSelected) 1.02f else 1f,
      animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
      label = "scale",
    )
  val borderWidth by
    animateDpAsState(
      targetValue = if (isSelected) 2.dp else 1.dp,
      animationSpec = spring(stiffness = Spring.StiffnessMedium),
      label = "borderWidth",
    )

  val borderColor =
    when {
      isNothing && isSelected -> NothingRed
      isNothing -> tokens.border
      isSelected -> MaterialTheme.colorScheme.primary
      else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
    }

  val backgroundBrush =
    when {
      isNothing ->
        Brush.linearGradient(
          colors =
            listOf(
              if (isSelected) tokens.surface2 else tokens.surface1,
              if (isSelected) tokens.surface2 else tokens.surface1,
            ),
        )
      isSelected ->
        Brush.linearGradient(
          colors =
            listOf(
              MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
              MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
            ),
        )
      else ->
        Brush.linearGradient(
          colors =
            listOf(
              MaterialTheme.colorScheme.surfaceContainerLow,
              MaterialTheme.colorScheme.surfaceContainerLow,
            ),
        )
    }

  Box(
    modifier =
      modifier
        .graphicsLayer {
          scaleX = scale
          scaleY = scale
        }
        .clip(RoundedCornerShape(if (isNothing) tokens.cardRadius else 24.dp))
        .background(backgroundBrush)
        .border(
          borderWidth,
          borderColor,
          RoundedCornerShape(if (isNothing) tokens.cardRadius else 24.dp),
        )
        .clickable(onClick = onClick)
        .padding(vertical = 24.dp, horizontal = 12.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      if (painter != null) {
        Icon(
          painter = painter,
          contentDescription = null,
          tint =
            when {
              isNothing && isSelected -> tokens.textPrimary
              isNothing -> tokens.textSecondary
              isSelected -> MaterialTheme.colorScheme.primary
              else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
          modifier = Modifier.size(32.dp),
        )
      } else if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint =
            when {
              isNothing && isSelected -> tokens.textPrimary
              isNothing -> tokens.textSecondary
              isSelected -> MaterialTheme.colorScheme.primary
              else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
          modifier = Modifier.size(32.dp),
        )
      }
      Text(
        text = if (isNothing) title.uppercase() else title,
        style =
          if (isNothing) NothingTextStyles.monoTimer.copy(fontWeight = FontWeight.Bold)
          else MaterialTheme.typography.titleMedium,
        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
        color =
          when {
            isNothing && isSelected -> tokens.textPrimary
            isNothing -> tokens.textSecondary
            isSelected -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
          },
      )
    }
  }
}

@Composable
fun HsvColorPicker(
  modifier: Modifier = Modifier,
  initialColor: Color,
  onColorCommit: (Color) -> Unit,
) {
  var hsv by remember {
    val h = FloatArray(3)
    android.graphics.Color.colorToHSV(initialColor.toArgb(), h)
    mutableStateOf(h)
  }

  LaunchedEffect(initialColor) {
    val currentC = android.graphics.Color.HSVToColor(hsv)
    if (currentC != initialColor.toArgb()) {
      val h = FloatArray(3)
      android.graphics.Color.colorToHSV(initialColor.toArgb(), h)
      hsv = h
    }
  }

  var hue by remember { mutableFloatStateOf(hsv[0]) }
  var saturation by remember { mutableFloatStateOf(hsv[1]) }
  var value by remember { mutableFloatStateOf(hsv[2]) }

  LaunchedEffect(hsv) {
    hue = hsv[0]
    saturation = hsv[1]
    value = hsv[2]
  }

  fun getLocalColor(): Color =
    Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value)))

  fun commitColor() {
    hsv = floatArrayOf(hue, saturation, value)
    onColorCommit(getLocalColor())
  }

  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(60.dp)
          .clip(RoundedCornerShape(16.dp))
          .background(getLocalColor()),
    )

    CustomColorSlider(
      value = hue,
      onValueChange = { hue = it },
      onValueChangeFinished = { commitColor() },
      valueRange = 0f..360f,
      label = "Hue",
      brush =
        Brush.horizontalGradient(
          colors =
            listOf(
              Color.Red,
              Color.Yellow,
              Color.Green,
              Color.Cyan,
              Color.Blue,
              Color.Magenta,
              Color.Red,
            ),
        ),
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomColorSlider(
  value: Float,
  onValueChange: (Float) -> Unit,
  onValueChangeFinished: () -> Unit,
  valueRange: ClosedFloatingPointRange<Float>,
  label: String,
  brush: Brush,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(bottom = 8.dp),
    )
    Box(
      modifier =
        Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(16.dp)).background(brush),
      contentAlignment = Alignment.CenterStart,
    ) {
      Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        valueRange = valueRange,
        colors =
          SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = Color.Transparent,
            inactiveTrackColor = Color.Transparent,
          ),
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}
