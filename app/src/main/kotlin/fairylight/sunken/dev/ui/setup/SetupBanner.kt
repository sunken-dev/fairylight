package fairylight.sunken.dev.ui.setup

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import fairylight.sunken.dev.R
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.ui.common.WarningBanner

/** Warning shown while anything the mesh needs is missing; "Fix" opens the setup guide. */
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
    WarningBanner(stringResource(text), actionLabel = stringResource(R.string.banner_fix), onAction = onFix)
}
