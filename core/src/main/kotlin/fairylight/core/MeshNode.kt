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

    /** [id] is chosen up front when the body must sign it (public alerts). */
    suspend fun send(body: Body, eventId: EventId?, id: MessageId = randomMessageId(random)): Envelope {
        val envelope = Envelope(id, eventId, self, hops = 0, ageMillis = 0, body = body)
        store.offer(envelope)
        refreshDigest()
        store.forwardable(envelope)?.let { transmit(it) }
        return envelope
    }

    /** Puts a message this phone created back into the mesh, e.g. an open alert after a restart. */
    suspend fun resend(envelope: Envelope) {
        store.offer(envelope)
        refreshDigest()
        store.forwardable(envelope.copy(hops = 0))?.let { transmit(it) }
    }

    /** How many messages this phone holds (debug screen). */
    val storedCount: Int get() = store.ids().size

    /** Forgets everything received and sent (see [MeshStore.clear]). */
    fun forgetAll() {
        store.clear()
        refreshDigest()
    }

    /** Drops messages whose time is up and updates [digest]; to be called regularly, since no arrival triggers it. */
    fun expireStale() {
        if (store.dropExpired()) refreshDigest()
    }

    /** The messages this phone already holds, for a reader that starts later than they arrived (see [delivered]). */
    fun held(): List<Envelope> = store.held()

    /** What to keep for [restore] after a restart. */
    fun heldMessages(): List<HeldMessage> = store.heldMessages()

    /**
     * Takes back what this phone held before a restart. Nothing is sent or [delivered]: readers find
     * it in [held], and peers see from [digest] what they lack.
     */
    fun restore(messages: List<HeldMessage>) {
        store.restore(messages)
        refreshDigest()
    }

    /** Whether this phone created the held message [id], also before a restart. */
    fun isOwn(id: MessageId): Boolean = store.isOwn(id)

    /** Sync request listing what this phone holds. */
    fun syncRequest(): ByteArray = SyncProtocol.request(store.recentIds(MeshTiming.SYNC_MAX_IDS), salt = random.nextInt())

    /** Answer to a peer's sync request: what it lacks, urgent first, within [maxBytes]; each copy counts one hop. */
    fun answerSync(request: ByteArray, maxBytes: Int = MeshTiming.SYNC_MAX_RESPONSE_BYTES): ByteArray {
        val theirs = SyncProtocol.parseRequest(request) ?: return SyncProtocol.response(emptyList())
        val missing = store.missingAmongRecent(theirs::mightHold, MeshTiming.SYNC_MAX_IDS).mapNotNull(store::forwardable)
        return SyncProtocol.response(missing, maxBytes)
    }

    /** Takes in a peer's answer (sync has its own budgets) and reports what it brought. */
    suspend fun applySync(response: ByteArray, from: PeerId): SyncResult {
        var new = 0
        var blocked = 0
        SyncProtocol.parseResponse(response).forEach {
            when (accept(it, from, viaSync = true)) {
                MeshStore.Offer.ACCEPTED -> new++
                MeshStore.Offer.OVER_BUDGET -> blocked++
                else -> Unit
            }
        }
        return SyncResult(new, blocked)
    }

    /** Computes and publishes together, so concurrent accepts cannot publish an older digest last. */
    private fun refreshDigest() = synchronized(_digest) {
        _digest.value = store.digest()
    }

    private suspend fun accept(envelope: Envelope, from: PeerId?, viaSync: Boolean = false): MeshStore.Offer {
        val result = store.offerResult(envelope, from, viaSync)
        if (result != MeshStore.Offer.ACCEPTED) return result
        refreshDigest()
        _delivered.emit(envelope)
        store.forwardable(envelope)?.let { transmit(it) }
        return result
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

/** What one sync brought: new messages, and messages turned away by the budget (worth pulling again later). */
data class SyncResult(val newMessages: Int, val overBudget: Int) {
    val worthPullingAgain: Boolean get() = newMessages > 0 || overBudget > 0
}
