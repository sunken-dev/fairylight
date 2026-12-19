package fairylight.sunken.dev.ui.team

import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
                    TeamHomeScreen(team = team, deviceSecure = !warned, ui = ui, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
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
        val call = rule.onNodeWithText("Call the team").getBoundsInRoot()
        assertTrue("side by side: $tabs", tabs.zipWithNext().all { (start, end) -> end.left >= start.right && end.top == start.top })
        assertTrue("below the tab's buttons: $tabs, $call", tabs.all { it.top >= call.bottom })
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun the_rail_shows_the_open_alerts_and_the_chosen_tab() {
        show(busy)

        tab("People").performClick()

        tab("People").assertIsSelected()
        tab("Alerts").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1 open alert"))
        assertInFullView("1")
    }
}
