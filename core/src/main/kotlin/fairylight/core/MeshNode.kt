package fairylight.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import fairylight.core.ble.MeshTiming
import fairylight.core.ble.SyncProtocol
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.security.SecureRandom

/**
 * Store-and-forward on top of a [Radio]. Every message is delivered locally once and
 * re-transmitted once with one more hop. [Envelope.hops] counts radio transmissions.
 *
 * [delivered] has no replay: subscribe before messages can arrive (see [followNode]).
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

    private val _digest = MutableStateFlow(store.digest())

    /** Fingerprint of everything this phone holds; advertised so peers know when to sync. */
    val digest: StateFlow<Int> = _digest.asStateFlow()

    private val _transmitFailures = MutableStateFlow(0)

    /** How often transmitting failed since start; shown on the debug screen. */
    val transmitFailures: StateFlow<Int> = _transmitFailures.asStateFlow()

    init {
        scope.launch { radio.incoming.collect { accept(it.envelope, it.from) } }
    }

    suspend fun send(body: Body, eventId: EventId?): Envelope {
        val envelope = Envelope(randomMessageId(random), eventId, self, hops = 0, ageMillis = 0, body = body)
        store.offer(envelope)
        refreshDigest()
        store.forwardable(envelope)?.let { transmit(it) }
        return envelope
    }

    /** Sync request listing what this phone holds. */
    fun syncRequest(): ByteArray = SyncProtocol.request(store.recentIds(MeshTiming.SYNC_MAX_IDS))

    /** Answer to a peer's sync request: what it lacks, urgent first, within [maxBytes]; each copy counts one hop. */
    fun answerSync(request: ByteArray, maxBytes: Int = MeshTiming.SYNC_MAX_RESPONSE_BYTES): ByteArray {
        val theirs = SyncProtocol.parseRequest(request) ?: return SyncProtocol.response(emptyList())
        val missing = store.missingAmongRecent(theirs, MeshTiming.SYNC_MAX_IDS).mapNotNull(store::forwardable)
        return SyncProtocol.response(missing, maxBytes)
    }

    /**
     * Takes in a peer's answer; returns how many messages were new. Sync bypasses the
     * per-neighbour budgets (it is bounded by size and by this phone deciding when to pull),
     * so a big catch-up never blocks live alerts from the same neighbour.
     */
    suspend fun applySync(response: ByteArray, from: PeerId): Int =
        SyncProtocol.parseResponse(response).count { accept(it, from = null) }

    /** Computes and publishes together, so concurrent accepts cannot publish an older digest last. */
    private fun refreshDigest() = synchronized(_digest) {
        _digest.value = store.digest()
    }

    private suspend fun accept(envelope: Envelope, from: PeerId?): Boolean {
        if (!store.offer(envelope, from)) return false
        refreshDigest()
        _delivered.emit(envelope)
        store.forwardable(envelope)?.let { transmit(it) }
        return true
    }

    /** Transmission failures must not stop this node from receiving; the store keeps the message for later syncs. */
    private suspend fun transmit(envelope: Envelope) {
        try {
            radio.broadcast(envelope)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _transmitFailures.update { it + 1 }
        }
    }

    private companion object {
        const val DELIVERY_CAPACITY = 64
    }
}
