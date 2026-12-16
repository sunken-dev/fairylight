package fairylight.sunken.dev.guest

import fairylight.core.EventId
import fairylight.core.GuestCancel
import fairylight.core.MessageId
import java.io.File
import java.io.IOException

/**
 * The guest's cancels ("I'm okay now") of tonight's event, so they are offered to the mesh again
 * after a restart: the mesh store lives in memory. Cleared with the event.
 */
class SentCancelStore(private val file: File) {
    fun save(eventId: EventId, cancels: List<GuestCancel>) {
        try {
            file.writeText(cancels.joinToString("\n") { "${eventId.value};${it.alertId.value};${it.secret.toHex()}" })
        } catch (_: IOException) {
        }
    }

    /** The cancels of [eventId]; empty when there are none or the file is damaged. */
    fun load(eventId: EventId): List<GuestCancel> = try {
        if (!file.exists()) {
            emptyList()
        } else {
            file.readLines().filter { it.isNotBlank() }.map { line ->
                val (event, id, secret) = line.split(";").also { require(it.size == 3) { "Bad line" } }
                event.toInt() to GuestCancel(MessageId(id.toLong()), secret.hexToBytes())
            }.filter { it.first == eventId.value }.map { it.second }
        }
    } catch (_: IOException) {
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }

    fun clear() {
        file.delete()
    }
}
