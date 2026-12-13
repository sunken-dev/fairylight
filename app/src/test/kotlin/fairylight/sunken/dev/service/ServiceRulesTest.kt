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
    fun with_event_runs_until_expiry() {
        assertTrue(ServiceLifetime.shouldRun(nowWall = 9 * hour, event = event, lastUseWall = 0, switchedOffUntil = null, alertOpen = false))
        assertFalse(ServiceLifetime.shouldRun(nowWall = 10 * hour, event = event, lastUseWall = 9 * hour, switchedOffUntil = null, alertOpen = false))
    }

    @Test
    fun an_open_alert_keeps_it_running_one_hour_past_expiry() {
        assertTrue(ServiceLifetime.shouldRun(nowWall = 11 * hour - 1, event = event, lastUseWall = 0, switchedOffUntil = null, alertOpen = true))
        assertFalse(ServiceLifetime.shouldRun(nowWall = 11 * hour, event = event, lastUseWall = 0, switchedOffUntil = null, alertOpen = true))
    }

    @Test
    fun without_event_runs_twelve_hours_after_last_use() {
        assertTrue(ServiceLifetime.shouldRun(nowWall = 12 * hour - 1, event = null, lastUseWall = 0, switchedOffUntil = null, alertOpen = false))
        assertFalse(ServiceLifetime.shouldRun(nowWall = 12 * hour, event = null, lastUseWall = 0, switchedOffUntil = null, alertOpen = false))
    }

    @Test
    fun switched_off_until_a_time() {
        assertFalse(ServiceLifetime.shouldRun(nowWall = hour, event = event, lastUseWall = hour, switchedOffUntil = 2 * hour, alertOpen = false))
        assertTrue(ServiceLifetime.shouldRun(nowWall = 2 * hour, event = event, lastUseWall = hour, switchedOffUntil = 2 * hour, alertOpen = false))
    }

    @Test
    fun switch_off_lasts_until_event_end_or_twelve_hours() {
        assertEquals(10 * hour, ServiceLifetime.switchOffUntil(nowWall = hour, event = event))
        assertEquals(13 * hour, ServiceLifetime.switchOffUntil(nowWall = hour, event = null))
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
    fun tech_log_rotates_and_caps_size() {
        val log = TechLog(tmp.root, maxBytes = 1_000) { 0L }
        repeat(200) { log.log("radio", "message number $it with some padding") }
        val files = tmp.root.listFiles()!!.filter { it.name.startsWith("tech") }
        assertTrue(files.sumOf { it.length() } <= 2_000 + 200)
        val export = log.export(tmp.newFolder("out"))
        assertTrue(export.readText().contains("message number 199"))
        assertFalse(export.readText().contains("message number 0 "))
    }
}
