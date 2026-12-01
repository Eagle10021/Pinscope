package io.github.eagle10021.pinscope

import androidx.compose.ui.graphics.Color

enum class Tab { SCAN, BOARD, PARTS, BENCH }
enum class ScanStage { EMPTY, CAMERA, ALIGN, EXPLORE }

// What the board views highlight
sealed interface Filter {
    data object All : Filter
    data object Kit : Filter
    data class Tag(val tag: String) : Filter
    data class Part(val id: String) : Filter
}

// Whether a pin stands out under the current filter, and in which colour
fun pinHighlight(pin: Pin, filter: Filter, kit: KitData, colors: PinColors): Color? = when (filter) {
    Filter.All -> null
    Filter.Kit -> pin.uses.firstOrNull()?.takeIf { !pin.isPower }?.let { kit.part(it.part) }?.let { colors.forCategory(it.catKey) }
    is Filter.Tag -> if (filter.tag in pin.tags) colors.forTag(filter.tag) else null
    is Filter.Part -> kit.part(filter.id)?.takeIf { pin.ref in it.refs }?.let { colors.forCategory(it.catKey) }
}

fun filterActive(filter: Filter) = filter != Filter.All
