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
import fairylight.sunken.dev.setup.shouldAskForUwb
import kotlinx.coroutines.launch

/**
 * Asks for UWB ranging once per install, when the event home first shows on a phone that has UWB
 * and lacks the permission. It counts as asked once the request is answered, so a request that
 * never reached the user is made again. A denial changes nothing else: finding falls back to the
 * compass.
 */
@SuppressLint("InlinedApi")
@Composable
fun AskForUwbOnce(checker: SetupChecker, settings: SettingsRepository) {
    val asked by settings.uwbPermissionAsked.collectAsStateWithLifecycle(initialValue = null)
    // Survives a rotation while the request is open, so it is not made twice.
    var requested by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        scope.launch { settings.setUwbPermissionAsked(true) }
    }
    LaunchedEffect(asked) {
        if (!requested && shouldAskForUwb(asked, checker.uwbPermissionMissing())) {
            requested = true
            launcher.launch(Manifest.permission.UWB_RANGING)
        }
    }
}
