package fairylight.core.ble

import fairylight.core.AlertReply
import fairylight.core.FakeClock
import fairylight.core.GuestAlert
import fairylight.core.InMemoryAir
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MessageId
import fairylight.core.PeerId
import fairylight.core.ReplyKind
import fairylight.core.WristNumber
import fairylight.core.envelope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SyncProtocolTest {
    private val clock = FakeClock()

    @Test
    fun request_round_trip_and_cap() {
        val ids = (1L..600L).map(::MessageId)
        val parsed = SyncProtocol.parseRequest(SyncProtocol.request(ids))!!
        assertEquals(MeshTiming.SYNC_MAX_IDS, parsed.size)
    }

    @Test
    fun malformed_request_is_rejected() {
        assertNull(SyncProtocol.parseRequest(byteArrayOf(0)))
        assertNull(SyncProtocol.parseRequest(byteArrayOf(0, 2, 1, 2, 3)))
        assertNull(SyncProtocol.parseRequest(byteArrayOf(0xFF.toByte(), 0xFF.toByte())))
    }

    @Test
    fun response_is_cut_at_max_bytes_and_parses_back() {
        val envs = (1..50).map { envelope(WristNumber(MessageId(it.toLong()), ByteArray(100))) }
        val bytes = SyncProtocol.response(envs, maxBytes = 1_000)
        assertTrue(bytes.size <= 1_000)
        val parsed = SyncProtocol.parseResponse(bytes)
        assertTrue(parsed.isNotEmpty() && parsed.size < 50)
        assertEquals(envs.take(parsed.size).map { it.id }, parsed.map { it.id })
    }

    @Test
    fun hostile_response_bytes_apply_nothing_and_never_throw() {
        assertEquals(emptyList(), SyncProtocol.parseResponse(byteArrayOf(0, 5, 0, 99, 1)))
        val random = Random(4)
        repeat(10_000) { SyncProtocol.parseResponse(random.nextBytes(random.nextInt(0, 300))) }
        repeat(10_000) { SyncProtocol.parseRequest(random.nextBytes(random.nextInt(0, 300))) }
    }

    @Test
    fun sync_brings_a_message_to_a_phone_that_never_heard_it() = runTest {
        val air = InMemoryAir()
        val a = MeshNode(PeerId(1), air.radioFor(PeerId(1)), MeshStore(clock), backgroundScope)
        val b = MeshNode(PeerId(2), air.radioFor(PeerId(2)), MeshStore(clock), backgroundScope)
        val atB = mutableListOf<fairylight.core.Envelope>()
        backgroundScope.launch { b.delivered.collect { atB += it } }
        runCurrent()
        val alert = a.send(GuestAlert(null), null)
        a.send(AlertReply(MessageId(5), ReplyKind.COMING, byteArrayOf(1)), null)
        runCurrent()
        assertNotEquals(a.digest.value, b.digest.value)

        b.applySync(a.answerSync(b.syncRequest()), from = PeerId(1))
        runCurrent()

        assertEquals(a.digest.value, b.digest.value)
        assertTrue(atB.any { it.id == alert.id })
        assertEquals(alert.id, atB.first().id, "urgent alert first")
    }

    @Test
    fun nothing_to_send_when_in_sync() = runTest {
        val air = InMemoryAir()
        val a = MeshNode(PeerId(1), air.radioFor(PeerId(1)), MeshStore(clock), backgroundScope)
        assertEquals(emptyList(), SyncProtocol.parseResponse(a.answerSync(a.syncRequest())))
    }
}
