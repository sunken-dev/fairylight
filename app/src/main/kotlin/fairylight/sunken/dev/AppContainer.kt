package fairylight.sunken.dev

import android.content.Context
import android.os.SystemClock
import androidx.datastore.preferences.preferencesDataStore
import fairylight.core.GuestAlertTracker
import fairylight.core.InMemoryAir
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.followNode
import fairylight.core.practice.PracticeSession
import fairylight.sunken.dev.settings.SettingsRepository
import fairylight.sunken.dev.setup.SetupChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.security.SecureRandom

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/** Process-wide objects, created once in [FairylightApp]. */
class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val clock = MonotonicClock { SystemClock.elapsedRealtime() }
    val random = SecureRandom()

    val settings = SettingsRepository(context.applicationContext.settingsDataStore)
    val setupChecker = SetupChecker(context.applicationContext)

    private val selfId = PeerId(random.nextInt())

    /** The real mesh node. Until Bluetooth arrives its radio has no peers. */
    val realNode = MeshNode(selfId, InMemoryAir().radioFor(selfId), MeshStore(clock), appScope, random)

    /** No event code yet, so replies cannot be verified and alerts stay "Sent". */
    val realTracker = GuestAlertTracker(clock, verifier = null).also { appScope.followNode(it, realNode) }

    /** A fresh simulated world; the caller closes it. */
    fun newPracticeSession(): PracticeSession = PracticeSession(appScope, clock)
}
