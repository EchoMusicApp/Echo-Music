package echo.music.iad1tya.ui.screens.search

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.utils.YouTubeUrlParser
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.SuggestionItemHeight
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.queues.YouTubeQueue
import echo.music.iad1tya.ui.component.LocalMenuState
import echo.music.iad1tya.ui.component.YouTubeListItem
import echo.music.iad1tya.ui.menu.YouTubeAlbumMenu
import echo.music.iad1tya.ui.menu.YouTubeArtistMenu
import echo.music.iad1tya.ui.menu.YouTubePlaylistMenu
import echo.music.iad1tya.ui.menu.YouTubeSongMenu
import echo.music.iad1tya.ui.theme.NothingTextStyles
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.utils.getGroupedShape
import echo.music.iad1tya.utils.listItemShape
import echo.music.iad1tya.viewmodels.OnlineSearchSuggestionViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.drop

@OptIn(
  ExperimentalFoundationApi::class,
  ExperimentalComposeUiApi::class,
  ExperimentalMaterial3Api::class,
  FlowPreview::class,
)
@Composable
fun OnlineSearchScreen(
  query: String,
  onQueryChange: (TextFieldValue) -> Unit,
  navController: NavController,
  onSearch: (String) -> Unit,
  onDismiss: () -> Unit,
  pureBlack: Boolean,
  viewModel: OnlineSearchSuggestionViewModel = hiltViewModel(),
) {
  val database = LocalDatabase.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val menuState = LocalMenuState.current
  val playerConnection = LocalPlayerConnection.current ?: return

  val scope = rememberCoroutineScope()

  val haptic = LocalHapticFeedback.current
  val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
  val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

  val coroutineScope = rememberCoroutineScope()
  val viewState by viewModel.viewState.collectAsState()

  val lazyListState = rememberLazyListState()

  LaunchedEffect(Unit) {
    snapshotFlow { lazyListState.firstVisibleItemScrollOffset }
      .drop(1)
      .collect { keyboardController?.hide() }
  }

  LaunchedEffect(query) {
    if (YouTubeUrlParser.isYouTubeUrl(query)) {
      viewModel.query.value = query
    } else {
      // Short: a request for every few letters, and none cancels the one before it.
      kotlinx.coroutines.delay(100L)
      viewModel.query.value = query
    }
  }

  val isNothing = MaterialTheme.isNothingTheme
  val nothingTokens = MaterialTheme.nothing
  val canvasBg =
    when {
      isNothing -> nothingTokens.canvas
      pureBlack -> Color.Black
      else -> MaterialTheme.colorScheme.background
    }

  LazyColumn(
    state = lazyListState,
    contentPadding =
      LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom).asPaddingValues(),
    modifier = Modifier.fillMaxSize().background(canvasBg),
  ) {
    if (viewState.history.isNotEmpty()) {
      item(key = "history_header") {
        Text(
          text =
            if (isNothing) stringResource(R.string.search_history).uppercase()
            else stringResource(R.string.search_history),
          style =
            if (isNothing) NothingTextStyles.sectionHeader
            else MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = if (isNothing) nothingTokens.textPrimary else MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp).animateItem(),
        )
      }
    }

    itemsIndexed(viewState.history, key = { _, it -> "history_${it.query}" }) { index, history ->
      SuggestionItem(
        query = history.query,
        online = false,
        shape = getGroupedShape(index, viewState.history.size),
        onClick = {
          onSearch(history.query)
          onDismiss()
        },
        onDelete = { database.query { delete(history) } },
        onFillTextField = {
          onQueryChange(TextFieldValue(history.query, TextRange(history.query.length)))
        },
        modifier = Modifier.animateItem(),
        pureBlack = pureBlack,
      )
    }

    if (viewState.history.isNotEmpty() && viewState.suggestions.isNotEmpty()) {
      item(key = "history_suggestion_spacer") {
        Spacer(modifier = Modifier.height(16.dp).animateItem())
      }
    }

    if (viewState.suggestions.isNotEmpty()) {
      item(key = "suggestions_header") {
        Text(
          text =
            if (isNothing) stringResource(R.string.suggestions).uppercase()
            else stringResource(R.string.suggestions),
          style =
            if (isNothing) NothingTextStyles.sectionHeader
            else MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = if (isNothing) nothingTokens.textPrimary else MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp).animateItem(),
        )
      }
    }

    itemsIndexed(viewState.suggestions, key = { _, it -> "suggestion_$it" }) { index, query ->
      SuggestionItem(
        query = query,
        online = true,
        shape = getGroupedShape(index, viewState.suggestions.size),
        onClick = {
          onSearch(query)
          onDismiss()
        },
        onFillTextField = { onQueryChange(TextFieldValue(query, TextRange(query.length))) },
        modifier = Modifier.animateItem(),
        pureBlack = pureBlack,
      )
    }

    if (viewState.suggestions.isNotEmpty()) {
      item(key = "suggestions_bottom_spacer") {
        Spacer(modifier = Modifier.height(16.dp).animateItem())
      }
    }

    if (viewState.items.isNotEmpty()) {
      item(key = "search_divider") {
        Text(
          text =
            stringResource(
              if (viewState.isFromLink) R.string.parsed_from_link else R.string.top_result,
            ),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(start = 16.dp, top = 8.dp).animateItem(),
        )
      }
      item(key = "search_divider_spacer") { Spacer(modifier = Modifier.height(8.dp)) }
    }

    itemsIndexed(viewState.items, key = { _, it -> "item_${it.id}" }) { index, item ->
      YouTubeListItem(
        item = item,
        isActive =
          when (item) {
            is SongItem -> mediaMetadata?.id == item.id
            is AlbumItem -> mediaMetadata?.album?.id == item.id
            else -> false
          },
        isPlaying = isPlaying,
        shape = listItemShape(index, viewState.items.size),
        trailingContent = {
          IconButton(
            onClick = {
              menuState.show {
                when (item) {
                  is SongItem ->
                    YouTubeSongMenu(
                      song = item,
                      navController = navController,
                      onDismiss = {
                        menuState.dismiss()
                        onDismiss()
                      },
                    )
                  is AlbumItem ->
                    YouTubeAlbumMenu(
                      albumItem = item,
                      navController = navController,
                      onDismiss = {
                        menuState.dismiss()
                        onDismiss()
                      },
                    )
                  is ArtistItem ->
                    YouTubeArtistMenu(
                      artist = item,
                      onDismiss = {
                        menuState.dismiss()
                        onDismiss()
                      },
                    )
                  is PlaylistItem ->
                    YouTubePlaylistMenu(
                      playlist = item,
                      coroutineScope = scope,
                      onDismiss = {
                        menuState.dismiss()
                        onDismiss()
                      },
                    )
                }
              }
            },
          ) {
            Icon(painter = painterResource(R.drawable.more_vert), contentDescription = null)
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
                      playerConnection.playQueue(YouTubeQueue.radio(item.toMediaMetadata()))
                      onDismiss()
                    }
                  }
                  is AlbumItem -> {
                    navController.navigate("album/${item.id}")
                    onDismiss()
                  }
                  is ArtistItem -> {
                    navController.navigate("artist/${item.id}")
                    onDismiss()
                  }
                  is PlaylistItem -> {
                    navController.navigate("online_playlist/${item.id}")
                    onDismiss()
                  }
                }
              },
              onLongClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                menuState.show {
                  when (item) {
                    is SongItem ->
                      YouTubeSongMenu(
                        song = item,
                        navController = navController,
                        onDismiss = {
                          menuState.dismiss()
                          onDismiss()
                        },
                      )
                    is AlbumItem ->
                      YouTubeAlbumMenu(
                        albumItem = item,
                        navController = navController,
                        onDismiss = {
                          menuState.dismiss()
                          onDismiss()
                        },
                      )
                    is ArtistItem ->
                      YouTubeArtistMenu(
                        artist = item,
                        onDismiss = {
                          menuState.dismiss()
                          onDismiss()
                        },
                      )
                    is PlaylistItem ->
                      YouTubePlaylistMenu(
                        playlist = item,
                        coroutineScope = coroutineScope,
                        onDismiss = {
                          menuState.dismiss()
                          onDismiss()
                        },
                      )
                  }
                }
              },
            )
            .background(
              when {
                isNothing -> nothingTokens.surface1
                pureBlack -> Color.Black
                else -> MaterialTheme.colorScheme.surface
              },
            )
            .animateItem(),
      )
    }
  }
}

@Composable
fun SuggestionItem(
  modifier: Modifier = Modifier,
  query: String,
  online: Boolean,
  shape: Shape,
  onClick: () -> Unit,
  onDelete: () -> Unit = {},
  onFillTextField: () -> Unit,
  pureBlack: Boolean,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      modifier
        .padding(horizontal = 16.dp, vertical = 1.dp)
        .fillMaxWidth()
        .height(SuggestionItemHeight)
        // On the background like the other lists; the shape still rounds the touch ripple.
        .clip(shape)
        .clickable(onClick = onClick)
        .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal)),
  ) {
    Icon(
      painterResource(if (online) R.drawable.search else R.drawable.history),
      contentDescription = null,
      modifier = Modifier.padding(horizontal = 16.dp).alpha(0.5f),
    )

    Text(
      text = query,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )

    if (!online) {
      IconButton(
        onClick = onDelete,
        modifier = Modifier.alpha(0.5f),
      ) {
        Icon(
          painter = painterResource(R.drawable.close),
          contentDescription = null,
        )
      }
    }

    IconButton(
      onClick = onFillTextField,
      modifier = Modifier.alpha(0.5f),
    ) {
      Icon(
        painter = painterResource(R.drawable.arrow_top_left),
        contentDescription = null,
      )
    }
  }
}
