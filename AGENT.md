# AGENT.md - Echo Music

Context file for AI agents (Antigravity, Claude Code, etc.) working in this repo.
Keep this file up to date as the project evolves — it's the fastest way to give
the agent full context without re-scanning the whole codebase every session.

## Development Rules & Guidelines

> **Maintenance rule:** whenever you add or change a feature, structure,
> module, build config, or convention in this repo, **update this file in
> the same PR/commit**. This file is only useful if it stays accurate —
> stale context is worse than no context, because the agent will act on it
> confidently and be wrong. Treat an out-of-date `AGENT.md` as a bug.

> **Dynamic Design Pattern rule:** Whenever you make ANY changes or updates to the UI, layout, or components, you **must automatically document** the new or updated design patterns directly in this `AGENT.md` file (and `DESIGN.md` if applicable) during the same session. This ensures that the AI's context regarding the project's visual aesthetic is dynamically kept up-to-date, so future tasks follow the newly introduced patterns accurately.

> **Attribution rule:** if a feature is ported from, adapted from, or
> inspired by another open-source project (even partially — a UI pattern,
> an algorithm, a parsing approach, a whole file), you **must** add or
> update an entry in `README.md`'s **Special Thanks** section in the same
> commit. Follow the existing table format there:
> `| **[Project Name](repo URL)** | What was taken/inspired, described specifically |`.
> Be specific in the description — not "inspiration" alone, but what part
> (e.g. "Material You UI inspiration", "Lyrics implementation reference",
> "Decryption handling and backup playback engine"), matching how existing
> entries like Metrolist, ArchiveTune, and SimpMusic are described. If code
> is copied or closely adapted rather than just conceptually inspired, say
> so plainly in the description, and check the source project's license is
> compatible before merging. Never port/adapt code without adding this
> credit — this applies even for small snippets, not just whole features.

> **Upcoming Update rule:** whenever you add a new feature, fix a bug, or merge
> a PR, you **must** update the `upcomingupdate.json` file in the root
> directory. Add your changes to the appropriate array (`features`, `bug_fixes`,
> or `contributors`) so that they are tracked for the next weekly release.

> **Do not push without explicit instruction.** Making code changes
> (editing files, committing locally) is fine whenever asked, but **never
> run `git push` — or otherwise publish changes to GitHub — unless I
> explicitly tell you to push** in that message (e.g. "push this",
> "push it", "commit and push"). Finishing a change, fixing a bug, or being
> asked to "commit" is not by itself permission to push. If you're unsure
> whether "push" was actually meant, stop and ask rather than assuming.
> This applies to every session, not just the current one.

> **Pre-push checklist — run through this every time before pushing:**
>
> 1. **Remove all temporary files.** Before committing and pushing, delete any
>    scratch/debug/automation scripts that were created during the session.
>    Common culprits:
>    - One-off Python/shell scripts (`fix_*.py`, `fix_*.sh`, `patch_*.py`, etc.)
>    - Debug log files (`build.log`, `*.log` — already in `.gitignore` but
>      double-check nothing slipped through)
>    - Temporary data files (`.json`, `.txt` scratch files created during
>      investigation)
>    Check with `git status` and `git ls-files | grep -E '\.(py|sh|log)'`
>    before staging. If a script is genuinely reusable project tooling, move
>    it to `scripts/` with a clear name and docstring; otherwise delete it.
> 2. **Verify the build is clean.** Run
>    `./gradlew :app:compileUniversalGmsDebugKotlin` and confirm
>    `BUILD SUCCESSFUL` with no errors before committing.
> 3. **Write a proper commit message.** Title + body in Conventional Commits
>    format (see "Commit message format" section below).
> 4. **Update `AGENT.md` and docs** if module structure, conventions, or
>    architecture changed — stale context is a bug.

> **Build & Installation rule:** During development, if you are asked to assemble or install the app, or if you are doing so autonomously for testing, **always use the Universal GMS variant** (e.g., `./gradlew assembleUniversalGmsDebug` or `./gradlew installUniversalGmsDebug`).

### UI rule: Nothing OS 5.0 Design (over Material You)

All UI work — new screens, new components, and edits to existing ones —
**must** follow the **Nothing OS 5.0 design** language (clean and minimal) rather than blindly
applying standard Material Design 3 guidelines or Material You.

We maintain a dedicated **[DESIGN.md](DESIGN.md)** file which serves as the central
hub for all design decisions, component usage, and style choices in the Echo Music codebase.

**Key Requirements:**
- **Clean and Minimal:** Emphasize the Nothing OS 5.0 aesthetic. Focus on high-contrast, typography-driven layouts, monochrome or minimal color palettes, and distinct geometry.
- **Avoid standard M3 containers:** Do not use standard M3 containers or generic Material You bouncy/rounded components. Replace them with stark, clean Nothing-style UI.
- **Do not refactor to strict M3:** Do not replace existing minimal components with `LargeTopAppBar` or standard M3 cards.
- **Song action icons:** Use 28.dp in the bottom-sheet action grids so Share, Start radio and Add line up.

If a new feature needs a UI pattern not covered in `DESIGN.md`, create a minimal, Nothing-OS-inspired pattern rather than pulling from the official Material 3 guidelines.

### Conventions worth following

- Kotlin official style: `val` over `var`, data classes for simple holders,
  sealed classes/interfaces for UI/playback state.
- New dependency versions go in `gradle/libs.versions.toml`
  (`[versions]` + `[libraries]`), referenced via `libs.xxx` — don't hardcode
  version strings in module `build.gradle.kts` files except for one-off
  Google/Firebase classpath deps in the root `build.gradle.kts`.
- New cross-cutting integrations (lyrics source, canvas provider, metadata
  source) → new Gradle module, not a package inside `:app`.
- Feature flags / build-time toggles go through `buildConfigField` in
  `app/build.gradle.kts` (see `CAST_AVAILABLE`, `IS_NIGHTLY` patterns).
- Room schema changes require a migration in `db/` and the schema JSON is
  version-controlled under `app/schemas/` — don't skip migrations.
- **Networking:** Use Ktor for all new network requests. Retrofit is maintained for legacy endpoints but should not be used for new features.

### Things to double check before assuming

- Exact current contents of `com/music/echo/echomusic/` (contains core app-level initializers/application class) and `:unison` (cross-cutting/shared utilities and common base classes) — check source before editing.

## What this app is

Echo Music is a native **Android** music streaming client (Kotlin + Jetpack
Compose) that streams from YouTube Music's catalog ad-free, and layers on
offline downloads, real-time synced lyrics, music recognition ("Echo Find"),
podcasts, local media playback, Spotify import, "Listen Together" (synced
group listening), Discord Rich Presence, and more. It ships as a single
**GMS** build variant (Google Cast + Firebase enabled) — the previous FOSS
(no-Google-services) flavor has been removed. See "Build variants" below.

Package/namespace: `echo.music.iad1tya` (app module). Application ID matches.

## Tech stack

- **Language:** Kotlin (JVM target 21), Gradle Kotlin DSL (`.kts`)
- **UI:** Jetpack Compose (Material 3, `material3 = 1.5.0-alpha18`), adaptive
  layouts (`androidx.compose.material3.adaptive`), `haze` for blur effects,
  `materialKolor` for Material-You-style dynamic color, Coil 3 for image
  loading, Lottie for animations, `shimmer` for loading placeholders,
  `smoothCorner` for custom shapes.
- **Architecture:** MVVM — ViewModels (`viewmodels/`, 30 files) + Compose
  screens (`ui/screens/`) + Repository-ish data layer under `data/`/`db/`.
  Hilt (`dagger.hilt`) is used throughout for DI (see `di/AppModule.kt`,
  `di/NetworkModule.kt`).
- **Persistence:** Room (`db/entities/`, `db/daos/`), DataStore Preferences
  (`utils/dataStore`).
- **Playback:** Media3 / ExoPlayer (`media3`, `media3-session`, `media3-hls`,
  `media3-ui`, `media3-okhttp`) — core logic in `playback/` (`MusicService.kt`,
  `PlayerConnection.kt`, `ExoDownloadService.kt`, `ChunkingDataSource.kt`,
  `SleepTimer.kt`, `audio/`, `queues/`). FFmpegKit is used for audio export.
- **Networking:** Ktor client + Retrofit (both present — Retrofit mainly for
  legacy/simple calls, Ktor for newer code), OkHttp, Jsoup for scraping,
  kotlinx.serialization + Gson.
- **Other:** Protobuf (lite, for message serialization), Guava +
  coroutines-guava, WorkManager, Firebase Analytics/Crashlytics
  (**GMS flavor only**), Google Drive API (GMS flavor, for backup/sync),
  Play Services Cast (GMS flavor).
- **Build system:** Gradle version catalog at `gradle/libs.versions.toml`
  (always add new deps here, not inline). AGP `9.0.0`, Kotlin `2.3.10`,
  KSP for annotation processing (Room, Hilt).

## Module map (multi-module Gradle project)

Root `:app` depends on all of these library modules — each is a focused,
mostly-independent feature/integration:

| Module | Purpose |
|---|---|
| `:app` | Main application — UI, ViewModels, MusicService, DB, DI, app-level orchestration |
| `:core` | Shared models, constants, Room database, DataStore, and common utilities |
| `:playback` | Pure ExoPlayer/Media3 logic — Queues, Equalizer, ChunkingDataSource, SleepTimer, BeatAnalyzer |
| `:lyrics` | Lyrics orchestration — LyricsHelper, LyricsEntry, LyricsUtils, all provider impls, AI translation |
| `:innertube` | YouTube Music InnerTube API client (the core music source) |
| `:kugou`, `:lrclib`, `:betterlyrics`, `:youlyplus`, `:paxsenixlyrics`, `:simpmusic` | Individual lyrics source providers (each consumed by `:lyrics`) |
| `:shazamkit` | Music recognition ("Echo Find") |
| `:canvas`, `:echomusiccanvas`, `:applecanvas` | Canvas-style looping video backgrounds for tracks (different providers) |
| `:artistvideo` | Artist video features |
| `:unison` | Cross-cutting shared utility module (check source before editing) |

When adding a new external integration (a new lyrics source, a new canvas
provider, etc.), the existing pattern is: **new Gradle module**, register it
in `settings.gradle.kts`, add it as an `implementation(project(":name"))` in
`app/build.gradle.kts`, wire it up via Hilt in `di/`.

## App module internal structure

Path: `app/src/main/kotlin/com/music/echo/` (note: source dir is `kotlin/`,
not `java/` — despite what older internal docs may say).

```
ai/             AI features (lyrics translation providers, etc.)
api/            External API clients not covered by a dedicated module
constants/      Preference keys / constant definitions (DataStore keys live here)
data/           Data layer glue
db/
  entities/     Room entities (Song, Album, Artist, Playlist, Lyrics, etc.)
  daos/         Room DAOs
di/             Hilt modules (AppModule, NetworkModule, Qualifiers, entry points)
discord/        Discord Rich Presence integration
echomusic/      Core app-level classes (Application class, core initializers)
eq/             Equalizer
extensions/     Kotlin extension functions
listentogether/ "Listen Together" synced group listening feature
localmedia/     Local on-device media file playback
lyrics/         Lyrics orchestration (aggregates the lyrics provider modules)
models/         Shared data models
playback/       Media3/ExoPlayer service, download manager, queueing, audio
quicksettings/  Android quick settings tile
recognition/    Music recognition (Echo Find) app-side logic
spotify/        Spotify API integration
spotifyimport/  Import playlists/tracks from Spotify
ui/
  component/    Reusable Compose components (backdrop, floating tab bar, shimmer, etc.)
  menu/         Context/dropdown menus
  player/       Now-playing / player UI
  screens/      Top-level screens (Home, Search, Library, Album, Artist, Settings, etc.)
  theme/        Theme.kt, Type.kt, Font.kt, color extraction, dynamic color
  utils/        UI-specific utilities
utils/          General utilities (largest non-UI folder, 44 files)
viewmodels/     ViewModels, one (or a few) per screen/feature (30 files)
widget/         Home-screen widget
```

## UI / design system notes

- **Nothing OS 5.0 / Glassmorphism Aesthetic:**
  - When designing components that require a translucent or frosted glass effect (like bottom navbars or mini-players), use the custom `Modifier.liquidGlass(config = ...)` rather than standard alpha background colors.
  - To achieve a **dense, clean blur** (without a muddy grey tint), use a high `blurRadius` (e.g., `64f`) and explicitly set the `surfaceTintColor` to `MaterialTheme.colorScheme.surface` or `Color.Black` (if pureBlack), while keeping the `surfaceOpacity` moderate (e.g., `0.5f`).
  - **Flat Integration:** In floating toolbars or navbars, integrate action buttons (like FABs or overflow menus) directly as flat `FloatingNavigationToolbarActionItem`s or `StandardFloatingActionButton`s with `elevation = 0.dp`. Do NOT use `VibrantFloatingActionButton` or elements with default drop shadows, as they render a detached, ugly shadow beneath the translucent glass.

- Material 3 with **dynamic color**: on Android 12+, uses system dynamic
  color by default; otherwise generates a scheme from `DefaultThemeColor`
  (`0xFFED5564`) via `materialKolor`'s `rememberDynamicColorScheme`
  (spec `SPEC_2025`, style `TonalSpot`). See `ui/theme/Theme.kt`.
  A custom "pure black" dark mode variant is supported.
  Users can override the seed color from settings.

- `AlbumArtThemeRecoloringKey` is an independent, opt-in Appearance setting
  (default `false`). When enabled, `MainActivity` extracts a theme color from
  the current track artwork only while `PlayerConnection.isEffectivelyPlaying`
  is true, covering both local and Cast playback. When disabled, playback is
  inactive, metadata or artwork is unavailable, or extraction fails, the app
  falls back to the selected theme seed. With the default `DefaultThemeColor`
  seed, Android 12+ continues to use system wallpaper colors. Monochrome mode
  retains precedence. Selecting a palette must never change this preference.
- Manual verification: on a fresh install, confirm album-art recoloring is off
  and the default system palette remains active. Verify local and Cast playback
  do not recolor the app while it is off; enable the setting and verify artwork
  recoloring occurs only during effective playback. Pause or stop playback,
  clear the current track, or test missing/invalid artwork and confirm the
  selected/system palette is restored.
- Adaptive layouts (`androidx.compose.material3.adaptive`) are used —
  design new screens to work across phone/tablet/foldable widths.
  A "floating tab bar" custom component exists at
  `ui/component/floatingtabbar/` — prefer reusing it over building new nav UI.
- Icons: partly Material Symbols/Icons Extended
  (`androidx.compose.material.material-icons-extended`), plus custom SVG
  drawables generated via `scripts/compose_svg_drawable.py` and
  `scripts/download_material_icons.py` — check those scripts before manually
  adding new vector assets.
- Shimmer loading placeholders (`ui/component/shimmer/`, `libs.shimmer`) are
  the standard loading-state pattern — use them for new async-loading UI
  instead of spinners.
- Song share card (`ui/component/SongShareCardDialog.kt`): "Share as card" in
  the player, library and YouTube song menus (the library menu hides it for
  local files). One
  `SongCardRenderer` draws the 9:16 card on a `Canvas` at a 1080-wide design
  size scaled to any width, so the live preview and both exports match exactly.
  `SongCardExporter` saves a 1080-wide PNG or a 540x960 looping GIF (72 frames,
  80 ms) made by the built-in `utils/GifEncoder` (shared palette, light ordered
  dithering, changed-area frames; covered by `GifEncoderTest`), writes it to
  the cache and shares it through the FileProvider with the song link.
- Settings landing page (`SettingsScreen.kt`): the **Account** group comes
  first (category `ACCOUNT`, then Audio, Personalize, Library, System). Its
  Account row shows the signed-in name and email when the cookie has `SAPISID`,
  else the generic Account text. `LoginScreen` clears the stored name, email
  and handle when a new cookie belongs to another account and its account info
  cannot be fetched, so the row never pairs one account's identity with
  another's cookie. Entries reachable elsewhere (Echo Wrapped, Listen Together)
  live in `searchOnlyItems` and appear only while searching; Listen Together
  also sits under Integrations on the Account page, and Listening Summary is in
  Library & Data.
- Settings sub-pages with a live preview (Appearance › Player style uses
  `PlayerLivePreviewCard`, Liquid Glass uses `GlassLivePreviewCard`): the
  preview is pinned above the list only while the list keeps at least 240dp
  below it, otherwise it scrolls inline. Tapping a preview part highlights and
  scrolls to its setting; bump a counter and provide it through
  `LocalHighlightRequest` so repeat taps re-scroll, and provide the pinned
  preview's bottom edge through `LocalHighlightVisibleTop` so
  `scrollToOnHighlight` centres the row in the visible area. Name the target row
  with `previewPartTargetName` and keep the preview in sync with the real
  player/glass behaviour when a setting changes how it looks.
- Launch intro (`ui/component/LaunchIntro.kt`, video `res/raw/launch_intro.mp4`):
  `MainActivity` shows it over the app in a fading `AnimatedVisibility` only on
  a fresh start from a launcher icon (`ACTION_MAIN` + `CATEGORY_LAUNCHER`, no
  saved state), while `LaunchIntroKey` (Appearance, default on) is on and the
  system animator scale is above 0. The app composes underneath while it plays,
  so the video is on a `SurfaceView` (a `TextureView` drops and freezes frames
  while the main thread is busy) and starts only once its first frame is
  rendered; it is skipped if that takes over 3 s. A SurfaceView cannot fade, so
  the background covers it until that first frame and fades over it at the end
  before the overlay fades out. It ends on the video's end, a tap, back, leaving
  the app, a playback error or an 8 s timeout. Its sound is off when other
  audio plays as it starts (checked again right before it plays; once it plays
  its own sound counts as active audio) and turns off if the ringer leaves
  normal mode. `MainActivity` drives it with a `MutableTransitionState`;
  `launchIntroShowing` stays true until the fade-out has finished, and startup
  dialogs and the notification permission prompt wait for it to turn false
  (`onStart` asks instead if the app was left during the intro). Gate new
  startup dialogs the same way. The
  video is a square 1080x1080 clip whose edges fade into `0xFF050407`, the
  intro's background, so it blends into any screen shape; keep both in step if
  the video is replaced.

## Commit message format (required)

Every commit/PR title **must** follow Conventional Commits style, matching
this repo's actual history:

```
<type>(<scope>): <short, imperative summary>
```

Examples from this repo's own log:
- `feat(ui): implement Material You pill-shaped inputs and dialog buttons`
- `fix(db): prevent SQLiteConstraintException crash on map inserts`
- `fix(spotify): handle SSO popups in Spotify login by intercepting multiple windows`
- `fix(datastore): gracefully handle ClassCastException on corrupted preference keys`
- `build(deps): upgrade safe non-compose dependencies`

Rules:
- **type**: `feat`, `fix`, `build`, `chore`, `refactor`, `docs`, `perf`,
  `test`, or `ci` — pick the one that actually matches the change.
- **scope**: the module or area touched, lowercase, e.g. `ui`, `db`,
  `spotify`, `datastore`, `deps`, `playback`, `lyrics`, `di`. Keep it short
  and specific — this is what makes the log scannable.
- **summary**: imperative mood ("implement", "fix", "prevent" — not
  "implemented" or "fixes"), no trailing period, concise enough to read as
  a single line in `git log --oneline`.
- **Body** (commit description / PR description): a short paragraph
  explaining *what changed and why*, specific enough that someone reading
  it later understands the change without opening the diff — e.g. naming
  the exact components/files affected and the concrete before→after
  behavior, the way the pill-shaped-inputs commit names `OutlinedTextField`,
  `CircleShape (24.dp)`, and the `TextButton`→`Button` swap explicitly.
  Avoid vague bodies like "UI improvements" or "bug fixes."

When pushing a new feature or fix, generate both the title and body in this
format, and don't omit the body for anything beyond a trivial one-line fix.

## Build variants

**GMS only.** The `foss` product flavor has been removed — do not add code,
docs, or CI steps that reference a `foss` build, and do not re-introduce a
`foss` flavor without an explicit decision to do so. `variant` dimension now
has a single flavor: `gms` (Google Cast + Firebase enabled). The `abi`
dimension is unchanged: `universal`, `arm64`, `armeabi`, `x86`, `x86_64`.

```bash
# Debug build
./gradlew assembleUniversalGmsDebug

# Release build (needs signing env vars: STORE_PASSWORD, KEY_ALIAS,
# KEY_PASSWORD and app/keystore/release.keystore)
./gradlew assembleUniversalGmsRelease
```

Release builds are also GMS only — there is no separate FOSS release
artifact anymore. `gmsImplementation`-scoped dependencies (Firebase, Cast,
Play Services Auth, Google Drive API) are effectively always active now;
new Google-Play-Services-dependent code no longer needs flavor gating, but
keep using `gmsImplementation` in `build.gradle.kts` for consistency and in
case a FOSS flavor is reintroduced later.
min/target/compile SDK: `minSdk 26`, `targetSdk 36`, `compileSdk 36`.
NDK `27.0.12077973`. JDK 21 (kotlin/java toolchain).

## Config & secrets

- `local.properties` (from `local.properties.template`) — Android SDK path.
  Never commit.
- `app/google-services.json` — Firebase config, **optional**; app builds fine
  without it (GMS-only feature).
- Build-time secrets read from `local.properties` first, then env vars:
  `LASTFM_API_KEY`, `LASTFM_SECRET`, `GH_CLIENT_ID`, `GH_CLIENT_SECRET`.
  Also `FLOW_NEURO_BASE_URL` / `FLOW_NEURO_API_KEY` (defaults to
  `https://api.flowneuroengine.com`) as Gradle properties.
- AI lyrics translation is configured **in-app** (Settings → AI Settings),
  not at build time — supports OpenRouter (default) or custom
  OpenAI/Anthropic/Gemini-compatible providers.
- Never commit: `local.properties`, `*.keystore`, real `google-services.json`,
  any `gradle.properties` containing signing credentials.

## Recommendation query safety

`DatabaseDao.quickPicks` and `forgottenFavorites` use a bound, per-invocation random seed to order song row IDs deterministically (including Quick Picks' fallback seeds). Do not use SQLite `RANDOM()` in queries returning Room relations: Room resets and re-executes the parent statement while building relations, so a randomized `LIMIT` can return different IDs and crash with `NoSuchElementException` from the generated relation map even inside `@Transaction`. A new invocation gets a new seed, preserving refresh variety without a schema migration.

## Testing

A 4-tier test suite covers database migrations, scoring algorithms, repository persistence, caching, and UI flows:
- **Tier 1 (Pure Logic):** `app/src/test/.../generate/LocalTasteScoringTest.kt` (pure JVM scoring, skip penalty, recency, time-of-day bonuses, candidate filter) and `RecommendationScoringTest.kt` (Last.fm additive scoring bonuses).
- **Recommendation relations regression:** `core/src/test/.../db/RecommendationRelationsTest.kt` loads Quick Picks and Forgotten Favorites with more than 100 candidates, checks stable seeded selections and artist relations (including artistless songs), exclusion filtering, and variety across seeds.
- **Tier 2 (Database Migration & Cache):** `core/src/test/.../db/Migration46To47Test.kt`, `Migration47To48Test.kt` (v47 -> v48 `taste_profile` table), and `app/src/test/.../generate/TasteProfileProviderTest.kt` (1-hour TTL cache, refresh, offline fallback).
- **Tier 3 (Repository Logic):** `app/src/test/.../generate/SongPlayStatsRepositoryTest.kt` (accumulated play time, skip tracking, error handling with fake DAOs).
- **Tier 4 (UI & Pipeline Flow Tests):** `app/src/test/.../generate/GenerateViewModelTest.kt` (state transitions, exclusions handling, cancel logic) and `RecommendationEngineTest.kt` (multi-source scoring, filtering, exclusion enforcement).

Run tests with:
```bash
./gradlew :core:testDebugUnitTest :app:testUniversalGmsDebugUnitTest
```

## CI

- `.github/workflows/android-build.yml` — runs `:domain:test`, `:dsp-core:test`, `:metadata:test`, `:canvas:test`, `:lrclib:testDebugUnitTest`, `:audio-dsp:testDebugUnitTest`, `:playback:testGmsDebugUnitTest`, `:core:testDebugUnitTest`, `:lyrics:testDebugUnitTest`, and `:app:testUniversalGmsDebugUnitTest` unit tests before assembling APK artifacts.
- `.github/workflows/codeql.yml` — static analysis / security scanning.

## Local Taste Engine

The Local Taste Engine (`echo.music.iad1tya.generate`) provides offline, account-free algorithmic recommendation and smart mix generation:
- **Database (v47, v48):**
  - v47: Introduces `song_play_stats` (keyed by normalized `trackKey` = `"${title.trim()}|${artist.trim()}".lowercase()`) and `recommendation_exclusions`. Auto-migration backfills legacy playback history without data loss.
  - v48: Re-introduces `taste_profile` table (`TasteProfileEntity`, `TasteProfileDao`) storing Last.fm top artists, tracks, and genre snapshots.
- **Last.fm Taste Integration (Slice 2 & 3):**
  - `LastFmTasteApi`: Ktor-based queries for `track.getSimilar`, `artist.getSimilar`, and `tag.getTopTags`.
  - `TasteProfileProvider`: Manages 1-hour TTL cache snapshot (in-memory + Room database cache, with fallback to 30-day local history).
  - `GenresRepository`: 1-hour in-memory TTL caching for track genres and weighted genre preferences derived from user history and taste profiles.
  - `RecommendationEngine`: Multi-source ranking with additive bonuses (`+2.0f` similar track, `+1.0f` similar artist, `+1.5f` user top genre match, `+1.0f` candidate genre match — max `+5.5f`), seed expansion, exclusion filtering, and YouTube music catalog resolution.
  - `:innertube` `fetchTasteSignals`: InnerTube query extracting candidate genre and mood signals from chip filters and shelf headers.
  - `GenerationStatus`: Cross-screen reactive status tracker (`StateFlow<GenerationState>`) coordinating generation states (`Idle`, `Running`, `Done`, `Failed`) across `GenerateViewModel` and dialogs.
- **Playback Hooks:** Integrated into `MusicService.kt` via `onPlaybackStatsReady` (Hook 1: listened duration and completion ratios) and `onMediaItemTransition` (Hook 2: skip detection).
- **Scoring & Candidate Expansion:** Pure function `scoreStats` applies play weights, heavy skip penalties (-3.0), liked bonuses (+5.0), 7-day recency boosts (+1.5), and time-of-day momentum (morning/night +1.3x). Seeds expand via YouTube related tracks, Last.fm similarity graph, and genre alignments.
- **UI & Navigation:** `GenerateScreen.kt` implements a clean Nothing OS 5.0 layout with surface translucency (`surfaceVariant.copy(alpha = 0.3f)`), flat elevation (`0.dp`), and `RoundedCornerShape(24.dp)` containers. Accessible via the Library Playlists tab and navigable to `local_playlist/{playlistId}` upon generation.
- **Quick Taste Generation:** `CreateAiPlaylistDialog` includes a "From Taste" quick action button, initiating local taste mix generation without requiring LLM setup.
- **Exclusion Action:** `SongMenu.kt` provides "Never recommend again" / "Allow in recommendations" action saving exclusions to `RecommendationExclusionEntity`.

## Music Flow

Optional full-screen vertical swipe discovery (`echo.music.iad1tya.musicflow`, route `music_flow`, settings route `settings/music_flow`). It is a UI/orchestration layer over the existing player — never add a player, ExoPlayer or service for it.

- **Playback ownership:** `MusicFlowCoordinator` turns settled pager pages into commands on the shared `MusicService` via the `MusicFlowPlayer` interface (`PlayerConnectionMusicFlowPlayer` in production). First takeover plays a `MusicFlowQueue` (a normal `Queue`); later swipes `seekTo` inside it. Flow "owns" playback only while `MusicService.activeQueue` is its queue instance — any playlist/radio/clear replaces it and Flow stops commanding. Requests carry increasing ids and are debounced in `MusicFlowViewModel`, so rapid swipes only command the final page.
- **Queue handoff:** before the first takeover, `MusicService.snapshotQueue()` captures the prior queue (in memory only, never persisted, so nothing stale is restored after process death). `Restore previous queue` calls `restoreQueueSnapshot` only while Flow still owns playback; a superseding queue invalidates it. Opening the normal player keeps the current Flow song.
- **Auto-next off:** `MusicService.setPauseAtEndOfItems(queue, true)` sets `pauseAtEndOfMediaItems` scoped to that queue; the `currentQueue` setter clears it as soon as another queue becomes active.
- **Feed:** `MusicFlowSession` (singleton) is append-only with stable page→song mapping, dedups by song id and `trackKeyOf`, caps at 300 items, ~12 initial items, prefetch when ≤4 remain, at most 3 fetches per load. `MusicFlowRepository` seeds from now playing, recent history, liked songs and Quick Picks, expands with InnerTube radio (`YouTube.next` `RDAMVM`), cold-starts from `YouTube.home()` songs, and falls back to downloaded songs offline. Filters reuse explicit/video/blocked-artist settings, `recommendation_exclusions`, hidden Quick Picks and (optionally) recently played. No trending/popularity labels — no verified source exists.
- **Signals:** Not interested = session hide; Never recommend again = `RecommendationExclusionEntity` (existing table, no migration); Less like this = session artist downweight. `MusicService` does not record a skip for a Flow track listened < `MusicFlowQueue.BROWSE_SKIP_THRESHOLD_MS` (10 s).
- **Preferences:** `MusicFlow*Key` in `PreferenceKeys.kt`, read through `MusicFlowPreferences.from` (animated background inherits `CanvasThumbnailAnimationKey` until set).
- **UI:** `ui/screens/musicflow/MusicFlowScreen.kt`, `ui/component/musicflow/` (`MusicFlowPage`, `MusicFlowEntryCard`). Route hides the nav rail and mini-player like `ambient_mode`; `LocalExpandPlayer` (MainActivity) lets "Open player" expand the existing sheet. Canvas reuses `AmbientCanvasBackground` on the active playing page only; lyrics reuse `InlineLyricsView`. `MusicFlowViewModel` fetches missing lyrics for the playing song itself via `LyricsHelper` (respecting `MusicFlowLyricsKey` and Data saver) because `MusicService`'s own fetch is gated on `ShowLyricsKey`, which nothing in the app sets — the player views fetch on demand the same way.
- **Long metadata:** Track titles and artist names use Compose marquee scrolling when they exceed the available width.
- **Playback control:** `MusicFlowPage` overlays a 56dp, 65%-white play/pause icon at the center of the album artwork, inside a transparent 72dp touch target. No filled background or bottom play/pause button; the bottom progress line retains 16dp bottom spacing. Direct icon taps call the shared playback action, and the glyph reflects the active song's playback state.
- **Lyric synchronization:** `MusicFlowScreen` samples the shared player's position every 50ms, including paused seeks, resets timing on song changes and applies the matching song's saved `lyricsOffset`. Parsed lyrics are keyed by media id and lyric contents. `MusicFlowLyricFrame` selects the current timestamp and separate upcoming nonblank line without promoting previews during intros or instrumental gaps. `MusicFlowLyricsView` animates timestamp-index changes with a 280ms slide/fade (180ms outgoing fade), reverses direction for backward seeks, and disables transitions for reduced motion. Timing regression tests live in `MusicFlowLyricFrameTest`.

## Ambient Mode Canvas

Ambient Mode keeps the existing album-art square and layers muted Canvas artwork inside that same clipped square. The normal album art remains underneath as the fallback; Canvas follows playback state and is non-interactive.

## Library UI Separation

`LibraryScreen.kt` separates the Library overview into two equal-width custom `Row`-based swipeable underlined source tabs (`In App Library` and `Spotify`, driven by `HorizontalPager` with a live sliding underline indicator and session UI state without a new DataStore preference) positioned directly below the `ChipsRow` category filter bar (`Playlists`, `Songs`, `Albums`, `Artists`, `Podcasts`, `Local`). `LibraryFilter.SPOTIFY` is omitted from `ChipsRow` and the Appearance Settings default-chip picker while remaining in `LibraryFilter` for legacy preference fallback (`SPOTIFY` maps to the `Spotify` source tab and resets `ChipSortTypeKey` to `LIBRARY`). `LibraryMixScreen.kt` has its own `SortHeader` (`MixSortType`), renders In-App shortcut cards (`AutoPlaylistButton` 2-column grid), a simple `Playlists` heading and horizontal circular `LazyRow` thumbnail preview (`PlaylistThumbnail` with `CircleShape`), followed by `Artists` and `Albums`. `LibrarySpotifyScreen.kt` renders exclusively inside the `Spotify` tab using `LazyVerticalGrid` + `GridItem` cards (`GridItemsSizeKey`), with its own `SortHeader` (`Default`, `Name`, `Song count`), shimmer placeholders while loading, existing Spotify content with an animated rotating refresh button and Toast sync feedback (`spotify_sync_success` / `spotify_sync_failed`) when available, and a minimal empty state with no login prompt or CTA when unavailable. `SpotifyPlaylistDetailScreen.kt` includes inline TopAppBar search filtering by track title or artist alongside an animated rotating refresh button and Toast sync feedback.


## Automatic Downloads

- Player Settings exposes a configurable cap for **Auto-download frequently played songs**: 10, 25, 50, 100, or unlimited (stored as 0); default is 25.
- A track becomes eligible after at least two completed plays overall and a listen within the last 7 days; tracks with more skips than completed plays are excluded.
- Listening-history eligibility comes from the existing `song_play_stats` table for frequently played downloads. **Auto-download liked songs** is separate: `MusicService.toggleLike` calls `enqueueAutomaticDownload` when `AutoDownloadOnLikeKey` is enabled.
- On-like downloads and frequently played downloads share the same automatic-download cap. Existing downloaded or in-progress automatic downloads count toward it, while manual downloads do not.
- The cap counts only auto-download requests, including queued, paused, downloading, and completed requests. Manual downloads do not count toward it and are never deleted by the cap.
- Automatic requests are marked in `DownloadRequest.data` with `DownloadUtil.AUTO_DOWNLOAD_DATA_PREFIX`; display titles strip that marker before being saved to the song database.
- `MusicService.enqueueAutomaticDownload` serializes new automatic requests and reserves IDs while the DownloadManager is catching up, preventing repeated playback events from exceeding the cap.

## Spotify Authentication Architecture

Spotify authentication is adapted from Vivi Music (`com.music.spotify`):
- **WebView Login:** Rendered full-screen via `SpotifyLoginScreen.kt` (route `settings/spotify_login`). Uses an Android mobile Chrome User-Agent (`Linux; Android 14; SM-S921U...`) to avoid Google OAuth `disallowed_useragent` blocks and bot challenges. Navigation allows normal redirects (`return false`), extracting `sp_dc` and `sp_key` cookies directly from `CookieManager.getCookie("https://open.spotify.com")` on navigation events.
- **Token Acquisition & Nuance Fallback:** `SpotifyAuth.kt` generates TOTP tokens using a hardcoded `DEFAULT_NUANCE` (v=61) and in-memory `cachedNuance`, avoiding blocking calls to GitHub during normal authentication. When an anonymous token is received, it executes a single retry with `forceRefreshNuance = true` via the GitHub Gist API. Server time offset is cached (`serverTimeOffsetSec`) with fallback to local epoch time (`System.currentTimeMillis() / 1000`).
- **Session Management:** `SpotifySessionManager.kt` and `SpotifyImportRepository.kt` manage token caching, 60s expiration grace periods, and distinguish 401 unauthenticated errors (clears session and prompts re-login) from network failures (preserves cached session). All legacy DataStore keys (`SpotifySpDcKey`, `SpotifyAccessTokenKey`, etc.) are preserved.

## Echo Wrapped & Listening Age

Full-screen story experience under `com.music.echo.ui.screens.wrapped` (`WrappedScreen`, `EchoWrappedViewModel`, `WrappedAnalytics`, `WrappedModels`, `WrappedDesign`, `WrappedIllustrations`, `WrappedSlides`, `WrappedSlidesPart2`, `WrappedHistoryStore`, `WrappedShareCard`, `WrappedShareEditor`, `WrappedShareHelper`):
- **17 Canonical Slides + Summary Poster (`WrappedSlideKind`, 18 slides total):** Intro Track (`firstSongEventInRange`), Total Minutes + streaks/circadian habits, Listening Age (`#1006` weighted release-year era model + returning-user guess-before-reveal via `WrappedHistoryStore` & prior DB year), 6 Sound Statuses with Canvas illustrations, interactive tap-to-sample Top 5 Genres, Song Stats + Top 50 playlist creation, Top 3 Song Journeys with lifetime discovery dates, flippable 3D Top Album Crate (`AlbumCrate3D`), Top Playlists (`mostPlayedPlaylistsInRange`), Podcast Stats (`PodcastProgress` + `PodcastShowStore`), rich Artist Stats & shareable Trading Cards (`ArtistTradingCardsSlide`), SoundAtlas Listening Place (inferred from genres, peak hours & `ContentCountryKey`), flippable Year as a Book (`BookCover3D`), multi-year Time Machine (`yearlyListeningEvolution`), thermal-style month-by-month Listening Receipts (`ListeningReceiptsSlide` & `ListeningReceiptSheet` drill-down across Songs/Artists/Albums/Playlists/Podcasts), Top Artist & Podcast Thank You cards, and the 9:16 Summary Poster (`RecapSlide` + per-slide `WrappedCardLayout.SLIDE_HIGHLIGHT`).
- **Story Gestures & Polish:** Top progress segments, tap left/right, hold to pause, horizontal swipe, swipe down to close, dynamic `Palette` artwork tinting over `SlidePalettes`, audio preview playback with corner mute button, and `ANIMATOR_DURATION_SCALE == 0f` reduced-motion support.

## Nothing OS Design System

Selectable app-wide visual theme system unlocked via **Settings → Appearance → Theme** (`Nothing` dark `#000000` and `Nothing Light` `#F4F4F4`, stored in `IsNothingThemeKey` alongside `DarkModeKey` / `PureBlackKey` and indexed in `SearchableSettings`):
- **Design Tokens (`ui/theme/NothingTokens.kt`, `Theme.kt`, `PlayerSliderColors.kt`):** Provides `LocalIsNothingTheme` / `MaterialTheme.isNothingTheme` and `LocalNothingTokens` / `MaterialTheme.nothing` (`NothingDarkTokens` & `NothingLightTokens`), `NothingRed = Color(0xFFD71921)`, bundled fonts (`res/font/dot_gothic_16.ttf`, `inter.ttf`, `jetbrains_mono.ttf`), uppercase `DotGothic16` display/section headers, `Inter` track/body typography, tabular `JetBrains Mono` timers/indices (`"tnum"`), flat `0.dp` surfaces (`canvas`/`surface1`/`surface2`), `1.dp` hairline borders (`border`), `CircleShape`/`999.dp` pills, and spring-damped `NothingMotion`.
- **Reusable Components (`ui/component/NothingComponents.kt`):** `NothingDotEqualizer`, `NothingDottedSeekbar` (solid active line + Nothing Red thumb + dotted remaining track, shared by seekbar and volume slider), `NothingCircularProgressArtwork`, `NothingMiniProgressLine`, `NothingSwitch` + theme-aware `EchoSwitch`, `NothingDottedDivider`, `NothingSectionHeader`, `NothingCard`, `NothingStatusPill`, `NothingPillButton`, `NothingCircleTransportButton`, and `NothingArtworkFrame`.
- **Chrome, Players & Screens:** `MainActivity`, `FloatingNavBar`, `FloatingNavigationToolbar`, `AppNavigation`, `MiniPlayer`, `FloatingMiniPlayer`, `Player`, `Thumbnail`, `Queue`, `Lyrics`, `MetroLyrics`, `PlayerSyncedLyricsView`, `HomeScreen`, `HomeShortcutTile`, `SearchScreen`, `OnlineSearchResult`, `OnlineSearchScreen`, `LocalSearchScreen`, `LibraryScreen`, `LibraryPlaylistsScreen`, `AutoPlaylistButton`, `LocalSongScreen`, `Items`, `AlbumScreen`, `LocalPlaylistScreen`, `OnlinePlaylistScreen`, `AutoPlaylistScreen`, `TopPlaylistScreen`, `BottomPlaylistScreen`, `CachePlaylistScreen`, `SpotifyPlaylistDetailScreen`, `ArtistScreen`, `AmbientGlowBackground`, `AmbientModeScreen`, `OnlineBlur`, `HeartBurstIcon`, `NavigationTitle`, `ChipsRow`, `SortHeader`, `Dialog`, `BottomSheetMenu`, `Material3SettingsGroup`, `AxionEqScreen`, and settings screens suppress rainbow blur/glass washes and adopt monochrome hardware styling when `MaterialTheme.isNothingTheme` is enabled without altering playback, database, API, or business logic.

## Mix Analysis Policy & Model Lifecycle

- **Bounded look-ahead (`MixAnalysisPolicy` + `AnalysisQueue`):** Upcoming Mix pre-analysis (`LIMITS`) pauses (`0` ahead) on `THERMAL_STATUS_SEVERE` (`Android 10+`) or OS low-memory trim pressure (`60s` pause on `TRIM_MEMORY_RUNNING_LOW`, `TRIM_MEMORY_RUNNING_CRITICAL`, or `>= TRIM_MEMORY_BACKGROUND`, ignoring `TRIM_MEMORY_UI_HIDDEN` alone), caps at `1` on low battery (`<20%`) or Battery Saver, `3` on metered networks, `8` on unplugged Wi-Fi (with a `2s` battery cooldown pause between consecutive look-ahead analyses), and leaves look-ahead unbounded only when charging on an unmetered network.
- **Serialization, preemption & rendering isolation (`MusicService`):** Look-ahead and immediate track analyses serialize behind `beatAnalysisMutex` on single-thread `analysisDispatcher` (`mix-analysis`), while deadline-bound blend rendering runs on a dedicated single-thread `renderDispatcher` (`mix-render`) so renders do not queue behind blocking look-ahead network fetches. Look-ahead yields to immediate pairs, active renders (`analysisQueue.suspended`), or low-memory pressure without consuming retry attempts (`MAX_TRIES = 2`), and re-evaluating `wakeUp` drains stale tokens without skipping unplugged battery cooling.
- **Lazy ONNX lifecycle & memory shrinkage:** `BeatThisTracker`, `SileroVocalDetector`, and `StemSeparator` load lazily when Mix runs (`ensureBeatModelsLoaded()`) and close safely off the main thread (`mix-model-close`) guarded by `ReentrantReadWriteLock` (`closed` check) when Mix turns off, pending starts expire, or idle memory trim arrives after `beatAnalysisMutex` unlocks. `BeatThisTracker` and `StemSeparator` configure `OrtSession.RunOptions` `"memory.enable_memory_arena_shrinkage" = "cpu:0"` to keep full inference speed while freeing BFCArena slabs immediately after each run, while the small `SileroVocalDetector` disables the CPU arena (`setCPUArenaAllocator(false)`). `App.onTrimMemory` trims Coil via a `WeakReference<ImageLoader>` so trims never initialize a new loader after `SingletonImageLoader.reset()`.

## Shadowing Practice (Learn English Through Songs)

- **Portable core (`:lyrics`, `echo.music.iad1tya.lyrics.shadowing`):** Pure-Kotlin `ShadowingModels.kt` (including `SentenceLengthPreset`: `SHORT`/`MEDIUM`/`FULL`, `ShadowingTtsEngine.GEMINI_TTS`, `skipVocalizations`/`skipRepeatedLines`/`enableExplanations`), `EnglishLyricsDetector.kt` (offline English-only guard rejecting Devanagari/non-Latin scripts, Hinglish, and romanized non-English tracks), `SpokenTextNormalizer.kt`, `SentenceGrouper.kt` (`groupWithStats`, vocalization/filler filtering, duplicate chorus deduplication, sentence-length capping), `ShadowingLyricsMapper.kt` (bridges `LyricsEntry` from any of the 9 providers with `fromRawOrEntries`, retrying background lines and falling back to a tolerant LRC parser supporting `[m:ss]`, comma decimals, escaped `\n`, and multi-timestamps), `PlaybackPorts.kt`, and `ShadowingController.kt` (4-step state machine: `LISTEN` -> `UNDERSTAND` [clear English + optional spoken meaning gated by `enableExplanations`] -> optional `SPEAK` [OFF by default] -> `REPLAY_SLOW` + `REPLAY_NORMAL` [double replay ON by default], incremental `attachExplanations` batch merging, respecting Echo Music's `lyricsOffset` sign convention where audio position = `entry.time - lyricsOffset`).
- **Neural TTS & Feature 2 explanations (`:app`, `echo.music.iad1tya.shadowing`):** `AndroidTtsSpeaker.kt` (sorts English voices by quality first, uses `USAGE_MEDIA` + `CONTENT_TYPE_SPEECH`, requires `android.intent.action.TTS_SERVICE` `<queries>` in `AndroidManifest.xml`), `NeuralTtsSpeaker.kt` (Ktor client supporting `GEMINI_TTS` via `gemini-2.5-flash-preview-tts` PCM-to-WAV caching, OpenAI-compatible `/v1/audio/speech`, and ElevenLabs with SHA-256 disk caching in `cacheDir/shadowing_tts/`, plain-English error messages, and automatic fallback to HQ `AndroidTtsSpeaker`), `ShadowingExplanationService.kt` (Ktor client calling Echo Music's configured AI Settings / free Kilo gateway via chunked `explainSongInBatches` [`BATCH_SIZE = 6`], balanced-brace partial JSON recovery against truncated outputs, 4s timeout on `Wikipedia.fetchSongStory`, incremental cache under `filesDir/shadowing_explanations/`, and friendly user errors with no raw `JSONException` leaks), and `EchoMusicClipPlayer.kt` (wraps `PlayerConnection.player`, captures/restores `PlaybackParameters`, guards against Cast/Listen Together restrictions and track switches).
- **UI, entry points & Settings:** Dedicated player bar button in `Queue.kt` (right next to Lyrics across Nothing, Apple-style, Liquid Glass, Modern, and Legacy players) plus **Shadowing Practice** (*Learn English through songs*) in `LyricsMenu.kt`, both opening `ShadowingSheet` (`ui/menu/ShadowingSheet.kt`) with resilient synced-lyrics lookup (direct Room `firstOrNull()` + 250ms retry + `helper.getAllLyrics` fallback), mid-song reset prevention (keyed only on track ID / lyrics hash / retry token, never `trackDurationMs`), English-only gate, and progressive batch updates. Full settings screen at `settings/shadowing` (`ShadowingSettingsScreen.kt`), pinned at the top of `SettingsScreen.kt` (above Account), registered in `NavigationBuilder.kt` and `SearchableSettings.kt`, backed by `PreferenceKeys.kt`. UI stays bound to main app `MaterialTheme` / Nothing OS (`MaterialTheme.isNothingTheme` / `NothingRed` / `NothingTextStyles.monoBadge`) tokens so upstream theme updates propagate without touching core logic. Closing the sheet stops TTS and restores normal playback speed.

