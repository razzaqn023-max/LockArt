package app.lockart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader

/** An album cover plus the blurred backdrop and colours derived from it. */
class Artwork private constructor(
    val key: Int,
    val cover: Bitmap,
    val backdrop: Bitmap,
    /** Pale tint for the clock and date. */
    val lightTint: Int,
    /** Dark translucent colour for the controls card. */
    val cardTint: Int
) {
    companion object {
        private const val BACKDROP_W = 54
        private const val BACKDROP_H = 120

        /** Cheap content hash, used to tell whether Spotify sent a different picture. */
        fun fingerprint(source: Bitmap): Int {
            val bitmap = readable(source)
            var hash = bitmap.width * 31 + bitmap.height
            for (y in 0 until 16) {
                for (x in 0 until 16) {
                    val px = (x * 2 + 1) * bitmap.width / 32
                    val py = (y * 2 + 1) * bitmap.height / 32
                    hash = hash * 31 + bitmap.getPixel(px, py)
                }
            }
            return hash
        }

        /** Does pixel work, so call it off the main thread. */
        fun from(source: Bitmap): Artwork {
            val cover = readable(source)
            val backdrop = makeBackdrop(cover)
            val hsv = dominantColour(backdrop)
            val light = Color.HSVToColor(floatArrayOf(hsv[0], minOf(hsv[1], 0.22f), 1f))
            val card = Color.HSVToColor(168, floatArrayOf(hsv[0], minOf(hsv[1], 0.55f), 0.20f))
            return Artwork(fingerprint(cover), cover, backdrop, light, card)
        }

        /** Stand-in cover for previews when nothing is playing. */
        val demo: Artwork by lazy {
            val size = 600
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                intArrayOf(0xFF6E5A8E.toInt(), 0xFFC79BC4.toInt(), 0xFFF0C3B4.toInt()),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
            paint.shader = null
            paint.color = 0x55FFFFFF
            canvas.drawCircle(size * 0.66f, size * 0.38f, size * 0.22f, paint)
            from(bitmap)
        }

        private fun readable(source: Bitmap): Bitmap =
            if (source.config == Bitmap.Config.ARGB_8888) source
            else source.copy(Bitmap.Config.ARGB_8888, false) ?: source

        private fun makeBackdrop(cover: Bitmap): Bitmap {
            val out = Bitmap.createBitmap(BACKDROP_W, BACKDROP_H, Bitmap.Config.ARGB_8888)
            // Shrink in one filtered step from an intermediate size to avoid speckle.
            val mid = Bitmap.createScaledBitmap(cover, 128, 128, true)
            val cropW = 128 * BACKDROP_W / BACKDROP_H
            val left = (128 - cropW) / 2
            Canvas(out).drawBitmap(
                mid,
                Rect(left, 0, left + cropW, 128),
                Rect(0, 0, BACKDROP_W, BACKDROP_H),
                Paint(Paint.FILTER_BITMAP_FLAG)
            )
            val pixels = IntArray(BACKDROP_W * BACKDROP_H)
            out.getPixels(pixels, 0, BACKDROP_W, 0, 0, BACKDROP_W, BACKDROP_H)
            repeat(3) { boxBlur(pixels, BACKDROP_W, BACKDROP_H, 9) }
            // Darken so white status icons and controls stay readable on bright covers.
            for (i in pixels.indices) {
                val c = pixels[i]
                pixels[i] = Color.rgb(
                    (Color.red(c) * 0.62f).toInt(),
                    (Color.green(c) * 0.62f).toInt(),
                    (Color.blue(c) * 0.62f).toInt()
                )
            }
            out.setPixels(pixels, 0, BACKDROP_W, 0, 0, BACKDROP_W, BACKDROP_H)
            return out
        }

        private fun boxBlur(pixels: IntArray, w: Int, h: Int, radius: Int) {
            blurLines(pixels, count = h, length = w, step = 1, lineStep = w, radius = radius)
            blurLines(pixels, count = w, length = h, step = w, lineStep = 1, radius = radius)
        }

        private fun blurLines(
            pixels: IntArray, count: Int, length: Int, step: Int, lineStep: Int, radius: Int
        ) {
            val line = IntArray(length)
            val window = radius * 2 + 1
            for (n in 0 until count) {
                val start = n * lineStep
                for (i in 0 until length) line[i] = pixels[start + i * step]
                var r = 0
                var g = 0
                var b = 0
                for (i in -radius..radius) {
                    val c = line[i.coerceIn(0, length - 1)]
                    r += Color.red(c)
                    g += Color.green(c)
                    b += Color.blue(c)
                }
                for (i in 0 until length) {
                    pixels[start + i * step] = Color.rgb(r / window, g / window, b / window)
                    val add = line[(i + radius + 1).coerceAtMost(length - 1)]
                    val drop = line[(i - radius).coerceAtLeast(0)]
                    r += Color.red(add) - Color.red(drop)
                    g += Color.green(add) - Color.green(drop)
                    b += Color.blue(add) - Color.blue(drop)
                }
            }
        }

        private fun dominantColour(backdrop: Bitmap): FloatArray {
            var r = 0L
            var g = 0L
            var b = 0L
            var n = 0L
            for (y in 0 until backdrop.height step 4) {
                for (x in 0 until backdrop.width step 4) {
                    val c = backdrop.getPixel(x, y)
                    r += Color.red(c)
                    g += Color.green(c)
                    b += Color.blue(c)
                    n++
                }
            }
            val hsv = FloatArray(3)
            Color.RGBToHSV((r / n).toInt(), (g / n).toInt(), (b / n).toInt(), hsv)
            return hsv
        }
    }
}
