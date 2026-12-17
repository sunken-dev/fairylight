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
import fairylight.core.SyncResult
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SyncProtocolTest {
    private val clock = FakeClock()

    @Test
    fun request_recognises_every_id_it_lists() {
        val ids = List(MeshTiming.SYNC_MAX_IDS) { MessageId(Random(it).nextLong()) }

        val parsed = SyncProtocol.parseRequest(SyncProtocol.request(ids, salt = 42))!!

        assertTrue(ids.all(parsed::mightHold))
    }

    @Test
    fun a_full_request_stays_small() {
        val ids = (1L..600L).map(::MessageId)

        val bytes = SyncProtocol.request(ids, salt = 42)

        assertTrue(bytes.size <= SyncProtocol.MAX_REQUEST_BYTES)
        assertTrue(bytes.size < 700, "was ${bytes.size} bytes")
    }

    @Test
    fun a_full_request_mistakes_about_one_in_a_hundred_other_ids_for_held_ones() {
        val random = Random(7)
        val parsed = SyncProtocol.parseRequest(SyncProtocol.request(List(MeshTiming.SYNC_MAX_IDS) { MessageId(random.nextLong()) }, salt = 3))!!

        val mistaken = (1..100_000).count { parsed.mightHold(MessageId(random.nextLong())) }

        assertTrue(mistaken in 1..2_000, "$mistaken of 100 000")
    }

    @Test
    fun an_id_mistaken_for_a_held_one_is_seen_as_missing_by_a_later_request() {
        val held = List(MeshTiming.SYNC_MAX_IDS) { MessageId(Random(it).nextLong()) }
        val first = SyncProtocol.parseRequest(SyncProtocol.request(held, salt = 1))!!
        val hidden = generateSequence(1L) { it + 1 }.map(::MessageId).first { it !in held && first.mightHold(it) }

        val later = SyncProtocol.parseRequest(SyncProtocol.request(held, salt = 2))!!

        assertFalse(later.mightHold(hidden))
    }

    @Test
    fun an_empty_request_holds_nothing() {
        val parsed = SyncProtocol.parseRequest(SyncProtocol.request(emptyList(), salt = 9))!!

        assertFalse(parsed.mightHold(MessageId(1)))
    }

    @Test
    fun malformed_request_is_rejected() {
        assertNull(SyncProtocol.parseRequest(byteArrayOf()))
        assertNull(SyncProtocol.parseRequest(byteArrayOf(SyncProtocol.FORMAT, 1, 2, 3)))
        assertNull(SyncProtocol.parseRequest(byteArrayOf(9, 0, 0, 0, 0, 1)))
        assertNull(SyncProtocol.parseRequest(ByteArray(SyncProtocol.MAX_REQUEST_BYTES + 1).also { it[0] = SyncProtocol.FORMAT }))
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
        repeat(10_000) {
            val bytes = random.nextBytes(random.nextInt(0, 700))
            if (bytes.isNotEmpty() && random.nextBoolean()) bytes[0] = SyncProtocol.FORMAT
            SyncProtocol.parseRequest(bytes)?.mightHold(MessageId(random.nextLong()))
        }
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

    /** Seeded, so the salt of every sync request, and with it every chance mistake of its filter, is the same on each run. */
    private fun seeded(seed: Long) = java.security.SecureRandom.getInstance("SHA1PRNG").apply { setSeed(seed) }

    private fun node(id: Int, air: InMemoryAir, scope: kotlinx.coroutines.CoroutineScope, capacity: Int = 2_000) =
        MeshNode(PeerId(id), air.radioFor(PeerId(id)), MeshStore(clock, capacity = capacity), scope, seeded(id.toLong()))

    @Test
    fun large_stores_still_sync_the_one_missing_message() = runTest {
        val air = InMemoryAir()
        val a = node(1, air, backgroundScope)
        val b = node(2, air, backgroundScope)
        runCurrent()
        repeat(700) { a.send(AlertReply(MessageId(it.toLong()), ReplyKind.COMING, ByteArray(64)), null) }
        val everything = SyncProtocol.response(SyncProtocol.parseResponse(a.answerSync(SyncProtocol.request(emptyList(), salt = 1), maxBytes = 1_000_000)), 1_000_000)
        repeat(3) {
            b.applySync(everything, PeerId(1))
            clock.advance(60_000)
        }
        val x = a.send(WristNumber(MessageId(9), ByteArray(10)), null)
        runCurrent()
        val answer = SyncProtocol.parseResponse(a.answerSync(b.syncRequest()))
        assertEquals(listOf(x.id), answer.map { it.id })
    }

    @Test
    fun synced_messages_count_one_more_hop() = runTest {
        val air = InMemoryAir()
        val a = node(1, air, backgroundScope)
        val sent = a.send(GuestAlert(null), null)
        val answer = SyncProtocol.parseResponse(a.answerSync(SyncProtocol.request(emptyList(), salt = 1)))
        assertEquals(sent.hops + 1, answer.single().hops)
    }

    @Test
    fun sync_does_not_use_up_the_neighbours_alert_budget() = runTest {
        val air = InMemoryAir()
        val a = node(1, air, backgroundScope)
        val b = node(2, air, backgroundScope)
        val atB = mutableListOf<fairylight.core.Envelope>()
        backgroundScope.launch { b.delivered.collect { atB += it } }
        runCurrent()
        val alerts = (1..40).map { envelope(GuestAlert(null), origin = PeerId(100 + it)) }
        b.applySync(SyncProtocol.response(alerts), from = PeerId(1))
        runCurrent()
        assertEquals(40, atB.size)
        air.link(PeerId(1), PeerId(2))
        a.send(GuestAlert(null), null)
        runCurrent()
        assertEquals(41, atB.size, "a live alert from the same neighbour still gets through")
    }

    @Test
    fun sync_alerts_from_one_neighbour_are_still_budgeted() = runTest {
        val air = InMemoryAir()
        val b = node(2, air, backgroundScope)
        val flood = (1..200).map { envelope(GuestAlert(null), origin = PeerId(1000 + it)) }
        val accepted = b.applySync(SyncProtocol.response(flood, maxBytes = 1_000_000), from = PeerId(1))
        assertEquals(MeshTiming.SYNC_ALERTS_PER_MINUTE, accepted.newMessages)
    }

    @Test
    fun budget_blocked_messages_are_reported_so_the_backlog_keeps_being_pulled() = runTest {
        val air = InMemoryAir()
        val b = node(2, air, backgroundScope)
        val backlog = SyncProtocol.response((1..100).map { envelope(GuestAlert(null), origin = PeerId(1000 + it)) }, 1_000_000)
        val first = b.applySync(backlog, PeerId(1))
        assertEquals(SyncResult(newMessages = 60, overBudget = 40), first)
        val second = b.applySync(backlog, PeerId(1))
        assertEquals(SyncResult(newMessages = 0, overBudget = 40), second)
        assertTrue(second.worthPullingAgain)
        clock.advance(60_000)
        assertEquals(SyncResult(newMessages = 40, overBudget = 0), b.applySync(backlog, PeerId(1)))
        assertEquals(false, b.applySync(backlog, PeerId(1)).worthPullingAgain)
    }

    @Test
    fun resent_alert_is_stored_and_transmitted_again() = runTest {
        val air = InMemoryAir()
        val a = node(1, air, backgroundScope)
        val b = node(2, air, backgroundScope)
        val atB = mutableListOf<fairylight.core.Envelope>()
        backgroundScope.launch { b.delivered.collect { atB += it } }
        air.link(PeerId(1), PeerId(2))
        runCurrent()
        val restored = envelope(GuestAlert(null), origin = PeerId(1), id = MessageId(555))
        a.resend(restored)
        runCurrent()
        assertEquals(1, a.storedCount)
        assertEquals(listOf(MessageId(555)), atB.map { it.id })
    }

    @Test
    fun apply_sync_reports_how_many_messages_were_new() = runTest {
        val air = InMemoryAir()
        val b = node(2, air, backgroundScope)
        val response = SyncProtocol.response(listOf(envelope(GuestAlert(null))))
        assertEquals(1, b.applySync(response, PeerId(1)).newMessages)
        assertEquals(0, b.applySync(response, PeerId(1)).newMessages)
    }

    @Test
    fun unknown_envelopes_are_skipped_not_fatal() {
        val good = fairylight.core.wire.EnvelopeCodec.encode(envelope(GuestAlert(null)))
        val unknown = good.copyOf().also { it[0] = 9 }
        val bytes = java.nio.ByteBuffer.allocate(2 + 2 + unknown.size + 2 + good.size)
            .putShort(2).putShort(unknown.size.toShort()).put(unknown).putShort(good.size.toShort()).put(good).array()
        assertEquals(1, SyncProtocol.parseResponse(bytes).size)
    }

    @Test
    fun envelope_too_large_to_encode_is_skipped() {
        val huge = envelope(WristNumber(MessageId(1), ByteArray(2_000)))
        val small = envelope(GuestAlert(null))
        assertEquals(listOf(small.id), SyncProtocol.parseResponse(SyncProtocol.response(listOf(huge, small))).map { it.id })
    }

    @Test
    fun nothing_to_send_when_in_sync() = runTest {
        val air = InMemoryAir()
        val a = MeshNode(PeerId(1), air.radioFor(PeerId(1)), MeshStore(clock), backgroundScope)
        assertEquals(emptyList(), SyncProtocol.parseResponse(a.answerSync(a.syncRequest())))
    }
}
