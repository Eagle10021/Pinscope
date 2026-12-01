package io.github.eagle10021.pinscope

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// The app's state on a desktop: the same screens as the phone app, minus the camera pages.
class AppViewModel(private val appCtx: Context, val scope: CoroutineScope) {
    val appContext: Context get() = appCtx
    val kit = KitData.load(appCtx)
    val bench = Bench(DesktopBenchHost(appCtx), scope)
    val nodeRed = NodeRedLink(scope, bench, "linux", AppInfo.version)
    private val prefs = appCtx.getSharedPreferences("pinscope", 0)

    // where the Node-RED link connects, and whether it was on last time
    var nodeRedUrl: String
        get() = prefs.getString("nodeRedUrl", "") ?: ""
        set(v) { prefs.edit().putString("nodeRedUrl", v).apply() }
    fun setNodeRed(on: Boolean, url: String) {
        nodeRedUrl = url
        prefs.edit().putBoolean("nodeRedOn", on).apply()
        if (!on) nodeRed.stop()
        else if (url.isBlank()) nodeRed.startAuto { found -> nodeRedUrl = found }
        else nodeRed.start(url)
    }
    init { if (prefs.getBoolean("nodeRedOn", false)) { if (nodeRedUrl.isNotBlank()) nodeRed.start(nodeRedUrl) else nodeRed.startAuto { found -> nodeRedUrl = found } } }

    var tab by mutableStateOf(Tab.BOARD)
    var filter by mutableStateOf<Filter>(Filter.All)
    var selectedPin by mutableStateOf<Int?>(null)
    var openPart by mutableStateOf<String?>(null)
    var editingSketch by mutableStateOf<java.io.File?>(null)
    var instrument by mutableStateOf<Instrument?>(null)
    var showLabels by mutableStateOf(true)
    var showLive by mutableStateOf(true)
    val photo: Any? get() = null   // no photos on a desktop: the camera pages are phone-only

    // ---------- wiring sketchpad ----------
    var wires by mutableStateOf(WireStore.load(appCtx))
        private set
    var fingerDraws by mutableStateOf(false) // off: dragging pans; on: dragging from a pin draws a wire
    var editingWire by mutableStateOf<Long?>(null)

    fun addWire(w: Wire) { wires = wires + w; WireStore.save(appCtx, wires); editingWire = w.id }
    fun updateWire(w: Wire) { wires = wires.map { if (it.id == w.id) w else it }; WireStore.save(appCtx, wires) }
    fun removeWire(id: Long) { wires = wires.filter { it.id != id }; WireStore.save(appCtx, wires); if (editingWire == id) editingWire = null }
    fun clearWires() { wires = emptyList(); WireStore.save(appCtx, wires) }
    fun wiresToSketch() { editingSketch = SketchStore.create(appCtx, "wiring", WireStore.sketch(kit, wires)); tab = Tab.BENCH }

    // ---------- simulator ----------
    var sim by mutableStateOf<Simulator?>(null)
        private set

    // Parts come from the sketch itself when it says what it uses; otherwise the last set-up, then the drawn wires
    fun simulate(image: ByteArray, name: String, source: String? = null) {
        sim?.stop()
        val s = Simulator(kit, image, name)
        s.onSerialLine = { nodeRed.simLine(it) }
        nodeRed.simInput = { text -> s.send(text) }
        val hints = source?.let { runCatching { SketchParts.hints(it) }.getOrNull() }.orEmpty()
        hints.forEach { h -> s.addPart(createPart(h.type, h.pins).also { SketchParts.configure(it, h.opts) }) }
        val inferred = if (hints.isNotEmpty()) emptyList() else source?.let { runCatching { SketchParts.infer(it) }.getOrNull() }.orEmpty()
        val saved = if (hints.isNotEmpty()) hints.map { it.type to it.pins } else inferred.ifEmpty { loadSimParts() }
        if (hints.isEmpty()) saved.forEach { (t, pins) -> s.addPart(createPart(t, pins).also { p -> if (source != null && inferred.isNotEmpty()) SketchParts.configureFromSource(p, source) }) }
        // no parts yet: start from the wires drawn on the Board tab, guessing the part from each label
        if (saved.isEmpty()) for (w in wires) {
            val pin = kit.pins.getOrNull(w.from)?.num ?: continue
            val l = w.label.lowercase()
            val t = when {
                Regex("led|light|lamp").containsMatchIn(l) -> PartType.LED
                Regex("button|btn|switch|key").containsMatchIn(l) -> PartType.BUTTON
                Regex("buzz|beep|speaker|piezo").containsMatchIn(l) -> PartType.BUZZER
                Regex("servo").containsMatchIn(l) -> PartType.SERVO
                Regex("pot|knob|dial").containsMatchIn(l) && pin >= 54 -> PartType.POT
                Regex("ldr|photo").containsMatchIn(l) && pin >= 54 -> PartType.PHOTO
                Regex("pir|motion").containsMatchIn(l) -> PartType.PIR
                Regex("dht|humid|temp").containsMatchIn(l) && pin < 54 -> PartType.DHT11
                Regex("tilt").containsMatchIn(l) -> PartType.TILT
                Regex("relay").containsMatchIn(l) -> PartType.RELAY
                else -> null
            } ?: continue
            s.addPart(createPart(t, intArrayOf(pin)))
        }
        s.start()
        sim = s
        tab = Tab.BENCH
    }
    fun saveSimPartsLater(s: Simulator) { scope.launch { kotlinx.coroutines.delay(300); if (sim === s) saveSimParts() } }
    fun closeSim() { sim?.stop(); sim = null; nodeRed.simInput = null }

    // the parts set-up is remembered between runs
    fun saveSimParts() {
        val s = sim ?: return
        val a = org.json.JSONArray()
        s.parts.forEach { p -> a.put(org.json.JSONObject().put("t", p.type.name).put("p", org.json.JSONArray(p.pins.toList()))) }
        prefs.edit().putString("simParts", a.toString()).apply()
    }
    private fun loadSimParts(): List<Pair<PartType, IntArray>> = runCatching {
        val a = org.json.JSONArray(prefs.getString("simParts", "[]"))
        (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            val t = runCatching { PartType.valueOf(o.getString("t")) }.getOrNull() ?: return@mapNotNull null
            val p = o.getJSONArray("p"); t to IntArray(p.length()) { p.getInt(it) }
        }
    }.getOrDefault(emptyList())


    fun showPartOnBoard(id: String) {
        filter = Filter.Part(id)
        selectedPin = null
        openPart = null
        tab = Tab.BOARD
    }

    fun close() { nodeRed.stop(); bench.close() }
}
