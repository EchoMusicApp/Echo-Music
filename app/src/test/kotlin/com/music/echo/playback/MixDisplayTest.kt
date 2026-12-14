package com.music.echo.playback

import androidx.media3.common.MediaItem
import echo.music.iad1tya.playback.MixDisplay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The song a mix shows before the player moves to it: its own mix clears it, a mix that ends while
 * another one has already shown its song leaves that show alone, and nothing stays on screen.
 */
@RunWith(RobolectricTestRunner::class)
class MixDisplayTest {

  private fun item(id: String) = MediaItem.Builder().setMediaId(id).build()

  @After
  fun tearDown() = MixDisplay.clear()

  @Test
  fun aMixClearsOnlyTheSongItShowed() {
    MixDisplay.show(item("a")) { 1_000L }
    MixDisplay.clearIfShowing(item("b"))
    assertEquals("a", MixDisplay.item?.mediaId)
    assertEquals(1_000L, MixDisplay.positionMs())
    MixDisplay.clearIfShowing(item("a"))
    assertNull(MixDisplay.item)
    assertNull(MixDisplay.positionMs())
  }

  @Test
  fun clearingTellsTheScreen() {
    var notified = 0
    val listener: () -> Unit = { notified++ }
    MixDisplay.addListener(listener)
    try {
      MixDisplay.show(item("x")) { 2_000L }
      assertEquals(2_000L, MixDisplay.positionMs())
      MixDisplay.clear()
      assertNull(MixDisplay.item)
      assertNull(MixDisplay.positionMs())
      assertEquals(2, notified)
    } finally {
      MixDisplay.removeListener(listener)
    }
  }
}
