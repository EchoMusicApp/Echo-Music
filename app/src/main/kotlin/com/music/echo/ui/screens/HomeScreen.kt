package echo.music.iad1tya.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.MediaItem
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import coil3.compose.AsyncImage
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.db.entities.Song
import echo.music.iad1tya.extensions.toMediaItem
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.PlayerConnection
import echo.music.iad1tya.playback.queues.ListQueue
import echo.music.iad1tya.playback.queues.YouTubeAlbumRadio
import echo.music.iad1tya.playback.queues.YouTubeQueue
import echo.music.iad1tya.spinn.SpinnPlayCircle
import echo.music.iad1tya.spinn.spinnCard
import echo.music.iad1tya.ui.component.LocalMenuState
import echo.music.iad1tya.ui.menu.SongMenu
import echo.music.iad1tya.ui.menu.YouTubeAlbumMenu
import echo.music.iad1tya.viewmodels.HomeViewModel
import java.util.Calendar
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DailyMixSize = 50

/** Fetched once per app run so that switching tabs does not ask the network again. */
private object HomeCache {
  var chill: List<SongItem> = emptyList()
  var extra: List<ExtraSection> = emptyList()
  var extraIndex: Int = 0
}

/** One more row of songs that is added when the listener keeps scrolling. */
private class ExtraSection(val title: String, val songs: List<SongItem>)

private val GenericTopics =
  listOf(
    "Bollywood hits", "Punjabi hits", "Bhojpuri hits", "Lofi beats", "Romantic songs",
    "Party songs", "90s hits", "Sad songs", "Workout songs", "Devotional songs",
    "Old classics", "Indie pop", "Hip hop", "Travel songs", "Instrumental",
  )
private val TopicSuffixes = listOf("", " new", " top", " playlist", " mix")

private fun Song.subtitle() = artists.joinToString { it.name }

private fun PlayerConnection.playList(title: String, items: List<MediaItem>, start: Int = 0) {
  if (items.isNotEmpty()) playQueue(ListQueue(title = title, items = items, startIndex = start))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("UNUSED_PARAMETER")
fun HomeScreen(
  navController: NavController,
  snackbarHostState: SnackbarHostState,
  viewModel: HomeViewModel = hiltViewModel(),
) {
  val playerConnection = LocalPlayerConnection.current ?: return
  val database = LocalDatabase.current
  val menuState = LocalMenuState.current
  val scope = rememberCoroutineScope()

  val quickPicks by viewModel.quickPicks.collectAsState()
  val homePage by viewModel.homePage.collectAsState()
  val explorePage by viewModel.explorePage.collectAsState()
  val isRefreshing by viewModel.isRefreshing.collectAsState()
  val isLoading by viewModel.isLoading.collectAsState()

  var chill by remember { mutableStateOf(HomeCache.chill) }
  var extra by remember { mutableStateOf(HomeCache.extra) }
  LaunchedEffect(isRefreshing) {
    if (chill.isEmpty()) {
      withContext(Dispatchers.IO) {
          YouTube.search("lofi chill", YouTube.SearchFilter.FILTER_SONG).getOrNull()
        }
        ?.items
        ?.filterIsInstance<SongItem>()
        ?.let {
          HomeCache.chill = it
          chill = it
        }
    }
  }

  // The mix is drawn from the listener's own songs and keeps the same order for a whole day.
  val day = remember { Calendar.getInstance().get(Calendar.DAY_OF_YEAR) }
  val ownMix by
    produceState(emptyList<Song>(), quickPicks != null) {
      value =
        withContext(Dispatchers.IO) {
          val pool =
            database.recentlyPlayedSongs(40).first() +
              quickPicks.orEmpty() +
              database.likedSongsByCreateDateAsc().first().takeLast(60)
          pool.distinctBy { it.id }.shuffled(Random(day)).take(DailyMixSize)
        }
    }
  val dailyMix: List<MediaItem> =
    remember(ownMix, homePage) {
      if (ownMix.isNotEmpty()) ownMix.map { it.toMediaItem() }
      else
        homePage
          ?.sections
          .orEmpty()
          .flatMap { it.items }
          .filterIsInstance<SongItem>()
          .distinctBy { it.id }
          .take(DailyMixSize)
          .map { it.toMediaItem() }
    }
  val mixCovers =
    remember(dailyMix) { dailyMix.mapNotNull { it.mediaMetadata.artworkUri?.toString() }.take(3) }

  // "On Repeat": the songs this listener played the most (falls back to liked songs).
  val onRepeat by
    produceState(emptyList<Song>()) {
      value =
        withContext(Dispatchers.IO) {
          val top = database.mostPlayedSongs(0L, 30).first()
          top.ifEmpty { database.likedSongsByCreateDateAsc().first().takeLast(30).reversed() }
        }
    }
  val newReleases = explorePage?.newReleaseAlbums.orEmpty().take(6)

  // The weekly / monthly / yearly recap pops up here when it is due.
  val context = androidx.compose.ui.platform.LocalContext.current
  val summaryName by
    echo.music.iad1tya.utils.rememberPreference(
      echo.music.iad1tya.constants.SpinnUserNameKey,
      defaultValue = "",
    )
  var dueSummary by remember {
    mutableStateOf<Pair<echo.music.iad1tya.spinn.SummaryDue, echo.music.iad1tya.spinn.SummaryData>?>(null)
  }
  LaunchedEffect(Unit) {
    dueSummary = echo.music.iad1tya.spinn.nextSummaryToShow(context, database)
  }
  dueSummary?.let { (due, data) ->
    echo.music.iad1tya.spinn.SpinnSummaryDialog(data, summaryName) {
      scope.launch {
        echo.music.iad1tya.spinn.markSummaryShown(context, due)
        dueSummary = echo.music.iad1tya.spinn.nextSummaryToShow(context, database)
      }
    }
  }

  val listState = rememberLazyListState()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val scrollToTop =
    backStackEntry?.savedStateHandle?.getStateFlow("scrollToTop", false)?.collectAsState()
  LaunchedEffect(scrollToTop?.value) {
    if (scrollToTop?.value == true) {
      listState.animateScrollToItem(0)
      backStackEntry?.savedStateHandle?.set("scrollToTop", false)
    }
  }
  // Keeps loading while the listener is near the bottom: first YouTube's own pages, then
  // endless extra rows made from the listener's artists and a list of topics.
  LaunchedEffect(Unit) {
    snapshotFlow {
        val info = listState.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
        (info.totalItemsCount > 0 && last >= info.totalItemsCount - 3) to info.totalItemsCount
      }
      .collect { (nearEnd, _) ->
        if (!nearEnd) return@collect
        val continuation = viewModel.homePage.value?.continuation
        if (continuation != null) {
          viewModel.loadMoreYouTubeItems(continuation)
        } else if (!viewModel.isLoading.value) {
          val artists =
            withContext(Dispatchers.IO) {
              database.recentlyPlayedSongs(30).first().flatMap { it.artists }.map { it.name }.distinct()
            }
          var attempts = 0
          while (attempts < 3) {
            attempts++
            val i = HomeCache.extraIndex++
            val (title, query) =
              if (i < artists.size) "More from ${artists[i]}" to artists[i]
              else {
                val j = i - artists.size
                val topic = GenericTopics[j % GenericTopics.size]
                val suffix = TopicSuffixes[(j / GenericTopics.size) % TopicSuffixes.size]
                topic to topic + suffix
              }
            val seen = extra.flatMap { it.songs }.map { it.id }.toSet()
            val songs =
              withContext(Dispatchers.IO) {
                YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).getOrNull()
              }
                ?.items
                ?.filterIsInstance<SongItem>()
                ?.filter { it.id !in seen }
                .orEmpty()
            if (songs.size >= 3) {
              extra = extra + ExtraSection(title, songs.take(15))
              HomeCache.extra = extra
              break
            }
          }
        }
      }
  }
  NetworkReload(onReload = viewModel::refresh)

  val insets = LocalPlayerAwareWindowInsets.current.asPaddingValues()

  PullToRefreshBox(
    isRefreshing = isRefreshing,
    onRefresh = {
      HomeCache.chill = emptyList()
      HomeCache.extra = emptyList()
      HomeCache.extraIndex = 0
      chill = emptyList()
      extra = emptyList()
      viewModel.refresh()
    },
    modifier = Modifier.fillMaxSize(),
  ) {
    LazyColumn(
      state = listState,
      contentPadding =
        PaddingValues(
          top = insets.calculateTopPadding() + 4.dp,
          bottom = insets.calculateBottomPadding() + 24.dp,
        ),
      modifier = Modifier.fillMaxSize(),
    ) {
      item(key = "daily_mix") {
        DailyMixCard(
          trackCount = dailyMix.size,
          covers = mixCovers,
          onPlay = { playerConnection.playList("Daily Mix 1", dailyMix) },
        )
      }
      item(key = "on_repeat") {
        MixCard(
          title = "On Repeat",
          line1 = "Your most played songs",
          line2 = if (onRepeat.isEmpty()) "Play a few songs to fill this" else "${onRepeat.size} songs",
          covers = onRepeat.take(3).map { it.song.thumbnailUrl.orEmpty() },
          onClick = { playerConnection.playList("On Repeat", onRepeat.map { it.toMediaItem() }) },
          onPlay = {
            playerConnection.playList("On Repeat", onRepeat.shuffled().map { it.toMediaItem() })
          },
        )
      }
      item(key = "chill_vibes") {
        MixCard(
          title = "Chill Vibes",
          line1 = "Relaxing & Lofi",
          line2 = null,
          covers = chill.take(1).map { it.thumbnail },
          onClick = { playerConnection.playList("Chill Vibes", chill.map { it.toMediaItem() }) },
          onPlay = {
            playerConnection.playList("Chill Vibes", chill.shuffled().map { it.toMediaItem() })
          },
        )
      }

      if (newReleases.isNotEmpty()) {
        item(key = "new_releases_title") {
          SectionTitle("New Releases", onMore = { navController.navigate("new_release") })
        }
        items(newReleases, key = { "release_${it.id}" }) { album: AlbumItem ->
          SpinnTrackRow(
            title = album.title,
            subtitle = album.artists?.joinToString { it.name }.orEmpty(),
            thumbnail = album.thumbnail,
            onClick = { navController.navigate("album/${album.id}") },
            onLongClick = {
              menuState.show {
                YouTubeAlbumMenu(
                  albumItem = album,
                  navController = navController,
                  onDismiss = menuState::dismiss,
                )
              }
            },
            onPlay = { playerConnection.playQueue(YouTubeAlbumRadio(album.playlistId)) },
          )
        }
      }

      val picks = quickPicks.orEmpty().distinctBy { it.id }.take(5)
      if (picks.isNotEmpty()) {
        item(key = "quick_picks_title") { SectionTitle("Quick picks") }
        items(picks, key = { "pick_${it.id}" }) { song ->
          SpinnTrackRow(
            title = song.song.title,
            subtitle = song.subtitle(),
            thumbnail = song.song.thumbnailUrl,
            onClick = { playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata())) },
            onLongClick = {
              menuState.show {
                SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss)
              }
            },
            onPlay = { playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata())) },
          )
        }
      }

      homePage?.sections.orEmpty().forEachIndexed { index, section ->
        item(key = "section_title_$index") { SectionTitle(section.title) }
        item(key = "section_row_$index") {
          LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            items(section.items.distinctBy { it.id }, key = { it.id }) { item ->
              CoverTile(item) {
                when (item) {
                  is SongItem ->
                    scope.launch {
                      playerConnection.playQueue(YouTubeQueue.radio(item.toMediaMetadata()))
                    }
                  is AlbumItem -> navController.navigate("album/${item.id}")
                  is ArtistItem -> navController.navigate("artist/${item.id}")
                  is PlaylistItem ->
                    when (val id = item.id.removePrefix("VL")) {
                      "LM" -> navController.navigate("auto_playlist/liked")
                      "SE" -> navController.navigate("auto_playlist/downloaded")
                      else -> navController.navigate("online_playlist/$id")
                    }
                }
              }
            }
          }
        }
      }

      extra.forEachIndexed { index, section ->
        item(key = "extra_title_$index") { SectionTitle(section.title) }
        item(key = "extra_row_$index") {
          LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            items(section.songs, key = { it.id }) { song ->
              CoverTile(song) {
                scope.launch { playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata())) }
              }
            }
          }
        }
      }

      item(key = "end_loader") {
        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
      }

      if (isLoading && homePage == null) {
        item(key = "loading") {
          Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
          }
        }
      }
    }
  }
}

/** The large hero card: the first song's artwork with the day's covers, or colour waves. */
@Composable
private fun DailyMixCard(trackCount: Int, covers: List<String>, onPlay: () -> Unit) {
  val shape = RoundedCornerShape(30.dp)
  Box(
    Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
      .fillMaxWidth()
      .height(232.dp)
      .shadow(12.dp, shape, spotColor = Color(0x554B5BD6), ambientColor = Color(0x334B5BD6))
      .clip(shape)
      .background(
        Brush.linearGradient(listOf(Color(0xFFB9B2F5), Color(0xFFF2C4DA), Color(0xFFFFC9A8))),
      )
      .clickable(onClick = onPlay),
  ) {
    if (covers.isNotEmpty()) {
      AsyncImage(
        model = covers.first().replace(Regex("=w\\d+-h\\d+"), "=w720-h720"),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.matchParentSize(),
      )
      Box(
        Modifier.matchParentSize()
          .background(
            Brush.verticalGradient(
              listOf(Color(0x22000000), Color(0x55000000), Color(0xCC000000)),
            ),
          ),
      )
      // The next songs, fanned in the top corner.
      Row(
        horizontalArrangement = Arrangement.spacedBy((-18).dp),
        modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
      ) {
        covers.drop(1).take(2).forEach { url ->
          Box(Modifier.border(2.dp, Color.White, RoundedCornerShape(14.dp))) { Cover(url, 56.dp) }
        }
      }
    } else {
      Canvas(Modifier.matchParentSize()) {
        val w = size.width
        val h = size.height
        fun wave(start: Float, lift: Float, colors: List<Color>) {
          val path =
            Path().apply {
              moveTo(0f, h * start)
              cubicTo(w * 0.22f, h * (start - lift), w * 0.38f, h * (start + lift), w * 0.6f, h * start)
              cubicTo(w * 0.78f, h * (start - lift * 0.8f), w * 0.9f, h * (start - lift * 0.2f), w, h * (start - lift))
              lineTo(w, h)
              lineTo(0f, h)
              close()
            }
          drawPath(path, Brush.horizontalGradient(colors))
        }
        wave(0.34f, 0.22f, listOf(Color(0xCC7FA8FF), Color(0x99E7A6E8), Color(0xCCFFB7A8)))
        wave(0.52f, 0.20f, listOf(Color(0xCC5B7CF0), Color(0xAA9C7BE6), Color(0xAAF2A0C0)))
        wave(0.70f, 0.14f, listOf(Color(0xEE4A55B8), Color(0xDD6A5ABF), Color(0xCC9A72C4)))
      }
    }
    Row(
      verticalAlignment = Alignment.Bottom,
      modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(20.dp),
    ) {
      Column(Modifier.weight(1f)) {
        Text(
          "Daily Mix 1",
          style = MaterialTheme.typography.headlineMedium,
          fontWeight = FontWeight.Bold,
          color = Color.White,
        )
        Text(
          if (trackCount > 0) "Made for you • $trackCount tracks" else "Play a few songs to build it",
          style = MaterialTheme.typography.bodyMedium,
          color = Color.White.copy(alpha = 0.9f),
        )
      }
      SpinnPlayCircle(size = 54.dp, background = Color.White, tint = Color(0xFF0A59F7))
    }
  }
}

@Composable
private fun MixCard(
  title: String,
  line1: String,
  line2: String?,
  covers: List<String>,
  onClick: () -> Unit,
  onPlay: () -> Unit,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
        .fillMaxWidth()
        .spinnCard()
        .clickable(onClick = onClick)
        .padding(16.dp),
  ) {
    // Up to three covers, fanned out behind each other.
    Box(Modifier.size(width = 82.dp, height = 72.dp), contentAlignment = Alignment.CenterEnd) {
      if (covers.isEmpty()) {
        Cover(null, 68.dp)
      } else {
        covers.asReversed().forEachIndexed { i, url ->
          val depth = covers.size - 1 - i
          Box(Modifier.offset(x = (-7 * depth).dp, y = (-3 * depth).dp)) {
            Cover(url, (68 - 6 * depth).dp)
          }
        }
      }
    }
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
      Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
      Text(
        line1,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
      if (line2 != null) {
        Text(
          line2,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
        )
      }
    }
    SpinnPlayCircle(Modifier.clip(CircleShape).clickable(onClick = onPlay))
  }
}

@Composable
private fun Cover(url: String?, size: Dp) {
  val px = with(LocalDensity.current) { size.roundToPx() }
  Box(
    Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
    contentAlignment = Alignment.Center,
  ) {
    Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    if (url != null) {
      AsyncImage(
        model = url.replace(Regex("=w\\d+-h\\d+"), "=w$px-h$px"),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

@Composable
private fun SectionTitle(title: String, onMore: (() -> Unit)? = null) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      Modifier.fillMaxWidth()
        .then(if (onMore != null) Modifier.clickable(onClick = onMore) else Modifier)
        .padding(start = 20.dp, end = 16.dp, top = 22.dp, bottom = 10.dp),
  ) {
    Text(
      title,
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (onMore != null) {
      Icon(
        Icons.Rounded.KeyboardArrowRight,
        contentDescription = "More",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/** Cover, title, artist and a small play button, with a hairline under the text. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SpinnTrackRow(
  title: String,
  subtitle: String,
  thumbnail: String?,
  onClick: () -> Unit,
  onPlay: () -> Unit,
  onLongClick: (() -> Unit)? = null,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      Modifier.fillMaxWidth()
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
        .padding(horizontal = 20.dp),
  ) {
    Box(Modifier.padding(vertical = 8.dp)) { Cover(thumbnail, 58.dp) }
    Column(Modifier.weight(1f).padding(start = 14.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(73.dp)) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
          Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        SpinnPlayCircle(
          modifier = Modifier.clip(CircleShape).clickable(onClick = onPlay),
          size = 36.dp,
          background = MaterialTheme.colorScheme.surfaceContainerHigh,
          tint = MaterialTheme.colorScheme.onSurface,
        )
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    }
  }
}

@Composable
private fun CoverTile(item: YTItem, onClick: () -> Unit) {
  Column(Modifier.width(140.dp).clickable(onClick = onClick)) {
    Box(
      Modifier.size(140.dp)
        .clip(if (item is ArtistItem) CircleShape else RoundedCornerShape(20.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
      AsyncImage(
        model = item.thumbnail,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
    }
    Text(
      item.title,
      style = MaterialTheme.typography.bodyMedium,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(top = 8.dp),
    )
  }
}
