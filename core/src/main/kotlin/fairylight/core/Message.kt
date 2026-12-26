package fairylight.core

/**
 * A message as it travels through the mesh. [ageMillis] is the time since creation as
 * accumulated by every phone that held it, so no phone ever compares clocks.
 */
data class Envelope(
    val id: MessageId,
    val eventId: EventId?,
    val origin: PeerId,
    val hops: Int,
    val ageMillis: Long,
    val body: Body,
)

sealed interface Body {
    /** Urgent messages are passed on before everything else. */
    val urgent: Boolean

    /** Regular reports: stores drop them after a while and evict them before anything else. */
    val shortLived: Boolean get() = false
}

data class GuestAlert(val zone: ZoneId?) : Body {
    override val urgent: Boolean get() = true
}

/** A guest takes back their call ("I'm okay now"); [secret] proves it is their call (see CancelProof). */
class GuestCancel(val alertId: MessageId, val secret: ByteArray) : Body {
    override val urgent: Boolean get() = true

    override fun equals(other: Any?): Boolean = other is GuestCancel && alertId == other.alertId && secret.contentEquals(other.secret)

    override fun hashCode(): Int = alertId.hashCode() * 31 + secret.contentHashCode()

    override fun toString(): String = "GuestCancel(alertId=$alertId)"
}

/** [wire] is part of signed bytes and must never change for an existing kind. */
enum class ReplyKind(val wire: Byte) { RECEIVED(1), COMING(2), RESOLVED(3) }

/** A team reply to a guest alert, signed with the event's signing key. */
class AlertReply(val alertId: MessageId, val kind: ReplyKind, val signature: ByteArray) : Body {
    override val urgent: Boolean get() = true

    override fun equals(other: Any?): Boolean =
        other is AlertReply && alertId == other.alertId && kind == other.kind && signature.contentEquals(other.signature)

    override fun hashCode(): Int = (alertId.hashCode() * 31 + kind.hashCode()) * 31 + signature.contentHashCode()

    override fun toString(): String = "AlertReply(alertId=$alertId, kind=$kind)"
}

/**
 * A message only team phones of this event can read (see fairylight.core.team). [keyVersion] is
 * the team code version that sealed it, in clear, so phones on an older team code can be noticed.
 */
class TeamPayload(val keyVersion: Int, val ciphertext: ByteArray) : Body {
    override val urgent: Boolean get() = false

    override fun equals(other: Any?): Boolean = other is TeamPayload && keyVersion == other.keyVersion && ciphertext.contentEquals(other.ciphertext)

    override fun hashCode(): Int = keyVersion * 31 + ciphertext.contentHashCode()

    override fun toString(): String = "TeamPayload(v$keyVersion, ${ciphertext.size} bytes)"
}

/**
 * A team phone's periodic report of whom it hears, sealed like [TeamPayload]. It is
 * short-lived: stores drop it after a while and evict it before anything else, so regular
 * reports never crowd out alerts, sightings or other team messages.
 */
class TeamHeartbeat(val keyVersion: Int, val ciphertext: ByteArray) : Body {
    override val urgent: Boolean get() = false
    override val shortLived: Boolean get() = true

    override fun equals(other: Any?): Boolean = other is TeamHeartbeat && keyVersion == other.keyVersion && ciphertext.contentEquals(other.ciphertext)

    override fun hashCode(): Int = keyVersion * 31 + ciphertext.contentHashCode()

    override fun toString(): String = "TeamHeartbeat(v$keyVersion, ${ciphertext.size} bytes)"
}

/** A message from the team to every guest phone, signed with the event's signing key. */
class PublicAlert(val atWall: Long, val text: String, val signature: ByteArray) : Body {
    override val urgent: Boolean get() = true

    override fun equals(other: Any?): Boolean =
        other is PublicAlert && atWall == other.atWall && text == other.text && signature.contentEquals(other.signature)

    override fun hashCode(): Int = (atWall.hashCode() * 31 + text.hashCode()) * 31 + signature.contentHashCode()

    override fun toString(): String = "PublicAlert(atWall=$atWall)"

    companion object {
        /** What guest phones accept. */
        const val MAX_TEXT_LENGTH = 200

        /** What the team can write: short enough to be read at a glance. */
        const val MAX_NEW_TEXT_LENGTH = 100
    }
}

/** Takes a public alert off every guest phone; signed with the event's signing key like the alert itself. */
class PublicAlertWithdrawal(val alertId: MessageId, val signature: ByteArray) : Body {
    override val urgent: Boolean get() = true

    override fun equals(other: Any?): Boolean =
        other is PublicAlertWithdrawal && alertId == other.alertId && signature.contentEquals(other.signature)

    override fun hashCode(): Int = alertId.hashCode() * 31 + signature.contentHashCode()

    override fun toString(): String = "PublicAlertWithdrawal(alertId=$alertId)"
}

/** A wrist number attached to an alert, sealed so only the team can read it. */
class WristNumber(val alertId: MessageId, val ciphertext: ByteArray) : Body {
    override val urgent: Boolean get() = false

    override fun equals(other: Any?): Boolean =
        other is WristNumber && alertId == other.alertId && ciphertext.contentEquals(other.ciphertext)

    override fun hashCode(): Int = alertId.hashCode() * 31 + ciphertext.contentHashCode()

    override fun toString(): String = "WristNumber(alertId=$alertId)"
}

/** Sets up the beacon [beaconId] or gives it a new zone: a BeaconSetup sealed so only that beacon can read it. */
class BeaconSetupMessage(val beaconId: Long, val ciphertext: ByteArray) : Body {
    override val urgent: Boolean get() = false

    override fun equals(other: Any?): Boolean =
        other is BeaconSetupMessage && beaconId == other.beaconId && ciphertext.contentEquals(other.ciphertext)

    override fun hashCode(): Int = beaconId.hashCode() * 31 + ciphertext.contentHashCode()

    override fun toString(): String = "BeaconSetupMessage(beaconId=$beaconId)"
}

/**
 * What a beacon tells the team, sealed so only team phones can read it (a BeaconReportContent): whom it
 * hears, regularly and [shortLived], or the zone of an alert that came without one.
 */
class BeaconReport(override val shortLived: Boolean, val ciphertext: ByteArray) : Body {
    override val urgent: Boolean get() = false

    override fun equals(other: Any?): Boolean =
        other is BeaconReport && shortLived == other.shortLived && ciphertext.contentEquals(other.ciphertext)

    override fun hashCode(): Int = shortLived.hashCode() * 31 + ciphertext.contentHashCode()

    override fun toString(): String = "BeaconReport(${ciphertext.size} bytes)"
}
