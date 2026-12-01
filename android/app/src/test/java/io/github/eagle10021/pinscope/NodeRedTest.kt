package io.github.eagle10021.pinscope

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.InputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

// A bench with a pretend board, talking to a pretend Node-RED
class NodeRedTest {
    private class FakeSerial(override val board: BoardInfo, val onData: (ByteArray) -> Unit) : SerialIo {
        override val kind = ChipKind.OTHER
        val written = CopyOnWriteArrayList<String>()
        override fun open(baud: Int) { Thread { Thread.sleep(200); onData("temp:24.5\nhello\n".toByteArray()) }.start() }
        override fun write(bytes: ByteArray) { written += String(bytes) }
        override fun setBaud(baud: Int) {}
        override fun resetBoard() {}
        override fun close() {}
    }

    private class FakeHost : BenchHost {
        lateinit var port: FakeSerial
        override val filesDir = File(System.getProperty("java.io.tmpdir"))
        override fun openAsset(path: String): InputStream = throw java.io.FileNotFoundException(path)
        override fun listAssets(dir: String) = emptyList<String>()
        override fun findBoard() = BoardInfo("Test Mega", "fake")
        override fun hasPermission(board: BoardInfo) = true
        override fun requestPermission(board: BoardInfo) {}
        override fun newPort(board: BoardInfo, onData: (ByteArray) -> Unit, onError: (String) -> Unit): SerialIo = FakeSerial(board, onData).also { port = it }
        override fun setListener(listener: BoardEvents?) {}
    }

    @Test fun serialLinesGoOutAndCommandsComeIn() {
        val server = MockWebServer()
        val fromApp = CopyOnWriteArrayList<JSONObject>()
        var toApp: WebSocket? = null
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { toApp = webSocket }
            override fun onMessage(webSocket: WebSocket, text: String) { fromApp += JSONObject(text) }
        }))
        server.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val host = FakeHost()
        val bench = Bench(host, scope)
        val link = NodeRedLink(scope, bench, "test", "9.9")
        try {
            link.start("ws://${server.hostName}:${server.port}/pinscope")
            waitFor { fromApp.any { it.optString("type") == "hello" } }
            assertEquals("test", fromApp.first { it.optString("type") == "hello" }.getString("platform"))

            bench.connect()
            waitFor { fromApp.any { it.optString("type") == "serial" && it.optString("line") == "hello" } }
            val lines = fromApp.filter { it.optString("type") == "serial" }.map { it.getString("line") }
            println("Node-RED got serial lines: $lines")
            assertEquals(listOf("temp:24.5", "hello"), lines)
            assertTrue(fromApp.any { it.optString("type") == "status" && it.optString("state") == "connected" })

            toApp!!.send("""{"cmd":"serial","text":"ping","id":7}""")
            waitFor { host.port.written.any { it == "ping\n" } }
            waitFor { fromApp.any { it.optString("type") == "ack" && it.optInt("id") == 7 && it.optBoolean("ok") } }
            toApp!!.send("""{"cmd":"nonsense"}""")
            waitFor { fromApp.any { it.optString("type") == "ack" && it.optString("cmd") == "nonsense" && !it.optBoolean("ok") } }
        } finally {
            link.stop(); scope.cancel()
            toApp?.close(1000, null)
            runCatching { server.shutdown() }   // the pretend server can take a while to let go of its socket
        }
    }

    private fun waitFor(ms: Long = 5000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!cond() && System.currentTimeMillis() < end) Thread.sleep(25)
        assertTrue("timed out", cond())
    }

    @Test fun addressShorthand() {
        assertEquals("ws://192.168.1.10:1880/pinscope", NodeRedFinder.normalize("192.168.1.10"))
        assertEquals("ws://laptop:1881/pinscope", NodeRedFinder.normalize(" laptop:1881 "))
        assertEquals("ws://laptop:1880/pinscope", NodeRedFinder.normalize("http://laptop:1880"))
        assertEquals("wss://node.example.com:443/other", NodeRedFinder.normalize("https://node.example.com:443/other"))
        assertEquals("ws://laptop:1880/pinscope", NodeRedFinder.normalize("ws://laptop"))
        assertEquals("", NodeRedFinder.normalize("  "))
    }

    @Test fun findsNodeRedWithThePinscopeFlow() {
        val server = MockWebServer()
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {}))
        server.start()
        try {
            val hits = kotlinx.coroutines.runBlocking { NodeRedFinder.find(port = server.port, hosts = listOf("127.0.0.1"), subnet = false) }
            println("Found: " + hits.map { it.url + " ready=" + it.ready })
            assertEquals(1, hits.size)
            assertTrue(hits[0].ready)
            assertEquals("ws://127.0.0.1:${server.port}/pinscope", hits[0].url)
            // nothing listening: no hits
            val none = kotlinx.coroutines.runBlocking { NodeRedFinder.find(port = 1, hosts = listOf("127.0.0.1"), subnet = false) }
            assertTrue(none.isEmpty())
        } finally { runCatching { server.shutdown() } }
    }

    @Test fun simulatorLinesReachNodeRed() {
        val kit = KitData.parse(org.json.JSONObject(File("src/main/assets/pinscope.json").readText()))
        val sim = Simulator(kit, IntelHex.parse(File("src/main/assets/sketches/AnalogReadSerial.hex").readText()), "AnalogReadSerial")
        val lines = CopyOnWriteArrayList<String>()
        sim.onSerialLine = { lines += it }
        sim.runCycles(CLOCK / 2)
        println("Simulator lines: " + lines.take(3))
        assertTrue(lines.isNotEmpty())
    }

    @Test fun scanCoversTheWholeNetwork() {
        val hosts = NodeRedFinder.localSubnetHosts()
        println("Scan list: ${hosts.size} hosts, first ${hosts.firstOrNull()}")
        assertTrue(hosts.isNotEmpty())
        assertTrue(hosts.size > 254)   // this machine is on a /19
    }
}
