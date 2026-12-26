package fairylight.core.team

import fairylight.core.MessageId
import fairylight.core.ZoneId
import fairylight.core.event.EventInfo

/**
 * What team phones tell each other, readable only with the team key. Every message carries
 * [atWall], the sender's clock when it was made, inside the encryption: relaying phones can
 * neither read nor change it, unlike the age carried outside (see TeamTime).
 */
sealed interface TeamMessage {
    val atWall: Long

    /** Someone suspicious was seen: [who] in the event's guest identity, null when unknown. [id] is random, so copies are recognised. */
    data class Sighting(val id: MessageId, override val atWall: Long, val who: String?, val zone: ZoneId, val reporter: String, val note: String? = null) : TeamMessage

    /** A team member closed a guest alert. */
    data class AlertResolved(val alertId: MessageId, override val atWall: Long, val by: String) : TeamMessage

    /**
     * A chat message to the team; [member] is the sender phone's member id (as in [Status]), so a
     * phone recognises its own messages. [replyTo] names the chat message it answers, if any.
     */
    data class Broadcast(
        val id: MessageId,
        override val atWall: Long,
        val text: String,
        val from: String,
        val member: Long = 0,
        val replyTo: MessageId? = null,
    ) : TeamMessage

    /**
     * New [text] for the chat message [broadcastId]. Only the sending phone ([member] as in the
     * original) may edit, and only within [EDIT_WINDOW_MILLIS] of the original (TeamBoard).
     */
    data class BroadcastEdit(val broadcastId: MessageId, override val atWall: Long, val text: String, val member: Long) : TeamMessage

    /** Takes the chat message [broadcastId] back for everyone; the same rules as [BroadcastEdit]. */
    data class BroadcastDelete(val broadcastId: MessageId, override val atWall: Long, val member: Long) : TeamMessage

    /**
     * [member]'s reaction to the chat message [broadcastId]: one [emoji], or null once taken back.
     * [name] is the member's name as the others see it. Each member has one reaction per message;
     * their newest counts (TeamBoard).
     */
    data class BroadcastReaction(val broadcastId: MessageId, override val atWall: Long, val member: Long, val name: String, val emoji: String?) : TeamMessage

    /**
     * [member] pins the chat message [broadcastId] for the whole team, replacing any earlier pin, or
     * unpins it ([pinned] false). [name] as in [BroadcastReaction]. The newest pin counts (TeamBoard).
     */
    data class BroadcastPin(val broadcastId: MessageId, override val atWall: Long, val member: Long, val name: String, val pinned: Boolean) : TeamMessage

    /** Free or busy, with the member's name and optional pronouns; [member] is a random id per phone and event, so equal names do not collide. */
    data class Status(val member: Long, override val atWall: Long, val name: String, val busy: Boolean, val pronouns: String? = null, val left: Boolean = false, val offDuty: Boolean = false) : TeamMessage

    /** A missing person, open until someone marks them found. */
    data class Missing(val id: MessageId, override val atWall: Long, val who: String, val note: String, val by: String) : TeamMessage

    data class Found(val missingId: MessageId, override val atWall: Long, val by: String) : TeamMessage

    /**
     * A team member asks the others to come to [zone]; it rings like a guest alert. [member] is
     * the caller's member id (see Status), so the caller's phone recognises its own call also
     * after a restart.
     */
    data class TeamCall(val id: MessageId, override val atWall: Long, val from: String, val zone: ZoneId, val member: Long) : TeamMessage

    /** A team member is on the way to a teammate's call. */
    data class Coming(val callId: MessageId, override val atWall: Long, val by: String) : TeamMessage

    enum class DeviceRole(val wire: Byte) { TEAM(1), ANCHOR(2) }

    /** A neighbour in a [Neighbors] report: its radio id ([peer], as in its own report) and signal strength. */
    data class Heard(val peer: Int, val rssi: Int)

    /**
     * Network heartbeat (sent as TeamHeartbeat): which team phones and anchors this device
     * hears. [peer] is this device's radio id, so others' reports can be matched to it;
     * [othersInRange] only counts other devices (guests) and never identifies them.
     */
    data class Neighbors(
        val member: Long,
        override val atWall: Long,
        val peer: Int,
        val role: DeviceRole,
        val zone: ZoneId?,
        val name: String?,
        val othersInRange: Int,
        val heard: List<Heard>,
        /** Battery in percent (0–100); null when unknown or not shared. Heartbeats of older builds carry none. */
        val battery: Int? = null,
        val charging: Boolean = false,
    ) : TeamMessage

    /** A team member assigns [zone] to the beacon with the permanent code [beaconId]. */
    data class BeaconZone(val beaconId: Long, override val atWall: Long, val zone: ZoneId, val by: String) : TeamMessage

    /** The zone of a guest alert that arrived without one, added by an anchor or team phone that heard it. */
    data class AlertZone(val alertId: MessageId, override val atWall: Long, val zone: ZoneId) : TeamMessage

    companion object {
        const val MAX_WHO_LENGTH = 40

        /** A team member as shown to the others: name, optionally with pronouns. */
        const val MAX_NAME_LENGTH = 40
        const val MAX_BROADCAST_LENGTH = 200

        /** How long after sending a chat message its sender may still edit or delete it. */
        const val EDIT_WINDOW_MILLIS = 5 * 60_000L

        /** UTF-16 units of a reaction: room for the longest emoji sequences, such as a family or a flag. */
        const val MAX_REACTION_LENGTH = 16
        const val MAX_NOTE_LENGTH = 120
        const val MAX_PRONOUNS_LENGTH = 16
        const val MAX_HEARD = 40
        const val MAX_SIGHTING_NOTE_LENGTH = 200

        /** Its size travels in one byte, so 200 characters fit as long as few of them are emojis or not Latin. */
        const val MAX_SIGHTING_NOTE_BYTES = 255
    }
}

/** Whether team phones of this event take [message] in: missing persons only while the organizer has them on. */
fun EventInfo.allows(message: TeamMessage): Boolean =
    missingPersons || (message !is TeamMessage.Missing && message !is TeamMessage.Found)
