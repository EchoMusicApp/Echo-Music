package echo.music.iad1tya.playback.audio

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The tempo from the beats Beat This! found in real songs: middle, head and tail windows. */
class TrackedTempoTest {
  @After
  fun clear() {
    BeatAnalyzer.tracker = null
  }

  private fun analyse(windows: List<DoubleArray>): BeatAnalyzer.Result {
    val rate = 11_025
    val queue = ArrayDeque(windows)
    BeatAnalyzer.vocals = null
    BeatAnalyzer.tracker = object : BeatTracker {
      override fun track(pcm: MonoPcm, shouldCancel: () -> Boolean) =
        queue.removeFirst().let { TrackedBeats(it, it.filterIndexed { i, _ -> i % 4 == 0 }.toDoubleArray()) }
    }
    fun pcm(seconds: Int) = MonoPcm(FloatArray(seconds * rate) { if (it % 5_000 < 200) 0.5f else 0.01f }, rate)
    return BeatAnalyzer.analyzePcm(
      BeatAnalyzer.Windows(
        durationMs = 180_000,
        middle = pcm(18), middleStartMs = 81_000,
        head = pcm(20), headStartMs = 0,
        tail = pcm(30), tailStartMs = 150_000,
      ),
    )!!
  }

  private fun off(bpm: Float, song: Double) = listOf(0.5, 1.0, 2.0).minOf { abs(bpm / (song * it) - 1) }

  /** "no14": every beat on 180 bpm, read as 176 with 0.31 of them on it. */
  @Test
  fun aSteadySongIsNotLostToTheTrackersSteps() {
    val r = analyse(NO14)
    assertTrue("${r.bpm} ${r.confidence}", off(r.bpm, 180.0) < 0.005 && r.confidence > 0.9f)
  }

  /** The tail counted at double speed: the spacings of the two mixed gave 150 bpm, 0.18 on it. */
  @Test
  fun aWindowCountedTwiceAsFastDoesNotSpoilTheTempo() {
    val r = analyse(TWO_SPEEDS)
    assertTrue("${r.bpm} ${r.confidence}", off(r.bpm, 154.7) < 0.01 && r.confidence > 0.5f)
  }

  /** Beats on no grid at all stay unsure, whatever tempo is tried. */
  @Test
  fun beatsOnNoGridStayUnsure() {
    val random = java.util.Random(7)
    val loose = List(3) { generateSequence(300.0) { it + 350 + random.nextInt(500) }.takeWhile { it < 18_000 }.toList().toDoubleArray() }
    val r = analyse(loose)
    assertTrue("${r.bpm} ${r.confidence}", r.confidence < 0.6f)
  }

  /** Only the songs whose beats did not hold their tempo are analysed again. */
  @Test
  fun steadyAnalysesAreKept() {
    assertEquals(true, BeatAnalyzer.isCurrent(18, 0.9f, BeatAnalyzer.TRACKED_VERSION))
    assertEquals(false, BeatAnalyzer.isCurrent(18, 0.3f, BeatAnalyzer.TRACKED_VERSION))
    assertEquals(true, BeatAnalyzer.isCurrent(BeatAnalyzer.TRACKED_VERSION, 0.3f, BeatAnalyzer.TRACKED_VERSION))
    assertEquals(false, BeatAnalyzer.isCurrent(BeatAnalyzer.TRACKED_VERSION - 2, 0.9f, BeatAnalyzer.TRACKED_VERSION))
  }

  private companion object {
    val NO14 = listOf(
      doubleArrayOf(20.0, 340.0, 680.0, 1020.0, 1340.0, 1680.0, 2000.0, 2340.0, 2680.0, 3340.0, 3680.0, 4000.0, 4360.0, 4680.0, 5020.0, 5680.0, 6360.0, 7020.0, 7700.0, 8360.0, 9020.0, 9680.0, 10340.0, 11020.0, 11680.0, 12340.0, 13020.0, 13680.0, 14020.0, 14360.0, 15020.0, 15680.0, 16340.0, 17040.0, 17680.0),
      doubleArrayOf(580.0, 900.0, 1240.0, 1560.0, 1900.0, 2240.0, 2580.0, 2900.0, 3240.0, 3560.0, 3900.0, 4220.0, 4560.0, 4900.0, 5240.0, 5580.0, 5900.0, 6240.0, 6560.0, 6900.0, 7240.0, 7560.0, 7900.0, 8240.0, 8560.0, 8900.0, 9240.0, 9580.0, 9900.0, 10220.0, 10560.0, 10900.0, 11240.0, 11560.0, 11900.0, 12220.0, 12560.0, 12900.0, 13220.0, 13560.0, 13880.0, 14240.0, 14560.0, 14880.0, 15200.0, 15560.0, 15880.0, 16240.0, 16560.0, 16900.0, 17240.0, 17560.0, 17900.0, 18240.0, 18560.0, 18880.0, 19200.0, 19540.0, 19860.0),
      doubleArrayOf(480.0, 1120.0, 1800.0, 2460.0, 3120.0, 3780.0, 4460.0, 5120.0, 5800.0, 6460.0, 7140.0, 7800.0, 8460.0, 9140.0, 9800.0, 10460.0, 11140.0, 11800.0, 12460.0, 13140.0, 13800.0, 14460.0, 15140.0, 15800.0, 16460.0, 17120.0, 17800.0, 18460.0, 19120.0, 19800.0, 20460.0, 21140.0, 21800.0, 22460.0, 23140.0, 23800.0, 24460.0, 25140.0, 25800.0, 26480.0, 27140.0, 27820.0),
    )
    val TWO_SPEEDS = listOf(
      doubleArrayOf(360.0, 1140.0, 1920.0, 2700.0, 3480.0, 4240.0, 5020.0, 5800.0, 6580.0, 7340.0, 8120.0, 8900.0, 9660.0, 10440.0, 11220.0, 12000.0, 12760.0, 13540.0, 14320.0, 15060.0, 15840.0, 16620.0, 17400.0),
      doubleArrayOf(6220.0, 11800.0, 12360.0, 12880.0, 13380.0, 13940.0, 14440.0, 14900.0, 15460.0, 15960.0, 16440.0, 17000.0, 18000.0, 19060.0, 19540.0),
      doubleArrayOf(160.0, 560.0, 940.0, 1340.0, 1720.0, 2100.0, 2500.0, 2880.0, 3260.0, 3640.0, 4040.0, 4420.0, 4820.0, 5220.0, 5600.0, 5980.0, 6360.0, 6760.0, 7140.0, 7520.0, 7900.0, 8300.0, 8680.0, 9080.0, 9460.0, 9840.0, 10240.0, 10620.0, 11000.0, 11400.0, 11780.0, 12180.0, 12560.0, 12940.0, 13340.0, 13720.0, 14100.0, 14500.0, 14880.0, 15260.0, 15640.0, 16040.0, 16420.0, 16820.0, 17200.0, 17600.0, 17980.0, 18360.0, 18740.0, 19140.0, 19520.0, 19920.0, 20300.0, 20680.0, 21080.0, 21460.0, 21840.0, 22220.0, 22620.0, 23020.0, 23400.0, 23780.0, 24180.0, 24560.0, 24940.0, 25340.0, 25720.0, 26120.0, 26500.0, 26880.0, 27280.0, 27660.0, 28040.0, 28440.0, 28820.0),
    )
  }
}
