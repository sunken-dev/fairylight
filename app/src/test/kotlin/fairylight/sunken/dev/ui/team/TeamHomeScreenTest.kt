package fairylight.sunken.dev.ui.team

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.compose.ui.unit.height
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.ZoneId
import fairylight.core.event.EventInfo
import fairylight.core.team.SightingEntry
import fairylight.core.team.TeamAlert
import fairylight.core.team.TeamAlertPhase
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onFirst
import org.junit.Rule
import fairylight.sunken.dev.ui.common.controlsInLiveRegions
import fairylight.sunken.dev.ui.common.liveAreaSaying
import fairylight.sunken.dev.ui.common.announcement
import fairylight.sunken.dev.ui.common.hasClickLabel
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import org.robolectric.annotation.Config
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TeamHomeScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Kellerparty", 0, 3_600_000, 2, listOf("Bar", "Garden")))
    private val minute = 60_000L
    private val now = 100 * minute

    private fun alert(phase: TeamAlertPhase = TeamAlertPhase.NEW, comingIsMe: Boolean = false, guest: String? = null) =
        TeamAlert(MessageId(1), ZoneId(0), now - 5 * minute, phase, comingIsMe, guest, hasEventCode = true, resolvedBy = null)

    private val isFilterChoice = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

    /** Laid out on screen, unlike a copy that is only measured. */
    private val isPlaced = SemanticsMatcher("is placed") { it.layoutInfo.isPlaced }

    private fun show(ui: TeamUi = TeamUi.EMPTY.copy(monoNow = now), actions: TeamActions = TeamActions(), deviceSecure: Boolean = true, onShowCodes: () -> Unit = {}, onSetScreenLock: () -> Unit = {}) {
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(team = team, deviceSecure = deviceSecure, ui = ui, actions = actions, onShowCodes = onShowCodes, onOpenSettings = {}, onSetScreenLock = onSetScreenLock)
            }
        }
    }

    private val selected = SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)

    private fun swipeTabs(towardsLeft: Boolean) {
        rule.onRoot().performTouchInput {
            val far = androidx.compose.ui.geometry.Offset(width * 0.35f, 0f)
            if (towardsLeft) swipe(center + far, center - far, durationMillis = 300) else swipe(center - far, center + far, durationMillis = 300)
        }
        rule.waitForIdle()
    }

    @Test
    fun swiping_turns_the_tabs_round_and_round() {
        show()
        rule.onNodeWithText("Alerts").assert(selected)

        listOf("Chat", "People", "Alerts").forEach {
            swipeTabs(towardsLeft = true)
            rule.onNodeWithText(it).assert(selected)
        }
        swipeTabs(towardsLeft = false)
        rule.onNodeWithText("People").assert(selected)
        rule.onNodeWithText("Teammates").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun the_tabs_are_alerts_chat_and_people() {
        show()

        val tabs = rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).fetchSemanticsNodes().map { it.config[SemanticsProperties.Text].single().text }
        assertEquals(listOf("Alerts", "Chat", "People"), tabs)
    }

    private fun showNamed(eventName: String, fontScale: Float = 1f) {
        val named = EventKeys.newEvent(EventInfo(EventId(3), eventName, 0, 3_600_000, 1, listOf("Bar")))
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, fontScale)) {
                FairylightTheme { TeamHomeScreen(team = named, deviceSecure = true, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
            }
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun the_title_names_the_event_in_the_same_place_on_every_tab() {
        showNamed("Sommernacht")

        val places = listOf("Alerts", "Chat", "People").map { tab ->
            rule.onNode(hasText(tab) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
            rule.onNodeWithText("Sommernacht").assertIsDisplayed().getUnclippedBoundsInRoot()
        }

        assertEquals(1, places.distinct().size)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun a_long_event_name_becomes_its_initials_and_is_read_out_in_full() {
        showNamed("Summer closing party in the garden behind the house")

        rule.onNodeWithText("SCPITGBTH").assertIsDisplayed()
        rule.onNodeWithContentDescription("Summer closing party in the garden behind the house", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun one_very_long_word_is_cut_within_the_bar_with_large_text() {
        showNamed("M".repeat(60), fontScale = 1.5f)

        val title = rule.onNodeWithText("…", substring = true).assertIsDisplayed().fetchSemanticsNode()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        title.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(layouts)
        val layout = layouts.single()
        assertTrue("'${layout.layoutInput.text}' is cut", layout.getLineRight(0) <= layout.layoutInput.constraints.maxWidth)
    }

    @Test
    fun without_the_team_chat_swiping_skips_it() {
        val noChat = EventKeys.newEvent(EventInfo(EventId(2), "Quiet", 0, 3_600_000, 1, listOf("Bar"), teamChat = false))
        rule.setContent { FairylightTheme { TeamHomeScreen(team = noChat, deviceSecure = true, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) } }

        swipeTabs(towardsLeft = true)
        rule.onNodeWithText("People").assert(selected)
        swipeTabs(towardsLeft = true)
        rule.onNodeWithText("Alerts").assert(selected)
        swipeTabs(towardsLeft = false)
        rule.onNodeWithText("People").assert(selected)
    }

    @Test
    fun a_tapped_tab_still_shows_at_once_and_swiping_goes_on_from_it() {
        show()
        rule.onNodeWithText("People").performClick()
        rule.onNodeWithText("People").assert(selected)

        swipeTabs(towardsLeft = true)
        rule.onNodeWithText("Alerts").assert(selected)
    }

    @Test
    fun warns_when_screen_lock_was_removed() {
        var lock = 0
        show(deviceSecure = false, onSetScreenLock = { lock++ })
        rule.onNodeWithText("No screen lock", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Set a screen lock").performClick()
        assertEquals(1, lock)
    }

    @Test
    fun each_warning_carries_its_fix_inside_it() {
        show(deviceSecure = false)

        val card = rule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.Shape) and androidx.compose.ui.test.hasAnyDescendant(hasText("No screen lock", substring = true)),
            useUnmergedTree = true,
        ).onLast().getUnclippedBoundsInRoot()
        val fix = rule.onNodeWithText("Set a screen lock").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("$fix inside $card", fix.left >= card.left && fix.right <= card.right && fix.top >= card.top && fix.bottom <= card.bottom)
    }

    @Test
    fun each_fix_names_its_warning_to_whoever_reaches_it_on_its_own() {
        show(deviceSecure = false)

        rule.onNode(hasText("Set a screen lock") and hasClickLabel("Set a screen lock. No screen lock")).assertExists()
    }

    @Test
    fun the_live_region_says_each_warning_once() {
        show(deviceSecure = false)

        val said = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion), useUnmergedTree = true).fetchSemanticsNodes()
            .joinToString(" ") { it.announcement() }

        assertEquals(said, 1, Regex("No screen lock").findAll(said).count())
    }

    /** On a common phone the first warning fits above the alerts without making the whole tab scroll as one. */
    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun a_warning_that_appears_is_announced_by_the_live_region_that_was_already_there() {
        var secure by mutableStateOf(true)
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(team = team, deviceSecure = secure, ui = TeamUi.EMPTY.copy(monoNow = now), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
            }
        }
        val regions = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).fetchSemanticsNodes().map { it.id }

        secure = false
        rule.waitForIdle()

        val region = rule.onNode(liveAreaSaying("No screen lock", substring = true)).fetchSemanticsNode()
        assertTrue("${region.id} in $regions", region.id in regions)
    }

    @Test
    fun the_warnings_stay_readable_in_their_live_region() {
        show(deviceSecure = false)

        rule.onNode(liveAreaSaying("No screen lock", substring = true)).assertExists()
        rule.onNode(hasText("No screen lock", substring = true) and isPlaced, useUnmergedTree = true)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.HideFromAccessibility))
    }

    @Test
    fun on_every_tab_the_live_regions_hold_only_the_warnings_and_their_fixes() {
        show(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, olderCodeSeen = true, alerts = listOf(alert())), deviceSecure = false)

        for (tab in listOf("Alerts", "Chat", "People")) {
            rule.onNode(hasText(tab) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()

            assertEquals(tab, listOf("Set a screen lock", "Show codes"), rule.controlsInLiveRegions().map { it.substringBefore(". ") })
        }
    }

    @Test
    fun the_old_code_warning_leads_to_the_codes() {
        var codes = 0
        show(TeamUi.EMPTY.copy(monoNow = now, olderCodeSeen = true), onShowCodes = { codes++ })

        rule.onNode(hasText("Show codes") and hasClickLabel("old team code")).performClick()

        assertEquals(1, codes)
    }

    private fun showLargeText(ui: TeamUi, deviceSecure: Boolean = true, notificationsAllowed: Boolean = true) {
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f)) {
                FairylightTheme {
                    TeamHomeScreen(
                        team = team, deviceSecure = deviceSecure, ui = ui, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {},
                        onSetScreenLock = {}, notificationsAllowed = notificationsAllowed,
                    )
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "de-w360dp-h640dp")
    fun with_every_warning_and_large_text_an_open_call_and_the_team_buttons_stay_reachable_on_a_small_phone() {
        showLargeText(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, olderCodeSeen = true), deviceSecure = false, notificationsAllowed = false)

        rule.onNodeWithText("Ich komme").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Alarm geben").assertIsDisplayed()
        rule.onNodeWithText("Keine Displaysperre", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun warnings_scroll_with_every_tab() {
        showLargeText(TeamUi.EMPTY.copy(monoNow = now), deviceSecure = false)

        rule.onNodeWithText("No screen lock", substring = true).assertIsDisplayed()
        listOf("Chat", "People").forEach { tab ->
            rule.onNode(hasText(tab) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
            rule.onNodeWithText("No screen lock", substring = true).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun warns_first_when_the_phone_can_no_longer_hear_calls() {
        var fixed = 0
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(
                    team = team, deviceSecure = false, ui = TeamUi.EMPTY.copy(monoNow = now), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {},
                    setupStep = fairylight.sunken.dev.setup.SetupStep.BLUETOOTH, onFixSetup = { fixed++ },
                )
            }
        }

        val bluetooth = rule.onNode(hasText("Bluetooth is off", substring = true) and isPlaced, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val lock = rule.onNode(hasText("No screen lock", substring = true) and isPlaced, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        rule.onNodeWithText("Fix").performClick()

        assertTrue("most urgent first", bluetooth.top < lock.top)
        assertEquals(1, fixed)
    }

    @Test
    fun a_held_back_resolution_offers_undo() {
        var undone = 0
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(
                    team = team, deviceSecure = true, ui = TeamUi.EMPTY.copy(monoNow = now), actions = TeamActions(undo = { undone++ }),
                    onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}, held = Held(HeldKind.RESOLVED, MessageId(1)),
                )
            }
        }

        rule.onNodeWithText("Marked as resolved", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Undo").performClick()

        assertEquals(1, undone)
    }

    private fun showHeld(held: Held, ui: TeamUi = TeamUi.EMPTY.copy(monoNow = now, wallNow = now)) {
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(team = team, deviceSecure = true, ui = ui, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}, held = held)
            }
        }
    }

    @Test
    fun the_undo_offer_sits_above_the_report_and_call_buttons() {
        showHeld(Held(HeldKind.RESOLVED, MessageId(1)))

        val undo = rule.onNodeWithText("Marked as resolved", substring = true).getBoundsInRoot()
        val call = rule.onNodeWithText("Alert the team").assertIsDisplayed().getBoundsInRoot()
        assertTrue("$undo above $call", undo.bottom <= call.top)
    }

    @Test
    fun the_undo_offer_sits_above_the_chat_input() {
        showHeld(Held(HeldKind.FOUND, MessageId(1)))
        openChat()

        val undo = rule.onNodeWithText("Marked as found", substring = true).getBoundsInRoot()
        val input = rule.onNodeWithText("Message to the team").assertIsDisplayed().getBoundsInRoot()
        assertTrue("$undo above $input", undo.bottom <= input.top)
    }

    @Test
    fun a_held_back_resolution_shows_its_call_as_pending() {
        showHeld(Held(HeldKind.RESOLVED, MessageId(1)), TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, wallNow = now))

        rule.onNodeWithText("Resolving…", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Resolved").assertDoesNotExist()
    }

    @Test
    fun a_held_back_found_shows_its_person_as_pending() {
        val person = fairylight.core.team.MissingPerson(MessageId(9), "Alex", "", "Sam", now - minute)
        showHeld(Held(HeldKind.FOUND, MessageId(9)), TeamUi.EMPTY.copy(monoNow = now, wallNow = now, missing = listOf(person)))

        rule.onNodeWithText("Marking found…", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Found").assertDoesNotExist()
    }

    @Test
    fun a_held_back_found_says_so() {
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(
                    team = team, deviceSecure = true, ui = TeamUi.EMPTY.copy(monoNow = now),
                    onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}, held = Held(HeldKind.FOUND, MessageId(1)),
                )
            }
        }

        rule.onNodeWithText("Marked as found", substring = true).assertIsDisplayed()
    }

    private fun assertNotCut(text: String) {
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        // Placed only: a header that is measured to decide on scrolling is never drawn.
        val node = rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().single { it.layoutInfo.isPlaced }
        node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        val layout = results.single()
        val last = layout.lineCount - 1
        val cut = layout.getLineEnd(last, visibleEnd = true) < text.trimEnd().length || layout.didOverflowHeight || layout.isLineEllipsized(last) ||
            layout.multiParagraph.intrinsics.minIntrinsicWidth > layout.size.width + 1f
        assertTrue("'$text' is cut off", !cut)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun a_missing_persons_description_and_note_are_shown_in_full() {
        val who = "Tall, red jacket, blue cap, green bag 1"
        val note = "Last seen near the stage, asked for water and seemed confused, may be heading to the exit gate"
        show(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, missing = listOf(fairylight.core.team.MissingPerson(MessageId(9), who, note, "Sam", now - minute))))

        assertNotCut("Missing: $who")
        assertNotCut(note)
    }

    private val probablyNotTonight = SemanticsMatcher("is marked as probably not from tonight") {
        it.config.getOrNull(SemanticsProperties.StateDescription) == "Probably not from tonight"
    }

    @Test
    fun an_alert_without_an_event_code_is_marked_as_probably_not_from_tonight_and_keeps_its_buttons() {
        val resolved = mutableListOf<MessageId>()
        show(
            TeamUi.EMPTY.copy(alerts = listOf(alert().copy(hasEventCode = false), alert().copy(id = MessageId(2))), monoNow = now, wallNow = now),
            TeamActions(resolve = { resolved += it }),
        )

        rule.onAllNodes(probablyNotTonight).assertCountEquals(1)
        rule.onNodeWithText("Resolved").performScrollTo().performClick()
        assertEquals(listOf(MessageId(1)), resolved)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun the_guest_and_the_no_code_warning_of_a_call_are_shown_in_full() {
        show(TeamUi.EMPTY.copy(alerts = listOf(alert(guest = "1234").copy(hasEventCode = false)), monoNow = now, wallNow = now))

        assertNotCut("Wristband number 1234 · Sent without an event code. It may not be from tonight.")
    }

    @Test
    @Config(qualifiers = "de-w360dp-h640dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun the_team_buttons_keep_their_whole_label_with_large_text() {
        showLargeText(TeamUi.EMPTY.copy(monoNow = now, alerts = listOf(alert(TeamAlertPhase.RESOLVED)), sightings = listOf(SightingRow(SightingEntry(MessageId(3), "42", ZoneId(1), "Sam", now - 2 * minute), emptyList()))))

        assertNotCut("Alarm geben")
        assertNotCut("Melden")
    }

    private fun largeText(content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f)) {
                FairylightTheme { content() }
            }
        }
    }

    private val longZone = "Garden behind the main stage next to the food trucks"

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun my_zone_is_read_out_in_full_with_large_text_and_stays_below_the_title() {
        val longZones = EventKeys.newEvent(EventInfo(EventId(3), "Kellerparty", 0, 3_600_000, 2, listOf("Bar", longZone)))
        largeText {
            TeamHomeScreen(team = longZones, deviceSecure = true, ui = TeamUi.EMPTY.copy(monoNow = now, myZone = ZoneId(1)), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
        }

        val title = rule.onNode(hasText("Kel", substring = true), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val both = rule.onNodeWithContentDescription("Your zone: $longZone", substring = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("room for the zone below the title: $both, $title", both.bottom >= title.bottom + 30.dp)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun a_teammates_name_is_shown_in_full_with_large_text() {
        val name = "Alexandra-Marie Kowalczyk-Brennan"
        showLargeText(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, statuses = listOf(fairylight.core.team.MemberStatus(1, name, busy = false, lastHeardWall = now, pronouns = "she/her"))))
        rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()

        assertNotCut(name)
        assertNotCut("she/her")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun a_long_zone_name_is_shown_in_full_in_the_zone_picker_with_large_text() {
        largeText { ZonePicker(listOf("Bar", longZone), selected = 1, onSelect = {}) }

        assertNotCut(longZone)
    }

    /** The colour of the last text [text] on screen (lists come after the controls above them). */
    private fun textColorOf(text: String): androidx.compose.ui.graphics.Color {
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().last { it.layoutInfo.isPlaced }
            .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single().layoutInput.style.color
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun busy_and_left_teammates_are_not_shown_in_the_alarm_colour() {
        var scheme: androidx.compose.material3.ColorScheme? = null
        val statuses = listOf(
            fairylight.core.team.MemberStatus(1, "Kim", busy = true, lastHeardWall = now),
            fairylight.core.team.MemberStatus(2, "Sam", busy = false, lastHeardWall = now, left = true),
        )
        rule.setContent {
            FairylightTheme {
                scheme = androidx.compose.material3.MaterialTheme.colorScheme
                TeamHomeScreen(team = team, deviceSecure = true, ui = TeamUi.EMPTY.copy(monoNow = now, wallNow = now, statuses = statuses), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
            }
        }
        rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()

        assertEquals(scheme!!.onSecondaryContainer, textColorOf("Busy"))
        assertEquals(scheme!!.outline, textColorOf("Has left"))
    }

    @Test
    fun a_missing_person_is_reported_on_a_full_screen_page_like_a_sighting() {
        val reported = mutableListOf<Pair<String, String>>()
        show(actions = TeamActions(reportMissing = { who, note -> reported += who to note }))
        rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()

        rule.onNodeWithText("Missing person").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Cancel").assertIsDisplayed()
        rule.onNode(hasSetTextAction() and hasText("Who? Name, number or looks")).performTextInput("Alex")
        rule.onNodeWithText("Send").performClick()

        assertEquals(listOf("Alex" to ""), reported)
    }

    @Test
    fun after_reporting_a_missing_person_the_alerts_tab_shows_the_report_and_says_so() {
        val person = fairylight.core.team.MissingPerson(MessageId(9), "Alex", "", "Sam", now - minute)
        var ui by mutableStateOf(TeamUi.EMPTY.copy(monoNow = now, wallNow = now))
        val actions = TeamActions(reportMissing = { _, _ -> ui = ui.copy(missing = listOf(person)) })
        rule.setContent {
            FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = actions, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
        }
        rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
        rule.onNodeWithText("Missing person").performScrollTo().performClick()
        rule.onNode(hasSetTextAction() and hasText("Who? Name, number or looks")).performTextInput("Alex")
        rule.onNodeWithText("Send").performClick()

        rule.onNodeWithText("Missing: Alex").assertIsDisplayed()
        rule.onNodeWithText("Missing person reported. See it under Alerts.").assertIsDisplayed()
        rule.onNodeWithText("Report a missing person").assertDoesNotExist()
    }

    @Test
    fun with_many_messages_to_guests_the_alerts_tab_scrolls_as_one_page() {
        val alerts = (1..12).map { fairylight.core.ShownPublicAlert(MessageId(100L + it), now - it * minute, "Message $it") }
        show(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, publicAlerts = alerts))

        // One that scrolls up and down; the tabs themselves turn sideways.
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).assertCountEquals(1)
        rule.onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText("Message 12"))
        rule.onNode(hasText("Message 12") and isPlaced).assertIsDisplayed()
    }

    @Test
    fun the_alerts_tab_counts_open_missing_persons_with_the_open_alerts() {
        val open = fairylight.core.team.MissingPerson(MessageId(9), "Alex", "", "Sam", now - minute)
        val found = fairylight.core.team.MissingPerson(MessageId(10), "Kim", "", "Sam", now - minute, foundBy = "Lee", foundAtWall = now)
        show(TeamUi.EMPTY.copy(alerts = listOf(alert()), missing = listOf(open, found), monoNow = now, wallNow = now))

        rule.onNode(hasText("Alerts") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "2 open alerts"))
            .assertExists()
    }

    @Test
    fun the_alerts_tab_says_how_many_alerts_are_open() {
        show(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now))

        rule.onNode(hasText("Alerts") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1 open alert"))
            .assertExists()
    }

    @Test
    fun each_remove_button_names_the_message_it_removes() {
        val alerts = listOf(fairylight.core.ShownPublicAlert(MessageId(101), now, "Exit B is closed"))
        show(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, publicAlerts = alerts))

        rule.onNode(androidx.compose.ui.test.hasContentDescription("Remove “Exit B is closed”") and isPlaced).assertIsDisplayed()
    }

    @Test
    fun the_chat_input_keeps_its_label_while_typing() {
        show(TeamUi.EMPTY.copy(monoNow = now))
        rule.onNodeWithText("Chat").performClick()

        rule.onNode(hasSetTextAction()).performTextInput("Meet at the bar")

        rule.onNode(hasSetTextAction() and hasText("Meet at the bar") and hasText(chatLabel())).assertExists()
    }

    private fun chatLabel() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        .getString(fairylight.sunken.dev.R.string.team_broadcast_label)

    @Test
    fun no_alerts_explains_that_the_phone_rings() {
        show()
        rule.onNodeWithText("Nothing yet", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun alert_card_shows_zone_age_guest_and_actions() {
        val coming = mutableListOf<MessageId>()
        show(TeamUi.EMPTY.copy(alerts = listOf(alert(guest = "17")), monoNow = now, wallNow = now), TeamActions(imComing = { coming += it }))
        rule.onNodeWithText("Bar").assertIsDisplayed()
        rule.onNodeWithText(clockTime(now - 5 * minute)).assertIsDisplayed()
        rule.onNodeWithText("Wristband 17", substring = true).assertIsDisplayed()
        rule.onNodeWithText("I'm coming").performClick()
        assertEquals(listOf(MessageId(1)), coming)
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun a_ringing_alert_can_be_muted_on_this_phone_for_a_minute() {
        val muted = mutableListOf<MessageId>()
        show(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, wallNow = now, ringingHere = MessageId(1)), TeamActions(mute = { muted += it }))
        rule.onNode(hasContentDescription("Mute 1 min") and hasClickLabel("on this phone for 1 minute")).assertIsDisplayed().performClick()
        assertEquals(listOf(MessageId(1)), muted)
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun a_muted_alert_says_so_where_its_mute_button_was() {
        show(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, wallNow = now, muted = mapOf(MessageId(1) to now + 41_200)))
        rule.onNode(hasContentDescription("Muted here") and hasStateDescription("Rings again at " + clockTime(now + 41_200))).assertIsDisplayed().assert(!hasClickAction())
        rule.onNodeWithContentDescription("Mute 1 min").assertDoesNotExist()
        rule.onNodeWithText("I'm coming").assertIsDisplayed()
    }

    @Test
    fun the_open_alerts_badge_stops_growing_with_large_text_so_it_never_covers_the_bell() {
        var fontScale by mutableStateOf(1.3f)
        val ui = TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, wallNow = now)
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, fontScale)) {
                FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
            }
        }
        val badge = rule.onNodeWithText("1", useUnmergedTree = true)
        val at130 = badge.getBoundsInRoot()

        fontScale = 2f
        rule.waitForIdle()

        assertEquals(at130.height, badge.getBoundsInRoot().height)
    }

    @Test
    fun the_mute_countdown_counts_down_every_second() {
        rule.mainClock.autoAdvance = false
        show(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, wallNow = now, muted = mapOf(MessageId(1) to now + 41_200)))
        rule.onAllNodesWithText("0:42", useUnmergedTree = true).onFirst().assertExists()

        rule.mainClock.advanceTimeBy(1_200)
        rule.onAllNodesWithText("0:41", useUnmergedTree = true).onFirst().assertExists()

        rule.mainClock.advanceTimeBy(10_000)
        rule.onAllNodesWithText("0:31", useUnmergedTree = true).onFirst().assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun talkback_hears_the_mute_countdown_only_when_it_starts_and_ends() {
        var ui by mutableStateOf(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, wallNow = now, muted = mapOf(MessageId(1) to now + 41_200)))
        rule.setContent { FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) } }
        val live = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
        fun read() = live.fetchSemanticsNode().config.let { it.getOrNull(SemanticsProperties.ContentDescription) to it.getOrNull(SemanticsProperties.StateDescription) }
        val before = read()

        ui = ui.copy(monoNow = now + 10_000, wallNow = now + 10_000)
        rule.waitForIdle()

        assertEquals("nothing TalkBack reads changes while the countdown runs", before, read())
        ui = ui.copy(muted = emptyMap(), ringingHere = MessageId(1))
        rule.waitForIdle()
        assertEquals(listOf("Mute 1 min"), read().first)
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun muting_keeps_the_card_height_with_large_text() {
        var ui by mutableStateOf(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, wallNow = now, ringingHere = MessageId(1)))
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f)) {
                FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
            }
        }
        val button = rule.onNodeWithContentDescription("Mute 1 min").getBoundsInRoot()

        ui = ui.copy(muted = mapOf(MessageId(1) to now + 30_000), ringingHere = null)

        val status = rule.onNodeWithContentDescription("Muted here").getBoundsInRoot()
        assertEquals(button.top, status.top)
        assertEquals(button.height, status.height)
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun an_alert_this_phone_does_not_ring_for_offers_no_mute() {
        show(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, wallNow = now, busy = true, ringingHere = null))
        rule.onNodeWithText("I'm coming").assertIsDisplayed()
        rule.onNodeWithContentDescription("Mute 1 min").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun an_alert_someone_is_coming_to_offers_no_mute() {
        show(TeamUi.EMPTY.copy(alerts = listOf(alert(phase = TeamAlertPhase.COMING)), monoNow = now, wallNow = now))
        rule.onNodeWithContentDescription("Mute 1 min").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "de-w360dp-h780dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun the_alert_buttons_stand_in_one_row_on_a_narrow_phone_with_coming_the_widest() {
        show(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, ringingHere = MessageId(1)), TeamActions(find = {}))
        val coming = rule.onNodeWithText("Ich komme").assertIsDisplayed().getBoundsInRoot()
        val find = rule.onNodeWithText("Finden").assertIsDisplayed().getBoundsInRoot()
        val mute = rule.onNodeWithContentDescription("1 Min. stumm").assertIsDisplayed().getBoundsInRoot()

        assertTrue("one row: $coming, $find, $mute", coming.right <= find.left && find.right <= mute.left && mute.top < coming.bottom && find.top < coming.bottom)
        assertTrue("coming is the widest: $coming, $find, $mute", coming.width > find.width && coming.width > mute.width)
        assertNotCut("Ich komme")
        assertNotCut("Finden")
    }

    @Test
    @Config(qualifiers = "de-w360dp-h2400dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun the_alert_buttons_wrap_whole_with_large_text() {
        largeText {
            TeamHomeScreen(
                team = team, deviceSecure = true, ui = TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, ringingHere = MessageId(1)), actions = TeamActions(find = {}),
                onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {},
            )
        }

        listOf("Ich komme", "Finden").forEach { label ->
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            rule.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes().single { it.layoutInfo.isPlaced }
                .config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            assertEquals("'$label' on one line", 1, layouts.single().lineCount)
            assertNotCut(label)
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun an_alert_box_keeps_its_height_when_someone_answers() {
        val message = listOf(fairylight.core.ShownPublicAlert(MessageId(5), now, "Bar closes at 2"))
        var ui by mutableStateOf(TeamUi.EMPTY.copy(alerts = listOf(alert(TeamAlertPhase.RECEIVED, guest = "0427").copy(heardAtMillis = now)), monoNow = now, wallNow = now, ringingHere = MessageId(1), publicAlerts = message))
        rule.setContent { FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = TeamActions(find = {}), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) } }
        rule.onNodeWithText("Nobody coming yet · Wristband 0427", substring = true).assertIsDisplayed()
        val before = rule.onNode(hasText("Bar closes at 2") and isPlaced).getBoundsInRoot().top

        ui = ui.copy(alerts = listOf(alert(TeamAlertPhase.COMING, guest = "0427", comingIsMe = true).copy(heardAtMillis = now)), ringingHere = null)
        rule.waitForIdle()

        assertEquals(before.value, rule.onNode(hasText("Bar closes at 2") and isPlaced).getBoundsInRoot().top.value, 0.5f)
        assertTrue("a low box: $before", before < 235.dp)
        val find = rule.onNodeWithText("Find").getBoundsInRoot()
        val resolved = rule.onNodeWithText("Resolved").getBoundsInRoot()
        assertTrue("find $find beside resolved $resolved", find.right <= resolved.left && find.top == resolved.top)
    }

    private fun assertChatBarAsHighAsTheAlertsBar() {
        val report = rule.onNode(hasText("Report") and hasClickAction()).getUnclippedBoundsInRoot()
        openChat()
        val input = rule.onNode(hasText("Message to the team") and hasSetTextAction())
        val empty = input.getUnclippedBoundsInRoot()
        assertEquals("input as high as a button's touch area", maxOf(48.dp, report.height).value, empty.height.value, 0.5f)
        assertEquals("both bars stand on the tabs, so the same middle is the same height", (report.top + report.bottom).value / 2, (empty.top + empty.bottom).value / 2, 0.5f)

        input.performTextInput("On my way")

        assertEquals("typing keeps the height", empty, input.getUnclippedBoundsInRoot())
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun the_chat_bar_is_as_high_as_the_alerts_bar() {
        show()

        assertChatBarAsHighAsTheAlertsBar()
    }

    private fun showScaled(fontScale: Float) = rule.setContent {
        val density = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, fontScale)) {
            FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = TeamUi.EMPTY.copy(monoNow = now), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
        }
    }

    @Test
    @Config(qualifiers = "w600dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun the_chat_bar_is_as_high_as_the_alerts_bar_with_large_text() {
        showScaled(1.5f)

        assertChatBarAsHighAsTheAlertsBar()
    }

    @Test
    @Config(qualifiers = "w600dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun the_chat_bar_is_as_high_as_the_alerts_bar_with_small_text() {
        showScaled(0.85f)

        assertChatBarAsHighAsTheAlertsBar()
    }

    @Test
    @Config(qualifiers = "w600dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun the_chat_bar_is_as_high_as_the_alerts_bar_with_the_largest_text() {
        showScaled(2f)

        assertChatBarAsHighAsTheAlertsBar()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun found_stands_beside_a_missing_person() {
        val person = fairylight.core.team.MissingPerson(MessageId(9), "Alex", "Red jacket", "Sam", now - minute)
        show(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, missing = listOf(person)))

        val name = rule.onNode(hasText("Missing: Alex") and isPlaced, useUnmergedTree = true).getBoundsInRoot()
        val found = rule.onNodeWithText("Found").assertIsDisplayed().getBoundsInRoot()
        assertTrue("$found beside $name", found.left >= name.right)
        rule.onNode(hasText("Reported by Sam · ${clockTime(now - minute)}")).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun held_sideways_open_alerts_are_as_wide_as_the_list() {
        val person = fairylight.core.team.MissingPerson(MessageId(9), "Alex", "", "Sam", now - minute)
        val message = listOf(fairylight.core.ShownPublicAlert(MessageId(5), now, "Bar closes at 2"))
        show(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, wallNow = now, missing = listOf(person), publicAlerts = message))

        val found = rule.onNode(hasText("Found") and isPlaced).performScrollTo().getUnclippedBoundsInRoot().right
        rule.onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText("Bar closes at 2"))
        val remove = rule.onNode(hasContentDescription("Remove “Bar closes at 2”") and isPlaced).getUnclippedBoundsInRoot().right
        assertTrue("the same edge, but for the buttons' own padding: $found, $remove", kotlin.math.abs((found - remove).value) <= 8f)
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun an_alert_can_be_resolved_only_once_someone_is_coming() {
        var ui by mutableStateOf(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, wallNow = now))
        rule.setContent { FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = TeamActions(find = {}), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) } }
        rule.onNodeWithText("Resolved").assertDoesNotExist()

        ui = ui.copy(alerts = listOf(alert(TeamAlertPhase.COMING)))

        rule.onNodeWithText("Resolved").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun an_open_alert_shows_its_place_larger_than_a_closed_one() {
        show(TeamUi.EMPTY.copy(alerts = listOf(alert(), alert(TeamAlertPhase.RESOLVED).copy(id = MessageId(2), zone = ZoneId(1))), monoNow = now, wallNow = now))
        val height = { text: String -> rule.onNode(hasText(text) and isPlaced, useUnmergedTree = true).getBoundsInRoot().height }

        assertTrue("${height("Bar")} > ${height("Garden")}", height("Bar") > height("Garden"))
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun a_teammate_call_names_the_caller_and_can_be_answered() {
        val coming = mutableListOf<MessageId>()
        val call = alert().copy(teammate = "Kim", heardAtMillis = now - minute)
        show(TeamUi.EMPTY.copy(alerts = listOf(call), monoNow = now), TeamActions(imComing = { coming += it }))
        rule.onNode(hasText("Bar") and hasText("Kim needs backup · Nobody coming yet.")).assertIsDisplayed()
        rule.onNodeWithText("I'm coming").performClick()
        assertEquals(listOf(MessageId(1)), coming)
    }

    @Test
    fun my_own_call_shows_who_is_coming_without_answer_buttons() {
        val call = alert(TeamAlertPhase.COMING).copy(teammate = "Me", mine = true, comingBy = "Sam")
        show(TeamUi.EMPTY.copy(alerts = listOf(call), monoNow = now))
        rule.onNodeWithText("You alerted the team · Bar").assertIsDisplayed()
        rule.onNodeWithText("Sam is coming.").assertIsDisplayed()
        rule.onNodeWithText("I'm coming").assertDoesNotExist()
    }

    @Test
    fun reporting_someone_opens_the_keyboard_only_when_a_field_is_tapped() {
        show(TeamUi.EMPTY.copy(monoNow = now, myZone = ZoneId(1)))
        rule.onNode(hasText("Report") and hasClickAction()).performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and isFocused()).assertDoesNotExist()
    }

    @Test
    fun report_button_calls_the_team_to_my_zone() {
        val called = mutableListOf<ZoneId>()
        show(TeamUi.EMPTY.copy(monoNow = now, myZone = ZoneId(1)), TeamActions(callTeam = { called += it }))
        rule.onNodeWithText("Alert the team").performClick()
        rule.onNodeWithText("Alert now").performClick()
        assertEquals(listOf(ZoneId(1)), called)
    }

    @Test
    fun alert_card_is_read_as_one_item_with_its_state() {
        show(TeamUi.EMPTY.copy(alerts = listOf(alert().copy(heardAtMillis = now - minute)), monoNow = now))
        rule.onNode(hasText("Bar", substring = true) and hasText("Nobody answered yet.", substring = true)).assertExists()
    }

    @Test
    fun warns_when_notifications_are_off() {
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(team = team, deviceSecure = true, notificationsAllowed = false, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
            }
        }
        rule.onNodeWithText("can't ring", substring = true).assertIsDisplayed()
    }

    /** The team tour, which has no Find screen: its actions carry no find. */
    private fun showTour(ui: TeamUi) {
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}, practice = true, onClose = {})
            }
        }
    }

    @Test
    fun the_tour_offers_no_find_on_a_ringing_call() {
        showTour(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, ringingHere = MessageId(1)))

        val coming = rule.onNodeWithText("I'm coming").performScrollTo().assertIsDisplayed().getBoundsInRoot()
        val mute = rule.onNodeWithContentDescription("Mute 1 min").performScrollTo().assertIsDisplayed().getBoundsInRoot()
        rule.onNodeWithText("Find").assertDoesNotExist()
        assertTrue("one row: $coming, $mute", coming.right <= mute.left && mute.top < coming.bottom)
    }

    @Test
    fun the_tour_shows_no_zone_under_its_title() {
        showTour(TeamUi.EMPTY.copy(monoNow = now))

        rule.onNodeWithText("Nothing is sent").assertIsDisplayed()
        rule.onNode(hasContentDescription("Your zone", substring = true)).assertDoesNotExist()
    }

    @Test
    fun the_tour_offers_no_find_on_an_answered_call() {
        showTour(TeamUi.EMPTY.copy(alerts = listOf(alert(TeamAlertPhase.COMING)), monoNow = now))

        rule.onNodeWithText("Resolved").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Find").assertDoesNotExist()
    }

    @Test
    fun open_alerts_can_be_found_with_the_meter() {
        val found = mutableListOf<MessageId>()
        show(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now), TeamActions(find = { found += it.id }))
        rule.onNodeWithText("Find").performScrollTo().performClick()
        assertEquals(listOf(MessageId(1)), found)
    }

    @Test
    fun when_i_am_coming_the_button_is_gone() {
        show(TeamUi.EMPTY.copy(alerts = listOf(alert(TeamAlertPhase.COMING, comingIsMe = true)), monoNow = now))
        rule.onNodeWithText("You are coming", substring = true).assertIsDisplayed()
        rule.onNodeWithText("I'm coming").assertDoesNotExist()
        rule.onNodeWithText("Resolved").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun report_preselects_my_last_zone_and_sends_who_and_where() {
        val reports = mutableListOf<Pair<String?, ZoneId>>()
        show(TeamUi.EMPTY.copy(myZone = ZoneId(1), monoNow = now), TeamActions(report = { who, zone, _ -> reports += who to zone }))
        rule.onNode(hasText("Report") and hasClickAction()).performClick()
        rule.onNodeWithText("Wristband number").performTextInput("17")
        rule.onNodeWithText("Send").performClick()
        assertEquals(listOf<Pair<String?, ZoneId>>("17" to ZoneId(1)), reports)
    }

    @Test
    fun a_report_always_names_someone() {
        val reports = mutableListOf<Pair<String?, ZoneId>>()
        show(TeamUi.EMPTY.copy(myZone = ZoneId(0), monoNow = now), TeamActions(report = { who, zone, _ -> reports += who to zone }))
        rule.onNode(hasText("Report") and hasClickAction()).performClick()
        rule.onNodeWithText("Unknown").assertDoesNotExist()
        rule.onNodeWithText("Send").assertIsNotEnabled()
        rule.onNodeWithText("Wristband number").performTextInput("17")
        rule.onNodeWithText("Send").performClick()
        assertEquals(listOf<Pair<String?, ZoneId>>("17" to ZoneId(0)), reports)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun calling_teammates_reaches_all_twenty_zones_and_keeps_the_button_in_view() {
        val big = EventKeys.newEvent(EventInfo(EventId(2), "Big", 0, 3_600_000, 1, (1..20).map { "Zone $it" }))
        val called = mutableListOf<ZoneId>()
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(team = big, deviceSecure = true, ui = TeamUi.EMPTY.copy(monoNow = now), actions = TeamActions(callTeam = { called += it }), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
            }
        }
        rule.onNodeWithText("Alert the team").performClick()
        rule.onNodeWithText("Zone 1").assertIsDisplayed()
        rule.onNodeWithText("Alert now").assertIsDisplayed()
        rule.onNodeWithText("Zone 20").performScrollTo().assertIsDisplayed().performClick()
        rule.onNodeWithText("Alert now").assertIsDisplayed().performClick()
        assertEquals(listOf(ZoneId(19)), called)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun with_twenty_zones_my_zone_opens_at_the_one_with_a_beacon_nearby() {
        val big = EventKeys.newEvent(EventInfo(EventId(2), "Big", 0, 3_600_000, 1, (1..20).map { "Zone $it" }))
        rule.setContent {
            FairylightTheme { TeamHomeScreen(team = big, deviceSecure = true, ui = TeamUi.EMPTY.copy(monoNow = now, myZone = ZoneId(2), nearZone = ZoneId(17)), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
        }

        rule.onNodeWithContentDescription("Your zone", substring = true).performClick()

        rule.onNode(hasText("Zone 18") and hasText("Beacon nearby")).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xxhdpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun with_twenty_zones_my_zone_opens_at_the_beacon_on_a_small_sharp_screen() {
        val big = EventKeys.newEvent(EventInfo(EventId(2), "Big", 0, 3_600_000, 1, (1..20).map { "Zone $it" }))
        rule.setContent {
            FairylightTheme { TeamHomeScreen(team = big, deviceSecure = true, ui = TeamUi.EMPTY.copy(monoNow = now, myZone = ZoneId(2), nearZone = ZoneId(17)), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
        }

        rule.onNodeWithContentDescription("Your zone", substring = true).performClick()

        rule.onNode(hasText("Zone 18") and hasText("Beacon nearby")).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w780dp-h360dp-land-xxhdpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun with_twenty_zones_my_zone_opens_at_the_beacon_held_sideways() {
        val big = EventKeys.newEvent(EventInfo(EventId(2), "Big", 0, 3_600_000, 1, (1..20).map { "Zone $it" }))
        rule.setContent {
            FairylightTheme { TeamHomeScreen(team = big, deviceSecure = true, ui = TeamUi.EMPTY.copy(monoNow = now, myZone = ZoneId(2), nearZone = ZoneId(17)), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
        }

        rule.onNodeWithContentDescription("Your zone", substring = true).performClick()

        rule.onNode(hasText("Zone 18") and hasContentDescription("Beacon nearby")).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xxhdpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun with_twenty_zones_a_call_opens_at_the_zone_it_goes_out_with() {
        val big = EventKeys.newEvent(EventInfo(EventId(2), "Big", 0, 3_600_000, 1, (1..20).map { "Zone $it" }))
        rule.setContent {
            FairylightTheme { TeamHomeScreen(team = big, deviceSecure = true, ui = TeamUi.EMPTY.copy(monoNow = now, myZone = ZoneId(16)), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
        }

        rule.onNodeWithText("Alert the team").performClick()

        rule.onNode(hasText("Zone 17") and hasText("Last zone")).assertIsSelected().assertIsDisplayed()
        val button = rule.onNodeWithText("Alert now").getUnclippedBoundsInRoot()
        assertTrue(rule.onNodeWithText("Zone 17").getUnclippedBoundsInRoot().bottom <= button.top)
    }

    @Test
    fun a_report_and_a_call_start_with_the_own_zone_and_mark_the_one_with_a_beacon_nearby() {
        show(TeamUi.EMPTY.copy(monoNow = now, myZone = ZoneId(0), nearZone = ZoneId(1)))

        for (action in listOf("Report", "Alert the team")) {
            rule.onNodeWithText(action).performClick()
            rule.onNode(hasText(team.event.zones[0]) and hasClickAction()).assertIsSelected()
            rule.onNode(hasText("Beacon nearby")).assertIsNotSelected()
            rule.onNodeWithContentDescription("Cancel").performClick()
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun twenty_zones_are_selectable_when_reporting() {
        val big = EventKeys.newEvent(EventInfo(EventId(2), "Big", 0, 3_600_000, 1, (1..20).map { "Zone $it" }))
        val reports = mutableListOf<Pair<String?, ZoneId>>()
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(team = big, deviceSecure = true, ui = TeamUi.EMPTY.copy(monoNow = now), actions = TeamActions(report = { w, z, _ -> reports += w to z }), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
            }
        }
        rule.onNode(hasText("Report") and hasClickAction()).performClick()
        rule.onNodeWithText("Wristband number").performTextInput("17")
        rule.onNodeWithText("Zone 20").performScrollTo().performClick()
        rule.onNodeWithText("Send").assertIsDisplayed().performClick()
        assertEquals(listOf<Pair<String?, ZoneId>>("17" to ZoneId(19)), reports)
    }

    @Test
    fun without_choosing_the_last_zone_is_shown_and_used() {
        val fixedTeam = EventKeys.newEvent(EventInfo(EventId(3), "Fixed", 0, 3_600_000, 1, listOf("Bar", "Garden"), reporterPicksZone = false))
        val reports = mutableListOf<Pair<String?, ZoneId>>()
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(team = fixedTeam, deviceSecure = true, ui = TeamUi.EMPTY.copy(myZone = ZoneId(1), monoNow = now), actions = TeamActions(report = { w, z, _ -> reports += w to z }), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
            }
        }
        rule.onNode(hasText("Report") and hasClickAction()).performClick()
        rule.onNodeWithText("Bar").assertDoesNotExist()
        rule.onNodeWithText("your last zone", substring = true).assertExists()
        rule.onNodeWithText("Wristband number").performTextInput("17")
        rule.onNodeWithText("Send").performClick()
        assertEquals(listOf<Pair<String?, ZoneId>>("17" to ZoneId(1)), reports)
    }

    @Test
    fun without_choosing_and_without_a_known_zone_the_zone_is_picked_once() {
        val fixedTeam = EventKeys.newEvent(EventInfo(EventId(3), "Fixed", 0, 3_600_000, 1, listOf("Bar", "Garden"), reporterPicksZone = false))
        val reports = mutableListOf<Pair<String?, ZoneId>>()
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(team = fixedTeam, deviceSecure = true, ui = TeamUi.EMPTY.copy(myZone = null, monoNow = now), actions = TeamActions(report = { w, z, _ -> reports += w to z }), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
            }
        }
        rule.onNode(hasText("Report") and hasClickAction()).performClick()
        rule.onNodeWithText("Wristband number").performTextInput("17")
        rule.onNodeWithText("Bar").performClick()
        rule.onNodeWithText("Send").performClick()
        assertEquals(listOf<Pair<String?, ZoneId>>("17" to ZoneId(0)), reports)
    }

    @Test
    fun the_zone_under_the_title_says_what_a_tap_changes_on_every_tab() {
        show(TeamUi.EMPTY.copy(monoNow = now, myZone = ZoneId(0)))

        listOf("Alerts", "Chat", "People").forEach { tab ->
            rule.onNode(hasText(tab) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
            rule.onNode(hasContentDescription("Your zone: Bar", substring = true) and hasClickLabel("Change your zone")).assertIsDisplayed()
        }
    }

    /** The bar is as high as its two lines need, so the list starts right below. */
    @Test
    @Config(qualifiers = "w411dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun the_title_and_the_zone_take_little_height() {
        show(somethingOfEach.copy(alerts = emptyList()))

        val title = rule.onNode(hasText("Kellerparty"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        val first = rule.onNode(hasText("Bar closes at 2") and isPlaced).getUnclippedBoundsInRoot()
        val block = rule.onNodeWithContentDescription("Your zone", substring = true).getUnclippedBoundsInRoot()
        val profile = rule.onNodeWithContentDescription("Profile", substring = true).getUnclippedBoundsInRoot()
        assertTrue("title $title", title.height <= 20.dp)
        assertTrue("title and zone together no taller than the profile icon: $block", block.height <= 36.dp)
        assertEquals("in one line with the profile", (profile.top + profile.bottom).value / 2, (block.top + block.bottom).value / 2, 1f)
        assertTrue("the list starts right below the bar: $first", first.top <= 80.dp)
    }

    @Test
    @Config(qualifiers = "w600dp-h891dp-xhdpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun the_profile_icon_is_as_high_as_the_title_and_zone_with_small_text() {
        showScaled(0.85f)

        val text = rule.onNodeWithContentDescription("Your zone", substring = true).getUnclippedBoundsInRoot()
        val icon = rule.onNodeWithTag(fairylight.sunken.dev.ui.common.ACCOUNT_ICON, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals("top of $icon and $text", text.top.value, icon.top.value, 1f)
        assertEquals("bottom of $icon and $text", text.bottom.value, icon.bottom.value, 1f)
        assertEquals("round", icon.height.value, icon.width.value, 0.5f)
        val button = rule.onNodeWithContentDescription("Profile", substring = true).getUnclippedBoundsInRoot()
        assertTrue("$icon inside its button $button", button.top <= icon.top && button.bottom >= icon.bottom && button.left <= icon.left && button.right >= icon.right)
    }

    @Test
    @Config(qualifiers = "w600dp-h891dp-xhdpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun the_profile_icon_is_as_high_as_the_title_and_zone_with_normal_text() {
        showScaled(1f)

        val text = rule.onNodeWithContentDescription("Your zone", substring = true).getUnclippedBoundsInRoot()
        val icon = rule.onNodeWithTag(fairylight.sunken.dev.ui.common.ACCOUNT_ICON, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals("top of $icon and $text", text.top.value, icon.top.value, 1f)
        assertEquals("bottom of $icon and $text", text.bottom.value, icon.bottom.value, 1f)
        assertEquals("round", icon.height.value, icon.width.value, 0.5f)
        val button = rule.onNodeWithContentDescription("Profile", substring = true).getUnclippedBoundsInRoot()
        assertTrue("$icon inside its button $button", button.top <= icon.top && button.bottom >= icon.bottom && button.left <= icon.left && button.right >= icon.right)
    }

    @Test
    @Config(qualifiers = "w600dp-h891dp-xhdpi")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun the_profile_icon_is_as_high_as_the_title_and_zone_with_the_largest_text() {
        showScaled(2f)

        val text = rule.onNodeWithContentDescription("Your zone", substring = true).getUnclippedBoundsInRoot()
        val icon = rule.onNodeWithTag(fairylight.sunken.dev.ui.common.ACCOUNT_ICON, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals("top of $icon and $text", text.top.value, icon.top.value, 1f)
        assertEquals("bottom of $icon and $text", text.bottom.value, icon.bottom.value, 1f)
        assertEquals("round", icon.height.value, icon.width.value, 0.5f)
        val button = rule.onNodeWithContentDescription("Profile", substring = true).getUnclippedBoundsInRoot()
        assertTrue("$icon inside its button $button", button.top <= icon.top && button.bottom >= icon.bottom && button.left <= icon.left && button.right >= icon.right)
    }

    @Test
    fun my_zone_can_be_changed_from_the_title() {
        val changes = mutableListOf<ZoneId>()
        show(TeamUi.EMPTY.copy(myZone = null, monoNow = now), TeamActions(setMyZone = { changes += it }))
        rule.onNode(hasContentDescription("Your zone: not set", substring = true) and hasClickLabel("Change your zone")).performClick()
        rule.onNodeWithText("Garden").performClick()
        assertEquals(listOf(ZoneId(1)), changes)
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun teammates_are_listed_with_pronouns_status_and_last_update() {
        val ui = TeamUi.EMPTY.copy(
            monoNow = now,
            wallNow = now,
            statuses = listOf(
                fairylight.core.team.MemberStatus(1, "Kim", busy = false, lastHeardWall = now - 2 * minute, pronouns = "they/them"),
                fairylight.core.team.MemberStatus(2, "Sam", busy = true, lastHeardWall = now),
            ),
        )
        show(ui)
        rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick()
        rule.onNodeWithText("Teammates").assertIsDisplayed()
        rule.onNode(hasText("Kim") and hasText("they/them") and hasText("Free") and hasText("updated 2 min ago")).assertIsDisplayed()
        rule.onNode(hasText("Sam") and hasText("Busy") and hasText("updated just now")).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun team_tab_shows_status_and_reports_missing_persons_without_listing_them() {
        val ui = TeamUi.EMPTY.copy(
            monoNow = now,
            wallNow = now,
            statuses = listOf(fairylight.core.team.MemberStatus(1, "Kim", busy = true, lastHeardWall = now - 3 * minute)),
            missing = listOf(fairylight.core.team.MissingPerson(MessageId(9), "17", "Red jacket", "Sam", now - 10 * minute)),
        )
        show(ui)
        rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick()
        rule.onNode(hasText("Kim") and hasText("Busy")).assertExists()
        rule.onNodeWithText("3 min ago", substring = true).assertExists()
        rule.onNodeWithText("Missing person").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Red jacket", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Missing: 17").assertDoesNotExist()
        rule.onNodeWithText("Found").assertDoesNotExist()
    }

    @Test
    fun the_icon_tells_the_status_on_every_tab() {
        var ui by mutableStateOf(TeamUi.EMPTY.copy(monoNow = now))
        rule.setContent { FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) } }
        rule.onNodeWithContentDescription("Profile").assertIsDisplayed()

        for ((busy, described) in listOf(false to "Profile, free", true to "Profile, busy")) {
            ui = ui.copy(busy = busy)
            for (tab in listOf("Alerts", "Chat", "People")) {
                rule.onNode(hasText(tab) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()
                rule.onNodeWithContentDescription(described).assertIsDisplayed()
            }
        }
    }

    private fun showPeople(missingPersons: Boolean = true, publicAlerts: Boolean = true, actions: TeamActions = TeamActions(), ui: TeamUi = TeamUi.EMPTY.copy(monoNow = now, wallNow = now)) {
        val shown = fairylight.core.event.TeamCode(team.event.copy(missingPersons = missingPersons, publicAlerts = publicAlerts), team.teamKey, team.signingKey, team.wristPrivateKey)
        rule.setContent {
            FairylightTheme { TeamHomeScreen(team = shown, deviceSecure = true, ui = ui, actions = actions, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
        }
        openPeople()
    }

    private fun openPeople() = rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).performClick()

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun people_starts_with_both_action_tiles_side_by_side_above_the_teammates() {
        showPeople()

        val missing = rule.onNodeWithText("Missing person").getUnclippedBoundsInRoot()
        val message = rule.onNodeWithText("Message to all guests").getUnclippedBoundsInRoot()
        assertEquals(missing.top, message.top)
        assertTrue(missing.right < message.left)
        assertTrue(missing.bottom < rule.onNodeWithText("Teammates").getUnclippedBoundsInRoot().top)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun without_missing_persons_the_message_tile_has_the_whole_width() {
        showPeople(missingPersons = false)

        rule.onNodeWithText("Missing person").assertDoesNotExist()
        val message = rule.onNodeWithText("Message to all guests").getUnclippedBoundsInRoot()
        assertTrue("$message", (message.right - message.left).value > 370f)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun without_messages_to_guests_the_missing_person_tile_has_the_whole_width() {
        showPeople(publicAlerts = false)

        rule.onNodeWithText("Message to all guests").assertDoesNotExist()
        val missing = rule.onNodeWithText("Missing person").getUnclippedBoundsInRoot()
        assertTrue("$missing", (missing.right - missing.left).value > 370f)
    }

    @Test
    fun with_neither_the_people_tab_has_no_tiles() {
        showPeople(missingPersons = false, publicAlerts = false)

        rule.onNodeWithText("Missing person").assertDoesNotExist()
        rule.onNodeWithText("Message to all guests").assertDoesNotExist()
        rule.onNodeWithText("Teammates").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun messages_to_guests_stand_in_the_list_below_the_open_alerts_by_time() {
        val resolved = alert(TeamAlertPhase.RESOLVED).copy(id = MessageId(2), resolvedBy = "Kim")
        val messages = listOf(fairylight.core.ShownPublicAlert(MessageId(5), now, "Bar closes at 2"), fairylight.core.ShownPublicAlert(MessageId(6), now - 60 * minute, "Welcome"))
        show(TeamUi.EMPTY.copy(alerts = listOf(alert(), resolved), monoNow = now, wallNow = now, publicAlerts = messages))
        val top = { text: String -> rule.onNode(hasText(text) and isPlaced).getUnclippedBoundsInRoot().top }

        assertTrue(top("I'm coming") < top("Bar closes at 2"))
        assertTrue(top("Bar closes at 2") < top("Resolved by Kim."))
        assertTrue(top("Resolved by Kim.") < top("Welcome"))
        rule.onNodeWithText("${clockTime(now)} · Shown to guests").assertIsDisplayed()
        rule.onNode(hasText("Alerts") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1 open alert")).assertExists()
    }

    @Test
    fun without_messages_to_guests_alerts_says_nothing_about_them() {
        show()

        rule.onAllNodesWithText("Shown to guests", substring = true).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun long_messages_to_guests_never_push_an_open_alert_away_and_can_all_be_reached() {
        val messages = (1..3).map { fairylight.core.ShownPublicAlert(MessageId(100L + it), now, "Number $it " + "please stay calm ".repeat(12)) }
        show(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, wallNow = now, publicAlerts = messages))

        rule.onNode(hasText("I'm coming") and isPlaced).assertIsDisplayed()
        (1..3).forEach {
            rule.onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText("Number $it ", substring = true))
            rule.onNode(hasText("Number $it ", substring = true) and isPlaced).assertIsDisplayed()
        }
    }

    private fun showMessage(text: String, fontScale: Float = 1f) {
        val ui = TeamUi.EMPTY.copy(monoNow = now, wallNow = now, publicAlerts = listOf(fairylight.core.ShownPublicAlert(MessageId(5), now, text)))
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, fontScale)) {
                FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
            }
        }
    }

    private fun assertNoCutWord(text: String) {
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        rule.onNode(hasText(text) and isPlaced and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        val layout = layouts.single()
        assertTrue("'$text' has a cut word", layout.multiParagraph.intrinsics.minIntrinsicWidth <= layout.layoutInput.constraints.maxWidth)
    }

    @Test
    @Config(qualifiers = "de-w360dp-h640dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun a_message_to_guests_keeps_its_words_whole_with_large_text() {
        val message = "Die Garderobe schliesst um zwei Uhr, bitte holt eure Jacken rechtzeitig ab."
        showMessage(message, fontScale = 1.5f)

        assertNoCutWord(message)
        assertNoCutWord("Entfernen")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun a_short_message_to_guests_has_its_button_beside_it() {
        showMessage("Bar closes at 2")

        val text = rule.onNode(hasText("Bar closes at 2") and isPlaced, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val remove = rule.onNode(hasText("Remove") and isPlaced, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("$text $remove", text.right < remove.left && remove.top < text.bottom)
        assertTrue("$remove", remove.right.value > 360f)
    }

    @Test
    fun writing_a_public_alert_warns_not_to_scare_people_and_status_needs_no_explanation() {
        show()
        openPeople()
        rule.onNodeWithText("Message to all guests").performScrollTo().performClick()
        rule.onNodeWithText("Nothing that could cause panic", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Busy: with someone", substring = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun public_alerts_on_guest_phones_can_be_removed_after_confirming() {
        val removed = mutableListOf<MessageId>()
        val shown = fairylight.core.ShownPublicAlert(MessageId(5), now, "Bar closes at 2")
        show(TeamUi.EMPTY.copy(monoNow = now, publicAlerts = listOf(shown)), TeamActions(withdrawPublicAlert = { removed += it }))
        rule.onNode(hasText("Bar closes at 2") and isPlaced).assertIsDisplayed()
        rule.onNode(hasText("Remove") and isPlaced).performClick()
        assertTrue(removed.isEmpty())
        rule.onNodeWithText("Remove from all guest phones?").assertIsDisplayed()
        rule.onNode(hasText("Remove") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())).performClick()
        assertEquals(listOf(MessageId(5)), removed)
    }

    @Test
    fun a_message_to_all_guests_stops_at_a_hundred_characters_and_counts_them() {
        val sent = mutableListOf<String>()
        show(actions = TeamActions(sendPublicAlert = { sent += it }))
        openPeople()
        rule.onNodeWithText("Message to all guests").performScrollTo().performClick()
        rule.onNodeWithText("0 / 100", useUnmergedTree = true).assertExists()

        rule.onNodeWithText("Your message").performTextInput("m".repeat(150))

        rule.onNodeWithText("100 / 100", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Next").performClick()
        rule.onNodeWithText("Send to all guests").performClick()
        assertEquals(listOf("m".repeat(100)), sent)
    }

    @Test
    fun a_note_to_a_report_stops_at_two_hundred_characters() {
        val notes = mutableListOf<String?>()
        show(TeamUi.EMPTY.copy(myZone = ZoneId(0), monoNow = now), TeamActions(report = { _, _, note -> notes += note }))
        rule.onNode(hasText("Report") and hasClickAction()).performClick()
        rule.onNodeWithText("Wristband number").performTextInput("17")

        rule.onNodeWithText("Anything else? (optional)").performScrollTo().performTextInput("n".repeat(250))

        rule.onNodeWithText("Send").performClick()
        assertEquals(listOf<String?>("n".repeat(200)), notes)
    }

    private val longNote = "Red jacket, seemed confused and asked for water twice. ".repeat(3).trim()

    private val androidx.compose.ui.text.TextLayoutResult.isCut get() = (0 until lineCount).any(::isLineEllipsized)

    private fun layoutOf(text: String): androidx.compose.ui.text.TextLayoutResult {
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!(results)
        return results.single()
    }

    private val isExpandable = SemanticsMatcher("can be expanded") { it.config.getOrNull(SemanticsProperties.StateDescription) in listOf("Expanded", "Collapsed") }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun a_long_note_takes_one_line_until_a_tap_shows_all_of_it() {
        show(TeamUi.EMPTY.copy(sightings = listOf(SightingRow(SightingEntry(MessageId(3), "42", ZoneId(1), "Sam", now - minute, longNote), emptyList())), monoNow = now, wallNow = now))
        assertEquals(1, layoutOf(longNote).lineCount)
        assertTrue(layoutOf(longNote).isCut)
        rule.onNode(hasStateDescription("Collapsed")).assertExists()

        rule.onNodeWithText("Wristband number 42").performClick()

        assertTrue(layoutOf(longNote).lineCount > 1 && !layoutOf(longNote).isCut)
        rule.onNode(hasStateDescription("Expanded")).assertExists()
        rule.onNodeWithText("Wristband number 42").performClick()
        assertEquals(1, layoutOf(longNote).lineCount)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun a_short_note_shows_in_full_without_an_arrow() {
        show(TeamUi.EMPTY.copy(sightings = listOf(SightingRow(SightingEntry(MessageId(3), "42", ZoneId(1), "Sam", now - minute, "By the stairs"), emptyList())), monoNow = now, wallNow = now))

        assertTrue(!layoutOf("By the stairs").isCut)
        rule.onNode(isExpandable).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun a_long_note_about_an_unknown_person_opens_too() {
        show(TeamUi.EMPTY.copy(sightings = listOf(SightingRow(SightingEntry(MessageId(3), null, ZoneId(1), "Sam", now - minute, longNote), emptyList())), monoNow = now, wallNow = now))

        rule.onNodeWithText("Unknown person").performClick()

        assertTrue(!layoutOf(longNote).isCut)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun an_opened_person_seen_before_shows_each_note_once_and_in_full() {
        val earlier = SightingEntry(MessageId(1), "17", ZoneId(1), "Sam", now - 30 * minute)
        val latest = SightingEntry(MessageId(2), "17", ZoneId(0), "Kim", now - minute, longNote)
        show(TeamUi.EMPTY.copy(sightings = listOf(SightingRow(latest, listOf(earlier)), SightingRow(earlier, emptyList())), monoNow = now, wallNow = now))
        assertEquals(1, layoutOf(longNote).lineCount)

        rule.onNodeWithText("Seen 1 time before", substring = true).performClick()

        assertTrue(!layoutOf(longNote).isCut)
    }

    @Test
    fun public_alert_needs_a_confirmation() {
        val sent = mutableListOf<String>()
        show(actions = TeamActions(sendPublicAlert = { sent += it }))
        openPeople()
        rule.onNodeWithText("Message to all guests").performScrollTo().performClick()
        rule.onNodeWithText("Your message").performTextInput("Please leave by the main stairs")
        rule.onNodeWithText("Next").performClick()
        assertTrue(sent.isEmpty())
        rule.onNodeWithText("“Please leave by the main stairs”\n\nOnly phones with Fairylight and Bluetooth on get this. It never replaces the evacuation plan.").assertExists()
        rule.onNodeWithText("Send to all guests").performClick()
        assertEquals(listOf("Please leave by the main stairs"), sent)
        rule.onNodeWithText("Alerts").assert(selected)
        rule.onNodeWithText("Message sent. See it under Alerts.").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp")
    fun held_sideways_the_tour_guide_sits_beside_the_tab_instead_of_above_it() {
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(
                    team = team, deviceSecure = true, ui = TeamUi.EMPTY.copy(monoNow = now), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {},
                    practice = true, onClose = {},
                    guide = { fairylight.sunken.dev.ui.practice.TeamTourGuide(fairylight.sunken.dev.team.TeamTutorialStep.WAIT_FOR_ALERT, onEnd = {}) },
                )
            }
        }

        val guide = rule.onNodeWithText("An alert arrives", substring = true).assertIsDisplayed().getBoundsInRoot()
        val nothing = rule.onNodeWithText("Nothing yet.").assertIsDisplayed().getBoundsInRoot()
        val call = rule.onNodeWithText("Alert the team").assertIsDisplayed().getBoundsInRoot()
        assertTrue("guide $guide beside the tab's buttons $call", guide.left >= call.right)
        assertTrue("the tab starts beside the guide, not below it: $nothing, $guide", nothing.right <= guide.left)
        rule.onNodeWithText("Skip").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w914dp-h411dp-land")
    fun held_sideways_the_report_just_sent_scrolls_fully_into_view_above_the_buttons_and_beside_the_guide() {
        var ui by mutableStateOf(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, myZone = ZoneId(0), alerts = listOf(alert(TeamAlertPhase.COMING, comingIsMe = true))))
        val actions = TeamActions(report = { who, zone, note ->
            ui = ui.copy(sightings = listOf(SightingRow(SightingEntry(MessageId(9), who, zone, "Kim", now, note), emptyList())))
        })
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(
                    team = team, deviceSecure = true, ui = ui, actions = actions, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {},
                    practice = true, onClose = {},
                    guide = { fairylight.sunken.dev.ui.practice.TeamTourGuide(fairylight.sunken.dev.team.TeamTutorialStep.DONE, onEnd = {}) },
                )
            }
        }

        rule.onNode(hasText("Report") and hasClickAction()).performClick()
        rule.onNode(hasText("Wristband number") and hasSetTextAction()).performTextInput("42")
        rule.onNode(hasText("Send") and hasClickAction()).performClick()

        val buttons = rule.onNode(hasText("Report") and hasClickAction()).assertIsDisplayed().getBoundsInRoot()
        val report = rule.onNode(hasText("Bar · by Kim", substring = true)).assertIsDisplayed().getUnclippedBoundsInRoot()
        val card = rule.onNode(hasText("Wristband number 42", substring = true)).assertIsDisplayed().getUnclippedBoundsInRoot()
        val guide = rule.onNodeWithText("You're ready", substring = true).assertIsDisplayed().getBoundsInRoot()
        assertTrue("report $report above the buttons $buttons", report.bottom <= buttons.top)
        assertTrue("report $card below the top bar", card.top >= 0.dp)
        assertTrue("the guide $guide leaves the report $report free", guide.left >= report.right)
    }

    @Test
    fun practice_shows_the_banner_and_the_guide() {
        var closed = 0
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(
                    team = team, deviceSecure = true, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {},
                    practice = true, onClose = { closed++ },
                    guide = { androidx.compose.material3.Text("Guide text") },
                )
            }
        }
        rule.onNodeWithText("Nothing is sent", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Guide text").assertIsDisplayed()
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Close tour")).performClick()
        assertEquals(1, closed)
    }

    @Test
    fun old_team_code_banner_shows() {
        show(TeamUi.EMPTY.copy(monoNow = now, olderCodeSeen = true))
        rule.onNodeWithText("old team code", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun teammates_show_their_battery_and_a_low_one_stands_out() {
        show(
            TeamUi.EMPTY.copy(
                monoNow = now,
                wallNow = now,
                statuses = listOf(fairylight.core.team.MemberStatus(3, "Kim", busy = false, lastHeardWall = now), fairylight.core.team.MemberStatus(4, "Sam", busy = false, lastHeardWall = now)),
                batteries = mapOf(3L to fairylight.sunken.dev.team.BatteryLevel(34, charging = true), 4L to fairylight.sunken.dev.team.BatteryLevel(15, charging = false)),
            ),
        )
        rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick()
        rule.onNodeWithText("34% · charging", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Battery 34%, charging", useUnmergedTree = true).assertExists()
        rule.onNodeWithContentDescription("Battery low, 15%", useUnmergedTree = true).assertExists()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun a_low_battery_stays_visible_on_a_narrow_phone_with_large_text() {
        val ui = TeamUi.EMPTY.copy(
            monoNow = now,
            wallNow = now,
            statuses = listOf(fairylight.core.team.MemberStatus(4, "Alexandra", busy = true, lastHeardWall = now - 3 * minute, pronouns = "they/them")),
            batteries = mapOf(4L to fairylight.sunken.dev.team.BatteryLevel(15, charging = false)),
        )
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f)) {
                FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
            }
        }
        rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick()
        rule.onNode(androidx.compose.ui.test.hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and isPlaced and androidx.compose.ui.test.hasAnyDescendant(hasText("Teammates") or hasText("Missing person")), useUnmergedTree = true)
            .performScrollToNode(androidx.compose.ui.test.hasContentDescription("Battery low, 15%"))
        val badge = rule.onNodeWithContentDescription("Battery low, 15%", useUnmergedTree = true)
        badge.assertIsDisplayed()
        val bounds = badge.getBoundsInRoot()
        assertTrue("the battery keeps its width: $bounds", bounds.right - bounds.left > 40.dp)
    }

    @Test
    fun an_unanswered_call_says_for_how_long() {
        show(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now))
        rule.onNode(hasText("Nobody coming for 5 min.", substring = true)).assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun a_cancelled_call_says_so_and_has_no_buttons() {
        show(TeamUi.EMPTY.copy(alerts = listOf(alert(TeamAlertPhase.CANCELLED)), monoNow = now, wallNow = now))
        rule.onNodeWithText("Cancelled by the guest.").assertIsDisplayed()
        rule.onNodeWithText("I'm coming").assertDoesNotExist()
        rule.onNodeWithText("Resolved").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun earlier_items_can_be_filtered_into_alerts_and_reports() {
        val closed = alert(TeamAlertPhase.RESOLVED).copy(resolvedBy = "Kim")
        val found = fairylight.core.team.MissingPerson(MessageId(9), "Alex", "", "Sam", now - 10 * minute, foundBy = "Kim", foundAtWall = now - 5 * minute)
        val sighting = SightingRow(SightingEntry(MessageId(3), "42", ZoneId(1), "Sam", now - 2 * minute), emptyList())
        show(TeamUi.EMPTY.copy(alerts = listOf(closed), missing = listOf(found), sightings = listOf(sighting), monoNow = now, wallNow = now))
        rule.onNodeWithText("Resolved by Kim.").assertIsDisplayed()
        rule.onNodeWithText("Missing: Alex").assertIsDisplayed()
        rule.onNodeWithText("Wristband number 42").assertIsDisplayed()

        filterBy("Reports")
        rule.onNodeWithText("Wristband number 42").assertIsDisplayed()
        rule.onNodeWithText("Resolved by Kim.").assertDoesNotExist()
        rule.onNodeWithText("Missing: Alex").assertDoesNotExist()

        filterBy("Alerts")
        rule.onNodeWithText("Resolved by Kim.").assertIsDisplayed()
        rule.onNodeWithText("Missing: Alex").assertIsDisplayed()
        rule.onNodeWithText("Wristband number 42").assertDoesNotExist()
    }

    private fun filterBy(label: String) {
        rule.onNodeWithContentDescription("Filter").performClick()
        rule.onNode(hasText(label) and isFilterChoice).performClick()
        rule.waitForIdle()
    }

    private val somethingOfEach = TeamUi.EMPTY.copy(
        alerts = listOf(alert(), alert(TeamAlertPhase.RESOLVED).copy(id = MessageId(2), resolvedBy = "Kim")),
        sightings = listOf(SightingRow(SightingEntry(MessageId(3), "42", ZoneId(1), "Sam", now - 2 * minute), emptyList())),
        publicAlerts = listOf(fairylight.core.ShownPublicAlert(MessageId(5), now, "Bar closes at 2")),
        monoNow = now, wallNow = now,
    )

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun the_public_filter_shows_only_messages_to_all_guests_and_the_open_alerts() {
        show(somethingOfEach)

        filterBy("Public")

        rule.onNodeWithText("Bar closes at 2").assertIsDisplayed()
        rule.onNodeWithText("I'm coming").assertIsDisplayed()
        rule.onNodeWithText("Resolved by Kim.").assertDoesNotExist()
        rule.onNodeWithText("Wristband number 42").assertDoesNotExist()
        filterBy("Alerts")
        rule.onNodeWithText("Bar closes at 2").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun an_active_filter_shows_above_the_list_and_a_tap_on_it_shows_everything_again() {
        show(somethingOfEach)
        rule.onNodeWithContentDescription("Only Reports. Show all").assertDoesNotExist()
        filterBy("Reports")

        rule.onNodeWithContentDescription("Only Reports. Show all").assertIsDisplayed().performClick()

        rule.onNodeWithText("Bar closes at 2").assertIsDisplayed()
        rule.onNodeWithContentDescription("Only Reports. Show all").assertDoesNotExist()
    }

    @Test
    fun an_event_without_messages_to_guests_has_no_public_filter() {
        val none = EventKeys.newEvent(EventInfo(EventId(4), "Quiet", 0, 3_600_000, 1, listOf("Bar", "Garden"), publicAlerts = false))
        rule.setContent { FairylightTheme { TeamHomeScreen(team = none, deviceSecure = true, ui = somethingOfEach.copy(publicAlerts = emptyList()), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) } }

        rule.onNodeWithContentDescription("Filter").performClick()

        rule.onNode(hasText("Reports") and isFilterChoice).assertIsDisplayed()
        rule.onNode(hasText("Public") and isFilterChoice).assertDoesNotExist()
    }

    @Test
    fun the_filter_is_always_on_alerts_also_with_nothing_there_and_on_no_other_tab() {
        show()
        rule.onNodeWithContentDescription("Filter").assertIsDisplayed()

        rule.onNodeWithText("People").performClick()
        rule.onNodeWithContentDescription("Filter").assertDoesNotExist()
    }

    @Test
    fun every_filter_says_how_many_there_are_with_the_open_alerts() {
        val open = alert()
        val closed = alert(TeamAlertPhase.RESOLVED).copy(id = MessageId(2), resolvedBy = "Kim")
        val missing = fairylight.core.team.MissingPerson(MessageId(9), "Alex", "", "Sam", now - 10 * minute)
        val report = { id: Long -> SightingRow(SightingEntry(MessageId(id), "${id}7", ZoneId(1), "Sam", now - id * minute), emptyList()) }
        show(TeamUi.EMPTY.copy(alerts = listOf(open, closed), missing = listOf(missing), sightings = listOf(report(3), report(4)), monoNow = now, wallNow = now))

        rule.onNodeWithContentDescription("Filter").performClick()

        listOf("All" to "5", "Alerts" to "3", "Reports" to "2", "Public" to "0").forEach { (label, count) ->
            rule.onNode(hasText(label) and hasText(count) and isFilterChoice).assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun a_filter_with_nothing_to_show_says_so_below_an_open_alert() {
        show(TeamUi.EMPTY.copy(alerts = listOf(alert()), monoNow = now, wallNow = now))

        filterBy("Reports")

        rule.onNodeWithText("Nothing here yet.").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun a_report_just_sent_shows_whatever_was_filtered_before() {
        show(somethingOfEach.copy(myZone = ZoneId(1)))
        filterBy("Public")

        rule.onNode(hasText("Report") and hasClickAction()).performClick()
        rule.onNodeWithText("Wristband number").performTextInput("17")
        rule.onNodeWithText("Send").performClick()

        rule.onNodeWithText("Wristband number 42").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun an_open_missing_person_is_an_alert_until_found() {
        val found = mutableListOf<MessageId>()
        val person = fairylight.core.team.MissingPerson(MessageId(9), "Alex", "Red jacket", "Sam", now - 10 * minute)
        show(TeamUi.EMPTY.copy(missing = listOf(person), monoNow = now, wallNow = now), TeamActions(markFound = { found += it }))
        rule.onNodeWithText("Missing: Alex").assertIsDisplayed()
        rule.onNodeWithText("Found").performClick()
        assertEquals(listOf(MessageId(9)), found)
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun chat_shows_own_messages_on_the_right_and_others_on_the_left_and_sends() {
        val sent = mutableListOf<String>()
        val me = 7L
        val ui = TeamUi.EMPTY.copy(
            monoNow = now,
            wallNow = now,
            myMember = me,
            broadcasts = listOf(
                fairylight.core.team.ChatMessage(MessageId(2), now - minute, "On my way", "Sam", member = me),
                fairylight.core.team.ChatMessage(MessageId(1), now - 2 * minute, "Meet at the bar", "Kim", member = 3),
            ),
        )
        show(ui, TeamActions(broadcast = { sent += it }))
        rule.onNode(hasText("Chat") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick()
        val mine = rule.onNodeWithText("On my way", substring = true).getBoundsInRoot()
        val theirs = rule.onNodeWithText("Meet at the bar", substring = true).getBoundsInRoot()
        assertTrue("own message on the right", mine.left > theirs.left)
        assertTrue("newest at the bottom", mine.top > theirs.top)
        rule.onNodeWithText("Kim").assertIsDisplayed()
        rule.onNodeWithText("Sam").assertDoesNotExist()
        rule.onNodeWithText("Message to the team").performTextInput("All good")
        rule.onNodeWithContentDescription("Send to the team").performClick()
        assertEquals(listOf("All good"), sent)
    }

    private fun openChat() =
        rule.onNode(hasText("Chat") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick()

    @Test
    fun chat_warnings_sit_above_the_messages_and_stay_while_they_scroll() {
        val many = (1..40).map { fairylight.core.team.ChatMessage(MessageId(it.toLong()), now - it * minute, "Message $it", "Kim", member = 3) }
        show(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, broadcasts = many), deviceSecure = false)
        openChat()

        val warning = rule.onNodeWithText("No screen lock", substring = true)
            .assert(androidx.compose.ui.test.hasAnyAncestor((hasScrollToIndexAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))).not())
            .assertIsDisplayed()
            .getBoundsInRoot()
        val newest = rule.onNodeWithText("Message 1").assertIsDisplayed().getBoundsInRoot()
        assertTrue("$warning above $newest", warning.bottom <= newest.top)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun an_empty_chat_explains_itself_in_the_middle_of_the_room_below_the_warnings() {
        show(TeamUi.EMPTY.copy(monoNow = now, wallNow = now), deviceSecure = false)
        openChat()

        val warning = rule.onNodeWithText("Set a screen lock").getBoundsInRoot()
        val input = rule.onNodeWithText("Message to the team").getBoundsInRoot()
        val empty = rule.onNodeWithText("No team message yet", substring = true).getBoundsInRoot()
        val middle = (warning.bottom + input.top) / 2
        // The empty state is its 88 dp tile, 16 dp of space and this text.
        val centre = (empty.top - 104.dp + empty.bottom) / 2
        assertTrue("empty state centre $centre, room centre $middle", (centre - middle).value in -24f..24f)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun an_empty_chat_can_be_read_whole_with_every_warning_and_large_text() {
        showLargeText(TeamUi.EMPTY.copy(monoNow = now, olderCodeSeen = true), deviceSecure = false, notificationsAllowed = false)
        openChat()

        rule.onNodeWithText("No team message yet", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun with_every_warning_and_large_text_the_chat_input_stays_reachable() {
        showLargeText(TeamUi.EMPTY.copy(monoNow = now, olderCodeSeen = true), deviceSecure = false, notificationsAllowed = false)
        openChat()

        rule.onNodeWithText("Message to the team").assertIsDisplayed()
        rule.onNodeWithText("old team code", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun a_message_from_a_teammate_that_arrives_while_the_chat_is_open_is_announced_by_the_live_region_that_was_already_there() {
        val first = fairylight.core.team.ChatMessage(MessageId(1), now - minute, "Meet at the bar", "Kim", member = 3)
        var ui by mutableStateOf(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, myMember = 7, broadcasts = listOf(first)))
        rule.setContent {
            FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
        }
        openChat()
        val regions = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).fetchSemanticsNodes().map { it.id }

        ui = ui.copy(broadcasts = listOf(fairylight.core.team.ChatMessage(MessageId(2), now, "On my way", "Sam", member = 4), first))
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)

        val region = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and hasContentDescription("Message from Sam: On my way")).fetchSemanticsNode()
        assertTrue("${region.id} in $regions", region.id in regions)
    }

    /** What the chat's announcer line says now; null: nothing, so screen readers do not stop at it. */
    private fun chatAnnouncer(): String? =
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion), useUnmergedTree = true).fetchSemanticsNodes()
            .single { !it.config.isMergingSemanticsOfDescendants }
            .config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")

    private fun samMessage(id: Long, text: String) = fairylight.core.team.ChatMessage(MessageId(id), now, text, "Sam", member = 4)

    @Test
    fun an_announced_chat_message_leaves_no_extra_stop_behind() {
        var ui by mutableStateOf(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, myMember = 7))
        rule.setContent {
            FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
        }
        openChat()
        rule.waitForIdle()

        ui = ui.copy(broadcasts = listOf(samMessage(2, "On my way")))
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(10_000)

        assertEquals(null, chatAnnouncer())
    }

    @Test
    fun the_same_words_again_from_the_same_teammate_are_announced_again() {
        var ui by mutableStateOf(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, myMember = 7))
        rule.setContent {
            FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
        }
        openChat()
        rule.waitForIdle()
        ui = ui.copy(broadcasts = listOf(samMessage(2, "Ok")))
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        val said = "Message from Sam: Ok"
        assertEquals(said, chatAnnouncer())

        ui = ui.copy(broadcasts = listOf(samMessage(3, "Ok")) + ui.broadcasts)
        rule.waitForIdle()
        val heard = (1..30).map { rule.mainClock.advanceTimeBy(50); chatAnnouncer() }

        // Screen readers learn of a change only if it lasts: Compose gathers semantics changes over 100 ms.
        val silence = heard.takeWhile { it == null }.size
        assertTrue("$heard", silence * 50 >= 200 && heard.drop(silence).firstOrNull() == said)
    }

    /** How often each composable of [names] ran (was not skipped) during [act]. */
    @OptIn(androidx.compose.runtime.InternalComposeTracingApi::class)
    private fun compositionsOf(vararg names: String, act: () -> Unit): Map<String, Int> {
        val counts = names.associateWith { 0 }.toMutableMap()
        androidx.compose.runtime.Composer.setTracer(object : androidx.compose.runtime.CompositionTracer {
            override fun isTraceInProgress() = true
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                val name = info.substringBefore(" (").substringAfterLast('.')
                counts.computeIfPresent(name) { _, count -> count + 1 }
            }
            override fun traceEventEnd() {}
        })
        try {
            act()
        } finally {
            androidx.compose.runtime.Composer.setTracer(object : androidx.compose.runtime.CompositionTracer {
                override fun isTraceInProgress() = false
                override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {}
                override fun traceEventEnd() {}
            })
        }
        return counts
    }

    @Test
    fun the_clock_tick_does_not_recompose_the_chat() {
        val messages = listOf(samMessage(2, "On my way"), samMessage(1, "Meet at the bar"))
        var ui by mutableStateOf(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, myMember = 7, broadcasts = messages))
        rule.setContent {
            FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
        }
        val opened = compositionsOf("ChatTab", "ChatBubble") { openChat(); rule.waitForIdle() }

        val ticked = compositionsOf("ChatTab", "ChatBubble") {
            ui = ui.copy(monoNow = now + 10_000, wallNow = now + 10_000)
            rule.waitForIdle()
        }

        assertEquals("composed on opening the chat", mapOf("ChatTab" to 1, "ChatBubble" to 2), opened)
        assertEquals(mapOf("ChatTab" to 0, "ChatBubble" to 0), ticked)
    }

    @Test
    fun the_chat_list_and_its_input_are_no_live_region() {
        val message = fairylight.core.team.ChatMessage(MessageId(1), now - minute, "Meet at the bar", "Kim", member = 3)
        show(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, myMember = 7, broadcasts = listOf(message)))
        openChat()

        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and androidx.compose.ui.test.hasAnyDescendant(hasText("Meet at the bar")), useUnmergedTree = true)
            .assertCountEquals(0)
        assertEquals(emptyList<String>(), rule.controlsInLiveRegions())
    }

    @Test
    fun my_own_chat_message_is_not_announced() {
        var ui by mutableStateOf(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, myMember = 7))
        rule.setContent {
            FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }
        }
        openChat()

        ui = ui.copy(broadcasts = listOf(fairylight.core.team.ChatMessage(MessageId(2), now, "On my way", "Me", member = 7)))
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)

        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and hasContentDescription("On my way", substring = true)).assertDoesNotExist()
    }

    @Test
    fun a_tapped_notification_switches_to_its_tab() {
        var request by mutableStateOf<fairylight.sunken.dev.OpenRequest?>(null)
        rule.setContent { FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = TeamUi.EMPTY.copy(monoNow = now), actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}, open = request) } }
        val tab = { label: String -> hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab) }
        rule.onNode(tab("People")).performClick()
        request = fairylight.sunken.dev.OpenRequest(fairylight.sunken.dev.OpenTarget.TEAM_ALERTS, 1)
        rule.onNode(tab("Alerts") and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertExists()
        request = fairylight.sunken.dev.OpenRequest(fairylight.sunken.dev.OpenTarget.TEAM_CHAT, 2)
        rule.onNode(tab("Chat") and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertExists()
    }

    @Test
    fun without_team_chat_there_is_no_chat_tab() {
        val noChat = EventKeys.newEvent(EventInfo(EventId(2), "Quiet", 0, 3_600_000, 1, listOf("Bar"), teamChat = false))
        rule.setContent { FairylightTheme { TeamHomeScreen(team = noChat, deviceSecure = true, ui = TeamUi.EMPTY.copy(monoNow = now), actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) } }
        rule.onNode(hasText("Chat") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).assertDoesNotExist()
        rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun a_teammate_in_guest_mode_is_shown_as_guest_in_purple_without_a_battery() {
        var scheme: androidx.compose.material3.ColorScheme? = null
        val ui = TeamUi.EMPTY.copy(
            monoNow = now, wallNow = now,
            statuses = listOf(fairylight.core.team.MemberStatus(3, "Alex", busy = false, lastHeardWall = now, offDuty = true)),
            batteries = mapOf(3L to fairylight.sunken.dev.team.BatteryLevel(80, false)),
        )
        rule.setContent {
            FairylightTheme {
                scheme = androidx.compose.material3.MaterialTheme.colorScheme
                TeamHomeScreen(team = team, deviceSecure = true, ui = ui, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
            }
        }
        rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick()

        rule.onNode(hasText("Alex") and hasText("Guest")).assertIsDisplayed()
        rule.onNode(hasText("Alex") and hasText("Free")).assertDoesNotExist()
        rule.onNode(hasText("80", substring = true)).assertDoesNotExist()
        assertEquals(scheme!!.onPrimaryContainer, textColorOf("Guest"))
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun a_teammate_not_heard_for_three_heartbeats_is_shown_as_unknown_in_grey() {
        var scheme: androidx.compose.material3.ColorScheme? = null
        val ui = TeamUi.EMPTY.copy(
            monoNow = now, wallNow = now,
            statuses = listOf(fairylight.core.team.MemberStatus(3, "Alex", busy = true, lastHeardWall = now - 20 * 60_000)),
            heartbeats = mapOf(3L to now - 17 * 60_000L),
        )
        rule.setContent {
            FairylightTheme {
                scheme = androidx.compose.material3.MaterialTheme.colorScheme
                TeamHomeScreen(team = team, deviceSecure = true, ui = ui, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
            }
        }
        rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick()

        rule.onNode(hasText("Alex") and hasText("Unknown") and hasText("17 min ago", substring = true)).assertIsDisplayed()
        rule.onNode(hasText("Alex") and hasText("Busy")).assertDoesNotExist()
        assertEquals(scheme!!.onSurfaceVariant, textColorOf("Unknown"))
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun a_recent_heartbeat_keeps_a_teammate_with_an_old_status_known() {
        show(
            TeamUi.EMPTY.copy(
                monoNow = now, wallNow = now,
                statuses = listOf(fairylight.core.team.MemberStatus(3, "Alex", busy = false, lastHeardWall = now - 20 * 60_000)),
                heartbeats = mapOf(3L to now - 2 * 60_000L),
            ),
        )
        rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick()

        rule.onNode(hasText("Alex") and hasText("Free") and hasText("2 min ago", substring = true)).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun teammates_in_guest_mode_or_gone_are_never_unknown() {
        val long = now - 60 * 60_000L
        show(
            TeamUi.EMPTY.copy(
                monoNow = now, wallNow = now,
                statuses = listOf(
                    fairylight.core.team.MemberStatus(3, "Alex", busy = false, lastHeardWall = long, offDuty = true),
                    fairylight.core.team.MemberStatus(4, "Sam", busy = false, lastHeardWall = long, left = true),
                ),
            ),
        )
        rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick()

        rule.onNode(hasText("Alex") and hasText("Guest")).assertIsDisplayed()
        rule.onNode(hasText("Sam") and hasText("Has left")).assertIsDisplayed()
        rule.onNodeWithText("Unknown", substring = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun a_teammate_who_left_is_shown_as_left() {
        show(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, statuses = listOf(fairylight.core.team.MemberStatus(3, "Alex", busy = false, lastHeardWall = now, left = true))))
        rule.onNode(hasText("People") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick()
        rule.onNode(hasText("Alex") and hasText("Has left")).assertIsDisplayed()
        rule.onNode(hasText("Alex") and hasText("Free")).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun tapping_a_report_folds_in_every_report_of_that_person() {
        val first = SightingEntry(MessageId(1), "17", ZoneId(0), "Sam", now - 30 * minute)
        val second = SightingEntry(MessageId(2), "Alex 17", ZoneId(1), "Kim", now - 10 * minute, note = "by the stairs")
        val other = SightingEntry(MessageId(3), "Robin", ZoneId(0), "Sam", now - 20 * minute)
        show(TeamUi.EMPTY.copy(sightings = listOf(SightingRow(second, emptyList()), SightingRow(other, emptyList()), SightingRow(first, emptyList())), monoNow = now, wallNow = now))
        rule.onNode(hasText("Wristband number 17") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
        val clickLabel = { label: String -> SemanticsMatcher("tap says \"$label\"") { it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsActions.OnClick) { null }?.label == label } }
        rule.onAllNodes(clickLabel("show all reports of this person")).assertCountEquals(3)
        rule.onNodeWithText("Alex 17").performClick()
        rule.onAllNodes(clickLabel("show only the latest report")).assertCountEquals(1)
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded")).assertExists()
        // One card for the person, listing both sightings; the other person stays.
        rule.onNodeWithText("${clockTime(now - 30 * minute)} · Bar · by Sam", substring = true).assertIsDisplayed()
        rule.onNodeWithText("${clockTime(now - 10 * minute)} · Garden · by Kim", substring = true).assertIsDisplayed()
        rule.onNode(hasText("Wristband number 17") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertDoesNotExist()
        rule.onNodeWithText("Robin").assertIsDisplayed()
        rule.onNodeWithText("Alex 17").performClick()
        rule.onNode(hasText("Wristband number 17") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).assertExists()
    }

    @Test
    fun tabs_show_a_dot_for_news_until_they_are_opened() {
        val me = 7L
        var ui by mutableStateOf(TeamUi.EMPTY.copy(monoNow = now, wallNow = now, myMember = me))
        rule.setContent { FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, ui = ui, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) } }
        val isNew = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "New")
        val tab = { label: String -> hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab) }
        rule.onNode(tab("Chat") and isNew).assertDoesNotExist()
        ui = ui.copy(
            broadcasts = listOf(fairylight.core.team.ChatMessage(MessageId(1), now, "Meet at the bar", "Kim", member = 3)),
            statuses = listOf(fairylight.core.team.MemberStatus(3, "Kim", busy = false, lastHeardWall = now)),
            sightings = listOf(SightingRow(SightingEntry(MessageId(4), "17", ZoneId(0), "Kim", now), emptyList())),
        )
        rule.onNode(tab("Chat") and isNew).assertExists()
        rule.onNode(tab("People") and isNew).assertExists()
        // The alerts tab is open, so its news is seen right away.
        rule.onNode(tab("Alerts") and isNew).assertDoesNotExist()
        rule.onNode(tab("Chat")).performClick()
        rule.onNode(tab("Chat") and isNew).assertDoesNotExist()
        // My own messages are no news.
        ui = ui.copy(broadcasts = ui.broadcasts + fairylight.core.team.ChatMessage(MessageId(2), now, "On my way", "Sam", member = me))
        rule.onNode(tab("Alerts")).performClick()
        rule.onNode(tab("Chat") and isNew).assertDoesNotExist()
        ui = ui.copy(statuses = listOf(fairylight.core.team.MemberStatus(3, "Kim", busy = true, lastHeardWall = now)))
        rule.onNode(tab("People") and isNew).assertExists()
    }

    @Test
    fun what_was_seen_gets_no_dot_when_the_home_is_opened_again() {
        val filled = TeamUi.EMPTY.copy(
            monoNow = now,
            wallNow = now,
            broadcasts = listOf(fairylight.core.team.ChatMessage(MessageId(1), now, "Meet at the bar", "Kim", member = 3)),
            statuses = listOf(fairylight.core.team.MemberStatus(3, "Kim", busy = false, lastHeardWall = now)),
        )
        var stored = emptySet<String>()
        var opened by mutableStateOf(1)
        var ui by mutableStateOf(filled)
        rule.setContent {
            FairylightTheme {
                androidx.compose.runtime.key(opened) {
                    val seen = androidx.compose.runtime.remember { SeenNews(stored) { stored = it } }
                    TeamHomeScreen(team = team, deviceSecure = true, ui = ui, seen = seen, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
                }
            }
        }
        val isNew = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "New")
        val tab = { label: String -> hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab) }
        rule.onNode(tab("Chat")).performClick()
        rule.onNode(tab("People") and isNew).assertExists()

        // Opened again it starts empty and fills up.
        ui = TeamUi.EMPTY.copy(monoNow = now, wallNow = now)
        opened = 2
        rule.waitForIdle()
        ui = filled
        rule.waitForIdle()

        rule.onNode(tab("Chat") and isNew).assertDoesNotExist()
        rule.onNode(tab("People") and isNew).assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun repeated_person_shows_earlier_sightings() {
        val earlier = SightingEntry(MessageId(1), "17", ZoneId(1), "Sam", now - 30 * minute)
        val latest = SightingEntry(MessageId(2), "17", ZoneId(0), "Kim", now - minute)
        show(TeamUi.EMPTY.copy(sightings = listOf(SightingRow(latest, listOf(earlier)), SightingRow(earlier, emptyList())), monoNow = now, wallNow = now))
        rule.onNodeWithText("Seen 1 time before", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Seen 1 time before: ${clockTime(now - 30 * minute)} Garden", substring = true).assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun every_feed_card_has_the_time_in_the_same_place_and_at_most_three_lines() {
        val closed = alert(TeamAlertPhase.RESOLVED).copy(resolvedBy = "Kim")
        val sighting = SightingRow(SightingEntry(MessageId(3), "42", ZoneId(1), "Sam", now - 2 * minute, note = "a very long note ".repeat(10).trim()), emptyList())
        val found = fairylight.core.team.MissingPerson(MessageId(9), "Alex", "", "Sam", now - 10 * minute, foundBy = "Kim", foundAtWall = now - 5 * minute)
        show(TeamUi.EMPTY.copy(alerts = listOf(closed), missing = listOf(found), sightings = listOf(sighting), monoNow = now, wallNow = now))
        val cards = listOf("Resolved by Kim", "Wristband number 42", "Missing: Alex").map { rule.onNode(hasText(it, substring = true) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)) }
        cards.forEach { card ->
            val texts = card.fetchSemanticsNode().config.getOrElse(SemanticsProperties.Text) { emptyList() }
            assertTrue("at most three lines and none empty: $texts", texts.size in 2..4 && texts.none { it.isBlank() })
        }
        val times = listOf(now - 5 * minute, now - 2 * minute, now - 10 * minute).map { rule.onNodeWithText(clockTime(it)).getBoundsInRoot().right }
        assertTrue("the time ends at the same edge: $times", times.distinct().size == 1)
    }
}
