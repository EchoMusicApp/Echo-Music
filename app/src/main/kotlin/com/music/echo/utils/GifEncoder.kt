package echo.music.iad1tya.utils

import java.io.OutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A small animated-GIF writer with no Android dependencies, so it can be unit-tested on the JVM.
 *
 * - One shared 255-colour palette (median cut, then a few k-means steps) built from a handful of
 *   sampled frames; the 256th slot is kept as the transparent index.
 * - A light ordered (Bayer) dither, which gives the same output for the same input, so parts of
 *   the picture that do not move stay identical between frames.
 * - Every frame after the first only stores the box around the pixels that changed, the rest is
 *   transparent, which keeps cards with a mostly still layout small.
 */
object GifEncoder {
  private const val TRANSPARENT_INDEX = 255
  private const val PALETTE_SAMPLES = 8
  private const val BITS = 6 // bits per channel in the colour histogram and lookup
  private const val SHIFT = 8 - BITS
  private const val BINS = 1 shl (3 * BITS)
  private const val MAX_BIN_VALUE = (1 shl BITS) - 1
  private const val DITHER_STRENGTH = 5f
  private const val REFINE_STEPS = 4

  /**
   * A pixel keeps the colour it had in the previous frame unless the new colour is closer by more
   * than this (squared, weighted distance). It stops slow gradients from flickering between two
   * neighbouring palette entries and keeps the frames small.
   */
  private const val STICKY_TOLERANCE = 60

  /**
   * Writes [frameCount] frames of [width] x [height] pixels to [out] as a GIF that loops forever.
   *
   * [renderFrame] must fill `pixels` (ARGB, row by row) with frame `index`; it is called for the
   * frames used to build the palette first and then once per frame in order, so it has to be
   * repeatable. [onProgress] gets a value from 0 to 1.
   */
  fun encode(
    out: OutputStream,
    width: Int,
    height: Int,
    frameCount: Int,
    frameDelayMs: Int,
    renderFrame: (index: Int, pixels: IntArray) -> Unit,
    onProgress: (Float) -> Unit = {},
  ) {
    require(width in 1..0xFFFF && height in 1..0xFFFF) { "Bad size ${width}x$height" }
    require(frameCount >= 1) { "Need at least one frame" }

    val pixelCount = width * height
    val pixels = IntArray(pixelCount)

    // Pass 1: build the palette from a few evenly spaced frames.
    val sums = LongArray(BINS * 4) // r, g, b, count per bin
    val samples = min(PALETTE_SAMPLES, frameCount)
    for (s in 0 until samples) {
      renderFrame(s * frameCount / samples, pixels)
      for (p in pixels) {
        val r = p shr 16 and 0xFF
        val g = p shr 8 and 0xFF
        val b = p and 0xFF
        val bin = (r shr SHIFT shl (2 * BITS)) or (g shr SHIFT shl BITS) or (b shr SHIFT)
        sums[bin * 4] += r.toLong()
        sums[bin * 4 + 1] += g.toLong()
        sums[bin * 4 + 2] += b.toLong()
        sums[bin * 4 + 3]++
      }
      onProgress(0.1f * (s + 1) / samples)
    }
    val palette = buildPalette(sums, TRANSPARENT_INDEX)
    val nearest = IntArray(BINS) { -1 }

    writeHeader(out, width, height, palette)

    // Pass 2: quantise, diff against the previous frame and write every frame.
    val current = ByteArray(pixelCount)
    val previous = ByteArray(pixelCount)
    val delay = max(2, (frameDelayMs / 10f).roundToInt())
    val lzw = LzwWriter(out)

    for (frame in 0 until frameCount) {
      renderFrame(frame, pixels)
      quantize(pixels, width, height, palette, nearest, current, if (frame > 0) previous else null)

      var left = 0
      var top = 0
      var boxWidth = width
      var boxHeight = height
      if (frame > 0) {
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1
        for (y in 0 until height) {
          val row = y * width
          for (x in 0 until width) {
            if (current[row + x] != previous[row + x]) {
              if (x < minX) minX = x
              if (x > maxX) maxX = x
              if (y < minY) minY = y
              if (y > maxY) maxY = y
            }
          }
        }
        if (maxX < 0) {
          // Nothing changed: a single transparent pixel keeps the timing.
          left = 0
          top = 0
          boxWidth = 1
          boxHeight = 1
        } else {
          left = minX
          top = minY
          boxWidth = maxX - minX + 1
          boxHeight = maxY - minY + 1
        }
      }

      val region = ByteArray(boxWidth * boxHeight)
      if (frame > 0) {
        if (boxWidth == 1 && boxHeight == 1 && left == 0 && top == 0 && current[0] == previous[0]) {
          region[0] = TRANSPARENT_INDEX.toByte()
        } else {
          for (y in 0 until boxHeight) {
            val src = (top + y) * width + left
            val dst = y * boxWidth
            for (x in 0 until boxWidth) {
              region[dst + x] =
                if (current[src + x] == previous[src + x]) TRANSPARENT_INDEX.toByte()
                else current[src + x]
            }
          }
        }
      } else {
        System.arraycopy(current, 0, region, 0, region.size)
      }

      // Graphic control extension: leave the frame in place, transparent index 255.
      out.write(
        byteArrayOf(
          0x21,
          0xF9.toByte(),
          0x04,
          (0x04 or 0x01).toByte(),
          (delay and 0xFF).toByte(),
          (delay shr 8 and 0xFF).toByte(),
          TRANSPARENT_INDEX.toByte(),
          0x00,
        )
      )
      // Image descriptor.
      out.write(0x2C)
      writeShort(out, left)
      writeShort(out, top)
      writeShort(out, boxWidth)
      writeShort(out, boxHeight)
      out.write(0x00)
      lzw.write(region, region.size)

      System.arraycopy(current, 0, previous, 0, pixelCount)
      onProgress(0.1f + 0.9f * (frame + 1) / frameCount)
    }

    out.write(0x3B) // trailer
    out.flush()
  }

  private fun writeShort(out: OutputStream, value: Int) {
    out.write(value and 0xFF)
    out.write(value shr 8 and 0xFF)
  }

  private fun writeHeader(out: OutputStream, width: Int, height: Int, palette: IntArray) {
    out.write("GIF89a".toByteArray(Charsets.US_ASCII))
    writeShort(out, width)
    writeShort(out, height)
    out.write(0xF7) // global colour table, 256 entries
    out.write(0x00) // background colour index
    out.write(0x00) // pixel aspect ratio
    val table = ByteArray(256 * 3)
    for (i in 0 until 256) {
      val c = palette[i]
      table[i * 3] = (c shr 16).toByte()
      table[i * 3 + 1] = (c shr 8).toByte()
      table[i * 3 + 2] = c.toByte()
    }
    out.write(table)
    // Netscape extension: loop forever.
    out.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B))
    out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
    out.write(byteArrayOf(0x03, 0x01, 0x00, 0x00, 0x00))
  }

  // region palette

  /** Median cut over the 5-bit colour histogram; returns 256 packed RGB entries. */
  private fun buildPalette(sums: LongArray, transparentIndex: Int): IntArray {
    val used = ArrayList<Int>()
    for (bin in 0 until BINS) if (sums[bin * 4 + 3] > 0) used.add(bin)

    val palette = IntArray(256)
    val boxes = ArrayList<IntArray>()
    boxes.add(used.toIntArray())

    while (boxes.size < transparentIndex) {
      var bestIndex = -1
      var bestScore = 0.0
      for (i in boxes.indices) {
        val box = boxes[i]
        if (box.size < 2) continue
        val score = longestRange(box).second * sqrt(population(box, sums).toDouble())
        if (score > bestScore) {
          bestScore = score
          bestIndex = i
        }
      }
      if (bestIndex < 0) break
      val box = boxes[bestIndex]
      val channel = longestRange(box).first
      val sorted = box.sortedBy { channelValue(it, channel) }
      val half = population(box, sums) / 2
      var running = 0L
      var cut = 1
      for (i in sorted.indices) {
        running += sums[sorted[i] * 4 + 3]
        if (running >= half) {
          cut = i + 1
          break
        }
      }
      cut = cut.coerceIn(1, sorted.size - 1)
      boxes[bestIndex] = sorted.subList(0, cut).toIntArray()
      boxes.add(sorted.subList(cut, sorted.size).toIntArray())
    }

    for (i in boxes.indices) {
      var r = 0L
      var g = 0L
      var b = 0L
      var n = 0L
      for (bin in boxes[i]) {
        r += sums[bin * 4]
        g += sums[bin * 4 + 1]
        b += sums[bin * 4 + 2]
        n += sums[bin * 4 + 3]
      }
      if (n > 0) {
        palette[i] = ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
      }
    }
    if (REFINE_STEPS > 0) refine(palette, boxes.size, used, sums)
    return palette
  }

  /** A few k-means steps over the colour histogram: entries move to the middle of their pixels. */
  private fun refine(palette: IntArray, size: Int, used: List<Int>, sums: LongArray) {
    val acc = LongArray(size * 4)
    repeat(REFINE_STEPS) {
      acc.fill(0)
      for (bin in used) {
        val n = sums[bin * 4 + 3]
        val r = (sums[bin * 4] / n).toInt()
        val g = (sums[bin * 4 + 1] / n).toInt()
        val b = (sums[bin * 4 + 2] / n).toInt()
        var best = 0
        var bestDistance = Long.MAX_VALUE
        for (i in 0 until size) {
          val c = palette[i]
          val dr = (c shr 16 and 0xFF) - r
          val dg = (c shr 8 and 0xFF) - g
          val db = (c and 0xFF) - b
          val d = (dr * dr * 2 + dg * dg * 4 + db * db * 3).toLong()
          if (d < bestDistance) {
            bestDistance = d
            best = i
          }
        }
        acc[best * 4] += sums[bin * 4]
        acc[best * 4 + 1] += sums[bin * 4 + 1]
        acc[best * 4 + 2] += sums[bin * 4 + 2]
        acc[best * 4 + 3] += n
      }
      for (i in 0 until size) {
        val n = acc[i * 4 + 3]
        if (n > 0) {
          palette[i] =
            ((acc[i * 4] / n).toInt() shl 16) or
              ((acc[i * 4 + 1] / n).toInt() shl 8) or
              (acc[i * 4 + 2] / n).toInt()
        }
      }
    }
  }

  private fun channelValue(bin: Int, channel: Int): Int =
    when (channel) {
      0 -> bin shr (2 * BITS) and MAX_BIN_VALUE
      1 -> bin shr BITS and MAX_BIN_VALUE
      else -> bin and MAX_BIN_VALUE
    }

  /** (channel, range) of the colour axis along which the box is widest. */
  private fun longestRange(box: IntArray): Pair<Int, Int> {
    var best = 0
    var bestRange = -1
    for (channel in 0..2) {
      var lo = MAX_BIN_VALUE
      var hi = 0
      for (bin in box) {
        val v = channelValue(bin, channel)
        if (v < lo) lo = v
        if (v > hi) hi = v
      }
      if (hi - lo > bestRange) {
        bestRange = hi - lo
        best = channel
      }
    }
    return best to bestRange
  }

  private fun population(box: IntArray, sums: LongArray): Long {
    var n = 0L
    for (bin in box) n += sums[bin * 4 + 3]
    return n
  }

  // endregion

  // region quantiser

  private val BAYER =
    intArrayOf(
      0, 32, 8, 40, 2, 34, 10, 42,
      48, 16, 56, 24, 50, 18, 58, 26,
      12, 44, 4, 36, 14, 46, 6, 38,
      60, 28, 52, 20, 62, 30, 54, 22,
      3, 35, 11, 43, 1, 33, 9, 41,
      51, 19, 59, 27, 49, 17, 57, 25,
      15, 47, 7, 39, 13, 45, 5, 37,
      63, 31, 55, 23, 61, 29, 53, 21,
    )

  private fun quantize(
    pixels: IntArray,
    width: Int,
    height: Int,
    palette: IntArray,
    nearest: IntArray,
    out: ByteArray,
    previous: ByteArray?,
  ) {
    for (y in 0 until height) {
      val row = y * width
      for (x in 0 until width) {
        val p = pixels[row + x]
        val bias = ((BAYER[(y and 7) * 8 + (x and 7)] - 31.5f) * DITHER_STRENGTH / 64f).toInt()
        val r = ((p shr 16 and 0xFF) + bias).coerceIn(0, 255)
        val g = ((p shr 8 and 0xFF) + bias).coerceIn(0, 255)
        val b = ((p and 0xFF) + bias).coerceIn(0, 255)
        val bin = (r shr SHIFT shl (2 * BITS)) or (g shr SHIFT shl BITS) or (b shr SHIFT)
        var index = nearest[bin]
        if (index < 0) {
          val half = (1 shl SHIFT) / 2
          index =
            nearestColor(
              palette,
              (r shr SHIFT shl SHIFT) + half,
              (g shr SHIFT shl SHIFT) + half,
              (b shr SHIFT shl SHIFT) + half,
            )
          nearest[bin] = index
        }
        if (previous != null && STICKY_TOLERANCE > 0) {
          val old = previous[row + x].toInt() and 0xFF
          if (old != index && old < TRANSPARENT_INDEX) {
            val keep = distance(palette[old], r, g, b)
            val change = distance(palette[index], r, g, b)
            if (keep <= change + STICKY_TOLERANCE) index = old
          }
        }
        out[row + x] = index.toByte()
      }
    }
  }

  private fun distance(c: Int, r: Int, g: Int, b: Int): Int {
    val dr = (c shr 16 and 0xFF) - r
    val dg = (c shr 8 and 0xFF) - g
    val db = (c and 0xFF) - b
    return dr * dr * 2 + dg * dg * 4 + db * db * 3
  }

  private fun nearestColor(palette: IntArray, r: Int, g: Int, b: Int): Int {
    var best = 0
    var bestDistance = Int.MAX_VALUE
    for (i in 0 until TRANSPARENT_INDEX) {
      val c = palette[i]
      val dr = (c shr 16 and 0xFF) - r
      val dg = (c shr 8 and 0xFF) - g
      val db = (c and 0xFF) - b
      val d = dr * dr * 2 + dg * dg * 4 + db * db * 3
      if (d < bestDistance) {
        bestDistance = d
        best = i
      }
    }
    return best
  }

  // endregion

  // region LZW

  /** GIF flavoured LZW with 8-bit symbols, written as data sub-blocks. */
  private class LzwWriter(private val out: OutputStream) {
    private val keys = IntArray(HASH_SIZE)
    private val values = IntArray(HASH_SIZE)
    private val block = ByteArray(255)
    private var blockLength = 0
    private var bits = 0
    private var bitCount = 0
    private var codeSize = MIN_CODE_SIZE + 1

    fun write(data: ByteArray, length: Int) {
      keys.fill(-1)
      blockLength = 0
      bits = 0
      bitCount = 0
      codeSize = MIN_CODE_SIZE + 1
      out.write(MIN_CODE_SIZE)

      var nextCode = EOI_CODE + 1
      emit(CLEAR_CODE)
      var prefix = data[0].toInt() and 0xFF
      for (i in 1 until length) {
        val k = data[i].toInt() and 0xFF
        val key = (prefix shl 8) or k
        var slot = (key * -0x61c88647) ushr 18
        var found = -1
        while (keys[slot] != -1) {
          if (keys[slot] == key) {
            found = values[slot]
            break
          }
          slot = (slot + 1) and (HASH_SIZE - 1)
        }
        if (found >= 0) {
          prefix = found
        } else {
          emit(prefix)
          if (nextCode == 4096) {
            emit(CLEAR_CODE)
            nextCode = EOI_CODE + 1
            codeSize = MIN_CODE_SIZE + 1
            keys.fill(-1)
          } else {
            if (nextCode >= (1 shl codeSize)) codeSize++
            keys[slot] = key
            values[slot] = nextCode++
          }
          prefix = k
        }
      }
      emit(prefix)
      emit(EOI_CODE)
      while (bitCount > 0) {
        putByte(bits and 0xFF)
        bits = bits ushr 8
        bitCount -= 8
      }
      flushBlock()
      out.write(0x00) // block terminator
    }

    private fun emit(code: Int) {
      bits = bits or (code shl bitCount)
      bitCount += codeSize
      while (bitCount >= 8) {
        putByte(bits and 0xFF)
        bits = bits ushr 8
        bitCount -= 8
      }
    }

    private fun putByte(value: Int) {
      block[blockLength++] = value.toByte()
      if (blockLength == 255) flushBlock()
    }

    private fun flushBlock() {
      if (blockLength > 0) {
        out.write(blockLength)
        out.write(block, 0, blockLength)
        blockLength = 0
      }
    }

    private companion object {
      const val MIN_CODE_SIZE = 8
      const val CLEAR_CODE = 1 shl MIN_CODE_SIZE
      const val EOI_CODE = CLEAR_CODE + 1
      const val HASH_SIZE = 16384
    }
  }

  // endregion
}
