package fairylight.sunken.dev.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TechLogTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun clearing_deletes_every_log_file() {
        val dir = tmp.newFolder()
        val log = TechLog(dir, maxBytes = 40)
        repeat(5) { log.log("radio", "message $it from peer 42") }
        log.clear()
        assertFalse(File(dir, "tech.log").exists())
        assertFalse(File(dir, "tech.1.log").exists())
    }

    @Test
    fun a_log_that_cannot_be_written_loses_the_line_without_failing() {
        val blocked = tmp.newFile("not-a-folder")
        val log = TechLog(blocked)

        log.log("radio", "started")
        val export = log.export(File(blocked, "out"))

        assertEquals(null, export)
    }
}
