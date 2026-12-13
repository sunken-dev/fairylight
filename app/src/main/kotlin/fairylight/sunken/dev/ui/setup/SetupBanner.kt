package fairylight.sunken.dev.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.setup.SetupStep

/** Red warning shown while anything the mesh needs is missing; "Fix" opens the setup guide. */
@Composable
fun SetupBanner(step: SetupStep, onFix: () -> Unit) {
    val text = when (step) {
        SetupStep.READY -> return
        SetupStep.PERMISSIONS -> R.string.banner_permissions
        SetupStep.LOCATION -> R.string.banner_location
        SetupStep.BLUETOOTH -> R.string.banner_bluetooth
        SetupStep.BATTERY -> R.string.banner_battery
        SetupStep.VENDOR -> R.string.banner_vendor
    }
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.errorContainer, contentColor = colors.onErrorContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) {
                Icon(Icons.Filled.Warning, contentDescription = null)
                Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
            }
            Button(
                onClick = onFix,
                colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
                modifier = Modifier.align(Alignment.End),
            ) { Text(stringResource(R.string.banner_fix)) }
        }
    }
}
