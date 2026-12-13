package fairylight.sunken.dev.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.setup.VendorFamily

/** One setup step: a title, one sentence and one main button (plan: setup guide). */
@Composable
fun SetupStepContent(
    step: SetupStep,
    permissionsPermanentlyDenied: Boolean,
    vendor: VendorFamily,
    onPrimary: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = stepContent(step, permissionsPermanentlyDenied)
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            content.icon,
            contentDescription = null,
            tint = if (step == SetupStep.READY) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(
            stringResource(content.title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(content.text), style = MaterialTheme.typography.bodyLarge)
        if (step == SetupStep.VENDOR) VendorInstructions(vendor)
        if (step == SetupStep.PERMISSIONS && permissionsPermanentlyDenied) {
            Button(onClick = onOpenAppSettings, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.setup_open_app_settings))
            }
        } else {
            Button(onClick = onPrimary, modifier = Modifier.fillMaxWidth()) { Text(stringResource(content.action)) }
        }
        if (step == SetupStep.VENDOR) {
            OutlinedButton(onClick = onOpenAppSettings, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.setup_open_app_settings))
            }
            TextButton(onClick = onOpenHelp) { Text(stringResource(R.string.setup_vendor_help)) }
        }
    }
}

@Composable
private fun VendorInstructions(vendor: VendorFamily) {
    val path = when (vendor) {
        VendorFamily.SAMSUNG -> R.string.vendor_samsung
        VendorFamily.XIAOMI -> R.string.vendor_xiaomi
        VendorFamily.HUAWEI -> R.string.vendor_huawei
        VendorFamily.OPPO -> R.string.vendor_oppo
        VendorFamily.VIVO -> R.string.vendor_vivo
        VendorFamily.OTHER -> R.string.vendor_other
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Text(stringResource(path), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(16.dp))
    }
}

private class StepContent(val icon: ImageVector, val title: Int, val text: Int, val action: Int)

private fun stepContent(step: SetupStep, permanentlyDenied: Boolean): StepContent = when (step) {
    SetupStep.PERMISSIONS -> StepContent(
        Icons.Filled.Lock,
        R.string.setup_permissions_title,
        if (permanentlyDenied) R.string.setup_permissions_denied else R.string.setup_permissions_text,
        R.string.setup_permissions_action,
    )
    SetupStep.LOCATION -> StepContent(Icons.Filled.LocationOn, R.string.setup_location_title, R.string.setup_location_text, R.string.setup_location_action)
    SetupStep.BLUETOOTH -> StepContent(Icons.Filled.Share, R.string.setup_bluetooth_title, R.string.setup_bluetooth_text, R.string.setup_bluetooth_action)
    SetupStep.BATTERY -> StepContent(Icons.Filled.Build, R.string.setup_battery_title, R.string.setup_battery_text, R.string.setup_battery_action)
    SetupStep.VENDOR -> StepContent(Icons.Filled.Settings, R.string.setup_vendor_title, R.string.setup_vendor_text, R.string.setup_vendor_action)
    SetupStep.READY -> StepContent(Icons.Filled.CheckCircle, R.string.setup_ready_title, R.string.setup_ready_text, R.string.setup_ready_action)
}
