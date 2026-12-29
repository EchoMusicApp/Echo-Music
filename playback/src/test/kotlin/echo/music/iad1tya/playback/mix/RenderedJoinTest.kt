package echo.music.iad1tya.playback.mix

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The end of a mix: the player's own audio of the next song joined to the render. */
class RenderedJoinTest {
  private val rate = 48_000

  /** A slow sweep with noise: no two places alike, and any jump in it shows. */
  private fun song(seconds: Int): FloatArray {
    var s = 7L
    return FloatArray(rate * seconds * 2) {
      s = s * 6364136223846793005L + 1442695040888963407L
      ((s ushr 40).toInt() % 2001 - 1000) / 4000f
    }
  }

  private val level = 0.4f
  private val next = song(20)

  /** A render whose blend is over at 2 s, the next song alone after it, from its frame 0. */
  private fun blend(frames: Int = rate * 12) =
    RenderedBlend(
      pcm = FloatArray(frames * 2) { next[it] * level },
      rate = rate,
      outStartFrame = 0,
      rawFrames = rate,
      triggerIndex = rate,
      blendEndIndex = rate * 2,
      incIndexOffset = 0,
      incTail = next.copyOfRange(0, rate * 14 * 2),
      incTailStartFrame = 0,
      synced = true,
      stretch = 1.0,
      residualsMs = DoubleArray(0),
      bothAudibleFrames = 0,
      checkOut = null,
      checkIn = null,
      beatMs = 500.0,
      report = "",
      nextLevel = level,
    )

  /**
   * Plays the render past its blend, then hands it the player's audio from [leadMs] after its place,
   * its first [badMs] wrong as a decoder gives them after a seek. Returns the whole output.
   */
  private fun handOver(leadMs: Int, badMs: Int, starving: Boolean, render: RenderedBlend = blend()): Pair<FloatArray, RenderedMix> {
    val mix = RenderedMix(render, 2)
    val out = ArrayList<FloatArray>()
    val block = 960
    var f = 0
    while (mix.state != MixEngine.State.READY) {
      out += mix.processOutgoing(FloatArray(block * 2) { i -> render.pcm[f * 2 + i] }, block, f.toLong())
      f += block
    }
    mix.switchToNext()
    val from = mix.position + rate * leadMs / 1000
    var p = from
    var blocks = 0
    while (mix.state != MixEngine.State.DONE && blocks++ < 400) {
      val x = FloatArray(block * 2) { i ->
        val early = p + i / 2 < from + rate * badMs / 1000
        next[p * 2 + i] * level * if (early) 0.2f else 1f
      }
      out += mix.processIncoming(x, block, p.toLong(), starving)
      p += block
    }
    return out.reduce { a, b -> a + b } to mix
  }

  private fun assertSeamless(out: FloatArray, mix: RenderedMix) {
    assertEquals(mix.note, MixEngine.State.DONE, mix.state)
    for (i in rate * 2 until out.size) {
      assertEquals("sample ${i / 2} (${mix.note})", next[i] * level, out[i], 2e-3f)
    }
  }

  @Test
  fun aDecoderStillSettlingIsNeverHeard() {
    val (out, mix) = handOver(leadMs = 150, badMs = 100, starving = false)
    assertSeamless(out, mix)
  }

  @Test
  fun theOutputGoesOnWithoutAGapWhileItWaits() {
    val (out, mix) = handOver(leadMs = 150, badMs = 100, starving = true)
    assertSeamless(out, mix)
  }

  @Test
  fun aPlayerThatLandedBehindCatchesUp() {
    val (out, mix) = handOver(leadMs = -700, badMs = 100, starving = false)
    assertSeamless(out, mix)
  }

  /** The outgoing song ends under the blend: the player leaves it 3 s before the blend is over (or before it starts), and is joined after it. */
  @Test
  fun aPlayerMovedDuringTheBlendIsJoinedAfterIt() {
    for (starving in listOf(false, true)) for (movedAt in listOf(rate * 2, rate * 8 / 10)) {
      val render = blend().let {
        RenderedBlend(
          it.pcm, it.rate, it.outStartFrame, it.rawFrames, it.triggerIndex, rate * 5, it.incIndexOffset,
          next.copyOfRange(rate * 3 * 2, rate * 15 * 2), rate * 3L, it.synced, it.stretch, it.residualsMs, it.bothAudibleFrames,
          it.checkOut, it.checkIn, it.beatMs, it.report, it.nextLevel,
        )
      }
      val mix = RenderedMix(render, 2)
      val out = ArrayList<FloatArray>()
      val block = 960
      var f = 0
      while (f < movedAt) {
        out += mix.processOutgoing(FloatArray(block * 2) { i -> render.pcm[f * 2 + i] }, block, f.toLong())
        f += block
      }
      assertEquals(if (movedAt > rate) MixEngine.State.BLENDING else MixEngine.State.WAITING, mix.state)
      assertTrue(mix.playing)
      val target = mix.handoverFrame!!
      assertEquals(rate * 3.5, target.toDouble(), 1.0)
      mix.switchToNext()
      var p = target.toInt() + rate / 5
      var blocks = 0
      while (mix.state != MixEngine.State.DONE && blocks++ < 400) {
        val x = FloatArray(block * 2) { i -> next[p * 2 + i] * level }
        out += mix.processIncoming(x, block, p.toLong(), starving && blocks % 3 == 0)
        p += block
      }
      val all = out.reduce { a, b -> a + b }
      assertEquals(mix.note, MixEngine.State.DONE, mix.state)
      assertTrue("${all.size / 2} frames", all.size / 2 >= rate * 5)
      for (i in 0 until all.size) assertEquals("sample ${i / 2} (${mix.note})", next[i] * level, all[i], 2e-3f)
    }
  }

  @Test
  fun theNextSongIsLeftUnfilteredAfterTheBlend() {
    val mix = echo.music.iad1tya.playback.crossfade.AutomixPlanner.Mix(outGain = 0f, inGain = 0.7f, inBassCut = 0.3f, inHighPass = 0.2f)
    val end = BlendRenderer.settled(mix, rate, rate)
    assertEquals(1f, end.inGain, 1e-6f)
    assertEquals(0f, end.inBassCut + end.inHighPass, 1e-6f)
    assertTrue(abs(BlendRenderer.settled(mix, 1, rate).inGain - 0.7f) < 0.01f)
  }
}
