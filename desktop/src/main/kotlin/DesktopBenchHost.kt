package io.github.eagle10021.pinscope

import android.content.Context
import com.fazecast.jSerialComm.SerialPort
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.concurrent.thread

// The bench on a desktop: boards are serial ports. Linux needs no permission prompt, but the user must be allowed
// to open the port (the "uucp" or "dialout" group, depending on the distribution).
class DesktopBenchHost(private val context: Context) : BenchHost {
    private var listener: BoardEvents? = null
    @Volatile private var watching = true
    private var known: Set<String> = emptySet()

    override val filesDir: File get() = context.filesDir
    override fun openAsset(path: String): InputStream = context.assets.open(path)
    override fun listAssets(dir: String): List<String> = context.assets.list(dir)?.toList() ?: emptyList()

    // Arduino boards show up as ttyACM (genuine boards) or ttyUSB (clones with a CH340)
    private fun candidates(): List<SerialPort> = SerialPort.getCommPorts()
        .filter { it.systemPortName.startsWith("ttyACM") || it.systemPortName.startsWith("ttyUSB") || it.systemPortName.startsWith("cu.usb") || it.systemPortName.startsWith("COM") }
        .sortedBy { if (it.systemPortName.startsWith("ttyACM")) 0 else 1 }

    private fun describe(p: SerialPort): String = when {
        p.systemPortName.startsWith("ttyACM") -> "Arduino board (${p.systemPortName})"
        p.systemPortName.startsWith("ttyUSB") -> "Clone board (${p.systemPortName})"
        else -> p.descriptivePortName
    }

    override fun findBoard(): BoardInfo? = candidates().firstOrNull()?.let { BoardInfo(describe(it), it) }
    override fun hasPermission(board: BoardInfo) = true
    override fun requestPermission(board: BoardInfo) { listener?.permissionResult(true) }

    override fun newPort(board: BoardInfo, onData: (ByteArray) -> Unit, onError: (String) -> Unit): SerialIo =
        DesktopSerial(board, onData, onError)

    override fun setListener(listener: BoardEvents?) {
        this.listener = listener
        if (listener == null) { watching = false; return }
        known = candidates().map { it.systemPortName }.toSet()
        // there is no plug-in broadcast: look at the port list twice a second
        thread(name = "pinscope-ports", isDaemon = true) {
            while (watching) {
                Thread.sleep(500)
                val now = candidates().map { it.systemPortName }.toSet()
                if (now != known) {
                    val gone = known - now
                    known = now
                    if (gone.isNotEmpty()) listener.detached(BoardInfo(gone.first(), gone.first())) else listener.attached()
                }
            }
        }
    }

    private class DesktopSerial(override val board: BoardInfo, private val onData: (ByteArray) -> Unit, private val onError: (String) -> Unit) : SerialIo {
        private val port = board.handle as SerialPort
        override val kind = when {
            port.systemPortName.startsWith("ttyACM") -> ChipKind.CDC
            port.systemPortName.startsWith("ttyUSB") -> ChipKind.CH340
            else -> ChipKind.OTHER
        }
        @Volatile private var running = false
        private var reader: Thread? = null

        override fun open(baud: Int) {
            port.setComPortParameters(baud, 8, SerialPort.ONE_STOP_BIT, SerialPort.NO_PARITY)
            port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 100, 0)
            if (!port.openPort()) {
                throw IOException("Could not open ${port.systemPortName}. On Linux add yourself to the uucp (Arch) or dialout (Debian, Ubuntu) group and log in again.")
            }
            port.setDTR(); port.setRTS() // the board resets, as it does when the Arduino IDE opens the port
            running = true
            reader = thread(name = "serial-read", isDaemon = true) {
                val buf = ByteArray(4096)
                while (running) {
                    val n = port.readBytes(buf, buf.size)
                    if (n > 0) onData(buf.copyOf(n))
                    else if (n < 0) { if (running) onError("The board was unplugged"); break }
                }
            }
        }

        @Synchronized override fun write(bytes: ByteArray) {
            if (port.writeBytes(bytes, bytes.size) < 0) throw IOException("Serial write failed")
        }

        override fun setBaud(baud: Int) { port.baudRate = baud }

        override fun resetBoard() { port.clearDTR(); Thread.sleep(120); port.setDTR() }

        override fun close() {
            running = false
            reader?.join(400); reader = null
            port.closePort()
        }
    }
}
