package fairylight.core.ble

import fairylight.core.MonotonicClock
import fairylight.core.PeerId

/**
 * Decides when to pull from a peer: only when digests differ, with a cooldown and failure backoff.
 * A pull that brought nothing while the peer's digest stays the same is retried after a doubling
 * pause, as a sync request can hide a missing message by chance (see [SyncProtocol]) and the next
 * request hides different ones. After [MeshTiming.SYNC_PULLS_WITHOUT_NEWS_MAX] such pulls the peer
 * is left alone until its digest changes: the digests cover every stored message but a pull offers
 * only the newest [MeshTiming.SYNC_MAX_IDS], so phones holding more may differ for good.
 */
class SyncScheduler(private val clock: MonotonicClock) {
    private class State(
        var nextAllowed: Long = 0,
        var lastDigest: Int? = null,
        var failures: Int = 0,
        var running: Boolean = false,
        var exhausted: Boolean = false,
        var pullsWithoutNews: Int = 0,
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
        if (state.exhausted && state.lastDigest == theirDigest) {
            return state.pullsWithoutNews < MeshTiming.SYNC_PULLS_WITHOUT_NEWS_MAX && clock.nowMillis() >= state.nextAllowed
        }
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
            state.pullsWithoutNews = when {
                gotNews -> 0
                state.exhausted && state.lastDigest == theirDigest -> state.pullsWithoutNews + 1
                else -> 1
            }
            state.failures = 0
            state.lastDigest = theirDigest
            state.exhausted = !gotNews
            state.nextAllowed = now + if (gotNews) MeshTiming.SYNC_COOLDOWN_MILLIS else retryWithoutNews(state.pullsWithoutNews)
        } else {
            state.failures++
            val backoff = MeshTiming.SYNC_BACKOFF_MIN_MILLIS shl (state.failures - 1).coerceAtMost(10)
            state.nextAllowed = now + backoff.coerceAtMost(MeshTiming.SYNC_BACKOFF_MAX_MILLIS)
        }
    }

    private fun retryWithoutNews(pulls: Int): Long =
        MeshTiming.SYNC_RETRY_WITHOUT_NEWS_MILLIS shl (pulls - 1).coerceIn(0, MeshTiming.SYNC_PULLS_WITHOUT_NEWS_MAX)

    @Synchronized
    fun forget(peer: PeerId) {
        states.remove(peer)
    }
}
