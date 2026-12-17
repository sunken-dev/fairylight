package fairylight.sunken.dev.ui.common

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasText

/** A node screen readers stop at and read: it merges the texts inside and none of them is hidden. */
val isReadableStop = SemanticsMatcher("a readable stop for screen readers") {
    it.config.isMergingSemanticsOfDescendants &&
        SemanticsProperties.HideFromAccessibility !in it.config &&
        it.config.getOrNull(SemanticsProperties.Text).orEmpty().isNotEmpty()
}

/** A live region that is a readable stop and says [text] among its shown messages. */
fun liveAreaSaying(text: String, substring: Boolean = false): SemanticsMatcher =
    SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and isReadableStop and hasText(text, substring = substring)

/** What a live region says: its merged texts, in order. */
fun SemanticsNode.said(): String = config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ")

/**
 * The labels of all controls (clickable or editable) inside live regions. A live region holds
 * messages and at most their own actions, never a screen's, tab's or list's controls.
 */
fun SemanticsNodeInteractionsProvider.controlsInLiveRegions(): List<String> =
    onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion), useUnmergedTree = true).fetchSemanticsNodes()
        .flatMap { region -> region.descendants() }
        .filter { SemanticsActions.OnClick in it.config || SemanticsActions.SetText in it.config }
        .map { it.label() }

/** The nodes inside, as far as screen readers see them: placed, and not below a node that clears its content's semantics. */
private fun SemanticsNode.descendants(): List<SemanticsNode> =
    children.filter { it.layoutInfo.isPlaced }.flatMap { child -> listOf(child) + if (child.config.isClearingSemantics) emptyList() else child.descendants() }

private fun SemanticsNode.label(): String =
    (config.getOrNull(SemanticsProperties.ContentDescription) ?: config.getOrNull(SemanticsProperties.Text)?.map { it.text })?.joinToString()
        ?: descendants().firstNotNullOfOrNull { child -> child.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } }
        ?: "unlabelled"
