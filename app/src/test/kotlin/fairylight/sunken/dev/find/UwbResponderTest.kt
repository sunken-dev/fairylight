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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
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
    }

    private class World(scope: TestScope, val port: FakePort?) {
        val openCalls = MutableStateFlow(setOf(OWN_CALL))
        val responder = UwbResponder(
            port = port,
            eventId = { EVENT },
            verify = { signed, signature -> signature.contentEquals(fakeSignature(signed)) },
            ownOpenCalls = openCalls,
            scope = scope.backgroundScope,
        )

        suspend fun ask(request: ByteArray): UwbAnswer? = UwbHandshake.parseAnswer(responder.answer(request))
    }

    private fun TestScope.world(port: FakePort? = FakePort()) = World(this, port)

    private fun request(alertId: MessageId = OWN_CALL, controller: ByteArray = FIRST_FINDER, signedFor: EventId = EVENT): ByteArray {
        val unsigned = UwbRequest(alertId, controller, channel = 9, preambleIndex = 11, sessionId = SESSION_ID, sessionKey = SESSION_KEY, signature = ByteArray(0))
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
        world.openCalls.value = emptySet()
        val afterTheCallEnded = world.ask(request())

        assertEquals(List(4) { UwbAnswer.Refused }, answers)
        assertEquals(UwbAnswer.Refused, afterTheCallEnded)
        assertTrue(world.port!!.sessions.isEmpty())
    }

    @Test
    fun a_second_finder_gets_busy_while_the_first_ranges() = runTest {
        val world = world()
        world.ask(request())
        runCurrent()

        val second = world.ask(request(controller = SECOND_FINDER))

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
    fun the_second_finder_is_accepted_once_the_first_stopped() = runTest {
        val world = world()
        world.ask(request())
        runCurrent()
        world.port!!.sessions.single().readings.close()
        runCurrent()

        val second = world.ask(request(controller = SECOND_FINDER))
        runCurrent()

        val session = world.port.sessions[1]
        assertEquals(UwbAnswer.Accepted(session.address), second)
        assertTrue(session.ranging)
        assertArrayEquals(SECOND_FINDER, session.params!!.peerAddress)
    }

    @Test
    fun ranging_stops_when_the_call_ends() = runTest {
        val world = world()
        world.ask(request())
        runCurrent()

        world.openCalls.value = emptySet()
        runCurrent()

        assertFalse(world.port!!.sessions.single().ranging)
        assertFalse(world.responder.beingFound.value)
    }

    @Test
    fun ranging_goes_on_while_the_call_stays_open_among_newer_calls() = runTest {
        val world = world()
        world.ask(request())
        runCurrent()

        world.openCalls.value = setOf(OWN_CALL, MessageId(43))
        runCurrent()

        assertTrue(world.port!!.sessions.single().ranging)
    }

    @Test
    fun ranging_stops_after_10_seconds_without_a_result_and_after_10_minutes() = runTest {
        val quiet = world()
        quiet.ask(request())
        runCurrent()
        val quietSession = quiet.port!!.sessions.single()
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
        val whileRanging = world.responder.beingFound.value

        world.port!!.sessions.single().readings.close()
        runCurrent()

        assertEquals(listOf(false, false, true, false), listOf(before, afterARefusal, whileRanging, world.responder.beingFound.value))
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
    fun the_own_open_calls_are_every_call_since_im_okay_now_while_one_is_open() {
        val open = GuestAlertState(
            phase = GuestPhase.COMING,
            alertId = MessageId(3),
            calls = listOf(OwnCall(MessageId(1), ByteArray(16)), OwnCall(MessageId(2), ByteArray(16))),
        )

        assertEquals(setOf(MessageId(1), MessageId(2), MessageId(3)), openCallsOf(open))
        assertEquals(emptySet<MessageId>(), openCallsOf(open.copy(phase = GuestPhase.IDLE)))
    }

    private companion object {
        val EVENT = EventId(7)
        val OWN_CALL = MessageId(42)
        val FIRST_FINDER = byteArrayOf(1, 2)
        val SECOND_FINDER = byteArrayOf(3, 4)
        const val SESSION_ID = 0x1234
        val SESSION_KEY = ByteArray(8) { it.toByte() }

        /** Stands in for the event's signature: only the exact signed bytes give the same digest. */
        fun fakeSignature(signed: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(signed)
    }
}
