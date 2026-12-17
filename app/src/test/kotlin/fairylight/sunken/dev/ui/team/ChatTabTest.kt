package fairylight.sunken.dev.ui.team

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.event.EventInfo
import fairylight.core.team.ChatMessage
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The team chat inside the team home: reading, searching, replying, editing and deleting. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class ChatTabTest {
    @get:Rule
    val rule = createComposeRule()

    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Kellerparty", 0, 3_600_000, 2, listOf("Bar", "Garden")))
    private val minute = 60_000L
    private val now = 100 * minute
    private val me = 7L
    private val kim = 3L

    private fun message(id: Long, text: String, from: String = "Kim", member: Long = kim, ago: Long = minute) =
        ChatMessage(MessageId(id), now - ago, text, from, member = member)

    private var ui by mutableStateOf(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, myMember = me))

    /** Opens the chat showing [messages], newest first. */
    private fun showChat(vararg messages: ChatMessage, actions: TeamActions = TeamActions()) {
        ui = ui.copy(broadcasts = messages.toList())
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = actions, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
            }
        }
        rule.onNode(hasText("Chat") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        rule.waitForIdle()
    }

    @Test
    fun an_edited_message_says_so() {
        showChat(message(1, "Meet at the stage").copy(edited = true))

        rule.onNode(hasText("Meet at the stage") and hasText("edited", substring = true)).assertIsDisplayed()
    }

    @Test
    fun a_deleted_message_stays_as_a_placeholder() {
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "", ago = 2 * minute).copy(deleted = true))

        rule.onNode(hasText("Kim") and hasText("This message was deleted")).assertIsDisplayed()
    }

    @Test
    fun a_message_that_arrives_deleted_is_not_announced() {
        showChat()

        ui = ui.copy(broadcasts = listOf(message(1, "", ago = 0).copy(deleted = true)))
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)

        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and hasContentDescription("Message from Kim", substring = true)).assertDoesNotExist()
    }
}
