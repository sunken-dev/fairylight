package fairylight.sunken.dev.ble

import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ble.MeshTiming
import fairylight.core.ble.SyncScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RadioLoopsTest {
    private val restart = 5_000L
    private val peer = PeerId(7)
    private var now = 0L
    private val scheduler = SyncScheduler(MonotonicClock { now })

    @Test
    fun a_failing_loop_starts_again_after_the_pause() = runTest {
        var runs = 0
        val failures = mutableListOf<String>()

        restartOnFailure(restart, { failures += it.javaClass.simpleName }) {
            runs++
            if (runs < 3) throw IllegalStateException("bluetooth went away")
        }

        assertEquals(3, runs)
        assertEquals(listOf("IllegalStateException", "IllegalStateException"), failures)
        assertEquals(2 * restart, testScheduler.currentTime)
    }

    @Test
    fun a_cancelled_loop_is_not_started_again() = runTest {
        var runs = 0
        val loop = launch { restartOnFailure(restart, {}) { runs++; awaitCancellation() } }
        runCurrent()

        loop.cancel()
        runCurrent()

        assertEquals(1, runs)
        assertTrue(loop.isCancelled)
    }

    @Test
    fun a_peer_is_not_pulled_twice_at_once() = runTest {
        val pulling = launch { scheduler.pullOnce(peer, theirDigest = 1, log = {}) { awaitCancellation() } }
        runCurrent()

        val again = scheduler.shouldSync(peer, theirDigest = 1, ourDigest = 2)

        assertFalse(again)
        pulling.cancel()
    }

    @Test
    fun a_cancelled_pull_still_lets_the_peer_be_pulled_again_later() = runTest {
        val pulling = launch { scheduler.pullOnce(peer, theirDigest = 1, log = {}) { awaitCancellation() } }
        runCurrent()

        pulling.cancel()
        runCurrent()
        now += MeshTiming.SYNC_BACKOFF_MAX_MILLIS

        assertTrue(scheduler.shouldSync(peer, theirDigest = 1, ourDigest = 2))
    }

    @Test
    fun a_cancelled_pull_ends_without_counting_as_an_error() = runTest {
        val logged = mutableListOf<String>()
        val pulling = launch { scheduler.pullOnce(peer, theirDigest = 1, log = logged::add) { awaitCancellation() } }
        runCurrent()

        pulling.cancel()
        runCurrent()

        assertEquals(emptyList<String>(), logged)
    }

    @Test
    fun a_failing_pull_is_logged_and_lets_the_peer_be_pulled_again_later() = runTest {
        val logged = mutableListOf<String>()

        val answered = scheduler.pullOnce(peer, theirDigest = 1, log = logged::add) { throw IllegalStateException("gatt") }
        now += MeshTiming.SYNC_BACKOFF_MAX_MILLIS

        assertFalse(answered)
        assertEquals(listOf("sync error: IllegalStateException"), logged)
        assertTrue(scheduler.shouldSync(peer, theirDigest = 1, ourDigest = 2))
    }

    @Test
    fun a_pull_without_an_answer_backs_off() = runTest {
        val answered = scheduler.pullOnce(peer, theirDigest = 1, log = {}) { null }

        val soon = scheduler.shouldSync(peer, theirDigest = 1, ourDigest = 2)

        assertFalse(answered)
        assertFalse(soon)
    }

    @Test
    fun an_answered_pull_counts_as_answered() = runTest {
        val answered = scheduler.pullOnce(peer, theirDigest = 1, log = {}) { true }

        assertTrue(answered)
    }
}
