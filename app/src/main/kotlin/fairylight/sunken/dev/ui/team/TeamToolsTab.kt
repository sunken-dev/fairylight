package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.core.event.TeamCode
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.R

/** Team tab: own status, broadcast, who is free or busy, and missing persons. */
@Composable
internal fun TeamToolsTab(team: TeamCode, ui: TeamUi, actions: TeamActions) {
    var message by rememberSaveable { mutableStateOf("") }
    var reportingMissing by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionTitle(stringResource(R.string.team_my_status)) }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(selected = !ui.busy, onClick = { actions.setBusy(false) }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                    Text(stringResource(R.string.team_free))
                }
                SegmentedButton(selected = ui.busy, onClick = { actions.setBusy(true) }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                    Text(stringResource(R.string.team_busy))
                }
            }
        }
        item { SectionTitle(stringResource(R.string.team_broadcast_title)) }
        item {
            OutlinedTextField(
                value = message,
                onValueChange = { message = it.take(TeamMessage.MAX_BROADCAST_LENGTH) },
                label = { Text(stringResource(R.string.team_broadcast_label)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Button(
                onClick = {
                    actions.broadcast(message)
                    message = ""
                },
                enabled = message.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.team_broadcast_send)) }
        }
        items(ui.broadcasts, key = { "b" + it.id.value }) { broadcast ->
            InfoCard("${broadcast.text}\n${clockTime(broadcast.atWall)} · ${broadcast.from}")
        }
        item { SectionTitle(stringResource(R.string.team_status_title)) }
        if (ui.statuses.isEmpty()) item { Text(stringResource(R.string.team_status_empty), style = MaterialTheme.typography.bodyLarge) }
        items(ui.statuses, key = { "s" + it.member }) { status ->
            val state = stringResource(if (status.busy) R.string.team_status_busy else R.string.team_status_free)
            InfoCard("${status.name}: $state · ${stringResource(R.string.team_last_heard, ago(ui.wallNow, status.lastHeardWall))}")
        }
        item { SectionTitle(stringResource(R.string.missing_title)) }
        item { OutlinedButton(onClick = { reportingMissing = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.missing_report)) } }
        items(ui.missing, key = { "m" + it.id.value }) { person ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = if (person.open) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (person.open) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(personText(team.event.identity, person.who), style = MaterialTheme.typography.titleLarge)
                    if (person.note.isNotBlank()) Text(person.note, style = MaterialTheme.typography.bodyLarge)
                    Text("${clockTime(person.atWall)} · ${person.by}", style = MaterialTheme.typography.bodyMedium)
                    if (person.open) {
                        Button(onClick = { actions.markFound(person.id) }) { Text(stringResource(R.string.missing_found)) }
                    } else {
                        Text(stringResource(R.string.missing_found_by, person.foundBy ?: ""), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
    if (reportingMissing) MissingDialog(team, onSend = { who, note -> reportingMissing = false; actions.reportMissing(who, note) }, onDismiss = { reportingMissing = false })
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
}

@Composable
private fun InfoCard(text: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) { Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(16.dp)) }
}

@Composable
private fun MissingDialog(team: TeamCode, onSend: (String, String) -> Unit, onDismiss: () -> Unit) {
    val identity = team.event.identity
    var who by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.missing_report)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = who,
                    onValueChange = { who = it.take(identity.maxLength) },
                    label = { Text(stringResource(if (identity == fairylight.core.event.GuestIdentity.NAME) R.string.sighting_who_name else R.string.sighting_who_number)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(TeamMessage.MAX_NOTE_LENGTH) },
                    label = { Text(stringResource(R.string.missing_note)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(enabled = identity.limit(who).isNotEmpty(), onClick = { onSend(who, note) }) { Text(stringResource(R.string.sighting_send)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
    )
}
