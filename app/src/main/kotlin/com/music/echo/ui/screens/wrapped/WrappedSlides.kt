package com.music.echo.ui.screens.wrapped

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import echo.music.iad1tya.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

@Composable
private fun Kicker(text: String, palette: WrappedPalette, clock: SlideClock, start: Int = 0) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.rise(clock, start, distance = 12.dp),
  ) {
    Box(
      Modifier.height(2.dp)
        .width(22.dp)
        .graphicsLayer {
          scaleX = easeOutCubic(clock.beat(start + 100, 700))
          transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
        }
        .background(palette.accent),
    )
    Spacer(Modifier.width(10.dp))
    Text(text, style = labelStyle(11.sp), color = palette.accent)
  }
}

@Composable
private fun Headline(
  lines: List<Pair<String, Boolean>>,
  palette: WrappedPalette,
  clock: SlideClock,
  start: Int = 150,
  size: TextUnit = 44.sp,
) {
  Column {
    lines.forEachIndexed { i, (text, italic) ->
      Text(
        text,
        style = if (italic) accentStyle(size) else displayStyle(size, 800),
        color = if (italic) palette.accent else palette.ink,
        modifier = Modifier.rise(clock, start + i * 130, distance = 34.dp),
      )
    }
  }
}

@Composable
private fun Body(
  text: String,
  palette: WrappedPalette,
  clock: SlideClock,
  start: Int,
  size: TextUnit = 17.sp,
) {
  Text(
    text,
    style = bodyStyle(size, 500),
    color = palette.muted,
    modifier = Modifier.rise(clock, start),
  )
}

@Composable
private fun BigNumber(
  value: Long,
  clock: SlideClock,
  start: Int,
  color: Color,
  maxSize: TextUnit = 128.sp,
  modifier: Modifier = Modifier,
) {
  BoxWithConstraints(modifier.fillMaxWidth()) {
    val digits = formatThousands(value).length.coerceAtLeast(1)
    val fit = (maxWidth.value / (digits * 0.58f)).sp
    val size = if (fit.value < maxSize.value) fit else maxSize
    CountUpText(value, clock, start, displayStyle(size, 900, -0.045f), color)
  }
}

@Composable
private fun SlideColumn(content: @Composable () -> Unit) {
  Column(
    Modifier.fillMaxSize().padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 28.dp),
    verticalArrangement = Arrangement.SpaceEvenly,
  ) {
    content()
  }
}

@Composable
private fun floatPhase(periodMs: Int = 4200): Float {
  val t = rememberInfiniteTransition(label = "float")
  val v by
    t.animateFloat(
      0f,
      (2 * PI).toFloat(),
      infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart),
      label = "floatPhase",
    )
  return v
}

@Composable
internal fun IntroSlide(data: WrappedData, palette: WrappedPalette, onStart: () -> Unit) {
  val clock = rememberSlideClock()
  val phase = floatPhase()
  Box(Modifier.fillMaxSize()) {
    Text(
      data.yearLabel,
      style = displayStyle(170.sp, 900, -0.06f),
      color = palette.ink.copy(alpha = 0.06f),
      maxLines = 1,
      softWrap = false,
      modifier =
        Modifier.align(Alignment.CenterEnd).offset(x = 40.dp, y = (-30).dp).graphicsLayer {
          val t = easeOutCubic(clock.beat(0, 1800))
          alpha = t
          translationX = (1f - t) * 120.dp.toPx()
        },
    )
    SlideColumn {
      Column {
        Kicker("ECHO WRAPPED  ·  ${data.yearLabel.uppercase()}", palette, clock)
        Spacer(Modifier.height(14.dp))
        Headline(
          listOf("The music that" to false, "defined" to true, "your year." to false),
          palette,
          clock,
          size = 42.sp,
        )
      }

      val covers = data.top5Songs.take(3).ifEmpty { listOfNotNull(data.topSong) }
      Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
        val order = if (covers.size == 3) listOf(1, 2, 0) else covers.indices.toList()
        order.forEach { i ->
          val song = covers[i]
          val (x, rot) =
            when {
              covers.size == 1 -> 0.dp to -3f
              i == 0 -> 0.dp to -3f
              i == 1 -> (-86).dp to -14f
              else -> 86.dp to 12f
            }
          val delay = 520 + (if (i == 0) 2 else i - 1) * 150
          Box(
            Modifier.offset(x = x)
              .graphicsLayer {
                translationY = sin(phase + i * 1.7f) * 6.dp.toPx()
              }
              .pop(clock, delay, from = 0.3f, rotateFrom = rot * 3f, rotateTo = rot),
          ) {
            CardImage(
              song.thumbnailUrl,
              RoundedCornerShape(14.dp),
              R.drawable.music_note,
              palette.ink,
              palette.glowA,
              Modifier.size(if (i == 0) 176.dp else 140.dp)
                .shadow(24.dp, RoundedCornerShape(14.dp)),
            )
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.rise(clock, 1050),
        ) {
          StatPill(data.totalMinutes, "min", palette, clock, 1100)
          StatPill(data.uniqueSongsCount.toLong(), "songs", palette, clock, 1200)
          StatPill(data.uniqueArtistsCount.toLong(), "artists", palette, clock, 1300)
        }
        val pulse = 1f + 0.025f * sin(phase * 2)
        Row(
          Modifier.fillMaxWidth()
            .height(56.dp)
            .rise(clock, 1350)
            .graphicsLayer {
              scaleX = pulse
              scaleY = pulse
            }
            .clip(CircleShape)
            .background(palette.accent)
            .clickable(onClick = onStart),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Start your replay", style = bodyStyle(16.sp, 800), color = palette.base)
          Spacer(Modifier.width(10.dp))
          Icon(
            painterResource(R.drawable.arrow_forward),
            null,
            tint = palette.base,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun StatPill(
  value: Long,
  unit: String,
  palette: WrappedPalette,
  clock: SlideClock,
  start: Int,
) {
  Row(
    Modifier.clip(CircleShape)
      .background(palette.ink.copy(alpha = 0.1f))
      .border(1.dp, palette.ink.copy(alpha = 0.14f), CircleShape)
      .padding(horizontal = 12.dp, vertical = 7.dp),
    verticalAlignment = Alignment.Bottom,
  ) {
    CountUpText(value, clock, start, displayStyle(15.sp, 800, -0.01f), palette.ink, duration = 1200)
    Spacer(Modifier.width(4.dp))
    Text(unit, style = bodyStyle(12.sp, 600), color = palette.muted)
  }
}

@Composable
internal fun MinutesSlide(data: WrappedData, palette: WrappedPalette) {
  val clock = rememberSlideClock()
  val hours = data.totalMinutes / 60.0
  SlideColumn {
    Column {
      Kicker("TOTAL LISTENING TIME", palette, clock)
      Spacer(Modifier.height(18.dp))
      BigNumber(
        data.totalMinutes,
        clock,
        250,
        palette.ink,
        modifier = Modifier.rise(clock, 200, distance = 40.dp),
      )
      Text(
        "minutes",
        style = accentStyle(40.sp),
        color = palette.accent,
        modifier = Modifier.offset(y = (-10).dp).rise(clock, 650),
      )
    }

    Waveform(palette, clock, Modifier.fillMaxWidth().height(96.dp))

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
      Body(
        "That's ${String.format(java.util.Locale.US, "%.1f", hours)} hours of soundtrack for your everyday life.",
        palette,
        clock,
        1000,
        size = 19.sp,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(Modifier.weight(1f).slideIn(clock, 1250, distance = (-40).dp), palette) {
          CountUpText(
            data.totalMinutes / 60,
            clock,
            1300,
            displayStyle(30.sp, 800),
            palette.ink,
            duration = 1000,
          )
          Text("hours on air", style = bodyStyle(13.sp, 600), color = palette.muted)
        }
        Tile(Modifier.weight(1f).slideIn(clock, 1400, distance = 40.dp), palette) {
          Text(
            if (data.totalMinutes > 3000) "Top 5%" else "Explorer",
            style = displayStyle(30.sp, 800),
            color = palette.ink,
            maxLines = 1,
          )
          Text("listener tier", style = bodyStyle(13.sp, 600), color = palette.muted)
        }
      }
    }
  }
}

@Composable
private fun Tile(modifier: Modifier, palette: WrappedPalette, content: @Composable () -> Unit) {
  Column(
    modifier
      .clip(RoundedCornerShape(20.dp))
      .background(palette.ink.copy(alpha = 0.08f))
      .border(1.dp, palette.ink.copy(alpha = 0.1f), RoundedCornerShape(20.dp))
      .padding(16.dp),
  ) {
    content()
  }
}

@Composable
private fun Waveform(palette: WrappedPalette, clock: SlideClock, modifier: Modifier) {
  val phase = floatPhase(2600)
  val seeds = remember { List(36) { Random(it * 31 + 7).nextFloat() } }
  Canvas(modifier) {
    val gap = size.width / seeds.size
    val barW = gap * 0.52f
    seeds.forEachIndexed { i, seed ->
      val grow = easeOutCubic(clock.beat(700 + i * 22, 500))
      val wave = 0.55f + 0.45f * sin(phase * 2 + i * 0.45f + seed * 3f)
      val h = size.height * (0.18f + 0.82f * seed * wave) * grow
      val x = i * gap + (gap - barW) / 2
      drawRoundRect(
        brush = Brush.verticalGradient(listOf(palette.accent, palette.glowB.copy(alpha = 0.6f))),
        topLeft = Offset(x, (size.height - h) / 2),
        size = Size(barW, h),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2),
      )
    }
  }
}

@Composable
internal fun ExplorationSlide(data: WrappedData, palette: WrappedPalette) {
  val clock = rememberSlideClock()
  SlideColumn {
    Column {
      Kicker("HORIZONS EXPLORED", palette, clock)
      Spacer(Modifier.height(14.dp))
      Headline(listOf("You couldn't be" to false, "fenced in." to true), palette, clock)
    }

    Constellation(data.uniqueArtistsCount, palette, clock, Modifier.fillMaxWidth().height(170.dp))

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      StatRow(
        data.uniqueSongsCount.toLong(),
        "different songs played",
        palette,
        clock,
        900,
        fromLeft = true,
      )
      StatRow(
        data.uniqueArtistsCount.toLong(),
        "artists in your rotation",
        palette,
        clock,
        1100,
        fromLeft = false,
      )
      Spacer(Modifier.height(4.dp))
      Body(
        "From familiar favourites to fresh discoveries, your library had no borders.",
        palette,
        clock,
        1400,
      )
    }
  }
}

@Composable
private fun StatRow(
  value: Long,
  label: String,
  palette: WrappedPalette,
  clock: SlideClock,
  start: Int,
  fromLeft: Boolean,
) {
  Row(
    Modifier.fillMaxWidth()
      .slideIn(clock, start, distance = if (fromLeft) (-60).dp else 60.dp)
      .clip(RoundedCornerShape(22.dp))
      .background(palette.ink.copy(alpha = 0.08f))
      .padding(horizontal = 18.dp, vertical = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    CountUpText(
      value,
      clock,
      start + 100,
      displayStyle(46.sp, 900, -0.04f),
      palette.ink,
      duration = 1300,
    )
    Spacer(Modifier.width(14.dp))
    Text(
      label,
      style = bodyStyle(14.sp, 700),
      color = palette.accent,
      modifier = Modifier.weight(1f),
    )
  }
}

@Composable
private fun Constellation(
  count: Int,
  palette: WrappedPalette,
  clock: SlideClock,
  modifier: Modifier,
) {
  val phase = floatPhase(3000)
  val n = (count * 4).coerceIn(28, 90)
  val points =
    remember(n) {
      Random(2026).let { r -> List(n) { Offset(r.nextFloat(), r.nextFloat()) to r.nextFloat() } }
    }
  Canvas(modifier) {
    val pts = points.map { (p, s) -> Offset(p.x * size.width, p.y * size.height) to s }
    val linkDist = size.minDimension * 0.24f
    pts.forEachIndexed { i, (a, _) ->
      val ta = clock.beat(300 + i * 12, 400)
      for (j in i + 1 until min(pts.size, i + 6)) {
        val b = pts[j].first
        val d = hypot(a.x - b.x, a.y - b.y)
        if (d < linkDist) {
          drawLine(
            palette.accent.copy(alpha = 0.22f * ta * (1f - d / linkDist)),
            a,
            b,
            strokeWidth = 1.dp.toPx(),
          )
        }
      }
    }
    pts.forEachIndexed { i, (p, seed) ->
      val t = easeOutBack(clock.beat(300 + i * 12, 420))
      val twinkle = 0.6f + 0.4f * sin(phase * 3 + seed * 12f)
      val r = (1.6f + seed * 3.2f).dp.toPx() * t
      drawCircle(palette.accent.copy(alpha = 0.25f * twinkle), r * 2.6f, p)
      drawCircle(palette.ink.copy(alpha = twinkle.coerceIn(0f, 1f)), r, p)
    }
  }
}

@Composable
internal fun TopSongSlide(
  data: WrappedData,
  palette: WrappedPalette,
  isPlaying: Boolean,
  onTogglePlay: () -> Unit,
) {
  val clock = rememberSlideClock()
  val song = data.topSong
  val plays = data.topSongStats?.songCountListened ?: 0
  val minutes = (data.topSongStats?.timeListened ?: 0L) / 60000L
  val spinT = rememberInfiniteTransition(label = "vinyl")
  val spin by
    spinT.animateFloat(
      0f,
      360f,
      infiniteRepeatable(tween(5200, easing = LinearEasing)),
      label = "spin",
    )

  SlideColumn {
    Kicker("YOUR TOP SONG", palette, clock)

    Box(Modifier.fillMaxWidth().height(250.dp), contentAlignment = Alignment.Center) {
      val density = LocalDensity.current
      Vinyl(
        url = song?.thumbnailUrl,
        palette = palette,
        modifier =
          Modifier.size(210.dp).graphicsLayer {
            val t = easeOutCubic(clock.beat(800, 900))
            translationX = with(density) { (t * 70.dp.toPx()) }
            alpha = clock.beat(700, 200)
            rotationZ = if (isPlaying) spin else 0f
          },
      )
      CardImage(
        song?.thumbnailUrl,
        RoundedCornerShape(12.dp),
        R.drawable.music_note,
        palette.ink,
        palette.glowA,
        Modifier.offset(x = (-34).dp)
          .size(214.dp)
          .pop(clock, 200, from = 0.6f, rotateFrom = -14f, rotateTo = -4f)
          .shadow(28.dp, RoundedCornerShape(12.dp)),
      )
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(
        song?.title ?: "No song found",
        style = displayStyle(38.sp, 800),
        color = palette.ink,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.rise(clock, 900, distance = 30.dp),
      )
      Text(
        song.artistsText,
        style = bodyStyle(21.sp, 700),
        color = palette.accent,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.rise(clock, 1050),
      )
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
      val line =
        when {
          plays > 0 && minutes > 0 ->
            "You played it $plays times, $minutes minutes together. It never got old."
          plays > 0 -> "You played it $plays times. It never got old."
          else -> "The one you kept coming back to."
        }
      Body(line, palette, clock, 1300)
      Row(
        Modifier.rise(clock, 1500)
          .clip(CircleShape)
          .background(palette.ink)
          .clickable(onClick = onTogglePlay)
          .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        EqualizerBars(palette.base, isPlaying)
        Spacer(Modifier.width(10.dp))
        Text(
          if (isPlaying) "Playing in your Wrapped" else "Play it again",
          style = bodyStyle(13.sp, 800),
          color = palette.base,
        )
        Spacer(Modifier.width(10.dp))
        Icon(
          painterResource(if (isPlaying) R.drawable.pause else R.drawable.play),
          null,
          tint = palette.base,
          modifier = Modifier.size(16.dp),
        )
      }
    }
  }
}

@Composable
private fun Vinyl(url: String?, palette: WrappedPalette, modifier: Modifier) {
  Box(modifier, contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) {
      drawCircle(Color(0xFF0B0B0D))
      val grooves = 14
      for (i in 0 until grooves) {
        drawCircle(
          Color.White.copy(alpha = if (i % 3 == 0) 0.07f else 0.035f),
          radius = size.minDimension / 2 * (0.42f + 0.56f * i / grooves),
          style = Stroke(width = 1.dp.toPx()),
        )
      }
      rotate(-35f) {
        drawArc(
          Color.White.copy(alpha = 0.08f),
          startAngle = 200f,
          sweepAngle = 40f,
          useCenter = true,
        )
      }
    }
    CardImage(
      url,
      CircleShape,
      R.drawable.music_note,
      palette.ink,
      palette.glowA,
      Modifier.fillMaxSize(0.36f),
    )
    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF0B0B0D)))
  }
}

@Composable
private fun EqualizerBars(color: Color, isPlaying: Boolean) {
  val t = rememberInfiniteTransition(label = "eq")
  val bars =
    listOf(420, 360, 500, 390).mapIndexed { i, ms ->
      t.animateFloat(
        0.25f,
        1f,
        infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Reverse),
        label = "eq$i",
      )
    }
  Row(
    Modifier.height(16.dp),
    horizontalArrangement = Arrangement.spacedBy(3.dp),
    verticalAlignment = Alignment.Bottom,
  ) {
    bars.forEach { bar ->
      val v by bar
      Box(
        Modifier.width(3.dp)
          .fillMaxHeight(if (isPlaying) v else 0.25f)
          .clip(RoundedCornerShape(2.dp))
          .background(color),
      )
    }
  }
}

@Composable
internal fun TopSongsSlide(data: WrappedData, palette: WrappedPalette) {
  val clock = rememberSlideClock()
  val songs = data.top5Songs.take(5)
  SlideColumn {
    Column {
      Kicker("HEAVY ROTATION", palette, clock)
      Spacer(Modifier.height(14.dp))
      Headline(listOf("Your top" to false, "five songs" to true), palette, clock, size = 40.sp)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      songs.forEachIndexed { index, song ->
        val start = 450 + (songs.size - 1 - index) * 200
        RankRow(
          rank = index + 1,
          title = song.title,
          subtitle = song.artistsText,
          url = song.thumbnailUrl,
          circle = false,
          highlight = index == 0,
          palette = palette,
          modifier =
            if (index == 0) Modifier.pop(clock, start, from = 0.85f)
            else Modifier.slideIn(clock, start, distance = 70.dp),
        )
      }
    }
    Body("Out of everything you played, these five never left.", palette, clock, 1700)
  }
}

@Composable
private fun RankRow(
  rank: Int,
  title: String,
  subtitle: String,
  url: String?,
  circle: Boolean,
  highlight: Boolean,
  palette: WrappedPalette,
  modifier: Modifier,
) {
  Row(
    modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(18.dp))
      .background(if (highlight) palette.ink.copy(alpha = 0.14f) else Color.Transparent)
      .then(
        if (highlight)
          Modifier.border(1.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
        else Modifier,
      )
      .padding(horizontal = 10.dp, vertical = if (highlight) 10.dp else 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      "$rank",
      style = displayStyle(if (highlight) 30.sp else 24.sp, 900),
      color = if (highlight) palette.accent else palette.ink.copy(alpha = 0.5f),
      modifier = Modifier.width(34.dp),
      textAlign = TextAlign.Center,
    )
    Spacer(Modifier.width(10.dp))
    CardImage(
      url,
      if (circle) CircleShape else RoundedCornerShape(10.dp),
      if (circle) R.drawable.person else R.drawable.music_note,
      palette.ink,
      palette.ink.copy(alpha = 0.1f),
      Modifier.size(if (highlight) 60.dp else 48.dp),
    )
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
      Text(
        title,
        style = bodyStyle(if (highlight) 17.sp else 15.sp, 800),
        color = palette.ink,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        subtitle,
        style = bodyStyle(12.sp, 500),
        color = palette.muted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
internal fun TopArtistSlide(data: WrappedData, palette: WrappedPalette) {
  val clock = rememberSlideClock()
  val artist = data.topArtist
  val name = artist?.title ?: "No artist found"
  val minutes = artist?.timeListened?.let { it / 60000L } ?: data.totalMinutes
  val sonar = rememberInfiniteTransition(label = "sonar")
  val wave by
    sonar.animateFloat(
      0f,
      1f,
      infiniteRepeatable(tween(2600, easing = LinearEasing)),
      label = "wave",
    )

  SlideColumn {
    Kicker("YOUR TOP ARTIST", palette, clock)
    Box(Modifier.fillMaxWidth().height(270.dp), contentAlignment = Alignment.Center) {
      Canvas(Modifier.size(270.dp).graphicsLayer { alpha = clock.beat(600, 600) }) {
        for (k in 0 until 3) {
          val p = (wave + k / 3f) % 1f
          drawCircle(
            palette.accent.copy(alpha = 0.45f * (1f - p)),
            radius = size.minDimension / 2 * (0.62f + 0.38f * p),
            style = Stroke(width = 2.dp.toPx()),
          )
        }
      }
      CardImage(
        artist?.let { data.imageFor(it) },
        CircleShape,
        R.drawable.person,
        palette.ink,
        palette.glowA,
        Modifier.size(196.dp)
          .pop(clock, 200, from = 0.4f)
          .border(3.dp, palette.accent, CircleShape),
      )
    }
    Column {
      BoxWithConstraints(Modifier.fillMaxWidth()) {
        val size =
          min(56f, maxWidth.value / (name.length.coerceAtLeast(4) * 0.5f)).coerceAtLeast(30f).sp
        Text(
          name,
          style = displayStyle(size, 900, -0.04f),
          color = palette.ink,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.rise(clock, 800, distance = 36.dp),
        )
      }
      Spacer(Modifier.height(10.dp))
      Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.rise(clock, 1100)) {
        CountUpText(minutes, clock, 1150, displayStyle(30.sp, 800), palette.accent, duration = 1200)
        Spacer(Modifier.width(8.dp))
        Text(
          "minutes together",
          style = bodyStyle(19.sp, 700),
          color = palette.ink.copy(alpha = 0.85f),
        )
      }
    }
    Body("More time than with anyone else. The pleasure is all theirs.", palette, clock, 1450)
  }
}

@Composable
internal fun TopArtistsSlide(data: WrappedData, palette: WrappedPalette) {
  val clock = rememberSlideClock()
  val artists = data.top5Artists.take(5)
  SlideColumn {
    Column {
      Kicker("CREATOR CIRCLE", palette, clock)
      Spacer(Modifier.height(14.dp))
      Headline(listOf("Your top" to false, "artists" to true), palette, clock, size = 40.sp)
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
      val step = 50.dp
      Box(Modifier.width(step * (artists.size - 1).coerceAtLeast(0) + 78.dp).height(78.dp)) {
        artists.indices.reversed().forEach { i ->
          CardImage(
            data.imageFor(artists[i]),
            CircleShape,
            R.drawable.person,
            palette.ink,
            palette.glowA,
            Modifier.align(Alignment.CenterStart)
              .offset(x = step * i + if (i == 0) 0.dp else 7.dp)
              .size(if (i == 0) 78.dp else 64.dp)
              .pop(clock, 450 + i * 110, from = 0.2f)
              .border(3.dp, palette.base, CircleShape),
          )
        }
      }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      artists.forEachIndexed { index, artist ->
        RankRow(
          rank = index + 1,
          title = artist.title,
          subtitle =
            "${artist.songCount} ${if (artist.songCount == 1) "song" else "songs"} in rotation",
          url = data.imageFor(artist),
          circle = true,
          highlight = index == 0,
          palette = palette,
          modifier = Modifier.slideIn(clock, 900 + index * 120, distance = (-60).dp),
        )
      }
    }
    Body("These are the voices that shaped your year.", palette, clock, 1600)
  }
}

@Composable
internal fun PersonaSlide(data: WrappedData, palette: WrappedPalette) {
  val clock = rememberSlideClock()
  val explanation =
    when (data.dominantVibe) {
      "Certified Audiophile" ->
        "Music is your fuel, your sanctuary and your frequency. You don't just listen, you live inside the sound."
      "Musical Nomad" ->
        "You cross sonic borders without effort. Your taste spans worlds, moods and eras."
      "Infinite Playlist Curator" ->
        "Your queue has no bottom. You find the gems before the rest of the world catches on."
      "Devoted Superfan" ->
        "When an artist clicks with you, you stand by their whole discography, on repeat."
      else -> "You move with the rhythm, always listening to whatever moves you."
    }
  SlideColumn {
    Kicker("LISTENING PERSONA", palette, clock)
    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
      Fingerprint(palette, clock, Modifier.size(180.dp))
    }
    Column {
      Text(
        "You are a",
        style = bodyStyle(20.sp, 700),
        color = palette.accent,
        modifier = Modifier.rise(clock, 700),
      )
      BoxWithConstraints(Modifier.fillMaxWidth()) {
        val text = data.dominantVibe
        val size = min(46f, maxWidth.value / (text.length.coerceAtLeast(6) * 0.36f)).sp
        Text(
          text,
          style = displayStyle(size, 900, -0.04f),
          color = palette.ink,
          modifier = Modifier.rise(clock, 850, distance = 36.dp),
        )
      }
      Spacer(Modifier.height(12.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Genre defier", "Deep cuts", "High replay").forEachIndexed { i, tag ->
          Row(
            Modifier.pop(clock, 1100 + i * 120, from = 0.5f)
              .clip(CircleShape)
              .background(palette.ink.copy(alpha = 0.12f))
              .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(palette.accent))
            Spacer(Modifier.width(6.dp))
            Text(tag, style = bodyStyle(12.sp, 700), color = palette.ink)
          }
        }
      }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Meter("Exploration", 0.98f, palette, clock, 1350)
      Meter("Diversity", 0.92f, palette, clock, 1480)
      Meter("Loyalty", 0.85f, palette, clock, 1610)
      Spacer(Modifier.height(2.dp))
      Body(explanation, palette, clock, 1800, size = 15.sp)
    }
  }
}

@Composable
private fun Meter(
  name: String,
  ratio: Float,
  palette: WrappedPalette,
  clock: SlideClock,
  start: Int,
) {
  val t = easeOutExpo(clock.beat(start, 1200))
  Column(Modifier.rise(clock, start - 100)) {
    Row(Modifier.fillMaxWidth()) {
      Text(name, style = bodyStyle(12.sp, 700), color = palette.ink, modifier = Modifier.weight(1f))
      Text(
        "${(ratio * 100 * t).toInt()}%",
        style = displayStyle(13.sp, 800, 0f),
        color = palette.ink,
      )
    }
    Spacer(Modifier.height(5.dp))
    Box(
      Modifier.fillMaxWidth()
        .height(8.dp)
        .clip(CircleShape)
        .background(palette.ink.copy(alpha = 0.12f)),
    ) {
      Box(
        Modifier.fillMaxHeight()
          .fillMaxWidth(ratio * t)
          .clip(CircleShape)
          .background(Brush.horizontalGradient(listOf(palette.glowB, palette.accent))),
      )
    }
  }
}

@Composable
private fun Fingerprint(palette: WrappedPalette, clock: SlideClock, modifier: Modifier) {
  val phase = floatPhase(9000)
  Canvas(modifier) {
    val c = Offset(size.width / 2, size.height / 2)
    val maxR = size.minDimension / 2
    val rings = 11
    for (k in 0 until rings) {
      val reveal = easeOutCubic(clock.beat(200 + k * 70, 700))
      if (reveal <= 0f) continue
      val base = maxR * (0.12f + 0.86f * k / rings)
      val path = Path()
      val steps = 96
      for (s in 0..steps) {
        val a = (s.toFloat() / steps) * 2f * PI.toFloat()
        val wobble =
          1f + 0.06f * sin(a * 3 + phase + k) + 0.04f * cos(a * 5 - phase * 1.3f + k * 0.7f)
        val r = base * wobble
        val p = Offset(c.x + cos(a) * r, c.y + sin(a) * r)
        if (s == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
      }
      val color = if (k % 2 == 0) palette.accent else palette.glowB
      drawPath(
        path,
        color.copy(alpha = 0.85f * reveal * (1f - k / (rings * 1.4f))),
        style = Stroke(width = 2.4.dp.toPx() * reveal, cap = StrokeCap.Round),
      )
    }
    drawCircle(palette.accent, radius = 5.dp.toPx() * easeOutBack(clock.beat(150, 500)), center = c)
  }
}

@Composable
internal fun RecapSlide(
  data: WrappedData,
  palette: WrappedPalette,
  posterTheme: WrappedPosterTheme,
  isSaving: Boolean,
  isSaved: Boolean,
  onOpenEditor: () -> Unit,
  onSavePlaylist: () -> Unit,
  onReplay: () -> Unit,
) {
  val clock = rememberSlideClock()
  val phase = floatPhase(5000)
  Column(Modifier.fillMaxSize().padding(start = 22.dp, end = 22.dp, top = 4.dp, bottom = 12.dp)) {
    Kicker("THAT'S A WRAP", palette, clock)
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.rise(clock, 150)) {
      Text("Your year, ", style = displayStyle(30.sp, 800), color = palette.ink)
      Text("in one card", style = accentStyle(30.sp), color = palette.accent)
    }
    Spacer(Modifier.height(12.dp))
    Box(
      Modifier.weight(1f).fillMaxWidth(),
      contentAlignment = Alignment.Center,
    ) {
      ScaledCard(
        modifier =
          Modifier.fillMaxHeight()
            .aspectRatio(9f / 16f)
            .graphicsLayer {
              val t = easeOutCubic(clock.beat(300, 1100))
              rotationX = (1f - t) * 28f
              rotationZ = (1f - t) * -6f + sin(phase) * 0.8f
              translationY = (1f - t) * 120.dp.toPx() + sin(phase) * 4.dp.toPx()
              alpha = clock.beat(300, 300)
              cameraDistance = 16f * density
            }
            .shadow(30.dp, RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenEditor),
        corner = 16.dp,
      ) { dims ->
        WrappedShareCard(data, WrappedCardLayout.LISTS, posterTheme, WrappedCardStyle.GLOW, dims)
      }
    }
    Spacer(Modifier.height(14.dp))
    Row(
      Modifier.fillMaxWidth().rise(clock, 1100),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        Modifier.weight(1.2f)
          .height(52.dp)
          .clip(CircleShape)
          .background(palette.accent)
          .clickable(onClick = onOpenEditor),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          painterResource(R.drawable.share),
          null,
          tint = palette.base,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text("Share", style = bodyStyle(15.sp, 800), color = palette.base)
      }
      Row(
        Modifier.weight(1f)
          .height(52.dp)
          .clip(CircleShape)
          .background(palette.ink.copy(alpha = 0.1f))
          .border(1.dp, palette.ink.copy(alpha = 0.22f), CircleShape)
          .clickable(enabled = !isSaving && !isSaved, onClick = onSavePlaylist),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (isSaving) {
          CircularProgressIndicator(
            color = palette.ink,
            strokeWidth = 2.dp,
            modifier = Modifier.size(16.dp),
          )
        } else {
          Icon(
            painterResource(if (isSaved) R.drawable.check else R.drawable.playlist_add),
            null,
            tint = if (isSaved) palette.accent else palette.ink,
            modifier = Modifier.size(18.dp),
          )
        }
        Spacer(Modifier.width(8.dp))
        Text(
          if (isSaved) "Saved" else "Playlist",
          style = bodyStyle(15.sp, 700),
          color = palette.ink,
        )
      }
    }
    Row(
      Modifier.fillMaxWidth()
        .padding(top = 6.dp)
        .rise(clock, 1250)
        .clickable(onClick = onReplay)
        .padding(vertical = 8.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        painterResource(R.drawable.replay),
        null,
        tint = palette.muted,
        modifier = Modifier.size(14.dp),
      )
      Spacer(Modifier.width(6.dp))
      Text("Watch it again", style = bodyStyle(13.sp, 600), color = palette.muted)
    }
  }
}
