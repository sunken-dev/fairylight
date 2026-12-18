package fairylight.sunken.dev.ui.team

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import fairylight.core.MessageId
import fairylight.core.team.ChatMessage
import fairylight.core.team.TeamMessage

/** What a press of Send or a confirmed delete hands to the team; [TooLate] when the message's 5 minutes are over. */
internal sealed interface ChatOutgoing {
    data class Message(val text: String, val replyTo: MessageId?) : ChatOutgoing

    data class Edit(val id: MessageId, val text: String) : ChatOutgoing

    data class Delete(val id: MessageId) : ChatOutgoing

    data object TooLate : ChatOutgoing
}

/**
 * The chat's own state beside its messages: the draft in the input, the message it answers or the
 * own message it edits, the long-pressed message whose actions are open, the one waiting for its
 * delete to be confirmed, and the sender whose messages are highlighted. Starting a reply ends an
 * edit; an edit puts the draft aside and gives it back once it ends; only own messages within
 * [TeamMessage.EDIT_WINDOW_MILLIS] are edited or deleted (ChatMessage.changeableBy), checked again
 * when the edit is saved or the delete confirmed. A new text that comes too late stays in the input,
 * to go out as a new message; the draft the edit put aside comes back once that text is sent or
 * cleared.
 */
@Stable
internal class ChatState {
    var draft by mutableStateOf("")
        private set
    var replyTo by mutableStateOf<MessageId?>(null)
        private set
    var editing by mutableStateOf<MessageId?>(null)
        private set
    private var draftAside = ""
    /** Drafts that come back into the input, last first, once the text in it is sent or cleared. */
    private val draftsLater = ArrayList<String>()
    /** What the input held right after the last edit went to the team: the draft that edit gave back. */
    private var draftGivenBack: String? = null
    var acting by mutableStateOf<MessageId?>(null)
        private set
    var deleting by mutableStateOf<MessageId?>(null)
        private set
    var highlightedMember by mutableStateOf<Long?>(null)
        private set

    /** The message whose reactions are listed. */
    var showingReactions by mutableStateOf<MessageId?>(null)
        private set

    /** The message every emoji is offered for. */
    var pickingReaction by mutableStateOf<MessageId?>(null)
        private set

    fun type(text: String) {
        draft = text.take(TeamMessage.MAX_BROADCAST_LENGTH)
        if (draft.isEmpty() && editing == null) draft = draftsLater.removeLastOrNull().orEmpty()
    }

    fun startReply(id: MessageId) {
        endEdit()
        replyTo = id
    }

    fun cancelReply() {
        replyTo = null
    }

    fun startEdit(message: ChatMessage, myMember: Long?, nowWall: Long) {
        if (!message.changeableBy(myMember, nowWall)) return
        if (editing == null) draftAside = draft
        replyTo = null
        editing = message.id
        draft = message.text
    }

    fun endEdit() {
        if (editing == null) return
        editing = null
        draft = draftAside
        draftAside = ""
    }

    /**
     * What Send hands to the team at [nowWall], if anything, and the input after it. An edit of a
     * message no longer on this phone sends nothing, and its new text never goes out as a new message.
     */
    fun send(messages: Map<MessageId, ChatMessage>, myMember: Long?, nowWall: Long): ChatOutgoing? {
        val id = editing
        if (id != null) {
            val edited = messages[id]
            val text = draft
            if (edited == null || text.isBlank() || text.trim() == edited.text) {
                endEdit()
                return null
            }
            if (!edited.changeableBy(myMember, nowWall)) {
                if (draftAside.isNotEmpty()) draftsLater += draftAside
                editing = null
                draftAside = ""
                draft = text
                return ChatOutgoing.TooLate
            }
            endEdit()
            draftGivenBack = draft
            return ChatOutgoing.Edit(id, text)
        }
        if (draft.isBlank()) return null
        val outgoing = ChatOutgoing.Message(draft, replyTo)
        draft = draftsLater.removeLastOrNull().orEmpty()
        replyTo = null
        return outgoing
    }

    /**
     * The team did not take the edit with [text]: the text goes back into the input, as a new message
     * to send, ahead of the draft the edit gave back. Only into an empty input or one that still holds
     * that draft: what was typed or started since stays as it is.
     */
    fun refused(text: String) {
        if (editing != null) return
        when (draft) {
            "" -> draft = text
            draftGivenBack -> {
                draftsLater += draft
                draft = text
            }
        }
    }

    fun toggleHighlight(member: Long) {
        highlightedMember = if (highlightedMember == member) null else member
    }

    fun openActions(id: MessageId) {
        acting = id
    }

    fun closeActions() {
        acting = null
    }

    fun showReactions(id: MessageId) {
        showingReactions = id
    }

    fun hideReactions() {
        showingReactions = null
    }

    fun pickReaction(id: MessageId) {
        pickingReaction = id
    }

    fun endPicking() {
        pickingReaction = null
    }

    fun askDelete(message: ChatMessage, myMember: Long?, nowWall: Long) {
        if (message.changeableBy(myMember, nowWall)) deleting = message.id
    }

    fun cancelDelete() {
        deleting = null
    }

    /** The delete to hand to the team at [nowWall], once; [ChatOutgoing.TooLate] once the 5 minutes are over. */
    fun confirmDelete(messages: Map<MessageId, ChatMessage>, myMember: Long?, nowWall: Long): ChatOutgoing? {
        val id = deleting ?: return null
        deleting = null
        val message = messages[id]?.takeUnless { it.deleted } ?: return null
        return if (message.changeableBy(myMember, nowWall)) ChatOutgoing.Delete(id) else ChatOutgoing.TooLate
    }

    companion object {
        fun save(state: ChatState): List<Any?> = with(state) {
            listOf(draft, replyTo?.value, editing?.value, draftAside, acting?.value, deleting?.value, highlightedMember, ArrayList(draftsLater), showingReactions?.value, pickingReaction?.value)
        }

        fun restore(saved: List<Any?>): ChatState = ChatState().apply {
            draft = saved[0] as String
            replyTo = (saved[1] as Long?)?.let(::MessageId)
            editing = (saved[2] as Long?)?.let(::MessageId)
            draftAside = saved[3] as String
            acting = (saved[4] as Long?)?.let(::MessageId)
            deleting = (saved[5] as Long?)?.let(::MessageId)
            highlightedMember = saved[6] as Long?
            (saved[7] as List<*>).mapTo(draftsLater) { it as String }
            showingReactions = (saved[8] as Long?)?.let(::MessageId)
            pickingReaction = (saved[9] as Long?)?.let(::MessageId)
        }

        val Saver = listSaver<ChatState, Any?>(save = { save(it) }, restore = { restore(it) })
    }
}

@Composable
internal fun rememberChatState(): ChatState = rememberSaveable(saver = ChatState.Saver) { ChatState() }
