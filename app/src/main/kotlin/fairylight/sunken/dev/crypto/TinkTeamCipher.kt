package fairylight.sunken.dev.crypto

import com.google.crypto.tink.Aead
import fairylight.core.event.TeamCode
import fairylight.core.team.TeamCipher
import java.nio.ByteBuffer
import java.security.GeneralSecurityException

/**
 * Team messages under the team key (ChaCha20-Poly1305). The associated data binds them to
 * this event and team code version, so other events and older team codes cannot read them.
 */
class TinkTeamCipher(team: TeamCode) : TeamCipher {
    private val aead: Aead = EventKeys.secret(team.teamKey).getPrimitive(EventKeys.config, Aead::class.java)
    private val associated: ByteArray = ByteBuffer.allocate(12)
        .put("FLT1".encodeToByteArray())
        .putInt(team.event.eventId.value)
        .putInt(team.event.version)
        .array()

    override fun seal(plain: ByteArray): ByteArray = aead.encrypt(plain, associated)

    override fun open(sealed: ByteArray): ByteArray? = try {
        aead.decrypt(sealed, associated)
    } catch (_: GeneralSecurityException) {
        null
    }
}
