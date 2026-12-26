package fairylight.sunken.dev.ui.history

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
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
        val items = historyOf(held, EventId(1), nowWall = now, readTeam = { null }, readWrist = { null })
        assertEquals(listOf(4L, 3L, 2L, 1L), items.map { it.id })
        assertEquals(now - 60_000, items.last().atWall)
        val team = items.single { it.id == 3L }
        assertEquals(true, team.encrypted)
        assertEquals(false, team.readable)
    }

    @Test
    fun a_team_phone_reads_its_team_messages() {
        val chat = TeamMessage.Broadcast(MessageId(9), now, "Meet at the bar", "Kim", member = 3)
        val items = historyOf(held, EventId(1), nowWall = now, readTeam = { chat }, readWrist = { null })
        val team = items.single { it.id == 3L }
        assertEquals("it was sent encrypted", true, team.encrypted)
        assertEquals(true, team.readable)
        assertEquals(chat, team.team)
    }

    @Test
    fun a_status_repeated_as_a_heartbeat_reads_as_a_team_message() {
        val status = TeamMessage.Status(member = 3, atWall = now, name = "Kim", busy = false)
        val heartbeat = env(5, 10_000, fairylight.core.TeamHeartbeat(1, byteArrayOf(4, 5, 6)))

        val item = historyOf(listOf(heartbeat), EventId(1), nowWall = now, readTeam = { status }, readWrist = { null }).single()

        assertEquals(HistoryKind.TEAM, item.kind)
        assertEquals(status, item.team)
    }

    @Test
    fun a_team_phone_shows_what_an_encrypted_message_says_and_keeps_the_lock() {
        val chat = TeamMessage.Broadcast(MessageId(9), now, "Meet at the bar", "Kim", member = 3)
        val items = historyOf(held, EventId(1), nowWall = now, readTeam = { chat }, readWrist = { null })
        rule.setContent { FairylightTheme { EventHistoryScreen(items, zones = listOf("Bar"), onBack = {}) } }
        rule.onNode(hasText("Chat · Kim: Meet at the bar") and hasContentDescription("Encrypted")).assertIsDisplayed()
        rule.onNodeWithText("Encrypted · team only").assertDoesNotExist()
    }

    @Test
    fun the_screen_lists_what_was_received_and_says_what_is_encrypted() {
        val items = historyOf(held, EventId(1), nowWall = now, readTeam = { null }, readWrist = { null })
        rule.setContent { FairylightTheme { EventHistoryScreen(items, zones = listOf("Bar"), onBack = {}) } }
        rule.onNodeWithText("Help alert").assertIsDisplayed()
        rule.onNodeWithText("Encrypted · team only").assertIsDisplayed()
        rule.onNodeWithText("Bar closes at 2").assertIsDisplayed()
    }

    private val minute = 60_000L
    private val original = TeamMessage.Broadcast(MessageId(9), now - 3 * minute, "Meet at the bar", "Kim", member = 3)

    /** [messages] as team payloads held by this phone, each [minute] newer than the one before. */
    private fun teamHistory(vararg messages: TeamMessage): List<HistoryItem> {
        val held = messages.mapIndexed { i, _ -> env(10L + i, (messages.size - i) * minute, TeamPayload(1, byteArrayOf(i.toByte()))) }
        return historyOf(held, EventId(1), nowWall = now, readTeam = { body -> messages[(body as TeamPayload).ciphertext.single().toInt()] }, readWrist = { null })
    }

    private fun show(items: List<HistoryItem>) = rule.setContent { FairylightTheme { EventHistoryScreen(items, zones = listOf("Bar"), onBack = {}) } }

    @Test
    fun a_deleted_chat_message_shows_as_deleted_and_never_with_its_text() {
        val items = teamHistory(original, TeamMessage.BroadcastDelete(MessageId(9), now - 2 * minute, member = 3))

        show(items)

        rule.onNodeWithText("Chat · Kim: message deleted").assertIsDisplayed()
        rule.onNodeWithText("Meet at the bar", substring = true).assertDoesNotExist()
        assertEquals("the delete is no row of its own", 1, items.size)
    }

    @Test
    fun an_edited_chat_message_shows_its_latest_text_marked_as_edited() {
        val items = teamHistory(
            original,
            TeamMessage.BroadcastEdit(MessageId(9), now - 2 * minute, "Meet at the gate", member = 3),
            TeamMessage.BroadcastEdit(MessageId(9), now - minute, "Meet at the stage", member = 3),
        )

        show(items)

        rule.onNodeWithText("Chat · Kim: Meet at the stage (edited)").assertIsDisplayed()
        rule.onNodeWithText("Meet at the gate", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Meet at the bar", substring = true).assertDoesNotExist()
        assertEquals("edits are no rows of their own", 1, items.size)
    }

    @Test
    fun a_reaction_is_no_row_of_its_own() {
        val items = teamHistory(original, TeamMessage.BroadcastReaction(MessageId(9), now - 2 * minute, member = 4, name = "Sam", emoji = "👍"))

        show(items)

        rule.onNodeWithText("Chat · Kim: Meet at the bar").assertIsDisplayed()
        assertEquals(1, items.size)
    }

    @Test
    fun a_pin_is_no_row_of_its_own() {
        val items = teamHistory(original, TeamMessage.BroadcastPin(MessageId(9), now - 2 * minute, member = 4, name = "Sam", pinned = true))

        assertEquals(1, items.size)
    }

    @Test
    fun a_change_the_team_board_refuses_leaves_the_chat_message_as_it_was() {
        val items = teamHistory(original, TeamMessage.BroadcastDelete(MessageId(9), now - 2 * minute, member = 4))

        show(items)

        rule.onNodeWithText("Chat · Kim: Meet at the bar").assertIsDisplayed()
    }

    @Test
    fun an_empty_history_says_so() {
        rule.setContent { FairylightTheme { EventHistoryScreen(emptyList(), zones = emptyList(), onBack = {}) } }
        rule.onNodeWithText("Nothing received yet.").assertIsDisplayed()
    }

    @Test
    fun a_guests_cancel_is_listed_without_its_secret() {
        val items = historyOf(listOf(env(5, 10_000, fairylight.core.GuestCancel(MessageId(1), ByteArray(16)))), EventId(1), nowWall = now, readTeam = { null }, readWrist = { null })
        assertEquals(HistoryKind.CANCELLED, items.single().kind)
        assertEquals(null, items.single().text)
    }

    @Test
    fun an_alert_passed_on_for_another_event_says_so_and_names_no_zone_of_this_one() {
        val others = listOf(
            env(6, 10_000, GuestAlert(ZoneId(0))).copy(eventId = EventId(2)),
            env(7, 20_000, PublicAlert(now, "Secret show at 3", ByteArray(64))).copy(eventId = EventId(2)),
        )

        show(historyOf(others, EventId(1), nowWall = now, readTeam = { null }, readWrist = { null }))

        rule.onNodeWithText("Help alert").assertIsDisplayed()
        rule.onAllNodesWithText("From another event").assertCountEquals(2)
        rule.onNodeWithText("Bar").assertDoesNotExist()
        rule.onNodeWithText("Secret show at 3").assertDoesNotExist()
    }

    @Test
    fun a_beacons_reports_read_as_network_news_and_the_zone_it_adds_as_a_team_message() {
        val report = fairylight.core.BeaconReport(shortLived = false, byteArrayOf(1))
        val setup = fairylight.core.BeaconSetupMessage(7, byteArrayOf(2))
        val zone = TeamMessage.AlertZone(MessageId(1), now, fairylight.core.ZoneId(0))

        val read = historyOf(listOf(env(5, 0, report)), EventId(1), nowWall = now, readTeam = { zone }, readWrist = { null }).single()
        val unread = historyOf(listOf(env(5, 0, report), env(6, 0, setup)), EventId(1), nowWall = now, readTeam = { null }, readWrist = { null })

        assertEquals(HistoryKind.TEAM to zone, read.kind to read.team)
        assertEquals(List(2) { Triple(HistoryKind.NETWORK, true, false) }, unread.map { Triple(it.kind, it.encrypted, it.readable) })
    }
}
