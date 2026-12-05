package echo.music.iad1tya.playback

import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder

/** The saved traversal belongs to this queue, independently of shuffle carryover to new queues. */
internal fun shuffleEnabledForQueue(
  restoredShuffledIndices: List<Int>?,
  persistShuffleAcrossQueues: Boolean,
  wasShuffleEnabled: Boolean,
): Boolean = restoredShuffledIndices != null || (persistShuffleAcrossQueues && wasShuffleEnabled)

internal fun List<Int>?.toRestoredShuffleOrder(itemCount: Int): DefaultShuffleOrder? {
  if (this == null || size != itemCount) return null
  val seen = BooleanArray(itemCount)
  for (index in this) {
    if (index !in seen.indices || seen[index]) return null
    seen[index] = true
  }
  return DefaultShuffleOrder(toIntArray(), System.currentTimeMillis())
}

/** Keep the current traversal intact and shuffle only the newly appended items. */
internal fun List<Int>.withShuffledTail(addedCount: Int): DefaultShuffleOrder {
  val tail = (size until size + addedCount).shuffled()
  return DefaultShuffleOrder((this + tail).toIntArray(), System.currentTimeMillis())
}
