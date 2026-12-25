package echo.music.iad1tya.playback

/**
 * Shuffle order of a queue of [size] songs once the songs at [inserted] were added to play next.
 *
 * The songs already [played] stay before the [current] one, so the queue goes on from where it was;
 * placed after it, they would all play again. Songs missing from every list go last, as a shuffle
 * order must hold each index exactly once.
 */
fun playNextOrder(
  played: List<Int>,
  current: Int,
  inserted: IntRange,
  upcoming: List<Int>,
  size: Int,
): IntArray {
  val order = LinkedHashSet<Int>(size)
  played.filterTo(order) { it != current && it !in inserted }
  order += current
  order += inserted
  order += upcoming
  order += 0 until size
  return order.filter { it in 0 until size }.toIntArray()
}
