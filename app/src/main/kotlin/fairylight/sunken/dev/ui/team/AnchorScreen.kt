package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import fairylight.sunken.dev.ui.codes.QrCodeImage
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
 * on only while charging (an anchor sits on power; on battery it would drain).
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
    val view = LocalView.current
    DisposableEffect(view, charging) {
        view.keepScreenOn = charging
        onDispose { view.keepScreenOn = false }
    }
    // Shown without a Scaffold: keeps clear of the status and navigation bars itself.
    CenteredColumn(Modifier.safeDrawingPadding()) {
        banner()
        Text(stringResource(R.string.anchor_title, zone), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.anchor_phones, phonesInRange), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (beaconCode != null) {
            // Always shown, so a team member can scan it and assign this anchor a zone.
            val description = stringResource(R.string.anchor_code)
            QrCodeImage(beaconCode, contentDescription = description, modifier = Modifier.size(200.dp))
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        Text(
            stringResource(if (charging) R.string.anchor_charging else R.string.anchor_plug_in),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        OutlinedButton(onClick = onStop, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(R.string.anchor_stop)) }
    }
}
