package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import fairylight.sunken.dev.R

/** The first letter of every word in capitals, numbers whole and set apart ("SCP 2026"); null with fewer than two words. */
internal fun eventInitials(name: String): String? {
    val words = name.split(Regex("\\s+")).map { word -> word.trim { !it.isLetterOrDigit() } }.filter { it.isNotEmpty() }
    if (words.size < 2) return null
    val parts = StringBuilder()
    var afterNumber = false
    words.forEachIndexed { index, word ->
        val number = word.first().isDigit()
        if (index > 0 && (number || afterNumber)) parts.append(' ')
        parts.append(if (number) word else word.first().uppercaseChar())
        afterNumber = number
    }
    return parts.toString()
}

/** [name] while it [fits], else its initials; those, or a single word, are cut with "…" as far as needed. */
internal fun fittingEventName(name: String, fits: (String) -> Boolean): String {
    if (fits(name)) return name
    val short = eventInitials(name) ?: name
    if (fits(short)) return short
    return (short.length - 1 downTo 1)
        .filterNot { short[it - 1].isHighSurrogate() }
        .map { short.take(it).trimEnd() + "…" }
        .firstOrNull(fits) ?: "…"
}

/** The event's name and "Team" on one line, the name shortened to the room there is; screen readers hear it in full. */
@Composable
internal fun TeamTitle(eventName: String) {
    val pattern = stringResource(R.string.team_title_event)
    val style = MaterialTheme.typography.titleLarge
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val room = constraints.maxWidth
        val shown = remember(eventName, pattern, style, measurer, room) {
            pattern.format(fittingEventName(eventName) { measurer.measure(pattern.format(it), style, maxLines = 1, softWrap = false).size.width <= room })
        }
        val full = pattern.format(eventName)
        Text(shown, style = style, maxLines = 1, softWrap = false, modifier = if (shown == full) Modifier else Modifier.semantics { contentDescription = full })
    }
}
