package echo.music.iad1tya.playback

import android.net.Uri
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class SessionArtworkPlayerProxyTest {
  private fun fakeLocalPlayer(commands: Player.Commands = Player.Commands.EMPTY): Player {
    val looper = Looper.getMainLooper()
    return Proxy.newProxyInstance(
      Player::class.java.classLoader,
      arrayOf(Player::class.java),
    ) { _, method, _ ->
      when (method.name) {
        "getApplicationLooper" -> looper
        "getMediaMetadata" -> MediaMetadata.Builder().setTitle("Local Gehra Hua").build()
        "getCurrentMediaItem" ->
          MediaItem.Builder().setMediaId("local-a").setMediaMetadata(
            MediaMetadata.Builder().setTitle("Local Gehra Hua").build(),
          ).build()
        "getAvailableCommands" -> commands
        "isCommandAvailable" -> false
        "getPlayWhenReady", "isPlaying", "hasNextMediaItem", "hasPreviousMediaItem" -> false
        "getPlaybackState" -> Player.STATE_READY
        "getDuration", "getCurrentPosition", "getContentPosition", "getBufferedPosition" -> 10L
        "getMediaItemCount" -> 1
        "getCurrentMediaItemIndex" -> 0
        "getSeekBackIncrement", "getSeekForwardIncrement" -> 10_000L
        else -> null
      }
    } as Player
  }

  private class FakeRemoteProxy(override var isActive: Boolean = true) : RemotePlaybackProxy {
    var nextCalls = 0
    var pauseCalls = 0
    var seekPos = -1L

    override var currentMediaItem: MediaItem? =
      MediaItem.Builder()
        .setMediaId("remote-b")
        .setMediaMetadata(
          MediaMetadata.Builder()
            .setTitle("Jaiye Sajana")
            .setArtworkUri(Uri.parse("https://example.com/jaiye.jpg"))
            .build(),
        )
        .build()

    override var mediaMetadata: MediaMetadata? = currentMediaItem?.mediaMetadata
    override var isPlaying: Boolean = true
    override var positionMs: Long = 42_000L
    override var durationMs: Long = 195_000L

    override fun play() {
      isPlaying = true
    }

    override fun pause() {
      pauseCalls++
      isPlaying = false
    }

    override fun next() {
      nextCalls++
    }

    override fun previous() {}

    override fun seekTo(positionMs: Long) {
      seekPos = positionMs
    }
  }

  @Test
  fun exposesRemoteMetadataAndRoutesTransportCommandsWhenActive() {
    val context = RuntimeEnvironment.getApplication()
    val remote = FakeRemoteProxy(isActive = true)
    val wrapper = SessionArtworkPlayer(context, fakeLocalPlayer(), remoteProxy = remote)

    assertEquals("Jaiye Sajana", wrapper.mediaMetadata.title.toString())
    assertEquals("remote-b", wrapper.currentMediaItem?.mediaId)
    assertTrue(wrapper.isPlaying)
    assertEquals(42_000L, wrapper.currentPosition)
    assertTrue(wrapper.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))

    wrapper.pause()
    wrapper.seekToNext()
    wrapper.seekTo(12_345L)
    assertEquals(1, remote.pauseCalls)
    assertEquals(1, remote.nextCalls)
    assertEquals(12_345L, remote.seekPos)

    remote.isActive = false
    assertEquals("Local Gehra Hua", wrapper.mediaMetadata.title.toString())
    assertEquals("local-a", wrapper.currentMediaItem?.mediaId)
    assertFalse(wrapper.isPlaying)
  }

  @Test
  fun musicServiceConstructorDoesNotTouchApplicationContextBeforeAttachBaseContext() {
    MusicService()
  }
}
