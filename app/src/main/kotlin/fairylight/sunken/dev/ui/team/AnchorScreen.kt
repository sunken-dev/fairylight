package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.isTraversalGroup
import fairylight.sunken.dev.ui.codes.QR_MIN_SIZE
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import fairylight.sunken.dev.ui.codes.QrCodeImage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.CenteredColumn

/**
 * The quiet screen of an anchor phone: its zone and how many phones it hears. The screen stays
 * on only while charging (an anchor sits on power; on battery it would drain). [onStop] leaves the event, so it is asked first.
 */
@Composable
fun AnchorScreen(
    zone: String,
    phonesInRange: Int,
    charging: Boolean,
    onStop: () -> Unit,
    beaconCode: String? = null,
    /** A warning above everything else, e.g. that Bluetooth is off and nothing is relayed. */
    banner: @Composable () -> Unit = {},
) {
    var confirmStop by rememberSaveable { mutableStateOf(false) }
    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text(stringResource(R.string.anchor_stop_title)) },
            text = { Text(stringResource(R.string.anchor_stop_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    onStop()
                }) { Text(stringResource(R.string.settings_leave_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        )
    }
    val view = LocalView.current
    DisposableEffect(view, charging) {
        view.keepScreenOn = charging
        onDispose { view.keepScreenOn = false }
    }
    val title = @Composable {
        Text(stringResource(R.string.anchor_title, zone), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.anchor_phones, phonesInRange), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
    val caption = @Composable { description: String ->
        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
    val power = @Composable {
        Text(
            stringResource(if (charging) R.string.anchor_charging else R.string.anchor_plug_in),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        OutlinedButton(onClick = { confirmStop = true }, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(R.string.anchor_stop)) }
    }
    // Shown without a Scaffold: keeps clear of the status and navigation bars itself.
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val room = maxHeight
        if (beaconCode != null && maxWidth > maxHeight) {
            // Held sideways: the whole code as large as the height allows, everything else beside it.
            // Only below its smallest readable size does the code's side scroll.
            val description = stringResource(R.string.anchor_code)
            val codeSize = minOf(room - 48.dp, maxWidth / 2).coerceAtLeast(QR_MIN_SIZE)
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.semantics { isTraversalGroup = true }.verticalScroll(rememberScrollState()).heightIn(min = room).padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                ) { QrCodeImage(beaconCode, contentDescription = description, modifier = Modifier.size(codeSize)) }
                CenteredColumn(Modifier.weight(1f).semantics { isTraversalGroup = true }) {
                    banner()
                    title()
                    caption(description)
                    power()
                }
            }
        } else {
            CenteredColumn {
                banner()
                title()
                if (beaconCode != null) {
                    // Always shown, so a team member can scan it and give this beacon another zone.
                    val description = stringResource(R.string.anchor_code)
                    QrCodeImage(beaconCode, contentDescription = description, modifier = Modifier.size(200.dp))
                    caption(description)
                }
                power()
            }
        }
    }
}
