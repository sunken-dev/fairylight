package fairylight.sunken.dev.ui.emoji

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.StateRestorationTester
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

    /** Many smileys first, so the animals start far below, and enough animals to fill a screen. */
    private val catalog = EmojiCatalog(
        (1..300).map { EmojiEntry(0, "s$it", emptyList(), "smiley $it", "Smiley $it", listOf("smiley $it")) } + listOf(
            EmojiEntry(1, "👍", listOf("👍🏻", "👍🏽"), "thumbs up", "Daumen hoch", listOf("thumbs up", "daumen hoch")),
            EmojiEntry(2, "🦄", emptyList(), "unicorn", "Einhorn", listOf("unicorn", "einhorn")),
        ) + (1..100).map { EmojiEntry(2, "a$it", emptyList(), "animal $it", "Tier $it", listOf("animal $it")) },
    )

    private var dismissed = 0

    private fun show() = rule.setContent { FairylightTheme { EmojiPickerSheet(title = "Choose a reaction", onPick = { picked += it }, onDismiss = { dismissed++ }, catalog = catalog) } }

    private val announced = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

    private fun emoji(name: String) = rule.onNode(hasContentDescription(name) and hasClickAction())

    private val search get() = rule.onNode(hasSetTextAction())

    @Test
    fun the_picker_takes_about_half_the_screen() {
        show()

        val title = rule.onNodeWithText("Choose a reaction").getBoundsInRoot()

        assertTrue("title at ${title.top} of 891 dp", title.top > 891.dp * 0.4f)
    }

    @Test
    fun picking_reacts_at_once_and_slides_the_sheet_away_before_closing_it() {
        show()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false

        emoji("smiley 1").performClick()
        val atOnce = picked.toList() to dismissed
        rule.mainClock.advanceTimeBy(2_000)

        assertEquals(listOf("s1") to 0, atOnce)
        assertEquals(listOf("s1") to 1, picked.toList() to dismissed)
    }

    @Test
    fun a_second_tap_while_the_sheet_slides_away_picks_nothing() {
        show()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false

        emoji("smiley 1").performClick()
        emoji("smiley 2").performClick()

        assertEquals(listOf("s1"), picked)
    }

    @Test
    fun searching_makes_room_for_the_results() {
        show()

        search.performClick()
        rule.waitForIdle()

        val title = rule.onNodeWithText("Choose a reaction").getBoundsInRoot()
        assertTrue("title at ${title.top} of 891 dp", title.top < 891.dp * 0.25f)
    }

    @Test
    fun tapping_the_search_again_grows_a_sheet_dragged_back_to_half() {
        show()
        search.performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Choose a reaction").performTouchInput { swipeDown(startY = centerY, endY = centerY + 891.dp.toPx() * 0.4f) }
        rule.waitForIdle()
        val dragged = rule.onNodeWithText("Choose a reaction").getBoundsInRoot().top

        search.performClick()
        rule.waitForIdle()

        assertTrue("dragged to ${dragged}", dragged > 891.dp * 0.3f)
        assertTrue(rule.onNodeWithText("Choose a reaction").getBoundsInRoot().top < 891.dp * 0.25f)
    }

    @Test
    fun the_search_still_grows_the_sheet_after_a_growth_was_interrupted() {
        show()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        search.performClick()
        rule.mainClock.advanceTimeByFrame()
        // Interrupted by dragging the sheet back down while it grows.
        rule.onNodeWithText("Choose a reaction").performTouchInput { swipeDown(startY = centerY, endY = centerY + 891.dp.toPx() * 0.4f) }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        search.performClick()
        rule.waitForIdle()

        assertTrue(rule.onNodeWithText("Choose a reaction").getBoundsInRoot().top < 891.dp * 0.25f)
    }

    @Test
    fun each_search_starts_at_its_best_match_wherever_the_grid_was() {
        show()
        rule.onNode(hasContentDescription("Animals & nature") and hasClickAction()).performClick()

        search.performTextInput("smiley")

        emoji("smiley 1").assertIsDisplayed()
    }

    @Test
    fun turning_the_phone_while_the_picker_is_half_open_keeps_it_open() {
        val restore = StateRestorationTester(rule)
        // Not state: like a turn of the phone, the new size only counts once the screen is rebuilt.
        var height = 891
        restore.setContent {
            val real = LocalWindowInfo.current
            val density = LocalDensity.current
            val window = object : WindowInfo {
                override val isWindowFocused get() = real.isWindowFocused
                override val containerSize get() = with(density) { IntSize(real.containerSize.width, height.dp.roundToPx()) }
            }
            CompositionLocalProvider(LocalWindowInfo provides window) {
                FairylightTheme { EmojiPickerSheet(title = "Choose a reaction", onPick = { picked += it }, onDismiss = { dismissed++ }, catalog = catalog) }
            }
        }
        rule.waitForIdle()

        height = 360
        restore.emulateSavedInstanceStateRestore()

        rule.onNodeWithText("Choose a reaction").assertExists()
    }

    @Test
    @Config(qualifiers = "w1052dp-h485dp-land")
    fun held_sideways_with_a_small_display_size_the_picker_still_opens_tall_enough() {
        show()

        emoji("smiley 20").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun held_sideways_the_picker_opens_tall_enough_to_show_emojis() {
        show()

        emoji("smiley 1").assertIsDisplayed()
    }

    @Test
    fun the_search_is_cleared_with_one_tap() {
        show()
        search.performTextInput("einh")

        rule.onNode(hasContentDescription("Clear search") and hasClickAction()).performClick()

        search.assert(hasText("einh").not())
        rule.onNode(hasContentDescription("Animals & nature") and hasClickAction()).assertIsDisplayed()
    }

    @Test
    fun the_number_of_matches_is_announced() {
        show()

        search.performTextInput("einh")
        rule.onNode(hasContentDescription("1 emoji") and announced).assertExists()
        search.performTextInput("zzz")
        rule.onNode(hasContentDescription("No emojis found") and announced).assertExists()
        // Said once: the text on show is not read a second time.
        rule.onAllNodes(hasText("No emojis found")).assertCountEquals(0)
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

        rule.onNode(hasContentDescription("No emojis found") and announced).assertExists()
        emoji("smiley 1").assertDoesNotExist()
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
    fun the_group_row_marks_where_the_grid_is() {
        show()
        val group = { name: String -> rule.onNode(hasContentDescription(name) and hasClickAction()) }
        group("Smileys & emotions").assertIsSelected()

        group("Animals & nature").performClick()

        group("Animals & nature").assertIsSelected()
        group("Smileys & emotions").assertIsNotSelected()
    }

    @Test
    fun the_group_heading_stays_on_top_while_its_emojis_scroll() {
        show()

        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(150)

        rule.onNodeWithText("Smileys & emotions").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "de")
    fun in_german_the_emojis_have_german_names() {
        show()

        search.performTextInput("unicorn")

        emoji("Einhorn").assertIsDisplayed()
    }
}
