package fairylight.sunken.dev.ble

import fairylight.core.MessageId
import fairylight.core.ble.Framing
import fairylight.core.ble.MeshTiming
import fairylight.core.ble.SyncProtocol
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncServerSessionsTest {
    private val answer = ByteArray(300) { it.toByte() }
    private val request = SyncProtocol.request(listOf(MessageId(1), MessageId(2)), salt = 7)

    private class FakeLink : SyncServerLink<String> {
        val notified = mutableListOf<Pair<String, ByteArray>>()
        val disconnected = mutableListOf<String>()
        var canNotify = true

        override fun notify(peer: String, frame: ByteArray): Boolean {
            if (canNotify) notified += peer to frame
            return canNotify
        }

        override fun disconnect(peer: String) {
            disconnected += peer
        }

        fun framesTo(peer: String): List<ByteArray> = notified.filter { it.first == peer }.map { it.second }
    }

    private class World(scope: TestScope, answer: suspend (ByteArray) -> ByteArray) {
        val link = FakeLink()
        val logged = mutableListOf<String>()
        val sessions = SyncServerSessions(scope.backgroundScope, answer, link, logged::add)
    }

    private fun TestScope.world(answer: suspend (ByteArray) -> ByteArray = { this@SyncServerSessionsTest.answer }) = World(this, answer)

    private fun World.sendRequest(peer: String, bytes: ByteArray = request) {
        sessions.connected(peer)
        Framing.split(bytes, 20).forEach { sessions.requestFrame(peer, it) }
    }

    /** Confirms each notification as it starts, whichever peer it goes to, until no further one starts. */
    private fun TestScope.confirmAll(world: World) {
        runCurrent()
        var seen = 0
        while (world.link.notified.size > seen) {
            seen = world.link.notified.size
            world.sessions.notificationSent(world.link.notified.last().first, success = true)
            runCurrent()
        }
    }

    private fun reassembled(frames: List<ByteArray>): ByteArray? {
        val reassembler = Framing.Reassembler(MeshTiming.SYNC_MAX_RESPONSE_BYTES)
        return frames.map(reassembler::add).lastOrNull()
    }

    @Test
    fun a_complete_request_is_answered_with_the_whole_answer() = runTest {
        val world = world()
        world.sendRequest("A")

        confirmAll(world)

        assertArrayEquals(answer, reassembled(world.link.framesTo("A")))
    }

    @Test
    fun an_answer_that_takes_a_while_goes_out_once_it_is_ready() = runTest {
        val world = world {
            delay(1_000)
            answer
        }
        world.sendRequest("A")
        runCurrent()
        val sentEarly = world.link.notified.isNotEmpty()

        advanceTimeBy(1_000)
        confirmAll(world)

        assertFalse(sentEarly)
        assertArrayEquals(answer, reassembled(world.link.framesTo("A")))
    }

    @Test
    fun the_next_frame_waits_until_the_previous_notification_was_sent() = runTest {
        val world = world()
        world.sendRequest("A")

        runCurrent()

        assertEquals(1, world.link.notified.size)
    }

    @Test
    fun the_request_is_handed_to_the_answer_as_it_arrived() = runTest {
        var asked: ByteArray? = null
        val world = world { asked = it; answer }

        world.sendRequest("A")
        runCurrent()

        assertArrayEquals(request, asked)
    }

    @Test
    fun answer_frames_fill_the_negotiated_mtu() = runTest {
        val world = world()
        world.sessions.mtuChanged("A", 185)

        world.sendRequest("A")
        runCurrent()

        assertEquals(Framing.frameSize(185), world.link.notified.single().second.size)
    }

    @Test
    fun prepared_writes_are_refused() {
        val sessions = SyncServerSessions(TestScope(), { answer }, FakeLink(), {})

        val accepted = sessions.accepts(prepared = true, offset = 0, value = byteArrayOf(0, 0, 1))

        assertFalse(accepted)
    }

    @Test
    fun writes_at_an_offset_are_refused() {
        val sessions = SyncServerSessions(TestScope(), { answer }, FakeLink(), {})

        val accepted = sessions.accepts(prepared = false, offset = 1, value = byteArrayOf(0, 0, 1))

        assertFalse(accepted)
    }

    @Test
    fun writes_without_a_value_are_refused() {
        val sessions = SyncServerSessions(TestScope(), { answer }, FakeLink(), {})

        val accepted = sessions.accepts(prepared = false, offset = 0, value = null)

        assertFalse(accepted)
    }

    @Test
    fun a_whole_write_is_accepted() {
        val sessions = SyncServerSessions(TestScope(), { answer }, FakeLink(), {})

        val accepted = sessions.accepts(prepared = false, offset = 0, value = byteArrayOf(0, 0, 1))

        assertTrue(accepted)
    }

    @Test
    fun garbage_frames_are_not_answered() = runTest {
        val world = world()
        world.sessions.connected("A")

        listOf(byteArrayOf(), byteArrayOf(0), byteArrayOf(0, 5, 1, 9), byteArrayOf(0, 0, 7, 1), byteArrayOf(-1, -1, -1)).forEach {
            world.sessions.requestFrame("A", it)
        }
        runCurrent()

        assertTrue(world.link.notified.isEmpty())
    }

    @Test
    fun a_request_with_a_missing_frame_is_not_answered_but_the_next_whole_one_is() = runTest {
        val world = world()
        world.sessions.connected("A")
        val frames = Framing.split(request, 5)

        (frames - frames[1]).forEach { world.sessions.requestFrame("A", it) }
        runCurrent()
        val answeredBroken = world.link.notified.isNotEmpty()
        frames.forEach { world.sessions.requestFrame("A", it) }
        runCurrent()

        assertFalse(answeredBroken)
        assertEquals(1, world.link.notified.size)
    }

    /**
     * Old builds (v0.1.0, v0.2.0) send plain id lists of up to 4 KB; those longer than a current request
     * end here, by design: sync needs phones of the same build generation (spec, "Mixed builds").
     */
    @Test
    fun a_request_longer_than_any_current_sync_request_is_not_answered() = runTest {
        val world = world()

        world.sendRequest("A", ByteArray(SyncProtocol.MAX_REQUEST_BYTES + 1))
        runCurrent()

        assertTrue(world.link.notified.isEmpty())
    }

    @Test
    fun notifications_to_different_peers_never_overlap() = runTest {
        val world = world()
        world.sendRequest("A")
        world.sendRequest("B")

        runCurrent()

        assertEquals(listOf("A"), world.link.notified.map { it.first })
    }

    @Test
    fun a_fourth_peer_is_not_answered_while_three_answers_run() = runTest {
        val world = world()
        listOf("A", "B", "C").forEach { world.sendRequest(it) }
        runCurrent()

        world.sendRequest("D")
        confirmAll(world)

        assertEquals(listOf("A", "B", "C"), world.link.notified.map { it.first }.distinct())
    }

    @Test
    fun a_peer_asking_again_during_its_answer_gets_one_answer() = runTest {
        val world = world()
        world.sendRequest("A")
        runCurrent()

        Framing.split(request, 20).forEach { world.sessions.requestFrame("A", it) }
        confirmAll(world)

        assertEquals(Framing.split(answer, Framing.frameSize(23)).size, world.link.framesTo("A").size)
    }

    @Test
    fun a_disconnect_mid_answer_stops_it() = runTest {
        val world = world()
        world.sendRequest("A")
        runCurrent()

        world.sessions.disconnected("A")
        world.sessions.notificationSent("A", success = true)
        runCurrent()

        assertEquals(1, world.link.framesTo("A").size)
    }

    @Test
    fun a_disconnect_mid_answer_frees_its_slot() = runTest {
        val world = world()
        listOf("A", "B", "C").forEach { world.sendRequest(it) }
        runCurrent()
        world.sessions.disconnected("A")

        world.sendRequest("D")
        confirmAll(world)

        assertArrayEquals(answer, reassembled(world.link.framesTo("D")))
    }

    @Test
    fun a_peer_that_never_finishes_is_disconnected_when_its_time_is_up() = runTest {
        val world = world()
        world.sessions.connected("A")

        advanceTimeBy(SyncServerSessions.MAX_CONNECTION_MILLIS - 1)
        runCurrent()
        val disconnectedEarly = world.link.disconnected.isNotEmpty()
        advanceTimeBy(1)
        runCurrent()

        assertFalse(disconnectedEarly)
        assertEquals(listOf("A"), world.link.disconnected)
    }

    @Test
    fun a_peer_that_left_in_time_is_not_disconnected_later() = runTest {
        val world = world()
        world.sessions.connected("A")
        world.sessions.disconnected("A")

        advanceTimeBy(SyncServerSessions.MAX_CONNECTION_MILLIS + 1)
        runCurrent()

        assertTrue(world.link.disconnected.isEmpty())
    }

    @Test
    fun an_answer_never_confirmed_is_given_up_and_frees_its_slot() = runTest {
        val world = world()
        listOf("A", "B", "C").forEach { world.sendRequest(it) }
        runCurrent()

        advanceTimeBy(MeshTiming.SYNC_TIMEOUT_MILLIS + 1)
        world.sendRequest("D")
        runCurrent()

        assertEquals(1, world.link.framesTo("D").size)
        assertTrue(world.logged.contains("sync answer not delivered to a peer"))
    }

    @Test
    fun a_failed_notification_ends_the_answer() = runTest {
        val world = world()
        world.sendRequest("A")
        runCurrent()

        world.sessions.notificationSent("A", success = false)
        runCurrent()

        assertEquals(1, world.link.framesTo("A").size)
        assertTrue(world.logged.contains("sync answer not delivered to a peer"))
    }

    @Test
    fun a_notification_that_cannot_start_ends_the_answer() = runTest {
        val world = world()
        world.link.canNotify = false

        world.sendRequest("A")
        runCurrent()

        assertTrue(world.logged.contains("sync answer not delivered to a peer"))
    }

    @Test
    fun an_answer_that_fails_is_logged_and_frees_its_slot() = runTest {
        var storeBroken = true
        val world = world { if (storeBroken) throw IllegalStateException("broken store") else answer }
        listOf("A", "B", "C").forEach { world.sendRequest(it) }
        runCurrent()
        storeBroken = false

        world.sendRequest("D")
        runCurrent()

        assertTrue(world.logged.contains("sync answer failed: IllegalStateException"))
        assertEquals(1, world.link.framesTo("D").size)
    }

    @Test
    fun stop_ends_every_answer() = runTest {
        val world = world()
        world.sendRequest("A")
        runCurrent()

        world.sessions.stop()
        world.sessions.notificationSent("A", success = true)
        runCurrent()

        assertEquals(1, world.link.framesTo("A").size)
    }
}
