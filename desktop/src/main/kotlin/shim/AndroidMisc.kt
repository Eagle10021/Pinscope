package android.net

import java.io.File

class Uri(private val text: String) {
    val lastPathSegment: String? get() = text.substringAfterLast('/').ifEmpty { null }
    val path: String get() = text.removePrefix("file://").removePrefix("file:")
    fun file(): File? = if (text.startsWith("file:") || text.startsWith("/")) File(path) else null
    override fun toString() = text
    companion object { fun parse(s: String) = Uri(s) }
}
