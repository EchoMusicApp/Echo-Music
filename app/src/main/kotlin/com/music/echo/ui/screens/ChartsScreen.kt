package echo.music.iad1tya.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ChartsPage
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.ListItemHeight
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.queues.YouTubeQueue
import echo.music.iad1tya.ui.component.IconButton
import echo.music.iad1tya.ui.component.LocalMenuState
import echo.music.iad1tya.ui.component.NavigationTitle
import echo.music.iad1tya.ui.component.YouTubeGridItem
import echo.music.iad1tya.ui.component.shimmer.GridItemPlaceHolder
import echo.music.iad1tya.ui.component.shimmer.ShimmerHost
import echo.music.iad1tya.ui.component.shimmer.TextPlaceholder
import echo.music.iad1tya.ui.menu.YouTubeAlbumMenu
import echo.music.iad1tya.ui.menu.YouTubeArtistMenu
import echo.music.iad1tya.ui.menu.YouTubePlaylistMenu
import echo.music.iad1tya.ui.menu.YouTubeSongMenu
import echo.music.iad1tya.ui.utils.backToMain
import echo.music.iad1tya.viewmodels.ChartsViewModel

/**
 * YouTube Music charts for one country, laid out like YouTube Music's own Charts tab: country
 * picker, chart playlists, genre charts and the ranked top artists.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChartsScreen(
  navController: NavController,
  viewModel: ChartsViewModel = hiltViewModel(),
) {
  val menuState = LocalMenuState.current
  val haptic = LocalHapticFeedback.current
  val playerConnection = LocalPlayerConnection.current ?: return
  val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
  val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
  val coroutineScope = rememberCoroutineScope()

  val chartsPage by viewModel.chartsPage.collectAsState()
  val isLoading by viewModel.isLoading.collectAsState()
  val error by viewModel.error.collectAsState()
  val country by viewModel.country.collectAsState()
  val topSongs by viewModel.topSongs.collectAsState()
  val topSongsFailed by viewModel.topSongsFailed.collectAsState()

  var showCountryPicker by rememberSaveable { mutableStateOf(false) }
  // The country list comes with the first page; keep it while another country loads.
  var countries by remember { mutableStateOf(emptyList<ChartsPage.Country>()) }
  LaunchedEffect(chartsPage) {
    chartsPage?.countries?.takeIf { it.isNotEmpty() }?.let { countries = it }
  }

  LaunchedEffect(Unit) { if (chartsPage == null) viewModel.loadCharts() }

  val countryName = countries.firstOrNull { it.code == country }?.name ?: country.orEmpty()

  fun openItem(item: YTItem) {
    when (item) {
      is SongItem ->
        if (item.id == mediaMetadata?.id) {
          playerConnection.togglePlayPause()
        } else {
          playerConnection.playQueue(YouTubeQueue.radio(item.toMediaMetadata()))
        }
      is AlbumItem -> navController.navigate("album/${item.id}")
      is ArtistItem -> navController.navigate("artist/${item.id}")
      is PlaylistItem -> navController.navigate("online_playlist/${item.id}")
    }
  }

  fun showItemMenu(item: YTItem) {
    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    menuState.show {
      when (item) {
        is SongItem ->
          YouTubeSongMenu(song = item, navController = navController, onDismiss = menuState::dismiss)
        is AlbumItem ->
          YouTubeAlbumMenu(
            albumItem = item,
            navController = navController,
            onDismiss = menuState::dismiss,
          )
        is ArtistItem -> YouTubeArtistMenu(artist = item, onDismiss = menuState::dismiss)
        is PlaylistItem ->
          YouTubePlaylistMenu(
            playlist = item,
            coroutineScope = coroutineScope,
            onDismiss = menuState::dismiss,
          )
      }
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.charts)) },
        navigationIcon = {
          IconButton(
            onClick = { navController.navigateUp() },
            onLongClick = { navController.backToMain() },
          ) {
            Icon(painter = painterResource(R.drawable.arrow_back), contentDescription = null)
          }
        },
      )
    },
  ) { paddingValues ->
    Box(modifier = Modifier.fillMaxSize().padding(top = paddingValues.calculateTopPadding())) {
      val page = chartsPage
      when {
        page == null && error != null && !isLoading ->
          Column(
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text(
              text = stringResource(R.string.error_unknown),
              style = MaterialTheme.typography.bodyLarge,
            )
            error?.let {
              Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
              )
            }
            TextButton(onClick = { viewModel.loadCharts() }) {
              Text(stringResource(R.string.retry))
            }
          }
        page == null ->
          ShimmerHost(modifier = Modifier.fillMaxSize()) {
            repeat(3) {
              TextPlaceholder(
                height = 36.dp,
                modifier = Modifier.padding(12.dp).fillMaxWidth(0.5f),
              )
              Row { repeat(2) { GridItemPlaceHolder() } }
            }
          }
        else ->
          LazyColumn(
            contentPadding =
              LocalPlayerAwareWindowInsets.current
                .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                .asPaddingValues(),
          ) {
            if (countries.isNotEmpty()) {
              item(key = "country") {
                AssistChip(
                  onClick = { showCountryPicker = true },
                  label = { Text(countryName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  trailingIcon = {
                    Icon(
                      painter = painterResource(R.drawable.expand_more),
                      contentDescription = stringResource(R.string.charts_country),
                      modifier = Modifier.size(18.dp),
                    )
                  },
                  modifier = Modifier.padding(horizontal = 16.dp),
                )
              }
            }
            // The country's main chart, ranked and playable right away.
            val topChart = page.topChart
            if (topChart != null && topSongs.isEmpty() && topSongsFailed && !isLoading) {
              item(key = "top_title") {
                NavigationTitle(
                  title = topChart.title,
                  onClick = { navController.navigate("online_playlist/${topChart.id}") },
                )
              }
              item(key = "top_retry") {
                androidx.compose.material3.TextButton(
                  onClick = viewModel::retryTopSongs,
                  modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                  Text(stringResource(R.string.retry))
                }
              }
            }
            if (topChart != null && topSongs.isNotEmpty()) {
              item(key = "top_title") {
                NavigationTitle(
                  title = topChart.title,
                  onClick = { navController.navigate("online_playlist/${topChart.id}") },
                  onPlayAllClick = {
                    playerConnection.playQueue(
                      YouTubeQueue(WatchEndpoint(playlistId = topChart.id)),
                    )
                  },
                )
              }
              item(key = "top_songs") {
                LazyHorizontalGrid(
                  rows = GridCells.Fixed(4),
                  contentPadding = PaddingValues(horizontal = 8.dp),
                  modifier = Modifier.fillMaxWidth().height(ListItemHeight * 4),
                ) {
                  itemsIndexed(items = topSongs, key = { _, song -> song.id }) { index, song ->
                    RankedRow(
                      item = song,
                      rank =
                        ChartsPage.Rank(
                          position = index + 1,
                          trend = ChartsPage.Trend.NEUTRAL,
                          subtitle = song.artists.joinToString { it.name },
                        ),
                      showTrend = false,
                      isActive = song.id == mediaMetadata?.id,
                      modifier =
                        Modifier.combinedClickable(
                          onClick = {
                            if (song.id == mediaMetadata?.id) {
                              playerConnection.togglePlayPause()
                            } else {
                              playerConnection.playQueue(
                                YouTubeQueue(
                                  WatchEndpoint(videoId = song.id, playlistId = topChart.id),
                                  preloadItem = song.toMediaMetadata(),
                                ),
                              )
                            }
                          },
                          onLongClick = { showItemMenu(song) },
                        ),
                    )
                  }
                }
              }
            }
            page.sections.forEachIndexed { index, section ->
              item(key = "title_$index") { NavigationTitle(title = section.title) }
              item(key = "row_$index") {
                if (section.ranks.isNotEmpty()) {
                  LazyHorizontalGrid(
                    rows = GridCells.Fixed(4),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.fillMaxWidth().height(ListItemHeight * 4),
                  ) {
                    items(items = section.items.distinctBy { it.id }, key = { it.id }) { item ->
                      RankedRow(
                        item = item,
                        rank = section.ranks[item.id],
                        modifier =
                          Modifier.combinedClickable(
                            onClick = { openItem(item) },
                            onLongClick = { showItemMenu(item) },
                          ),
                      )
                    }
                  }
                } else {
                  LazyRow(contentPadding = PaddingValues(horizontal = 8.dp)) {
                    items(items = section.items.distinctBy { it.id }, key = { it.id }) { item ->
                      YouTubeGridItem(
                        item = item,
                        isActive =
                          when (item) {
                            is SongItem -> mediaMetadata?.id == item.id
                            is AlbumItem -> mediaMetadata?.album?.id == item.id
                            else -> false
                          },
                        isPlaying = isPlaying,
                        coroutineScope = coroutineScope,
                        modifier =
                          Modifier.combinedClickable(
                            onClick = { openItem(item) },
                            onLongClick = { showItemMenu(item) },
                          ),
                      )
                    }
                  }
                }
              }
            }
          }
      }

      if (isLoading && chartsPage != null) {
        CircularProgressIndicator(modifier = Modifier.align(Alignment.TopCenter).padding(8.dp))
      }
    }
  }

  if (showCountryPicker) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = { showCountryPicker = false }, sheetState = sheetState) {
      Text(
        text = stringResource(R.string.charts_country),
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
      )
      LazyColumn(modifier = Modifier.fillMaxWidth()) {
        items(items = countries, key = { it.code }) { option ->
          val selected = option.code == country
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
              Modifier.fillMaxWidth()
                .clickable {
                  showCountryPicker = false
                  viewModel.selectCountry(option.code)
                }
                .padding(horizontal = 24.dp, vertical = 14.dp),
          ) {
            Text(
              text = option.name,
              style = MaterialTheme.typography.bodyLarge,
              fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
              color =
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.weight(1f),
            )
            if (selected) {
              Icon(
                painter = painterResource(R.drawable.check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
      }
    }
  }
}

/** A ranked chart row like YouTube Music's: position, trend arrow, round picture, name, subtitle. */
@Composable
private fun RankedRow(
  item: YTItem,
  rank: ChartsPage.Rank?,
  modifier: Modifier = Modifier,
  showTrend: Boolean = true,
  isActive: Boolean = false,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      Modifier.width(300.dp)
        .height(ListItemHeight)
        .clip(RoundedCornerShape(8.dp))
        .then(modifier)
        .padding(horizontal = 8.dp),
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.width(36.dp),
    ) {
      Text(
        text = rank?.position?.toString().orEmpty(),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
      when (rank?.trend?.takeIf { showTrend }) {
        ChartsPage.Trend.UP ->
          Icon(
            painter = painterResource(R.drawable.arrow_upward),
            contentDescription = null,
            tint = Color(0xFF34A853),
            modifier = Modifier.size(14.dp),
          )
        ChartsPage.Trend.DOWN ->
          Icon(
            painter = painterResource(R.drawable.arrow_downward),
            contentDescription = null,
            tint = Color(0xFFEA4335),
            modifier = Modifier.size(14.dp),
          )
        ChartsPage.Trend.NEUTRAL ->
          Icon(
            painter = painterResource(R.drawable.remove),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
          )
        null -> {}
      }
    }
    AsyncImage(
      model = item.thumbnail,
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier =
        Modifier.size(ListItemHeight - 16.dp)
          .clip(if (item is ArtistItem) CircleShape else RoundedCornerShape(6.dp)),
    )
    Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
      Text(
        text = item.title,
        style = MaterialTheme.typography.bodyLarge,
        color = if (isActive) MaterialTheme.colorScheme.primary else Color.Unspecified,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      rank?.subtitle?.let {
        Text(
          text = it,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
