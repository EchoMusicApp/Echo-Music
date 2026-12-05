package echo.music.iad1tya.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueShuffleTest {
  @Test
  fun savedOrderEnablesShuffleEvenWithCarryoverDisabled() {
    assertTrue(shuffleEnabledForQueue(listOf(2, 0, 1), false, false))
    assertTrue(shuffleEnabledForQueue(listOf(2, 0, 1), false, true))
  }

  @Test
  fun newQueueOnlyKeepsShuffleWhenCarryoverIsEnabled() {
    assertFalse(shuffleEnabledForQueue(null, false, true))
    assertFalse(shuffleEnabledForQueue(null, true, false))
    assertTrue(shuffleEnabledForQueue(null, true, true))
  }

  @Test
  fun restoredTraversalVisitsEveryTrackInTheSavedOrder() {
    val indices = listOf(2, 0, 3, 1)
    val order = requireNotNull(indices.toRestoredShuffleOrder(4))
    val traversal = generateSequence(order.firstIndex) { index ->
      order.getNextIndex(index).takeIf { it >= 0 }
    }.take(5).toList()
    assertEquals(indices, traversal)
  }

  @Test
  fun incompatibleSnapshotFallsBackToFreshOrder() {
    assertNull(listOf(1, 0).toRestoredShuffleOrder(3))
    assertNull(listOf(1, 1).toRestoredShuffleOrder(2))
    assertNull(listOf(-1, 0).toRestoredShuffleOrder(2))
  }

  @Test
  fun automaticExtensionPreservesExistingTraversalAcrossPages() {
    val saved = listOf(2, 0, 3, 1)
    fun append(existing: List<Int>, count: Int): List<Int> {
      val order = existing.withShuffledTail(count)
      return generateSequence(order.firstIndex) { order.getNextIndex(it).takeIf { next -> next >= 0 } }
        .take(existing.size + count + 1)
        .toList()
    }
    val radio = append(saved, 3)
    assertEquals(saved, radio.take(4))
    assertEquals(listOf(4, 5, 6), radio.drop(4).sorted())
    val page = append(radio, 2)
    assertEquals(radio, page.take(7))
    assertEquals(listOf(7, 8), page.drop(7).sorted())
  }
}
