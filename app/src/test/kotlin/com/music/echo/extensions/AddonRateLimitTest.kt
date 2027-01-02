package com.music.echo.extensions

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * A host that answered 429/503 is left alone for a while: asking again only keeps it pacing, and the
 * song plays from YouTube meanwhile instead of failing. The record is per host, so one add-on backing
 * off does not pause a healthy provider.
 */
@RunWith(RobolectricTestRunner::class)
class AddonRateLimitTest {
  private val manager = ExtensionManager(RuntimeEnvironment.getApplication())

  @Test
  fun aPacedHostIsLeftAloneForTheCooldown() {
    val url = "https://addon.example/search?q=x"

    assertFalse(manager.isPacing(url, now = 1_000L))
    manager.noteRateLimit(url, 429, now = 1_000L)
    assertTrue(manager.isPacing(url, now = 1_500L))
    // The window closes by itself: lossless is tried again later.
    assertFalse(manager.isPacing(url, now = 1_000L + 2 * 60_000L + 1L))
  }

  @Test
  fun aSecondHostIsNotPacedByTheFirst() {
    val paced = "https://paced.example/search?q=x"
    val healthy = "https://healthy.example/search?q=x"

    manager.noteRateLimit(paced, 503, now = 1_000L)

    assertTrue(manager.isPacing(paced, now = 1_500L))
    assertFalse(manager.isPacing(healthy, now = 1_500L))
    assertTrue(manager.isAnyHostPacing(now = 1_500L))
  }
}
