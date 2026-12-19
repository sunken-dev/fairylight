package fairylight.core.aware

import kotlinx.coroutines.flow.Flow

/**
 * What [AwareLink] needs from Wi-Fi Aware. [R] is the platform's handle of a peer, which is no
 * stable identity: peer ids travel in the presence. [publish] starts or updates this phone's
 * publish and subscribe sessions for [eventTag] with [serviceInfo]; [stop] ends them, and a
 * later [publish] starts them again. [send] returns true once the peer acknowledged the
 * message, false on failure. [events] carries discoveries and messages while sessions run.
 */
interface AwarePort<R> {
    val maxMessageBytes: Int
    val events: Flow<AwareEvent<R>>

    suspend fun publish(serviceInfo: ByteArray, eventTag: Short)

    suspend fun send(to: R, message: ByteArray): Boolean

    suspend fun stop()
}

sealed interface AwareEvent<R> {
    /** A publication matching this phone's event tag, with its service info (a presence advert). */
    class Discovered<R>(val from: R, val serviceInfo: ByteArray) : AwareEvent<R>

    class Message<R>(val from: R, val bytes: ByteArray) : AwareEvent<R>
}
