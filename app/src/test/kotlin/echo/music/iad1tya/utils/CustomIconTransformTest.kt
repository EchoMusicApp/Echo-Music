package echo.music.iad1tya.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class CustomIconTransformTest {

  private val delta = 0.001f

  @Test
  fun squarePictureAtDefaultZoomFillsTheFrameExactly() {
    val t = computeIconTransform(1000, 1000, 288f, zoom = 1f, panX = 0f, panY = 0f)

    assertEquals(0.288f, t.scale, delta)
    assertEquals(144f, t.centerX, delta)
    assertEquals(144f, t.centerY, delta)
  }

  @Test
  fun widePictureIsScaledToCoverTheFrameHeight() {
    val t = computeIconTransform(2000, 1000, 288f, zoom = 1f, panX = 0f, panY = 0f)

    assertEquals(0.288f, t.scale, delta)
  }

  @Test
  fun widePictureCanPanSidewaysButNotUp() {
    // 2000x1000 at scale 0.288 is 576 wide and 288 high: half the frame of spare room each side.
    val t = computeIconTransform(2000, 1000, 288f, zoom = 1f, panX = 0.3f, panY = 0.3f)

    assertEquals(0.3f, t.panX, delta)
    assertEquals(0f, t.panY, delta)
    assertEquals(144f + 0.3f * 288f, t.centerX, delta)
    assertEquals(144f, t.centerY, delta)
  }

  @Test
  fun panIsLimitedSoThePictureStillCoversTheFrame() {
    val t = computeIconTransform(2000, 1000, 288f, zoom = 1f, panX = 5f, panY = -5f)

    assertEquals(0.5f, t.panX, delta)
    assertEquals(0f, t.panY, delta)
    // Picture's left edge sits exactly on the frame's left edge.
    assertEquals(144f + 0.5f * 288f, t.centerX, delta)
  }

  @Test
  fun zoomIsLimitedToTheAllowedRange() {
    assertEquals(
      MAX_ICON_ZOOM,
      computeIconTransform(1000, 1000, 288f, zoom = 50f, panX = 0f, panY = 0f).zoom,
      delta,
    )
    assertEquals(
      MIN_ICON_ZOOM,
      computeIconTransform(1000, 1000, 288f, zoom = 0.1f, panX = 0f, panY = 0f).zoom,
      delta,
    )
  }

  @Test
  fun zoomingInAllowsPanningASquarePicture() {
    // At 2x a square picture is twice the frame, so it can move half a frame either way
    // ((2 * 288 - 288) / 2 / 288 = 0.5).
    val t = computeIconTransform(1000, 1000, 288f, zoom = 2f, panX = 0.4f, panY = -0.9f)

    assertEquals(0.4f, t.panX, delta)
    assertEquals(-0.5f, t.panY, delta)
  }
}
