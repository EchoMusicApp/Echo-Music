package echo.music.iad1tya.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import echo.music.iad1tya.R
import echo.music.iad1tya.ui.theme.cyberpunk
import echo.music.iad1tya.ui.theme.isCyberpunkTheme
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import kotlinx.coroutines.delay

@Composable
fun DefaultDialog(
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  icon: (@Composable () -> Unit)? = null,
  title: (@Composable () -> Unit)? = null,
  buttons: (@Composable RowScope.() -> Unit)? = null,
  horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
  content: @Composable ColumnScope.() -> Unit,
) {
  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  val isCyberpunk = MaterialTheme.isCyberpunkTheme
  val cyber = MaterialTheme.cyberpunk
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier.padding(24.dp),
      shape =
        when {
          isCyberpunk -> cyber.cardShape
          isNothing -> RoundedCornerShape(24.dp)
          else -> AlertDialogDefaults.shape
        },
      color =
        when {
          isCyberpunk -> cyber.surface1
          isNothing -> tokens.surface1
          else -> AlertDialogDefaults.containerColor
        },
      border =
        when {
          isCyberpunk -> BorderStroke(1.dp, cyber.glowBorder)
          isNothing -> BorderStroke(1.dp, tokens.border)
          else -> null
        },
      tonalElevation = if (isNothing || isCyberpunk) 0.dp else AlertDialogDefaults.TonalElevation,
      shadowElevation = 0.dp,
    ) {
      Column(horizontalAlignment = horizontalAlignment, modifier = modifier.padding(24.dp)) {
        if (icon != null) {
          CompositionLocalProvider(
            LocalContentColor provides
              when {
                isCyberpunk -> cyber.accentCyan
                isNothing -> tokens.textPrimary
                else -> AlertDialogDefaults.iconContentColor
              },
          ) {
            Box(Modifier.align(Alignment.CenterHorizontally)) { icon() }
          }

          Spacer(Modifier.height(16.dp))
        }
        if (title != null) {
          CompositionLocalProvider(
            LocalContentColor provides
              when {
                isCyberpunk -> cyber.textPrimary
                isNothing -> tokens.textPrimary
                else -> AlertDialogDefaults.titleContentColor
              },
          ) {
            ProvideTextStyle(
              if (isNothing) MaterialTheme.typography.headlineSmall
              else MaterialTheme.typography.headlineSmall,
            ) {
              Box(
                Modifier.align(if (icon == null) Alignment.Start else Alignment.CenterHorizontally),
              ) {
                title()
              }
            }
          }

          Spacer(Modifier.height(16.dp))
        }

        content()

        if (buttons != null) {
          Spacer(Modifier.height(24.dp))

          FlowRow(modifier = Modifier.align(Alignment.End)) {
            CompositionLocalProvider(
              LocalContentColor provides
                if (isNothing) tokens.textPrimary else MaterialTheme.colorScheme.primary,
            ) {
              ProvideTextStyle(value = MaterialTheme.typography.labelLarge) { buttons() }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionPromptDialog(
  title: String? = null,
  titleBar: @Composable (RowScope.() -> Unit)? = null,
  onDismiss: () -> Unit,
  onConfirm: () -> Unit,
  onReset: (() -> Unit)? = null,
  onCancel: (() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit = {},
) {
  DefaultDialog(
    onDismiss = onDismiss,
    title =
      if (titleBar != null) {
        { Row { titleBar() } }
      } else if (title != null) {
        {
          Text(
            text = title,
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            style = MaterialTheme.typography.headlineSmall,
          )
        }
      } else null,
    buttons = {
      if (onReset != null) {
        Row(modifier = Modifier.weight(1f)) {
          TextButton(
            onClick = { onReset() },
          ) {
            Text(stringResource(R.string.reset))
          }
        }
      }

      if (onCancel != null) {
        TextButton(onClick = { onCancel() }) { Text(stringResource(android.R.string.cancel)) }
      }

      Button(onClick = { onConfirm() }) { Text(stringResource(android.R.string.ok)) }
    },
  ) {
    content()
  }
}

@Composable
fun ListDialog(
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  color: androidx.compose.ui.graphics.Color = AlertDialogDefaults.containerColor,
  title: (@Composable () -> Unit)? = null,
  content: LazyListScope.() -> Unit,
) {
  val isNothing = MaterialTheme.isNothingTheme
  val tokens = MaterialTheme.nothing
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier.padding(24.dp),
      shape = if (isNothing) RoundedCornerShape(24.dp) else AlertDialogDefaults.shape,
      color = if (isNothing) tokens.surface1 else color,
      border = if (isNothing) BorderStroke(1.dp, tokens.border) else null,
      tonalElevation = if (isNothing) 0.dp else AlertDialogDefaults.TonalElevation,
      shadowElevation = 0.dp,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.imePadding(),
      ) {
        if (title != null) {
          Box(
            modifier =
              Modifier.fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp),
          ) {
            title()
          }
        }
        LazyColumn(
          contentPadding = PaddingValues(top = if (title != null) 0.dp else 24.dp, bottom = 24.dp),
          content = content,
        )
      }
    }
  }
}

@Composable
fun InfoLabel(text: String) =
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.padding(horizontal = 8.dp),
  ) {
    Icon(
      painter = painterResource(id = R.drawable.info),
      contentDescription = null,
      tint = MaterialTheme.colorScheme.secondary,
      modifier = Modifier.padding(4.dp),
    )
    Text(
      text = text,
      style = MaterialTheme.typography.bodySmall,
      modifier = Modifier.padding(horizontal = 4.dp),
    )
  }

@Composable
fun TextFieldDialog(
  modifier: Modifier = Modifier,
  icon: (@Composable () -> Unit)? = null,
  title: (@Composable () -> Unit)? = null,
  initialTextFieldValue: TextFieldValue = TextFieldValue(),
  placeholder: @Composable (() -> Unit)? = null,
  singleLine: Boolean = true,
  autoFocus: Boolean = true,
  maxLines: Int = if (singleLine) 1 else 10,
  isInputValid: (String) -> Boolean = { it.isNotEmpty() },
  keyboardType: KeyboardType = KeyboardType.Text,
  visualTransformation: androidx.compose.ui.text.input.VisualTransformation = androidx.compose.ui.text.input.VisualTransformation.None,
  onDone: (String) -> Unit = {},
  onReset: (() -> Unit)? = null,
  resetText: String? = null,
  textFields: List<Pair<String, TextFieldValue>>? = null,
  onTextFieldsChange: ((Int, TextFieldValue) -> Unit)? = null,
  onDoneMultiple: ((List<String>) -> Unit)? = null,
  onDismiss: () -> Unit,
  autoDismiss: Boolean = true,
  extraContent: (@Composable () -> Unit)? = null,
) {
  val legacyFieldState = remember { mutableStateOf(initialTextFieldValue) }

  val focusRequester = remember { FocusRequester() }

  LaunchedEffect(Unit) {
    if (autoFocus) {
      delay(300)
      focusRequester.requestFocus()
    }
  }

  DefaultDialog(
    onDismiss = onDismiss,
    modifier = modifier,
    icon = icon,
    title = title,
    buttons = {
      if (onReset != null) {
        TextButton(
          onClick = {
            if (autoDismiss) onDismiss()
            onReset()
          },
        ) {
          Text(text = resetText ?: stringResource(R.string.clear))
        }
      }

      TextButton(onClick = onDismiss) { Text(text = stringResource(android.R.string.cancel)) }

      val isValid =
        textFields?.all { isInputValid(it.second.text) }
          ?: isInputValid(legacyFieldState.value.text)

      Button(
        enabled = isValid,
        onClick = {
          if (autoDismiss) onDismiss()
          if (textFields != null && onDoneMultiple != null) {
            onDoneMultiple(textFields.map { it.second.text })
          } else {
            onDone(legacyFieldState.value.text)
          }
        },
      ) {
        Text(text = stringResource(android.R.string.ok))
      }
    },
  ) {
    Column(modifier = Modifier.weight(weight = 1f, fill = false)) {
      if (textFields != null) {
        textFields.forEachIndexed { index, (label, value) ->
          OutlinedTextField(
            value = value,
            onValueChange = { onTextFieldsChange?.invoke(index, it) },
            placeholder = { Text(label) },
            singleLine = singleLine,
            maxLines = maxLines,
            colors = OutlinedTextFieldDefaults.colors(),
            shape = RoundedCornerShape(24.dp),
            visualTransformation = visualTransformation,
            keyboardOptions =
              KeyboardOptions(
                imeAction = if (singleLine) ImeAction.Done else ImeAction.None,
                keyboardType = keyboardType,
              ),
            keyboardActions =
              KeyboardActions(
                onDone = {
                  if (onDoneMultiple != null) {
                    onDoneMultiple(textFields.map { it.second.text })
                    if (autoDismiss) onDismiss()
                  }
                },
              ),
            modifier =
              Modifier.fillMaxWidth()
                .padding(bottom = if (index < textFields.size - 1) 12.dp else 0.dp)
                .then(if (index == 0) Modifier.focusRequester(focusRequester) else Modifier),
          )
        }
      } else {
        OutlinedTextField(
          value = legacyFieldState.value,
          onValueChange = { legacyFieldState.value = it },
          placeholder = placeholder,
          singleLine = singleLine,
          maxLines = maxLines,
          colors = OutlinedTextFieldDefaults.colors(),
          shape = RoundedCornerShape(24.dp),
          visualTransformation = visualTransformation,
          keyboardOptions =
            KeyboardOptions(
              imeAction = if (singleLine) ImeAction.Done else ImeAction.None,
              keyboardType = keyboardType,
            ),
          keyboardActions =
            KeyboardActions(
              onDone = {
                onDone(legacyFieldState.value.text)
                if (autoDismiss) onDismiss()
              },
            ),
          modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
        )
      }

      extraContent?.invoke()
    }
  }
}
