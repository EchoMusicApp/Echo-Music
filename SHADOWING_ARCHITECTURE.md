# Shadowing Practice Architecture & Reference Guide

Reference guide for contributors and coding agents working on **Shadowing Practice ("Learn English through songs")** inside Echo Music.

---

## 1. High-Level Overview

Shadowing Practice turns time-synced English (or mixed-language) songs into an interactive, hands-free listening-practice session:

1. **Listen** — plays the original sung sentence clip from Echo Music's ExoPlayer with configurable smooth fade-in / fade-out volume ramps.
2. **Understand** — pauses the song and speaks:
   - The faithful lyric in natural English (expanding contractions like `wanna` → `want to`, `burnin'` → `burning`).
   - Optionally, the plain-English meaning of what the singer intends (`ShadowingSpeakExplanationKey`).
   - Optionally, up to 3 idiom / phrase explanations hands-free (`ShadowingSpeakReferencesKey`).
3. **Speak** *(disabled by default)* — countdown pause (`ShadowingPauseMsKey`) so the learner can repeat aloud.
4. **Replay** — optionally plays the sentence again slowly (`0.85x` default) and/or at normal speed (`1.0x` default).

Non-English lines, chants, vocalizations, and repeated lines are **never deleted** — they are tagged with `SentencePracticeMode.PLAY_ONLY_*` so they play through once without TTS/explanation, preserving the song's natural flow.

---

## 2. Module & File Map

### Portable core (`:lyrics`, package `echo.music.iad1tya.lyrics.shadowing`)
Pure Kotlin — no Android UI or ExoPlayer dependencies. Unit-tested via `:lyrics:testDebugUnitTest`.

| File | Responsibility |
| --- | --- |
| `ShadowingModels.kt` | Data models & enums: `ShadowingLine`, `ShadowingWord`, `ShadowingSentence`, `SentenceExplanation` (incl. `isEnglish`), `PhraseExplanation`, `ExplanationLevel`, `SentenceLengthPreset`, `ShadowingTtsEngine`, `SentencePracticeMode`, `ShadowingPhase`, `ShadowingConfig`, `ShadowingState`. |
| `EnglishLyricsDetector.kt` | Determines whether a whole song is English/mixed or non-English (e.g., Hindi/Hinglish/romanized non-English). Flags individual non-English lines & chants (e.g., *Waka Waka* chants and unaccented Spanish lines) while keeping mixed English songs active. |
| `SpokenTextNormalizer.kt` | Expands sung contractions/slang (`gonna`, `wanna`, `-in'`, etc.) into natural spoken English and records `SpokenReplacement` pairs. |
| `SentenceGrouper.kt` | Groups synced lines using `SentenceLengthPreset` (`SHORT` / `MEDIUM` / `FULL`), respects gap/word/duration limits, and marks repeated lines, vocalizations, and non-English lines as `PLAY_ONLY_*` instead of removing them. |
| `ShadowingLyricsMapper.kt` | Maps LRC / Echo Music lyrics text into `ShadowingLine` objects with timing offset compensation. |
| `PlaybackPorts.kt` | Interfaces (`AudioClipPlayer`, `SpeechSynthesizer`) decoupling the state machine from Media3 and TTS engines. |
| `ShadowingController.kt` | Single-session coroutine state machine driving `LISTEN → UNDERSTAND → SPEAK → REPLAY_SLOW → REPLAY_NORMAL`. Handles faithful dictation checks (`chooseFaithfulDictation` comparing against both `sungText` and `spokenText`), hands-free spoken meanings/idioms, honoring AI `isEnglish == false`, `jumpToPhase()`, `nextAndPlay()`, `previousAndPlay()`, and `onTrackCompleted`. |
| `lyrics/src/test/.../ShadowingCoreTest.kt` | Core unit tests (11 tests covering flow steps, grouping, filler/repeat flow preservation, mixed Spanish+English, faithful dictation, AI `isEnglish`, and spoken idiom meanings). |

### Android runtime & engines (`:app`, package `echo.music.iad1tya.shadowing`)

| File | Responsibility |
| --- | --- |
| `ShadowingSessionManager.kt` | **Process-level singleton** owning the single active `ShadowingController`, `EchoMusicClipPlayer`, `NeuralTtsSpeaker`, `LocalOnnxTtsSpeaker`, `LocalVoiceManager`, and `AndroidTtsSpeaker`. Enforces single-controller teardown on `PlayerConnection` rebind, **yields immediately to normal playback**, runs session-only Deep Fetch, handles auto-advance to next song, silently prefetches upcoming queued songs, and consolidates UI notices (`clearError()`). |
| `EchoMusicClipPlayer.kt` | Adapts `PlayerConnection.player` to `AudioClipPlayer`. Applies `LEAD_IN_PAD_MS = 70L`, `TAIL_PAD_MS = 120L`, and configurable `fadeInMs` (`0–600 ms`) / `fadeOutMs` (`0–800 ms`) volume ramps. Exposes `isDrivingPlayer`, `lastDriveEndElapsedMs`, and `markYieldingToNormalPlayback()`. Always restores `PlaybackParameters` (default `1.0x`) and `player.volume` (default `1.0f`). |
| `NeuralTtsSpeaker.kt` | Router over local offline ONNX voices (`PIPER_LOCAL`, `KOKORO_LOCAL`), `GEMINI_TTS`, `OPENAI_COMPATIBLE`, `ELEVENLABS`, and built-in `AndroidTtsSpeaker` fallback. Publishes `activeVoiceLabel` and `lastFallbackReason` (with `clearFallbackReason()`). |
| `AndroidTtsSpeaker.kt` | Built-in Android `TextToSpeech` engine wrapper selecting the best available English voice and supporting rate + stop/cleanup. |
| `ShadowingExplanationService.kt` | Fast-lane & opt-in Deep Fetch explanation service with per-song disk caching (separate `fast` and `deep` cache files). Uses Echo Music's AI Settings or free Kilo gateway (`kilo-auto/free`), parallel Wikipedia lookups, YouTube InnerTube description (`com.music.innertube.YouTube`), and optional official `api.genius.com` API. Uses balanced-brace JSON recovery so truncated AI responses never crash or show raw parser errors. |
| `ShadowingStatusOverlay.kt` | Compact **inline** status banner showing Deep Fetch progress (with Cancel) or background queue preloading (`Preloading X/Y: …`). **Must stay mounted ONLY inside `ShadowingSheet.kt`** — never in `MainActivity.kt` root where it covers Player controls. |

### Offline neural TTS (`:app`, package `echo.music.iad1tya.shadowing.localtts`)
Reuses Echo Music's existing `com.microsoft.onnxruntime:onnxruntime-android` dependency (zero APK size bloat for models).

| File | Responsibility |
| --- | --- |
| `LocalVoiceCatalog.kt` | Catalog of verified downloadable voices: Piper Medium (~63 MB each, 22.05 kHz: `en_US-lessac-medium`, `en_US-ryan-medium`, `en_GB-alba-medium`), Kokoro-82M quantized (~93 MB shared model + ~0.5 MB voice packs, 24 kHz: `af_heart`, `af_bella`, `am_adam`, `bf_emma`), plus CMUdict (`cmudict.dict`). |
| `LocalVoiceManager.kt` | Downloads, tracks progress, verifies, stores under app files, and deletes voice packs & CMUdict. |
| `EnglishG2pPhonemizer.kt` | Lightweight offline English grapheme-to-phoneme converter backed by CMUdict + fallback rules for Piper/Kokoro inputs. |
| `LocalOnnxTtsSpeaker.kt` | Runs ONNX Runtime inference (`OrtSession.RunOptions` with `memory.enable_memory_arena_shrinkage = cpu:0` per repo convention) and streams synthesized PCM via `AudioTrack`. |

### UI, Preferences & Host App Hooks

| File | Responsibility |
| --- | --- |
| `app/.../ui/menu/ShadowingSheet.kt` | Main Shadowing bottom sheet: dismissible notice banner (`32.dp` `IconButton` calling `clearError()`), inline `ShadowingStatusOverlay()`, dot legend tip (`Dot = Meaning ready`), clickable phase pills/cards/queue rows, single centered Play/Pause progress ring, and session-only **Deep Fetch • Cancel** pill. |
| `app/.../ui/screens/settings/ShadowingSettingsScreen.kt` | Dedicated Settings screen pinned above Account: playback speeds (`SmoothSpeedSlider`), fade-in / fade-out duration (`SmoothMsSlider`, commits on `onValueChangeFinished`), step toggles, sentence length preset, voice engine & Piper/Kokoro downloader, cloud TTS keys, explanation & spoken idiom toggles, auto-next-song, queue prefetch limit (`0..5`), status overlay toggle, optional Genius API token, and cache clear. |
| `app/.../ui/player/Queue.kt` & `Player.kt` & `LyricsMenu.kt` | Dedicated Shadowing entry button on the player screen and lyrics menu opening `ShadowingSheet`. |
| `app/.../playback/ScreenOffVolumeKeyController.kt` & `MusicService.kt` | Screen-off double-tap Volume Up/Down (`550 ms` window, fires immediately on 2nd press). Allows Bluetooth earbuds during active Shadowing; still excludes car displays & external mute keys. |
| `app/.../MainActivity.kt` | Routes double-tap Volume Up/Down in `dispatchKeyEvent` while unlocked/on lockscreen when `ShadowingSessionManager.isVolumeSkipActive()` is true. **Does not host `ShadowingStatusOverlay`.** |
| `core/.../constants/PreferenceKeys.kt` | All `Shadowing*` DataStore preference keys (section starting around line 565). |
| `app/src/main/res/values/shadowing_strings.xml` | Localized UI strings for Shadowing Practice. |

---

## 3. Critical Invariants & Gotchas

Future agents modifying Shadowing **must preserve** these invariants:

1. **Single active `ShadowingController`:**
   `MainActivity.onStop()` unbinds the media service, so minimizing/reopening the app can pass a new `PlayerConnection` instance to `ShadowingSessionManager.attach(...)`. Always tear down (`stateWatcherJob?.cancel()`, `controller?.stop()`, `clipPlayer?.restorePlaybackSpeed()`, `neuralSpeaker?.stop()`) before creating a new controller, and keep paused sessions paused on rebind. Otherwise orphaned loops fight over ExoPlayer/TTS and produce duplicate dictations.

2. **Normal-playback takeover (`normalPlaybackYieldListener` + `skipPauseForTakeover`):**
   - `ShadowingSessionManager` registers a `Player.Listener` on `playerConnection.player`.
   - When `sessionActive == true` and the user presses normal Play (`onPlayWhenReadyChanged(true, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)`) while `!clipPlayer.isDrivingPlayer` and `>= 350 ms` since `lastDriveEndElapsedMs`, OR manually switches to another song (`onMediaItemTransition` when `!pendingAutoPlayNextSong`), it calls `stopSession(keepPlayerRunning = true)`.
   - `stopSession(keepPlayerRunning = true)` calls `clipPlayer?.markYieldingToNormalPlayback()` **before** cancelling `controller?.stop()`. `EchoMusicClipPlayer` checks `!skipPauseForTakeover && !suppressPauseProvider()` in both `pause()` and `playClip`'s `finally` block (because coroutine cancellation runs `finally` asynchronously after `stopSession` returns). `skipPauseForTakeover` resets to `false` when a new `playClip` begins.
   - `restorePlaybackSpeed()` always restores to `PlaybackParameters(1.0f, 1.0f)` and `volume = 1.0f` if no previous values were captured, preventing stuck slow speed or muted volume.

3. **Overlay placement:**
   `ShadowingStatusOverlay` **must only live inside `ShadowingSheet.kt`**. Mounting it in `MainActivity.kt` covers Echo Music's bottom Player action buttons (including the Shadowing button itself).

4. **Dismissing notices (`clearError()`):**
   `ShadowingSheet` renders `shadowState.errorMessage ?: explanationError ?: deepFetchNote ?: fallbackReason`. `ShadowingSessionManager.clearError()` must clear **all four** sources (including `neuralSpeaker?.clearFallbackReason()`) so the `X` button always dismisses the banner.

5. **`lyricsOffset` sign convention:**
   Echo Music stores `lyricsOffset` such that the corresponding audio position is `entry.time - lyricsOffset`. Keep this consistent in `ShadowingLyricsMapper`.

6. **Deep Fetch is session-only & uses official APIs only:**
   - Triggered per song from the sheet pill; pauses playback, waits until the whole song is fetched with live `X/Y` progress + Cancel button, then auto-plays when finished.
   - `ShadowingDeepFetchEnabledKey` remains in `PreferenceKeys.kt` only for backwards compatibility; Deep Fetch must **not** stay permanently enabled across sessions.
   - Never scrape `genius.com` HTML (Cloudflare/bot-gated). Use only the official `https://api.genius.com/search` and `/referents?song_id=...&text_format=plain` endpoints with the user's optional free Client Access Token.

7. **Explanation batching & JSON resilience:**
   - `explainSongFast` runs a 2-line lead batch (`FAST_LEAD_SIZE = 2`) plus parallel Wikipedia lookup, then 5-line background batches (`BACKGROUND_BATCH_SIZE = 5`).
   - `deepFetchSong` gathers Wikipedia (song + artist), YouTube InnerTube description, and optional Genius annotations, then runs 6-line batches (`DEEP_BATCH_SIZE = 6`) into the separate `deep` cache file so failures never break normal shadowing.
   - Prompts ask for `"isEnglish": false` on non-English lines/chants; `ShadowingController` obeys this flag and plays those lines once without TTS.

8. **Zero-lag sliders & theme sync:**
   - Commit DataStore writes only in `onValueChangeFinished` (see `SmoothSpeedSlider` and `SmoothMsSlider` in `ShadowingSettingsScreen.kt`).
   - Bind colors/typography to Echo Music's `MaterialTheme` and `MaterialTheme.nothing` / `isNothingTheme` tokens so upstream UI/theme changes propagate automatically.

9. **Privacy & build conventions:**
   - Keep contributor credits anonymous (`Shadowing Practice contributor`). Never commit API keys or personal identifiers.
   - Only push to the fork (`origin`, branch `feat/shadowing-mode`) — never `upstream`.
   - Build `arm64` debug APKs (`:app:assembleArm64GmsDebug`) during development unless universal is requested.

---

## 4. Preference Keys & Defaults (`PreferenceKeys.kt`)

| Key | Type | Default | Purpose |
| --- | --- | --- | --- |
| `ShadowingOriginalSpeedKey` | Float | `1.0f` | Listen step playback speed |
| `ShadowingEnableSlowReplayKey` | Boolean | `true` | Enable slow first replay |
| `ShadowingReplaySpeedKey` | Float | `0.85f` | Slow replay playback speed |
| `ShadowingEnableNormalReplayKey` | Boolean | `true` | Enable normal-speed replay |
| `ShadowingNormalReplaySpeedKey` | Float | `1.0f` | Normal replay playback speed |
| `ShadowingEnableSpeakStepKey` | Boolean | `false` | Optional repeat-aloud Speak step |
| `ShadowingPauseMsKey` | Long | `3_000L` | Speak countdown duration |
| `ShadowingTtsRateKey` | Float | `0.92f` | Speech rate for TTS |
| `ShadowingFadeInMsKey` | Long | `140L` | Smooth clip fade-in (`0–600 ms`) |
| `ShadowingFadeOutMsKey` | Long | `220L` | Smooth clip fade-out (`0–800 ms`) |
| `ShadowingGroupSentencesKey` | Boolean | `true` | Group consecutive synced lines |
| `ShadowingSentenceLengthKey` | String | `MEDIUM` | `SHORT` / `MEDIUM` / `FULL` preset |
| `ShadowingSkipVocalizationsKey` | Boolean | `true` | Play-only vocalizations (no TTS) |
| `ShadowingSkipRepeatedLinesKey` | Boolean | `true` | Play-only repeated lines (no TTS) |
| `ShadowingExpandContractionsKey` | Boolean | `true` | Expand contractions for dictation |
| `ShadowingAutoAdvanceKey` | Boolean | `true` | Advance to next sentence automatically |
| `ShadowingAutoNextSongKey` | Boolean | `true` | Advance to next song in queue |
| `ShadowingPrefetchNextCountKey` | Int | `2` | Background preload count (`0..5`) |
| `ShadowingShowStatusOverlayKey` | Boolean | `true` | Show inline status banner in sheet |
| `ShadowingScreenOffVolumeSkipKey` | Boolean | `true` | Double-tap volume keys skip lines |
| `ShadowingVoiceNameKey` | String | `""` | Preferred Android system voice |
| `ShadowingTtsEngineKey` | String | `SYSTEM_TTS` | Active `ShadowingTtsEngine` |
| `ShadowingLocalVoiceIdKey` | String | `en_US-lessac-medium` | Selected Piper / Kokoro voice ID |
| `ShadowingTtsBaseUrlKey` | String | `https://api.openai.com/v1/audio/speech` | OpenAI-compatible TTS endpoint |
| `ShadowingTtsApiKey` | String | `""` | OpenAI-compatible TTS key |
| `ShadowingTtsModelKey` | String | `gpt-4o-mini-tts` | OpenAI-compatible TTS model |
| `ShadowingTtsVoiceKey` | String | `coral` | OpenAI-compatible TTS voice |
| `ShadowingGeminiApiKey` | String | `""` | Gemini free-tier TTS key |
| `ShadowingGeminiModelKey` | String | `gemini-2.5-flash-preview-tts` | Gemini TTS model |
| `ShadowingGeminiVoiceKey` | String | `Kore` | Gemini TTS voice |
| `ShadowingElevenLabsApiKey` | String | `""` | ElevenLabs API key |
| `ShadowingElevenLabsVoiceIdKey` | String | `EXAVITQu4vr4xnSDxMaL` | ElevenLabs voice ID |
| `ShadowingEnableExplanationsKey` | Boolean | `true` | Enable Feature 2 explanations |
| `ShadowingSpeakExplanationKey` | Boolean | `true` | Read meaning aloud in Understand |
| `ShadowingSpeakReferencesKey` | Boolean | `true` | Read up to 3 idiom meanings aloud |
| `ShadowingAutoExplainKey` | Boolean | `true` | Start fast-lane explanation automatically |
| `ShadowingExplanationLevelKey` | String | `SIMPLE` | `SIMPLE` / `CLEAR` / `NUANCED` |
| `ShadowingShowReferencesKey` | Boolean | `true` | Show phrase/idiom cards |
| `ShadowingShowListeningTipsKey` | Boolean | `true` | Show connected-speech listening tips |
| `ShadowingUseAiSettingsKey` | Boolean | `true` | Reuse Echo Music AI Settings |
| `ShadowingGeniusTokenKey` | String | `""` | Optional free Genius Client Access Token |
| `ShadowingDeepFetchEnabledKey` | Boolean | *(legacy)* | Retained for compatibility; Deep Fetch is session-only |
