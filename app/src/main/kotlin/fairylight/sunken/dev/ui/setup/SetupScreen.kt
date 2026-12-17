package fairylight.sunken.dev.ui.setup

import fairylight.sunken.dev.ui.common.StickyBar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextAlign
import fairylight.sunken.dev.ui.common.BigButton
import fairylight.sunken.dev.ui.common.AppTopBar
import fairylight.sunken.dev.ui.common.CenteredColumn
import androidx.compose.material3.Scaffold
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.navigationBarsPadding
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
    /** Opened on top of another screen (Settings, a warning's Fix): a back arrow leads there. */
    onBack: (() -> Unit)? = null,
) {
    val content = stepContent(step, permissionsPermanentlyDenied)
    val stepNumber = step.ordinal + 1
    val steps = SetupStep.entries.size
    // Same frame as the other screens: title bar with the progress right under it, the step in
    // the middle, and its buttons at the bottom.
    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        topBar = {
            Column {
                AppTopBar(
                    title = stringResource(R.string.settings_setup),
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back)) }
                        }
                    },
                )
                Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(progress = { stepNumber.toFloat() / steps }, modifier = Modifier.fillMaxWidth().clearAndSetSemantics {})
                    Text(
                        stringResource(R.string.setup_step_of, stepNumber, steps),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        bottomBar = {
            StickyBar {
                if (step == SetupStep.PERMISSIONS && permissionsPermanentlyDenied) {
                    BigButton(stringResource(R.string.setup_open_app_settings), onOpenAppSettings)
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
        },
    ) { padding ->
        // Centred both ways; scrolls when the text does not fit (long texts, large fonts).
        CenteredColumn(Modifier.padding(padding), spacing = 16.dp) {
            IconBadge(
                content.icon,
                container = MaterialTheme.colorScheme.primaryContainer,
                content = MaterialTheme.colorScheme.primary,
                size = 72.dp,
            )
            Text(
                stringResource(content.title),
                style = MaterialTheme.typography.titleLarge,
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

@Composable
private fun stepContent(step: SetupStep, permanentlyDenied: Boolean): StepContent = when (step) {
    SetupStep.PERMISSIONS -> StepContent(
        Icons.Filled.Lock,
        R.string.setup_permissions_title,
        if (permanentlyDenied) R.string.setup_permissions_denied else R.string.setup_permissions_text,
        R.string.setup_permissions_action,
    )
    SetupStep.LOCATION -> StepContent(Icons.Filled.LocationOn, R.string.setup_location_title, R.string.setup_location_text, R.string.setup_location_action)
    SetupStep.BLUETOOTH -> StepContent(ImageVector.vectorResource(R.drawable.ic_bluetooth), R.string.setup_bluetooth_title, R.string.setup_bluetooth_text, R.string.setup_bluetooth_action)
    SetupStep.BATTERY -> StepContent(ImageVector.vectorResource(R.drawable.ic_battery), R.string.setup_battery_title, R.string.setup_battery_text, R.string.setup_battery_action)
    SetupStep.VENDOR -> StepContent(Icons.Filled.Settings, R.string.setup_vendor_title, R.string.setup_vendor_text, R.string.setup_vendor_action)
    SetupStep.READY -> StepContent(Icons.Filled.CheckCircle, R.string.setup_ready_title, R.string.setup_ready_text, R.string.setup_ready_action)
}
