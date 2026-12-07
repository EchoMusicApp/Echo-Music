package echo.music.iad1tya.ui.screens.library

import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import coil3.compose.AsyncImage
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.constants.CONTENT_TYPE_HEADER
import echo.music.iad1tya.constants.GridItemSize
import echo.music.iad1tya.constants.GridItemsSizeKey
import echo.music.iad1tya.constants.GridThumbnailHeight
import echo.music.iad1tya.constants.LibraryViewType
import echo.music.iad1tya.constants.PlaylistViewTypeKey
import echo.music.iad1tya.constants.ThumbnailCornerRadius
import echo.music.iad1tya.extensions.reversed
import echo.music.iad1tya.spotify.SpotifyMapper
import echo.music.iad1tya.ui.component.GridItem
import echo.music.iad1tya.ui.component.SortHeader
import echo.music.iad1tya.ui.component.shimmer.ListItemPlaceHolder
import echo.music.iad1tya.ui.component.shimmer.ShimmerHost
import echo.music.iad1tya.utils.rememberEnumPreference
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.launch

internal const val SPOTIFY_LIKED_SONGS_COVER =
  "https://misc.scdn.co/liked-songs/liked-songs-640.png"

private val SpotifyGreen = Color(0xFF1DB954)

private enum class SpotifyPlaylistSortType {
  DEFAULT,
  NAME,
  SONG_COUNT,
}

@Composable
fun LibrarySpotifyScreen(
  navController: NavController,
  filterContent: @Composable () -> Unit,
  viewModel: LibrarySpotifyViewModel = hiltViewModel(),
) {
  val uiState by viewModel.uiState.collectAsState()
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val lifecycleOwner = LocalLifecycleOwner.current
  val lazyGridState = rememberLazyGridState()
  val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
  var viewType by rememberEnumPreference(PlaylistViewTypeKey, LibraryViewType.GRID)
  var spotifySortType by rememberSaveable { mutableStateOf(SpotifyPlaylistSortType.DEFAULT) }
  var spotifySortDescending by rememberSaveable { mutableStateOf(false) }
  var playlistQuery by rememberSaveable { mutableStateOf("") }

  val collator = remember {
    Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY }
  }
  val filteredAndSortedPlaylists =
    remember(uiState.playlists, spotifySortType, spotifySortDescending, playlistQuery, collator) {
      val filtered =
        if (playlistQuery.isBlank()) uiState.playlists
        else {
          val q = playlistQuery.trim().lowercase()
          uiState.playlists.filter { it.name.lowercase().contains(q) }
        }
      val base =
        when (spotifySortType) {
          SpotifyPlaylistSortType.DEFAULT -> filtered
          SpotifyPlaylistSortType.NAME -> filtered.sortedWith(compareBy(collator) { it.name })
          SpotifyPlaylistSortType.SONG_COUNT -> filtered.sortedBy { it.tracks?.total ?: 0 }
        }
      base.reversed(spotifySortDescending)
    }

  val backStackEntry by navController.currentBackStackEntryAsState()
  val scrollToTop =
    backStackEntry?.savedStateHandle?.getStateFlow("scrollToTop", false)?.collectAsState()

  LaunchedEffect(scrollToTop?.value) {
    if (scrollToTop?.value == true) {
      lazyGridState.animateScrollToItem(0)
      backStackEntry?.savedStateHandle?.set("scrollToTop", false)
    }
  }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.refresh()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  Box(modifier = Modifier.fillMaxSize()) {
    LazyVerticalGrid(
      state = lazyGridState,
      columns =
        GridCells.Adaptive(
          minSize = GridThumbnailHeight + if (gridItemSize == GridItemSize.BIG) 24.dp else (-24).dp,
        ),
      modifier = Modifier.fillMaxSize(),
      contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
    ) {
      item(
        key = "filter",
        span = { GridItemSpan(maxLineSpan) },
        contentType = CONTENT_TYPE_HEADER,
      ) {
        filterContent()
      }

      if (!uiState.isAuthenticated) {
        item(
          key = "spotify_connect_banner",
          span = { GridItemSpan(maxLineSpan) },
        ) {
          SpotifyConnectBanner(
            isRefreshing = uiState.isLoading,
            onConnect = { navController.navigate("settings/spotify_import") },
            onRefresh = {
              coroutineScope.launch {
                val success = viewModel.refreshAndAwait()
                Toast.makeText(
                    context,
                    context.getString(
                      if (success) R.string.spotify_sync_success else R.string.spotify_sync_failed,
                    ),
                    Toast.LENGTH_SHORT,
                  )
                  .show()
              }
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
          )
        }
      } else if (uiState.isLoading && uiState.playlists.isEmpty()) {
        item(
          key = "loading",
          span = { GridItemSpan(maxLineSpan) },
        ) {
          ShimmerHost(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            repeat(5) { ListItemPlaceHolder() }
          }
        }
      } else {
        if (!uiState.error.isNullOrBlank()) {
          item(
            key = "spotify_error",
            span = { GridItemSpan(maxLineSpan) },
          ) {
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
              Text(
                text = uiState.error.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
              )
            }
          }
        }

        // Inline Search + Sort & Grid/List Toggle
        item(
          key = "playlists_controls",
          span = { GridItemSpan(maxLineSpan) },
          contentType = CONTENT_TYPE_HEADER,
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            if (uiState.playlists.size > 4) {
              OutlinedTextField(
                value = playlistQuery,
                onValueChange = { playlistQuery = it },
                placeholder = { Text("Filter Spotify playlists...") },
                leadingIcon = {
                  Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                  )
                },
                trailingIcon = {
                  if (playlistQuery.isNotEmpty()) {
                    IconButton(onClick = { playlistQuery = "" }) {
                      Icon(
                        imageVector = Icons.Rounded.Clear,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  }
                },
                singleLine = true,
                shape = RoundedCornerShape(999.dp),
                colors =
                  OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedBorderColor = SpotifyGreen.copy(alpha = 0.6f),
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                  ),
                modifier = Modifier.fillMaxWidth(),
              )
            }

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
              modifier = Modifier.fillMaxWidth(),
            ) {
              SortHeader(
                sortType = spotifySortType,
                sortDescending = spotifySortDescending,
                onSortTypeChange = { spotifySortType = it },
                onSortDescendingChange = { spotifySortDescending = it },
                sortTypeText = { sortType ->
                  when (sortType) {
                    SpotifyPlaylistSortType.DEFAULT -> R.string.default_
                    SpotifyPlaylistSortType.NAME -> R.string.sort_by_name
                    SpotifyPlaylistSortType.SONG_COUNT -> R.string.sort_by_song_count
                  }
                },
              )
              IconButton(onClick = { viewType = viewType.toggle() }) {
                Icon(
                  painter =
                    painterResource(
                      when (viewType) {
                        LibraryViewType.LIST -> R.drawable.list
                        LibraryViewType.GRID -> R.drawable.grid_view
                      },
                    ),
                  contentDescription = null,
                )
              }
            }
          }
        }

        val showLikedSongs =
          playlistQuery.isBlank() || "liked songs".contains(playlistQuery.trim().lowercase())

        if (!showLikedSongs && filteredAndSortedPlaylists.isEmpty()) {
          item(
            key = "spotify_empty",
            span = { GridItemSpan(maxLineSpan) },
          ) {
            SpotifyEmptyState()
          }
        } else if (viewType == LibraryViewType.LIST) {
          if (showLikedSongs) {
            item(
              key = "liked_songs",
              span = { GridItemSpan(maxLineSpan) },
            ) {
              val songCount = uiState.likedSongsCount ?: 0
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier =
                  Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                      val titleEnc = Uri.encode("Liked Songs")
                      val coverEnc = Uri.encode(SPOTIFY_LIKED_SONGS_COVER)
                      navController.navigate(
                        "spotify_playlist/liked?title=$titleEnc&cover=$coverEnc",
                      )
                    },
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth().padding(10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Box(
                    modifier =
                      Modifier.size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                          Brush.linearGradient(
                            listOf(Color(0xFF450AF5), Color(0xFF8E8EE5), Color(0xFFABEDD8)),
                          ),
                        ),
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(
                      painter = painterResource(R.drawable.favorite),
                      contentDescription = null,
                      tint = Color.White,
                      modifier = Modifier.size(24.dp),
                    )
                    AsyncImage(
                      model = SPOTIFY_LIKED_SONGS_COVER,
                      contentDescription = null,
                      contentScale = ContentScale.Crop,
                      modifier = Modifier.fillMaxSize(),
                    )
                  }
                  Spacer(modifier = Modifier.width(14.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = stringResource(R.string.spotify_liked_songs),
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.SemiBold,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                      text = pluralStringResource(R.plurals.n_song, songCount, songCount),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  Icon(
                    painter = painterResource(R.drawable.navigate_next),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }

          items(
            items = filteredAndSortedPlaylists,
            key = { it.id },
            span = { GridItemSpan(maxLineSpan) },
          ) { playlist ->
            val coverUrl = SpotifyMapper.getPlaylistThumbnail(playlist)
            val countText = playlist.tracks?.total?.let { "$it songs" } ?: "Playlist"
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              modifier =
                Modifier.fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 4.dp)
                  .clip(RoundedCornerShape(16.dp))
                  .clickable {
                    val titleEnc = Uri.encode(playlist.name)
                    val coverEnc = Uri.encode(coverUrl.orEmpty())
                    navController.navigate(
                      "spotify_playlist/${playlist.id}?title=$titleEnc&cover=$coverEnc",
                    )
                  },
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                AsyncImage(
                  model = coverUrl,
                  contentDescription = null,
                  contentScale = ContentScale.Crop,
                  modifier =
                    Modifier.size(56.dp)
                      .clip(RoundedCornerShape(12.dp))
                      .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Spacer(modifier = Modifier.height(2.dp))
                  Text(
                    text = countText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                Icon(
                  painter = painterResource(R.drawable.navigate_next),
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        } else {
          if (showLikedSongs) {
            item(key = "liked_songs") {
              val songCount = uiState.likedSongsCount ?: 0
              GridItem(
                title = {
                  Text(
                    text = stringResource(R.string.spotify_liked_songs),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                subtitle = {
                  Text(
                    text = pluralStringResource(R.plurals.n_song, songCount, songCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                thumbnailContent = {
                  Box(
                    modifier =
                      Modifier.fillMaxSize()
                        .clip(RoundedCornerShape(ThumbnailCornerRadius))
                        .background(
                          Brush.linearGradient(
                            listOf(Color(0xFF450AF5), Color(0xFF8E8EE5), Color(0xFFABEDD8)),
                          ),
                        ),
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(
                      painter = painterResource(R.drawable.favorite),
                      contentDescription = null,
                      tint = Color.White,
                      modifier = Modifier.size(32.dp),
                    )
                    AsyncImage(
                      model = SPOTIFY_LIKED_SONGS_COVER,
                      contentDescription = null,
                      contentScale = ContentScale.Crop,
                      modifier = Modifier.fillMaxSize(),
                    )
                  }
                },
                fillMaxWidth = true,
                modifier =
                  Modifier.fillMaxWidth().clickable {
                    val titleEnc = Uri.encode("Liked Songs")
                    val coverEnc = Uri.encode(SPOTIFY_LIKED_SONGS_COVER)
                    navController.navigate("spotify_playlist/liked?title=$titleEnc&cover=$coverEnc")
                  },
              )
            }
          }

          items(
            items = filteredAndSortedPlaylists,
            key = { it.id },
          ) { playlist ->
            val coverUrl = SpotifyMapper.getPlaylistThumbnail(playlist)
            val countText = playlist.tracks?.total?.let { "$it songs" } ?: ""

            GridItem(
              title = {
                Text(
                  text = playlist.name,
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = FontWeight.SemiBold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              subtitle = {
                if (countText.isNotBlank()) {
                  Text(
                    text = countText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              },
              thumbnailContent = {
                AsyncImage(
                  model = coverUrl,
                  contentDescription = null,
                  contentScale = ContentScale.Crop,
                  modifier =
                    Modifier.fillMaxSize()
                      .clip(RoundedCornerShape(ThumbnailCornerRadius))
                      .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
              },
              fillMaxWidth = true,
              modifier =
                Modifier.fillMaxWidth().clickable {
                  val titleEnc = Uri.encode(playlist.name)
                  val coverEnc = Uri.encode(coverUrl.orEmpty())
                  navController.navigate(
                    "spotify_playlist/${playlist.id}?title=$titleEnc&cover=$coverEnc",
                  )
                },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SpotifyLikedSongsCard(
  songCount: Int,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.25f)),
    modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier =
          Modifier.size(64.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
              Brush.linearGradient(
                listOf(Color(0xFF450AF5), Color(0xFF8E8EE5), Color(0xFFABEDD8)),
              ),
            ),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          painter = painterResource(R.drawable.favorite),
          contentDescription = null,
          tint = Color.White,
          modifier = Modifier.size(28.dp),
        )
        AsyncImage(
          model = SPOTIFY_LIKED_SONGS_COVER,
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
      }

      Spacer(modifier = Modifier.width(16.dp))

      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = stringResource(R.string.spotify_liked_songs),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Icon(
            painter = painterResource(R.drawable.ic_push_pin),
            contentDescription = null,
            tint = SpotifyGreen,
            modifier = Modifier.size(14.dp),
          )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = pluralStringResource(R.plurals.n_song, songCount, songCount),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Icon(
        painter = painterResource(R.drawable.navigate_next),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun SpotifyEmptyState(modifier: Modifier = Modifier) {
  Column(
    modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Box(
      modifier =
        Modifier.size(72.dp)
          .clip(RoundedCornerShape(20.dp))
          .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        painter = painterResource(R.drawable.ic_spotify),
        contentDescription = null,
        tint = SpotifyGreen,
        modifier = Modifier.size(36.dp),
      )
    }
    Spacer(modifier = Modifier.height(16.dp))
    Text(
      text = stringResource(R.string.spotify_empty_title),
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurface,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = stringResource(R.string.spotify_empty_desc),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
  }
}

@Composable
internal fun SpotifyConnectBanner(
  isRefreshing: Boolean,
  onConnect: () -> Unit,
  onRefresh: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val rotation = remember { Animatable(0f) }

  LaunchedEffect(isRefreshing) {
    if (isRefreshing) {
      while (isRefreshing) {
        rotation.animateTo(
          targetValue = rotation.value + 360f,
          animationSpec = tween(durationMillis = 700, easing = LinearEasing),
        )
      }
      rotation.snapTo(rotation.value % 360f)
    }
  }

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(24.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.25f)),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
        modifier =
          Modifier.size(72.dp).clip(CircleShape).background(SpotifyGreen.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_spotify),
          contentDescription = null,
          tint = SpotifyGreen,
          modifier = Modifier.size(40.dp),
        )
      }

      Spacer(modifier = Modifier.height(18.dp))

      Text(
        text = stringResource(R.string.spotify_live_library),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(8.dp))

      Text(
        text = stringResource(R.string.spotify_live_desc),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(22.dp))

      Button(
        onClick = onConnect,
        shape = CircleShape,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = SpotifyGreen,
            contentColor = Color.Black,
          ),
        modifier = Modifier.fillMaxWidth().height(48.dp),
      ) {
        Text(
          text = stringResource(R.string.spotify_connect_account),
          style = MaterialTheme.typography.bodyLarge,
          fontWeight = FontWeight.Bold,
        )
      }

      Spacer(modifier = Modifier.height(14.dp))

      Row(
        modifier =
          Modifier.clip(CircleShape)
            .clickable(enabled = !isRefreshing, onClick = onRefresh)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        Icon(
          painter = painterResource(R.drawable.cached),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.secondary,
          modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = rotation.value },
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.spotify_already_connected_refresh),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.secondary,
        )
      }
    }
  }
}

@Composable
private fun SpotifyProfileHeader(
  accountName: String,
  avatarUrl: String?,
  playlistCount: Int,
  likedSongsCount: Int,
  isRefreshing: Boolean,
  onSettingsClick: () -> Unit,
  onRefresh: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val rotation = remember { Animatable(0f) }
  var spinRequested by remember { mutableStateOf(false) }

  LaunchedEffect(isRefreshing, spinRequested) {
    if (isRefreshing || spinRequested) {
      while (isRefreshing || spinRequested) {
        spinRequested = false
        rotation.animateTo(
          targetValue = rotation.value + 360f,
          animationSpec = tween(durationMillis = 700, easing = LinearEasing),
        )
      }
      rotation.snapTo(rotation.value % 360f)
    }
  }

  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    border = BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.22f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.weight(1f),
      ) {
        Box(
          modifier =
            Modifier.size(48.dp)
              .clip(CircleShape)
              .background(SpotifyGreen.copy(alpha = 0.16f)),
          contentAlignment = Alignment.Center,
        ) {
          if (!avatarUrl.isNullOrBlank()) {
            AsyncImage(
              model = avatarUrl,
              contentDescription = null,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
          } else {
            Icon(
              painter = painterResource(R.drawable.ic_spotify),
              contentDescription = null,
              tint = SpotifyGreen,
              modifier = Modifier.size(24.dp),
            )
          }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column {
          Text(
            text = accountName,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(2.dp))
          Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
              modifier = Modifier.size(7.dp).clip(CircleShape).background(SpotifyGreen),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "$playlistCount playlists • $likedSongsCount liked",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        FilledTonalIconButton(onClick = onSettingsClick) {
          Icon(
            painter = painterResource(R.drawable.settings),
            contentDescription = "Spotify settings",
            modifier = Modifier.size(18.dp),
          )
        }
        IconButton(
          onClick = {
            spinRequested = true
            onRefresh()
          },
        ) {
          Icon(
            painter = painterResource(R.drawable.cached),
            contentDescription = "Refresh",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.graphicsLayer { rotationZ = rotation.value },
          )
        }
      }
    }
  }
}
