package fairylight.sunken.dev.ui.setup

import android.Manifest
import android.annotation.SuppressLint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fairylight.sunken.dev.settings.SettingsRepository
import fairylight.sunken.dev.setup.SetupChecker
import fairylight.sunken.dev.setup.optionalRadioPermissionsToAsk
import kotlinx.coroutines.launch

/**
 * Asks for the optional radio permissions (UWB ranging, nearby Wi-Fi devices) once per install,
 * in one request, when the event home first shows on a phone that can use them and lacks them.
 * Each counts as asked once the request is answered, so a request that never reached the user is
 * made again. A denial changes nothing else: finding falls back to the compass and the mesh to
 * Bluetooth alone.
 */
@SuppressLint("InlinedApi")
@Composable
fun AskForOptionalRadiosOnce(checker: SetupChecker, settings: SettingsRepository) {
    val uwbAsked by settings.uwbPermissionAsked.collectAsStateWithLifecycle(initialValue = null)
    val wifiAsked by settings.wifiPermissionAsked.collectAsStateWithLifecycle(initialValue = null)
    // Survives a rotation while the request is open, so it is not made twice.
    var requested by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        scope.launch {
            if (Manifest.permission.UWB_RANGING in answers) settings.setUwbPermissionAsked(true)
            if (Manifest.permission.NEARBY_WIFI_DEVICES in answers) settings.setWifiPermissionAsked(true)
        }
    }
    LaunchedEffect(uwbAsked, wifiAsked) {
        val toAsk = optionalRadioPermissionsToAsk(uwbAsked, checker.uwbPermissionMissing(), wifiAsked, checker.wifiPermissionMissing())
        if (!requested && toAsk.isNotEmpty()) {
            requested = true
            launcher.launch(toAsk.toTypedArray())
        }
    }
}
