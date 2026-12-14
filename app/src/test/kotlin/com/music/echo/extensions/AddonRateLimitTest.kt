package com.music.echo.extensions

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * A host that answered 429/503 is left alone for a while: asking again only keeps it pacing, and
 * the song plays from YouTube meanwhile instead of failing.
 */
@RunWith(RobolectricTestRunner::class)
class AddonRateLimitTest {
  private val manager = ExtensionManager(RuntimeEnvironment.getApplication())

  @Test
  fun aPacedHostIsLeftAloneForTheCooldown() {
    assertFalse(manager.isPacing(now = 1_000L))
    manager.noteRateLimit(429, now = 1_000L)
    assertTrue(manager.isPacing(now = 1_500L))
    // The window closes by itself: lossless is tried again later.
    assertFalse(manager.isPacing(now = 1_000L + 2 * 60_000L + 1L))
  }
}
