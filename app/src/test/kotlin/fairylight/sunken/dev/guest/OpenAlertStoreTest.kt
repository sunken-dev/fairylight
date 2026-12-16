package fairylight.sunken.dev.guest

import fairylight.core.EventId
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OpenAlertStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun store() = OpenAlertStore(tmp.root.resolve("open-alert"))
    private val saved = OpenAlert(MessageId(-7), GuestPhase.RECEIVED, sentAt = 1_000, receivedAt = 2_000, boot = 3, eventId = EventId(5))

    @Test
    fun zone_is_kept_with_the_open_alert() {
        val store = OpenAlertStore(tmp.root.resolve("zone-alert"))
        val withZone = saved.copy(zone = fairylight.core.ZoneId(3))
        store.save(withZone)
        assertEquals(withZone, store.load())
    }

    @Test
    fun round_trip_and_clear() {
        store().save(saved)
        assertEquals(saved, store().load())
        store().clear()
        assertNull(store().load())
    }

    @Test
    fun corrupted_file_is_ignored() {
        tmp.root.resolve("open-alert").writeText("garbage")
        assertNull(store().load())
    }

    @Test
    fun restore_in_the_same_boot_keeps_timers() {
        var now = 2_500L
        val tracker = GuestAlertTracker(MonotonicClock { now }, verifier = null)
        assertTrue(restoreOpenAlert(tracker, saved, currentBoot = 3, currentEvent = EventId(5)))
        assertEquals(GuestPhase.RECEIVED, tracker.state.value.phase)
        assertFalse(tracker.state.value.showFallback)
        now = 2_000 + GuestAlertTracker.COMING_TIMEOUT_MILLIS
        tracker.tick()
        assertTrue(tracker.state.value.showFallback)
    }

    @Test
    fun restore_after_a_reboot_shows_the_fallback_at_once() {
        val tracker = GuestAlertTracker(MonotonicClock { 50_000L }, verifier = null)
        restoreOpenAlert(tracker, saved, currentBoot = 4, currentEvent = EventId(5))
        assertEquals(GuestPhase.RECEIVED, tracker.state.value.phase)
        assertTrue(tracker.state.value.showFallback)
    }

    @Test
    fun state_to_save_only_for_open_alerts() {
        assertNull(openAlertOf(fairylight.core.GuestAlertState(), boot = 1, eventId = EventId(5)))
        val state = fairylight.core.GuestAlertState(phase = GuestPhase.SENT, alertId = MessageId(1), sentAtMillis = 5)
        assertEquals(OpenAlert(MessageId(1), GuestPhase.SENT, 5, null, 1, EventId(5)), openAlertOf(state, boot = 1, eventId = EventId(5)))
    }

    @Test
    fun alert_of_another_event_is_not_restored() {
        val tracker = GuestAlertTracker(MonotonicClock { 0L }, verifier = null)
        assertFalse(restoreOpenAlert(tracker, saved, currentBoot = 3, currentEvent = EventId(6)))
        assertFalse(restoreOpenAlert(tracker, saved, currentBoot = 3, currentEvent = null))
        assertEquals(GuestPhase.IDLE, tracker.state.value.phase)
    }

    @Test
    fun unknown_boot_count_counts_as_a_reboot() {
        val tracker = GuestAlertTracker(MonotonicClock { 2_500L }, verifier = null)
        restoreOpenAlert(tracker, saved.copy(boot = 0), currentBoot = 0, currentEvent = EventId(5))
        assertTrue(tracker.state.value.showFallback)
    }

    @Test
    fun alerts_without_an_event_are_not_kept() {
        val state = fairylight.core.GuestAlertState(phase = GuestPhase.SENT, alertId = MessageId(1), sentAtMillis = 5)
        assertNull(openAlertOf(state, boot = 1, eventId = null))
        val tracker = GuestAlertTracker(MonotonicClock { 0L }, verifier = null)
        assertFalse(restoreOpenAlert(tracker, saved.copy(eventId = null), currentBoot = 3, currentEvent = null))
    }

    @Test
    fun clear_also_removes_a_left_over_temp_file() {
        tmp.root.resolve("open-alert.tmp").writeText("stale")
        store().clear()
        assertFalse(tmp.root.resolve("open-alert.tmp").exists())
    }

    @Test
    fun the_secret_survives_a_restart_so_the_call_can_still_be_cancelled() {
        val secret = ByteArray(16) { (it * 3).toByte() }
        store().save(saved.copy(alertId = fairylight.core.CancelProof.alertIdFor(secret), secret = secret))
        val loaded = store().load()!!
        assertTrue(secret.contentEquals(loaded.secret))
        val tracker = GuestAlertTracker(MonotonicClock { 5_000 }) { _, _ -> true }
        assertTrue(restoreOpenAlert(tracker, loaded, currentBoot = 3, currentEvent = EventId(5)))
        assertTrue(secret.contentEquals(tracker.cancel()?.secret))
    }
}
