package fairylight.sunken.dev.ble

import fairylight.core.MessageId
import fairylight.core.ble.Framing
import fairylight.core.ble.MeshTiming
import fairylight.core.ble.SyncProtocol
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SyncPullTest {
    private val answer = ByteArray(1_000) { it.toByte() }
    private val request = SyncProtocol.request(List(MeshTiming.SYNC_MAX_IDS) { MessageId(it.toLong()) }, salt = 7)

    private enum class Step { MTU, SERVICES, ANSWERS, WRITE, ANSWER }

    /** A peer that answers every call as a working phone would, unless told otherwise. */
    private class FakePeer(private val answer: ByteArray) : SyncPullLink {
        val events = Channel<SyncPullEvent>(Channel.UNLIMITED)
        var grantedMtu: Int? = 185
        var mtuStarts = true
        var servicesFound = true
        var offersSync = true
        var writesSucceed = true
        var answers = true
        var disconnectAt: Step? = null
        var fastConnection = false
        val written = mutableListOf<Pair<ByteArray, Boolean>>()

        private fun reply(step: Step, event: SyncPullEvent) {
            events.trySend(if (disconnectAt == step) SyncPullEvent.Connection(false) else event)
        }

        override fun requestFastConnection() {
            fastConnection = true
        }

        override fun requestMtu(mtu: Int): Boolean {
            if (mtuStarts) reply(Step.MTU, SyncPullEvent.Mtu(grantedMtu))
            return mtuStarts
        }

        override fun discoverServices(): Boolean {
            reply(Step.SERVICES, SyncPullEvent.Services(servicesFound))
            return true
        }

        override fun findSync(): Boolean = offersSync

        override fun enableAnswers(): Boolean {
            reply(Step.ANSWERS, SyncPullEvent.Written(true))
            return true
        }

        override fun writeRequest(frame: ByteArray, confirmed: Boolean): Boolean {
            written += frame to confirmed
            reply(Step.WRITE, SyncPullEvent.Written(writesSucceed))
            if (confirmed && answers) {
                if (disconnectAt == Step.ANSWER) {
                    events.trySend(SyncPullEvent.Connection(false))
                } else {
                    Framing.split(answer, 100).forEach { events.trySend(SyncPullEvent.Frame(it)) }
                }
            }
            return true
        }

        fun connect() {
            events.trySend(SyncPullEvent.Connection(true))
        }
    }

    private fun connectedPeer() = FakePeer(answer).apply { connect() }

    @Test
    fun a_working_peer_returns_its_whole_answer() = runTest {
        val peer = connectedPeer()

        val pulled = SyncPull(peer, peer.events).run(request)

        assertArrayEquals(answer, pulled)
    }

    @Test
    fun the_pull_asks_for_the_fastest_connection() = runTest {
        val peer = connectedPeer()

        SyncPull(peer, peer.events).run(request)

        assertTrue(peer.fastConnection)
    }

    @Test
    fun only_the_last_request_frame_is_confirmed() = runTest {
        val peer = connectedPeer()

        SyncPull(peer, peer.events).run(request)

        assertEquals(List(peer.written.size) { it == peer.written.lastIndex }, peer.written.map { it.second })
    }

    @Test
    fun request_frames_fill_the_negotiated_mtu_and_carry_the_whole_request() = runTest {
        val peer = connectedPeer()

        SyncPull(peer, peer.events).run(request)

        val reassembler = Framing.Reassembler(SyncProtocol.MAX_REQUEST_BYTES)
        assertEquals(Framing.frameSize(185), peer.written.first().first.size)
        assertArrayEquals(request, peer.written.map { reassembler.add(it.first) }.last())
    }

    @Test
    fun a_failed_mtu_negotiation_falls_back_to_the_smallest_frames() = runTest {
        val peer = connectedPeer().apply { grantedMtu = null }

        val pulled = SyncPull(peer, peer.events).run(request)

        assertEquals(Framing.frameSize(23), peer.written.first().first.size)
        assertArrayEquals(answer, pulled)
    }

    @Test
    fun an_mtu_request_that_cannot_start_falls_back_to_the_smallest_frames() = runTest {
        val peer = connectedPeer().apply { mtuStarts = false }

        val pulled = SyncPull(peer, peer.events).run(request)

        assertEquals(Framing.frameSize(23), peer.written.first().first.size)
        assertArrayEquals(answer, pulled)
    }

    @Test
    fun a_disconnect_at_any_step_ends_the_pull_without_an_answer() = runTest {
        val pulled = Step.entries.associateWith { step ->
            val peer = connectedPeer().apply { disconnectAt = step }
            SyncPull(peer, peer.events).run(request)
        }

        assertEquals(Step.entries.associateWith { null }, pulled)
    }

    @Test
    fun a_refused_connection_gives_no_answer() = runTest {
        val peer = FakePeer(answer).apply { events.trySend(SyncPullEvent.Connection(false)) }

        val pulled = SyncPull(peer, peer.events).run(request)

        assertNull(pulled)
    }

    @Test
    fun a_connection_that_never_comes_up_is_given_up_after_the_connect_timeout() = runTest {
        val peer = FakePeer(answer)

        val pulled = SyncPull(peer, peer.events).run(request)

        assertNull(pulled)
        assertEquals(MeshTiming.GATT_CONNECT_TIMEOUT_MILLIS, testScheduler.currentTime)
    }

    @Test
    fun a_failed_service_discovery_gives_no_answer() = runTest {
        val peer = connectedPeer().apply { servicesFound = false }

        val pulled = SyncPull(peer, peer.events).run(request)

        assertNull(pulled)
    }

    @Test
    fun a_phone_without_fairylight_sync_gives_no_answer() = runTest {
        val peer = connectedPeer().apply { offersSync = false }

        val pulled = SyncPull(peer, peer.events).run(request)

        assertNull(pulled)
    }

    @Test
    fun a_refused_request_write_ends_the_pull() = runTest {
        val peer = connectedPeer().apply { writesSucceed = false }

        val pulled = SyncPull(peer, peer.events).run(request)

        assertNull(pulled)
        assertEquals(1, peer.written.size)
    }

    @Test
    fun a_peer_that_never_answers_is_given_up_after_the_sync_timeout() = runTest {
        val peer = connectedPeer().apply { answers = false }

        val pulled = SyncPull(peer, peer.events).run(request)

        assertNull(pulled)
        assertEquals(MeshTiming.SYNC_TIMEOUT_MILLIS, testScheduler.currentTime)
    }

    @Test
    fun an_answer_larger_than_allowed_is_dropped() = runTest {
        val peer = connectedPeer()

        val pulled = SyncPull(peer, peer.events).run(request, maxAnswerBytes = answer.size - 1)

        assertNull(pulled)
    }
}
