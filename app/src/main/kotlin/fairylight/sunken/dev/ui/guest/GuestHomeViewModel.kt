package fairylight.sunken.dev.ui.guest

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.CancelProof
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.GuestAlertState
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.MeshNode
import fairylight.core.MessageId
import fairylight.core.WristNumber
import fairylight.sunken.dev.crypto.WristNumberSealer
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.haptics.ReplyHaptics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.random.asKotlinRandom

/** [canAddWristNumber] is false without tonight's code: there is no team key to seal the number for. */
data class GuestUi(
    val alert: GuestAlertState,
    val wristNumberSent: Boolean,
    val canAddWristNumber: Boolean,
    val identity: GuestIdentity = GuestIdentity.WRIST_NUMBER,
)

/**
 * The guest's alert screen. The open alert itself is kept by AppContainer; [saved] only keeps
 * whether the wrist number was sent (practice passes null and keeps nothing).
 */
class GuestHomeViewModel(
    private val node: MeshNode,
    private val tracker: GuestAlertTracker,
    private val sealer: StateFlow<WristNumberSealer?>,
    private val eventId: StateFlow<EventId?>,
    private val saved: SavedStateHandle?,
    private val haptics: ReplyHaptics,
    /** Whether tonight's event asks for a wrist number or a name. */
    private val identity: StateFlow<GuestIdentity> = MutableStateFlow(GuestIdentity.WRIST_NUMBER),
    closeables: List<AutoCloseable> = emptyList(),
    /** Zone of the strongest anchor heard, added to the alert when known. */
    private val zoneHint: () -> fairylight.core.ZoneId? = { null },
) : ViewModel(*closeables.toTypedArray()) {

    /** True from the moment a call is triggered until the tracker knows about it. */
    private var sending = false

    private val wristSent = MutableStateFlow(saved?.get<Boolean>(KEY_WRIST_SENT) ?: false)

    val ui: StateFlow<GuestUi> =
        combine(tracker.state, wristSent, sealer, identity) { alert, sent, sealer, identity -> GuestUi(alert, sent, sealer != null, identity) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, GuestUi(tracker.state.value, wristSent.value, sealer.value != null, identity.value))

    init {
        viewModelScope.launch {
            var previous = tracker.state.value.phase
            tracker.state.collect { state ->
                if (state.phase != previous) {
                    when (state.phase) {
                        GuestPhase.RECEIVED -> haptics.received()
                        GuestPhase.COMING -> haptics.coming()
                        else -> Unit
                    }
                    previous = state.phase
                }
            }
        }
    }

    /** A new call is possible when nothing is open, someone is coming, or the wait is overdue. */
    fun onBulbTriggered() {
        val state = tracker.state.value
        val waiting = state.phase == GuestPhase.SENT || state.phase == GuestPhase.RECEIVED
        if (sending || (waiting && !state.showFallback)) return
        sending = true
        setWristSent(false)
        viewModelScope.launch {
            try {
                val secret = CancelProof.newSecret(secureRandom)
                tracker.onSent(node.send(GuestAlert(zone = zoneHint()), eventId = eventId.value, id = CancelProof.alertIdFor(secret)), secret)
            } finally {
                sending = false
            }
        }
    }

    /** "I'm okay now": takes back the open call, so the team stops looking. */
    fun onImOkay() {
        val cancels = tracker.cancel()
        if (cancels.isEmpty()) return
        setWristSent(false)
        viewModelScope.launch { cancels.forEach { node.send(it, eventId = eventId.value) } }
    }

    fun onWristNumberSubmitted(number: String) {
        val alertId = tracker.state.value.alertId ?: return
        val sealer = sealer.value ?: return
        val trimmed = identity.value.limit(number)
        if (trimmed.isEmpty()) return
        setWristSent(true)
        viewModelScope.launch { node.send(WristNumber(alertId, sealer.seal(alertId, trimmed)), eventId = eventId.value) }
    }

    private fun setWristSent(value: Boolean) {
        wristSent.value = value
        saved?.set(KEY_WRIST_SENT, value)
    }

    private companion object {
        const val KEY_WRIST_SENT = "wristSent"

        /** The cancel secret must not be guessable. */
        val secureRandom = java.security.SecureRandom().asKotlinRandom()
    }
}
