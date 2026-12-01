# Echo Connect — Cross-Device Continuity & Sync Guide

**Echo Connect** links **Echo Music (Android)** and **Echo Music Desktop** over your local Wi-Fi network. You can hand off playback, control either device, and sync playlists and podcast progress. Sign in to YouTube Music separately on each device.

---

## Requirements

- **Echo Music (Android)** and **Echo Music Desktop** updated to versions that support secure pairing. Pair them again after updating from a release that used 6-digit codes.
- Connect both devices to the same Wi-Fi network with multicast discovery enabled (`_echoconnect._tcp.`), or use USB with ADB forwarding as described below.

---

## 1. Pairing Devices

1. Open **Settings → Echo Connect** on both devices.
2. Copy the pairing card from the Android settings screen. Transfer it using a channel you trust and paste it into the peer card field on Desktop.
3. On Android, paste the Desktop card into **Other device's code** and select **Pair device**. Confirm each full card came from the device you intend to connect.
4. Once both cards are saved, try **Force Sync** or select the other device in the audio output picker.

The card identifies the device's certificate. Echo Connect uses mutual TLS for playback and sync, including over USB. Wi-Fi discovery can show nearby device names. Trust comes from the card you saved from the other device.

Select **Unpair** in **Settings → Echo Connect** to revoke access from that device. Clear the pairing on both devices to remove both saved cards.

---

## 2. What Syncs Automatically (Every 5 Minutes & On-Demand)

Once paired, **Echo Connect** syncs automatically every **5 minutes** in the background, or immediately when you tap **Force Sync**:

| Data Type | Direction | Details |
| --- | --- | --- |
| **Local Playlists** | Bidirectional (Android ↔ Desktop) | Merges locally created playlists and tracks without creating duplicates (deduplicated by `syncId`, title, and `videoId`). |
| **Spotify Playlists** | Android → Desktop | Syncs your connected Spotify playlists to Desktop under **Library → Spotify Playlists**. Tracks are resolved on-demand via YouTube Music when played on Desktop. |
| **Podcast Episode Progress** | Bidirectional (Android ↔ Desktop) | Merges episode playback positions (`PositionMs`), completion state, and metadata, keeping whichever device is further along or more recently updated. |

### Viewing Sync Details & History
- On **Android**: Open **Settings → Echo Connect** to view the **Sync Details** card (**Last Sync** timestamp, Local Playlists count, Spotify Playlists count, Podcast Episodes count) and **Recent Activity** log.
- On **Desktop**: Open **Settings → Echo Connect** to view **Sync Activity** with timestamps and per-sync summaries, plus the **Force Sync** button.

---

## 3. Seamless Playback Handoff & Remote Control

Echo Connect uses a **single active playback device** model (just like Spotify Connect):

- **Switch Output from Android Music Page**: Tap the audio output button on the player or mini-player to open the output sheet, then choose **Play on `<Desktop>`**, **Move to Phone**, or **This Phone**.
- **Switch Output from Desktop**: Click the **Echo Connect** icon in the bottom playerbar or the device pill in **Now Playing** to switch between **This Mac** (local output) and your paired phone.
- **Full Remote Control**:
  - While Desktop is playing, your Android **Full Player**, **MiniPlayer**, and **FloatingMiniPlayer** mirror Desktop's current track, artwork, duration, and live progress.
  - The codec badge on Android's Music page alternates every **3 seconds** between the audio codec (if enabled) and `PLAYING ON <DEVICE>`.
  - Seeking (e.g., jumping to `0:20`), Play/Pause, Next, Previous, `-10s` / `+10s`, Shuffle, Repeat, Volume, and picking new songs from Search/Library all control the active playback device seamlessly in both directions.
- **Move Playback Back (`Move to Phone` / `Move here`)**: Transfers the current queue and exact millisecond position back to the local device, pauses the other device, and flips the other device into remote controller mode.

---

## 4. Troubleshooting

- **Devices don't appear under Available Devices**: Ensure both devices are on the same Wi-Fi network (not a guest/isolated VLAN) and VPNs are disabled.
- **Wi-Fi blocks communication between devices**: Connect the two devices by USB and configure ADB forwarding. The connection still uses the same certificate checks.
  ```bash
  adb forward tcp:45870 tcp:45870
  adb reverse tcp:45871 tcp:45871
  ```
  Automatic USB discovery uses these default ports. Free them before starting Echo Connect if another process is using them.
- **Sync didn't include Spotify playlists**: Ensure Spotify is connected on Android (**Settings → Account → Spotify** or **Spotify Import**), then tap **Force Sync** in **Settings → Echo Connect**.
