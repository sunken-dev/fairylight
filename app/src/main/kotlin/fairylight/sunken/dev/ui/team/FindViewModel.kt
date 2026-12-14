package fairylight.sunken.dev.ui.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ble.Meter
import fairylight.core.ble.Trend
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Follows the guest's phone ([peer]) while the Find screen is open; sampling ends with it. */
class FindViewModel(
    samples: Flow<Pair<PeerId, Int>>,
    private val rssi: (PeerId) -> Int?,
    private val peer: PeerId,
    clock: MonotonicClock,
) : ViewModel() {
    private val meter = Meter(clock)
    private val _trend = MutableStateFlow(Trend.LOST)
    val trend: StateFlow<Trend> = _trend.asStateFlow()
    private val _signal = MutableStateFlow<Int?>(null)
    val signal: StateFlow<Int?> = _signal.asStateFlow()

    init {
        viewModelScope.launch { samples.filter { it.first == peer }.collect { meter.sample(it.second) } }
        viewModelScope.launch {
            while (isActive) {
                _trend.value = meter.trend()
                _signal.value = if (_trend.value == Trend.LOST) null else rssi(peer)
                delay(REFRESH_MILLIS)
            }
        }
    }

    private companion object {
        const val REFRESH_MILLIS = 500L
    }
}
