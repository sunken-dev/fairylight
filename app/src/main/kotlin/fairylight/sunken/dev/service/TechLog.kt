package fairylight.sunken.dev.service

import java.io.File
import java.io.IOException
import java.time.Instant

/**
 * Technical log for field tests: radio, service and sync events only — never names, wrist
 * numbers or message contents. Two rotating files, deleted when the phone leaves its event.
 * A log that cannot be written (full disk) loses lines; it never fails its caller.
 */
class TechLog(private val dir: File, private val maxBytes: Long = 256 * 1_024L, private val wallClock: () -> Long = System::currentTimeMillis) {
    private val current = File(dir, "tech.log")
    private val previous = File(dir, "tech.1.log")

    @Synchronized
    fun log(tag: String, message: String) {
        try {
            dir.mkdirs()
            current.appendText("${Instant.ofEpochMilli(wallClock())} $tag $message\n")
            if (current.length() > maxBytes) {
                previous.delete()
                current.renameTo(previous)
            }
        } catch (_: IOException) {
        }
    }

    /** Deletes the log, e.g. when the phone leaves its event (it names messages and phones of it). */
    @Synchronized
    fun clear() {
        current.delete()
        previous.delete()
    }

    /** Both files in order, as one text file in [outDir], for sharing; null when it could not be written. */
    @Synchronized
    fun export(outDir: File): File? = try {
        outDir.mkdirs()
        val out = File(outDir, "fairylight-tech-log.txt")
        out.writeText("")
        listOf(previous, current).filter(File::exists).forEach { out.appendText(it.readText()) }
        out
    } catch (_: IOException) {
        null
    }
}
