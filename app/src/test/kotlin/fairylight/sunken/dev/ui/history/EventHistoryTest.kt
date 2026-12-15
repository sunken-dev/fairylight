package fairylight.sunken.dev.ui.history

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.AlertReply
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.MessageId
import fairylight.core.PeerId
import fairylight.core.PublicAlert
import fairylight.core.ReplyKind
import fairylight.core.TeamPayload
import fairylight.core.ZoneId
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EventHistoryTest {
    @get:Rule
    val rule = createComposeRule()

    private val now = 1_000_000L
    private fun env(id: Long, age: Long, body: fairylight.core.Body) = Envelope(MessageId(id), EventId(1), PeerId(5), 1, age, body)

    private val held = listOf(
        env(1, 60_000, GuestAlert(ZoneId(0))),
        env(2, 50_000, AlertReply(MessageId(1), ReplyKind.COMING, ByteArray(64))),
        env(3, 40_000, TeamPayload(1, byteArrayOf(1, 2, 3))),
        env(4, 30_000, PublicAlert(now - 30_000, "Bar closes at 2", ByteArray(64))),
    )

    @Test
    fun newest_first_with_its_time_and_unreadable_team_messages_marked_encrypted() {
        val items = historyOf(held, nowWall = now, readTeam = { null }, readWrist = { null })
        assertEquals(listOf(4L, 3L, 2L, 1L), items.map { it.id })
        assertEquals(now - 60_000, items.last().atWall)
        assertEquals(true, items.single { it.id == 3L }.encrypted)
    }

    @Test
    fun a_team_phone_reads_its_team_messages() {
        val chat = TeamMessage.Broadcast(MessageId(9), now, "Meet at the bar", "Kim", member = 3)
        val items = historyOf(held, nowWall = now, readTeam = { chat }, readWrist = { null })
        val team = items.single { it.id == 3L }
        assertEquals(false, team.encrypted)
        assertEquals(chat, team.team)
    }

    @Test
    fun the_screen_lists_what_was_received_and_says_what_is_encrypted() {
        val items = historyOf(held, nowWall = now, readTeam = { null }, readWrist = { null })
        rule.setContent { FairylightTheme { EventHistoryScreen(items, zones = listOf("Bar"), onBack = {}) } }
        rule.onNodeWithText("Call for help").assertIsDisplayed()
        rule.onNodeWithText("Encrypted · team only").assertIsDisplayed()
        rule.onNodeWithText("Bar closes at 2").assertIsDisplayed()
    }

    @Test
    fun an_empty_history_says_so() {
        rule.setContent { FairylightTheme { EventHistoryScreen(emptyList(), zones = emptyList(), onBack = {}) } }
        rule.onNodeWithText("Nothing received yet.").assertIsDisplayed()
    }
}
