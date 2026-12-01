package androidx.activity.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import java.awt.FileDialog
import java.awt.Frame

// Escape goes back, like the back gesture on a phone
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    androidx.compose.ui.backhandler.BackHandler(enabled, onBack)
}

class ManagedActivityResultLauncher<I, O>(private val contract: ActivityResultContract<I, O>, private val onResult: () -> ((O) -> Unit)) {
    @Suppress("UNCHECKED_CAST")
    fun launch(input: I) {
        if (contract is ActivityResultContracts.OpenDocument) {
            val dialog = FileDialog(null as Frame?, "Open a sketch file", FileDialog.LOAD).apply { isVisible = true }
            val picked = dialog.file?.let { java.io.File(dialog.directory, it) }
            onResult()(picked?.let { android.net.Uri("file:" + it.path) } as O)
        }
    }
}

@Composable
fun <I, O> rememberLauncherForActivityResult(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): ManagedActivityResultLauncher<I, O> {
    val current = rememberUpdatedState(onResult)
    return remember(contract) { ManagedActivityResultLauncher(contract) { current.value } }
}
