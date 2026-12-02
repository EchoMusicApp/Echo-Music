package echo.music.iad1tya.lansync

import java.net.Inet4Address
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanSyncPairingTest {
  private fun ipv4(dotted: String): Inet4Address = InetAddress.getByName(dotted) as Inet4Address

  @Test
  fun selectBestLocalIPv4PrefersWlanOverVpnAndCellular() {
    val candidates =
      listOf(
        LocalInterfaceCandidate(
          name = "tun0",
          isUp = true,
          isLoopback = false,
          isPointToPoint = true,
          addresses = listOf(ipv4("10.8.0.2")),
        ),
        LocalInterfaceCandidate(
          name = "rmnet_data0",
          isUp = true,
          isLoopback = false,
          isPointToPoint = false,
          addresses = listOf(ipv4("100.80.12.5")),
        ),
        LocalInterfaceCandidate(
          name = "wlan0",
          isUp = true,
          isLoopback = false,
          isPointToPoint = false,
          addresses = listOf(ipv4("192.168.1.45")),
        ),
      )

    assertEquals("192.168.1.45", selectBestLocalIPv4(candidates))
  }

  @Test
  fun selectBestLocalIPv4FallsBackWhenOnlyVirtualExists() {
    val candidates =
      listOf(
        LocalInterfaceCandidate(
          name = "tun0",
          isUp = true,
          isLoopback = false,
          isPointToPoint = true,
          addresses = listOf(ipv4("10.8.0.2")),
        ),
      )

    assertEquals("10.8.0.2", selectBestLocalIPv4(candidates))
  }

  @Test
  fun normalizeIpv4LiteralAcceptsLanAndLoopbackAndRejectsInvalid() {
    assertEquals("192.168.1.10", normalizeIpv4Literal("192.168.1.10"))
    assertEquals("127.0.0.1", normalizeIpv4Literal(" 127.0.0.1 "))
    assertEquals("192.168.1.10", normalizeIpv4Literal("192.168.1.10%wlan0"))
    assertNull(normalizeIpv4Literal(""))
    assertNull(normalizeIpv4Literal("0.0.0.0"))
    assertNull(normalizeIpv4Literal("169.254.1.5"))
    assertNull(normalizeIpv4Literal("fe80::1"))
    assertNull(normalizeIpv4Literal("999.1.1.1"))
  }

  @Test
  fun resolveIncomingPairHostPrefersLiveRemoteTcpOverStaleCachedHost() {
    assertEquals(
      "192.168.1.42",
      resolveIncomingPairHost(
        remoteIp = "192.168.1.42",
        payloadHost = "172.25.16.1",
        existingHost = "10.0.0.99",
      ),
    )
    assertEquals(
      "192.168.1.50",
      resolveIncomingPairHost(
        remoteIp = "fe80::1",
        payloadHost = "192.168.1.50",
        existingHost = "10.0.0.99",
      ),
    )
    assertEquals(
      "127.0.0.1",
      resolveIncomingPairHost(remoteIp = null, payloadHost = "", existingHost = null),
    )
  }

  @Test
  fun resolveRemoteQueueMetadataMapsQueueAndClampsIndex() {
    val state =
      LanPeerState(
        deviceId = "desk-1",
        deviceName = "Veldora",
        platform = "desktop",
        playing = true,
        volume = 1f,
        positionMs = 12_000L,
        durationMs = 210_000L,
        current = LanTrackDto("track-b", "Jaiye Sajana", "Artist B", thumbnail = "https://img/b.jpg"),
        queue =
          listOf(
            LanTrackDto("track-a", "Gehra Hua", "Artist A", thumbnail = "https://img/a.jpg"),
            LanTrackDto("track-b", "Jaiye Sajana", "Artist B", thumbnail = "https://img/b.jpg"),
          ),
        index = 99,
      )

    val (queue, index) = resolveRemoteQueueMetadata(state)
    assertEquals(listOf("track-a", "track-b"), queue.map { it.id })
    assertEquals(1, index)
    assertEquals("https://img/b.jpg", queue[index].thumbnailUrl)
  }

  @Test
  fun resolveRemoteQueueMetadataFallsBackToCurrentTrackWhenQueueEmpty() {
    val state =
      LanPeerState(
        deviceId = "desk-1",
        deviceName = "Veldora",
        platform = "desktop",
        playing = true,
        volume = 1f,
        positionMs = 0L,
        durationMs = 180_000L,
        current = LanTrackDto("ep-1", "Episode 1", "Host", isPodcast = true),
        queue = emptyList(),
        index = 3,
      )

    val (queue, index) = resolveRemoteQueueMetadata(state)
    assertEquals(1, queue.size)
    assertEquals("ep-1", queue.single().id)
    assertEquals(0, index)
    assertEquals(
      com.music.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE,
      queue.single().musicVideoType,
    )
  }
}
