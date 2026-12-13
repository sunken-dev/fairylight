package fairylight.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** What a [MeshNode] needs from the air: who is in range, what arrives, and a way to transmit. */
interface Radio {
    val peers: StateFlow<Set<PeerId>>
    val incoming: Flow<Envelope>
    suspend fun broadcast(envelope: Envelope)
}
