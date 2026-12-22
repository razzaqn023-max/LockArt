package app.lockart

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.animation.DecelerateInterpolator

/** Crossfades between covers. A null artwork means "nothing playing". */
class ArtFader(private val onFrame: () -> Unit) {
    var current: Artwork? = null
        private set
    private var previous: Artwork? = null
    private var progress = 1f
    private var animator: ValueAnimator? = null

    fun show(next: Artwork?, animate: Boolean) {
        if (next?.key == current?.key) return
        animator?.cancel()
        previous = current
        current = next
        if (!animate) {
            previous = null
            progress = 1f
            onFrame()
            return
        }
        progress = 0f
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                if (progress >= 1f) previous = null
                onFrame()
            }
            start()
        }
    }

    /** Jumps to the end of any running fade, for when the screen is not visible. */
    fun settle() {
        animator?.cancel()
        previous = null
        progress = 1f
    }

    /** Calls [draw] for each visible layer, bottom first, with its opacity from 0 to 255. */
    fun layers(draw: (Artwork, Int) -> Unit) {
        val fadeIn = (progress * 255).toInt()
        val next = current
        previous?.let { draw(it, if (next == null) 255 - fadeIn else 255) }
        next?.let { draw(it, fadeIn) }
    }
}

/** Draws covers and backdrops. Shared by the wallpaper, the player and the settings preview. */
class ArtPainter {
    private val backdropPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val matrix = Matrix()
    private val screen = RectF()
    private val shaders = HashMap<Bitmap, BitmapShader>()

    fun drawBackdrop(canvas: Canvas, artwork: Artwork, width: Float, height: Float, alpha: Int) {
        backdropPaint.alpha = alpha
        screen.set(0f, 0f, width, height)
        canvas.drawBitmap(artwork.backdrop, null, screen, backdropPaint)
    }

    fun drawCover(canvas: Canvas, cover: Bitmap, bounds: RectF, radius: Float, alpha: Int) {
        shadowPaint.alpha = alpha
        shadowPaint.setShadowLayer(
            bounds.width() * 0.05f, 0f, bounds.width() * 0.018f, Color.argb(alpha * 90 / 255, 0, 0, 0)
        )
        // Inset slightly so no black edge shows around the cover.
        canvas.drawRoundRect(
            bounds.left + 1f, bounds.top + 1f, bounds.right - 1f, bounds.bottom - 1f,
            radius, radius, shadowPaint
        )

        val shader = shaderFor(cover)
        val scale = maxOf(bounds.width() / cover.width, bounds.height() / cover.height)
        matrix.setScale(scale, scale)
        matrix.postTranslate(
            bounds.centerX() - cover.width * scale / 2f,
            bounds.centerY() - cover.height * scale / 2f
        )
        shader.setLocalMatrix(matrix)
        coverPaint.shader = shader
        coverPaint.alpha = alpha
        canvas.drawRoundRect(bounds, radius, radius, coverPaint)
    }

    private fun shaderFor(bitmap: Bitmap): BitmapShader {
        shaders[bitmap]?.let { return it }
        // At most two covers are ever on screen during a crossfade.
        if (shaders.size >= 2) shaders.clear()
        val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shaders[bitmap] = shader
        return shader
    }
}
