package fairylight.sunken.dev.ui.team

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.codes.QR_MIN_SIZE
import fairylight.sunken.dev.ui.codes.QrCodeImage
import fairylight.sunken.dev.ui.common.CenteredColumn
import fairylight.sunken.dev.ui.organizer.KeepScreenBright
import fairylight.sunken.dev.ui.scan.refusalText

/** What can be done on the page that makes this phone a beacon. */
data class BecomeBeaconActions(
    val scanned: (String) -> Unit = {},
    val pickZone: (Int) -> Unit = {},
    val confirmZone: () -> Unit = {},
    val showCode: () -> Unit = {},
)

/** A phone without an event becomes a beacon by a code from the team, or by showing its own code to a team phone; [banner] says when it cannot hear that phone. */
@Composable
fun BecomeBeaconScreen(ui: BecomeBeaconUi, actions: BecomeBeaconActions, onBack: () -> Unit, banner: @Composable () -> Unit = {}) {
    BackHandler(enabled = ui !is BecomeBeaconUi.Scan, onBack = onBack)
    val problem = ui.problem?.let { stringResource(problemText(it)) }
    BeaconPage(stringResource(R.string.settings_become_beacon), onBack) { padding ->
        when (ui) {
            is BecomeBeaconUi.Scan -> ScanWithHint(problem ?: stringResource(R.string.become_scan_hint), actions.scanned, onBack, padding) {
                OutlinedButton(onClick = actions.showCode, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(stringResource(R.string.become_show_code))
                }
            }
            is BecomeBeaconUi.PickZone -> PickZone(
                title = stringResource(R.string.anchor_pick_zone),
                explanation = stringResource(R.string.anchor_explain),
                zones = ui.zones,
                selected = ui.zone,
                onSelect = actions.pickZone,
                padding = padding,
            ) {
                if (problem != null) Problem(problem)
                Button(enabled = ui.zone != null, onClick = actions.confirmZone, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.become_confirm)) }
            }
            is BecomeBeaconUi.ShowCode -> {
                KeepScreenBright()
                Column(Modifier.padding(padding)) {
                    banner()
                    CodeBesideText(ui.code, stringResource(R.string.become_code_label), Modifier.weight(1f)) {
                        if (problem != null) Problem(problem)
                        Text(stringResource(R.string.become_code_hint), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun Problem(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

/** A code as large as the screen allows, with [text] below it, or beside it when held sideways. */
@Composable
internal fun CodeBesideText(code: String, description: String, modifier: Modifier = Modifier, text: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val room = maxHeight
        if (maxWidth > maxHeight) {
            val size = minOf(room - 32.dp, maxWidth / 2).coerceAtLeast(QR_MIN_SIZE)
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.verticalScroll(rememberScrollState()).heightIn(min = room).padding(16.dp), verticalArrangement = Arrangement.Center) {
                    QrCodeImage(code, contentDescription = description, modifier = Modifier.size(size))
                }
                CenteredColumn(Modifier.weight(1f), content = text)
            }
        } else {
            CenteredColumn {
                QrCodeImage(code, contentDescription = description, modifier = Modifier.size(minOf(this@BoxWithConstraints.maxWidth - 48.dp, 360.dp)))
                text()
            }
        }
    }
}

@StringRes
private fun problemText(problem: BeaconProblem): Int = when (problem) {
    BeaconProblem.GuestCode -> R.string.become_guest_code
    BeaconProblem.OtherBeacon -> R.string.become_other_beacon
    is BeaconProblem.Refused -> refusalText(problem.reason)
}
