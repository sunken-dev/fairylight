package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fairylight.core.ZoneId
import fairylight.core.event.GuestIdentity
import fairylight.core.event.TeamCode
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.BigButton

@Composable
internal fun SightingsTab(team: TeamCode, ui: TeamUi, actions: TeamActions) {
    var reporting by rememberSaveable { mutableStateOf(false) }
    var changingZone by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.my_zone, ui.myZone?.value?.let(team.event.zones::getOrNull) ?: stringResource(R.string.my_zone_unknown)),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                val changeLabel = stringResource(R.string.my_zone_change_description)
                TextButton(onClick = { changingZone = true }, modifier = Modifier.clearAndSetSemantics { contentDescription = changeLabel; role = androidx.compose.ui.semantics.Role.Button; onClick { changingZone = true; true } }) {
                    Text(stringResource(R.string.my_zone_change))
                }
            }
        }
        item { BigButton(stringResource(R.string.sighting_report), { reporting = true }) }
        if (ui.sightings.isEmpty()) {
            item { Text(stringResource(R.string.sightings_empty), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp)) }
        }
        items(ui.sightings, key = { it.entry.id.value }) { row -> SightingCard(team, ui, row) }
    }
    if (reporting) {
        ReportDialog(
            team = team,
            lastZone = ui.myZone,
            onSend = { who, zone ->
                reporting = false
                actions.report(who, zone)
            },
            onDismiss = { reporting = false },
        )
    }
    if (changingZone) {
        AlertDialog(
            onDismissRequest = { changingZone = false },
            title = { Text(stringResource(R.string.my_zone_title)) },
            text = {
                ZonePicker(team.event.zones, ui.myZone?.value, onSelect = {
                    changingZone = false
                    actions.setMyZone(ZoneId(it))
                })
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { changingZone = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        )
    }
}

@Composable
private fun SightingCard(team: TeamCode, ui: TeamUi, row: SightingRow) {
    val repeated = row.earlier.isNotEmpty()
    val entry = row.entry
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (repeated) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = if (repeated) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(personText(team.event.identity, entry.who), style = MaterialTheme.typography.titleLarge)
            Text(zoneName(team.event, entry.zone), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.sighting_time_by, clockTime(ui.wallTimeOf(entry.atMillis)), ago(ui.monoNow, entry.atMillis), entry.reporter),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (repeated) {
                Text(
                    pluralStringResource(R.plurals.sighting_seen_before, row.earlier.size, row.earlier.size),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 6.dp),
                )
                row.earlier.forEach { before ->
                    Text("${clockTime(ui.wallTimeOf(before.atMillis))} · ${zoneName(team.event, before.zone)}", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun ReportDialog(team: TeamCode, lastZone: ZoneId?, onSend: (String?, ZoneId) -> Unit, onDismiss: () -> Unit) {
    val identity = team.event.identity
    var who by rememberSaveable { mutableStateOf("") }
    var unknown by rememberSaveable { mutableStateOf(false) }
    val known = lastZone?.value?.takeIf { it in team.event.zones.indices }
    var zone by rememberSaveable { mutableStateOf(known) }
    // The organizer can fix reports to the reporter's last known zone; only without one is it picked here.
    val canPick = team.event.reporterPicksZone || known == null
    val chosen = if (canPick) zone else known
    val cleaned = identity.limit(who)
    val ready = chosen != null && (unknown || cleaned.isNotEmpty())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sighting_report)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = who,
                    onValueChange = { input ->
                        who = (if (identity == GuestIdentity.NAME) input.filterNot(Char::isISOControl) else input.filter(Char::isDigit))
                            .take(identity.maxLength)
                        if (who.isNotEmpty()) unknown = false
                    },
                    label = { Text(stringResource(if (identity == GuestIdentity.NAME) R.string.sighting_who_name else R.string.sighting_who_number)) },
                    singleLine = true,
                    keyboardOptions = if (identity == GuestIdentity.NAME) {
                        KeyboardOptions(keyboardType = KeyboardType.Text, capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false)
                    } else {
                        KeyboardOptions(keyboardType = KeyboardType.Number)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                FilterChip(
                    selected = unknown,
                    onClick = {
                        unknown = !unknown
                        if (unknown) who = ""
                    },
                    label = { Text(stringResource(R.string.sighting_who_unknown)) },
                )
                Text(stringResource(R.string.sighting_where), style = MaterialTheme.typography.titleSmall)
                if (canPick) {
                    ZonePicker(team.event.zones, zone, onSelect = { zone = it })
                } else {
                    Text(stringResource(R.string.sighting_where_fixed, team.event.zones[known]), style = MaterialTheme.typography.bodyLarge)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ready, onClick = { chosen?.let { onSend(if (unknown) null else cleaned, ZoneId(it)) } }) {
                Text(stringResource(R.string.sighting_send))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
    )
}
