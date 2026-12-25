package echo.music.iad1tya.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class PlayNextOrderTest {
  @Test
  fun playedSongsStayBeforeTheCurrentOne() {
    // Played 4 and 0, playing 2, then 5 and 1; song 3 was just added after 2.
    val order =
      playNextOrder(
        played = listOf(4, 0),
        current = 2,
        inserted = 3..3,
        upcoming = listOf(5, 1),
        size = 6,
      )

    assertArrayEquals(intArrayOf(4, 0, 2, 3, 5, 1), order)
  }

  @Test
  fun severalAddedSongsKeepTheirOrder() {
    val order =
      playNextOrder(
        played = listOf(5),
        current = 0,
        inserted = 1..3,
        upcoming = listOf(4),
        size = 6,
      )

    assertArrayEquals(intArrayOf(5, 0, 1, 2, 3, 4), order)
  }

  @Test
  fun addedSongsLeaveThePlaceThePlayerGaveThem() {
    // The player first puts added songs at random places, here on both sides of the current one.
    val order =
      playNextOrder(
        played = listOf(2, 4),
        current = 0,
        inserted = 1..2,
        upcoming = listOf(3, 1),
        size = 5,
      )

    assertArrayEquals(intArrayOf(4, 0, 1, 2, 3), order)
  }

  @Test
  fun firstAndLastSongOfTheOrder() {
    assertArrayEquals(
      intArrayOf(0, 1, 3, 2),
      playNextOrder(emptyList(), 0, 1..1, listOf(3, 2), 4),
    )
    assertArrayEquals(
      intArrayOf(3, 2, 0, 1),
      playNextOrder(listOf(3, 2), 0, 1..1, emptyList(), 4),
    )
  }

  @Test
  fun everySongIsInTheOrderExactlyOnce() {
    assertArrayEquals(
      intArrayOf(3, 1, 2, 0, 4),
      playNextOrder(listOf(3), 1, 2..2, emptyList(), 5),
    )
  }
}
