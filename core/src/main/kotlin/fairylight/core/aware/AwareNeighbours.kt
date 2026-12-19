package fairylight.core.aware

import fairylight.core.PeerId
import fairylight.core.ble.PresenceAdvert

/**
 * The phones this phone hears over Wi-Fi Aware as neighbours, by peer id, at most
 * [MAX_NEIGHBOURS]. Each keeps its newest presence, the handles it was heard from (newest last,
 * at most [MAX_REFS]) and those of them a presence of this phone got through on, when any frame
 * of it was last heard, and the transfers it is sending this phone. Frames from a handle no
 * neighbour has wait as strays, the newest [MAX_STRAYS] for [STRAY_MILLIS], until a presence ties
 * the handle to a neighbour. Who may be a neighbour is the owner's call; not thread-safe, the
 * owner guards it.
 */
internal class AwareNeighbours<R> {
    class Neighbour<R>(val peer: PeerId, var presence: PresenceAdvert, var lastHeard: Long) {
        internal val refs = ArrayDeque<R>()

        /** The handles among [refs] a presence of this phone got through on, so the neighbour knows this phone there. */
        internal val told = HashSet<R>()

        /** When this phone last offered the neighbour its presence; null before the first time. */
        var presenceOfferedAt: Long? = null
        private val open = LinkedHashMap<Pair<FrameKind, Int>, Assembling>()
        private val done = LinkedHashMap<Pair<FrameKind, Int>, Long>()

        /** Where frames for this neighbour go. */
        val ref: R get() = refs.last()

        /**
         * Adds [frame] to its transfer and returns the payload on the frame that completes it. A
         * completed transfer is remembered for [AwareTiming.TRANSFER_TIMEOUT_MILLIS] from then on,
         * the newest [MAX_DONE] of them, so late copies of its frames never deliver it again. At
         * most [MAX_OPEN] transfers assemble at once; the oldest gives way.
         */
        fun assemble(frame: Frame, maxBytes: Int, now: Long): ByteArray? {
            val key = frame.kind to frame.transfer
            if (key in done) return null
            val assembling = open.getOrPut(key) { Assembling(now, FrameAssembly(maxBytes)) }
            if (open.size > MAX_OPEN) open.remove(open.keys.first())
            val payload = assembling.assembly.add(frame) ?: return null
            open.remove(key)
            done[key] = now
            if (done.size > MAX_DONE) done.remove(done.keys.first())
            return payload
        }

        /** Drops transfers started, or completed, [AwareTiming.TRANSFER_TIMEOUT_MILLIS] or longer ago. */
        fun expireTransfers(now: Long) {
            open.values.removeAll { now - it.startedAt >= AwareTiming.TRANSFER_TIMEOUT_MILLIS }
            done.values.removeAll { completedAt -> now - completedAt >= AwareTiming.TRANSFER_TIMEOUT_MILLIS }
        }
    }

    private class Assembling(val startedAt: Long, val assembly: FrameAssembly)

    private class Stray<R>(val ref: R, val frame: Frame, val at: Long)

    private val table = LinkedHashMap<PeerId, Neighbour<R>>()
    private val strays = ArrayDeque<Stray<R>>()

    val peers: Set<PeerId> get() = table.keys.toSet()
    val all: Collection<Neighbour<R>> get() = table.values

    operator fun get(peer: PeerId): Neighbour<R>? = table[peer]

    fun byRef(ref: R): Neighbour<R>? = table.values.firstOrNull { ref in it.refs }

    /**
     * Takes in [presence] heard from [ref] at [now]. Returns who left because of it: a neighbour
     * whose only handle [ref] was, and the least recently heard one when the table is full.
     */
    fun heard(ref: R, presence: PresenceAdvert, now: Long): List<PeerId> {
        val left = mutableListOf<PeerId>()
        for (other in table.values) {
            if (other.peer == presence.peer || !other.refs.remove(ref)) continue
            other.told.remove(ref)
            if (other.refs.isEmpty()) left += other.peer
        }
        left.forEach(table::remove)
        val neighbour = table.getOrPut(presence.peer) { Neighbour(presence.peer, presence, now) }
        neighbour.presence = presence
        neighbour.lastHeard = now
        neighbour.refs.remove(ref)
        neighbour.refs.addLast(ref)
        if (neighbour.refs.size > MAX_REFS) neighbour.told.remove(neighbour.refs.removeFirst())
        if (table.size > MAX_NEIGHBOURS) {
            val quietest = table.values.filter { it !== neighbour }.minBy { it.lastHeard }
            table.remove(quietest.peer)
            left += quietest.peer
        }
        return left
    }

    /**
     * Removes the neighbours silent for [AwareTiming.NEIGHBOUR_TIMEOUT_MILLIS] or of another event
     * tag than [ownTag], and expires the others' transfers. Returns who left.
     */
    fun expire(now: Long, ownTag: Short): List<PeerId> {
        val gone = table.values
            .filter { now - it.lastHeard >= AwareTiming.NEIGHBOUR_TIMEOUT_MILLIS || it.presence.eventTag != ownTag }
            .map { it.peer }
        gone.forEach(table::remove)
        table.values.forEach { it.expireTransfers(now) }
        return gone
    }

    fun remove(peer: PeerId): Boolean = table.remove(peer) != null

    /** Keeps [frame], heard from [ref] that no neighbour has, as a stray; the oldest gives way. */
    fun keepStray(ref: R, frame: Frame, now: Long) {
        strays.addLast(Stray(ref, frame, now))
        if (strays.size > MAX_STRAYS) strays.removeFirst()
    }

    /** The strays heard from [ref] less than [STRAY_MILLIS] ago, oldest first; none of them is kept. */
    fun takeStrays(ref: R, now: Long): List<Frame> {
        val taken = strays.filter { it.ref == ref && now - it.at < STRAY_MILLIS }.map { it.frame }
        strays.removeAll { it.ref == ref }
        return taken
    }

    /** Removes everyone and every stray; returns who left. */
    fun clear(): List<PeerId> {
        strays.clear()
        return table.keys.toList().also { table.clear() }
    }

    private companion object {
        const val MAX_NEIGHBOURS = 64
        const val MAX_REFS = 4
        const val MAX_STRAYS = 16
        const val STRAY_MILLIS = 5_000L
        const val MAX_OPEN = 8
        const val MAX_DONE = 2 * AwareTiming.QUEUE_MAX_FRAMES
    }
}
