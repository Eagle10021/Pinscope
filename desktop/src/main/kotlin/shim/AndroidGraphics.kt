package android.graphics

import java.io.InputStream

// Just enough of Bitmap and BitmapFactory to decode the part pictures
class Bitmap(val encoded: ByteArray)

object BitmapFactory {
    fun decodeStream(input: InputStream): Bitmap = Bitmap(input.readBytes())
    fun decodeFile(path: String): Bitmap? = runCatching { Bitmap(java.io.File(path).readBytes()) }.getOrNull()
}
