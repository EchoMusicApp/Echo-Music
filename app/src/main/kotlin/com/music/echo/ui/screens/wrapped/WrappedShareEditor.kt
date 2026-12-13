package com.music.echo.ui.screens.wrapped

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import echo.music.iad1tya.R
import kotlin.math.absoluteValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class ShareAction {
  STORY,
  SAVE,
  MORE,
}

private val EditorBase = Color(0xFF09090C)

@Composable
internal fun WrappedShareEditor(
  data: WrappedData,
  theme: WrappedPosterTheme,
  initialSlideKind: WrappedSlideKind? = null,
  initialTradingCardIndex: Int = 0,
  initialReceiptCategory: ReceiptCategory = ReceiptCategory.SONGS,
  onThemeChange: (WrappedPosterTheme) -> Unit,
  onClose: () -> Unit,
) {
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val layouts =
    remember(initialSlideKind) {
      if (initialSlideKind != null && initialSlideKind != WrappedSlideKind.SUMMARY_POSTER) {
        listOf(
          WrappedCardLayout.SLIDE_HIGHLIGHT,
          WrappedCardLayout.LISTS,
          WrappedCardLayout.SPOTLIGHT,
          WrappedCardLayout.NUMBERS,
        )
      } else {
        listOf(
          WrappedCardLayout.LISTS,
          WrappedCardLayout.SPOTLIGHT,
          WrappedCardLayout.NUMBERS,
          WrappedCardLayout.SLIDE_HIGHLIGHT,
        )
      }
    }
  val pagerState = rememberPagerState(pageCount = { layouts.size })
  var style by remember { mutableStateOf(WrappedCardStyle.GLOW) }
  var busy by remember { mutableStateOf<ShareAction?>(null) }
  var savedBanner by remember { mutableStateOf(false) }
  val layers = remember { mutableStateMapOf<Int, GraphicsLayer>() }

  LaunchedEffect(savedBanner) {
    if (savedBanner) {
      delay(2400)
      savedBanner = false
    }
  }
  LaunchedEffect(pagerState.currentPage) {
    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
  }

  fun run(action: ShareAction) {
    if (busy != null) return
    val layer = layers[pagerState.currentPage] ?: return
    busy = action
    scope.launch {
      try {
        val bitmap = layer.exportBitmap()
        val name = "Echo_Wrapped_${data.yearLabel}_${System.currentTimeMillis()}"
        when (action) {
          ShareAction.STORY -> {
            val opened =
              WrappedShareHelper.shareToInstagramStory(
                context,
                bitmap,
                theme.composeBg,
                theme.composeBg2,
              )
            if (!opened) {
              Toast.makeText(
                  context,
                  "Instagram isn't installed, opening the share sheet",
                  Toast.LENGTH_SHORT,
                )
                .show()
              WrappedShareHelper.shareImage(context, bitmap, data)
            }
          }
          ShareAction.SAVE -> {
            if (WrappedShareHelper.saveToGallery(context, bitmap, name)) {
              haptics.performHapticFeedback(HapticFeedbackType.LongPress)
              savedBanner = true
            } else {
              WrappedShareHelper.shareImage(context, bitmap, data)
            }
          }
          ShareAction.MORE -> WrappedShareHelper.shareImage(context, bitmap, data)
        }
      } catch (e: Exception) {
        Toast.makeText(context, "Couldn't create the image", Toast.LENGTH_SHORT).show()
      } finally {
        busy = null
      }
    }
  }

  val palette =
    animatePalette(
      WrappedPalette(
        base = EditorBase,
        glowA = theme.composeBg,
        glowB = theme.composeAccent.copy(alpha = 0.5f),
        glowC = theme.composeBg2,
        ink = Color.White,
        accent = theme.composeAccent,
        muted = Color.White.copy(alpha = 0.6f),
      ),
    )

  Box(
    Modifier.fillMaxSize().clickable(
      interactionSource = remember { MutableInteractionSource() },
      indication = null,
    ) {},
  ) {
    AuroraBackground(palette, energy = 0.55f)
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
      Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(Modifier.weight(1f)) {
          Text("Share your Wrapped", style = displayStyle(24.sp, 800), color = Color.White)
          Text(
            "Pick a design, make it yours.",
            style = bodyStyle(15.sp, 500),
            color = Color.White.copy(alpha = 0.7f),
          )
        }
        RoundIconButton(R.drawable.close, "Close", onClose)
      }

      BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 14.dp)) {
        val cardHeight = maxHeight
        val cardWidth = minOf(cardHeight * 9f / 16f, maxWidth * 0.74f)
        val side = (maxWidth - cardWidth) / 2
        HorizontalPager(
          state = pagerState,
          contentPadding = PaddingValues(horizontal = side),
          pageSpacing = 14.dp,
          modifier = Modifier.fillMaxSize(),
        ) { page ->
          val layer = rememberGraphicsLayer()
          SideEffect { layers[page] = layer }
          Box(
            Modifier.fillMaxSize()
              .graphicsLayer {
                val offset = (pagerState.currentPage - page + pagerState.currentPageOffsetFraction)
                val distance = offset.absoluteValue.coerceIn(0f, 1f)
                val s = lerpF(1f, 0.84f, distance)
                scaleX = s
                scaleY = s
                alpha = lerpF(1f, 0.5f, distance)
                rotationY = offset.coerceIn(-1f, 1f) * 10f
                cameraDistance = 14f * density
              }
              .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
              ) {
                if (page != pagerState.currentPage)
                  scope.launch { pagerState.animateScrollToPage(page) }
              },
            contentAlignment = Alignment.Center,
          ) {
            ScaledCard(
              modifier = Modifier.fillMaxHeight().aspectRatio(9f / 16f),
              corner = 18.dp,
              layer = layer,
            ) { dims ->
              WrappedShareCard(
                data = data,
                layout = layouts[page],
                theme = theme,
                style = style,
                dims = dims,
                activeSlide = initialSlideKind,
                selectedTradingCardIndex = initialTradingCardIndex,
                selectedReceiptCategory = initialReceiptCategory,
              )
            }
          }
        }

        androidx.compose.animation.AnimatedVisibility(
          visible = savedBanner,
          enter = fadeIn() + slideInVertically { -it } + scaleIn(initialScale = 0.8f),
          exit = fadeOut() + slideOutVertically { -it },
          modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp),
        ) {
          Row(
            Modifier.clip(CircleShape)
              .background(Color.White)
              .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              painterResource(R.drawable.check),
              null,
              tint = Color(0xFF0B8F5A),
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              "Saved to Pictures / Echo Music",
              style = bodyStyle(13.sp, 700),
              color = Color(0xFF111111),
            )
          }
        }
      }

      Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedContent(
          targetState = pagerState.currentPage,
          transitionSpec = {
            (fadeIn(tween(220)) + slideInVertically { it / 2 }) togetherWith
              (fadeOut(tween(160)) + slideOutVertically { -it / 2 })
          },
          label = "layoutName",
        ) { page ->
          Text(layouts[page].displayName, style = displayStyle(18.sp, 800), color = Color.White)
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          layouts.indices.forEach { i ->
            val selected = i == pagerState.currentPage
            val w by
              animateDpAsState(
                if (selected) 22.dp else 6.dp,
                spring(stiffness = Spring.StiffnessMediumLow),
                label = "dot",
              )
            Box(
              Modifier.height(6.dp)
                .width(w)
                .clip(CircleShape)
                .background(if (selected) Color.White else Color.White.copy(alpha = 0.3f)),
            )
          }
        }
      }

      Spacer(Modifier.height(14.dp))

      Text(
        "COLOUR",
        style = labelStyle(10.sp),
        color = Color.White.copy(alpha = 0.55f),
        modifier = Modifier.padding(start = 20.dp),
      )
      Spacer(Modifier.height(8.dp))
      LazyRow(
        contentPadding = PaddingValues(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        items(WrappedPosterTheme.entries) { option ->
          ThemeSwatch(option, option == theme) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onThemeChange(option)
          }
        }
      }

      Spacer(Modifier.height(14.dp))

      Row(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          "STYLE",
          style = labelStyle(10.sp),
          color = Color.White.copy(alpha = 0.55f),
          modifier = Modifier.weight(1f),
        )
        SegmentedToggle(
          options = WrappedCardStyle.entries.map { it.displayName },
          selected = style.ordinal,
          onSelect = { style = WrappedCardStyle.entries[it] },
        )
      }

      Spacer(Modifier.height(16.dp))

      Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        ActionButton(
          text = "Instagram",
          icon = R.drawable.ic_instagram_new,
          container = Color.White,
          content = Color(0xFF111111),
          loading = busy == ShareAction.STORY,
          modifier = Modifier.weight(1f),
          onClick = { run(ShareAction.STORY) },
        )
        ActionButton(
          text = "Save",
          icon = R.drawable.download,
          container = Color.White.copy(alpha = 0.12f),
          content = Color.White,
          border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
          loading = busy == ShareAction.SAVE,
          modifier = Modifier.weight(1f),
          onClick = { run(ShareAction.SAVE) },
        )
        Box(
          Modifier.size(52.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
            .clickable { run(ShareAction.MORE) },
          contentAlignment = Alignment.Center,
        ) {
          if (busy == ShareAction.MORE) {
            CircularProgressIndicator(
              color = Color.White,
              strokeWidth = 2.dp,
              modifier = Modifier.size(18.dp),
            )
          } else {
            Icon(
              painterResource(R.drawable.share),
              "More sharing options",
              tint = Color.White,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ThemeSwatch(theme: WrappedPosterTheme, selected: Boolean, onClick: () -> Unit) {
  val scale by
    animateFloatAsState(if (selected) 1.12f else 1f, spring(dampingRatio = 0.5f), label = "swatch")
  val ring by
    animateColorAsState(
      if (selected) Color.White else Color.White.copy(alpha = 0.18f),
      label = "ring",
    )
  Box(
    Modifier.padding(vertical = 4.dp)
      .size(44.dp)
      .scale(scale)
      .clip(CircleShape)
      .border(if (selected) 2.5.dp else 1.dp, ring, CircleShape)
      .clickable(onClick = onClick)
      .padding(4.dp)
      .clip(CircleShape),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(Modifier.fillMaxSize()) {
      drawRect(theme.composeBg)
      drawCircle(
        theme.composeBg2,
        radius = size.minDimension * 0.42f,
        center = Offset(size.width * 0.15f, size.height * 0.1f),
      )
      drawCircle(
        theme.composeAccent,
        radius = size.minDimension * 0.2f,
        center = Offset(size.width * 0.72f, size.height * 0.72f),
      )
    }
    AnimatedVisibility(selected, enter = scaleIn() + fadeIn(), exit = fadeOut()) {
      Icon(
        painterResource(R.drawable.check),
        contentDescription = theme.displayName,
        tint = theme.composeHeadline,
        modifier = Modifier.size(16.dp),
      )
    }
  }
}

@Composable
private fun SegmentedToggle(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
  Row(
    Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).padding(3.dp),
  ) {
    options.forEachIndexed { i, label ->
      val active = i == selected
      val bg by animateColorAsState(if (active) Color.White else Color.Transparent, label = "segBg")
      val fg by
        animateColorAsState(
          if (active) Color(0xFF111111) else Color.White.copy(alpha = 0.75f),
          label = "segFg",
        )
      Box(
        Modifier.clip(CircleShape)
          .background(bg)
          .clickable { onSelect(i) }
          .padding(horizontal = 16.dp, vertical = 7.dp),
      ) {
        Text(label, style = bodyStyle(13.sp, 700), color = fg)
      }
    }
  }
}

@Composable
private fun ActionButton(
  text: String,
  icon: Int,
  container: Color,
  content: Color,
  loading: Boolean,
  modifier: Modifier,
  border: BorderStroke? = null,
  onClick: () -> Unit,
) {
  Row(
    modifier
      .height(52.dp)
      .clip(CircleShape)
      .background(container)
      .then(if (border != null) Modifier.border(border, CircleShape) else Modifier)
      .clickable(onClick = onClick)
      .padding(horizontal = 14.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (loading) {
      CircularProgressIndicator(
        color = content,
        strokeWidth = 2.dp,
        modifier = Modifier.size(18.dp),
      )
    } else {
      Icon(painterResource(icon), null, tint = content, modifier = Modifier.size(18.dp))
    }
    Spacer(Modifier.width(8.dp))
    Text(text, style = bodyStyle(15.sp, 800), color = content, maxLines = 1, softWrap = false)
  }
}

@Composable
internal fun RoundIconButton(
  icon: Int,
  description: String,
  onClick: () -> Unit,
  tint: Color = Color.White,
) {
  Box(
    Modifier.size(40.dp)
      .clip(CircleShape)
      .background(tint.copy(alpha = 0.14f))
      .clickable(onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Icon(painterResource(icon), description, tint = tint, modifier = Modifier.size(18.dp))
  }
}
