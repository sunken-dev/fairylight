package fairylight.sunken.dev

import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import fairylight.sunken.dev.incoming.SharedCode
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import fairylight.sunken.dev.service.HeartbeatGap
import fairylight.sunken.dev.service.MeshService
import fairylight.sunken.dev.setup.meshPermissions
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import fairylight.sunken.dev.ui.theme.enableDarkEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import fairylight.sunken.dev.nav.FairylightNavHost
import fairylight.sunken.dev.nav.Route
import fairylight.sunken.dev.ui.theme.FairylightTheme
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import fairylight.sunken.dev.event.event
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private fun startMeshWithEvents(container: AppContainer) {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                followAppInFront(
                    container,
                    boot = MeshService.bootCount(this@MainActivity),
                    permissionsGranted = {
                        meshPermissions(Build.VERSION.SDK_INT)
                            .all { ContextCompat.checkSelfPermission(this@MainActivity, it) == PackageManager.PERMISSION_GRANTED }
                    },
                    startMesh = { MeshService.start(this@MainActivity) },
                )
            }
        }
    }

    private var start by mutableStateOf<Route?>(null)
    private var incoming by mutableStateOf<String?>(null)

    /** The screen a tapped notification asked for, with a counter so the same target twice is two requests. */
    private var opening by mutableStateOf<OpenRequest?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
    }

    /** A code shared to Fairylight or a link opened with it is joined like a camera scan. */
    private fun receive(intent: Intent) {
        OpenTarget.from(intent)?.let { target ->
            opening = OpenRequest(target, (opening?.sequence ?: 0) + 1)
            return
        }
        if (!SharedCode.isIncoming(intent)) return
        lifecycleScope.launch {
            val code = SharedCode.read(this@MainActivity, intent)
            if (code != null) {
                incoming = code
            } else {
                Toast.makeText(this@MainActivity, R.string.share_no_code, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableDarkEdgeToEdge()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { start == null }
        val container = (application as FairylightApp).container
        val settings = container.settings
        // The splash stays until the stored event is read, so the first screen already shows it.
        lifecycleScope.launch {
            val setupDone = settings.setupDone.first()
            container.awaitReady()
            start = if (setupDone) Route.GuestHome else Route.Welcome
        }
        if (savedInstanceState == null) receive(intent)
        startMeshWithEvents(container)
        setContent {
            FairylightTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    start?.let { FairylightNavHost(it, container, incoming = incoming, onIncomingHandled = { incoming = null }, opening = opening) }
                }
            }
        }
    }
}

/**
 * Each time the app comes to the front, until it leaves it: notes a heartbeat gap (the phone
 * maker's battery step shows again), undoes "Switch off until the event ends", and only then
 * starts the mesh with [startMesh], while this phone belongs to an event (also one joined while
 * the app is open) and [permissionsGranted]. The order matters: the service reads the switch-off
 * when it starts.
 */
internal suspend fun followAppInFront(container: AppContainer, boot: Int, permissionsGranted: () -> Boolean, startMesh: () -> Unit) {
    val prefs = container.settings.service.first()
    if (HeartbeatGap.detected(prefs.lastHeartbeatWall, prefs.lastHeartbeatBoot, container.wallClock(), boot, prefs.serviceExpected)) {
        container.techLog.log("service", "heartbeat gap detected")
        container.settings.setVendorStepConfirmed(false)
    }
    container.settings.clearSwitchOff()
    container.events.mode.map { it.event != null }.distinctUntilChanged().collect { joined ->
        if (joined && permissionsGranted()) startMesh()
    }
}
