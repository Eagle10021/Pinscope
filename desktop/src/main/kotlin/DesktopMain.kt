@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.eagle10021.pinscope

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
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

fun main() = application {
    val ctx = remember { appContext() }
    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main) }
    val vm = remember { AppViewModel(ctx, scope) }
    Window(
        onCloseRequest = { vm.close(); exitApplication() },
        title = "Pinscope",
        state = rememberWindowState(size = DpSize(1180.dp, 780.dp)),
    ) {
        CompositionLocalProvider(LocalContext provides ctx) {
            PinscopeTheme { App(vm) }
        }
    }
}

@Composable
internal fun App(vm: AppViewModel) {
    val link by vm.bench.link.collectAsState()
    val widthDp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp().value }
    CompositionLocalProvider(LocalWide provides (widthDp >= 840), LocalRail provides true) {
        Scaffold(containerColor = MaterialTheme.colorScheme.background) { pad ->
            Row(Modifier.fillMaxSize().padding(pad)) {
                val immersive = vm.tab == Tab.BENCH && (vm.editingSketch != null || vm.sim != null)
                if (!immersive) NavRail(vm, link is Conn.Connected)
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when (vm.tab) {
                        Tab.BOARD, Tab.SCAN -> BoardScreen(vm)
                        Tab.PARTS -> PartsScreen(vm)
                        Tab.BENCH -> BenchScreen(vm)
                    }
                }
            }
        }
        PinSheet(vm, true)
    }
}

@Composable
private fun NavRail(vm: AppViewModel, connected: Boolean) {
    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxHeight()) {
        Spacer(Modifier.weight(1f))
        for (d in Dests) {
            val sel = vm.tab == d.tab
            NavigationRailItem(
                selected = sel,
                onClick = { if (sel && d.tab == Tab.PARTS) vm.openPart = null; vm.tab = d.tab },
                icon = {
                    BadgedBox(badge = { if (d.tab == Tab.BENCH && connected) Badge(containerColor = LocalPinColors.current.ok) }) {
                        Icon(if (sel) d.on else d.off, null)
                    }
                },
                label = { Text(d.label) },
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }
        Spacer(Modifier.weight(1f))
    }
}
