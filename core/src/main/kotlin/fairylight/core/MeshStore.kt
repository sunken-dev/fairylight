package fairylight.core

/**
 * Holds every message this phone knows about. Copies are harmless: a message is
 * stored once per id, and ids stay remembered after eviction so floods cannot replay
 * them. New guest alerts are rate-limited per transmitting neighbour (not per claimed
 * origin, which anyone can forge). Messages with impossible hop counts or ages are
 * rejected.
 */
class MeshStore(
    private val clock: MonotonicClock,
    private val maxHops: Int = 8,
    private val alertsPerNeighbourPerMinute: Int = 3,
    private val capacity: Int = 2_000,
) {
    private class Entry(val envelope: Envelope, val receivedAt: Long)

    private val entries = LinkedHashMap<MessageId, Entry>()
    private val seen = LinkedHashSet<MessageId>()
    private val recentAlerts = HashMap<PeerId, ArrayDeque<Long>>()

    /** [from] is the neighbour that transmitted it; null for messages this phone created. */
    @Synchronized
    fun offer(envelope: Envelope, from: PeerId? = null): Boolean {
        if (envelope.id in seen) return false
        if (envelope.hops !in 0..maxHops || envelope.ageMillis < 0) return false
        val now = clock.nowMillis()
        if (from != null && envelope.body is GuestAlert && !admitAlert(from, now)) return false
        remember(envelope.id)
        entries[envelope.id] = Entry(envelope, now)
        if (entries.size > capacity) evictOldest()
        return true
    }

    @Synchronized
    fun current(id: MessageId): Envelope? = entries[id]?.let(::aged)

    @Synchronized
    fun ids(): Set<MessageId> = entries.keys.toSet()

    /** What the other side lacks: urgent first, then newest first. */
    @Synchronized
    fun missingFor(theirIds: Set<MessageId>): List<Envelope> =
        entries.values
            .filter { it.envelope.id !in theirIds }
            .map(::aged)
            .sortedWith(compareByDescending<Envelope> { it.body.urgent }.thenBy { it.ageMillis })

    fun forwardable(envelope: Envelope): Envelope? =
        if (envelope.hops + 1 > maxHops) null else envelope.copy(hops = envelope.hops + 1)

    private fun aged(entry: Entry): Envelope =
        entry.envelope.copy(ageMillis = entry.envelope.ageMillis + (clock.nowMillis() - entry.receivedAt))

    private fun evictOldest() {
        val oldest = entries.values.maxBy { aged(it).ageMillis }
        entries.remove(oldest.envelope.id)
    }

    private fun remember(id: MessageId) {
        seen += id
        if (seen.size > capacity * SEEN_FACTOR) seen.remove(seen.first())
    }

    private fun admitAlert(neighbour: PeerId, now: Long): Boolean {
        val times = recentAlerts.getOrPut(neighbour) { ArrayDeque() }
        while (times.isNotEmpty() && times.first() <= now - RATE_WINDOW_MILLIS) times.removeFirst()
        if (times.size >= alertsPerNeighbourPerMinute) return false
        times.addLast(now)
        return true
    }

    private companion object {
        const val RATE_WINDOW_MILLIS = 60_000L
        const val SEEN_FACTOR = 10
    }
}
