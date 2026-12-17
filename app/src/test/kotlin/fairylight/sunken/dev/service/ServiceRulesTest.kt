package fairylight.sunken.dev.service

import fairylight.core.EventId
import fairylight.core.event.EventInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ServiceRulesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val hour = 3_600_000L
    private val event = EventInfo(EventId(1), "Party", 0, 10 * hour, 1, listOf("Bar"))

    @Test
    fun a_change_made_before_waiting_starts_is_not_missed() {
        val modes = kotlinx.coroutines.flow.MutableStateFlow("guest")
        val seen = modes.value
        modes.value = "none"

        val next = kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(1_000) { modes.changeFrom(seen) } }

        assertEquals("none", next)
    }

    @Test
    fun with_event_runs_until_expiry() {
        assertTrue(ServiceLifetime.shouldRun(nowWall = 9 * hour, event = event, switchedOffUntil = null, alertOpen = false))
        assertFalse(ServiceLifetime.shouldRun(nowWall = 10 * hour, event = event, switchedOffUntil = null, alertOpen = false))
    }

    @Test
    fun an_open_alert_keeps_it_running_one_hour_past_expiry() {
        assertTrue(ServiceLifetime.shouldRun(nowWall = 11 * hour - 1, event = event, switchedOffUntil = null, alertOpen = true))
        assertFalse(ServiceLifetime.shouldRun(nowWall = 11 * hour, event = event, switchedOffUntil = null, alertOpen = true))
    }

    @Test
    fun without_event_it_never_runs() {
        assertFalse(ServiceLifetime.shouldRun(nowWall = 0, event = null, switchedOffUntil = null, alertOpen = false))
        assertFalse(ServiceLifetime.shouldRun(nowWall = 0, event = null, switchedOffUntil = null, alertOpen = true))
    }

    @Test
    fun switched_off_until_a_time() {
        assertFalse(ServiceLifetime.shouldRun(nowWall = hour, event = event, switchedOffUntil = 2 * hour, alertOpen = false))
        assertTrue(ServiceLifetime.shouldRun(nowWall = 2 * hour, event = event, switchedOffUntil = 2 * hour, alertOpen = false))
    }

    @Test
    fun switch_off_lasts_until_event_end() {
        assertEquals(10 * hour, ServiceLifetime.switchOffUntil(event))
    }

    @Test
    fun gap_only_within_the_same_boot_while_expected() {
        val min = 60_000L
        assertFalse(HeartbeatGap.detected(lastHeartbeatWall = 0, lastBoot = 3, nowWall = 59 * min, currentBoot = 3, serviceExpected = true))
        assertTrue(HeartbeatGap.detected(lastHeartbeatWall = 0, lastBoot = 3, nowWall = 61 * min, currentBoot = 3, serviceExpected = true))
        assertFalse(HeartbeatGap.detected(lastHeartbeatWall = 0, lastBoot = 3, nowWall = 61 * min, currentBoot = 4, serviceExpected = true))
        assertFalse(HeartbeatGap.detected(lastHeartbeatWall = 0, lastBoot = 3, nowWall = 61 * min, currentBoot = 3, serviceExpected = false))
    }

    @Test
    fun tech_log_rotates_and_caps_size() = kotlinx.coroutines.test.runTest {
        val log = TechLog(tmp.root, maxBytes = 1_000, wallClock = { 0L }, writer = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler))
        repeat(200) { log.log("radio", "message number $it with some padding") }
        val export = log.export(tmp.newFolder("out"))!!
        val files = tmp.root.listFiles()!!.filter { it.name.startsWith("tech") }
        assertTrue(files.sumOf { it.length() } <= 2_000 + 200)
        assertTrue(export.readText().contains("message number 199"))
        assertFalse(export.readText().contains("message number 0 "))
    }

    @Test
    fun leaving_the_event_stops_the_service_instead_of_refreshing_its_notification() {
        val event = fairylight.core.event.EventInfo(fairylight.core.EventId(1), "P", 0, 10 * hour, 1, listOf("Bar"))
        assertEquals(ModeChange.STOP, ServiceLifetime.afterModeChange(null))
        assertEquals(ModeChange.REFRESH_NOTIFICATION, ServiceLifetime.afterModeChange(event))
    }
}
