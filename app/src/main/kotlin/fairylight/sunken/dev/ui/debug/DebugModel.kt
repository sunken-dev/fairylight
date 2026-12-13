package fairylight.sunken.dev.ui.debug

import fairylight.core.PeerId

data class PeerRow(val peer: PeerId, val rssi: Int?, val secondsSinceSync: Long?)

/** Peers in range, strongest first, with the time since the last successful sync. */
fun peerRows(peers: Set<PeerId>, rssi: (PeerId) -> Int?, lastSync: Map<PeerId, Long>, now: Long): List<PeerRow> =
    peers.map { PeerRow(it, rssi(it), lastSync[it]?.let { at -> (now - at) / 1_000 }) }
        .sortedByDescending { it.rssi ?: Int.MIN_VALUE }

data class MessageRow(val type: String, val ageSeconds: Long, val origin: Int, val hops: Int)
