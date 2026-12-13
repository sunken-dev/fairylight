package fairylight.sunken.dev

import android.content.Context
import android.os.SystemClock
import com.google.crypto.tink.Aead
import androidx.datastore.preferences.preferencesDataStore
import fairylight.core.EventId
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.InMemoryAir
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.followNode
import fairylight.core.ReplyVerifier
import fairylight.core.practice.PracticeSession
import fairylight.sunken.dev.crypto.HpkeWristSealer
import fairylight.sunken.dev.crypto.TinkReplyVerifier
import fairylight.sunken.dev.crypto.WristNumberSealer
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.EventRepository
import fairylight.sunken.dev.event.EventStore
import fairylight.sunken.dev.event.event
import fairylight.sunken.dev.settings.SettingsRepository
import fairylight.sunken.dev.setup.SetupChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.security.SecureRandom

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/** Process-wide objects, created once in [FairylightApp]. */
class AppContainer(context: Context, storageAead: Aead?) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val clock = MonotonicClock { SystemClock.elapsedRealtime() }
    val random = SecureRandom()

    val settings = SettingsRepository(context.applicationContext.settingsDataStore)
    val setupChecker = SetupChecker(context.applicationContext)

    private val selfId = PeerId(random.nextInt())

    /** The real mesh node. Until Bluetooth arrives its radio has no peers. */
    val realNode = MeshNode(selfId, InMemoryAir().radioFor(selfId), MeshStore(clock), appScope, random)

    /** Without an event code replies cannot be verified and alerts stay "Sent". */
    val realTracker = GuestAlertTracker(clock, verifier = null).also { appScope.followNode(it, realNode) }

    val events = EventRepository(
        EventStore(storageAead?.let { File(context.filesDir, "event.bin") }, storageAead),
        System::currentTimeMillis,
    )

    val currentEventId: StateFlow<EventId?> =
        events.mode.map { it.event?.eventId }.stateIn(appScope, SharingStarted.Eagerly, events.mode.value.event?.eventId)

    val wristSealer: StateFlow<WristNumberSealer?> =
        events.mode.map(::sealerFor).stateIn(appScope, SharingStarted.Eagerly, sealerFor(events.mode.value))

    init {
        appScope.launch { events.mode.collect { realTracker.useVerifier(verifierFor(it)) } }
    }

    /** Wipes tonight's data once the event has expired; an open alert delays it by at most a day. */
    fun wipeIfExpired(): Boolean {
        val phase = realTracker.state.value.phase
        return events.wipeIfExpired(somethingOpen = phase == GuestPhase.SENT || phase == GuestPhase.RECEIVED)
    }

    /** A fresh simulated world; the caller closes it. */
    fun newPracticeSession(): PracticeSession = PracticeSession(appScope, clock)
}

private fun verifierFor(mode: EventMode): ReplyVerifier? = when (mode) {
    EventMode.None -> null
    is EventMode.Guest -> TinkReplyVerifier(mode.entrance)
    is EventMode.Team -> TinkReplyVerifier(mode.entrance)
}

private fun sealerFor(mode: EventMode): WristNumberSealer? = when (mode) {
    EventMode.None -> null
    is EventMode.Guest -> HpkeWristSealer(mode.entrance)
    is EventMode.Team -> HpkeWristSealer(mode.entrance)
}
