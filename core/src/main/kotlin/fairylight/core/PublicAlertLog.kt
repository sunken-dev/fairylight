package fairylight.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer

/** What the event signing key signs for a public alert; binds event, message, time and text. */
fun publicAlertSigningBytes(eventId: EventId, id: MessageId, atWall: Long, text: String): ByteArray {
    val textBytes = text.encodeToByteArray()
    return ByteBuffer.allocate(4 + 4 + 8 + 8 + textBytes.size)
        .put("FLP1".encodeToByteArray())
        .putInt(eventId.value)
        .putLong(id.value)
        .putLong(atWall)
        .put(textBytes)
        .array()
}

/** What the event signing key signs to take a public alert back; its own prefix keeps it apart from alerts. */
fun publicAlertWithdrawalSigningBytes(eventId: EventId, alertId: MessageId): ByteArray =
    ByteBuffer.allocate(4 + 4 + 8)
        .put("FLW1".encodeToByteArray())
        .putInt(eventId.value)
        .putLong(alertId.value)
        .array()

data class ShownPublicAlert(val id: MessageId, val atWall: Long, val text: String)

/**
 * Public alerts for tonight's event: only verified ones, newest first, each once. A verified
 * withdrawal removes an alert for good, also when it arrives before the alert.
 */
class PublicAlertLog(
    private val eventId: EventId,
    private val verify: (Envelope, PublicAlert) -> Boolean,
    private val verifyWithdrawal: (PublicAlertWithdrawal) -> Boolean,
    /** Off when the organizer did not allow public alerts for the event: nothing is ever shown. */
    private val allowed: Boolean = true,
) {
    private val byId = LinkedHashMap<MessageId, ShownPublicAlert>()
    private val withdrawn = LinkedHashSet<MessageId>()
    private val _alerts = MutableStateFlow<List<ShownPublicAlert>>(emptyList())
    val alerts: StateFlow<List<ShownPublicAlert>> = _alerts.asStateFlow()

    @Synchronized
    fun onDelivered(env: Envelope) {
        if (!allowed || env.eventId != eventId) return
        when (val body = env.body) {
            is PublicAlert -> {
                if (env.id in byId || env.id in withdrawn) return
                if (!verify(env, body)) return
                byId[env.id] = ShownPublicAlert(env.id, body.atWall, body.text)
                if (byId.size > MAX_ALERTS) byId.values.minByOrNull { it.atWall }?.let { byId.remove(it.id) }
            }
            is PublicAlertWithdrawal -> {
                if (body.alertId in withdrawn || !verifyWithdrawal(body)) return
                withdrawn += body.alertId
                if (withdrawn.size > MAX_WITHDRAWN) withdrawn.remove(withdrawn.first())
                byId.remove(body.alertId)
            }
            else -> return
        }
        _alerts.value = byId.values.sortedByDescending { it.atWall }
    }

    private companion object {
        const val MAX_ALERTS = 50
        const val MAX_WITHDRAWN = 200
    }
}
