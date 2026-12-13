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
