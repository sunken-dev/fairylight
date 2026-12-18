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
    /** The newest pin; earlier ones are replaced by it for good. */
    private var newestPin: TeamMessage.BroadcastPin? = null

    /** When each message was last unpinned, so an unpin counts only against the pin it follows. */
    private val unpinnedAt = object : LinkedHashMap<MessageId, Long>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<MessageId, Long>): Boolean = size > capacity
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

    private val _pinned = MutableStateFlow<PinnedMessage?>(null)

    /** The pinned chat message, while it is here and not deleted. */
    val pinned: StateFlow<PinnedMessage?> = _pinned.asStateFlow()

    /** Members in guest mode are not listed until they switch back. */
    val statuses: StateFlow<List<MemberStatus>> = _statuses.asStateFlow()
    private val _missing = MutableStateFlow<List<MissingPerson>>(emptyList())

    /** Open first, newest first. */
    val missing: StateFlow<List<MissingPerson>> = _missing.asStateFlow()

    @Synchronized
    fun onMessage(message: TeamMessage) {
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
                publishChat()
            }
            is TeamMessage.BroadcastEdit -> if (change(message)) publishChat()
            is TeamMessage.BroadcastDelete -> if (change(message)) publishChat()
            is TeamMessage.BroadcastReaction -> if (react(message)) publishChat()
            is TeamMessage.BroadcastPin -> pin(message)
            is TeamMessage.Status -> {
                val known = statusByMember[message.member]
                if (known == null || message.atWall >= known.lastHeardWall) {
                    if (known == null && statusByMember.size >= capacity) return
                    statusByMember[message.member] = MemberStatus(message.member, message.name, message.busy, message.atWall, message.pronouns, message.left, message.offDuty)
                    _statuses.value = statusByMember.values.filterNot { it.offDuty }.sortedWith(compareBy<MemberStatus> { it.left }.thenBy { it.busy }.thenBy { it.name.lowercase() })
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

    /** Of two pins with the same time the one of the greater message id counts; an unpin at the same time as its pin wins. */
    private fun pin(message: TeamMessage.BroadcastPin) {
        val id = message.broadcastId
        if (message.pinned) {
            val newest = newestPin
            if (newest != null && (message.atWall < newest.atWall || message.atWall == newest.atWall && id.value <= newest.broadcastId.value)) return
            newestPin = message
        } else {
            if ((unpinnedAt[id] ?: Long.MIN_VALUE) >= message.atWall) return
            unpinnedAt[id] = message.atWall
        }
        publishPinned()
    }

    private fun publishPinned() {
        val pin = newestPin
        val shown = pin?.let { broadcastById[it.broadcastId] }
        val unpinned = pin != null && (unpinnedAt[pin.broadcastId] ?: Long.MIN_VALUE) >= pin.atWall
        _pinned.value = if (pin == null || shown == null || shown.deleted || unpinned) null else PinnedMessage(pin.broadcastId, pin.name, pin.atWall)
    }

    private fun publishChat() {
        _broadcasts.value = broadcastById.values.sortedByDescending { it.atWall }
        publishPinned()
    }

    private fun publishMissing() {
        _missing.value = missingById.values.sortedWith(compareBy<MissingPerson> { !it.open }.thenByDescending { it.atWall })
    }

    private companion object {
        const val MAX_ENTRIES = 500

        /** Edits and deletes kept per message that has not arrived yet. */
        const val MAX_EARLY_CHANGES = 8
    }
}
