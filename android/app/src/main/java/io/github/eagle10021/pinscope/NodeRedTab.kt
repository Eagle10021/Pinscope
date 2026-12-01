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
            label = { Text("WebSocket address") },
            placeholder = { Text("ws://192.168.1.10:1880/pinscope") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { }),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Switch(checked = on, onCheckedChange = { vm.setNodeRed(it, url) })
            Text(if (on) "Sending to Node-RED" else "Off", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            when (val s = state) {
                NodeRedState.Off -> "Not connected."
                is NodeRedState.Connecting -> "Connecting to ${s.url} ..."
                is NodeRedState.Connected -> "Connected. $sent messages sent, $received commands received."
                is NodeRedState.Retrying -> "Could not reach ${s.url} (${s.reason}). Trying again."
                is NodeRedState.Invalid -> s.reason
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (state is NodeRedState.Retrying || state is NodeRedState.Invalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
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
