package fairylight.sunken.dev.team

import com.google.crypto.tink.Aead
import fairylight.core.EventId
import fairylight.core.event.CodeFormat
import fairylight.core.event.DecodedCode
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.event.EventStore
import java.io.File

/**
 * The earlier team codes of tonight's event, encrypted like the event itself, so messages sealed with
 * them can still be read after a restart. One line per code: the code, then the fingerprints of its accepted messages.
 */
class OlderTeamCodeStore(file: File, aead: Lazy<Aead?>) {
    private val store = EventStore(file, aead)

    fun load(event: EventId): List<OlderTeamCode> = store.read().orEmpty().lines().mapNotNull { line ->
        val parts = line.split(SEPARATOR)
        val code = (CodeFormat.decode(parts.first()) as? DecodedCode.Team)?.code
        code?.takeIf { it.event.eventId == event && EventKeys.isUsable(it) }
            ?.let { OlderTeamCode(it, parts.drop(1).toSet()) }
    }

    /** False when they could not be stored. */
    fun save(codes: List<OlderTeamCode>): Boolean =
        store.write(codes.joinToString("\n") { older -> (listOf(CodeFormat.encodeTeam(older.code)) + older.accepted).joinToString(SEPARATOR) })

    fun clear() = store.clear()

    private companion object {
        const val SEPARATOR = "\t"
    }
}
