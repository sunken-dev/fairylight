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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Follows the phone that called while the Find screen is open; sampling ends with it. Alerts
 * heard over the advertisement path do not name their phone ([peer] is PeerId(0)); then the
 * nearest phone that advertises an open call is followed instead, until the caller is known.
 */
class FindViewModel(
    private val samples: Flow<Pair<PeerId, Int>>,
    private val rssi: (PeerId) -> Int?,
    private val peer: PeerId,
    private val clock: MonotonicClock,
    private val openCallers: () -> Set<PeerId> = { emptySet() },
    private val currentPeer: () -> PeerId = { peer },
) : ViewModel() {
    private var meter = Meter(clock)
    private val _following = MutableStateFlow<PeerId?>(null)
    val following: StateFlow<PeerId?> = _following.asStateFlow()
    private val _guessing = MutableStateFlow(false)

    /** True while following the nearest open call because the caller's phone is not known. */
    val guessing: StateFlow<Boolean> = _guessing.asStateFlow()
    private val _trend = MutableStateFlow(Trend.LOST)
    val trend: StateFlow<Trend> = _trend.asStateFlow()
    private val _signal = MutableStateFlow<Int?>(null)
    val signal: StateFlow<Int?> = _signal.asStateFlow()

    init {
        choose()
        viewModelScope.launch { samples.collect { (from, value) -> if (from == _following.value) meter.sample(value) } }
        viewModelScope.launch {
            while (isActive) {
                choose()
                _trend.value = if (_following.value == null) Trend.LOST else meter.trend()
                _signal.value = _following.value?.takeIf { _trend.value != Trend.LOST }?.let(rssi)
                delay(REFRESH_MILLIS)
            }
        }
    }

    private fun choose() {
        val known = currentPeer().takeIf { it != UNKNOWN }
        val next = known ?: openCallers().maxByOrNull { rssi(it) ?: Int.MIN_VALUE }
        if (next != _following.value) {
            // Only once nothing is followed or the caller became known: hopping between candidates would make the trend useless.
            if (_following.value == null || known != null) {
                _following.value = next
                meter = Meter(clock)
            }
        }
        _guessing.value = known == null && _following.value != null
    }

    private companion object {
        const val REFRESH_MILLIS = 500L
        val UNKNOWN = PeerId(0)
    }
}
