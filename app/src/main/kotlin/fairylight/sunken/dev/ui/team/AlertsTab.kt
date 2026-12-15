package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import fairylight.core.team.MissingPerson
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fairylight.core.ZoneId
import fairylight.core.event.GuestIdentity
import fairylight.core.event.TeamCode
import fairylight.core.team.TeamAlert
import fairylight.core.team.TeamAlertPhase
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.theme.LocalReducedMotion

/** One list of everything the team needs to act on or know (spec: Alerts tab): open calls first, then sightings and closed calls by time. */
private sealed interface FeedItem {
    val key: String

    data class Alert(val alert: TeamAlert) : FeedItem {
        override val key get() = "a" + alert.id.value
    }

    data class Sighting(val row: SightingRow) : FeedItem {
        override val key get() = "s" + row.entry.id.value
    }

    data class Missing(val person: MissingPerson) : FeedItem {
        override val key get() = "m" + person.id.value
    }
}

/** Which earlier items to show: alerts are calls for help, backup and missing persons; reports are sightings. */
internal enum class FeedFilter(val label: Int) { ALL(R.string.feed_all), ALERTS(R.string.feed_alerts), REPORTS(R.string.feed_reports) }

private fun FeedItem.shownFor(filter: FeedFilter) = when (filter) {
    FeedFilter.ALL -> true
    FeedFilter.ALERTS -> this !is FeedItem.Sighting
    FeedFilter.REPORTS -> this is FeedItem.Sighting
}

@Composable
internal fun AlertsTab(team: TeamCode, ui: TeamUi, actions: TeamActions) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    var reporting by rememberSaveable { mutableStateOf(false) }
    var calling by rememberSaveable { mutableStateOf(false) }
    var changingZone by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(FeedFilter.ALL) }
    val open = ui.alerts.filter { it.open }.map { FeedItem.Alert(it) } +
        ui.missing.filter { it.open }.sortedByDescending { it.atWall }.map { FeedItem.Missing(it) }
    val allEarlier = (ui.alerts.filter { !it.open }.map { ui.wallTimeOf(it.heardAtMillis) to FeedItem.Alert(it) } +
        ui.missing.filter { !it.open }.map { it.atWall to FeedItem.Missing(it) } +
        ui.sightings.map { it.entry.atWall to FeedItem.Sighting(it) })
        .sortedByDescending { it.first }
        .map { it.second }
    val earlier = allEarlier.filter { it.shownFor(filter) }
    val reducedMotion = LocalReducedMotion.current
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "zone") { MyZoneRow(team, ui.myZone, onChange = { changingZone = true }) }
            if (open.isEmpty() && allEarlier.isEmpty()) {
                item(key = "empty") {
                    Column(
                        Modifier.fillParentMaxHeight(0.8f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(88.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Notifications, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }
                        Text(stringResource(R.string.alerts_empty), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    }
                }
            }
            items(open, key = { it.key }) { item ->
                Box(Modifier.feedPlacement(this, reducedMotion)) { FeedCard(team, ui, item, actions) }
            }
            if (allEarlier.isNotEmpty()) {
                item(key = "earlier") { SectionHeading(stringResource(R.string.feed_earlier)) }
                item(key = "filter") { FeedFilterRow(filter, onChange = { filter = it }) }
                if (earlier.isEmpty()) {
                    item(key = "filtered-empty") {
                        Text(stringResource(R.string.feed_filtered_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            items(earlier, key = { it.key }) { item ->
                Box(Modifier.feedPlacement(this, reducedMotion)) { FeedCard(team, ui, item, actions) }
            }
        }
        Button(
            onClick = { choosing = true },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 56.dp),
        ) { Text(stringResource(R.string.report_button), style = MaterialTheme.typography.titleMedium) }
    }
    if (choosing) {
        ReportChoiceDialog(
            onCall = { choosing = false; calling = true },
            onSighting = { choosing = false; reporting = true },
            onDismiss = { choosing = false },
        )
    }
    if (calling) {
        CallTeamDialog(team, ui.myZone, onCall = { zone -> calling = false; actions.callTeam(zone) }, onDismiss = { calling = false })
    }
    if (reporting) {
        ReportDialog(team, ui.myZone, onSend = { who, zone, note -> reporting = false; actions.report(who, zone, note) }, onDismiss = { reporting = false })
    }
    if (changingZone) {
        MyZoneDialog(team, ui.myZone, onSelect = { changingZone = false; actions.setMyZone(it) }, onDismiss = { changingZone = false })
    }
}

@Composable
private fun FeedCard(team: TeamCode, ui: TeamUi, item: FeedItem, actions: TeamActions) = when (item) {
    is FeedItem.Alert -> AlertCard(team, ui, item.alert, actions)
    is FeedItem.Sighting -> SightingCard(team, ui, item.row)
    is FeedItem.Missing -> MissingCard(item.person, onFound = { actions.markFound(item.person.id) })
}

@Composable
private fun FeedFilterRow(filter: FeedFilter, onChange: (FeedFilter) -> Unit) {
    val filters = FeedFilter.entries
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        filters.forEachIndexed { index, option ->
            SegmentedButton(
                selected = filter == option,
                onClick = { onChange(option) },
                shape = SegmentedButtonDefaults.itemShape(index, filters.size),
            ) { Text(stringResource(option.label), maxLines = 1) }
        }
    }
}

/** Items slide to their new place instead of jumping; with reduced motion they move at once. */
private fun Modifier.feedPlacement(scope: LazyItemScope, reducedMotion: Boolean): Modifier =
    if (reducedMotion) this else with(scope) { this@feedPlacement.animateItem() }

@Composable
private fun SectionHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
    )
}

@Composable
private fun MyZoneRow(team: TeamCode, zone: ZoneId?, onChange: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Place, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Text(
            stringResource(R.string.my_zone, zone?.value?.let(team.event.zones::getOrNull) ?: stringResource(R.string.my_zone_unknown)),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
        val changeLabel = stringResource(R.string.my_zone_change_description)
        TextButton(onClick = onChange, modifier = Modifier.clearAndSetSemantics { contentDescription = changeLabel; role = Role.Button; onClick { onChange(); true } }) {
            Text(stringResource(R.string.my_zone_change))
        }
    }
}

@Composable
private fun AlertCard(team: TeamCode, ui: TeamUi, alert: TeamAlert, actions: TeamActions) {
    val open = alert.open
    val urgent = alert.rings
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        border = feedCardBorder(urgent),
        colors = CardDefaults.cardColors(
            containerColor = if (urgent) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = if (urgent) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // The texts are read as one item; the buttons stay separate actions.
            Row(Modifier.semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.Top) {
                KindBadge(painterResource(if (alert.teammate != null) R.drawable.ic_kind_backup else R.drawable.ic_kind_help), urgent)
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(alertTitle(team, alert), style = if (open) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${ago(ui.monoNow, alert.heardAtMillis)} · ${clockTime(ui.wallTimeOf(alert.heardAtMillis))}",
                        style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers),
                    )
                    alert.guest?.let {
                        val text = if (isWristNumber(team.event.identity, it)) R.string.alert_guest_number else R.string.alert_guest_name
                        Text(stringResource(text, it), style = MaterialTheme.typography.bodyLarge)
                    }
                    if (!alert.hasEventCode) Text(stringResource(R.string.alert_no_code), style = MaterialTheme.typography.bodyMedium)
                    Text(phaseText(alert), style = MaterialTheme.typography.titleSmall)
                }
            }
            if (open && !alert.mine) {
                // Always two rows: the main action alone at full width, so its label fits on narrow
                // phones, and the card keeps its size when someone answers.
                if (urgent) {
                    Button(onClick = { actions.imComing(alert.id) }, colors = urgentButtonColors(), modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.alert_coming)) }
                } else {
                    FilledTonalButton(onClick = { actions.find(alert) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.alert_find)) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    val outlinedColors = if (urgent) urgentOutlinedColors() else ButtonDefaults.outlinedButtonColors()
                    val outlinedBorder = if (urgent) urgentOutlinedBorder() else ButtonDefaults.outlinedButtonBorder(enabled = true)
                    if (urgent) {
                        OutlinedButton(onClick = { actions.find(alert) }, colors = outlinedColors, border = outlinedBorder, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.alert_find)) }
                    }
                    OutlinedButton(onClick = { actions.resolve(alert.id) }, colors = outlinedColors, border = outlinedBorder, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.alert_resolve)) }
                }
            } else if (open) {
                OutlinedButton(onClick = { actions.resolve(alert.id) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.alert_resolve)) }
            }
        }
    }
}

/** The kind of a feed item at a glance: help call, backup, missing person or reported person. */
@Composable
internal fun KindBadge(icon: Painter, urgent: Boolean) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (urgent) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.size(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null) }
    }
}

@Composable
private fun alertTitle(team: TeamCode, alert: TeamAlert): String {
    val zone = zoneName(team.event, alert.zone)
    return when {
        alert.mine -> stringResource(R.string.team_call_mine) + " · " + zone
        alert.teammate != null -> stringResource(R.string.ringing_title_team, alert.teammate!!) + " · " + zone
        else -> zone
    }
}

@Composable
private fun phaseText(alert: TeamAlert): String = when {
    alert.phase == TeamAlertPhase.RESOLVED -> stringResource(R.string.alert_state_resolved, alert.resolvedBy ?: "")
    alert.comingIsMe -> stringResource(R.string.alert_state_coming_me)
    alert.teammate != null && alert.phase == TeamAlertPhase.COMING ->
        alert.comingBy?.let { stringResource(R.string.team_call_coming_by, it) } ?: stringResource(R.string.alert_state_coming)
    alert.teammate != null -> stringResource(R.string.team_call_waiting)
    alert.phase == TeamAlertPhase.NEW -> stringResource(R.string.alert_state_new)
    alert.phase == TeamAlertPhase.RECEIVED -> stringResource(R.string.alert_state_received)
    else -> stringResource(R.string.alert_state_coming)
}

/** Two big choices, so the right report is one tap away. */
@Composable
private fun ReportChoiceDialog(onCall: () -> Unit, onSighting: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.report_choose_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ChoiceCard(painterResource(R.drawable.ic_kind_backup), stringResource(R.string.call_team), stringResource(R.string.call_team_hint), onCall)
                ChoiceCard(painterResource(R.drawable.ic_kind_sighting), stringResource(R.string.sighting_report), stringResource(R.string.sighting_report_hint), onSighting)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
    )
}

@Composable
private fun ChoiceCard(icon: Painter, title: String, hint: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.padding(start = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
