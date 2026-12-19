package fairylight.sunken.dev.ui.setup

import android.Manifest
import android.annotation.SuppressLint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fairylight.sunken.dev.settings.SettingsRepository
import fairylight.sunken.dev.setup.SetupChecker
import fairylight.sunken.dev.setup.shouldAskForUwb

/**
 * Asks for UWB ranging once per install, when the event home first shows on a phone that has UWB
 * and lacks the permission. A denial changes nothing else: finding falls back to the compass.
 */
@SuppressLint("InlinedApi")
@Composable
fun AskForUwbOnce(checker: SetupChecker, settings: SettingsRepository) {
    val asked by settings.uwbPermissionAsked.collectAsStateWithLifecycle(initialValue = null)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(asked) {
        if (shouldAskForUwb(asked, checker.uwbPermissionMissing())) {
            settings.setUwbPermissionAsked(true)
            launcher.launch(Manifest.permission.UWB_RANGING)
        }
    }
}
