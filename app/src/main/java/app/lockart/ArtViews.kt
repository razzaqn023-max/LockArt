package app.lockart

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/** Full-screen blurred backdrop for the player. */
class BackdropView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    private val painter = ArtPainter()
    private val fader = ArtFader { invalidate() }

    fun show(artwork: Artwork?, animate: Boolean) = fader.show(artwork, animate)

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0xFF17131F.toInt())
        fader.layers { art, alpha ->
            painter.drawBackdrop(canvas, art, width.toFloat(), height.toFloat(), alpha)
        }
    }

    override fun onDetachedFromWindow() {
        fader.settle()
        super.onDetachedFromWindow()
    }
}

/** The large square album cover. */
class CoverView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    private val painter = ArtPainter()
    private val fader = ArtFader { invalidate() }
    private val bounds = RectF()
    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1FFFFFFF }

    fun show(artwork: Artwork?, animate: Boolean) = fader.show(artwork, animate)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val side = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(side, side)
    }

    override fun onDraw(canvas: Canvas) {
        bounds.set(0f, 0f, width.toFloat(), height.toFloat())
        val radius = width * 0.036f
        if (fader.current == null) canvas.drawRoundRect(bounds, radius, radius, emptyPaint)
        fader.layers { art, alpha -> painter.drawCover(canvas, art.cover, bounds, radius, alpha) }
    }

    override fun onDetachedFromWindow() {
        fader.settle()
        super.onDetachedFromWindow()
    }
}

/** Miniature lock screen used to tune the wallpaper, with the system's own parts sketched in. */
class WallpaperPreviewView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    private val scene = WallpaperScene()
    private val fader = ArtFader { invalidate() }
    private val systemPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mediaCard = RectF()
    private var coverSize = 78
    private var coverPosition = 57

    init {
        clipToOutline = true
    }

    fun update(artwork: Artwork, size: Int, position: Int) {
        coverSize = size
        coverPosition = position
        fader.show(artwork, animate = false)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, w * 2400 / 1080)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        scene.draw(canvas, w, h, fader, coverSize, coverPosition)

        // Approximate positions of the Pixel's clock, media controls and fingerprint icon.
        systemPaint.color = Color.WHITE
        systemPaint.textSize = w * 0.15f
        canvas.drawText("9:41", w * 0.07f, h * 0.13f, systemPaint)
        systemPaint.color = 0xB3201A2B.toInt()
        mediaCard.set(w * 0.04f, h * 0.18f, w * 0.96f, h * 0.36f)
        canvas.drawRoundRect(mediaCard, w * 0.07f, w * 0.07f, systemPaint)
        systemPaint.color = 0x99FFFFFF.toInt()
        systemPaint.textSize = w * 0.05f
        canvas.drawText(
            context.getString(R.string.preview_media_label), w * 0.10f, h * 0.28f, systemPaint
        )
        systemPaint.color = 0x55FFFFFF
        canvas.drawCircle(w / 2f, h * 0.86f, w * 0.07f, systemPaint)
    }
}
