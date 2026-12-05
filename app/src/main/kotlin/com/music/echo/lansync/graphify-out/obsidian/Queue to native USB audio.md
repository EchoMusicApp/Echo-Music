---
type: "query"
date: "2026-12-03T10:13:24.690398+00:00"
question: "How does a queue item reach the native USB DAC from the player UI through Media3?"
contributor: "graphify"
outcome: "useful"
source_nodes: ["Queue()", "PlayerConnection", "MusicService", "MediaItemExt.kt", "AudioSinkSelector", "RoutingAudioSink", "UsbDacManager", "UsbDacAudioSink", "UsbAudioDriver", "jni_bridge.cpp"]
---

# Q: How does a queue item reach the native USB DAC from the player UI through Media3?

## Answer

**Scope** · Local Android playback, a different song in the Now Playing queue, and an eligible USB DAC route. Verified against the working checkout at `0679f70` with Media3 `1.7.1`. This is a source trace.

**Graphify nodes**

[Project Memory](<Project Memory.md>) · [[Queue()]] · [[PlayerConnection]] · [[MusicService]] · [[MediaItemExt.kt]] · [[AudioSinkSelector]] · [[RoutingAudioSink]] · [[UsbDacManager]] · [[UsbDacAudioSink]] · [[UsbAudioDriver]] · [[jni_bridge.cpp]] · [[UsbStreamEngine]]

Graphify identified the UI and service, the sink and driver, and the Kotlin-to-JNI method binding. Some shortest paths passed through tests that exercise the same components. This walkthrough follows the runtime call sites.

```mermaid
flowchart TD
    A[Now Playing queue row] --> B[MusicService ExoPlayer]
    B --> C[Media source, extractor and audio renderer]
    C -->|Decoded PCM| D[RoutingAudioSink]
    D -->|USB route selected| E[UsbDacAudioSink]
    E --> F[UsbAudioDriver and JNI]
    F --> G[UsbStreamEngine PCM ring buffer]
    G --> H[Isochronous USB OUT transfers to DAC]
```

## 1. The queue row selects an item on the service’s player

MainActivity binds to MusicService and constructs PlayerConnection with the binder. Compose’s Now Playing queue reads PlayerConnection and displays its timeline windows. The player getter returns MusicService’s ExoPlayer. [Activity binding](../../../MainActivity.kt#L293) · [Connection](../../../playback/PlayerConnection.kt#L56) · [Queue windows](../../../ui/player/Queue.kt#L666)

When the user taps a different row on the local route, the click handler calls `player.seekToDefaultPosition(window.firstPeriodIndex)` and sets `playWhenReady = true`. The method’s integer parameter is a MediaItem index. The current queue UI supplies the window’s `firstPeriodIndex` as that argument. [Queue click](../../../ui/player/Queue.kt#L1258) · [Media3 playlist seek](https://github.com/androidx/media/blob/1.7.1/libraries/common/src/main/java/androidx/media3/common/Player.java#L2392-L2404)

The playlist is already on that ExoPlayer. When loading a regular new queue, MusicService installs its MediaItems, start index and position with `setMediaItems`, then prepares the player. [Install playlist](../../../playback/MusicService.kt#L2452)

## 2. Media3 obtains the item’s audio

Echo builds each MediaItem with the track ID, a seed URI, and the track ID as the custom cache key. MusicService installs `DefaultMediaSourceFactory`, its extractor factory, and a `ResolvingDataSource` that reads that key. The byte source is layered through the download cache, playback cache, and chunked network upstream. For a YouTube Music item that needs a fresh URL, MusicService calls `YTPlayerUtils.playerResponseForPlayback` and resolves the request to the playable stream. [MediaItem identity](../../../../../../../../../../core/src/main/kotlin/echo/music/iad1tya/extensions/MediaItemExt.kt#L96) · [Cache layers](../../../playback/MusicService.kt#L4357) · [Resolver](../../../playback/MusicService.kt#L4538) · [YouTube playback URL](../../../playback/MusicService.kt#L4880) · [Media source factory](../../../playback/MusicService.kt#L4997)

## 3. The renderer hands decoded PCM to the USB route

MusicService builds ExoPlayer with a custom `DefaultRenderersFactory`. Its `buildAudioSink` creates the default sink and a `UsbDacAudioSink`, then returns a `RoutingAudioSink`. Media3 passes that sink to its audio renderers. The standard `MediaCodecAudioRenderer` sends its audio output buffer and presentation timestamp to `handleBuffer`. On the USB path, that output is decoded PCM. [ExoPlayer setup](../../../playback/MusicService.kt#L1867) · [Sink construction](../../../playback/MusicService.kt#L5009) · [Media3 renderer setup](https://github.com/androidx/media/blob/1.7.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/DefaultRenderersFactory.java#L330-L342) · [Renderer buffer delivery](https://github.com/androidx/media/blob/1.7.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/audio/MediaCodecAudioRenderer.java#L790-L824)

The routing predicate requires the Bit-Perfect USB setting and a `DacDeviceState.Connected`. On configuration or play, the router reselects its sink. A decoded format that the USB sink rejects selects the default sink. The USB sink checks for raw integer PCM and checks the sample rate against the DAC capabilities when that list is available. [USB predicate](../../../playback/MusicService.kt#L5041) · [Sink selection](../../../../../../../../../../playback/src/main/kotlin/echo/music/iad1tya/playback/RoutingAudioSink.kt#L38) · [PCM format support](../../../../../../../../../../usbaudio/src/main/kotlin/echo/music/usbaudio/UsbDacAudioSink.kt#L116)

## 4. The USB sink starts a stream and queues PCM

UsbDacManager opens the permission-granted Android USB device, parses its descriptors, and exposes the connection’s file descriptor and DAC capabilities. UsbDacAudioSink chooses a USB format and starts UsbAudioDriver with the file descriptor, AudioStreaming interface, alternate setting, endpoints, sample rate, container width, and channels. It restarts the native stream if the connected device or stream format changes. [Open device and publish capabilities](../../../../../../../../../../usbaudio/src/main/kotlin/echo/music/usbaudio/UsbDacManager.kt#L159) · [Choose format and start stream](../../../../../../../../../../usbaudio/src/main/kotlin/echo/music/usbaudio/UsbDacAudioSink.kt#L179)

For each buffer, the sink copies the PCM to a byte array. When the selected USB subslot is wider, it pads the sample into that container. It writes only as many complete frames as fit in the ring and advances the input buffer by the corresponding consumed bytes. A partial write returns `false`, so Media3 retries the remainder with the same buffer. [PCM conversion and backpressure](../../../../../../../../../../usbaudio/src/main/kotlin/echo/music/usbaudio/UsbDacAudioSink.kt#L275) · [Consumed frames](../../../../../../../../../../usbaudio/src/main/kotlin/echo/music/usbaudio/UsbDacAudioSink.kt#L328) · [Media3 sink contract](https://github.com/androidx/media/blob/1.7.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/audio/AudioSink.java#L460-L480)

## 5. Native code sends the samples to the DAC

UsbAudioDriver’s native methods cross JNI. The start entry point calls `UsbStreamEngine.startStream`. The PCM write entry point passes the bytes to `UsbStreamEngine.writeAudio`, which enqueues them in the ring buffer. [Kotlin driver calls](../../../../../../../../../../usbaudio/src/main/kotlin/echo/music/usbaudio/UsbAudioDriver.kt#L182) · [JNI entry points](../../../../../../../../../../usbaudio/src/main/cpp/jni_bridge.cpp#L155) · [Native PCM write](../../../../../../../../../../usbaudio/src/main/cpp/usb_stream_engine.cpp#L198)

The native engine claims the USB AudioStreaming interface, selects its alternate setting, and starts a worker. The worker uses Linux `usbdevfs` to submit isochronous requests to the DAC’s OUT endpoint. It reaps completed requests, refills their packets from the ring buffer, and resubmits them. It can use DAC feedback to pace packet sizes and fills underruns with silence. [USB interface setup](../../../../../../../../../../usbaudio/src/main/cpp/usb_stream_engine.cpp#L49) · [Isochronous OUT setup](../../../../../../../../../../usbaudio/src/main/cpp/usb_stream_engine.cpp#L202) · [Feedback](../../../../../../../../../../usbaudio/src/main/cpp/usb_stream_engine.cpp#L288) · [Packet refill and resubmit](../../../../../../../../../../usbaudio/src/main/cpp/usb_stream_engine.cpp#L333)

The native route can widen the PCM container and apply software gain when the volume multiplier differs from unity. On a sink flush, the driver requests a ring reset and resets the frame clock. UsbDacAudioSink derives playback position from its first presentation timestamp and the native PCM frame counter while streaming. [Software gain](../../../../../../../../../../usbaudio/src/main/cpp/usb_stream_engine.cpp#L358) · [PCM clock](../../../../../../../../../../usbaudio/src/main/kotlin/echo/music/usbaudio/UsbDacAudioSink.kt#L149) · [Flush](../../../../../../../../../../usbaudio/src/main/kotlin/echo/music/usbaudio/UsbDacAudioSink.kt#L389) · [Native flush](../../../../../../../../../../usbaudio/src/main/cpp/usb_stream_engine.cpp#L277)


## Outcome

- Signal: useful

## Source Nodes

- Queue()
- PlayerConnection
- MusicService
- MediaItemExt.kt
- AudioSinkSelector
- RoutingAudioSink
- UsbDacManager
- UsbDacAudioSink
- UsbAudioDriver
- jni_bridge.cpp
- UsbStreamEngine