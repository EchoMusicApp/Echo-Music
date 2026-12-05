package echo.music.iad1tya.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YoutubeCacheQualityTest {
  @Test
  fun sameTierKeepsCachedBytes() {
    assertFalse(MusicService.isYoutubeCacheStale("HIGH", "HIGH"))
  }

  @Test
  fun changedTierDropsCachedBytes() {
    assertTrue(MusicService.isYoutubeCacheStale("LOW", "HIGH"))
    assertTrue(MusicService.isYoutubeCacheStale("HIGH", "LOW"))
  }

  @Test
  fun bytesCachedBeforeTheTierWasRecordedAreKept() {
    assertFalse(MusicService.isYoutubeCacheStale(null, "HIGH"))
  }
}
