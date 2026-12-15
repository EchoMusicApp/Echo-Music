@file:OptIn(ExperimentalLayoutApi::class)

package echo.music.iad1tya.ui.screens.settings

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import echo.music.iad1tya.constants.NothingVariant
import echo.music.iad1tya.ui.theme.NothingFonts
import echo.music.iad1tya.ui.theme.NothingProgressStyle
import echo.music.iad1tya.ui.theme.NothingVariantStyle
import echo.music.iad1tya.ui.theme.NothingVariantStyles

/**
 * "✦ NEW THEMES": the five added themes, kept apart from the original theme cards. Each card is
 * painted in its own palette so it works as a preview whatever theme is active.
 */
@Composable
fun NewThemesSection(
  selected: NothingVariant,
  onSelect: (NothingVariant) -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
    NothingVariantStyles.forEach { style ->
      NewThemeCard(
        style = style,
        isSelected = selected == style.variant,
        onClick = { onSelect(style.variant) },
      )
    }
  }
}

@Composable
private fun NewThemeCard(style: NothingVariantStyle, isSelected: Boolean, onClick: () -> Unit) {
  val t = style.tokens
  val cardShape = RoundedCornerShape(t.cardRadius)
  val previewShape = RoundedCornerShape(t.cardRadius)
  val softFont =
    style.variant == NothingVariant.WHITE || style.variant == NothingVariant.MINIMAL

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .clip(cardShape)
        .background(t.surface1)
        .border(
          width = if (isSelected) 2.dp else 1.dp,
          color = if (isSelected) style.accent else t.border,
          shape = cardShape,
        )
        .clickable(onClick = onClick)
        .padding(14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Live mini-player preview in this theme's own palette
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .clip(previewShape)
          .background(t.canvas)
          .border(1.dp, t.border, previewShape)
          .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = style.edition,
          fontFamily = NothingFonts.Mono,
          fontSize = 10.sp,
          letterSpacing = 1.sp,
          color = t.textMuted,
          maxLines = 1,
          modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          listOf(t.canvas, t.surface2, t.textPrimary, style.accent).forEach { swatch ->
            Box(
              modifier =
                Modifier.size(12.dp)
                  .clip(CircleShape)
                  .background(swatch)
                  .border(1.dp, style.borderStrong, CircleShape),
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Box(
          modifier = Modifier.size(44.dp).clip(CircleShape).background(style.controlBg),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = style.controlText,
            modifier = Modifier.size(24.dp),
          )
        }
        Box(modifier = Modifier.weight(1f)) { PreviewProgress(style) }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = "✦ ${style.displayName}",
        fontFamily = if (softFont) NothingFonts.Sans else NothingFonts.DotMatrix,
        fontWeight = if (softFont) FontWeight.SemiBold else FontWeight.Normal,
        fontSize = 18.sp,
        color = t.textPrimary,
        modifier = Modifier.weight(1f),
      )
      if (isSelected) {
        Spacer(Modifier.width(8.dp))
        Text(
          text = "✓ ACTIVE",
          fontFamily = NothingFonts.Mono,
          fontWeight = FontWeight.Bold,
          fontSize = 10.sp,
          letterSpacing = 0.8.sp,
          color = style.onAccent,
          modifier =
            Modifier.clip(CircleShape)
              .background(style.accent)
              .padding(horizontal = 10.dp, vertical = 5.dp),
        )
      }
    }

    Text(
      text = style.description,
      fontFamily = NothingFonts.Sans,
      fontSize = 13.sp,
      lineHeight = 19.sp,
      color = t.textSecondary,
    )

    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      style.traits.forEach { trait ->
        Text(
          text = trait,
          fontFamily = NothingFonts.Mono,
          fontSize = 10.sp,
          letterSpacing = 0.6.sp,
          color = t.textSecondary,
          modifier =
            Modifier.clip(RoundedCornerShape(8.dp))
              .border(1.dp, t.border, RoundedCornerShape(8.dp))
              .padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }
  }
}

/** Static progress mock-up (60% elapsed) in the variant's own progress language. */
@Composable
private fun PreviewProgress(style: NothingVariantStyle) {
  val t = style.tokens
  val total = 10
  val elapsed = 6
  when (style.progressStyle) {
    NothingProgressStyle.DOTS ->
      Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        repeat(total) { i ->
          Box(
            modifier =
              Modifier.size(6.dp)
                .clip(CircleShape)
                .background(if (i < elapsed) style.accent else t.border),
          )
        }
      }
    NothingProgressStyle.SEGMENTED ->
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        repeat(total) { i ->
          Box(
            modifier =
              Modifier.weight(1f)
                .height(5.dp)
                .clip(CircleShape)
                .background(if (i < elapsed) style.accent else t.border),
          )
        }
      }
    NothingProgressStyle.GLOW_WIRE ->
      Box(
        modifier =
          Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(t.border),
      ) {
        Box(
          modifier =
            Modifier.fillMaxWidth(0.6f)
              .fillMaxHeight()
              .clip(CircleShape)
              .background(style.accent),
        )
      }
    NothingProgressStyle.HAIRLINE ->
      Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(t.border)) {
        Box(
          modifier =
            Modifier.fillMaxWidth(0.6f).fillMaxHeight().background(t.textPrimary),
        )
      }
    NothingProgressStyle.DEFAULT ->
      Box(
        modifier =
          Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(t.border),
      )
  }
}
