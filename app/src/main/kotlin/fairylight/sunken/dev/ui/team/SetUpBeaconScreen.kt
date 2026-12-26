package fairylight.sunken.dev.ui.team

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.AppTopBar
import fairylight.sunken.dev.ui.common.CenteredColumn
import fairylight.sunken.dev.ui.organizer.BlockScreenshots
import fairylight.sunken.dev.ui.organizer.KeepScreenBright
import fairylight.sunken.dev.ui.scan.CameraPermissionGate
import fairylight.sunken.dev.ui.scan.QrCamera

/** What can be done on the page that sets up a beacon. */
data class SetUpBeaconActions(
    val pickZone: (Int) -> Unit = {},
    val showCode: () -> Unit = {},
    val scan: () -> Unit = {},
    val scanned: (String) -> Unit = {},
)

/**
 * A team phone sets up a beacon: first its zone, then either a code for a phone that becomes the
 * beacon, or the scan of the code on a beacon, which then gets its zone by radio.
 */
@Composable
fun SetUpBeaconScreen(ui: SetUpBeaconUi, actions: SetUpBeaconActions, onBack: () -> Unit) {
    BackHandler(enabled = ui.step != SetUpBeaconStep.PickZone, onBack = onBack)
    BeaconPage(stringResource(R.string.beacon_setup_title), onBack) { padding ->
        when (val step = ui.step) {
            SetUpBeaconStep.PickZone -> PickZone(
                title = stringResource(R.string.beacon_pick_zone),
                explanation = null,
                zones = ui.event.zones,
                selected = ui.zone,
                onSelect = actions.pickZone,
                padding = padding,
            ) {
                Button(enabled = ui.zone != null, onClick = actions.showCode, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.beacon_show_code)) }
                OutlinedButton(enabled = ui.zone != null, onClick = actions.scan, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.beacon_scan_code)) }
            }
            is SetUpBeaconStep.ShowCode -> {
                BlockScreenshots()
                KeepScreenBright()
                CodeBesideText(step.code, stringResource(R.string.beacon_code_label), Modifier.padding(padding)) {
                    Text(stringResource(R.string.beacon_code_hint), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                }
            }
            is SetUpBeaconStep.Scan -> ScanWithHint(
                hint = stringResource(if (step.wrongCode) R.string.beacon_not_a_beacon else R.string.beacon_scan_hint),
                onCode = actions.scanned,
                onBack = onBack,
                padding = padding,
            )
            is SetUpBeaconStep.Waiting -> CenteredColumn(Modifier.padding(padding)) {
                CircularProgressIndicator()
                Text(
                    stringResource(R.string.beacon_waiting_title, ui.event.zones.getOrNull(ui.zone ?: -1).orEmpty()),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    },
                )
                Text(stringResource(R.string.beacon_waiting_text), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
internal fun BeaconPage(title: String, onBack: () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AppTopBar(
                title = title,
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back)) }
                },
            )
        },
        content = content,
    )
}

/** The event's zones to choose from, with [buttons] always in reach below them. */
@Composable
internal fun PickZone(
    title: String,
    explanation: String?,
    zones: List<String>,
    selected: Int?,
    onSelect: (Int) -> Unit,
    padding: PaddingValues,
    buttons: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(padding)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            if (explanation != null) Text(explanation, style = MaterialTheme.typography.bodyLarge)
            ZonePicker(zones, selected, onSelect)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = buttons)
    }
}

/** The camera with a [hint], which also says what was wrong with the last code, and a [button]: above and below it, or beside it when held sideways. */
@Composable
internal fun ScanWithHint(hint: String, onCode: (String) -> Unit, onBack: () -> Unit, padding: PaddingValues, button: @Composable () -> Unit = {}) {
    // Moves with the layout when the phone is turned, so the camera is not started again.
    val camera = remember {
        movableContentOf { modifier: Modifier, code: (String) -> Unit, back: () -> Unit ->
            // Keeps its place while the camera is not allowed yet, so the button does not move.
            Box(modifier) {
                CameraPermissionGate(Modifier.fillMaxSize(), onBack = back) {
                    QrCamera(onCode = code, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
                    ScanHint(hint)
                    button()
                }
                camera(Modifier.weight(1f).fillMaxHeight(), onCode, onBack)
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                ScanHint(hint, minLines = 2)
                camera(Modifier.weight(1f).fillMaxWidth(), onCode, onBack)
                button()
            }
        }
    }
}

@Composable
private fun ScanHint(hint: String, minLines: Int = 1) {
    Text(
        hint,
        style = MaterialTheme.typography.titleMedium,
        minLines = minLines,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
    )
}
