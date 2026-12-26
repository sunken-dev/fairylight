package fairylight.sunken.dev.ui.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.ZoneId
import fairylight.core.event.EventInfo
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.profile.UserProfile
import fairylight.sunken.dev.ui.team.dateAndTime
import fairylight.sunken.dev.ui.theme.FairylightTheme
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()
    private var fontScale by mutableFloatStateOf(1f)

    /** What the page shows; a test may change it after [show]. */
    private var shown by mutableStateOf(SettingsUi())

    private val party = EventInfo(EventId(1), "Kellerparty", 0, 1_797_000_000_000, 1, listOf("Bar", "Garden"), helpPoint = ZoneId(0))
    private val team = SettingsUi(event = EventSettingsState.TEAM, info = party, profile = UserProfile("Kim", "they/them"), shareBattery = SwitchSetting(true), wifiRangeExtender = SwitchSetting(true), canSwitchToGuest = true, status = MemberChoice(busy = false))
    private val guest = SettingsUi(event = EventSettingsState.GUEST, info = party)
    private val guestWithNumber = guest.copy(wristIdentity = GuestIdentity.WRIST_NUMBER)

    private fun show(ui: SettingsUi) {
        shown = ui
        val actions = SettingsActions(
            editProfile = { calls += "edit profile" },
            switchToTeam = { calls += "team mode" },
            setWristNumber = { calls += "wrist $it" },
            showCodes = { calls += "codes" },
            scan = { calls += "scan" },
            switchToGuest = { calls += "guest mode" },
            openNetwork = { calls += "network" },
            leaveEvent = { calls += "leave" },
            organize = { calls += "organize" },
            becomeBeacon = { calls += "beacon" },
            setBusy = { calls += "busy $it" },
            openThisPhone = { calls += "this phone" },
            openHelpAndApp = { calls += "help and app" },
        )
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FairylightTheme { SettingsScreen(shown, onBack = {}, actions = actions) }
            }
        }
    }

    private fun tap(text: String) = rule.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()

    private val isStatus = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

    /** Every entry that can be tapped but the status, by its first text, row by row. */
    private fun entries(): List<String> = rule.onAllNodes(hasClickAction() and !isStatus and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
        .sortedWith(compareBy({ it.positionInRoot.y }, { it.positionInRoot.x }))
        .map { it.config[SemanticsProperties.Text].first().text }

    @Test
    fun a_team_phone_has_its_tiles_with_the_most_used_first() {
        show(team)
        assertEquals(listOf("Kim", "Code", "Guest mode", "Beacons and network", "Leave event", "This phone", "Help and app"), entries())
    }

    @Test
    fun a_guest_asked_for_a_number_has_that_tile_before_the_code() {
        show(guestWithNumber)
        assertEquals(listOf("Your name", "Wristband number", "Code", "Leave event", "This phone", "Help and app"), entries())
    }

    @Test
    fun a_guest_with_a_kept_team_code_goes_back_to_the_team_first() {
        show(guestWithNumber.copy(canSwitchToTeam = true))
        assertEquals(listOf("Your name", "Back to team mode", "Wristband number", "Code", "Leave event", "This phone", "Help and app"), entries())
    }

    @Test
    fun a_guest_without_a_number_to_give_has_the_code_alone() {
        show(guest)
        assertEquals(listOf("Your name", "Code", "Leave event", "This phone", "Help and app"), entries())
    }

    @Test
    fun without_an_event_one_can_be_organized_or_this_phone_made_a_beacon() {
        show(SettingsUi())

        rule.onNodeWithText("Event").assertExists()
        assertEquals(listOf("Your name", "Organize an event", "Make this phone a beacon", "This phone", "Help and app"), entries())
        tap("Organize an event")
        tap("Make this phone a beacon")
        assertEquals(listOf("organize", "beacon"), calls)
    }

    @Test
    fun the_heading_names_the_event_until_when_and_its_help_point() {
        show(team)

        val until = dateAndTime(Instant.ofEpochMilli(party.expiresAtMillis).atZone(java.time.ZoneId.systemDefault()))
        rule.onNodeWithText("Current event · Kellerparty").assertExists()
        rule.onNodeWithText("Until $until · Help point: Bar").assertExists()
    }

    @Test
    fun without_a_help_point_the_heading_says_nothing_about_one() {
        show(team.copy(info = party.copy(helpPoint = null)))

        rule.onNodeWithText("Until ", substring = true).assertExists()
        rule.onNodeWithText("Help point", substring = true).assertDoesNotExist()
    }

    @Test
    fun the_name_card_shows_name_and_pronouns_and_edits_them() {
        show(team)

        rule.onNode(hasText("Kim") and hasText("they/them")).assertExists()
        tap("Kim")
        assertEquals(listOf("edit profile"), calls)
    }

    private fun status(text: String) = rule.onNode(hasText(text) and isStatus)

    private val name get() = rule.onNodeWithText("Kim", useUnmergedTree = true).getUnclippedBoundsInRoot()

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun a_team_member_switches_between_free_and_busy_beside_the_name() {
        show(team)

        status("Free").assertIsSelected()
        status("Busy").assertIsNotSelected()
        val free = status("Free").getUnclippedBoundsInRoot()
        assertTrue("beside the name $name: $free", free.left > name.right && free.top < name.bottom)
        status("Busy").performClick()
        assertEquals(listOf("busy true"), calls)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun what_the_status_means_stands_below_it_and_moves_nothing() {
        fontScale = 1.5f
        show(team)
        rule.onNodeWithText("Rings for new alerts.").assertExists()
        rule.onNodeWithText("Rings only if nobody responds.").assertDoesNotExist()
        val whileFree = rule.onNodeWithText("Code").getUnclippedBoundsInRoot()

        shown = team.copy(status = MemberChoice(busy = true))
        rule.waitForIdle()

        status("Busy").assertIsSelected()
        rule.onNodeWithText("Rings only if nobody responds.").assertExists()
        rule.onNodeWithText("Rings for new alerts.").assertDoesNotExist()
        assertEquals(whileFree, rule.onNodeWithText("Code").getUnclippedBoundsInRoot())
    }

    @Test
    fun before_the_team_session_runs_the_status_keeps_its_place_and_cannot_be_changed() {
        show(team.copy(status = MemberChoice(busy = null)))
        val sides = listOf("Free", "Busy")
        sides.forEach { status(it).assertIsNotSelected().assertIsNotEnabled().performClick() }
        assertEquals(emptyList<String>(), calls)
        val before = (sides.map(::status) + rule.onNodeWithText("Code")).map { it.getUnclippedBoundsInRoot() }

        shown = team
        rule.waitForIdle()

        assertEquals(before, (sides.map(::status) + rule.onNodeWithText("Code")).map { it.getUnclippedBoundsInRoot() })
    }

    @Test
    fun guests_have_no_status_also_in_guest_mode() {
        show(guest)
        rule.onAllNodes(isStatus).assertCountEquals(0)
        shown = guest.copy(canSwitchToTeam = true)
        rule.waitForIdle()
        rule.onAllNodes(isStatus).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun with_a_long_name_and_large_text_the_status_moves_below_the_name() {
        fontScale = 1.5f
        show(team.copy(profile = UserProfile("Maximiliane-Victoria", "they/them")))

        val pronouns = rule.onNodeWithText("they/them", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(status("Free").getUnclippedBoundsInRoot().top >= pronouns.bottom)
        assertAllInReach()
    }

    @Test
    fun without_a_name_the_card_says_what_it_is_for() {
        show(guest)
        rule.onNode(hasText("Your name") and hasText("Not set. Used for team reports.")).assertExists()
    }

    @Test
    fun the_code_is_shared_on_a_team_phone() {
        show(team)
        rule.onNode(hasText("Code") and hasText("Share with guests or the team")).assertExists()
        tap("Code")
        tap("Beacons and network")
        assertEquals(listOf("codes", "network"), calls)
    }

    @Test
    fun the_code_is_scanned_on_a_guest_phone() {
        show(guest)
        rule.onNode(hasText("Code") and hasText("Scan a code")).assertExists()
        tap("Code")
        assertEquals(listOf("scan"), calls)
    }

    @Test
    fun a_guest_can_give_the_wristband_number_for_tonight_ahead() {
        show(guestWithNumber)
        rule.onNodeWithText("Not given yet").performScrollTo().performClick()
        rule.onNodeWithText("Wristband number (optional)").performTextInput("17")
        rule.onNodeWithText("Save").performClick()
        assertEquals(listOf("wrist 17"), calls)
    }

    @Test
    fun a_saved_number_is_shown_on_its_tile() {
        show(guestWithNumber.copy(wristNumber = "17"))
        rule.onNode(hasText("Wristband number") and hasText("17")).assertExists()
    }

    @Test
    fun a_team_member_leaves_after_confirming() {
        show(team)
        tap("Leave event")
        assertEquals(emptyList<String>(), calls)
        rule.onNodeWithText("stops ringing", substring = true).assertExists()
        rule.onNodeWithText("Leave").performClick()
        assertEquals(listOf("leave"), calls)
    }

    @Test
    fun a_guest_is_told_what_leaving_means() {
        show(guest)
        tap("Leave event")
        rule.onNodeWithText("can no longer alert the team", substring = true).assertExists()
    }

    @Test
    fun team_phones_can_switch_to_guest_mode_after_confirming() {
        show(team)
        tap("Guest mode")
        assertEquals(emptyList<String>(), calls)
        rule.onNodeWithText("The team code stays", substring = true).assertExists()
        rule.onNodeWithText("Switch").performClick()
        assertEquals(listOf("guest mode"), calls)
    }

    @Test
    fun a_phone_in_guest_mode_can_switch_back_and_is_warned_that_leaving_forgets_the_team_code() {
        show(guest.copy(canSwitchToTeam = true))
        tap("Back to team mode")
        assertEquals(listOf("team mode"), calls)
        tap("Leave event")
        rule.onNodeWithText("Scan the team code to join again", substring = true).assertExists()
    }

    @Test
    fun this_phone_and_help_and_app_open_their_pages() {
        show(team)
        tap("This phone")
        tap("Help and app")
        assertEquals(listOf("this phone", "help and app"), calls)
    }

    @Test
    fun a_team_phones_tiles_name_all_they_hold() {
        show(team)
        rule.onNodeWithText("Sound, battery, Wi-Fi, setup, language").assertExists()
        rule.onNodeWithText("Tour, history, about").assertExists()
    }

    @Test
    fun a_guests_tile_names_only_what_the_phone_offers() {
        show(guest)
        rule.onNodeWithText("Setup, language").assertExists()
    }

    @Test
    fun without_an_event_the_help_tile_names_no_history() {
        show(SettingsUi())
        rule.onNodeWithText("Tour, share the app, about").assertExists()
    }

    @Test
    @Config(qualifiers = "de")
    fun in_german_the_tiles_name_what_they_hold() {
        show(team)
        rule.onNodeWithText("Ton, Akku, WLAN, Einrichtung, Sprache").assertExists()
        rule.onNodeWithText("Tour, Verlauf, Info").assertExists()
    }

    /** Every text can be scrolled into full view and is laid out without a cut word, with normal and large text. */
    private fun assertAllInReach() {
        for (scale in listOf(1f, 1.5f)) {
            fontScale = scale
            rule.waitForIdle()
            val texts = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            assertTrue("the page has its texts", texts.fetchSemanticsNodes().size > 10)
            texts.fetchSemanticsNodes().forEach { node ->
                val layouts = mutableListOf<TextLayoutResult>()
                node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
                val layout = layouts.single()
                val text = layout.layoutInput.text.text
                assertTrue("'$text' has a cut word at $scale", layout.multiParagraph.intrinsics.minIntrinsicWidth <= layout.layoutInput.constraints.maxWidth)
                val shown = rule.onNode(SemanticsMatcher("is node ${node.id}") { it.id == node.id }, useUnmergedTree = true)
                if (text != "Profile" && text != "Profil") shown.performScrollTo()
                shown.assertIsDisplayed()
                assertTrue("'$text' is cut at $scale", shown.getBoundsInRoot().height >= shown.getUnclippedBoundsInRoot().height - 0.5.dp)
            }
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun upright_everything_is_in_reach() {
        show(team)
        assertAllInReach()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun held_sideways_everything_is_in_reach() {
        show(team)
        assertAllInReach()
    }

    @Test
    @Config(qualifiers = "de-w360dp-h640dp")
    fun in_german_upright_everything_is_in_reach() {
        show(guestWithNumber.copy(canSwitchToTeam = true))
        assertAllInReach()
    }

    @Test
    @Config(qualifiers = "de-w360dp-h640dp")
    fun in_german_the_team_members_status_is_whole_with_large_text() {
        show(team)
        assertAllInReach()
        status("Beschäftigt").assertExists()
    }

    @Test
    @Config(qualifiers = "de-w800dp-h360dp-land")
    fun in_german_held_sideways_everything_is_in_reach() {
        show(team)
        assertAllInReach()
    }
}
