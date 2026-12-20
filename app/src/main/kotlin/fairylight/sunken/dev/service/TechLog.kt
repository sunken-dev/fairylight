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
 * deleted when the phone leaves its event.
 * One background [writer] does all file work in call order, so logging never blocks its caller;
 * a log that cannot be written (full disk) loses lines and never fails.
 */
class TechLog(
    private val dir: File,
    private val maxBytes: Long = 256 * 1_024L,
    private val wallClock: () -> Long = System::currentTimeMillis,
    private val writer: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
) {
    private val current = File(dir, "tech.log")
    private val previous = File(dir, "tech.1.log")
    private val scope = CoroutineScope(SupervisorJob() + writer)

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

    /** Deletes the log, e.g. when the phone leaves its event (it names messages and phones of it). */
    fun clear() {
        scope.launch {
            current.delete()
            previous.delete()
        }
    }

    /** [header], then both files in order with every line logged before, as one text file in [outDir] for sharing; null when it could not be written. */
    suspend fun export(outDir: File, header: String = ""): File? = withContext(writer) {
        try {
            outDir.mkdirs()
            val out = File(outDir, "fairylight-debug.txt")
            out.writeText(header)
            listOf(previous, current).filter(File::exists).forEach { out.appendText(it.readText()) }
            out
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
}
