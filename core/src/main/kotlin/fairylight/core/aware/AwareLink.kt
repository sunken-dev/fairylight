package fairylight.core.aware

import fairylight.core.Body
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.MeshNode
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.Radio
import fairylight.core.Received
import fairylight.core.ZoneId
import fairylight.core.ble.Adverts
import fairylight.core.ble.PresenceAdvert
import fairylight.core.ble.SyncProtocol
import fairylight.core.ble.SyncScheduler
import fairylight.core.ble.eventTag
import fairylight.core.wire.EnvelopeCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/** What the Wi-Fi link is doing, for the debug screen. [transfersDropped] counts transfers a full queue turned away. */
data class AwareStats(
    val running: Boolean = false,
    val neighbours: Int = 0,
    val framesSent: Int = 0,
    val framesReceived: Int = 0,
    val framesFailed: Int = 0,
    val pullsFailed: Int = 0,
    val transfersDropped: Int = 0,
)

/**
 * A second [Radio] for the same [MeshNode], over Wi-Fi Aware messages behind [port]. Neighbours
 * are phones whose presence (discovery or PRESENCE frames) carries this phone's event tag; a
 * phone without an event publishes and sends nothing. New urgent envelopes ([Body.urgent]: calls,
 * replies, cancels) of at most [maxPushBytes] are pushed to every neighbour. Everything else
 * travels by pull: the presence that goes out on every digest change shows neighbours at once that
 * they differ, and they catch up one pull at a time under the Bluetooth sync rules ([SyncScheduler]). [start] and [stop] may repeat, e.g. as
 * Wi-Fi goes off and on; while started, a run whose [AwarePort.events] ends or fails is cleared
 * and starts again after [RESTART_MILLIS]. Transfer ids start at a value from [random].
 *
 * Confinement: the neighbour table, the senders, the pending pull and the own presence frame
 * are guarded by [lock]; each neighbour's queue by its [AwareSender]; what was last announced
 * lives in the tick coroutine alone; the running job is guarded by [jobLock].
 */
class AwareLink<R>(
    private val clock: MonotonicClock,
    private val scope: CoroutineScope,
    private val port: AwarePort<R>,
    private val ownEvent: () -> EventId?,
    private val ownAlertOpen: () -> Boolean,
    private val anchorZone: () -> ZoneId? = { null },
    private val log: (String) -> Unit = {},
    private val maxPushBytes: Int = AwareTiming.MAX_PUSH_BYTES,
    random: Random = Random.Default,
) : Radio {
    private class Running(val sender: AwareSender, val job: Job)

    private sealed interface PullEnd {
        class Answered(val response: ByteArray) : PullEnd

        /** No answer in time, or the request could not be sent. */
        data object Unanswered : PullEnd

        /** The neighbour left or the link stopped: not the neighbour's failure. */
        data object Abandoned : PullEnd
    }

    private class PendingPull(val peer: PeerId, val transfer: Int, val end: CompletableDeferred<PullEnd>)

    private lateinit var node: MeshNode
    private val scheduler = SyncScheduler(clock)
    private val transferIds = AtomicInteger(random.nextInt(TRANSFER_IDS))

    private val lock = Mutex()
    private val neighbours = AwareNeighbours<R>()
    private val senders = HashMap<PeerId, Running>()
    private var pending: PendingPull? = null
    private var ownPresence: ByteArray? = null
    private var runScope: CoroutineScope? = null

    private val jobLock = Any()
    private var job: Job? = null

    private val _peers = MutableStateFlow<Set<PeerId>>(emptySet())
    override val peers: StateFlow<Set<PeerId>> = _peers.asStateFlow()

    private val _incoming = MutableSharedFlow<Received>(extraBufferCapacity = INCOMING_CAPACITY)
    override val incoming: Flow<Received> = _incoming.asSharedFlow()

    private val _stats = MutableStateFlow(AwareStats())
    val stats: StateFlow<AwareStats> = _stats.asStateFlow()

    fun attach(node: MeshNode) {
        this.node = node
    }

    /** Starts the link unless it runs; a link still stopping finishes that first. */
    fun start() {
        check(::node.isInitialized) { "Attach a mesh node before starting" }
        synchronized(jobLock) {
            val previous = job
            if (previous?.isActive == true) return
            job = scope.launch {
                previous?.join()
                while (true) {
                    runOnce()
                    delay(RESTART_MILLIS)
                }
            }
        }
    }

    /** Cancels everything, empties [peers] and stops the port's sessions. */
    suspend fun stop() {
        synchronized(jobLock) { job }?.cancelAndJoin()
    }

    override suspend fun broadcast(envelope: Envelope) {
        if (!envelope.body.urgent) return
        val bytes = EnvelopeCodec.encodeOrNull(envelope)?.takeIf { it.size <= maxPushBytes } ?: return
        val targets = lock.withLock { senders.values.map { it.sender } }
        if (targets.isEmpty()) return
        val frames = framesOf(FrameKind.PUSH, nextTransfer(), bytes) ?: return
        targets.forEach { it.offer(frames) }
    }

    /** Runs until cancelled or until [AwarePort.events] ends or fails; then clears everything and stops the port. */
    private suspend fun runOnce() {
        try {
            coroutineScope {
                val children = this
                lock.withLock { runScope = children }
                _stats.update { it.copy(running = true) }
                launch { tickLoop() }
                launch { pullLoop() }
                port.events.collect { event -> contained("event") { onEvent(event) } }
                log("wifi events ended")
                children.coroutineContext.cancelChildren()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("wifi link failed: " + e.javaClass.simpleName)
        } finally {
            withContext(NonCancellable) {
                lock.withLock {
                    runScope = null
                    ownPresence = null
                    leaveAll()
                }
                _stats.update { it.copy(running = false) }
                try {
                    port.stop()
                } catch (e: Exception) {
                    log("wifi stop failed: " + e.javaClass.simpleName)
                }
            }
        }
    }

    /**
     * Publishes the own presence on every tick, so the port starts sessions again that ended
     * unnoticed; tells neighbours on change and every [AwareTiming.PRESENCE_EVERY_MILLIS], and every
     * [AwareTiming.PRESENCE_RETRY_MILLIS] those whose newest handle no presence got through on yet;
     * lets silent ones go. A failing publish is retried on the next tick, logged at most once a
     * minute, and stops none of the rest.
     */
    private suspend fun tickLoop() {
        var announced: ByteArray? = null
        var announcedAt = 0L
        val publishFailureLoggedAt = AtomicLong(NEVER)
        while (true) {
            contained("tick") {
                val tag = eventTag(ownEvent())
                if (tag == NO_EVENT) {
                    if (announced != null) {
                        announced = null
                        lock.withLock {
                            ownPresence = null
                            leaveAll()
                        }
                        port.stop()
                    }
                    return@contained
                }
                val presence = Adverts.encode(PresenceAdvert(node.self, tag, node.digest.value, ownAlertOpen(), anchorZone()))
                try {
                    port.publish(presence, tag)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logAtMostOnceAMinute(publishFailureLoggedAt, "wifi publish failed: " + e.javaClass.simpleName)
                }
                val now = clock.nowMillis()
                val due = !presence.contentEquals(announced) || now - announcedAt >= AwareTiming.PRESENCE_EVERY_MILLIS
                if (due) {
                    announced = presence
                    announcedAt = now
                }
                val frame = framesOf(FrameKind.PRESENCE, 0, presence)?.singleOrNull()
                val targets = lock.withLock {
                    ownPresence = frame
                    val gone = neighbours.expire(now, tag)
                    gone.forEach(::leave)
                    if (gone.isNotEmpty()) updatePeers()
                    neighbours.all
                        .filter { due || (it.ref !in it.told && it.presenceOfferedAt.let { at -> at == null || now - at >= AwareTiming.PRESENCE_RETRY_MILLIS }) }
                        .onEach { it.presenceOfferedAt = now }
                        .mapNotNull { senders[it.peer]?.sender }
                }
                if (frame != null) targets.forEach { it.offerPresence(frame) }
            }
            delay(TICK_MILLIS)
        }
    }

    private suspend fun pullLoop() {
        while (true) {
            delay(PULL_CHECK_MILLIS)
            contained("pull") {
                val ours = node.digest.value
                val due = lock.withLock {
                    neighbours.all.firstOrNull { scheduler.shouldSync(it.peer, it.presence.digest, ours) }
                }
                if (due != null) pull(due.peer, due.presence.digest)
            }
        }
    }

    /**
     * One pull. The scheduler hears how it ended; a pull abandoned because the neighbour left or
     * the link stopped leaves no state behind and does not count as failed. A pull that throws
     * counts as unanswered, so the neighbour is asked again only after the backoff.
     */
    private suspend fun pull(peer: PeerId, theirDigest: Int) {
        scheduler.started(peer)
        var end: PullEnd = PullEnd.Abandoned
        var news = false
        try {
            end = exchange(peer)
            if (end is PullEnd.Answered) news = node.applySync(end.response, peer).worthPullingAgain
        } catch (e: CancellationException) {
            end = PullEnd.Abandoned
            throw e
        } catch (e: Exception) {
            end = PullEnd.Unanswered
            throw e
        } finally {
            when (end) {
                is PullEnd.Answered -> scheduler.finished(peer, ok = true, theirDigest, gotNews = news)
                PullEnd.Unanswered -> {
                    scheduler.finished(peer, ok = false, theirDigest)
                    _stats.update { it.copy(pullsFailed = it.pullsFailed + 1) }
                }
                PullEnd.Abandoned -> scheduler.forget(peer)
            }
        }
        if (end == PullEnd.Unanswered) log("wifi pull got no answer")
    }

    /** Sends the request and waits for its answer; ends at once when the request cannot be sent. */
    private suspend fun exchange(peer: PeerId): PullEnd {
        val transfer = nextTransfer()
        val end = CompletableDeferred<PullEnd>()
        val sender = lock.withLock {
            senders[peer]?.sender?.also { pending = PendingPull(peer, transfer, end) }
        } ?: return PullEnd.Abandoned
        try {
            val frames = framesOf(FrameKind.REQUEST, transfer, node.syncRequest()) ?: return PullEnd.Unanswered
            if (!sender.offer(frames) { sent -> if (!sent) end.complete(PullEnd.Unanswered) }) return PullEnd.Unanswered
            return withTimeoutOrNull(AwareTiming.TRANSFER_TIMEOUT_MILLIS) { end.await() } ?: PullEnd.Unanswered
        } finally {
            withContext(NonCancellable) {
                lock.withLock { if (pending?.end === end) pending = null }
            }
        }
    }

    private suspend fun onEvent(event: AwareEvent<R>) {
        when (event) {
            is AwareEvent.Discovered -> (Adverts.decode(event.serviceInfo) as? PresenceAdvert)?.let { heard(event.from, it) }
            is AwareEvent.Message -> AwareFrames.parse(event.bytes)?.let { onFrame(event.from, it) }
        }
    }

    /**
     * Takes in a presence heard from [ref]. A neighbour heard on a handle it did not have is told
     * this phone's presence there at once, so frames it sends through that handle count from the
     * first; frames that came from [ref] before this presence count now.
     */
    private suspend fun heard(ref: R, presence: PresenceAdvert) {
        val now = clock.nowMillis()
        var sender: AwareSender? = null
        var told: ByteArray? = null
        val strays = lock.withLock {
            if (presence.peer == node.self) return
            val tag = eventTag(ownEvent())
            if (tag == NO_EVENT || presence.eventTag != tag) {
                if (neighbours.remove(presence.peer)) {
                    leave(presence.peer)
                    updatePeers()
                }
                return
            }
            val known = neighbours[presence.peer]
            val newRef = known == null || ref !in known.refs
            val left = neighbours.heard(ref, presence, now)
            left.forEach(::leave)
            sender = if (known == null) join(presence.peer) else senders[presence.peer]?.sender
            if (known == null || left.isNotEmpty()) updatePeers()
            if (newRef && sender != null) {
                told = ownPresence?.also { neighbours[presence.peer]?.presenceOfferedAt = now }
            }
            neighbours.takeStrays(ref, now)
        }
        told?.let { sender?.offerPresence(it) }
        strays.forEach { handle(ref, it) }
    }

    private suspend fun onFrame(ref: R, frame: Frame) {
        _stats.update { it.copy(framesReceived = it.framesReceived + 1) }
        handle(ref, frame)
    }

    private suspend fun handle(ref: R, frame: Frame) {
        if (frame.kind == FrameKind.PRESENCE) {
            (Adverts.decode(frame.data) as? PresenceAdvert)?.let { heard(ref, it) }
            return
        }
        val now = clock.nowMillis()
        val (peer, payload) = lock.withLock {
            val neighbour = neighbours.byRef(ref) ?: return neighbours.keepStray(ref, frame, now)
            neighbour.lastHeard = now
            val maxBytes = when (frame.kind) {
                FrameKind.PUSH -> maxPushBytes
                FrameKind.REQUEST -> SyncProtocol.MAX_REQUEST_BYTES
                FrameKind.RESPONSE -> {
                    val waiting = pending
                    if (waiting == null || waiting.peer != neighbour.peer || waiting.transfer != frame.transfer) return
                    AwareTiming.MAX_RESPONSE_BYTES
                }
                FrameKind.PRESENCE -> return
            }
            val payload = neighbour.assemble(frame, maxBytes, now) ?: return
            if (frame.kind == FrameKind.RESPONSE) {
                pending?.end?.complete(PullEnd.Answered(payload))
                return
            }
            neighbour.peer to payload
        }
        when (frame.kind) {
            FrameKind.PUSH -> EnvelopeCodec.decode(payload)?.let { _incoming.emit(Received(it, peer)) }
            FrameKind.REQUEST -> answer(peer, frame.transfer, node.answerSync(payload, AwareTiming.MAX_RESPONSE_BYTES))
            else -> Unit
        }
    }

    private suspend fun answer(peer: PeerId, transfer: Int, response: ByteArray) {
        val frames = framesOf(FrameKind.RESPONSE, transfer, response) ?: return
        lock.withLock { senders[peer]?.sender }?.offer(frames)
    }

    /** Under [lock]: a sender for a new neighbour, running until the neighbour leaves or the link stops. */
    private fun join(peer: PeerId): AwareSender {
        val refusalLoggedAt = AtomicLong(NEVER)
        val sender = AwareSender(
            sendOnce = { frame, presence -> sendTo(peer, frame, presence) },
            onFrame = ::counted,
            onRefused = { refused(refusalLoggedAt) },
        )
        val job = checkNotNull(runScope) { "Link not running" }.launch { sender.run() }
        senders[peer] = Running(sender, job)
        return sender
    }

    /** Under [lock]: stops what runs for a neighbour that is no longer one, and abandons its pull. */
    private fun leave(peer: PeerId) {
        senders.remove(peer)?.job?.cancel()
        scheduler.forget(peer)
        if (pending?.peer == peer) abandonPull()
    }

    /** Under [lock]. */
    private fun leaveAll() {
        neighbours.clear().forEach(::leave)
        abandonPull()
        updatePeers()
    }

    /** Under [lock]. */
    private fun abandonPull() {
        pending?.end?.complete(PullEnd.Abandoned)
        pending = null
    }

    /** Under [lock]. */
    private fun updatePeers() {
        _peers.value = neighbours.peers
        _stats.update { it.copy(neighbours = neighbours.all.size) }
    }

    /** Sends [frame] through [peer]'s newest handle; a [presence] that gets through marks the handle as told. */
    private suspend fun sendTo(peer: PeerId, frame: ByteArray, presence: Boolean): Boolean {
        val ref = lock.withLock { neighbours[peer]?.ref } ?: return false
        val sent = port.send(ref, frame)
        if (sent && presence) {
            lock.withLock { neighbours[peer]?.takeIf { ref in it.refs }?.told?.add(ref) }
        }
        return sent
    }

    private fun counted(sent: Boolean) {
        _stats.update { if (sent) it.copy(framesSent = it.framesSent + 1) else it.copy(framesFailed = it.framesFailed + 1) }
    }

    /** Counts a transfer a neighbour's full queue turned away; logs it at most once a minute per neighbour. */
    private fun refused(loggedAt: AtomicLong) {
        _stats.update { it.copy(transfersDropped = it.transfersDropped + 1) }
        logAtMostOnceAMinute(loggedAt, "wifi queue full, transfer dropped")
    }

    /** Logs [message] unless [loggedAt], the last time this kind of message was logged, is less than a minute ago. */
    private fun logAtMostOnceAMinute(loggedAt: AtomicLong, message: String) {
        val now = clock.nowMillis()
        val last = loggedAt.get()
        if ((last == NEVER || now - last >= LOG_EVERY_MILLIS) && loggedAt.compareAndSet(last, now)) log(message)
    }

    private fun nextTransfer(): Int = transferIds.getAndIncrement() and (TRANSFER_IDS - 1)

    /** Null when the port's messages are too small for [payload]. */
    private fun framesOf(kind: FrameKind, transfer: Int, payload: ByteArray): List<ByteArray>? = try {
        AwareFrames.split(kind, transfer, payload, port.maxMessageBytes)
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Runs [block]; a failure is logged and the caller goes on. */
    private inline fun contained(what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("wifi " + what + " failed: " + e.javaClass.simpleName)
        }
    }

    private companion object {
        const val NO_EVENT: Short = 0
        const val TICK_MILLIS = 1_000L
        const val PULL_CHECK_MILLIS = 2_000L
        const val RESTART_MILLIS = 5_000L
        const val LOG_EVERY_MILLIS = 60_000L
        const val NEVER = Long.MIN_VALUE
        const val TRANSFER_IDS = 0x10000
        const val INCOMING_CAPACITY = 64
    }
}
