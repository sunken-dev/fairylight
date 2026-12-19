package fairylight.core.aware

import kotlinx.coroutines.flow.Flow

/**
 * What [AwareLink] needs from Wi-Fi Aware. [R] is the platform's handle of a peer, which is no
 * stable identity: peer ids travel in the presence. [publish] starts or updates this phone's
 * publish and subscribe sessions for [eventTag] with [serviceInfo]; the link calls it on every
 * tick, so it does nothing while both sessions run with this [serviceInfo], and starts again any
 * session that ended. [stop] ends them, and a later [publish] starts them again. [send] returns
 * true once the peer acknowledged the message, false on failure.
 *
 * [events] carries discoveries and messages while sessions run. It is one hot flow for the
 * port's whole life, like a SharedFlow: it stays open across [stop] and [publish], does not
 * throw, and delivers from the moment collection starts. The link may publish before it
 * collects, so it can miss a discovery; the other phone covers that, as it discovers this
 * phone's publication and tells this phone its presence. Should [events] end or throw anyway,
 * [AwareLink] clears its run, stops the port and starts again.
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
