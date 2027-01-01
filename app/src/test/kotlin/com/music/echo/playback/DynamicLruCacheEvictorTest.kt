package com.music.echo.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test

@UnstableApi
class DynamicLruCacheEvictorTest {
  @Test
  fun applyNowEvictsDownToUpdatedMaxBytes() {
    val evictor =
      DynamicLruCacheEvictor(maxBytes = 10_000L, headBytes = 100L, headBudgetBytes = 500L)
    val removed = mutableListOf<CacheSpan>()
    lateinit var cache: Cache
    cache =
      Proxy.newProxyInstance(
        Cache::class.java.classLoader,
        arrayOf(Cache::class.java),
      ) { _, method, args ->
        if (method.name == "removeSpan") {
          val span = args[0] as CacheSpan
          removed += span
          evictor.onSpanRemoved(cache, span)
          null
        } else {
          null
        }
      } as Cache

    val span1 = CacheSpan("song1", 200L, 4_000L, 100L, null)
    val span2 = CacheSpan("song2", 200L, 4_000L, 200L, null)

    evictor.onSpanAdded(cache, span1)
    evictor.onSpanAdded(cache, span2)

    evictor.maxBytes = 4_500L
    evictor.applyNow(cache)

    assertEquals(listOf(span1), removed)
  }
}
