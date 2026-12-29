package echo.music.iad1tya.playback.crossfade

import echo.music.iad1tya.playback.audio.BeatAnalyzer
import echo.music.iad1tya.playback.audio.SongStructure
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Where a song is left. Every place it could be left at (its bars, the ends of its parts, the ends
 * of its lines) is given one cost, in one place: what the listener would hear as wrong there, in the
 * same units (1: plainly the wrong place). The cheapest is taken. There are no fallbacks and no
 * special order: a place with a fault is taken only when every other one has worse.
 */
internal class SongExit(private val out: AutomixPlanner.Track, private val earliest: Double) {
  val beat = if (out.hasBeat) out.periodMs else 500.0
  val bar = if (beat > SLOW_BEAT_MS) 2 * beat else 4 * beat
  val end = out.audibleEndMs
  private val step = bar / 2
  private val sections = out.sections.orEmpty()
  private val parts = out.parts.orEmpty()
  private val voices = out.tailVoices
  /** Whether its tempo holds, so that its bars and the sections cut on them can be believed. */
  private val steady = out.hasBeat && out.confidence >= SURE_GRID
  /** The voice is heard with its pauses: where a line ends is known, not only that somebody sings. */
  val linesKnown = (voices?.ranges?.size ?: 0) >= HEARD_LINES

  /** Its verses: the lines with less than a beat of breath between them joined. */
  val verses: List<LongRange> = voices?.let { v ->
    val gap = maxOf(beat, 700.0)
    val joined = ArrayList<LongRange>()
    for (r in v.ranges.sortedBy { it.first }) {
      val last = joined.lastOrNull()
      if (last != null && r.first - last.last < gap) joined[joined.lastIndex] = last.first..maxOf(last.last, r.last) else joined += r
    }
    // One heard from where the voice was first looked for may have started before it.
    joined.map { if (it.first <= v.fromMs + 300) Long.MIN_VALUE..it.last else it }
  }.orEmpty()

  /** Where its last line ends; null when it does not sing near its end, or it is not known. */
  val lastLine: Double? = listOfNotNull(
    out.lastVocalMs?.toDouble(),
    voices?.let { v -> verses.filter { it.last - maxOf(it.first, v.fromMs) >= 1_500 }.maxOfOrNull { it.last }?.toDouble() },
  ).maxOrNull()?.takeIf { it > out.durationMs - BeatAnalyzer.VOICE_TAIL_MS + 1_000 }?.coerceAtMost(end)

  /**
   * Whether its last line can be believed to end there: a voice heard as one block to the end of the
   * music may be the music itself.
   */
  private val lastWordKnown = lastLine != null && (linesKnown || lastLine < end - 3_000)

  /**
   * The ends of its parts: the edges of its sections (its drums and bass) and the changes of its
   * sound away from them. On a tempo the beats do not hold the sections are cut every eight bars of
   * the wrong length: only those with a change of sound at them count.
   */
  private val sectionEdges = if (parts.size >= 2) sections.drop(1).map { it.startMs.toDouble() }
    .filter { e -> steady || parts.any { abs(it.endMs - e) <= bar } } else emptyList()
  // With neither known, where its outro starts.
  private val outro = if (sections.isEmpty() && parts.isEmpty()) listOfNotNull(out.trustedMixOutMs?.toDouble()) else emptyList()
  val edges = (sectionEdges + outro + parts.dropLast(1).map { it.endMs.toDouble() }.filter { e -> sectionEdges.none { abs(it - e) <= bar / 3 } }).sorted()

  fun onEdge(t: Double) = edges.any { abs(it - t) <= bar / 3 }

  /** The verse that starts just before [t]: the next part's first words, not the last one's. */
  fun pickup(t: Double) = voices != null && verses.any { it.first > voices.fromMs + 300 && it.first > t - bar && it.first < t && it.last > t }

  /**
   * Whether it sings between [a] and [b]; null when that is not known. A "verse" of most of a minute
   * in a voice heard without pauses is the whole mix heard as a voice: it says nothing.
   */
  fun singsIn(a: Double, b: Double): Boolean? {
    if (voices == null || a < voices.fromMs) return null
    val heard = verses.filter { it.first < b && it.last > a }
    if (!linesKnown && heard.any { it.last - maxOf(it.first, voices.fromMs) > ONE_BLOCK_MS }) return null
    return heard.isNotEmpty()
  }

  /** Building up to a drop of its own at [t], or inside one: left there, the drop is never heard. */
  fun tense(t: Double): Boolean =
    sections.none { it.kind == SongStructure.Kind.DROP && abs(it.endMs - t) <= bar / 3 } &&
      sections.any { it.kind == SongStructure.Kind.DROP && it.startMs - t <= TENSION_BARS * bar + bar / 3 && t < it.endMs - bar / 3 }

  private fun energyAt(t: Double) = sections.firstOrNull { t >= it.startMs && t < it.endMs }?.energy?.div(100.0)

  /** How good a place [t] is in the song's form: 0, the end of a section; 1, any bar in the middle of a part. */
  private fun place(t: Double): Double {
    // Its last word just sung: a place of its own.
    val afterWord = if (lastLine != null && t - lastLine in -150.0..2 * bar) (if (lastWordKnown) 0.45 else 0.8) else 1.0
    // An edge, or where the line that runs over it ends (or breathes, when its end is not known).
    val edge = edges.filter { t >= it - bar / 3 && (t <= it + bar / 3 || lineOverEnds(it).let { l -> l != null && t >= l - 150 && t <= l + bar }) }
      .minByOrNull { abs(it - t) }
    if (edge != null) {
      val section = sectionEdges.any { abs(it - edge) <= bar / 3 }
      val change = parts.dropLast(1).any { abs(it.endMs - edge) <= bar }
      val base = if (sectionEdges.isEmpty() || (section && (change || !steady))) 0.0 else if (section) 0.1 else 0.3
      val line = lineOverEnds(edge)
      return minOf(afterWord, base + if (line == null) 0.0 else if (t >= line - 150) 0.05 + 0.2 * maxOf(0.0, t - line) / bar else 0.35)
    }
    if (!out.hasBeat) return afterWord
    // On the lines of eight and four bars of the part it is in: a phrase ends there at least.
    val from = parts.firstOrNull { t > it.startMs && t < it.endMs }?.startMs?.toDouble()
      ?: sections.lastOrNull { it.startMs <= t + bar / 3 }?.startMs?.toDouble() ?: out.tailBars
    val k = Math.round((t - from) / bar).toInt()
    val inside = parts.isNotEmpty()
    val phrase = when {
      abs(t - (from + k * bar)) > bar / 3 -> 1.0
      k % 8 == 0 -> if (inside) 0.55 else 0.1
      k % 4 == 0 -> if (inside) 0.85 else 0.5
      else -> 0.95
    }
    return minOf(afterWord, phrase)
  }

  /** Where the line being sung at the end of a part ([edge]) is over, when it runs over it by no more than a line's end. */
  private fun lineOverEnds(edge: Double): Double? {
    val v = voices ?: return null
    if (lastLine != null && edge >= lastLine - 150) return null
    // Over by the edge itself, or it is the next part's, begun on its pickup: nothing to wait for.
    if (v.ranges.any { abs(it.last - edge) <= beat / 2 || (it.first > v.fromMs + 300 && it.first > edge - bar && it.first <= edge + beat / 2) }) return null
    val over = edge..edge + LINE_OVER_MS
    return verses.filter { it.first < edge }.map { it.last.toDouble() }.filter { it in over }.minOrNull()
      ?: v.breaths.map { it.toDouble() }.filter { it in over && verses.any { r -> r.first < edge && r.last > it } }.minOrNull()
  }

  /** What is wrong with leaving the song at [t], whatever the blend there: its place, its voice, its drops, what is left out. */
  fun cost(t: Double, dance: Boolean, nextSings: Boolean): Double {
    val place = place(t)
    var c = place
    // A line cut in the middle: never, unless the song offers nothing else.
    val sings = singsIn(t - beat / 4, t + beat / 2)
    if (sings == true && verses.any { it.first < t && it.last > t + beat / 4 }) c += if (pickup(t)) 0.3 else 1.6
    // Not known, and it still sings after: only where a part ends.
    if (sings == null && lastLine != null && t < lastLine - 150 && place > 0.4) c += 1.0
    if (lastLine != null && t < lastLine - 150) {
      // Lines left out. A whole part may be, at the end of the one before; its last few words never:
      // with seconds left, the song is simply played out.
      val lost = if (voices != null && linesKnown) verses.sumOf { maxOf(0.0, it.last - maxOf(it.first.toDouble(), t)) } / 1_000 else (lastLine - t) / 1_000
      c += if (lastWordKnown) (if (nextSings) 0.7 else 0.5) + 0.03 * lost else 0.1
      if (minOf(lost, (end - t) / 1_000) <= LAST_WORDS_S) c += 0.5
    } else if (lastLine != null && !onEdge(t) && edges.any { it > t && it <= minOf(end, t + CHORUS_GOES_ON_MS) }) {
      // Its chorus may go on in words the detector does not hear: the end of its part is safer.
      c += if (linesKnown) 0.3 else 0.4
    }
    // Half of a long drop has been heard: a pity, not a drop missed.
    if (dance && tense(t)) c += if (sections.any { it.kind == SongStructure.Kind.DROP && t < it.endMs && t - it.startMs >= 8 * bar - bar / 3 }) 0.7 else 2.0
    // The music falling away there is a good moment, rising a bad one.
    c -= 0.5 * ((energyAt(t - 3_000) ?: 0.0) - (energyAt(t + 3_000) ?: 0.0)).coerceIn(-0.3, 0.5)
    return c
  }

  /** The blend the pair allows: how long the next song has before its cue, how long both may go on. */
  class Room(
    /** The longest the next song can be under this one before the switch, and the length asked for in all. */
    val lead: Double,
    val target: Double,
    /** The longest this one may go on after the switch, once it has stopped singing. */
    val tail: Double,
    /** Where the blend must be over, for the player to be moved before the song ends. */
    val limit: Double,
    /** How much longer the blend lasts as rendered than in the song's own time. */
    val stretch: Double,
    /** The two beats lock: a switch off the bars would lose them. */
    val inTime: Boolean,
    val dance: Boolean,
    val nextSings: Boolean,
  )

  class Spot(val swap: Double, val before: Double, val after: Double, val cost: Double, val pastEnd: Boolean, val onBar: Boolean)

  /** The best place to leave the song, and the blend around it. Null when there is no room for one. */
  fun best(room: Room): Spot? {
    val from = maxOf(earliest, end - WINDOW_MS)
    val places = sortedSetOf<Double>()
    if (out.hasBeat) {
      var t = AutomixPlanner.snapUp(from, out.tailBars, bar)
      while (t <= end) { places += t; t += bar }
    } else {
      var t = from
      while (t <= end) { places += t; t += 1_000.0 }
    }
    places += edges
    places += verses.map { it.last.toDouble() }
    places += edges.mapNotNull { lineOverEnds(it) }
    if (lastLine != null) places += lastLine
    val spots = places.filter { it in from..end }.mapNotNull { spot(it, room) }
    return spots.minByOrNull { it.cost }
  }

  private fun spot(t: Double, room: Room): Spot? {
    val onBar = out.hasBeat && abs((t - out.tailBars) / bar - Math.round((t - out.tailBars) / bar)) * bar <= 30
    val edge = onEdge(t)
    val quiet = out.lastVocalMs != null && (lastLine == null || lastLine <= t + beat)
    // Its drop is heard as it is: the next song only under its last bars.
    val drop = if (!room.dance) null else sections.lastOrNull { it.kind == SongStructure.Kind.DROP && it.endMs <= t + bar / 3 }
    val clear = drop?.let { maxOf(0.0, t - it.endMs) + 2 * UNDER_DROP_BARS * bar } ?: Double.MAX_VALUE
    val most = floor(minOf(room.lead, clear, t - maxOf(earliest, 0.0)) / step + 1e-6).toInt()
    if (most < 0) return null
    // Until its next line, when it is left in a pause; within a bar at a part's end, where the next one starts.
    val nextLine = if (lastLine != null && t < lastLine - 150) verses.firstOrNull { it.first > t + beat / 2 }?.first?.toDouble() else null
    fun after(before: Double): Pair<Double, Boolean>? {
      val short = if (before < 2 * bar || quiet) ceil(SHORT_FADE_MS / step).toInt() * step else bar
      val ending = quiet && end - t <= ENDING_MS
      val want = maxOf(bar, short, if (ending) end - t else 0.0, if (quiet) minOf(room.target - before, room.tail) else 0.0).coerceAtMost(maxOf(bar, room.tail))
      var a = floor(want / step + 1e-6).toInt()
      // A shorter tail that is over with the song, before a longer one that is not.
      val enough = minOf(want, maxOf(bar, if (quiet) SHORT_FADE_MS else 0.0))
      var past: Double? = null
      while (a >= 1) {
        val x = a * step
        val beats = (before + x) / beat
        val whole = if (edge) 2.0 else 4.0
        val counted = abs(beats / whole - Math.round(beats / whole)) < 1e-3
        val sungOver = nextLine != null && t + x > nextLine && !(edge && x <= bar + 1)
        if (counted && !sungOver) {
          if (t - before + (before + x) * room.stretch <= room.limit) return x to false
          // The blend may go on after the song's end, the player moved during it.
          if (past == null && (t + x <= end + 1 || x <= bar + 1)) past = x
        }
        a--
        if (past != null && a * step < enough - 1) break
      }
      return past?.let { it to true }
    }
    for (b in most downTo 0) {
      val before = b * step
      val (x, past) = after(before) ?: continue
      val length = minOf(1.0, (before + 0.6 * maxOf(0.0, x - bar)) / room.target)
      val skipped = maxOf(0.0, (end - (t + x)) / 1_000 - FREE_SKIP_S)
      val c = cost(t, room.dance, room.nextSings) + 0.7 * (1 - length) + 0.04 * skipped +
        (if (!past) 0.0 else if (edge || (lastLine != null && lastLine > room.limit - 2 * bar)) PAST_END_COST else PAST_END_QUIET_COST) + (if (room.inTime && !onBar) 0.45 else 0.0) +
        0.5 * (1 - (before + x) / LEAST_MS).coerceAtLeast(0.0)
      return Spot(t, before, x, c, past, onBar)
    }
    return null
  }

  companion object {
    private const val SLOW_BEAT_MS = 700.0
    private const val SURE_GRID = 0.6f
    private const val HEARD_LINES = 3
    private const val ONE_BLOCK_MS = 45_000.0
    /** A line may run this far over the end of its part and still belong to it. */
    const val LINE_OVER_MS = 2_200.0
    private const val TENSION_BARS = 8
    private const val UNDER_DROP_BARS = 2
    /** How far back from its end a song may be left. */
    private const val WINDOW_MS = 60_000.0
    /** After a switch with hardly any blend before it, the song goes on low for this long. */
    private const val SHORT_FADE_MS = 4_000.0
    /** With no more than this left, a song done singing is played out under the next one. */
    private const val ENDING_MS = 5_000.0
    private const val FREE_SKIP_S = 5.0
    /** The player moved after the song is over: where its last words or its last part ask for it; else only where nothing else will do. */
    private const val PAST_END_COST = 0.3
    private const val PAST_END_QUIET_COST = 0.8
    private const val CHORUS_GOES_ON_MS = 12_000.0
    private const val LAST_WORDS_S = 5.0
    private const val LEAST_MS = 5_000.0
  }
}
