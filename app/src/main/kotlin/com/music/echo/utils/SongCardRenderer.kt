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
  val bgTop: Int,
  val bgBottom: Int,
  val cardTop: Int,
  val cardBottom: Int,
  val glowA: Int,
  val glowB: Int,
) {
  companion object {
    private const val FALLBACK = 0xFF7C4DFF.toInt()

    fun from(cover: Bitmap?): SongCardColors {
      var primary = FALLBACK
      var secondary: Int? = null
      var dark: Int? = null
      if (cover != null) {
        runCatching {
          val palette = Palette.from(cover).maximumColorCount(24).generate()
          primary =
            palette.vibrantSwatch?.rgb
              ?: palette.dominantSwatch?.rgb
              ?: palette.mutedSwatch?.rgb
              ?: FALLBACK
          secondary = palette.lightVibrantSwatch?.rgb ?: palette.mutedSwatch?.rgb
          dark = palette.darkVibrantSwatch?.rgb ?: palette.darkMutedSwatch?.rgb
        }
      }
      val second = secondary ?: rotateHue(primary, 32f)
      val deep = dark ?: rotateHue(primary, -28f)
      return SongCardColors(
        bgTop = tone(primary, 0.72f, 0.24f),
        bgBottom = tone(deep, 0.78f, 0.06f),
        cardTop = tone(primary, 0.65f, 0.22f),
        cardBottom = tone(deep, 0.75f, 0.11f),
        glowA = tone(primary, 0.9f, 0.78f),
        glowB = tone(second, 0.85f, 0.65f),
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
 * Draws a clean, minimal, Spotify-inspired 9:16 share card for a song: a centered tinted card
 * containing square artwork and crisp title/artist metadata floating over a soft ambient gradient
 * backdrop.
 */
class SongCardRenderer(
  title: String,
  artist: String,
  private val cover: Bitmap?,
  @Suppress("UNUSED_PARAMETER") brand: String,
  tagline: String,
) {
  private val colors = SongCardColors.from(cover)

  private val titleLayout: StaticLayout
  private val artistLayout: StaticLayout
  private val taglineLayout: StaticLayout

  private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val cardShadowPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = AndroidColor.BLACK
      setShadowLayer(72f, 0f, 34f, 0x99000000.toInt())
    }
  private val cardFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val cardBorderPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 2.5f
      color = 0x26FFFFFF
    }
  private val coverShadowPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = AndroidColor.BLACK
      setShadowLayer(38f, 0f, 18f, 0x70000000)
    }
  private val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
  private val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val notePaint =
    textPaint(260f, 0xCCFFFFFF.toInt(), bold = true).apply { textAlign = Paint.Align.CENTER }

  private val rect = RectF()
  private val matrix = Matrix()
  private val coverShader: BitmapShader? =
    cover?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }

  private val cardTop: Float
  private val cardBottom: Float
  private val coverTop: Float
  private val titleTop: Float
  private val artistTop: Float
  private val taglineWidth: Float

  init {
    titleLayout = layout(title, textPaint(58f, AndroidColor.WHITE, bold = true), 2)
    artistLayout = layout(artist, textPaint(37f, 0xB8FFFFFF.toInt(), bold = false), 1)
    val taglinePaint = textPaint(30f, 0x8CFFFFFF.toInt(), bold = false)
    taglineLayout = layout(tagline, taglinePaint, 1, CARD_WIDTH)
    taglineWidth = taglinePaint.measureText(taglineLayout.text, 0, taglineLayout.text.length)

    // Tight, balanced card height around artwork + title + artist only.
    val contentHeight =
      CARD_PADDING +
        ARTWORK_SIZE +
        ARTWORK_TO_TITLE_GAP +
        titleLayout.height +
        TITLE_TO_ARTIST_GAP +
        artistLayout.height +
        CARD_PADDING

    cardTop = (DESIGN_HEIGHT - contentHeight) / 2f - 28f
    cardBottom = cardTop + contentHeight
    coverTop = cardTop + CARD_PADDING
    titleTop = coverTop + ARTWORK_SIZE + ARTWORK_TO_TITLE_GAP
    artistTop = titleTop + titleLayout.height + TITLE_TO_ARTIST_GAP

    backgroundPaint.shader =
      LinearGradient(0f, 0f, 0f, DESIGN_HEIGHT, colors.bgTop, colors.bgBottom, Shader.TileMode.CLAMP)
    cardFillPaint.shader =
      LinearGradient(0f, cardTop, 0f, cardBottom, colors.cardTop, colors.cardBottom, Shader.TileMode.CLAMP)

    if (cover != null && coverShader != null) {
      val side = min(cover.width, cover.height).toFloat()
      val scale = ARTWORK_SIZE / side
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

    // Ambient backdrop gradient with gentle drifting glow for animated GIF exports.
    canvas.drawRect(0f, 0f, DESIGN_WIDTH, DESIGN_HEIGHT, backgroundPaint)
    drawGlow(canvas, colors.glowA, 0x52, 260f + 180f * cos(angle), 480f + 140f * sin(angle), 760f)
    drawGlow(
      canvas,
      colors.glowB,
      0x40,
      820f - 190f * cos(angle),
      1420f + 150f * sin(angle * 2f),
      780f,
    )

    // Centered floating Spotify-style card surface.
    rect.set(CARD_X, cardTop, CARD_X + CARD_WIDTH, cardBottom)
    canvas.drawRoundRect(rect, CARD_RADIUS, CARD_RADIUS, cardShadowPaint)
    canvas.drawRoundRect(rect, CARD_RADIUS, CARD_RADIUS, cardFillPaint)
    canvas.drawRoundRect(rect, CARD_RADIUS, CARD_RADIUS, cardBorderPaint)

    // Square artwork inset cleanly at top of the card.
    drawArtwork(canvas)

    // Tight, minimal title + artist block.
    canvas.save()
    canvas.translate(INNER_X, titleTop)
    titleLayout.draw(canvas)
    canvas.restore()

    canvas.save()
    canvas.translate(INNER_X, artistTop)
    artistLayout.draw(canvas)
    canvas.restore()

    // Quiet story caption below the floating card.
    val captionY = cardBottom + 54f
    if (captionY + taglineLayout.height < DESIGN_HEIGHT - 40f) {
      canvas.save()
      canvas.translate((DESIGN_WIDTH - taglineWidth) / 2f, captionY)
      taglineLayout.draw(canvas)
      canvas.restore()
    }

    canvas.restore()
  }

  /** A fresh bitmap with the card at [t], [width] pixels wide and 9:16 portrait. */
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

  private fun drawArtwork(canvas: Canvas) {
    canvas.save()
    canvas.translate(INNER_X, coverTop)
    rect.set(0f, 0f, ARTWORK_SIZE, ARTWORK_SIZE)
    canvas.drawRoundRect(rect, ARTWORK_RADIUS, ARTWORK_RADIUS, coverShadowPaint)
    if (coverShader != null) {
      canvas.drawRoundRect(rect, ARTWORK_RADIUS, ARTWORK_RADIUS, coverPaint)
    } else {
      placeholderPaint.shader =
        LinearGradient(
          0f,
          0f,
          ARTWORK_SIZE,
          ARTWORK_SIZE,
          colors.glowA,
          colors.cardBottom,
          Shader.TileMode.CLAMP,
        )
      canvas.drawRoundRect(rect, ARTWORK_RADIUS, ARTWORK_RADIUS, placeholderPaint)
      canvas.drawText("♪", ARTWORK_SIZE / 2f, ARTWORK_SIZE / 2f + 92f, notePaint)
    }
    canvas.restore()
  }

  private fun layout(
    text: String,
    paint: TextPaint,
    maxLines: Int,
    width: Float = ARTWORK_SIZE,
  ) =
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

    private const val CARD_WIDTH = 860f
    private const val CARD_X = (DESIGN_WIDTH - CARD_WIDTH) / 2f
    private const val CARD_RADIUS = 52f
    private const val CARD_PADDING = 52f

    private const val ARTWORK_SIZE = CARD_WIDTH - 2 * CARD_PADDING // 756f
    private const val INNER_X = CARD_X + CARD_PADDING
    private const val ARTWORK_RADIUS = 30f

    private const val ARTWORK_TO_TITLE_GAP = 48f
    private const val TITLE_TO_ARTIST_GAP = 14f

    /** The loop position used for the still image: glow caught mid-motion. */
    const val STILL_POSITION = 0.16f

    fun heightFor(width: Int): Int = (width * DESIGN_HEIGHT / DESIGN_WIDTH).toInt()
  }
}
