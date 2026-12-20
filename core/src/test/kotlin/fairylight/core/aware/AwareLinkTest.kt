package fairylight.core.aware

import fairylight.core.AlertReply
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.Received
import fairylight.core.ReplyKind
import fairylight.core.TeamPayload
import fairylight.core.ZoneId
import fairylight.core.ble.Adverts
import fairylight.core.ble.PresenceAdvert
import fairylight.core.ble.eventTag
import fairylight.core.envelope
import fairylight.core.wire.EnvelopeCodec
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.io.IOException
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AwareLinkTest {
    private class Phone(val id: Int, var event: EventId?) {
        lateinit var port: FakeAwareAir.Port
        lateinit var link: AwareLink<FakeAwareAir.Handle>
        lateinit var node: MeshNode
        var alertOpen = false
        var zone: ZoneId? = null
        val got = mutableListOf<Envelope>()
        val logs = mutableListOf<String>()
        val address get() = port.address

        suspend fun say(size: Int = 8): Envelope = node.send(TeamPayload(1, ByteArray(size) { it.toByte() }), event)

        /** An urgent message (a reply to a call, its signature [size] bytes), which goes out by push. */
        suspend fun sayUrgently(size: Int = 8): Envelope =
            node.send(AlertReply(MessageId(id.toLong()), ReplyKind.RECEIVED, ByteArray(size) { it.toByte() }), event)
    }

    private fun TestScope.clock() = MonotonicClock { testScheduler.currentTime }

    /** Phones with a publish and a subscribe session each, as on Android. */
    private fun TestScope.air(seed: Int = 1) = FakeAwareAir(backgroundScope, clock(), seed, twoSessions = true)

    /** A phone with its own mesh node on a Wi-Fi link; port addresses differ from peer ids on purpose. */
    private fun TestScope.phone(
        air: FakeAwareAir,
        id: Int,
        event: EventId? = EVENT,
        maxMessageBytes: Int = 255,
        maxPushBytes: Int = AwareTiming.MAX_PUSH_BYTES,
    ): Phone {
        val phone = Phone(id, event)
        phone.port = air.port(ADDRESS_OFFSET + id, maxMessageBytes)
        phone.link = AwareLink(
            clock(),
            backgroundScope,
            phone.port,
            ownEvent = { phone.event },
            ownAlertOpen = { phone.alertOpen },
            anchorZone = { phone.zone },
            log = { phone.logs += it },
            maxPushBytes = maxPushBytes,
            random = Random(id),
        )
        phone.node = MeshNode(PeerId(id), phone.link, MeshStore(clock()), backgroundScope)
        phone.link.attach(phone.node)
        backgroundScope.launch { phone.node.delivered.collect { phone.got += it } }
        phone.link.start()
        return phone
    }

    private fun link(air: FakeAwareAir, a: Phone, b: Phone) = air.link(a.address, b.address)

    private fun TestScope.advanceTo(at: Long) = advanceTimeBy(at - testScheduler.currentTime)

    private fun FakeAwareAir.delivered(from: Phone, to: Phone) =
        transmissions.filter { it.from == from.address && it.to == to.address && it.delivered }

    private fun FakeAwareAir.frames(from: Phone, to: Phone, kind: FrameKind) =
        delivered(from, to).mapNotNull { it.frame }.filter { it.kind == kind }

    /** Ids of the envelopes pushed in one frame each (the small test messages). */
    private fun FakeAwareAir.pushedIds(from: Phone, to: Phone): List<MessageId> =
        frames(from, to, FrameKind.PUSH).filter { it.seq == 0 && it.last }.mapNotNull { EnvelopeCodec.decode(it.data)?.id }

    private fun Phone.ids() = got.map { it.id }

    /** When [to] last heard [from] at all: a delivered message or a discovery. */
    private fun FakeAwareAir.lastHeard(from: Phone, to: Phone): Long = maxOf(
        delivered(from, to).maxOfOrNull { it.at } ?: 0L,
        discoveries.filter { it.from == from.address && it.to == to.address }.maxOf { it.at },
    )

    private fun presenceFrame(peer: PeerId, event: EventId?, digest: Int): ByteArray =
        AwareFrames.split(FrameKind.PRESENCE, 0, Adverts.encode(PresenceAdvert(peer, eventTag(event), digest, ownAlertOpen = false)), 255).single()

    private fun pushFrames(transfer: Int, envelope: Envelope): List<ByteArray> =
        AwareFrames.split(FrameKind.PUSH, transfer, EnvelopeCodec.encode(envelope), 255)

    /** From phone 1 with the last hop used up, so no phone sends it on and each arrives once. */
    private fun unrelayed(body: TeamPayload) = envelope(body, origin = PeerId(1), hops = MAX_HOPS)

    private fun TestScope.heardFrom(phone: Phone, peer: PeerId): MutableList<MessageId> {
        val heard = mutableListOf<MessageId>()
        backgroundScope.launch { phone.link.incoming.collect { if (it.from == peer) heard += it.envelope.id } }
        return heard
    }

    @Test
    fun a_message_sent_on_one_phone_reaches_a_wifi_neighbour_by_push() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)
        assertEquals(setOf(PeerId(2)), a.link.peers.value)
        assertEquals(setOf(PeerId(1)), b.link.peers.value)

        val sent = a.sayUrgently()
        advanceTimeBy(500)

        assertEquals(listOf(sent.id), b.ids())
        assertEquals(listOf(sent.id), air.pushedIds(a, b))
    }

    @Test
    fun every_frame_heard_is_counted() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)

        a.sayUrgently()
        advanceTimeBy(500)

        val heard = air.transmissions.count { it.to == b.address && it.delivered && it.frame != null }
        assertTrue(heard > 0)
        assertEquals(heard, b.link.stats.value.framesReceived)
    }

    @Test
    fun a_message_that_is_not_urgent_is_pulled_at_once_instead_of_pushed() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)

        val sent = a.say()
        advanceTimeBy(3_500)

        assertEquals(listOf(sent.id), b.ids())
        assertTrue(air.frames(a, b, FrameKind.PUSH).isEmpty())
        assertTrue(air.frames(b, a, FrameKind.REQUEST).isNotEmpty())
    }

    @Test
    fun a_message_sent_before_two_phones_meet_arrives_within_a_second_even_when_one_finds_the_other_later() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        val sent = b.say()
        advanceTo(1_500)
        val metAt = testScheduler.currentTime

        air.link(a.address, b.address, discovered = false)
        air.discover(from = b.address, to = a.address)
        runCurrent()
        advanceTimeBy(50)
        air.discover(from = a.address, to = b.address)
        advanceTo(metAt + 1_000)

        assertEquals(listOf(sent.id), a.ids())
    }

    @Test
    fun a_presence_lost_on_a_new_handle_is_sent_there_again_until_one_gets_through() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        advanceTo(1_500)
        val metAt = testScheduler.currentTime

        air.link(a.address, b.address, discovered = false)
        air.discover(from = b.address, to = a.address)
        runCurrent()
        advanceTimeBy(50)
        // Every attempt of the presence b sends through the handle it now finds a under is lost.
        var lost = 0
        air.blocks = { from, _, frame ->
            (from == b.address && frame?.kind == FrameKind.PRESENCE && lost < AwareTiming.SEND_ATTEMPTS).also { if (it) lost++ }
        }
        air.discover(from = a.address, to = b.address)
        advanceTo(metAt + 50 + AwareTiming.PRESENCE_RETRY_MILLIS + 1_000)
        // b pushes through that handle. a takes it at once only if a presence of b got through there
        // by now, not first with the presence b's next tick sends because its digest changed.
        val call = b.sayUrgently()
        advanceTimeBy(100)

        assertEquals(AwareTiming.SEND_ATTEMPTS, lost)
        assertTrue(call.id in a.ids())
    }

    @Test
    fun a_handle_no_presence_got_through_on_is_tried_again_only_every_5_seconds() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        advanceTo(1_500)
        air.link(a.address, b.address, discovered = false)
        air.discover(from = b.address, to = a.address)
        runCurrent()
        advanceTimeBy(50)
        // b's presences to a are lost for 12 seconds from when b finds a on a new handle.
        val lossEnds = testScheduler.currentTime + 12_000
        air.blocks = { from, _, frame -> from == b.address && frame?.kind == FrameKind.PRESENCE && testScheduler.currentTime < lossEnds }
        air.discover(from = a.address, to = b.address)
        advanceTo(lossEnds + 6_000)

        val tries = air.transmissions.filter { it.from == b.address && it.to == a.address && it.frame?.kind == FrameKind.PRESENCE }
        // At once, then twice 5 seconds apart within the loss, each with every attempt lost.
        assertEquals(3 * AwareTiming.SEND_ATTEMPTS, tries.count { !it.delivered }, "tries at " + tries.map { it.at to it.delivered })
        assertTrue(tries.any { it.delivered && it.at >= lossEnds }, "tries at " + tries.map { it.at to it.delivered })
    }

    @Test
    fun a_neighbour_heard_on_a_new_handle_is_told_this_phones_presence_there_at_once() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)

        air.inject(to = a.address, from = 555, presenceFrame(PeerId(2), EVENT, b.node.digest.value))
        advanceTimeBy(100)

        assertTrue(air.transmissions.any { it.from == a.address && it.to == 555 && it.frame?.kind == FrameKind.PRESENCE })
    }

    @Test
    fun frames_from_a_handle_no_neighbour_has_yet_count_once_its_presence_arrives() = runTest {
        val air = air()
        val a = phone(air, 1)
        val heard = heardFrom(a, PeerId(7))
        runCurrent()
        val pushed = envelope(TeamPayload(1, byteArrayOf(1)), origin = PeerId(7), hops = MAX_HOPS)

        air.inject(to = a.address, from = 700, pushFrames(5, pushed).single())
        runCurrent()
        val beforePresence = heard.toList()
        air.inject(to = a.address, from = 700, presenceFrame(PeerId(7), EVENT, 0))
        runCurrent()

        assertEquals(emptyList<MessageId>(), beforePresence)
        assertEquals(listOf(pushed.id), heard)
        assertEquals(2, a.link.stats.value.framesReceived)
    }

    @Test
    fun only_the_newest_16_frames_from_an_unknown_handle_are_kept() = runTest {
        val air = air()
        val a = phone(air, 1)
        val heard = heardFrom(a, PeerId(7))
        runCurrent()
        val pushed = List(20) { envelope(TeamPayload(1, byteArrayOf(it.toByte())), origin = PeerId(7), hops = MAX_HOPS) }

        pushed.forEachIndexed { i, env -> air.inject(to = a.address, from = 700, pushFrames(10 + i, env).single()) }
        runCurrent()
        air.inject(to = a.address, from = 700, presenceFrame(PeerId(7), EVENT, 0))
        runCurrent()

        assertEquals(pushed.takeLast(16).map { it.id }, heard)
    }

    @Test
    fun frames_from_an_unknown_handle_are_kept_only_briefly() = runTest {
        val air = air()
        val a = phone(air, 1)
        val heard = heardFrom(a, PeerId(7))
        runCurrent()
        val pushed = envelope(TeamPayload(1, byteArrayOf(1)), origin = PeerId(7), hops = MAX_HOPS)

        air.inject(to = a.address, from = 700, pushFrames(5, pushed).single())
        advanceTimeBy(10_000)
        air.inject(to = a.address, from = 700, presenceFrame(PeerId(7), EVENT, 0))
        runCurrent()

        assertEquals(setOf(PeerId(7)), a.link.peers.value)
        assertTrue(heard.isEmpty())
    }

    @Test
    fun phones_that_meet_catch_up_by_pull_when_digests_differ() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        val fromA = a.say()
        val fromB = b.say()
        advanceTimeBy(5_000)
        assertTrue(a.ids().isEmpty() && b.ids().isEmpty())

        link(air, a, b)
        advanceTimeBy(30_000)

        assertEquals(listOf(fromB.id), a.ids())
        assertEquals(listOf(fromA.id), b.ids())
        assertFalse(fromB.id in air.pushedIds(b, a))
        assertFalse(fromA.id in air.pushedIds(a, b))
        assertTrue(air.frames(a, b, FrameKind.REQUEST).isNotEmpty())
        assertTrue(air.frames(b, a, FrameKind.RESPONSE).isNotEmpty())
    }

    @Test
    fun a_phone_of_another_event_is_never_a_neighbour() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2, event = OTHER_EVENT)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(1_000)
        val foreignPresence = Adverts.encode(PresenceAdvert(PeerId(2), eventTag(OTHER_EVENT), 7, ownAlertOpen = false))
        air.inject(to = a.address, from = b.address, AwareFrames.split(FrameKind.PRESENCE, 0, foreignPresence, 255).single())
        val foreignPush = EnvelopeCodec.encode(envelope(TeamPayload(1, byteArrayOf(1)), origin = PeerId(2), eventId = OTHER_EVENT))
        air.inject(to = a.address, from = b.address, AwareFrames.split(FrameKind.PUSH, 9, foreignPush, 255).single())
        advanceTimeBy(30_000)

        a.say()
        b.say()
        advanceTimeBy(60_000)

        assertEquals(emptySet(), a.link.peers.value)
        assertEquals(emptySet(), b.link.peers.value)
        assertTrue(air.transmissions.isEmpty())
        assertTrue(a.got.isEmpty())
        assertTrue(b.got.isEmpty())
    }

    @Test
    fun a_phone_without_event_publishes_nothing() = runTest {
        val air = air()
        val a = phone(air, 1, event = null)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(30_000)
        a.say()
        advanceTimeBy(30_000)

        assertEquals(0, a.port.publishes)
        assertNull(a.port.serviceInfo)
        assertTrue(air.transmissions.none { it.from == a.address })
        assertEquals(emptySet(), a.link.peers.value)
        assertEquals(emptySet(), b.link.peers.value)

        a.event = EVENT
        advanceTimeBy(2_000)
        assertEquals(setOf(PeerId(2)), a.link.peers.value)

        a.event = null
        advanceTimeBy(2_000)
        assertNull(a.port.serviceInfo)
        assertEquals(1, a.port.stops)
        assertEquals(emptySet(), a.link.peers.value)
    }

    @Test
    fun a_neighbour_leaves_after_60_seconds_of_silence() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(15_000)
        assertEquals(setOf(PeerId(2)), a.link.peers.value)

        air.unlink(a.address, b.address)
        val lastHeard = air.lastHeard(b, a)

        advanceTo(lastHeard + 59_000)
        assertEquals(setOf(PeerId(2)), a.link.peers.value)
        advanceTo(lastHeard + 61_000)
        assertEquals(emptySet(), a.link.peers.value)
        assertEquals(0, a.link.stats.value.neighbours)
    }

    @Test
    fun a_lost_frame_is_resent_up_to_three_times_then_the_transfer_is_dropped() = runTest {
        val air = air()
        val a = phone(air, 1, maxMessageBytes = 40)
        val b = phone(air, 2, maxMessageBytes = 40)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)
        var lost: Int? = null
        air.blocks = { from, _, frame ->
            from == a.address && frame?.kind == FrameKind.PUSH && frame.seq == 1 && (lost ?: frame.transfer.also { lost = it }) == frame.transfer
        }

        a.sayUrgently(size = 100)
        advanceTimeBy(500)

        val tries = air.transmissions.filter { it.from == a.address && it.frame?.kind == FrameKind.PUSH && it.frame?.transfer == lost }
        assertEquals(listOf(0, 1, 1, 1), tries.map { it.frame!!.seq })
        assertEquals(listOf(true, false, false, false), tries.map { it.delivered })
        assertEquals(1, a.link.stats.value.framesFailed)

        air.blocks = { _, _, _ -> false }
        val next = a.sayUrgently()
        advanceTimeBy(500)
        assertTrue(next.id in b.ids())
    }

    @Test
    fun duplicated_and_reordered_frames_still_deliver_each_envelope_once() = runTest {
        val air = air()
        air.duplicateRate = 1.0
        val a = phone(air, 1, maxMessageBytes = 40)
        val b = phone(air, 2, maxMessageBytes = 40)
        val heardFromA = mutableListOf<Received>()
        backgroundScope.launch { b.link.incoming.collect { if (it.from == PeerId(1)) heardFromA += it } }
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)

        val sent = List(5) { a.sayUrgently(size = 60) }
        advanceTimeBy(60_000)

        assertEquals(sent.map { it.id }.toSet(), b.ids().toSet())
        assertEquals(sent.size, b.got.size)
        assertEquals(sent.map { it.id }.sortedBy { it.value }, heardFromA.map { it.envelope.id }.sortedBy { it.value })
        val pushes = air.delivered(a, b).filter { it.frame?.kind == FrameKind.PUSH }
        val reordered = pushes.filter { it.copy }.any { copy ->
            pushes.any { !it.copy && it.at < copy.at && it.frame!!.transfer == copy.frame!!.transfer && it.frame!!.seq > copy.frame!!.seq }
        }
        assertTrue(reordered, "some copies should arrive after newer frames of their transfer")
    }

    @Test
    fun a_pull_without_answer_ends_after_30_seconds_and_counts_as_failed() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        air.blocks = { from, to, frame -> from == b.address && to == a.address && frame?.kind == FrameKind.RESPONSE }
        runCurrent()
        b.say()
        link(air, a, b)
        advanceTimeBy(10_000)
        val asked = air.delivered(a, b).first { it.frame?.kind == FrameKind.REQUEST }.at

        advanceTo(asked + AwareTiming.TRANSFER_TIMEOUT_MILLIS - 1_000)
        assertEquals(0, a.link.stats.value.pullsFailed)
        advanceTo(asked + AwareTiming.TRANSFER_TIMEOUT_MILLIS + 1_000)
        assertEquals(1, a.link.stats.value.pullsFailed)
        assertTrue(a.got.isEmpty())
        assertEquals(setOf(PeerId(2)), a.link.peers.value)
    }

    @Test
    fun an_envelope_over_the_push_cap_is_not_pushed_but_arrives_by_pull() = runTest {
        val air = air()
        val a = phone(air, 1, maxPushBytes = 64)
        val b = phone(air, 2, maxPushBytes = 64)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)

        val big = a.sayUrgently(size = 100)
        assertTrue(EnvelopeCodec.encode(big).size > 64)
        advanceTimeBy(30_000)

        assertTrue(air.transmissions.none { it.frame?.kind == FrameKind.PUSH })
        assertEquals(listOf(big.id), b.ids())
    }

    @Test
    fun a_neighbours_queue_never_holds_more_than_64_frames() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)

        air.paused.value = true
        val sent = List(100) { a.sayUrgently() }
        runCurrent()
        air.paused.value = false
        advanceTimeBy(10_000)

        val pushed = air.frames(a, b, FrameKind.PUSH).map { it.transfer }.distinct().size
        assertTrue(pushed <= AwareTiming.QUEUE_MAX_FRAMES, "pushed " + pushed)
        assertTrue(pushed >= AwareTiming.QUEUE_MAX_FRAMES - 1, "pushed " + pushed)
        assertTrue(sent.size > pushed)
        assertTrue(a.link.stats.value.transfersDropped >= sent.size - pushed, "stats " + a.link.stats.value)
        assertEquals(1, a.logs.count { "queue" in it }, "logs " + a.logs)

        val later = a.sayUrgently()
        advanceTimeBy(500)
        assertTrue(later.id in air.pushedIds(a, b))
    }

    @Test
    fun presence_goes_out_every_25_seconds_and_on_a_digest_change() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(80_500)

        val times = air.delivered(a, b).filter { it.frame?.kind == FrameKind.PRESENCE }.map { it.at }
        // At first once through each of b's two handles, then on the period.
        val (introductions, periodic) = times.partition { it < 1_000 }
        assertEquals(2, introductions.size, "presence at " + times)
        assertEquals(3, periodic.size, "presence at " + times)
        assertTrue((listOf(introductions.first()) + periodic).zipWithNext { x, y -> y - x }.all { it == 25_000L }, "presence at " + times)

        a.say()
        advanceTimeBy(1_000)
        val news = air.delivered(a, b).filter { it.frame?.kind == FrameKind.PRESENCE && it.at > 80_500 }
        assertEquals(1, news.size)
        val presence = Adverts.decode(news.single().frame!!.data) as PresenceAdvert
        assertEquals(a.node.digest.value, presence.digest)
        assertEquals(a.node.digest.value, (Adverts.decode(a.port.serviceInfo!!) as PresenceAdvert).digest)
    }

    @Test
    fun twenty_neighbours_are_pulled_one_at_a_time() = runTest {
        val air = air()
        val a = phone(air, 1)
        val others = (2..21).map { phone(air, it) }
        // Slow answers: pulls that overlapped would show as two asks in a row.
        air.sendMillis = { from, _, frame -> if (from != a.address && frame?.kind == FrameKind.RESPONSE) 4_000 else FakeAwareAir.SEND_MILLIS }
        runCurrent()
        val sent = others.map { it.say() }
        others.forEach { link(air, a, it) }
        advanceTimeBy(5 * 60_000)

        assertEquals(sent.map { it.id }.toSet(), a.ids().toSet())
        val pulls = air.transmissions.filter { it.delivered && !it.copy }.mapNotNull { t ->
            val frame = t.frame ?: return@mapNotNull null
            when {
                t.from == a.address && frame.kind == FrameKind.REQUEST && frame.seq == 0 -> "ask " + t.to + " " + frame.transfer
                t.to == a.address && frame.kind == FrameKind.RESPONSE && frame.last -> "answer " + t.from + " " + frame.transfer
                else -> null
            }
        }
        assertTrue(pulls.size >= 2 * others.size, "pulls: " + pulls)
        pulls.chunked(2).forEach { pair ->
            assertEquals(2, pair.size, "pulls: " + pulls)
            assertEquals(pair[0].replace("ask", "answer"), pair[1], "pulls: " + pulls)
        }
    }

    @Test
    fun stop_empties_peers_and_stops_the_port() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)
        assertEquals(setOf(PeerId(2)), a.link.peers.value)
        assertTrue(a.link.stats.value.running)

        a.link.stop()

        assertEquals(emptySet(), a.link.peers.value)
        assertEquals(1, a.port.stops)
        assertNull(a.port.serviceInfo)
        assertFalse(a.link.stats.value.running)
        assertEquals(0, a.link.stats.value.neighbours)
        val sentBefore = air.transmissions.count { it.from == a.address }
        a.say()
        advanceTimeBy(60_000)
        assertEquals(sentBefore, air.transmissions.count { it.from == a.address })
        assertEquals(emptySet(), b.link.peers.value)
    }

    @Test
    fun a_stopped_link_starts_again_and_finds_its_neighbours() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        repeat(3) { round ->
            advanceTimeBy(2_000)
            assertEquals(setOf(PeerId(2)), a.link.peers.value, "round " + round)
            val sent = a.sayUrgently()
            advanceTimeBy(500)
            assertTrue(sent.id in b.ids(), "round " + round)

            a.link.stop()
            a.link.start()
            a.link.start()
        }
        assertEquals(3, a.port.stops)
    }

    @Test
    fun with_40_percent_loss_everything_still_arrives_eventually() = runTest {
        val air = air(seed = 7)
        air.lossRate = 0.4
        air.duplicateRate = 0.1
        val a = phone(air, 1)
        val b = phone(air, 2)
        val c = phone(air, 3)
        runCurrent()
        link(air, a, b)
        link(air, b, c)
        advanceTimeBy(2_000)

        val sent = List(10) { a.say(size = 40).also { advanceTimeBy(3_000) } }
        advanceTimeBy(10 * 60_000)

        assertEquals(sent.map { it.id }.toSet(), b.ids().toSet())
        assertEquals(sent.map { it.id }.toSet(), c.ids().toSet())
        assertEquals(sent.size, c.got.size)
        assertTrue(air.transmissions.any { !it.delivered })
    }

    @Test
    fun a_failing_publish_still_lets_silent_neighbours_go() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)
        assertEquals(setOf(PeerId(2)), a.link.peers.value)

        a.port.publishFails = true
        a.say()
        advanceTimeBy(500)
        air.unlink(a.address, b.address)
        advanceTo(air.lastHeard(b, a) + AwareTiming.NEIGHBOUR_TIMEOUT_MILLIS + 1_000)

        assertEquals(emptySet(), a.link.peers.value)
    }

    @Test
    fun sessions_that_ended_silently_start_again_within_a_tick() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)

        a.port.loseSessions()
        advanceTimeBy(1_000)
        val restarted = a.port.serviceInfo != null
        val sent = a.sayUrgently()
        advanceTimeBy(500)

        assertTrue(restarted)
        assertTrue(sent.id in b.ids())
    }

    @Test
    fun a_publish_that_keeps_failing_is_logged_at_most_once_a_minute() = runTest {
        val air = air()
        val a = phone(air, 1)
        runCurrent()

        a.port.publishFails = true
        advanceTimeBy(150_000)

        assertEquals(3, a.logs.count { "publish" in it }, "logs " + a.logs.distinct())
    }

    @Test
    fun a_pull_whose_request_cannot_be_sent_ends_at_once() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        val c = phone(air, 3)
        air.blocks = { from, to, frame -> from == a.address && to == b.address && frame?.kind == FrameKind.REQUEST }
        runCurrent()
        b.say()
        val fromC = c.say()
        link(air, a, b)
        link(air, a, c)
        advanceTimeBy(10_000)

        val tries = air.transmissions.filter { it.from == a.address && it.to == b.address && it.frame?.kind == FrameKind.REQUEST }
        assertTrue(tries.isNotEmpty())
        assertTrue(a.link.stats.value.pullsFailed >= 1, "stats " + a.link.stats.value)
        assertTrue(fromC.id in a.ids())
    }

    @Test
    fun a_pull_ended_by_the_neighbour_leaving_neither_counts_nor_delays_the_next() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        air.blocks = { from, to, frame -> from == b.address && to == a.address && frame?.kind == FrameKind.RESPONSE }
        runCurrent()
        b.say()
        link(air, a, b)
        advanceTimeBy(5_000)
        assertEquals(1, air.frames(a, b, FrameKind.REQUEST).size)

        air.inject(to = a.address, from = b.address, presenceFrame(PeerId(2), OTHER_EVENT, b.node.digest.value))
        runCurrent()
        assertEquals(emptySet(), a.link.peers.value)
        air.inject(to = a.address, from = b.address, presenceFrame(PeerId(2), EVENT, b.node.digest.value))
        advanceTimeBy(2_500)

        assertEquals(setOf(PeerId(2)), a.link.peers.value)
        assertEquals(0, a.link.stats.value.pullsFailed)
        assertEquals(2, air.frames(a, b, FrameKind.REQUEST).size)
    }

    @Test
    fun stopping_during_a_pull_neither_counts_it_nor_delays_the_next() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        air.blocks = { from, to, frame -> from == b.address && to == a.address && frame?.kind == FrameKind.RESPONSE }
        runCurrent()
        b.say()
        link(air, a, b)
        advanceTimeBy(5_000)
        assertEquals(1, air.frames(a, b, FrameKind.REQUEST).size)

        a.link.stop()
        a.link.start()
        advanceTimeBy(4_500)

        assertEquals(0, a.link.stats.value.pullsFailed)
        assertEquals(2, air.frames(a, b, FrameKind.REQUEST).size)
    }

    @Test
    fun a_late_copy_of_a_completed_transfer_is_not_delivered_again() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        val heard = heardFrom(b, PeerId(1))
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)

        val burst = List(AwareTiming.QUEUE_MAX_FRAMES) { unrelayed(TeamPayload(1, byteArrayOf(it.toByte()))) }
        burst.forEachIndexed { i, env -> air.inject(to = b.address, from = a.address, pushFrames(1_000 + i, env).single()) }
        runCurrent()
        air.inject(to = b.address, from = a.address, pushFrames(1_000, burst[0]).single())
        runCurrent()
        assertEquals(burst.map { it.id }, heard.toList())

        val slow = unrelayed(TeamPayload(1, ByteArray(300)))
        val frames = pushFrames(2_000, slow)
        assertEquals(2, frames.size)
        air.inject(to = b.address, from = a.address, frames[0])
        advanceTimeBy(25_000)
        air.inject(to = b.address, from = a.address, frames[1])
        advanceTimeBy(15_000)
        frames.forEach { air.inject(to = b.address, from = a.address, it) }
        runCurrent()

        assertEquals(burst.map { it.id } + slow.id, heard)
    }

    @Test
    fun a_partial_transfer_is_dropped_after_30_seconds() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        val heard = heardFrom(b, PeerId(1))
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)
        val late = unrelayed(TeamPayload(1, ByteArray(300)))
        val inTime = unrelayed(TeamPayload(1, ByteArray(300)))
        val lateFrames = pushFrames(3_000, late)
        val inTimeFrames = pushFrames(3_001, inTime)

        air.inject(to = b.address, from = a.address, lateFrames[0])
        air.inject(to = b.address, from = a.address, inTimeFrames[0])
        advanceTimeBy(AwareTiming.TRANSFER_TIMEOUT_MILLIS - 1_000)
        air.inject(to = b.address, from = a.address, inTimeFrames[1])
        advanceTimeBy(2_000)
        air.inject(to = b.address, from = a.address, lateFrames[1])
        runCurrent()

        assertEquals(listOf(inTime.id), heard)
    }

    @Test
    fun a_send_without_answer_is_given_up_after_5_seconds_per_attempt() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)
        air.hangs = { from, _, frame -> from == a.address && frame?.kind == FrameKind.PUSH }

        a.sayUrgently()
        advanceTimeBy(1_000)
        val start = air.transmissions.first { it.from == a.address && it.frame?.kind == FrameKind.PUSH }.at
        advanceTo(start + AwareTiming.SEND_ATTEMPTS * AwareTiming.SEND_TIMEOUT_MILLIS - 100)
        assertEquals(0, a.link.stats.value.framesFailed)
        advanceTo(start + AwareTiming.SEND_ATTEMPTS * AwareTiming.SEND_TIMEOUT_MILLIS + 100)
        assertEquals(1, a.link.stats.value.framesFailed)

        val tries = air.transmissions.filter { it.from == a.address && it.frame?.kind == FrameKind.PUSH }.map { it.at - start }
        assertEquals(listOf(0L, AwareTiming.SEND_TIMEOUT_MILLIS, 2 * AwareTiming.SEND_TIMEOUT_MILLIS), tries)
    }

    @Test
    fun a_change_of_alert_flag_or_anchor_zone_republishes() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)
        val before = a.port.publishes

        a.alertOpen = true
        advanceTimeBy(1_000)
        assertEquals(before + 1, a.port.publishes)
        assertTrue((Adverts.decode(a.port.serviceInfo!!) as PresenceAdvert).ownAlertOpen)

        a.zone = ZoneId(3)
        advanceTimeBy(1_000)
        assertEquals(before + 2, a.port.publishes)
        val published = Adverts.decode(a.port.serviceInfo!!) as PresenceAdvert
        assertEquals(ZoneId(3), published.anchorZone)
        val told = Adverts.decode(air.frames(a, b, FrameKind.PRESENCE).last().data) as PresenceAdvert
        assertEquals(published, told)
    }

    @Test
    fun a_link_whose_events_fail_starts_again() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)
        assertEquals(setOf(PeerId(2)), a.link.peers.value)

        a.port.failEvents()
        runCurrent()
        assertEquals(emptySet(), a.link.peers.value)
        assertFalse(a.link.stats.value.running)
        assertEquals(1, a.port.stops)

        advanceTimeBy(10_000)
        assertTrue(a.link.stats.value.running)
        assertEquals(setOf(PeerId(2)), a.link.peers.value)
    }

    @Test
    fun a_send_that_throws_a_checked_exception_counts_as_failed_and_the_link_goes_on() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)

        air.throws = { from, _, frame -> if (from == a.address && frame?.kind == FrameKind.PUSH) IOException("radio gone") else null }
        a.sayUrgently()
        advanceTimeBy(500)
        val failed = a.link.stats.value.framesFailed
        air.throws = { _, _, _ -> null }
        val next = a.sayUrgently()
        advanceTimeBy(500)

        assertEquals(1, failed)
        assertTrue(next.id in b.ids())
    }

    @Test
    fun a_link_whose_events_fail_with_a_checked_exception_starts_again() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        link(air, a, b)
        advanceTimeBy(2_000)

        a.port.failEvents(IOException("aware gone"))
        runCurrent()
        val stopped = !a.link.stats.value.running
        advanceTimeBy(10_000)

        assertTrue(stopped)
        assertTrue(a.link.stats.value.running)
        assertEquals(setOf(PeerId(2)), a.link.peers.value)
    }

    @Test
    fun a_pull_that_fails_unexpectedly_counts_as_unanswered_and_waits_before_the_next() = runTest {
        val air = air()
        val a = phone(air, 1)
        val b = phone(air, 2)
        runCurrent()
        b.say()
        link(air, a, b)
        runCurrent()
        a.port.messageSizeFails = IllegalStateException("no size")
        advanceTimeBy(30_000)

        val attempts = a.logs.count { it == "wifi pull failed: IllegalStateException" }
        assertTrue(attempts in 1..4, "logs " + a.logs.filter { "pull" in it })
        assertEquals(attempts, a.link.stats.value.pullsFailed)
    }

    @Test
    fun the_neighbour_table_stays_bounded() = runTest {
        val air = air()
        val a = phone(air, 1)
        runCurrent()

        repeat(100) { air.inject(to = a.address, from = 999, presenceFrame(PeerId(1_000 + it), EVENT, 0)) }
        runCurrent()
        assertEquals(setOf(PeerId(1_099)), a.link.peers.value)

        repeat(100) { air.inject(to = a.address, from = 2_000 + it, presenceFrame(PeerId(2_000 + it), EVENT, 0)) }
        runCurrent()
        assertEquals(64, a.link.peers.value.size)
        assertTrue(PeerId(2_099) in a.link.peers.value)
    }

    private companion object {
        val EVENT = EventId(42)
        val OTHER_EVENT = EventId(43)
        const val ADDRESS_OFFSET = 100
        const val MAX_HOPS = 8
    }
}
