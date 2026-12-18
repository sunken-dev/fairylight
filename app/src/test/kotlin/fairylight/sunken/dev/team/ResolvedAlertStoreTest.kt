package fairylight.sunken.dev.team

import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.team.TeamMessage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ResolvedAlertStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val file get() = tmp.root.resolve("resolved-alerts")
    private val party = EventId(7)
    private val kim = TeamMessage.AlertResolved(MessageId(1), 100, by = "Kim (they/them)")
    private val sam = TeamMessage.AlertResolved(MessageId(-2), 200, by = "Sam; the second")

    @Test
    fun resolutions_survive_a_restart_once_each() {
        ResolvedAlertStore(file).apply {
            add(party, kim)
            add(party, sam)
            add(party, kim)
        }

        assertEquals(listOf(kim, sam), ResolvedAlertStore(file).load(party))
    }

    @Test
    fun they_belong_to_one_event() {
        val store = ResolvedAlertStore(file)
        store.add(party, kim)

        store.add(EventId(8), sam)

        assertEquals(emptyList<TeamMessage.AlertResolved>(), store.load(party))
        assertEquals(listOf(sam), store.load(EventId(8)))
    }

    @Test
    fun leaving_the_event_clears_them_and_a_missing_or_damaged_file_holds_none() {
        val store = ResolvedAlertStore(file)
        val none = store.load(party)
        store.add(party, kim)

        store.clear()
        val cleared = store.load(party)
        file.writeText("7\nnot a resolution")

        assertEquals(listOf(none, cleared, store.load(party)), List(3) { emptyList<TeamMessage.AlertResolved>() })
    }
}
