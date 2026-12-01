package io.github.eagle10021.pinscope

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import androidx.core.content.ContextCompat
import java.io.File
import java.io.InputStream

// The bench on Android: boards come from the USB host API and access needs the user's permission.
class AndroidBenchHost(private val context: Context) : BenchHost {
    private val usb = context.getSystemService(UsbManager::class.java)
    private var listener: BoardEvents? = null

    override val filesDir: File get() = context.filesDir
    override fun openAsset(path: String): InputStream = context.assets.open(path)
    override fun listAssets(dir: String): List<String> = context.assets.list(dir)?.toList() ?: emptyList()

    override fun findBoard(): BoardInfo? = UsbIds.find(usb)?.let { BoardInfo(UsbIds.describe(it), it) }
    override fun hasPermission(board: BoardInfo) = usb.hasPermission(board.handle as UsbDevice)

    override fun requestPermission(board: BoardInfo) {
        val pi = PendingIntent.getBroadcast(
            context, 0, Intent(ACTION_PERMISSION).setPackage(context.packageName),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        usb.requestPermission(board.handle as UsbDevice, pi)
    }

    override fun newPort(board: BoardInfo, onData: (ByteArray) -> Unit, onError: (String) -> Unit): SerialIo =
        UsbSerialPort(usb, board, onData, onError)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                ACTION_PERMISSION -> listener?.permissionResult(intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false))
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val d = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    listener?.detached(d?.let { BoardInfo(UsbIds.describe(it), it) })
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> listener?.attached()
            }
        }
    }

    init {
        val f = IntentFilter().apply {
            addAction(ACTION_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
        }
        ContextCompat.registerReceiver(context, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun setListener(listener: BoardEvents?) {
        this.listener = listener
        if (listener == null) runCatching { context.unregisterReceiver(receiver) }
    }

    companion object {
        const val ACTION_PERMISSION = "io.github.eagle10021.pinscope.USB_PERMISSION"
    }
}
