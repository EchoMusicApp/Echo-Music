package com.music.echo.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer
import org.robolectric.RuntimeEnvironment
import echo.music.iad1tya.playback.SessionArtworkPlayer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the car shows under the title: the artist, then "Lossless" and "Mix" when they apply. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class CarTagsTest {

  private fun session(tags: String?): SessionArtworkPlayer {
    val context = RuntimeEnvironment.getApplication()
    val player = ExoPlayer.Builder(context).build()
    player.setMediaItem(
      MediaItem.Builder()
        .setMediaId("a")
        .setUri("https://example.com/a.mp3")
        .setMediaMetadata(MediaMetadata.Builder().setTitle("Spie").setArtist("Shiva").build())
        .build(),
    )
    return SessionArtworkPlayer(context, player, carTags = { tags })
  }

  @Test
  fun theTagsFollowTheArtist() {
    assertEquals("Shiva · Lossless · Mix", session("Lossless · Mix").mediaMetadata.artist.toString())
  }

  @Test
  fun noTagsLeaveTheArtistAlone() {
    assertEquals("Shiva", session(null).mediaMetadata.artist.toString())
    assertEquals("Shiva", session("").mediaMetadata.artist.toString())
  }
}
