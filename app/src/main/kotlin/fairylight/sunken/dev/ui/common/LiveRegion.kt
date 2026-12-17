package fairylight.sunken.dev.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString

/**
 * Makes this area of messages one live region that screen readers know as one stop: the texts
 * shown inside are merged into it, read when focused and announced when they change ([mode]).
 * Controls inside stay stops of their own and are not part of what is announced. Screen readers
 * announce a change of a node they already know, not a node that just appeared, so compose the
 * area also while it shows nothing. Keep it to the messages and their own actions: never around a
 * screen's, tab's or list's content, which would be read out on every change. A [prefix] (e.g.
 * "Tour: ") is said before the messages; give it only while there are any.
 */
fun Modifier.liveArea(mode: LiveRegionMode = LiveRegionMode.Polite, prefix: String? = null): Modifier =
    semantics(mergeDescendants = true) {
        liveRegion = mode
        if (prefix != null) text = AnnotatedString(prefix.trim())
    }

/**
 * Makes this small, always-present node a live region that says [announcement] (empty: nothing),
 * for news shown where no [liveArea] fits, such as a new message in a list. Give it no content:
 * the list stays outside, so it is not read out on every change.
 */
fun Modifier.announces(announcement: String, mode: LiveRegionMode = LiveRegionMode.Polite): Modifier = semantics {
    liveRegion = mode
    if (announcement.isNotEmpty()) contentDescription = announcement
}
