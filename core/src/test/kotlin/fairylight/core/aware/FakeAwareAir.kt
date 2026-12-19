package fairylight.core.aware

import fairylight.core.MonotonicClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * A simulated Wi-Fi Aware medium for tests. Ports hear each other only while linked and
 * publishing. Discovery ignores the match filter, so links must turn away other events
 * themselves. With [twoSessions], each phone has a publish and a subscribe session, as on
 * Android: a discovery shows a peer in the subscription, a message sent through one session
 * arrives in the other's opposite session, and so one peer comes with a handle per session. A send takes [sendMillis] ([SEND_MILLIS] unless a test says otherwise) and is
 * acknowledged exactly when the message was delivered; it is lost with [lossRate] (the sender
 * sees a failure) or by [blocks], and with [duplicateRate] delivered a second time up to
 * [COPY_DELAY_MILLIS] later, after newer messages. Loss and duplication come from a seeded
 * [Random], so runs repeat. While [paused], sends wait; a send that [hangs] never gets an
 * answer. Not thread-safe: for single-threaded test dispatchers.
 */
class FakeAwareAir(
    private val scope: CoroutineScope,
    private val clock: MonotonicClock,
    seed: Int = 1,
    private val twoSessions: Boolean = false,
) {
    /** The session of its own a phone sees a peer in: its only one, or its publication or subscription. */
    enum class Session { ONLY, PUBLISH, SUBSCRIBE }

    /** The peer at [address] as this phone's [session] sees it; a message to it leaves through that session. */
    data class Handle(val address: Int, val session: Session = Session.ONLY)

    /** One message a port tried to send; [copy] marks the late second delivery of a duplicated one. */
    class Transmission(val at: Long, val from: Int, val to: Int, val bytes: ByteArray, val delivered: Boolean, val copy: Boolean = false) {
        val frame: Frame? get() = AwareFrames.parse(bytes)
    }

    class Discovery(val at: Long, val from: Int, val to: Int)

    var lossRate = 0.0
    var duplicateRate = 0.0
    var blocks: (from: Int, to: Int, frame: Frame?) -> Boolean = { _, _, _ -> false }
    var sendMillis: (from: Int, to: Int, frame: Frame?) -> Long = { _, _, _ -> SEND_MILLIS }
    var hangs: (from: Int, to: Int, frame: Frame?) -> Boolean = { _, _, _ -> false }

    /** What a send of [frame] throws instead of answering; null for none. */
    var throws: (from: Int, to: Int, frame: Frame?) -> Exception? = { _, _, _ -> null }
    val paused = MutableStateFlow(false)

    val transmissions = mutableListOf<Transmission>()
    val discoveries = mutableListOf<Discovery>()

    private val random = Random(seed)
    private val ports = HashMap<Int, Port>()
    private val links = HashSet<Pair<Int, Int>>()

    fun port(address: Int, maxMessageBytes: Int = 255): Port = Port(address, maxMessageBytes).also { ports[address] = it }

    /** Puts [a] and [b] in range; unless [discovered] is false, each subscription finds the other's publication at once. */
    fun link(a: Int, b: Int, discovered: Boolean = true) {
        links += key(a, b)
        if (!discovered) return
        discover(a, b)
        discover(b, a)
    }

    fun unlink(a: Int, b: Int) {
        links -= key(a, b)
    }

    /** Hands [message] to [to] as if [from] had sent it through its subscription, past links, loss and records. */
    fun inject(to: Int, from: Int, message: ByteArray) {
        val session = if (twoSessions) Session.PUBLISH else Session.ONLY
        ports.getValue(to).inbox.tryEmit(AwareEvent.Message(Handle(from, session), message))
    }

    private fun key(a: Int, b: Int) = minOf(a, b) to maxOf(a, b)

    private fun linked(a: Int, b: Int) = key(a, b) in links

    /** [to]'s subscription finds [from]'s publication. */
    fun discover(from: Int, to: Int) {
        val info = ports[from]?.serviceInfo ?: return
        val target = ports[to]?.takeIf { it.serviceInfo != null } ?: return
        discoveries += Discovery(clock.nowMillis(), from, to)
        val session = if (twoSessions) Session.SUBSCRIBE else Session.ONLY
        target.inbox.tryEmit(AwareEvent.Discovered(Handle(from, session), info.copyOf()))
    }

    /** How [to] sees a message [from] sent through [session]: in its opposite session. */
    private fun arrivingFrom(from: Int, session: Session) = Handle(
        from,
        when (session) {
            Session.ONLY -> Session.ONLY
            Session.PUBLISH -> Session.SUBSCRIBE
            Session.SUBSCRIBE -> Session.PUBLISH
        },
    )

    inner class Port(val address: Int, private val messageBytes: Int) : AwarePort<Handle> {
        /** What reading [maxMessageBytes] throws; null for none. */
        var messageSizeFails: Exception? = null

        override val maxMessageBytes: Int get() = messageSizeFails?.let { throw it } ?: messageBytes

        var serviceInfo: ByteArray? = null
            private set

        /** How often the sessions started or their service info changed; a [publish] that changes nothing does not count. */
        var publishes = 0
            private set
        var stops = 0
            private set
        var publishFails = false

        /** Events, or a [Failure] to make the collector's flow throw. */
        internal val inbox = MutableSharedFlow<Any>(extraBufferCapacity = 4_096)

        @Suppress("UNCHECKED_CAST")
        override val events: Flow<AwareEvent<Handle>> = inbox.asSharedFlow().map {
            if (it is Failure) throw it.exception
            it as AwareEvent<Handle>
        }

        /** Makes [events] throw [exception] for whoever collects it now. */
        fun failEvents(exception: Exception = IllegalStateException("Aware events failed")) {
            inbox.tryEmit(Failure(exception))
        }

        /** Ends the sessions without telling the link, as a framework that drops them silently. */
        fun loseSessions() {
            serviceInfo = null
        }

        /** Does nothing while the sessions run with this [serviceInfo]; starts sessions that ended. */
        override suspend fun publish(serviceInfo: ByteArray, eventTag: Short) {
            check(!publishFails) { "Publish failed" }
            if (serviceInfo.contentEquals(this.serviceInfo)) return
            val starting = this.serviceInfo == null
            this.serviceInfo = serviceInfo.copyOf()
            publishes++
            val neighbours = links.mapNotNull { (a, b) -> if (a == address) b else if (b == address) a else null }
            neighbours.forEach { other ->
                discover(address, other)
                if (starting) discover(other, address)
            }
        }

        override suspend fun send(to: Handle, message: ByteArray): Boolean {
            paused.first { !it }
            throws(address, to.address, AwareFrames.parse(message))?.let { throw it }
            if (hangs(address, to.address, AwareFrames.parse(message))) {
                transmissions += Transmission(clock.nowMillis(), address, to.address, message.copyOf(), delivered = false)
                awaitCancellation()
            }
            delay(sendMillis(address, to.address, AwareFrames.parse(message)))
            val target = ports[to.address]
            val reachable = serviceInfo != null && target?.serviceInfo != null && linked(address, to.address)
            val delivered = reachable && !blocks(address, to.address, AwareFrames.parse(message)) && random.nextDouble() >= lossRate
            transmissions += Transmission(clock.nowMillis(), address, to.address, message.copyOf(), delivered)
            if (!delivered) return false
            val from = arrivingFrom(address, to.session)
            target.inbox.tryEmit(AwareEvent.Message(from, message.copyOf()))
            if (random.nextDouble() < duplicateRate) {
                val later = random.nextLong(1, COPY_DELAY_MILLIS)
                scope.launch {
                    delay(later)
                    if (target.serviceInfo == null) return@launch
                    transmissions += Transmission(clock.nowMillis(), address, to.address, message.copyOf(), delivered = true, copy = true)
                    target.inbox.tryEmit(AwareEvent.Message(from, message.copyOf()))
                }
            }
            return true
        }

        override suspend fun stop() {
            serviceInfo = null
            stops++
        }
    }

    private class Failure(val exception: Exception)

    companion object {
        const val SEND_MILLIS = 20L
        const val COPY_DELAY_MILLIS = 3_000L
    }
}
