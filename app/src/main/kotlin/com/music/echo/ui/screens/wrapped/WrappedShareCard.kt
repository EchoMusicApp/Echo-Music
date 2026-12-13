package com.music.echo.ui.screens.wrapped

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import echo.music.iad1tya.R

enum class WrappedCardLayout(val displayName: String) {
  LISTS("Top lists"),
  SPOTLIGHT("Top track"),
  NUMBERS("By the numbers"),
  SLIDE_HIGHLIGHT("Slide highlight"),
}

enum class WrappedCardStyle(val displayName: String) {
  GLOW("Glow"),
  FLAT("Flat"),
}

internal const val CARD_WIDTH_PX = 1080f
internal const val CARD_HEIGHT_PX = 1920f

@Immutable
internal class CardDims(private val density: Float, private val fontScale: Float) {
  fun d(n: Float): Dp = (n * 3f / density).dp

  fun d(n: Int): Dp = d(n.toFloat())

  fun s(n: Float): TextUnit = (n * 3f / (density * fontScale)).sp
}

internal fun WrappedData.imageFor(artist: echo.music.iad1tya.db.entities.Artist): String? =
  artist.thumbnailUrl?.ifBlank { null }
    ?: top5Songs.firstOrNull { song -> song.artists.any { it.id == artist.id } }?.thumbnailUrl
    ?: topSong?.takeIf { song -> song.artists.any { it.id == artist.id } }?.thumbnailUrl

internal fun personaLine(vibe: String): String =
  when (vibe) {
    "Certified Audiophile" -> "You don't just listen, you live inside the sound."
    "Musical Nomad" -> "Your taste crosses worlds, moods and eras."
    "Infinite Playlist Curator" -> "You find the gems before anyone else."
    "Devoted Superfan" -> "When an artist clicks, you stay for the whole discography."
    else -> "Always following whatever moves you."
  }

@Composable
internal fun ScaledCard(
  modifier: Modifier,
  corner: Dp,
  layer: GraphicsLayer? = null,
  content: @Composable (CardDims) -> Unit,
) {
  val density = LocalDensity.current
  val dims =
    remember(density.density, density.fontScale) { CardDims(density.density, density.fontScale) }
  BoxWithConstraints(
    modifier.clip(RoundedCornerShape(corner)),
    contentAlignment = Alignment.Center,
  ) {
    val scale = constraints.maxWidth / CARD_WIDTH_PX
    val (w, h) = with(density) { CARD_WIDTH_PX.toDp() to CARD_HEIGHT_PX.toDp() }
    Box(
      Modifier.requiredSize(w, h)
        .graphicsLayer {
          scaleX = scale
          scaleY = scale
        }
        .then(
          if (layer != null) {
            Modifier.drawWithContent {
              layer.record { this@drawWithContent.drawContent() }
              drawLayer(layer)
            }
          } else Modifier,
        ),
    ) {
      content(dims)
    }
  }
}

internal suspend fun GraphicsLayer.exportBitmap(): Bitmap =
  toImageBitmap().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)

@Composable
internal fun WrappedShareCard(
  data: WrappedData,
  layout: WrappedCardLayout,
  theme: WrappedPosterTheme,
  style: WrappedCardStyle,
  dims: CardDims,
  activeSlide: WrappedSlideKind? = null,
  selectedTradingCardIndex: Int = 0,
  selectedReceiptCategory: ReceiptCategory = ReceiptCategory.SONGS,
) {
  Box(Modifier.fillMaxSize()) {
    CardBackground(theme, style, data.yearLabel, dims)
    Column(
      Modifier.fillMaxSize()
        .padding(start = dims.d(26), end = dims.d(26), top = dims.d(30), bottom = dims.d(24)),
    ) {
      CardHeader(data, theme, dims)
      Spacer(Modifier.height(dims.d(22)))
      Box(Modifier.weight(1f).fillMaxWidth()) {
        when (layout) {
          WrappedCardLayout.LISTS -> ListsLayout(data, theme, dims)
          WrappedCardLayout.SPOTLIGHT -> SpotlightLayout(data, theme, dims)
          WrappedCardLayout.NUMBERS -> NumbersLayout(data, theme, dims)
          WrappedCardLayout.SLIDE_HIGHLIGHT ->
            SlideHighlightLayout(
              data = data,
              slide = activeSlide ?: WrappedSlideKind.INTRO_TRACK,
              theme = theme,
              dims = dims,
              selectedTradingCardIndex = selectedTradingCardIndex,
              selectedReceiptCategory = selectedReceiptCategory,
            )
        }
      }
      Spacer(Modifier.height(dims.d(12)))
      Text(
        "ECHO MUSIC  ·  ${data.yearLabel.uppercase()} WRAPPED",
        style = labelStyle(dims.s(7f), 700),
        color = theme.composeSecondary.copy(alpha = 0.8f),
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
      )
    }
  }
}

@Composable
private fun CardBackground(
  theme: WrappedPosterTheme,
  style: WrappedCardStyle,
  year: String,
  dims: CardDims,
) {
  Canvas(Modifier.fillMaxSize()) {
    drawRect(theme.composeBg)
    if (size.width <= 1f || size.height <= 1f) return@Canvas
    if (style == WrappedCardStyle.GLOW) {
      val r = size.height * 0.62f
      drawCircle(
        Brush.radialGradient(
          listOf(
            theme.composeBg2.copy(alpha = 0.9f),
            theme.composeBg2.copy(alpha = 0.25f),
            Color.Transparent,
          ),
          center = Offset(size.width * 0.05f, size.height * 0.08f),
          radius = r,
        ),
        radius = r,
        center = Offset(size.width * 0.05f, size.height * 0.08f),
      )
      val r2 = size.height * 0.5f
      drawCircle(
        Brush.radialGradient(
          listOf(theme.composeAccent.copy(alpha = 0.32f), Color.Transparent),
          center = Offset(size.width * 1.0f, size.height * 0.95f),
          radius = r2,
        ),
        radius = r2,
        center = Offset(size.width * 1.0f, size.height * 0.95f),
      )
    }
  }
  Text(
    year.uppercase(),
    style = displayStyle(dims.s(150f), 900, -0.05f),
    color = theme.composeHeadline.copy(alpha = 0.05f),
    maxLines = 1,
    softWrap = false,
    modifier = Modifier.offset(x = dims.d(-14), y = dims.d(470)),
  )
}

@Composable
private fun CardHeader(data: WrappedData, theme: WrappedPosterTheme, dims: CardDims) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Image(
      painter = painterResource(R.drawable.ic_launcher_nobg),
      contentDescription = null,
      colorFilter = ColorFilter.tint(theme.composeHeadline),
      modifier = Modifier.size(dims.d(20)),
    )
    Spacer(Modifier.width(dims.d(6)))
    Text(
      "Echo Music",
      style = displayStyle(dims.s(15f), 700, -0.02f),
      color = theme.composeHeadline,
    )
    Spacer(Modifier.weight(1f))
    Box(
      Modifier.clip(CircleShape)
        .background(theme.composeAccent)
        .padding(horizontal = dims.d(9), vertical = dims.d(4)),
    ) {
      Text(
        "${data.yearLabel.uppercase()} WRAPPED",
        style = labelStyle(dims.s(7.5f), 800),
        color = theme.composeBg,
      )
    }
  }
}

@Composable
private fun CardKicker(text: String, theme: WrappedPosterTheme, dims: CardDims) {
  Text(text, style = labelStyle(dims.s(8.5f), 800), color = theme.composeAccent)
}

@Composable
private fun TwoToneHeadline(
  plain: String,
  italic: String,
  theme: WrappedPosterTheme,
  dims: CardDims,
  size: Float = 34f,
) {
  Column {
    Text(
      plain,
      style = displayStyle(dims.s(size), 800),
      color = theme.composeHeadline,
      maxLines = 1,
    )
    Text(
      italic,
      style = accentStyle(dims.s(size)),
      color = theme.composeAccent,
      maxLines = 1,
      modifier = Modifier.offset(y = dims.d(-3)),
    )
  }
}

@Composable
internal fun CardImage(
  url: String?,
  shape: Shape,
  @DrawableRes fallback: Int,
  tint: Color,
  background: Color,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  Box(modifier.clip(shape).background(background), contentAlignment = Alignment.Center) {
    if (!url.isNullOrBlank()) {
      AsyncImage(
        model =
          remember(url) { ImageRequest.Builder(context).data(url).allowHardware(false).build() },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      Icon(
        painterResource(fallback),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.fillMaxSize(0.42f),
      )
    }
  }
}

@Composable
private fun ListsLayout(data: WrappedData, theme: WrappedPosterTheme, dims: CardDims) {
  val surface = theme.composeHeadline.copy(alpha = 0.08f)
  val topArtistEntry =
    if (data.topArtist != null) {
      data.top5ArtistEntries.firstOrNull { it.artist.id == data.topArtist.id }
    } else {
      data.top5ArtistEntries.firstOrNull()
    }
  val topArtistSub =
    if (topArtistEntry != null) {
      "${topArtistEntry.playCount} plays · ${topArtistEntry.minutesListened}m"
    } else {
      "${data.topArtist?.songCount ?: 0} plays"
    }

  val songRows =
    data.top5Songs.take(5).map { song ->
      val stat = data.top5SongsStats.firstOrNull { it.id == song.id }
      val plays = stat?.songCountListened ?: 0
      val mins = (stat?.timeListened ?: 0L) / 60_000L
      val sub = buildString {
        append(song.artistsText)
        if (plays > 0) append(" · ${plays}p")
        if (mins > 0) append(" · ${mins}m")
      }
      PosterRankRow(title = song.title, subtitle = sub, url = song.thumbnailUrl, circle = false)
    }

  val artistRows =
    if (data.top5ArtistEntries.isNotEmpty()) {
      data.top5ArtistEntries.take(5).map { entry ->
        PosterRankRow(
          title = entry.artist.title,
          subtitle = "${entry.playCount} plays · ${entry.minutesListened}m",
          url = data.imageFor(entry.artist),
          circle = true,
        )
      }
    } else {
      data.top5Artists.take(5).map { artist ->
        PosterRankRow(
          title = artist.title,
          subtitle = "${artist.songCount} plays",
          url = data.imageFor(artist),
          circle = true,
        )
      }
    }

  Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
    Column {
      CardKicker("YOUR YEAR IN SOUND", theme, dims)
      Spacer(Modifier.height(dims.d(4)))
      TwoToneHeadline("My top songs", "& artists", theme, dims, size = 32f)
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(dims.d(10))) {
      HeroTile(
        label = "TOP SONG",
        title = data.topSong?.title ?: "-",
        subtitle = data.topSong.artistsText,
        url = data.topSong?.thumbnailUrl,
        shape = RoundedCornerShape(dims.d(10)),
        fallback = R.drawable.music_note,
        theme = theme,
        dims = dims,
        modifier = Modifier.weight(1f),
      )
      HeroTile(
        label = "TOP ARTIST",
        title = data.topArtist?.title ?: "-",
        subtitle = topArtistSub,
        url = data.topArtist?.let { data.imageFor(it) },
        shape = CircleShape,
        fallback = R.drawable.person,
        theme = theme,
        dims = dims,
        modifier = Modifier.weight(1f),
      )
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(dims.d(12))) {
      RankColumn("TOP SONGS", songRows, theme, dims, Modifier.weight(1f))
      RankColumn("TOP ARTISTS", artistRows, theme, dims, Modifier.weight(1f))
    }

    Row(
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(dims.d(14)))
        .background(surface)
        .padding(dims.d(12)),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column {
        Text("MINUTES", style = labelStyle(dims.s(6.5f)), color = theme.composeAccent)
        Text(
          formatThousands(data.totalMinutes),
          style = displayStyle(dims.s(24f), 800),
          color = theme.composeHeadline,
          maxLines = 1,
        )
      }
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("AGE", style = labelStyle(dims.s(6.5f)), color = theme.composeAccent)
        Text(
          "${data.listeningAge.age}",
          style = displayStyle(dims.s(22f), 800),
          color = theme.composeHeadline,
          maxLines = 1,
        )
      }
      Column(horizontalAlignment = Alignment.End) {
        Text("TOP GENRE", style = labelStyle(dims.s(6.5f)), color = theme.composeAccent)
        Text(
          data.top5Genres.firstOrNull()?.name ?: data.soundStatus.headline,
          style = accentStyle(dims.s(13f)),
          color = theme.composeHeadline,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          textAlign = TextAlign.End,
        )
      }
    }
  }
}

private data class PosterRankRow(
  val title: String,
  val subtitle: String,
  val url: String?,
  val circle: Boolean,
)

@Composable
private fun HeroTile(
  label: String,
  title: String,
  subtitle: String,
  url: String?,
  shape: Shape,
  @DrawableRes fallback: Int,
  theme: WrappedPosterTheme,
  dims: CardDims,
  modifier: Modifier,
) {
  Row(
    modifier
      .clip(RoundedCornerShape(dims.d(14)))
      .background(theme.composeHeadline.copy(alpha = 0.08f))
      .padding(dims.d(8)),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    CardImage(
      url,
      shape,
      fallback,
      theme.composeHeadline,
      theme.composeHeadline.copy(alpha = 0.1f),
      Modifier.size(dims.d(52)),
    )
    Spacer(Modifier.width(dims.d(8)))
    Column(Modifier.weight(1f)) {
      Text(label, style = labelStyle(dims.s(6.5f)), color = theme.composeAccent)
      Text(
        title,
        style = displayStyle(dims.s(14f), 700, -0.02f),
        color = theme.composeHeadline,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        subtitle,
        style = bodyStyle(dims.s(8f)),
        color = theme.composeSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun RankColumn(
  title: String,
  rows: List<PosterRankRow>,
  theme: WrappedPosterTheme,
  dims: CardDims,
  modifier: Modifier,
) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(dims.d(6))) {
    Text(title, style = labelStyle(dims.s(7.5f)), color = theme.composeAccent)
    rows.take(5).forEachIndexed { index, row ->
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
          "${index + 1}",
          style = displayStyle(dims.s(if (index == 0) 14f else 12.5f), 900),
          color =
            if (index == 0) theme.composeAccent else theme.composeHeadline.copy(alpha = 0.55f),
          modifier = Modifier.width(dims.d(14)),
        )
        CardImage(
          url = row.url,
          shape = if (row.circle) CircleShape else RoundedCornerShape(dims.d(5)),
          fallback = if (row.circle) R.drawable.person else R.drawable.music_note,
          tint = theme.composeHeadline,
          background = theme.composeHeadline.copy(alpha = 0.1f),
          modifier = Modifier.size(dims.d(22)),
        )
        Spacer(Modifier.width(dims.d(6)))
        Column(Modifier.weight(1f)) {
          Text(
            row.title,
            style = bodyStyle(dims.s(9.5f), 700).copy(lineHeight = dims.s(11.5f)),
            color = theme.composeHeadline,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            row.subtitle,
            style = bodyStyle(dims.s(7f)).copy(lineHeight = dims.s(9f)),
            color = theme.composeSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun SlideHighlightLayout(
  data: WrappedData,
  slide: WrappedSlideKind,
  theme: WrappedPosterTheme,
  dims: CardDims,
  selectedTradingCardIndex: Int = 0,
  selectedReceiptCategory: ReceiptCategory = ReceiptCategory.SONGS,
) {
  val surface = theme.composeHeadline.copy(alpha = 0.09f)
  val (kicker, bigTitle, subTitle, bullets) =
    when (slide) {
      WrappedSlideKind.INTRO_TRACK ->
        QuadPoster(
          "MY FIRST STREAM OF ${data.yearLabel}",
          data.introTrack?.title ?: (data.topSong?.title ?: "-"),
          data.introTrack?.artistsText ?: data.topSong.artistsText,
          listOf(
            "Started: ${data.introTrackDateLabel ?: data.yearLabel}",
            "Total tracks: ${data.uniqueSongsCount}",
            "Listening time: ${formatThousands(data.totalMinutes)}m",
          ),
        )
      WrappedSlideKind.TOTAL_MINUTES ->
        QuadPoster(
          "MY LISTENING TIME",
          "${formatThousands(data.totalMinutes)} MIN",
          data.peakTimeOfDayLabel,
          listOf(
            "Longest streak: ${data.longestStreakDays} days",
            "Peak month: ${data.peakMonthLabel}",
            "Active days: ${data.activeDaysCount}",
          ),
        )
      WrappedSlideKind.LISTENING_AGE ->
        QuadPoster(
          "MY LISTENING AGE",
          "${data.listeningAge.age}",
          "Peak era: ${data.listeningAge.eraLabel}",
          listOf(
            data.listeningAge.ageInsight,
            "Avg release year: ${data.listeningAge.weightedReleaseYear}",
            data.listeningAge.previousAge?.let {
              "${data.listeningAge.previousYearLabel ?: "Prior"}: $it"
            } ?: "Sound across decades",
          ),
        )
      WrappedSlideKind.SOUND_STATUS ->
        QuadPoster(
          "MY SOUND STATUS",
          data.soundStatus.headline,
          data.soundStatus.description,
          listOf(data.soundStatus.reasonLine) +
            data.soundStatus.traits.map { "${it.label}: ${it.percent}%" },
        )
      WrappedSlideKind.GENRE_STATS ->
        QuadPoster(
          "GENRES EXPLORED: ${data.totalGenresCount}",
          data.top5Genres.firstOrNull()?.name ?: "Eclectic",
          "Top 5 genres in rotation",
          data.top5Genres.mapIndexed { i, g -> "#${i + 1} ${g.name} (${g.sharePercent}%)" },
        )
      WrappedSlideKind.SONG_STATS ->
        QuadPoster(
          "TOP SONGS · ${data.yearLabel}",
          data.topSong?.title ?: "-",
          "${data.uniqueSongsCount} songs in rotation",
          data.top5Songs.take(5).mapIndexed { i, s ->
            val stat = data.top5SongsStats.firstOrNull { it.id == s.id }
            val plays = stat?.songCountListened
            if (plays != null && plays > 0) {
              "#${i + 1} ${s.title} · ${s.artistsText} (${plays}p)"
            } else {
              "#${i + 1} ${s.title} · ${s.artistsText}"
            }
          },
        )
      WrappedSlideKind.TOP_SONG_JOURNEY ->
        QuadPoster(
          "TOP SONG JOURNEY",
          data.top3SongJourneys.firstOrNull()?.song?.title ?: "-",
          data.top3SongJourneys.firstOrNull()?.let { "First discovered ${it.discoveredDateLabel}" }
            ?: "",
          data.top3SongJourneys.map { "#${it.rank} ${it.song.title} · ${it.playCount} plays" },
        )
      WrappedSlideKind.ALBUM_STATS ->
        QuadPoster(
          "TOP ALBUM CRATE",
          data.topAlbum?.title ?: "-",
          "${data.uniqueAlbumsCount} albums explored",
          data.top5AlbumEntries.take(4).mapIndexed { i, a ->
            "#${i + 1} ${a.album.title} (${a.playCount}p)"
          },
        )
      WrappedSlideKind.TOP_PLAYLISTS ->
        QuadPoster(
          "TOP PLAYLISTS ON REPEAT",
          data.top5Playlists.firstOrNull()?.name ?: "Custom Mixes",
          "Plays of tracks in these playlists",
          data.top5Playlists.take(4).mapIndexed { i, p ->
            "#${i + 1} ${p.name} (${p.minutesListened}m)"
          },
        )
      WrappedSlideKind.PODCAST_STATS ->
        QuadPoster(
          "PODCAST PROGRESS",
          "${data.totalPodcastMinutes} MIN",
          "${data.totalPodcastEpisodes} episodes · cumulative progress",
          data.topPodcasts.take(4).mapIndexed { i, p ->
            "#${i + 1} ${p.showName} (${p.minutesListened}m prog)"
          },
        )
      WrappedSlideKind.ARTIST_STATS ->
        QuadPoster(
          "TOP ARTISTS · ${data.yearLabel}",
          data.topArtist?.title ?: (data.top5ArtistEntries.firstOrNull()?.artist?.title ?: "-"),
          "${data.uniqueArtistsCount} artists in rotation",
          if (data.top5ArtistEntries.isNotEmpty()) {
            data.top5ArtistEntries.take(5).mapIndexed { i, e ->
              "#${i + 1} ${e.artist.title} (${e.minutesListened}m · ${e.playCount}p)"
            }
          } else {
            data.top5Artists.take(5).mapIndexed { i, a ->
              "#${i + 1} ${a.title} (${a.songCount}p)"
            }
          },
        )
      WrappedSlideKind.LISTENING_PLACE ->
        QuadPoster(
          "MY LISTENING PLACE",
          data.listeningPlace.placeName,
          data.listeningPlace.vibeTagline,
          data.listeningPlace.matchedSignals + data.listeningPlace.regionLabel,
        )
      WrappedSlideKind.YEAR_AS_BOOK ->
        QuadPoster(
          data.yearBook.editionLabel,
          data.yearBook.title,
          data.yearBook.subtitle,
          data.yearBook.chapters,
        )
      WrappedSlideKind.TIME_MACHINE ->
        QuadPoster(
          "ECHO TIME MACHINE",
          "Since ${data.timeMachine.memberSinceLabel}",
          data.timeMachine.growthLabel,
          data.timeMachine.years.takeLast(4).map {
            "${it.year}: ${it.totalMinutes}m · #1 ${it.topArtistName ?: it.uniqueArtists}"
          },
        )
      WrappedSlideKind.LISTENING_RECEIPTS -> {
        val catRows = data.monthlyReceipts.itemsFor(selectedReceiptCategory)
        val catSubtitle =
          when (selectedReceiptCategory) {
            ReceiptCategory.SONGS -> "${data.uniqueSongsCount} songs across ${data.yearLabel}"
            ReceiptCategory.ARTISTS -> "${data.uniqueArtistsCount} artists across ${data.yearLabel}"
            ReceiptCategory.ALBUMS -> "${data.uniqueAlbumsCount} albums explored"
            ReceiptCategory.PLAYLISTS -> "By tracks currently in your playlists"
            ReceiptCategory.PODCASTS -> "Cumulative episode progress logged"
          }
        val headline =
          if (selectedReceiptCategory == ReceiptCategory.PODCASTS) {
            "${formatThousands(data.totalPodcastMinutes)} MIN PROG"
          } else {
            "${formatThousands(data.totalMinutes)} MIN"
          }
        QuadPoster(
          "${selectedReceiptCategory.label.uppercase()} RECEIPT · ${data.yearLabel}",
          headline,
          catSubtitle,
          catRows.take(5).map { row ->
            val unit =
              if (selectedReceiptCategory == ReceiptCategory.PODCASTS)
                "${row.minutesListened}m prog"
              else "${row.minutesListened}m"
            "${row.monthShort}: ${row.primaryLabel} ($unit)"
          },
        )
      }
      WrappedSlideKind.THANK_YOU ->
        QuadPoster(
          "THANK YOU",
          data.thankYouNote.topArtistName,
          "and Echo creators",
          listOf(
            data.thankYouNote.artistMessage,
            data.thankYouNote.topPodcastShowName?.let { "Host shoutout: $it" }
              ?: "Here's to next year on Echo!",
          ),
        )
      WrappedSlideKind.ARTIST_TRADING_CARDS -> {
        val card =
          data.tradingCards.getOrNull(selectedTradingCardIndex) ?: data.tradingCards.firstOrNull()
        if (card != null) {
          QuadPoster(
            "#${card.rank} · ${card.rarityLabel}",
            card.artistName,
            "${card.primaryGenre} · ${card.fanTierLabel}",
            listOf(
              "${formatThousands(card.minutesListened)} min · ${card.playCount} plays",
              "${card.uniqueSongsPlayed} tracks spun",
              if (card.signatureTrackId != null) "Anthem: ${card.signatureTrackTitle}"
              else card.signatureTrackTitle,
            ),
          )
        } else {
          QuadPoster(
            "TOP ARTIST TRADING CARD",
            data.topArtist?.title ?: "-",
            "${data.uniqueArtistsCount} artists in rotation",
            listOf("${formatThousands(data.totalMinutes)} minutes listened"),
          )
        }
      }
      WrappedSlideKind.SUMMARY_POSTER ->
        QuadPoster(
          "ECHO WRAPPED ${data.yearLabel}",
          data.topSong?.title ?: "-",
          data.topArtist?.title ?: "-",
          listOf(
            "${formatThousands(data.totalMinutes)} minutes listened",
            "Listening Age: ${data.listeningAge.age}",
            "Status: ${data.soundStatus.headline}",
          ),
        )
    }

  Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
    Column {
      CardKicker(kicker, theme, dims)
      Spacer(Modifier.height(dims.d(10)))
      Text(
        bigTitle,
        style = displayStyle(dims.s(30f), 900, -0.03f),
        color = theme.composeHeadline,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(Modifier.height(dims.d(6)))
      Text(
        subTitle,
        style = bodyStyle(dims.s(12f), 700),
        color = theme.composeAccent,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }

    Column(
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(dims.d(14)))
        .background(surface)
        .padding(dims.d(14)),
      verticalArrangement = Arrangement.spacedBy(dims.d(7)),
    ) {
      bullets.forEach { line ->
        Text(
          "·  $line",
          style = bodyStyle(dims.s(10.5f), 600),
          color = theme.composeHeadline,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    StatTrio(data, theme, dims)
  }
}

private data class QuadPoster(
  val kicker: String,
  val title: String,
  val sub: String,
  val bullets: List<String>,
)

@Composable
private fun SpotlightLayout(data: WrappedData, theme: WrappedPosterTheme, dims: CardDims) {
  val song = data.topSong
  val plays = data.topSongStats?.songCountListened ?: 0
  val minutes = (data.topSongStats?.timeListened ?: 0L) / 60000L
  Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    CardKicker("MY SONG OF THE YEAR", theme, dims)
    Spacer(Modifier.height(dims.d(22)))
    Box(Modifier.size(dims.d(236)), contentAlignment = Alignment.Center) {
      Box(
        Modifier.size(dims.d(214))
          .rotate(6f)
          .clip(RoundedCornerShape(dims.d(16)))
          .background(theme.composeAccent),
      )
      CardImage(
        song?.thumbnailUrl,
        RoundedCornerShape(dims.d(16)),
        R.drawable.music_note,
        theme.composeHeadline,
        theme.composeBg2,
        Modifier.size(dims.d(214)).rotate(-3f).shadow(dims.d(18), RoundedCornerShape(dims.d(16))),
      )
    }
    Spacer(Modifier.height(dims.d(24)))
    Text(
      song?.title ?: "-",
      style = displayStyle(dims.s(32f), 800),
      color = theme.composeHeadline,
      textAlign = TextAlign.Center,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(dims.d(4)))
    Text(
      song.artistsText,
      style = bodyStyle(dims.s(14f), 700),
      color = theme.composeAccent,
      textAlign = TextAlign.Center,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Spacer(Modifier.height(dims.d(12)))
    if (plays > 0) {
      Box(
        Modifier.clip(CircleShape)
          .background(theme.composeHeadline.copy(alpha = 0.1f))
          .padding(horizontal = dims.d(12), vertical = dims.d(5)),
      ) {
        Text(
          if (minutes > 0) "Played $plays times  ·  $minutes min" else "Played $plays times",
          style = bodyStyle(dims.s(9f), 700),
          color = theme.composeHeadline,
        )
      }
    }
    Spacer(Modifier.weight(1f))
    StatTrio(data, theme, dims)
  }
}

@Composable
private fun StatTrio(data: WrappedData, theme: WrappedPosterTheme, dims: CardDims) {
  Row(
    Modifier.fillMaxWidth()
      .clip(RoundedCornerShape(dims.d(14)))
      .background(theme.composeHeadline.copy(alpha = 0.08f))
      .padding(vertical = dims.d(12)),
    horizontalArrangement = Arrangement.SpaceEvenly,
  ) {
    listOf(
        formatThousands(data.totalMinutes) to "MINUTES",
        formatThousands(data.uniqueSongsCount.toLong()) to "SONGS",
        formatThousands(data.uniqueArtistsCount.toLong()) to "ARTISTS",
      )
      .forEach { (value, label) ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            value,
            style = displayStyle(dims.s(20f), 800),
            color = theme.composeHeadline,
            maxLines = 1,
          )
          Text(label, style = labelStyle(dims.s(6.5f)), color = theme.composeAccent)
        }
      }
  }
}

@Composable
private fun NumbersLayout(data: WrappedData, theme: WrappedPosterTheme, dims: CardDims) {
  val surface = theme.composeHeadline.copy(alpha = 0.08f)
  Column(Modifier.fillMaxSize()) {
    CardKicker("MY YEAR, BY THE NUMBERS", theme, dims)
    Spacer(Modifier.height(dims.d(10)))
    BasicText(
      formatThousands(data.totalMinutes),
      style = displayStyle(dims.s(110f), 900, -0.05f).copy(color = theme.composeHeadline),
      maxLines = 1,
      autoSize = TextAutoSize.StepBased(minFontSize = dims.s(40f), maxFontSize = dims.s(110f)),
      modifier = Modifier.fillMaxWidth(),
    )
    Text(
      "minutes of music",
      style = accentStyle(dims.s(22f)),
      color = theme.composeAccent,
      modifier = Modifier.offset(y = dims.d(-6)),
    )
    Spacer(Modifier.height(dims.d(16)))
    val hours = String.format(java.util.Locale.US, "%.1f", data.totalMinutes / 60f)
    val tiles =
      listOf(
        formatThousands(data.uniqueSongsCount.toLong()) to "different songs",
        formatThousands(data.uniqueArtistsCount.toLong()) to "artists",
        formatThousands(data.uniqueAlbumsCount.toLong()) to "albums",
        hours to "hours",
      )
    tiles.chunked(2).forEach { pair ->
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(dims.d(10))) {
        pair.forEach { (value, label) ->
          Column(
            Modifier.weight(1f)
              .clip(RoundedCornerShape(dims.d(14)))
              .background(surface)
              .padding(horizontal = dims.d(14), vertical = dims.d(12)),
          ) {
            Text(
              value,
              style = displayStyle(dims.s(28f), 800),
              color = theme.composeHeadline,
              maxLines = 1,
            )
            Text(label, style = bodyStyle(dims.s(9f), 600), color = theme.composeSecondary)
          }
        }
      }
      Spacer(Modifier.height(dims.d(10)))
    }
    Spacer(Modifier.weight(1f))
    Text("LISTENING PERSONA", style = labelStyle(dims.s(7.5f)), color = theme.composeAccent)
    Text(
      data.dominantVibe,
      style = displayStyle(dims.s(30f), 800),
      color = theme.composeHeadline,
      maxLines = 1,
    )
    Text(
      personaLine(data.dominantVibe),
      style = bodyStyle(dims.s(11f), 500),
      color = theme.composeSecondary,
    )
    Spacer(Modifier.height(dims.d(14)))
    data.topArtist?.let { artist ->
      Row(
        Modifier.clip(CircleShape).background(surface).padding(end = dims.d(14)),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        CardImage(
          data.imageFor(artist),
          CircleShape,
          R.drawable.person,
          theme.composeHeadline,
          theme.composeBg2,
          Modifier.size(dims.d(30)),
        )
        Spacer(Modifier.width(dims.d(8)))
        Text("Most played  ", style = bodyStyle(dims.s(9f), 600), color = theme.composeSecondary)
        Text(
          artist.title,
          style = bodyStyle(dims.s(9.5f), 800),
          color = theme.composeHeadline,
          maxLines = 1,
        )
      }
    }
  }
}
