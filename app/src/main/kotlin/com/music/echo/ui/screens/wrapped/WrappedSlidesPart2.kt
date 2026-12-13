package com.music.echo.ui.screens.wrapped

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import echo.music.iad1tya.R
import kotlin.math.absoluteValue
import kotlin.math.max
import kotlin.math.sin

// 10. PODCAST STATS — Total podcast minutes and top shows/episodes + Receipts
@Composable
internal fun PodcastStatsSlide(
  data: WrappedData,
  palette: WrappedPalette,
  reduceMotion: Boolean,
  onOpenShow: (WrappedPodcastEntry) -> Unit,
  onOpenReceipt: () -> Unit,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  SlideColumn {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Kicker("PODCASTS & STORIES", palette, clock)
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.rise(clock, 180)) {
          CountUpText(
            data.totalPodcastMinutes,
            clock,
            200,
            displayStyle(52.sp, 900, -0.04f),
            palette.ink,
          )
          Spacer(Modifier.width(8.dp))
          Text(
            "min progress",
            style = accentStyle(22.sp),
            color = palette.accent,
            modifier = Modifier.padding(bottom = 8.dp),
          )
        }
      }
      ReceiptTriggerChip("Receipts", palette, clock, 500, onOpenReceipt)
    }

    if (data.topPodcasts.isEmpty()) {
      Column(
        Modifier.fillMaxWidth()
          .rise(clock, 420)
          .clip(RoundedCornerShape(22.dp))
          .background(palette.ink.copy(alpha = 0.08f))
          .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
          .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          painterResource(R.drawable.radio),
          contentDescription = null,
          tint = palette.accent,
          modifier = Modifier.size(34.dp),
        )
        Text(
          "All music, zero episodes — yet",
          style = displayStyle(22.sp, 800),
          color = palette.ink,
        )
        Text(
          "You kept every minute focused on music tracks this year. Open Podcasts in your Library anytime to start logging shows and hosts here.",
          style = bodyStyle(14.sp),
          color = palette.muted,
        )
      }
    } else {
      Body(
        "Cumulative episode progress updated in ${data.yearLabel} across ${data.totalPodcastEpisodes} ${if (data.totalPodcastEpisodes == 1) "episode" else "episodes"}.",
        palette,
        clock,
        360,
        size = 14.sp,
      )
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        data.topPodcasts.take(5).forEachIndexed { idx, pod ->
          val sub =
            "${pod.minutesListened}m progress · ${pod.episodeCount} ${if (pod.episodeCount == 1) "episode" else "episodes"}" +
              if (pod.completedEpisodes > 0) " (${pod.completedEpisodes} finished)" else ""
          RankRow(
            rank = idx + 1,
            title = pod.showName,
            subtitle = sub,
            url = pod.thumbnailUrl,
            circle = false,
            highlight = idx == 0,
            palette = palette,
            onClick = { onOpenShow(pod) },
            modifier = Modifier.slideIn(clock, 480 + idx * 90, distance = 50.dp),
          )
        }
      }
    }
  }
}

// 11. ARTIST STATS — Total artists, discovery count, Top 5 Artists w/ real stats + Receipts
@Composable
internal fun ArtistStatsSlide(
  data: WrappedData,
  palette: WrappedPalette,
  reduceMotion: Boolean,
  onOpenReceipt: () -> Unit,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  val entries = data.top5ArtistEntries
  val artists = data.top5Artists.take(5)

  SlideColumn {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Kicker("CREATOR CIRCLE", palette, clock)
        Spacer(Modifier.height(4.dp))
        Headline(
          listOf("${data.uniqueArtistsCount} artists" to false, "in your orbit." to true),
          palette,
          clock,
          size = 32.sp,
        )
      }
      ReceiptTriggerChip("Receipts", palette, clock, 500, onOpenReceipt)
    }

    if (artists.isNotEmpty()) {
      Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val step = 46.dp
        Box(Modifier.width(step * (artists.size - 1).coerceAtLeast(0) + 70.dp).height(70.dp)) {
          artists.indices.reversed().forEach { i ->
            CardImage(
              data.imageFor(artists[i]),
              CircleShape,
              R.drawable.person,
              palette.ink,
              palette.glowA,
              Modifier.align(Alignment.CenterStart)
                .offset(x = step * i + if (i == 0) 0.dp else 6.dp)
                .size(if (i == 0) 70.dp else 56.dp)
                .pop(clock, 320 + i * 90, from = 0.25f)
                .border(2.5.dp, palette.base, CircleShape),
            )
          }
        }
      }
    }

    if (entries.isNotEmpty()) {
      Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        entries.take(5).forEachIndexed { index, entry ->
          val sub =
            "${entry.playCount} plays · ${entry.minutesListened}m · ${entry.fanPercentileLabel}"
          RankRow(
            rank = index + 1,
            title = entry.artist.title,
            subtitle = sub,
            url = data.imageFor(entry.artist),
            circle = true,
            highlight = index == 0,
            palette = palette,
            modifier = Modifier.slideIn(clock, 560 + index * 90, distance = (-52).dp),
          )
        }
      }
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        artists.forEachIndexed { index, artist ->
          RankRow(
            rank = index + 1,
            title = artist.title,
            subtitle = "${artist.songCount} plays",
            url = data.imageFor(artist),
            circle = true,
            highlight = index == 0,
            palette = palette,
            modifier = Modifier.slideIn(clock, 560 + index * 90, distance = (-52).dp),
          )
        }
      }
    }

    Body(
      if (data.newArtistsDiscoveredCount > 0) {
        "Including ${data.newArtistsDiscoveredCount} artists you first discovered in ${data.yearLabel}."
      } else {
        "Real listening minutes & plays for the voices that defined your year."
      },
      palette,
      clock,
      1050,
      size = 13.sp,
    )
  }
}

// 12. TOP ARTIST TRADING CARDS — Interactive swipeable & shareable collectible cards
@Composable
internal fun ArtistTradingCardsSlide(
  data: WrappedData,
  palette: WrappedPalette,
  reduceMotion: Boolean,
  onShareTradingCard: (Int) -> Unit,
  onActiveCardChanged: (Int) -> Unit = {},
  onSampleSignatureSong: (String, String) -> Unit,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  val cards = data.tradingCards
  val pagerState = rememberPagerState(pageCount = { max(cards.size, 1) })
  LaunchedEffect(pagerState.currentPage) { onActiveCardChanged(pagerState.currentPage) }

  SlideColumn(scrollable = false) {
    Column {
      Kicker("TRADING CARDS", palette, clock)
      Spacer(Modifier.height(4.dp))
      Text(
        "Swipe & share your Top Artist cards",
        style = bodyStyle(14.sp, 600),
        color = palette.muted,
      )
    }

    if (cards.isEmpty()) {
      Box(
        Modifier.fillMaxWidth()
          .weight(1f)
          .clip(RoundedCornerShape(24.dp))
          .background(palette.ink.copy(alpha = 0.08f))
          .padding(24.dp),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          "Stream more artists to mint your collectible Wrapped Trading Cards.",
          style = bodyStyle(15.sp),
          color = palette.muted,
          textAlign = TextAlign.Center,
        )
      }
    } else {
      HorizontalPager(
        state = pagerState,
        contentPadding = PaddingValues(horizontal = 14.dp),
        pageSpacing = 12.dp,
        modifier = Modifier.weight(1f).fillMaxWidth(),
      ) { page ->
        val card = cards[page]
        ArtistTradingCardView(
          card = card,
          yearLabel = data.yearLabel,
          palette = palette,
          reduceMotion = reduceMotion,
          onTapSample = {
            card.signatureTrackId?.let { id ->
              onSampleSignatureSong(id, card.signatureTrackTitle)
            }
          },
          modifier =
            Modifier.fillMaxSize().graphicsLayer {
              val offset = (pagerState.currentPage - page + pagerState.currentPageOffsetFraction)
              val dist = offset.absoluteValue.coerceIn(0f, 1f)
              val s = lerpF(1f, 0.92f, dist)
              scaleX = s
              scaleY = s
              alpha = lerpF(1f, 0.65f, dist)
            },
        )
      }

      Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        cards.indices.forEach { i ->
          val active = i == pagerState.currentPage
          Box(
            Modifier.padding(horizontal = 3.dp)
              .height(6.dp)
              .width(if (active) 20.dp else 6.dp)
              .clip(CircleShape)
              .background(if (active) palette.accent else palette.ink.copy(alpha = 0.3f)),
          )
        }
      }

      val activeCard = cards[pagerState.currentPage]
      Row(
        Modifier.fillMaxWidth()
          .height(48.dp)
          .clip(CircleShape)
          .background(palette.accent)
          .clickable(role = Role.Button) {
            onShareTradingCard(pagerState.currentPage)
          },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          painterResource(R.drawable.share),
          contentDescription = "Share ${activeCard.artistName} trading card",
          tint = palette.base,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
          "Share #${activeCard.rank} ${activeCard.artistName} Card",
          style = bodyStyle(14.sp, 800),
          color = palette.base,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun ArtistTradingCardView(
  card: ArtistTradingCardData,
  yearLabel: String,
  palette: WrappedPalette,
  reduceMotion: Boolean,
  onTapSample: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var flipped by remember { mutableStateOf(false) }
  Box(
    modifier =
      modifier
        .clip(RoundedCornerShape(24.dp))
        .background(
          Brush.linearGradient(
            listOf(
              palette.glowA.copy(alpha = 0.92f),
              palette.base,
              palette.glowB.copy(alpha = 0.65f),
            ),
          ),
        )
        .border(2.dp, palette.accent.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
        .clickable(role = Role.Button) { flipped = !flipped }
        .padding(18.dp),
  ) {
    if (!flipped) {
      Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Text(
            card.rarityLabel,
            style = labelStyle(9.5.sp, 900),
            color = palette.accent,
            modifier = Modifier.weight(1f),
          )
          Box(
            Modifier.clip(CircleShape)
              .background(palette.ink.copy(alpha = 0.14f))
              .padding(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Text("#${card.rank} · $yearLabel", style = labelStyle(9.sp, 900), color = palette.ink)
          }
        }

        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.fillMaxWidth(),
        ) {
          CardImage(
            url = card.thumbnailUrl,
            shape = RoundedCornerShape(18.dp),
            fallback = R.drawable.person,
            tint = palette.ink,
            background = palette.base,
            modifier =
              Modifier.size(136.dp).border(2.dp, palette.accent, RoundedCornerShape(18.dp)),
          )
          Spacer(Modifier.height(10.dp))
          Text(
            card.artistName,
            style = displayStyle(24.sp, 900, -0.03f),
            color = palette.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            "${card.primaryGenre} · ${card.fanTierLabel}",
            style = bodyStyle(12.sp, 700),
            color = palette.accent,
          )
        }

        Row(
          Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.ink.copy(alpha = 0.1f))
            .padding(vertical = 10.dp, horizontal = 12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${card.minutesListened}", style = displayStyle(18.sp, 900), color = palette.ink)
            Text("MIN", style = labelStyle(8.sp), color = palette.muted)
          }
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${card.playCount}", style = displayStyle(18.sp, 900), color = palette.ink)
            Text("PLAYS", style = labelStyle(8.sp), color = palette.muted)
          }
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${card.uniqueSongsPlayed}", style = displayStyle(18.sp, 900), color = palette.ink)
            Text("TRACKS", style = labelStyle(8.sp), color = palette.muted)
          }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Text(
            "Tap card for lore · ",
            style = bodyStyle(11.sp),
            color = palette.muted,
          )
          if (card.signatureTrackId != null) {
            Text(
              "▶ ${card.signatureTrackTitle}",
              style = bodyStyle(11.sp, 700),
              color = palette.accent,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f).clickable(onClick = onTapSample),
            )
          } else {
            Text(
              card.signatureTrackTitle,
              style = bodyStyle(11.sp),
              color = palette.muted,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    } else {
      Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
        Text("CARD LORE & STATS", style = labelStyle(10.sp, 900), color = palette.accent)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(card.artistName, style = displayStyle(26.sp, 900), color = palette.ink)
          Text(
            if (card.signatureTrackId != null) {
              "Signature track: \"${card.signatureTrackTitle}\""
            } else {
              card.signatureTrackTitle
            },
            style = bodyStyle(14.sp, 700),
            color = palette.ink,
          )
          Text(card.discoveryLabel, style = bodyStyle(13.sp), color = palette.accent)
          Text(
            "Spinn Tier: ${card.fanTierLabel} (${card.playCount} total streams, ${card.minutesListened} minutes across ${card.uniqueSongsPlayed} distinct tracks).",
            style = bodyStyle(13.sp),
            color = palette.muted,
          )
        }
        Text("Tap card to flip back", style = labelStyle(9.sp), color = palette.muted)
      }
    }
  }
}

// 13. LISTENING PLACE — SoundAtlas location vibe with documented fallback
@Composable
internal fun ListeningPlaceSlide(
  data: WrappedData,
  palette: WrappedPalette,
  reduceMotion: Boolean,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  val place = data.listeningPlace
  SlideColumn {
    Kicker("LISTENING PLACE", palette, clock)

    Box(Modifier.fillMaxWidth().height(152.dp), contentAlignment = Alignment.Center) {
      ListeningPlaceIllustration(
        atmosphere = place.atmosphere,
        palette = palette,
        clock = clock,
        reduceMotion = reduceMotion,
        modifier =
          Modifier.fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(palette.ink.copy(alpha = 0.06f)),
      )
    }

    Column {
      Text(
        place.placeName,
        style = displayStyle(32.sp, 900, -0.03f),
        color = palette.ink,
        modifier = Modifier.rise(clock, 360),
      )
      Spacer(Modifier.height(4.dp))
      Text(
        place.vibeTagline,
        style = accentStyle(20.sp),
        color = palette.accent,
        modifier = Modifier.rise(clock, 480),
      )
    }

    Row(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.rise(clock, 600).horizontalScroll(rememberScrollState()),
    ) {
      place.matchedSignals.forEach { signal ->
        Box(
          Modifier.clip(CircleShape)
            .background(palette.ink.copy(alpha = 0.12f))
            .border(1.dp, palette.accent.copy(alpha = 0.4f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
          Text(signal, style = bodyStyle(12.sp, 700), color = palette.ink)
        }
      }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Body(place.description, palette, clock, 740, size = 15.sp)
      Row(
        Modifier.fillMaxWidth()
          .rise(clock, 900)
          .clip(RoundedCornerShape(14.dp))
          .background(palette.ink.copy(alpha = 0.06f))
          .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          painterResource(R.drawable.globe_location_pin),
          contentDescription = null,
          tint = palette.accent,
          modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(place.provenanceNote, style = bodyStyle(11.sp), color = palette.muted)
      }
    }
  }
}

// 14. YOUR YEAR AS A BOOK — Generated unique book title & flippable cover
@Composable
internal fun YearAsBookSlide(
  data: WrappedData,
  palette: WrappedPalette,
  reduceMotion: Boolean,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  var flipped by remember { mutableStateOf(false) }
  val book = data.yearBook

  SlideColumn {
    Column {
      Kicker("YOUR YEAR AS A BOOK", palette, clock)
      Spacer(Modifier.height(6.dp))
      Headline(
        listOf("If ${data.yearLabel} were" to false, "a novel..." to true),
        palette,
        clock,
        size = 32.sp,
      )
    }

    BookCover3D(
      book = book,
      palette = palette,
      flipped = flipped,
      reduceMotion = reduceMotion,
      onToggleFlip = { flipped = !flipped },
      modifier = Modifier.fillMaxWidth().height(256.dp).rise(clock, 320),
    )

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(
        if (flipped) "Tap cover to flip back to jacket"
        else "Tap book cover to peek at Chapters & Blurb",
        style = bodyStyle(12.sp, 700),
        color = palette.accent,
      )
      Body(book.blurb, palette, clock, 620, size = 13.5.sp)
    }
  }
}

// 15. TIME MACHINE — Multi-year evolution since first join
@Composable
internal fun TimeMachineSlide(
  data: WrappedData,
  palette: WrappedPalette,
  reduceMotion: Boolean,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  val machine = data.timeMachine
  val years = machine.years
  var selectedIdx by remember(years) { mutableIntStateOf((years.size - 1).coerceAtLeast(0)) }

  SlideColumn {
    Column {
      Kicker("TIME MACHINE  ·  SINCE ${machine.memberSinceLabel.uppercase()}", palette, clock)
      Spacer(Modifier.height(6.dp))
      Headline(
        listOf(
          (if (machine.isSingleYearOrigin) "Your origin" else "Your listening") to false,
          (if (machine.isSingleYearOrigin) "chapter." else "through the years.") to true,
        ),
        palette,
        clock,
        size = 32.sp,
      )
    }

    if (years.isNotEmpty()) {
      val maxMinutes = years.maxOf { it.totalMinutes }.coerceAtLeast(1L)
      Row(
        Modifier.fillMaxWidth()
          .height(148.dp)
          .rise(clock, 320)
          .clip(RoundedCornerShape(20.dp))
          .background(palette.ink.copy(alpha = 0.08f))
          .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom,
      ) {
        years.forEachIndexed { idx, y ->
          val active = idx == selectedIdx
          val frac = (y.totalMinutes.toFloat() / maxMinutes.toFloat()).coerceIn(0.14f, 1f)
          Column(
            Modifier.weight(1f).fillMaxHeight().clickable { selectedIdx = idx },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom,
          ) {
            Text(
              "${y.totalMinutes}m",
              style = labelStyle(9.sp, 800),
              color = if (active) palette.accent else palette.muted,
              maxLines = 1,
            )
            Spacer(Modifier.height(4.dp))
            Box(
              Modifier.fillMaxWidth(0.55f)
                .fillMaxHeight(
                  (frac * 0.65f * easeOutCubic(clock.beat(400 + idx * 90, 600))).coerceAtLeast(
                    0.02f,
                  ),
                )
                .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                .background(if (active) palette.accent else palette.ink.copy(alpha = 0.28f)),
            )
            Spacer(Modifier.height(6.dp))
            Text(
              y.year.toString(),
              style = bodyStyle(12.sp, if (active) 800 else 600),
              color = if (active) palette.ink else palette.muted,
            )
          }
        }
      }

      val focusYear = years[selectedIdx.coerceIn(0, years.lastIndex)]
      Column(
        Modifier.fillMaxWidth()
          .rise(clock, 640)
          .clip(RoundedCornerShape(20.dp))
          .background(palette.ink.copy(alpha = 0.1f))
          .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
          .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          "${focusYear.year} SNAPSHOT  ·  ${focusYear.totalMinutes} MIN",
          style = labelStyle(10.sp, 900),
          color = palette.accent,
        )
        Text(
          "${focusYear.uniqueSongs} unique songs · ${focusYear.uniqueArtists} artists",
          style = bodyStyle(14.sp, 700),
          color = palette.ink,
        )
        focusYear.topArtistName?.let { artist ->
          Text("#1 Artist: $artist", style = bodyStyle(13.sp), color = palette.muted)
        }
        focusYear.topSongTitle?.let { songTitle ->
          Text("#1 Track: $songTitle", style = bodyStyle(13.sp), color = palette.muted)
        }
      }
    }

    Body(machine.growthLabel, palette, clock, 860, size = 14.sp)
  }
}

// 16. LISTENING RECEIPTS — Full month-by-month itemized receipt across all 5 categories
@Composable
internal fun ListeningReceiptsSlide(
  data: WrappedData,
  palette: WrappedPalette,
  reduceMotion: Boolean,
  selectedCategory: ReceiptCategory = ReceiptCategory.SONGS,
  onCategoryChange: (ReceiptCategory) -> Unit = {},
  onShareReceiptSlide: (ReceiptCategory) -> Unit,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  val entries = data.monthlyReceipts.itemsFor(selectedCategory)

  SlideColumn(scrollable = false) {
    Column {
      Kicker("LISTENING RECEIPTS", palette, clock)
      Spacer(Modifier.height(4.dp))
      Headline(
        listOf("Month by" to false, "month breakdown." to true),
        palette,
        clock,
        size = 30.sp,
      )
    }

    Row(
      Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      ReceiptCategory.entries.forEach { cat ->
        val selected = cat == selectedCategory
        Box(
          Modifier.clip(CircleShape)
            .background(if (selected) palette.accent else palette.ink.copy(alpha = 0.12f))
            .clickable(role = Role.Button) { onCategoryChange(cat) }
            .padding(horizontal = 13.dp, vertical = 7.dp),
        ) {
          Text(
            cat.label,
            style = bodyStyle(12.sp, 700),
            color = if (selected) palette.base else palette.ink,
          )
        }
      }
    }

    Column(
      Modifier.weight(1f)
        .fillMaxWidth()
        .clip(RoundedCornerShape(18.dp))
        .background(palette.ink.copy(alpha = 0.08f))
        .border(1.dp, palette.ink.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
        .padding(14.dp),
    ) {
      ReceiptOrderBanner(
        orderNumber = "${data.yearLabel.takeLast(2)}-${selectedCategory.ordinal + 1}06",
        categoryLabel = selectedCategory.label,
        ink = palette.ink,
        accent = palette.accent,
      )
      Spacer(Modifier.height(10.dp))

      if (entries.isEmpty()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
          Text(
            "No ${selectedCategory.label.lowercase()} events logged by month in ${data.yearLabel}.",
            style = bodyStyle(13.sp),
            color = palette.muted,
            textAlign = TextAlign.Center,
          )
        }
      } else {
        LazyColumn(
          Modifier.weight(1f).fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(entries, key = { it.monthNumber }) { row ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Text(
                row.monthShort,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = palette.accent,
                modifier = Modifier.width(36.dp),
              )
              Column(Modifier.weight(1f)) {
                Text(
                  row.primaryLabel,
                  style = bodyStyle(13.sp, 700),
                  color = palette.ink,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  row.secondaryLabel,
                  style = bodyStyle(11.sp),
                  color = palette.muted,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Spacer(Modifier.width(8.dp))
              Text(
                if (selectedCategory == ReceiptCategory.PODCASTS) "${row.minutesListened}m prog"
                else "${row.minutesListened}m",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = palette.ink,
              )
            }
          }
        }
      }

      Spacer(Modifier.height(8.dp))
      ThermalBarcodeStrip(
        seed = selectedCategory.ordinal + 17,
        ink = palette.ink.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth().height(20.dp),
      )
    }

    Row(
      Modifier.fillMaxWidth()
        .height(44.dp)
        .clip(CircleShape)
        .background(palette.ink.copy(alpha = 0.14f))
        .border(1.dp, palette.accent.copy(alpha = 0.45f), CircleShape)
        .clickable(role = Role.Button) { onShareReceiptSlide(selectedCategory) },
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        painterResource(R.drawable.share),
        contentDescription = null,
        tint = palette.accent,
        modifier = Modifier.size(16.dp),
      )
      Spacer(Modifier.width(8.dp))
      Text("Share Receipt", style = bodyStyle(13.sp, 800), color = palette.ink)
    }
  }
}

// 17. THANK YOU MESSAGE — Closing appreciation from Top Artist & Podcast Hosts
@Composable
internal fun ThankYouSlide(
  data: WrappedData,
  palette: WrappedPalette,
  reduceMotion: Boolean,
  onContinueToPoster: () -> Unit,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  val note = data.thankYouNote

  SlideColumn {
    Kicker("THANK YOU FOR LISTENING", palette, clock)
    Headline(
      listOf("Notes from the" to false, "voices you love." to true),
      palette,
      clock,
      size = 32.sp,
    )

    Column(
      Modifier.fillMaxWidth()
        .rise(clock, 320)
        .clip(RoundedCornerShape(22.dp))
        .background(palette.ink.copy(alpha = 0.11f))
        .border(1.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        CardImage(
          note.topArtistAvatarUrl,
          CircleShape,
          R.drawable.person,
          palette.ink,
          palette.glowA,
          Modifier.size(48.dp).border(2.dp, palette.accent, CircleShape),
        )
        Spacer(Modifier.width(12.dp))
        Column {
          Text("TOP ARTIST MESSAGE", style = labelStyle(9.sp, 900), color = palette.accent)
          Text(note.topArtistName, style = displayStyle(18.sp, 800), color = palette.ink)
        }
      }
      Text(note.artistMessage, style = bodyStyle(14.sp), color = palette.ink.copy(alpha = 0.9f))
      if (note.runnerUpArtistNames.isNotEmpty()) {
        Text(
          "Also spinning all year: ${note.runnerUpArtistNames.joinToString(", ")}",
          style = bodyStyle(11.5.sp, 600),
          color = palette.muted,
        )
      }
    }

    Column(
      Modifier.fillMaxWidth()
        .rise(clock, 620)
        .clip(RoundedCornerShape(22.dp))
        .background(palette.ink.copy(alpha = 0.08f))
        .border(1.dp, palette.ink.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        CardImage(
          note.podcastHostAvatarUrl,
          RoundedCornerShape(12.dp),
          R.drawable.radio,
          palette.ink,
          palette.glowB,
          Modifier.size(44.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column {
          Text("PODCAST HOSTS", style = labelStyle(9.sp, 900), color = palette.accent)
          Text(
            note.topPodcastShowName ?: "Spinn Podcast Network",
            style = displayStyle(17.sp, 800),
            color = palette.ink,
          )
        }
      }
      Text(note.podcastMessage, style = bodyStyle(13.5.sp), color = palette.muted)
    }

    Row(
      Modifier.fillMaxWidth()
        .height(50.dp)
        .rise(clock, 900)
        .clip(CircleShape)
        .background(palette.accent)
        .clickable(role = Role.Button, onClick = onContinueToPoster),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("Unlock Your Summary Poster", style = bodyStyle(14.sp, 800), color = palette.base)
      Spacer(Modifier.width(8.dp))
      Icon(
        painterResource(R.drawable.arrow_forward),
        contentDescription = null,
        tint = palette.base,
        modifier = Modifier.size(18.dp),
      )
    }
  }
}

// 18. FINAL SUMMARY POSTER (Preserved & Upgraded)
@Composable
internal fun RecapSlide(
  data: WrappedData,
  palette: WrappedPalette,
  posterTheme: WrappedPosterTheme,
  isSaving: Boolean,
  isSaved: Boolean,
  reduceMotion: Boolean,
  onOpenEditor: () -> Unit,
  onSaveOrOpenPlaylist: () -> Unit,
  onReplay: () -> Unit,
) {
  val clock = rememberSlideClock(reduceMotion = reduceMotion)
  val phase = floatPhase(5000, reduceMotion)
  Column(Modifier.fillMaxSize().padding(start = 22.dp, end = 22.dp, top = 4.dp, bottom = 12.dp)) {
    Kicker("THAT'S A WRAP", palette, clock)
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.rise(clock, 150)) {
      Text("Your year, ", style = displayStyle(28.sp, 800), color = palette.ink)
      Text("in one card", style = accentStyle(28.sp), color = palette.accent)
    }
    Spacer(Modifier.height(10.dp))
    Box(
      Modifier.weight(1f).fillMaxWidth(),
      contentAlignment = Alignment.Center,
    ) {
      ScaledCard(
        modifier =
          Modifier.fillMaxHeight()
            .aspectRatio(9f / 16f)
            .graphicsLayer {
              val t = easeOutCubic(clock.beat(300, 1000))
              rotationX = (1f - t) * 24f
              rotationZ = (1f - t) * -5f + sin(phase) * 0.7f
              translationY = (1f - t) * 90.dp.toPx() + sin(phase) * 3.dp.toPx()
              alpha = clock.beat(300, 300)
              cameraDistance = 16f * density
            }
            .shadow(28.dp, RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenEditor),
        corner = 16.dp,
      ) { dims ->
        WrappedShareCard(data, WrappedCardLayout.LISTS, posterTheme, WrappedCardStyle.GLOW, dims)
      }
    }
    Spacer(Modifier.height(12.dp))
    Row(
      Modifier.fillMaxWidth().rise(clock, 1000),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        Modifier.weight(1.2f)
          .height(50.dp)
          .clip(CircleShape)
          .background(palette.accent)
          .clickable(role = Role.Button, onClick = onOpenEditor),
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
        Text("Share", style = bodyStyle(14.sp, 800), color = palette.base)
      }
      Row(
        Modifier.weight(1f)
          .height(50.dp)
          .clip(CircleShape)
          .background(palette.ink.copy(alpha = 0.1f))
          .border(1.dp, palette.ink.copy(alpha = 0.22f), CircleShape)
          .clickable(enabled = !isSaving, role = Role.Button, onClick = onSaveOrOpenPlaylist),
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
            painterResource(if (isSaved) R.drawable.playlist_play else R.drawable.playlist_add),
            null,
            tint = if (isSaved) palette.accent else palette.ink,
            modifier = Modifier.size(18.dp),
          )
        }
        Spacer(Modifier.width(8.dp))
        Text(
          if (isSaved) "Open Mix" else "Save Top 50",
          style = bodyStyle(14.sp, 700),
          color = palette.ink,
          maxLines = 1,
        )
      }
    }
    Row(
      Modifier.fillMaxWidth()
        .padding(top = 6.dp)
        .rise(clock, 1150)
        .clickable(role = Role.Button, onClick = onReplay)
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
      Text("Replay from Slide 1", style = bodyStyle(13.sp, 600), color = palette.muted)
    }
  }
}

/** Modal drill-down overlay showing Monthly Receipts directly inside story slides. */
@Composable
internal fun ListeningReceiptSheet(
  data: WrappedData,
  initialCategory: ReceiptCategory,
  palette: WrappedPalette,
  onClose: () -> Unit,
) {
  var category by remember(initialCategory) { mutableStateOf(initialCategory) }
  val rows = data.monthlyReceipts.itemsFor(category)

  Box(
    Modifier.fillMaxSize()
      .background(Color.Black.copy(alpha = 0.78f))
      .systemBarsPadding()
      .clickable(onClick = onClose),
    contentAlignment = Alignment.BottomCenter,
  ) {
    Column(
      Modifier.fillMaxWidth()
        .fillMaxHeight(0.76f)
        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
        .background(palette.base)
        .border(
          1.dp,
          palette.accent.copy(alpha = 0.45f),
          RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        )
        .clickable(enabled = true) {}
        .padding(20.dp),
    ) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text("MONTHLY LISTENING RECEIPT", style = labelStyle(10.sp, 900), color = palette.accent)
          Text(
            "${data.yearLabel} · ${category.label}",
            style = displayStyle(22.sp, 800),
            color = palette.ink,
          )
        }
        RoundIconButton(R.drawable.close, "Close Receipt", onClose, palette.ink)
      }

      Spacer(Modifier.height(12.dp))
      Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ReceiptCategory.entries.forEach { cat ->
          val active = cat == category
          Box(
            Modifier.clip(CircleShape)
              .background(if (active) palette.accent else palette.ink.copy(alpha = 0.1f))
              .clickable { category = cat }
              .padding(horizontal = 12.dp, vertical = 6.dp),
          ) {
            Text(
              cat.label,
              style = bodyStyle(12.sp, 700),
              color = if (active) palette.base else palette.ink,
            )
          }
        }
      }

      Spacer(Modifier.height(12.dp))
      if (rows.isEmpty()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
          Text(
            "No monthly ${category.label.lowercase()} records logged in ${data.yearLabel}.",
            style = bodyStyle(14.sp),
            color = palette.muted,
          )
        }
      } else {
        LazyColumn(
          Modifier.weight(1f).fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(rows, key = { it.monthNumber }) { row ->
            Row(
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.ink.copy(alpha = 0.06f))
                .padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                row.monthShort,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = palette.accent,
                modifier = Modifier.width(40.dp),
              )
              CardImage(
                row.thumbnailUrl,
                RoundedCornerShape(8.dp),
                R.drawable.music_note,
                palette.ink,
                palette.glowA,
                Modifier.size(36.dp),
              )
              Spacer(Modifier.width(10.dp))
              Column(Modifier.weight(1f)) {
                Text(
                  row.primaryLabel,
                  style = bodyStyle(13.5.sp, 800),
                  color = palette.ink,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  row.secondaryLabel,
                  style = bodyStyle(11.sp),
                  color = palette.muted,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Spacer(Modifier.width(8.dp))
              Text(
                if (category == ReceiptCategory.PODCASTS) "${row.minutesListened}m prog"
                else "${row.minutesListened}m",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = palette.accent,
              )
            }
          }
        }
      }

      Spacer(Modifier.height(10.dp))
      ThermalBarcodeStrip(
        seed = category.ordinal + 31,
        ink = palette.ink.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth().height(18.dp),
      )
    }
  }
}
