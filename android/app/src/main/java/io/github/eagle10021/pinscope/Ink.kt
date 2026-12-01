package io.github.eagle10021.pinscope

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

// ---------- photo annotations ----------

data class InkStroke(val points: List<Offset>, val color: Int, val width: Float) // image pixels

val INK_COLORS = listOf(Color(0xFFFFC95C), Color(0xFFF87171), Color(0xFF22D3EE), Color.White)

object InkStore {
    private const val KEY = "ink"
    fun load(context: Context): List<InkStroke> = runCatching {
        val a = JSONArray(context.getSharedPreferences("pinscope", 0).getString(KEY, "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i); val p = o.getJSONArray("p")
            InkStroke((0 until p.length() / 2).map { Offset(p.getDouble(2 * it).toFloat(), p.getDouble(2 * it + 1).toFloat()) }, o.getInt("c"), o.getDouble("w").toFloat())
        }
    }.getOrDefault(emptyList())

    fun save(context: Context, ink: List<InkStroke>) {
        val a = JSONArray()
        ink.forEach { s -> a.put(JSONObject().apply { put("c", s.color); put("w", s.width.toDouble()); put("p", JSONArray().apply { s.points.forEach { put(it.x.toDouble()); put(it.y.toDouble()) } }) }) }
        context.getSharedPreferences("pinscope", 0).edit().putString(KEY, a.toString()).apply()
    }

    fun clear(context: Context) = context.getSharedPreferences("pinscope", 0).edit().remove(KEY).apply()

    // Photo with the notes drawn on it, saved to Pictures/Pinscope
    fun export(context: Context, photo: Bitmap, ink: List<InkStroke>): Boolean = runCatching {
        val out = photo.copy(Bitmap.Config.ARGB_8888, true)
        val c = AndroidCanvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        for (s in ink) {
            if (s.points.size < 2) continue
            paint.color = s.color; paint.strokeWidth = s.width
            val path = android.graphics.Path().apply { moveTo(s.points[0].x, s.points[0].y); s.points.drop(1).forEach { lineTo(it.x, it.y) } }
            c.drawPath(path, paint)
        }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Pinscope ${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Pinscope")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
        context.contentResolver.openOutputStream(uri)!!.use { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        true
    }.getOrDefault(false)
}
