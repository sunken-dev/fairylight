package fairylight.core.event

/** Shown on the entrance poster: public keys only, so a photo of it gives nothing away. [event] is as [EventInfo.forGuests] has it. */
class EntranceCode(val event: EventInfo, val verifyKey: ByteArray, val wristKey: ByteArray) {
    override fun equals(other: Any?): Boolean = other is EntranceCode && event == other.event &&
        verifyKey.contentEquals(other.verifyKey) && wristKey.contentEquals(other.wristKey)

    override fun hashCode(): Int = (event.hashCode() * 31 + verifyKey.contentHashCode()) * 31 + wristKey.contentHashCode()

    override fun toString(): String = "EntranceCode(event=${event.eventId})"
}

/** Shown on a screen at the meeting point only: holds every secret of the event. */
class TeamCode(val event: EventInfo, val teamKey: ByteArray, val signingKey: ByteArray, val wristPrivateKey: ByteArray) {
    override fun equals(other: Any?): Boolean = other is TeamCode && event == other.event &&
        teamKey.contentEquals(other.teamKey) && signingKey.contentEquals(other.signingKey) &&
        wristPrivateKey.contentEquals(other.wristPrivateKey)

    override fun hashCode(): Int =
        ((event.hashCode() * 31 + teamKey.contentHashCode()) * 31 + signingKey.contentHashCode()) * 31 + wristPrivateKey.contentHashCode()

    override fun toString(): String = "TeamCode(event=${event.eventId}, version=${event.version})"
}
