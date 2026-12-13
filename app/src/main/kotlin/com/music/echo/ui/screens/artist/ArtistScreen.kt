package echo.music.iad1tya.ui.screens.artist

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import androidx.datastore.preferences.core.edit
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.valentinilk.shimmer.shimmer
import echo.music.iad1tya.LocalDatabase
import echo.music.iad1tya.LocalListenTogetherManager
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.LocalPlayerConnection
import echo.music.iad1tya.R
import echo.music.iad1tya.artistvideo.ArtistVideo
import echo.music.iad1tya.canvas.AppleMusicArtistBackgroundProvider
import echo.music.iad1tya.constants.AppBarHeight
import echo.music.iad1tya.constants.BlockedArtistsKey
import echo.music.iad1tya.constants.HideExplicitKey
import echo.music.iad1tya.constants.ShowArtistBackgroundVideoKey
import echo.music.iad1tya.constants.ShowArtistDescriptionKey
import echo.music.iad1tya.constants.ShowArtistSubscriberCountKey
import echo.music.iad1tya.constants.ShowArtistVideoKey
import echo.music.iad1tya.constants.ShowMonthlyListenersKey
import echo.music.iad1tya.db.entities.ArtistEntity
import echo.music.iad1tya.extensions.toMediaItem
import echo.music.iad1tya.models.toMediaMetadata
import echo.music.iad1tya.playback.queues.ListQueue
import echo.music.iad1tya.playback.queues.YouTubeQueue
import echo.music.iad1tya.ui.component.AlbumGridItem
import echo.music.iad1tya.ui.component.ExpandableText
import echo.music.iad1tya.ui.component.HideOnScrollFAB
import echo.music.iad1tya.ui.component.IconButton
import echo.music.iad1tya.ui.component.LinkSegment
import echo.music.iad1tya.ui.component.LocalMenuState
import echo.music.iad1tya.ui.component.NavigationTitle
import echo.music.iad1tya.ui.component.NothingArtworkFrame
import echo.music.iad1tya.ui.component.NothingDottedDivider
import echo.music.iad1tya.ui.component.NothingPillButton
import echo.music.iad1tya.ui.component.SongListItem
import echo.music.iad1tya.ui.component.YouTubeGridItem
import echo.music.iad1tya.ui.component.YouTubeListItem
import echo.music.iad1tya.ui.component.shimmer.ButtonPlaceholder
import echo.music.iad1tya.ui.component.shimmer.ListItemPlaceHolder
import echo.music.iad1tya.ui.component.shimmer.ShimmerHost
import echo.music.iad1tya.ui.component.shimmer.TextPlaceholder
import echo.music.iad1tya.ui.menu.AlbumMenu
import echo.music.iad1tya.ui.menu.SongMenu
import echo.music.iad1tya.ui.menu.YouTubeAlbumMenu
import echo.music.iad1tya.ui.menu.YouTubeArtistMenu
import echo.music.iad1tya.ui.menu.YouTubePlaylistMenu
import echo.music.iad1tya.ui.menu.YouTubeSongMenu
import echo.music.iad1tya.ui.theme.NothingRed
import echo.music.iad1tya.ui.theme.NothingTextStyles
import echo.music.iad1tya.ui.theme.isNothingTheme
import echo.music.iad1tya.ui.theme.nothing
import echo.music.iad1tya.ui.utils.backToMain
import echo.music.iad1tya.ui.utils.fadingEdge
import echo.music.iad1tya.ui.utils.isScrollingUp
import echo.music.iad1tya.ui.utils.resize
import echo.music.iad1tya.utils.dataStore
import echo.music.iad1tya.utils.listItemShape
import echo.music.iad1tya.utils.rememberPreference
import echo.music.iad1tya.viewmodels.ArtistViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(
  ExperimentalFoundationApi::class,
  ExperimentalMaterial3Api::class,
  ExperimentalMaterial3ExpressiveApi::class,
)
@Composable
fun ArtistScreen(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
  viewModel: ArtistViewModel = hiltViewModel(),
) {
  val context = LocalContext.current
  val database = LocalDatabase.current
  val menuState = LocalMenuState.current
  val haptic = LocalHapticFeedback.current
  val coroutineScope = rememberCoroutineScope()
  val playerConnection = LocalPlayerConnection.current ?: return
  val listenTogetherManager = LocalListenTogetherManager.current
  val isGuest = listenTogetherManager?.isGuestPlaybackRestricted == true
  val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
  val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
  val artistPage = viewModel.artistPage
  val libraryArtist by viewModel.libraryArtist.collectAsState()
  val librarySongs by viewModel.librarySongs.collectAsState()
  val libraryAlbums by viewModel.libraryAlbums.collectAsState()
  val artistVideoUrl by viewModel.artistVideoUrl.collectAsState()
  val artistVideoSong by viewModel.artistVideoSong.collectAsState()
  val hideExplicit by rememberPreference(key = HideExplicitKey, defaultValue = false)
  val showArtistDescription by
    rememberPreference(key = ShowArtistDescriptionKey, defaultValue = true)
  val showArtistSubscriberCount by
    rememberPreference(key = ShowArtistSubscriberCountKey, defaultValue = true)
  val showMonthlyListeners by rememberPreference(key = ShowMonthlyListenersKey, defaultValue = true)
  val dataSaverEnabled by
    rememberPreference(key = echo.music.iad1tya.constants.DataSaverEnabledKey, defaultValue = false)
  val showArtistVideoPref by rememberPreference(key = ShowArtistVideoKey, defaultValue = true)
  val showArtistVideo = if (dataSaverEnabled) false else showArtistVideoPref
  val showArtistBackgroundVideoPref by
    rememberPreference(key = ShowArtistBackgroundVideoKey, defaultValue = true)
  val showArtistBackgroundVideo = if (dataSaverEnabled) false else showArtistBackgroundVideoPref

  val lazyListState = rememberLazyListState()
  val snackbarHostState = remember { SnackbarHostState() }
  var showLocal by rememberSaveable { mutableStateOf(false) }
  val density = LocalDensity.current

  val systemBarsTopPadding = WindowInsets.systemBars.asPaddingValues().calculateTopPadding()
  val headerOffset = with(density) { -(systemBarsTopPadding + AppBarHeight).roundToPx() }

  val transparentAppBar by remember {
    derivedStateOf {
      lazyListState.firstVisibleItemIndex == 0 && lazyListState.firstVisibleItemScrollOffset < 100
    }
  }

  LaunchedEffect(libraryArtist) { showLocal = libraryArtist?.artist?.isLocal == true }

  Box(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
      state = lazyListState,
      contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
    ) {
      if (artistPage == null && !showLocal) {
        item(key = "shimmer") {
          ShimmerHost(modifier = Modifier.offset { IntOffset(x = 0, y = headerOffset) }) {
            Box(
              modifier = Modifier.fillMaxWidth().aspectRatio(1.1f),
            ) {
              Spacer(
                modifier =
                  Modifier.fillMaxSize()
                    .shimmer()
                    .background(MaterialTheme.colorScheme.onSurface)
                    .fadingEdge(
                      top = systemBarsTopPadding + AppBarHeight,
                      bottom = 200.dp,
                    ),
              )
            }

            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
              TextPlaceholder(
                height = 36.dp,
                modifier = Modifier.fillMaxWidth(0.7f).padding(bottom = 16.dp),
              )

              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                ButtonPlaceholder(modifier = Modifier.width(120.dp).height(52.dp))

                Spacer(modifier = Modifier.weight(1f))

                Row(
                  horizontalArrangement = Arrangement.spacedBy(16.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  ButtonPlaceholder(modifier = Modifier.width(100.dp).height(52.dp))

                  Box(
                    modifier =
                      Modifier.size(52.dp)
                        .shimmer()
                        .background(MaterialTheme.colorScheme.onSurface, RoundedCornerShape(26.dp)),
                  )
                }
              }
            }

            repeat(6) { ListItemPlaceHolder() }
          }
        }
      } else {
        item(key = "header") {
          val thumbnail = artistPage?.artist?.thumbnail ?: libraryArtist?.artist?.thumbnailUrl
          val artistName = artistPage?.artist?.title ?: libraryArtist?.artist?.name

          var backgroundVideoUrl by remember { mutableStateOf<String?>(null) }
          var songVideoShown by remember { mutableStateOf(false) }
          LaunchedEffect(artistName, showArtistBackgroundVideo) {
            if (artistName != null && showArtistBackgroundVideo) {
              withContext(Dispatchers.IO) {
                backgroundVideoUrl = AppleMusicArtistBackgroundProvider.getByArtistName(artistName)
              }
            }
          }

          Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            val configuration = LocalConfiguration.current
            val isNothing = MaterialTheme.isNothingTheme
            val nothingTokens = MaterialTheme.nothing
            val isTablet = configuration.screenWidthDp > 600
            val artHeightDp = if (isTablet) 400.dp else configuration.screenWidthDp.dp
            val artHeightPx = with(density) { artHeightDp.toPx() }

            // The artist's own background video, or else the video of a top song: shown over
            // the photo once it plays, instead of in a small square next to the name.
            val headerVideoUrl =
              backgroundVideoUrl?.takeIf { showArtistBackgroundVideo }
                ?: artistVideoUrl?.takeIf { showArtistVideo }
            if (!isNothing && (thumbnail != null || headerVideoUrl != null)) {
              Box(
                modifier =
                  Modifier.fillMaxWidth().height(artHeightDp).offset {
                    IntOffset(x = 0, y = headerOffset)
                  },
              ) {
                Box(
                  modifier =
                    Modifier.fillMaxSize()
                      .fadingEdge(
                        bottom = 180.dp,
                      ),
                ) {
                  if (thumbnail != null) {
                    AsyncImage(
                      model = thumbnail.resize(1200, 1200),
                      contentDescription = null,
                      modifier = Modifier.fillMaxSize(),
                      contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    )
                  }
                  if (headerVideoUrl != null) {
                    ArtistVideo(
                      videoUrl = headerVideoUrl,
                      modifier = Modifier.fillMaxSize(),
                      onClick = {},
                      onReadyChange = { ready ->
                        songVideoShown = ready && headerVideoUrl == artistVideoUrl
                      },
                    )
                  }
                  // Scrim overlay to ensure text readability over bright artist images: on the
                  // lower part only, where the name sits. Over the whole picture, with the fade
                  // below, it washed out the photo and the video.
                  Box(
                    modifier =
                      Modifier.fillMaxSize()
                        .background(
                          androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to androidx.compose.ui.graphics.Color.Transparent,
                            0.55f to androidx.compose.ui.graphics.Color.Transparent,
                            1f to
                              androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(
                                alpha = 0.7f,
                              ),
                          ),
                        ),
                  )
                }
              }
            }

            Column(
              modifier =
                Modifier.fillMaxWidth()
                  .padding(
                    top =
                      if (isNothing) {
                        12.dp
                      } else if (thumbnail != null) {

                        with(density) { ((artHeightPx / 1.2f) - 144).toDp() }
                      } else {
                        16.dp
                      },
                  ),
            ) {
              if (isNothing && thumbnail != null) {
                NothingArtworkFrame(
                  cornerRadius = 24.dp,
                  showCropMarks = true,
                  modifier =
                    Modifier.align(Alignment.CenterHorizontally)
                      .size(if (isTablet) 240.dp else 196.dp),
                ) {
                  AsyncImage(
                    model = thumbnail.resize(1200, 1200),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                  )
                }
                Spacer(Modifier.height(16.dp))
              }
              Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.padding(bottom = 16.dp),
                ) {
                  Spacer(modifier = Modifier.width(5.dp))

                  Text(
                    text =
                      if (isNothing) (artistName ?: "Unknown").uppercase()
                      else (artistName ?: "Unknown"),
                    style =
                      if (isNothing) NothingTextStyles.displayHeader
                      else MaterialTheme.typography.headlineLarge,
                    color =
                      if (isNothing) nothingTokens.textPrimary
                      else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = if (isNothing) 28.sp else 32.sp,
                    modifier = Modifier.weight(1f, fill = false),
                  )
                }

                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                  modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                ) {
                  if (showArtistSubscriberCount) {
                    artistPage
                      ?.subscriberCountText
                      ?.takeIf { it.isNotBlank() }
                      ?.let { subscribers ->
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          modifier =
                            Modifier.clip(RoundedCornerShape(12.dp))
                              .background(MaterialTheme.colorScheme.secondaryContainer)
                              .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                          Icon(
                            painter = painterResource(R.drawable.artist_screen),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                          )
                          Spacer(modifier = Modifier.width(6.dp))
                          Text(
                            text = "$subscribers ${stringResource(R.string.subscribers)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                          )
                        }
                      }
                  }

                  if (showMonthlyListeners) {
                    artistPage
                      ?.monthlyListenerCount
                      ?.takeIf { it.isNotBlank() }
                      ?.let { monthlyListeners ->
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          modifier =
                            Modifier.clip(RoundedCornerShape(12.dp))
                              .background(MaterialTheme.colorScheme.tertiaryContainer)
                              .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                          Icon(
                            painter = painterResource(R.drawable.graphic_eq),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                          )
                          Spacer(modifier = Modifier.width(6.dp))
                          Text(
                            text =
                              "$monthlyListeners ${stringResource(R.string.monthly_listeners)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                          )
                        }
                      }
                  }

                  // The song whose video plays at the top: says what the video is, and plays it.
                  val videoSong = artistVideoSong
                  if (songVideoShown && videoSong != null) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      modifier =
                        Modifier.clip(RoundedCornerShape(12.dp))
                          .background(MaterialTheme.colorScheme.primaryContainer)
                          .clickable {
                            videoSong.endpoint?.let { playerConnection.playQueue(YouTubeQueue(it)) }
                          }
                          .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                      Icon(
                        painter = painterResource(R.drawable.music_note),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                      )
                      Spacer(modifier = Modifier.width(6.dp))
                      Text(
                        text = videoSong.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                }

                if (!showLocal && showArtistDescription && artistPage != null) {
                  val description = artistPage?.description
                  val descriptionRuns = artistPage?.descriptionRuns

                  if (!description.isNullOrEmpty() || !descriptionRuns.isNullOrEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                      Text(
                        text = stringResource(R.string.about_artist),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 8.dp),
                      )

                      ExpandableText(
                        text = description.orEmpty(),
                        runs =
                          descriptionRuns?.map {
                            LinkSegment(
                              text = it.text,
                              url = it.navigationEndpoint?.urlEndpoint?.url,
                            )
                          },
                        collapsedMaxLines = 3,
                      )
                    }
                  }
                }

                Column(
                  modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                  verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  val isSubscribed = libraryArtist?.artist?.bookmarkedAt != null
                  val onToggleSubscribe: () -> Unit = {
                    database.transaction {
                      val artist = libraryArtist?.artist
                      if (artist != null) {
                        update(artist.toggleLike())
                      } else {
                        artistPage?.artist?.let {
                          insert(
                            ArtistEntity(
                                id = it.id,
                                name = it.title,
                                channelId = it.channelId,
                                thumbnailUrl = it.thumbnail,
                              )
                              .toggleLike(),
                          )
                        }
                      }
                    }
                  }

                  val context = LocalContext.current
                  val coroutineScope = rememberCoroutineScope()
                  val blockedArtists by
                    context.dataStore.data
                      .map { it[BlockedArtistsKey] ?: emptySet() }
                      .collectAsState(initial = emptySet())
                  val blockedEntry = blockedArtists.find {
                    it.startsWith("${viewModel.artistId}||")
                  }
                  val isBlocked =
                    blockedEntry != null || blockedArtists.contains(viewModel.artistId)
                  val onToggleBlock: () -> Unit = {
                    coroutineScope.launch {
                      context.dataStore.edit { prefs ->
                        val current = prefs[BlockedArtistsKey] ?: emptySet()
                        if (isBlocked) {
                          val toRemove = current.filter {
                            it == viewModel.artistId || it.startsWith("${viewModel.artistId}||")
                          }
                          prefs[BlockedArtistsKey] = current - toRemove.toSet()
                        } else {
                          val name = artistPage?.artist?.title ?: "Unknown Artist"
                          prefs[BlockedArtistsKey] = current + "${viewModel.artistId}||${name}"
                        }
                      }
                    }
                  }

                  if (isNothing) {
                    NothingPillButton(
                      text =
                        stringResource(
                          if (isSubscribed) R.string.subscribed else R.string.subscribe,
                        ),
                      iconRes =
                        if (isSubscribed) R.drawable.subscribed else R.drawable.subscribe,
                      onClick = onToggleSubscribe,
                      primary = isSubscribed,
                      modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      if (!showLocal && !isGuest) {
                        artistPage?.artist?.radioEndpoint?.let { radioEndpoint ->
                          NothingPillButton(
                            text = stringResource(R.string.radio),
                            iconRes = R.drawable.radio,
                            onClick = { playerConnection.playQueue(YouTubeQueue(radioEndpoint)) },
                            primary = false,
                            modifier = Modifier.weight(1f),
                          )
                        }
                      }

                      if (!showLocal && !isGuest) {
                        artistPage?.artist?.shuffleEndpoint?.let { shuffleEndpoint ->
                          NothingPillButton(
                            text = stringResource(R.string.shuffle),
                            iconRes = R.drawable.shuffle,
                            onClick = {
                              playerConnection.playQueue(YouTubeQueue(shuffleEndpoint))
                            },
                            primary = true,
                            modifier = Modifier.weight(1f),
                          )
                        }
                      } else if (librarySongs.isNotEmpty() && !isGuest) {
                        NothingPillButton(
                          text = stringResource(R.string.shuffle),
                          iconRes = R.drawable.shuffle,
                          onClick = {
                            val shuffledSongs = librarySongs.shuffled()
                            if (shuffledSongs.isNotEmpty()) {
                              playerConnection.playQueue(
                                ListQueue(
                                  title = libraryArtist?.artist?.name ?: "Unknown Artist",
                                  items = shuffledSongs.map { it.toMediaItem() },
                                ),
                              )
                            }
                          },
                          primary = true,
                          modifier = Modifier.weight(1f),
                        )
                      }

                      NothingPillButton(
                        text = if (isBlocked) "Blocked" else "Block",
                        onClick = onToggleBlock,
                        primary = isBlocked,
                        modifier = Modifier.weight(1f),
                      )
                    }
                    NothingDottedDivider(modifier = Modifier.padding(top = 8.dp))
                  } else {
                    ToggleButton(
                      checked = isSubscribed,
                      onCheckedChange = { onToggleSubscribe() },
                      modifier =
                        Modifier.fillMaxWidth().height(52.dp).semantics { role = Role.Button },
                    ) {
                      Icon(
                        painter =
                          painterResource(
                            if (isSubscribed) {
                              R.drawable.subscribed
                            } else {
                              R.drawable.subscribe
                            },
                          ),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint =
                          if (isSubscribed) {
                            MaterialTheme.colorScheme.onPrimary
                          } else {
                            LocalContentColor.current
                          },
                      )
                      Spacer(Modifier.size(ToggleButtonDefaults.IconSpacing))
                      Text(
                        text =
                          stringResource(
                            if (isSubscribed) {
                              R.string.subscribed
                            } else {
                              R.string.subscribe
                            },
                          ),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }

                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement =
                        Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    ) {
                      if (!showLocal && !isGuest) {
                        artistPage?.artist?.radioEndpoint?.let { radioEndpoint ->
                          ToggleButton(
                            checked = false,
                            onCheckedChange = {
                              playerConnection.playQueue(YouTubeQueue(radioEndpoint))
                            },
                            modifier =
                              Modifier.weight(1f).height(52.dp).semantics { role = Role.Button },
                            shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                          ) {
                            Icon(
                              painter = painterResource(R.drawable.radio),
                              contentDescription = null,
                              modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.size(ToggleButtonDefaults.IconSpacing))
                            Text(
                              text = stringResource(R.string.radio),
                              style = MaterialTheme.typography.labelMedium,
                              maxLines = 1,
                              overflow = TextOverflow.Ellipsis,
                            )
                          }
                        }
                      }

                      if (!showLocal && !isGuest) {
                        artistPage?.artist?.shuffleEndpoint?.let { shuffleEndpoint ->
                          ToggleButton(
                            checked = false,
                            onCheckedChange = {
                              playerConnection.playQueue(YouTubeQueue(shuffleEndpoint))
                            },
                            modifier =
                              Modifier.weight(1f).height(52.dp).semantics { role = Role.Button },
                            shapes = ButtonGroupDefaults.connectedMiddleButtonShapes(),
                          ) {
                            Icon(
                              painter = painterResource(R.drawable.shuffle),
                              contentDescription = stringResource(R.string.shuffle),
                              modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.size(ToggleButtonDefaults.IconSpacing))
                            Text(
                              text = stringResource(R.string.shuffle),
                              style = MaterialTheme.typography.labelMedium,
                              maxLines = 1,
                              overflow = TextOverflow.Ellipsis,
                            )
                          }
                        }
                      } else if (librarySongs.isNotEmpty() && !isGuest) {
                        ToggleButton(
                          checked = false,
                          onCheckedChange = {
                            val shuffledSongs = librarySongs.shuffled()
                            if (shuffledSongs.isNotEmpty()) {
                              playerConnection.playQueue(
                                ListQueue(
                                  title = libraryArtist?.artist?.name ?: "Unknown Artist",
                                  items = shuffledSongs.map { it.toMediaItem() },
                                ),
                              )
                            }
                          },
                          modifier =
                            Modifier.weight(1f).height(52.dp).semantics { role = Role.Button },
                          shapes = ButtonGroupDefaults.connectedMiddleButtonShapes(),
                        ) {
                          Icon(
                            painter = painterResource(R.drawable.shuffle),
                            contentDescription = stringResource(R.string.shuffle),
                            modifier = Modifier.size(20.dp),
                          )
                          Spacer(Modifier.size(ToggleButtonDefaults.IconSpacing))
                          Text(
                            text = stringResource(R.string.shuffle),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                          )
                        }
                      }

                      ToggleButton(
                        checked = isBlocked,
                        onCheckedChange = { onToggleBlock() },
                        modifier = Modifier.weight(1f).height(52.dp).semantics { role = Role.Button },
                        shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                      ) {
                        Icon(
                          imageVector = Icons.Default.Block,
                          contentDescription = null,
                          modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(ToggleButtonDefaults.IconSpacing))
                        Text(
                          text = if (isBlocked) "Blocked" else "Block",
                          style = MaterialTheme.typography.labelMedium,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                  }
                }
              }
              Spacer(modifier = Modifier.height(16.dp))
            }
          }
        }

        if (showLocal) {
          if (librarySongs.isNotEmpty()) {
            item(key = "local_songs_title") {
              NavigationTitle(
                title = stringResource(R.string.songs),
                modifier = Modifier.animateItem(),
                onClick = { navController.navigate("artist/${viewModel.artistId}/songs") },
              )
            }

            val filteredLibrarySongs =
              if (hideExplicit) {
                librarySongs.filter { !it.song.explicit }
              } else {
                librarySongs
              }
            itemsIndexed(
              items = filteredLibrarySongs,
              key = { index, item -> "local_song_${item.id}_$index" },
            ) { index, song ->
              SongListItem(
                song = song,
                showInLibraryIcon = true,
                isActive = song.id == mediaMetadata?.id,
                isPlaying = isPlaying,
                shape = listItemShape(index, filteredLibrarySongs.size),
                trailingContent = {
                  IconButton(
                    onClick = {
                      menuState.show {
                        SongMenu(
                          originalSong = song,
                          navController = navController,
                          onDismiss = menuState::dismiss,
                        )
                      }
                    },
                  ) {
                    Icon(
                      painter = painterResource(R.drawable.more_vert),
                      contentDescription = null,
                    )
                  }
                },
                modifier =
                  Modifier.fillMaxWidth()
                    .combinedClickable(
                      onClick = {
                        if (song.id == mediaMetadata?.id) {
                          playerConnection.togglePlayPause()
                        } else {
                          playerConnection.playQueue(
                            ListQueue(
                              title = libraryArtist?.artist?.name ?: "Unknown Artist",
                              items = librarySongs.map { it.toMediaItem() },
                              startIndex = index,
                            ),
                          )
                        }
                      },
                      onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuState.show {
                          SongMenu(
                            originalSong = song,
                            navController = navController,
                            onDismiss = menuState::dismiss,
                          )
                        }
                      },
                    )
                    .animateItem(),
              )
            }
          }

          if (libraryAlbums.isNotEmpty()) {
            item(key = "local_albums_title") {
              NavigationTitle(
                title = stringResource(R.string.albums),
                modifier = Modifier.animateItem(),
                onClick = { navController.navigate("artist/${viewModel.artistId}/albums") },
              )
            }

            item(key = "local_albums_list") {
              val filteredLibraryAlbums =
                if (hideExplicit) {
                  libraryAlbums.filter { !it.album.explicit }
                } else {
                  libraryAlbums
                }
              LazyRow(
                contentPadding =
                  WindowInsets.systemBars.only(WindowInsetsSides.Horizontal).asPaddingValues(),
              ) {
                itemsIndexed(
                  items = filteredLibraryAlbums,
                  key = { index, it -> "local_album_${it.id}_${index}" },
                ) { _, album ->
                  AlbumGridItem(
                    album = album,
                    isActive = mediaMetadata?.album?.id == album.id,
                    isPlaying = isPlaying,
                    coroutineScope = coroutineScope,
                    modifier =
                      Modifier.combinedClickable(
                          onClick = { navController.navigate("album/${album.id}") },
                          onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuState.show {
                              AlbumMenu(
                                originalAlbum = album,
                                navController = navController,
                                onDismiss = menuState::dismiss,
                              )
                            }
                          },
                        )
                        .animateItem(),
                  )
                }
              }
            }
          }
        } else {
          artistPage?.sections?.fastForEach { section ->
            if (section.items.isNotEmpty()) {
              item(key = "section_${section.title}") {
                NavigationTitle(
                  title = section.title,
                  modifier = Modifier.animateItem(),
                  onClick =
                    section.moreEndpoint?.let {
                      {
                        navController.navigate(
                          "artist/${viewModel.artistId}/items?browseId=${it.browseId}?params=${it.params}",
                        )
                      }
                    },
                )
              }
            }

            if ((section.items.firstOrNull() as? SongItem)?.album != null) {
              itemsIndexed(
                items = section.items.distinctBy { it.id },
                key = { _, it -> "youtube_song_${it.id}" },
              ) { index, song ->
                YouTubeListItem(
                  item = song as SongItem,
                  isActive = mediaMetadata?.id == song.id,
                  isPlaying = isPlaying,
                  shape = listItemShape(index, section.items.distinctBy { it.id }.size),
                  trailingContent = {
                    IconButton(
                      onClick = {
                        menuState.show {
                          YouTubeSongMenu(
                            song = song,
                            navController = navController,
                            onDismiss = menuState::dismiss,
                          )
                        }
                      },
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
                          if (song.id == mediaMetadata?.id) {
                            playerConnection.togglePlayPause()
                          } else {
                            playerConnection.playQueue(
                              YouTubeQueue(
                                WatchEndpoint(videoId = song.id),
                                song.toMediaMetadata(),
                              ),
                            )
                          }
                        },
                        onLongClick = {
                          haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                          menuState.show {
                            YouTubeSongMenu(
                              song = song,
                              navController = navController,
                              onDismiss = menuState::dismiss,
                            )
                          }
                        },
                      )
                      .animateItem(),
                )
              }
            } else {
              item(key = "section_list_${section.title}") {
                LazyRow(
                  contentPadding =
                    WindowInsets.systemBars.only(WindowInsetsSides.Horizontal).asPaddingValues(),
                ) {
                  items(
                    items = section.items.distinctBy { it.id },
                    key = { "youtube_album_${it.id}" },
                  ) { item ->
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
                      thumbnailRatio = 1f,
                      modifier =
                        Modifier.combinedClickable(
                            onClick = {
                              when (item) {
                                is SongItem ->
                                  playerConnection.playQueue(
                                    YouTubeQueue(
                                      WatchEndpoint(videoId = item.id),
                                      item.toMediaMetadata(),
                                    ),
                                  )
                                is AlbumItem -> navController.navigate("album/${item.id}")
                                is ArtistItem -> navController.navigate("artist/${item.id}")
                                is PlaylistItem ->
                                  navController.navigate("online_playlist/${item.id}")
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
                            },
                          )
                          .animateItem(),
                    )
                  }
                }
              }
            }
          }
        }
      }
    }

    val isScrollingUp = lazyListState.isScrollingUp()
    val showLocalFab = librarySongs.isNotEmpty() && libraryArtist?.artist?.isLocal != true

    HideOnScrollFAB(
      visible = showLocalFab,
      lazyListState = lazyListState,
      icon = if (showLocal) R.drawable.language else R.drawable.library_music,
      onClick = {
        showLocal = showLocal.not()
        if (!showLocal && artistPage == null) viewModel.fetchArtistsFromYTM()
      },
    )

    val canPlayAll =
      !isGuest &&
        ((showLocal && librarySongs.isNotEmpty()) ||
          (!showLocal &&
            artistPage?.sections?.any { (it.items.firstOrNull() as? SongItem)?.album != null } ==
              true))

    if (canPlayAll) {
      androidx.compose.animation.AnimatedVisibility(
        visible = isScrollingUp,
        enter = androidx.compose.animation.slideInVertically { it * 2 },
        exit = androidx.compose.animation.slideOutVertically { it * 2 },
        modifier =
          Modifier.align(Alignment.BottomEnd)
            .windowInsetsPadding(
              LocalPlayerAwareWindowInsets.current.only(
                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
              ),
            )
            .padding(bottom = if (showLocalFab) 120.dp else 0.dp),
      ) {
        val onPlayAllClick: () -> Unit = {
          if (showLocal) {
            if (librarySongs.isNotEmpty()) {
              playerConnection.playQueue(
                ListQueue(
                  title = libraryArtist?.artist?.name ?: "Unknown Artist",
                  items = librarySongs.map { it.toMediaItem() },
                ),
              )
            }
          } else if (artistPage != null) {
            val songSection =
              artistPage.sections.find { section ->
                (section.items.firstOrNull() as? SongItem)?.album != null
              }

            val moreEndpoint = songSection?.moreEndpoint
            if (moreEndpoint != null) {
              coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val result = YouTube.artistItems(moreEndpoint).getOrNull()
                withContext(kotlinx.coroutines.Dispatchers.Main) {
                  if (result != null && result.items.isNotEmpty()) {
                    val songs = result.items.filterIsInstance<SongItem>().map { it.toMediaItem() }
                    playerConnection.playQueue(
                      ListQueue(title = artistPage.artist.title, items = songs),
                    )
                  } else {

                    val songs =
                      songSection.items.filterIsInstance<SongItem>().map { it.toMediaItem() }
                    if (songs.isNotEmpty()) {
                      playerConnection.playQueue(
                        ListQueue(title = artistPage.artist.title, items = songs),
                      )
                    }
                  }
                }
              }
            } else if (songSection != null) {

              val songs = songSection.items.filterIsInstance<SongItem>().map { it.toMediaItem() }
              playerConnection.playQueue(ListQueue(title = artistPage.artist.title, items = songs))
            } else {

              val shuffleEndpoint = artistPage.artist.shuffleEndpoint
              if (shuffleEndpoint != null) {
                val endpoint =
                  if (shuffleEndpoint.playlistId != null) {
                    WatchEndpoint(
                      playlistId = shuffleEndpoint.playlistId,
                      params = null,
                      videoId = null,
                    )
                  } else {
                    shuffleEndpoint
                  }
                playerConnection.playQueue(YouTubeQueue(endpoint))
              }
            }
          }
        }

        val isNothingFab = MaterialTheme.isNothingTheme
        val nothingFabTokens = MaterialTheme.nothing
        androidx.compose.material3.FloatingActionButton(
          modifier = Modifier.padding(16.dp),
          shape = if (isNothingFab) CircleShape else RoundedCornerShape(16.dp),
          containerColor =
            if (isNothingFab) nothingFabTokens.textPrimary
            else androidx.compose.material3.FloatingActionButtonDefaults.containerColor,
          contentColor =
            if (isNothingFab) nothingFabTokens.canvas
            else MaterialTheme.colorScheme.onPrimaryContainer,
          onClick = onPlayAllClick,
        ) {
          Icon(
            painter = painterResource(R.drawable.play),
            contentDescription = "Play All",
            modifier = Modifier.size(32.dp),
          )
        }
      }
    }

    SnackbarHost(
      hostState = snackbarHostState,
      modifier =
        Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current)
          .align(Alignment.BottomCenter),
    )
  }

  val isNothingAppBar = MaterialTheme.isNothingTheme
  val nothingAppBarTokens = MaterialTheme.nothing
  TopAppBar(
    title = {
      if (!transparentAppBar) {
        Text(
          text =
            if (isNothingAppBar) artistPage?.artist?.title.orEmpty().uppercase()
            else artistPage?.artist?.title.orEmpty(),
          style =
            if (isNothingAppBar) NothingTextStyles.screenTitle
            else androidx.compose.material3.LocalTextStyle.current,
        )
      }
    },
    navigationIcon = {
      IconButton(
        onClick = navController::navigateUp,
        onLongClick = navController::backToMain,
        modifier =
          Modifier.background(
              if (isNothingAppBar) nothingAppBarTokens.surface1
              else
                androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
              CircleShape,
            )
            .then(
              if (isNothingAppBar) Modifier.border(1.dp, nothingAppBarTokens.border, CircleShape)
              else Modifier,
            ),
      ) {
        Icon(
          painterResource(R.drawable.arrow_back),
          contentDescription = null,
        )
      }
    },
    actions = {
      IconButton(
        modifier =
          Modifier.background(
              if (isNothingAppBar) nothingAppBarTokens.surface1
              else
                androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
              CircleShape,
            )
            .then(
              if (isNothingAppBar) Modifier.border(1.dp, nothingAppBarTokens.border, CircleShape)
              else Modifier,
            ),
        onClick = {
          viewModel.artistPage?.artist?.shareLink?.let { link ->
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("Artist Link", link)
            clipboard.setPrimaryClip(clip)
            Toast.makeText(context, R.string.link_copied, Toast.LENGTH_SHORT).show()
          }
        },
      ) {
        Icon(
          painterResource(R.drawable.link),
          contentDescription = null,
        )
      }
    },
    colors =
      if (transparentAppBar) {
        TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
      } else {
        TopAppBarDefaults.topAppBarColors()
      },
  )
}
