package fairylight.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MeshStoreTest {
    private val clock = FakeClock()
    private val store = MeshStore(clock)

    private fun beat(id: Long, age: Long = 0) = envelope(TeamHeartbeat(1, byteArrayOf(1, 2, 3)), ageMillis = age, id = MessageId(id))

    @Test
    fun heartbeats_expire_and_are_never_handed_on_when_too_old() {
        val beat = beat(1)
        assertTrue(store.offer(beat))
        clock.advance(MeshStore.HEARTBEAT_LIFETIME_MILLIS)
        assertNull(store.current(beat.id))
        assertTrue(store.missingFor(emptySet()).isEmpty())
        assertFalse(store.offer(beat(2, age = MeshStore.HEARTBEAT_LIFETIME_MILLIS)), "an expired heartbeat is not taken")
    }

    @Test
    fun sync_offers_other_messages_before_heartbeats() {
        val sighting = envelope(TeamPayload(1, byteArrayOf(9)), ageMillis = 60_000, id = MessageId(10))
        store.offer(sighting)
        store.offer(beat(1))
        store.offer(beat(2))
        assertEquals(sighting.id, store.missingFor(emptySet()).first().id)
        assertEquals(listOf(sighting.id), store.recentIds(limit = 1))
        assertEquals(sighting.id, store.missingAmongRecent({ false }, limit = 1).single().id)
    }

    @Test
    fun held_returns_what_is_stored_oldest_first_and_aged_without_expired_heartbeats() {
        val first = envelope(TeamPayload(1, byteArrayOf(9)), id = MessageId(10))
        val second = alert()
        store.offer(first)
        store.offer(beat(1))
        store.offer(second)
        clock.advance(MeshStore.HEARTBEAT_LIFETIME_MILLIS)
        val held = store.held()
        assertEquals(listOf(first.id, second.id), held.map { it.id })
        assertEquals(MeshStore.HEARTBEAT_LIFETIME_MILLIS, held.first().ageMillis - first.ageMillis)
    }

    @Test
    fun clearing_forgets_every_message_and_id() {
        val first = alert()
        store.offer(first)
        store.clear()
        assertTrue(store.held().isEmpty())
        assertTrue(store.ids().isEmpty())
        assertTrue(store.offer(first), "a forgotten message is taken again")
    }

    @Test
    fun expired_heartbeats_leave_ids_and_digest() {
        val other = alert()
        store.offer(other)
        val before = store.digest()
        store.offer(beat(1))
        clock.advance(MeshStore.HEARTBEAT_LIFETIME_MILLIS)
        assertEquals(setOf(other.id), store.ids())
        assertEquals(before, store.digest())
    }

    @Test
    fun many_heartbeats_from_a_neighbour_leave_room_for_other_team_messages() {
        repeat(60) { store.offer(beat(100L + it), from = PeerId(5)) }
        assertTrue(store.offer(envelope(TeamPayload(1, byteArrayOf(9)), id = MessageId(10)), from = PeerId(5)))
    }

    @Test
    fun heartbeats_are_evicted_before_other_messages() {
        val small = MeshStore(clock, capacity = 2)
        val sighting = envelope(TeamPayload(1, byteArrayOf(9)), id = MessageId(10))
        small.offer(sighting)
        small.offer(beat(1))
        small.offer(beat(2))
        assertTrue(sighting.id in small.ids())
    }

    @Test
    fun duplicate_offer_is_rejected() {
        val env = alert()
        assertTrue(store.offer(env))
        assertFalse(store.offer(env))
        assertEquals(1, store.ids().size)
    }

    @Test
    fun age_grows_while_held() {
        val env = envelope(GuestAlert(null), ageMillis = 1_000)
        store.offer(env)
        clock.advance(4_000)
        assertEquals(5_000, store.current(env.id)!!.ageMillis)
    }

    @Test
    fun missing_lists_urgent_first() {
        val wrist = envelope(WristNumber(MessageId(7), byteArrayOf(1, 2)))
        val guestAlert = alert()
        store.offer(wrist)
        store.offer(guestAlert)
        assertEquals(listOf(guestAlert.id, wrist.id), store.missingFor(emptySet()).map { it.id })
    }

    @Test
    fun missing_skips_what_the_other_side_has() {
        val a = alert(PeerId(1))
        val b = alert(PeerId(2))
        store.offer(a)
        store.offer(b)
        assertEquals(listOf(b.id), store.missingFor(setOf(a.id)).map { it.id })
    }

    @Test
    fun missing_lists_newest_first_within_same_urgency() {
        val young = envelope(GuestAlert(null), origin = PeerId(1), ageMillis = 1_000)
        val old = envelope(GuestAlert(null), origin = PeerId(2), ageMillis = 9_000)
        store.offer(old)
        store.offer(young)
        assertEquals(listOf(young.id, old.id), store.missingFor(emptySet()).map { it.id })
    }

    @Test
    fun fourth_alert_from_same_neighbour_within_a_minute_is_dropped() {
        repeat(3) { assertTrue(store.offer(alert(origin = PeerId(5)), from = PeerId(5))) }
        clock.advance(59_999)
        assertFalse(store.offer(alert(origin = PeerId(5)), from = PeerId(5)))
        assertTrue(store.offer(alert(origin = PeerId(6)), from = PeerId(6)))
    }

    @Test
    fun relayed_alerts_from_many_guests_pass_a_busy_neighbour() {
        repeat(5) { i -> assertTrue(store.offer(alert(origin = PeerId(100 + i)), from = PeerId(5))) }
    }

    @Test
    fun relayed_alerts_have_a_larger_but_finite_budget() {
        repeat(30) { i -> store.offer(alert(origin = PeerId(100 + i)), from = PeerId(5)) }
        assertFalse(store.offer(alert(origin = PeerId(999)), from = PeerId(5)))
    }

    @Test
    fun replies_have_a_per_neighbour_budget() {
        repeat(60) { i -> assertTrue(store.offer(reply(MessageId(5_000L + i), ReplyKind.RECEIVED), from = PeerId(5))) }
        assertFalse(store.offer(reply(MessageId(9_999), ReplyKind.RECEIVED), from = PeerId(5)))
    }

    @Test
    fun reply_flood_does_not_evict_guest_alerts() {
        val small = MeshStore(clock, capacity = 10)
        val real = envelope(GuestAlert(null), ageMillis = 600_000)
        small.offer(real)
        repeat(10) { i -> small.offer(reply(MessageId(7_000L + i), ReplyKind.RECEIVED), from = PeerId(200 + i)) }
        assertTrue(real.id in small.ids())
    }

    @Test
    fun alert_after_a_minute_is_accepted() {
        repeat(3) { store.offer(alert(origin = PeerId(5)), from = PeerId(5)) }
        clock.advance(60_000)
        assertTrue(store.offer(alert(origin = PeerId(5)), from = PeerId(5)))
    }

    @Test
    fun window_slides_with_staggered_alerts() {
        val own = PeerId(5)
        store.offer(alert(origin = own), from = own)
        clock.advance(30_000)
        store.offer(alert(origin = own), from = own)
        clock.advance(29_000)
        store.offer(alert(origin = own), from = own)
        clock.advance(1_000)
        assertTrue(store.offer(alert(origin = own), from = own), "first alert left the window at 60 s")
        assertFalse(store.offer(alert(origin = own), from = own))
    }

    @Test
    fun forged_origin_cannot_use_up_a_victims_quota() {
        val victim = PeerId(77)
        repeat(3) { store.offer(alert(origin = victim), from = PeerId(66)) }
        assertTrue(store.offer(alert(origin = victim), from = victim))
    }

    @Test
    fun own_messages_are_not_rate_limited() {
        repeat(5) { assertTrue(store.offer(alert())) }
    }

    @Test
    fun replies_do_not_use_the_alert_budget() {
        repeat(5) { assertTrue(store.offer(reply(MessageId(1_000L + it), ReplyKind.RECEIVED), from = PeerId(5))) }
        assertTrue(store.offer(alert(origin = PeerId(5)), from = PeerId(5)))
    }

    @Test
    fun message_evicted_on_arrival_is_not_accepted() {
        val small = MeshStore(clock, capacity = 2)
        small.offer(alert(PeerId(1)))
        small.offer(alert(PeerId(2)))
        val wrist = envelope(WristNumber(MessageId(9), byteArrayOf(1)))
        assertFalse(small.offer(wrist), "it would be dropped at once, so it must not be delivered or relayed")
        assertFalse(wrist.id in small.ids())
    }

    @Test
    fun concurrent_offers_are_all_stored_once() {
        val big = MeshStore(clock, capacity = 10_000)
        val all = (0 until 8).flatMap { t -> (0 until 500).map { i -> envelope(WristNumber(MessageId(i.toLong()), byteArrayOf(t.toByte())), id = MessageId(t * 1_000L + i)) } }
        val accepted = java.util.concurrent.atomic.AtomicInteger()
        val threads = all.chunked(500).map { chunk ->
            Thread { chunk.forEach { if (big.offer(it)) accepted.incrementAndGet(); big.offer(it) } }
        }
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)
        assertEquals(4_000, accepted.get())
        assertEquals(4_000, big.ids().size)
    }

    @Test
    fun negative_or_excessive_hops_are_rejected() {
        assertFalse(store.offer(alert().copy(hops = -1)))
        assertFalse(store.offer(alert().copy(hops = Int.MAX_VALUE)))
        assertFalse(store.offer(alert().copy(hops = 9)))
        assertTrue(store.offer(alert().copy(hops = 8)))
    }

    @Test
    fun negative_age_is_rejected() {
        assertFalse(store.offer(envelope(GuestAlert(null), ageMillis = -1)))
    }

    @Test
    fun full_store_evicts_earliest_stored_message_of_lowest_priority() {
        val small = MeshStore(clock, capacity = 3)
        val a1 = alert()
        val wrist = envelope(WristNumber(MessageId(1), byteArrayOf(1)))
        val r1 = reply(MessageId(2), ReplyKind.RECEIVED)
        small.offer(a1)
        small.offer(r1)
        small.offer(wrist)
        small.offer(reply(MessageId(3), ReplyKind.COMING))
        assertFalse(wrist.id in small.ids(), "non-urgent goes first")
        small.offer(reply(MessageId(4), ReplyKind.COMING))
        assertFalse(r1.id in small.ids(), "then the earliest reply")
        assertTrue(a1.id in small.ids(), "guest alerts go last")
    }

    @Test
    fun evicted_message_is_not_accepted_again_as_new() {
        val small = MeshStore(clock, capacity = 1)
        val first = envelope(GuestAlert(null), ageMillis = 9_000)
        small.offer(first)
        small.offer(envelope(GuestAlert(null)))
        assertFalse(small.offer(first), "seen ids are remembered beyond capacity so floods cannot replay")
    }

    @Test
    fun forwarding_increments_hops() {
        assertEquals(3, store.forwardable(alert().copy(hops = 2))!!.hops)
    }

    @Test
    fun forwarding_stops_at_max_hops() {
        assertNull(store.forwardable(alert().copy(hops = 8)))
    }

    @Test
    fun a_beacons_regular_report_is_as_short_lived_as_a_team_phones_and_the_zone_of_an_alert_stays() {
        store.offer(envelope(BeaconReport(shortLived = true, byteArrayOf(1)), id = MessageId(1)))
        store.offer(envelope(BeaconReport(shortLived = false, byteArrayOf(1)), id = MessageId(2)))

        clock.now += MeshStore.HEARTBEAT_LIFETIME_MILLIS

        assertEquals(setOf(MessageId(2)), store.ids())
    }

    @Test
    fun restored_messages_keep_their_order_and_whose_they_are_and_are_known_from_then_on() {
        val own = alert()
        val received = alert()
        store.offer(own)
        store.offer(received, from = PeerId(9))
        val afterRestart = MeshStore(clock)

        afterRestart.restore(store.heldMessages())

        assertEquals(listOf(own.id, received.id), afterRestart.held().map { it.id })
        assertTrue(afterRestart.isOwn(own.id))
        assertFalse(afterRestart.isOwn(received.id))
        assertFalse(afterRestart.offer(received, from = PeerId(9)), "nothing restored comes in as new")
    }

    @Test
    fun restoring_leaves_out_expired_heartbeats_and_messages_already_here() {
        val known = alert()
        store.offer(known, from = PeerId(9))

        store.restore(listOf(HeldMessage(known, own = true), HeldMessage(beat(1, age = MeshStore.HEARTBEAT_LIFETIME_MILLIS), own = false)))

        assertEquals(setOf(known.id), store.ids())
        assertFalse(store.isOwn(known.id))
    }
}
