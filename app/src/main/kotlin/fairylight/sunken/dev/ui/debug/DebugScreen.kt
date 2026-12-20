package fairylight.sunken.dev.ui.debug

import fairylight.sunken.dev.ui.common.screenTitle
import kotlinx.coroutines.launch
import fairylight.sunken.dev.ui.common.transparentBarColors
import androidx.compose.ui.graphics.Color
import android.Manifest
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fairylight.core.PeerId
import fairylight.sunken.dev.R
import fairylight.sunken.dev.service.Redaction
import fairylight.sunken.dev.service.TechLog
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebugScreen(viewModel: DebugViewModel, techLog: TechLog, onBack: () -> Unit) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val snackbars = remember { SnackbarHostState() }
    var sharing by remember { mutableStateOf(false) }
    val shareFailed = stringResource(R.string.debug_export_failed)
    val headings = ReportHeadings(
        topics = DebugTopic.entries.associateWith { stringResource(it.title) },
        peers = stringResource(R.string.debug_peers),
        noPeers = stringResource(R.string.debug_no_peers),
        messages = stringResource(R.string.debug_messages),
        noMessages = stringResource(R.string.debug_no_messages),
        log = stringResource(R.string.debug_tech_log),
    )
    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbars) },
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
        DebugContent(
            ui,
            onFollow = viewModel::followWithMeter,
            sharing = sharing,
            onShare = {
                sharing = true
                scope.launch {
                    val shared = shareReport(context, techLog, ui, headings)
                    sharing = false
                    if (!shared) snackbars.showSnackbar(shareFailed)
                }
            },
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
}

/**
 * The live tools (devices in range, the meter, the last messages) first, then this phone's technical
 * state; held sideways, the two side by side.
 */
@Composable
internal fun DebugContent(ui: DebugUi, onFollow: (PeerId) -> Unit, sharing: Boolean, onShare: () -> Unit, modifier: Modifier = Modifier) {
    // Nothing until the first read, so the parts do not jump down when the technical state arrives.
    if (ui.sections.isEmpty()) return
    val padding = PaddingValues(16.dp)
    BoxWithConstraints(modifier) {
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.weight(1f), contentPadding = padding) {
                    liveTools(ui, onFollow)
                    shareButton(sharing, onShare)
                }
                LazyColumn(Modifier.weight(1f), contentPadding = padding) { technicalState(ui) }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                liveTools(ui, onFollow)
                technicalState(ui)
                shareButton(sharing, onShare)
            }
        }
    }
}

private fun LazyListScope.liveTools(ui: DebugUi, onFollow: (PeerId) -> Unit) {
    item { Section(stringResource(R.string.debug_peers)) }
    if (ui.peers.isEmpty()) item { Line(stringResource(R.string.debug_no_peers)) }
    items(ui.peers, key = { it.peer.value }) { row -> PeerItem(row, onFollow = { onFollow(row.peer) }) }
    ui.meterPeer?.let { peer ->
        item { Section(stringResource(R.string.debug_meter, Redaction.shortId(peer.value))) }
        item { MeterCard(trend = ui.trend, rssi = ui.peers.firstOrNull { it.peer == peer }?.rssi) }
    }
    item {
        Block(stringResource(R.string.debug_messages), ui.messages.map(MessageRow::line).ifEmpty { listOf(stringResource(R.string.debug_no_messages)) })
    }
}

private fun LazyListScope.technicalState(ui: DebugUi) {
    items(ui.sections, key = { it.topic }) { section -> SectionBlock(section) }
}

private fun LazyListScope.shareButton(sharing: Boolean, onShare: () -> Unit) {
    item {
        Button(onClick = onShare, enabled = !sharing, modifier = Modifier.padding(vertical = 16.dp)) {
            Text(stringResource(R.string.debug_export))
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

/** One part of the phone's state: its heading and a line per value. */
@Composable
internal fun SectionBlock(section: DebugSection) {
    Block(stringResource(section.topic.title), section.lines.map(DebugLine::toString))
}

/** A heading and its lines, read by TalkBack as one item so that a part is one stop, not one per line. */
@Composable
private fun Block(heading: String, lines: List<String>) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Section(heading)
        lines.forEach { Line(it) }
    }
}

@Composable
private fun Line(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp))
}

/** Opens the share sheet with the report; false when the report could not be written. */
private suspend fun shareReport(context: Context, techLog: TechLog, ui: DebugUi, headings: ReportHeadings): Boolean {
    val file = techLog.export(File(context.cacheDir, "logs"), debugReport(ui, headings)) ?: return false
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.codes", file)
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null))
    return true
}

@Suppress("unused")
private val keepManifestImport = Manifest.permission.BLUETOOTH

/** One phone in range: its short id, signal and when it last synced; tapping follows it with the meter. */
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
    ) { Text(stringResource(R.string.debug_peer, Redaction.shortId(row.peer.value))) }
}
