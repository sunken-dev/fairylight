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

data class ShownPublicAlert(val id: MessageId, val atWall: Long, val text: String)

/** Public alerts for tonight's event on a guest phone: only verified ones, newest first, each once. */
class PublicAlertLog(private val eventId: EventId, private val verify: (Envelope, PublicAlert) -> Boolean) {
    private val byId = LinkedHashMap<MessageId, ShownPublicAlert>()
    private val _alerts = MutableStateFlow<List<ShownPublicAlert>>(emptyList())
    val alerts: StateFlow<List<ShownPublicAlert>> = _alerts.asStateFlow()

    @Synchronized
    fun onDelivered(env: Envelope) {
        val alert = env.body as? PublicAlert ?: return
        if (env.eventId != eventId || env.id in byId) return
        if (!verify(env, alert)) return
        byId[env.id] = ShownPublicAlert(env.id, alert.atWall, alert.text)
        if (byId.size > MAX_ALERTS) byId.values.minByOrNull { it.atWall }?.let { byId.remove(it.id) }
        _alerts.value = byId.values.sortedByDescending { it.atWall }
    }

    private companion object {
        const val MAX_ALERTS = 50
    }
}
