package fairylight.core.aware

import fairylight.core.PeerId
import fairylight.core.ble.PresenceAdvert

/**
 * The phones this phone hears over Wi-Fi Aware as neighbours, by peer id. Each keeps its newest
 * presence, the handles it was heard from (newest last, at most [MAX_REFS]), when any frame of
 * it was last heard, and the transfers it is sending this phone. Who may be a neighbour is the
 * owner's call; not thread-safe, the owner guards it.
 */
internal class AwareNeighbours<R> {
    class Neighbour<R>(val peer: PeerId, var presence: PresenceAdvert, var lastHeard: Long) {
        internal val refs = ArrayDeque<R>()
        private val transfers = LinkedHashMap<Pair<FrameKind, Int>, Incoming>()

        /** Where frames for this neighbour go; null once another neighbour took its last handle. */
        val ref: R? get() = refs.lastOrNull()

        /**
         * Adds [frame] to its transfer and returns the payload on the frame that completes it, once
         * per transfer: a completed transfer is remembered until it expires, so late copies of its
         * frames are ignored. At most [MAX_TRANSFERS] are kept; the oldest goes first.
         */
        fun assemble(frame: Frame, maxBytes: Int, now: Long): ByteArray? {
            val incoming = transfers.getOrPut(frame.kind to frame.transfer) { Incoming(now, FrameAssembly(maxBytes)) }
            if (transfers.size > MAX_TRANSFERS) transfers.remove(transfers.keys.first())
            val payload = incoming.assembly?.add(frame) ?: return null
            incoming.assembly = null
            return payload
        }

        fun dropTransfersStartedBefore(cutoff: Long) {
            transfers.values.removeAll { it.startedAt < cutoff }
        }
    }

    private class Incoming(val startedAt: Long, var assembly: FrameAssembly?)

    private val table = LinkedHashMap<PeerId, Neighbour<R>>()

    val peers: Set<PeerId> get() = table.keys.toSet()
    val all: Collection<Neighbour<R>> get() = table.values

    operator fun get(peer: PeerId): Neighbour<R>? = table[peer]

    fun byRef(ref: R): Neighbour<R>? = table.values.firstOrNull { ref in it.refs }

    /** Takes in [presence] heard from [ref] at [now]; true when it made a new neighbour. */
    fun heard(ref: R, presence: PresenceAdvert, now: Long): Boolean {
        table.values.forEach { if (it.peer != presence.peer) it.refs.remove(ref) }
        val known = table[presence.peer]
        val neighbour = known ?: Neighbour<R>(presence.peer, presence, now).also { table[presence.peer] = it }
        neighbour.presence = presence
        neighbour.lastHeard = now
        neighbour.refs.remove(ref)
        neighbour.refs.addLast(ref)
        if (neighbour.refs.size > MAX_REFS) neighbour.refs.removeFirst()
        return known == null
    }

    /**
     * Removes the neighbours silent for [AwareTiming.NEIGHBOUR_TIMEOUT_MILLIS] or of another event
     * tag than [ownTag], and drops transfers older than [AwareTiming.TRANSFER_TIMEOUT_MILLIS].
     * Returns who left.
     */
    fun expire(now: Long, ownTag: Short): List<PeerId> {
        val gone = table.values
            .filter { now - it.lastHeard >= AwareTiming.NEIGHBOUR_TIMEOUT_MILLIS || it.presence.eventTag != ownTag }
            .map { it.peer }
        gone.forEach(table::remove)
        table.values.forEach { it.dropTransfersStartedBefore(now - AwareTiming.TRANSFER_TIMEOUT_MILLIS) }
        return gone
    }

    fun remove(peer: PeerId): Boolean = table.remove(peer) != null

    /** Removes everyone; returns who left. */
    fun clear(): List<PeerId> = table.keys.toList().also { table.clear() }

    private companion object {
        const val MAX_REFS = 4
        const val MAX_TRANSFERS = 32
    }
}
