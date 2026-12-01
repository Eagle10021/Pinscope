@file:Suppress("unused")

package androidx.compose.material3

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star

// The Material 3 Expressive pieces that the compose-multiplatform release keeps internal.
// They look the same except that buttons keep their normal shape and the loading indicator is a plain spinner.

@RequiresOptIn(level = RequiresOptIn.Level.WARNING)
annotation class ExperimentalMaterial3ExpressiveApi

class ButtonShapes

fun ButtonDefaults.shapes() = ButtonShapes()

@Composable
fun Button(
    onClick: () -> Unit, shapes: ButtonShapes, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(), elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    border: BorderStroke? = null, contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null, content: @Composable RowScope.() -> Unit,
) = Button(onClick, modifier, enabled, ButtonDefaults.shape, colors, elevation, border, contentPadding, interactionSource, content)

@Composable
fun FilledTonalButton(
    onClick: () -> Unit, shapes: ButtonShapes, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(), elevation: ButtonElevation? = ButtonDefaults.filledTonalButtonElevation(),
    border: BorderStroke? = null, contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null, content: @Composable RowScope.() -> Unit,
) = FilledTonalButton(onClick, modifier, enabled, ButtonDefaults.filledTonalShape, colors, elevation, border, contentPadding, interactionSource, content)

@Composable
fun OutlinedButton(
    onClick: () -> Unit, shapes: ButtonShapes, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(), elevation: ButtonElevation? = null,
    border: BorderStroke? = ButtonDefaults.outlinedButtonBorder(enabled), contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null, content: @Composable RowScope.() -> Unit,
) = OutlinedButton(onClick, modifier, enabled, ButtonDefaults.outlinedShape, colors, elevation, border, contentPadding, interactionSource, content)

@Composable
fun TextButton(
    onClick: () -> Unit, shapes: ButtonShapes, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.textButtonColors(), elevation: ButtonElevation? = null,
    border: BorderStroke? = null, contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    interactionSource: MutableInteractionSource? = null, content: @Composable RowScope.() -> Unit,
) = TextButton(onClick, modifier, enabled, ButtonDefaults.textShape, colors, elevation, border, contentPadding, interactionSource, content)

// Connected button group: the outer corners are round, the inner ones nearly square
class ToggleButtonShapes(val shape: Shape)

object ToggleButtonDefaults

object ButtonGroupDefaults {
    val ConnectedSpaceBetween: Dp = 2.dp
    private val outer = 20.dp
    private val inner = 4.dp
    fun connectedLeadingButtonShapes() = ToggleButtonShapes(RoundedCornerShape(outer, inner, inner, outer))
    fun connectedMiddleButtonShapes() = ToggleButtonShapes(RoundedCornerShape(inner))
    fun connectedTrailingButtonShapes() = ToggleButtonShapes(RoundedCornerShape(inner, outer, outer, inner))
}

@Composable
fun ToggleButton(
    checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shapes: ToggleButtonShapes, contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = if (checked) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()
    Button(onClick = { onCheckedChange(!checked) }, modifier = modifier, enabled = enabled, shape = shapes.shape, colors = colors,
        contentPadding = contentPadding, content = content)
}

@Composable
fun LoadingIndicator(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    CircularProgressIndicator(modifier = modifier, color = color, strokeWidth = 4.dp)
}

@Composable
fun ContainedLoadingIndicator(modifier: Modifier = Modifier) {
    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
        LoadingIndicator(Modifier.padding(16.dp), MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

// Decorative badge shapes, drawn from a rounded star
class BadgeShape(val polygon: RoundedPolygon)

fun BadgeShape.toShape(): Shape {
    val polygon = this.polygon
    return object : Shape {
        override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
            val path = Path()
            val cubics = polygon.cubics
            val sx = size.width / 2f; val sy = size.height / 2f
            fun x(v: Float) = (v + 1f) * sx
            fun y(v: Float) = (v + 1f) * sy
            if (cubics.isNotEmpty()) {
                path.moveTo(x(cubics[0].anchor0X), y(cubics[0].anchor0Y))
                for (c in cubics) path.cubicTo(x(c.control0X), y(c.control0Y), x(c.control1X), y(c.control1Y), x(c.anchor1X), y(c.anchor1Y))
                path.close()
            }
            return Outline.Generic(path)
        }
    }
}

object MaterialShapes {
    private fun star(points: Int, inner: Float, round: Float) =
        BadgeShape(RoundedPolygon.star(points, 1f, inner, CornerRounding(round), centerX = 0f, centerY = 0f))
    val Cookie9Sided = star(9, 0.85f, 0.45f)
    val Sunny = star(8, 0.8f, 0.2f)
    val Clover4Leaf = star(4, 0.5f, 0.5f)
    val Pill = star(2, 0.6f, 0.9f)
    val SoftBurst = star(10, 0.75f, 0.3f)
}

@Composable
fun LinearWavyProgressIndicator(progress: () -> Float, modifier: Modifier = Modifier) = LinearProgressIndicator(progress = progress, modifier = modifier)
