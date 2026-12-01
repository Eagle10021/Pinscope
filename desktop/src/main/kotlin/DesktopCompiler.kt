package io.github.eagle10021.pinscope

import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

// Compiles sketches for the Mega on this computer. It uses the Arduino IDE's arduino-cli when it can find one;
// otherwise a plain avr-gcc (from the package manager or the Arduino IDE's own copy) with the precompiled
// Arduino core and libraries that ship inside the app.
class OnDeviceCompiler(private val context: Context) {
    private val home = File(System.getProperty("user.home"))
    private val cli: File? = findTool("arduino-cli", listOf("/opt/arduino-ide/resources/app/lib/backend/resources/arduino-cli", "/usr/local/bin/arduino-cli"))
    private val gcc: File? = findTool("avr-g++", avrGccDirs().map { File(it, "avr-g++").path })
    private val root = File(context.cacheDir, "toolchain")
    private val sys = File(root, "sys")

    val available: Boolean get() = cli != null || gcc != null

    private fun findTool(name: String, extra: List<String>): File? {
        System.getenv("PATH")?.split(File.pathSeparatorChar)?.map { File(it, name) }?.firstOrNull { it.canExecute() }?.let { return it }
        return extra.map { File(it) }.firstOrNull { it.canExecute() }
    }

    private fun avrGccDirs(): List<String> {
        val base = File(home, ".arduino15/packages/arduino/tools/avr-gcc")
        return base.listFiles()?.map { File(it, "bin").path } ?: emptyList()
    }

    fun compile(source: String): CompileResult {
        val work = File(context.cacheDir, "build").apply { deleteRecursively(); mkdirs() }
        return when {
            cli != null -> viaCli(source, work)
            gcc != null -> viaGcc(source, work)
            else -> CompileResult(null, null, emptyList(), "No compiler found. Install the Arduino IDE, arduino-cli or avr-gcc.")
        }
    }

    // ---------- arduino-cli ----------
    private fun viaCli(source: String, work: File): CompileResult {
        val dir = File(work, "sketch").apply { mkdirs() }
        File(dir, "sketch.ino").writeText(source)
        val libs = listOf(File(home, "Arduino/libraries"), File(home, ".arduino15/libraries")).filter { it.isDirectory }.flatMap { listOf("--libraries", it.path) }
        val (code, out) = run(listOf(cli!!.path, "compile", "--fqbn", "arduino:avr:mega", "--build-path", File(work, "out").path) + libs + dir.path, work)
        val msg = out.replace(dir.path + "/", "")
        if (code != 0) return CompileResult(null, null, parseErrors(msg), msg.trim())
        val hex = File(work, "out/sketch.ino.hex").takeIf { it.exists() }?.readText() ?: return CompileResult(null, null, emptyList(), "The compiler made no hex file.\n$msg")
        return finish(hex, msg)
    }

    // ---------- avr-gcc with the bundled core and libraries ----------
    @Synchronized
    private fun prepare() {
        val stamp = File(root, "stamp")
        val version = AppInfo.version
        if (stamp.exists() && stamp.readText() == version && File(sys, "index.json").exists()) return
        root.deleteRecursively(); sys.mkdirs()
        ZipInputStream(context.assets.open("toolchain/sysroot.zip").buffered()).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                val f = File(sys, e.name).canonicalFile
                if (!f.path.startsWith(sys.canonicalPath)) continue
                if (e.isDirectory) f.mkdirs() else { f.parentFile.mkdirs(); f.outputStream().use { zin.copyTo(it) } }
            }
        }
        stamp.writeText(version)
    }

    private fun viaGcc(source: String, work: File): CompileResult {
        prepare()
        File(work, "sketch.cpp").writeText(Sketch.toCpp(source))
        val index = org.json.JSONObject(File(sys, "index.json").readText()).getJSONArray("libraries")
        val incs = (0 until index.length()).map { "-I" + File(sys, index.getJSONObject(it).getString("dir")).path }
        val archives = (0 until index.length()).mapNotNull { index.getJSONObject(it).optString("archive").takeIf { a -> a.isNotEmpty() && a != "null" }?.let { a -> File(sys, a).path } }
        val gpp = gcc!!.path
        val (c1, o1) = run(listOf(gpp, "-c", "-mmcu=atmega2560", "-DF_CPU=16000000L", "-DARDUINO=10607", "-DARDUINO_AVR_MEGA2560", "-DARDUINO_ARCH_AVR",
            "-Os", "-std=gnu++17", "-fpermissive", "-fno-exceptions", "-fno-threadsafe-statics", "-ffunction-sections", "-fdata-sections", "-Wall", "-Wno-unused-variable",
            "-I$sys/arduino/core", "-I$sys/arduino/variant") + incs + listOf("sketch.cpp", "-o", "sketch.o"), work)
        if (c1 != 0) return CompileResult(null, null, parseErrors(o1), o1.trim())
        val (c2, o2) = run(listOf(gpp, "-mmcu=atmega2560", "-Os", "-Wl,--gc-sections", "-o", "sketch.elf", "sketch.o", "-Wl,--start-group", "$sys/arduino/core.a") + archives + listOf("-lm", "-Wl,--end-group"), work)
        if (c2 != 0) return CompileResult(null, null, emptyList(), o2.trim())
        val objcopy = File(gcc.parentFile, "avr-objcopy").takeIf { it.canExecute() } ?: File("avr-objcopy")
        val (c3, o3) = run(listOf(objcopy.path, "-O", "ihex", "-R", ".eeprom", "sketch.elf", "sketch.hex"), work)
        if (c3 != 0) return CompileResult(null, null, emptyList(), o3.trim())
        return finish(File(work, "sketch.hex").readText(), o1)
    }

    private fun finish(hex: String, log: String): CompileResult {
        val size = runCatching { IntelHex.parse(hex).size }.getOrNull()
        if (size != null && size > 253952) return CompileResult(null, size, emptyList(), "The sketch is ${size / 1024} KB; the Mega has room for 248 KB.")
        return CompileResult(hex, size, parseErrors(log).filter { it.warning }, log.trim())
    }

    private fun run(cmd: List<String>, dir: File): Pair<Int, String> {
        val p = ProcessBuilder(cmd).directory(dir).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(180, TimeUnit.SECONDS)) { p.destroyForcibly(); return -1 to "The compiler took too long." }
        return p.exitValue() to out
    }

    companion object {
        fun parseErrors(msg: String) = Regex("""sketch\.(?:ino|cpp):(\d+):(\d+): (error|warning|fatal error): (.*)""").findAll(msg).map {
            CompileError(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[4], it.groupValues[3] == "warning")
        }.toList()
    }
}
