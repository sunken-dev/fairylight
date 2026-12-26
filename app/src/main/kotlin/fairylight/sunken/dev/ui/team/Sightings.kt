package fairylight.sunken.dev.ui.team

import androidx.compose.ui.text.input.ImeAction
import fairylight.core.event.fitText
import fairylight.core.team.SightingEntry
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.ui.common.BigButton

/**
 * A report. Its note takes one line, cut with an ellipsis; opened by a tap the card shows all of it,
 * and with several reports of the person ([folded], newest first) each of them with its note.
 */
@Composable
internal fun SightingCard(team: TeamCode, row: SightingRow, folded: List<SightingEntry> = emptyList(), onToggle: (() -> Unit)? = null) {
    val entry = row.entry
    val before = row.earlier.firstOrNull()?.let { last ->
        pluralStringResource(R.plurals.sighting_seen_before, row.earlier.size, row.earlier.size) +
            ": ${clockTime(last.atWall)} ${zoneName(team.event, last.zone)}"
    }
    val repeated = before != null
    val open = folded.isNotEmpty()
    val several = folded.size > 1
    var noteCut by rememberSaveable(entry.id.value) { mutableStateOf(false) }
    FeedCardLayout(
        icon = painterResource(R.drawable.ic_kind_sighting),
        title = personText(team.event.identity, entry.who),
        time = clockTime(entry.atWall),
        second = stringResource(R.string.sighting_where_by, zoneName(team.event, entry.zone), entry.reporter),
        third = before,
        note = entry.note.takeUnless { several },
        noteOpen = open,
        onNoteCut = { if (!open) noteCut = it },
        container = if (repeated) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        content = if (repeated) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        onClick = onToggle,
        onClickLabel = stringResource(if (folded.isEmpty()) R.string.sighting_show_all else R.string.sighting_show_less),
        expanded = if (onToggle != null && (repeated || several || noteCut)) open else null,
        actions = if (!several) null else {
            {
                folded.forEach { report ->
                    Column(Modifier.fillMaxWidth()) {
                        Text(
                            clockTime(report.atWall) + " · " + stringResource(R.string.sighting_where_by, zoneName(team.event, report.zone), report.reporter),
                            style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers),
                        )
                        report.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        },
    )
}

@Composable
internal fun ReportDialog(team: TeamCode, lastZone: ZoneId?, nearZone: ZoneId?, onSend: (who: String, zone: ZoneId, note: String?) -> Unit, onDismiss: () -> Unit) {
    val identity = team.event.identity
    var who by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    val known = lastZone?.value?.takeIf { it in team.event.zones.indices }
    var zone by rememberSaveable { mutableStateOf(known) }
    // The organizer can fix reports to the reporter's last known zone; only without one is it picked here.
    val canPick = team.event.reporterPicksZone || known == null
    val chosen = if (canPick) zone else known
    val cleaned = identity.limit(who)
    // A report is about someone: without a name or number there is nobody to look out for.
    val ready = chosen != null && cleaned.isNotEmpty()
    ActionSheet(
        title = stringResource(R.string.sighting_report),
        actionLabel = stringResource(R.string.sighting_send),
        actionEnabled = ready,
        onAction = { chosen?.let { onSend(cleaned, ZoneId(it), note.trim().ifEmpty { null }) } },
        onDismiss = onDismiss,
    ) {
        OutlinedTextField(
            value = who,
            onValueChange = { input ->
                who = (if (identity.allowsName) input.filterNot(Char::isISOControl) else input.filter(Char::isDigit))
                    .take(identity.maxLength)
            },
            label = { Text(stringResource(whoLabel(identity))) },
            singleLine = true,
            keyboardOptions = if (identity.allowsName) {
                KeyboardOptions(keyboardType = KeyboardType.Text, capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false)
            } else {
                KeyboardOptions(keyboardType = KeyboardType.Number)
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(stringResource(R.string.sighting_where), style = MaterialTheme.typography.titleSmall)
        if (canPick) {
            ZonePicker(team.event.zones, zone, onSelect = { zone = it }, last = known, near = nearZone?.value)
        } else {
            Text(stringResource(R.string.sighting_where_fixed, team.event.zones[known!!]), style = MaterialTheme.typography.bodyLarge)
        }
        OutlinedTextField(
            value = note,
            onValueChange = { note = fitText(it, TeamMessage.MAX_SIGHTING_NOTE_LENGTH, TeamMessage.MAX_SIGHTING_NOTE_BYTES) },
            label = { Text(stringResource(R.string.sighting_note)) },
            maxLines = 4,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun MyZoneDialog(team: TeamCode, current: ZoneId?, nearZone: ZoneId?, onSelect: (ZoneId) -> Unit, onDismiss: () -> Unit) {
    ZoneDialog(stringResource(R.string.my_zone_title), team.event.zones, current?.value, onSelect = { onSelect(ZoneId(it)) }, onDismiss = onDismiss, last = current?.value, near = nearZone?.value)
}

/** Calls the team to the reporter's last known zone, or to a picked one under the same rules as a sighting. */
@Composable
internal fun CallTeamDialog(team: TeamCode, lastZone: ZoneId?, nearZone: ZoneId?, onCall: (ZoneId) -> Unit, onDismiss: () -> Unit) {
    val known = lastZone?.value?.takeIf { it in team.event.zones.indices }
    var zone by rememberSaveable { mutableStateOf(known) }
    val canPick = team.event.reporterPicksZone || known == null
    val chosen = if (canPick) zone else known
    ActionSheet(
        title = stringResource(R.string.call_team_title),
        actionLabel = stringResource(R.string.call_team_send),
        actionEnabled = chosen != null,
        onAction = { chosen?.let { onCall(ZoneId(it)) } },
        onDismiss = onDismiss,
    ) {
        Text(stringResource(R.string.sighting_where), style = MaterialTheme.typography.titleSmall)
        if (canPick) {
            ZonePicker(team.event.zones, zone, onSelect = { zone = it }, last = known, near = nearZone?.value, startAt = known)
        } else {
            Text(stringResource(R.string.sighting_where_fixed, team.event.zones[known!!]), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

internal fun whoLabel(identity: GuestIdentity): Int = when (identity) {
    GuestIdentity.NAME -> R.string.sighting_who_name
    GuestIdentity.WRIST_NUMBER -> R.string.sighting_who_number
    GuestIdentity.NAME_OR_NUMBER -> R.string.identity_name_or_number
}
