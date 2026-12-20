package fairylight.sunken.dev.ui.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ble.Meter
import fairylight.core.ble.Trend
import fairylight.sunken.dev.ble.BleRadio
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class DebugUi(
    val sections: List<DebugSection> = emptyList(),
    val peers: List<PeerRow> = emptyList(),
    val messages: List<MessageRow> = emptyList(),
    val meterPeer: PeerId? = null,
    val trend: Trend = Trend.LOST,
)

/** Snapshot of this phone's state and the mesh for field tests, refreshed twice a second while it is on screen. */
class DebugViewModel(
    private val radio: BleRadio,
    private val facts: suspend () -> DebugFacts,
    private val messages: () -> List<MessageRow>,
    private val clock: MonotonicClock,
) : ViewModel() {
    private val _ui = MutableStateFlow(DebugUi())
    val ui: StateFlow<DebugUi> = _ui.asStateFlow()
    private var meter = Meter(clock)
    private var meterJob: kotlinx.coroutines.Job? = null

    init {
        // Only while the screen collects [ui] (it is started): nothing is read with the app in the background.
        viewModelScope.launch {
            _ui.subscriptionCount.map { it > 0 }.distinctUntilChanged().collectLatest { shown ->
                while (shown) {
                    refresh()
                    delay(REFRESH_MILLIS)
                }
            }
        }
    }

    private suspend fun refresh() {
        val now = clock.nowMillis()
        val sections = debugSections(facts())
        _ui.value = _ui.value.copy(
            sections = sections,
            peers = peerRows(radio.peers.value, radio::rssi, radio.lastSync.value, now),
            messages = messages(),
            trend = if (_ui.value.meterPeer == null) Trend.LOST else meter.trend(),
        )
    }

    fun followWithMeter(peer: PeerId) {
        meter = Meter(clock)
        meterJob?.cancel()
        meterJob = viewModelScope.launch {
            radio.samples.filter { it.first == peer }.collect { meter.sample(it.second) }
        }
        _ui.value = _ui.value.copy(meterPeer = peer)
    }

    private companion object {
        const val REFRESH_MILLIS = 500L
    }
}
