package fairylight.core.ble

import fairylight.core.FakeClock
import fairylight.core.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SchedulingTest {
    private val clock = FakeClock()

    @Test
    fun sync_only_when_digests_differ() {
        val s = SyncScheduler(clock)
        assertFalse(s.shouldSync(PeerId(1), theirDigest = 5, ourDigest = 5))
        assertTrue(s.shouldSync(PeerId(1), theirDigest = 5, ourDigest = 6))
    }

    @Test
    fun cooldown_after_success_unless_their_digest_changed() {
        val s = SyncScheduler(clock)
        s.started(PeerId(1))
        assertFalse(s.shouldSync(PeerId(1), 5, 6), "in progress")
        s.finished(PeerId(1), ok = true, theirDigest = 5)
        assertFalse(s.shouldSync(PeerId(1), 5, 6))
        clock.advance(MeshTiming.SYNC_MIN_GAP_MILLIS)
        assertTrue(s.shouldSync(PeerId(1), 7, 6))
        clock.advance(MeshTiming.SYNC_COOLDOWN_MILLIS)
        assertTrue(s.shouldSync(PeerId(1), 5, 6))
    }

    @Test
    fun failures_back_off_exponentially_up_to_a_minute() {
        val s = SyncScheduler(clock)
        val waits = mutableListOf<Long>()
        repeat(6) {
            s.started(PeerId(1))
            s.finished(PeerId(1), ok = false, theirDigest = 5)
            var waited = 0L
            while (!s.shouldSync(PeerId(1), 9, 6)) { clock.advance(1_000); waited += 1_000 }
            waits += waited
        }
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 40_000L, 60_000L, 60_000L), waits)
    }

    /** Waits in 1 s steps until the scheduler wants to pull from peer 1 (digest 5, ours 6); null if not within an hour. */
    private fun waitUntilDue(s: SyncScheduler, theirDigest: Int = 5): Long? {
        var waited = 0L
        while (!s.shouldSync(PeerId(1), theirDigest, 6)) {
            if (waited >= ONE_HOUR_MILLIS) return null
            clock.advance(1_000)
            waited += 1_000
        }
        return waited
    }

    private fun pullWithoutNews(s: SyncScheduler, theirDigest: Int = 5) {
        s.started(PeerId(1))
        s.finished(PeerId(1), ok = true, theirDigest = theirDigest, gotNews = false)
    }

    @Test
    fun syncs_without_news_are_retried_after_a_growing_pause() {
        val s = SyncScheduler(clock)

        val waits = List(MeshTiming.SYNC_PULLS_WITHOUT_NEWS_MAX - 1) {
            pullWithoutNews(s)
            waitUntilDue(s)
        }

        assertEquals(listOf<Long?>(60_000L, 120_000L), waits)
    }

    @Test
    fun a_peer_is_no_longer_pulled_after_three_pulls_without_news_for_the_same_digest() {
        val s = SyncScheduler(clock)
        repeat(MeshTiming.SYNC_PULLS_WITHOUT_NEWS_MAX) {
            pullWithoutNews(s)
            clock.advance(ONE_HOUR_MILLIS)
        }

        val wait = waitUntilDue(s)

        assertNull(wait)
    }

    @Test
    fun a_peer_given_up_on_is_pulled_again_once_their_digest_changes() {
        val s = SyncScheduler(clock)
        repeat(MeshTiming.SYNC_PULLS_WITHOUT_NEWS_MAX) {
            pullWithoutNews(s)
            clock.advance(ONE_HOUR_MILLIS)
        }

        val pull = s.shouldSync(PeerId(1), theirDigest = 7, ourDigest = 6)

        assertTrue(pull)
    }

    @Test
    fun a_new_digest_gets_its_own_pulls_without_news() {
        val s = SyncScheduler(clock)
        repeat(MeshTiming.SYNC_PULLS_WITHOUT_NEWS_MAX) {
            pullWithoutNews(s)
            clock.advance(ONE_HOUR_MILLIS)
        }
        pullWithoutNews(s, theirDigest = 7)

        val wait = waitUntilDue(s, theirDigest = 7)

        assertEquals(MeshTiming.SYNC_RETRY_WITHOUT_NEWS_MILLIS, wait)
    }

    @Test
    fun a_peer_without_news_is_pulled_again_as_soon_as_their_digest_changes() {
        val s = SyncScheduler(clock)
        s.started(PeerId(1))
        s.finished(PeerId(1), ok = true, theirDigest = 5, gotNews = false)

        clock.advance(MeshTiming.SYNC_MIN_GAP_MILLIS)

        assertFalse(s.shouldSync(PeerId(1), 5, 6))
        assertTrue(s.shouldSync(PeerId(1), 7, 6))
    }

    @Test
    fun news_ends_the_growing_pause() {
        val s = SyncScheduler(clock)
        repeat(3) {
            s.started(PeerId(1))
            s.finished(PeerId(1), ok = true, theirDigest = 5, gotNews = false)
            clock.advance(ONE_HOUR_MILLIS)
        }
        s.started(PeerId(1))
        s.finished(PeerId(1), ok = true, theirDigest = 5, gotNews = true)
        s.started(PeerId(1))
        s.finished(PeerId(1), ok = true, theirDigest = 5, gotNews = false)

        clock.advance(MeshTiming.SYNC_RETRY_WITHOUT_NEWS_MILLIS)

        assertTrue(s.shouldSync(PeerId(1), 5, 6))
    }

    @Test
    fun a_changing_digest_cannot_trigger_back_to_back_pulls() {
        val s = SyncScheduler(clock)
        s.started(PeerId(1))
        s.finished(PeerId(1), ok = true, theirDigest = 5)
        assertFalse(s.shouldSync(PeerId(1), 7, 6))
        clock.advance(MeshTiming.SYNC_MIN_GAP_MILLIS)
        assertTrue(s.shouldSync(PeerId(1), 7, 6))
    }

    @Test
    fun scan_throttle_allows_four_starts_per_thirty_seconds() {
        val t = ScanThrottle(clock)
        repeat(4) { assertTrue(t.mayStart()) }
        assertFalse(t.mayStart())
        clock.advance(MeshTiming.SCAN_WINDOW_MILLIS)
        assertTrue(t.mayStart())
    }

    @Test
    fun scan_restart_due_after_25_minutes() {
        val t = ScanThrottle(clock)
        assertFalse(t.dueForRestart(startedAt = 0))
        clock.advance(MeshTiming.SCAN_RESTART_MILLIS)
        assertTrue(t.dueForRestart(startedAt = 0))
    }

    @Test
    fun peers_expire_and_rssi_is_smoothed() {
        val table = PeerTable(clock)
        table.heard(PeerId(1), rssi = -60, presence = null)
        table.heard(PeerId(1), rssi = -80, presence = null)
        assertEquals(-66, table.rssi(PeerId(1)))
        assertEquals(setOf(PeerId(1)), table.peers.value)
        clock.advance(MeshTiming.PEER_TIMEOUT_MILLIS)
        table.tick()
        assertEquals(emptySet(), table.peers.value)
        assertNull(table.rssi(PeerId(1)))
    }

    @Test
    fun presence_is_remembered_per_peer() {
        val table = PeerTable(clock)
        val p = PresenceAdvert(PeerId(1), 3, 99, ownAlertOpen = false)
        table.heard(PeerId(1), -50, p)
        assertEquals(p, table.presence(PeerId(1)))
    }

    private companion object {
        const val ONE_HOUR_MILLIS = 60 * 60_000L
    }
}
