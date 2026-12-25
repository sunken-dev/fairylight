package fairylight.sunken.dev.ui.team

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.LaunchedEffect
import fairylight.sunken.dev.ui.common.StickyBar
import fairylight.sunken.dev.ui.common.SectionHeader
import fairylight.sunken.dev.ui.common.ChoiceChips
import fairylight.sunken.dev.ui.common.EmptyState
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import fairylight.sunken.dev.team.escalatesAtMillis
import fairylight.core.team.MissingPerson
import fairylight.core.MessageId
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import fairylight.sunken.dev.team.MUTE_MILLIS
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import fairylight.core.ZoneId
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
/** [top]: warnings shown first, scrolling with the list; it applies the gap it is given while it shows any. */
internal fun AlertsTab(team: TeamCode, ui: TeamUi, actions: TeamActions, top: @Composable (gap: Modifier) -> Unit = {}, snackbar: @Composable () -> Unit = {}) {
    var reporting by rememberSaveable { mutableStateOf(false) }
    var calling by rememberSaveable { mutableStateOf(false) }
    var changingZone by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(FeedFilter.ALL) }
    var removing by rememberSaveable { mutableStateOf<Long?>(null) }
    // Wall time = monotonic time + this offset; it only changes when the phone clock is set.
    val wallOffset = ui.wallNow - ui.monoNow
    // Sorting and filtering only when the content changes, not on every clock tick.
    val open = remember(ui.alerts, ui.missing) {
        ui.alerts.filter { it.open }.map { FeedItem.Alert(it) } +
            ui.missing.filter { it.open }.sortedByDescending { it.atWall }.map { FeedItem.Missing(it) }
    }
    val allEarlier = remember(ui.alerts, ui.missing, ui.sightings, wallOffset) {
        (ui.alerts.filter { !it.open }.map { it.heardAtMillis + wallOffset to FeedItem.Alert(it) } +
            ui.missing.filter { !it.open }.map { it.atWall to FeedItem.Missing(it) } +
            ui.sightings.map { it.entry.atWall to FeedItem.Sighting(it) })
            .sortedByDescending { it.first }
            .map { it.second }
    }
    // Tapping a report folds every report of that person into its newest one.
    var foldedPerson by rememberSaveable { mutableStateOf<String?>(null) }
    val foldedReports = remember(ui.sightings, foldedPerson) {
        foldedPerson?.let { key -> ui.sightings.map { it.entry }.filter { personKey(it.who) == key }.sortedByDescending { it.atWall } }.orEmpty()
    }
    val earlier = remember(allEarlier, filter, foldedReports) {
        val shownFor = foldedReports.firstOrNull()?.id
        allEarlier.filter { it.shownFor(filter) }.filterNot { item ->
            item is FeedItem.Sighting && foldedReports.any { it.id == item.row.entry.id } && item.row.entry.id != shownFor
        }
    }
    val toggleFold = { entry: fairylight.core.team.SightingEntry ->
        val key = personKey(entry.who)
        foldedPerson = if (key == null || key == foldedPerson) null else key
    }
    // The sightings there were when this phone sent its report; the first new one is that report, brought into view.
    var sentAfter by remember { mutableStateOf<Set<MessageId>?>(null) }
    val reveal = sentAfter?.let { known ->
        earlier.withIndex().firstOrNull { (_, item) -> item is FeedItem.Sighting && item.row.entry.id !in known }
    }?.let { (index, item) -> IndexedValue<Any>(index, item.key) }
    val reducedMotion = LocalReducedMotion.current
    val card: @Composable (FeedItem) -> Unit = { item ->
        if (item is FeedItem.Sighting) {
            val folded = if (foldedReports.firstOrNull()?.id == item.row.entry.id) foldedReports else emptyList()
            SightingCard(team, item.row, folded = folded, onToggle = { toggleFold(item.row.entry) })
        } else {
            FeedCard(team, wallOffset, ui.monoNow, item, actions, ui.held, ui.muted, ui.ringingHere)
        }
    }
    Column(Modifier.fillMaxSize()) {
        val empty = open.isEmpty() && allEarlier.isEmpty()
        // The undo offer sits over the list's bottom, above the bar, never over its buttons.
        Box(Modifier.weight(1f).fillMaxWidth()) {
        PinnedHeaderList(
            modifier = Modifier.fillMaxSize(),
            reveal = reveal,
            onRevealed = { sentAfter = null },
            header = {
                Column {
                    top(Modifier.padding(bottom = 12.dp))
                    MyZoneRow(team, ui.myZone, onChange = { changingZone = true })
                }
                open.forEach { item -> key(item.key) { card(item) } }
                // Below what needs someone now, so a message never pushes an alert down.
                if (ui.publicAlerts.isNotEmpty()) ShownToGuests(ui.publicAlerts, onRemove = { removing = it.value })
                if (allEarlier.isNotEmpty()) {
                    SectionHeader(stringResource(R.string.feed_earlier), Modifier.padding(top = 8.dp))
                    FeedFilterRow(filter, onChange = { filter = it })
                }
            },
            items = { room ->
                if (empty) {
                    // Centred in the room below the zone row while it fits; with large text it scrolls.
                    item(key = "empty", contentType = "empty") { NoAlertsYet(room) }
                }
                if (allEarlier.isNotEmpty() && earlier.isEmpty()) {
                    item(key = "filtered-empty", contentType = "hint") {
                        Text(stringResource(R.string.feed_filtered_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(earlier, key = { it.key }, contentType = { it::class }) { item ->
                    Box(Modifier.feedPlacement(this, reducedMotion)) { card(item) }
                }
            },
        )
        Box(Modifier.align(Alignment.BottomCenter)) { snackbar() }
        }
        // Both actions one tap away; calling for backup is the urgent one and gets the main colour.
        // Side by side while both labels fit, otherwise one above the other.
        StickyBar(atScreenBottom = false) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilledTonalButton(onClick = { reporting = true }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.report_button), textAlign = TextAlign.Center) }
                Button(onClick = { calling = true }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.call_teammates_button), textAlign = TextAlign.Center) }
            }
        }
    }
    ui.publicAlerts.firstOrNull { it.id.value == removing }?.let { message ->
        RemoveMessageDialog(message, onRemove = { removing = null; actions.withdrawPublicAlert(message.id) }, onDismiss = { removing = null })
    }
    if (calling) {
        CallTeamDialog(team, ui.myZone, onCall = { zone -> calling = false; actions.callTeam(zone) }, onDismiss = { calling = false })
    }
    if (reporting) {
        ReportDialog(team, ui.myZone, onSend = { who, zone, note ->
            reporting = false
            sentAfter = ui.sightings.mapTo(mutableSetOf()) { it.entry.id }
            actions.report(who, zone, note)
        }, onDismiss = { reporting = false })
    }
    if (changingZone) {
        MyZoneDialog(team, ui.myZone, onSelect = { changingZone = false; actions.setMyZone(it) }, onDismiss = { changingZone = false })
    }
}

/** The empty state's tag, for tests that measure it. */
internal const val NO_ALERTS_YET = "no-alerts-yet"

/** Centred in [room]; in its compact form, tile beside the text, where the full one does not fit (a phone held sideways). */
@Composable
private fun NoAlertsYet(room: Dp) {
    val icon = rememberVectorPainter(Icons.Filled.Notifications)
    val text = stringResource(R.string.alerts_empty)
    SubcomposeLayout(Modifier.fillMaxWidth()) { constraints ->
        val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        // Measured only, never placed or announced: it decides which form fits.
        val full = subcompose("probe") { Box(Modifier.clearAndSetSemantics {}) { EmptyState(icon, text) } }.single().measure(loose)
        val compact = full.height > room.roundToPx()
        val shown = subcompose(compact) {
            EmptyState(icon, text, Modifier.testTag(NO_ALERTS_YET).then(if (compact) Modifier.padding(horizontal = 24.dp) else Modifier), compact = compact)
        }.single().measure(loose)
        val height = maxOf(shown.height, room.roundToPx())
        layout(constraints.maxWidth, height) { shown.place((constraints.maxWidth - shown.width) / 2, (height - shown.height) / 2) }
    }
}

@Composable
private fun FeedCard(team: TeamCode, wallOffset: Long, monoNow: Long, item: FeedItem, actions: TeamActions, held: Held?, muted: Map<MessageId, Long>, ringingHere: MessageId?) = when (item) {
    is FeedItem.Alert -> AlertCard(
        team, wallOffset, monoNow, item.alert, actions,
        pending = held == Held(HeldKind.RESOLVED, item.alert.id),
        mutedUntil = muted[item.alert.id],
        ringsHere = item.alert.id == ringingHere,
    )
    is FeedItem.Sighting -> SightingCard(team, item.row)
    is FeedItem.Missing -> MissingCard(item.person, onFound = { actions.markFound(item.person.id) }, pending = held == Held(HeldKind.FOUND, item.person.id))
}

/**
 * The header (zone, open alerts, filter) stays put and only [items] scroll below it; they get the
 * list's room, its height inside its padding. When the header leaves less than [minListHeight] for
 * the list, everything scrolls together instead, so nothing is ever out of reach, and the room is 0.
 * [reveal] (an item's index in [items] and its key) is scrolled fully into view, then [onRevealed] is called.
 */
@Composable
private fun PinnedHeaderList(
    modifier: Modifier,
    header: @Composable ColumnScope.() -> Unit,
    items: LazyListScope.(room: Dp) -> Unit,
    minListHeight: Dp = 160.dp,
    reveal: IndexedValue<Any>? = null,
    onRevealed: () -> Unit = {},
) {
    val state = rememberLazyListState()
    val reducedMotion = LocalReducedMotion.current
    val headerColumn: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = header)
    }
    val listPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)
    SubcomposeLayout(modifier) { constraints ->
        val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        // Measured only, never placed or announced: it decides whether the header can stay put.
        val probe = subcompose("probe") { Box(Modifier.clearAndSetSemantics {}) { headerColumn() } }.single().measure(loose)
        if (probe.height + minListHeight.roundToPx() <= constraints.maxHeight) {
            val head = subcompose("header", headerColumn).single().measure(loose)
            val listHeight = constraints.maxHeight - head.height
            val room = listHeight.toDp() - listPadding.calculateTopPadding() - listPadding.calculateBottomPadding()
            val list = subcompose("list") {
                if (reveal != null) LaunchedEffect(reveal) { state.reveal(reveal.index, reveal.value, reducedMotion); onRevealed() }
                LazyColumn(state = state, contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) { items(room) }
            }.single().measure(constraints.copy(minHeight = listHeight, maxHeight = listHeight))
            layout(constraints.maxWidth, constraints.maxHeight) {
                head.place(0, 0)
                list.place(0, head.height)
            }
        } else {
            val all = subcompose("all") {
                // The header is the list's first item here.
                if (reveal != null) LaunchedEffect(reveal) { state.reveal(reveal.index + 1, reveal.value, reducedMotion); onRevealed() }
                LazyColumn(state = state, contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item(key = "header", contentType = "header") { headerColumn() }
                    items(0.dp)
                }
            }.single().measure(constraints)
            layout(constraints.maxWidth, constraints.maxHeight) { all.place(0, 0) }
        }
    }
}

/** Scrolls the item at [index] with [key] fully into view, as little as needed, keeping its top in view where it is taller than the list. */
private suspend fun LazyListState.reveal(index: Int, key: Any, reducedMotion: Boolean) {
    val laidOut = snapshotFlow { layoutInfo }.first { info -> info.totalItemsCount > index }
    val item = laidOut.visibleItemsInfo.firstOrNull { it.key == key }
    if (item == null) {
        scrollToItem(index)
        return
    }
    val below = item.offset + item.size - laidOut.viewportEndOffset
    val distance = minOf(below, item.offset - laidOut.viewportStartOffset).toFloat()
    if (distance <= 0f) return
    if (reducedMotion) scrollBy(distance) else animateScrollBy(distance)
}

@Composable
private fun FeedFilterRow(filter: FeedFilter, onChange: (FeedFilter) -> Unit) {
    ChoiceChips(FeedFilter.entries, filter, label = { stringResource(it.label) }, onSelect = onChange, modifier = Modifier.fillMaxWidth())
}

/** Items slide to their new place instead of jumping; with reduced motion they move at once. */
private fun Modifier.feedPlacement(scope: LazyItemScope, reducedMotion: Boolean): Modifier =
    if (reducedMotion) this else with(scope) { this@feedPlacement.animateItem() }

@Composable
private fun MyZoneRow(team: TeamCode, zone: ZoneId?, onChange: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Place, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Text(
            stringResource(R.string.my_zone, zone?.value?.let(team.event.zones::getOrNull) ?: stringResource(R.string.my_zone_unknown)),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
        val changeLabel = stringResource(R.string.my_zone_change_description)
        TextButton(onClick = onChange, modifier = Modifier.clearAndSetSemantics { contentDescription = changeLabel; role = Role.Button; onClick { onChange(); true } }) {
            Text(stringResource(R.string.my_zone_change))
        }
    }
}

@Composable
private fun AlertCard(team: TeamCode, wallOffset: Long, monoNow: Long, alert: TeamAlert, actions: TeamActions, pending: Boolean = false, mutedUntil: Long? = null, ringsHere: Boolean = false) {
    val open = alert.open
    val urgent = alert.rings
    val toAnswer = open && !alert.mine
    val guest = alert.guest?.let {
        stringResource(if (isWristNumber(team.event.identity, it)) R.string.alert_guest_number else R.string.alert_guest_name, it)
    }
    val noCode = if (alert.hasEventCode) null else stringResource(R.string.alert_no_code)
    FeedCardLayout(
        icon = painterResource(if (alert.teammate != null) R.drawable.ic_kind_backup else R.drawable.ic_kind_help),
        // Someone has to go there: the place stands out, and who calls is said below it.
        title = if (toAnswer) zoneName(team.event, alert.zone) else alertTitle(team, alert),
        titleStyle = if (toAnswer) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
        time = clockTime(alert.heardAtMillis + wallOffset),
        second = listOfNotNull(
            alert.teammate?.takeIf { toAnswer }?.let { stringResource(R.string.ringing_title_team, it) },
            phaseText(alert, monoNow),
        ).joinToString(" · "),
        third = listOfNotNull(guest, noCode).joinToString(" · "),
        urgent = urgent,
        dimmed = !alert.hasEventCode,
        modifier = if (pending) Modifier.alpha(PENDING_ALPHA) else Modifier,
        actions = when {
            pending -> {
                { PendingText(stringResource(R.string.team_pending_resolved)) }
            }
            toAnswer -> {
                {
                    // The main action alone at full width, so its label fits on narrow phones. Find only where there
                    // is a Find screen; Resolved only once someone is coming, or where nobody can answer.
                    val find = actions.find
                    if (urgent) {
                        Button(onClick = { actions.imComing(alert.id) }, colors = urgentButtonColors(), modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.alert_coming)) }
                        // Mute only where it changes something: this phone rings for the alert, or it is muted.
                        val mutable = ringsHere || mutedUntil != null
                        if (find != null || mutable) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                if (find != null) {
                                    OutlinedButton(onClick = { find(alert) }, colors = urgentOutlinedColors(), border = urgentOutlinedBorder(), modifier = Modifier.weight(1f)) { Text(stringResource(R.string.alert_find)) }
                                }
                                if (mutable) {
                                    MuteAction(
                                        mutedUntil?.let { it - monoNow },
                                        ringsAgainAt = mutedUntil?.let { clockTime(it + wallOffset) },
                                        onMute = { actions.mute(alert.id) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    } else {
                        if (find != null) {
                            FilledTonalButton(onClick = { find(alert) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.alert_find)) }
                        }
                        OutlinedButton(onClick = { actions.resolve(alert.id) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.alert_resolve)) }
                    }
                }
            }
            open -> {
                { OutlinedButton(onClick = { actions.resolve(alert.id) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.alert_resolve)) } }
            }
            else -> null
        },
    )
}

/**
 * Mutes a ringing alert on this phone only. While muted ([mutedForMillis] not null) the same place
 * shows a muted icon with the time left instead, so the card keeps its size; one live region for both,
 * so TalkBack says when the mute starts and ends. TalkBack hears the clock time it rings again
 * ([ringsAgainAt]), which stays the same while muted, not the countdown, which would be read anew at every step.
 */
@Composable
private fun MuteAction(mutedForMillis: Long?, ringsAgainAt: String?, onMute: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(if (mutedForMillis != null) R.string.alert_muted else R.string.alert_mute)
    val actionLabel = stringResource(R.string.alert_mute_action)
    // Counts down by itself between the updates that bring [mutedForMillis], on each whole second.
    var leftMillis by remember(mutedForMillis) { mutableLongStateOf(mutedForMillis ?: 0) }
    LaunchedEffect(mutedForMillis) {
        while (mutedForMillis != null && leftMillis > 0) {
            val toNextSecond = (leftMillis % 1000).let { if (it == 0L) 1000 else it }
            delay(toNextSecond)
            leftMillis -= toNextSecond
        }
    }
    val secondsLeft = mutedForMillis?.let { ((leftMillis + 999) / 1000).coerceIn(0, MUTE_MILLIS / 1000).toInt() }
    val ringsAgain = ringsAgainAt?.let { stringResource(R.string.alert_muted_rings_again, it) }
    val content = MaterialTheme.colorScheme.onErrorContainer
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.heightIn(min = 48.dp).clearAndSetSemantics {
            contentDescription = label
            liveRegion = LiveRegionMode.Polite
            if (ringsAgain != null) {
                stateDescription = ringsAgain
            } else {
                role = Role.Button
                onClick(actionLabel) { onMute(); true }
            }
        },
    ) {
        // Stays laid out while muted, unseen, so the card keeps its height however its label wraps.
        TextButton(
            onClick = onMute,
            enabled = secondsLeft == null,
            colors = ButtonDefaults.textButtonColors(contentColor = content),
            modifier = Modifier.fillMaxWidth().alpha(if (secondsLeft == null) 1f else 0f),
        ) { Text(label, textAlign = TextAlign.Center) }
        if (secondsLeft != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val iconSize = with(LocalDensity.current) { 18.sp.toDp() }
                Icon(painterResource(R.drawable.ic_muted), contentDescription = null, tint = content, modifier = Modifier.size(iconSize))
                Text(
                    "%d:%02d".format(secondsLeft / 60, secondsLeft % 60),
                    style = MaterialTheme.typography.labelLarge.merge(TabularNumbers),
                    color = content,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

/** The kind of a feed item at a glance: help call, backup, missing person or reported person. */
@Composable
internal fun KindBadge(icon: Painter, urgent: Boolean, modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (urgent) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.size(44.dp),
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
private fun phaseText(alert: TeamAlert, monoNow: Long): String = when {
    alert.phase == TeamAlertPhase.RESOLVED -> stringResource(R.string.alert_state_resolved, alert.resolvedBy ?: "")
    alert.phase == TeamAlertPhase.CANCELLED -> stringResource(R.string.alert_state_cancelled)
    alert.rings && monoNow >= alert.escalatesAtMillis() -> {
        val minutes = ((monoNow - alert.heardAtMillis) / 60_000).toInt()
        pluralStringResource(R.plurals.alert_state_unanswered, minutes, minutes)
    }
    alert.comingIsMe -> stringResource(R.string.alert_state_coming_me)
    alert.teammate != null && alert.phase == TeamAlertPhase.COMING ->
        alert.comingBy?.let { stringResource(R.string.team_call_coming_by, it) } ?: stringResource(R.string.alert_state_coming)
    alert.teammate != null -> stringResource(R.string.team_call_waiting)
    alert.phase == TeamAlertPhase.NEW -> stringResource(R.string.alert_state_new)
    alert.phase == TeamAlertPhase.RECEIVED -> stringResource(R.string.alert_state_received)
    else -> stringResource(R.string.alert_state_coming)
}