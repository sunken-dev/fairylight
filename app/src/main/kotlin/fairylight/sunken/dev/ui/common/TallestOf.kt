package fairylight.sunken.dev.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.semantics.clearAndSetSemantics

/**
 * Shows variant [current] of [count] in the room the tallest variant needs, so switching
 * between them (e.g. tutorial steps) never moves what is around it. The other variants are
 * only measured: never drawn, never touchable, never read out.
 */
@Composable
fun TallestOf(count: Int, current: Int, modifier: Modifier = Modifier, content: @Composable (Int) -> Unit) {
    SubcomposeLayout(modifier) { constraints ->
        val loose = constraints.copy(minHeight = 0)
        val measured = (0 until count).map { i ->
            subcompose(i) {
                // Only the shown variant may be read out; the others exist just to be measured.
                Box(if (i == current) Modifier else Modifier.clearAndSetSemantics {}) { content(i) }
            }.map { it.measure(loose) }
        }
        val height = measured.maxOf { parts -> parts.maxOfOrNull { it.height } ?: 0 }.coerceAtLeast(constraints.minHeight)
        val width = measured.maxOf { parts -> parts.maxOfOrNull { it.width } ?: 0 }.coerceIn(constraints.minWidth, constraints.maxWidth)
        layout(width, height) { measured[current].forEach { it.place(0, 0) } }
    }
}
