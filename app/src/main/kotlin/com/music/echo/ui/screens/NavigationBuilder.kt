package echo.music.iad1tya.ui.screens

import android.app.Activity
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.compose.dialog
import androidx.navigation.navArgument
import com.music.innertube.pages.PodcastPage
import echo.music.iad1tya.constants.DarkModeKey
import echo.music.iad1tya.constants.IsNothingThemeKey
import echo.music.iad1tya.constants.PureBlackKey
import echo.music.iad1tya.echomusic.changelog.ChangelogScreen
import echo.music.iad1tya.echomusic.commitscreen.CommitScreen
import echo.music.iad1tya.echomusic.updater.UpdateScreen
import echo.music.iad1tya.ui.screens.ambient.AmbientModeScreen
import echo.music.iad1tya.ui.screens.artist.ArtistAlbumsScreen
import echo.music.iad1tya.ui.screens.artist.ArtistItemsScreen
import echo.music.iad1tya.ui.screens.artist.ArtistScreen
import echo.music.iad1tya.ui.screens.artist.ArtistSongsScreen
import echo.music.iad1tya.ui.screens.equalizer.EqScreen
import echo.music.iad1tya.ui.screens.equalizer.axion.AxionEqScreen
import echo.music.iad1tya.ui.screens.generate.GenerateScreen
import echo.music.iad1tya.ui.screens.library.LibraryScreen
import echo.music.iad1tya.ui.screens.library.LocalSongScreen
import echo.music.iad1tya.ui.screens.musicflow.MusicFlowScreen
import echo.music.iad1tya.ui.screens.playlist.AutoPlaylistScreen
import echo.music.iad1tya.ui.screens.playlist.BottomPlaylistScreen
import echo.music.iad1tya.ui.screens.playlist.CachePlaylistScreen
import echo.music.iad1tya.ui.screens.playlist.LocalPlaylistScreen
import echo.music.iad1tya.ui.screens.playlist.OnlinePlaylistScreen
import echo.music.iad1tya.ui.screens.playlist.SpotifyPlaylistDetailScreen
import echo.music.iad1tya.ui.screens.playlist.TopPlaylistScreen
import echo.music.iad1tya.ui.screens.recognition.RecognitionHistoryScreen
import echo.music.iad1tya.ui.screens.recognition.RecognitionScreen
import echo.music.iad1tya.ui.screens.search.OnlineSearchResult
import echo.music.iad1tya.ui.screens.search.SearchScreen
import echo.music.iad1tya.ui.screens.settings.AboutScreen
import echo.music.iad1tya.ui.screens.settings.AccountSettingsScreen
import echo.music.iad1tya.ui.screens.settings.AiSettings
import echo.music.iad1tya.ui.screens.settings.AppIconSettingsScreen
import echo.music.iad1tya.ui.screens.settings.AppearanceSettings
import echo.music.iad1tya.ui.screens.settings.AppearanceSettingsSection
import echo.music.iad1tya.ui.screens.settings.BackupAndRestore
import echo.music.iad1tya.ui.screens.settings.BlockedArtistsScreen
import echo.music.iad1tya.ui.screens.settings.ContentSettings
import echo.music.iad1tya.ui.screens.settings.DarkMode
import echo.music.iad1tya.ui.screens.settings.DislikedSongsScreen
import echo.music.iad1tya.ui.screens.settings.EchoConnectSettingsScreen
import echo.music.iad1tya.ui.screens.settings.GlassEffectSettings
import echo.music.iad1tya.ui.screens.settings.MusicFlowSettings
import echo.music.iad1tya.ui.screens.settings.PlayerSettings
import echo.music.iad1tya.ui.screens.settings.TroubleshootScreen
import echo.music.iad1tya.ui.screens.settings.PrivacySettings
import echo.music.iad1tya.ui.screens.settings.SettingsScreen
import echo.music.iad1tya.ui.screens.settings.StorageSettings
import echo.music.iad1tya.ui.screens.settings.ThemeScreen
import echo.music.iad1tya.ui.screens.settings.UpdateSettings
import echo.music.iad1tya.ui.screens.settings.UptimeScreen
import echo.music.iad1tya.ui.screens.settings.integrations.ListenTogetherSettings
import echo.music.iad1tya.utils.rememberEnumPreference
import echo.music.iad1tya.utils.rememberPreference

@OptIn(ExperimentalMaterial3Api::class)
fun NavGraphBuilder.navigationBuilder(
  navController: NavHostController,
  scrollBehavior: TopAppBarScrollBehavior,
  activity: Activity,
  snackbarHostState: SnackbarHostState,
) {
  composable(Screens.Home.route) {
    HomeScreen(navController = navController, snackbarHostState = snackbarHostState)
  }

  composable(Screens.Podcast.route) {
    echo.music.iad1tya.ui.screens.podcast.PodcastsScreen(navController = navController)
  }

  composable(Screens.Search.route) {
    val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = false)
    val darkTheme by rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val isNothingTheme by rememberPreference(IsNothingThemeKey, defaultValue = false)
    val isCyberpunkTheme by rememberPreference(
      echo.music.iad1tya.constants.IsCyberpunkThemeKey,
      defaultValue = false,
    )
    val isSystemInDarkTheme = isSystemInDarkTheme()
    val useDarkTheme =
      remember(darkTheme, isSystemInDarkTheme) {
        if (darkTheme == DarkMode.AUTO) isSystemInDarkTheme else darkTheme == DarkMode.ON
      }
    val pureBlack =
      remember(pureBlackEnabled, useDarkTheme, isNothingTheme, isCyberpunkTheme) {
        !isNothingTheme && !isCyberpunkTheme && pureBlackEnabled && useDarkTheme
      }
    SearchScreen(navController = navController, pureBlack = pureBlack)
  }

  composable(Screens.Library.route) { LibraryScreen(navController) }

  composable(Screens.ListenTogether.route) {
    ListenTogetherScreen(navController, showTopBar = false)
  }

  composable(route = "listen_together_from_topbar") {
    ListenTogetherScreen(navController, showTopBar = true)
  }

  composable("listen_together/chat") { CommentTogetherScreen(navController) }

  composable("history") { HistoryScreen(navController) }

  composable("ambient_mode") { AmbientModeScreen(navController) }

  composable("music_flow") { MusicFlowScreen(navController) }

  composable(
    route = "podcast_video",
    enterTransition = { fadeIn(tween(300)) },
    exitTransition = { fadeOut(tween(300)) },
    popEnterTransition = { fadeIn(tween(300)) },
    popExitTransition = { fadeOut(tween(300)) },
  ) {
    echo.music.iad1tya.ui.screens.podcast.PodcastVideoScreen(navController)
  }

  composable("local_songs") { LocalSongScreen(navController) }

  composable("stats") { StatsScreen(navController) }

  composable("wrapped") { com.music.echo.ui.screens.wrapped.WrappedScreen(navController) }

  composable("mood_and_genres") { MoodAndGenresScreen(navController, scrollBehavior) }

  composable("account") { AccountScreen(navController, scrollBehavior) }

  composable("new_release") { NewReleaseScreen(navController, scrollBehavior) }

  composable("charts_screen") { ChartsScreen(navController) }

  composable(
    route = "browse/{browseId}",
    arguments = listOf(navArgument("browseId") { type = NavType.StringType }),
  ) {
    BrowseScreen(navController, scrollBehavior, it.arguments?.getString("browseId"))
  }

  composable(
    route = "search/{query}",
    arguments = listOf(navArgument("query") { type = NavType.StringType }),
    enterTransition = { fadeIn(tween(250)) },
    exitTransition = {
      if (targetState.destination.route?.startsWith("search/") == true) {
        fadeOut(tween(200))
      } else {
        fadeOut(tween(200)) + slideOutHorizontally { -it / 2 }
      }
    },
    popEnterTransition = {
      if (initialState.destination.route?.startsWith("search/") == true) {
        fadeIn(tween(250))
      } else {
        fadeIn(tween(250)) + slideInHorizontally { -it / 2 }
      }
    },
    popExitTransition = { fadeOut(tween(200)) },
  ) {
    OnlineSearchResult(navController)
  }

  composable(
    route = "album/{albumId}",
    arguments = listOf(navArgument("albumId") { type = NavType.StringType }),
  ) {
    AlbumScreen(navController, scrollBehavior)
  }

  composable(
    route = "artist/{artistId}",
    arguments = listOf(navArgument("artistId") { type = NavType.StringType }),
  ) { backStackEntry ->
    // A podcast episode's "artist" is its show (an MPSP browse id), which is a playlist.
    val artistId = backStackEntry.arguments?.getString("artistId")
    if (PodcastPage.isShowBrowseId(artistId)) {
      LaunchedEffect(artistId) {
        navController.navigate("online_playlist/${PodcastPage.showId(artistId!!)}") {
          popUpTo(backStackEntry.destination.id) { inclusive = true }
        }
      }
    } else {
      ArtistScreen(navController, scrollBehavior)
    }
  }

  composable(
    route = "artist/{artistId}/songs",
    arguments = listOf(navArgument("artistId") { type = NavType.StringType }),
  ) {
    ArtistSongsScreen(navController, scrollBehavior)
  }

  composable(
    route = "artist/{artistId}/albums",
    arguments = listOf(navArgument("artistId") { type = NavType.StringType }),
  ) {
    ArtistAlbumsScreen(navController, scrollBehavior)
  }

  composable(
    route = "artist/{artistId}/items?browseId={browseId}?params={params}",
    arguments =
      listOf(
        navArgument("artistId") { type = NavType.StringType },
        navArgument("browseId") {
          type = NavType.StringType
          nullable = true
        },
        navArgument("params") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) {
    ArtistItemsScreen(navController, scrollBehavior)
  }

  composable(
    route = "online_playlist/{playlistId}",
    arguments = listOf(navArgument("playlistId") { type = NavType.StringType }),
  ) {
    OnlinePlaylistScreen(navController, scrollBehavior)
  }

  composable(
    route = "spotify_playlist/{playlistId}?title={title}&cover={cover}",
    arguments =
      listOf(
        navArgument("playlistId") { type = NavType.StringType },
        navArgument("title") {
          type = NavType.StringType
          defaultValue = "Playlist"
        },
        navArgument("cover") {
          type = NavType.StringType
          defaultValue = ""
        },
      ),
  ) { backStackEntry ->
    val playlistId = backStackEntry.arguments?.getString("playlistId") ?: return@composable
    val title = backStackEntry.arguments?.getString("title") ?: "Playlist"
    val cover = backStackEntry.arguments?.getString("cover") ?: ""
    SpotifyPlaylistDetailScreen(
      navController = navController,
      scrollBehavior = scrollBehavior,
      playlistId = playlistId,
      playlistTitle = title,
      playlistCover = cover,
    )
  }

  composable(
    route = "local_playlist/{playlistId}",
    arguments = listOf(navArgument("playlistId") { type = NavType.StringType }),
  ) {
    LocalPlaylistScreen(navController, scrollBehavior)
  }

  composable(
    route = "auto_playlist/{playlist}",
    arguments = listOf(navArgument("playlist") { type = NavType.StringType }),
  ) {
    AutoPlaylistScreen(navController, scrollBehavior)
  }

  composable(
    route = "cache_playlist/{playlist}",
    arguments = listOf(navArgument("playlist") { type = NavType.StringType }),
  ) {
    CachePlaylistScreen(navController, scrollBehavior)
  }

  composable(
    route = "top_playlist/{top}",
    arguments = listOf(navArgument("top") { type = NavType.StringType }),
  ) {
    TopPlaylistScreen(navController, scrollBehavior)
  }

  composable(
    route = "bottom_playlist/{bottom}",
    arguments = listOf(navArgument("bottom") { type = NavType.StringType }),
  ) {
    BottomPlaylistScreen(navController, scrollBehavior)
  }

  composable(
    route = "youtube_browse/{browseId}?params={params}",
    arguments =
      listOf(
        navArgument("browseId") {
          type = NavType.StringType
          nullable = true
        },
        navArgument("params") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) {
    YouTubeBrowseScreen(navController)
  }

  composable("settings") { SettingsScreen(navController, scrollBehavior) }
  composable("blocked_artists") { BlockedArtistsScreen(navController) }
  composable("disliked_songs") { DislikedSongsScreen(navController) }

  composable(
    route = "settings/update?highlightKey={highlightKey}",
    arguments =
      listOf(
        navArgument("highlightKey") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) { backStackEntry ->
    UpdateSettings(
      navController,
      scrollBehavior,
      highlightKey = backStackEntry.arguments?.getString("highlightKey"),
    )
  }

  composable(route = "settings/troubleshoot") {
    TroubleshootScreen(navController, scrollBehavior)
  }

  composable(
    route = "settings/echo_connect",
  ) {
    EchoConnectSettingsScreen(navController, scrollBehavior)
  }

  composable(
    route = "settings/audio_lab",
  ) {
    com.music.echo.ui.screens.settings.AudioLabScreen(navController, scrollBehavior)
  }

  composable(
    route = "settings/account?highlightKey={highlightKey}",
    arguments =
      listOf(
        navArgument("highlightKey") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) { backStackEntry ->
    AccountSettingsScreen(
      navController,
      scrollBehavior,
      highlightKey = backStackEntry.arguments?.getString("highlightKey"),
    )
  }

  composable(
    route = "settings/integrations?highlightKey={highlightKey}",
    arguments =
      listOf(
        navArgument("highlightKey") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) { backStackEntry ->
    AccountSettingsScreen(
      navController,
      scrollBehavior,
      highlightKey = backStackEntry.arguments?.getString("highlightKey") ?: "Integrations",
    )
  }

  composable("ambient_settings") {
    echo.music.iad1tya.ui.screens.settings.AmbientSettingsScreen(navController)
  }
  composable("settings/ambient") {
    echo.music.iad1tya.ui.screens.settings.AmbientSettingsScreen(navController)
  }

  composable(
    route = "settings/appearance?highlightKey={highlightKey}",
    arguments =
      listOf(
        navArgument("highlightKey") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) { backStackEntry ->
    AppearanceSettings(
      navController,
      scrollBehavior,
      activity,
      snackbarHostState,
      highlightKey = backStackEntry.arguments?.getString("highlightKey"),
    )
  }

  composable(
    route = "settings/appearance/section/{section}?highlightKey={highlightKey}",
    arguments =
      listOf(
        navArgument("section") { type = NavType.StringType },
        navArgument("highlightKey") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) { backStackEntry ->
    AppearanceSettings(
      navController,
      scrollBehavior,
      activity,
      snackbarHostState,
      highlightKey = backStackEntry.arguments?.getString("highlightKey"),
      section = AppearanceSettingsSection.fromId(backStackEntry.arguments?.getString("section")),
    )
  }

  composable("settings/appearance/theme") { ThemeScreen(navController) }
  composable("settings/music_flow") { MusicFlowSettings(navController, scrollBehavior) }
  composable("settings/shadowing") {
    echo.music.iad1tya.ui.screens.settings.ShadowingSettingsScreen(navController, scrollBehavior)
  }
  composable(
    route = "settings/appearance/haptics?highlightKey={highlightKey}",
    arguments =
      listOf(
        navArgument("highlightKey") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) { backStackEntry ->
    echo.music.iad1tya.ui.screens.settings.HapticsSettings(
      navController = navController,
      scrollBehavior = scrollBehavior,
      activity = activity,
      snackbarHostState = snackbarHostState,
      highlightKey = backStackEntry.arguments?.getString("highlightKey"),
    )
  }

  composable("settings/appearance/app_icon") {
    AppIconSettingsScreen(navController, activity, snackbarHostState)
  }

  composable("settings/appearance/font") {
    com.music.echo.ui.screens.settings.FontSelectionScreen(navController, scrollBehavior)
  }

  composable("settings/listening_summary") {
    com.music.echo.ui.screens.ListeningSummaryScreen(navController)
  }

  composable(
    route = "detailed_listening_history/{startTimestamp}",
    arguments = listOf(navArgument("startTimestamp") { type = NavType.StringType }),
  ) {
    echo.music.iad1tya.ui.screens.DetailedListeningHistoryScreen(navController)
  }

  composable("settings/appearance/liquidglass") {
    GlassEffectSettings(navController, scrollBehavior)
  }

  composable(
    route = "settings/content?highlightKey={highlightKey}",
    arguments =
      listOf(
        navArgument("highlightKey") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) { backStackEntry ->
    ContentSettings(
      navController,
      scrollBehavior,
      highlightKey = backStackEntry.arguments?.getString("highlightKey"),
    )
  }

  composable("uptime") { UptimeScreen(navController, scrollBehavior) }

  composable(
    route = "settings/ai?highlightKey={highlightKey}",
    arguments =
      listOf(
        navArgument("highlightKey") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) { backStackEntry ->
    AiSettings(
      navController,
      scrollBehavior,
      highlightKey = backStackEntry.arguments?.getString("highlightKey"),
    )
  }

  composable(
    route = "settings/player?highlightKey={highlightKey}",
    arguments =
      listOf(
        navArgument("highlightKey") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) { backStackEntry ->
    PlayerSettings(
      navController,
      scrollBehavior,
      highlightKey = backStackEntry.arguments?.getString("highlightKey"),
    )
  }

  composable("settings/player/transitions") {
    echo.music.iad1tya.ui.screens.settings.TransitionsSettings(navController, scrollBehavior)
  }

  composable(
    route =
      "settings/storage?autoOpenExportPicker={autoOpenExportPicker}&highlightKey={highlightKey}",
    arguments =
      listOf(
        navArgument("autoOpenExportPicker") {
          type = NavType.BoolType
          defaultValue = false
        },
        navArgument("highlightKey") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) { backStackEntry ->
    val autoOpenExportPicker = backStackEntry.arguments?.getBoolean("autoOpenExportPicker") ?: false
    StorageSettings(
      navController = navController,
      scrollBehavior = scrollBehavior,
      autoOpenExportPicker = autoOpenExportPicker,
      highlightKey = backStackEntry.arguments?.getString("highlightKey"),
    )
  }

  composable("settings/equalizer") { AxionEqScreen(onBackClick = { navController.navigateUp() }) }

  composable(
    route = "settings/privacy?highlightKey={highlightKey}",
    arguments =
      listOf(
        navArgument("highlightKey") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) { backStackEntry ->
    PrivacySettings(
      navController,
      scrollBehavior,
      highlightKey = backStackEntry.arguments?.getString("highlightKey"),
    )
  }

  composable(
    route = "settings/backup_restore?highlightKey={highlightKey}",
    arguments =
      listOf(
        navArgument("highlightKey") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) { backStackEntry ->
    BackupAndRestore(
      navController,
      scrollBehavior,
      highlightKey = backStackEntry.arguments?.getString("highlightKey"),
    )
  }

  composable("settings/extensions") {
    com.music.echo.ui.screens.settings.ExtensionSettingsScreen(
      navController = navController,
      scrollBehavior = scrollBehavior,
    )
  }
  composable("settings/discord") {
    echo.music.iad1tya.ui.screens.settings.DiscordSettings(navController, scrollBehavior)
  }

  composable("settings/lastfm") {
    echo.music.iad1tya.ui.screens.settings.LastFMSettingsScreen(navController)
  }

  composable("settings/discord/experimental") {
    echo.music.iad1tya.ui.screens.settings.DiscordExperimental(navController)
  }

  composable("settings/spotify_import") { SpotifyImportScreen(navController) }

  composable("settings/spotify_login") { backStackEntry ->
    val parentEntry =
      remember(backStackEntry) {
        runCatching { navController.getBackStackEntry("settings/spotify_import") }.getOrNull()
      }
    val viewModel: echo.music.iad1tya.spotifyimport.SpotifyImportViewModel =
      if (parentEntry != null) {
        androidx.hilt.navigation.compose.hiltViewModel(parentEntry)
      } else {
        androidx.hilt.navigation.compose.hiltViewModel()
      }
    SpotifyLoginScreen(
      navController = navController,
      onCookiesCaptured = { spDc, spKey ->
        viewModel.connectWithCookies(spDc = spDc, spKey = spKey)
      },
    )
  }

  composable(route = "settings/integrations/listen_together") {
    ListenTogetherSettings(navController, scrollBehavior)
  }

  composable(
    route = "settings/about?highlightKey={highlightKey}",
    arguments =
      listOf(
        navArgument("highlightKey") {
          type = NavType.StringType
          nullable = true
        },
      ),
  ) { backStackEntry ->
    AboutScreen(
      navController,
      scrollBehavior,
      highlightKey = backStackEntry.arguments?.getString("highlightKey"),
    )
  }

  composable("update") { UpdateScreen(navController) }

  composable("login") { LoginScreen(navController) }

  dialog("equalizer") { EqScreen(navController = navController) }

  composable("recognition") { RecognitionScreen(navController) }

  composable("recognition_history") { RecognitionHistoryScreen(navController) }
  composable("settings/changelog") { ChangelogScreen(navController, scrollBehavior) }
  composable("settings/commits") { CommitScreen(navController, scrollBehavior) }
  composable("generate") { GenerateScreen(navController) }

  composable("settings/navidrome_login") {
    val context = androidx.compose.ui.platform.LocalContext.current
    val entryPoint =
      dagger.hilt.android.EntryPointAccessors.fromApplication(
        context.applicationContext,
        com.music.echo.cloud.CloudEntryPoint::class.java,
      )
    com.music.echo.ui.screens.settings.cloud.NavidromeLoginScreen(
      navController,
      entryPoint.navidromeRepository(),
    )
  }

  composable("settings/navidrome_dashboard") {
    val context = androidx.compose.ui.platform.LocalContext.current
    val entryPoint =
      dagger.hilt.android.EntryPointAccessors.fromApplication(
        context.applicationContext,
        com.music.echo.cloud.CloudEntryPoint::class.java,
      )
    com.music.echo.ui.screens.settings.cloud.NavidromeDashboardScreen(
      navController,
      entryPoint.navidromeRepository(),
    )
  }

  composable("settings/jellyfin_login") {
    val context = androidx.compose.ui.platform.LocalContext.current
    val entryPoint =
      dagger.hilt.android.EntryPointAccessors.fromApplication(
        context.applicationContext,
        com.music.echo.cloud.CloudEntryPoint::class.java,
      )
    com.music.echo.ui.screens.settings.cloud.JellyfinLoginScreen(
      navController,
      entryPoint.jellyfinRepository(),
    )
  }

  composable("settings/jellyfin_dashboard") {
    val context = androidx.compose.ui.platform.LocalContext.current
    val entryPoint =
      dagger.hilt.android.EntryPointAccessors.fromApplication(
        context.applicationContext,
        com.music.echo.cloud.CloudEntryPoint::class.java,
      )
    com.music.echo.ui.screens.settings.cloud.JellyfinDashboardScreen(
      navController,
      entryPoint.jellyfinRepository(),
    )
  }
}
