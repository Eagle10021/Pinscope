package io.github.eagle10021.pinscope

import android.content.Context
import android.system.Os
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

// Compiles Arduino sketches for the Mega on the phone itself (tools/build-toolchain.py).
// GCC's programs are musl builds shipped as native libraries; each one runs through musl's loader.

class OnDeviceCompiler(private val context: Context) {
    private val nativeDir = File(context.applicationInfo.nativeLibraryDir)
    private val root = File(context.filesDir, "toolchain")
    private val sys = File(root, "sys")
    private val libDir = File(root, "lib")

    val available: Boolean get() = File(nativeDir, "libpscc1plus.so").exists() && File(nativeDir, "libpsmusl.so").exists()

    // Unpacks the sysroot and links the shared libraries under the names the programs ask for
    @Synchronized
    private fun prepare() {
        val stamp = File(root, "stamp")
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
        if (stamp.exists() && stamp.readText() == version && File(sys, "index.json").exists()) return
        root.deleteRecursively()
        sys.mkdirs(); libDir.mkdirs()
        ZipInputStream(context.assets.open("toolchain/sysroot.zip").buffered()).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                val out = File(sys, e.name)
                if (!out.canonicalPath.startsWith(sys.canonicalPath)) continue
                if (e.isDirectory) out.mkdirs() else { out.parentFile?.mkdirs(); out.outputStream().use { zin.copyTo(it) } }
            }
        }
        val links = JSONObject(context.assets.open("toolchain/native.json").bufferedReader().use { it.readText() }).getJSONObject("links")
        for (soname in links.keys()) Os.symlink(File(nativeDir, links.getString(soname)).path, File(libDir, soname).path)
        stamp.writeText(version)
    }

    private fun run(tool: String, args: List<String>, dir: File): Pair<Int, String> {
        val cmd = listOf(File(nativeDir, "libpsmusl.so").path, "--library-path", libDir.path, File(nativeDir, tool).path) + args
        val p = ProcessBuilder(cmd).directory(dir).redirectErrorStream(true).apply { environment()["TMPDIR"] = context.cacheDir.path }.start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(120, TimeUnit.SECONDS)) { p.destroyForcibly(); return -1 to "Timed out" }
        return p.exitValue() to out
    }

    fun compile(source: String): CompileResult {
        prepare()
        val work = File(context.cacheDir, "build").apply { deleteRecursively(); mkdirs() }
        File(work, "sketch.cpp").writeText(Sketch.toCpp(source))
        val index = JSONObject(File(sys, "index.json").readText()).getJSONArray("libraries")
        val libIncludes = (0 until index.length()).map { "-I" + File(sys, index.getJSONObject(it).getString("dir")).path }
        val archives = (0 until index.length()).mapNotNull { index.getJSONObject(it).optString("archive").takeIf { a -> a.isNotEmpty() && a != "null" }?.let { a -> File(sys, a).path } }

        val cc = listOf(
            "-quiet", "-nostdinc",
            "-isystem", "$sys/gcc/include", "-isystem", "$sys/gcc/include-fixed", "-isystem", "$sys/avr/include",
            "-I$sys/arduino/core", "-I$sys/arduino/variant",
        ) + libIncludes + listOf(
            "-mmcu=avr6", "-mn-flash=4", "-mno-skip-bug",
            "-D__AVR_ATmega2560__", "-D__AVR_DEVICE_NAME__=atmega2560", "-D__AVR_RODATA_IN_RAM__=1",
            "-DF_CPU=16000000L", "-DARDUINO=10607", "-DARDUINO_AVR_MEGA2560", "-DARDUINO_ARCH_AVR",
            "-Os", "-std=gnu++17", "-fpermissive", "-fno-exceptions", "-fno-threadsafe-statics",
            "-ffunction-sections", "-fdata-sections", "-Wall", "-Wno-unused-variable",
            "sketch.cpp", "-o", "sketch.s",
        )
        val (ccCode, ccOut) = run("libpscc1plus.so", cc, work)
        if (ccCode != 0) return failure(ccOut)
        val (asCode, asOut) = run("libpsas.so", listOf("-mmcu=avr6", "-mno-skip-bug", "-mgcc-isr", "-o", "sketch.o", "sketch.s"), work)
        if (asCode != 0) return failure(asOut)
        val ld = listOf("-m", "avr6", "-T", "$sys/ldscripts/avr6.xn", "-Tdata", "0x800200", "--gc-sections", "-o", "sketch.elf",
            "$sys/avr/lib/crtatmega2560.o", "sketch.o", "--start-group", "$sys/arduino/core.a") + archives +
            listOf("$sys/gcc/libgcc.a", "$sys/avr/lib/libm.a", "$sys/avr/lib/libc.a", "$sys/avr/lib/libatmega2560.a", "--end-group")
        val (ldCode, ldOut) = run("libpsld.so", ld, work)
        if (ldCode != 0) return failure(ldOut)
        val (ocCode, ocOut) = run("libpsobjcopy.so", listOf("-O", "ihex", "-R", ".eeprom", "sketch.elf", "sketch.hex"), work)
        if (ocCode != 0) return failure(ocOut)
        val hex = File(work, "sketch.hex").readText()
        val size = runCatching { IntelHex.parse(hex).size }.getOrNull()
        if (size != null && size > 253952) return CompileResult(null, size, emptyList(), "The sketch is ${size / 1024} KB; the Mega has room for 248 KB.")
        // warnings still come back with a successful build
        return CompileResult(hex, size, parseErrors(ccOut).filter { it.warning }, ccOut.trim())
    }

    private fun failure(out: String): CompileResult {
        val msg = out.replace(Regex("""\S*/libps\w+\.so: """), "").replace(sys.path + "/", "").replace(Regex("""\([^()]*\.o\)"""), "").trim().ifEmpty { "Compile failed" }
        return CompileResult(null, null, parseErrors(msg), msg)
    }

    companion object {
        fun parseErrors(msg: String) = Regex("""sketch\.ino:(\d+):(\d+): (error|warning|fatal error): (.*)""").findAll(msg).map {
            CompileError(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[4], it.groupValues[3] == "warning")
        }.toList()
    }
}
