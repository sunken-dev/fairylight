package fairylight.sunken.dev.team

import fairylight.core.Envelope
import fairylight.core.TeamPayload
import fairylight.core.event.TeamCode
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * A team code of tonight's event that a newer one replaced. [accepted] are the [fingerprint]s of the
 * messages this phone took in while it was current: only they still count, as the code may be on a lost phone.
 */
class OlderTeamCode(val code: TeamCode, val accepted: Set<String>) {
    fun accepts(message: Envelope): Boolean = fingerprint(message) in accepted

    companion object {
        private const val FINGERPRINT_BYTES = 16

        /** [code] with what it sealed among the [held] messages. */
        fun replaced(code: TeamCode, held: List<Envelope>) = OlderTeamCode(
            code,
            held.filter { it.eventId == code.event.eventId && (it.body as? TeamPayload)?.keyVersion == code.event.version }.mapNotNullTo(HashSet(), ::fingerprint),
        )

        /** Covers the content too: ids travel in clear, so anyone can send something else under a known one. */
        private fun fingerprint(message: Envelope): String? {
            val payload = message.body as? TeamPayload ?: return null
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(message.id.value).array())
            return digest.digest(payload.ciphertext).take(FINGERPRINT_BYTES).joinToString("") { "%02x".format(it) }
        }
    }
}
