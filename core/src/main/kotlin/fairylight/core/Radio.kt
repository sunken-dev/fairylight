package fairylight.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** A message as heard on the air, with the neighbour that transmitted it. */
data class Received(val envelope: Envelope, val from: PeerId)

/**
 * What a [MeshNode] needs from the air: who is in range, what arrives, and a way to
 * transmit. Transmission is best effort and may throw; the node tolerates that.
 */
interface Radio {
    val peers: StateFlow<Set<PeerId>>
    val incoming: Flow<Received>
    suspend fun broadcast(envelope: Envelope)
}
