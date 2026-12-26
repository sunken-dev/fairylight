package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.ChoiceChips
import fairylight.sunken.dev.ui.common.ChoiceMark
import fairylight.sunken.dev.ui.common.dialogWidth

/**
 * All zones at once as bordered pills with a radio dot, one per line upright and in three columns held sideways, so picking is one look and one tap.
 * Marked is the zone whose beacon is heard ([near]), or without one the member's [last] zone.
 */
@Composable
fun ZonePicker(zones: List<String>, selected: Int?, onSelect: (Int) -> Unit, modifier: Modifier = Modifier, last: Int? = null, near: Int? = null, startAt: Int? = null) {
    ChoiceChips<Int?>(
        options = zones.indices.toList(),
        selected = selected,
        label = { zones[it!!] },
        onSelect = { onSelect(it!!) },
        modifier = modifier,
        grid = true,
        uprightColumns = 1,
        mark = {
            when (it) {
                near -> ChoiceMark(painterResource(R.drawable.ic_beacon), stringResource(R.string.zone_mark_near))
                last.takeIf { near == null } -> ChoiceMark(rememberVectorPainter(Icons.Filled.Place), stringResource(R.string.zone_mark_last))
                else -> null
            }
        },
        startAt = startAt,
    )
}

/** Picks a zone with one tap; held sideways the dialog is wide so the pills need few rows, and they scroll when they still do not fit. */
@Composable
fun ZoneDialog(title: String, zones: List<String>, selected: Int?, onSelect: (Int) -> Unit, onDismiss: () -> Unit, explanation: String? = null, last: Int? = null, near: Int? = null) {
    val width = dialogWidth()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                explanation?.let { Text(it) }
                ZonePicker(zones, selected, onSelect, last = last, near = near, startAt = near ?: selected)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        modifier = width.modifier,
        properties = width.properties,
    )
}
