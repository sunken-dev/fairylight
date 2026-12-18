package fairylight.sunken.dev.ui.emoji

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class EmojiPickerSheetTest {
    @get:Rule
    val rule = createComposeRule()

    private val picked = mutableListOf<String>()

    /** Many smileys first, so the animals start far below. */
    private val catalog = EmojiCatalog(
        (1..300).map { EmojiEntry(0, "s$it", emptyList(), "smiley $it", "Smiley $it", listOf("smiley $it")) } + listOf(
            EmojiEntry(1, "👍", listOf("👍🏻", "👍🏽"), "thumbs up", "Daumen hoch", listOf("thumbs up", "daumen hoch")),
            EmojiEntry(2, "🦄", emptyList(), "unicorn", "Einhorn", listOf("unicorn", "einhorn")),
        ),
    )

    private fun show() = rule.setContent { FairylightTheme { EmojiPickerSheet(title = "Choose a reaction", onPick = { picked += it }, onDismiss = {}, catalog = catalog) } }

    private fun emoji(name: String) = rule.onNode(hasContentDescription(name) and hasClickAction())

    private val search get() = rule.onNode(hasSetTextAction())

    @Test
    fun the_picker_takes_about_half_the_screen() {
        show()

        val title = rule.onNodeWithText("Choose a reaction").getBoundsInRoot()

        assertTrue("title at ${title.top} of 891 dp", title.top > 891.dp * 0.4f)
    }

    @Test
    fun a_search_shows_the_matches_and_a_tap_picks_one() {
        show()

        search.performTextInput("einh")
        emoji("smiley 1").assertDoesNotExist()
        emoji("unicorn").performClick()

        assertEquals(listOf("🦄"), picked)
    }

    @Test
    fun a_search_without_matches_says_so() {
        show()

        search.performTextInput("zebra")

        rule.onNodeWithText("No emojis found").assertIsDisplayed()
    }

    @Test
    fun a_long_press_offers_the_skin_tones() {
        show()
        search.performTextInput("daumen")

        emoji("thumbs up").performTouchInput { longClick() }
        emoji("thumbs up: medium skin tone").performClick()

        assertEquals(listOf("👍🏽"), picked)
    }

    @Test
    fun the_group_row_jumps_to_a_group() {
        show()

        rule.onNode(hasContentDescription("Animals & nature") and hasClickAction()).performClick()

        emoji("unicorn").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "de")
    fun in_german_the_emojis_have_german_names() {
        show()

        search.performTextInput("unicorn")

        emoji("Einhorn").assertIsDisplayed()
    }
}
