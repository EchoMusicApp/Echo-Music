package echo.music.iad1tya.playback.mix

import echo.music.iad1tya.playback.audio.SongStructure
import echo.music.iad1tya.playback.crossfade.AutomixPlanner
import echo.music.iad1tya.playback.crossfade.AutomixPlanner.Track
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/** The long mix in stages: the same switch as the usual blend, more bars before it. */
class LongMixTest {
  private val rate = 48_000

  @After
  fun off() {
    AutomixPlanner.longMixes = false
  }

  private fun song(bpm: Float, key: Int, firstVocal: Long, lastVocal: Long, durationMs: Long = 200_000) =
    Track(
      bpm = bpm, confidence = 0.95f, firstBeatOffsetMs = 0, durationMs = durationMs, downbeatOffsetMs = 0,
      headAnchorMs = 0, tailAnchorMs = 0, firstSoundMs = 0, lastSoundMs = durationMs - 500,
      firstVocalMs = firstVocal, lastVocalMs = lastVocal, keyPitchClass = key, keyIsMinor = true,
    )

  private fun plan(a: Track, b: Track) = AutomixPlanner.plan(a, b, positionMs = 60_000, fadeMs = 8_000, tailRoomMs = 7_000)!!

  private fun landOut(p: AutomixPlanner.Plan) = p.triggerMs + p.bassSwapAt.toDouble() * p.overlapMs

  private val out = song(90f, 9, 10_000, 182_000, durationMs = 206_000)

  @Test
  fun itLandsWhereTheUsualBlendDoesAndLastsLonger() {
    for (voice in listOf(5_400L, 8_100L, 10_700L, 21_400L)) {
      val next = song(91f, 4, voice, 190_000)
      AutomixPlanner.longMixes = false
      val usual = plan(out, next)
      AutomixPlanner.longMixes = true
      val long = plan(out, next)
      val st = long.staged
      assertNotNull("$voice: ${usual.reason}", st)
      assertEquals(usual.reason, landOut(usual), landOut(long), 30.0)
      assertTrue(long.reason, long.bassSwapAt * long.overlapMs > usual.bassSwapAt * usual.overlapMs + 1_000)
      assertEquals("the plan it falls back on", usual.copy(outGrid = null, inGrid = null), st!!.base)
      // On whole bars, the loop's too, and never into the next song's voice.
      val bar = 4 * out.periodMs
      assertEquals(0.0, abs(long.bassSwapAt * long.overlapMs / bar - Math.round(long.bassSwapAt * long.overlapMs / bar)), 0.02)
      assertTrue(long.reason, st.inStartMs >= -1 && st.inStartMs + st.loopMs <= voice + next.periodMs)
    }
  }

  /** Two club tracks: the next one's intro whole under the outgoing one, the switch on its drop. */
  @Test
  fun clubTracksMeetOnTheDrop() {
    fun club(key: Int, dropBar: Int, lastDropBar: Int): Track {
      val bar = 2_000L
      fun sec(k: SongStructure.Kind, a: Int, b: Int, e: Int) = SongStructure.Section(a * bar, b * bar, k, e)
      return Track(
        bpm = 120f, confidence = 1f, firstBeatOffsetMs = 0, durationMs = 128 * bar, downbeatOffsetMs = 0, headAnchorMs = 0, tailAnchorMs = 0,
        firstSoundMs = 0, lastSoundMs = 128 * bar - 100, keyPitchClass = key, keyIsMinor = true, drumsInMs = 0,
        sections = listOf(sec(SongStructure.Kind.INTRO, 0, dropBar, 40), sec(SongStructure.Kind.DROP, dropBar, 60, 95), sec(SongStructure.Kind.BREAKDOWN, 60, lastDropBar, 50),
          sec(SongStructure.Kind.DROP, lastDropBar, lastDropBar + 16, 95), sec(SongStructure.Kind.OUTRO, lastDropBar + 16, 128, 45)),
      )
    }
    AutomixPlanner.longMixes = true
    val far = plan(club(9, 16, 80), club(4, 16, 80))
    assertTrue(far.reason, far.staged != null)
    assertEquals(far.reason, 32_000.0, far.staged!!.landInMs, 1.0)
    assertEquals(far.reason, 0, far.staged!!.repeats)
    assertEquals(far.reason, 32_000.0, far.bassSwapAt.toDouble() * far.overlapMs, 20.0)
  }

  @Test
  fun songsThatDoNotGoTogetherKeepTheUsualBlend() {
    val far = song(95f, 4, 10_700, 190_000)
    val clash = song(91f, 3, 10_700, 190_000)
    val atOnce = song(91f, 4, 300, 190_000)
    // And a song that ends too soon after the switch for the player to be moved in time.
    val short = song(90f, 9, 10_000, 182_000, durationMs = 188_000)
    for ((a, next) in listOf(out to far, out to clash, out to atOnce, short to song(91f, 4, 10_700, 190_000))) {
      AutomixPlanner.longMixes = false
      val usual = plan(a, next)
      AutomixPlanner.longMixes = true
      assertEquals(usual, plan(a, next))
    }
  }

  @Test
  fun oneBassAtATimeAndTheNextSongWholeOnTheSwitch() {
    AutomixPlanner.longMixes = true
    val p = plan(out, song(91f, 4, 21_400, 190_000))
    for (bassAt in listOf(p.staged!!.bassAt, p.bassSwapAt / 2)) {
      val q = p.copy(staged = p.staged!!.copy(bassAt = bassAt))
      for (i in 0..2_000) {
        val m = AutomixPlanner.mixAt(q, i / 2_000f)
        val a = m.outGain * (1 - m.outBassCut)
        val b = m.inGain * (1 - m.inBassCut)
        assertTrue("at $i: $a $b", a + b <= 1.1f)
        assertTrue("at $i: $m", m.outGain > 0.6f || m.inGain > 0.6f)
      }
      val after = AutomixPlanner.mixAt(q, q.bassSwapAt + q.staged!!.bar / 30)
      assertTrue("$after", after.inGain > 0.99f && after.inBassCut == 0f && after.inHighPass == 0f && after.inMidCut < 0.01f)
      assertEquals(0f, AutomixPlanner.mixAt(q, 1f).outGain, 0.01f)
      assertTrue(AutomixPlanner.mixAt(q, 0f).inGain < 0.01f)
    }
  }

  /** Into a quieter part: no step at the switch, the outgoing song's bass already gone on it. */
  @Test
  fun givesWayLittleByLittleIntoAQuieterPart() {
    AutomixPlanner.longMixes = true
    val p = plan(out, song(91f, 4, 21_400, 190_000))
    for (dance in listOf(true, false)) {
      val q = p.copy(staged = p.staged!!.copy(easeBars = 4, easeCut = 0.3f, dance = dance))
      var last = AutomixPlanner.mixAt(q, 0f)
      for (i in 1..2_000) {
        val m = AutomixPlanner.mixAt(q, i / 2_000f)
        assertTrue("at $i: $m", m.outGain * (1 - m.outBassCut) + m.inGain * (1 - m.inBassCut) <= 1.1f)
        assertTrue("at $i: $m after $last", abs(m.outGain - last.outGain) < 0.02f && abs(m.inGain - last.inGain) < 0.02f)
        last = m
      }
      val on = AutomixPlanner.mixAt(q, q.bassSwapAt)
      assertTrue("$on", on.outBassCut > 0.99f && on.inBassCut < 0.01f && on.inGain > 0.99f && on.inHighPass < 0.01f)
      assertEquals(0f, last.outGain, 0.01f)
    }
  }

  /** Kicks every [beatMs], the k-th [k] apart in pitch so each bar can be told from the others. */
  private fun kicks(fromMs: Double, lenMs: Double, beatMs: Double): FloatArray {
    val x = FloatArray((lenMs * rate / 1000).toInt() * 2)
    var b = Math.ceil(fromMs / beatMs).toInt()
    while (b * beatMs < fromMs + lenMs) {
      val at = ((b * beatMs - fromMs) * rate / 1000).toInt()
      val hz = if (b % 4 == 0) 90.0 else 60.0
      for (i in 0 until 6_000) {
        if ((at + i) * 2 + 1 >= x.size) break
        val v = (0.7 * exp(-i / 1_500.0) * sin(2 * PI * hz * i / rate)).toFloat()
        x[(at + i) * 2] += v
        x[(at + i) * 2 + 1] += v
      }
      b++
    }
    return x
  }

  private fun attacks(x: FloatArray): List<Double> {
    val at = ArrayList<Double>()
    var i = 0
    while (i < x.size / 2) {
      if (abs(x[i * 2]) > 0.05f) {
        at += i * 1000.0 / rate
        i += rate / 5
      } else i++
    }
    return at
  }

  @Test
  fun theLoopedOpeningKeepsTheBeatAndTheSongsOwnTimeAfterIt() {
    val inc = kicks(1_000.0, 30_000.0, 500.0)
    val src = BlendSources(FloatArray(rate * 2), 0, inc, rate.toLong(), rate)
    // On the grid, and with the loop read 7 ms too long: its end is put on its beginning.
    for (off in listOf(0.0, 7.0)) {
      val base = plan(out, song(91f, 4, 21_400, 190_000))
      val st = AutomixPlanner.Staged(base, 2_000.0 - 20, 4_000.0 + off, 2, 0.1f, 0.5f, 4, false, 6_000.0)
      val notes = ArrayList<String>()
      val (looped, extra) = BlendRenderer.loopedOpening(src, st) { notes += it }!!
      assertEquals("$notes", 8_000.0, extra * 1000.0 / rate, 2.0)
      val gaps = attacks(looped.inc).zipWithNext { a, b -> b - a }
      assertTrue("$notes $gaps", gaps.all { abs(it - 500) < 1.6 })
      // Frame for frame the song itself after the loop, at its own times.
      for (ms in listOf(8_300, 20_000)) for (k in 0 until 2_000 step 7) {
        val f = ms * rate / 1000 + k
        assertEquals(src.inc[(f - src.incStartFrame.toInt()) * 2], looped.inc[(f - looped.incStartFrame.toInt()) * 2], 0f)
      }
    }
    assertNull(BlendRenderer.loopedOpening(src, AutomixPlanner.Staged(plan(out, out), 28_000.0, 8_000.0, 2, 0.1f, 0.5f, 4, false, 6_000.0)) {})
  }
}
