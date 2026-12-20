package fairylight.sunken.dev.ui.team

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.ShownPublicAlert
import fairylight.core.ZoneId
import fairylight.core.event.EventInfo
import fairylight.core.team.ChatMessage
import fairylight.core.team.MemberStatus
import fairylight.core.team.MissingPerson
import fairylight.core.team.SightingEntry
import fairylight.core.team.TeamAlert
import fairylight.core.team.TeamAlertPhase
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The team home held upright and sideways, with normal and large text: where the tabs sit, nothing hidden, everything in reach. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TeamHomeWindowSizesTest {
    @get:Rule
    val rule = createComposeRule()

    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Kellerparty", 0, 3_600_000, 2, listOf("Bar", "Garden", "Stage", "Cellar")))
    private val minute = 60_000L
    private val now = 100 * minute
    private val quiet = TeamUi.EMPTY.copy(monoNow = now, wallNow = now)

    private var keyboardOpen by mutableStateOf(false)

    /** Something on every tab: an open and a closed call, a sighting, teammates, a missing person, a public alert, chat messages. */
    private val busy = quiet.copy(
        myMember = 7,
        alerts = listOf(
            TeamAlert(MessageId(1), ZoneId(0), now - 5 * minute, TeamAlertPhase.NEW, false, "17", hasEventCode = true, resolvedBy = null),
            TeamAlert(MessageId(2), ZoneId(2), now - 30 * minute, TeamAlertPhase.RESOLVED, false, "23", hasEventCode = true, resolvedBy = "Sam"),
        ),
        sightings = listOf(SightingRow(SightingEntry(MessageId(3), "42", ZoneId(3), "Sam", now - 40 * minute), emptyList())),
        statuses = listOf(MemberStatus(3, "Kim", busy = false, lastHeardWall = now), MemberStatus(4, "Sam", busy = true, lastHeardWall = now - minute)),
        missing = listOf(MissingPerson(MessageId(9), "Alex", "Red jacket", "Sam", now - 10 * minute)),
        publicAlerts = listOf(ShownPublicAlert(MessageId(5), now, "Bar closes at 2")),
        broadcasts = listOf(
            ChatMessage(MessageId(12), now - minute, "Newest message", "Kim", member = 3),
            ChatMessage(MessageId(11), now - 2 * minute, "Oldest message", "Sam", member = 4),
        ),
    )

    /** Opens the team home on [tab]; [warned]: with a warning above every tab. */
    private fun show(ui: TeamUi = quiet, fontScale: Float = 1f, tab: String = "Alerts", warned: Boolean = false) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FairylightTheme {
                    TeamHomeScreen(team = team, deviceSecure = !warned, ui = ui, actions = TeamActions(find = {}), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}, keyboardOpen = keyboardOpen)
                }
            }
        }
        if (tab != "Alerts") tab(tab).performClick()
        rule.waitForIdle()
    }

    private val tabLabels = listOf("Alerts", "Chat", "People", "More")

    private fun tab(label: String) = rule.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    /** Laid out on screen, unlike a copy that is only measured. */
    private val isPlaced = SemanticsMatcher("is placed") { it.layoutInfo.isPlaced }

    private fun shown(text: String, substring: Boolean) = rule.onAllNodes(hasText(text, substring) and isPlaced, useUnmergedTree = true).onFirst()

    /** On screen in full, not cut by the edge of what it scrolls in, nor by the screen's. */
    private fun SemanticsNodeInteraction.inFullView(): Boolean {
        val shown = getBoundsInRoot()
        val whole = getUnclippedBoundsInRoot()
        return whole.height > 0.dp && whole.width > 0.dp && shown.height >= whole.height - 0.5.dp && shown.width >= whole.width - 0.5.dp
    }

    private fun assertInFullView(text: String, substring: Boolean = false) {
        val node = shown(text, substring)
        assertTrue("'$text' cut: ${node.getBoundsInRoot()} of ${node.getUnclippedBoundsInRoot()}", node.inFullView())
    }

    /** [text] can be scrolled into view, wherever it is, and is then shown in full. */
    private fun assertReachable(text: String, substring: Boolean = false) {
        if (rule.onAllNodes(hasText(text, substring) and isPlaced, useUnmergedTree = true).fetchSemanticsNodes().isEmpty()) {
            rule.onNode((hasScrollToIndexAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)) and isPlaced).performScrollToNode(hasText(text, substring))
        }
        val node = shown(text, substring)
        if (!node.inFullView()) node.performScrollTo()
        assertInFullView(text, substring)
    }

    /** Every text on screen can be scrolled into full view; the lists' further items are checked by name. */
    private fun assertEveryTextOnScreenInReach() {
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) and isPlaced, useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }
            .distinct()
            .forEach { assertReachable(it) }
    }

    private fun assertTabsInARailAtTheStart() {
        val tabs = tabLabels.map { tab(it).assertIsDisplayed().getBoundsInRoot() }
        val content = rule.onNodeWithText("Report").getBoundsInRoot()
        assertTrue("one above the other: $tabs", tabs.zipWithNext().all { (above, below) -> below.top >= above.bottom })
        assertTrue("at the start, beside the tab's content: $tabs, $content", tabs.all { it.right <= content.left })
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun wider_than_tall_the_tabs_sit_in_a_rail_at_the_start() {
        show()

        assertTabsInARailAtTheStart()
    }

    @Test
    @Config(qualifiers = "w1100dp-h485dp-land")
    fun a_large_phone_held_sideways_has_the_tabs_in_a_rail_too() {
        show(fontScale = 0.85f)

        assertTabsInARailAtTheStart()
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun taller_than_wide_the_tabs_sit_in_a_bar_at_the_bottom() {
        show()

        val tabs = tabLabels.map { tab(it).assertIsDisplayed().getBoundsInRoot() }
        val call = rule.onNodeWithText("Alert the team").getBoundsInRoot()
        assertTrue("side by side: $tabs", tabs.zipWithNext().all { (start, end) -> end.left >= start.right && end.top == start.top })
        assertTrue("below the tab's buttons: $tabs, $call", tabs.all { it.top >= call.bottom })
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun the_rail_shows_the_open_alerts_and_the_chosen_tab() {
        show(busy)

        tab("People").performClick()

        tab("People").assertIsSelected()
        tab("Alerts").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "2 open alerts"))
        assertInFullView("2")
    }

    /** The keyboard of a dialog's field shows in the team home's window too, behind the dialog. */
    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun typing_in_a_dialog_leaves_the_team_home_behind_it_as_it_is() {
        show(tab = "People")
        rule.onNodeWithText("Report a missing person").performScrollTo().performClick()

        keyboardOpen = true
        rule.waitForIdle()

        rule.onNodeWithContentDescription("Settings").assertIsDisplayed()
    }

    private val nothingYet = "Nothing yet. Your phone rings when someone sends an alert."

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_no_alerts_yet_shows_in_full() {
        show()

        assertInFullView(nothingYet)
        assertInFullView("Report")
    }

    @Test
    @Config(qualifiers = "w1100dp-h485dp-land")
    fun a_large_phone_held_sideways_shows_no_alerts_yet_in_full() {
        show(fontScale = 0.85f)

        assertInFullView(nothingYet)
    }

    /** Robolectric draws no system bars: this is the room a Pixel 7 held sideways leaves between its status and navigation bars. */
    @Test
    @Config(qualifiers = "w914dp-h357dp-land")
    fun below_a_pixel_7s_system_bars_no_alerts_yet_shows_in_full() {
        show()

        assertInFullView(nothingYet)
        assertInFullView("Report")
    }

    /** Robolectric draws no system bars: this is the room the large phone leaves between its status and navigation bars. */
    @Test
    @Config(qualifiers = "w1100dp-h430dp-land")
    fun below_a_large_phones_system_bars_no_alerts_yet_shows_in_full() {
        show(fontScale = 0.85f)

        assertInFullView(nothingYet)
        assertInFullView("Report")
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_no_alerts_yet_shows_in_full() {
        show()

        assertInFullView(nothingYet)
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_with_large_text_no_alerts_yet_is_in_reach() {
        show(fontScale = 1.5f, warned = true)

        assertReachable(nothingYet)
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_with_large_text_no_alerts_yet_is_in_reach() {
        show(fontScale = 1.5f, warned = true)

        assertReachable(nothingYet)
    }

    /**
     * No alerts yet sits in the middle of the room between the zone row and the bottom actions, the
     * list's room, while it fits there; otherwise it starts below the zone row and scrolls.
     */
    private fun assertNoAlertsYetCentred() {
        val zoneRow = listOf(shown("Your zone", substring = true), shown("Change", substring = false)).maxOf { it.getBoundsInRoot().bottom }
        val list = rule.onNode((hasScrollToIndexAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange)) and isPlaced).getBoundsInRoot()
        // Tile and text with even padding round them, so its middle is theirs.
        val state = rule.onNode(hasTestTag(NO_ALERTS_YET) and isPlaced, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val room = list.bottom - zoneRow
        if (state.height <= room) {
            val offCentre = (state.top + state.bottom) / 2 - (zoneRow + list.bottom) / 2
            // Within a few dp: the space below the zone row and the list's padding above the bar differ a little.
            assertTrue("no alerts yet $state off the centre of $zoneRow..${list.bottom} by $offCentre", offCentre.value in -8f..8f)
        } else {
            assertTrue("no alerts yet $state below the zone row $zoneRow", state.top >= zoneRow)
            assertReachable(nothingYet)
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_no_alerts_yet_is_centred_in_the_free_room() {
        show()

        assertNoAlertsYetCentred()
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_with_large_text_no_alerts_yet_is_centred_in_the_free_room() {
        show(fontScale = 1.5f)

        assertNoAlertsYetCentred()
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_no_alerts_yet_is_centred_in_the_free_room() {
        show()

        assertNoAlertsYetCentred()
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_with_large_text_no_alerts_yet_is_centred_in_the_free_room() {
        show(fontScale = 1.5f)

        assertNoAlertsYetCentred()
    }

    private fun assertAlertsInReach() {
        assertEveryTextOnScreenInReach()
        listOf("No screen lock", "Your zone", "Bar", "Nobody coming", "I'm coming", "Find", "Resolved", "Missing: Alex", "Found", "Earlier", "Stage", "Cellar")
            .forEach { assertReachable(it, substring = true) }
        assertInFullView("Report")
        assertInFullView("Alert the team")
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_every_alert_is_in_reach() {
        show(busy, warned = true)

        assertAlertsInReach()
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_with_large_text_every_alert_is_in_reach() {
        show(busy, fontScale = 1.5f, warned = true)

        assertAlertsInReach()
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_every_alert_is_in_reach() {
        show(busy, warned = true)

        assertAlertsInReach()
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_with_large_text_every_alert_is_in_reach() {
        show(busy, fontScale = 1.5f, warned = true)

        assertAlertsInReach()
    }

    private fun assertPeopleInReach() {
        assertEveryTextOnScreenInReach()
        listOf("No screen lock", "My status", "Teammates", "Kim", "Sam", "Missing persons", "Report a missing person")
            .forEach { assertReachable(it, substring = true) }
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_everyone_is_in_reach() {
        show(busy, tab = "People", warned = true)

        assertPeopleInReach()
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_with_large_text_everyone_is_in_reach() {
        show(busy, fontScale = 1.5f, tab = "People", warned = true)

        assertPeopleInReach()
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_everyone_is_in_reach() {
        show(busy, tab = "People", warned = true)

        assertPeopleInReach()
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_with_large_text_everyone_is_in_reach() {
        show(busy, fontScale = 1.5f, tab = "People", warned = true)

        assertPeopleInReach()
    }

    private fun assertMoreInReach() {
        assertEveryTextOnScreenInReach()
        listOf("No screen lock", "Kellerparty", "Team code version", "Cellar", "Show codes", "Assign beacon zone", "Network", "Message to all guests", "Showing on guest phones", "Bar closes at 2", "Remove")
            .forEach { assertReachable(it, substring = true) }
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_all_of_more_is_in_reach() {
        show(busy, tab = "More", warned = true)

        assertMoreInReach()
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_with_large_text_all_of_more_is_in_reach() {
        show(busy, fontScale = 1.5f, tab = "More", warned = true)

        assertMoreInReach()
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_all_of_more_is_in_reach() {
        show(busy, tab = "More", warned = true)

        assertMoreInReach()
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_with_large_text_all_of_more_is_in_reach() {
        show(busy, fontScale = 1.5f, tab = "More", warned = true)

        assertMoreInReach()
    }

    private fun assertChatInReach() {
        assertEveryTextOnScreenInReach()
        assertInFullView("Newest message")
        assertInFullView("Message to the team")
        listOf("No screen lock", "Oldest message").forEach { assertReachable(it, substring = true) }
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_the_chat_is_in_reach() {
        show(busy, tab = "Chat", warned = true)

        assertChatInReach()
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_with_large_text_the_chat_is_in_reach() {
        show(busy, fontScale = 1.5f, tab = "Chat", warned = true)

        assertChatInReach()
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_the_chat_is_in_reach() {
        show(busy, tab = "Chat", warned = true)

        assertChatInReach()
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_with_large_text_the_chat_is_in_reach() {
        show(busy, fontScale = 1.5f, tab = "Chat", warned = true)

        assertChatInReach()
    }
}
