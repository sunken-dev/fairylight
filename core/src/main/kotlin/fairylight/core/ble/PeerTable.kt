package fairylight.core.ble

import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

/** Phones heard recently, with smoothed signal strength and their last presence advertisement. */
class PeerTable(private val clock: MonotonicClock) {
    private class Seen(var lastSeen: Long, var rssi: Double, var presence: PresenceAdvert?)

    private val seen = HashMap<PeerId, Seen>()
    private val _peers = MutableStateFlow<Set<PeerId>>(emptySet())
    val peers: StateFlow<Set<PeerId>> = _peers.asStateFlow()

    @Synchronized
    fun heard(peer: PeerId, rssi: Int, presence: PresenceAdvert?) {
        val now = clock.nowMillis()
        val entry = seen[peer]
        if (entry == null) {
            seen[peer] = Seen(now, rssi.toDouble(), presence)
        } else {
            entry.lastSeen = now
            entry.rssi += ALPHA * (rssi - entry.rssi)
            if (presence != null) entry.presence = presence
        }
        publish()
    }

    @Synchronized
    fun tick() {
        val now = clock.nowMillis()
        seen.entries.removeAll { now - it.value.lastSeen >= MeshTiming.PEER_TIMEOUT_MILLIS }
        publish()
    }

    @Synchronized
    fun rssi(peer: PeerId): Int? = seen[peer]?.rssi?.roundToInt()

    @Synchronized
    fun presence(peer: PeerId): PresenceAdvert? = seen[peer]?.presence

    private fun publish() {
        _peers.value = seen.keys.toSet()
    }

    private companion object {
        const val ALPHA = 0.3
    }
}
