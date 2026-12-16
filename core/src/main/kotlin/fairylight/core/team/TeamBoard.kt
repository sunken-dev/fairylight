package fairylight.core.team

import fairylight.core.MessageId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** [left]: the member left the event (their last status says so). [offDuty]: the member switched to guest mode. */
data class MemberStatus(
    val member: Long,
    val name: String,
    val busy: Boolean,
    val lastHeardWall: Long,
    val pronouns: String? = null,
    val left: Boolean = false,
    val offDuty: Boolean = false,
)

data class MissingPerson(
    val id: MessageId,
    val who: String,
    val note: String,
    val by: String,
    val atWall: Long,
    val foundBy: String? = null,
    val foundAtWall: Long? = null,
) {
    val open: Boolean get() = foundBy == null
}

/** Broadcasts, team members' status and missing persons, as every team phone sees them. Times are sender times (atWall). */
class TeamBoard {
    private val broadcastById = LinkedHashMap<MessageId, TeamMessage.Broadcast>()
    private val statusByMember = HashMap<Long, MemberStatus>()
    private val missingById = LinkedHashMap<MessageId, MissingPerson>()
    private val earlyFound = object : LinkedHashMap<MessageId, TeamMessage.Found>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<MessageId, TeamMessage.Found>): Boolean = size > MAX_ENTRIES
    }

    private val _broadcasts = MutableStateFlow<List<TeamMessage.Broadcast>>(emptyList())
    val broadcasts: StateFlow<List<TeamMessage.Broadcast>> = _broadcasts.asStateFlow()
    private val _statuses = MutableStateFlow<List<MemberStatus>>(emptyList())

    /** Members in guest mode are not listed until they switch back. */
    val statuses: StateFlow<List<MemberStatus>> = _statuses.asStateFlow()
    private val _missing = MutableStateFlow<List<MissingPerson>>(emptyList())

    /** Open first, newest first. */
    val missing: StateFlow<List<MissingPerson>> = _missing.asStateFlow()

    @Synchronized
    fun onMessage(message: TeamMessage) {
        when (message) {
            is TeamMessage.Broadcast -> if (message.id !in broadcastById) {
                broadcastById[message.id] = message
                if (broadcastById.size > MAX_ENTRIES) broadcastById.values.minByOrNull { it.atWall }?.let { broadcastById.remove(it.id) }
                _broadcasts.value = broadcastById.values.sortedByDescending { it.atWall }
            }
            is TeamMessage.Status -> {
                val known = statusByMember[message.member]
                if (known == null || message.atWall >= known.lastHeardWall) {
                    if (known == null && statusByMember.size >= MAX_ENTRIES) return
                    statusByMember[message.member] = MemberStatus(message.member, message.name, message.busy, message.atWall, message.pronouns, message.left, message.offDuty)
                    _statuses.value = statusByMember.values.filterNot { it.offDuty }.sortedWith(compareBy<MemberStatus> { it.left }.thenBy { it.busy }.thenBy { it.name.lowercase() })
                }
            }
            is TeamMessage.Missing -> if (message.id !in missingById) {
                var person = MissingPerson(message.id, message.who, message.note, message.by, message.atWall)
                earlyFound.remove(message.id)?.let { person = person.copy(foundBy = it.by, foundAtWall = it.atWall) }
                missingById[message.id] = person
                if (missingById.size > MAX_ENTRIES) {
                    // Found people go first; open ones only when nothing else is left.
                    val victim = missingById.values.filter { !it.open }.minByOrNull { it.atWall } ?: missingById.values.minBy { it.atWall }
                    missingById.remove(victim.id)
                }
                publishMissing()
            }
            is TeamMessage.Found -> {
                val person = missingById[message.missingId]
                if (person == null) {
                    earlyFound[message.missingId] = message
                } else if (person.open) {
                    missingById[message.missingId] = person.copy(foundBy = message.by, foundAtWall = message.atWall)
                    publishMissing()
                }
            }
            else -> Unit
        }
    }

    private fun publishMissing() {
        _missing.value = missingById.values.sortedWith(compareBy<MissingPerson> { !it.open }.thenByDescending { it.atWall })
    }

    private companion object {
        const val MAX_ENTRIES = 500
    }
}
