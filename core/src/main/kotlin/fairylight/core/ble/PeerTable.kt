package fairylight.core.ble

import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

/**
 * Phones heard recently, with smoothed signal strength and their last presence advertisement.
 * Called for every advertisement heard, so [peers] is only rebuilt when a phone comes or goes.
 */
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
            publish()
        } else {
            entry.lastSeen = now
            entry.rssi += ALPHA * (rssi - entry.rssi)
            if (presence != null) entry.presence = presence
        }
    }

    @Synchronized
    fun tick() {
        val now = clock.nowMillis()
        if (seen.entries.removeAll { now - it.value.lastSeen >= MeshTiming.PEER_TIMEOUT_MILLIS }) publish()
    }

    @Synchronized
    fun rssi(peer: PeerId): Int? = seen[peer]?.rssi?.roundToInt()

    @Synchronized
    fun presence(peer: PeerId): PresenceAdvert? = seen[peer]?.presence

    /** Zone of the strongest anchor of this event ([eventTag]) heard within [maxAgeMillis], or null. */
    @Synchronized
    fun strongestAnchor(maxAgeMillis: Long, eventTag: Short): ZoneId? {
        val now = clock.nowMillis()
        return seen.values
            .filter { it.presence?.anchorZone != null && it.presence?.eventTag == eventTag && now - it.lastSeen <= maxAgeMillis }
            .maxByOrNull { it.rssi }
            ?.presence?.anchorZone
    }

    /** The anchors of this event ([eventTag]). */
    @Synchronized
    fun anchors(eventTag: Short): Set<PeerId> =
        seen.filterValues { it.presence?.anchorZone != null && it.presence?.eventTag == eventTag }.keys.toSet()

    /** Phones of this event ([eventTag]) that advertise an open call of their own (guests waiting for help). */
    @Synchronized
    fun openAlertPeers(eventTag: Short): Set<PeerId> =
        seen.filterValues { it.presence?.ownAlertOpen == true && it.presence?.eventTag == eventTag }.keys.toSet()

    private fun publish() {
        _peers.value = seen.keys.toSet()
    }

    private companion object {
        const val ALPHA = 0.3
    }
}
