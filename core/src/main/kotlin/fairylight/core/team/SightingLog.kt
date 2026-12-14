package fairylight.core.team

import fairylight.core.MessageId
import fairylight.core.ZoneId
import fairylight.core.event.GuestIdentity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One report of a suspicious person; [atWall] is when it was made, by the reporter's clock (tamper-proof, see TeamMessage). */
data class SightingEntry(val id: MessageId, val who: String?, val zone: ZoneId, val reporter: String, val atWall: Long, val note: String? = null)

/**
 * Tonight's sightings, so the team sees how often and where someone was already reported.
 * People are matched in the event's [identity]: wrist numbers exactly, names ignoring case
 * and extra spaces. Unknown people never match.
 */
class SightingLog(private val identity: GuestIdentity) {
    private val byId = LinkedHashMap<MessageId, SightingEntry>()
    private val _entries = MutableStateFlow<List<SightingEntry>>(emptyList())
    val entries: StateFlow<List<SightingEntry>> = _entries.asStateFlow()

    @Synchronized
    fun add(entry: SightingEntry) {
        if (entry.id in byId) return
        byId[entry.id] = entry
        _entries.value = byId.values.sortedByDescending { it.atWall }
    }

    /** Earlier sightings of the same person, newest first. */
    fun history(entry: SightingEntry): List<SightingEntry> {
        val key = key(entry.who) ?: return emptyList()
        return entries.value.filter { it.id != entry.id && it.atWall < entry.atWall && key(it.who) == key }
    }

    private fun key(who: String?): String? = who?.let { identity.limit(it).lowercase() }?.takeIf { it.isNotEmpty() }
}
