package app.lockart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

/** Composes one wallpaper frame. The settings preview uses it too, so what you tune is what you get. */
class WallpaperScene {
    private val painter = ArtPainter()
    private val idlePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val idleBounds = RectF()
    private val coverBounds = RectF()
    private var gradientHeight = 0f

    var idle: Bitmap? = null

    fun draw(
        canvas: Canvas, width: Float, height: Float,
        fader: ArtFader, coverSize: Int, coverPosition: Int
    ) {
        drawIdle(canvas, width, height)
        val side = width * coverSize / 100f
        val centreY = height * coverPosition / 100f
        coverBounds.set(
            (width - side) / 2f, centreY - side / 2f, (width + side) / 2f, centreY + side / 2f
        )
        fader.layers { art, alpha -> painter.drawBackdrop(canvas, art, width, height, alpha) }
        fader.layers { art, alpha ->
            painter.drawCover(canvas, art.cover, coverBounds, side * 0.036f, alpha)
        }
    }

    private fun drawIdle(canvas: Canvas, width: Float, height: Float) {
        val photo = idle
        if (photo != null) {
            val scale = maxOf(width / photo.width, height / photo.height)
            val w = photo.width * scale
            val h = photo.height * scale
            idleBounds.set((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f)
            idlePaint.shader = null
            canvas.drawBitmap(photo, null, idleBounds, idlePaint)
            return
        }
        if (idlePaint.shader == null || gradientHeight != height) {
            gradientHeight = height
            idlePaint.shader = LinearGradient(
                0f, 0f, 0f, height, 0xFF2B2438.toInt(), 0xFF0E0C14.toInt(), Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width, height, idlePaint)
    }
}
