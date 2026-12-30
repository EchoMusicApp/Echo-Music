<p align="center">
  <img src="assets/banner.png" alt="Echo Music" width="100%">
</p>

<p align="center">
  <b>A modern Android music app with ad-free streaming, synced lyrics, offline playback, and an intuitive user experience.</b>
</p>

<p align="center">
  <a href="https://echomusic.fun">Website</a> ·
  <a href="https://github.com/EchoMusicApp/Echo-Music/releases/latest">Download</a> ·
  <a href="https://github.com/EchoMusicApp/Desktop">Desktop</a> ·
  <a href="https://discord.gg/Xt5hgsJJuA">Discord</a> ·
  <a href="https://support.iad1tya.cyou">Support</a>
</p>


---

## Table of Contents

- [Overview](#overview)
- [Achievements](#achievements)
- [Screenshots](#screenshots)
- [Features](#features)
- [Echo Connect](#echo-connect-cross-device-sync--handoff)
- [320 kbps Audio Extension](#320-kbps-audio-extension)
- [Lossless Audio Extension](#lossless-audio-extension)
- [Installation & Setup](#installation--setup)
- [Translations](#translations)
- [Community](#community)
- [Support the Project](#support-the-project)
- [Contributors](#contributors)
- [Special Thanks](#special-thanks)
- [Powered by](#powered-by)
- [Legal Disclaimer & Terms of Use](#legal-disclaimer--terms-of-use)

---

## Overview


Echo Music delivers a seamless, premium listening experience by leveraging YouTube Music's vast library — without the ads. It adds powerful extras including offline downloads, real-time synchronized lyrics, and environment-aware music recognition.

> [!IMPORTANT]
> **In-app OTA updates have been permanently removed.** Please update manually via the website. Echo Music is completely free and ad-free; the few ads shown during a manual download help support the ongoing development of this project. Please do not open issues requesting to bring this back. Thank you for your support!

---

## Achievements

<a href="https://trendshift.io/repositories/160234?utm_source=repository-badge&amp;utm_medium=badge&amp;utm_campaign=badge-repository-160234" target="_blank" rel="noopener noreferrer"><img src="https://trendshift.io/api/badge/repositories/160234" alt="EchoMusicApp%2FEcho-Music | Trendshift" width="250" height="55"/></a> <a href="https://trendshift.io/repositories/160234?utm_source=trendshift-badge&amp;utm_medium=badge&amp;utm_campaign=badge-trendshift-160234" target="_blank" rel="noopener noreferrer"><img src="https://trendshift.io/api/badge/trendshift/repositories/160234/daily?language=Kotlin" alt="EchoMusicApp%2FEcho-Music | Trendshift" width="250" height="55"/></a> <a href="https://trendshift.io/repositories/160234?utm_source=trendshift-badge&amp;utm_medium=badge&amp;utm_campaign=badge-trendshift-160234" target="_blank" rel="noopener noreferrer"><img src="https://trendshift.io/api/badge/trendshift/repositories/160234/monthly?language=Kotlin" alt="EchoMusicApp%2FEcho-Music | Trendshift" width="250" height="55"/></a>

---

## Screenshots


<div align="left">
  <table style="margin: 0 auto; border-collapse: collapse;">
    <tr>
      <td align="center" style="padding: 15px; border: none;">
        <b>Home Screen</b><br><br>
        <img src="Screenshots/Home.png" alt="Home Screen" width="220" style="border-radius: 12px; box-shadow: 0 8px 16px rgba(0,0,0,0.2);"/>
      </td>
      <td align="center" style="padding: 15px; border: none;">
        <b>Material Player</b><br><br>
        <img src="Screenshots/Material%20you%20music%20page.png" alt="Material Player" width="220" style="border-radius: 12px; box-shadow: 0 8px 16px rgba(0,0,0,0.2);"/>
      </td>
      <td align="center" style="padding: 15px; border: none;">
        <b>Apple Style Player</b><br><br>
        <img src="Screenshots/Apple%20inspired%20music%20page.png" alt="Apple Style Player" width="220" style="border-radius: 12px; box-shadow: 0 8px 16px rgba(0,0,0,0.2);"/>
      </td>
    </tr>
    <tr>
      <td align="center" style="padding: 15px; border: none;">
        <b>Synchronized Lyrics</b><br><br>
        <img src="Screenshots/lyrics.png" alt="Synchronized Lyrics" width="220" style="border-radius: 12px; box-shadow: 0 8px 16px rgba(0,0,0,0.2);"/>
      </td>
      <td align="center" style="padding: 15px; border: none;">
        <b>Search & Explore</b><br><br>
        <img src="Screenshots/search%20page.png" alt="Search & Explore" width="220" style="border-radius: 12px; box-shadow: 0 8px 16px rgba(0,0,0,0.2);"/>
      </td>
      <td align="center" style="padding: 15px; border: none;">
        <b>Music Library</b><br><br>
        <img src="Screenshots/library.png" alt="Music Library" width="220" style="border-radius: 12px; box-shadow: 0 8px 16px rgba(0,0,0,0.2);"/>
      </td>
    </tr>
  </table>
</div>

---

## Features


### What's New

> **Shadowing Practice — Learn English Through Songs (New!)** — Turn any English song with synced lyrics into an interactive listening and comprehension tutor right from the player bar. Loop clean, beginner-friendly sentences through **Listen → Understand (natural neural voice + meaning, idioms & cultural references) → optional Speak → Double Replay (slow + original speed)**.

> **Music DNA (New!)** — Instantly uncover the backstory of any track. Echo Music queries Genius for deep track annotations, and intelligently falls back to Wikipedia API extracts for regional or obscure tracks where crowd-sourced meanings are missing.

<details>
<summary><b>Shadowing Practice — Learn English Through Songs</b></summary>
<br>

**Why it's useful:** Non-native English learners often miss words when singers blend sounds together (`wanna`, `burnin'`, `'cause`) or use cultural references and metaphors (like *"Arizona sky"* or *"California gold"*). YouTube breakdowns only cover a tiny handful of songs — **Shadowing Practice** brings that exact learning method to English songs inside Echo Music.

**How the 4-step loop works:**
1. **Listen** — Plays the original sung sentence (configurable speed, default `1.0x`).
2. **Understand** — Pauses the music, speaks the sentence clearly in normal English using a natural voice, and (when explanations are enabled) shows and optionally speaks the plain meaning, idioms/cultural references grounded with Wikipedia song backstory, and connected-speech tips.
3. **Speak *(optional — off by default)*** — Enable in Settings to add a silent countdown pause so you can repeat the sentence aloud.
4. **Replay *(twice by default)*** — Replays the original line slightly slower (`0.85x`) first so you catch every word, then again at original speed (`1.0x`) to confirm comprehension. Both replays can be toggled or tuned individually.

**Smart filtering & English-only focus:**
- **English songs only:** Automatically detects and pauses on Hindi/Devanagari, other non-Latin scripts, Hinglish, and romanized non-English songs with a clear message (additional languages planned for future updates).
- **Skips filler & repeated lines:** Automatically drops vocalizations (`Aye, aye`, `Ooh, ooh`) and duplicate chorus lines so practice stays focused and non-repetitive.
- **Beginner-friendly length presets:** Choose **Short** (1 line / ~12 words), **Medium** (default, ~14 words), or **Full** sentences.

**Where to find it:**
- **Song Player page:** Dedicated waveform icon button right beside the Lyrics button (follows Nothing OS, Apple-style, Liquid Glass, Modern, and Legacy themes automatically).
- **Lyrics menu:** **Lyrics → ⋯ → Shadowing Practice** (*Learn English through songs*).
- **Dedicated Settings:** **Settings → Shadowing Practice** (at the top of Settings — 4-step flow speeds/toggles, lyric filters, neural TTS engine & voice, Feature 2 explanations ON/OFF toggle, offline caching, and clear cache).

**Voices, Explanations & Privacy / Offline Caching:**
- **Human-like Neural Voice:** Supports **Gemini Neural Voice** (free-tier API key from Google AI Studio, `gemini-2.5-flash-preview-tts`), **OpenAI-compatible `/v1/audio/speech`** (`gpt-4o-mini-tts`, `tts-1`, or self-hosted Kokoro/Piper), and **ElevenLabs**, with automatic fallback to your device's **highest-quality English System TTS** when offline or when no key is entered.
- **Song Explanations (Feature 2, toggleable ON/OFF):** Reuses **Settings → AI Settings** (works out of the box via Echo Music's built-in free **Kilo** gateway `kilo-auto/free`, or your own OpenRouter/OpenAI/Gemini/Claude key), grounded with Echo Music's Wikipedia lookup (`Wikipedia.fetchSongStory` — no brittle Genius scraping). Fetches in small batches with truncation recovery and plain-English error messages.
- **Data-friendly caching:** Synthesized voice audio (`cacheDir/shadowing_tts/`, `.wav`/`.mp3`) and explanation JSONs (`filesDir/shadowing_explanations/`) are cached locally so repeat listens work offline and save mobile data. API keys stay strictly on your device.

*Contributed by: Shadowing Practice contributor*

</details>

<br>

<details>
<summary><b>Streaming & Playback</b></summary>
<br>

- **Ad-Free** — Stream without any interruptions.
- **Lossless & Hi-Res Audio Streaming** — Stream uncompressed studio-quality FLAC/ALAC up to 24-bit/192kHz with the [lossless-extension](https://github.com/EchoMusicApp/lossless-extension).
- **High-Quality 320 kbps Streaming** — Stream crystal-clear 320 kbps audio with the [320kbs-extension](https://github.com/EchoMusicApp/320kbs-extension).
- **Data Saver Mode** — Reduce data consumption when streaming on cellular networks.
- **Seamless Playback** — Switch effortlessly between audio-only and video modes.
- **Background Playback** — Listen while using other apps or with the screen off.
- **Offline Mode** — Download tracks, albums, and playlists via a dedicated download manager.
- **Crossfade** — Smooth transitions between tracks.
- **Canvas Animations** — Visual animations while playing music.
- **Gapless Playback** — Turn crossfade off for gapless albums, with next-song preloading for stall-free transitions.
- **Android Auto** — Browse and play your library safely from your car display, with voice search support.
- **Google Cast** — Cast playback to TVs and speakers with a built-in device picker.
- **Local Media** — Play audio files already on your device alongside your streaming library.
- **Sleep Timer** — Fall asleep to your music and let playback stop on its own.
- **Skip Silence & Audio Normalization** — Skip silent intros/outros and keep volume consistent across tracks.
- **SponsorBlock** — Automatically skip non-music segments in video-sourced tracks.

</details>

<details>
<summary><b>Audio Lab</b></summary>
<br>

- **Equalizer & AutoEq** — Tune your sound with saved EQ profiles and AutoEq headphone correction profiles.
- **Spatial Audio** — 8D spatial reverb, stereo widening, crossfeed, bass boost and virtualizer effects.
- **USB DAC & Bit-Perfect Output** — Bit-perfect pass-through to USB DACs for audiophile listening.

</details>

<details>
<summary><b>Discovery & Echo Find</b></summary>
<br>

- **Echo Find** — Identify songs playing around you using advanced audio recognition.
- **Echo Brain** — An intelligent, on-device engine that analyzes your listening momentum and auto-injects perfectly aligned tracks into your queue.
- **Smart Recommendations** — Personalized suggestions based on your listening history.
- **Comprehensive Browsing** — Explore Charts, Podcasts, Moods, and Genres.

</details>

<details>
<summary><b>Lyrics</b></summary>
<br>

- **Multiple Lyric Animations** — Choose from various lyric display styles.
- **Word-by-Word Lyrics** — Precise per-word synchronization.
- **Lyrics+** — New lyrics provider for improved accuracy and coverage.
- **Multiple Lyrics Providers** — LRCLIB, BetterLyrics, KuGou, Paxsenix, YouLyPlus, Unison and SimpMusic lyrics, with romanization for non-Latin scripts.
- **AI Translation** — Built-in Google Translate integration for lyrics in any language.

  For AI lyrics translation, select **API Route** in the AI settings, enter your [API key](https://www.api-route.com/api-keys), and choose a model available to that key. The preset uses `https://global.api-route.com/v1/chat/completions` with `claude-fable-5-1`; you can enter another exact model ID from the authenticated `/v1/models` catalog using the custom model option. Model availability depends on your key's group and permissions. See the [quickstart](https://www.api-route.com/docs/quickstart).

  To use [AI/ML API](https://aimlapi.com), select **AI/ML API** in the AI settings and enter your [API key](https://aimlapi.com/app/keys). The preset uses the OpenAI-compatible `https://api.aimlapi.com/v1/chat/completions` endpoint with `openai/gpt-4o-mini` and a few other chat models; any other chat model ID from `https://api.aimlapi.com/v1/models` can be entered with the custom model option. See the [docs](https://docs.aimlapi.com).

</details>

<details>
<summary><b>Integrations</b></summary>
<br>

- **Music Sharing via Odesli** — Share songs as Song.link for cross-platform listening.
- **Set as Ringtone** — Directly set any song as your device ringtone.
- **Last.fm & ListenBrainz Scrobbling** — Automatically scrobble your listening history, with now-playing and like sync.
- **Discord Rich Presence** — Show what you're listening to on your Discord profile.
- **Listen Together** — Host or join synced group listening sessions with invite links.
- **Spotify Import** — Import your Spotify playlists directly into Echo Music.
- **Backup, Restore & Playlist Import** — Back up your library and import playlists from M3U and CSV files.

</details>

<details>
<summary><b>Library & Personalization</b></summary>
<br>

- **Listening Stats & Wrapped** — On-device listening statistics and a shareable Wrapped recap of your year in music.
- **Home-Screen Widgets** — Multiple widget designs with live playback controls, including vinyl and turntable styles.
- **Blocked Artists** — Hide artists you never want to hear from recommendations and browsing.
- **Ambient Mode & MusicFlow** — Immersive ambient visuals and a flowing, queue-driven listening experience.
- **Quick Settings Recognition** — Identify songs around you straight from the Quick Settings tile.

</details>

<details>
<summary><b>Smart Playback</b></summary>
<br>

- **Pause on Mute** — Auto-pause when your device is muted.
- **Resume on Bluetooth** — Playback resumes when headphones or earbuds reconnect.

</details>

<details>
<summary><b>Customization</b></summary>
<br>

- **UI Density Scale** — Adjust interface spacing to your preference.
- **High Refresh Rate Support** — Smoother UI and animations on supported displays.
- **Fluid UI & Animations** — Material 3 Emphasized easing and GPU-accelerated lyrics for a silky smooth, lag-free experience.
- **Hide Player Thumbnail** — Keep the player minimal without album art.
- **Crop Album Art** — Adjust album art display to fit your style.
- **Hide Video Songs** — Filter out video content from your feed.
- **Hide YouTube Shorts** — Keep Shorts out of your music browsing.

</details>

---

## Echo Connect (Cross-Device Sync & Handoff)


**Echo Connect** links **Echo Music (Android)** with **[Echo Music Desktop](https://github.com/EchoMusicApp/Desktop)** over your local Wi-Fi network — with zero cloud servers.

### Key Capabilities
- **6-Digit Device Pairing**: Open **Settings → Echo Connect** (right below **Account**) and tap your Desktop to generate a 6-digit code (auto-refreshes every 60s), or initiate pairing from Desktop and enter the code in the Android popup.
- **Automatic Google Account Login**: Automatically signs Desktop into your YouTube Music Google account upon binding.
- **Bidirectional Local & Spotify Playlist Sync**: Keeps locally created playlists synced between Android and Desktop with zero overlap/duplicates, and syncs your connected Spotify playlists to Desktop's Library.
- **Podcast Progress Sync**: Merges episode timestamps and finished status across devices.
- **5-Minute Auto-Sync & Force Sync**: Automatically syncs every 5 minutes in the background, with a **Force Sync** button and timestamped sync history log showing what synced and when.
- **Seamless Playback Handoff & Remote Control**: Switch playback between **This Phone** and your paired Desktop from the player's audio output sheet or **Settings → Echo Connect**. Control play/pause, exact seek position, next/previous, volume, shuffle, and repeat from either device.

📖 **Full Guide**: See [docs/ECHO_CONNECT.md](./docs/ECHO_CONNECT.md) for step-by-step setup, pairing, sync details, and troubleshooting.

---

## 320 kbps Audio Extension


Want to experience crystal-clear, high-bitrate **320 kbps** audio in Echo Music?

By default, YouTube Music delivers standard streaming quality. Echo Music includes built-in support for third-party extension sources, allowing you to stream high-fidelity **320 kbps** audio directly within the app using the official 320 kbps extension!

Visit the official repository to get started:  
**[https://github.com/EchoMusicApp/320kbs-extension](https://github.com/EchoMusicApp/320kbs-extension)**

### How to Enable 320 kbps Audio:

1. **Visit the Extension Repository**:
   - Go to [EchoMusicApp/320kbs-extension](https://github.com/EchoMusicApp/320kbs-extension).
   - Follow the setup and deployment instructions in the repository to deploy or obtain your extension server endpoint.

2. **Add the Server in Echo Music**:
   - Open the Echo Music app on your Android device.
   - Tap your profile avatar in the top-right corner to open the **Account** sheet.
   - Tap **Extensions** to open the Extension Sources settings.
   - Scroll down to the **Add new** section and tap **Add Custom Server**.
   - Enter a name (such as `320kbps Audio`) and paste your server's endpoint URL.
   - Save the server.

3. **Set Playback Priority**:
   - In the **Extensions** menu, ensure **Prefer Extension Audio** is toggled **ON**.
   - With this enabled, Echo Music will automatically search and stream high-bitrate 320 kbps audio from your extension before falling back to YouTube Music.
   - Enjoy studio-quality 320 kbps playback with real-time format and bitrate indicators on the now playing screen!

---

## Lossless Audio Extension


Want to experience studio-master **Lossless (FLAC / ALAC)** and **Hi-Res Audio** (up to 24-bit / 192 kHz) directly in Echo Music?

Echo Music features a dedicated lossless audio pipeline with bit-perfect DAC pass-through, real-time Bluetooth codec telemetry (LDAC, aptX HD), and live format badges (`FLAC`, `Hi-Res`, `Bit-Perfect`). By connecting the official **Lossless Extension**, you can stream uncompressed, bit-perfect music from lossless providers directly within the app!

Visit the official repository to get started:  
**[https://github.com/EchoMusicApp/lossless-extension](https://github.com/EchoMusicApp/lossless-extension)**

### How to Enable Lossless Audio:

1. **Visit the Extension Repository**:
   - Go to [EchoMusicApp/lossless-extension](https://github.com/EchoMusicApp/lossless-extension).
   - Follow the setup and deployment instructions to deploy your lossless provider instance (e.g., via Vercel, Railway, Docker, or self-hosted server) or obtain your custom lossless endpoint URL.

2. **Add the Lossless Server in Echo Music**:
   - Open the Echo Music app on your Android device.
   - Tap your profile avatar (or the **Settings** gear icon) to open the **Account / Settings** sheet.
   - Tap **Extensions** to open the Extension Sources screen.
   - Scroll down to the **Add new** section and tap **Add Custom Server**.
   - Enter your server configuration:
     - **Name**: e.g., `Lossless FLAC` or `Hi-Res Audio`
     - **Server URL**: Paste your deployed extension endpoint (e.g., `https://your-lossless-server.vercel.app`).
   - Tap **Done** to save the server.

3. **Configure Playback Priority & Audio Pipeline**:
   - In the **Extensions** menu, ensure **Prefer Extension Audio** is toggled **ON**.
   - When enabled, Echo Music will prioritize searching and streaming uncompressed FLAC/ALAC audio from your lossless server before falling back to YouTube Music.
   - *(Optional — Audiophile Hardware)*:
     - **External USB DAC**: Connect a USB DAC via OTG to automatically activate Echo Music's **Bit-Perfect Audio Pipeline**, bypassing Android's OS resampling engine (`Bit-Perfect • 24-bit / 192 kHz`).
     - **Hi-Res Bluetooth**: Connect headphones supporting LDAC, aptX HD, or LC3 to view real-time Bluetooth telemetry and the gold **Hi-Res** badge on the player.

4. **Verify Lossless Playback**:
   - Play any track and expand to the full player screen.
   - Look for the format badge (e.g., `FLAC 16-bit / 44.1kHz` or `FLAC 24-bit / 96kHz`) next to the playback controls confirming that you are streaming true lossless audio!

---

## Installation & Setup


### Android Installation

Download the latest pre-compiled APK from the [Releases Page](https://github.com/EchoMusicApp/Echo-Music/releases/latest).

<details>
<summary><b>Building from Source</b></summary>
<br>

1. **Clone the Repository**

   ```bash
   git clone https://github.com/EchoMusicApp/Echo-Music.git
   cd Echo-Music
   ```

2. **Configure Android SDK**
   Create a `local.properties` file:

   ```bash
   echo "sdk.dir=/path/to/your/android/sdk" > local.properties
   ```

   _(For detailed paths on Windows/macOS/Linux, refer to [SETUP.md](SETUP.md))_

3. **Firebase Configuration (Optional)**
   Firebase is required for analytics and crash reporting. See the instructions in [SETUP.md](SETUP.md#3-configure-firebase-optional) for adding your `google-services.json`.

4. **Build the Application**
   To build the Universal Debug variant:
   ```bash
   ./gradlew assembleUniversalGmsDebug
   ```

   _(For optimized ARM64 builds, release builds, or other options, refer to [SETUP.md](SETUP.md))_

</details>

---

## Translations

Echo Music is translated by the community on [Hosted Weblate](https://hosted.weblate.org/engage/echo-music/). Anyone can help translate the app into their language — no coding needed. Translations are sent back to this repository as pull requests.

[![Translation status](https://hosted.weblate.org/widget/echo-music/open-graph.png)](https://hosted.weblate.org/engage/echo-music/)

---

## Community


**Discord**: [Join the Echo Music Discord server](https://discord.gg/Xt5hgsJJuA)

---

## Support the Project


If Echo Music has been useful to you, consider supporting its development.

[![Sponsor](https://readme.cash/i/qx6lmx2nwz.svg)](https://readme.cash/c/qx6lmx2nwz)

<div align="left">
  <table style="margin: 0 auto; border-collapse: collapse; border: none;">
    <tr>
      <td align="center" style="padding: 15px; border: none;">
        <a href="https://buymeacoffee.com/iad1tya" style="text-decoration:none;"><img src="assets/bmac.png" alt="Buy Me A Coffee Logo" width="140" style="border-radius: 12px; box-shadow: 0 8px 16px rgba(0,0,0,0.2);"/></a>
      </td>
      <td align="center" style="padding: 15px; border: none;">
        <a href="https://intradeus.github.io/http-protocol-redirector/?r=upi://pay?pa=iad1tya@upi&pn=Aditya%20Yadav&am=&tn=Thank%20You" style="text-decoration:none;"><img src="assets/UPI.png" alt="UPI Logo" width="140" style="border-radius: 12px; box-shadow: 0 8px 16px rgba(0,0,0,0.2);"/></a>
      </td>
      <td align="center" style="padding: 15px; border: none;">
        <a href="https://www.patreon.com/cw/iad1tya" style="text-decoration:none;"><img src="assets/patreon3.webp" alt="Patreon Logo" width="140" style="border-radius: 12px; box-shadow: 0 8px 16px rgba(0,0,0,0.2);"/></a>
      </td>
    </tr>
  </table>
</div>

<br>

<details>
<summary><b>Cryptocurrency Options</b></summary>
<br>

| Network      | Address                                        |
| :----------- | :--------------------------------------------- |
| **Bitcoin**  | `bc1qcvyr7eekha8uytmffcvgzf4h7xy7shqzke35fy`   |
| **Ethereum** | `0x51bc91022E2dCef9974D5db2A0e22d57B360e700`   |
| **Solana**   | `9wjca3EQnEiqzqgy7N5iqS1JGXJiknMQv6zHgL96t94S` |

</details>

---

## Contributors


Without the support of this incredible open-source community, none of this would be possible. Thank you to everyone who has contributed to Echo Music!

<!-- readme: contributors -start -->
<table>
<tr><td align="center"><a href="https://github.com/iad1tya"><img src="https://avatars.githubusercontent.com/u/147871321?v=4" alt="iad1tya" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/gerry02"><img src="https://avatars.githubusercontent.com/u/33490327?v=4" alt="gerry02" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/kqtff"><img src="https://avatars.githubusercontent.com/u/261845251?v=4" alt="kqtff" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/pranav6004"><img src="https://avatars.githubusercontent.com/u/156088278?v=4" alt="pranav6004" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/mdakashhossain1"><img src="https://avatars.githubusercontent.com/u/85729564?v=4" alt="mdakashhossain1" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/Mickael81"><img src="https://avatars.githubusercontent.com/u/184148670?v=4" alt="Mickael81" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/Roshan-aa11"><img src="https://avatars.githubusercontent.com/u/192568043?v=4" alt="Roshan-aa11" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/Sabari-Vasan-SM"><img src="https://avatars.githubusercontent.com/u/144119741?v=4" alt="Sabari-Vasan-SM" width="60" height="60" /></a></td></tr>
<tr><td align="center"><a href="https://github.com/InlitX"><img src="https://avatars.githubusercontent.com/u/193412982?v=4" alt="InlitX" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/paarthjawalkar"><img src="https://avatars.githubusercontent.com/u/334091017?v=4" alt="paarthjawalkar" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/PurveshShinde"><img src="https://avatars.githubusercontent.com/u/134372658?v=4" alt="PurveshShinde" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/ErrorxCode"><img src="https://avatars.githubusercontent.com/u/65817230?v=4" alt="ErrorxCode" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/sivaprasanth2221"><img src="https://avatars.githubusercontent.com/u/144767115?v=4" alt="sivaprasanth2221" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/VardhmanSurana"><img src="https://avatars.githubusercontent.com/u/100058534?v=4" alt="VardhmanSurana" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/Rajendra0309"><img src="https://avatars.githubusercontent.com/u/103703747?v=4" alt="Rajendra0309" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/pranjal292"><img src="https://avatars.githubusercontent.com/u/239798142?v=4" alt="pranjal292" width="60" height="60" /></a></td></tr>
<tr><td align="center"><a href="https://github.com/bivekk51"><img src="https://avatars.githubusercontent.com/u/115235822?v=4" alt="bivekk51" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/soumya-99"><img src="https://avatars.githubusercontent.com/u/59480692?v=4" alt="soumya-99" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/kaunkrishna"><img src="https://avatars.githubusercontent.com/u/270065466?v=4" alt="kaunkrishna" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/Berserkr2k"><img src="https://avatars.githubusercontent.com/u/127702589?v=4" alt="Berserkr2k" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/TanvirSdq"><img src="https://avatars.githubusercontent.com/u/112406045?v=4" alt="TanvirSdq" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/fahmid1603"><img src="https://avatars.githubusercontent.com/u/42404846?v=4" alt="fahmid1603" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/atomCall"><img src="https://avatars.githubusercontent.com/u/342268731?v=4" alt="atomCall" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/nmnhut0208"><img src="https://avatars.githubusercontent.com/u/44889037?v=4" alt="nmnhut0208" width="60" height="60" /></a></td></tr>
<tr><td align="center"><a href="https://github.com/himangshurajg-bit"><img src="https://avatars.githubusercontent.com/u/251873442?v=4" alt="himangshurajg-bit" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/Thibaultjaigu"><img src="https://avatars.githubusercontent.com/u/84420566?v=4" alt="Thibaultjaigu" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/aktastarik"><img src="https://avatars.githubusercontent.com/u/206106837?v=4" alt="aktastarik" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/Lookoff-AIMLAPI"><img src="https://avatars.githubusercontent.com/u/227839683?v=4" alt="Lookoff-AIMLAPI" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/sriharinishri"><img src="https://avatars.githubusercontent.com/u/113239165?v=4" alt="sriharinishri" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/pranavxdevops"><img src="https://avatars.githubusercontent.com/u/110167539?v=4" alt="pranavxdevops" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/mvanhorn"><img src="https://avatars.githubusercontent.com/u/455140?v=4" alt="mvanhorn" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/marimuthusanthosh"><img src="https://avatars.githubusercontent.com/u/108514105?v=4" alt="marimuthusanthosh" width="60" height="60" /></a></td></tr>
<tr><td align="center"><a href="https://github.com/guilhermenovais"><img src="https://avatars.githubusercontent.com/u/61892041?v=4" alt="guilhermenovais" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/Felixkw12"><img src="https://avatars.githubusercontent.com/u/151852644?v=4" alt="Felixkw12" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/DennyHo0917"><img src="https://avatars.githubusercontent.com/u/149746199?v=4" alt="DennyHo0917" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/onlyarnav"><img src="https://avatars.githubusercontent.com/u/180920771?v=4" alt="onlyarnav" width="60" height="60" /></a></td><td align="center"><a href="https://github.com/andrewvalletta"><img src="https://avatars.githubusercontent.com/u/137303110?v=4" alt="andrewvalletta" width="60" height="60" /></a></td></tr>
</table>
<!-- readme: contributors -end -->

---

## Special Thanks


Echo Music stands on the shoulders of several excellent open-source projects. Sincere thanks to:

| Project                                                                                                                   | Description                                         |
| :------------------------------------------------------------------------------------------------------------------------ | :-------------------------------------------------- |
| **[Metrolist](https://github.com/MetrolistGroup/Metrolist)**                                                                | Foundational inspiration and architecture reference |
| **[Vivi Music](https://github.com/vivizzz007/vivi-music)**                                                                | Spotify authentication architecture, nuance recovery mechanism, and token implementation |
| **[ArchiveTune](https://github.com/koiverse/ArchiveTune)**                                                                | Material You UI inspiration                         |
| **[Better Lyrics](https://better-lyrics.boidu.dev/)**                                                                     | Lyrics enhancement and synchronization              |
| **[SimpMusic](https://github.com/maxrave-dev/SimpMusic)**                                                                 | Lyrics implementation reference                     |
| **[Music Recognizer](https://github.com/aleksey-saenko/MusicRecognizer)**                                                 | Audio recognition (Echo Find)                       |
| **[BravePipe](https://github.com/bravepipeproject/BravePipe)**                                                            | Decryption handling and backup playback engine      |
| **[YumaPlayer](https://github.com/MuwMx/YumaPlayer)**                                                                     | Mix (Beta): blend styles and effects, underwater hand-over, equalizer |
| **[ClubCraft](https://github.com/beneaze/ClubCraft)**                                                                     | Mix (Beta): song structure and placement of the club blend |
| **[automix-engine](https://github.com/VertexSelection/automix-engine)**                                                   | Mix (Beta): where the next song takes over |
| **[Mixxx](https://github.com/mixxxdj/mixxx)**                                                                             | Mix (Beta): design of the three-band DJ equalizer |
| **[Beat This!](https://github.com/CPJKU/beat_this)**                                                                      | Mix (Beta): beat and bar detection |
| **[Silero VAD](https://github.com/snakers4/silero-vad)**                                                                  | Mix (Beta): voice detection |

---

## Powered by


[![Greptile: The War on Bugs](https://www.greptile.com/badge.svg)](https://www.greptile.com/?utm_source=oss_badge&utm_medium=readme&utm_campaign=greptile_for_open_source)

Translations are managed with [Weblate](https://hosted.weblate.org/engage/echo-music/).

---

## Legal Disclaimer & Terms of Use


### 1. 100% Free, Open-Source & Strictly Non-Commercial

Echo Music is a fully open-source project (FOSS) created purely for educational purposes and personal use. We do not sell this application, nor do we monetize it in any way. There are no advertisements, no premium features, no subscriptions, and no hidden fees within the app. This project has absolutely no commercial value or financial intent.

### 2. A Custom Browser with Content Filtering

Echo Music acts strictly as a specialized, third-party web browser and client. It simply parses the publicly available website content and APIs of YouTube and YouTube Music, rendering them in a custom user interface. The ad-free experience it provides is fundamentally no different from using a standard web browser (like Chrome, Firefox, or Brave) equipped with a common ad-blocking extension (such as uBlock Origin).

### 3. Support Content Creators

We deeply respect the hard work of artists, musicians, and content creators. We strongly encourage all users to subscribe to [YouTube Premium](https://www.youtube.com/premium). Purchasing a Premium subscription is the best way to financially support the creators you listen to and ensure the continued growth of the platform. Echo Music is built as a proof-of-concept for developers and enthusiasts, not to harm creators' revenues.

### 4. No Hosting of Copyrighted Material

We do not host, upload, distribute, or store any audio, video, or copyrighted media files on our own servers. All content accessed through this application is stored entirely on Google's/YouTube's servers and remains the property of their respective copyright owners. The app merely acts as a conduit to stream publicly accessible links.

### 5. User Responsibility & Legal Contact

The software is provided "AS IS", without warranty of any kind. The developers of Echo Music do not encourage or condone piracy. Users are solely responsible for ensuring their usage of this app complies with their local copyright laws and the Terms of Service of the platforms they access.

Because we do not host any media files, we cannot process DMCA takedown requests for audio or video content. However, if you represent a copyright holder or have legal concerns regarding the open-source code itself, please contact us via email at: [hello@echomusic.fun](mailto:hello@echomusic.fun)

---

<div align="center">
  <p>Licensed under <a href="LICENSE">GPL-3.0</a></p>
</div>
