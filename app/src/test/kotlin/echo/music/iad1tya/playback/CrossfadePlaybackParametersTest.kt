package echo.music.iad1tya.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossfadePlaybackParametersTest {

  /** Minimal [Player] stand-in: records setter calls and answers a few getters. */
  private class FakePlayer(
    var params: PlaybackParameters = PlaybackParameters.DEFAULT,
    val items: List<MediaItem> = emptyList(),
    val failOnParams: Boolean = false,
  ) {
    val calls = mutableListOf<Pair<String, List<Any?>>>()

    val player: Player =
      Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) {
        _,
        method,
        args ->
        val a = args?.toList() ?: emptyList()
        calls += method.name to a
        when (method.name) {
          "getPlaybackParameters" -> {
            if (failOnParams) throw IllegalStateException("released")
            params
          }
          "setPlaybackParameters" -> {
            params = a[0] as PlaybackParameters
            null
          }
          "getMediaItemCount" -> items.size
          "getMediaItemAt" -> items[a[0] as Int]
          "hashCode" -> System.identityHashCode(this)
          "equals" -> false
          "toString" -> "FakePlayer"
          else -> null
        }
      } as Player

    fun args(name: String) = calls.last { it.first == name }.second
  }

  private val custom = PlaybackParameters(1.25f, 1.12f)
  private val songs = listOf("1", "2").map { MediaItem.Builder().setMediaId(it).build() }

  private fun prepare(outgoing: FakePlayer, incoming: FakePlayer, automixStartMs: Long?) =
    prepareIncomingCrossfadePlayer(
      outgoing = outgoing.player,
      incoming = incoming.player,
      targetIndex = 1,
      automixStartMs = automixStartMs,
      repeatMode = Player.REPEAT_MODE_ALL,
      shuffleModeEnabled = true,
    )

  @Test
  fun plainCrossfadeKeepsCustomSpeedAndPitch() {
    val outgoing = FakePlayer(params = custom, items = songs)
    val incoming = FakePlayer()

    prepare(outgoing, incoming, automixStartMs = null)

    assertEquals(custom, incoming.params)
    assertEquals(listOf<Any?>(1, 0L), incoming.args("seekTo"))
  }

  @Test
  fun automixKeepsCustomSpeedAndPitch() {
    val outgoing = FakePlayer(params = custom, items = songs)
    val incoming = FakePlayer()

    prepare(outgoing, incoming, automixStartMs = 1_500L)

    assertEquals(custom, incoming.params)
    assertEquals(listOf<Any?>(1, 1_500L), incoming.args("seekTo"))
  }

  @Test
  fun incomingPlayerIsMutedAndPreparedWithTheSamePlaylist() {
    val outgoing = FakePlayer(items = songs)
    val incoming = FakePlayer()

    prepare(outgoing, incoming, automixStartMs = null)

    assertEquals(listOf<Any?>(songs), incoming.args("setMediaItems"))
    assertEquals(listOf<Any?>(0f), incoming.args("setVolume"))
    assertEquals(listOf<Any?>(Player.REPEAT_MODE_ALL), incoming.args("setRepeatMode"))
    assertEquals(listOf<Any?>(true), incoming.args("setShuffleModeEnabled"))
    assertEquals("prepare", incoming.calls.last().first)
    assertTrue(incoming.calls.none { it.first == "setPlayWhenReady" })
  }

  @Test
  fun syncPicksUpChangesMadeAfterPrebuffering() {
    val outgoing = FakePlayer(items = songs)
    val incoming = FakePlayer()
    prepare(outgoing, incoming, automixStartMs = null)

    outgoing.params = custom
    syncCrossfadePlaybackParameters(outgoing.player, incoming.player)

    assertEquals(custom, incoming.params)
  }

  @Test
  fun unreadableParametersFallBackToDefaults() {
    val outgoing = FakePlayer(failOnParams = true)
    val incoming = FakePlayer(params = custom)

    syncCrossfadePlaybackParameters(outgoing.player, incoming.player)

    assertEquals(PlaybackParameters.DEFAULT, incoming.params)
  }
}
