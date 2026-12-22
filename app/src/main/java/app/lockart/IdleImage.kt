package app.lockart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import java.io.IOException

/** The photo the wallpaper shows when no music is playing. */
object IdleImage {
    private const val MAX_SIDE = 2400

    private fun file(context: Context) = File(context.filesDir, "idle.jpg")

    fun load(context: Context): Bitmap? {
        val file = file(context)
        return if (file.exists()) BitmapFactory.decodeFile(file.path) else null
    }

    /** Saves a private copy of the chosen photo. Call off the main thread. */
    @Throws(IOException::class)
    fun save(context: Context, uri: Uri) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > MAX_SIDE) {
                val scale = MAX_SIDE.toFloat() / longest
                decoder.setTargetSize(
                    maxOf(1, (info.size.width * scale).toInt()),
                    maxOf(1, (info.size.height * scale).toInt())
                )
            }
        }
        file(context).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    }
}
