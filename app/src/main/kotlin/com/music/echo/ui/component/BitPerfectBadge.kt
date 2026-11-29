package com.music.echo.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import echo.music.iad1tya.R

@Composable
fun BitPerfectBadge(
  sampleRate: Int = 96000,
  bitDepth: Int = 24,
  uacVersion: Int = 2,
  modifier: Modifier = Modifier,
) {
  val rateText =
    when {
      sampleRate >= 1000 -> {
        if (sampleRate % 1000 == 0) {
          "${sampleRate / 1000} kHz"
        } else {
          String.format(java.util.Locale.US, "%.1f kHz", sampleRate / 1000.0)
        }
      }
      else -> "$sampleRate Hz"
    }
  // Compact badge (issue #874): a USB symbol + short "bit-depth/rate" text keeps the
  // player timer row from being squeezed. Full details stay in the description.
  val badgeText = "$bitDepth-bit/$rateText"

  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(3.dp),
    modifier =
      modifier
        .clip(RoundedCornerShape(6.dp))
        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
        .padding(horizontal = 5.dp, vertical = 3.dp),
  ) {
    Icon(
      imageVector = Icons.Filled.Usb,
      contentDescription = stringResource(R.string.bit_perfect_desc, bitDepth, rateText, uacVersion),
      tint = MaterialTheme.colorScheme.primary,
      modifier = Modifier.size(12.dp),
    )
    Text(
      text = badgeText,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
      color = MaterialTheme.colorScheme.primary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
