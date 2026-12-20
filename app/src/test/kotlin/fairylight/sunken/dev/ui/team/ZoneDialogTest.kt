package fairylight.sunken.dev.ui.team

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The zone dialogs (Where are you now?, Where does this phone stay?) on a Pixel 7 Pro. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Real text measurement: pills take their real width.
class ZoneDialogTest {
    @get:Rule
    val rule = createComposeRule()

    private val zones = listOf("Hauptraum", "Garten", "Bühne", "Tanzfläche", "Bar", "Eingang", "Chill-out-Bereich", "Toiletten")

    private fun show(fontScale: Float, onSelect: (Int) -> Unit = {}) {
        RuntimeEnvironment.setFontScale(fontScale)
        rule.setContent {
            FairylightTheme {
                ZoneDialog("Where does this phone stay?", zones, null, onSelect = onSelect, onDismiss = {}, explanation = "Leave this phone plugged in at one spot.")
            }
        }
    }

    /** Every zone pill lies in full inside the dialog's visible list, without scrolling. */
    private fun assertAllPillsInFull() {
        val inDialog = hasAnyAncestor(isDialog())
        val room = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and inDialog).getUnclippedBoundsInRoot()
        zones.forEach { zone ->
            val pill = rule.onNode(hasText(zone) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).getUnclippedBoundsInRoot()
            assertTrue("$zone: $pill within $room", pill.top >= room.top && pill.bottom <= room.bottom && pill.left >= room.left && pill.right <= room.right)
        }
    }

    @Test
    @Config(qualifiers = "w914dp-h411dp-land-xxhdpi")
    fun held_sideways_with_large_text_the_dialog_is_wide_so_the_zones_need_two_rows_and_show_in_full() {
        show(fontScale = 1.3f)
        val tops = zones.map { rule.onNode(hasText(it) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).getUnclippedBoundsInRoot().top }
        assertEquals("rows of pills", 2, tops.distinct().size)
        assertAllPillsInFull()
    }

    @Test
    @Config(qualifiers = "w411dp-h914dp-port-xxhdpi")
    fun upright_with_large_text_every_zone_shows_in_full() {
        show(fontScale = 1.3f)
        assertAllPillsInFull()
    }

    @Test
    fun a_tap_picks_that_zone() {
        var picked: Int? = null
        show(fontScale = 1f, onSelect = { picked = it })
        rule.onNodeWithText("Bühne").performClick()
        assertEquals(2, picked)
    }
}
