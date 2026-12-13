package fairylight.sunken.dev.ui.guest

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.GuestAlert
import fairylight.core.GuestAlertState
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.MeshNode
import fairylight.core.MessageId
import fairylight.core.WristNumber
import fairylight.sunken.dev.haptics.ReplyHaptics
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class GuestUi(val alert: GuestAlertState, val wristNumberSent: Boolean)

class GuestHomeViewModel(
    private val node: MeshNode,
    private val tracker: GuestAlertTracker,
    private val sealer: WristNumberSealer,
    private val saved: SavedStateHandle,
    private val haptics: ReplyHaptics,
) : ViewModel() {

    val ui: StateFlow<GuestUi> =
        combine(tracker.state, saved.getStateFlow(KEY_WRIST_SENT, false), ::GuestUi)
            .stateIn(viewModelScope, SharingStarted.Eagerly, GuestUi(tracker.state.value, saved[KEY_WRIST_SENT] ?: false))

    init {
        restoreIfNeeded()
        viewModelScope.launch {
            var previous = tracker.state.value.phase
            tracker.state.collect { state ->
                save(state)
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

    fun onBulbTriggered() {
        val phase = tracker.state.value.phase
        if (phase == GuestPhase.SENT || phase == GuestPhase.RECEIVED) return
        saved[KEY_WRIST_SENT] = false
        viewModelScope.launch {
            tracker.onSent(node.send(GuestAlert(zone = null), eventId = null))
        }
    }

    fun onWristNumberSubmitted(number: String) {
        val alertId = tracker.state.value.alertId ?: return
        val trimmed = number.trim()
        if (trimmed.isEmpty()) return
        saved[KEY_WRIST_SENT] = true
        viewModelScope.launch { node.send(WristNumber(alertId, sealer.seal(trimmed)), eventId = null) }
    }

    /** After process death the tracker is new and empty; bring back the open alert. */
    private fun restoreIfNeeded() {
        if (tracker.state.value.phase != GuestPhase.IDLE) return
        val id = saved.get<Long>(KEY_ALERT_ID) ?: return
        val phase = saved.get<String>(KEY_PHASE)?.let(GuestPhase::valueOf) ?: return
        val sentAt = saved.get<Long>(KEY_SENT_AT) ?: return
        tracker.restore(MessageId(id), phase, sentAt, saved.get<Long>(KEY_RECEIVED_AT))
    }

    private fun save(state: GuestAlertState) {
        saved[KEY_ALERT_ID] = state.alertId?.value
        saved[KEY_PHASE] = state.phase.name
        saved[KEY_SENT_AT] = state.sentAtMillis
        saved[KEY_RECEIVED_AT] = state.receivedAtMillis
    }

    private companion object {
        const val KEY_ALERT_ID = "alertId"
        const val KEY_PHASE = "phase"
        const val KEY_SENT_AT = "sentAt"
        const val KEY_RECEIVED_AT = "receivedAt"
        const val KEY_WRIST_SENT = "wristSent"
    }
}
