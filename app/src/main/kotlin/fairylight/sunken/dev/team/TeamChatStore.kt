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
 * Writes run on [scope] [WRITE_DELAY_MILLIS] after the first change, so a burst of reactions
 * costs one write; the price is that a crash within that pause loses the newest changes.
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
    private val broadcasts = LinkedHashMap<MessageId, TeamMessage.Broadcast>()
    private val changes = LinkedHashMap<Slot, TeamMessage>()
    private var unsaved = false
    private var pendingWrite: Job? = null

    /** Where a write goes before it replaces [file] at once. */
    private val tmpFile = File(file.parentFile, file.name + ".tmp")

    /** Held while the file is read, written or deleted, so a write that was under way never brings back a cleared chat. */
    private val fileLock = Any()

    /**
     * The chat kept for [event], which changes are kept for from now on; none when the file cannot
     * be read. A file of another event is deleted.
     */
    fun load(event: EventId): List<TeamMessage> = synchronized(fileLock) {
        synchronized(this) {
            if (this.event != event) {
                pendingWrite?.cancel()
                pendingWrite = null
                this.event = event
                broadcasts.clear()
                changes.clear()
                unsaved = false
                read(event).forEach(::keep)
            }
            kept()
        }
    }

    /** Keeps the chat message [message] (any other kind is ignored) when [event] is the one loaded. */
    @Synchronized
    fun add(event: EventId, message: TeamMessage) {
        if (event != this.event || !keep(message)) return
        unsaved = true
        if (pendingWrite == null) {
            pendingWrite = scope.launch {
                delay(WRITE_DELAY_MILLIS)
                write()
            }
        }
    }

    fun clear() {
        synchronized(fileLock) {
            synchronized(this) {
                pendingWrite?.cancel()
                pendingWrite = null
                event = null
                broadcasts.clear()
                changes.clear()
                unsaved = false
            }
            file.delete()
            tmpFile.delete()
        }
    }

    /** Broadcasts first, so changes never wait for their message when they are read again. */
    private fun kept(): List<TeamMessage> = broadcasts.values + changes.values

    /**
     * False when [message] is no chat message, is kept already or a kept one outdoes it. Beyond
     * [MAX_MESSAGES] the oldest message goes with its changes, beyond [MAX_CHANGES] the oldest change.
     */
    private fun keep(message: TeamMessage): Boolean {
        if (message is TeamMessage.Broadcast) {
            if (message.id in broadcasts) return false
            broadcasts[message.id] = message
            if (broadcasts.size > MAX_MESSAGES) forget(broadcasts.values.minBy { it.atWall }.id)
            return message.id in broadcasts
        }
        val slot = slotOf(message) ?: return false
        val known = changes[slot]
        if (known != null && !outdoes(message, known)) return false
        changes[slot] = message
        if (changes.size > MAX_CHANGES) changes.remove(changes.entries.minBy { it.value.atWall }.key)
        return changes[slot] == message
    }

    /** Drops the chat message [id] with every change of it. */
    private fun forget(id: MessageId) {
        broadcasts.remove(id)
        changes.keys.removeAll { it.chatId == id }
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
            try {
                tmpFile.writeBytes(aead.encrypt(encode(event, messages), ASSOCIATED_DATA))
                if (!tmpFile.renameTo(file)) {
                    file.delete()
                    tmpFile.renameTo(file)
                }
            } catch (_: GeneralSecurityException) {
            } catch (_: IOException) {
            }
        }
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

    /** What a newer change replaces: one member's edit, delete or reaction of a chat message, or its pin. */
    private data class Slot(val kind: Class<out TeamMessage>, val chatId: MessageId, val member: Long?)

    companion object {
        /** As many chat messages as the board shows. */
        const val MAX_MESSAGES = TeamBoard.MAX_ENTRIES

        /** Room for about ten edits, deletes, reactions and pins per message. */
        const val MAX_CHANGES = 10 * MAX_MESSAGES

        const val WRITE_DELAY_MILLIS = 1_000L

        private val ASSOCIATED_DATA = "fairylight-team-chat".encodeToByteArray()

        private fun slotOf(message: TeamMessage): Slot? = when (message) {
            is TeamMessage.BroadcastEdit -> Slot(message.javaClass, message.broadcastId, message.member)
            is TeamMessage.BroadcastDelete -> Slot(message.javaClass, message.broadcastId, message.member)
            is TeamMessage.BroadcastReaction -> Slot(message.javaClass, message.broadcastId, message.member)
            is TeamMessage.BroadcastPin -> Slot(message.javaClass, message.broadcastId, member = null)
            else -> null
        }

        /**
         * Whether [message] replaces [known] of the same slot as TeamBoard decides: the newer one
         * does; of two at the same time the greater text or emoji, and an unpin over a pin.
         */
        private fun outdoes(message: TeamMessage, known: TeamMessage): Boolean = when {
            message.atWall != known.atWall -> message.atWall > known.atWall
            message is TeamMessage.BroadcastEdit && known is TeamMessage.BroadcastEdit -> message.text > known.text
            message is TeamMessage.BroadcastReaction && known is TeamMessage.BroadcastReaction -> message.emoji.orEmpty() > known.emoji.orEmpty()
            message is TeamMessage.BroadcastPin && known is TeamMessage.BroadcastPin -> !message.pinned && known.pinned
            else -> false
        }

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
