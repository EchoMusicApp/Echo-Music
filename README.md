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

## Contributors

<!-- readme: contributors -start -->
<table>
<tr><td align="center"><a href="https://github.com/iad1tya"><img src="https://avatars.githubusercontent.com/u/147871321?v=4" alt="iad1tya" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/gerry02"><img src="https://avatars.githubusercontent.com/u/33490327?v=4" alt="gerry02" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/mdakashhossain1"><img src="https://avatars.githubusercontent.com/u/85729564?v=4" alt="mdakashhossain1" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/Roshan-aa11"><img src="https://avatars.githubusercontent.com/u/192568043?v=4" alt="Roshan-aa11" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/InlitX"><img src="https://avatars.githubusercontent.com/u/193412982?v=4" alt="InlitX" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/Mickael81"><img src="https://avatars.githubusercontent.com/u/184148670?v=4" alt="Mickael81" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/claude"><img src="https://avatars.githubusercontent.com/u/81847?v=4" alt="claude" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/PurveshShinde"><img src="https://avatars.githubusercontent.com/u/134372658?v=4" alt="PurveshShinde" width="60" height="60" /></a></td></tr>
<tr><td align="center"><a href="https://github.com/paarthjawalkar"><img src="https://avatars.githubusercontent.com/u/334091017?v=4" alt="paarthjawalkar" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/pranav6004"><img src="https://avatars.githubusercontent.com/u/156088278?v=4" alt="pranav6004" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/kqtff"><img src="https://avatars.githubusercontent.com/u/261845251?v=4" alt="kqtff" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/ErrorxCode"><img src="https://avatars.githubusercontent.com/u/65817230?v=4" alt="ErrorxCode" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/VardhmanSurana"><img src="https://avatars.githubusercontent.com/u/100058534?v=4" alt="VardhmanSurana" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/Rajendra0309"><img src="https://avatars.githubusercontent.com/u/103703747?v=4" alt="Rajendra0309" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/soumya-99"><img src="https://avatars.githubusercontent.com/u/59480692?v=4" alt="soumya-99" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/bivekk51"><img src="https://avatars.githubusercontent.com/u/115235822?v=4" alt="bivekk51" width="60" height="60" /></a></td></tr>
<tr><td align="center"><a href="https://github.com/kaunkrishna"><img src="https://avatars.githubusercontent.com/u/270065466?v=4" alt="kaunkrishna" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/pranjal292"><img src="https://avatars.githubusercontent.com/u/239798142?v=4" alt="pranjal292" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/fahmid1603"><img src="https://avatars.githubusercontent.com/u/42404846?v=4" alt="fahmid1603" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/TanvirSdq"><img src="https://avatars.githubusercontent.com/u/112406045?v=4" alt="TanvirSdq" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/Sabari-Vasan-SM"><img src="https://avatars.githubusercontent.com/u/144119741?v=4" alt="Sabari-Vasan-SM" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/Berserkr2k"><img src="https://avatars.githubusercontent.com/u/127702589?v=4" alt="Berserkr2k" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/atomCall"><img src="https://avatars.githubusercontent.com/u/342268731?v=4" alt="atomCall" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/himangshurajg-bit"><img src="https://avatars.githubusercontent.com/u/251873442?v=4" alt="himangshurajg-bit" width="60" height="60" /></a></td></tr>
<tr><td align="center"><a href="https://github.com/Thibaultjaigu"><img src="https://avatars.githubusercontent.com/u/84420566?v=4" alt="Thibaultjaigu" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/Lookoff-AIMLAPI"><img src="https://avatars.githubusercontent.com/u/227839683?v=4" alt="Lookoff-AIMLAPI" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/sriharinishri"><img src="https://avatars.githubusercontent.com/u/113239165?v=4" alt="sriharinishri" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/sivaprasanth2221"><img src="https://avatars.githubusercontent.com/u/144767115?v=4" alt="sivaprasanth2221" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/pranavxdevops"><img src="https://avatars.githubusercontent.com/u/110167539?v=4" alt="pranavxdevops" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/mvanhorn"><img src="https://avatars.githubusercontent.com/u/455140?v=4" alt="mvanhorn" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/marimuthusanthosh"><img src="https://avatars.githubusercontent.com/u/108514105?v=4" alt="marimuthusanthosh" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/guilhermenovais"><img src="https://avatars.githubusercontent.com/u/61892041?v=4" alt="guilhermenovais" width="60" height="60" /></a></td></tr>
<tr><td align="center"><a href="https://github.com/Felixkw12"><img src="https://avatars.githubusercontent.com/u/151852644?v=4" alt="Felixkw12" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/DennyHo0917"><img src="https://avatars.githubusercontent.com/u/149746199?v=4" alt="DennyHo0917" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/onlyarnav"><img src="https://avatars.githubusercontent.com/u/180920771?v=4" alt="onlyarnav" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/andrewvalletta"><img src="https://avatars.githubusercontent.com/u/137303110?v=4" alt="andrewvalletta" width="60" height="60" /></a></td></tr>
</table>
<!-- readme: contributors -end -->

## Credits and license

- Spinn by [ΣTΣЯПITY](https://github.com/iamhk10)
- Based on [Echo Music](https://github.com/EchoMusicApp/Echo-Music) by iad1tya and contributors
- Licensed under the [GNU GPL v3.0](LICENSE)

Spinn is not affiliated with YouTube or Google. Use it only for content you are allowed to play.
