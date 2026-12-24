package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AccountIconTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun the_initial_is_the_first_letter_in_capitals() {
        assertEquals("K", initialOf("kim"))
        assertEquals("K", initialOf(" Kim"))
        assertEquals("Ö", initialOf("özlem"))
    }

    @Test
    fun an_emoji_made_of_several_parts_stays_whole() {
        assertEquals("👩‍🎤", initialOf("👩‍🎤 Kim"))
    }

    @Test
    fun without_a_name_there_is_no_initial() {
        assertNull(initialOf(""))
        assertNull(initialOf("  "))
        assertNull(initialOf(null))
    }

    @Test
    fun the_button_leads_to_the_profile_and_is_large_enough_to_tap() {
        var taps = 0
        rule.setContent { FairylightTheme { AccountButton("Kim", onClick = { taps++ }) } }

        val button = rule.onNodeWithContentDescription("Profile")
        val touch = button.fetchSemanticsNode().touchBoundsInRoot
        val least = with(rule.density) { 48.dp.toPx() }
        assertTrue("$touch", touch.width >= least && touch.height >= least)
        button.performClick()

        assertEquals(1, taps)
        rule.onNodeWithText("K").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "de")
    fun in_german_the_button_is_called_profil() {
        rule.setContent { FairylightTheme { AccountButton(null, onClick = {}) } }

        rule.onNodeWithContentDescription("Profil").assertExists()
    }

    private fun pixels(tag: String) = rule.onNodeWithTag(tag).captureToImage().toPixelMap().let { map -> List(map.width * map.height) { map[it % map.width, it / map.width] } }

    @Test
    fun without_a_name_the_icon_shows_a_person_instead_of_a_letter() {
        rule.setContent {
            FairylightTheme {
                Row {
                    AccountIcon(null, Modifier.testTag("none"))
                    AccountIcon(" ", Modifier.testTag("blank"))
                    AccountIcon("Kim", Modifier.testTag("kim"))
                }
            }
        }

        assertTrue("something is drawn on the circle", pixels("none").distinct().size > 2)
        assertEquals(pixels("none"), pixels("blank"))
        assertFalse(pixels("none") == pixels("kim"))
    }
}
