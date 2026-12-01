@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.eagle10021.pinscope

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

@Composable
fun BoardScreen(vm: AppViewModel) {
    val firmata by vm.bench.firmata.collectAsState()
    val link by vm.bench.link.collectAsState()
    var about by remember { mutableStateOf(false) }
    val live = if (link is Conn.Connected && vm.showLive) firmata.pins else emptyMap()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Mega 2560", style = MaterialTheme.typography.headlineSmall)
                Text(if (vm.fingerDraws) "Drawing wires · drag from a pin" else "Rev3 · tap a pin · pinch to zoom · draw wires with a pen",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            androidx.compose.material3.FilledIconToggleButton(checked = vm.fingerDraws, onCheckedChange = { vm.fingerDraws = it }) {
                Icon(Icons.Rounded.Gesture, if (vm.fingerDraws) "Stop drawing with a finger" else "Draw wires with a finger")
            }
            IconButton(onClick = { about = true }) { Icon(Icons.Rounded.Info, "About the board") }
        }
        Spacer(Modifier.height(14.dp))
        FilterBar(vm.filter, vm.kit, { vm.filter = it; vm.selectedPin = null })
        BoardDiagram(vm, live, Modifier.weight(1f).fillMaxWidth().padding(12.dp))
        if (vm.wires.isNotEmpty()) WireBar(vm)
    }
    vm.editingWire?.let { id -> vm.wires.firstOrNull { it.id == id }?.let { WireDialog(vm, it) } }
    if (about) ModalBottomSheet(onDismissRequest = { about = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        AboutBoard(vm)
    }
}

// Drawn wires: tap one to name or recolour it; Make sketch turns them into pin constants
@Composable
private fun WireBar(vm: AppViewModel) {
    var confirmClear by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            vm.wires.forEach { w ->
                val from = vm.kit.pins.getOrNull(w.from)
                val to = w.to?.let { vm.kit.pins.getOrNull(it) }
                androidx.compose.material3.AssistChip(
                    onClick = { vm.editingWire = w.id },
                    label = { Text((w.label.ifEmpty { "Wire" }) + " · " + listOfNotNull(from?.label?.ifEmpty { from.name }, to?.let { it.label.ifEmpty { it.name } }).joinToString(" → ")) },
                    leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color(w.color))) },
                )
            }
        }
        IconButton(onClick = { confirmClear = true }) { Icon(Icons.Rounded.DeleteSweep, "Remove all wires") }
        androidx.compose.material3.Button(onClick = { vm.wiresToSketch() }, shapes = androidx.compose.material3.ButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Code, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Make sketch")
        }
    }
    if (confirmClear) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Remove all wires?") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.clearWires(); confirmClear = false }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

@Composable
private fun WireDialog(vm: AppViewModel, w: Wire) {
    var label by remember(w.id) { mutableStateOf(w.label) }
    var color by remember(w.id) { mutableStateOf(w.color) }
    val from = vm.kit.pins.getOrNull(w.from)
    val to = w.to?.let { vm.kit.pins.getOrNull(it) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { vm.updateWire(w.copy(label = label.trim(), color = color)); vm.editingWire = null },
        title = { Text("Wire from " + (from?.title ?: "?") + (to?.let { " to " + it.title } ?: "")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                androidx.compose.material3.OutlinedTextField(label, { label = it }, label = { Text("What it connects to") }, placeholder = { Text("LED, trig, buzzer…") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(autoCorrectEnabled = false, keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    WIRE_COLORS.forEach { c ->
                        Box(Modifier.size(32.dp).clip(CircleShape).background(c)
                            .then(if (c.argb() == color) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                            .clickable { color = c.argb() })
                    }
                }
                Text("The label becomes the constant's name in Make sketch.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.updateWire(w.copy(label = label.trim(), color = color)); vm.editingWire = null }) { Text("Done") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { vm.removeWire(w.id) }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
    )
}

@Composable
private fun AboutBoard(vm: AppViewModel) {
    val uri = LocalUriHandler.current
    val b = vm.kit.board
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
        Text("${b.name} ${b.rev}", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        Card(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
            b.facts.forEach { (k, v) -> FactRow(k, v) }
        }
        Spacer(Modifier.height(20.dp))
        Eyebrow("How to tell it's a Rev3")
        Spacer(Modifier.height(8.dp))
        b.howToTell.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 3.dp)) }
        Spacer(Modifier.height(20.dp))
        Eyebrow("Sources")
        Spacer(Modifier.height(4.dp))
        vm.kit.sources.forEach { s ->
            Text(s.label, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable { uri.openUri(s.url) })
        }
        Spacer(Modifier.height(16.dp))
        Text("Pin data from Mega Kit Pinouts (${vm.kit.site.removePrefix("https://").trimEnd('/')}). Header positions from KiCad's Arduino Mega template.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// pin details, from the photo, the diagram or the pin list
@Composable
fun PinSheet(vm: AppViewModel, allowed: Boolean) {
    val link by vm.bench.link.collectAsState()
    val firmata by vm.bench.firmata.collectAsState()
    val pin = vm.selectedPin?.let { vm.kit.pins.getOrNull(it) }
    if (pin != null && allowed) {
        val connected = link is Conn.Connected && (link as Conn.Connected).mode == BenchMode.FIRMATA && firmata.pins.isNotEmpty()
        ModalBottomSheet(
            onDismissRequest = { vm.selectedPin = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            scrimColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.25f),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PinDetails(pin, vm, pin.num?.let { firmata.pins[it] }, connected)
            }
        }
    }
}
