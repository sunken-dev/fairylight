package fairylight.sunken.dev.ui.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.EventId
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

    /** Whether a code reached this screen (it may still be checked); false for an import screen restored without its code. */
    val hasCode: Boolean get() = _outcome.value != null || busy.get()

    /** Saves [number] for the event this phone is at now; nothing without one. */
    fun onWristNumber(number: String) {
        val event = repository.mode.value.event?.eventId ?: return
        writes.launch { saveWristNumber(event, number) }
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
