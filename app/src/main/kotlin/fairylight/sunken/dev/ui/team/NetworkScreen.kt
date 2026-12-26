package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
import fairylight.sunken.dev.ui.common.EmptyState
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.material.icons.filled.Place
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.core.event.EventInfo
import fairylight.core.team.NetworkDevice
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.AppTopBar
import fairylight.sunken.dev.ui.common.WarningBanner
import fairylight.sunken.dev.ui.theme.card

/**
 * A device that missed three heartbeats is shown as silent, and its links as broken. Team phones
 * and beacons report at the event's interval plus up to 30 s (TeamSession).
 */
internal fun silentAfterMillis(event: EventInfo): Long = 3 * (event.heartbeatMinutes * 60_000L + 30_000L)

internal fun silentMembers(devices: List<NetworkDevice>, wallNow: Long, event: EventInfo): Set<Long> =
    devices.filter { wallNow - it.atWall > silentAfterMillis(event) }.map { it.member }.toSet()

/**
 * The network as the team phones and anchors report it (spec: network view): for each device
 * whom it hears and how well, and which devices are cut off or silent, so an organizer can find
 * reachability problems before guests depend on them. Above it the two ways to set up a beacon:
 * [onSetUpBeacon] for another device, [onUseAsBeacon] makes this phone the beacon of a zone (its index),
 * which leaves the event as a team phone. [onChangeZone] moves a beacon that has reported.
 */
@Composable
fun NetworkScreen(
    event: EventInfo,
    devices: List<NetworkDevice>,
    wallNow: Long,
    onBack: () -> Unit,
    onSetUpBeacon: () -> Unit,
    onUseAsBeacon: (zoneIndex: Int) -> Unit,
    onChangeZone: (beaconId: Long, zoneIndex: Int) -> Unit,
) {
    var pickingZone by rememberSaveable { mutableStateOf(false) }
    var confirmingZone by rememberSaveable { mutableStateOf<Int?>(null) }
    var movingBeacon by rememberSaveable { mutableStateOf<Long?>(null) }
    val sorted = devices.sortedWith(compareBy<NetworkDevice> { it.role != TeamMessage.DeviceRole.ANCHOR }.thenBy { label(event, it) })
    val silent = devices.count { wallNow - it.atWall > silentAfterMillis(event) }
    val isolated = devices.count { it.heard.none { link -> link.member != null } && devices.size > 1 }
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AppTopBar(
                title = stringResource(R.string.network_title),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back)) }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "beacons") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = onSetUpBeacon, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.beacon_setup_title)) }
                    OutlinedButton(onClick = { pickingZone = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_anchor)) }
                }
            }
            item(key = "summary") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(pluralStringResource(R.plurals.network_devices, devices.size, devices.size), style = MaterialTheme.typography.titleMedium)
                    Text(pluralStringResource(R.plurals.network_hint, event.heartbeatMinutes, event.heartbeatMinutes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (isolated > 0) WarningBanner(pluralStringResource(R.plurals.network_isolated, isolated, isolated))
                    if (silent > 0) WarningBanner(pluralStringResource(R.plurals.network_silent, silent, silent))
                }
            }
            if (devices.isEmpty()) {
                item(key = "empty") { EmptyState(rememberVectorPainter(Icons.Filled.Place), stringResource(R.string.network_empty)) }
            } else {
                // The overview first, the details of each device below it.
                item(key = "graph") { NetworkGraph(event, devices, wallNow) }
            }
            items(sorted, key = { it.member }) { device -> DeviceCard(event, device, devices, wallNow, onChangeZone = { movingBeacon = device.member }) }
        }
    }
    if (pickingZone) {
        ZoneDialog(
            title = stringResource(R.string.anchor_pick_zone),
            explanation = stringResource(R.string.anchor_explain),
            zones = event.zones,
            selected = null,
            onSelect = { index ->
                pickingZone = false
                confirmingZone = index
            },
            onDismiss = { pickingZone = false },
        )
    }
    confirmingZone?.let { zone ->
        AlertDialog(
            onDismissRequest = { confirmingZone = null },
            title = { Text(stringResource(R.string.settings_leave_title)) },
            text = { Text(stringResource(R.string.anchor_leave_text, event.zones.getOrNull(zone).orEmpty())) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingZone = null
                    onUseAsBeacon(zone)
                }) { Text(stringResource(R.string.become_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmingZone = null }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        )
    }
    movingBeacon?.let { beacon ->
        ZoneDialog(
            title = stringResource(R.string.beacon_pick_zone),
            zones = event.zones,
            selected = devices.firstOrNull { it.member == beacon }?.zone?.value,
            onSelect = { index ->
                movingBeacon = null
                onChangeZone(beacon, index)
            },
            onDismiss = { movingBeacon = null },
        )
    }
}

/** The graph's label: the device's name, and its battery when known ("Bar · 15%"); [percent] formats the level. */
internal fun graphLabel(event: EventInfo, device: NetworkDevice, percent: (Int) -> String): String =
    label(event, device) + (device.battery?.let { " · " + percent(it) } ?: "")

internal fun label(event: EventInfo, device: NetworkDevice): String = when (device.role) {
    TeamMessage.DeviceRole.ANCHOR -> device.zone?.value?.let(event.zones::getOrNull) ?: "?"
    TeamMessage.DeviceRole.TEAM -> device.name ?: "?"
}

@Composable
private fun DeviceCard(event: EventInfo, device: NetworkDevice, all: List<NetworkDevice>, wallNow: Long, onChangeZone: () -> Unit) {
    val silent = wallNow - device.atWall > silentAfterMillis(event)
    val linked = device.heard.mapNotNull { link -> all.firstOrNull { it.member == link.member }?.let { it to link.rssi } }
    val cutOff = linked.isEmpty() && all.size > 1
    val warn = silent || cutOff
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.card,
        colors = CardDefaults.cardColors(
            containerColor = if (warn) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = if (warn) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
                val role = stringResource(if (device.role == TeamMessage.DeviceRole.ANCHOR) R.string.network_role_beacon else R.string.network_role_team)
                Text("$role · ${label(event, device)}", style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.network_reported, ago(wallNow, device.atWall)),
                    style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers),
                )
                device.battery?.let { BatteryBadge(fairylight.sunken.dev.team.BatteryLevel(it, device.charging)) }
                if (silent) Text(stringResource(R.string.network_silent_one), style = MaterialTheme.typography.bodyMedium)
                if (cutOff) Text(stringResource(R.string.network_cut_off), style = MaterialTheme.typography.bodyMedium)
            }
            if (linked.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    linked.forEach { (other, rssi) ->
                        Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                            Text(
                                "${label(event, other)} · ${stringResource(signalWord(rssi))}",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
            if (device.othersInRange > 0) {
                Text(pluralStringResource(R.plurals.network_others, device.othersInRange, device.othersInRange), style = MaterialTheme.typography.bodyMedium)
            }
            if (device.role == TeamMessage.DeviceRole.ANCHOR) OutlinedButton(onClick = onChangeZone) { Text(stringResource(R.string.beacon_change_zone)) }
        }
    }
}

internal fun signalWord(rssi: Int): Int = when {
    rssi >= -65 -> R.string.network_signal_strong
    rssi >= -80 -> R.string.network_signal_ok
    else -> R.string.network_signal_weak
}
