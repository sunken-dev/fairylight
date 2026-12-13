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
    fun missing_lists_oldest_first_within_same_urgency() {
        val young = envelope(GuestAlert(null), origin = PeerId(1), ageMillis = 1_000)
        val old = envelope(GuestAlert(null), origin = PeerId(2), ageMillis = 9_000)
        store.offer(young)
        store.offer(old)
        assertEquals(listOf(old.id, young.id), store.missingFor(emptySet()).map { it.id })
    }

    @Test
    fun fourth_alert_from_same_origin_within_a_minute_is_dropped() {
        repeat(3) { assertTrue(store.offer(alert(PeerId(5)))) }
        clock.advance(59_999)
        assertFalse(store.offer(alert(PeerId(5))))
        assertTrue(store.offer(alert(PeerId(6))))
    }

    @Test
    fun alert_after_a_minute_is_accepted() {
        repeat(3) { store.offer(alert(PeerId(5))) }
        clock.advance(60_000)
        assertTrue(store.offer(alert(PeerId(5))))
    }

    @Test
    fun rate_limit_does_not_apply_to_replies() {
        repeat(5) { assertTrue(store.offer(reply(MessageId(1_000L + it), ReplyKind.RECEIVED))) }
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
