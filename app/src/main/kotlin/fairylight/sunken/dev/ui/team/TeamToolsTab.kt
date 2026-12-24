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
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import fairylight.core.team.MemberStatus
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import fairylight.sunken.dev.ui.common.TileGrid
import fairylight.sunken.dev.ui.common.TileSpec
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.core.event.TeamCode
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.focusOnShow
import fairylight.sunken.dev.ui.common.SectionHeader
import fairylight.sunken.dev.ui.common.ChoiceChips
import fairylight.sunken.dev.ui.theme.card
import fairylight.sunken.dev.ui.common.EmptyState

/**
 * People tab: tiles to report a missing person and to write to every guest, each when the event has it
 * (both show up under Alerts; [onReportedMissing] and [onSentToGuests] follow), own status and the
 * teammates with theirs; [top] as in [AlertsTab].
 */
@Composable
internal fun TeamToolsTab(team: TeamCode, ui: TeamUi, actions: TeamActions, top: @Composable (gap: Modifier) -> Unit = {}, onReportedMissing: () -> Unit = {}, onSentToGuests: () -> Unit = {}) {
    var reportingMissing by rememberSaveable { mutableStateOf(false) }
    var writingToGuests by rememberSaveable { mutableStateOf(false) }
    val tiles = listOfNotNull(
        TileSpec(ImageVector.vectorResource(R.drawable.ic_kind_missing), stringResource(R.string.missing_tile), stringResource(R.string.missing_tile_summary)) { reportingMissing = true }
            .takeIf { team.event.missingPersons },
        TileSpec(ImageVector.vectorResource(R.drawable.ic_kind_public), stringResource(R.string.public_alert_open), summary = null) { writingToGuests = true }
            .takeIf { team.event.publicAlerts },
    )
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column {
                top(Modifier.padding(bottom = 12.dp))
                if (tiles.isNotEmpty()) TileGrid(tiles)
            }
        }
        item { SectionTitle(stringResource(R.string.team_my_status)) }
        item {
            // Radio choices, not toggles: a member is either free or busy.
            ChoiceChips(
                listOf(false, true),
                selected = ui.busy,
                label = { busy -> stringResource(if (busy) R.string.team_busy else R.string.team_free) },
                onSelect = actions.setBusy,
                modifier = Modifier.fillMaxWidth(),
                equalWidth = true,
            )
        }
        item { SectionTitle(stringResource(R.string.team_status_title)) }
        if (ui.statuses.isEmpty()) item { EmptyState(painterResource(R.drawable.ic_group), stringResource(R.string.team_status_empty), compact = true) }
        items(ui.statuses, key = { "s" + it.member }) { status ->
            TeammateRow(status, ui.heartbeats[status.member], ui.wallNow, silentAfterMillis(team.event), ui.batteries[status.member])
        }
    }
    if (writingToGuests) PublicAlertDialog(onSend = { writingToGuests = false; actions.sendPublicAlert(it); onSentToGuests() }, onDismiss = { writingToGuests = false })
    if (reportingMissing) MissingDialog(onSend = { who, note -> reportingMissing = false; actions.reportMissing(who, note); onReportedMissing() }, onDismiss = { reportingMissing = false })
}

/**
 * One teammate: name with pronouns, free, busy, in guest mode, left or unknown, when their phone was last
 * heard (its status or its newest heartbeat, sent at [heartbeatWall]) and its battery. A member on duty
 * whose phone was not heard for [silentAfter] is unknown, as on the network map.
 */
@Composable
private fun TeammateRow(status: MemberStatus, heartbeatWall: Long?, wallNow: Long, silentAfter: Long, battery: BatteryLevel?) {
    val colors = MaterialTheme.colorScheme
    val present = !status.left && !status.offDuty
    val lastHeard = maxOf(status.lastHeardWall, heartbeatWall ?: Long.MIN_VALUE)
    val unknown = present && wallNow - lastHeard > silentAfter
    Surface(
        shape = MaterialTheme.shapes.card,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                // The pronouns move below a name that leaves them no room; neither is ever cut.
                FlowRow(itemVerticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(status.name, style = MaterialTheme.typography.titleMedium)
                    status.pronouns?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                // The battery moves to a line of its own when both do not fit (narrow phones, large text).
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.team_last_heard, ago(wallNow, lastHeard)),
                        style = MaterialTheme.typography.bodySmall.merge(TabularNumbers),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (battery != null && present) BatteryBadge(battery)
                }
            }
            // Red stays for what needs action now (calls, missing persons); busy is just a state. A dashed
            // outline marks who is not on duty or not heard: empty for left, purple for guest mode, grey for unknown.
            when {
                status.left -> StatusPill(stringResource(R.string.team_status_left), Color.Transparent, colors.outline, dashes = colors.outline)
                status.offDuty -> StatusPill(stringResource(R.string.team_status_guest), colors.primaryContainer, colors.onPrimaryContainer, dashes = colors.primary)
                unknown -> StatusPill(stringResource(R.string.team_status_unknown), colors.surfaceVariant, colors.onSurfaceVariant, dashes = colors.outline)
                status.busy -> StatusPill(stringResource(R.string.team_status_busy), colors.secondaryContainer, colors.onSecondaryContainer)
                else -> StatusPill(stringResource(R.string.team_status_free), colors.tertiaryContainer, colors.onTertiaryContainer)
            }
        }
    }
}

/** A teammate's state as a pill in [fill] with [content] text, ringed by a dashed line in [dashes] when given. */
@Composable
private fun StatusPill(text: String, fill: Color, content: Color, dashes: Color? = null) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = content,
        modifier = Modifier
            .background(fill, CircleShape)
            .then(
                if (dashes == null) {
                    Modifier
                } else {
                    Modifier.drawBehind {
                        val stroke = 1.5.dp.toPx()
                        drawRoundRect(
                            dashes,
                            topLeft = Offset(stroke / 2, stroke / 2),
                            size = Size(size.width - stroke, size.height - stroke),
                            cornerRadius = CornerRadius(size.height / 2),
                            style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))),
                        )
                    }
                },
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun SectionTitle(text: String) {
    SectionHeader(text, Modifier.padding(top = 8.dp))
}


/** Like reporting a sighting: a full-screen page with one large Send button the keyboard never hides. */
@Composable
private fun MissingDialog(onSend: (String, String) -> Unit, onDismiss: () -> Unit) {
    var who by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    ActionSheet(
        title = stringResource(R.string.missing_report),
        actionLabel = stringResource(R.string.sighting_send),
        actionEnabled = MISSING_WHO.limit(who).isNotEmpty(),
        onAction = { onSend(who, note) },
        onDismiss = onDismiss,
    ) {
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
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Missing persons are described freely: a name, a number or what they look like. */
private val MISSING_WHO = fairylight.core.event.GuestIdentity.NAME
