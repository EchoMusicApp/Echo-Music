package echo.music.iad1tya.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import echo.music.iad1tya.ui.theme.BlockyDarkTokens
import echo.music.iad1tya.ui.theme.BlockyLightTokens
import echo.music.iad1tya.ui.theme.BlockyMotion
import echo.music.iad1tya.ui.theme.BlockyTokens
import echo.music.iad1tya.ui.theme.blocky
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay

// Pixel helpers ----------------------------------------------------------------------------------

/** [dp] rounded to whole device pixels (at least one), so pixel art stays crisp. */
private fun DrawScope.wholePx(dp: Dp): Float = max(1, dp.roundToPx()).toFloat()

private fun DrawScope.drawBlock(
  outline: Color,
  fill: Color,
  topLeftEdge: Color,
  bottomRightEdge: Color,
  outlinePx: Float,
  edgePx: Float,
  topLeft: Offset,
  blockSize: Size,
) {
  val x = topLeft.x
  val y = topLeft.y
  val w = blockSize.width
  val h = blockSize.height
  val o = outlinePx
  val b = edgePx
  if (w <= 2 * (o + b) || h <= 2 * (o + b)) {
    drawRect(fill, topLeft, blockSize)
    return
  }
  // The outline leaves the four corner pixels open, like a pixel-art window.
  drawRect(outline, Offset(x + o, y), Size(w - 2 * o, o))
  drawRect(outline, Offset(x + o, y + h - o), Size(w - 2 * o, o))
  drawRect(outline, Offset(x, y + o), Size(o, h - 2 * o))
  drawRect(outline, Offset(x + w - o, y + o), Size(o, h - 2 * o))
  drawRect(fill, Offset(x + o, y + o), Size(w - 2 * o, h - 2 * o))
  drawRect(topLeftEdge, Offset(x + o, y + o), Size(w - 2 * o - b, b))
  drawRect(topLeftEdge, Offset(x + o, y + o), Size(b, h - 2 * o - b))
  drawRect(bottomRightEdge, Offset(x + o + b, y + h - o - b), Size(w - 2 * o - b, b))
  drawRect(bottomRightEdge, Offset(x + w - o - b, y + o + b), Size(b, h - 2 * o - b))
}

private fun DrawScope.drawRing(
  color: Color,
  x: Float,
  y: Float,
  w: Float,
  h: Float,
  thickness: Float,
  openCorners: Boolean,
) {
  if (w <= 2 * thickness || h <= 2 * thickness) return
  val inset = if (openCorners) thickness else 0f
  drawRect(color, Offset(x + inset, y), Size(w - 2 * inset, thickness))
  drawRect(color, Offset(x + inset, y + h - thickness), Size(w - 2 * inset, thickness))
  drawRect(color, Offset(x, y + thickness), Size(thickness, h - 2 * thickness))
  drawRect(color, Offset(x + w - thickness, y + thickness), Size(thickness, h - 2 * thickness))
}

// Blocks -----------------------------------------------------------------------------------------

/**
 * Draws a raised block: an outline with open corners, a fill, and a bevel that is light on the top
 * and left and dark on the bottom and right. [pressed] turns it into a block pushed into the page.
 */
fun DrawScope.drawBlockyBevel(
  tokens: BlockyTokens,
  pressed: Boolean = false,
  fill: Color = if (pressed) tokens.panelPressed else tokens.panel,
  bevel: Dp = 2.dp,
  topLeft: Offset = Offset.Zero,
  blockSize: Size = size,
) {
  drawBlock(
    outline = tokens.outline,
    fill = fill,
    topLeftEdge = if (pressed) tokens.bevelDark else tokens.bevelLight,
    bottomRightEdge = if (pressed) fill else tokens.bevelDark,
    outlinePx = wholePx(1.dp),
    edgePx = wholePx(bevel),
    topLeft = topLeft,
    blockSize = blockSize,
  )
}

/** Draws a sunken slot, the well that items and progress sit in. */
fun DrawScope.drawBlockySlot(
  tokens: BlockyTokens,
  fill: Color = tokens.slot,
  topLeft: Offset = Offset.Zero,
  slotSize: Size = size,
) {
  drawBlock(
    outline = tokens.outline,
    fill = fill,
    topLeftEdge = Color.Black.copy(alpha = 0.3f),
    bottomRightEdge = tokens.bevelLight.copy(alpha = 0.55f),
    outlinePx = wholePx(1.dp),
    edgePx = wholePx(1.dp),
    topLeft = topLeft,
    blockSize = slotSize,
  )
}

/** Draws the thick light frame that marks the selected block, like a hotbar selector. */
fun DrawScope.drawBlockySelection(
  tokens: BlockyTokens,
  thickness: Dp = 2.dp,
  topLeft: Offset = Offset.Zero,
  frameSize: Size = size,
) {
  val o = wholePx(1.dp)
  val t = wholePx(thickness)
  val x = topLeft.x
  val y = topLeft.y
  val w = frameSize.width
  val h = frameSize.height
  drawRing(tokens.outline, x, y, w, h, o, openCorners = true)
  drawRing(tokens.selection, x + o, y + o, w - 2 * o, h - 2 * o, t, openCorners = false)
  drawRing(
    tokens.outline,
    x + o + t,
    y + o + t,
    w - 2 * (o + t),
    h - 2 * (o + t),
    o,
    openCorners = false,
  )
}

/** Paints a beveled block behind the content. */
fun Modifier.blockyBevel(
  tokens: BlockyTokens,
  pressed: Boolean = false,
  fill: Color = if (pressed) tokens.panelPressed else tokens.panel,
  bevel: Dp = 2.dp,
): Modifier = drawBehind { drawBlockyBevel(tokens, pressed, fill, bevel) }

// Block-break particles --------------------------------------------------------------------------

private class BlockShard(
  val startX: Float,
  val startY: Float,
  val velocityX: Float,
  val velocityY: Float,
  val size: Float,
  val colorIndex: Int,
)

private const val SHARD_GRAVITY = 9f

/**
 * Block-break debris: square shards pop out, fall under gravity and shrink away. Motion advances in
 * whole game ticks, so it reads like sprite animation rather than a smooth tween. Each change of
 * [trigger] (other than 0) plays one burst. The shards draw outside this composable's bounds, so it
 * can sit on top of an icon without changing the layout. Distances are measured in [spread].
 */
@Composable
fun BlockyBreakParticles(
  trigger: Int,
  colors: List<Color>,
  modifier: Modifier = Modifier,
  spread: Dp = 24.dp,
  count: Int = 12,
  durationMillis: Int = 600,
) {
  val progress = remember { Animatable(1f) }
  LaunchedEffect(trigger) {
    if (trigger == 0) return@LaunchedEffect
    progress.snapTo(0f)
    progress.animateTo(1f, tween(durationMillis, easing = LinearEasing))
  }
  val shards =
    remember(trigger, count) {
      val random = Random(trigger * 31 + count)
      List(count) { index ->
        val angle = index.toFloat() / count * 2f * PI.toFloat() + random.nextFloat() * 0.45f
        val speed = 0.9f + random.nextFloat() * 1.1f
        BlockShard(
          startX = (random.nextFloat() - 0.5f) * 0.5f,
          startY = (random.nextFloat() - 0.5f) * 0.5f,
          velocityX = cos(angle) * speed,
          velocityY = sin(angle) * speed - (1.6f + random.nextFloat() * 1.2f),
          size = 0.12f + random.nextFloat() * 0.1f,
          colorIndex = random.nextInt(1000),
        )
      }
    }

  Canvas(modifier) {
    val p = progress.value
    if (trigger == 0 || p >= 1f || colors.isEmpty()) return@Canvas
    val ticks = max(1, (durationMillis / BlockyMotion.TICK_MS).toInt())
    val stepped = floor(p * ticks) / ticks
    val seconds = stepped * durationMillis / 1000f
    val unit = spread.toPx()
    val shade = Color.Black.copy(alpha = 0.3f)
    val shrink = if (stepped > 0.5f) 1f - (stepped - 0.5f) * 2f else 1f
    for (shard in shards) {
      val side = floor(shard.size * unit * shrink)
      if (side < 1f) continue
      val x = center.x + (shard.startX + shard.velocityX * seconds) * unit
      val y =
        center.y +
          (shard.startY + shard.velocityY * seconds + 0.5f * SHARD_GRAVITY * seconds * seconds) *
            unit
      val left = floor(x - side / 2f)
      val top = floor(y - side / 2f)
      drawRect(colors[shard.colorIndex % colors.size], Offset(left, top), Size(side, side))
      val half = floor(side / 2f)
      if (half >= 1f) {
        drawRect(shade, Offset(left + side - half, top + side - half), Size(half, half))
      }
    }
  }
}

// Pixel heart ------------------------------------------------------------------------------------

private val PixelHeart =
  arrayOf(
    ".XX...XX.",
    "XXXX.XXXX",
    "XXXXXXXXX",
    "XXXXXXXXX",
    ".XXXXXXX.",
    "..XXXXX..",
    "...XXX...",
    "....X....",
  )
private const val PIXEL_HEART_COLUMNS = 9

private fun heartCell(row: Int, col: Int): Boolean =
  row in PixelHeart.indices && col in 0 until PIXEL_HEART_COLUMNS && PixelHeart[row][col] == 'X'

private fun heartEdge(row: Int, col: Int): Boolean =
  !heartCell(row - 1, col) ||
    !heartCell(row + 1, col) ||
    !heartCell(row, col - 1) ||
    !heartCell(row, col + 1)

private fun heartShine(row: Int, col: Int): Boolean =
  (row == 1 && (col == 1 || col == 2)) || (row == 2 && col == 1)

/**
 * Draws a 9x8 pixel heart centred in the draw area. A null [fill] leaves the inside empty, which is
 * the unliked outline.
 */
fun DrawScope.drawPixelHeart(edge: Color, fill: Color?, shine: Color? = null) {
  val rows = PixelHeart.size
  val cell = max(1f, floor(min(size.width / PIXEL_HEART_COLUMNS, size.height / rows)))
  val left = floor((size.width - cell * PIXEL_HEART_COLUMNS) / 2f)
  val top = floor((size.height - cell * rows) / 2f)
  for (row in 0 until rows) {
    for (col in 0 until PIXEL_HEART_COLUMNS) {
      if (!heartCell(row, col)) continue
      val color =
        when {
          heartEdge(row, col) -> edge
          shine != null && heartShine(row, col) -> shine
          else -> fill
        } ?: continue
      drawRect(color, Offset(left + col * cell, top + row * cell), Size(cell, cell))
    }
  }
}

private val HeartRed = Color(0xFFE8302F)
private val HeartEdge = Color(0xFF3D0707)
private val HeartShine = Color(0xFFFFC2C2)
private val HeartDebris = listOf(HeartRed, Color(0xFFFF7B7B), Color(0xFF8E1414))

/**
 * The Blocky like button. Liking pops the heart in stepped frames and breaks off red shards;
 * unliking blinks it white and shakes it, like losing a heart of health, before it empties.
 */
@Composable
fun BlockyHeartIcon(
  isLiked: Boolean,
  modifier: Modifier = Modifier,
  iconSize: Dp = 24.dp,
  emptyColor: Color = LocalContentColor.current,
) {
  var shownLiked by remember { mutableStateOf(isLiked) }
  var popScale by remember { mutableFloatStateOf(1f) }
  var flashing by remember { mutableStateOf(false) }
  var shake by remember { mutableIntStateOf(0) }
  var burst by remember { mutableIntStateOf(0) }

  LaunchedEffect(isLiked) {
    if (isLiked == shownLiked) return@LaunchedEffect
    try {
      if (isLiked) {
        shownLiked = true
        burst++
        for (scale in floatArrayOf(1.3f, 1.2f, 1.1f)) {
          popScale = scale
          delay(BlockyMotion.TICK_MS)
        }
      } else {
        repeat(2) { blink ->
          flashing = true
          shake = if (blink == 0) 1 else -1
          delay(BlockyMotion.TICK_MS + 20)
          flashing = false
          shake = 0
          delay(BlockyMotion.TICK_MS + 20)
        }
      }
    } finally {
      popScale = 1f
      flashing = false
      shake = 0
      shownLiked = isLiked
    }
  }

  Box(modifier = modifier, contentAlignment = Alignment.Center) {
    Canvas(
      Modifier.size(iconSize).graphicsLayer {
        scaleX = popScale
        scaleY = popScale
        translationX = shake * iconSize.toPx() / PIXEL_HEART_COLUMNS
      }
    ) {
      when {
        flashing -> drawPixelHeart(edge = Color.White, fill = HeartRed, shine = Color.White)
        shownLiked -> drawPixelHeart(edge = HeartEdge, fill = HeartRed, shine = HeartShine)
        else -> drawPixelHeart(edge = emptyColor, fill = null)
      }
    }
    BlockyBreakParticles(
      trigger = burst,
      colors = HeartDebris,
      spread = iconSize,
      modifier = Modifier.size(iconSize),
    )
  }
}

// Equalizer --------------------------------------------------------------------------------------

/** Now-playing indicator made of stacked blocks that jump to a new height every few ticks. */
@Composable
fun BlockyBlockEqualizer(
  isPlaying: Boolean,
  color: Color,
  modifier: Modifier = Modifier,
  columns: Int = 3,
  rows: Int = 4,
  cellSize: Dp = 4.dp,
  gap: Dp = 1.dp,
  peakColor: Color = MaterialTheme.blocky.gold,
) {
  var levels by remember(columns, rows) { mutableStateOf(IntArray(columns) { 1 + it % rows }) }

  LaunchedEffect(isPlaying, columns, rows) {
    if (!isPlaying) {
      levels = IntArray(columns) { 1 }
      return@LaunchedEffect
    }
    while (true) {
      levels = IntArray(columns) { 1 + Random.nextInt(rows) }
      delay(BlockyMotion.TICK_MS * 3)
    }
  }

  Canvas(
    modifier.size(
      width = cellSize * columns + gap * (columns - 1),
      height = cellSize * rows + gap * (rows - 1),
    )
  ) {
    val g = wholePx(gap)
    val cell =
      max(
        1f,
        floor(
          min((size.width - g * (columns - 1)) / columns, (size.height - g * (rows - 1)) / rows)
        ),
      )
    val shadeHeight = max(1f, floor(cell / 4f))
    val shade = Color.Black.copy(alpha = 0.25f)
    val empty = color.copy(alpha = 0.18f)
    val bottom = size.height
    for (col in 0 until columns) {
      val level = levels.getOrElse(col) { 0 }
      val x = col * (cell + g)
      for (fromBottom in 0 until rows) {
        val y = bottom - (fromBottom + 1) * cell - fromBottom * g
        val lit = fromBottom < level
        val cellColor =
          when {
            !lit -> empty
            isPlaying && fromBottom == rows - 1 -> peakColor
            else -> color
          }
        drawRect(cellColor, Offset(x, y), Size(cell, cell))
        if (lit) drawRect(shade, Offset(x, y + cell - shadeHeight), Size(cell, shadeHeight))
      }
    }
  }
}

// XP bar -----------------------------------------------------------------------------------------

/**
 * Draws an XP-style progress bar five art pixels tall: a dark frame split into [segments], with a
 * lit fill that has a highlight row on top and a shadow row underneath. The fill grows in whole
 * pixels, and [glint] lights the leading edge.
 */
fun DrawScope.drawBlockyXpBar(
  tokens: BlockyTokens,
  fraction: Float,
  pixel: Float,
  glint: Boolean,
  segments: Int = 18,
) {
  val barHeight = pixel * 5f
  val top = floor((size.height - barHeight) / 2f)
  val width = size.width
  if (width <= pixel * 4f) return
  val flip = layoutDirection == LayoutDirection.Rtl
  scale(scaleX = if (flip) -1f else 1f, scaleY = 1f, pivot = center) {
    drawRing(tokens.outline, 0f, top, width, barHeight, pixel, openCorners = true)
    val innerLeft = pixel
    val innerTop = top + pixel
    val innerWidth = width - pixel * 2f
    drawRect(tokens.slot, Offset(innerLeft, innerTop), Size(innerWidth, pixel * 3f))

    val filled = floor(fraction.coerceIn(0f, 1f) * innerWidth / pixel) * pixel
    if (filled > 0f) {
      drawRect(tokens.xpLight, Offset(innerLeft, innerTop), Size(filled, pixel))
      drawRect(tokens.xp, Offset(innerLeft, innerTop + pixel), Size(filled, pixel))
      drawRect(tokens.xpDark, Offset(innerLeft, innerTop + pixel * 2f), Size(filled, pixel))
    }

    val notch = max(1f, floor(pixel / 2f))
    val notchColor = tokens.outline.copy(alpha = 0.6f)
    for (i in 1 until segments) {
      val x = innerLeft + floor(innerWidth * i / segments)
      drawRect(notchColor, Offset(x, innerTop), Size(notch, pixel * 3f))
    }

    if (filled > pixel && filled < innerWidth) {
      drawRect(
        if (glint) Color.White else tokens.xpLight,
        Offset(innerLeft + filled - pixel, innerTop),
        Size(pixel, pixel * 3f),
      )
    }
  }
}

/** True and false in turn, flipping every [periodMillis]. Cheap enough to run while shown. */
@Composable
private fun rememberBlink(periodMillis: Long = 450L): Boolean {
  var on by remember { mutableStateOf(true) }
  LaunchedEffect(periodMillis) {
    while (true) {
      delay(periodMillis)
      on = !on
    }
  }
  return on
}

/** Slider track drawn as an XP bar. [barHeight] is five art pixels. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockyXpTrack(sliderState: SliderState, modifier: Modifier = Modifier, barHeight: Dp = 10.dp) {
  val tokens = MaterialTheme.blocky
  val range = sliderState.valueRange
  val span = range.endInclusive - range.start
  val fraction = if (span > 0f) ((sliderState.value - range.start) / span).coerceIn(0f, 1f) else 0f
  val glint = rememberBlink()
  Canvas(modifier.fillMaxWidth().height(barHeight.coerceAtLeast(10.dp))) {
    val pixel = max(1f, floor(barHeight.toPx() / 5f))
    drawBlockyXpBar(tokens, fraction, pixel, glint)
  }
}

/** The Blocky seek bar: an XP bar that grows a size while you hold or drag it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockyXpSeekbar(
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  onValueChange: (Float) -> Unit,
  onValueChangeFinished: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val dragged by interactionSource.collectIsDraggedAsState()
  val pressed by interactionSource.collectIsPressedAsState()
  Slider(
    value = value,
    onValueChange = onValueChange,
    modifier = modifier,
    enabled = enabled,
    onValueChangeFinished = onValueChangeFinished,
    interactionSource = interactionSource,
    thumb = { Spacer(Modifier.size(0.dp)) },
    track = { state ->
      BlockyXpTrack(sliderState = state, barHeight = if (dragged || pressed) 15.dp else 10.dp)
    },
    valueRange = valueRange,
  )
}

// Switch -----------------------------------------------------------------------------------------

/**
 * A lever-style switch: a block in a sunken slot that jumps across in whole ticks. The slot lights
 * green when the switch is on.
 */
@Composable
fun BlockySwitch(
  checked: Boolean,
  onCheckedChange: ((Boolean) -> Unit)?,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val tokens = MaterialTheme.blocky
  val interactionSource = remember { MutableInteractionSource() }
  val pressed by interactionSource.collectIsPressedAsState()
  val position by
    animateFloatAsState(
      targetValue = if (checked) 1f else 0f,
      animationSpec =
        tween(
          durationMillis = (BlockyMotion.TICK_MS * 3).toInt(),
          easing = BlockyMotion.stepped(3),
        ),
      label = "blockySwitch",
    )

  Box(
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .then(
          if (onCheckedChange != null) {
            Modifier.toggleable(
              value = checked,
              interactionSource = interactionSource,
              indication = null,
              enabled = enabled,
              role = Role.Switch,
              onValueChange = onCheckedChange,
            )
          } else {
            Modifier
          }
        ),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(
      Modifier.size(width = 52.dp, height = 28.dp).graphicsLayer {
        alpha = if (enabled) 1f else 0.45f
      }
    ) {
      drawBlockySlot(tokens, fill = if (checked) tokens.grassDark else tokens.slot)
      val inset = wholePx(3.dp)
      val side = size.height - inset * 2f
      val travel = size.width - inset * 2f - side
      val x = inset + floor(travel * position)
      drawBlockyBevel(
        tokens,
        pressed = pressed,
        topLeft = Offset(x, inset),
        blockSize = Size(side, side),
      )
      val lamp = wholePx(4.dp)
      drawRect(
        if (checked) tokens.xp else tokens.outline.copy(alpha = 0.5f),
        Offset(x + floor((side - lamp) / 2f), inset + floor((side - lamp) / 2f)),
        Size(lamp, lamp),
      )
    }
  }
}

// Theme card scene -------------------------------------------------------------------------------

private val NoteSprite = arrayOf("..XXXXX", "..XXXXX", "..X...X", "..X...X", "XXX.XXX", "XXX.XXX")

private val NoteColors =
  listOf(Color(0xFF8BE03A), Color(0xFFFF5FD2), Color(0xFF5CE1D6), Color(0xFFF5C542))

private fun pixelNoise(x: Int, y: Int): Int {
  var h = x * 374761393 + y * 668265263
  h = (h xor (h ushr 13)) * 1274126177
  return (h xor (h ushr 16)) and 0xFF
}

/**
 * A small animated pixel landscape for the Blocky theme cards: a day sky with drifting clouds, or a
 * night sky with twinkling stars, over a strip of grass and dirt, with a music note bobbing above.
 * It animates at four frames a second.
 */
@Composable
fun BlockyScenePreview(night: Boolean, modifier: Modifier = Modifier) {
  var tick by remember { mutableIntStateOf(0) }
  LaunchedEffect(Unit) {
    while (true) {
      delay(BlockyMotion.TICK_MS * 5)
      tick++
    }
  }
  val tokens = if (night) BlockyDarkTokens else BlockyLightTokens

  Canvas(modifier) {
    val u = max(1f, floor(size.height / 18f))
    val cols = ceil(size.width / u).toInt()
    val totalRows = ceil(size.height / u).toInt()
    val groundRows = 5
    val skyRows = (totalRows - groundRows).coerceAtLeast(3)
    val groundTop = skyRows * u

    val bands =
      if (night) listOf(Color(0xFF0B1026), Color(0xFF111A3C), Color(0xFF1A2552))
      else listOf(Color(0xFF6FA8FF), Color(0xFF86B8FF), Color(0xFFA6CCFF))
    val bandRows = ceil(skyRows / 3f).toInt()
    bands.forEachIndexed { index, band ->
      drawRect(band, Offset(0f, index * bandRows * u), Size(size.width, bandRows * u))
    }

    fun px(col: Int, row: Int, color: Color, w: Int = 1, h: Int = 1) {
      drawRect(color, Offset(col * u, row * u), Size(w * u, h * u))
    }

    val orbCol = cols - 7
    if (night) {
      for (i in 0 until 8) {
        val col = pixelNoise(i, 11) % cols.coerceAtLeast(1)
        val row = pixelNoise(i, 29) % (skyRows - 2).coerceAtLeast(1)
        if (col in (orbCol - 1)..(orbCol + 4) && row <= 5) continue
        val phase = (tick + i * 3) % 7
        if (phase == 0) continue
        val bright = phase == 3
        px(col, row, if (bright) Color.White else Color(0xFFBFC7FF))
        if (bright && row > 0) {
          val glow = Color.White.copy(alpha = 0.45f)
          px(col - 1, row, glow)
          px(col + 1, row, glow)
          px(col, row - 1, glow)
          px(col, row + 1, glow)
        }
      }
      px(orbCol, 2, Color(0xFFE9E9F2), 4, 4)
      px(orbCol + 1, 3, Color(0xFFBFC0CC))
      px(orbCol + 2, 4, Color(0xFFBFC0CC))
    } else {
      px(orbCol, 2, Color(0xFFFFE45C), 4, 4)
      px(orbCol + 1, 3, Color(0xFFFFF6B0), 2, 2)
      val loop = cols + 12
      for (cloud in 0 until 2) {
        val start = (tick / 2 + cloud * (loop / 2)) % loop - 9
        val row = 1 + cloud * 3
        val cloudColor = Color.White.copy(alpha = 0.95f)
        px(start + 2, row, cloudColor, 4, 1)
        px(start, row + 1, cloudColor, 8, 1)
      }
    }

    val bob = if (tick % 4 < 2) 0 else 1
    val noteRow = skyRows - NoteSprite.size - 1 - bob
    val noteCol = (cols / 2 - 6).coerceAtLeast(1)
    val noteColor = NoteColors[(tick / 4) % NoteColors.size]
    NoteSprite.forEachIndexed { r, line ->
      line.forEachIndexed { c, ch -> if (ch == 'X') px(noteCol + c, noteRow + r, noteColor) }
    }

    for (col in 0 until cols) {
      for (row in 0 until groundRows) {
        val n = pixelNoise(col, row)
        val color =
          when {
            row == 0 -> if (n < 70) tokens.grassDark else tokens.grass
            row == 1 && n < 110 -> tokens.grass
            row == 1 -> tokens.dirt
            n < 50 -> tokens.dirtDark
            n > 225 -> tokens.stone
            else -> tokens.dirt
          }
        drawRect(color, Offset(col * u, groundTop + row * u), Size(u, u))
      }
    }
  }
}
