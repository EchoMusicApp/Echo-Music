package echo.music.iad1tya.playback.mix

import echo.music.iad1tya.playback.audio.MonoPcm
import echo.music.iad1tya.playback.audio.VocalDetector
import echo.music.iad1tya.playback.crossfade.AutomixPlanner
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10
import kotlin.math.sin

/** The outgoing song leaves as the next one arrives, not by the clock. */
class LevelTest {
  private val rate = 48_000

  /** A steady chord (no beat to lock to), at [db], and 24 dB under it before [quietMs] and in [pause]. */
  private fun song(seconds: Int, hz: Double, db: Double, quietMs: Int = 0, pause: IntRange = IntRange.EMPTY) = FloatArray(seconds * rate * 2) { i ->
    val k = i / 2
    val g = Math.pow(10.0, (db - if (k < quietMs * (rate / 1000) || k / (rate / 1000) in pause) 24.0 else 0.0) / 20)
    (g * (sin(2 * Math.PI * hz * k / rate) + sin(2 * Math.PI * hz * 2.51 * k / rate)) / 2).toFloat()
  }

  private val before = BlendRenderer.voices

  @After
  fun back() {
    BlendRenderer.voices = before
  }

  /** [outLine], [inLine]: a line of each song, in ms of the blend (the detector is asked for the outgoing song first). */
  private fun render(quietMs: Int, outLine: LongRange? = null, inLine: LongRange? = null, pause: IntRange = IntRange.EMPTY): RenderedBlend {
    var asked = 0
    BlendRenderer.voices = {
      asked = 0
      object : VocalDetector {
        // What the renderer takes off a voice's edges is put back.
        override fun vocals(pcm: MonoPcm, shouldCancel: () -> Boolean, stopAfterFirstLongMs: Long, breaths: MutableList<Long>?): List<LongRange> =
          listOfNotNull(if (asked++ == 0) outLine else inLine).map { (it.first + 120)..(it.last + 150) }
      }
    }
    val plan = AutomixPlanner.Plan(
      style = AutomixPlanner.Style.SMOOTH, triggerMs = 20_000, incomingStartMs = 0, overlapMs = 16_000,
      incomingSpeed = 1f, restoreMs = 0, bassSwapAt = 0.5f, beatFraction = 1f / 32, underwater = true, reason = "test",
    )
    return BlendRenderer.render(BlendSources(song(60, 330.0, -12.0), 0, song(60, 390.0, -12.0, quietMs, pause), 0, rate), plan, null, 60_000)!!
  }

  /** The lowest second of the blend from [from] to [to] ms in, dB. */
  private fun lowest(r: RenderedBlend, from: Int = 0, to: Int = 16_000): Double =
    (r.triggerIndex + from * (rate / 1000)..r.triggerIndex + (to - 1_000) * (rate / 1000) step rate / 4).minOf { a ->
      var e = 0.0
      for (i in a * 2 until (a + rate) * 2) e += r.pcm[i] * r.pcm[i]
      10 * log10(e / (rate * 2) + 1e-12)
    }

  @Test
  fun heldUpWhileTheNextSongIsStillQuiet() {
    // The next song comes in for good 4 s after the switch; each song alone: -18 dB.
    val r = render(12_000)
    assertTrue(r.report, "until the next one is there" in r.report)
    assertTrue("${lowest(r)}", lowest(r) > -24.0)
  }

  @Test
  fun itsNextVerseIsNotHeldUp() {
    val r = render(12_000, outLine = 9_500L..15_000L)
    assertTrue("${lowest(r, 9_700, 11_800)}", lowest(r, 9_700, 11_800) < -23.0)
  }

  @Test
  fun aLastLineJustOverTheSwitchIsHeardOut() {
    val plain = render(0)
    val r = render(0, outLine = 5_000L..9_200L)
    assertTrue(r.report, "to the end of its last line" in r.report)
    assertTrue("${lowest(r, 8_100, 9_200)} against ${lowest(plain, 8_100, 9_200)}", lowest(r, 8_100, 9_200) > lowest(plain, 8_100, 9_200) + 0.5)
    // Not over the next song's own voice.
    assertFalse("last line" in render(0, outLine = 5_000L..9_200L, inLine = 8_000L..12_000L).report)
  }

  @Test
  fun openedForAFirstLineBeforeTheSwitch() {
    assertTrue("for its first line" in render(0, inLine = 6_500L..12_000L).report)
    // Not while the outgoing song still sings.
    assertFalse("for its first line" in render(0, outLine = 2_000L..7_900L, inLine = 6_500L..12_000L).report)
  }

  @Test
  fun theNextSongsOwnPauseIsLeftToIt() {
    // Two seconds of rest, well after the switch: the outgoing song does not come back up in them.
    val r = render(0, pause = 12_000..14_000)
    assertFalse(r.report, "held up" in r.report)
  }

  @Test
  fun leftAloneWhenNothingIsMissing() {
    val r = render(0)
    assertFalse(r.report, "held up" in r.report || "the next song up" in r.report)
  }

  /** The next song sings over a bare opening, as loud as the one before but for the bass: that one's goes on till there is another. */
  @Test
  fun theBassIsKeptUntilTheNextSongHasOne() {
    BlendRenderer.voices = {
      object : VocalDetector {
        override fun vocals(pcm: MonoPcm, shouldCancel: () -> Boolean, stopAfterFirstLongMs: Long, breaths: MutableList<Long>?): List<LongRange> = emptyList()
      }
    }
    fun withBass(x: FloatArray, from: Int) = x.also { for (i in it.indices) if (i / 2 >= from * rate) it[i] += (0.3 * sin(2 * Math.PI * 55 * (i / 2) / rate)).toFloat() }
    fun low(r: RenderedBlend, from: Int, to: Int): Double {
      var y = 0.0
      var e = 0.0
      val a = r.triggerIndex + from * (rate / 1000)
      val b = r.triggerIndex + to * (rate / 1000)
      for (k in a until b) { y += (r.pcm[k * 2] - y) * 0.01; e += y * y }
      return 10 * log10(e / (b - a) + 1e-12)
    }
    val base = AutomixPlanner.Plan(
      style = AutomixPlanner.Style.SMOOTH, triggerMs = 20_000, incomingStartMs = 0, overlapMs = 16_000,
      incomingSpeed = 1f, restoreMs = 0, bassSwapAt = 0.5f, beatFraction = 1f / 32, underwater = true, reason = "test",
    )
    fun play(plan: AutomixPlanner.Plan) = BlendRenderer.render(BlendSources(withBass(song(60, 330.0, -12.0), 0), 0, withBass(song(60, 390.0, -12.0), 12), 0, rate), plan, null, 60_000)!!
    val r = play(base)
    assertTrue(r.report, "its bass kept" in r.report)
    val whole = low(r, -4_000, 0)
    assertTrue("$whole ${low(r, 9_000, 11_300)}", low(r, 9_000, 11_300) > whole - 3)
    // Two beats that clash are not laid over each other.
    assertFalse("its bass kept" in play(base.copy(clashes = true)).report)
  }
}
