package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.core.ZoneId
import fairylight.core.event.BeaconCode
import fairylight.core.event.EventInfo
import fairylight.core.team.NetworkDevice
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.AppTopBar
import fairylight.sunken.dev.ui.guest.GuestStatusCard
import fairylight.sunken.dev.ui.guest.StatusTone
import fairylight.sunken.dev.ui.scan.CameraPermissionGate
import fairylight.sunken.dev.ui.scan.QrCamera

/**
 * Team only: scan the permanent code on a beacon, pick its zone, assign. The code holds just
 * the beacon's id; the assignment itself is a team message only team phones can send.
 */
@Composable
fun AssignBeaconScreen(
    event: EventInfo,
    devices: List<NetworkDevice>,
    onAssign: (beaconId: Long, zone: ZoneId) -> Unit,
    onBack: () -> Unit,
    /** For tests and devices without camera: start with a code already read. */
    scanned: Long? = null,
) {
    var beacon by rememberSaveable { mutableStateOf(scanned) }
    var notABeacon by rememberSaveable { mutableStateOf(false) }
    var zone by rememberSaveable { mutableStateOf<Int?>(null) }
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AppTopBar(
                title = stringResource(R.string.beacon_assign_title),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back)) }
                },
            )
        },
    ) { padding ->
        val id = beacon
        if (id == null) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                Text(
                    stringResource(if (notABeacon) R.string.beacon_not_a_beacon else R.string.beacon_scan_hint),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
                CameraPermissionGate(Modifier.weight(1f).fillMaxWidth(), onBack = onBack) {
                    QrCamera(
                        onCode = { text ->
                            val read = BeaconCode.decode(text)
                            if (read != null) beacon = read else notABeacon = true
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        } else {
            val known = devices.firstOrNull { it.member == id }
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                GuestStatusCard(
                    if (known != null) {
                        stringResource(R.string.beacon_known, label(event, known))
                    } else {
                        stringResource(R.string.beacon_unknown)
                    },
                    StatusTone.INFO,
                )
                Text(stringResource(R.string.beacon_pick_zone), style = MaterialTheme.typography.titleMedium)
                ZonePicker(event.zones, zone, onSelect = { zone = it })
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Button(
                        enabled = zone != null,
                        onClick = { zone?.let { onAssign(id, ZoneId(it)) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.beacon_assign)) }
                }
                OutlinedButton(
                    onClick = {
                        beacon = null
                        notABeacon = false
                        zone = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.beacon_scan_again)) }
            }
        }
    }
}
