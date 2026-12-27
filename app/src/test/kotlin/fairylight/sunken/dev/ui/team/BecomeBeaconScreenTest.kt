package fairylight.sunken.dev.ui.team

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.event.BeaconCode
import fairylight.sunken.dev.crypto.BeaconKeyring
import fairylight.sunken.dev.event.RefusalReason
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class BecomeBeaconScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(ui: BecomeBeaconUi) = rule.setContent {
        FairylightTheme {
            BecomeBeaconScreen(ui, BecomeBeaconActions(pickZone = { calls += "zone $it" }, confirmZone = { calls += "confirm" }, showCode = { calls += "code" }), onBack = {})
        }
    }

    @Test
    fun the_scanner_says_which_codes_fit_and_offers_this_phones_own() {
        show(BecomeBeaconUi.Scan())

        rule.onNodeWithText("Scan the code from a team member: their “Set up a beacon” code or the team code.").assertIsDisplayed()
        rule.onNodeWithText("Show this phone's code").assertIsDisplayed().performClick()
        assertEquals(listOf("code"), calls)
    }

    @Test
    fun the_scanner_says_why_a_guest_code_does_not_fit() {
        show(BecomeBeaconUi.Scan(BeaconProblem.GuestCode))

        rule.onNodeWithText("This is the guest code.", substring = true).assertIsDisplayed()
    }

    @Test
    fun after_the_team_code_the_zone_is_picked() {
        show(BecomeBeaconUi.PickZone("Party", listOf("Bar", "Stage")))

        rule.onNodeWithText("Make it a beacon").assertIsNotEnabled()
        rule.onNodeWithText("Stage").performClick()
        assertEquals(listOf("zone 1"), calls)
    }

    @Test
    fun a_beacon_that_could_not_be_saved_can_be_tried_again() {
        show(BecomeBeaconUi.PickZone("Party", listOf("Bar", "Stage"), zone = 1, BeaconProblem.Refused(RefusalReason.NOT_SAVED)))

        rule.onNodeWithText("could not be saved", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Make it a beacon").performClick()
        assertEquals(listOf("confirm"), calls)
    }

    private fun theOwnCodeIsShown() {
        show(BecomeBeaconUi.ShowCode(BeaconCode.encode(BeaconKeyring.newKeys().public)))

        rule.onNodeWithContentDescription("This phone's beacon code").assertIsDisplayed()
        rule.onNodeWithText("Keep this page open", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun the_own_code_is_shown_with_what_to_do() = theOwnCodeIsShown()

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun held_sideways_the_own_code_is_shown_with_what_to_do() = theOwnCodeIsShown()

    @Test
    fun a_phone_that_cannot_hear_the_team_says_so_above_its_code() {
        rule.setContent {
            FairylightTheme {
                BecomeBeaconScreen(BecomeBeaconUi.ShowCode(BeaconCode.encode(BeaconKeyring.newKeys().public)), BecomeBeaconActions(), onBack = {}, banner = { androidx.compose.material3.Text("Bluetooth is off") })
            }
        }

        rule.onNodeWithText("Bluetooth is off").assertIsDisplayed()
        rule.onNodeWithContentDescription("This phone's beacon code").assertIsDisplayed()
    }
}
