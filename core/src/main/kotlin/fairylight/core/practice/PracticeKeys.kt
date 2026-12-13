package fairylight.core.practice

import fairylight.core.AlertReply
import fairylight.core.MessageId
import fairylight.core.ReplyKind
import fairylight.core.ReplyVerifier
import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Signatures for practice only. The key is public and fixed: practice replies prove
 * nothing and never leave the simulated air.
 */
object PracticeKeys {
    private val key = SecretKeySpec("fairylight-practice-only".encodeToByteArray(), "HmacSHA256")

    val verifier = ReplyVerifier { reply, _ ->
        MessageDigest.isEqual(reply.signature, sign(reply.alertId, reply.kind))
    }

    fun sign(alertId: MessageId, kind: ReplyKind): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(key)
        return mac.doFinal(ByteBuffer.allocate(Long.SIZE_BYTES + 1).putLong(alertId.value).put(kind.ordinal.toByte()).array())
    }
}
