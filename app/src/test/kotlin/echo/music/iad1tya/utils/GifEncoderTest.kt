package echo.music.iad1tya.utils

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import javax.imageio.metadata.IIOMetadataNode
import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GifEncoderTest {

  private class Decoded(
    val frames: List<IntArray>,
    val boxes: List<IntArray>,
    val delays: List<Int>,
  )

  private fun encode(
    width: Int,
    height: Int,
    frames: List<IntArray>,
    delayMs: Int = 100,
  ): ByteArray {
    val out = ByteArrayOutputStream()
    GifEncoder.encode(
      out,
      width,
      height,
      frames.size,
      delayMs,
      { index, pixels -> System.arraycopy(frames[index], 0, pixels, 0, pixels.size) },
    )
    return out.toByteArray()
  }

  /** Decodes with ImageIO and lays every frame over the previous ones, like a GIF player. */
  private fun decode(bytes: ByteArray, width: Int, height: Int): Decoded {
    val reader = ImageIO.getImageReadersByFormatName("gif").next()
    val frames = ArrayList<IntArray>()
    val boxes = ArrayList<IntArray>()
    val delays = ArrayList<Int>()
    ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
      reader.input = input
      val count = reader.getNumImages(true)
      val canvas = IntArray(width * height)
      for (i in 0 until count) {
        val image = reader.read(i)
        val root = reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0")
        val descriptor =
          (root as IIOMetadataNode).getElementsByTagName("ImageDescriptor").item(0).attributes
        val control =
          root.getElementsByTagName("GraphicControlExtension").item(0).attributes
        val left = descriptor.getNamedItem("imageLeftPosition").nodeValue.toInt()
        val top = descriptor.getNamedItem("imageTopPosition").nodeValue.toInt()
        boxes.add(intArrayOf(left, top, image.width, image.height))
        delays.add(control.getNamedItem("delayTime").nodeValue.toInt())
        for (y in 0 until image.height) {
          for (x in 0 until image.width) {
            val argb = image.getRGB(x, y)
            if (argb ushr 24 != 0) canvas[(top + y) * width + left + x] = argb and 0xFFFFFF
          }
        }
        frames.add(canvas.copyOf())
      }
    }
    return Decoded(frames, boxes, delays)
  }

  private fun solid(width: Int, height: Int, color: Int) = IntArray(width * height) { color }

  private fun IntArray.fillRect(width: Int, x0: Int, y0: Int, w: Int, h: Int, color: Int) {
    for (y in y0 until y0 + h) for (x in x0 until x0 + w) this[y * width + x] = color
  }

  private fun rgb(r: Int, g: Int, b: Int) = (r shl 16) or (g shl 8) or b

  private fun assertSamePixels(expected: IntArray, actual: IntArray) {
    for (i in expected.indices) {
      assertEquals("pixel $i", expected[i] and 0xFFFFFF, actual[i] and 0xFFFFFF)
    }
  }

  @Test
  fun flatColoursSurviveTheRoundTrip() {
    val w = 32
    val h = 24
    val frames =
      List(3) { i ->
        solid(w, h, rgb(20, 40, 200)).also { it.fillRect(w, 4 + 8 * i, 6, 8, 8, rgb(250, 200, 10)) }
      }

    val decoded = decode(encode(w, h, frames), w, h)

    assertEquals(3, decoded.frames.size)
    for (i in frames.indices) assertSamePixels(frames[i], decoded.frames[i])
  }

  @Test
  fun delayIsWrittenInHundredthsOfASecond() {
    val frames = List(4) { solid(8, 8, rgb(shade(it), 0, 0)) }

    val decoded = decode(encode(8, 8, frames, delayMs = 120), 8, 8)

    assertEquals(4, decoded.delays.size)
    assertTrue(decoded.delays.all { it == 12 })
  }

  private fun shade(frame: Int) = 60 * frame + 30

  @Test
  fun framesThatDoNotChangeAreStoredAsASinglePixel() {
    val frame =
      solid(64, 64, rgb(10, 120, 60)).also { it.fillRect(64, 8, 8, 16, 16, rgb(240, 240, 240)) }

    val decoded = decode(encode(64, 64, listOf(frame, frame, frame)), 64, 64)

    assertEquals(listOf(0, 0, 64, 64), decoded.boxes[0].toList())
    assertEquals(1, decoded.boxes[1][2] * decoded.boxes[1][3])
    assertEquals(1, decoded.boxes[2][2] * decoded.boxes[2][3])
    assertSamePixels(frame, decoded.frames[2])
  }

  @Test
  fun laterFramesOnlyStoreTheBoxThatChanged() {
    val w = 64
    val h = 64
    val first = solid(w, h, rgb(10, 120, 60))
    val second = first.copyOf().also { it.fillRect(w, 20, 30, 10, 5, rgb(255, 0, 0)) }

    val decoded = decode(encode(w, h, listOf(first, second)), w, h)

    assertEquals(listOf(20, 30, 10, 5), decoded.boxes[1].toList())
    assertSamePixels(second, decoded.frames[1])
  }

  @Test
  fun aTinyColourDriftKeepsThePreviousPixelsButABigOneDoesNot() {
    val w = 48
    val h = 32
    val patch = rgb(230, 30, 30)
    val first = solid(w, h, rgb(103, 100, 100)).also { it.fillRect(w, 4, 4, 8, 8, patch) }
    val drift = solid(w, h, rgb(104, 100, 100)).also { it.fillRect(w, 4, 4, 8, 8, patch) }
    val jump = solid(w, h, rgb(150, 100, 100)).also { it.fillRect(w, 4, 4, 8, 8, patch) }

    val small = decode(encode(w, h, listOf(first, drift)), w, h)
    val big = decode(encode(w, h, listOf(first, jump)), w, h)

    assertEquals(1, small.boxes[1][2] * small.boxes[1][3])
    assertSamePixels(small.frames[0], small.frames[1])
    assertTrue(big.boxes[1][2] * big.boxes[1][3] > 1)
    assertSamePixels(jump, big.frames[1])
  }

  @Test
  fun longRandomRunsRoundTripAcrossDictionaryResets() {
    val w = 128
    val h = 128
    val random = Random(7)
    val colours = IntArray(100) { rgb((it % 10) * 25, (it / 10 % 10) * 25, (it * 7) % 10 * 25) }
    val frame = IntArray(w * h) { colours[random.nextInt(colours.size)] }

    val decoded = decode(encode(w, h, listOf(frame, frame)), w, h)

    assertSamePixels(frame, decoded.frames[0])
  }

  @Test
  fun smoothGradientsStayCloseToTheOriginal() {
    val w = 96
    val h = 64
    val frames =
      List(3) { f ->
        IntArray(w * h) { p ->
          val x = p % w
          val y = p / w
          rgb((x * 255 / (w - 1) + f * 6).coerceAtMost(255), y * 255 / (h - 1), 140)
        }
      }

    val decoded = decode(encode(w, h, frames), w, h)

    for (f in frames.indices) {
      var total = 0L
      for (p in frames[f].indices) {
        val a = frames[f][p]
        val b = decoded.frames[f][p]
        total += abs((a shr 16 and 255) - (b shr 16 and 255))
        total += abs((a shr 8 and 255) - (b shr 8 and 255))
        total += abs((a and 255) - (b and 255))
      }
      val mean = total / (frames[f].size * 3.0)
      assertTrue("frame $f mean error $mean", mean < 6.0)
    }
  }

  @Test
  fun progressEndsAtOne() {
    var last = 0f
    GifEncoder.encode(
      ByteArrayOutputStream(),
      8,
      8,
      3,
      100,
      { index, pixels -> pixels.fill(index * 40) },
      { last = it },
    )

    assertEquals(1f, last, 0.0001f)
  }
}
