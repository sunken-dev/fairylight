package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZonePickerTest {
    @get:Rule
    val rule = createComposeRule()

    private val zones = listOf("Hauptraum", "Garten", "Bühne", "Hauptraum Nord")

    @Test
    fun zone_names_stay_on_one_line_in_a_narrow_dialog() {
        rule.setContent { FairylightTheme { Box(Modifier.width(240.dp)) { ZonePicker(zones, null, onSelect = {}) } } }
        val height = rule.onNodeWithText("Hauptraum", useUnmergedTree = true).getUnclippedBoundsInRoot().let { it.bottom - it.top }
        val garten = rule.onNodeWithText("Garten", useUnmergedTree = true).getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertEquals("zone name wrapped", garten, height)
    }

    @Test
    fun a_tap_picks_that_zone_and_the_picked_one_is_selected() {
        var picked: Int? = null
        rule.setContent { FairylightTheme { ZonePicker(zones, 1, onSelect = { picked = it }) } }
        rule.onNodeWithText("Garten").assertIsSelected()
        rule.onNodeWithText("Bühne").performClick()
        assertEquals(2, picked)
    }
}
