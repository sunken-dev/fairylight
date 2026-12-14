package fairylight.sunken.dev.ui.team

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.ZoneId
import fairylight.core.event.EventInfo
import fairylight.core.team.NetworkDevice
import fairylight.core.team.TeamMessage.DeviceRole
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AssignBeaconScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val event = EventInfo(EventId(1), "Party", 0, 3_600_000, 1, listOf("Bar", "Garden", "Stage"))
    private val known = listOf(NetworkDevice(7, 7, DeviceRole.ANCHOR, ZoneId(0), null, 0, 0, emptyList()))

    @Test
    fun a_scanned_beacon_gets_the_picked_zone() {
        val assigned = mutableListOf<Pair<Long, ZoneId>>()
        rule.setContent { FairylightTheme { AssignBeaconScreen(event, known, onAssign = { id, z -> assigned += id to z }, onBack = {}, scanned = 7L) } }
        rule.onNodeWithText("It is in Bar now", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Stage").performClick()
        rule.onNodeWithText("Assign zone").performClick()
        assertEquals(listOf(7L to ZoneId(2)), assigned)
    }

    @Test
    fun nothing_is_sent_before_a_zone_is_picked_and_a_new_beacon_can_be_scanned() {
        rule.setContent { FairylightTheme { AssignBeaconScreen(event, emptyList(), onAssign = { _, _ -> }, onBack = {}, scanned = 9L) } }
        rule.onNodeWithText("It has not reported yet", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Assign zone").assertIsNotEnabled()
        rule.onNodeWithText("Scan another beacon").performScrollTo().assertIsDisplayed()
    }
}
