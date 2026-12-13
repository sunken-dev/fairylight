package fairylight.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.security.SecureRandom

/**
 * Store-and-forward on top of a [Radio]. Every message is delivered locally once and
 * re-transmitted once with one more hop. [Envelope.hops] counts radio transmissions.
 */
class MeshNode(
    val self: PeerId,
    private val radio: Radio,
    private val store: MeshStore,
    scope: CoroutineScope,
    private val random: SecureRandom = SecureRandom(),
) {
    private val _delivered = MutableSharedFlow<Envelope>(extraBufferCapacity = DELIVERY_CAPACITY)

    /** Messages from other phones, each exactly once. */
    val delivered: SharedFlow<Envelope> = _delivered.asSharedFlow()

    val peers: StateFlow<Set<PeerId>> = radio.peers

    init {
        scope.launch { radio.incoming.collect(::accept) }
    }

    suspend fun send(body: Body, eventId: EventId?): Envelope {
        val envelope = Envelope(randomMessageId(random), eventId, self, hops = 0, ageMillis = 0, body = body)
        store.offer(envelope)
        store.forwardable(envelope)?.let { radio.broadcast(it) }
        return envelope
    }

    private suspend fun accept(envelope: Envelope) {
        if (!store.offer(envelope)) return
        _delivered.emit(envelope)
        store.forwardable(envelope)?.let { radio.broadcast(it) }
    }

    private companion object {
        const val DELIVERY_CAPACITY = 64
    }
}
