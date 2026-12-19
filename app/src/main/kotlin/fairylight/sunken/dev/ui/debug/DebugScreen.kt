package fairylight.sunken.dev.ui.debug

import fairylight.sunken.dev.ui.common.screenTitle
import kotlinx.coroutines.launch
import fairylight.sunken.dev.ui.common.transparentBarColors
import androidx.compose.ui.graphics.Color
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fairylight.sunken.dev.BuildConfig
import fairylight.sunken.dev.R
import fairylight.core.aware.AwareStats
import fairylight.sunken.dev.service.TechLog
import fairylight.sunken.dev.setup.hasUwb
import fairylight.sunken.dev.setup.requiredPermissions
import fairylight.sunken.dev.wifi.hasWifiAware
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebugScreen(viewModel: DebugViewModel, techLog: TechLog, onBack: () -> Unit) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                colors = transparentBarColors(),
                modifier = Modifier.screenTitle(stringResource(R.string.debug_title)),
                title = { Text(stringResource(R.string.debug_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp)) {
            item { Section(stringResource(R.string.debug_radio)) }
            item {
                Line(
                    "running=${ui.radio.running} bluetooth=${ui.radio.bluetoothOn} advertise=${ui.radio.canAdvertise} " +
                        "secondSet=${ui.radio.secondAdvertisingSet} failures=${ui.transmitFailures}",
                )
            }
            item { WifiLine(ui.wifiState, ui.wifi) }
            item { Line("messages=${ui.storedMessages} digest=${"%08x".format(ui.digest)}") }
            item { Section(stringResource(R.string.debug_peers)) }
            if (ui.peers.isEmpty()) item { Line(stringResource(R.string.debug_no_peers)) }
            items(ui.peers, key = { it.peer.value }) { row -> PeerItem(row, onFollow = { viewModel.followWithMeter(row.peer) }) }
            ui.meterPeer?.let { peer ->
                item { Section(stringResource(R.string.debug_meter, "%08x".format(peer.value))) }
                item { MeterCard(trend = ui.trend, rssi = ui.peers.firstOrNull { it.peer == peer }?.rssi) }
            }
            item { Section(stringResource(R.string.debug_messages)) }
            items(ui.messages) { m -> Line("${m.type} · ${m.ageSeconds}s · from %08x · hops ${m.hops}".format(m.origin)) }
            item { Section(stringResource(R.string.debug_device)) }
            item { Line(deviceInfo(context)) }
            item {
                Button(onClick = { scope.launch { shareLog(context, techLog) } }, modifier = Modifier.padding(vertical = 16.dp)) {
                    Text(stringResource(R.string.debug_export))
                }
            }
        }
    }
}

@Composable
private fun Section(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** The Wi-Fi link in one line: the runner's state and the link's counters ([AwareStats]). */
@Composable
internal fun WifiLine(state: String, stats: AwareStats) {
    Line(
        "wifi: $state · neighbours ${stats.neighbours} · sent ${stats.framesSent} · failed ${stats.framesFailed} · " +
            "pulls failed ${stats.pullsFailed} · dropped ${stats.transfersDropped}",
    )
}

@Composable
private fun Line(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp))
}

internal fun deviceInfo(context: Context): String {
    val battery = context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    val permissions = requiredPermissions(Build.VERSION.SDK_INT, hasUwb(context.packageManager), hasWifiAware(context.packageManager)).joinToString { permission ->
        val granted = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        permission.removePrefix("android.permission.") + if (granted) "=yes" else "=no"
    }
    return "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · app ${BuildConfig.VERSION_NAME} · battery ${battery ?: "?"}% · $permissions"
}

private suspend fun shareLog(context: Context, techLog: TechLog) {
    val file = techLog.export(File(context.cacheDir, "logs")) ?: return
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.codes", file)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null))
}

@Suppress("unused")
private val keepManifestImport = Manifest.permission.BLUETOOTH

/** One phone in range: its id, signal and when it last synced; tapping follows it with the meter. */
@Composable
internal fun PeerItem(row: PeerRow, onFollow: () -> Unit) {
    val signal = row.rssi?.toString() ?: "?"
    ListItem(
        supportingContent = {
            Text(
                row.secondsSinceSync?.toInt()?.let { pluralStringResource(R.plurals.debug_peer_synced, it, signal, it) }
                    ?: stringResource(R.string.debug_peer_never_synced, signal),
            )
        },
        modifier = Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.debug_follow), onClick = onFollow),
    ) { Text(stringResource(R.string.debug_peer, "%08x".format(row.peer.value))) }
}
