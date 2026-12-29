package echo.music.iad1tya.playback.crossfade

import echo.music.iad1tya.playback.audio.BeatAnalyzer
import echo.music.iad1tya.playback.audio.SongStructure
import kotlin.math.abs

/**
 * Where two dance tracks are laid on each other: where the outgoing one hands over ([SongExit]), where
 * the next one takes over (its drop, a section, a phrase of its opening), and for how long both play.
 * The three are chosen together, by one cost in the units of [SongExit]: each good on its own, they
 * made a hand-over on the bare bars before a drop, or a drop under the other song.
 */
internal class ClubPlace(
  private val out: AutomixPlanner.Track,
  private val incoming: AutomixPlanner.Track,
  /** What the next song plays of its own time in the outgoing one's. */
  speed: Double,
  private val earliest: Double,
  /** Where the blend must be over, for the player to be moved. */
  private val limit: Double,
  /** The next song's voice waits for its own line: it does not count. */
  private val voiceHeld: Boolean,
) {
  private val exit = SongExit(out, earliest)
  private val p = out.periodMs
  private val inP = p * speed
  private val drops = out.sections.orEmpty().filter { it.kind == SongStructure.Kind.DROP }
  /** Where its outro starts; its end when it has none. */
  private val outroAt = (out.sections?.lastOrNull()?.takeIf { it.kind == SongStructure.Kind.OUTRO }?.startMs ?: out.trustedMixOutMs?.takeIf { out.sections == null })?.toDouble() ?: exit.end
  private val inBar = incoming.periodMs * 4
  private val inSections = incoming.sections.orEmpty()
  /** With no sections known, where its intro ends. */
  private val introEnd = if (inSections.isEmpty()) incoming.trustedMixInMs?.let { AutomixPlanner.snapNearest(it.toDouble(), incoming.headBars, inBar) } else null
  private val first = AutomixPlanner.snapUp((incoming.trustedFirstSoundMs ?: 0L).toDouble(), incoming.headBars, inBar)
  private val firstDrop = inSections.firstOrNull { it.kind == SongStructure.Kind.DROP && it.startMs > first + 1_000 }?.startMs?.toDouble()
  val inLine: Double? = incoming.firstVocalMs?.takeIf { !voiceHeld && it < BeatAnalyzer.VOICE_HEAD_MS - 1_000 }?.toDouble()

  class Spot(val swap: Double, val landing: Double, val beats: Int, val before: Int, val cost: Double, val outCost: Double, val note: String)

  private fun energy(s: List<SongStructure.Section>, t: Double) = s.firstOrNull { t >= it.startMs - p / 2 && t < it.endMs - p / 2 }?.energy?.div(100.0)

  /** What is wrong with the next song taking over at [at], [before] beats after it came in, the blend going on [after] beats more. */
  private fun entryCost(at: Double, before: Int, after: Int): Double {
    val section = inSections.drop(1).firstOrNull { abs(it.startMs - at) < inP }
    val lines = (at - first) / inP
    var c = when {
      section != null && section.kind != SongStructure.Kind.BREAKDOWN -> 0.0
      introEnd != null && abs(introEnd - at) < inP -> 0.0
      section != null -> 0.25
      abs(lines / 32 - Math.round(lines / 32)) * 32 < 1 -> 0.3
      abs(lines / 16 - Math.round(lines / 16)) * 16 < 1 -> 0.4
      else -> 0.8
    }
    // Its own drop inside the blend, the outgoing song still over it.
    if (firstDrop != null && firstDrop > at + inP && firstDrop < at + (after - 0.5) * inP) c += 0.7
    // Its opening left out: as little as it takes.
    c += 0.012 * maxOf(0.0, (at - before * inP - first) / 1_000 - 8)
    // It sings before it has taken over.
    if (inLine != null && inLine < at - inP) c += 0.5
    return c
  }

  private fun exitCost(at: Double, before: Int, after: Int): Double {
    val from = at - before * p
    val to = at + after * p
    var c = exit.cost(at, dance = true, nextSings = false)
    // A drop is heard out: the next song under its last bars, no other one starting under the blend.
    val inside = drops.sumOf { maxOf(0.0, minOf(at, it.endMs.toDouble()) - maxOf(from, it.startMs.toDouble())) } / p
    c += 0.03 * maxOf(0.0, inside - 8)
    if (drops.any { it.startMs > from + p && it.startMs < to + 8 * p && abs(it.startMs - at) > p }) c += 1.0
    // Music left out: its outro, made to be mixed over, is little loss.
    val rest = maxOf(0.0, exit.end - to)
    val body = maxOf(0.0, minOf(outroAt, exit.end) - to)
    c += 0.035 * maxOf(0.0, body / 1_000 - 4) + 0.012 * maxOf(0.0, (rest - body) / 1_000 - 8)
    return c
  }

  /** A blend of [beats], the switch [before] beats into it, and what it costs against the one asked for. */
  class Shape(val beats: Int, val before: Int, val cost: Double)

  /**
   * The best place for a blend of one of [shapes]. [landing]: the next song takes over there and
   * nowhere else (a stunt).
   */
  fun best(shapes: List<Shape>, landing: Double? = null): Spot? {
    val bar = 4 * p
    val bars = generateSequence(AutomixPlanner.snapUp(maxOf(earliest, exit.end - WINDOW_MS), out.tailBars, bar)) { it + bar }.takeWhile { it <= limit }
    // A part ending off the counted bars, on a beat: the count is out by a beat or two, not the music.
    val ends = exit.edges.map { AutomixPlanner.snapNearest(it, out.tailBars, p) }.filter { it >= exit.end - WINDOW_MS && it <= limit }
    val outs = (bars + ends).distinctBy { Math.round(it / 20) }.toList()
    var found: Spot? = null
    for (shape in shapes) {
      val beats = shape.beats
      val before = shape.before
      val after = beats - before
      val ins = if (landing != null) listOf(landing) else {
        val latest = minOf(incoming.durationMs * 0.4, LATEST_LANDING_MS)
        val phrases = (1..12).map { first + 16 * it * inP }
        val edges = inSections.drop(1).map { AutomixPlanner.snapNearest(it.startMs.toDouble(), incoming.headBars, inBar) }
        (phrases + edges + listOfNotNull(introEnd)).filter { it - before * inP >= first - inP / 2 && it <= maxOf(latest, first + before * inP + 1) }.distinct()
      }
      val entries = ins.map { it to if (landing != null) 0.0 else entryCost(it, before, after) }
      for (s in outs) {
        if (s - before * p < earliest || s + after * p > limit) continue
        val c0 = exitCost(s, before, after) + shape.cost
        val outE = energy(out.sections.orEmpty(), s - 2 * bar)
        val outSings = exit.lastLine != null && exit.lastLine > s - before * p + p
        for ((l, ce) in entries) {
          var c = c0 + ce
          // The level falls where the next song takes over: on the bare bars before its drop.
          val inE = energy(inSections, l + inP)
          if (outE != null && inE != null) c += 1.2 * maxOf(0.0, outE - inE - 0.2)
          // Two voices at once.
          if (outSings && inLine != null && inLine < l - inP) c += 1.5
          if (found == null || c < found!!.cost - 1e-9) {
            found = Spot(s, l, beats, before, c, c0, "cost %.2f (out %.2f, in %.2f)".format(java.util.Locale.US, c, c0, ce))
          }
        }
      }
    }
    return found
  }

  private companion object {
    const val WINDOW_MS = 75_000.0
    const val LATEST_LANDING_MS = 90_000.0
  }
}
