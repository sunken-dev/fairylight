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

/** The chat message pinned for the whole team, by whom and when. */
data class PinnedMessage(val id: MessageId, val by: String, val atWall: Long)

/** [member]'s reaction to a chat message, with the [name] they had when reacting. */
data class Reaction(val member: Long, val name: String, val emoji: String, val atWall: Long)

/**
 * A team chat message as the team sees it: [text] after its sender's latest edit ([edited]). A
 * [deleted] one keeps its place without its text, so replies to it still make sense.
 */
data class ChatMessage(
    val id: MessageId,
    val atWall: Long,
    val text: String,
    val from: String,
    val member: Long = 0,
    val replyTo: MessageId? = null,
    val edited: Boolean = false,
    val deleted: Boolean = false,
    /** One per member who reacted, oldest first; none once deleted. */
    val reactions: List<Reaction> = emptyList(),
) {
    /** Whether [member] may still edit or delete this message at [nowWall]: only its sender, within [TeamMessage.EDIT_WINDOW_MILLIS], never once deleted. */
    fun changeableBy(member: Long?, nowWall: Long): Boolean =
        !deleted && member == this.member && nowWall - atWall in 0..TeamMessage.EDIT_WINDOW_MILLIS
}

/**
 * Broadcasts, team members' status and missing persons, as every team phone sees them. Times are
 * sender times (atWall). Each list keeps at most [capacity] entries.
 */
class TeamBoard(private val capacity: Int = MAX_ENTRIES) {
    private val broadcastById = LinkedHashMap<MessageId, ChatMessage>()

    /**
     * When each chat message was last edited (sender time), so an older edit that arrives late never
     * wins. Of two edits with the same time the greater text wins, so every phone ends the same.
     */
    private val editedAt = HashMap<MessageId, Long>()

    /** Edits and deletes that arrived before their message, applied once it comes. */
    private val earlyChanges = object : LinkedHashMap<MessageId, MutableList<TeamMessage>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<MessageId, MutableList<TeamMessage>>): Boolean = size > capacity
    }
    /** Each member's newest reaction (emoji null: taken back) per chat message here. */
    private val reactionsById = HashMap<MessageId, HashMap<Long, TeamMessage.BroadcastReaction>>()

    /** The same for messages not here yet, handed over once they come. */
    private val waitingReactions = object : LinkedHashMap<MessageId, HashMap<Long, TeamMessage.BroadcastReaction>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<MessageId, HashMap<Long, TeamMessage.BroadcastReaction>>): Boolean = size > capacity
    }
    /** Each message's newest pin or unpin; the newer counts, of two at the same time the unpin. */
    private val pinById = object : LinkedHashMap<MessageId, TeamMessage.BroadcastPin>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<MessageId, TeamMessage.BroadcastPin>): Boolean = size > capacity
    }
    private val statusByMember = HashMap<Long, MemberStatus>()
    private val missingById = LinkedHashMap<MessageId, MissingPerson>()
    private val earlyFound = object : LinkedHashMap<MessageId, TeamMessage.Found>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<MessageId, TeamMessage.Found>): Boolean = size > capacity
    }

    private val _broadcasts = MutableStateFlow<List<ChatMessage>>(emptyList())

    /** The chat, newest first. */
    val broadcasts: StateFlow<List<ChatMessage>> = _broadcasts.asStateFlow()
    private val _statuses = MutableStateFlow<List<MemberStatus>>(emptyList())

    private val _pinned = MutableStateFlow<List<PinnedMessage>>(emptyList())

    /** The pinned chat messages that are here and not deleted, the newest pin first, at most [MAX_PINNED]. */
    val pinned: StateFlow<List<PinnedMessage>> = _pinned.asStateFlow()

    /** Members in guest mode are not listed until they switch back. */
    val statuses: StateFlow<List<MemberStatus>> = _statuses.asStateFlow()
    private val _missing = MutableStateFlow<List<MissingPerson>>(emptyList())

    /** Open first, newest first. */
    val missing: StateFlow<List<MissingPerson>> = _missing.asStateFlow()

    /** Which lists changed since they were last published. */
    private var chatChanged = false
    private var pinsChanged = false
    private var statusesChanged = false
    private var missingChanged = false

    fun onMessage(message: TeamMessage) = onMessages(listOf(message))

    /** Applies [messages] in order and publishes each list that changed once, e.g. for the chat kept from before a restart. */
    @Synchronized
    fun onMessages(messages: List<TeamMessage>) {
        messages.forEach(::apply)
        publish()
    }

    private fun apply(message: TeamMessage) {
        when (message) {
            is TeamMessage.Broadcast -> if (message.id !in broadcastById) {
                broadcastById[message.id] = ChatMessage(message.id, message.atWall, message.text, message.from, message.member, message.replyTo)
                earlyChanges.remove(message.id)?.forEach(::change)
                waitingReactions.remove(message.id)?.let { reactions ->
                    val shown = broadcastById.getValue(message.id)
                    if (!shown.deleted) {
                        reactionsById[message.id] = reactions
                        broadcastById[message.id] = shown.copy(reactions = shownReactions(reactions))
                    }
                }
                if (broadcastById.size > capacity) {
                    broadcastById.values.minByOrNull { it.atWall }?.let {
                        broadcastById.remove(it.id)
                        editedAt.remove(it.id)
                        reactionsById.remove(it.id)
                    }
                }
                chatChanged = true
            }
            is TeamMessage.BroadcastEdit -> if (change(message)) chatChanged = true
            is TeamMessage.BroadcastDelete -> if (change(message)) chatChanged = true
            is TeamMessage.BroadcastReaction -> if (react(message)) chatChanged = true
            is TeamMessage.BroadcastPin -> pin(message)
            is TeamMessage.Status -> {
                val known = statusByMember[message.member]
                if (known == null || message.atWall >= known.lastHeardWall) {
                    if (known == null && statusByMember.size >= capacity) return
                    statusByMember[message.member] = MemberStatus(message.member, message.name, message.busy, message.atWall, message.pronouns, message.left, message.offDuty)
                    statusesChanged = true
                }
            }
            is TeamMessage.Missing -> if (message.id !in missingById) {
                var person = MissingPerson(message.id, message.who, message.note, message.by, message.atWall)
                earlyFound.remove(message.id)?.let { person = person.copy(foundBy = it.by, foundAtWall = it.atWall) }
                missingById[message.id] = person
                if (missingById.size > capacity) {
                    // Found people go first; open ones only when nothing else is left.
                    val victim = missingById.values.filter { !it.open }.minByOrNull { it.atWall } ?: missingById.values.minBy { it.atWall }
                    missingById.remove(victim.id)
                }
                missingChanged = true
            }
            is TeamMessage.Found -> {
                val person = missingById[message.missingId]
                if (person == null) {
                    earlyFound[message.missingId] = message
                } else if (person.open) {
                    missingById[message.missingId] = person.copy(foundBy = message.by, foundAtWall = message.atWall)
                    missingChanged = true
                }
            }
            else -> Unit
        }
    }

    /**
     * Applies an edit or delete when its sender sent the message, within
     * [TeamMessage.EDIT_WINDOW_MILLIS] of it; true when the chat changed. One for a message not
     * here yet waits for it.
     */
    private fun change(message: TeamMessage): Boolean {
        val (id, member) = when (message) {
            is TeamMessage.BroadcastEdit -> message.broadcastId to message.member
            is TeamMessage.BroadcastDelete -> message.broadcastId to message.member
            else -> return false
        }
        val shown = broadcastById[id]
        if (shown == null) {
            val waiting = earlyChanges.getOrPut(id) { ArrayList() }
            if (waiting.size < MAX_EARLY_CHANGES) waiting += message
            return false
        }
        if (!shown.changeableBy(member, message.atWall)) return false
        broadcastById[id] = when (message) {
            is TeamMessage.BroadcastEdit -> {
                val lastEdit = editedAt[id]
                if (lastEdit != null && (message.atWall < lastEdit || message.atWall == lastEdit && message.text <= shown.text)) return false
                editedAt[id] = message.atWall
                shown.copy(text = message.text, edited = true)
            }
            else -> {
                reactionsById.remove(id)
                shown.copy(text = "", deleted = true, reactions = emptyList())
            }
        }
        return true
    }

    /**
     * Keeps a member's newest reaction to a message, also one that comes before the message; of two
     * with the same time the greater emoji wins, so every phone ends the same. True when the chat
     * changed. A deleted message takes none.
     */
    private fun react(message: TeamMessage.BroadcastReaction): Boolean {
        val id = message.broadcastId
        val shown = broadcastById[id]
        if (shown?.deleted == true) return false
        val byMember = if (shown == null) waitingReactions.getOrPut(id) { HashMap() } else reactionsById.getOrPut(id) { HashMap() }
        val known = byMember[message.member]
        if (known == null && byMember.size >= capacity) return false
        if (known != null && (message.atWall < known.atWall || message.atWall == known.atWall && message.emoji.orEmpty() <= known.emoji.orEmpty())) return false
        byMember[message.member] = message
        if (shown == null) return false
        broadcastById[id] = shown.copy(reactions = shownReactions(byMember))
        return true
    }

    private fun shownReactions(byMember: Map<Long, TeamMessage.BroadcastReaction>): List<Reaction> =
        byMember.values
            .mapNotNull { reaction -> reaction.emoji?.let { Reaction(reaction.member, reaction.name, it, reaction.atWall) } }
            .sortedWith(compareBy<Reaction> { it.atWall }.thenBy { it.member })

    private fun pin(message: TeamMessage.BroadcastPin) {
        val known = pinById[message.broadcastId]
        if (known != null && (message.atWall < known.atWall || message.atWall == known.atWall && (message.pinned || !known.pinned))) return
        pinById[message.broadcastId] = message
        pinsChanged = true
    }

    private fun publish() {
        if (chatChanged) _broadcasts.value = broadcastById.values.sortedByDescending { it.atWall }
        if (chatChanged || pinsChanged) publishPinned()
        if (statusesChanged) {
            _statuses.value = statusByMember.values.filterNot { it.offDuty }.sortedWith(compareBy<MemberStatus> { it.left }.thenBy { it.busy }.thenBy { it.name.lowercase() })
        }
        if (missingChanged) _missing.value = missingById.values.sortedWith(compareBy<MissingPerson> { !it.open }.thenByDescending { it.atWall })
        chatChanged = false
        pinsChanged = false
        statusesChanged = false
        missingChanged = false
    }

    private fun publishPinned() {
        _pinned.value = pinById.values
            .filter { it.pinned && broadcastById[it.broadcastId]?.deleted == false }
            .sortedWith(compareByDescending<TeamMessage.BroadcastPin> { it.atWall }.thenByDescending { it.broadcastId.value })
            .take(MAX_PINNED)
            .map { PinnedMessage(it.broadcastId, it.name, it.atWall) }
    }

    companion object {
        /** Pinned messages shown at once; pinning one more replaces the oldest (TeamSession.pin). */
        const val MAX_PINNED = 3

        /** Entries each list keeps unless the board is given another capacity. */
        const val MAX_ENTRIES = 500

        /** Edits and deletes kept per message that has not arrived yet. */
        const val MAX_EARLY_CHANGES = 8
    }
}
