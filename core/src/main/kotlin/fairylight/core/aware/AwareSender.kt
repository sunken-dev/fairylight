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
 * transfer that does not fit whole is turned away. The queue is guarded by [lock].
 */
internal class AwareSender(
    private val sendOnce: suspend (ByteArray) -> Boolean,
    private val onFrame: (sent: Boolean) -> Unit,
    private val maxFrames: Int = AwareTiming.QUEUE_MAX_FRAMES,
) {
    /** Compared by identity, so a failed frame drops exactly its own transfer. */
    private class Transfer(val frames: ArrayDeque<ByteArray>)

    private val lock = Mutex()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var presence: ByteArray? = null
    private val transfers = ArrayDeque<Transfer>()
    private var transferFrames = 0

    /** Queues the frames of one transfer; false when they do not fit. */
    suspend fun offer(frames: List<ByteArray>): Boolean {
        val fits = lock.withLock {
            if (transferFrames + frames.size > maxFrames - 1) return@withLock false
            transfers.addLast(Transfer(ArrayDeque(frames)))
            transferFrames += frames.size
            true
        }
        if (fits) wake.trySend(Unit)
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
            val (frame, transfer) = next
            val sent = deliver(frame)
            onFrame(sent)
            if (!sent && transfer != null) {
                lock.withLock { if (transfers.remove(transfer)) transferFrames -= transfer.frames.size }
            }
        }
    }

    private fun takeNext(): Pair<ByteArray, Transfer?>? {
        presence?.let {
            presence = null
            return it to null
        }
        val transfer = transfers.firstOrNull() ?: return null
        val frame = transfer.frames.removeFirst()
        transferFrames--
        if (transfer.frames.isEmpty()) transfers.removeFirst()
        return frame to transfer
    }

    private suspend fun deliver(frame: ByteArray): Boolean {
        repeat(AwareTiming.SEND_ATTEMPTS) {
            val acknowledged = try {
                withTimeoutOrNull(AwareTiming.SEND_TIMEOUT_MILLIS) { sendOnce(frame) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: RuntimeException) {
                false
            }
            if (acknowledged == true) return true
        }
        return false
    }
}
