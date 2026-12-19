package fairylight.sunken.dev.wifi

import fairylight.core.aware.AwareTiming
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PendingSendsTest {
    @Test
    fun pending_sends_resolve_by_id_and_time_out_false() = runTest {
        val sends = PendingSends()
        val (acked, ackedResult) = sends.next()
        val (failed, failedResult) = sends.next()
        val (silent, silentResult) = sends.next()

        val outcomes = listOf(
            async { sends.await(acked, ackedResult) },
            async { sends.await(failed, failedResult) },
            async { sends.await(silent, silentResult) },
        )
        runCurrent()
        sends.resolve(failed, ok = false)
        sends.resolve(acked, ok = true)
        runCurrent()
        val settledEarly = outcomes.take(2).map { it.isCompleted }
        advanceTimeBy(AwareTiming.SEND_TIMEOUT_MILLIS - 1)
        val silentBeforeTimeout = outcomes[2].isCompleted
        advanceTimeBy(1)
        runCurrent()

        assertEquals(3, setOf(acked, failed, silent).size)
        assertEquals(listOf(true, true), settledEarly)
        assertFalse(silentBeforeTimeout)
        assertEquals(listOf(true, false, false), outcomes.map { it.await() })
        assertEquals(AwareTiming.SEND_TIMEOUT_MILLIS, currentTime)
        assertEquals(0, sends.waiting)
    }

    @Test
    fun an_answer_after_the_timeout_changes_nothing() = runTest {
        val sends = PendingSends()
        val (late, lateResult) = sends.next()
        val timedOut = sends.await(late, lateResult)
        val (next, nextResult) = sends.next()

        sends.resolve(late, ok = true)

        assertFalse(timedOut)
        assertTrue(next != late)
        assertFalse(nextResult.isCompleted)
        assertEquals(1, sends.waiting)
        sends.resolve(next, ok = true)
        assertTrue(sends.await(next, nextResult))
    }
}
