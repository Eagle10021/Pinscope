package androidx.compose.ui.graphics

import android.graphics.Bitmap
import org.jetbrains.skia.Image

fun Bitmap.asImageBitmap(): ImageBitmap = Image.makeFromEncoded(encoded).toComposeImageBitmap()
