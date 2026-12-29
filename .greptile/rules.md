# Echo Music — Greptile Review Rules

## Project context
Echo Music is a Kotlin/Android YouTube Music client (GPL-3.0), Jetpack Compose + Media3/ExoPlayer, maintained by Aditya Yadav (iad1tya). Sister repo: EchoMusicApp/Desktop (Go). Playback reliability is the #1 priority — the severe bug cluster is songs not loading / stuck at 0:00. Lyrics-search crash (#1128, CleanedMetadata) is a release blocker.

Many features already ship even if README/docs don't mention them: Android Auto, Cast, Last.fm/ListenBrainz scrobbling, SponsorBlock, EQ/AutoEq/Audio Lab, backup/restore + Spotify import, Discord Rich Presence, widgets, sleep timer, skip silence, normalization, gapless, stats/Wrapped, Listen Together, 7 lyrics providers + romanization, local media, blocked artists. Never claim a feature is missing without checking the code.

## Hard rules — flag as high severity
1. **Brand identity untouchable**: no changes to name, logo/icon, colours, visual language, tone, README presentation without maintainer approval. Flag any rebrand/redesign/rename.
2. **Distribution/monetisation untouchable**: manual website updates with ads are the maintainer's only earning route. Flag any change/recommendation against OTA/ad distribution. Never suggest Play Store/F-Droid migration as a fix.
3. **No secrets**: flag committed API keys, tokens, cookies, credentials, signing keys.
4. **Licence**: GPL-3.0. Flag code copied from AGPL (e.g. Spotube) or non-GPL-compatible sources; prefer clean-room implementations. Flag missing licence headers where repo convention requires them.
5. **No legal/IP statements** in code, comments or docs.

## High-risk areas — extra scrutiny, maintainer decision required
- Playback engine / stream resolution / ExoPlayer / Media3 session
- Auth / YouTube account sign-in / cookies
- Downloads / offline / DRM-adjacent code
- Architecture changes, large refactors, new dependencies with broad scope
Flag these clearly; do not approve them as low-risk.

## Review standards
- Prefer small, scoped diffs. Flag unrelated changes bundled into a PR.
- New logic needs tests where the repo has tests for that area; bug fixes should include a regression test when feasible.
- CI must be green (Build Signed APK). Flag PRs with failing/missing CI, merge conflicts, or dirty branches.
- Kotlin/Compose: flag main-thread IO/network, leaked coroutines/scopes, missing cancellation, state hoisting violations, recomposition-heavy patterns (e.g. progress state read at top level), hardcoded strings that should be resources (i18n), and accessibility regressions.
- Playback: flag missing error handling / silent failure paths — errors should auto-recover before showing UI errors; flag cache misuse, unbounded retries, and anything that can stall at 0:00.
- Performance: flag cold-start regressions, non-critical init on startup path, unnecessary allocations in hot playback/UI paths, polling where presence/change-driven sync exists (Echo Connect).
- Translations/docs/Dependabot patch-minor: low risk if diff is clean and CI green.
- Themes/UI features: large visual additions are maintainer decisions, not auto-mergeable.

## Comment style
Short, specific, human maintainer tone. Name exact file/line/behaviour and the fix. No boilerplate, no praise padding, no fix-date/feature promises. Quick verdict on junk/spam PRs.
