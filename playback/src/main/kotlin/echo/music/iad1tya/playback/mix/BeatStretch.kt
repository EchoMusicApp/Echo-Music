package echo.music.iad1tya.playback.mix

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Stereo PCM brought to other beat times, its pitch kept: played as it is from each beat, and joined
 * once before the next one, where what is skipped (or played twice) matches best. The attacks are
 * never touched, and a held bass meets one join a beat, a whole number of its waves apart, where
 * [TimeStretcher] made fifty a second.
 */
internal object BeatStretch {
  /** How far (ms) a beat may be put from its place for a better join; the next join makes up for it. */
  private const val SLACK_MS = 9.0
  private const val JOIN_MS = 14.0
  /** Under this much (ms) there is nothing to join yet. */
  private const val LEAST_MS = 4.0
  private const val STEP = 4

  class Result(val pcm: FloatArray, /** The likeness (-1..1) at each join. */ val likeness: List<Float>)

  /**
   * [src] laid out so that its frame [from]`[k]` falls on frame [to]`[k]` of the result, whose frame 0
   * is `to[0]`; as long as the last of them. [read] maps a frame asked for to one of [src] (a loop).
   */
  fun render(src: FloatArray, rate: Int, from: LongArray, to: LongArray, read: (Long) -> Long = { it }): Result {
    val frames = src.size / 2
    val base = to[0]
    val out = FloatArray(((to.last() - base) * 2).toInt())
    val join = (rate * JOIN_MS / 1000).toInt()
    val slack = (rate * SLACK_MS / 1000).toInt()
    val least = rate * LEAST_MS / 1000
    val likeness = ArrayList<Float>()
    fun at(f: Long, c: Int): Float = read(f).let { if (it < 0 || it >= frames) 0f else src[(it * 2 + c).toInt()] }
    fun mid(f: Long): Float = at(f, 0) + at(f, 1)
    val here = FloatArray((join + STEP - 1) / STEP)
    val there = FloatArray(here.size + 2 * slack / STEP)
    var offset = from[0] - to[0]
    fun copy(a: Long, b: Long) {
      for (t in a until b) for (c in 0 until 2) out[((t - base) * 2 + c).toInt()] = at(t + offset, c)
    }
    for (k in 0 until to.size - 1) {
      val a = to[k]
      val b = to[k + 1]
      val want = from[k + 1] - b
      val jump = want - offset
      // The last segment has no beat after it to be on time for.
      if (abs(jump) < least || k == to.size - 2 || b - a < 4 * join) {
        copy(a, b)
        continue
      }
      var best = Float.NEGATIVE_INFINITY
      var bestAt = b - join
      var bestBy = jump
      var alike = 0f
      // Late in the beat, over before the next attack: its hit has rung out there.
      val first = a + (b - a) * 2 / 5
      val places = 32
      for (n in 0 until places) {
        val t = first + (b - join - first) * n / (places - 1)
        var own = 1e-9f
        for (i in here.indices) here[i] = mid(t + i * STEP + offset).also { own += it * it }
        for (i in there.indices) there[i] = mid(t + i * STEP + offset + jump - slack)
        for (shift in 0..there.size - here.size) {
          val by = jump - slack + shift * STEP
          var xy = 0f
          var yy = 1e-9f
          for (i in here.indices) {
            val y = there[shift + i]
            xy += here[i] * y
            yy += y * y
          }
          val like = xy / sqrt(own * yy)
          val off = (by - jump).toFloat() / slack
          val score = like - 0.25f * off * off
          if (score > best) {
            best = score
            bestAt = t
            bestBy = by
            alike = like
          }
        }
      }
      copy(a, bestAt)
      // Alike, the two add as they are; unlike, their powers do.
      val even = alike.coerceIn(0f, 1f)
      for (i in 0 until join) {
        val g = (i + 0.5f) / join
        val gy = g * even + sqrt(g) * (1 - even)
        val gx = (1 - g) * even + sqrt(1 - g) * (1 - even)
        for (c in 0 until 2) out[((bestAt + i - base) * 2 + c).toInt()] = at(bestAt + i + offset, c) * gx + at(bestAt + i + offset + bestBy, c) * gy
      }
      offset += bestBy
      likeness += alike
      copy(bestAt + join, b)
    }
    return Result(out, likeness)
  }
}
