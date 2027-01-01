package echo.music.iad1tya.playback

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.DefaultContentMetadata
import java.lang.reflect.Proxy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class DownloadUtilCacheGuardTest {
  private fun fakeCache(entries: Map<String, String>, length: Long = C.LENGTH_UNSET.toLong()): Cache {
    val map = entries.mapValues { it.value.toByteArray(Charsets.UTF_8) }.toMutableMap()
    if (length > 0L) {
      val buf = java.nio.ByteBuffer.allocate(8).putLong(length).array()
      map[ContentMetadata.KEY_CONTENT_LENGTH] = buf
    }
    val metadata = DefaultContentMetadata(map)
    return Proxy.newProxyInstance(
      Cache::class.java.classLoader,
      arrayOf(Cache::class.java),
    ) { _, method, _ ->
      if (method.name == "getContentMetadata") metadata else null
    } as Cache
  }

  @Test
  fun rejectsAddonAndUntaggedPlayerCache() {
    val addonCache = fakeCache(mapOf(MusicService.CACHE_SOURCE_KEY to "addon"), 5_000_000L)
    val untaggedCache = fakeCache(emptyMap(), 5_000_000L)

    assertFalse(DownloadUtil.canReusePlayerCache(addonCache, "song1", 5_000_000L))
    assertFalse(DownloadUtil.canReusePlayerCache(untaggedCache, "song1", 5_000_000L))
  }

  @Test
  fun rejectsMismatchedOrUnknownContentLengthAndAcceptsMatchingYoutubeCache() {
    val ytCache = fakeCache(mapOf(MusicService.CACHE_SOURCE_KEY to MusicService.CACHE_SOURCE_YOUTUBE), 3_000_000L)
    val unknownLenCache = fakeCache(mapOf(MusicService.CACHE_SOURCE_KEY to MusicService.CACHE_SOURCE_YOUTUBE))

    assertFalse(DownloadUtil.canReusePlayerCache(ytCache, "song1", 5_000_000L))
    assertFalse(DownloadUtil.canReusePlayerCache(ytCache, "song1", -1L))
    assertFalse(DownloadUtil.canReusePlayerCache(unknownLenCache, "song1", 3_000_000L))
    assertTrue(DownloadUtil.canReusePlayerCache(ytCache, "song1", 3_000_000L))
  }
}
