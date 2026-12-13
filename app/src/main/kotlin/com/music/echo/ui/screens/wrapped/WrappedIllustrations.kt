package com.music.echo.ui.screens.wrapped

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import echo.music.iad1tya.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun wrappedPhase(periodMs: Int = 5000, reduceMotion: Boolean = false): Float {
  if (reduceMotion) return 0.7f
  val transition = rememberInfiniteTransition(label = "wrappedIllustrationPhase")
  val phase by
    transition.animateFloat(
      initialValue = 0f,
      targetValue = (2 * PI).toFloat(),
      animationSpec =
        infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart),
      label = "phase",
    )
  return phase
}

/** Custom Canvas vector illustrations representing the 6 Spotify-like Sound Statuses. */
@Composable
internal fun SoundStatusIllustration(
  type: SoundStatusType,
  palette: WrappedPalette,
  clock: SlideClock,
  reduceMotion: Boolean,
  modifier: Modifier = Modifier,
) {
  val phase = wrappedPhase(6200, reduceMotion)
  val reveal = easeOutBack(clock.beat(220, 720))

  Canvas(
    modifier.semantics {
      contentDescription = "${type.title} illustration"
    },
  ) {
    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return@Canvas
    val cx = w / 2f
    val cy = h / 2f
    val r = (size.minDimension * 0.42f * reveal.coerceAtLeast(0.08f)).coerceAtLeast(4f)

    when (type) {
      SoundStatusType.NIGHT_FREQUENCY -> {
        for (i in 1..3) {
          drawCircle(
            color = palette.accent.copy(alpha = 0.22f / i),
            radius = r * (0.65f + i * 0.22f + 0.04f * sin(phase + i)),
            center = Offset(cx, cy),
            style = Stroke(width = 2.dp.toPx()),
          )
        }
        drawCircle(color = palette.accent, radius = r * 0.56f, center = Offset(cx, cy))
        drawCircle(
          color = palette.base,
          radius = r * 0.46f,
          center = Offset(cx + r * 0.26f, cy - r * 0.16f),
        )
        for (k in 0 until 10) {
          val x = cx + cos(phase * 0.5f + k * 0.63f) * r * 0.9f
          val y = cy + sin(phase * 0.4f + k * 0.91f) * r * 0.75f
          drawCircle(
            palette.ink.copy(alpha = 0.7f),
            radius = (1.5f + (k % 3)).dp.toPx(),
            center = Offset(x, y),
          )
        }
      }

      SoundStatusType.DEEP_CRATE_DIGGER -> {
        // Stylized vinyl sleeves peeking out of an isometric record crate + compass needle
        drawRoundRect(
          brush = Brush.verticalGradient(listOf(palette.glowA, palette.glowB)),
          topLeft = Offset(cx - r * 0.92f, cy - r * 0.15f),
          size = Size(r * 1.84f, r * 1.0f),
          cornerRadius = CornerRadius(14.dp.toPx()),
        )
        for (s in -1..1) {
          rotate(s * 8f + sin(phase) * 2f, pivot = Offset(cx, cy)) {
            drawRoundRect(
              color = if (s == 0) palette.accent else palette.ink.copy(alpha = 0.22f),
              topLeft = Offset(cx - r * 0.62f + s * r * 0.14f, cy - r * 0.76f),
              size = Size(r * 1.12f, r * 0.78f),
              cornerRadius = CornerRadius(10.dp.toPx()),
            )
          }
        }
        drawCircle(palette.base, radius = r * 0.26f, center = Offset(cx, cy + r * 0.35f))
        drawCircle(palette.accent, radius = r * 0.09f, center = Offset(cx, cy + r * 0.35f))
      }

      SoundStatusType.INFINITE_LOOPER -> {
        // Glowing infinity ribbon formed by parametric lemniscate points
        val loopPath = Path()
        val steps = 90
        for (i in 0..steps) {
          val a = (i.toFloat() / steps) * 2f * PI.toFloat()
          val denom = 1f + sin(a) * sin(a)
          val x = cx + (r * 1.05f * cos(a)) / denom
          val y = cy + (r * 0.78f * sin(a) * cos(a)) / denom
          if (i == 0) loopPath.moveTo(x, y) else loopPath.lineTo(x, y)
        }
        loopPath.close()
        drawPath(
          path = loopPath,
          brush = Brush.horizontalGradient(listOf(palette.glowB, palette.accent, palette.ink)),
          style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        val dotA = phase
        val dDenom = 1f + sin(dotA) * sin(dotA)
        val dx = cx + (r * 1.05f * cos(dotA)) / dDenom
        val dy = cy + (r * 0.78f * sin(dotA) * cos(dotA)) / dDenom
        drawCircle(palette.ink, radius = 8.dp.toPx(), center = Offset(dx, dy))
      }

      SoundStatusType.DAYBREAK_VOYAGER -> {
        // Horizon line + radiant rising sun arc + eq sunbeams
        drawArc(
          brush = Brush.verticalGradient(listOf(palette.accent, palette.glowB)),
          startAngle = 180f,
          sweepAngle = 180f,
          useCenter = true,
          topLeft = Offset(cx - r * 0.75f, cy - r * 0.35f),
          size = Size(r * 1.5f, r * 1.5f),
        )
        for (i in 0 until 7) {
          val ang = PI.toFloat() + (i + 1) * (PI.toFloat() / 8f)
          val inner = r * 0.85f
          val outer = r * (1.05f + 0.1f * sin(phase + i))
          drawLine(
            color = palette.accent,
            start = Offset(cx + cos(ang) * inner, cy + r * 0.4f + sin(ang) * inner),
            end = Offset(cx + cos(ang) * outer, cy + r * 0.4f + sin(ang) * outer),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
          )
        }
        drawLine(
          color = palette.ink,
          start = Offset(cx - r * 1.05f, cy + r * 0.42f),
          end = Offset(cx + r * 1.05f, cy + r * 0.42f),
          strokeWidth = 3.dp.toPx(),
          cap = StrokeCap.Round,
        )
      }

      SoundStatusType.STORY_SEEKER -> {
        // Open chapter pages + acoustic soundwaves cresting from the spine
        val leftPage =
          Path().apply {
            moveTo(cx, cy + r * 0.55f)
            lineTo(cx - r * 0.95f, cy + r * 0.35f)
            lineTo(cx - r * 0.95f, cy - r * 0.55f)
            lineTo(cx, cy - r * 0.35f)
            close()
          }
        val rightPage =
          Path().apply {
            moveTo(cx, cy + r * 0.55f)
            lineTo(cx + r * 0.95f, cy + r * 0.35f)
            lineTo(cx + r * 0.95f, cy - r * 0.55f)
            lineTo(cx, cy - r * 0.35f)
            close()
          }
        drawPath(leftPage, color = palette.ink.copy(alpha = 0.18f))
        drawPath(rightPage, color = palette.ink.copy(alpha = 0.28f))
        drawPath(leftPage, color = palette.accent, style = Stroke(width = 2.dp.toPx()))
        drawPath(rightPage, color = palette.accent, style = Stroke(width = 2.dp.toPx()))
        for (b in 0 until 5) {
          val bh = r * (0.28f + 0.25f * sin(phase + b * 0.9f))
          drawLine(
            color = palette.accent,
            start = Offset(cx - 24.dp.toPx() + b * 12.dp.toPx(), cy - r * 0.65f),
            end = Offset(cx - 24.dp.toPx() + b * 12.dp.toPx(), cy - r * 0.65f - bh),
            strokeWidth = 4.dp.toPx(),
            cap = StrokeCap.Round,
          )
        }
      }

      SoundStatusType.MAINSTAGE_DEVOTEE -> {
        // Stage spotlights crossing onto a radiant crown/star badge
        val leftBeam =
          Path().apply {
            moveTo(cx - r * 0.95f, cy - r * 0.9f)
            lineTo(cx - r * 0.15f, cy + r * 0.75f)
            lineTo(cx + r * 0.45f, cy + r * 0.75f)
            close()
          }
        val rightBeam =
          Path().apply {
            moveTo(cx + r * 0.95f, cy - r * 0.9f)
            lineTo(cx - r * 0.45f, cy + r * 0.75f)
            lineTo(cx + r * 0.15f, cy + r * 0.75f)
            close()
          }
        drawPath(leftBeam, color = palette.accent.copy(alpha = 0.22f))
        drawPath(rightBeam, color = palette.glowB.copy(alpha = 0.22f))
        drawCircle(
          color = palette.accent,
          radius = r * 0.46f,
          center = Offset(cx, cy + r * 0.05f),
          style = Stroke(width = 3.dp.toPx()),
        )
        val crown =
          Path().apply {
            moveTo(cx - r * 0.42f, cy + r * 0.22f)
            lineTo(cx - r * 0.34f, cy - r * 0.22f)
            lineTo(cx - r * 0.12f, cy + r * 0.02f)
            lineTo(cx, cy - r * 0.36f)
            lineTo(cx + r * 0.12f, cy + r * 0.02f)
            lineTo(cx + r * 0.34f, cy - r * 0.22f)
            lineTo(cx + r * 0.42f, cy + r * 0.22f)
            close()
          }
        drawPath(crown, color = palette.accent)
      }
    }
  }
}

/** Atmospheric location illustration for Slide 13 (Listening Place). */
@Composable
internal fun ListeningPlaceIllustration(
  atmosphere: ListeningPlaceAtmosphere,
  palette: WrappedPalette,
  clock: SlideClock,
  reduceMotion: Boolean,
  modifier: Modifier = Modifier,
) {
  val phase = wrappedPhase(5400, reduceMotion)
  val reveal = easeOutCubic(clock.beat(250, 750))

  Canvas(modifier) {
    val w = size.width
    val h = size.height
    if (w <= 1f || h <= 1f) return@Canvas
    val safeReveal = reveal.coerceAtLeast(0.08f)
    val glowRadius = (size.minDimension * 0.58f * safeReveal).coerceAtLeast(4f)
    drawCircle(
      brush =
        Brush.radialGradient(
          listOf(palette.accent.copy(alpha = 0.34f), Color.Transparent),
          center = Offset(w * 0.5f, h * 0.45f),
          radius = glowRadius,
        ),
      center = Offset(w * 0.5f, h * 0.45f),
      radius = glowRadius,
    )

    when (atmosphere) {
      ListeningPlaceAtmosphere.NEON_CITY,
      ListeningPlaceAtmosphere.UNDERGROUND_CLUB -> {
        val barCount = 9
        val bw = (w / (barCount * 1.45f)).coerceAtLeast(2f)
        for (i in 0 until barCount) {
          val ratio = (0.32f + 0.52f * ((i * 37 % 7) / 6f) + 0.06f * sin(phase + i)) * safeReveal
          val bh = (h * ratio).coerceAtLeast(4f)
          val x = w * 0.12f + i * (bw * 1.25f)
          drawRoundRect(
            brush = Brush.verticalGradient(listOf(palette.accent, palette.glowA)),
            topLeft = Offset(x, h * 0.88f - bh),
            size = Size(bw, bh),
            cornerRadius = CornerRadius(4.dp.toPx()),
          )
        }
      }

      ListeningPlaceAtmosphere.COASTAL_HORIZON,
      ListeningPlaceAtmosphere.SUNLIT_CAFE -> {
        drawCircle(
          color = palette.accent,
          radius = (size.minDimension * 0.22f * safeReveal).coerceAtLeast(2f),
          center = Offset(w * 0.5f, h * 0.42f),
        )
        for (wave in 0 until 3) {
          val y = h * (0.62f + wave * 0.1f)
          val path = Path().apply { moveTo(0f, y) }
          for (s in 0..24) {
            val px = w * (s / 24f)
            val py = y + sin(phase + s * 0.45f + wave) * 6.dp.toPx()
            path.lineTo(px, py)
          }
          drawPath(
            path,
            palette.ink.copy(alpha = 0.7f - wave * 0.2f),
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
          )
        }
      }

      ListeningPlaceAtmosphere.FOREST_CABIN,
      ListeningPlaceAtmosphere.MIDNIGHT_LOFT -> {
        val ridge1 =
          Path().apply {
            moveTo(0f, h * 0.88f)
            lineTo(w * 0.28f, h * (0.42f + (1f - safeReveal) * 0.2f))
            lineTo(w * 0.55f, h * 0.7f)
            lineTo(w * 0.78f, h * (0.34f + (1f - safeReveal) * 0.2f))
            lineTo(w, h * 0.88f)
            close()
          }
        drawPath(ridge1, palette.glowB.copy(alpha = 0.6f))
        drawCircle(
          color = palette.accent,
          radius = (size.minDimension * 0.12f * safeReveal).coerceAtLeast(2f),
          center = Offset(w * 0.24f, h * 0.28f),
        )
      }
    }
  }
}

/** Interactive flippable Top Album Crate (Slide 8). */
@Composable
internal fun AlbumCrate3D(
  crate: AlbumCrateInfo,
  palette: WrappedPalette,
  clock: SlideClock,
  flipped: Boolean,
  reduceMotion: Boolean,
  onToggleFlip: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val rotation by
    animateFloatAsState(
      targetValue = if (flipped) 180f else 0f,
      animationSpec =
        if (reduceMotion) tween(1) else spring(dampingRatio = 0.78f, stiffness = 240f),
      label = "crateFlip",
    )
  val densityFactor = 14f

  Box(
    modifier =
      modifier
        .semantics(mergeDescendants = true) {
          contentDescription =
            if (flipped) "Album back sleeve with tracklist. Tap to flip back."
            else "Top Album crate for ${crate.album.title}. Tap to flip sleeve."
        }
        .graphicsLayer {
          rotationY = rotation
          cameraDistance = densityFactor * density
        }
        .clickable(role = Role.Button, onClick = onToggleFlip),
    contentAlignment = Alignment.Center,
  ) {
    if (rotation <= 90f) {
      // Front side: Wooden crate aesthetic with emerging vinyl + cover art
      Box(
        Modifier.fillMaxSize()
          .clip(RoundedCornerShape(24.dp))
          .background(palette.ink.copy(alpha = 0.1f))
          .border(1.5.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
          .padding(16.dp),
      ) {
        Column(
          Modifier.fillMaxSize(),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              "TOP ALBUM CRATE",
              style = labelStyle(10.sp, 900),
              color = palette.accent,
            )
            Text(
              crate.releaseYear?.toString() ?: "LP",
              style = labelStyle(10.sp, 800),
              color = palette.muted,
            )
          }

          Box(Modifier.size(142.dp), contentAlignment = Alignment.Center) {
            // Peeking vinyl edge above artwork
            Box(
              Modifier.size(126.dp)
                .offset(x = 18.dp, y = (-8).dp)
                .clip(CircleShape)
                .background(Color(0xFF0E0E12))
                .border(1.dp, palette.ink.copy(alpha = 0.25f), CircleShape),
            )
            CardImage(
              url = crate.album.thumbnailUrl,
              shape = RoundedCornerShape(14.dp),
              fallback = R.drawable.album,
              tint = palette.ink,
              background = palette.glowA.copy(alpha = 0.4f),
              modifier = Modifier.size(128.dp).offset(x = (-10).dp),
            )
          }

          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
              crate.album.title,
              style = displayStyle(18.sp, 800),
              color = palette.ink,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              "${crate.playCount} plays · ${crate.minutesListened} min",
              style = bodyStyle(12.sp, 600),
              color = palette.accent,
            )
          }
        }
      }
    } else {
      // Back side: Liner notes & tracklist (counter-flipped so text reads left-to-right)
      Column(
        Modifier.fillMaxSize()
          .graphicsLayer { rotationY = 180f }
          .clip(RoundedCornerShape(24.dp))
          .background(palette.base.copy(alpha = 0.92f))
          .border(1.5.dp, palette.accent.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
          .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Text("BACK OF SLEEVE", style = labelStyle(10.sp, 900), color = palette.accent)
          Spacer(Modifier.weight(1f))
          Text(
            "${crate.totalTracksCount} tracks",
            style = bodyStyle(11.sp, 700),
            color = palette.muted,
          )
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          val displayTracks = crate.tracks.take(4)
          if (displayTracks.isNotEmpty()) {
            displayTracks.forEachIndexed { i, track ->
              Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                  "0${i + 1}",
                  style = labelStyle(10.sp, 800),
                  color = palette.accent,
                  modifier = Modifier.width(24.dp),
                )
                Text(
                  track.title,
                  style = bodyStyle(13.sp, 700),
                  color = palette.ink,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          } else {
            Text(
              crate.album.artists.joinToString(", ") { it.name }.ifBlank { crate.album.title },
              style = bodyStyle(14.sp, 700),
              color = palette.ink,
            )
            Text(
              "Spun ${crate.playCount} times for ${crate.minutesListened} minutes on Spinn.",
              style = bodyStyle(12.sp),
              color = palette.muted,
            )
          }
        }
        Text(
          "Tap crate to flip back",
          style = labelStyle(9.sp, 700),
          color = palette.muted,
        )
      }
    }
  }
}

/** Interactive flippable Year Book Jacket (Slide 14). */
@Composable
internal fun BookCover3D(
  book: YearBookSummary,
  palette: WrappedPalette,
  flipped: Boolean,
  reduceMotion: Boolean,
  onToggleFlip: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val rotation by
    animateFloatAsState(
      targetValue = if (flipped) 180f else 0f,
      animationSpec =
        if (reduceMotion) tween(1) else spring(dampingRatio = 0.78f, stiffness = 240f),
      label = "bookFlip",
    )

  Box(
    modifier =
      modifier
        .graphicsLayer {
          rotationY = rotation
          cameraDistance = 14f * density
        }
        .clickable(role = Role.Button, onClick = onToggleFlip),
  ) {
    if (rotation <= 90f) {
      Row(
        Modifier.fillMaxWidth()
          .heightIn(min = 256.dp)
          .height(IntrinsicSize.Min)
          .clip(
            RoundedCornerShape(
              topStart = 8.dp,
              bottomStart = 8.dp,
              topEnd = 22.dp,
              bottomEnd = 22.dp,
            ),
          )
          .background(
            Brush.linearGradient(listOf(palette.glowA, palette.base.copy(alpha = 0.94f))),
          )
          .border(
            1.5.dp,
            palette.accent.copy(alpha = 0.55f),
            RoundedCornerShape(
              topStart = 8.dp,
              bottomStart = 8.dp,
              topEnd = 22.dp,
              bottomEnd = 22.dp,
            ),
          ),
      ) {
        // Hardcover spine crease
        Box(
          Modifier.width(18.dp).fillMaxHeight().background(palette.accent.copy(alpha = 0.28f)),
        )
        Column(
          Modifier.fillMaxWidth().fillMaxHeight().padding(18.dp),
          verticalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(book.editionLabel, style = labelStyle(9.sp, 900), color = palette.accent)
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              book.title,
              style = displayStyle(26.sp, 900, -0.03f),
              color = palette.ink,
              maxLines = 4,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              book.subtitle,
              style = bodyStyle(12.sp, 500),
              color = palette.muted,
              maxLines = 4,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
              book.authorLabel,
              style = bodyStyle(12.sp, 700),
              color = palette.ink,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              "${book.chapterCount} ch · ${book.pageCount} pgs",
              style = labelStyle(9.sp, 800),
              color = palette.accent,
            )
          }
        }
      }
    } else {
      Column(
        Modifier.fillMaxWidth()
          .heightIn(min = 256.dp, max = 380.dp)
          .graphicsLayer { rotationY = 180f }
          .clip(RoundedCornerShape(20.dp))
          .background(palette.base.copy(alpha = 0.95f))
          .border(1.5.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
          .verticalScroll(rememberScrollState())
          .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text("TABLE OF CONTENTS", style = labelStyle(10.sp, 900), color = palette.accent)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          book.chapters.forEach { chapter ->
            Row(verticalAlignment = Alignment.Top) {
              Icon(
                painterResource(R.drawable.music_note),
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(14.dp).padding(top = 2.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(
                chapter,
                style = bodyStyle(13.sp, 600),
                color = palette.ink,
              )
            }
          }
        }
        Text(
          book.blurb,
          style = bodyStyle(11.sp, 500),
          color = palette.muted,
        )
      }
    }
  }
}

/** Monochrome barcode strip for the Listening Receipts slide and sheet. */
@Composable
internal fun ThermalBarcodeStrip(
  seed: Int,
  ink: Color,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier) {
    val count = 34
    val step = size.width / count
    for (i in 0 until count) {
      val barWidth = step * (if ((i * 7 + seed) % 3 == 0) 0.68f else 0.32f)
      drawRect(
        color = ink,
        topLeft = Offset(i * step, 0f),
        size = Size(barWidth, size.height),
      )
    }
  }
}

@Composable
internal fun ReceiptOrderBanner(
  orderNumber: String,
  categoryLabel: String,
  ink: Color,
  accent: Color,
) {
  Row(
    Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      "ECHO RECEIPT #$orderNumber",
      fontFamily = FontFamily.Monospace,
      fontWeight = FontWeight.Bold,
      fontSize = 11.sp,
      color = accent,
    )
    Text(
      categoryLabel.uppercase(),
      fontFamily = FontFamily.Monospace,
      fontWeight = FontWeight.Bold,
      fontSize = 11.sp,
      color = ink.copy(alpha = 0.78f),
    )
  }
}
