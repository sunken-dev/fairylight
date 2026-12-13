package fairylight.core

/**
 * Holds every message this phone knows about. Copies are harmless: a message is
 * stored once per id. New guest alerts are rate-limited per origin to blunt spam.
 */
class MeshStore(
    private val clock: MonotonicClock,
    private val maxHops: Int = 8,
    private val alertsPerOriginPerMinute: Int = 3,
) {
    private class Entry(val envelope: Envelope, val receivedAt: Long)

    private val entries = LinkedHashMap<MessageId, Entry>()
    private val recentAlerts = HashMap<PeerId, ArrayDeque<Long>>()

    @Synchronized
    fun offer(envelope: Envelope): Boolean {
        if (envelope.id in entries) return false
        val now = clock.nowMillis()
        if (envelope.body is GuestAlert && !admitAlert(envelope.origin, now)) return false
        entries[envelope.id] = Entry(envelope, now)
        return true
    }

    @Synchronized
    fun current(id: MessageId): Envelope? = entries[id]?.let(::aged)

    @Synchronized
    fun ids(): Set<MessageId> = entries.keys.toSet()

    @Synchronized
    fun missingFor(theirIds: Set<MessageId>): List<Envelope> =
        entries.values
            .filter { it.envelope.id !in theirIds }
            .map(::aged)
            .sortedWith(compareByDescending<Envelope> { it.body.urgent }.thenByDescending { it.ageMillis })

    fun forwardable(envelope: Envelope): Envelope? =
        if (envelope.hops + 1 > maxHops) null else envelope.copy(hops = envelope.hops + 1)

    private fun aged(entry: Entry): Envelope =
        entry.envelope.copy(ageMillis = entry.envelope.ageMillis + (clock.nowMillis() - entry.receivedAt))

    private fun admitAlert(origin: PeerId, now: Long): Boolean {
        val times = recentAlerts.getOrPut(origin) { ArrayDeque() }
        while (times.isNotEmpty() && times.first() <= now - RATE_WINDOW_MILLIS) times.removeFirst()
        if (times.size >= alertsPerOriginPerMinute) return false
        times.addLast(now)
        return true
    }

    private companion object {
        const val RATE_WINDOW_MILLIS = 60_000L
    }
}
