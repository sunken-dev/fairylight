package fairylight.sunken.dev

import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import fairylight.sunken.dev.service.HeartbeatGap
import fairylight.sunken.dev.service.MeshService
import fairylight.sunken.dev.setup.requiredPermissions
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        val container = (application as FairylightApp).container
        val granted = requiredPermissions(Build.VERSION.SDK_INT).all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
        lifecycleScope.launch {
            val now = System.currentTimeMillis()
            val prefs = container.settings.service.first()
            if (HeartbeatGap.detected(prefs.lastHeartbeatWall, prefs.lastHeartbeatBoot, now, MeshService.bootCount(this@MainActivity), prefs.serviceExpected)) {
                container.techLog.log("service", "heartbeat gap detected")
                container.settings.setVendorStepConfirmed(false)
            }
            container.settings.markUsed(now)
            if (granted) MeshService.start(this@MainActivity)
        }
    }

    private var start by mutableStateOf<Route?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { start == null }
        val container = (application as FairylightApp).container
        val settings = container.settings
        lifecycleScope.launch {
            start = if (settings.setupDone.first()) Route.GuestHome else Route.Welcome
        }
        setContent {
            FairylightTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    start?.let { FairylightNavHost(it, container) }
                }
            }
        }
    }
}
