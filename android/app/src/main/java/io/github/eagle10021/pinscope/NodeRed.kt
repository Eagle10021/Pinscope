package io.github.eagle10021.pinscope

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

    // Connects (and keeps reconnecting every few seconds) until stop() is called
    fun start(url: String) {
        stop()
        val request = runCatching { Request.Builder().url(url.trim()).build() }.getOrNull()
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
            "serial" -> { bench.sendText(o.optString("text"), o.optString("ending", "\n")); ack(true) }
            "reset" -> { bench.resetBoard(); ack(true) }
            "connect" -> { bench.connect(); ack(true) }
            "disconnect" -> { bench.disconnect(); ack(true) }
            else -> ack(false, "unknown command")
        }
    }
}
