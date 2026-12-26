package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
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
import org.robolectric.annotation.Config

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

    private fun places() = zones.map { rule.onNodeWithText(it).getUnclippedBoundsInRoot() }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun upright_every_zone_has_a_line_of_its_own() {
        rule.setContent { FairylightTheme { ZonePicker(zones, null, onSelect = {}) } }

        assertEquals("one below the other", 1, places().map { it.left to it.right }.distinct().size)
        places().zipWithNext { above, below -> assertTrue("$below below $above", below.top >= above.bottom) }
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun held_sideways_three_zones_share_a_line() {
        rule.setContent { FairylightTheme { ZonePicker(zones, null, onSelect = {}) } }

        assertEquals(listOf(3, 1), places().groupBy { it.top }.toSortedMap().values.map { it.size })
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun without_a_beacon_nearby_the_last_zone_is_marked() {
        rule.setContent { FairylightTheme { ZonePicker(zones, null, onSelect = {}, last = 1) } }

        rule.onNode(hasText("Garten") and hasText("Last zone")).assertExists()
        rule.onAllNodesWithText("Last zone").assertCountEquals(1)
        rule.onNodeWithText("Beacon nearby").assertDoesNotExist()
    }

    @Test
    fun with_a_beacon_nearby_only_its_zone_is_marked() {
        rule.setContent { FairylightTheme { ZonePicker(zones, null, onSelect = {}, last = 1, near = 3) } }

        rule.onNode(hasText("Hauptraum Nord") and hasText("Beacon nearby")).assertExists()
        rule.onAllNodesWithText("Beacon nearby").assertCountEquals(1)
        rule.onNodeWithText("Last zone").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun held_sideways_the_mark_is_a_symbol_that_is_read_out() {
        rule.setContent { FairylightTheme { ZonePicker(zones, null, onSelect = {}, last = 1) } }

        rule.onNode(hasText("Garten") and hasContentDescription("Last zone")).assertExists()
        rule.onNodeWithText("Last zone").assertDoesNotExist()
    }
}
