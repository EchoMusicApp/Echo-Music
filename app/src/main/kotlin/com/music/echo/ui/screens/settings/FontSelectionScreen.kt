/** vivimusic Project (C) 2026 Licensed under GPL-3.0 | See git history for contributors */
package com.music.echo.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.music.echo.ui.components.AnimatedRadioButton
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.AppFont
import echo.music.iad1tya.constants.SelectedFontKey
import echo.music.iad1tya.ui.component.IconButton
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.utils.rememberPreference

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FontSelectionScreen(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
) {
  val selectedFontState = rememberPreference(SelectedFontKey, defaultValue = AppFont.SYSTEM.value)
  val selectedFont = selectedFontState.value
  val onSelectedFontChange: (String) -> Unit = { selectedFontState.value = it }
  val activeFontFamily =
    remember(selectedFont) {
      when (AppFont.fromValue(selectedFont)) {
        AppFont.SYSTEM -> FontFamily.Default
        AppFont.SERIF -> FontFamily.Serif
      }
    }

  Column(
    Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(
          androidx.compose.foundation.layout.WindowInsetsSides.Horizontal,
        ),
      )
      .fillMaxSize()
      .padding(horizontal = 16.dp),
  ) {
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(
          androidx.compose.foundation.layout.WindowInsetsSides.Top,
        ),
      ),
    )
    Spacer(modifier = Modifier.height(16.dp))

    // Typography Preview Card
    Card(
      shape = MaterialTheme.shapes.large,
      colors =
        CardDefaults.cardColors(
          containerColor = MaterialTheme.colorScheme.primaryContainer,
          contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
      modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
    ) {
      Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
        Text(
          text = stringResource(R.string.typography_preview).uppercase(),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.padding(bottom = 8.dp),
        )

        Text(
          text = stringResource(R.string.preview_text_quote),
          fontFamily = activeFontFamily,
          style = MaterialTheme.typography.headlineMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.padding(bottom = 12.dp),
        )

        Text(
          text =
            "The selected typeface is applied to display text, headlines and titles.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
        )
      }
    }

    Spacer(modifier = Modifier.height(16.dp))

    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
      // Options settings group
      Material3SettingsGroup(
        title = stringResource(R.string.font_selection),
        items =
          listOf(
            Material3SettingsItem(
              customIcon = {
                AnimatedRadioButton(selected = selectedFont == AppFont.SYSTEM.value, onClick = null)
              },
              title = {
                Text(text = stringResource(R.string.font_system), fontFamily = FontFamily.Default)
              },
              description = {
                Text(
                  text = stringResource(R.string.font_system_desc),
                  fontFamily = FontFamily.Default,
                )
              },
              onClick = { onSelectedFontChange(AppFont.SYSTEM.value) },
            ),
            Material3SettingsItem(
              customIcon = {
                AnimatedRadioButton(selected = selectedFont == AppFont.SERIF.value, onClick = null)
              },
              title = { Text(text = "Serif", fontFamily = FontFamily.Serif) },
              description = {
                Text(text = "Classic serif typeface", fontFamily = FontFamily.Serif)
              },
              onClick = { onSelectedFontChange(AppFont.SERIF.value) },
            ),
          ),
      )
      Spacer(modifier = Modifier.height(36.dp))
      Spacer(
        Modifier.windowInsetsPadding(
          LocalPlayerAwareWindowInsets.current.only(
            androidx.compose.foundation.layout.WindowInsetsSides.Bottom,
          ),
        ),
      )
    }
  }

  TopAppBar(
    title = { Text(stringResource(R.string.app_font)) },
    navigationIcon = {
      IconButton(
        onClick = navController::navigateUp,
        onLongClick = { navController.popBackStack() },
      ) {
        Icon(
          painter = painterResource(R.drawable.arrow_back),
          contentDescription = null,
        )
      }
    },
  )
}
