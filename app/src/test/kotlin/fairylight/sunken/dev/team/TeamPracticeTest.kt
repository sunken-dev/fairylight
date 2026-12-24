package fairylight.sunken.dev.team

import fairylight.core.MonotonicClock
import fairylight.core.ZoneId
import fairylight.core.team.TeamAlertPhase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TeamPracticeTest {
    @Test
    fun the_guide_follows_alert_coming_and_sighting() = runTest {
        val practice = TeamPracticeSession(backgroundScope, MonotonicClock { testScheduler.currentTime }, eventName = "Team tour", zones = listOf("Bar", "Main room", "Garden"), fallbackName = "Team", wallClock = { 1_765_000_000_000 + testScheduler.currentTime })
        runCurrent()
        assertEquals(TeamTutorialStep.WAIT_FOR_ALERT, practice.step.value)
        advanceTimeBy(TeamPracticeSession.ALERT_AFTER_MILLIS + 100)
        runCurrent()
        val alert = practice.session.inbox.alerts.value.single()
        assertEquals(TeamTutorialStep.TAP_COMING, practice.step.value)
        practice.session.imComing(alert.id)
        runCurrent()
        assertEquals(TeamAlertPhase.COMING, practice.session.inbox.alerts.value.single().phase)
        assertEquals(TeamTutorialStep.REPORT_SIGHTING, practice.step.value)
        practice.session.reportSighting(null, ZoneId(1))
        runCurrent()
        assertEquals(TeamTutorialStep.DONE, practice.step.value)
        practice.close()
    }

    @Test
    fun the_practice_event_has_the_name_and_zones_it_was_given() = runTest {
        val zones = listOf("Bar", "Hauptraum", "Garten")

        val practice = TeamPracticeSession(backgroundScope, MonotonicClock { testScheduler.currentTime }, eventName = "Team-Tour", zones = zones, fallbackName = "Team")

        assertEquals("Team-Tour", practice.team.event.name)
        assertEquals(zones, practice.team.event.zones)
        assertEquals("nothing can be sent to guests in practice", false, practice.team.event.publicAlerts)
        practice.close()
    }
    @Test
    fun a_report_in_practice_is_by_the_name_this_phone_uses_and_by_the_fallback_without_one() = runTest {
        suspend fun reporterWith(name: String?): String {
            val practice = TeamPracticeSession(backgroundScope, MonotonicClock { testScheduler.currentTime }, eventName = "Team tour", zones = listOf("Bar", "Main room"), fallbackName = "Team", reporterName = { name }, wallClock = { 1_765_000_000_000 + testScheduler.currentTime })
            runCurrent()
            practice.session.reportSighting(null, ZoneId(1))
            runCurrent()
            return practice.session.sightings.entries.value.single().reporter.also { practice.close() }
        }

        assertEquals("Mira", reporterWith("Mira"))
        assertEquals("Team", reporterWith(null))
    }
}
