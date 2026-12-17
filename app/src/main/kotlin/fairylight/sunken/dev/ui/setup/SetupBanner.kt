package fairylight.sunken.dev.ui.setup

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import fairylight.sunken.dev.R
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.ui.common.WarningBanner

/** Warning shown while anything the mesh needs is missing; "Fix" opens the setup guide. */
@Composable
fun SetupBanner(step: SetupStep, onFix: () -> Unit, readByRegion: Boolean = false, inLiveArea: Boolean = false) {
    val text = setupBannerText(step) ?: return
    WarningBanner(stringResource(text), actionLabel = stringResource(R.string.banner_fix), onAction = onFix, readByRegion = readByRegion, inLiveArea = inLiveArea)
}

/** The text of the [SetupBanner] for [step]; null when nothing is missing. */
fun setupBannerText(step: SetupStep): Int? = when (step) {
    SetupStep.READY -> null
    SetupStep.PERMISSIONS -> R.string.banner_permissions
    SetupStep.LOCATION -> R.string.banner_location
    SetupStep.BLUETOOTH -> R.string.banner_bluetooth
    SetupStep.BATTERY -> R.string.banner_battery
    SetupStep.VENDOR -> R.string.banner_vendor
}
