@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.eagle10021.pinscope

import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DeveloperBoard
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.animation.scaleIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleUsb(intent)
        setContent { PinscopeTheme { App(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleUsb(intent)
    }

    // Debug builds only: adb can place the four alignment markers in photo pixels, for repeatable tests
    //   adb shell am start -n io.github.eagle10021.pinscope/.MainActivity --es corners "x1,y1,x2,y2,x3,y4,x4,y4"
    private fun handleDebug(intent: Intent?) {
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        if (intent?.getBooleanExtra("append", false) == true) { vm.learnBoard(append = true); android.util.Log.d("PinscopeDbg", "appending photo to memory"); return }
        val c = intent?.getStringExtra("corners")?.split(',')?.mapNotNull { it.trim().toFloatOrNull() } ?: return
        if (c.size != 8 || vm.photo == null) return
        vm.corners = c.chunked(2).map { androidx.compose.ui.geometry.Offset(it[0], it[1]) }
        vm.tab = Tab.SCAN
        vm.stage = ScanStage.ALIGN
        android.util.Log.d("PinscopeDbg", "corners set: ${vm.corners}")
    }

    // Opened because a board was plugged in: Android has already granted access, so connect straight away
    private fun handleUsb(intent: Intent?) {
        handleDebug(intent)
        if (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
            vm.tab = Tab.BENCH
            vm.bench.refresh()
            vm.bench.connect()
        }
    }
}

private data class Dest(val tab: Tab, val label: String, val on: ImageVector, val off: ImageVector)

private val Dests = listOf(
    Dest(Tab.SCAN, "Scan", Icons.Rounded.CameraAlt, Icons.Outlined.CameraAlt),
    Dest(Tab.BOARD, "Board", Icons.Rounded.DeveloperBoard, Icons.Outlined.DeveloperBoard),
    Dest(Tab.PARTS, "Parts", Icons.Rounded.Widgets, Icons.Outlined.Widgets),
    Dest(Tab.BENCH, "Bench", Icons.Rounded.Usb, Icons.Outlined.Usb),
)

@Composable
private fun App(vm: AppViewModel) {
    val link by vm.bench.link.collectAsState()
    val firmata by vm.bench.firmata.collectAsState()
    val immersive = (vm.tab == Tab.SCAN && vm.stage in setOf(ScanStage.CAMERA, ScanStage.ALIGN)) || (vm.tab == Tab.BENCH && (vm.editingSketch != null || vm.sim != null))
    val sheetAllowed = !(vm.tab == Tab.SCAN && vm.stage == ScanStage.ALIGN)

    BackHandler(enabled = vm.tab == Tab.SCAN && vm.stage == ScanStage.CAMERA) {
        vm.stage = if (vm.photo != null) ScanStage.EXPLORE else ScanStage.EMPTY
    }
    BackHandler(enabled = vm.tab == Tab.SCAN && vm.stage == ScanStage.ALIGN && vm.homography() != null) { vm.finishAlign() }
    BackHandler(enabled = vm.tab != Tab.SCAN && vm.openPart == null) { vm.tab = Tab.SCAN }

    val widthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val rail = widthDp >= 600
    androidx.compose.runtime.CompositionLocalProvider(LocalWide provides (widthDp >= 840), LocalRail provides rail) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (!immersive && !rail) ShortNavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                for (d in Dests) {
                    val sel = vm.tab == d.tab
                    ShortNavigationBarItem(
                        selected = sel,
                        onClick = { if (sel && d.tab == Tab.PARTS) vm.openPart = null; vm.tab = d.tab },
                        icon = {
                            BadgedBox(badge = { if (d.tab == Tab.BENCH && link is Conn.Connected) Badge(containerColor = LocalPinColors.current.ok) }) {
                                Icon(if (sel) d.on else d.off, null)
                            }
                        },
                        label = { Text(d.label) },
                        colors = ShortNavigationBarItemDefaults.colors(
                            selectedIndicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { pad ->
        Row(Modifier.fillMaxSize().padding(pad)) {
        if (rail && !immersive) NavRail(vm, link is Conn.Connected)
        Box(Modifier.weight(1f).fillMaxHeight()) {
            val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
            val fastOut = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
            AnimatedContent(vm.tab, transitionSpec = { (fadeIn(effects) + scaleIn(spatial, initialScale = 0.94f)) togetherWith fadeOut(fastOut) }, label = "tab") { tab ->
                Box(Modifier.fillMaxSize().then(if (tab == Tab.SCAN) Modifier else Modifier.statusBarsPadding())) {
                    when (tab) {
                        Tab.SCAN -> ScanScreen(vm)
                        Tab.BOARD -> BoardScreen(vm)
                        Tab.PARTS -> PartsScreen(vm)
                        Tab.BENCH -> BenchScreen(vm)
                    }
                }
            }
        }
        }
    }
    }

    vm.update?.let { u ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { if (vm.updateProgress == null) vm.update = null },
            icon = { Icon(androidx.compose.material.icons.Icons.Rounded.Upload, null) },
            title = { Text("Pinscope ${u.version} is available") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("You have ${vm.appVersion}." + if (u.prerelease) " This is a beta release." else "", style = MaterialTheme.typography.bodyMedium)
                    if (u.notes.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(u.notes.replace("\r", "").trim(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    vm.updateProgress?.let { p ->
                        Spacer(Modifier.height(12.dp))
                        androidx.compose.material3.LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                        Text("Downloading… %d%%".format((p * 100).toInt()), style = MaterialTheme.typography.labelSmall)
                    }
                    if (vm.updateReady != null && vm.updateProgress == null) {
                        Spacer(Modifier.height(10.dp))
                        Text("If Android asked to allow installs from Pinscope, allow it, come back and tap Install.", style = MaterialTheme.typography.bodySmall)
                    }
                    vm.updateError?.let { Spacer(Modifier.height(8.dp)); Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                androidx.compose.material3.Button(onClick = { vm.startUpdate() }, enabled = vm.updateProgress == null) {
                    Text(if (vm.updateReady != null) "Install" else if (u.apkUrl == null) "Open release page" else "Update")
                }
            },
            dismissButton = {
                Row {
                    androidx.compose.material3.TextButton(onClick = { vm.skipUpdate() }, enabled = vm.updateProgress == null) { Text("Skip this version") }
                    androidx.compose.material3.TextButton(onClick = { vm.update = null }, enabled = vm.updateProgress == null) { Text("Later") }
                }
            },
        )
    }

    PinSheet(vm, sheetAllowed)
}

// Tablets: the four destinations down the left edge, with the content next to them
@Composable
private fun NavRail(vm: AppViewModel, connected: Boolean) {
    androidx.compose.material3.NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxHeight().statusBarsPadding(),
    ) {
        Spacer(Modifier.weight(1f))
        for (d in Dests) {
            val sel = vm.tab == d.tab
            androidx.compose.material3.NavigationRailItem(
                selected = sel,
                onClick = { if (sel && d.tab == Tab.PARTS) vm.openPart = null; vm.tab = d.tab },
                icon = {
                    BadgedBox(badge = { if (d.tab == Tab.BENCH && connected) Badge(containerColor = LocalPinColors.current.ok) }) {
                        Icon(if (sel) d.on else d.off, null)
                    }
                },
                label = { Text(d.label) },
                colors = androidx.compose.material3.NavigationRailItemDefaults.colors(
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }
        Spacer(Modifier.weight(1f))
    }
}
