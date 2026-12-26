package fairylight.sunken.dev.ui.team

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.ZoneId
import fairylight.core.event.BeaconCode
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.crypto.TeamBeacons
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class SetUpBeaconScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val event = EventInfo(EventId(1), "Party", 0, 3_600_000, 1, List(20) { "Zone ${it + 1}" })
    private val calls = mutableListOf<String>()

    private fun show(zone: Int?, step: SetUpBeaconStep) = rule.setContent {
        FairylightTheme {
            SetUpBeaconScreen(
                SetUpBeaconUi(event, zone, step),
                SetUpBeaconActions(pickZone = { calls += "zone $it" }, showCode = { calls += "code" }, scan = { calls += "scan" }),
                onBack = { calls += "back" },
            )
        }
    }

    @Test
    fun the_zone_comes_first() {
        show(zone = null, SetUpBeaconStep.PickZone)

        rule.onNodeWithText("Show the code for a phone").assertIsNotEnabled()
        rule.onNodeWithText("Scan the code on a beacon").assertIsNotEnabled()
        rule.onNodeWithText("Zone 2").performClick()

        assertEquals(listOf("zone 1"), calls)
    }

    @Test
    fun with_many_zones_both_ways_stay_in_reach() {
        show(zone = 1, SetUpBeaconStep.PickZone)

        rule.onNodeWithText("Show the code for a phone").assertIsDisplayed().assertIsEnabled().performClick()
        rule.onNodeWithText("Scan the code on a beacon").assertIsDisplayed().performClick()

        assertEquals(listOf("code", "scan"), calls)
    }

    private fun theWholeCodeIsShown() {
        val code = BeaconCode.encodeSecret(TeamBeacons(EventKeys.newEvent(event)).newBeacon(ZoneId(1), atWall = 1))
        show(zone = 1, SetUpBeaconStep.ShowCode(1, code))

        val shown = rule.onNodeWithContentDescription("Code for the new beacon").assertIsDisplayed().getBoundsInRoot()
        val root = rule.onRoot().getBoundsInRoot()
        assertTrue("$shown in $root", shown.top >= root.top && shown.bottom <= root.bottom + 0.5.dp && shown.left >= root.left && shown.right <= root.right)
        rule.onNodeWithText("Make this phone a beacon", substring = true).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun the_code_and_what_to_do_with_it_are_shown() = theWholeCodeIsShown()

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun held_sideways_the_code_and_what_to_do_with_it_are_shown() = theWholeCodeIsShown()

    @Test
    fun after_the_scan_it_names_the_zone_it_waits_for() {
        show(zone = 4, SetUpBeaconStep.Waiting(1))

        rule.onNodeWithText("Waiting for the beacon in Zone 5").assertIsDisplayed()
    }
}
