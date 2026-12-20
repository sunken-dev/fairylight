package fairylight.sunken.dev.service

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TechLogTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun logging_leaves_the_writing_to_the_background_writer() = runTest {
        val dir = tmp.newFolder()
        val log = TechLog(dir, writer = StandardTestDispatcher(testScheduler))

        log.log("radio", "started")

        assertFalse("nothing written on the caller's thread", File(dir, "tech.log").exists())
        runCurrent()
        assertTrue(File(dir, "tech.log").readText().contains("radio started"))
    }

    @Test
    fun the_export_holds_every_line_logged_before_it() = runTest {
        val log = TechLog(tmp.newFolder(), writer = StandardTestDispatcher(testScheduler))
        log.log("radio", "first")
        log.log("radio", "second")

        val export = log.export()!!.readText()

        assertTrue(export, export.contains("radio first") && export.indexOf("radio second") > export.indexOf("radio first"))
    }

    @Test
    fun addresses_never_reach_the_log() = runTest {
        val log = TechLog(tmp.newFolder(), writer = StandardTestDispatcher(testScheduler))
        log.log("radio", "connect not permitted: 4C:2E:FE:01:9A:BC")

        val export = log.export()!!.readText()

        assertTrue(export, export.contains("radio connect not permitted: <address>"))
        assertFalse(export, export.contains("4C:2E"))
    }

    @Test
    fun a_line_already_scrubbed_is_logged_as_it_is() = runTest {
        val log = TechLog(tmp.newFolder(), writer = StandardTestDispatcher(testScheduler))
        log.logScrubbed("wifi", "attach failed: ${Redaction.ADDRESS}")

        val export = log.export()!!.readText()

        assertTrue(export, export.contains("wifi attach failed: <address>"))
    }

    @Test
    fun clearing_deletes_every_log_file() = runTest {
        val dir = tmp.newFolder()
        val log = TechLog(dir, maxBytes = 40, writer = StandardTestDispatcher(testScheduler))
        repeat(5) { log.log("radio", "message $it from peer 42") }

        log.clear()
        runCurrent()

        assertFalse(File(dir, "tech.log").exists())
        assertFalse(File(dir, "tech.1.log").exists())
    }

    @Test
    fun clearing_deletes_the_shared_report() = runTest {
        val out = tmp.newFolder("out")
        val log = TechLog(tmp.newFolder(), exportDir = out, writer = StandardTestDispatcher(testScheduler))
        log.log("radio", "started")
        val report = log.export()!!

        log.clear()
        runCurrent()

        assertFalse(report.exists())
    }

    @Test
    fun a_report_shared_over_an_hour_before_the_app_starts_is_deleted_and_a_newer_one_kept() = runTest {
        val out = tmp.newFolder("out")
        val report = File(out, "fairylight-debug.txt").apply { writeText("old") }
        val olderVersionsReport = File(out, "fairylight-tech-log.txt").apply { writeText("old") }
        val now = report.lastModified()

        TechLog(tmp.newFolder(), exportDir = out, wallClock = { now + 30 * 60_000L }, writer = StandardTestDispatcher(testScheduler))
        runCurrent()
        assertTrue("shared half an hour ago, maybe still being sent", report.exists())
        assertFalse(olderVersionsReport.exists())

        TechLog(tmp.newFolder(), exportDir = out, wallClock = { now + 61 * 60_000L }, writer = StandardTestDispatcher(testScheduler))
        runCurrent()
        assertFalse(report.exists())
    }

    @Test
    fun a_log_that_cannot_be_written_loses_the_line_without_failing() = runTest {
        val blocked = tmp.newFile("not-a-folder")
        val log = TechLog(blocked, writer = StandardTestDispatcher(testScheduler))

        log.log("radio", "started")
        val export = log.export()

        assertEquals(null, export)
    }
}
