package fairylight.sunken.dev.crypto

import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.event.EntranceCode
import fairylight.core.event.TeamCode
import java.nio.ByteBuffer
import java.security.GeneralSecurityException

/** Seals a guest's wrist number so only team phones of this event can read it. */
class HpkeWristSealer(private val entrance: EntranceCode) : WristNumberSealer {
    private val encrypt: HybridEncrypt =
        EventKeys.public(entrance.wristKey).getPrimitive(EventKeys.config, HybridEncrypt::class.java)

    override fun seal(alertId: MessageId, number: String): ByteArray =
        encrypt.encrypt(number.encodeToByteArray(), wristContext(entrance.event.eventId, alertId))
}

class HpkeWristOpener(private val team: TeamCode) {
    private val decrypt: HybridDecrypt =
        EventKeys.secret(team.wristPrivateKey).getPrimitive(EventKeys.config, HybridDecrypt::class.java)

    /** Null when the number was sealed for another alert or event, or was tampered with. */
    fun open(alertId: MessageId, sealed: ByteArray): String? = try {
        decrypt.decrypt(sealed, wristContext(team.event.eventId, alertId)).decodeToString()
    } catch (_: GeneralSecurityException) {
        null
    }
}

private fun wristContext(eventId: EventId, alertId: MessageId): ByteArray =
    ByteBuffer.allocate(4 + Int.SIZE_BYTES + Long.SIZE_BYTES)
        .put("FLW1".encodeToByteArray())
        .putInt(eventId.value)
        .putLong(alertId.value)
        .array()
