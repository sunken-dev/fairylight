package fairylight.sunken.dev.ui.guest

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.EventId
import fairylight.core.GuestAlertState
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.MeshNode
import fairylight.core.MessageId
import fairylight.core.WristNumber
import fairylight.sunken.dev.crypto.WristNumberSealer
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.guest.GuestCaller
import fairylight.sunken.dev.haptics.ReplyHaptics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
    zoneHint: () -> fairylight.core.ZoneId? = { null },
    /** Sends the call; shared with the lock-screen tile for the real mesh. */
    private val caller: GuestCaller = GuestCaller(node, tracker, { eventId.value }, zoneHint),
    /** Keeps a wrist number sent after calling for tonight's event, so later calls carry it; practice keeps nothing. */
    private val saveWristNumber: (suspend (EventId, String) -> Unit)? = null,
) : ViewModel(*closeables.toTypedArray()) {

    /** The call the wrist number was sent with; a later call (also one from the tile) asks again. */
    private val wristSentFor = MutableStateFlow(saved?.get<Long>(KEY_WRIST_SENT_FOR))

    val ui: StateFlow<GuestUi> =
        combine(tracker.state, wristSentFor, sealer, identity, caller.numberSentWith) { alert, sentFor, sealer, identity, sentAhead ->
            GuestUi(alert, sentFor.matches(alert) || (sentAhead != null && sentAhead == alert.alertId), sealer != null, identity)
        }.stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            GuestUi(tracker.state.value, wristSentFor.value.matches(tracker.state.value), sealer.value != null, identity.value),
        )

    init {
        viewModelScope.launch {
            var previous = tracker.state.value.phase
            tracker.state.collect { state ->
                if (state.phase != previous) {
                    when (state.phase) {
                        GuestPhase.RECEIVED -> haptics.received()
                        GuestPhase.COMING -> haptics.coming()
                        GuestPhase.RESOLVED -> haptics.resolved()
                        else -> Unit
                    }
                    previous = state.phase
                }
            }
        }
    }

    /** A new call is possible when nothing is open, someone is coming, or the wait is overdue. */
    fun onBulbTriggered() {
        if (!caller.canCall()) return
        setWristSent(false)
        viewModelScope.launch { caller.call() }
    }

    /** "I'm okay now": takes back the open call, so the team stops looking. */
    fun onImOkay() {
        val cancels = tracker.cancel()
        if (cancels.isEmpty()) return
        setWristSent(false)
        viewModelScope.launch { cancels.forEach { node.send(it, eventId = eventId.value) } }
    }

    /** The guest has read that the team resolved the alert. */
    fun onResolvedRead() {
        tracker.dismissResolved()
        setWristSent(false)
    }

    fun onWristNumberSubmitted(number: String) {
        val alertId = tracker.state.value.alertId ?: return
        val sealer = sealer.value ?: return
        val trimmed = identity.value.limit(number)
        if (trimmed.isEmpty()) return
        setWristSent(true)
        val event = eventId.value
        viewModelScope.launch {
            node.send(WristNumber(alertId, sealer.seal(alertId, trimmed)), eventId = event)
            // Only a number goes with later calls by itself (see GuestCaller), so only a number is kept.
            if (event != null && identity.value.allowsNumber) saveWristNumber?.invoke(event, trimmed)
        }
    }

    private fun setWristSent(value: Boolean) {
        val sentFor = if (value) tracker.state.value.alertId?.value else null
        wristSentFor.value = sentFor
        saved?.set(KEY_WRIST_SENT_FOR, sentFor)
    }

    private fun Long?.matches(alert: GuestAlertState): Boolean = this != null && alert.alertId?.value == this
    private companion object {
        const val KEY_WRIST_SENT_FOR = "wristSentFor"
    }
}
