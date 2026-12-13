package fairylight.core.ble

import fairylight.core.MonotonicClock
import fairylight.core.PeerId

/** Decides when to pull from a peer: only when digests differ, with a cooldown and failure backoff. */
class SyncScheduler(private val clock: MonotonicClock) {
    private class State(
        var nextAllowed: Long = 0,
        var lastDigest: Int? = null,
        var failures: Int = 0,
        var running: Boolean = false,
        var exhausted: Boolean = false,
        var notBefore: Long = 0,
    )

    private val states = HashMap<PeerId, State>()

    @Synchronized
    fun shouldSync(peer: PeerId, theirDigest: Int, ourDigest: Int): Boolean {
        if (theirDigest == ourDigest) return false
        val state = states[peer] ?: return true
        if (state.running) return false
        // A floor even when their digest keeps changing, so a peer cannot trigger back-to-back pulls.
        if (clock.nowMillis() < state.notBefore) return false
        // Nothing new last time and they hold the same set: pulling again cannot help
        // (e.g. they still hold messages this phone already evicted).
        if (state.exhausted && state.lastDigest == theirDigest) return false
        if (state.failures == 0 && state.lastDigest != theirDigest) return true
        return clock.nowMillis() >= state.nextAllowed
    }

    @Synchronized
    fun started(peer: PeerId) {
        states.getOrPut(peer) { State() }.running = true
    }

    @Synchronized
    fun finished(peer: PeerId, ok: Boolean, theirDigest: Int, gotNews: Boolean = true) {
        val state = states.getOrPut(peer) { State() }
        state.running = false
        val now = clock.nowMillis()
        state.notBefore = now + MeshTiming.SYNC_MIN_GAP_MILLIS
        if (ok) {
            state.failures = 0
            state.lastDigest = theirDigest
            state.exhausted = !gotNews
            state.nextAllowed = now + MeshTiming.SYNC_COOLDOWN_MILLIS
        } else {
            state.failures++
            val backoff = MeshTiming.SYNC_BACKOFF_MIN_MILLIS shl (state.failures - 1).coerceAtMost(10)
            state.nextAllowed = now + backoff.coerceAtMost(MeshTiming.SYNC_BACKOFF_MAX_MILLIS)
        }
    }

    @Synchronized
    fun forget(peer: PeerId) {
        states.remove(peer)
    }
}
