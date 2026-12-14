package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How far an element whose bottom is at [bottom] must rise to sit [gap] above a keyboard of [imeHeight] in a window of [windowHeight]. */
fun keyboardLift(bottom: Float, windowHeight: Float, imeHeight: Float, gap: Float): Float =
    if (imeHeight <= 0f) 0f else (bottom + gap - (windowHeight - imeHeight)).coerceAtLeast(0f)

/**
 * The screen keeps its layout while the keyboard is open; only this element (an input with its
 * send button) floats up just above the keyboard, drawn on [background], and drops back when it
 * closes. Nothing else moves.
 */
@Composable
fun Modifier.liftAboveKeyboard(background: Color, gap: Dp = 8.dp): Modifier {
    val density = LocalDensity.current
    val imeHeight = WindowInsets.ime.getBottom(density).toFloat()
    val windowHeight = LocalView.current.rootView.height.toFloat()
    var bottom by remember { mutableFloatStateOf(0f) }
    val lift = keyboardLift(bottom, windowHeight, imeHeight, with(density) { gap.toPx() })
    val pad = with(density) { 8.dp.toPx() }
    // Measured outside the translation, so lifting never feeds back into the measurement.
    return this
        .onGloballyPositioned { bottom = it.boundsInWindow().bottom }
        .graphicsLayer { translationY = -lift }
        .drawBehind {
            if (lift > 0f) {
                drawRoundRect(
                    background,
                    topLeft = androidx.compose.ui.geometry.Offset(-pad, -pad),
                    size = androidx.compose.ui.geometry.Size(size.width + 2 * pad, size.height + 2 * pad),
                    cornerRadius = CornerRadius(pad * 2),
                )
            }
        }
}
