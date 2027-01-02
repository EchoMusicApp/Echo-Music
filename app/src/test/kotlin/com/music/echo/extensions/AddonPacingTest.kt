package com.music.echo.extensions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cooldown is kept per host. A host that answers 429/503 is skipped until its window closes, and
 * the add-ons on other hosts keep answering, which is the difference between one slow provider and a
 * dead feature.
 */
class AddonPacingTest {
  private var now = 0L
  private val pacing = AddonPacing(cooldownMs = 2 * 60_000L) { now }

  @Test
  fun aHostIsPacedForItsCooldownAndNoLonger() {
    pacing.noteRateLimit("a.example", now = 1_000L)

    assertTrue(pacing.isPacing("a.example", now = 1_500L))
    assertTrue(pacing.isPacing("a.example", now = 1_000L + 2 * 60_000L - 1))
    assertFalse(pacing.isPacing("a.example", now = 1_000L + 2 * 60_000L))
  }

  @Test
  fun oneHostPacingLeavesAnotherHostAlone() {
    pacing.noteRateLimit("paced.example", now = 1_000L)

    assertTrue(pacing.isPacing("paced.example", now = 1_500L))
    assertFalse(pacing.isPacing("healthy.example", now = 1_500L))
  }

  @Test
  fun anUnpacedHostNeverReportsPacing() {
    assertFalse(pacing.isPacing("never.example", now = 1_000L))
    assertFalse(pacing.anyPacing(now = 1_000L))
  }

  @Test
  fun anyPacingSeesAHostUntilItsWindowCloses() {
    pacing.noteRateLimit("a.example", now = 1_000L)

    assertTrue(pacing.anyPacing(now = 1_500L))
    assertFalse(pacing.anyPacing(now = 1_000L + 2 * 60_000L))
  }

  @Test
  fun theCooldownIsKeptAgainstTheHostOfTheUrl() {
    assertEquals("addon.example", pacingHostOf("https://Addon.Example/search?q=a"))
    assertEquals("addon.example", pacingHostOf("https://addon.example:8443/stream/x?quality=LOSSLESS"))
  }

  @Test
  fun anUnparseableUrlKeepsItsOwnRecord() {
    assertEquals("not a url", pacingHostOf("not a url"))
  }
}
