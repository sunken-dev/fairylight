package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.lineHeightPx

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

/** The event's name on one line, shortened to the room there is. */
@Composable
internal fun EventTitle(eventName: String) {
    val style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val room = constraints.maxWidth
        val shown = remember(eventName, style, measurer, room) {
            fittingEventName(eventName) { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width <= room }
        }
        Text(shown, style = style, maxLines = 1, softWrap = false)
    }
}

/**
 * [title] with this member's zone below it, as one button that changes the zone. Screen readers hear
 * [fullTitle] and the zone, both uncut. Its height is [titleWithZoneHeight].
 */
@Composable
internal fun TitleWithZone(fullTitle: String, zone: String?, onChangeZone: () -> Unit, title: @Composable () -> Unit) {
    val spokenZone = stringResource(R.string.my_zone, zone ?: stringResource(R.string.my_zone_unknown))
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClickLabel = stringResource(R.string.my_zone_change_description), role = Role.Button, onClick = onChangeZone)
            .semantics { contentDescription = "$fullTitle, $spokenZone" }
            .padding(horizontal = 8.dp),
    ) {
        title()
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clearAndSetSemantics {}) {
                val iconSize = with(LocalDensity.current) { 14.sp.toDp() }
                Icon(Icons.Filled.Place, contentDescription = null, modifier = Modifier.size(iconSize))
                Text(
                    zone ?: stringResource(R.string.my_zone_set),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).padding(start = 4.dp),
                )
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(iconSize))
            }
        }
    }
}

/** How high the event's title and the zone below it are together; the profile icon beside them is as high. */
@Composable
internal fun titleWithZoneTextHeight(): Dp {
    val typography = MaterialTheme.typography
    return with(LocalDensity.current) { (lineHeightPx(typography.titleSmall) + lineHeightPx(typography.labelMedium)).toDp() }
}

/** Room for the event's title and the zone below it at any font size, and for the bar's round buttons. */
@Composable
internal fun titleWithZoneHeight(): Dp = maxOf(titleWithZoneTextHeight(), 48.dp) + 4.dp
