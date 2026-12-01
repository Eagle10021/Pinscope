package io.github.eagle10021.pinscope

import java.io.File
import java.io.InputStream

// What the bench needs from the platform: where the board is, how to open its serial port, and where files live.
// Android implements it with the USB host API, the desktop build with a serial-port library.

enum class ChipKind(val label: String) {
    CDC("ATmega16U2 (USB CDC)"),
    CH340("CH340"),
    OTHER("USB serial"),
}

// A board the platform can see; `handle` is whatever the platform needs to open it again
class BoardInfo(val name: String, val handle: Any)

interface SerialIo {
    val board: BoardInfo
    val kind: ChipKind
    fun open(baud: Int)
    fun write(bytes: ByteArray)
    fun setBaud(baud: Int)

    // Pulses DTR, which resets the board (same as pressing its reset button)
    fun resetBoard()
    fun close()
}

interface BoardEvents {
    fun permissionResult(granted: Boolean)
    fun detached(board: BoardInfo?)
    fun attached()
}

interface BenchHost {
    val filesDir: File
    fun openAsset(path: String): InputStream
    fun listAssets(dir: String): List<String>
    fun findBoard(): BoardInfo?
    fun hasPermission(board: BoardInfo): Boolean
    fun requestPermission(board: BoardInfo)
    fun newPort(board: BoardInfo, onData: (ByteArray) -> Unit, onError: (String) -> Unit): SerialIo
    fun setListener(listener: BoardEvents?)
}
