package fairylight.sunken.dev.ui.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.aware.AwareStats
import fairylight.core.ble.Meter
import fairylight.core.ble.Trend
import fairylight.sunken.dev.ble.BleRadio
import fairylight.sunken.dev.ble.RadioState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class DebugUi(
    val radio: RadioState = RadioState(),
    val wifiState: String = "",
    val wifi: AwareStats = AwareStats(),
    val transmitFailures: Int = 0,
    val storedMessages: Int = 0,
    val digest: Int = 0,
    val peers: List<PeerRow> = emptyList(),
    val messages: List<MessageRow> = emptyList(),
    val meterPeer: PeerId? = null,
    val trend: Trend = Trend.LOST,
)

/** Snapshot of the mesh for field tests, refreshed twice a second. */
class DebugViewModel(
    private val radio: BleRadio,
    private val wifiState: StateFlow<String>,
    private val wifiStats: StateFlow<AwareStats>,
    private val stored: () -> Int,
    private val digest: () -> Int,
    private val messages: () -> List<MessageRow>,
    private val clock: MonotonicClock,
) : ViewModel() {
    private val _ui = MutableStateFlow(DebugUi())
    val ui: StateFlow<DebugUi> = _ui.asStateFlow()
    private var meter = Meter(clock)
    private var meterJob: kotlinx.coroutines.Job? = null

    init {
        viewModelScope.launch {
            while (isActive) {
                val now = clock.nowMillis()
                _ui.value = _ui.value.copy(
                    radio = radio.state.value,
                    wifiState = wifiState.value,
                    wifi = wifiStats.value,
                    transmitFailures = radio.transmitFailures.value,
                    storedMessages = stored(),
                    digest = digest(),
                    peers = peerRows(radio.peers.value, radio::rssi, radio.lastSync.value, now),
                    messages = messages(),
                    trend = if (_ui.value.meterPeer == null) Trend.LOST else meter.trend(),
                )
                delay(REFRESH_MILLIS)
            }
        }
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
