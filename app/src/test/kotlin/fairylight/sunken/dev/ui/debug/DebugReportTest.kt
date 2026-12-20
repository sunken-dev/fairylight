package fairylight.sunken.dev.ui.debug

import fairylight.core.PeerId
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.service.TechLog
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Base64

@OptIn(ExperimentalCoroutinesApi::class)
class DebugReportTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val headings = ReportHeadings(
        DebugTopic.entries.associateWith { it.name.lowercase() },
        peers = "peers",
        noPeers = "no peers",
        messages = "messages",
        noMessages = "no messages",
        log = "log",
    )
    private val team = DebugSample.team
    private val ui = DebugUi(
        sections = debugSections(DebugSample.facts(mode = EventMode.Team(team), teamFacts = TeamFacts(listOf(42_000), 1))),
        peers = listOf(PeerRow(PeerId(0x0a1b2c3d), -61, 12), PeerRow(PeerId(0x7e7e0001), null, null)),
        messages = listOf(MessageRow("GuestAlert", 5, origin = 0x12345678, hops = 1)),
    )

    @Test
    fun the_report_has_every_part_of_the_screen_in_order() {
        val report = debugReport(ui, headings)

        val positions = (DebugTopic.entries.map { it.name.lowercase() } + listOf("peers", "messages", "log")).map { report.lines().indexOf(it) }
        assertTrue(report, positions.all { it >= 0 })
        assertEquals(positions.sorted(), positions)
        assertTrue(report, report.contains("role: team"))
        assertTrue(report, report.contains("2c3d · -61 dBm · synced 12s ago"))
        assertTrue(report, report.contains("0001 · signal unknown · never synced"))
        assertTrue(report, report.contains("GuestAlert · 5s · from 5678 · hops 1"))
    }

    @Test
    fun an_empty_part_says_so() {
        val report = debugReport(ui.copy(peers = emptyList(), messages = emptyList()), headings)

        assertTrue(report, report.contains("peers\nno peers\n"))
        assertTrue(report, report.contains("messages\nno messages\n"))
    }

    @Test
    fun a_populated_phone_exports_no_personal_data() = runTest {
        val log = TechLog(tmp.newFolder("log"), writer = StandardTestDispatcher(testScheduler))
        log.log("radio", "connect not permitted: 4C:2E:FE:01:9A:BC")

        val export = log.export(tmp.newFolder("out"), debugReport(ui, headings))!!.readText()

        assertTrue(export, export.contains("radio connect not permitted: <address>"))
        val secrets = listOf(
            "Secret Garden Party", "Dancefloor", "Garden",
            "4C:2E", "00:11:22", "44:55",
            "1234abcd", "12345678", "0a1b2c3d", "7e7e0001",
        ) + listOf(team.teamKey, team.signingKey, team.wristPrivateKey).flatMap { key ->
            listOf(key.joinToString("") { "%02x".format(it) }, Base64.getEncoder().encodeToString(key))
        }
        secrets.forEach { assertFalse("$it in the export", export.contains(it, ignoreCase = true)) }
    }
}
