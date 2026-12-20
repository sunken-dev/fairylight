package fairylight.sunken.dev.service

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.Instant

/**
 * Technical log for field tests: radio, service and sync events only — never names, wrist
 * numbers or message contents; every line passes [Redaction.scrub]. Two rotating files,
 * deleted when the phone leaves its event, as is the shared report in [exportDir]. A report
 * shared more than an hour before the app starts is deleted then.
 * One background [writer] does all file work in call order, so logging never blocks its caller;
 * a log that cannot be written (full disk) loses lines and never fails.
 */
class TechLog(
    private val dir: File,
    /** Where [export] writes the report to share. */
    private val exportDir: File = File(dir, "export"),
    private val maxBytes: Long = 256 * 1_024L,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val writer: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
) {
    private val current = File(dir, "tech.log")
    private val previous = File(dir, "tech.1.log")
    private val scope = CoroutineScope(SupervisorJob() + writer)
    private val exported = File(exportDir, "fairylight-debug.txt")

    /** The report file of app versions that shared only the log. */
    private val exportedBefore = File(exportDir, "fairylight-tech-log.txt")

    init {
        scope.launch {
            exportedBefore.delete()
            if (exported.exists() && wallClock() - exported.lastModified() > STALE_EXPORT_MILLIS) exported.delete()
        }
    }

    /** Logs [message] after [Redaction.scrub], which runs on the writer, not on the caller's thread. */
    fun log(tag: String, message: String) {
        val at = wallClock()
        scope.launch { append(line(at, tag, Redaction.scrub(message))) }
    }

    /** Logs [message] that has already passed [Redaction.scrub] as it is. */
    fun logScrubbed(tag: String, message: String) {
        val at = wallClock()
        scope.launch { append(line(at, tag, message)) }
    }

    private fun line(at: Long, tag: String, message: String) = "${Instant.ofEpochMilli(at)} $tag $message\n"

    /** Deletes the log and the shared report, e.g. when the phone leaves its event (they name messages and phones of it). */
    fun clear() {
        scope.launch {
            current.delete()
            previous.delete()
            exported.delete()
        }
    }

    /** [header], then both files in order with every line logged before, as one text file in [exportDir] for sharing; null when it could not be written. */
    suspend fun export(header: String = ""): File? = withContext(writer) {
        try {
            exportDir.mkdirs()
            exported.writeText(header)
            listOf(previous, current).filter(File::exists).forEach { exported.appendText(it.readText()) }
            exported
        } catch (_: IOException) {
            null
        }
    }

    private fun append(line: String) {
        try {
            dir.mkdirs()
            current.appendText(line)
            if (current.length() > maxBytes) {
                previous.delete()
                current.renameTo(previous)
            }
        } catch (_: IOException) {
        }
    }

    private companion object {
        const val STALE_EXPORT_MILLIS = 60 * 60 * 1_000L
    }
}
