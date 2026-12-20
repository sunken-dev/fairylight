package fairylight.sunken.dev.ui.common

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot

/** How far the screen can scroll or reaches below its bottom, in dp; 0 when everything fits. */
fun ComposeTestRule.overflow(): Float {
    val dp = density.density
    val scroll = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes()
        .maxOfOrNull { it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue() / dp } ?: 0f
    val screen = onRoot().fetchSemanticsNode().size.height / dp
    val lowest = onAllNodes(SemanticsMatcher("is placed") { it.layoutInfo.isPlaced }, useUnmergedTree = true).fetchSemanticsNodes()
        .maxOf { (it.positionInRoot.y + it.size.height) / dp }
    return maxOf(scroll, lowest - screen, 0f)
}
