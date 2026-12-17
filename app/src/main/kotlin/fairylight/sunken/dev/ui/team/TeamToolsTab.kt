package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.FlowRow
import fairylight.sunken.dev.team.BatteryLevel
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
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

/** Team tab: own status, the teammates with their status, and missing persons. */
@Composable
internal fun TeamToolsTab(team: TeamCode, ui: TeamUi, actions: TeamActions, top: (@Composable () -> Unit)? = null) {
    var reportingMissing by rememberSaveable { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (top != null) item(key = "warnings") { top() }
        item { SectionTitle(stringResource(R.string.team_my_status)) }
        item {
            // Radio choices, not toggles: a member is either free or busy.
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChoice(stringResource(R.string.team_free), selected = !ui.busy, onClick = { actions.setBusy(false) }, modifier = Modifier.weight(1f))
                StatusChoice(stringResource(R.string.team_busy), selected = ui.busy, onClick = { actions.setBusy(true) }, modifier = Modifier.weight(1f))
            }
        }
        item { SectionTitle(stringResource(R.string.team_status_title)) }
        if (ui.statuses.isEmpty()) item { Text(stringResource(R.string.team_status_empty), style = MaterialTheme.typography.bodyLarge) }
        items(ui.statuses, key = { "s" + it.member }) { status -> TeammateRow(status, ui.wallNow, ui.batteries[status.member]) }
        item { SectionTitle(stringResource(R.string.missing_title)) }
        item { OutlinedButton(onClick = { reportingMissing = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.missing_report)) } }
        items(ui.missing, key = { "m" + it.id.value }) { person ->
            MissingCard(person, onFound = { actions.markFound(person.id) })
        }
    }
    if (reportingMissing) MissingDialog(team, onSend = { who, note -> reportingMissing = false; actions.reportMissing(who, note) }, onDismiss = { reportingMissing = false })
}

/** One teammate: name with pronouns, free or busy, when the status was last updated and the phone's battery. */
@Composable
private fun TeammateRow(status: MemberStatus, wallNow: Long, battery: BatteryLevel?) {
    val state = stringResource(
        when {
            status.left -> R.string.team_status_left
            status.busy -> R.string.team_status_busy
            else -> R.string.team_status_free
        },
    )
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
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(status.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    status.pronouns?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
                // The battery moves to a line of its own when both do not fit (narrow phones, large text).
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.team_last_heard, ago(wallNow, status.lastHeardWall)),
                        style = MaterialTheme.typography.bodySmall.merge(TabularNumbers),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (battery != null && !status.left) BatteryBadge(battery)
                }
            }
            if (status.left) {
                // Left: an empty pill with a dotted red outline, so it reads as "no longer here".
                val outline = MaterialTheme.colorScheme.error
                Text(
                    state,
                    style = MaterialTheme.typography.labelLarge,
                    color = outline,
                    modifier = Modifier
                        .drawBehind {
                            val stroke = 1.5.dp.toPx()
                            drawRoundRect(
                                outline,
                                topLeft = Offset(stroke / 2, stroke / 2),
                                size = Size(size.width - stroke, size.height - stroke),
                                cornerRadius = CornerRadius(size.height / 2),
                                style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))),
                            )
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            } else {
                Surface(shape = CircleShape, color = pill, contentColor = onPill) {
                    Text(state, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                }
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
