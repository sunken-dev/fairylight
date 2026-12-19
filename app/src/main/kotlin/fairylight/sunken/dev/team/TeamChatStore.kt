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

    /** Each chat message by its id, also one whose changes came before it. */
    private val chats = LinkedHashMap<MessageId, Chat>()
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
                    chats.clear()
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
                chats.clear()
                unsaved = false
            }
            file.delete()
            tmpFile.delete()
        }
    }

    /** Messages first, so changes never wait for their message when they are read again. */
    private fun kept(): List<TeamMessage> = chats.values.mapNotNull { it.message } + chats.values.flatMap { it.changes() }

    /** False when [message] is no chat message or changes nothing the board would show. */
    private fun keep(message: TeamMessage): Boolean = when (message) {
        is TeamMessage.Broadcast -> keepMessage(message)
        is TeamMessage.BroadcastEdit -> keepChange(message.broadcastId, message)
        is TeamMessage.BroadcastDelete -> keepChange(message.broadcastId, message)
        is TeamMessage.BroadcastReaction -> keepReaction(message)
        is TeamMessage.BroadcastPin -> keepPin(message)
        else -> false
    }

    private fun keepMessage(message: TeamMessage.Broadcast): Boolean {
        val waiting = chats[message.id]
        if (waiting?.message != null) return false
        // Messages keep the order they came in, as on the board, which drops the first of two equally old ones.
        val chat = waiting?.also { chats.remove(message.id) } ?: Chat()
        chats[message.id] = chat
        chat.message = message
        val early = chat.early.toList()
        chat.early.clear()
        early.forEach { change(chat, it) }
        return true
    }

    /** An edit or delete; one for a message not here yet waits for it, as on the board. */
    private fun keepChange(id: MessageId, change: TeamMessage): Boolean {
        val chat = chats[id]
        if (chat?.message != null) return change(chat, change)
        val waiting = chat ?: Chat()
        if (change in waiting.early || waiting.early.size >= TeamBoard.MAX_EARLY_CHANGES) return false
        waiting.early += change
        chats[id] = waiting
        return true
    }

    /** Applies an edit or delete to [chat] (its message is here) as TeamBoard does; false when the board ignores it. */
    private fun change(chat: Chat, change: TeamMessage): Boolean {
        val message = chat.message ?: return false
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
        val known = chat?.reactions?.get(reaction.member)
        if (known != null && (reaction.atWall < known.atWall || reaction.atWall == known.atWall && reaction.emoji.orEmpty() <= known.emoji.orEmpty())) return false
        chats.getOrPut(reaction.broadcastId, ::Chat).reactions[reaction.member] = reaction
        return true
    }

    private fun keepPin(pin: TeamMessage.BroadcastPin): Boolean {
        val chat = chats[pin.broadcastId]
        if (chat?.delete != null) return false
        val known = chat?.pin
        if (known != null && (pin.atWall < known.atWall || pin.atWall == known.atWall && (pin.pinned || !known.pinned))) return false
        chats.getOrPut(pin.broadcastId, ::Chat).pin = pin
        return true
    }

    /**
     * As on the board: beyond [MAX_MESSAGES] the oldest message goes with its changes, and changes
     * wait for at most [MAX_MESSAGES] messages, those waiting longest going first. Beyond
     * [MAX_CHANGES] reactions and pins of messages not here, the oldest go; edits and deletes are
     * bounded by the messages they belong to and never go for reactions.
     */
    private fun bound() {
        var messages = chats.values.count { it.message != null }
        while (messages > MAX_MESSAGES) {
            chats.remove(chats.values.mapNotNull { it.message }.minBy { it.atWall }.id)
            messages--
        }
        var waiting = chats.size - messages
        while (waiting > MAX_MESSAGES) {
            chats.remove(chats.entries.first { it.value.message == null }.key)
            waiting--
        }
        var loose = chats.values.sumOf { it.loose() }
        while (loose > MAX_CHANGES) {
            val (id, oldest) = chats.entries.flatMap { (id, chat) -> chat.loosePart().map { id to it } }.minBy { it.second.atWall }
            val chat = chats.getValue(id)
            if (oldest is TeamMessage.BroadcastReaction) chat.reactions.remove(oldest.member) else chat.pin = null
            if (chat.isEmpty()) chats.remove(id)
            loose--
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

    /** What the board needs of one chat message: the message once it is here and the changes that still count. */
    private class Chat {
        var message: TeamMessage.Broadcast? = null
        var edit: TeamMessage.BroadcastEdit? = null
        var delete: TeamMessage.BroadcastDelete? = null
        var pin: TeamMessage.BroadcastPin? = null

        /** Edits and deletes that came before the message, checked once it comes. */
        val early = ArrayList<TeamMessage>()

        /** Each member's newest reaction, also one taking an earlier one back. */
        val reactions = HashMap<Long, TeamMessage.BroadcastReaction>()

        fun changes(): List<TeamMessage> = listOfNotNull(edit, delete, pin) + early + reactions.values

        /** What [MAX_CHANGES] bounds: the reactions, and the pin while the message is not here. */
        fun loosePart(): List<TeamMessage> = reactions.values + listOfNotNull(pin.takeIf { message == null })

        fun loose(): Int = reactions.size + if (message == null && pin != null) 1 else 0

        fun isEmpty(): Boolean = message == null && early.isEmpty() && reactions.isEmpty() && pin == null
    }

    companion object {
        /** As many chat messages as the board shows. */
        const val MAX_MESSAGES = TeamBoard.MAX_ENTRIES

        /** Room for about ten reactions per message; also the bound for pins of messages not here yet. */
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
