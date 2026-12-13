package fairylight.sunken.dev.ui.guest

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.GuestAlertState
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.MeshNode
import fairylight.core.MessageId
import fairylight.core.WristNumber
import fairylight.sunken.dev.crypto.WristNumberSealer
import fairylight.sunken.dev.haptics.ReplyHaptics
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** [canAddWristNumber] is false without tonight's code: there is no team key to seal the number for. */
data class GuestUi(val alert: GuestAlertState, val wristNumberSent: Boolean, val canAddWristNumber: Boolean)

/**
 * The guest's alert screen. With [saved] the open alert survives process death; practice
 * passes null because a restored practice alert would have no simulated team to answer it.
 */
class GuestHomeViewModel(
    private val node: MeshNode,
    private val tracker: GuestAlertTracker,
    private val sealer: StateFlow<WristNumberSealer?>,
    private val eventId: StateFlow<EventId?>,
    private val saved: SavedStateHandle?,
    private val haptics: ReplyHaptics,
    closeables: List<AutoCloseable> = emptyList(),
    /** False when the app restores open alerts itself (AppContainer); [saved] then only keeps the wrist flag. */
    private val restoreAlert: Boolean = true,
) : ViewModel(*closeables.toTypedArray()) {

    /** True from the moment a call is triggered until the tracker knows about it. */
    private var sending = false

    private val wristSent = MutableStateFlow(saved?.get<Boolean>(KEY_WRIST_SENT) ?: false)

    val ui: StateFlow<GuestUi> =
        combine(tracker.state, wristSent, sealer) { alert, sent, sealer -> GuestUi(alert, sent, sealer != null) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, GuestUi(tracker.state.value, wristSent.value, sealer.value != null))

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

    /** A new call is possible when nothing is open, someone is coming, or the wait is overdue. */
    fun onBulbTriggered() {
        val state = tracker.state.value
        val waiting = state.phase == GuestPhase.SENT || state.phase == GuestPhase.RECEIVED
        if (sending || (waiting && !state.showFallback)) return
        sending = true
        setWristSent(false)
        viewModelScope.launch {
            try {
                tracker.onSent(node.send(GuestAlert(zone = null), eventId = eventId.value))
            } finally {
                sending = false
            }
        }
    }

    fun onWristNumberSubmitted(number: String) {
        val alertId = tracker.state.value.alertId ?: return
        val sealer = sealer.value ?: return
        val trimmed = number.trim()
        if (trimmed.isEmpty()) return
        setWristSent(true)
        viewModelScope.launch { node.send(WristNumber(alertId, sealer.seal(alertId, trimmed)), eventId = eventId.value) }
    }

    private fun setWristSent(value: Boolean) {
        wristSent.value = value
        saved?.set(KEY_WRIST_SENT, value)
    }

    /** After process death the tracker is new and empty; bring back the open alert. */
    private fun restoreIfNeeded() {
        if (!restoreAlert) return
        val saved = saved ?: return
        if (tracker.state.value.phase != GuestPhase.IDLE) return
        val id = saved.get<Long>(KEY_ALERT_ID) ?: return
        val phase = saved.get<String>(KEY_PHASE)?.let(GuestPhase::valueOf) ?: return
        val sentAt = saved.get<Long>(KEY_SENT_AT) ?: return
        tracker.restore(MessageId(id), phase, sentAt, saved.get<Long>(KEY_RECEIVED_AT))
    }

    private fun save(state: GuestAlertState) {
        val saved = saved ?: return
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
