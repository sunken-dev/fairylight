package fairylight.sunken.dev.find

import fairylight.core.EventId
import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.core.MessageId
import fairylight.core.OwnCall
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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

@OptIn(ExperimentalCoroutinesApi::class)
class UwbResponderTest {
    /** Ranges while its readings are collected; closing [readings] is the controller leaving. */
    private class FakeControlee(override val address: ByteArray) : UwbControlee {
        val readings = Channel<UwbReading>(Channel.UNLIMITED)
        var params: UwbRangingParams? = null
        var ranging = false

        override fun range(params: UwbRangingParams): Flow<UwbReading> = readings.receiveAsFlow()
            .onStart {
                this@FakeControlee.params = params
                ranging = true
            }
            .onCompletion { ranging = false }
    }

    private class FakePort(private val available: Boolean = true) : UwbPort {
        val sessions = mutableListOf<FakeControlee>()

        override suspend fun controlee(): UwbControlee? =
            if (available) FakeControlee(byteArrayOf(0x0C, sessions.size.toByte())).also { sessions += it } else null

        override suspend fun controller(): UwbController? = null
    }

    private class World(
        scope: TestScope,
        val port: FakePort?,
        event: EventId?,
        ownOpenCalls: (World) -> Set<MessageId>,
    ) {
        var openCalls = setOf(OWN_CALL)
        val responder = UwbResponder(
            port = port,
            eventId = { event },
            verify = { signed, signature -> signature.contentEquals(fakeSignature(signed)) },
            ownOpenCalls = { ownOpenCalls(this) },
            scope = scope.backgroundScope,
        )

        suspend fun ask(request: ByteArray): UwbAnswer? = UwbHandshake.parseAnswer(responder.answer(request))
    }

    private fun TestScope.world(
        port: FakePort? = FakePort(),
        event: EventId? = EVENT,
        ownOpenCalls: (World) -> Set<MessageId> = { it.openCalls },
    ) = World(this, port, event, ownOpenCalls)

    private fun request(
        alertId: MessageId = OWN_CALL,
        controller: ByteArray = FIRST_FINDER,
        signedFor: EventId = EVENT,
        sessionId: Int = SESSION_ID,
        sessionKey: ByteArray = SESSION_KEY,
    ): ByteArray {
        val unsigned = UwbRequest(alertId, controller, channel = 9, preambleIndex = 11, sessionId = sessionId, sessionKey = sessionKey, signature = ByteArray(0))
        return UwbHandshake.request(unsigned.copy(signature = fakeSignature(UwbHandshake.signingBytes(signedFor, unsigned))))
    }

    @Test
    fun a_signed_request_for_the_own_open_call_is_accepted_and_ranging_starts() = runTest {
        val world = world()

        val answer = world.ask(request())
        runCurrent()

        val session = world.port!!.sessions.single()
        assertEquals(UwbAnswer.Accepted(session.address), answer)
        assertTrue(session.ranging)
        val params = session.params!!
        assertEquals(SESSION_ID, params.sessionId)
        assertArrayEquals(SESSION_KEY, params.sessionKey)
        assertEquals(9, params.channel)
        assertEquals(11, params.preambleIndex)
        assertArrayEquals(FIRST_FINDER, params.peerAddress)
    }

    @Test
    fun a_request_with_a_bad_signature_or_another_call_is_refused_without_uwb() = runTest {
        val world = world()
        val genuine = UwbHandshake.parseRequest(request())!!
        val forged = genuine.copy(signature = genuine.signature.copyOf().also { it[0] = (it[0] + 1).toByte() })

        val answers = listOf(
            UwbHandshake.request(forged),
            request(signedFor = EventId(8)),
            request(alertId = MessageId(43)),
            byteArrayOf(UwbHandshake.FORMAT, 1, 2),
        ).map { world.ask(it) }
        world.openCalls = emptySet()
        val afterTheCallEnded = world.ask(request())

        assertEquals(List(4) { UwbAnswer.Refused }, answers)
        assertEquals(UwbAnswer.Refused, afterTheCallEnded)
        assertTrue(world.port!!.sessions.isEmpty())
    }

    @Test
    fun a_request_is_refused_while_the_phone_has_no_event() = runTest {
        val world = world(event = null)

        val answer = world.ask(request())

        assertEquals(UwbAnswer.Refused, answer)
        assertTrue(world.port!!.sessions.isEmpty())
    }

    @Test
    fun a_second_finder_gets_busy_while_the_first_ranges() = runTest {
        val world = world()
        world.ask(request())
        runCurrent()

        val second = world.ask(request(controller = SECOND_FINDER, sessionId = SESSION_ID + 1))

        assertEquals(UwbAnswer.Busy, second)
        assertEquals(1, world.port!!.sessions.size)
    }

    @Test
    fun a_forged_request_is_refused_not_busy_while_a_finder_ranges() = runTest {
        val world = world()
        world.ask(request())
        runCurrent()

        val forged = world.ask(request(signedFor = EventId(8), controller = SECOND_FINDER))

        assertEquals(UwbAnswer.Refused, forged)
    }

    @Test
    fun the_same_request_while_its_session_runs_gets_the_same_answer_again() = runTest {
        val world = world()
        val first = world.ask(request())
        runCurrent()

        val again = world.ask(request())
        runCurrent()

        assertEquals(first, again)
        assertTrue(again is UwbAnswer.Accepted)
        assertEquals(1, world.port!!.sessions.size)
        assertTrue(world.port.sessions.single().ranging)
    }

    @Test
    fun the_second_finder_is_accepted_once_the_first_stopped() = runTest {
        val world = world()
        world.ask(request())
        runCurrent()
        world.port!!.sessions.single().readings.close()
        runCurrent()

        val second = world.ask(request(controller = SECOND_FINDER, sessionId = SESSION_ID + 1))
        runCurrent()

        val session = world.port.sessions[1]
        assertEquals(UwbAnswer.Accepted(session.address), second)
        assertTrue(session.ranging)
        assertArrayEquals(SECOND_FINDER, session.params!!.peerAddress)
    }

    @Test
    fun a_used_request_is_refused_once_its_session_ended() = runTest {
        val world = world()
        world.ask(request())
        runCurrent()
        world.port!!.sessions.single().readings.close()
        runCurrent()

        val replayed = world.ask(request())
        world.ask(request(controller = SECOND_FINDER, sessionId = SESSION_ID + 1))
        runCurrent()
        val replayedWhileAnotherRanges = world.ask(request())

        assertEquals(UwbAnswer.Refused, replayed)
        assertEquals(UwbAnswer.Refused, replayedWhileAnotherRanges)
        assertEquals(2, world.port.sessions.size)
    }

    @Test
    fun a_used_request_stays_refused_after_its_call_stopped_being_findable_for_a_while() = runTest {
        val world = world()
        world.ask(request())
        runCurrent()
        world.port!!.sessions.single().readings.close()
        runCurrent()
        world.openCalls = setOf(OTHER_CALL)
        world.ask(request(alertId = OTHER_CALL, sessionId = SESSION_ID + 1))
        runCurrent()
        world.port.sessions.last().readings.close()
        runCurrent()

        world.openCalls = setOf(OWN_CALL, OTHER_CALL)
        val replayed = world.ask(request())

        assertEquals(UwbAnswer.Refused, replayed)
        assertEquals(2, world.port.sessions.size)
    }

    @Test
    fun the_last_64_used_requests_are_remembered() = runTest {
        val world = world()
        for (n in 0 until 65) {
            world.ask(request(sessionId = SESSION_ID + n))
            runCurrent()
            world.port!!.sessions.last().readings.close()
            runCurrent()
        }

        val secondReplayed = world.ask(request(sessionId = SESSION_ID + 1))
        val oldestReplayed = world.ask(request(sessionId = SESSION_ID))

        assertEquals(UwbAnswer.Refused, secondReplayed)
        assertTrue(oldestReplayed is UwbAnswer.Accepted)
    }

    @Test
    fun a_session_key_that_is_not_8_bytes_is_refused() = runTest {
        val world = world()

        val answers = listOf(ByteArray(7), ByteArray(16), ByteArray(0)).map { key -> world.ask(request(sessionKey = key)) }
        runCurrent()

        assertEquals(List(3) { UwbAnswer.Refused }, answers)
        assertTrue(world.port!!.sessions.isEmpty())
    }

    @Test
    fun a_coming_call_past_its_findable_window_is_refused() = runTest {
        val coming = GuestAlertState(phase = GuestPhase.COMING, alertId = OWN_CALL, comingAtMillis = 0)
        val world = world(ownOpenCalls = { findableCalls(coming, now = currentTime) })
        val whileFindable = world.ask(request())
        runCurrent()
        world.port!!.sessions.single().readings.close()

        advanceTimeBy(60 * 60_000L)
        val afterTheWindow = world.ask(request(controller = SECOND_FINDER, sessionId = SESSION_ID + 1))

        assertTrue(whileFindable is UwbAnswer.Accepted)
        assertEquals(UwbAnswer.Refused, afterTheWindow)
        assertEquals(1, world.port.sessions.size)
    }

    @Test
    fun ranging_stops_when_the_call_ends() = runTest {
        val world = world()
        world.ask(request())
        runCurrent()

        world.openCalls = emptySet()
        advanceTimeBy(UwbResponder.CALL_CHECK_MILLIS)
        runCurrent()

        assertFalse(world.port!!.sessions.single().ranging)
        assertFalse(world.responder.beingFound.value)
    }

    @Test
    fun ranging_goes_on_while_the_call_stays_open_among_newer_calls() = runTest {
        val world = world()
        world.ask(request())
        runCurrent()

        world.openCalls = setOf(OWN_CALL, MessageId(43))
        advanceTimeBy(2 * UwbResponder.CALL_CHECK_MILLIS)
        runCurrent()

        assertTrue(world.port!!.sessions.single().ranging)
    }

    @Test
    fun ranging_stops_after_10_seconds_when_no_reading_ever_comes() = runTest {
        val world = world()
        world.ask(request())
        runCurrent()
        val session = world.port!!.sessions.single()

        advanceTimeBy(UwbResponder.MAX_QUIET_MILLIS - 1)
        runCurrent()
        val rangingJustBeforeTheLimit = session.ranging
        advanceTimeBy(1)
        runCurrent()

        assertTrue(rangingJustBeforeTheLimit)
        assertFalse(session.ranging)
        assertFalse(world.responder.beingFound.value)
    }

    @Test
    fun ranging_stops_after_10_seconds_without_a_result_and_after_10_minutes() = runTest {
        val quiet = world()
        quiet.ask(request())
        runCurrent()
        val quietSession = quiet.port!!.sessions.single()
        advanceTimeBy(5_000)
        quietSession.readings.send(UwbReading(metres = 3f, azimuthDegrees = null))
        advanceTimeBy(UwbResponder.MAX_QUIET_MILLIS - 1)
        runCurrent()
        val rangingJustBeforeQuietLimit = quietSession.ranging
        advanceTimeBy(1)
        runCurrent()

        val talking = world()
        talking.ask(request())
        runCurrent()
        val talkingSession = talking.port!!.sessions.single()
        backgroundScope.launch {
            while (true) {
                talkingSession.readings.send(UwbReading(metres = 2f, azimuthDegrees = null))
                delay(UwbResponder.MAX_QUIET_MILLIS / 2)
            }
        }
        advanceTimeBy(UwbResponder.MAX_RANGING_MILLIS - 1)
        runCurrent()
        val rangingJustBeforeTimeLimit = talkingSession.ranging
        advanceTimeBy(1)
        runCurrent()

        assertTrue(rangingJustBeforeQuietLimit)
        assertFalse(quietSession.ranging)
        assertTrue(rangingJustBeforeTimeLimit)
        assertFalse(talkingSession.ranging)
        assertEquals(10_000L, UwbResponder.MAX_QUIET_MILLIS)
        assertEquals(10 * 60_000L, UwbResponder.MAX_RANGING_MILLIS)
    }

    @Test
    fun being_found_is_true_only_while_ranging() = runTest {
        val world = world()
        val before = world.responder.beingFound.value
        world.ask(request(alertId = MessageId(43)))
        val afterARefusal = world.responder.beingFound.value
        world.ask(request())
        runCurrent()
        val acceptedWithoutAReading = world.responder.beingFound.value
        val session = world.port!!.sessions.single()
        session.readings.send(UwbReading(metres = 4f, azimuthDegrees = null))
        runCurrent()
        val afterTheFirstReading = world.responder.beingFound.value

        session.readings.close()
        runCurrent()

        assertEquals(
            listOf(false, false, false, true, false),
            listOf(before, afterARefusal, acceptedWithoutAReading, afterTheFirstReading, world.responder.beingFound.value),
        )
    }

    @Test
    fun without_uwb_every_request_is_refused() = runTest {
        val noUwb = world(port = null)
        val uwbSwitchedOff = world(port = FakePort(available = false))

        val answers = listOf(noUwb.ask(request()), uwbSwitchedOff.ask(request()))
        runCurrent()

        assertEquals(listOf(UwbAnswer.Refused, UwbAnswer.Refused), answers)
        assertFalse(noUwb.responder.beingFound.value)
        assertFalse(uwbSwitchedOff.responder.beingFound.value)
    }

    @Test
    fun the_findable_calls_are_every_call_since_im_okay_now_while_the_phone_shows_its_call() {
        val calls = listOf(OwnCall(MessageId(1), ByteArray(16)), OwnCall(MessageId(2), ByteArray(16)))
        val sent = GuestAlertState(phase = GuestPhase.SENT, alertId = MessageId(3), calls = calls)
        val coming = sent.copy(phase = GuestPhase.COMING, comingAtMillis = 0)
        val all = setOf(MessageId(1), MessageId(2), MessageId(3))

        assertEquals(all, findableCalls(sent, now = 0))
        assertEquals(all, findableCalls(coming, now = 60_000))
        assertEquals(emptySet<MessageId>(), findableCalls(coming, now = 60 * 60_000L))
        assertEquals(emptySet<MessageId>(), findableCalls(sent.copy(phase = GuestPhase.IDLE), now = 0))
    }

    private companion object {
        val EVENT = EventId(7)
        val OWN_CALL = MessageId(42)
        val OTHER_CALL = MessageId(43)
        val FIRST_FINDER = byteArrayOf(1, 2)
        val SECOND_FINDER = byteArrayOf(3, 4)
        const val SESSION_ID = 0x1234
        val SESSION_KEY = ByteArray(8) { it.toByte() }

        /** Stands in for the event's signature: only the exact signed bytes give the same digest. */
        fun fakeSignature(signed: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(signed)
    }
}
