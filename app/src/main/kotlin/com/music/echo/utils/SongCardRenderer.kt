package echo.music.iad1tya.utils

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.palette.graphics.Palette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** What a share card shows. */
data class SongCardData(
  val id: String,
  val title: String,
  val artist: String,
  val thumbnailUrl: String?,
) {
  val link: String
    get() = "https://share.echomusic.fun/watch?v=$id"
}

/** Colours taken from the cover; every card has the same layout, only these change. */
internal class SongCardColors(
  val top: Int,
  val bottom: Int,
  val glowA: Int,
  val glowB: Int,
  val glowC: Int,
) {
  companion object {
    private const val FALLBACK = 0xFF7C4DFF.toInt()

    fun from(cover: Bitmap?): SongCardColors {
      var a = FALLBACK
      var b: Int? = null
      var c: Int? = null
      if (cover != null) {
        runCatching {
          val palette = Palette.from(cover).maximumColorCount(24).generate()
          a =
            palette.vibrantSwatch?.rgb
              ?: palette.lightVibrantSwatch?.rgb
              ?: palette.dominantSwatch?.rgb
              ?: FALLBACK
          b = palette.lightVibrantSwatch?.rgb ?: palette.mutedSwatch?.rgb
          c = palette.darkVibrantSwatch?.rgb ?: palette.darkMutedSwatch?.rgb
        }
      }
      val second = b ?: rotateHue(a, 40f)
      val third = c ?: rotateHue(a, -40f)
      return SongCardColors(
        top = tone(a, 0.9f, 0.36f),
        bottom = tone(third, 0.9f, 0.07f),
        glowA = tone(a, 1f, 0.95f),
        glowB = tone(second, 1f, 0.85f),
        glowC = tone(third, 1f, 0.75f),
      )
    }

    private fun tone(color: Int, saturation: Float, value: Float): Int {
      val hsv = FloatArray(3)
      AndroidColor.colorToHSV(color, hsv)
      hsv[1] = (hsv[1] * saturation).coerceIn(0f, 1f)
      hsv[2] = value.coerceIn(0f, 1f)
      return AndroidColor.HSVToColor(hsv)
    }

    private fun rotateHue(color: Int, degrees: Float): Int {
      val hsv = FloatArray(3)
      AndroidColor.colorToHSV(color, hsv)
      hsv[0] = (hsv[0] + degrees + 360f) % 360f
      return AndroidColor.HSVToColor(hsv)
    }
  }
}

/**
 * Draws a 9:16 "now playing" card for a song. The same code produces the still image and every
 * frame of the animated one: [draw] takes the position `t` (0 until 1) in a seamless loop, so the
 * last frame leads straight back into the first.
 */
class SongCardRenderer(
  title: String,
  artist: String,
  private val cover: Bitmap?,
  private val brand: String,
  tagline: String,
) {
  private val colors = SongCardColors.from(cover)

  private val titleLayout: StaticLayout
  private val artistLayout: StaticLayout
  private val taglineLayout: StaticLayout

  private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val shadowPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = AndroidColor.BLACK
      setShadowLayer(80f, 0f, 40f, 0xAA000000.toInt())
    }
  private val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
  private val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6FFFFFF.toInt() }
  private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x26FFFFFF }
  private val brandPaint =
    textPaint(34f, 0xB3FFFFFF.toInt(), bold = true).apply { letterSpacing = 0.3f }
  private val notePaint =
    textPaint(300f, 0xCCFFFFFF.toInt(), bold = true).apply { textAlign = Paint.Align.CENTER }

  private val rect = RectF()
  private val matrix = Matrix()
  private val coverShader: BitmapShader? =
    cover?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }

  private val blockTop: Float
  private val artistTop: Float
  private val pillWidth: Float

  init {
    titleLayout = layout(title, textPaint(78f, AndroidColor.WHITE, bold = true), 2)
    artistLayout = layout(artist, textPaint(50f, 0xB8FFFFFF.toInt(), bold = false), 1)
    val taglinePaint = textPaint(40f, AndroidColor.WHITE, bold = true)
    taglineLayout = layout(tagline, taglinePaint, 1, PILL_MAX_WIDTH - 2 * PILL_PADDING)
    pillWidth =
      min(
        PILL_MAX_WIDTH,
        taglinePaint.measureText(taglineLayout.text, 0, taglineLayout.text.length) +
          2 * PILL_PADDING,
      )

    // Keep the text block centred between the cover and the equaliser, whatever its height.
    val textHeight = titleLayout.height + TEXT_GAP + artistLayout.height
    val free = BARS_CENTER_Y - BARS_MAX_HEIGHT / 2f - (COVER_Y + COVER_SIZE)
    blockTop = COVER_Y + COVER_SIZE + (free - textHeight) / 2f
    artistTop = blockTop + titleLayout.height + TEXT_GAP

    backgroundPaint.shader =
      LinearGradient(0f, 0f, 0f, DESIGN_HEIGHT, colors.top, colors.bottom, Shader.TileMode.CLAMP)

    if (cover != null && coverShader != null) {
      val side = min(cover.width, cover.height).toFloat()
      val scale = COVER_SIZE / side
      matrix.setScale(scale, scale)
      matrix.preTranslate(-(cover.width - side) / 2f, -(cover.height - side) / 2f)
      coverShader.setLocalMatrix(matrix)
      coverPaint.shader = coverShader
    }
  }

  /**
   * Draws the card at [t] (0 until 1 of the loop) into [canvas], which is [width] pixels wide. The
   * preview and an export can draw at the same time; they share [rect] and the paints, so a whole
   * frame is drawn under one lock.
   */
  fun draw(canvas: Canvas, width: Int, t: Float) {
    synchronized(this) { drawFrame(canvas, width, t) }
  }

  private fun drawFrame(canvas: Canvas, width: Int, t: Float) {
    val scale = width / DESIGN_WIDTH
    val angle = (2.0 * PI * t).toFloat()

    canvas.save()
    canvas.scale(scale, scale)

    canvas.drawRect(0f, 0f, DESIGN_WIDTH, DESIGN_HEIGHT, backgroundPaint)
    drawGlow(canvas, colors.glowA, 0x99, 270f + 230f * cos(angle), 420f + 170f * sin(angle), 780f)
    drawGlow(
      canvas,
      colors.glowB,
      0x80,
      830f - 250f * cos(angle),
      1320f + 200f * sin(angle * 2f),
      860f,
    )
    drawGlow(
      canvas,
      colors.glowC,
      0x66,
      540f + 340f * sin(angle),
      1000f - 290f * cos(angle),
      560f,
    )

    canvas.drawText(brand.uppercase(), COVER_X, 150f, brandPaint)

    drawCover(canvas)

    canvas.save()
    canvas.translate(COVER_X, blockTop)
    titleLayout.draw(canvas)
    canvas.restore()
    canvas.save()
    canvas.translate(COVER_X, artistTop)
    artistLayout.draw(canvas)
    canvas.restore()

    drawBars(canvas, angle)
    drawPill(canvas)

    canvas.restore()
  }

  /** A fresh bitmap with the card at [t], [width] pixels wide and 16:9 portrait. */
  fun render(width: Int, t: Float): Bitmap {
    val bitmap = Bitmap.createBitmap(width, heightFor(width), Bitmap.Config.ARGB_8888)
    draw(Canvas(bitmap), width, t)
    return bitmap
  }

  private fun drawGlow(
    canvas: Canvas,
    color: Int,
    alpha: Int,
    cx: Float,
    cy: Float,
    radius: Float,
  ) {
    val opaque = (alpha shl 24) or (color and 0xFFFFFF)
    val clear = color and 0xFFFFFF
    glowPaint.shader = RadialGradient(cx, cy, radius, opaque, clear, Shader.TileMode.CLAMP)
    canvas.drawCircle(cx, cy, radius, glowPaint)
  }

  // The cover stays put: a moving photo shimmers in a 256-colour GIF and makes the file much
  // bigger, so only the glow and the bars move.
  private fun drawCover(canvas: Canvas) {
    canvas.save()
    canvas.translate(COVER_X, COVER_Y)

    rect.set(0f, 0f, COVER_SIZE, COVER_SIZE)
    canvas.drawRoundRect(rect, COVER_RADIUS, COVER_RADIUS, shadowPaint)
    if (coverShader != null) {
      canvas.drawRoundRect(rect, COVER_RADIUS, COVER_RADIUS, coverPaint)
    } else {
      placeholderPaint.shader =
        LinearGradient(
          0f,
          0f,
          COVER_SIZE,
          COVER_SIZE,
          colors.glowA,
          colors.glowC,
          Shader.TileMode.CLAMP,
        )
      canvas.drawRoundRect(rect, COVER_RADIUS, COVER_RADIUS, placeholderPaint)
      canvas.drawText("♪", COVER_SIZE / 2f, COVER_SIZE / 2f + 105f, notePaint)
    }
    canvas.restore()
  }

  private fun drawBars(canvas: Canvas, angle: Float) {
    val gap = (COVER_SIZE - BAR_COUNT * BAR_WIDTH) / (BAR_COUNT - 1)
    for (i in 0 until BAR_COUNT) {
      // Whole numbers of cycles per loop, so the bars start where they ended.
      val cycles = 1 + i % 3
      val wave = 0.5f + 0.5f * sin(angle * cycles + i * 2.3f)
      val height = BARS_MIN_HEIGHT + (BARS_MAX_HEIGHT - BARS_MIN_HEIGHT) * wave
      val x = COVER_X + i * (BAR_WIDTH + gap)
      rect.set(x, BARS_CENTER_Y - height / 2f, x + BAR_WIDTH, BARS_CENTER_Y + height / 2f)
      canvas.drawRoundRect(rect, BAR_WIDTH / 2f, BAR_WIDTH / 2f, barPaint)
    }
  }

  private fun drawPill(canvas: Canvas) {
    val left = (DESIGN_WIDTH - pillWidth) / 2f
    rect.set(left, PILL_TOP, left + pillWidth, PILL_TOP + PILL_HEIGHT)
    canvas.drawRoundRect(rect, PILL_HEIGHT / 2f, PILL_HEIGHT / 2f, pillPaint)
    canvas.save()
    canvas.translate(left + PILL_PADDING, PILL_TOP + (PILL_HEIGHT - taglineLayout.height) / 2f)
    taglineLayout.draw(canvas)
    canvas.restore()
  }

  private fun layout(text: String, paint: TextPaint, maxLines: Int, width: Float = COVER_SIZE) =
    StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt())
      .setAlignment(Layout.Alignment.ALIGN_NORMAL)
      .setMaxLines(maxLines)
      .setEllipsize(TextUtils.TruncateAt.END)
      .build()

  private fun textPaint(size: Float, color: Int, bold: Boolean) =
    TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
      textSize = size
      this.color = color
      typeface =
        if (bold) {
          if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, 700, false)
          else Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        } else {
          Typeface.DEFAULT
        }
    }

  companion object {
    private const val DESIGN_WIDTH = 1080f
    private const val DESIGN_HEIGHT = 1920f
    private const val COVER_SIZE = 780f
    private const val COVER_X = (DESIGN_WIDTH - COVER_SIZE) / 2f
    private const val COVER_Y = 250f
    private const val COVER_RADIUS = 56f
    private const val TEXT_GAP = 18f
    private const val BAR_COUNT = 24
    private const val BAR_WIDTH = 20f
    private const val BARS_CENTER_Y = 1560f
    private const val BARS_MIN_HEIGHT = 28f
    private const val BARS_MAX_HEIGHT = 120f
    private const val PILL_TOP = 1710f
    private const val PILL_HEIGHT = 108f
    private const val PILL_PADDING = 56f
    private const val PILL_MAX_WIDTH = 900f

    /** The loop position used for the still image: bars and glow caught mid-motion. */
    const val STILL_POSITION = 0.16f

    fun heightFor(width: Int): Int = (width * DESIGN_HEIGHT / DESIGN_WIDTH).toInt()
  }
}
