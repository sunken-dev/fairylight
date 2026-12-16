package fairylight.core

import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.random.Random

/**
 * Lets only the guest's phone cancel its own call: the call's id is derived from a secret only that
 * phone knows, and a cancel reveals the secret. Calls keep their format, so older builds read them.
 */
object CancelProof {
    const val SECRET_BYTES = 16

    fun newSecret(random: Random): ByteArray = random.nextBytes(SECRET_BYTES)

    /** The first 8 bytes of SHA-256 of [secret]. */
    fun alertIdFor(secret: ByteArray): MessageId =
        MessageId(ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest(secret)).getLong())

    fun proves(alertId: MessageId, secret: ByteArray): Boolean = secret.size == SECRET_BYTES && alertIdFor(secret) == alertId
}

/** A call this phone sent, with the secret that lets it take the call back. */
class OwnCall(val id: MessageId, val secret: ByteArray) {
    val provable: Boolean get() = CancelProof.proves(id, secret)

    override fun equals(other: Any?): Boolean = other is OwnCall && id == other.id && secret.contentEquals(other.secret)

    override fun hashCode(): Int = id.hashCode() * 31 + secret.contentHashCode()

    override fun toString(): String = "OwnCall($id)"
}
