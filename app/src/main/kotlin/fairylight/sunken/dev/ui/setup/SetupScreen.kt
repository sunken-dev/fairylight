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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import fairylight.sunken.dev.ui.common.BigButton
import fairylight.sunken.dev.ui.common.IconBadge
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
        LinearProgressIndicator(
            progress = { (step.ordinal + 1f) / SetupStep.entries.size },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clearAndSetSemantics {},
        )
        val ready = step == SetupStep.READY
        IconBadge(
            content.icon,
            container = if (ready) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
            content = if (ready) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
            size = 88.dp,
            modifier = Modifier.padding(top = 24.dp),
        )
        Text(
            stringResource(content.title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(content.text),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (step == SetupStep.VENDOR) VendorInstructions(vendor)
        if (step == SetupStep.PERMISSIONS && permissionsPermanentlyDenied) {
            Button(onClick = onOpenAppSettings, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.setup_open_app_settings))
            }
        } else {
            BigButton(stringResource(content.action), onPrimary)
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
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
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
