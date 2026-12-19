package fairylight.sunken.dev.team

import com.google.crypto.tink.Aead
import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.team.TeamBoard
import fairylight.core.team.TeamCodec
import fairylight.core.team.TeamMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException

/**
 * Tonight's team chat with its edits, deletes, reactions and pins, kept across restarts: the mesh
 * holds messages in memory only, so a team phone that restarts with no teammate nearby would show
 * an empty chat. One file for one event, encrypted with the key for data at rest (without a key
 * nothing is kept), cleared with the event. Only [load] chooses the event: changes for another
 * event, or after [clear], come too late and are ignored, so a left event's chat never comes back.
 *
 * Only what TeamBoard would show is kept: the sender's own edits and deletes within the edit
 * window, each member's newest reaction and each message's newest pin. A deleted message keeps
 * neither its text nor its other changes.
 *
 * Writes run on [scope] [WRITE_DELAY_MILLIS] after the first change, so a burst of reactions
 * costs one write; the price is that a crash within that pause loses the newest changes. A failed
 * write leaves no file behind and is tried again, the pause doubling up to [MAX_RETRY_DELAY_MILLIS].
 */
class TeamChatStore(
    private val file: File,
    aead: Lazy<Aead?>,
    /** Runs the writes; its dispatcher must allow disk work. */
    private val scope: CoroutineScope,
) {
    private val aead by aead

    /** The event the chat in memory belongs to; null until one is loaded and after [clear]. */
    private var event: EventId? = null

    /** The chat messages here, in the order they came, as on the board, which drops the first of two equally old ones. */
    private val chats = LinkedHashMap<MessageId, Chat>()

    /**
     * Changes of messages not here yet, as the board keeps them: edits and deletes, reactions and
     * pins, each waiting for at most [MAX_MESSAGES] messages, those waiting longest going first.
     */
    private val waitingChanges = LinkedHashMap<MessageId, MutableList<TeamMessage>>()
    private val waitingReactions = LinkedHashMap<MessageId, HashMap<Long, TeamMessage.BroadcastReaction>>()
    private val waitingPins = LinkedHashMap<MessageId, TeamMessage.BroadcastPin>()
    private var unsaved = false
    private var pendingWrite: Job? = null

    /** How long the next try waits after a failed write; doubles with each failure up to [MAX_RETRY_DELAY_MILLIS]. */
    private var retryDelayMillis = WRITE_DELAY_MILLIS

    /** Where a write goes before it replaces [file] at once. */
    private val tmpFile = File(file.parentFile, file.name + ".tmp")

    /** Held while the file is read, written or deleted, so a write that was under way never brings back a cleared chat; taken before the store's own lock, never inside it. */
    private val fileLock = Any()

    /**
     * The chat kept for [event], which changes are kept for from now on; none when the file cannot
     * be read. A file of another event is deleted. The event already loaded comes from memory at
     * once, also while a write is under way.
     */
    fun load(event: EventId): List<TeamMessage> {
        synchronized(this) {
            if (this.event == event) return kept()
        }
        return synchronized(fileLock) {
            // Reading and decrypting do not hold up changes to the chat in memory meanwhile.
            val restored = read(event)
            synchronized(this) {
                if (this.event != event) {
                    pendingWrite?.cancel()
                    pendingWrite = null
                    retryDelayMillis = WRITE_DELAY_MILLIS
                    this.event = event
                    forgetAll()
                    unsaved = false
                    // Written within the bounds: checked once, not after every message.
                    restored.forEach(::keep)
                    bound()
                }
                kept()
            }
        }
    }

    /** Keeps the chat message [message] (any other kind is ignored) when [event] is the one loaded. */
    @Synchronized
    fun add(event: EventId, message: TeamMessage) {
        if (event != this.event || !keep(message)) return
        bound()
        unsaved = true
        writeLater()
    }

    fun clear() {
        synchronized(fileLock) {
            synchronized(this) {
                pendingWrite?.cancel()
                pendingWrite = null
                retryDelayMillis = WRITE_DELAY_MILLIS
                event = null
                forgetAll()
                unsaved = false
            }
            file.delete()
            tmpFile.delete()
        }
    }

    private fun forgetAll() {
        chats.clear()
        waitingChanges.clear()
        waitingReactions.clear()
        waitingPins.clear()
    }

    /** Messages first, so changes of messages here never wait when they are read again. */
    private fun kept(): List<TeamMessage> =
        chats.values.map { it.message } + chats.values.flatMap { it.changes() } +
            waitingChanges.values.flatten() + waitingReactions.values.flatMap { it.values } + waitingPins.values

    /** False when [message] is no chat message or changes nothing the board would show. */
    private fun keep(message: TeamMessage): Boolean = when (message) {
        is TeamMessage.Broadcast -> keepMessage(message)
        is TeamMessage.BroadcastEdit -> keepChange(message.broadcastId, message)
        is TeamMessage.BroadcastDelete -> keepChange(message.broadcastId, message)
        is TeamMessage.BroadcastReaction -> keepReaction(message)
        is TeamMessage.BroadcastPin -> keepPin(message)
        else -> false
    }

    /** Takes over what waited for the message, as the board does. */
    private fun keepMessage(message: TeamMessage.Broadcast): Boolean {
        if (message.id in chats) return false
        val chat = Chat(message)
        chats[message.id] = chat
        waitingChanges.remove(message.id)?.forEach { change(chat, it) }
        val reactions = waitingReactions.remove(message.id)
        val pin = waitingPins.remove(message.id)
        if (chat.delete == null) {
            reactions?.let(chat.reactions::putAll)
            chat.pin = pin
        }
        return true
    }

    /** An edit or delete; one for a message not here yet waits for it, as on the board. */
    private fun keepChange(id: MessageId, change: TeamMessage): Boolean {
        chats[id]?.let { return change(it, change) }
        val waiting = waitingChanges.getOrPut(id, ::ArrayList)
        if (change in waiting || waiting.size >= TeamBoard.MAX_EARLY_CHANGES) return false
        waiting += change
        return true
    }

    /** Applies an edit or delete to [chat] as TeamBoard does; false when the board ignores it. */
    private fun change(chat: Chat, change: TeamMessage): Boolean {
        val message = chat.message
        if (chat.delete != null) return false
        when (change) {
            is TeamMessage.BroadcastDelete -> {
                if (!changeable(message, change.member, change.atWall)) return false
                chat.message = message.copy(text = TAKEN_BACK)
                chat.delete = change
                chat.edit = null
                chat.reactions.clear()
                chat.pin = null
            }
            is TeamMessage.BroadcastEdit -> {
                if (!changeable(message, change.member, change.atWall)) return false
                val known = chat.edit
                if (known != null && (change.atWall < known.atWall || change.atWall == known.atWall && change.text <= known.text)) return false
                chat.edit = change
            }
            else -> return false
        }
        return true
    }

    private fun keepReaction(reaction: TeamMessage.BroadcastReaction): Boolean {
        val chat = chats[reaction.broadcastId]
        if (chat?.delete != null) return false
        val byMember = chat?.reactions ?: waitingReactions.getOrPut(reaction.broadcastId, ::HashMap)
        val known = byMember[reaction.member]
        if (known != null && (reaction.atWall < known.atWall || reaction.atWall == known.atWall && reaction.emoji.orEmpty() <= known.emoji.orEmpty())) return false
        byMember[reaction.member] = reaction
        return true
    }

    private fun keepPin(pin: TeamMessage.BroadcastPin): Boolean {
        val chat = chats[pin.broadcastId]
        if (chat?.delete != null) return false
        val known = chat?.pin ?: waitingPins[pin.broadcastId]
        if (known != null && (pin.atWall < known.atWall || pin.atWall == known.atWall && (pin.pinned || !known.pinned))) return false
        if (chat != null) chat.pin = pin else waitingPins[pin.broadcastId] = pin
        return true
    }

    /**
     * As on the board: beyond [MAX_MESSAGES] the oldest message goes with its changes, and each
     * kind of waiting change waits for at most [MAX_MESSAGES] messages, those waiting longest going
     * first. Beyond [MAX_CHANGES] reactions the oldest go; edits, deletes and pins are bounded by the
     * messages they belong to or wait for and never go for reactions.
     */
    private fun bound() {
        while (chats.size > MAX_MESSAGES) chats.remove(chats.values.minBy { it.message.atWall }.message.id)
        listOf(waitingChanges, waitingReactions, waitingPins).forEach { waiting ->
            while (waiting.size > MAX_MESSAGES) waiting.remove(waiting.keys.first())
        }
        var reactions = chats.values.sumOf { it.reactions.size } + waitingReactions.values.sumOf { it.size }
        while (reactions > MAX_CHANGES) {
            val oldest = (chats.values.map { it.reactions } + waitingReactions.values)
                .flatMap { byMember -> byMember.values.map { byMember to it } }
                .minBy { it.second.atWall }
            oldest.first.remove(oldest.second.member)
            if (oldest.first.isEmpty()) waitingReactions.remove(oldest.second.broadcastId)
            reactions--
        }
    }

    private fun writeLater(delayMillis: Long = WRITE_DELAY_MILLIS) {
        if (pendingWrite == null) {
            pendingWrite = scope.launch {
                delay(delayMillis)
                write()
            }
        }
    }

    private fun write() {
        synchronized(fileLock) {
            val (event, messages) = synchronized(this) {
                pendingWrite = null
                val event = event
                if (!unsaved || event == null) return
                unsaved = false
                event to kept()
            }
            val aead = aead ?: return
            val written = writeFile(aead, encode(event, messages))
            synchronized(this) {
                if (written) {
                    retryDelayMillis = WRITE_DELAY_MILLIS
                } else {
                    // A full disk or a Keystore hiccup: the chat stays unsaved and is tried again, ever less often.
                    unsaved = true
                    writeLater(retryDelayMillis)
                    retryDelayMillis = (retryDelayMillis * 2).coerceAtMost(MAX_RETRY_DELAY_MILLIS)
                }
            }
        }
    }

    private fun writeFile(aead: Aead, plain: ByteArray): Boolean {
        val written = try {
            tmpFile.writeBytes(aead.encrypt(plain, ASSOCIATED_DATA))
            tmpFile.renameTo(file) || (file.delete() && tmpFile.renameTo(file))
        } catch (_: GeneralSecurityException) {
            false
        } catch (_: IOException) {
            false
        }
        // A full disk must not keep half a chat.
        if (!written) tmpFile.delete()
        return written
    }

    /** Empty when nothing is kept for [event]; a file of another event or one that cannot be decrypted is deleted. */
    private fun read(event: EventId): List<TeamMessage> {
        val aead = aead
        if (aead == null || !file.exists()) return emptyList()
        return try {
            val (kept, messages) = decode(aead.decrypt(file.readBytes(), ASSOCIATED_DATA))
            if (kept == event) {
                messages
            } else {
                file.delete()
                emptyList()
            }
        } catch (_: GeneralSecurityException) {
            file.delete()
            emptyList()
        } catch (_: IOException) {
            emptyList()
        }
    }

    /** What the board needs of one chat message that is here: the message and the changes that still count. */
    private class Chat(var message: TeamMessage.Broadcast) {
        var edit: TeamMessage.BroadcastEdit? = null
        var delete: TeamMessage.BroadcastDelete? = null
        var pin: TeamMessage.BroadcastPin? = null

        /** Each member's newest reaction, also one taking an earlier one back. */
        val reactions = HashMap<Long, TeamMessage.BroadcastReaction>()

        fun changes(): List<TeamMessage> = listOfNotNull(edit, delete, pin) + reactions.values
    }

    companion object {
        /** As many chat messages as the board shows. */
        const val MAX_MESSAGES = TeamBoard.MAX_ENTRIES

        /** Room for about ten reactions per message. */
        const val MAX_CHANGES = 10 * MAX_MESSAGES

        const val WRITE_DELAY_MILLIS = 1_000L

        const val MAX_RETRY_DELAY_MILLIS = 60_000L

        private val ASSOCIATED_DATA = "fairylight-team-chat".encodeToByteArray()

        /** Kept in place of a deleted message's text, which TeamCodec needs; the board never shows it. */
        private const val TAKEN_BACK = "."

        /** Whether [member] may edit or delete [message] at [atWall]: ChatMessage.changeableBy for a message not deleted. */
        private fun changeable(message: TeamMessage.Broadcast, member: Long, atWall: Long): Boolean =
            member == message.member && atWall - message.atWall in 0..TeamMessage.EDIT_WINDOW_MILLIS

        /** The event id, then each message in TeamCodec's form after its length. */
        private fun encode(event: EventId, messages: List<TeamMessage>): ByteArray {
            val bytes = ByteArrayOutputStream()
            DataOutputStream(bytes).use { out ->
                out.writeInt(event.value)
                messages.forEach { message ->
                    val plain = TeamCodec.encodeOrNull(message) ?: return@forEach
                    out.writeShort(plain.size)
                    out.write(plain)
                }
            }
            return bytes.toByteArray()
        }

        private fun decode(plain: ByteArray): Pair<EventId, List<TeamMessage>> {
            val input = DataInputStream(plain.inputStream())
            val event = EventId(input.readInt())
            val messages = ArrayList<TeamMessage>()
            while (input.available() > 0) {
                val bytes = ByteArray(input.readUnsignedShort())
                input.readFully(bytes)
                TeamCodec.decode(bytes)?.let(messages::add)
            }
            return event to messages
        }
    }
}
