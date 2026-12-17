package fairylight.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class MeshNodeTest {
    private val clock = FakeClock()

    private fun CoroutineScope.node(air: InMemoryAir, id: Int) =
        MeshNode(PeerId(id), air.radioFor(PeerId(id)), MeshStore(clock), this)

    private fun TestScope.collect(node: MeshNode): MutableList<Envelope> {
        val got = mutableListOf<Envelope>()
        backgroundScope.launch { node.delivered.collect { got += it } }
        return got
    }

    @Test
    fun message_reaches_node_never_in_range_of_sender() = runTest {
        val air = InMemoryAir()
        val a = backgroundScope.node(air, 1)
        backgroundScope.node(air, 2)
        val c = backgroundScope.node(air, 3)
        air.link(PeerId(1), PeerId(2))
        air.link(PeerId(2), PeerId(3))
        val atC = collect(c)
        runCurrent()

        val sent = a.send(GuestAlert(zone = ZoneId(4)), EventId(42))
        runCurrent()

        assertEquals(1, atC.size)
        assertEquals(sent.id, atC.single().id)
        assertEquals(2, atC.single().hops)
        assertEquals(PeerId(1), atC.single().origin)
    }

    @Test
    fun the_advertised_digest_drops_heartbeats_once_they_expire() = runTest {
        val a = backgroundScope.node(InMemoryAir(), 1)
        val alert = a.send(GuestAlert(zone = null), null)
        a.send(TeamHeartbeat(1, byteArrayOf(1)), null)

        clock.advance(MeshStore.HEARTBEAT_LIFETIME_MILLIS)
        a.expireStale()

        assertEquals(fairylight.core.ble.digestOf(listOf(alert.id)), a.digest.value)
    }

    @Test
    fun duplicates_delivered_once() = runTest {
        val air = InMemoryAir()
        val a = backgroundScope.node(air, 1)
        backgroundScope.node(air, 2)
        val c = backgroundScope.node(air, 3)
        air.link(PeerId(1), PeerId(2))
        air.link(PeerId(2), PeerId(3))
        air.link(PeerId(1), PeerId(3))
        val atC = collect(c)
        runCurrent()

        a.send(GuestAlert(zone = null), null)
        runCurrent()

        assertEquals(1, atC.size)
    }

    @Test
    fun sender_does_not_deliver_its_own_message_back_to_itself() = runTest {
        val air = InMemoryAir()
        val a = backgroundScope.node(air, 1)
        backgroundScope.node(air, 2)
        air.link(PeerId(1), PeerId(2))
        val atA = collect(a)
        runCurrent()

        a.send(GuestAlert(zone = null), null)
        runCurrent()

        assertEquals(emptyList(), atA)
    }

    @Test
    fun unlinked_nodes_do_not_hear_each_other() = runTest {
        val air = InMemoryAir()
        val a = backgroundScope.node(air, 1)
        val b = backgroundScope.node(air, 2)
        val atB = collect(b)
        runCurrent()

        a.send(GuestAlert(zone = null), null)
        runCurrent()

        assertEquals(emptyList(), atB)
    }

    @Test
    fun failing_broadcast_does_not_stop_receiving() = runTest {
        val radio = FlakyRadio()
        val node = MeshNode(PeerId(1), radio, MeshStore(clock), backgroundScope)
        val got = collect(node)
        runCurrent()

        radio.deliver(alert(origin = PeerId(2)))
        radio.deliver(alert(origin = PeerId(3)))
        runCurrent()

        assertEquals(2, got.size)
        assertEquals(2, node.transmitFailures.value)
    }

    @Test
    fun relaying_stops_at_max_hops() = runTest {
        val air = InMemoryAir()
        val nodes = (1..4).map { id -> MeshNode(PeerId(id), air.radioFor(PeerId(id)), MeshStore(clock, maxHops = 2), backgroundScope) }
        (1..3).forEach { air.link(PeerId(it), PeerId(it + 1)) }
        val atThird = collect(nodes[2])
        val atFourth = collect(nodes[3])
        runCurrent()

        nodes[0].send(GuestAlert(zone = null), null)
        runCurrent()

        assertEquals(1, atThird.size)
        assertEquals(emptyList(), atFourth)
    }

    @Test
    fun peers_reflect_links() = runTest {
        val air = InMemoryAir()
        val a = backgroundScope.node(air, 1)
        backgroundScope.node(air, 2)
        air.link(PeerId(1), PeerId(2))
        assertEquals(setOf(PeerId(2)), a.peers.value)
        air.unlink(PeerId(1), PeerId(2))
        assertEquals(emptySet(), a.peers.value)
    }
}

private class FlakyRadio : Radio {
    private val inbox = kotlinx.coroutines.flow.MutableSharedFlow<Received>(extraBufferCapacity = 8)
    override val peers = kotlinx.coroutines.flow.MutableStateFlow(setOf(PeerId(2)))
    override val incoming = inbox
    override suspend fun broadcast(envelope: Envelope): Unit = throw IllegalStateException("adapter off")
    fun deliver(envelope: Envelope) {
        inbox.tryEmit(Received(envelope, from = envelope.origin))
    }
}
