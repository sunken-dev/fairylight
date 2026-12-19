package fairylight.sunken.dev.find

import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.find.UwbAnswer
import fairylight.core.find.UwbHandshake
import fairylight.core.find.UwbRequest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class UwbFinderTest {
    /** Ranges while its readings are collected; closing [readings] is the guest's phone leaving. */
    private class FakeController(override val address: ByteArray, override val azimuthSupported: Boolean) : UwbController {
        override val channel = 9
        override val preambleIndex = 11
        val readings = Channel<UwbReading>(Channel.UNLIMITED)
        var params: UwbRangingParams? = null
        var ranging = false

        override fun range(params: UwbRangingParams): Flow<UwbReading> = readings.receiveAsFlow()
            .onStart {
                this@FakeController.params = params
                ranging = true
            }
            .onCompletion { ranging = false }
    }

    private class FakePort(var available: Boolean = true, private val azimuth: Boolean = true) : UwbPort {
        val controllers = mutableListOf<FakeController>()

        override suspend fun controlee(): UwbControlee? = null

        override suspend fun controller(): UwbController? =
            if (available) FakeController(byteArrayOf(0x0A, controllers.size.toByte()), azimuth).also { controllers += it } else null
    }

    /** The guest's phone as the sync exchange reaches it: [answers] in turn, the last one repeated; null is no answer. */
    private class World(private val scope: TestScope, val port: FakePort?, vararg answers: UwbAnswer?) {
        private val queue = ArrayDeque(answers.toList())
        val sent = mutableListOf<Pair<PeerId, ByteArray>>()
        val sentAt = mutableListOf<Long>()
        val states = mutableListOf<UwbState>()

        /** How long an answer takes to come back. */
        var answerDelay = 0L
        val finder = UwbFinder(
            port = port,
            exchange = { peer, request ->
                sent += peer to request
                sentAt += scope.testScheduler.currentTime
                delay(answerDelay)
                val answer = if (queue.size > 1) queue.removeFirst() else queue.firstOrNull()
                answer?.let(UwbHandshake::answer)
            },
            sign = { request -> fakeSignature(UwbHandshake.signingBytes(EVENT, request)) },
            clock = MonotonicClock { scope.testScheduler.currentTime },
            random = Random(1),
        )

        /** Collects [UwbFinder.find] as the Find screen does while it is watched. */
        fun watch() = scope.backgroundScope.launch { finder.find(GUEST, CALL).collect { states += it } }

        var watching = watch()

        val requests: List<UwbRequest> get() = sent.map { UwbHandshake.parseRequest(it.second)!! }
        val controller: FakeController get() = port!!.controllers.last()
    }

    private fun TestScope.world(vararg answers: UwbAnswer?, port: FakePort? = FakePort()) = World(this, port, *answers)

    @Test
    fun an_accepted_handshake_ranges_and_reports_metres_and_angle() = runTest {
        val world = world(UwbAnswer.Accepted(GUEST_ADDRESS))
        runCurrent()

        world.controller.readings.send(UwbReading(metres = 3.2f, azimuthDegrees = -20f))
        runCurrent()

        val (peer, _) = world.sent.single()
        val request = world.requests.single()
        assertEquals(GUEST, peer)
        assertEquals(CALL, request.alertId)
        assertArrayEquals(world.controller.address, request.controllerAddress)
        assertEquals(9, request.channel)
        assertEquals(11, request.preambleIndex)
        assertArrayEquals(fakeSignature(UwbHandshake.signingBytes(EVENT, request)), request.signature)
        val params = world.controller.params!!
        assertEquals(request.sessionId, params.sessionId)
        assertArrayEquals(request.sessionKey, params.sessionKey)
        assertEquals(9, params.channel)
        assertEquals(11, params.preambleIndex)
        assertArrayEquals(GUEST_ADDRESS, params.peerAddress)
        assertEquals(UwbState.Ranging(3.2f, -20f), world.states.last())
    }

    @Test
    fun busy_retries_every_5_seconds_and_takes_over_once_accepted() = runTest {
        val world = world(UwbAnswer.Busy, UwbAnswer.Busy, UwbAnswer.Accepted(GUEST_ADDRESS))
        runCurrent()
        val busyFirst = world.states.toList()

        advanceTimeBy(UwbFinder.RETRY_MILLIS - 1)
        runCurrent()
        val sentBeforeFiveSeconds = world.sent.size
        advanceTimeBy(1)
        runCurrent()
        val sentAfterFiveSeconds = world.sent.size
        advanceTimeBy(UwbFinder.RETRY_MILLIS)
        runCurrent()
        world.controller.readings.send(UwbReading(metres = 7f, azimuthDegrees = 5f))
        runCurrent()

        assertEquals(listOf(UwbState.Busy), busyFirst)
        assertEquals(1, sentBeforeFiveSeconds)
        assertEquals(2, sentAfterFiveSeconds)
        assertEquals(3, world.sent.size)
        assertTrue(world.sent.all { it.second.contentEquals(world.sent.first().second) })
        assertEquals(UwbState.Ranging(7f, 5f), world.states.last())
        assertEquals(5_000L, UwbFinder.RETRY_MILLIS)
    }

    @Test
    fun refused_or_no_answer_is_unavailable() = runTest {
        val refused = world(UwbAnswer.Refused)
        val noAnswer = world(null)
        runCurrent()

        advanceTimeBy(10 * UwbFinder.RETRY_MILLIS)
        runCurrent()

        assertEquals(listOf<UwbState>(UwbState.Unavailable), refused.states)
        assertEquals(listOf(0L, 5_000L, 15_000L, 35_000L), refused.sentAt)
        assertFalse(refused.controller.ranging)
        assertTrue(noAnswer.states.isNotEmpty() && noAnswer.states.all { it == UwbState.Unavailable })
        assertFalse(noAnswer.controller.ranging)
    }

    @Test
    fun no_answer_is_asked_again_after_5_seconds_with_the_same_request() = runTest {
        val world = world(null, UwbAnswer.Accepted(GUEST_ADDRESS))
        runCurrent()
        val afterNoAnswer = world.states.toList()

        advanceTimeBy(UwbFinder.RETRY_MILLIS)
        runCurrent()

        assertEquals(listOf<UwbState>(UwbState.Unavailable), afterNoAnswer)
        assertEquals(2, world.sent.size)
        assertArrayEquals(world.sent[0].second, world.sent[1].second)
        assertTrue(world.controller.ranging)
    }

    @Test
    fun a_refusal_after_a_lost_answer_starts_again_with_a_fresh_request() = runTest {
        // The guest's phone may have accepted the first send and ended that session before the second got through.
        val world = world(null, UwbAnswer.Refused, UwbAnswer.Accepted(GUEST_ADDRESS))
        runCurrent()

        advanceTimeBy(UwbFinder.RETRY_MILLIS)
        runCurrent()

        val (first, again, fresh) = world.requests
        assertEquals(first, again)
        assertNotEquals(first.sessionId, fresh.sessionId)
        assertFalse(first.sessionKey.contentEquals(fresh.sessionKey))
        assertTrue(world.controller.ranging)
        assertEquals(fresh.sessionId, world.controller.params!!.sessionId)
    }

    @Test
    fun without_uwb_on_this_phone_nothing_is_sent() = runTest {
        val noUwb = world(UwbAnswer.Accepted(GUEST_ADDRESS), port = null)
        val uwbSwitchedOff = world(UwbAnswer.Accepted(GUEST_ADDRESS), port = FakePort(available = false))
        runCurrent()

        advanceTimeBy(10 * UwbFinder.RETRY_MILLIS)
        runCurrent()

        assertEquals(listOf<UwbState>(UwbState.Unavailable), noUwb.states)
        assertEquals(listOf<UwbState>(UwbState.Unavailable), uwbSwitchedOff.states)
        assertTrue(noUwb.sent.isEmpty())
        assertTrue(uwbSwitchedOff.sent.isEmpty())
    }

    @Test
    fun the_angle_is_used_only_when_this_phone_measures_it() = runTest {
        val world = world(UwbAnswer.Accepted(GUEST_ADDRESS), port = FakePort(azimuth = false))
        runCurrent()

        world.controller.readings.send(UwbReading(metres = 2f, azimuthDegrees = 30f))
        runCurrent()

        assertEquals(UwbState.Ranging(2f, null), world.states.last())
    }

    @Test
    fun when_the_guests_phone_stops_ranging_this_phone_drops_back_and_asks_again_with_a_fresh_request() = runTest {
        val world = world(UwbAnswer.Accepted(GUEST_ADDRESS), UwbAnswer.Refused)
        runCurrent()
        val first = world.controller
        first.readings.send(UwbReading(metres = 4f, azimuthDegrees = null))
        runCurrent()

        first.readings.close()
        runCurrent()
        val afterTheSession = world.states.last()
        advanceTimeBy(UwbFinder.RETRY_MILLIS)
        runCurrent()
        advanceTimeBy(10 * UwbFinder.RETRY_MILLIS)
        runCurrent()

        assertEquals(UwbState.Unavailable, afterTheSession)
        val (used, fresh) = world.requests
        assertNotEquals(used.sessionId, fresh.sessionId)
        assertFalse(used.sessionKey.contentEquals(fresh.sessionKey))
        assertEquals(listOf(0L, 5_000L, 10_000L, 20_000L, 40_000L), world.sentAt)
        assertEquals(UwbState.Unavailable, world.states.last())
    }

    @Test
    fun ranging_that_stays_quiet_for_10_seconds_stops_and_drops_back() = runTest {
        val world = world(UwbAnswer.Accepted(GUEST_ADDRESS), UwbAnswer.Refused)
        runCurrent()
        val session = world.controller
        session.readings.send(UwbReading(metres = 4f, azimuthDegrees = 10f))
        runCurrent()

        advanceTimeBy(UwbFinder.MAX_QUIET_MILLIS - 1)
        runCurrent()
        val rangingJustBeforeTheLimit = session.ranging
        advanceTimeBy(1)
        runCurrent()

        assertTrue(rangingJustBeforeTheLimit)
        assertFalse(session.ranging)
        assertEquals(UwbState.Unavailable, world.states.last())
        assertEquals(10_000L, UwbFinder.MAX_QUIET_MILLIS)
    }

    @Test
    fun after_2_seconds_without_a_reading_metres_and_angle_are_no_longer_shown_while_the_session_goes_on() = runTest {
        val world = world(UwbAnswer.Accepted(GUEST_ADDRESS))
        runCurrent()
        world.controller.readings.send(UwbReading(metres = 3f, azimuthDegrees = 10f))
        runCurrent()

        advanceTimeBy(UwbFinder.READING_SHOWN_MILLIS - 1)
        runCurrent()
        val justBeforeTheLimit = world.states.last()
        advanceTimeBy(1)
        runCurrent()
        val atTheLimit = world.states.last()
        val rangingAtTheLimit = world.controller.ranging
        world.controller.readings.send(UwbReading(metres = 2.5f, azimuthDegrees = 5f))
        runCurrent()

        assertEquals(UwbState.Ranging(3f, 10f), justBeforeTheLimit)
        assertEquals(UwbState.Ranging(metres = null, azimuthDegrees = null), atTheLimit)
        assertTrue(rangingAtTheLimit)
        assertEquals(UwbState.Ranging(2.5f, 5f), world.states.last())
        assertEquals(1, world.sent.size)
        assertEquals(2_000L, UwbFinder.READING_SHOWN_MILLIS)
    }

    @Test
    fun ranging_stops_when_the_find_is_no_longer_collected() = runTest {
        val world = world(UwbAnswer.Accepted(GUEST_ADDRESS))
        runCurrent()
        val rangingWhileWatched = world.controller.ranging

        world.watching.cancel()
        runCurrent()

        assertTrue(rangingWhileWatched)
        assertFalse(world.controller.ranging)
    }

    @Test
    fun a_busy_answer_right_after_this_phones_own_session_is_not_shown_as_another_finder() = runTest {
        // The guest's phone ranges on for up to 10 s after this phone stopped, and answers a new request with busy meanwhile.
        val world = world(UwbAnswer.Accepted(GUEST_ADDRESS), UwbAnswer.Busy)
        runCurrent()
        world.watching.cancel()
        runCurrent()
        val left = currentTime
        world.states.clear()

        world.watching = world.watch()
        runCurrent()
        advanceTimeBy(UwbFinder.MAX_QUIET_MILLIS + UwbFinder.RETRY_MILLIS - 1)
        runCurrent()
        val shownWhileWindingDown = world.states.toList()
        advanceTimeBy(1)
        runCurrent()

        val retry = UwbFinder.RETRY_MILLIS
        assertEquals(listOf(left, left + retry, left + 2 * retry, left + 3 * retry), world.sentAt.drop(1))
        assertFalse(UwbState.Busy in shownWhileWindingDown)
        assertEquals(UwbState.Unavailable, shownWhileWindingDown.last())
        assertEquals(UwbState.Busy, world.states.last())
    }

    @Test
    fun a_busy_answer_is_judged_by_when_its_request_was_sent_not_when_the_answer_came() = runTest {
        val world = world(UwbAnswer.Accepted(GUEST_ADDRESS), UwbAnswer.Busy)
        runCurrent()
        world.watching.cancel()
        runCurrent()
        world.states.clear()
        world.answerDelay = 7_000

        world.watching = world.watch()
        runCurrent()
        advanceTimeBy(20_000)
        runCurrent()
        val by20Seconds = world.states.toList()
        advanceTimeBy(12_000)
        runCurrent()

        // Sent at 12 s, within the 15 s after the own session, answered at 19 s.
        assertEquals(listOf(0L, 12_000L, 24_000L), world.sentAt.drop(1))
        assertFalse(UwbState.Busy in by20Seconds)
        assertEquals(UwbState.Busy, world.states.last())
    }

    @Test
    fun an_unanswered_request_counts_as_an_own_session_that_may_be_running() = runTest {
        // The guest's phone may have accepted it and lost the answer; then it ranges on for up to 10 s and answers busy.
        val world = world(null, UwbAnswer.Busy)
        runCurrent()

        advanceTimeBy(UwbFinder.MAX_QUIET_MILLIS + UwbFinder.RETRY_MILLIS - 1)
        runCurrent()
        val withinTheGrace = world.states.toList()
        advanceTimeBy(1)
        runCurrent()

        assertEquals(listOf(0L, 5_000L, 10_000L, 15_000L), world.sentAt)
        assertFalse(UwbState.Busy in withinTheGrace)
        assertEquals(UwbState.Busy, world.states.last())
    }

    @Test
    fun a_refusal_is_asked_again_afresh_after_a_pause_that_doubles_up_to_a_minute() = runTest {
        val world = world(UwbAnswer.Refused)

        advanceTimeBy(200_000)
        runCurrent()

        assertEquals(listOf(0L, 5_000L, 15_000L, 35_000L, 75_000L, 135_000L, 195_000L), world.sentAt)
        assertEquals(world.requests.size, world.requests.map { it.sessionId }.distinct().size)
        assertEquals(listOf<UwbState>(UwbState.Unavailable), world.states)
    }

    @Test
    fun a_phone_that_never_answers_is_asked_again_after_a_pause_that_doubles_up_to_a_minute() = runTest {
        val world = world(null)

        advanceTimeBy(200_000)
        runCurrent()

        assertEquals(listOf(0L, 5_000L, 15_000L, 35_000L, 75_000L, 135_000L, 195_000L), world.sentAt)
        assertTrue(world.sent.all { it.second.contentEquals(world.sent.first().second) })
    }

    @Test
    fun after_sessions_without_a_reading_the_pause_doubles_up_to_a_minute() = runTest {
        val world = world(UwbAnswer.Accepted(GUEST_ADDRESS))

        advanceTimeBy(5 * 60_000L)
        runCurrent()

        val pauses = world.sentAt.zipWithNext { a, b -> b - a - UwbFinder.MAX_QUIET_MILLIS }
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 40_000L, 60_000L, 60_000L), pauses.take(6))
    }

    @Test
    fun a_session_with_readings_resets_the_pause_to_5_seconds() = runTest {
        val world = world(UwbAnswer.Accepted(GUEST_ADDRESS))
        advanceTimeBy(35_000)
        runCurrent()
        world.controller.readings.send(UwbReading(metres = 3f, azimuthDegrees = null))
        runCurrent()

        advanceTimeBy(60_000)
        runCurrent()

        val pauses = world.sentAt.zipWithNext { a, b -> b - a - UwbFinder.MAX_QUIET_MILLIS }
        assertEquals(listOf(5_000L, 10_000L, 5_000L, 5_000L), pauses.take(4))
    }

    @Test
    fun a_call_is_ranged_for_at_most_10_minutes_in_total_across_sessions() = runTest {
        val world = world(UwbAnswer.Accepted(GUEST_ADDRESS))
        backgroundScope.launch {
            while (true) {
                world.port!!.controllers.lastOrNull()?.readings?.trySend(UwbReading(metres = 2f, azimuthDegrees = null))
                delay(1_000)
            }
        }
        runCurrent()
        advanceTimeBy(4 * 60_000L)
        world.controller.readings.close()
        runCurrent()
        val secondSessionAt = currentTime + UwbFinder.RETRY_MILLIS

        advanceTimeBy(UwbFinder.RETRY_MILLIS + 6 * 60_000L - 1)
        runCurrent()
        val rangingJustBeforeTheLimit = world.controller.ranging
        advanceTimeBy(1)
        runCurrent()
        val rangingAtTheLimit = world.controller.ranging
        advanceTimeBy(30 * 60_000L)
        world.watching.cancel()
        world.watching = world.watch()
        advanceTimeBy(30 * 60_000L)
        runCurrent()

        assertEquals(listOf(0L, secondSessionAt), world.sentAt)
        assertTrue(rangingJustBeforeTheLimit)
        assertFalse(rangingAtTheLimit)
        assertEquals(UwbState.Unavailable, world.states.last())
        assertEquals(10 * 60_000L, UwbFinder.MAX_RANGING_MILLIS)
    }

    @Test
    fun while_uwb_is_off_on_this_phone_it_is_tried_again_every_5_seconds() = runTest {
        val port = FakePort(available = false)
        val world = world(UwbAnswer.Accepted(GUEST_ADDRESS), port = port)
        runCurrent()
        val whileOff = world.states.toList()

        port.available = true
        advanceTimeBy(UwbFinder.RETRY_MILLIS)
        runCurrent()

        assertEquals(listOf<UwbState>(UwbState.Unavailable), whileOff)
        assertEquals(1, world.sent.size)
        assertTrue(world.controller.ranging)
    }

    private companion object {
        val EVENT = EventId(7)
        val CALL = MessageId(42)
        val GUEST = PeerId(5)
        val GUEST_ADDRESS = byteArrayOf(0x0C, 0x01)

        /** Stands in for the event's signature: only the exact signed bytes give the same digest. */
        fun fakeSignature(signed: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(signed)
    }
}
