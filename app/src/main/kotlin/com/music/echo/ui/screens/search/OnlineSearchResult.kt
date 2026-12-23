package echo.music.iad1tya.ui.screens.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.YouTube.SearchFilter.Companion.FILTER_ALBUM
import com.music.innertube.YouTube.SearchFilter.Companion.FILTER_ARTIST
import com.music.innertube.YouTube.SearchFilter.Companion.FILTER_COMMUNITY_PLAYLIST
import com.music.innertube.YouTube.SearchFilter.Companion.FILTER_EPISODE
import com.music.innertube.YouTube.SearchFilter.Companion.FILTER_FEATURED_PLAYLIST
import com.music.innertube.YouTube.SearchFilter.Companion.FILTER_PODCAST
import com.music.innertube.YouTube.SearchFilter.Companion.FILTER_SONG
import com.music.innertube.YouTube.SearchFilter.Companion.FILTER_VIDEO
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.MiniPlayerBottomSpacing
import echo.music.iad1tya.constants.MiniPlayerHeight
import echo.music.iad1tya.constants.NavigationBarHeight
import echo.music.iad1tya.constants.PauseSearchHistoryKey
import echo.music.iad1tya.db.entities.SearchHistory
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.queues.YouTubeQueue
import echo.music.iad1tya.ui.component.ChipsRow
import echo.music.iad1tya.ui.component.EmptyPlaceholder
import echo.music.iad1tya.ui.component.LocalMenuState
import echo.music.iad1tya.ui.component.NavigationTitle
import echo.music.iad1tya.ui.component.YouTubeListItem
import echo.music.iad1tya.ui.component.shimmer.ListItemPlaceHolder
import echo.music.iad1tya.ui.component.shimmer.ShimmerHost
import echo.music.iad1tya.ui.menu.YouTubeAlbumMenu
import echo.music.iad1tya.ui.menu.YouTubeArtistMenu
import echo.music.iad1tya.ui.menu.YouTubePlaylistMenu
import echo.music.iad1tya.ui.menu.YouTubeSongMenu
import echo.music.iad1tya.ui.theme.NothingRed
import echo.music.iad1tya.ui.theme.NothingTextStyles
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.utils.listItemShape
import echo.music.iad1tya.utils.rememberPreference
import echo.music.iad1tya.viewmodels.OnlineSearchViewModel
import java.net.URLDecoder
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun OnlineSearchResult(
  navController: NavController,
  viewModel: OnlineSearchViewModel = hiltViewModel(),
  pureBlack: Boolean = false,
) {
  val database = LocalDatabase.current
  val menuState = LocalMenuState.current
  val playerConnection = LocalPlayerConnection.current ?: return
  val haptic = LocalHapticFeedback.current
  val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
  val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

  val coroutineScope = rememberCoroutineScope()
  val lazyListState = rememberLazyListState()
  val focusManager = LocalFocusManager.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val pauseSearchHistory by rememberPreference(PauseSearchHistoryKey, defaultValue = false)

  var isSearchFocused by remember { mutableStateOf(false) }
  var isInitialFocus by remember { mutableStateOf(true) }

  BackHandler(enabled = isSearchFocused) {
    isSearchFocused = false
    focusManager.clearFocus(force = true)
    keyboardController?.hide()
  }

  val encodedQuery = navController.currentBackStackEntry?.arguments?.getString("query") ?: ""
  val decodedQuery =
    remember(encodedQuery) {
      try {
        URLDecoder.decode(encodedQuery, "UTF-8")
      } catch (e: Exception) {
        encodedQuery
      }
    }

  var query by
    rememberSaveable(stateSaver = TextFieldValue.Saver) {
      mutableStateOf(TextFieldValue(decodedQuery, TextRange(decodedQuery.length)))
    }

  val onSearch: (String) -> Unit = remember {
    { searchQuery ->
      if (searchQuery.isNotEmpty()) {
        isSearchFocused = false
        isInitialFocus = true
        focusManager.clearFocus(force = true)
        keyboardController?.hide()

        navController.navigate("search/${URLEncoder.encode(searchQuery.trim(), "UTF-8")}") {
          popUpTo("search/${URLEncoder.encode(decodedQuery, "UTF-8")}") { inclusive = true }

          if (!pauseSearchHistory) {
            coroutineScope.launch(Dispatchers.IO) {
              database.query { insert(SearchHistory(query = searchQuery)) }
            }
          }
        }
      }
    }
  }

  LaunchedEffect(decodedQuery) {
    isSearchFocused = false
    isInitialFocus = true
    query = TextFieldValue(decodedQuery, TextRange(decodedQuery.length))
    focusManager.clearFocus(force = true)
    keyboardController?.hide()
    delay(400)
    isInitialFocus = false
  }

  val searchFilter by viewModel.filter.collectAsState()
  val searchSummary = viewModel.summaryPage
  val itemsPage by
    remember(searchFilter) {
      derivedStateOf { searchFilter?.value?.let { viewModel.viewStateMap[it] } }
    }

  LaunchedEffect(lazyListState) {
    snapshotFlow { lazyListState.layoutInfo.visibleItemsInfo.any { it.key == "loading" } }
      .collect { shouldLoadMore ->
        if (!shouldLoadMore) return@collect
        viewModel.loadMore()
      }
  }

  val ytItemContent: @Composable LazyItemScope.(YTItem, Int, Int) -> Unit =
    { item: YTItem, index: Int, size: Int ->
      val longClick = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show {
          when (item) {
            is SongItem ->
              YouTubeSongMenu(
                song = item,
                navController = navController,
                onDismiss = menuState::dismiss,
              )
            is AlbumItem ->
              YouTubeAlbumMenu(
                albumItem = item,
                navController = navController,
                onDismiss = menuState::dismiss,
              )
            is ArtistItem ->
              YouTubeArtistMenu(
                artist = item,
                onDismiss = menuState::dismiss,
              )
            is PlaylistItem ->
              YouTubePlaylistMenu(
                playlist = item,
                coroutineScope = coroutineScope,
                onDismiss = menuState::dismiss,
              )
          }
        }
      }
      YouTubeListItem(
        item = item,
        isActive =
          when (item) {
            is SongItem -> mediaMetadata?.id == item.id
            is AlbumItem -> mediaMetadata?.album?.id == item.id
            else -> false
          },
        isPlaying = isPlaying,
        shape = listItemShape(index, size),
        trailingContent = {
          IconButton(
            onClick = longClick,
          ) {
            Icon(
              painter = painterResource(R.drawable.more_vert),
              contentDescription = null,
            )
          }
        },
        modifier =
          Modifier.combinedClickable(
              onClick = {
                when (item) {
                  is SongItem -> {
                    if (item.id == mediaMetadata?.id) {
                      playerConnection.togglePlayPause()
                    } else {
                      playerConnection.playQueue(
                        YouTubeQueue(WatchEndpoint(videoId = item.id), item.toMediaMetadata()),
                      )
                    }
                  }
                  is AlbumItem -> navController.navigate("album/${item.id}")
                  is ArtistItem -> navController.navigate("artist/${item.id}")
                  is PlaylistItem -> navController.navigate("online_playlist/${item.id}")
                }
              },
              onLongClick = longClick,
            )
            .animateItem(),
      )
    }

  val isNothing = MaterialTheme.isNothingTheme
  val nothingTokens = MaterialTheme.nothing
  Column(
    modifier =
      Modifier.fillMaxSize()
        .background(
          when {
            isNothing -> nothingTokens.canvas
            pureBlack -> Color.Black
            else -> MaterialTheme.colorScheme.background
          },
        )
        .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top)),
  ) {
    OutlinedTextField(
      value = query,
      onValueChange = { newQuery -> query = newQuery },
      textStyle =
        if (isNothing) NothingTextStyles.body.copy(color = nothingTokens.textPrimary)
        else androidx.compose.material3.LocalTextStyle.current,
      placeholder = {
        Text(
          text =
            if (isNothing) stringResource(R.string.search_yt_music).uppercase()
            else stringResource(R.string.search_yt_music),
          style =
            if (isNothing) NothingTextStyles.monoTimer else MaterialTheme.typography.bodyLarge,
          color =
            if (isNothing) nothingTokens.textSecondary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      },
      leadingIcon = {
        IconButton(onClick = { navController.navigateUp() }) {
          Icon(
            painter = painterResource(R.drawable.arrow_back),
            contentDescription = stringResource(R.string.dismiss),
            tint =
              if (isNothing) nothingTokens.textPrimary
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      },
      trailingIcon = {
        if (query.text.isNotEmpty()) {
          IconButton(onClick = { query = TextFieldValue("") }) {
            Icon(
              painter = painterResource(R.drawable.close),
              contentDescription = null,
              tint =
                if (isNothing) nothingTokens.textSecondary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      },
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      keyboardActions = KeyboardActions(onSearch = { onSearch(query.text) }),
      singleLine = true,
      shape = if (isNothing) CircleShape else RoundedCornerShape(28.dp),
      colors =
        if (isNothing) {
          OutlinedTextFieldDefaults.colors(
            focusedContainerColor = nothingTokens.surface2,
            unfocusedContainerColor = nothingTokens.surface1,
            focusedBorderColor = nothingTokens.textPrimary,
            unfocusedBorderColor = nothingTokens.border,
            cursorColor = NothingRed,
            focusedTextColor = nothingTokens.textPrimary,
            unfocusedTextColor = nothingTokens.textPrimary,
          )
        } else {
          OutlinedTextFieldDefaults.colors(
            focusedContainerColor =
              if (pureBlack) MaterialTheme.colorScheme.surface
              else MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor =
              if (pureBlack) MaterialTheme.colorScheme.surface
              else MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedBorderColor = Color.Transparent,
            unfocusedBorderColor = Color.Transparent,
          )
        },
      modifier =
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).onFocusChanged {
          focusState ->
          if (focusState.isFocused && !isInitialFocus) {
            isSearchFocused = true
          }
        },
    )

    Box(modifier = Modifier.weight(1f)) {
      Column(modifier = Modifier.fillMaxWidth()) {
        ChipsRow(
          chips =
            listOf(
              null to stringResource(R.string.filter_all),
              FILTER_SONG to stringResource(R.string.filter_songs),
              FILTER_VIDEO to stringResource(R.string.filter_videos),
              FILTER_ALBUM to stringResource(R.string.filter_albums),
              FILTER_ARTIST to stringResource(R.string.filter_artists),
              FILTER_COMMUNITY_PLAYLIST to stringResource(R.string.filter_community_playlists),
              FILTER_FEATURED_PLAYLIST to stringResource(R.string.filter_featured_playlists),
              FILTER_PODCAST to stringResource(R.string.filter_podcasts),
              FILTER_EPISODE to stringResource(R.string.filter_episodes),
            ),
          currentValue = searchFilter,
          onValueUpdate = {
            if (viewModel.filter.value != it) {
              viewModel.filter.value = it
            }
            coroutineScope.launch { lazyListState.animateScrollToItem(0) }
          },
          modifier = Modifier.fillMaxWidth(),
        )

        LazyColumn(
          state = lazyListState,
          contentPadding = WindowInsets.systemBars.only(WindowInsetsSides.Bottom).asPaddingValues(),
          modifier = Modifier.fillMaxWidth(),
        ) {
          if (searchFilter == null) {
            // What the search is most likely for, of any kind, then everything by kind.
            val top = searchSummary?.ranked.orEmpty().take(TOP_RESULTS)
            if (top.isNotEmpty()) {
              item(key = "top_title") { NavigationTitle(stringResource(R.string.top_result)) }

              itemsIndexed(items = top, key = { _, item -> "top/${item.id}" }) { index, item ->
                ytItemContent(item, index, top.size)
              }
            }

            // Keyed by position: two sections can have the same title, and a repeated key crashes the list.
            searchSummary?.summaries?.forEachIndexed { section, summary ->
              item(key = "title/$section") {
                NavigationTitle(
                  when (summary.title) {
                    "Songs" -> stringResource(R.string.filter_songs)
                    "Videos" -> stringResource(R.string.filter_videos)
                    "Albums" -> stringResource(R.string.filter_albums)
                    "Artists" -> stringResource(R.string.filter_artists)
                    "Playlists" -> stringResource(R.string.filter_playlists)
                    "Episodes" -> stringResource(R.string.filter_episodes)
                    else -> summary.title
                  },
                )
              }

              itemsIndexed(
                items = summary.items,
                key = { index, item -> "section$section/${item.id}/$index" },
              ) { index, item ->
                ytItemContent(item, index, summary.items.size)
              }
            }

            if (viewModel.summaryLoading && searchSummary != null) {
              item(key = "more_coming") { ShimmerHost { repeat(5) { ListItemPlaceHolder() } } }
            } else if (searchSummary?.summaries?.isEmpty() == true && top.isEmpty()) {
              item {
                EmptyPlaceholder(
                  icon = R.drawable.search,
                  text = stringResource(R.string.no_results_found),
                )
              }
            }
          } else {
            itemsIndexed(
              items = itemsPage?.items.orEmpty().distinctBy { it.id },
              key = { _, it -> "filtered_${it.id}" },
            ) { index, item ->
              ytItemContent(item, index, itemsPage?.items.orEmpty().distinctBy { it.id }.size)
            }

            if (itemsPage?.continuation != null) {
              item(key = "loading") { ShimmerHost { repeat(3) { ListItemPlaceHolder() } } }
            }

            if (itemsPage?.items?.isEmpty() == true) {
              item {
                EmptyPlaceholder(
                  icon = R.drawable.search,
                  text = stringResource(R.string.no_results_found),
                )
              }
            }
          }

          if (
            searchFilter == null && searchSummary == null ||
              searchFilter != null && itemsPage == null
          ) {
            item { ShimmerHost { repeat(8) { ListItemPlaceHolder() } } }
          }

          item(key = "bottom_spacer") {
            Spacer(
              modifier =
                Modifier.height(MiniPlayerHeight + MiniPlayerBottomSpacing + NavigationBarHeight),
            )
          }
        }
      }
      if (isSearchFocused) {
        OnlineSearchScreen(
          query = query.text,
          onQueryChange = { query = it },
          navController = navController,
          onSearch = onSearch,
          onDismiss = {
            isSearchFocused = false
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
          },
          pureBlack = pureBlack,
        )
      }
    }
  }
}

/** How many results of any kind come before the sections by kind. */
private const val TOP_RESULTS = 6
