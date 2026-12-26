package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import fairylight.sunken.dev.R

/** Which items the list shows below the open alerts: alerts are calls for help, backup and missing persons; reports are sightings; guests are messages to all guests. */
internal enum class FeedFilter(val label: Int) { ALL(R.string.feed_all), ALERTS(R.string.feed_alerts), REPORTS(R.string.feed_reports), GUESTS(R.string.feed_public) }

/** How many items of the kind there are, with the open ones, which show whatever the filter. */
internal fun TeamUi.count(filter: FeedFilter): Int = when (filter) {
    FeedFilter.ALL -> FeedFilter.entries.filter { it != FeedFilter.ALL }.sumOf { count(it) }
    FeedFilter.ALERTS -> alerts.size + missing.size
    FeedFilter.REPORTS -> sightings.size
    FeedFilter.GUESTS -> publicAlerts.size
}

/** The filter icon in the team home's top bar with its menu, which says how many items each choice has; [guests]: the event allows messages to guests. */
@Composable
internal fun FeedFilterMenu(filter: FeedFilter, guests: Boolean, count: (FeedFilter) -> Int, onChange: (FeedFilter) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val state = stringResource(filter.label)
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.semantics { stateDescription = state }) {
            Icon(
                painterResource(R.drawable.ic_filter),
                contentDescription = stringResource(R.string.feed_filter),
                tint = if (filter == FeedFilter.ALL) LocalContentColor.current else MaterialTheme.colorScheme.primary,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            FeedFilter.entries.filter { it != FeedFilter.GUESTS || guests }.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(stringResource(choice.label)) },
                    leadingIcon = { if (choice == filter) Icon(Icons.Filled.Check, contentDescription = null) },
                    trailingIcon = { Text(count(choice).toString(), style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers)) },
                    onClick = {
                        open = false
                        onChange(choice)
                    },
                    modifier = Modifier.semantics {
                        role = Role.RadioButton
                        selected = choice == filter
                    },
                )
            }
        }
    }
}

/** The active [filter] above the list; a tap shows everything again. */
@Composable
internal fun ActiveFilter(filter: FeedFilter, onClear: () -> Unit) {
    val label = stringResource(filter.label)
    val description = stringResource(R.string.feed_filter_active, label)
    InputChip(
        selected = true,
        onClick = onClear,
        label = { Text(label) },
        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(InputChipDefaults.IconSize)) },
        modifier = Modifier.semantics { contentDescription = description },
    )
}
