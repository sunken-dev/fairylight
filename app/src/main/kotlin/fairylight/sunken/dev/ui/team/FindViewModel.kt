package fairylight.sunken.dev.ui.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ble.Meter
import fairylight.core.ble.Trend
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the Find screen shows: [following] is the phone measured, [guessing] while it is only the nearest open call. */
data class FindUi(
    val trend: Trend = Trend.LOST,
    val signal: Int? = null,
    val guessing: Boolean = false,
    val following: PeerId? = null,
)

/**
 * Follows the phone that called while the Find screen is watched; sampling pauses while it is
 * not (in the background) and ends with it. Alerts heard over the advertisement path do not name
 * their phone ([peer] is PeerId(0)); then the nearest phone that advertises an open call is
 * followed instead, until the caller is known.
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
    private var following: PeerId? = null

    val ui: StateFlow<FindUi> = channelFlow {
        launch { samples.collect { (from, value) -> if (from == following) meter.sample(value) } }
        while (true) {
            send(refresh())
            delay(REFRESH_MILLIS)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), FindUi())

    private fun refresh(): FindUi {
        val known = currentPeer().takeIf { it != UNKNOWN }
        val next = known ?: openCallers().maxByOrNull { rssi(it) ?: Int.MIN_VALUE }
        // Only once nothing is followed or the caller became known: hopping between candidates would make the trend useless.
        if (next != following && (following == null || known != null)) {
            following = next
            meter = Meter(clock)
        }
        val trend = if (following == null) Trend.LOST else meter.trend()
        return FindUi(
            trend = trend,
            signal = following?.takeIf { trend != Trend.LOST }?.let(rssi),
            guessing = known == null && following != null,
            following = following,
        )
    }

    private companion object {
        const val REFRESH_MILLIS = 500L
        val UNKNOWN = PeerId(0)
    }
}
