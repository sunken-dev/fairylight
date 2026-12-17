package fairylight.sunken.dev.ble

import fairylight.core.ble.Framing
import fairylight.core.ble.MeshTiming
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.withTimeoutOrNull

/** What a sync pull needs of the GATT connection it runs over; each call reports its end as a [SyncPullEvent]. */
interface SyncPullLink {
    fun requestFastConnection()

    /** False when the request could not start; the pull then uses the smallest MTU. */
    fun requestMtu(mtu: Int): Boolean

    fun discoverServices(): Boolean

    /** After discovery: whether the peer offers Fairylight sync with both characteristics and the notification switch. */
    fun findSync(): Boolean

    /** Switches on the answer's notifications; false when that could not start. */
    fun enableAnswers(): Boolean

    /** Writes one request frame; [confirmed] asks the peer to acknowledge it. False when the write could not start. */
    fun writeRequest(frame: ByteArray, confirmed: Boolean): Boolean
}

/** The GATT callbacks a pull waits for. */
sealed interface SyncPullEvent {
    data class Connection(val connected: Boolean) : SyncPullEvent

    /** The negotiated MTU; null when negotiating failed. */
    data class Mtu(val mtu: Int?) : SyncPullEvent

    data class Services(val ok: Boolean) : SyncPullEvent

    data class Written(val ok: Boolean) : SyncPullEvent

    class Frame(val bytes: ByteArray) : SyncPullEvent
}

/**
 * One short pull over a connection being set up: wait for it, ask for the fastest interval and a
 * large MTU, find the sync service, switch on notifications, send the request, collect the answer.
 * Every request frame but the last is written without waiting for an answer; the last one is
 * confirmed, and frames arrive in order. A disconnect at any step ends the pull.
 */
class SyncPull(private val link: SyncPullLink, private val events: ReceiveChannel<SyncPullEvent>) {
    /** The peer's answer, or null when anything failed, the peer went away or it took too long. */
    suspend fun run(request: ByteArray, maxAnswerBytes: Int = MeshTiming.SYNC_MAX_RESPONSE_BYTES + 64): ByteArray? = try {
        withTimeoutOrNull(MeshTiming.SYNC_TIMEOUT_MILLIS) { exchange(request, maxAnswerBytes) }
    } catch (_: Disconnected) {
        null
    }

    private suspend fun exchange(request: ByteArray, maxAnswerBytes: Int): ByteArray? {
        val connected = withTimeoutOrNull(MeshTiming.GATT_CONNECT_TIMEOUT_MILLIS) { next<SyncPullEvent.Connection>() }
        if (connected?.connected != true) return null
        link.requestFastConnection()
        val mtu = if (link.requestMtu(MeshTiming.REQUESTED_MTU)) next<SyncPullEvent.Mtu>().mtu ?: DEFAULT_MTU else DEFAULT_MTU
        if (!link.discoverServices() || !next<SyncPullEvent.Services>().ok) return null
        if (!link.findSync()) return null
        if (!link.enableAnswers() || !next<SyncPullEvent.Written>().ok) return null
        val frames = Framing.split(request, Framing.frameSize(mtu))
        for ((index, frame) in frames.withIndex()) {
            val confirmed = index == frames.lastIndex
            // Also unconfirmed writes report back once sent, and only one write may be under way at a time.
            if (!link.writeRequest(frame, confirmed) || !next<SyncPullEvent.Written>().ok) return null
        }
        val reassembler = Framing.Reassembler(maxAnswerBytes)
        while (true) {
            reassembler.add(next<SyncPullEvent.Frame>().bytes)?.let { return it }
        }
    }

    /** The peer went away mid-exchange: an ordinary failed sync, never a cancellation of the caller. */
    private class Disconnected : Exception()

    /** Waits for the next event of type [T]; a disconnect while waiting ends the exchange. */
    private suspend inline fun <reified T : SyncPullEvent> next(): T {
        while (true) {
            val event = events.receive()
            if (event is T) return event
            if (event is SyncPullEvent.Connection && !event.connected) throw Disconnected()
        }
    }

    private companion object {
        const val DEFAULT_MTU = 23
    }
}
