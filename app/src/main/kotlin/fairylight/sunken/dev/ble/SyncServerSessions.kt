package fairylight.sunken.dev.ble

import fairylight.core.ble.Framing
import fairylight.core.ble.MeshTiming
import fairylight.core.ble.SyncProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/** What the sync server needs of Bluetooth for a connected peer [P]. */
interface SyncServerLink<P> {
    /** Starts sending [frame] as a notification; false when it could not start. Its end goes to [SyncServerSessions.notificationSent]. */
    fun notify(peer: P, frame: ByteArray): Boolean

    fun disconnect(peer: P)
}

/**
 * The sync server's rules for the phones connected to it, apart from Bluetooth itself ([link]).
 * A request arrives as framed writes and its answer leaves as framed notifications, strictly one
 * after another. Any nearby phone can connect, so each one gets one answer at a time, at most
 * [MAX_CONCURRENT_REPLIES] answers run at once, requests and connections are bounded in size and
 * time, and nothing a peer sends can throw.
 */
class SyncServerSessions<P : Any>(
    private val scope: CoroutineScope,
    private val answer: suspend (ByteArray) -> ByteArray,
    private val link: SyncServerLink<P>,
    private val log: (String) -> Unit,
) {
    private val mtus = ConcurrentHashMap<P, Int>()
    private val requests = ConcurrentHashMap<P, Framing.Reassembler>()
    private val replies = ConcurrentHashMap<P, Job>()
    private val connectionTimers = ConcurrentHashMap<P, Job>()
    private val sent = ConcurrentHashMap<P, CompletableDeferred<Boolean>>()

    /** Below API 33 the value lives on the shared characteristic, so notifications must never overlap. */
    private val notifyLock = Mutex()

    /** A peer that connects and never finishes must not hold one of the few connection slots. */
    fun connected(peer: P) {
        connectionTimers.put(peer, scope.launch {
            delay(MAX_CONNECTION_MILLIS)
            link.disconnect(peer)
        })?.cancel()
    }

    fun disconnected(peer: P) {
        connectionTimers.remove(peer)?.cancel()
        replies.remove(peer)?.cancel()
        requests.remove(peer)
        mtus.remove(peer)
        sent.remove(peer)?.complete(false)
    }

    fun mtuChanged(peer: P, mtu: Int) {
        mtus[peer] = mtu
    }

    /** Whether a write to the request characteristic is accepted: whole values only, no prepared (long) or offset writes. */
    fun accepts(prepared: Boolean, offset: Int, value: ByteArray?): Boolean = !prepared && offset == 0 && value != null

    /** One accepted frame of [peer]'s request; the complete request is answered unless too many answers already run. */
    fun requestFrame(peer: P, frame: ByteArray) {
        if (replies[peer]?.isActive == true) return
        val request = requests.getOrPut(peer) { Framing.Reassembler(SyncProtocol.MAX_REQUEST_BYTES) }.add(frame) ?: return
        if (replies.size >= MAX_CONCURRENT_REPLIES) return
        val reply = scope.launch(start = CoroutineStart.LAZY) { reply(peer, request) }
        replies[peer] = reply
        reply.start()
    }

    fun notificationSent(peer: P, success: Boolean) {
        sent.remove(peer)?.complete(success)
    }

    fun stop() {
        replies.values.forEach(Job::cancel)
        connectionTimers.values.forEach(Job::cancel)
        replies.clear()
        connectionTimers.clear()
        requests.clear()
        mtus.clear()
        sent.values.forEach { it.complete(false) }
        sent.clear()
    }

    private suspend fun reply(peer: P, request: ByteArray) {
        try {
            val frames = Framing.split(answer(request), Framing.frameSize(mtus[peer] ?: DEFAULT_MTU))
            val delivered = withTimeoutOrNull(MeshTiming.SYNC_TIMEOUT_MILLIS) {
                frames.all { frame -> notify(peer, frame) }
            }
            if (delivered != true) log("sync answer not delivered to a peer")
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            log("sync answer failed: ${e.javaClass.simpleName}")
        } finally {
            replies.remove(peer, currentCoroutineContext()[Job])
        }
    }

    private suspend fun notify(peer: P, frame: ByteArray): Boolean = notifyLock.withLock {
        val done = CompletableDeferred<Boolean>().also { sent[peer] = it }
        link.notify(peer, frame) && done.await()
    }

    companion object {
        const val MAX_CONCURRENT_REPLIES = 3
        const val DEFAULT_MTU = 23
        const val MAX_CONNECTION_MILLIS = MeshTiming.SYNC_TIMEOUT_MILLIS + MeshTiming.GATT_CONNECT_TIMEOUT_MILLIS
    }
}
