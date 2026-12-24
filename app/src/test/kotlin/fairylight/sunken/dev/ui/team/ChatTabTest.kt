package fairylight.sunken.dev.ui.team

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpRect
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import fairylight.sunken.dev.ui.common.hasClickLabel
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import org.junit.Assert.assertEquals
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.event.EventInfo
import fairylight.core.team.ChatMessage
import fairylight.core.team.Reaction
import fairylight.core.team.PinnedMessage
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertHasClickAction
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

    private var back: androidx.activity.OnBackPressedDispatcher? = null

    /** The phone's wall clock as the chat reads it. */
    private var clock = now

    private var colors: androidx.compose.material3.ColorScheme? = null

    private var ui by mutableStateOf(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, myMember = me))

    private var keyboardOpen by mutableStateOf(false)

    /** Opens the chat showing [messages], newest first. */
    private fun showChat(
        vararg messages: ChatMessage,
        actions: TeamActions = TeamActions(),
        fontScale: Float = 1f,
        haptics: HapticFeedback? = null,
        reducedMotion: Boolean = false,
        held: Held? = null,
        recentReactions: List<String> = fairylight.sunken.dev.settings.DEFAULT_REACTIONS,
        emojis: fairylight.sunken.dev.ui.emoji.EmojiCatalog? = null,
    ) {
        ui = ui.copy(broadcasts = messages.toList())
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FairylightTheme {
                    colors = androidx.compose.material3.MaterialTheme.colorScheme
                    CompositionLocalProvider(
                        LocalHapticFeedback provides (haptics ?: LocalHapticFeedback.current),
                        LocalReducedMotion provides reducedMotion,
                        fairylight.sunken.dev.ui.emoji.LocalEmojiCatalog provides emojis,
                    ) {
                        back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                        TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = actions, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}, wallClock = { clock }, held = held, recentReactions = recentReactions, keyboardOpen = keyboardOpen)
                    }
                }
            }
        }
        rule.onNode(hasText("Chat") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        rule.waitForIdle()
    }

    @Test
    fun a_short_chat_sits_right_above_the_input_like_in_a_messenger() {
        showChat(message(1, "Meet at the bar"))

        val bubble = bubble("Meet at the bar").getBoundsInRoot()
        val input = rule.onNode(hasSetTextAction() and hasText("Message to the team")).getBoundsInRoot()

        assertTrue("$bubble right above $input", input.top - bubble.bottom < 40.dp)
    }

    @Test
    fun an_own_message_just_sent_shows_at_the_bottom_of_a_long_chat() {
        val older = (1L..40L).map { message(it, "Older message $it", ago = (41 - it) * minute) }.reversed()
        showChat(*older.toTypedArray())

        ui = ui.copy(broadcasts = listOf(message(41, "On my way", from = "Me", member = me, ago = 0)) + older)
        rule.waitForIdle()

        bubble("On my way").assertIsDisplayed()
    }

    @Test
    fun a_teammates_new_message_shows_while_the_newest_was_on_show() {
        val older = (1L..40L).map { message(it, "Older message $it", ago = (41 - it) * minute) }.reversed()
        showChat(*older.toTypedArray())

        ui = ui.copy(broadcasts = listOf(message(41, "Anyone at the bar?", ago = 0)) + older)
        rule.waitForIdle()

        bubble("Anyone at the bar?").assertIsDisplayed()
    }

    @Test
    fun a_teammates_new_message_leaves_older_messages_being_read_in_place() {
        val older = (1L..40L).map { message(it, "Older message $it", ago = (41 - it) * minute) }.reversed()
        showChat(*older.toTypedArray())
        rule.onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToIndex(30)
        rule.waitForIdle()
        val reading = bubble("Older message 10").getBoundsInRoot()

        ui = ui.copy(broadcasts = listOf(message(41, "Anyone at the bar?", ago = 0)) + older)
        rule.waitForIdle()

        assertEquals(reading, bubble("Older message 10").getBoundsInRoot())
    }

    @Test
    fun an_own_message_just_sent_shows_also_while_older_messages_were_being_read() {
        val older = (1L..40L).map { message(it, "Older message $it", ago = (41 - it) * minute) }.reversed()
        showChat(*older.toTypedArray())
        rule.onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToIndex(30)
        rule.waitForIdle()

        ui = ui.copy(broadcasts = listOf(message(41, "On my way", from = "Me", member = me, ago = 0)) + older)
        rule.waitForIdle()

        bubble("On my way").assertIsDisplayed()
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

    private val searchField get() = rule.onNode(hasSetTextAction() and androidx.compose.ui.test.hasImeAction(androidx.compose.ui.text.input.ImeAction.Search))

    private fun search(query: String) {
        rule.onNodeWithContentDescription("More options").performClick()
        rule.onNodeWithText("Search").performClick()
        searchField.performTextInput(query)
    }

    /** The bubble's text with its search marks; the bubble merges its texts into one node. */
    private fun markedRanges(text: String): List<String> {
        val node = rule.onNode(hasText(text, substring = true)).fetchSemanticsNode()
        val shown = node.config[SemanticsProperties.Text].single { it.text.contains(text) }
        return shown.spanStyles.filter { it.item.background.alpha > 0f }.map { shown.text.substring(it.start, it.end) }
    }

    @Test
    fun the_chat_keeps_settings_and_offers_search_in_its_overflow_menu() {
        showChat(message(1, "Meet at the bar"))

        rule.onNodeWithContentDescription("Settings").assertIsDisplayed()
        rule.onNodeWithContentDescription("More options").performClick()

        rule.onNodeWithText("Search").assertIsDisplayed()
    }

    @Test
    fun the_settings_button_keeps_its_place_when_the_chat_menu_appears() {
        showChat(message(1, "Meet at the bar"))
        val inChat = rule.onNodeWithContentDescription("Settings").getUnclippedBoundsInRoot()

        rule.onNode(hasText("Alerts") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()

        assertEquals(inChat, rule.onNodeWithContentDescription("Settings").getUnclippedBoundsInRoot())
    }

    @Test
    fun other_tabs_have_no_chat_menu() {
        showChat(message(1, "Meet at the bar"))

        rule.onNode(hasText("Alerts") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()

        rule.onNodeWithContentDescription("More options").assertDoesNotExist()
    }

    @Test
    fun search_takes_the_title_place_and_the_cursor() {
        showChat(message(1, "Meet at the bar"))

        rule.onNodeWithContentDescription("More options").performClick()
        rule.onNodeWithText("Search").performClick()

        searchField.assert(isFocused())
        rule.onNodeWithText("Kellerparty · Team").assertDoesNotExist()
    }

    @Test
    fun screen_readers_hear_the_hint_while_the_search_is_empty_and_then_the_typed_query() {
        showChat(message(1, "Meet at the bar"))
        rule.onNodeWithContentDescription("More options").performClick()
        rule.onNodeWithText("Search").performClick()
        val empty = searchField.fetchSemanticsNode().config

        searchField.performTextInput("bar")

        assertEquals("Search messages", empty.getOrNull(SemanticsProperties.Text)?.joinToString { it.text })
        searchField.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
        searchField.assert(hasText("bar"))
    }

    @Test
    fun search_marks_every_match_and_starts_at_the_newest() {
        showChat(message(3, "Bar closes soon, bar staff leave", ago = minute), message(2, "On my way", ago = 2 * minute), message(1, "Meet at the bar", ago = 3 * minute))

        search("bar")

        rule.onNodeWithText("1 of 2").assertIsDisplayed()
        assertEquals(listOf("Bar", "bar"), markedRanges("Bar closes soon"))
        assertEquals(listOf("bar"), markedRanges("Meet at the bar"))
        assertEquals(emptyList<String>(), markedRanges("On my way"))
        rule.onNode(hasText("Bar closes soon", substring = true) and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Current match")).assertExists()
    }

    private fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test
    fun search_marks_are_light_with_dark_text_and_stand_out_on_every_bubble() {
        showChat(mine(2, "Bar closes soon"), message(1, "Meet at the bar", ago = 3 * minute))

        search("bar")

        val node = bubble("Meet at the bar").fetchSemanticsNode()
        val mark = node.config[SemanticsProperties.Text].single { it.text == "Meet at the bar" }.spanStyles.single().item
        val scheme = colors!!
        assertTrue("mark text ${contrast(mark.color, mark.background)}", contrast(mark.color, mark.background) >= 4.5f)
        listOf(scheme.primaryContainer, scheme.surfaceContainerHigh, scheme.tertiaryContainer).forEach { bubble ->
            assertTrue("mark on $bubble: ${contrast(mark.background, bubble)}", contrast(mark.background, bubble) >= 3f)
        }
        assertTrue("the mark is lighter than the bubbles", mark.background.luminance() > scheme.surfaceContainerHigh.luminance())
    }

    @Test
    fun the_arrows_step_through_older_and_newer_matches() {
        showChat(message(3, "Bar closes soon", ago = minute), message(2, "On my way", ago = 2 * minute), message(1, "Meet at the bar", ago = 3 * minute))
        search("bar")
        rule.onNodeWithContentDescription("Newer match").assertIsNotEnabled()

        rule.onNodeWithContentDescription("Older match").performClick()

        rule.onNodeWithText("2 of 2").assertIsDisplayed()
        rule.onNode(hasText("Meet at the bar", substring = true) and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Current match")).assertExists()
        rule.onNodeWithContentDescription("Older match").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Newer match").assertIsEnabled().performClick()
        rule.onNodeWithText("1 of 2").assertIsDisplayed()
    }

    @Test
    fun the_keyboard_search_key_steps_to_the_next_older_match() {
        showChat(message(3, "Bar closes soon", ago = minute), message(1, "Meet at the bar", ago = 3 * minute))
        search("bar")

        searchField.performImeAction()

        rule.onNodeWithText("2 of 2").assertIsDisplayed()
    }

    @Test
    fun the_result_count_is_announced() {
        showChat(message(1, "Meet at the bar"))

        search("bar")

        rule.onNode(hasText("1 of 1") and SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).assertExists()
    }

    @Test
    fun the_first_count_is_said_by_the_live_region_that_was_there_before_typing() {
        showChat(message(1, "Meet at the bar"))
        rule.onNodeWithContentDescription("More options").performClick()
        rule.onNodeWithText("Search").performClick()
        val before = rule.onAllNodes(announced).fetchSemanticsNodes().map { it.id }

        searchField.performTextInput("b")

        val count = rule.onNode(hasText("1 of 1") and announced).fetchSemanticsNode()
        assertTrue("${count.id} in $before", count.id in before)
    }

    @Test
    fun while_typing_only_the_count_is_said() {
        showChat(mine(3, "Bar closes soon", ago = minute), message(1, "Meet at the bar", ago = 3 * minute))

        search("bar")

        rule.onNode(hasText("1 of 2") and announced).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    }

    @Test
    fun a_pause_in_typing_says_the_match_with_its_sender_and_text() {
        showChat(mine(3, "Bar closes soon", ago = minute), message(1, "Meet at the bar", ago = 3 * minute))
        search("bar")

        rule.mainClock.advanceTimeBy(1_500)

        rule.onNode(hasText("1 of 2") and announced).assert(hasContentDescription("1 of 2, You: Bar closes soon"))
    }

    @Test
    fun each_match_stepped_to_is_said_with_its_sender_and_text() {
        showChat(mine(3, "Bar closes soon", ago = minute), message(1, "Meet at the bar", ago = 3 * minute))
        search("bar")

        rule.onNodeWithContentDescription("Older match").performClick()

        rule.onNode(hasText("2 of 2") and announced).assert(hasContentDescription("2 of 2, Kim: Meet at the bar"))
    }

    @Test
    fun the_match_the_keyboard_search_key_steps_to_is_said_with_its_sender_and_text() {
        showChat(mine(3, "Bar closes soon", ago = minute), message(1, "Meet at the bar", ago = 3 * minute))
        search("bar")

        searchField.performImeAction()

        rule.onNode(hasText("2 of 2") and announced).assert(hasContentDescription("2 of 2, Kim: Meet at the bar"))
    }

    @Test
    fun a_search_without_matches_says_so() {
        showChat(message(1, "Meet at the bar"))

        search("stage")

        rule.onNodeWithText("No matches").assertIsDisplayed()
        rule.onNodeWithContentDescription("Older match").assertIsNotEnabled()
    }

    @Test
    fun deleted_messages_are_never_found() {
        showChat(message(1, "", ago = minute).copy(deleted = true))

        search("deleted")

        rule.onNodeWithText("No matches").assertIsDisplayed()
    }

    @Test
    fun the_current_match_scrolls_into_view() {
        val many = (1..40).map { message(it.toLong(), "Message $it", ago = it * minute) }
        showChat(*many.toTypedArray())

        search("Message 40")

        rule.onNode(hasText("Message 40") and hasSetTextAction().not()).assertIsDisplayed()
    }

    @Test
    fun closing_the_search_brings_back_the_title_and_unmarks_the_messages() {
        showChat(message(1, "Meet at the bar"))
        search("bar")

        rule.onNodeWithContentDescription("Close search").performClick()

        rule.onNodeWithText("Kellerparty · Team").assertIsDisplayed()
        searchField.assertDoesNotExist()
        assertEquals(emptyList<String>(), markedRanges("Meet at the bar"))
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun the_search_bar_fits_a_phone_held_sideways() {
        showChat(message(3, "Bar closes soon"), message(1, "Meet at the bar", ago = 3 * minute))

        search("bar")

        assertSearchBarFits()
    }

    @Test
    fun the_search_bar_fits_with_large_text() {
        showChat(message(3, "Bar closes soon"), message(1, "Meet at the bar", ago = 3 * minute), fontScale = 2f)

        search("bar")

        assertSearchBarFits()
    }

    private fun assertSearchBarFits() {
        val root = rule.onRoot().getBoundsInRoot()
        val parts = listOf(searchField, rule.onNodeWithText("1 of 2"), rule.onNodeWithContentDescription("Older match"), rule.onNodeWithContentDescription("Newer match"), rule.onNodeWithContentDescription("Close search"))
        parts.forEach { part ->
            val bounds = part.assertIsDisplayed().getBoundsInRoot()
            assertTrue("$bounds within $root", bounds.left >= root.left && bounds.right <= root.right && bounds.top >= root.top && bounds.bottom <= root.bottom)
        }
        val field = searchField.getBoundsInRoot()
        assertTrue("room to type: $field", field.right - field.left >= 100.dp)
    }

    private val highlighted = SemanticsMatcher("is highlighted") { node ->
        node.config.getOrElseNullable(SemanticsProperties.StateDescription) { null }?.contains("Highlighted") == true
    }

    private fun SemanticsNodeInteraction.performCustomAction(label: String) {
        val action = fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
        rule.runOnIdle { action.action() }
    }

    private fun bubble(text: String) = rule.onNode(hasText(text, substring = true) and hasSetTextAction().not() and hasText("Pinned message", substring = true).not())

    @Test
    fun tapping_a_message_highlights_every_message_of_its_sender() {
        showChat(message(3, "Thanks", ago = minute), message(2, "On my way", from = "Sam", member = 4, ago = 2 * minute), message(1, "Meet at the bar", ago = 3 * minute))

        bubble("Meet at the bar").performClick()

        bubble("Meet at the bar").assert(highlighted)
        bubble("Thanks").assert(highlighted)
        bubble("On my way").assert(highlighted.not())
    }

    private fun SemanticsNodeInteraction.pixel(x: androidx.compose.ui.unit.Dp, fromRight: Boolean = false): androidx.compose.ui.graphics.Color {
        val image = captureToImage().toPixelMap()
        val px = with(rule.density) { x.roundToPx() }
        return image[if (fromRight) image.width - 1 - px else px, image.height / 2]
    }

    /**
     * Needs real text metrics (NATIVE graphics): with Robolectric's legacy ones the outlined field grows by
     * 2 dp once its label floats, which real fonts do not do.
     */
    private fun assertTypingMovesNothing() {
        val input = rule.onNode(hasSetTextAction())
        val messages = rule.onNode((hasScrollToIndexAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)))
        val field = input.getBoundsInRoot()
        val list = messages.getBoundsInRoot()

        input.performClick()
        val focusedField = input.getBoundsInRoot()
        val focusedList = messages.getBoundsInRoot()
        input.performTextInput("On my way")
        val typedField = input.getBoundsInRoot()
        val typedList = messages.getBoundsInRoot()

        assertEquals("the input, focused", field, focusedField)
        assertEquals("the messages, input focused", list, focusedList)
        assertEquals("the input, with text", field, typedField)
        assertEquals("the messages, with text", list, typedList)
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun taking_focus_and_text_moves_neither_the_input_nor_the_messages() {
        showChat(message(1, "Meet at the bar"))

        assertTypingMovesNothing()
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun held_sideways_with_large_text_taking_focus_and_text_moves_nothing() {
        showChat(message(1, "Meet at the bar"), fontScale = 1.5f)

        assertTypingMovesNothing()
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun a_highlighted_sender_keeps_their_bubble_colour_and_gets_an_accent_edge() {
        showChat(mine(2, "On my way"), message(1, "Meet at the bar", ago = 3 * minute))
        val scheme = colors!!

        // The tap as an action, not a touch: a touch leaves its ripple in the pixels for an unknown while.
        bubble("Meet at the bar").performSemanticsAction(SemanticsActions.OnClick)
        val bubble = rule.onNode(hasClickLabel("Stop highlighting"))

        assertEquals("the teammate's colour stays", scheme.surfaceContainerHigh, bubble.pixel(4.dp, fromRight = true))
        assertEquals("a leading edge in the accent colour", scheme.tertiary, bubble.pixel(2.dp))
        assertEquals("own messages keep their edge", scheme.primaryContainer, bubble("On my way").pixel(2.dp))
    }

    @Test
    fun tapping_a_message_of_the_highlighted_sender_again_removes_the_highlighting() {
        showChat(message(3, "Thanks", ago = minute), message(1, "Meet at the bar", ago = 3 * minute))
        bubble("Meet at the bar").performClick()

        bubble("Thanks").performClick()

        rule.onAllNodes(highlighted).assertCountEquals(0)
    }

    @Test
    fun tapping_another_senders_message_moves_the_highlighting_to_them() {
        showChat(message(2, "On my way", from = "Sam", member = 4, ago = 2 * minute), message(1, "Meet at the bar", ago = 3 * minute))
        bubble("Meet at the bar").performClick()

        bubble("On my way").performClick()

        bubble("On my way").assert(highlighted)
        bubble("Meet at the bar").assert(highlighted.not())
    }

    @Test
    fun the_tap_says_what_it_does_to_screen_readers() {
        showChat(message(2, "On my way", from = "Me", member = me, ago = 2 * minute), message(1, "Meet at the bar", ago = 3 * minute))

        bubble("Meet at the bar").assert(hasClickLabel("Highlight messages from Kim"))
        bubble("On my way").assert(hasClickLabel("Highlight your messages"))
        bubble("Meet at the bar").performClick()
        bubble("Meet at the bar").assert(hasClickLabel("Stop highlighting"))
    }

    @Test
    fun highlighting_a_sender_is_also_a_custom_action() {
        showChat(message(1, "Meet at the bar"))

        bubble("Meet at the bar").performCustomAction("Highlight messages from Kim")

        bubble("Meet at the bar").assert(highlighted)
    }

    private val replyBar = rule.onNodeWithContentDescription("Cancel reply")

    @Test
    fun swiping_a_teammates_message_towards_the_middle_replies_to_it() {
        showChat(message(1, "Meet at the bar"))

        bubble("Meet at the bar").performTouchInput { swipeRight(startX = left + 1f, endX = left + 150.dp.toPx()) }

        replyBar.assertIsDisplayed()
        rule.onNode(hasContentDescription("Reply to Kim: Meet at the bar")).assertIsDisplayed()
    }

    @Test
    fun swiping_an_own_message_towards_the_middle_replies_to_it() {
        showChat(message(1, "On my way", from = "Me", member = me))

        bubble("On my way").performTouchInput { swipeLeft(startX = right - 1f, endX = right - 150.dp.toPx()) }

        rule.onNode(hasContentDescription("Reply to your message: On my way")).assertIsDisplayed()
    }

    @Test
    fun swiping_away_from_the_middle_does_not_reply_but_turns_to_the_next_tab() {
        showChat(message(1, "Meet at the bar"))

        // Starts on the bubble and goes on across the screen, as a thumb does.
        bubble("Meet at the bar").performTouchInput { swipe(centerRight - Offset(1f, 0f), centerRight - Offset(300.dp.toPx(), 0f), durationMillis = 300) }
        rule.waitForIdle()

        replyBar.assertDoesNotExist()
        rule.onNodeWithText("People").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
    }

    @Test
    fun swiping_to_another_tab_while_typing_closes_the_keyboard() {
        showChat(message(1, "Meet at the bar"))
        rule.onNode(hasSetTextAction() and hasText("Message to the team")).performClick()
        rule.waitForIdle()
        assertTrue("keyboard open while typing", keyboard().isSoftInputVisible)

        bubble("Meet at the bar").performTouchInput { swipe(centerRight - Offset(1f, 0f), centerRight - Offset(300.dp.toPx(), 0f), durationMillis = 300) }
        rule.waitForIdle()

        rule.onNodeWithText("People").assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
        assertFalse("keyboard closed on the next tab", keyboard().isSoftInputVisible)
    }

    @Test
    fun tapping_another_tab_while_typing_closes_the_keyboard() {
        showChat(message(1, "Meet at the bar"))
        rule.onNode(hasSetTextAction() and hasText("Message to the team")).performClick()
        rule.waitForIdle()

        rule.onNode(hasText("Alerts") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        rule.waitForIdle()

        assertFalse("keyboard closed on the other tab", keyboard().isSoftInputVisible)
    }

    private fun keyboard() = org.robolectric.Shadows.shadowOf(
        androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
            .getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager,
    )

    @Test
    fun a_short_swipe_does_not_reply() {
        showChat(message(1, "Meet at the bar"))

        bubble("Meet at the bar").performTouchInput { swipeRight(startX = left + 1f, endX = left + 20.dp.toPx()) }

        replyBar.assertDoesNotExist()
    }

    @Test
    fun the_phone_ticks_once_when_the_swipe_is_far_enough_to_reply() {
        val ticks = mutableListOf<HapticFeedbackType>()
        val haptics = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                ticks += hapticFeedbackType
            }
        }
        showChat(message(1, "Meet at the bar"), haptics = haptics)

        bubble("Meet at the bar").performTouchInput { swipeRight(startX = left + 1f, endX = left + 150.dp.toPx()) }

        assertEquals(1, ticks.size)
    }

    @Test
    fun with_reduced_motion_a_swiped_message_is_back_in_place_at_once() {
        showChat(message(1, "Meet at the bar"), reducedMotion = true)
        val before = bubble("Meet at the bar").getBoundsInRoot()
        rule.mainClock.autoAdvance = false

        bubble("Meet at the bar").performTouchInput { swipeRight(startX = left + 1f, endX = left + 150.dp.toPx()) }
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()

        // Sideways only: the reply bar the swipe opens lifts the list.
        val after = bubble("Meet at the bar").getBoundsInRoot()
        assertEquals(before.left to before.right, after.left to after.right)
    }

    @Test
    fun a_reply_goes_out_naming_the_message_it_answers() {
        val replies = mutableListOf<Pair<String, MessageId>>()
        val plain = mutableListOf<String>()
        showChat(message(1, "Meet at the bar"), actions = TeamActions(broadcast = { plain += it }, reply = { text, to -> replies += text to to }))
        bubble("Meet at the bar").performTouchInput { swipeRight(startX = left + 1f, endX = left + 150.dp.toPx()) }

        rule.onNodeWithText("Message to the team").performTextInput("On my way")
        rule.onNodeWithContentDescription("Send to the team").performClick()

        assertEquals(listOf("On my way" to MessageId(1)), replies)
        assertEquals(emptyList<String>(), plain)
        replyBar.assertDoesNotExist()
    }

    @Test
    fun a_reply_can_be_called_off() {
        val replies = mutableListOf<Pair<String, MessageId>>()
        val plain = mutableListOf<String>()
        showChat(message(1, "Meet at the bar"), actions = TeamActions(broadcast = { plain += it }, reply = { text, to -> replies += text to to }))
        bubble("Meet at the bar").performTouchInput { swipeRight(startX = left + 1f, endX = left + 150.dp.toPx()) }

        replyBar.performClick()
        rule.onNodeWithText("Message to the team").performTextInput("All good")
        rule.onNodeWithContentDescription("Send to the team").performClick()

        assertEquals(listOf("All good"), plain)
        assertEquals(emptyList<Pair<String, MessageId>>(), replies)
    }

    @Test
    fun replying_is_also_a_custom_action() {
        showChat(message(1, "Meet at the bar"))

        bubble("Meet at the bar").performCustomAction("Reply")

        replyBar.assertIsDisplayed()
    }

    @Test
    fun a_reply_shows_the_message_it_answers_above_its_own_text() {
        showChat(message(2, "On my way", from = "Sam", member = 4).copy(replyTo = MessageId(1)), message(1, "Meet at the bar", ago = 2 * minute))

        val reply = bubble("On my way").fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }

        assertEquals(listOf("Sam", "Kim", "Meet at the bar", "On my way"), reply.take(4))
    }

    @Test
    fun every_message_says_who_wrote_it_to_screen_readers_also_without_a_name_on_show() {
        showChat(message(3, "Thanks", ago = minute), message(2, "Meet at the bar", ago = 2 * minute), mine(1, "On my way", ago = 3 * minute))

        val follow = bubble("Thanks").fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
        val own = bubble("On my way").fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }

        assertEquals("Kim", follow.first())
        assertEquals("You", own.first())
    }

    @Test
    fun a_reply_to_a_deleted_message_quotes_it_as_deleted() {
        showChat(message(2, "On my way", from = "Sam", member = 4).copy(replyTo = MessageId(1)), message(1, "", ago = 2 * minute).copy(deleted = true))

        bubble("On my way").assert(hasText("Message deleted"))
    }

    @Test
    fun a_reply_to_a_message_this_phone_does_not_have_says_so() {
        showChat(message(2, "On my way", from = "Sam", member = 4).copy(replyTo = MessageId(99)))

        bubble("On my way").assert(hasText("Earlier message"))
    }

    @Test
    fun tapping_a_quote_scrolls_to_the_original_and_sets_it_apart_for_a_moment() {
        val many = (1..40).map { message(it.toLong() + 1, "Message $it", ago = (it + 1) * minute) }
        showChat(message(1, "On my way", from = "Sam", member = 4).copy(replyTo = MessageId(41)), *many.toTypedArray())
        val original = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Original message")

        rule.onNode(hasText("Message 40") and hasText("On my way").not(), useUnmergedTree = true).performClick()

        bubble("Message 40").assertIsDisplayed().assert(original)
        rule.mainClock.advanceTimeBy(3_000)
        bubble("Message 40").assert(original.not())
    }

    @Test
    fun showing_the_original_message_says_it_to_screen_readers() {
        val many = (1..40).map { message(it.toLong() + 1, "Message $it", ago = (it + 1) * minute) }
        showChat(message(1, "On my way", from = "Sam", member = 4).copy(replyTo = MessageId(41)), *many.toTypedArray())

        bubble("On my way").performCustomAction("Show the original message")
        rule.mainClock.advanceTimeBy(1_000)

        rule.onNode(announced and hasContentDescription("Original message, Kim: Message 40")).assertExists()
    }

    @Test
    fun the_original_message_is_also_reached_by_a_custom_action() {
        val many = (1..40).map { message(it.toLong() + 1, "Message $it", ago = (it + 1) * minute) }
        showChat(message(1, "On my way", from = "Sam", member = 4).copy(replyTo = MessageId(41)), *many.toTypedArray())

        bubble("On my way").performCustomAction("Show the original message")

        bubble("Message 40").assertIsDisplayed()
    }


    private fun mine(id: Long, text: String, ago: Long = minute) = message(id, text, from = "Me", member = me, ago = ago)

    /** A button in the long-press popup, named by its icon. */
    private fun action(label: String) = rule.onNode(hasContentDescription(label) and hasClickAction())

    private fun actionsOf(text: String) =
        bubble(text).fetchSemanticsNode().config.getOrElse(SemanticsActions.CustomActions) { emptyList() }.map { it.label }

    @Test
    fun long_pressing_a_teammates_message_offers_reply_and_copy() {
        showChat(message(1, "Meet at the bar"))

        bubble("Meet at the bar").performTouchInput { longClick() }

        action("Reply").assertIsDisplayed()
        action("Copy").assertIsDisplayed()
        action("Edit").assertDoesNotExist()
        action("Delete").assertDoesNotExist()
    }

    @Test
    fun long_pressing_an_own_message_within_five_minutes_offers_edit_and_delete_too() {
        showChat(mine(1, "On my way", ago = 5 * minute))

        bubble("On my way").performTouchInput { longClick() }

        listOf("Reply", "Copy", "Edit", "Delete").forEach { action(it).assertIsDisplayed() }
    }

    @Test
    fun an_own_message_older_than_five_minutes_can_no_longer_be_edited_or_deleted() {
        showChat(mine(1, "On my way", ago = 5 * minute + 1))

        bubble("On my way").performTouchInput { longClick() }

        action("Copy").assertIsDisplayed()
        action("Edit").assertDoesNotExist()
        action("Delete").assertDoesNotExist()
    }

    @Test
    fun a_deleted_message_offers_no_actions() {
        showChat(message(1, "", ago = minute).copy(deleted = true))

        bubble("This message was deleted").performTouchInput { longClick() }

        action("Copy").assertDoesNotExist()
        action("Reply").assertDoesNotExist()
    }

    @Test
    fun reply_in_the_actions_starts_a_reply() {
        showChat(message(1, "Meet at the bar"))

        bubble("Meet at the bar").performTouchInput { longClick() }
        action("Reply").performClick()

        rule.onNode(hasContentDescription("Reply to Kim: Meet at the bar")).assertIsDisplayed()
    }

    @Test
    fun copy_puts_the_text_on_the_clipboard() {
        showChat(message(1, "Meet at the bar"))

        bubble("Meet at the bar").performTouchInput { longClick() }
        action("Copy").performClick()
        rule.waitForIdle()

        val clipboard = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
            .getSystemService(android.content.ClipboardManager::class.java)
        assertEquals("Meet at the bar", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }

    @Test
    fun on_android_12_and_older_copy_says_so() {
        val sdk = android.os.Build.VERSION.SDK_INT
        org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build.VERSION::class.java, "SDK_INT", 32)
        try {
            showChat(message(1, "Meet at the bar"))

            bubble("Meet at the bar").performTouchInput { longClick() }
            action("Copy").performClick()

            rule.onNode(hasText("Copied") and (announced or androidx.compose.ui.test.hasAnyAncestor(announced)), useUnmergedTree = true).assertExists()
        } finally {
            org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build.VERSION::class.java, "SDK_INT", sdk)
        }
    }

    @Test
    fun from_android_13_copy_leaves_the_confirmation_to_the_system() {
        showChat(message(1, "Meet at the bar"))

        bubble("Meet at the bar").performTouchInput { longClick() }
        action("Copy").performClick()

        rule.onNodeWithText("Copied").assertDoesNotExist()
    }

    @Test
    fun edit_puts_the_text_into_the_input_and_saves_it_for_the_team() {
        val edits = mutableListOf<Pair<MessageId, String>>()
        val plain = mutableListOf<String>()
        showChat(mine(1, "Meet at the bar"), actions = TeamActions(broadcast = { plain += it }, editBroadcast = { id, text -> edits += id to text; true }))
        rule.onNodeWithText("Message to the team").performTextInput("half written")

        bubble("Meet at the bar").performTouchInput { longClick() }
        action("Edit").performClick()
        val field = rule.onNode(hasSetTextAction() and hasText("Message to the team"))
        field.assert(hasText("Meet at the bar"))
        field.performTextReplacement("Meet at the stage")
        rule.onNodeWithContentDescription("Save changes").performClick()

        assertEquals(listOf(MessageId(1) to "Meet at the stage"), edits)
        assertEquals(emptyList<String>(), plain)
        field.assert(hasText("half written"))
    }

    @Test
    fun an_edit_can_be_called_off() {
        val edits = mutableListOf<Pair<MessageId, String>>()
        showChat(mine(1, "Meet at the bar"), actions = TeamActions(editBroadcast = { id, text -> edits += id to text; true }))
        bubble("Meet at the bar").performTouchInput { longClick() }
        action("Edit").performClick()

        rule.onNodeWithContentDescription("Cancel editing").performClick()

        rule.onNode(hasSetTextAction() and hasText("Message to the team")).assert(hasText("Meet at the bar").not())
        rule.onNodeWithContentDescription("Save changes").assertDoesNotExist()
        assertEquals(emptyList<Pair<MessageId, String>>(), edits)
    }

    @Test
    fun an_edit_whose_message_is_gone_sends_nothing() {
        val edits = mutableListOf<Pair<MessageId, String>>()
        val plain = mutableListOf<String>()
        showChat(mine(1, "Meet at the bar"), actions = TeamActions(broadcast = { plain += it }, editBroadcast = { id, text -> edits += id to text; true }))
        bubble("Meet at the bar").performTouchInput { longClick() }
        action("Edit").performClick()
        rule.onNode(hasSetTextAction() and hasText("Message to the team")).performTextReplacement("Meet at the stage")

        ui = ui.copy(broadcasts = emptyList())
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Save changes").performClick()

        assertEquals(emptyList<String>(), plain)
        assertEquals(emptyList<Pair<MessageId, String>>(), edits)
    }

    @Test
    fun delete_asks_first_and_then_deletes_for_the_whole_team() {
        val deleted = mutableListOf<MessageId>()
        showChat(mine(1, "Wrong chat"), actions = TeamActions(deleteBroadcast = { deleted += it; true }))

        bubble("Wrong chat").performTouchInput { longClick() }
        action("Delete").performClick()
        rule.onNodeWithText("Delete this message?").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        val afterCancel = deleted.toList()
        bubble("Wrong chat").performTouchInput { longClick() }
        action("Delete").performClick()
        rule.onNodeWithText("Delete").performClick()

        assertEquals(emptyList<MessageId>(), afterCancel)
        assertEquals(listOf(MessageId(1)), deleted)
    }

    private val tooLate = "Too late to change this. Messages can only be changed for 5 minutes."

    private val announced = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

    @Test
    fun a_save_after_five_minutes_keeps_the_new_text_and_says_it_is_too_late() {
        val edits = mutableListOf<Pair<MessageId, String>>()
        showChat(mine(1, "Meet at the bar", ago = 4 * minute), actions = TeamActions(editBroadcast = { id, text -> edits += id to text; true }))
        bubble("Meet at the bar").performTouchInput { longClick() }
        action("Edit").performClick()
        val field = rule.onNode(hasSetTextAction() and hasText("Message to the team"))
        field.performTextReplacement("Meet at the stage")

        clock += 2 * minute
        rule.onNodeWithContentDescription("Save changes").performClick()

        assertEquals(emptyList<Pair<MessageId, String>>(), edits)
        field.assert(hasText("Meet at the stage"))
        rule.onNodeWithContentDescription("Send to the team").assertIsEnabled()
        rule.onNode(hasText(tooLate) and (announced or androidx.compose.ui.test.hasAnyAncestor(announced)), useUnmergedTree = true).assertExists()
    }

    @Test
    fun an_edit_the_team_refuses_comes_back_into_the_input_and_says_it_is_too_late() {
        showChat(mine(1, "Meet at the bar"), actions = TeamActions(editBroadcast = { _, _ -> false }))
        bubble("Meet at the bar").performTouchInput { longClick() }
        action("Edit").performClick()
        val field = rule.onNode(hasSetTextAction() and hasText("Message to the team"))
        field.performTextReplacement("Meet at the stage")

        rule.onNodeWithContentDescription("Save changes").performClick()

        field.assert(hasText("Meet at the stage"))
        rule.onNode(hasText(tooLate) and (announced or androidx.compose.ui.test.hasAnyAncestor(announced)), useUnmergedTree = true).assertExists()
    }

    @Test
    fun too_late_shows_at_once_above_an_open_undo_offer_which_stays_usable() {
        var undone = 0
        showChat(mine(1, "Meet at the bar", ago = 4 * minute), actions = TeamActions(undo = { undone++ }), held = Held(HeldKind.FOUND, MessageId(9)))
        // The undo offer lies over the newest message, so not a long press but its Edit action.
        bubble("Meet at the bar").performCustomAction("Edit")
        val field = rule.onNode(hasSetTextAction() and hasText("Message to the team"))
        field.performTextReplacement("Meet at the stage")

        clock += 2 * minute
        rule.onNodeWithContentDescription("Save changes").performClick()

        val notice = rule.onNodeWithText(tooLate).assertIsDisplayed().getBoundsInRoot()
        val undo = rule.onNodeWithText("Undo").assertIsDisplayed().getBoundsInRoot()
        assertTrue("$notice above $undo above ${field.getBoundsInRoot()}", notice.bottom <= undo.top && undo.bottom <= field.getBoundsInRoot().top)
        rule.onNodeWithText("Undo").performClick()
        assertEquals(1, undone)
    }

    @Test
    fun a_delete_confirmed_after_five_minutes_says_it_is_too_late() {
        val deleted = mutableListOf<MessageId>()
        showChat(mine(1, "Wrong chat", ago = 4 * minute), actions = TeamActions(deleteBroadcast = { deleted += it; true }))
        bubble("Wrong chat").performTouchInput { longClick() }
        action("Delete").performClick()

        clock += 2 * minute
        rule.onNodeWithText("Delete").performClick()

        assertEquals(emptyList<MessageId>(), deleted)
        rule.onNode(hasText(tooLate) and (announced or androidx.compose.ui.test.hasAnyAncestor(announced)), useUnmergedTree = true).assertExists()
    }

    @Test
    fun edit_and_delete_go_away_when_the_five_minutes_end() {
        showChat(mine(1, "On my way", ago = 5 * minute - 1_000))
        val before = actionsOf("On my way")

        clock += 2_000
        rule.mainClock.advanceTimeBy(2_000)

        assertTrue(before.containsAll(listOf("Edit", "Delete")))
        assertEquals(listOf(false, false), listOf("Edit", "Delete").map { it in actionsOf("On my way") })
    }

    @Test
    fun open_actions_lose_edit_and_delete_when_the_five_minutes_end() {
        showChat(mine(1, "On my way", ago = 5 * minute - 1_000))
        bubble("On my way").performTouchInput { longClick() }
        action("Edit").assertIsDisplayed()

        clock += 2_000
        rule.mainClock.advanceTimeBy(2_000)

        action("Copy").assertIsDisplayed()
        action("Edit").assertDoesNotExist()
        action("Delete").assertDoesNotExist()
    }

    @Test
    fun edit_and_delete_are_custom_actions_only_for_own_recent_messages() {
        showChat(mine(3, "On my way", ago = minute), mine(2, "Earlier", ago = 6 * minute), message(1, "Meet at the bar", ago = 7 * minute))

        assertTrue(actionsOf("On my way").containsAll(listOf("Reply", "Edit", "Delete")))
        assertEquals(listOf(false, false), listOf("Edit", "Delete").map { it in actionsOf("Earlier") })
        assertEquals(listOf(false, false), listOf("Edit", "Delete").map { it in actionsOf("Meet at the bar") })
    }

    @Test
    fun the_delete_custom_action_asks_first_too() {
        val deleted = mutableListOf<MessageId>()
        showChat(mine(1, "Wrong chat"), actions = TeamActions(deleteBroadcast = { deleted += it; true }))

        bubble("Wrong chat").performCustomAction("Delete")

        rule.onNodeWithText("Delete this message?").assertIsDisplayed()
        assertEquals(emptyList<MessageId>(), deleted)
    }

    @Test
    fun the_long_press_says_what_it_does_to_screen_readers() {
        showChat(message(1, "Meet at the bar"))

        bubble("Meet at the bar").assert(SemanticsMatcher("long press shows actions") { it.config.getOrNull(SemanticsActions.OnLongClick)?.label == "Show actions" })
    }

    @Test
    fun back_ends_the_search() {
        showChat(message(1, "Meet at the bar"))
        search("bar")

        rule.runOnIdle { back!!.onBackPressed() }

        searchField.assertDoesNotExist()
        rule.onNodeWithText("Kellerparty · Team").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun held_sideways_a_reply_shows_the_quote_the_input_and_the_newest_message() {
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute))

        bubble("Meet at the bar").performTouchInput { swipeRight(startX = left + 1f, endX = left + 150.dp.toPx()) }

        rule.onNode(hasContentDescription("Reply to Kim: Meet at the bar")).assertIsDisplayed()
        rule.onNode(hasSetTextAction() and hasText("Message to the team")).assertIsDisplayed()
        bubble("On my way").assertIsDisplayed()
    }

    @Test
    fun with_large_text_the_actions_and_the_edit_bar_stay_reachable() {
        showChat(mine(1, "Meet at the bar"), fontScale = 2f)

        bubble("Meet at the bar").performTouchInput { longClick() }
        listOf("Reply", "Copy", "Edit", "Delete", "More reactions").forEach { assertOnScreen(action(it)) }
        action("Edit").performClick()

        rule.onNodeWithContentDescription("Cancel editing").assertIsDisplayed()
        rule.onNodeWithContentDescription("Save changes").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun held_sideways_the_actions_stay_reachable() {
        showChat(mine(1, "Meet at the bar"))

        bubble("Meet at the bar").performTouchInput { longClick() }

        listOf("Reply", "Copy", "Edit", "Delete", "React with 👌", "More reactions").forEach { assertOnScreen(action(it)) }
    }

    private fun assertOnScreen(node: SemanticsNodeInteraction) {
        val bounds = node.assertIsDisplayed().getUnclippedBoundsInRoot()
        val screen = rule.onAllNodes(SemanticsMatcher("root") { it.parent == null }).fetchSemanticsNodes().maxBy { it.size.height }
        val (width, height) = with(rule.density) { screen.size.width.toDp() to screen.size.height.toDp() }
        assertTrue("$bounds on a $width x $height screen", bounds.left >= 0.dp && bounds.top >= 0.dp && bounds.right <= width && bounds.bottom <= height)
    }

    private fun showReacted(vararg reactions: Reaction, recent: List<String> = fairylight.sunken.dev.settings.DEFAULT_REACTIONS, react: (MessageId, String?) -> Unit = { _, _ -> }) =
        showChat(message(1, "Meet at the bar").copy(reactions = reactions.toList()), actions = TeamActions(react = react), recentReactions = recent)

    @Test
    fun the_popup_sits_over_the_held_message_in_one_row_and_sets_the_message_apart() {
        showChat(mine(1, "On my way"))

        bubble("On my way").performTouchInput { longClick() }

        val message = bubble("On my way").assertIsSelected().getBoundsInRoot()
        val buttons = listOf("Reply", "Copy", "Pin", "Edit", "Delete", "React with 👌", "React with ❤️", "React with 🦄", "More reactions").map { action(it).getBoundsInRoot() }
        assertEquals("one row", 1, buttons.map { (it.top + it.bottom) / 2 }.distinct().size)
        assertTrue("above the message", buttons.first().bottom <= message.top)
        assertTrue("actions first", buttons.zipWithNext().all { (a, b) -> a.right <= b.left })
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun on_a_narrow_phone_the_emojis_wrap_into_a_second_row() {
        showChat(mine(1, "On my way"))

        bubble("On my way").performTouchInput { longClick() }

        val delete = action("Delete").getBoundsInRoot()
        val thumbs = action("React with 👌").getBoundsInRoot()
        assertTrue("$thumbs below $delete", thumbs.top >= delete.bottom)
        assertOnScreen(action("More reactions"))
    }

    @Test
    fun holding_a_message_ends_typing_so_the_keyboard_stays_closed_after_the_popup() {
        showChat(message(1, "Meet at the bar"))
        val field = rule.onNode(hasSetTextAction() and hasText("Message to the team"))
        field.performClick()

        bubble("Meet at the bar").performTouchInput { longClick() }
        action("Copy").performClick()

        field.assert(isFocused().not())
    }

    @Test
    fun the_popup_pins_a_message_for_the_team() {
        val pins = mutableListOf<Pair<MessageId, Boolean>>()
        showChat(message(1, "Meet at the bar"), actions = TeamActions(pin = { id, pinned -> pins += id to pinned }))

        bubble("Meet at the bar").performTouchInput { longClick() }
        action("Pin").performClick()

        assertEquals(listOf(MessageId(1) to true), pins)
    }

    @Test
    fun the_pinned_message_offers_unpin_instead() {
        val pins = mutableListOf<Pair<MessageId, Boolean>>()
        ui = ui.copy(pinned = listOf(PinnedMessage(MessageId(1), by = "Sam", atWall = now)))
        showChat(message(1, "Meet at the bar"), actions = TeamActions(pin = { id, pinned -> pins += id to pinned }))

        bubble("Meet at the bar").performTouchInput { longClick() }
        action("Pin").assertDoesNotExist()
        action("Unpin").performClick()

        assertEquals(listOf(MessageId(1) to false), pins)
    }

    @Test
    fun the_pinned_message_itself_carries_a_little_pin() {
        ui = ui.copy(pinned = listOf(PinnedMessage(MessageId(1), by = "Sam", atWall = now)))
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute))

        bubble("Meet at the bar").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Pinned"))
        bubble("On my way").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        rule.onNodeWithTag("pinned-mark", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun the_pinned_message_shows_above_the_chat_and_a_tap_leads_to_it() {
        ui = ui.copy(pinned = listOf(PinnedMessage(MessageId(1), by = "Sam", atWall = now)))
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute))

        val bar = rule.onNode(hasText("Pinned message", substring = true) and hasClickAction()).assertIsDisplayed()
        bar.assert(hasText("Kim") and hasText("Meet at the bar"))
        assertTrue(bar.getBoundsInRoot().bottom <= bubble("On my way").getBoundsInRoot().top)
        bar.performClick()

        bubble("Meet at the bar").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Pinned, Pinned message"))
    }

    private fun pinBoth() {
        ui = ui.copy(pinned = listOf(PinnedMessage(MessageId(2), by = "Sam", atWall = now), PinnedMessage(MessageId(1), by = "Sam", atWall = now - 1)))
    }

    private val pinnedBar get() = rule.onNode(hasText("Pinned message", substring = true) and hasClickAction())

    @Test
    fun several_pins_take_turns_in_the_bar_every_few_seconds() {
        pinBoth()
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute))
        rule.mainClock.autoAdvance = false
        val first = pinnedBar.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

        rule.mainClock.advanceTimeBy(5_000)
        val second = pinnedBar.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

        assertTrue(first, "Sam, On my way" in first && "1 of 2" in first)
        assertTrue(second, "Kim, Meet at the bar" in second && "2 of 2" in second)
    }

    @Test
    fun the_pins_are_swiped_left_to_the_next_and_right_back() {
        pinBoth()
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute), reducedMotion = true)

        // Across the message's text, the part of the bar that moves.
        pinnedBar.performTouchInput { swipeLeft(startX = centerX + width / 4f, endX = left + width / 8f) }
        rule.waitForIdle()
        val next = pinnedBar.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }
        pinnedBar.performTouchInput { swipeRight(startX = left + width / 4f, endX = right - width / 8f) }
        rule.waitForIdle()
        val back = pinnedBar.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

        assertTrue(next, "Kim, Meet at the bar" in next && "2 of 2" in next)
        assertTrue(back, "Sam, On my way" in back && "1 of 2" in back)
    }

    @Test
    fun the_pins_loop_from_the_last_to_the_first_and_back() {
        pinBoth()
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute), reducedMotion = true)

        pinnedBar.performTouchInput { swipeRight(startX = left + width / 4f, endX = right - width / 8f) }
        rule.waitForIdle()
        val beforeFirst = pinnedBar.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }
        pinnedBar.performTouchInput { swipeLeft(startX = centerX + width / 4f, endX = left + width / 8f) }
        rule.waitForIdle()
        val afterLast = pinnedBar.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

        assertTrue(beforeFirst, "Kim, Meet at the bar" in beforeFirst && "2 of 2" in beforeFirst)
        assertTrue(afterLast, "Sam, On my way" in afterLast && "1 of 2" in afterLast)
    }

    @Test
    fun with_reduced_motion_the_pins_stay_put() {
        pinBoth()
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute), reducedMotion = true)
        rule.mainClock.autoAdvance = false

        rule.mainClock.advanceTimeBy(10_000)

        pinnedBar.assert(hasText("Sam") and hasText("On my way"))
    }

    @Test
    fun screen_readers_step_to_the_next_pin_with_an_action() {
        pinBoth()
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute), reducedMotion = true)

        pinnedBar.performCustomAction("Next pinned message")

        pinnedBar.assert(hasText("Kim") and hasText("Meet at the bar"))
    }

    @Test
    fun a_tap_on_the_pins_leads_to_the_one_on_show() {
        pinBoth()
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute), reducedMotion = true)
        pinnedBar.performCustomAction("Next pinned message")

        pinnedBar.performClick()

        bubble("Meet at the bar").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Pinned, Pinned message"))
    }

    private val shownPin get() = pinnedBar.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

    /** A text inside the pinned bar, not in the messages below it. */
    private val inPinnedBar = hasAnyAncestor(hasClickAction() and hasAnyDescendant(hasText("Pinned message", substring = true)))

    /** How far the pinned message [text] sits from where the pins start; null while it is not the one on show. */
    private fun shiftOf(text: String): Float? {
        val line = rule.onAllNodes(hasText(text) and inPinnedBar, useUnmergedTree = true).fetchSemanticsNodes().singleOrNull() ?: return null
        val label = rule.onNode(hasText("Pinned message", substring = true), useUnmergedTree = true).fetchSemanticsNode()
        return line.positionInRoot.x - label.positionInRoot.x
    }

    private fun inPlace(text: String) = shiftOf(text)?.let { abs(it) < 0.5f } == true

    /** Steps the clock frame by frame until [done], for at most [maxMillis]; the clock's time then. */
    private fun stepUntil(maxMillis: Long = 2_000, done: () -> Boolean): Long {
        val start = rule.mainClock.currentTime
        while (!done()) {
            assertTrue("not within $maxMillis ms", rule.mainClock.currentTime - start < maxMillis)
            rule.mainClock.advanceTimeByFrame()
        }
        return rule.mainClock.currentTime
    }

    @Test
    fun a_turn_ends_with_the_next_pin_in_full_and_the_next_turn_comes_four_seconds_later() {
        pinBoth()
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute))
        rule.mainClock.autoAdvance = false

        rule.mainClock.advanceTimeBy(4_000)
        val settled = stepUntil { inPlace("Meet at the bar") }
        rule.mainClock.advanceTimeBy(3_900)
        val stillInPlace = inPlace("Meet at the bar")
        val nextTurn = stepUntil { !inPlace("Meet at the bar") }
        stepUntil { inPlace("On my way") }

        assertTrue(stillInPlace)
        // The turn's spring ends a few frames after its last visible pixel.
        assertTrue("next turn ${nextTurn - settled} ms after the last settled", nextTurn - settled in 4_000L..4_200L)
        assertTrue(shownPin, "1 of 2" in shownPin)
    }

    @Test
    fun a_swipe_starts_the_four_seconds_again() {
        pinBoth()
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute))
        rule.mainClock.autoAdvance = false

        rule.mainClock.advanceTimeBy(3_000)
        pinnedBar.performTouchInput { swipeLeft(startX = centerX + width / 4f, endX = left + width / 8f) }
        val settled = stepUntil { inPlace("Meet at the bar") }
        val nextTurn = stepUntil(maxMillis = 5_000) { !inPlace("Meet at the bar") }

        assertTrue("next turn ${nextTurn - settled} ms after the swipe settled", nextTurn - settled in 4_000L..4_100L)
    }

    @Test
    fun a_swipe_that_springs_back_starts_the_four_seconds_again_too() {
        pinBoth()
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute))
        rule.mainClock.autoAdvance = false

        rule.mainClock.advanceTimeBy(3_000)
        pinnedBar.performTouchInput { swipeLeft(startX = centerX, endX = centerX - width / 10f, durationMillis = 1_000) }
        val settled = stepUntil { inPlace("On my way") }
        val nextTurn = stepUntil(maxMillis = 5_000) { !inPlace("On my way") }

        assertTrue("next turn ${nextTurn - settled} ms after the swipe settled", nextTurn - settled in 4_000L..4_100L)
    }

    @Test
    fun a_swipe_that_cuts_a_turn_short_leaves_the_turns_going() {
        pinBoth()
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute))
        rule.mainClock.autoAdvance = false

        rule.mainClock.advanceTimeBy(4_000)
        stepUntil { !inPlace("On my way") }
        pinnedBar.performTouchInput { swipeRight(startX = left + width / 4f, endX = right - width / 8f) }
        val settled = stepUntil { inPlace("On my way") || inPlace("Meet at the bar") }
        val shown = listOf("On my way", "Meet at the bar").single(::inPlace)
        val nextTurn = stepUntil(maxMillis = 5_000) { !inPlace(shown) }

        assertTrue("next turn ${nextTurn - settled} ms after the swipe settled", nextTurn - settled in 4_000L..4_200L)
    }

    @Test
    fun no_turn_comes_while_a_finger_holds_the_pins() {
        pinBoth()
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute))
        rule.mainClock.autoAdvance = false

        pinnedBar.performTouchInput { down(center); moveBy(Offset(-width / 8f, 0f)) }
        val held = shiftOf("On my way")
        rule.mainClock.advanceTimeBy(6_000)
        val stillHeld = shiftOf("On my way")
        pinnedBar.performTouchInput { up() }
        val settled = stepUntil { inPlace("On my way") }
        val nextTurn = stepUntil(maxMillis = 5_000) { !inPlace("On my way") }

        assertTrue("moved by the finger: $held", held != null && held < 0f)
        assertEquals(held, stillHeld)
        assertTrue("next turn ${nextTurn - settled} ms after the finger let go", nextTurn - settled in 4_000L..4_100L)
    }

    @Test
    fun a_second_pin_joins_the_loop_in_both_directions() {
        ui = ui.copy(pinned = listOf(PinnedMessage(MessageId(1), by = "Sam", atWall = now - 1)))
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute), reducedMotion = true)

        pinBoth()
        rule.waitForIdle()
        val first = shownPin
        pinnedBar.performTouchInput { swipeRight(startX = left + width / 4f, endX = right - width / 8f) }
        rule.waitForIdle()
        val beforeFirst = shownPin
        pinnedBar.performTouchInput { swipeLeft(startX = centerX + width / 4f, endX = left + width / 8f) }
        rule.waitForIdle()
        val afterLast = shownPin

        assertTrue(first, "Sam, On my way" in first && "1 of 2" in first)
        assertTrue(beforeFirst, "Kim, Meet at the bar" in beforeFirst && "2 of 2" in beforeFirst)
        assertTrue(afterLast, "Sam, On my way" in afterLast && "1 of 2" in afterLast)
    }

    @Test
    fun a_new_pin_shows_first_and_joins_the_loop() {
        pinBoth()
        showChat(message(3, "Bring ice", from = "Lou", member = 5), message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute), reducedMotion = true)
        pinnedBar.performTouchInput { swipeLeft(startX = centerX + width / 4f, endX = left + width / 8f) }
        rule.waitForIdle()

        pinThree()
        rule.waitForIdle()
        val newest = shownPin
        pinnedBar.performTouchInput { swipeRight(startX = left + width / 4f, endX = right - width / 8f) }
        rule.waitForIdle()
        val beforeNewest = shownPin

        assertTrue(newest, "Lou, Bring ice" in newest && "1 of 3" in newest)
        assertTrue(beforeNewest, "Kim, Meet at the bar" in beforeNewest && "3 of 3" in beforeNewest)
    }


    /** Where the pinned label, the sender and the message start, in that order. */
    private fun pinStarts(sender: String, text: String) =
        listOf(hasText("Pinned message", substring = true), hasText(sender) and inPinnedBar, hasText(text) and inPinnedBar)
            .map { rule.onNode(it, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left }

    /** At the density of a phone (2.25), where a start a few pixels off shows. */
    @Test
    @Config(qualifiers = "w480dp-h1066dp-360dpi")
    fun the_pinned_label_sender_and_message_share_one_start_edge_once_a_turn_or_swipe_settles() {
        pinBoth()
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute))
        rule.mainClock.autoAdvance = false
        val first = pinStarts("Sam", "On my way")

        rule.mainClock.advanceTimeBy(5_000)
        val afterTurn = pinStarts("Kim", "Meet at the bar")
        pinnedBar.performTouchInput { swipeLeft(startX = centerX + width / 4f, endX = left + width / 8f) }
        rule.mainClock.advanceTimeBy(1_000)
        val afterSwipe = pinStarts("Sam", "On my way")

        for (starts in listOf(first, afterTurn, afterSwipe)) assertEquals("label, sender, message: $starts", 1, starts.distinct().size)
    }

    private fun pinThree() {
        ui = ui.copy(pinned = listOf(PinnedMessage(MessageId(3), by = "Sam", atWall = now), PinnedMessage(MessageId(2), by = "Sam", atWall = now - 1), PinnedMessage(MessageId(1), by = "Sam", atWall = now - 2)))
    }

    private fun showThreePinned() {
        pinThree()
        showChat(message(3, "Bring ice", from = "Lou", member = 5), message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute), reducedMotion = true)
    }

    private fun swipeToNext(): String {
        pinnedBar.performTouchInput { swipeLeft(startX = centerX + width / 4f, endX = left + width / 8f) }
        rule.waitForIdle()
        return shownPin
    }

    private fun swipeToPrevious(): String {
        pinnedBar.performTouchInput { swipeRight(startX = left + width / 4f, endX = right - width / 8f) }
        rule.waitForIdle()
        return shownPin
    }

    @Test
    fun three_pins_are_swiped_forward_round_the_loop() {
        showThreePinned()

        val shown = List(4) { swipeToNext() }

        assertEquals(
            listOf("Pinned message 2 of 3, Sam, On my way", "Pinned message 3 of 3, Kim, Meet at the bar", "Pinned message 1 of 3, Lou, Bring ice", "Pinned message 2 of 3, Sam, On my way"),
            shown,
        )
    }

    @Test
    fun three_pins_are_swiped_back_round_the_loop() {
        showThreePinned()

        val shown = List(4) { swipeToPrevious() }

        assertEquals(
            listOf("Pinned message 3 of 3, Kim, Meet at the bar", "Pinned message 2 of 3, Sam, On my way", "Pinned message 1 of 3, Lou, Bring ice", "Pinned message 3 of 3, Kim, Meet at the bar"),
            shown,
        )
    }

    private val longPin = "Meet at the big oak behind the stage at nine and bring the fairy lights"

    /** A long pin, the newest, and a short one, taking turns unless [reducedMotion]. */
    private fun pinLongAndShort(fontScale: Float = 1f, reducedMotion: Boolean = false) {
        ui = ui.copy(pinned = listOf(PinnedMessage(MessageId(2), by = "Sam", atWall = now), PinnedMessage(MessageId(1), by = "Sam", atWall = now - 1)))
        showChat(message(2, longPin), message(1, "On my way", from = "Sam", member = 4, ago = 2 * minute), fontScale = fontScale, reducedMotion = reducedMotion)
    }

    private fun layoutOf(matcher: SemanticsMatcher): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        rule.onNode(matcher, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single()
    }

    private fun pinLayout(text: String): TextLayoutResult = layoutOf(hasText(text) and inPinnedBar)

    /**
     * The pin on show: [sender] on a line of its own, uncut, and below it [text] on at most two lines, none cut
     * through; both inside the bar, which is on screen.
     */
    private fun assertPinFits(sender: String, text: String, inFull: Boolean = true) {
        val nameLayout = pinLayout(sender)
        val layout = pinLayout(text)
        val name = rule.onNode(hasText(sender) and inPinnedBar, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val said = rule.onNode(hasText(text) and inPinnedBar, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val bar = pinnedBar.getBoundsInRoot()
        val root = rule.onRoot().getBoundsInRoot()
        assertTrue("'$sender' on one line, in full", nameLayout.lineCount == 1 && !nameLayout.didOverflowHeight && !nameLayout.isLineEllipsized(0))
        assertTrue("'$sender' above '$text': $name, $said", name.bottom <= said.top && name.left == said.left)
        assertTrue("'$text' on ${layout.lineCount} lines or cut through", layout.lineCount <= 2 && layout.multiParagraph.height <= layout.size.height)
        if (inFull) assertTrue("'$text' cut short", !layout.didOverflowHeight && !layout.isLineEllipsized(layout.lineCount - 1))
        for (part in listOf(name, said)) {
            assertTrue("$part within the bar $bar", part.left >= bar.left && part.right <= bar.right && part.top >= bar.top && part.bottom <= bar.bottom)
        }
        assertTrue("$bar on screen $root", bar.left >= root.left && bar.right <= root.right && bar.top >= root.top && bar.bottom <= root.bottom)
    }

    @Test
    fun the_pinned_sender_stands_above_the_message_in_the_bubbles_name_style() {
        pinBoth()
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute), reducedMotion = true)

        assertPinFits("Sam", "On my way")
        val inBar = layoutOf(hasText("Sam") and inPinnedBar).layoutInput.style
        val inBubble = layoutOf(hasText("Sam") and inPinnedBar.not() and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)).layoutInput.style
        assertEquals(inBubble.fontSize, inBar.fontSize)
        assertEquals(inBubble.fontWeight, inBar.fontWeight)
        assertEquals(inBubble.color, inBar.color)
        // Still one stop for screen readers, with the sender before the message.
        assertEquals("Pinned message 1 of 2, Sam, On my way", shownPin)
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun the_pins_stay_readable_sideways_with_large_text() {
        pinLongAndShort(fontScale = 1.5f, reducedMotion = true)

        assertPinFits("Kim", longPin, inFull = false)
        swipeToNext()
        assertPinFits("Sam", "On my way")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun a_long_pin_takes_two_lines_and_the_bar_keeps_its_height_while_the_pins_turn() {
        pinLongAndShort()
        rule.mainClock.autoAdvance = false
        val bar = pinnedBar.getBoundsInRoot()
        val lines = pinLayout(longPin).lineCount
        assertPinFits("Kim", longPin)

        rule.mainClock.advanceTimeBy(4_000)
        val during = mutableListOf<DpRect>()
        stepUntil { during += pinnedBar.getBoundsInRoot(); inPlace("On my way") }

        assertEquals(2, lines)
        assertTrue("the bar moved or changed its height from $bar: ${during.distinct()}", during.all { it == bar })
        assertPinFits("Sam", "On my way")
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun the_pins_are_shown_in_full_on_a_phone_held_sideways() {
        pinLongAndShort(reducedMotion = true)

        assertPinFits("Kim", longPin)
        swipeToNext()
        assertPinFits("Sam", "On my way")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun the_pins_stay_readable_with_large_text() {
        pinLongAndShort(fontScale = 1.5f, reducedMotion = true)
        val lines = pinLayout(longPin).lineCount

        assertPinFits("Kim", longPin, inFull = false)
        swipeToNext()
        assertPinFits("Sam", "On my way")
        assertEquals(2, lines)
    }

    private val oldCodeWarning get() = rule.onNodeWithText("old team code", substring = true)

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun while_typing_in_a_short_window_the_pins_and_warnings_step_aside_for_the_messages() {
        pinBoth()
        ui = ui.copy(olderCodeSeen = true)
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute), reducedMotion = true)
        pinnedBar.assertIsDisplayed()
        oldCodeWarning.assertIsDisplayed()

        rule.onNode(hasSetTextAction()).performClick()
        keyboardOpen = true
        rule.waitForIdle()

        pinnedBar.assertDoesNotExist()
        oldCodeWarning.assertIsNotDisplayed()
        rule.onNode(fairylight.sunken.dev.ui.common.liveAreaSaying("old team code", substring = true)).assertExists()
        bubble("On my way").assertIsDisplayed()
        rule.onNode(hasSetTextAction()).assertIsDisplayed()

        keyboardOpen = false
        rule.waitForIdle()

        pinnedBar.assertIsDisplayed()
        oldCodeWarning.assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun the_pin_on_show_stays_while_the_bar_steps_aside_for_typing() {
        showThreePinned()
        val before = swipeToNext()

        rule.onNode(hasSetTextAction()).performClick()
        keyboardOpen = true
        rule.waitForIdle()
        pinnedBar.assertDoesNotExist()
        keyboardOpen = false
        rule.waitForIdle()

        assertTrue(before, "2 of 3" in before)
        assertTrue(shownPin, "Sam, On my way" in shownPin && "2 of 3" in shownPin)
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun while_typing_in_a_tall_window_the_app_bar_pins_and_warnings_stay() {
        pinBoth()
        ui = ui.copy(olderCodeSeen = true)
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute), reducedMotion = true)

        rule.onNode(hasSetTextAction()).performClick()
        keyboardOpen = true
        rule.waitForIdle()

        pinnedBar.assertIsDisplayed()
        oldCodeWarning.assertIsDisplayed()
        settingsButton.assertIsDisplayed()
    }

    private val settingsButton get() = rule.onNodeWithContentDescription("Settings")

    private val messageList get() = rule.onNode((hasScrollToIndexAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)))

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun while_typing_in_a_short_window_the_app_bar_steps_aside_and_the_tabs_stay() {
        showChat(message(1, "Meet at the bar"))
        rule.onNode(hasSetTextAction()).performClick()
        val before = messageList.getBoundsInRoot()
        settingsButton.assertIsDisplayed()

        keyboardOpen = true
        rule.waitForIdle()

        settingsButton.assertDoesNotExist()
        rule.onNodeWithContentDescription("More options").assertDoesNotExist()
        val typing = messageList.getBoundsInRoot()
        assertTrue("the messages gain the app bar's room: $before, $typing", typing.top <= before.top - 64.dp && typing.bottom == before.bottom)
        rule.onNode(hasText("Chat") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).assertIsDisplayed()
        bubble("Meet at the bar").assertIsDisplayed()
        rule.onNode(hasSetTextAction()).assertIsDisplayed()

        keyboardOpen = false
        rule.waitForIdle()

        settingsButton.assertIsDisplayed()
        assertEquals(before, messageList.getBoundsInRoot())
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun a_keyboard_that_is_not_the_chats_leaves_the_app_bar_and_the_pins_in_place() {
        pinBoth()
        showChat(message(2, "On my way", from = "Sam", member = 4), message(1, "Meet at the bar", ago = 2 * minute), reducedMotion = true)

        keyboardOpen = true
        rule.waitForIdle()

        settingsButton.assertIsDisplayed()
        pinnedBar.assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun while_searching_in_a_short_window_the_search_bar_stays() {
        showChat(message(3, "Bar closes soon"), message(1, "Meet at the bar", ago = 3 * minute))
        search("bar")

        keyboardOpen = true
        rule.waitForIdle()

        searchField.assertIsDisplayed()
        rule.onNodeWithContentDescription("Close search").assertIsDisplayed()
    }

    @Test
    fun the_popup_offers_this_phones_last_used_emojis() {
        showReacted(recent = listOf("👍", "🎉", "❤️"))

        bubble("Meet at the bar").performTouchInput { longClick() }

        listOf("React with 👍", "React with 🎉", "React with ❤️", "More reactions").forEach { action(it).assertIsDisplayed() }
    }

    @Test
    fun an_emoji_in_the_popup_reacts_and_closes_it() {
        val sent = mutableListOf<Pair<MessageId, String?>>()
        showReacted(react = { id, emoji -> sent += id to emoji })

        bubble("Meet at the bar").performTouchInput { longClick() }
        action("React with ❤️").performClick()

        assertEquals(listOf(MessageId(1) to "❤️"), sent)
        action("Reply").assertDoesNotExist()
    }

    @Test
    fun choosing_my_current_reaction_again_takes_it_back() {
        val sent = mutableListOf<Pair<MessageId, String?>>()
        showReacted(Reaction(me, "Me", "🦄", now), react = { id, emoji -> sent += id to emoji })

        bubble("Meet at the bar").performTouchInput { longClick() }
        action("Take back 🦄").performClick()

        assertEquals(listOf<Pair<MessageId, String?>>(MessageId(1) to null), sent)
    }

    @Test
    fun reactions_show_under_the_message_each_emoji_with_its_count() {
        showReacted(Reaction(kim, "Kim", "👍", now - 3), Reaction(4, "Sam", "❤️", now - 2), Reaction(me, "Me", "👍", now - 1))

        val pill = rule.onNode(hasContentDescription("Reactions: 👍 2, ❤️ 1")).assertIsDisplayed().getBoundsInRoot()

        assertTrue("under the message", pill.top >= bubble("Meet at the bar").getBoundsInRoot().top)
    }

    @Test
    fun tapping_the_reactions_lists_who_reacted_and_takes_back_my_own() {
        val sent = mutableListOf<Pair<MessageId, String?>>()
        showReacted(Reaction(4, "Sam", "❤️", now - 2), Reaction(me, "Me", "👍", now - 1), react = { id, emoji -> sent += id to emoji })

        rule.onNode(hasContentDescription("Reactions: ❤️ 1, 👍 1")).assertHasClickAction().performClick()

        rule.onNodeWithText("Sam").assertIsDisplayed()
        rule.onNodeWithText("You").assertIsDisplayed()
        rule.onNodeWithText("Take back").performClick()
        assertEquals(listOf<Pair<MessageId, String?>>(MessageId(1) to null), sent)
    }

    private val unicorn = fairylight.sunken.dev.ui.emoji.EmojiCatalog(listOf(fairylight.sunken.dev.ui.emoji.EmojiEntry(2, "🦄", emptyList(), "unicorn", "Einhorn", listOf("unicorn"))))

    @Test
    fun picking_from_every_emoji_reacts_at_once_and_slides_the_picker_away() {
        val sent = mutableListOf<Pair<MessageId, String?>>()
        showChat(message(1, "Meet at the bar"), actions = TeamActions(react = { id, emoji -> sent += id to emoji }), emojis = unicorn)
        bubble("Meet at the bar").performTouchInput { longClick() }
        action("More reactions").performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false

        rule.onNode(hasContentDescription("unicorn") and hasClickAction()).performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()
        val sliding = rule.onAllNodes(hasText("Choose a reaction")).fetchSemanticsNodes().isNotEmpty()
        rule.mainClock.advanceTimeBy(2_000)

        assertEquals(listOf<Pair<MessageId, String?>>(MessageId(1) to "🦄"), sent)
        assertTrue("still sliding away", sliding)
        rule.onNodeWithText("Choose a reaction").assertDoesNotExist()
    }

    @Test
    fun taking_back_the_only_reaction_still_slides_the_list_away() {
        showReacted(Reaction(me, "Me", "👍", now - 1), react = { _, _ -> ui = ui.copy(broadcasts = ui.broadcasts.map { it.copy(reactions = emptyList()) }) })
        rule.onNode(hasContentDescription("Reactions: 👍 1")).performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false

        rule.onNodeWithText("Take back").performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()
        val sliding = rule.onAllNodes(hasText("Reactions")).fetchSemanticsNodes().isNotEmpty()
        rule.mainClock.advanceTimeBy(2_000)

        assertTrue("still sliding away", sliding)
        rule.onNodeWithText("Reactions").assertDoesNotExist()
    }

    @Test
    fun the_reactions_list_slides_away_by_itself_once_its_last_reaction_is_gone() {
        showReacted(Reaction(4, "Sam", "❤️", now - 1))
        rule.onNode(hasContentDescription("Reactions: ❤️ 1")).performClick()
        rule.onNodeWithText("Sam").assertIsDisplayed()

        ui = ui.copy(broadcasts = ui.broadcasts.map { it.copy(reactions = emptyList()) })
        rule.waitForIdle()

        rule.onNodeWithText("Reactions").assertDoesNotExist()
    }

    @Test
    fun taking_back_from_the_reactions_list_reacts_at_once_and_slides_the_list_away() {
        val sent = mutableListOf<Pair<MessageId, String?>>()
        showReacted(Reaction(me, "Me", "👍", now - 1), react = { id, emoji -> sent += id to emoji })
        rule.onNode(hasContentDescription("Reactions: 👍 1")).performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false

        rule.onNodeWithText("Take back").performClick()
        val sliding = rule.onAllNodes(hasText("Reactions")).fetchSemanticsNodes().isNotEmpty()
        rule.mainClock.advanceTimeBy(2_000)

        assertEquals(listOf<Pair<MessageId, String?>>(MessageId(1) to null), sent)
        assertTrue("still sliding away", sliding)
        rule.onNodeWithText("Reactions").assertDoesNotExist()
    }

    @Test
    fun the_plus_opens_every_emoji_to_choose_from() {
        showReacted()

        bubble("Meet at the bar").performTouchInput { longClick() }
        action("More reactions").performClick()

        rule.onNodeWithText("Choose a reaction").assertIsDisplayed()
    }

    @Test
    fun a_deleted_message_shows_no_reactions() {
        showChat(message(1, "", ago = minute).copy(deleted = true, reactions = listOf(Reaction(4, "Sam", "❤️", now))))

        rule.onNode(hasContentDescription("Reactions", substring = true)).assertDoesNotExist()
    }
}
