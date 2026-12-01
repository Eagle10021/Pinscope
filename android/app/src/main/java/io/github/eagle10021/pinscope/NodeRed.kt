package io.github.eagle10021.pinscope

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

// A link between the bench and Node-RED over a WebSocket (a "websocket in/out" pair on a Node-RED listener).
// Pinscope sends what the board does as JSON lines of text; Node-RED can send commands back.
// The message formats are described in docs/NODE-RED.md.

sealed interface NodeRedState {
    data object Off : NodeRedState
    data object Searching : NodeRedState
    data class Connecting(val url: String) : NodeRedState
    data class Connected(val url: String) : NodeRedState
    data class Retrying(val url: String, val reason: String) : NodeRedState
    data class Invalid(val reason: String) : NodeRedState
}

class NodeRedLink(
    private val scope: CoroutineScope,
    private val bench: Bench,
    private val platform: String,
    private val version: String,
) {
    private val _state = MutableStateFlow<NodeRedState>(NodeRedState.Off)
    val state: StateFlow<NodeRedState> = _state
    private val _sent = MutableStateFlow(0L)
    val sent: StateFlow<Long> = _sent
    private val _received = MutableStateFlow(0L)
    val received: StateFlow<Long> = _received

    private val client = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()
    @Volatile private var socket: WebSocket? = null
    private var job: Job? = null

    // The simulator can stand in for a board: its serial lines go out like a board's, and "serial" commands reach it
    @Volatile var simInput: ((String) -> Unit)? = null
    fun simLine(line: String) { send(JSONObject().put("type", "serial").put("line", line).put("source", "simulator")) }

    // Connects (and keeps reconnecting every few seconds) until stop() is called
    fun start(rawUrl: String) {
        stop()
        val url = NodeRedFinder.normalize(rawUrl)
        val request = runCatching { Request.Builder().url(url).build() }.getOrNull()
        if (request == null) { _state.value = NodeRedState.Invalid("That is not a valid address. Try ws://192.168.1.10:1880/pinscope"); return }
        job = scope.launch(Dispatchers.IO) {
            while (isActive) {
                _state.value = NodeRedState.Connecting(url)
                val closed = CompletableDeferred<String>()
                val ws = client.newWebSocket(request, object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        _state.value = NodeRedState.Connected(url)
                        hello(webSocket)
                    }
                    override fun onMessage(webSocket: WebSocket, text: String) { _received.value++; handle(text) }
                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { closed.complete(reason.ifBlank { "Closed" }) }
                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { closed.complete(t.message ?: "Could not connect") }
                })
                socket = ws
                val forwarding = launch { forward() }
                val why = try { closed.await() } finally { forwarding.cancel(); ws.cancel(); socket = null }
                _state.value = NodeRedState.Retrying(url, why)
                delay(3000)
            }
        }
    }

    // No address needed: looks for Node-RED on this computer and the local network, then connects to the first one
    // that has the Pinscope flow. Keeps looking every few seconds until it finds one. `onFound` gets the address.
    fun startAuto(onFound: (String) -> Unit = {}) {
        stop()
        job = scope.launch(Dispatchers.IO) {
            while (isActive) {
                _state.value = NodeRedState.Searching
                val hit = NodeRedFinder.find().firstOrNull { it.ready }
                if (hit != null) { onFound(hit.url); start(hit.url); return@launch }
                delay(4000)
            }
        }
    }

    fun stop() {
        job?.cancel(); job = null
        socket?.close(1000, "Pinscope stopped sending"); socket = null
        _state.value = NodeRedState.Off
    }

    // ---------- Pinscope to Node-RED ----------
    private fun send(o: JSONObject) {
        val ws = socket ?: return
        if (ws.send(o.put("t", System.currentTimeMillis()).toString())) _sent.value++
    }

    private fun hello(ws: WebSocket) {
        val link = bench.link.value
        ws.send(JSONObject().put("type", "hello").put("app", "pinscope").put("platform", platform).put("version", version)
            .put("board", (link as? Conn.Connected)?.name).put("mode", bench.mode.value.name.lowercase()).toString())
        _sent.value++
    }

    private suspend fun forward() = kotlinx.coroutines.coroutineScope {
        // serial lines the board printed
        launch {
            var last = bench.lines.value.lastOrNull()?.id ?: -1L
            bench.lines.collect { lines ->
                for (l in lines) if (l.id > last) {
                    last = l.id
                    if (l.kind == LineKind.IN) send(JSONObject().put("type", "serial").put("line", l.text))
                }
            }
        }
        // connection changes
        launch {
            bench.link.collect { c ->
                val o = JSONObject().put("type", "status")
                when (c) {
                    is Conn.Connected -> o.put("state", "connected").put("board", c.name).put("mode", c.mode.name.lowercase()).put("baud", c.baud)
                    is Conn.Connecting -> o.put("state", "connecting").put("board", c.name)
                    is Conn.Found -> o.put("state", "found").put("board", c.name)
                    is Conn.Failed -> o.put("state", "failed").put("message", c.message)
                    Conn.Asking -> o.put("state", "asking")
                    Conn.NoBoard -> o.put("state", "none")
                }
                send(o)
            }
        }
        // Firmata pin changes (digital levels, PWM, analog readings with their voltage)
        launch {
            var seen = HashMap<Int, Pair<PinMode?, Int>>()
            bench.firmata.collect { fs ->
                val now = HashMap<Int, Pair<PinMode?, Int>>()
                for (p in fs.pins.values) {
                    val key = p.mode to p.value
                    now[p.number] = key
                    if (p.mode == null || seen[p.number] == key) continue
                    val o = JSONObject().put("type", if (p.mode == PinMode.ANALOG) "analog" else "pin").put("pin", p.number)
                        .put("mode", p.mode.name.lowercase()).put("value", p.value)
                    if (p.mode == PinMode.ANALOG) { o.put("channel", p.analogChannel); o.put("volts", Math.round(p.value * 5000.0 / 1023) / 1000.0) }
                    send(o)
                }
                seen = now
                delay(100) // at most about 10 updates a second
            }
        }
        // uploads
        launch {
            bench.upload.collect { u ->
                val o = JSONObject().put("type", "upload")
                when (u) {
                    UploadState.Idle -> return@collect
                    is UploadState.Running -> o.put("state", "running").put("name", u.name).put("progress", (u.progress * 100).toInt())
                    is UploadState.Done -> o.put("state", "done").put("name", u.name).put("bytes", u.bytes)
                    is UploadState.Failed -> o.put("state", "failed").put("name", u.name).put("message", u.message)
                }
                send(o)
            }
        }
        // fast scope: one summary per capture, at most twice a second
        launch {
            bench.scopeFrame.collect { f ->
                if (f == null || f.samples.isEmpty()) return@collect
                val v = f.samples.map { (it.toInt() and 0xFF) * 5.0 / 255 }
                send(JSONObject().put("type", "scope").put("rateHz", f.rateHz).put("triggered", f.triggered)
                    .put("min", v.min()).put("max", v.max()).put("mean", v.average()).put("samples", v.size))
                delay(500)
            }
        }
    }

    // ---------- Node-RED to Pinscope ----------
    // {"cmd": "digitalWrite", "pin": 13, "value": 1}, "analogWrite", "pinMode", "servo", "serial", "reset", "connect", "disconnect"
    private fun handle(text: String) {
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return
        val cmd = o.optString("cmd").ifEmpty { return }
        val id = if (o.has("id")) o.get("id") else null
        fun ack(ok: Boolean, message: String? = null) = send(JSONObject().put("type", "ack").put("cmd", cmd).put("ok", ok).apply {
            if (id != null) put("id", id); if (message != null) put("message", message)
        })
        val pin = o.optInt("pin", -1)
        when (cmd) {
            "digitalWrite" -> if (pin >= 0) { bench.digitalWrite(pin, o.optInt("value", 0) != 0); ack(true) } else ack(false, "pin is missing")
            "analogWrite" -> if (pin >= 0) { bench.analogWrite(pin, o.optInt("value", 0).coerceIn(0, 255)); ack(true) } else ack(false, "pin is missing")
            "servo" -> if (pin >= 0) { bench.analogWrite(pin, o.optInt("angle", 90).coerceIn(0, 180)); ack(true) } else ack(false, "pin is missing")
            "pinMode" -> {
                val m = PinMode.entries.firstOrNull { it.name.equals(o.optString("mode"), true) }
                if (pin >= 0 && m != null) { bench.setPinMode(pin, m); ack(true) } else ack(false, "pin or mode is missing")
            }
            "serial" -> { val sim = simInput; if (sim != null) sim(o.optString("text") + o.optString("ending", "\n")) else bench.sendText(o.optString("text"), o.optString("ending", "\n")); ack(true) }
            "reset" -> { bench.resetBoard(); ack(true) }
            "connect" -> { bench.connect(); ack(true) }
            "disconnect" -> { bench.disconnect(); ack(true) }
            else -> ack(false, "unknown command")
        }
    }
}

class NodeRedHit(val url: String, val host: String, val ready: Boolean)

// Works out the WebSocket address from whatever was typed, and finds Node-RED on the network
object NodeRedFinder {
    const val PORT = 1880
    const val PATH = "/pinscope"

    // "192.168.1.10", "laptop:1881", "http://laptop:1880" and "ws://laptop:1880/other" all become full addresses
    fun normalize(input: String): String {
        var t = input.trim()
        if (t.isEmpty()) return t
        t = t.replace(Regex("^https://", RegexOption.IGNORE_CASE), "wss://").replace(Regex("^http://", RegexOption.IGNORE_CASE), "ws://")
        if (!t.startsWith("ws://", true) && !t.startsWith("wss://", true)) t = "ws://$t"
        val scheme = t.substringBefore("://").lowercase()
        val rest = t.substringAfter("://")
        val hostPort = rest.substringBefore('/')
        val path = rest.substring(hostPort.length)
        val hp = if (':' in hostPort) hostPort else "$hostPort:$PORT"
        return "$scheme://$hp" + if (path.isEmpty() || path == "/") PATH else path
    }

    // This computer first, then the other addresses on the same /24 network as each of its own
    fun localSubnetHosts(): List<String> {
        val out = LinkedHashSet<String>()
        runCatching {
            for (nic in java.net.NetworkInterface.getNetworkInterfaces().toList()) {
                if (!nic.isUp || nic.isLoopback) continue
                for (ia in nic.interfaceAddresses) {
                    val a = ia.address as? java.net.Inet4Address ?: continue
                    val b = a.address.map { it.toInt() and 0xFF }
                    val tailscale = b[0] == 100 && b[1] in 64..127
                    if (tailscale || ia.networkPrefixLength >= 30 || b[0] == 169) continue
                    // the whole local network (a phone can sit in another /24 of a /19), but never more than a /18
                    val prefix = maxOf(18, ia.networkPrefixLength.toInt())
                    val ip = b.fold(0L) { acc, v -> (acc shl 8) or v.toLong() }
                    val mask = (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
                    val first = (ip and mask) + 1
                    val last = (ip and mask) + (mask.inv() and 0xFFFFFFFFL) - 1
                    // same /24 first, then the rest
                    val near = (ip and 0xFFFFFF00L)
                    fun s(v: Long) = "${v shr 24 and 255}.${v shr 16 and 255}.${v shr 8 and 255}.${v and 255}"
                    for (v in near + 1..near + 254) if (v != ip) out += s(v)
                    for (v in first..last) if (v != ip && (v and 0xFFFFFF00L) != near && (v and 255L) in 1L..254L) out += s(v)
                }
            }
        }
        return out.toList()
    }

    // The firewall rule for the computer that runs Node-RED, using this device's own network (a.b.0.0/16)
    fun firewallRule(): String {
        val net = runCatching {
            java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                .flatMap { it.interfaceAddresses }.mapNotNull { it.address as? java.net.Inet4Address }
                .map { a -> a.address.map { it.toInt() and 0xFF } }
                .firstOrNull { !(it[0] == 100 && it[1] in 64..127) && it[0] != 169 }?.let { "${it[0]}.${it[1]}.0.0/16" }
        }.getOrNull() ?: "192.168.0.0/16"
        return "sudo ufw allow from $net to any port $PORT proto tcp"
    }

    // Looks for Node-RED on port 1880. A hit is "ready" when it also has the Pinscope WebSocket path.
    suspend fun find(
        port: Int = PORT, hosts: List<String> = listOf("127.0.0.1"), subnet: Boolean = true,
        onHit: (NodeRedHit) -> Unit = {},
    ): List<NodeRedHit> = kotlinx.coroutines.coroutineScope {
        val targets = LinkedHashSet<String>().apply { addAll(hosts); if (subnet) addAll(localSubnetHosts()) }
        val gate = kotlinx.coroutines.sync.Semaphore(256)
        val found = java.util.concurrent.CopyOnWriteArrayList<NodeRedHit>()
        targets.map { h -> async(Dispatchers.IO) { gate.acquire(); try { probe(h, port)?.let { found += it; onHit(it) } } finally { gate.release() } } }
            .forEach { it.await() }
        found.sortedWith(compareByDescending<NodeRedHit> { it.ready }.thenBy { it.host })
    }

    private val probeClient = OkHttpClient.Builder().connectTimeout(1500, TimeUnit.MILLISECONDS).readTimeout(1500, TimeUnit.MILLISECONDS).build()

    private fun probe(host: String, port: Int): NodeRedHit? {
        try { java.net.Socket().use { it.connect(java.net.InetSocketAddress(host, port), 200) } } catch (_: Exception) { return null }
        val url = "ws://$host:$port$PATH"
        if (handshake(url)) return NodeRedHit(url, host, true)
        // something answers on the port: is it Node-RED without the Pinscope flow?
        val isNodeRed = runCatching {
            probeClient.newCall(Request.Builder().url("http://$host:$port/").build()).execute().use { it.body?.string()?.contains("Node-RED", true) == true }
        }.getOrDefault(false)
        return if (isNodeRed) NodeRedHit(url, host, false) else null
    }

    private fun handshake(url: String): Boolean {
        val done = java.util.concurrent.CountDownLatch(1)
        var ok = false
        val ws = probeClient.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { ok = true; done.countDown() }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { done.countDown() }
        })
        done.await(2, TimeUnit.SECONDS)
        ws.cancel()
        return ok
    }
}
