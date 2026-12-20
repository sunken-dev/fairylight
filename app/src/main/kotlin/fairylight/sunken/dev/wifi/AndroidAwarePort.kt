package fairylight.sunken.dev.wifi

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.aware.AttachCallback
import android.net.wifi.aware.DiscoverySession
import android.net.wifi.aware.DiscoverySessionCallback
import android.net.wifi.aware.PeerHandle
import android.net.wifi.aware.PublishConfig
import android.net.wifi.aware.PublishDiscoverySession
import android.net.wifi.aware.SubscribeConfig
import android.net.wifi.aware.SubscribeDiscoverySession
import android.net.wifi.aware.WifiAwareManager
import android.net.wifi.aware.WifiAwareSession
import android.os.Handler
import android.os.Looper
import androidx.annotation.VisibleForTesting
import fairylight.core.aware.AwareEvent
import fairylight.core.aware.AwareFrames
import fairylight.core.aware.AwarePort
import fairylight.core.aware.AwareTiming
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Where a message to a peer goes: the discovery session it was heard in and the peer's handle
 * there. Handles belong to their session, so two refs are equal only for the same session and
 * an equal handle.
 */
class AwareRef internal constructor(internal val session: DiscoverySession, internal val handle: PeerHandle) {
    override fun equals(other: Any?): Boolean = other is AwareRef && other.session === session && other.handle == handle

    override fun hashCode(): Int = 31 * System.identityHashCode(session) + handle.hashCode()
}

data class AwareSessions(val attached: Boolean, val publishing: Boolean, val subscribing: Boolean)

/**
 * [AwarePort] over Android's Wi-Fi Aware. The first [publish] attaches; then this phone
 * publishes (unsolicited) and subscribes (passively) on [SERVICE_NAME] with the event tag as the
 * one match filter entry. Only the publication carries the presence: a passive subscription
 * sends nothing. A new presence updates the publication, a new tag starts new sessions, and
 * [stop] closes everything, the attachment too, as keeping up with the Aware cluster costs
 * battery. A message goes back through the session it came from. Callbacks run on the main
 * thread; every wait for one is bounded, so a silent framework never holds the link.
 *
 * The caller checks the permissions first ([WifiAwareRunner]).
 */
class AndroidAwarePort(context: Context, private val log: (String) -> Unit) : AwarePort<AwareRef> {
    private val manager: WifiAwareManager? = context.getSystemService(WifiAwareManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val sends = PendingSends()

    private val _events = MutableSharedFlow<AwareEvent<AwareRef>>(
        extraBufferCapacity = EVENT_CAPACITY,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: Flow<AwareEvent<AwareRef>> = _events.asSharedFlow()

    /** Known once attached ([WifiAwareManager.getCharacteristics] is null before). */
    @Volatile
    override var maxMessageBytes: Int = DEFAULT_MAX_MESSAGE_BYTES
        private set

    /** One [publish] or [stop] at a time; it guards the fields below. [send] reads the sessions without it. */
    private val operations = Mutex()
    @Volatile private var attachment: Attachment? = null
    private var tag: Short? = null
    private var publishedInfo: ByteArray? = null
    private var lastProblem: String? = null

    @Volatile private var publishing: Discovery? = null

    @Volatile private var subscribing: Discovery? = null

    /**
     * Starts whichever session is not running and updates a running publication whose service info
     * changed. Both sessions are tried every time, so a failure of one never holds the other back;
     * the first failure is thrown afterwards.
     */
    @SuppressLint("MissingPermission") // Publishing and subscribing need NEARBY_WIFI_DEVICES; the runner starts the link only with it granted.
    override suspend fun publish(serviceInfo: ByteArray, eventTag: Short) = operations.withLock {
        if (eventTag != tag) closeDiscovery()
        tag = eventTag
        val aware = attached()
        val filter = listOf(byteArrayOf((eventTag.toInt() shr 8).toByte(), eventTag.toByte()))
        val subscribeFailure = failureOf {
            if (subscribing?.live == null) {
                subscribing?.close()
                subscribing = null
                subscribing = discovery("subscribe") { aware.subscribe(subscribeConfig(filter), it, handler) }
                log("wifi subscription started")
            }
        }
        val publishFailure = failureOf {
            val publication = publishing?.takeIf { it.live != null }
            if (publication == null) {
                publishing?.close()
                publishing = null
                publishing = discovery("publish") { aware.publish(publishConfig(serviceInfo, filter), it, handler) }
                log("wifi publication started")
            } else if (!serviceInfo.contentEquals(publishedInfo)) {
                publication.update(publishConfig(serviceInfo, filter))
            }
            publishedInfo = serviceInfo.copyOf()
        }
        (subscribeFailure ?: publishFailure)?.let { throw it }
        lastProblem = null
    }

    /** What [block] threw, null when it ended normally; cancellation goes on to the caller. */
    private inline fun failureOf(block: () -> Unit): Exception? =
        try {
            block()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }

    /** Which Wi-Fi Aware sessions are live right now, for the debug screen. */
    val sessions: AwareSessions
        get() = AwareSessions(attached = attachment?.live != null, publishing = publishing?.live != null, subscribing = subscribing?.live != null)

    /** True once [to] acknowledged [message]; false on failure, without an answer in time, or when [to]'s session is gone. */
    override suspend fun send(to: AwareRef, message: ByteArray): Boolean {
        if (listOfNotNull(publishing, subscribing).none { it.live === to.session }) return false
        val (id, result) = sends.next()
        try {
            to.session.sendMessage(to.handle, id, message)
        } catch (_: RuntimeException) {
            sends.resolve(id, ok = false)
        }
        return sends.await(id, result)
    }

    override suspend fun stop() = operations.withLock {
        closeDiscovery()
        attachment?.close()
        attachment = null
        tag = null
    }

    /** Ends the subscription as the framework does when Aware drops it. */
    @VisibleForTesting
    internal fun subscriptionTerminated() {
        subscribing?.onSessionTerminated()
    }

    /** Ends the publication as the framework does when Aware drops it. */
    @VisibleForTesting
    internal fun publicationTerminated() {
        publishing?.onSessionTerminated()
    }

    /** Under [operations]: the attached session, attaching first when there is none or it ended. */
    private suspend fun attached(): WifiAwareSession {
        attachment?.live?.let { return it }
        closeDiscovery()
        attachment?.close()
        attachment = null
        val manager = manager ?: fail("wifi aware missing")
        val attaching = Attachment()
        manager.attach(attaching, handler)
        val session = awaitAnswer(attaching.attached, attaching::close) ?: fail("wifi attach failed")
        attachment = attaching
        maxMessageBytes = awareMessageBytes(manager.characteristics?.maxServiceSpecificInfoLength)
        log("wifi attached")
        return session
    }

    /** Under [operations]: a new discovery session started by [start]. */
    private suspend fun discovery(kind: String, start: (Discovery) -> Unit): Discovery {
        val discovery = Discovery(kind)
        start(discovery)
        awaitAnswer(discovery.started, discovery::close) ?: fail("wifi $kind did not start")
        return discovery
    }

    /** Under [operations]. */
    private fun closeDiscovery() {
        publishing?.close()
        subscribing?.close()
        publishing = null
        subscribing = null
        publishedInfo = null
    }

    /** Under [operations]: logs [problem] unless it was the last one logged, then throws it for the link to retry. */
    private fun fail(problem: String): Nothing {
        if (problem != lastProblem) log(problem)
        lastProblem = problem
        throw IllegalStateException(problem)
    }

    /** The callback's answer, or null when none came in time; then, or when cancelled, [abandon] runs. */
    private suspend fun <T : Any> awaitAnswer(answer: CompletableDeferred<T?>, abandon: () -> Unit): T? {
        var value: T? = null
        try {
            value = withTimeoutOrNull(CALLBACK_TIMEOUT_MILLIS) { answer.await() }
        } finally {
            if (value == null) abandon()
        }
        return value
    }

    private fun publishConfig(serviceInfo: ByteArray, filter: List<ByteArray>): PublishConfig =
        PublishConfig.Builder()
            .setServiceName(SERVICE_NAME)
            .setMatchFilter(filter)
            .setServiceSpecificInfo(serviceInfo)
            .setPublishType(PublishConfig.PUBLISH_TYPE_UNSOLICITED)
            .build()

    private fun subscribeConfig(filter: List<ByteArray>): SubscribeConfig =
        SubscribeConfig.Builder()
            .setServiceName(SERVICE_NAME)
            .setMatchFilter(filter)
            .setSubscribeType(SubscribeConfig.SUBSCRIBE_TYPE_PASSIVE)
            .build()

    /** One attachment; closed before it attached, it closes the session as soon as that comes. */
    private inner class Attachment : AttachCallback() {
        val attached = CompletableDeferred<WifiAwareSession?>()
        private var session: WifiAwareSession? = null
        private var closed = false
        private var ended = false

        /** The session while it is attached and not closed. */
        val live: WifiAwareSession? get() = synchronized(this) { session.takeUnless { ended } }

        override fun onAttached(session: WifiAwareSession) {
            val keep = synchronized(this) {
                if (!closed) this.session = session
                !closed
            }
            if (keep) attached.complete(session) else session.close()
        }

        override fun onAttachFailed() {
            attached.complete(null)
        }

        override fun onAwareSessionTerminated() {
            val unexpected = synchronized(this) {
                ended = true
                !closed
            }
            if (unexpected) log("wifi attachment ended")
        }

        fun close() {
            val open = synchronized(this) {
                closed = true
                session.also { session = null }
            }
            open?.close()
        }
    }

    /** One publish or subscribe session ([kind]) and its callbacks; closed before it started, it closes the session as soon as that comes. */
    private inner class Discovery(private val kind: String) : DiscoverySessionCallback() {
        val started = CompletableDeferred<DiscoverySession?>()
        private var session: DiscoverySession? = null
        private var update: CompletableDeferred<Boolean>? = null
        private var closed = false
        private var ended = false

        /** The session while it runs and is not closed. */
        val live: DiscoverySession? get() = synchronized(this) { session.takeUnless { ended } }

        override fun onPublishStarted(session: PublishDiscoverySession) = onStarted(session)

        override fun onSubscribeStarted(session: SubscribeDiscoverySession) = onStarted(session)

        private fun onStarted(session: DiscoverySession) {
            val keep = synchronized(this) {
                if (!closed) this.session = session
                !closed
            }
            if (keep) started.complete(session) else session.close()
        }

        override fun onSessionConfigUpdated() {
            synchronized(this) { update }?.complete(true)
        }

        /** Before the start, the session did not start; after it, an update failed and the session runs on unchanged (DiscoverySessionCallback reference). */
        override fun onSessionConfigFailed() {
            if (!started.complete(null)) synchronized(this) { update }?.complete(false)
        }

        override fun onSessionTerminated() {
            val unexpected = synchronized(this) {
                ended = true
                !closed
            }
            started.complete(null)
            synchronized(this) { update }?.complete(false)
            if (unexpected) log("wifi $kind ended")
        }

        override fun onServiceDiscovered(peerHandle: PeerHandle, serviceSpecificInfo: ByteArray?, matchFilter: List<ByteArray>?) {
            val from = live ?: return
            _events.tryEmit(AwareEvent.Discovered(AwareRef(from, peerHandle), serviceSpecificInfo ?: return))
        }

        override fun onMessageReceived(peerHandle: PeerHandle, message: ByteArray?) {
            val from = live ?: return
            _events.tryEmit(AwareEvent.Message(AwareRef(from, peerHandle), message ?: return))
        }

        override fun onMessageSendSucceeded(messageId: Int) = sends.resolve(messageId, ok = true)

        override fun onMessageSendFailed(messageId: Int) = sends.resolve(messageId, ok = false)

        /** Under [operations]: reconfigures the running publication; throws when that failed or got no answer in time. */
        suspend fun update(config: PublishConfig) {
            val publication = live as? PublishDiscoverySession ?: fail("wifi publish gone")
            val result = CompletableDeferred<Boolean>()
            synchronized(this) { update = result }
            publication.updatePublish(config)
            val ok = withTimeoutOrNull(CALLBACK_TIMEOUT_MILLIS) { result.await() } == true
            synchronized(this) { if (update === result) update = null }
            if (!ok) fail("wifi publish update failed")
        }

        fun close() {
            val open = synchronized(this) {
                closed = true
                session.also { session = null }
            }
            open?.close()
        }
    }

    private companion object {
        const val SERVICE_NAME = "fairylight-mesh"
        const val CALLBACK_TIMEOUT_MILLIS = 5_000L
        const val EVENT_CAPACITY = 256
    }
}

private const val DEFAULT_MAX_MESSAGE_BYTES = 255

/**
 * The size of this phone's Wi-Fi Aware messages: what Aware reports, at most 255 bytes; 255 when it
 * reports nothing or a size that leaves no room for a frame's data.
 */
internal fun awareMessageBytes(reported: Int?): Int =
    reported?.takeIf { it > AwareFrames.HEADER }?.coerceAtMost(DEFAULT_MAX_MESSAGE_BYTES) ?: DEFAULT_MAX_MESSAGE_BYTES

/**
 * Sends waiting for their acknowledgement, by message id. Ids count up, so they are unique while
 * pending; a send that gets no answer is given up after its timeout and its id forgotten.
 */
internal class PendingSends {
    private val pending = HashMap<Int, CompletableDeferred<Boolean>>()
    private var nextId = 0

    /** How many sends wait for an answer. */
    val waiting: Int
        @Synchronized get() = pending.size

    /** A new message id and the result its answer completes. */
    @Synchronized
    fun next(): Pair<Int, CompletableDeferred<Boolean>> {
        val id = nextId++
        val result = CompletableDeferred<Boolean>()
        pending[id] = result
        return id to result
    }

    /** The answer for [id]; one for an id no longer pending is ignored. */
    @Synchronized
    fun resolve(id: Int, ok: Boolean) {
        pending.remove(id)?.complete(ok)
    }

    /** The answer for [id], false when none came within [timeoutMillis]; [id] is no longer pending afterwards. */
    suspend fun await(id: Int, result: CompletableDeferred<Boolean>, timeoutMillis: Long = AwareTiming.SEND_TIMEOUT_MILLIS): Boolean =
        try {
            withTimeoutOrNull(timeoutMillis) { result.await() } ?: false
        } finally {
            synchronized(this) { pending.remove(id) }
        }
}
