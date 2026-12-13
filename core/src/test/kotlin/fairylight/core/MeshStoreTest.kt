package fairylight.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MeshStoreTest {
    private val clock = FakeClock()
    private val store = MeshStore(clock)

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
        repeat(3) { assertTrue(store.offer(alert(), from = PeerId(5))) }
        clock.advance(59_999)
        assertFalse(store.offer(alert(), from = PeerId(5)))
        assertTrue(store.offer(alert(), from = PeerId(6)))
    }

    @Test
    fun alert_after_a_minute_is_accepted() {
        repeat(3) { store.offer(alert(), from = PeerId(5)) }
        clock.advance(60_000)
        assertTrue(store.offer(alert(), from = PeerId(5)))
    }

    @Test
    fun window_slides_with_staggered_alerts() {
        store.offer(alert(), from = PeerId(5))
        clock.advance(30_000)
        store.offer(alert(), from = PeerId(5))
        clock.advance(29_000)
        store.offer(alert(), from = PeerId(5))
        clock.advance(1_000)
        assertTrue(store.offer(alert(), from = PeerId(5)), "first alert left the window at 60 s")
        assertFalse(store.offer(alert(), from = PeerId(5)))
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
    fun rate_limit_does_not_apply_to_replies() {
        repeat(5) { assertTrue(store.offer(reply(MessageId(1_000L + it), ReplyKind.RECEIVED), from = PeerId(5))) }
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
    fun full_store_evicts_oldest_message() {
        val small = MeshStore(clock, capacity = 2)
        val old = envelope(GuestAlert(null), ageMillis = 9_000)
        val mid = envelope(GuestAlert(null), ageMillis = 5_000)
        val fresh = envelope(GuestAlert(null), ageMillis = 0)
        small.offer(old)
        small.offer(mid)
        assertTrue(small.offer(fresh))
        assertEquals(setOf(mid.id, fresh.id), small.ids())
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
}
