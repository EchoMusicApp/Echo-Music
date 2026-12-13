package com.music.echo.ui.screens.wrapped

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import echo.music.iad1tya.R
import echo.music.iad1tya.db.entities.Song
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

@Composable
internal fun Kicker(text: String, palette: WrappedPalette, clock: SlideClock, start: Int = 0) {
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
    Text(
      text,
      style = labelStyle(11.sp),
      color = palette.accent,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
internal fun Headline(
  lines: List<Pair<String, Boolean>>,
  palette: WrappedPalette,
  clock: SlideClock,
  start: Int = 150,
  size: TextUnit = 38.sp,
) {
  Column {
    lines.forEachIndexed { i, (text, italic) ->
      Text(
        text,
        style = if (italic) accentStyle(size) else displayStyle(size, 800),
        color = if (italic) palette.accent else palette.ink,
        modifier = Modifier.rise(clock, start + i * 120, distance = 28.dp),
      )
    }
  }
}

@Composable
internal fun Body(
  text: String,
  palette: WrappedPalette,
  clock: SlideClock,
  start: Int,
  size: TextUnit = 16.sp,
) {
  Text(
    text,
    style = bodyStyle(size, 500),
    color = palette.muted,
    modifier = Modifier.rise(clock, start),
  )
}

@Composable
internal fun BigNumber(
  value: Long,
  clock: SlideClock,
  start: Int,
  color: Color,
  modifier: Modifier = Modifier,
  maxSize: TextUnit = 112.sp,
) {
  BoxWithConstraints(modifier.fillMaxWidth()) {
    val digits = formatThousands(value).length.coerceAtLeast(1)
    val fit = (maxWidth.value / (digits * 0.58f)).sp
    val size = if (fit.value < maxSize.value) fit else maxSize
    CountUpText(value, clock, start, displayStyle(size, 900, -0.045f), color)
  }
}

@Composable
internal fun SlideColumn(
  scrollable: Boolean = true,
  content: @Composable ColumnScope.() -> Unit,
) {
  val baseModifier =
    Modifier.fillMaxSize().padding(start = 22.dp, end = 22.dp, top = 6.dp, bottom = 22.dp)
  val mod = if (scrollable) baseModifier.verticalScroll(rememberScrollState()) else baseModifier
  Column(
    mod,
    verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
  ) {
    content()
  }
}

@Composable
internal fun floatPhase(periodMs: Int = 4200, reduceMotion: Boolean = false): Float {
  if (reduceMotion) return 0f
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
internal fun ReceiptTriggerChip(
  label: String = "Monthly Receipt",
  palette: WrappedPalette,
  clock: SlideClock,
  start: Int = 1100,
  onClick: () -> Unit,
) {
  Row(
    Modifier.rise(clock, start)
      .clip(CircleShape)
      .background(palette.ink.copy(alpha = 0.12f))
      .border(1.dp, palette.accent.copy(alpha = 0.45f), CircleShape)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 14.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      painterResource(R.drawable.history),
      contentDescription = label,
      tint = palette.accent,
      modifier = Modifier.size(15.dp),
    )
    Spacer(Modifier.width(7.dp))
    Text(label, style = bodyStyle(12.sp, 700), color = palette.ink)
  }
}

// 1. INTRO TRACK — First song streamed in the wrapped year
@Composable
internal fun IntroTrackSlide(
  data: WrappedData,
  palette: WrappedPalette,
  isPlaying: Boolean,
  reduceMotion: Boolean,
  onPlayIntroTrack: () -> Unit,
  onStart: () -> Unit,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  val phase = floatPhase(reduceMotion = reduceMotion)
  val firstSong = data.introTrack

  Box(Modifier.fillMaxSize()) {
    Text(
      data.yearLabel,
      style = displayStyle(156.sp, 900, -0.06f),
      color = palette.ink.copy(alpha = 0.06f),
      maxLines = 1,
      softWrap = false,
      modifier =
        Modifier.align(Alignment.CenterEnd).offset(x = 34.dp, y = (-30).dp).graphicsLayer {
          val t = easeOutCubic(clock.beat(0, 1600))
          alpha = t
          translationX = (1f - t) * 100.dp.toPx()
        },
    )

    SlideColumn {
      Column {
        Kicker("ECHO WRAPPED  ·  ${data.yearLabel.uppercase()}", palette, clock)
        Spacer(Modifier.height(10.dp))
        Headline(
          listOf("Where your" to false, "sound" to true, "began." to false),
          palette,
          clock,
          size = 40.sp,
        )
      }

      val covers = (listOfNotNull(firstSong) + data.top5Songs).distinctBy { it.id }.take(3)
      Box(Modifier.fillMaxWidth().height(166.dp), contentAlignment = Alignment.Center) {
        val order = if (covers.size == 3) listOf(1, 2, 0) else covers.indices.toList()
        order.forEach { i ->
          val song = covers[i]
          val (x, rot) =
            when {
              covers.size == 1 -> 0.dp to -3f
              i == 0 -> 0.dp to -3f
              i == 1 -> (-76).dp to -13f
              else -> 76.dp to 12f
            }
          val delay = 420 + (if (i == 0) 2 else i - 1) * 130
          Box(
            Modifier.offset(x = x)
              .graphicsLayer {
                translationY = sin(phase + i * 1.7f) * 5.dp.toPx()
              }
              .pop(clock, delay, from = 0.35f, rotateFrom = rot * 2.5f, rotateTo = rot),
          ) {
            CardImage(
              song.thumbnailUrl,
              RoundedCornerShape(14.dp),
              R.drawable.music_note,
              palette.ink,
              palette.glowA,
              Modifier.size(if (i == 0) 144.dp else 112.dp)
                .shadow(22.dp, RoundedCornerShape(14.dp)),
            )
          }
        }
      }

      if (firstSong != null) {
        Row(
          Modifier.fillMaxWidth()
            .rise(clock, 820)
            .clip(RoundedCornerShape(20.dp))
            .background(palette.ink.copy(alpha = 0.1f))
            .border(1.dp, palette.accent.copy(alpha = 0.42f), RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = onPlayIntroTrack)
            .padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          CardImage(
            firstSong.thumbnailUrl,
            RoundedCornerShape(12.dp),
            R.drawable.music_note,
            palette.ink,
            palette.glowA,
            Modifier.size(54.dp),
          )
          Spacer(Modifier.width(12.dp))
          Column(Modifier.weight(1f)) {
            Text(
              data.introTrackDateLabel?.let { "FIRST STREAMED · ${it.uppercase()}" }
                ?: "FIRST STREAMED TRACK",
              style = labelStyle(9.5.sp, 900),
              color = palette.accent,
            )
            Text(
              firstSong.title,
              style = bodyStyle(15.sp, 800),
              color = palette.ink,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              firstSong.artistsText,
              style = bodyStyle(12.sp, 500),
              color = palette.muted,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Spacer(Modifier.width(8.dp))
          EqualizerBars(palette.accent, isPlaying)
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.rise(clock, 1020),
        ) {
          StatPill(data.totalMinutes, "min", palette, clock, 1060)
          StatPill(data.uniqueSongsCount.toLong(), "songs", palette, clock, 1140)
          StatPill(data.uniqueArtistsCount.toLong(), "artists", palette, clock, 1220)
        }
        val pulse = if (reduceMotion) 1f else 1f + 0.02f * sin(phase * 2)
        Row(
          Modifier.fillMaxWidth()
            .height(52.dp)
            .rise(clock, 1250)
            .graphicsLayer {
              scaleX = pulse
              scaleY = pulse
            }
            .clip(CircleShape)
            .background(palette.accent)
            .clickable(role = Role.Button, onClick = onStart),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Start your replay", style = bodyStyle(15.sp, 800), color = palette.base)
          Spacer(Modifier.width(10.dp))
          Icon(
            painterResource(R.drawable.arrow_forward),
            contentDescription = "Start Wrapped",
            tint = palette.base,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

@Composable
internal fun StatPill(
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

// 2. TOTAL MINUTES LISTENED
@Composable
internal fun MinutesSlide(data: WrappedData, palette: WrappedPalette, reduceMotion: Boolean) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  val hours = data.totalMinutes / 60.0
  SlideColumn {
    Column {
      Kicker("TOTAL LISTENING TIME", palette, clock)
      Spacer(Modifier.height(14.dp))
      BigNumber(
        data.totalMinutes,
        clock,
        220,
        palette.ink,
        maxSize = 104.sp,
        modifier = Modifier.rise(clock, 180, distance = 36.dp),
      )
      Text(
        "minutes",
        style = accentStyle(36.sp),
        color = palette.accent,
        modifier = Modifier.offset(y = (-8).dp).rise(clock, 600),
      )
    }

    Waveform(palette, clock, reduceMotion, Modifier.fillMaxWidth().height(84.dp))

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      val summaryCopy =
        if (data.isLowListeningUser) {
          "Every minute counts — ${String.format(java.util.Locale.US, "%.1f", hours)} hours logged so far. Keep tuning in to watch your story grow."
        } else {
          "That's ${String.format(java.util.Locale.US, "%.1f", hours)} hours across ${data.activeDaysCount.coerceAtLeast(1)} active days in ${data.yearLabel}."
        }
      Body(summaryCopy, palette, clock, 920, size = 16.sp)

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Tile(Modifier.weight(1f).slideIn(clock, 1100, distance = (-36).dp), palette) {
          CountUpText(
            data.longestStreakDays.toLong().coerceAtLeast(1L),
            clock,
            1150,
            displayStyle(26.sp, 800),
            palette.ink,
            duration = 900,
          )
          Text("day streak", style = bodyStyle(12.sp, 600), color = palette.muted)
        }
        Tile(Modifier.weight(1f).slideIn(clock, 1220, distance = 36.dp), palette) {
          Text(
            data.peakMonthLabel,
            style = displayStyle(24.sp, 800),
            color = palette.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text("peak month", style = bodyStyle(12.sp, 600), color = palette.muted)
        }
      }

      Row(
        Modifier.fillMaxWidth()
          .rise(clock, 1340)
          .clip(RoundedCornerShape(18.dp))
          .background(palette.ink.copy(alpha = 0.08f))
          .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          painterResource(R.drawable.bedtime),
          contentDescription = null,
          tint = palette.accent,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
          data.peakTimeOfDayLabel,
          style = bodyStyle(13.sp, 700),
          color = palette.ink,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
internal fun Tile(modifier: Modifier, palette: WrappedPalette, content: @Composable () -> Unit) {
  Column(
    modifier
      .clip(RoundedCornerShape(20.dp))
      .background(palette.ink.copy(alpha = 0.08f))
      .border(1.dp, palette.ink.copy(alpha = 0.1f), RoundedCornerShape(20.dp))
      .padding(14.dp),
  ) {
    content()
  }
}

@Composable
internal fun Waveform(
  palette: WrappedPalette,
  clock: SlideClock,
  reduceMotion: Boolean,
  modifier: Modifier,
) {
  val phase = floatPhase(2600, reduceMotion)
  val seeds = remember { List(36) { Random(it * 31 + 7).nextFloat() } }
  Canvas(modifier) {
    if (size.width <= 1f || size.height <= 1f) return@Canvas
    val gap = size.width / seeds.size
    val barW = (gap * 0.52f).coerceAtLeast(2f)
    seeds.forEachIndexed { i, seed ->
      val grow = easeOutCubic(clock.beat(520 + i * 18, 450))
      val wave = 0.55f + 0.45f * sin(phase * 2 + i * 0.45f + seed * 3f)
      val h = (size.height * (0.18f + 0.82f * seed * wave) * grow).coerceAtLeast(2.dp.toPx())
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

// 3. LISTENING AGE — Issue #1006 + returning-user guess-before-reveal
@Composable
internal fun ListeningAgeSlide(
  data: WrappedData,
  palette: WrappedPalette,
  guessEvaluation: ListeningAgeGuessEvaluation?,
  revealed: Boolean,
  reduceMotion: Boolean,
  onSubmitGuess: (ListeningAgeGuess) -> Unit,
  onSkipGuessReveal: () -> Unit,
) {
  val ageInfo = data.listeningAge
  val isReturningWithHistory = ageInfo.previousAge != null
  val showGuessPrompt = isReturningWithHistory && !revealed && guessEvaluation == null
  val clock = rememberSlideClock(reduceMotion = reduceMotion)

  SlideColumn {
    Kicker("LISTENING AGE  ·  ${ageInfo.eraLabel.uppercase()}", palette, clock)

    if (showGuessPrompt) {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Headline(
          listOf("Think back to" to false, "${ageInfo.previousYearLabel ?: "last year"}." to true),
          palette,
          clock,
          size = 36.sp,
        )
        Body(
          "Your Listening Age was ${ageInfo.previousAge}. Before we unlock ${data.yearLabel}, how do you think your taste shifted?",
          palette,
          clock,
          350,
          size = 16.sp,
        )
      }

      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val options =
          listOf(
            Triple(ListeningAgeGuess.OLDER, "Older", "Leaned deeper into vintage classics"),
            Triple(
              ListeningAgeGuess.SAME,
              "About the same",
              "Stayed within ±2 years of ${ageInfo.previousAge}",
            ),
            Triple(ListeningAgeGuess.YOUNGER, "Younger", "Chased newer & fresher releases"),
          )
        options.forEachIndexed { idx, (guess, title, sub) ->
          Row(
            Modifier.fillMaxWidth()
              .rise(clock, 500 + idx * 90)
              .clip(RoundedCornerShape(18.dp))
              .background(palette.ink.copy(alpha = 0.1f))
              .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
              .clickable(role = Role.Button) { onSubmitGuess(guess) }
              .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(Modifier.weight(1f)) {
              Text(title, style = bodyStyle(16.sp, 800), color = palette.ink)
              Text(sub, style = bodyStyle(12.sp, 500), color = palette.muted)
            }
            Icon(
              painterResource(R.drawable.arrow_forward),
              contentDescription = null,
              tint = palette.accent,
              modifier = Modifier.size(18.dp),
            )
          }
        }
        Row(
          Modifier.fillMaxWidth()
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onSkipGuessReveal)
            .padding(vertical = 8.dp),
          horizontalArrangement = Arrangement.Center,
        ) {
          Text("Skip & reveal age", style = bodyStyle(13.sp, 700), color = palette.muted)
        }
      }
    } else {
      val revealClock = rememberSlideClock(reduceMotion = reduceMotion)
      Column {
        if (guessEvaluation != null) {
          Row(
            Modifier.clip(CircleShape)
              .background(palette.accent.copy(alpha = 0.18f))
              .border(1.dp, palette.accent, CircleShape)
              .padding(horizontal = 12.dp, vertical = 6.dp),
          ) {
            Text(
              "${guessEvaluation.headline} · ${guessEvaluation.detail}",
              style = bodyStyle(12.sp, 700),
              color = palette.ink,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Spacer(Modifier.height(10.dp))
        }
        Text("Your Listening Age is", style = bodyStyle(18.sp, 700), color = palette.muted)
        BigNumber(
          ageInfo.age.toLong(),
          revealClock,
          120,
          palette.ink,
          maxSize = 112.sp,
        )
        Text(
          "years old  ·  ${ageInfo.eraLabel} peak",
          style = accentStyle(24.sp),
          color = palette.accent,
        )
      }

      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ageInfo.decadeBreakdown.take(4).forEachIndexed { idx, bucket ->
          Meter(
            name = "${bucket.decadeLabel} releases",
            ratio = (bucket.sharePercent / 100f).coerceIn(0.05f, 1f),
            palette = palette,
            clock = revealClock,
            start = 420 + idx * 120,
          )
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Body(ageInfo.ageInsight, palette, revealClock, 860, size = 15.sp)
        Text(
          if (ageInfo.isEstimatedFromFallback) {
            "Estimated from genre eras because release years were unavailable offline."
          } else {
            "Weighted across ${ageInfo.tracksWithYearCount} tracks (avg release: ${ageInfo.weightedReleaseYear})."
          },
          style = bodyStyle(11.sp, 500),
          color = palette.muted.copy(alpha = 0.8f),
        )
      }
    }
  }
}

// 4. SOUND STATUS — One of six Spotify-like statuses + custom illustration
@Composable
internal fun SoundStatusSlide(
  data: WrappedData,
  palette: WrappedPalette,
  reduceMotion: Boolean,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  val status = data.soundStatus
  SlideColumn {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.weight(1f)) { Kicker("YOUR SOUND STATUS", palette, clock) }
      Box(
        Modifier.rise(clock, 180)
          .clip(CircleShape)
          .background(palette.accent.copy(alpha = 0.18f))
          .padding(horizontal = 10.dp, vertical = 4.dp),
      ) {
        Text(status.type.badgeLabel, style = labelStyle(9.sp, 900), color = palette.accent)
      }
    }

    Box(Modifier.fillMaxWidth().height(168.dp), contentAlignment = Alignment.Center) {
      SoundStatusIllustration(
        type = status.type,
        palette = palette,
        clock = clock,
        reduceMotion = reduceMotion,
        modifier = Modifier.size(164.dp),
      )
    }

    Column {
      Text(
        status.headline,
        style = displayStyle(34.sp, 900, -0.04f),
        color = palette.ink,
        modifier = Modifier.rise(clock, 520, distance = 28.dp),
      )
      Spacer(Modifier.height(4.dp))
      Text(
        status.description,
        style = accentStyle(20.sp),
        color = palette.accent,
        modifier = Modifier.rise(clock, 640),
      )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      status.traits.forEachIndexed { idx, trait ->
        Meter(
          name = trait.label,
          ratio = (trait.percent / 100f).coerceIn(0.1f, 1f),
          palette = palette,
          clock = clock,
          start = 820 + idx * 110,
        )
      }
      Spacer(Modifier.height(2.dp))
      Body(status.reasonLine, palette, clock, 1200, size = 14.sp)
    }
  }
}

// 5. GENRE STATS — Total genres explored + interactive Top 5 tap-to-sample
@Composable
internal fun GenreStatsSlide(
  data: WrappedData,
  palette: WrappedPalette,
  samplingGenre: String?,
  samplingTrackLabel: String?,
  isPlaying: Boolean,
  reduceMotion: Boolean,
  onSampleGenre: (WrappedGenreItem) -> Unit,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  SlideColumn {
    Column {
      Kicker("SONIC PALETTE", palette, clock)
      Spacer(Modifier.height(8.dp))
      Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.rise(clock, 180)) {
        CountUpText(
          data.totalGenresCount.toLong().coerceAtLeast(1L),
          clock,
          200,
          displayStyle(56.sp, 900, -0.04f),
          palette.ink,
        )
        Spacer(Modifier.width(10.dp))
        Text(
          "genres explored",
          style = accentStyle(22.sp),
          color = palette.accent,
          modifier = Modifier.padding(bottom = 8.dp),
        )
      }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      data.top5Genres.take(5).forEachIndexed { index, genre ->
        val isActive = samplingGenre == genre.name && isPlaying
        Row(
          Modifier.fillMaxWidth()
            .slideIn(clock, 420 + index * 90, distance = if (index % 2 == 0) (-40).dp else 40.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
              if (isActive) palette.accent.copy(alpha = 0.22f)
              else palette.ink.copy(alpha = if (index == 0) 0.13f else 0.08f),
            )
            .border(
              1.dp,
              if (isActive) palette.accent else palette.ink.copy(alpha = 0.12f),
              RoundedCornerShape(16.dp),
            )
            .clickable(role = Role.Button) { onSampleGenre(genre) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            "${index + 1}",
            style = displayStyle(22.sp, 900),
            color = if (index == 0 || isActive) palette.accent else palette.muted,
            modifier = Modifier.width(26.dp),
          )
          Column(Modifier.weight(1f)) {
            Text(
              genre.name,
              style = bodyStyle(15.sp, 800),
              color = palette.ink,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              genre.sampleSong?.let { "Tap to sample · ${it.title}" }
                ?: "Tap to sample ${genre.name}",
              style = bodyStyle(11.sp, 500),
              color = palette.muted,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Text(
            "${genre.sharePercent}%",
            style = displayStyle(15.sp, 800),
            color = palette.accent,
          )
          Spacer(Modifier.width(10.dp))
          if (isActive) {
            EqualizerBars(palette.accent, isPlaying = true)
          } else {
            Icon(
              painterResource(R.drawable.play),
              contentDescription = "Sample ${genre.name}",
              tint = palette.ink,
              modifier = Modifier.size(16.dp),
            )
          }
        }
      }
    }

    AnimatedVisibility(
      visible = samplingGenre != null && samplingTrackLabel != null,
      enter = fadeIn(),
      exit = fadeOut(),
    ) {
      Row(
        Modifier.fillMaxWidth()
          .clip(CircleShape)
          .background(palette.accent)
          .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        EqualizerBars(palette.base, isPlaying = isPlaying)
        Spacer(Modifier.width(8.dp))
        Text(
          "Sampling ${samplingGenre.orEmpty()}: ${samplingTrackLabel.orEmpty()}",
          style = bodyStyle(12.sp, 700),
          color = palette.base,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    if (samplingGenre == null) {
      Body(
        "Tap any genre card to hear its signature track from your mix.",
        palette,
        clock,
        1000,
        size = 13.sp,
      )
    }
  }
}

// 6. SONG STATS — Total songs, Top 5 Songs, Save/Open playlist, Receipts drill-down
@Composable
internal fun SongStatsSlide(
  data: WrappedData,
  palette: WrappedPalette,
  isSaving: Boolean,
  isSaved: Boolean,
  reduceMotion: Boolean,
  onSampleSong: (Song) -> Unit,
  onSaveOrOpenPlaylist: () -> Unit,
  onOpenReceipt: () -> Unit,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  val songs = data.top5Songs.take(5)
  SlideColumn {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Kicker("HEAVY ROTATION", palette, clock)
        Spacer(Modifier.height(6.dp))
        Headline(
          listOf("${data.uniqueSongsCount} tracks," to false, "top 5 on lock." to true),
          palette,
          clock,
          size = 32.sp,
        )
      }
      ReceiptTriggerChip("Receipts", palette, clock, 700, onOpenReceipt)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      songs.forEachIndexed { index, song ->
        val stat = data.top5SongsStats.firstOrNull { it.id == song.id }
        val plays = stat?.songCountListened ?: 0
        val mins = (stat?.timeListened ?: 0L) / 60_000L
        val subLine = buildString {
          append(song.artistsText)
          if (plays > 0) append("  ·  $plays plays")
          if (mins > 0) append("  ·  ${mins}m")
        }
        val start = 400 + (songs.size - 1 - index) * 140
        RankRow(
          rank = index + 1,
          title = song.title,
          subtitle = subLine,
          url = song.thumbnailUrl,
          circle = false,
          highlight = index == 0,
          palette = palette,
          onClick = { onSampleSong(song) },
          modifier =
            if (index == 0) Modifier.pop(clock, start, from = 0.85f)
            else Modifier.slideIn(clock, start, distance = 56.dp),
        )
      }
    }

    Row(
      Modifier.fillMaxWidth()
        .height(48.dp)
        .rise(clock, 1200)
        .clip(CircleShape)
        .background(if (isSaved) palette.ink.copy(alpha = 0.14f) else palette.accent)
        .border(
          1.dp,
          if (isSaved) palette.accent else Color.Transparent,
          CircleShape,
        )
        .clickable(enabled = !isSaving, role = Role.Button, onClick = onSaveOrOpenPlaylist)
        .padding(horizontal = 16.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (isSaving) {
        CircularProgressIndicator(
          color = palette.base,
          strokeWidth = 2.dp,
          modifier = Modifier.size(16.dp),
        )
      } else {
        Icon(
          painterResource(if (isSaved) R.drawable.playlist_play else R.drawable.playlist_add),
          contentDescription = null,
          tint = if (isSaved) palette.accent else palette.base,
          modifier = Modifier.size(18.dp),
        )
      }
      Spacer(Modifier.width(8.dp))
      Text(
        if (isSaved) "Open 'My Top Songs ${data.yearLabel}'"
        else "Save 'My Top Songs ${data.yearLabel}' Playlist",
        style = bodyStyle(13.sp, 800),
        color = if (isSaved) palette.ink else palette.base,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

// 7. TOP SONG JOURNEY — Closer look at top 3 songs, play counts, first discovery date
@Composable
internal fun TopSongJourneySlide(
  data: WrappedData,
  palette: WrappedPalette,
  isPlaying: Boolean,
  reduceMotion: Boolean,
  onSampleSong: (Song) -> Unit,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  val journeys = data.top3SongJourneys.take(3)
  val topJourney = journeys.firstOrNull()
  val spin =
    if (reduceMotion || !isPlaying) 0f
    else {
      val spinT = rememberInfiniteTransition(label = "vinyl")
      val s by
        spinT.animateFloat(
          0f,
          360f,
          infiniteRepeatable(tween(5200, easing = LinearEasing)),
          label = "spin",
        )
      s
    }

  SlideColumn {
    Kicker("TOP SONG JOURNEY", palette, clock)

    if (topJourney != null) {
      Box(Modifier.fillMaxWidth().height(168.dp), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        Vinyl(
          url = topJourney.song.thumbnailUrl,
          palette = palette,
          modifier =
            Modifier.size(146.dp).graphicsLayer {
              val t = easeOutCubic(clock.beat(520, 750))
              translationX = with(density) { t * 50.dp.toPx() }
              alpha = clock.beat(420, 220)
              rotationZ = spin
            },
        )
        CardImage(
          topJourney.song.thumbnailUrl,
          RoundedCornerShape(14.dp),
          R.drawable.music_note,
          palette.ink,
          palette.glowA,
          Modifier.offset(x = (-24).dp)
            .size(152.dp)
            .pop(clock, 180, from = 0.65f, rotateFrom = -12f, rotateTo = -4f)
            .shadow(24.dp, RoundedCornerShape(14.dp))
            .clickable { onSampleSong(topJourney.song) },
        )
      }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      journeys.forEachIndexed { idx, item ->
        Row(
          Modifier.fillMaxWidth()
            .rise(clock, 560 + idx * 140)
            .clip(RoundedCornerShape(18.dp))
            .background(palette.ink.copy(alpha = if (idx == 0) 0.14f else 0.08f))
            .border(
              1.dp,
              if (idx == 0) palette.accent.copy(alpha = 0.55f) else palette.ink.copy(alpha = 0.1f),
              RoundedCornerShape(18.dp),
            )
            .clickable { onSampleSong(item.song) }
            .padding(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            "#${item.rank}",
            style = displayStyle(22.sp, 900),
            color = if (idx == 0) palette.accent else palette.muted,
            modifier = Modifier.width(34.dp),
          )
          CardImage(
            item.song.thumbnailUrl,
            RoundedCornerShape(10.dp),
            R.drawable.music_note,
            palette.ink,
            palette.glowA,
            Modifier.size(46.dp),
          )
          Spacer(Modifier.width(10.dp))
          Column(Modifier.weight(1f)) {
            Text(
              item.song.title,
              style = bodyStyle(14.sp, 800),
              color = palette.ink,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              "${item.playCount} plays · ${item.minutesListened}m · Peaked in ${item.peakMonthLabel}",
              style = bodyStyle(11.sp, 600),
              color = palette.accent,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              "First discovered ${item.discoveredDateLabel}",
              style = bodyStyle(11.sp, 500),
              color = palette.muted,
            )
          }
        }
      }
    }
  }
}

// 8. ALBUM STATS — Total albums, Top 5 Albums, flippable Top Album Crate
@Composable
internal fun AlbumStatsSlide(
  data: WrappedData,
  palette: WrappedPalette,
  reduceMotion: Boolean,
  onOpenReceipt: () -> Unit,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  var crateFlipped by remember { mutableStateOf(false) }

  SlideColumn {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Kicker("ALBUMS ON SPIN", palette, clock)
        Spacer(Modifier.height(4.dp))
        Text(
          "${data.uniqueAlbumsCount} albums explored",
          style = displayStyle(28.sp, 900, -0.03f),
          color = palette.ink,
        )
      }
      ReceiptTriggerChip("Receipts", palette, clock, 500, onOpenReceipt)
    }

    val crate = data.topAlbumCrate
    if (crate != null) {
      AlbumCrate3D(
        crate = crate,
        palette = palette,
        clock = clock,
        flipped = crateFlipped,
        reduceMotion = reduceMotion,
        onToggleFlip = { crateFlipped = !crateFlipped },
        modifier = Modifier.fillMaxWidth().height(236.dp).rise(clock, 260),
      )
      Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          painterResource(R.drawable.refresh),
          contentDescription = null,
          tint = palette.accent,
          modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
          if (crateFlipped) "Tap crate to flip front"
          else "Tap Top Album Crate to flip for tracklist",
          style = bodyStyle(11.sp, 700),
          color = palette.accent,
        )
      }
    } else {
      Box(
        Modifier.fillMaxWidth()
          .clip(RoundedCornerShape(20.dp))
          .background(palette.ink.copy(alpha = 0.08f))
          .padding(18.dp),
      ) {
        Body(
          "You mostly jammed singles this cycle — spin full albums to unlock your crate!",
          palette,
          clock,
          300,
          size = 14.sp,
        )
      }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      data.top5AlbumEntries.take(5).forEachIndexed { idx, entry ->
        RankRow(
          rank = idx + 1,
          title = entry.album.title,
          subtitle =
            "${entry.playCount} track plays · ${entry.minutesListened}m" +
              (entry.album.album.year?.let { " · $it" } ?: ""),
          url = entry.album.thumbnailUrl,
          circle = false,
          highlight = idx == 0,
          palette = palette,
          modifier = Modifier.slideIn(clock, 640 + idx * 80, distance = 44.dp),
        )
      }
    }
  }
}

// 9. TOP PLAYLISTS — User mixes & curated playlists on repeat + Receipts
@Composable
internal fun TopPlaylistsSlide(
  data: WrappedData,
  palette: WrappedPalette,
  reduceMotion: Boolean,
  onOpenPlaylist: (WrappedPlaylistEntry) -> Unit,
  onOpenReceipt: () -> Unit,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  val playlists = data.top5Playlists.take(5)

  SlideColumn {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Kicker("MIXES & PLAYLISTS", palette, clock)
        Spacer(Modifier.height(4.dp))
        Headline(
          listOf("Your top" to false, "playlists." to true),
          palette,
          clock,
          size = 34.sp,
        )
      }
      ReceiptTriggerChip("Receipts", palette, clock, 500, onOpenReceipt)
    }

    if (playlists.isEmpty()) {
      Box(
        Modifier.fillMaxWidth()
          .rise(clock, 320)
          .clip(RoundedCornerShape(22.dp))
          .background(palette.ink.copy(alpha = 0.08f))
          .border(1.dp, palette.ink.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
          .padding(20.dp),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("No saved playlists spun yet", style = displayStyle(20.sp, 800), color = palette.ink)
          Text(
            "Save or build mixes in your library — Spinn will track every replay right here next Wrapped.",
            style = bodyStyle(14.sp),
            color = palette.muted,
          )
        }
      }
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        playlists.forEachIndexed { idx, pl ->
          val tag = if (pl.isUserMix) "Your Mix" else "Curated Playlist"
          val sub =
            if (pl.playCount > 0) {
              "$tag · ${pl.playCount} plays of tracks in mix · ${pl.minutesListened}m"
            } else {
              "$tag · ${pl.songCount} tracks"
            }
          RankRow(
            rank = idx + 1,
            title = pl.name,
            subtitle = sub,
            url = pl.thumbnailUrl,
            circle = false,
            highlight = idx == 0,
            palette = palette,
            onClick = { onOpenPlaylist(pl) },
            modifier = Modifier.slideIn(clock, 420 + idx * 100, distance = (-50).dp),
          )
        }
      }
    }

    Body(
      if (playlists.isNotEmpty()) {
        "Attributed from plays of tracks currently in these playlists · tap any to sample or open."
      } else {
        "You can save 'My Top Songs ${data.yearLabel}' directly from Song Stats or the final poster."
      },
      palette,
      clock,
      1000,
      size = 13.sp,
    )
  }
}

@Composable
internal fun RankRow(
  rank: Int,
  title: String,
  subtitle: String,
  url: String?,
  circle: Boolean,
  highlight: Boolean,
  palette: WrappedPalette,
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
) {
  Row(
    modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(16.dp))
      .background(
        if (highlight) palette.ink.copy(alpha = 0.14f) else palette.ink.copy(alpha = 0.05f),
      )
      .then(
        if (highlight)
          Modifier.border(1.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
        else Modifier,
      )
      .then(
        if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick)
        else Modifier,
      )
      .padding(horizontal = 10.dp, vertical = if (highlight) 9.dp else 6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      "$rank",
      style = displayStyle(if (highlight) 26.sp else 20.sp, 900),
      color = if (highlight) palette.accent else palette.ink.copy(alpha = 0.55f),
      modifier = Modifier.width(30.dp),
      textAlign = TextAlign.Center,
    )
    Spacer(Modifier.width(8.dp))
    CardImage(
      url,
      if (circle) CircleShape else RoundedCornerShape(9.dp),
      if (circle) R.drawable.person else R.drawable.music_note,
      palette.ink,
      palette.ink.copy(alpha = 0.1f),
      Modifier.size(if (highlight) 50.dp else 42.dp),
    )
    Spacer(Modifier.width(10.dp))
    Column(Modifier.weight(1f)) {
      Text(
        title,
        style = bodyStyle(if (highlight) 15.sp else 14.sp, 800),
        color = palette.ink,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        subtitle,
        style = bodyStyle(11.5.sp, 500),
        color = palette.muted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
internal fun Vinyl(url: String?, palette: WrappedPalette, modifier: Modifier) {
  Box(modifier, contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) {
      drawCircle(Color(0xFF0B0B0D))
      val grooves = 12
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
internal fun EqualizerBars(color: Color, isPlaying: Boolean) {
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
internal fun Meter(
  name: String,
  ratio: Float,
  palette: WrappedPalette,
  clock: SlideClock,
  start: Int,
) {
  val t = easeOutExpo(clock.beat(start, 1000))
  Column(Modifier.rise(clock, (start - 80).coerceAtLeast(0))) {
    Row(Modifier.fillMaxWidth()) {
      Text(name, style = bodyStyle(12.sp, 700), color = palette.ink, modifier = Modifier.weight(1f))
      Text(
        "${(ratio * 100 * t).toInt()}%",
        style = displayStyle(12.sp, 800, 0f),
        color = palette.ink,
      )
    }
    Spacer(Modifier.height(4.dp))
    Box(
      Modifier.fillMaxWidth()
        .height(7.dp)
        .clip(CircleShape)
        .background(palette.ink.copy(alpha = 0.12f)),
    ) {
      Box(
        Modifier.fillMaxHeight()
          .fillMaxWidth((ratio * t).coerceAtLeast(0.015f))
          .clip(CircleShape)
          .background(Brush.horizontalGradient(listOf(palette.glowB, palette.accent))),
      )
    }
  }
}
