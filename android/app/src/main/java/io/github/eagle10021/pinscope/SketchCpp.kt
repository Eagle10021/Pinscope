package io.github.eagle10021.pinscope

// The Arduino IDE's .ino handling: include Arduino.h and declare functions before they are used
object Sketch {
    private val SKIP = setOf("if", "for", "while", "switch", "else", "return", "do", "sizeof", "catch")
    private val DEF = Regex("""(?m)^[ \t]*((?:[A-Za-z_][\w:<>,]*[ \t*&]+)+?)([A-Za-z_]\w*)[ \t]*\(([^;{}]*)\)[ \t\r\n]*(?:const[ \t\r\n]*)?\{""")

    fun toCpp(src: String): String {
        val clean = blankOut(src)
        // brace depth at each position, so only top-level functions count
        val depth = IntArray(clean.length + 1)
        var d = 0
        for (i in clean.indices) { depth[i] = d; if (clean[i] == '{') d++ else if (clean[i] == '}') d = maxOf(0, d - 1) }
        val protos = ArrayList<String>()
        var firstAt = -1
        for (m in DEF.findAll(clean)) {
            if (depth[m.range.first] != 0) continue
            val type = m.groupValues[1].trim(); val name = m.groupValues[2]; val params = m.groupValues[3]
            if (name in SKIP || type.split(Regex("\\s+")).any { it in SKIP } || type.startsWith("#")) continue
            if ('=' in params) continue // default arguments must stay on the definition only
            if (firstAt < 0) firstAt = m.range.first
            protos += "$type $name(${src.substring(m.groups[3]!!.range).replace(Regex("\\s+"), " ").trim()});"
        }
        val sb = StringBuilder("#include <Arduino.h>\n#line 1 \"sketch.ino\"\n")
        if (firstAt < 0 || protos.isEmpty()) return sb.append(src).toString()
        val lineStart = src.lastIndexOf('\n', firstAt - 1) + 1
        val lineNo = src.substring(0, lineStart).count { it == '\n' } + 1
        sb.append(src, 0, lineStart)
        protos.forEach { sb.append(it).append('\n') }
        sb.append("#line $lineNo \"sketch.ino\"\n").append(src.substring(lineStart))
        return sb.toString()
    }

    // Replaces comments, strings and preprocessor lines with spaces, keeping positions
    private fun blankOut(s: String): String {
        val c = s.toCharArray()
        var i = 0
        fun blank(from: Int, to: Int) { for (k in from until minOf(to, c.size)) if (c[k] != '\n') c[k] = ' ' }
        while (i < c.size) {
            when {
                s.startsWith("//", i) -> { val e = s.indexOf('\n', i).let { if (it < 0) c.size else it }; blank(i, e); i = e }
                s.startsWith("/*", i) -> { val e = s.indexOf("*/", i + 2).let { if (it < 0) c.size else it + 2 }; blank(i, e); i = e }
                c[i] == '"' || c[i] == '\'' -> {
                    val q = c[i]; var e = i + 1
                    while (e < c.size && c[e] != q && c[e] != '\n') { if (c[e] == '\\') e++; e++ }
                    blank(i, e + 1); i = e + 1
                }
                c[i] == '#' && (i == 0 || s.lastIndexOf('\n', i - 1).let { nl -> s.substring(nl + 1, i).isBlank() }) -> {
                    val e = s.indexOf('\n', i).let { if (it < 0) c.size else it }; blank(i, e); i = e
                }
                else -> i++
            }
        }
        return String(c)
    }
}
