package io.github.eagle10021.pinscope

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

// Draws the real screens without a window, so they can be looked at in a headless environment
class RenderTest {
    @OptIn(ExperimentalComposeUiApi::class)
    @Test fun screens() {
        val out = File(System.getProperty("pinscope.shots")?.takeIf { it.isNotBlank() } ?: "build/shots").apply { mkdirs() }
        val tmp = kotlin.io.path.createTempDirectory("pinscope-test").toFile()
        val ctx = Context(File(tmp, "data"), File(tmp, "cache"))
        val vm = AppViewModel(ctx, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        val scene = ImageComposeScene(1180, 780, Density(1f)) {
            CompositionLocalProvider(LocalContext provides ctx) { PinscopeTheme(dark = true) { App(vm) } }
        }
        fun shot(name: String) {
            repeat(8) { scene.render(it * 16_000_000L) }
            val png = scene.render(200_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes
            File(out, "$name.png").writeBytes(png)
        }
        shot("board")
        vm.selectedPin = 20; shot("board-pin"); vm.selectedPin = null
        vm.tab = Tab.PARTS; shot("parts")
        vm.tab = Tab.BENCH; shot("bench")
        scene.close()
    }
}
