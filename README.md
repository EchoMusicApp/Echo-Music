<div align="center">
  <img src="site/icon.svg" alt="Spinn" width="120" height="120"/>

  <h1>Spinn</h1>

  <p><b>A fast, light and ad-free Android music player with synced lyrics, offline downloads and a clean Light / AMOLED look.</b></p>

  <p>
    <a href="https://github.com/iamhk10/spinn/releases/latest/download/Spinn.apk"><b>Download APK</b></a>
    &nbsp;·&nbsp;
    <a href="https://iamhk10.github.io/spinn/">Website</a>
    &nbsp;·&nbsp;
    <a href="https://github.com/iamhk10/spinn/releases/latest">All releases</a>
  </p>
</div>

---

## About

Spinn is a music app for people who just want to press play. Search any song, keep favourites in one
library, download tracks for offline listening and read synced lyrics while you listen. It is small,
quick and has no ads and no tracking.

Spinn is made by **ΣTΣЯПITY** and is a fork of [Echo Music](https://github.com/EchoMusicApp/Echo-Music)
(GPL-3.0). It installs as its own app, separate from Echo Music.

## Features

- **Home** with a daily mix, top charts, chill picks and new releases
- **Now Playing** screen with big artwork, thick slider and a clean control row
- **Library** with Liked songs, Playlists, Downloads, Artists and Recently played
- **Light and AMOLED themes**, with one blue accent
- **Profile** — your own name and profile photo
- **Shuffle that does not repeat** — songs you already played wait until everything else has played
- **Smart next song** — when a queue ends, the next songs match the song playing now
- Synced lyrics, offline downloads, background playback and sleep timer
- Study mode, Music alarm, Shake to skip, EarCare and listening stats
- Small release build, optimized for speed

## Download

Get the latest APK from the [Releases page](https://github.com/iamhk10/spinn/releases/latest) or
the [Spinn website](https://iamhk10.github.io/spinn/). Open the file on your phone and allow
"Install unknown apps" for your browser when Android asks.

Requires Android 8.0 or newer and a 64-bit phone (arm64).

## Build it yourself

You need JDK 21 and the Android SDK with NDK `28.2.13676358`.

```bash
git clone https://github.com/iamhk10/spinn.git
cd spinn
./gradlew assembleArm64FossRelease
```

The APK is written to `app/build/outputs/apk/`. See [SETUP.md](SETUP.md) for details.

The GitHub workflow in `.github/workflows/android-build.yml` builds and signs the app on every
push to `main` and publishes `Spinn.apk` as the `latest` release. It reads these repository secrets:
`KEYSTORE_BASE64`, `KEY_ALIAS`, `STORE_PASSWORD` and `KEY_PASSWORD`. Never commit a keystore file.

## Credits and license

- Spinn by [ΣTΣЯПITY](https://github.com/iamhk10)
- Based on [Echo Music](https://github.com/EchoMusicApp/Echo-Music) (GPL-3.0)
- Licensed under the [GNU GPL v3.0](LICENSE)

Spinn is not affiliated with YouTube or Google. Use it only for content you are allowed to play.
