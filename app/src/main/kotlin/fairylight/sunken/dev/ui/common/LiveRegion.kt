package fairylight.sunken.dev.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

/**
 * Makes this always-present node the one live region of an area whose messages come and go.
 * Screen readers announce a change of a node they already know, not a node that just appeared, so
 * the node carries all of the area's messages as its own [announcement] (empty: none). The
 * messages shown inside leave their text to it ([readByLiveRegion]); controls inside stay
 * reachable on their own.
 */
fun Modifier.announces(announcement: String, mode: LiveRegionMode = LiveRegionMode.Polite): Modifier = semantics {
    liveRegion = mode
    if (announcement.isNotEmpty()) contentDescription = announcement
}

/** For a message whose text the enclosing [announces] node reads, so it is not read twice. */
fun Modifier.readByLiveRegion(): Modifier = semantics { hideFromAccessibility() }
