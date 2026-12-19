package fairylight.core.aware

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The frames waiting for one neighbour, sent one at a time by [run]. Each frame gets up to
 * [AwareTiming.SEND_ATTEMPTS] attempts of [AwareTiming.SEND_TIMEOUT_MILLIS] each, and a frame
 * that fails drops the rest of its transfer. At most [maxFrames] frames wait: one slot holds
 * only the newest presence frame, which goes first; transfers share the other slots, and a
 * transfer that does not fit whole is turned away ([onRefused]). The queue is guarded by [lock].
 */
internal class AwareSender(
    /** One attempt at [frame]; [presence] tells the presence frame from the frames of a transfer. */
    private val sendOnce: suspend (frame: ByteArray, presence: Boolean) -> Boolean,
    private val onFrame: (sent: Boolean) -> Unit,
    private val onRefused: () -> Unit,
    private val maxFrames: Int = AwareTiming.QUEUE_MAX_FRAMES,
) {
    /** Compared by identity, so a failed frame drops exactly its own transfer. */
    private class Transfer(val frames: ArrayDeque<ByteArray>, val onDone: (sent: Boolean) -> Unit)

    private class Next(val frame: ByteArray, val transfer: Transfer?, val last: Boolean)

    private val lock = Mutex()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var presence: ByteArray? = null
    private val transfers = ArrayDeque<Transfer>()
    private var transferFrames = 0

    /**
     * Queues the frames of one transfer; false when they do not fit. [onDone] hears whether all
     * of them were acknowledged, unless the sender is cancelled first.
     */
    suspend fun offer(frames: List<ByteArray>, onDone: (sent: Boolean) -> Unit = {}): Boolean {
        val fits = lock.withLock {
            if (transferFrames + frames.size > maxFrames - 1) return@withLock false
            transfers.addLast(Transfer(ArrayDeque(frames), onDone))
            transferFrames += frames.size
            true
        }
        if (fits) wake.trySend(Unit) else onRefused()
        return fits
    }

    /** Replaces the presence frame waiting, if any. */
    suspend fun offerPresence(frame: ByteArray) {
        lock.withLock { presence = frame }
        wake.trySend(Unit)
    }

    suspend fun run(): Nothing {
        while (true) {
            val next = lock.withLock { takeNext() }
            if (next == null) {
                wake.receive()
                continue
            }
            val sent = deliver(next.frame, presence = next.transfer == null)
            onFrame(sent)
            val transfer = next.transfer ?: continue
            if (!sent) {
                lock.withLock { if (transfers.remove(transfer)) transferFrames -= transfer.frames.size }
                transfer.onDone(false)
            } else if (next.last) {
                transfer.onDone(true)
            }
        }
    }

    private fun takeNext(): Next? {
        presence?.let {
            presence = null
            return Next(it, transfer = null, last = true)
        }
        val transfer = transfers.firstOrNull() ?: return null
        val frame = transfer.frames.removeFirst()
        transferFrames--
        val last = transfer.frames.isEmpty()
        if (last) transfers.removeFirst()
        return Next(frame, transfer, last)
    }

    private suspend fun deliver(frame: ByteArray, presence: Boolean): Boolean {
        repeat(AwareTiming.SEND_ATTEMPTS) {
            val acknowledged = try {
                withTimeoutOrNull(AwareTiming.SEND_TIMEOUT_MILLIS) { sendOnce(frame, presence) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (acknowledged == true) return true
        }
        return false
    }
}
