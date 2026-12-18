package fairylight.sunken.dev.team

import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.team.TeamMessage
import java.io.File
import java.io.IOException

/**
 * The calls this team phone saw resolved tonight, kept across restarts: a guest's phone never
 * learns that its call was resolved and keeps offering it, so after a restart it would ring again.
 * One small file for one event: the event id, then one resolution per line. Cleared with the event.
 */
class ResolvedAlertStore(private val file: File) {
    @Synchronized
    fun load(event: EventId): List<TeamMessage.AlertResolved> = try {
        val lines = file.readLines()
        if (lines.firstOrNull() != event.value.toString()) {
            emptyList()
        } else {
            lines.drop(1).mapNotNull { line ->
                val parts = line.split(SEPARATOR, limit = 3)
                val id = parts.getOrNull(0)?.toLongOrNull()
                val at = parts.getOrNull(1)?.toLongOrNull()
                val by = parts.getOrNull(2)
                if (id == null || at == null || by.isNullOrEmpty()) null else TeamMessage.AlertResolved(MessageId(id), at, by)
            }
        }
    } catch (_: IOException) {
        emptyList()
    }

    /** Keeps [resolved] for [event], once; resolutions of an earlier event go. */
    @Synchronized
    fun add(event: EventId, resolved: TeamMessage.AlertResolved) {
        val kept = load(event)
        if (kept.any { it.alertId == resolved.alertId }) return
        val lines = listOf(event.value.toString()) + (kept + resolved).map { listOf(it.alertId.value, it.atWall, it.by.replace('\n', ' ')).joinToString(SEPARATOR) }
        val tmp = File(file.parentFile, file.name + ".tmp")
        try {
            tmp.writeText(lines.joinToString("\n"))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        } catch (_: IOException) {
        }
    }

    @Synchronized
    fun clear() {
        file.delete()
    }

    private companion object {
        /** The name comes last on its line, so a tab in it stays part of it. */
        const val SEPARATOR = "\t"
    }
}
