package echo.music.iad1tya.playback.mix

import echo.music.iad1tya.playback.crossfade.AutomixPlanner
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The loops (outgoing, held player; incoming, looped source) and the kill EQ. */
class MixLoopTest {

  private val rate = 48_000

  /** Mono "song" whose every frame is its own index (scaled), to see what plays where. */
  private fun ramp(frames: Int) = FloatArray(frames) { it / 1e6f }

  private fun source(x: FloatArray, from: Long, channels: Int = 1) =
    object : PcmSource {
      var pos = from
      override fun read(dst: FloatArray, maxFrames: Int): Int {
        val n = minOf(maxFrames, 700, (x.size / channels - pos).toInt())
        if (n <= 0) return 0
        System.arraycopy(x, (pos * channels).toInt(), dst, 0, n * channels)
        pos += n
        return n
      }
    }

  @Test
  fun aLoopedSourcePlaysItsLastFramesAgainThenGoesOn() {
    val x = ramp(10_000)
    val s = LoopingSource(source(x, 0), 1, 0, 4_000, listOf(1_000 to 2))
    val buf = FloatArray(12_000)
    var done = 0
    while (done < 12_000) {
      val tmp = FloatArray(333)
      val got = s.read(tmp, minOf(333, 12_000 - done))
      if (got <= 0) break
      System.arraycopy(tmp, 0, buf, done, got)
      done += got
    }
    assertEquals(12_000, done)
    assertEquals(2_000L, s.extraFrames)
    // Up to the loop end, the song.
    assertEquals(3_999 / 1e6f, buf[3_999], 1e-9f)
    // Each repeat: the last 1000 frames before 4000 (past its short seam).
    for (r in 0 until 2) for (k in 300 until 1_000) assertEquals("repeat $r frame $k", (3_000 + k) / 1e6f, buf[4_000 + r * 1_000 + k], 1e-9f)
    // Then the song goes on from 4000.
    for (k in 0 until 2_000) assertEquals((4_000 + k) / 1e6f, buf[6_000 + k], 1e-9f)
    assertEquals(3_500L, s.toSongFrame(4_500))
    assertEquals(3_200L, s.toSongFrame(5_200))
    assertEquals(4_100L, s.toSongFrame(6_100))
  }

  @Test
  fun anOutgoingLoopHoldsThePlayerForExactlyItsLength() {
    val a = FloatArray(rate * 20 * 2) { i -> (0.3 * sin(2 * PI * 220 * (i / 2) / rate)).toFloat() }
    val b = FloatArray(rate * 20 * 2) { i -> (0.3 * sin(2 * PI * 330 * (i / 2) / rate)).toFloat() }
    val beatMs = 500.0
    val plan =
      AutomixPlanner.Plan(
        style = AutomixPlanner.Style.LOOP_ROLL,
        triggerMs = 4_000,
        incomingStartMs = 0,
        overlapMs = 4_000,
        bassSwapAt = 1f,
        beatFraction = 1f / 8,
        filters = true,
        outLoop =
          AutomixPlanner.Loop(
            6_000.0,
            listOf(AutomixPlanner.Loop.Piece(beatMs, 2), AutomixPlanner.Loop.Piece(beatMs / 2, 2), AutomixPlanner.Loop.Piece(beatMs / 4, 2), AutomixPlanner.Loop.Piece(beatMs / 8, 4)),
          ),
      )
    val e = MixEngine(rate)
    e.arm("a", "b", plan, source(b, 0, 2), null, 0, plan.overlapMs)
    var f = 0
    var produced = 0L
    var heldFrames = 0L
    var sawHold = false
    while (!e.handoverDue && f < a.size / 2) {
      if (e.holdingPlayer) {
        sawHold = true
        val x = e.processHeld(480)
        heldFrames += x.size / 2
        produced += x.size / 2
        continue
      }
      val n = minOf(1_000, a.size / 2 - f)
      produced += e.processOutgoing(a.copyOfRange(f * 2, (f + n) * 2), n, f.toLong()).size / 2
      f += n
    }
    assertTrue(sawHold)
    assertFalse(e.holdingPlayer)
    // The roll is one bar (2000 ms) more output than the player gave.
    assertEquals(f.toLong() + rate * 2, produced)
    assertTrue(e.note, e.note.contains("outgoing loop played (2000 ms)"))
    assertTrue(e.handoverDue)
  }

  private fun rms(x: FloatArray, from: Int, to: Int): Double {
    var s = 0.0
    for (i in from until to) s += x[i].toDouble() * x[i]
    return sqrt(s / (to - from))
  }

  private fun through(strip: ChannelStrip, hz: Double): Pair<Double, Double> {
    val n = rate
    val x = FloatArray(n) { (0.5 * sin(2 * PI * hz * it / rate)).toFloat() }
    val y = FloatArray(n)
    strip.processAdd(x, 0, y, 0, n)
    return rms(x, n / 2, n) to rms(y, n / 2, n)
  }

  @Test
  fun theKillEqTakesTheBassAwayAndLeavesTheRest() {
    fun strip(cut: Float) = ChannelStrip(rate, 1).apply { gain = 1f; bassCut = cut; snap() }
    val (inLow, outLow) = through(strip(1f), 50.0)
    assertTrue("50 Hz: $outLow of $inLow", outLow < inLow * 0.05)
    val (inMid, outMid) = through(strip(1f), 1_000.0)
    assertTrue("1 kHz: $outMid of $inMid", abs(outMid / inMid - 1) < 0.1)
    val (inHi, outHi) = through(strip(1f), 8_000.0)
    assertTrue("8 kHz: $outHi of $inHi", abs(outHi / inHi - 1) < 0.1)
  }

  @Test
  fun anOpenEqIsTheSongItself() {
    val strip = ChannelStrip(rate, 1).apply { gain = 1f; snap() }
    val x = FloatArray(4_800) { (0.5 * sin(2 * PI * 97 * it / rate) + 0.2 * sin(2 * PI * 3_100 * it / rate)).toFloat() }
    val y = FloatArray(x.size)
    strip.processAdd(x, 0, y, 0, x.size)
    for (i in x.indices) assertEquals(x[i], y[i], 1e-6f)
  }
}
