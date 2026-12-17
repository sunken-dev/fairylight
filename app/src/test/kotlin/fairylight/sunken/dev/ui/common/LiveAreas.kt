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

/**
 * What a screen reader says when this live region changes: of the region and every node inside,
 * controls included, the description (else the text) and the state. Hints such as a click label
 * are said only when a node is focused, not here.
 */
fun SemanticsNode.announcement(): String =
    (listOf(this) + descendants()).flatMap { node ->
        listOfNotNull(
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
                ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text },
            node.config.getOrNull(SemanticsProperties.StateDescription),
        )
    }.joinToString(" ")

/** A control whose click is described to screen readers by a label holding [text]. */
fun hasClickLabel(text: String): SemanticsMatcher =
    SemanticsMatcher("click label with \"$text\"") { it.config.getOrNull(SemanticsActions.OnClick)?.label?.contains(text) == true }

/** The nodes inside, as far as screen readers see them: placed, and not below a node that clears its content's semantics. */
private fun SemanticsNode.descendants(): List<SemanticsNode> =
    children.filter { it.layoutInfo.isPlaced }.flatMap { child -> listOf(child) + if (child.config.isClearingSemantics) emptyList() else child.descendants() }

private fun SemanticsNode.label(): String =
    (config.getOrNull(SemanticsProperties.ContentDescription) ?: config.getOrNull(SemanticsProperties.Text)?.map { it.text })?.joinToString()
        ?: descendants().firstNotNullOfOrNull { child -> child.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } }
        ?: "unlabelled"
