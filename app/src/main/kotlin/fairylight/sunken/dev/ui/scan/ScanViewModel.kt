package fairylight.sunken.dev.ui.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.sunken.dev.event.EventRepository
import fairylight.sunken.dev.event.ScanOutcome
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/** The camera reports the same code many times a second; only the first one is applied. */
class ScanViewModel(
    private val repository: EventRepository,
    private val deviceSecure: () -> Boolean,
    private val work: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _outcome = MutableStateFlow<ScanOutcome?>(null)
    val outcome: StateFlow<ScanOutcome?> = _outcome.asStateFlow()
    private val busy = AtomicBoolean(false)
    private var feedbackGiven = false

    fun onScanned(text: String) {
        if (_outcome.value != null || !busy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                _outcome.value = withContext(work) { repository.applyScanned(text, deviceSecure()) }
            } finally {
                busy.set(false)
            }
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
