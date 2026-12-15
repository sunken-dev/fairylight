package fairylight.sunken.dev.service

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
}
