package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import fairylight.core.team.MemberStatus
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
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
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
import fairylight.sunken.dev.ui.common.focusOnShow

/** Team tab: own status, the teammates with their status, broadcast and missing persons. */
@Composable
internal fun TeamToolsTab(team: TeamCode, ui: TeamUi, actions: TeamActions) {
    var message by rememberSaveable { mutableStateOf("") }
    var reportingMissing by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionTitle(stringResource(R.string.team_my_status)) }
        item {
            // Radio choices, not toggles: a member is either free or busy.
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChoice(stringResource(R.string.team_free), selected = !ui.busy, onClick = { actions.setBusy(false) }, modifier = Modifier.weight(1f))
                StatusChoice(stringResource(R.string.team_busy), selected = ui.busy, onClick = { actions.setBusy(true) }, modifier = Modifier.weight(1f))
            }
        }
        item { Text(stringResource(R.string.team_status_explained), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item { SectionTitle(stringResource(R.string.team_status_title)) }
        if (ui.statuses.isEmpty()) item { Text(stringResource(R.string.team_status_empty), style = MaterialTheme.typography.bodyLarge) }
        items(ui.statuses, key = { "s" + it.member }) { status -> TeammateRow(status, ui.wallNow) }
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
                    Text(person.who, style = MaterialTheme.typography.titleLarge)
                    if (person.note.isNotBlank()) Text(person.note, style = MaterialTheme.typography.bodyLarge)
                    Text("${clockTime(person.atWall)} · ${person.by}", style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers))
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

/** One teammate: initial, name with pronouns, free or busy, and when the status was last updated; read as one item. */
@Composable
private fun TeammateRow(status: MemberStatus, wallNow: Long) {
    val state = stringResource(if (status.busy) R.string.team_status_busy else R.string.team_status_free)
    val (pill, onPill) = if (status.busy) {
        MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    status.name.take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(status.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                status.pronouns?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Text(
                    stringResource(R.string.team_last_heard, ago(wallNow, status.lastHeardWall)),
                    style = MaterialTheme.typography.bodySmall.merge(TabularNumbers),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Surface(shape = CircleShape, color = pill, contentColor = onPill) {
                Text(state, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
    }
}

@Composable
private fun StatusChoice(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null)
            Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp))
        }
    }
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
    var who by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.missing_report)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = who,
                    onValueChange = { who = it.take(TeamMessage.MAX_WHO_LENGTH) },
                    label = { Text(stringResource(R.string.missing_who)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusOnShow(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(TeamMessage.MAX_NOTE_LENGTH) },
                    label = { Text(stringResource(R.string.missing_note)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(enabled = MISSING_WHO.limit(who).isNotEmpty(), onClick = { onSend(who, note) }) { Text(stringResource(R.string.sighting_send)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
    )
}

/** Missing persons are described freely: a name, a number or what they look like. */
private val MISSING_WHO = fairylight.core.event.GuestIdentity.NAME
