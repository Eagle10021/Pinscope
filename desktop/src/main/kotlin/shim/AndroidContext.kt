package android.content

import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.net.JarURLConnection
import java.util.Properties

// The few parts of Android's Context that the shared code uses, for the desktop build.
// Assets are files on the class path; "preferences" are properties files in the data folder.

class Context(val filesDir: File, val cacheDir: File) {
    val assets = AssetManager()
    val packageName = "io.github.eagle10021.pinscope"
    val contentResolver = ContentResolver()

    init { filesDir.mkdirs(); cacheDir.mkdirs() }

    fun getSharedPreferences(name: String, mode: Int = 0): SharedPreferences =
        prefs.getOrPut(name) { SharedPreferences(File(filesDir, "$name.properties")) }

    @Suppress("UNUSED_PARAMETER")
    fun <T> getSystemService(cls: Class<T>): T? = null

    fun startActivity(intent: Intent) = intent.open()

    private val prefs = HashMap<String, SharedPreferences>()

    class AssetManager {
        fun open(path: String): InputStream =
            Thread.currentThread().contextClassLoader.getResourceAsStream(path) ?: throw FileNotFoundException(path)

        // names directly inside a folder of the class path, from the folder or from the jar
        fun list(dir: String): Array<String>? {
            val urls = Thread.currentThread().contextClassLoader.getResources(dir.trimEnd('/')).toList()
            val names = sortedSetOf<String>()
            for (url in urls) {
                if (url.protocol == "file") File(url.toURI()).list()?.let { names += it }
                else if (url.protocol == "jar") {
                    val jar = (url.openConnection() as JarURLConnection).jarFile
                    val prefix = dir.trimEnd('/') + "/"
                    for (e in jar.entries()) if (e.name.startsWith(prefix) && e.name.length > prefix.length) {
                        names += e.name.substring(prefix.length).substringBefore('/')
                    }
                }
            }
            return if (names.isEmpty()) null else names.toTypedArray()
        }
    }

    class ContentResolver {
        fun openInputStream(uri: android.net.Uri): InputStream? = uri.file()?.inputStream()
    }
}

class SharedPreferences(private val file: File) {
    private val props = Properties().apply { if (file.exists()) file.inputStream().use { load(it) } }

    fun getString(key: String, def: String?): String? = props.getProperty(key, def)
    fun getBoolean(key: String, def: Boolean): Boolean = props.getProperty(key)?.toBooleanStrictOrNull() ?: def
    fun getInt(key: String, def: Int): Int = props.getProperty(key)?.toIntOrNull() ?: def
    fun getLong(key: String, def: Long): Long = props.getProperty(key)?.toLongOrNull() ?: def
    fun getFloat(key: String, def: Float): Float = props.getProperty(key)?.toFloatOrNull() ?: def
    fun contains(key: String) = props.containsKey(key)
    fun edit() = Editor()

    inner class Editor {
        private val changes = LinkedHashMap<String, String?>()
        fun putString(key: String, v: String?) = apply { changes[key] = v }
        fun putBoolean(key: String, v: Boolean) = apply { changes[key] = v.toString() }
        fun putInt(key: String, v: Int) = apply { changes[key] = v.toString() }
        fun putLong(key: String, v: Long) = apply { changes[key] = v.toString() }
        fun putFloat(key: String, v: Float) = apply { changes[key] = v.toString() }
        fun remove(key: String) = apply { changes[key] = null }
        fun clear() = apply { props.keys.map { it.toString() }.forEach { changes[it] = null } }
        fun commit(): Boolean {
            synchronized(props) {
                for ((k, v) in changes) if (v == null) props.remove(k) else props.setProperty(k, v)
                file.parentFile?.mkdirs()
                file.outputStream().use { props.store(it, null) }
            }
            return true
        }
        fun apply() { commit() }
    }
}

class Intent(val action: String, val data: android.net.Uri? = null) {
    fun open() {
        val u = data?.toString() ?: return
        runCatching { if (java.awt.Desktop.isDesktopSupported()) java.awt.Desktop.getDesktop().browse(java.net.URI(u)) else ProcessBuilder("xdg-open", u).start() }
    }
    companion object { const val ACTION_VIEW = "android.intent.action.VIEW" }
}
