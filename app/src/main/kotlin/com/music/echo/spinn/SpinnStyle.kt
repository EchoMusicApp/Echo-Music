package echo.music.iad1tya.spinn

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** True in the AMOLED theme. */
@Composable fun spinnIsDark(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** Card surface: white on the light theme, near-black on AMOLED. */
@Composable
fun spinnCardColor(): Color = if (spinnIsDark()) Color(0xFF121317) else Color.White

/** A raised card with a soft shadow (no shadow on black, where it would be invisible). */
@Composable
fun Modifier.spinnCard(shape: Shape = RoundedCornerShape(24.dp), elevation: Dp = 10.dp): Modifier {
  val color = spinnCardColor()
  val dark = spinnIsDark()
  return this.shadow(
      elevation = if (dark) 0.dp else elevation,
      shape = shape,
      clip = false,
      ambientColor = Color(0x33233A66),
      spotColor = Color(0x33233A66),
    )
    .clip(shape)
    .background(color)
}

@Composable
fun SpinnCardColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  Column(modifier.spinnCard(), content = content)
}

/** The round blue play button used on cards. */
@Composable
fun SpinnPlayCircle(
  modifier: Modifier = Modifier,
  size: Dp = 44.dp,
  background: Color = MaterialTheme.colorScheme.primary,
  tint: Color = MaterialTheme.colorScheme.onPrimary,
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier.size(size).clip(CircleShape).background(background),
  ) {
    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = tint, modifier = Modifier.size(size * 0.62f))
  }
}
