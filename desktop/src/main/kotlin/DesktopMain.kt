@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.eagle10021.pinscope

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

private data class Dest(val tab: Tab, val label: String, val on: ImageVector, val off: ImageVector)

private val Dests = listOf(
    Dest(Tab.BOARD, "Board", Icons.Rounded.DeveloperBoard, Icons.Outlined.DeveloperBoard),
    Dest(Tab.PARTS, "Parts", Icons.Rounded.Widgets, Icons.Outlined.Widgets),
    Dest(Tab.BENCH, "Bench", Icons.Rounded.Usb, Icons.Outlined.Usb),
)

// Data lives in ~/.local/share/pinscope (or $XDG_DATA_HOME), scratch files in the cache folder
internal fun appContext(): Context {
    val data = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + "/.local/share")
    val cache = System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + "/.cache")
    return Context(File(data, "pinscope"), File(cache, "pinscope"))
}

// The window class is what the taskbar matches to the launcher entry (StartupWMClass=Pinscope), so the icon shows
private fun setWindowClass() {
    runCatching {
        val toolkit = java.awt.Toolkit.getDefaultToolkit()
        val f = toolkit.javaClass.getDeclaredField("awtAppClassName")
        f.isAccessible = true
        f.set(toolkit, "Pinscope")
    }
}

fun main() {
    setWindowClass()
    application {
        val ctx = remember { appContext() }
        val prefs = remember { ctx.getSharedPreferences("pinscope", 0) }
        val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
        val vm = remember { AppViewModel(ctx, scope) }
        var dark by remember { mutableStateOf(prefs.getBoolean("dark", true)) }
        val icon = remember { BitmapPainter(useResource("pinscope.png", ::loadImageBitmap)) }
        val state = rememberWindowState(
            size = DpSize(prefs.getInt("winW", 1240).dp, prefs.getInt("winH", 800).dp),
            position = WindowPosition.PlatformDefault,
        )
        fun quit() {
            prefs.edit().putInt("winW", state.size.width.value.toInt()).putInt("winH", state.size.height.value.toInt()).apply()
            vm.close(); exitApplication()
        }
        var about by remember { mutableStateOf(false) }
        remember(dark) { styleMenus(dark); true }

        Window(onCloseRequest = ::quit, title = "Pinscope", icon = icon, state = state) {
            window.minimumSize = java.awt.Dimension(900, 600)
            androidx.compose.runtime.LaunchedEffect(dark) { javax.swing.SwingUtilities.updateComponentTreeUI(window) }
            DesktopMenu(vm, dark, onDark = { dark = it; prefs.edit().putBoolean("dark", it).apply() }, onAbout = { about = true }, onQuit = ::quit)
            CompositionLocalProvider(LocalContext provides ctx) {
                PinscopeTheme(dark) { App(vm); if (about) AboutDialog { about = false } }
            }
        }
    }
}

// The menu bar is a Swing component: give it the app's colours instead of the system's white
private fun styleMenus(dark: Boolean) {
    val bg = java.awt.Color(if (dark) 0xFF151E28.toInt() else 0xFFF9FAFC.toInt(), true)
    val fg = java.awt.Color(if (dark) 0xFFE3E9EF.toInt() else 0xFF18212B.toInt(), true)
    val sel = java.awt.Color(if (dark) 0xFF2B3642.toInt() else 0xFFD5E4F5.toInt(), true)
    for (k in listOf("MenuBar", "Menu", "MenuItem", "CheckBoxMenuItem", "PopupMenu", "Separator")) {
        javax.swing.UIManager.put("$k.background", bg); javax.swing.UIManager.put("$k.foreground", fg)
    }
    for (k in listOf("Menu", "MenuItem", "CheckBoxMenuItem")) {
        javax.swing.UIManager.put("$k.selectionBackground", sel); javax.swing.UIManager.put("$k.selectionForeground", fg)
        javax.swing.UIManager.put("$k.acceleratorForeground", fg); javax.swing.UIManager.put("$k.acceleratorSelectionForeground", fg)
        javax.swing.UIManager.put("$k.disabledForeground", java.awt.Color(0xFF7F8A98.toInt(), true))
    }
    javax.swing.UIManager.put("PopupMenu.border", javax.swing.BorderFactory.createLineBorder(sel))
    javax.swing.UIManager.put("MenuBar.border", javax.swing.BorderFactory.createEmptyBorder())
}

@Composable
private fun androidx.compose.ui.window.FrameWindowScope.DesktopMenu(vm: AppViewModel, dark: Boolean, onDark: (Boolean) -> Unit, onAbout: () -> Unit, onQuit: () -> Unit) {
    val link by vm.bench.link.collectAsState()
    val connected = link is Conn.Connected
    MenuBar {
        Menu("File") {
            Item("New sketch", shortcut = KeyShortcut(Key.N, ctrl = true)) {
                vm.editingSketch = SketchStore.create(vm.appContext, "sketch", SketchStore.BLANK); vm.tab = Tab.BENCH
            }
            Separator()
            Item("Quit", shortcut = KeyShortcut(Key.Q, ctrl = true), onClick = onQuit)
        }
        Menu("View") {
            Item("Board", shortcut = KeyShortcut(Key.One, ctrl = true)) { vm.tab = Tab.BOARD }
            Item("Parts", shortcut = KeyShortcut(Key.Two, ctrl = true)) { vm.tab = Tab.PARTS }
            Item("Bench", shortcut = KeyShortcut(Key.Three, ctrl = true)) { vm.tab = Tab.BENCH }
            Separator()
            Item("Close the pin panel", shortcut = KeyShortcut(Key.Escape)) { vm.selectedPin = null }
            CheckboxItem("Dark theme", dark, shortcut = KeyShortcut(Key.T, ctrl = true), onCheckedChange = onDark)
        }
        Menu("Board") {
            Item(if (connected) "Disconnect" else "Connect", shortcut = KeyShortcut(Key.K, ctrl = true)) {
                vm.tab = Tab.BENCH
                if (connected) vm.bench.disconnect() else vm.bench.connect()
            }
            Item("Reset the board", enabled = connected, shortcut = KeyShortcut(Key.R, ctrl = true, shift = true)) { vm.bench.resetBoard() }
            Item("Clear the serial log", shortcut = KeyShortcut(Key.L, ctrl = true)) { vm.bench.clearLog() }
        }
        Menu("Help") {
            Item("Documentation") { android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/Eagle10021/Pinscope#readme")).open() }
            Item("About Pinscope", onClick = onAbout)
        }
    }
}

@Composable
private fun AboutDialog(onClose: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Pinscope ${AppInfo.version}") },
        text = { Text("Arduino Mega pin reference, serial bench, simulator and Node-RED link.\nShortcuts: Ctrl+1/2/3 pages, Ctrl+K connect, Ctrl+L clear log, Ctrl+N new sketch, Ctrl+S save, Ctrl+R or F5 verify, Ctrl+U upload.") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text("Close") } },
    )
}

@Composable
internal fun App(vm: AppViewModel) {
    val widthDp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp().value }
    CompositionLocalProvider(LocalWide provides (widthDp >= 1100), LocalRail provides true) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                val link by vm.bench.link.collectAsState()
                val immersive = vm.tab == Tab.BENCH && (vm.editingSketch != null || vm.sim != null)
                if (!immersive) NavRail(vm, link is Conn.Connected)
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when (vm.tab) {
                        Tab.BOARD, Tab.SCAN -> BoardScreen(vm)
                        Tab.PARTS -> PartsScreen(vm)
                        Tab.BENCH -> BenchScreen(vm)
                    }
                }
                // a pin's details sit beside the board instead of covering it
                val pin = vm.selectedPin?.let { vm.kit.pins.getOrNull(it) }
                if (pin != null && vm.tab == Tab.BOARD) PinPanel(vm, pin)
            }
            StatusBar(vm)
        }
        }
    }
}

@Composable
private fun PinPanel(vm: AppViewModel, pin: Pin) {
    val link by vm.bench.link.collectAsState()
    val firmata by vm.bench.firmata.collectAsState()
    val connected = link is Conn.Connected && (link as Conn.Connected).mode == BenchMode.FIRMATA && firmata.pins.isNotEmpty()
    Surface(Modifier.width(380.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Pin details", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick = { vm.selectedPin = null }) { Icon(Icons.Rounded.Close, "Close (Esc)") }
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PinDetails(pin, vm, pin.num?.let { firmata.pins[it] }, connected)
            }
        }
    }
}

// What the board is doing and where the data goes, always in view
@Composable
private fun StatusBar(vm: AppViewModel) {
    val link by vm.bench.link.collectAsState()
    val red by vm.nodeRed.state.collectAsState()
    val sim = vm.sim
    val text = when (val l = link) {
        is Conn.Connected -> "${l.name} · ${if (l.mode == BenchMode.FIRMATA) "Firmata" else "Serial"} · ${l.baud} baud"
        is Conn.Connecting -> "Connecting to ${l.name} ..."
        is Conn.Found -> "${l.name} found (Ctrl+K to connect)"
        is Conn.Failed -> l.message
        Conn.Asking -> "Waiting for permission"
        Conn.NoBoard -> "No board"
    }
    val node = when (red) {
        is NodeRedState.Connected -> "Node-RED connected"
        is NodeRedState.Connecting, is NodeRedState.Retrying -> "Node-RED: reconnecting"
        else -> null
    }
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            val ok = link is Conn.Connected
            Text(text, fontSize = 12.sp, color = if (link is Conn.Failed) MaterialTheme.colorScheme.error else if (ok) LocalPinColors.current.ok else MaterialTheme.colorScheme.onSurfaceVariant)
            if (sim != null) Text("Simulating ${sim.name}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            node?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.weight(1f))
            Text("Pinscope ${AppInfo.version}", fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun NavRail(vm: AppViewModel, connected: Boolean) {
    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxHeight()) {
        Spacer(Modifier.weight(1f))
        for ((i, d) in Dests.withIndex()) {
            val sel = vm.tab == d.tab
            NavigationRailItem(
                selected = sel,
                onClick = { if (sel && d.tab == Tab.PARTS) vm.openPart = null; vm.tab = d.tab },
                icon = {
                    BadgedBox(badge = { if (d.tab == Tab.BENCH && connected) Badge(containerColor = LocalPinColors.current.ok) }) {
                        Icon(if (sel) d.on else d.off, null)
                    }
                },
                label = { Text("${d.label}", fontSize = 12.sp) },
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
        Spacer(Modifier.weight(1f))
    }
}
