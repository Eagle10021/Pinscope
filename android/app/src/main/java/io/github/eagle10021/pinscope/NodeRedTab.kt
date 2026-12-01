package io.github.eagle10021.pinscope

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

// Sends what the board does to Node-RED, and takes commands back
@Composable
fun NodeRedTab(vm: AppViewModel) {
    val link = vm.nodeRed
    val state by link.state.collectAsState()
    val sent by link.sent.collectAsState()
    val received by link.received.collectAsState()
    var url by remember { mutableStateOf(vm.nodeRedUrl) }
    val on = state !is NodeRedState.Off && state !is NodeRedState.Invalid
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var searching by remember { mutableStateOf(false) }
    var hits by remember { mutableStateOf<List<NodeRedHit>>(emptyList()) }
    fun search() {
        if (searching) return
        searching = true; hits = emptyList()
        scope.launch {
            val found = NodeRedFinder.find()
            hits = found; searching = false
            // one ready Node-RED and nothing typed yet: fill it in
            if (url.isBlank()) found.singleOrNull { it.ready }?.let { url = it.url; vm.nodeRedUrl = it.url }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { if (url.isBlank()) search() }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Node-RED", style = MaterialTheme.typography.titleLarge)
        Text(
            "Streams serial lines, pin changes and uploads to a Node-RED flow, and lets the flow set pins and send text back. " +
                "In Node-RED add a websocket listener on a path such as /pinscope, then use the address below.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = url,
            onValueChange = { url = it; vm.nodeRedUrl = it },
            label = { Text("Node-RED address") },
            placeholder = { Text("Leave empty to find it, or type its name or IP") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { }),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            androidx.compose.material3.OutlinedButton(onClick = { search() }, enabled = !searching) { Text(if (searching) "Searching..." else "Find Node-RED") }
            if (searching) androidx.compose.material3.CircularProgressIndicator(Modifier.height(20.dp).width(20.dp), strokeWidth = 2.dp)
        }
        if (hits.isNotEmpty()) {
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                hits.forEach { h ->
                    androidx.compose.material3.AssistChip(
                        onClick = { url = h.url; vm.nodeRedUrl = h.url },
                        label = { Text(h.host + if (h.ready) "" else " (needs the Pinscope flow)") },
                    )
                }
            }
        } else if (!searching && url.isBlank()) {
            Text("Nothing found. Is Node-RED running with the Pinscope flow imported?", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(checked = on, onCheckedChange = { vm.setNodeRed(it, url) })
            Text(if (on) "Sending to Node-RED" else "Off", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            when (val s = state) {
                NodeRedState.Off -> "Not connected."
                NodeRedState.Searching -> "Looking for Node-RED on this network ..."
                is NodeRedState.Connecting -> "Connecting to ${s.url} ..."
                is NodeRedState.Connected -> "Connected. $sent messages sent, $received commands received."
                is NodeRedState.Retrying -> "Could not reach ${s.url} (${s.reason}). Trying again."
                is NodeRedState.Invalid -> s.reason
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (state is NodeRedState.Retrying || state is NodeRedState.Invalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        // a firewall on the Node-RED computer is the usual reason a phone cannot reach it
        if (state is NodeRedState.Retrying || (!searching && hits.isEmpty() && url.isBlank())) {
            androidx.compose.material3.Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Still not connecting?", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "If the computer running Node-RED has a firewall, it must allow port 1880 from this network. On Linux with ufw, run this there once:",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(NodeRedFinder.firewallRule(), fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("Sent", style = MaterialTheme.typography.titleSmall)
        Text(
            "serial lines from the board, pin and analog changes in Firmata mode, connection and upload status, and a summary of each fast-scope capture.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Accepted", style = MaterialTheme.typography.titleSmall)
        Text(
            "digitalWrite, analogWrite, servo, pinMode, serial, reset, connect and disconnect. The full list is in docs/NODE-RED.md.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
