---
tags:
  - echo-music
  - project-memory
---

# Echo Music Project Memory

This vault is the project’s memory for the Echo Music Android checkout and its Desktop companion work. Use this note for confirmed decisions, verification results, and the current state of related work. Link new entries to the relevant source, test result, or pull request.

## Code map

- [[Gradle module app|Android app]] · [[MusicService|Media3 playback service]] · [[PlayerConnection|Player state and controls]]
- [Queue item through Media3 to native USB audio](<Queue to native USB audio.md>)
- [[_COMMUNITY_Echo Connect|Echo Connect graph]] · [[Echo Connect pairing to polling|Pairing and polling trace]] · [[Authorization|Authorization snapshot]]
- [[SyncUtils.kt|Library and liked-song sync]]

## Decisions

- **Echo Connect identity.** The secure-client changes keep YouTube Music sign-in on each device. Playback and sync use mutual TLS with certificates pinned from reciprocal pairing cards. Updating both clients together enables re-pairing and cross-device use. [Android design and verification](https://github.com/EchoMusicApp/Echo-Music/pull/976) · [Desktop companion](https://github.com/EchoMusicApp/Desktop/pull/31)
- **Playback handoff.** Starting playback on the receiving device depends on the source being paused. Pulling playback here waits for the source’s pause reply and uses its queue and position. If a push loses its reply after possible delivery, the source stays paused. Unpairing invalidates the pairing and closes its active connections. [Android changes](https://github.com/EchoMusicApp/Echo-Music/pull/976) · [Desktop changes](https://github.com/EchoMusicApp/Desktop/pull/31)
- **Library sync.** Coordinated client updates support larger library transfers. The Desktop PR documents a 32 MiB library limit. Android’s liked-song reconciliation requires a complete remote snapshot before removing locally liked songs based on it. [Desktop library sync](https://github.com/EchoMusicApp/Desktop/pull/31) · [Android liked-song sync](https://github.com/EchoMusicApp/Echo-Music/pull/976)
- **Desktop Home.** Continue here shows the paired Android device’s current track and reuses the authenticated, pause-confirmed handoff to resume on Desktop. It depends on the secure transport changes in Desktop PR #31. [Continue here](https://github.com/EchoMusicApp/Desktop/pull/42)

## Review status on 2026-12-03

| Change | Status | Commit |
|---|---|---|
| [Android #976](https://github.com/EchoMusicApp/Echo-Music/pull/976) | Open | `1501aa3` |
| [Desktop #31](https://github.com/EchoMusicApp/Desktop/pull/31) | Open | `4603025` |
| [Desktop #42](https://github.com/EchoMusicApp/Desktop/pull/42) | Open draft | `7dee7a0` |

## Recorded verification

- Universal GMS debug build and the 12-module Android unit test gate passed during secure Echo Connect development. [Android verification](https://github.com/EchoMusicApp/Echo-Music/pull/976)
- Bidirectional playback handoff and interrupted transfers were tested between an API 37 emulator and Windows Desktop over ADB, with emulator Wi-Fi disabled. The receiver kept playing in the recorded interrupted transfers. [Cross-device test results](https://github.com/EchoMusicApp/Desktop/pull/31)
- The Desktop Home tests exercised a simulated phone over mutual TLS. The Windows build and Go vet passed with the compatibility module. The full suite reproduced nine baseline Windows UI failures. [Continue here verification](https://github.com/EchoMusicApp/Desktop/pull/42)

## Maintaining this memory

Record discoveries that will matter in a future session. Include the revision or date when results may change, and refresh live status before relying on an older snapshot. Keep durable entries here or in linked authored notes so Graphify can refresh its generated notes independently.
