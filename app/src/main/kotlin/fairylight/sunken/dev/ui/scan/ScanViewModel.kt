package fairylight.sunken.dev.ui.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.EventId
import fairylight.core.event.CodeFormat
import fairylight.core.event.DecodedCode
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.EventRepository
import fairylight.sunken.dev.event.event
import kotlinx.coroutines.CoroutineScope
import fairylight.sunken.dev.event.ScanOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The camera reports the same code many times a second; only the first one is applied. A
 * wristband number given after joining is saved in [writes], the app's scope.
 */
class ScanViewModel(
    private val repository: EventRepository,
    private val deviceSecure: () -> Boolean,
    private val saveWristNumber: suspend (EventId, String) -> Unit,
    private val leaveEvent: suspend () -> Unit,
    private val writes: CoroutineScope,
) : ViewModel() {
    private val _outcome = MutableStateFlow<ScanOutcome?>(null)
    val outcome: StateFlow<ScanOutcome?> = _outcome.asStateFlow()
    private val busy = AtomicBoolean(false)
    private var feedbackGiven = false

    fun onScanned(text: String) {
        if (_outcome.value != null || !busy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                _outcome.value = repository.applyScanned(text, deviceSecure())
            } finally {
                busy.set(false)
            }
        }
    }

    private val _offered = MutableStateFlow<OfferedCode?>(null)

    /** A code from outside the app waiting for the user's "Join"; null when none. */
    val offered: StateFlow<OfferedCode?> = _offered.asStateFlow()
    private var offeredText: String? = null

    /**
     * A code that arrived from outside the app (link, NFC, shared text or picture) is only shown
     * first: [join] applies it. What is no event code at all is refused at once, as after a scan.
     */
    fun offer(text: String) {
        val offered = when (val decoded = CodeFormat.decode(text)) {
            is DecodedCode.Entrance -> OfferedCode(decoded.code.event.name, team = false)
            is DecodedCode.Team -> OfferedCode(decoded.code.event.name, team = true)
            is DecodedCode.Invalid -> null
        }
        if (offered == null) {
            onScanned(text)
            return
        }
        offeredText = text
        _offered.value = offered
    }

    /** Applies the offered code like a scan. */
    fun join() {
        val text = offeredText ?: return
        offeredText = null
        _offered.value = null
        onScanned(text)
    }

    /** Whether a code reached this screen (it may still be checked); false for an import screen restored without its code. */
    val hasCode: Boolean get() = _outcome.value != null || busy.get() || _offered.value != null

    /** Saves [number] for the event this phone is at now; nothing without one. */
    fun onWristNumber(number: String) {
        val event = repository.mode.value.event?.eventId ?: return
        writes.launch { saveWristNumber(event, number) }
    }

    /** The event this phone is in now, for the refusal that asks to leave it; null without one. [OfferedCode.team]: the phone holds a team code, also in guest mode. */
    val activeEvent: OfferedCode?
        get() = repository.mode.value.let { mode -> mode.event?.let { OfferedCode(it.name, team = mode is EventMode.Team || (mode as? EventMode.Guest)?.keptTeam != null) } }

    /** Leaves the current event, then opens the scanner again; the leaving finishes even when the screen closes. */
    fun leaveAndRetry() {
        writes.launch {
            leaveEvent()
            retry()
        }
    }

    fun retry() {
        _outcome.value = null
        feedbackGiven = false
    }

    /** True exactly once per successful scan, so a rotation does not vibrate again. */
    fun takeSuccessFeedback(): Boolean {
        if (_outcome.value !is ScanOutcome.Joined || feedbackGiven) return false
        feedbackGiven = true
        return true
    }
}

/** What a code from outside the app would join: the event's name and whether this becomes a team phone. */
data class OfferedCode(val eventName: String, val team: Boolean)
