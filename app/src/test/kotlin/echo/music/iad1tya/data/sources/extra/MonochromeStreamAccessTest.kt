package echo.music.iad1tya.data.sources.extra

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Monochrome's stream endpoint started answering `401 {"error":"SESSION_REQUIRED"}` in December
 * 2026 while its search stayed open, so the source looked healthy and played nothing. These cover
 * the probe classification, the status line the settings screen shows, and the gate that keeps the
 * dead source from being probed on every song.
 */
class MonochromeStreamAccessTest {
  @Test
  fun servedAudioIsAvailable() {
    assertEquals(MonochromeStreamAccess.Available, classifyMonochromeProbe(200))
    assertEquals(MonochromeStreamAccess.Available, classifyMonochromeProbe(206))
  }

  @Test
  fun sessionGateIsRecognised() {
    assertEquals(MonochromeStreamAccess.SessionRequired, classifyMonochromeProbe(401))
    assertEquals(MonochromeStreamAccess.SessionRequired, classifyMonochromeProbe(403))
  }

  @Test
  fun otherAnswersAreUnreachable() {
    assertEquals(MonochromeStreamAccess.Unreachable, classifyMonochromeProbe(404))
    assertEquals(MonochromeStreamAccess.Unreachable, classifyMonochromeProbe(503))
    assertEquals(MonochromeStreamAccess.Unreachable, classifyMonochromeProbe(null))
  }

  @Test
  fun aSessionGateSkipsTheSourceForAWhile() {
    val gate = MonochromeStreamGate(windowMs = 600_000L)
    val now = 1_000_000L
    assertTrue(gate.isOpen(now))

    gate.record(MonochromeStreamAccess.SessionRequired, now)
    assertFalse(gate.isOpen(now))
    assertFalse(gate.isOpen(now + 599_999L))
    assertTrue(gate.isOpen(now + 600_000L))
  }

  @Test
  fun aProbeThatServesAudioReopensTheSource() {
    val gate = MonochromeStreamGate(windowMs = 600_000L)
    val now = 2_000_000L
    gate.record(MonochromeStreamAccess.SessionRequired, now)
    gate.record(MonochromeStreamAccess.Available, now + 1_000L)

    assertTrue(gate.isOpen(now + 2_000L))
  }

  @Test
  fun theProbeResultCarriesTheStatusItSaw() {
    val result = MonochromeProbeResult(MonochromeStreamAccess.SessionRequired, 401)

    assertEquals(MonochromeStreamAccess.SessionRequired, result.access)
    assertEquals(401, result.httpCode ?: 0)
  }
}
