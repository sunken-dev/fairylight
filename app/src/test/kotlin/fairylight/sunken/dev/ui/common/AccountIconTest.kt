package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

    @Test
    fun the_button_says_whether_a_team_member_is_free_or_busy() {
        rule.setContent {
            FairylightTheme {
                Row {
                    AccountButton("Kim", onClick = {}, busy = false)
                    AccountButton("Kim", onClick = {}, busy = true)
                }
            }
        }

        rule.onNodeWithContentDescription("Profile, free").assertExists()
        rule.onNodeWithContentDescription("Profile, busy").assertExists()
    }

    @Test
    @Config(qualifiers = "mdpi")
    fun a_green_dot_and_a_filled_circle_mean_free_a_purple_dot_and_an_outline_busy() {
        lateinit var colors: ColorScheme
        rule.setContent {
            FairylightTheme {
                colors = MaterialTheme.colorScheme
                Row(Modifier.background(colors.background)) {
                    AccountIcon("Kim", Modifier.testTag("free"), busy = false)
                    AccountIcon("Kim", Modifier.testTag("busy"), busy = true)
                    AccountIcon("Kim", Modifier.testTag("guest"))
                }
            }
        }
        // In the 32 dp icon: the middle of the dot, the circle beside the letter, and the circle's upper edge.
        fun at(tag: String) = rule.onNodeWithTag(tag).captureToImage().toPixelMap().let { listOf(it[25, 25], it[5, 16], it[16, 1]) }

        assertEquals(listOf(colors.tertiary, colors.primaryContainer, colors.primaryContainer), at("free"))
        assertEquals(listOf(colors.secondary, colors.background, colors.secondary), at("busy"))
        assertEquals(List(3) { colors.primaryContainer }, at("guest"))
        val sizes = listOf("free", "busy", "guest").map { rule.onNodeWithTag(it).getUnclippedBoundsInRoot().run { width to height } }
        assertEquals(1, sizes.distinct().size)
    }

    @Test
    @Config(qualifiers = "mdpi")
    fun a_gap_showing_the_backdrop_parts_the_dot_from_the_circle() {
        rule.setContent {
            FairylightTheme {
                Row(Modifier.background(Color.White)) {
                    AccountIcon("Kim", Modifier.testTag("free"), busy = false)
                    AccountIcon("Kim", Modifier.testTag("busy"), busy = true)
                }
            }
        }

        // Where the circle's edge runs past the dot, on either side.
        for (tag in listOf("free", "busy")) {
            val icon = rule.onNodeWithTag(tag).captureToImage().toPixelMap()
            for (gap in listOf(icon[22, 29], icon[29, 22])) assertTrue("$tag $gap", minOf(gap.red, gap.green, gap.blue) > 0.98f)
        }
    }

    @Test
    @Config(qualifiers = "xxhdpi")
    fun the_dot_leaves_wide_letters_whole() {
        val letters = listOf("K", "M", "Q", "R", "W")
        lateinit var colors: ColorScheme
        rule.setContent {
            FairylightTheme {
                colors = MaterialTheme.colorScheme
                Row {
                    for (letter in letters) {
                        AccountIcon(letter, Modifier.testTag("$letter plain"))
                        AccountIcon(letter, Modifier.testTag("$letter free"), busy = false)
                    }
                }
            }
        }

        for (letter in letters) {
            val free = pixels("$letter free")
            val cut = pixels("$letter plain").withIndex().count { (i, color) -> color == colors.onPrimaryContainer && free[i] != color }
            assertEquals("pixels cut from $letter", 0, cut)
        }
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

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun a_large_button_shows_the_whole_status_dot() {
        var free = Color.Unspecified
        rule.setContent {
            FairylightTheme {
                free = MaterialTheme.colorScheme.tertiary
                AccountButton("Kim", onClick = {}, busy = false, iconSize = 68.dp)
            }
        }

        val image = rule.onNodeWithTag(ACCOUNT_ICON, useUnmergedTree = true).captureToImage()
        // Towards the corner from the dot's middle, outside the round icon.
        val nearCorner = image.toPixelMap()[(image.width * 0.93f).toInt(), (image.height * 0.93f).toInt()]
        assertEquals(free, nearCorner)
    }
}
