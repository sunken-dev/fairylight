package fairylight.core

import fairylight.core.ble.MeshTiming
import fairylight.core.ble.digestOf

/**
 * Holds every message this phone knows about. Copies are harmless: a message is
 * stored once per id, and ids stay remembered after eviction so floods cannot replay
 * them. Budgets apply per transmitting neighbour (never per claimed origin, which anyone
 * can forge): a phone's own alerts, alerts it relays, and everything else each have
 * their own per-minute budget. When full, the store drops non-urgent messages first,
 * then replies, and guest alerts last. Messages with impossible hop counts or ages are
 * rejected.
 */
class MeshStore(
    private val clock: MonotonicClock,
    private val maxHops: Int = MAX_HOPS,
    private val capacity: Int = 2_000,
    private val ownAlertsPerMinute: Int = 3,
) {
    private enum class Budget { OWN_ALERT, RELAYED_ALERT, OTHER, HEARTBEAT, SYNC_ALERT, SYNC_OTHER }

    private fun Budget.perMinute(): Int = when (this) {
        Budget.OWN_ALERT -> ownAlertsPerMinute
        Budget.RELAYED_ALERT -> 30
        Budget.OTHER -> 60
        Budget.HEARTBEAT -> 60
        Budget.SYNC_ALERT -> MeshTiming.SYNC_ALERTS_PER_MINUTE
        Budget.SYNC_OTHER -> MeshTiming.SYNC_OTHERS_PER_MINUTE
    }
    private class Entry(val envelope: Envelope, val receivedAt: Long, val own: Boolean)

    private val entries = LinkedHashMap<MessageId, Entry>()
    private val seen = LinkedHashSet<MessageId>()
    private val recent = HashMap<Pair<PeerId, Budget>, ArrayDeque<Long>>()

    /**
     * [from] is the neighbour that transmitted it; null for messages this phone created.
     * Messages pulled by sync ([viaSync]) use separate, larger budgets so a catch-up never
     * blocks live alerts from the same neighbour, yet a neighbour still cannot flood.
     */
    @Synchronized
    fun offer(envelope: Envelope, from: PeerId? = null, viaSync: Boolean = false): Boolean =
        offerResult(envelope, from, viaSync) == Offer.ACCEPTED

    enum class Offer { ACCEPTED, KNOWN, INVALID, OVER_BUDGET }

    /** Like [offer], but says why a message was not taken; over-budget messages may come again later. */
    @Synchronized
    fun offerResult(envelope: Envelope, from: PeerId? = null, viaSync: Boolean = false): Offer {
        if (envelope.id in seen) return Offer.KNOWN
        if (envelope.hops !in 0..maxHops || envelope.ageMillis < 0) return Offer.INVALID
        if (envelope.body.shortLived && envelope.ageMillis >= HEARTBEAT_LIFETIME_MILLIS) return Offer.INVALID
        val now = clock.nowMillis()
        dropExpiredHeartbeats(now)
        if (from != null && !admit(from, budgetFor(envelope, from, viaSync), now)) return Offer.OVER_BUDGET
        return if (add(envelope, now, own = from == null)) Offer.ACCEPTED else Offer.INVALID
    }

    /** Stores a new message, evicting another one when full; false when it was the one to go. */
    private fun add(envelope: Envelope, now: Long, own: Boolean): Boolean {
        remember(envelope.id)
        entries[envelope.id] = Entry(envelope, now, own)
        return entries.size <= capacity || evictOldest() != envelope.id
    }

    /** Takes back messages held before a restart ([heldMessages]), oldest first; known and expired ones are left out. */
    @Synchronized
    fun restore(messages: List<HeldMessage>) {
        val now = clock.nowMillis()
        messages.filter { it.envelope.id !in seen && !expired(it.envelope) }.forEach { add(it.envelope, now, it.own) }
    }

    /** Whether this phone created the held message [id]. */
    @Synchronized
    fun isOwn(id: MessageId): Boolean = entries[id]?.own == true

    /** Drops heartbeats whose time is up; true when any were dropped. */
    @Synchronized
    fun dropExpired(): Boolean = dropExpiredHeartbeats(clock.nowMillis())

    @Synchronized
    fun current(id: MessageId): Envelope? = entries[id]?.let(::aged)?.takeUnless(::expired)

    /** Forgets every message and id, e.g. when the phone leaves its event: nothing of it stays on the phone. */
    @Synchronized
    fun clear() {
        entries.clear()
        seen.clear()
        recent.clear()
    }

    /** Every message held now, aged to the present, oldest first; e.g. for a team session that starts after they arrived. */
    @Synchronized
    fun held(): List<Envelope> {
        dropExpiredHeartbeats(clock.nowMillis())
        return entries.values.map(::aged)
    }

    /** [held] with which messages this phone created, to keep across a restart ([restore]). */
    @Synchronized
    fun heldMessages(): List<HeldMessage> {
        dropExpiredHeartbeats(clock.nowMillis())
        return entries.values.map { HeldMessage(aged(it), it.own) }
    }

    @Synchronized
    fun ids(): Set<MessageId> {
        dropExpiredHeartbeats(clock.nowMillis())
        return entries.keys.toSet()
    }

    /** Ids of the newest messages first, for a sync request. */
    @Synchronized
    fun recentIds(limit: Int): List<MessageId> = syncWindow(limit).map { it.id }

    /** Of this phone's [limit] newest messages, those the other side lacks: urgent first, then newest. */
    @Synchronized
    fun missingAmongRecent(theyHold: (MessageId) -> Boolean, limit: Int): List<Envelope> =
        syncWindow(limit)
            .filterNot { theyHold(it.id) }
            .sortedWith(syncOrder)

    @Synchronized
    fun digest(): Int {
        dropExpiredHeartbeats(clock.nowMillis())
        return digestOf(entries.keys.toList())
    }

    /** What the other side lacks: urgent first, then newest first. */
    @Synchronized
    fun missingFor(theirIds: Set<MessageId>): List<Envelope> =
        entries.values
            .filter { it.envelope.id !in theirIds }
            .map(::aged)
            .filterNot(::expired)
            .sortedWith(syncOrder)

    fun forwardable(envelope: Envelope): Envelope? =
        if (envelope.hops + 1 > maxHops) null else envelope.copy(hops = envelope.hops + 1)

    private fun aged(entry: Entry): Envelope =
        entry.envelope.copy(ageMillis = entry.envelope.ageMillis + (clock.nowMillis() - entry.receivedAt))

    /** Entries are kept in arrival order, so the first match is the earliest stored. */
    private fun evictOldest(): MessageId {
        val victim = entries.values.firstOrNull { it.envelope.body.shortLived }
            ?: entries.values.firstOrNull { !it.envelope.body.urgent }
            ?: entries.values.firstOrNull { it.envelope.body !is GuestAlert }
            ?: entries.values.first()
        entries.remove(victim.envelope.id)
        return victim.envelope.id
    }

    private fun budgetFor(envelope: Envelope, from: PeerId, viaSync: Boolean): Budget = when {
        viaSync && envelope.body is GuestAlert -> Budget.SYNC_ALERT
        viaSync -> Budget.SYNC_OTHER
        envelope.body.shortLived -> Budget.HEARTBEAT
        envelope.body !is GuestAlert -> Budget.OTHER
        envelope.origin == from -> Budget.OWN_ALERT
        else -> Budget.RELAYED_ALERT
    }

    /** The newest messages, heartbeats only after everything else, so network reports never take another message's place in a sync. */
    private fun syncWindow(limit: Int): List<Envelope> =
        entries.values.map(::aged).filterNot(::expired)
            .sortedWith(compareBy<Envelope> { it.body.shortLived }.thenBy { it.ageMillis })
            .take(limit)

    /** Urgent first, heartbeats last, newest first within each. */
    private val syncOrder = compareByDescending<Envelope> { it.body.urgent }
        .thenBy { it.body.shortLived }
        .thenBy { it.ageMillis }

    private fun expired(envelope: Envelope): Boolean = envelope.body.shortLived && envelope.ageMillis >= HEARTBEAT_LIFETIME_MILLIS

    private fun dropExpiredHeartbeats(now: Long): Boolean =
        entries.values.removeAll { it.envelope.body.shortLived && it.envelope.ageMillis + (now - it.receivedAt) >= HEARTBEAT_LIFETIME_MILLIS }

    private fun remember(id: MessageId) {
        seen += id
        if (seen.size > capacity * SEEN_FACTOR) seen.remove(seen.first())
    }

    private fun admit(neighbour: PeerId, budget: Budget, now: Long): Boolean {
        recent.values.removeAll { times ->
            while (times.isNotEmpty() && times.first() <= now - RATE_WINDOW_MILLIS) times.removeFirst()
            times.isEmpty()
        }
        val times = recent.getOrPut(neighbour to budget) { ArrayDeque() }
        if (times.size >= budget.perMinute()) return false
        times.addLast(now)
        return true
    }

    companion object {
        /** How many phones a message passes at most. */
        const val MAX_HOPS = 8

        /** A network report older than this says nothing about the network now. */
        const val HEARTBEAT_LIFETIME_MILLIS = 15 * 60_000L
        private const val RATE_WINDOW_MILLIS = 60_000L
        private const val SEEN_FACTOR = 10
    }
}

/** A message this phone holds; [own] when this phone created it. */
data class HeldMessage(val envelope: Envelope, val own: Boolean)
