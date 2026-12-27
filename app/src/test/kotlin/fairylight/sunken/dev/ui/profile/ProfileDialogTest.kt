package fairylight.sunken.dev.ui.profile

import android.graphics.Insets
import android.view.WindowInsets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.profile.UserProfile
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(AndroidJUnit4::class)
class ProfileDialogTest {
    @get:Rule
    val rule = createComposeRule()

    private var saved: UserProfile? = null

    private fun show(initial: UserProfile? = null) = rule.setContent {
        FairylightTheme { ProfileDialog(initial = initial, onSave = { saved = it }, onDismiss = null) }
    }

    @Test
    fun saves_name_with_pronouns_and_has_no_line_under_the_name() {
        show()
        rule.onNodeWithText("real name", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onNodeWithText("Name or nickname").performTextInput("Kim")
        rule.onNodeWithText("they/them").performScrollTo().performClick()
        rule.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(UserProfile("Kim", "they/them"), saved)
    }

    @Test
    fun pronouns_are_optional_and_can_be_typed() {
        show(UserProfile("Kim", null))
        rule.onNodeWithText("other").performScrollTo().performClick()
        rule.onNodeWithText("Your pronouns").performTextInput("xe/xem")
        rule.onNodeWithText("Save").performClick()
        assertEquals(UserProfile("Kim", "xe/xem"), saved)
    }

    @Test
    fun a_name_takes_only_name_characters_and_at_most_15() {
        show()
        rule.onNodeWithText("Name or nickname").performTextInput("K_im 🎤Annabell-Sophie")
        rule.onNodeWithText("Save").performClick()

        assertEquals(UserProfile("Kim Annabell-So", null), saved)
    }

    @Test
    fun own_pronouns_have_at_most_10_characters() {
        show(UserProfile("Kim", null))
        rule.onNodeWithText("other").performScrollTo().performClick()
        rule.onNodeWithText("Your pronouns").performTextInput("they/them/theirs")
        rule.onNodeWithText("Save").performClick()

        assertEquals(UserProfile("Kim", "they/them/"), saved)
    }

    @Test
    fun any_is_short_to_pick_and_spelled_out_for_the_team() {
        show(UserProfile("Kim", null))
        rule.onNodeWithText("none").assertIsSelected()
        rule.onNodeWithText("any").performScrollTo().performClick()
        rule.onNodeWithText("Save").performClick()

        assertEquals(UserProfile("Kim", "any pronouns"), saved)
    }

    @Test
    @Config(qualifiers = "de")
    fun in_german_none_and_any_are_keine_and_alle() {
        show(UserProfile("Kim", "alle Pronomen"))

        rule.onNodeWithText("keine").assertExists()
        rule.onNodeWithText("alle").assertIsSelected()
    }

    /** The choices as rows from top to bottom, each from the start to the end. */
    private fun rows(vararg choices: String): List<List<String>> = choices.map { it to rule.onNodeWithText(it).getUnclippedBoundsInRoot() }
        .groupBy { (_, bounds) -> bounds.top }.toSortedMap().values.map { row -> row.sortedBy { (_, bounds) -> bounds.left }.map { it.first } }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun upright_none_any_and_other_are_on_the_left_and_the_pronouns_on_the_right() {
        show()

        assertEquals(
            listOf(listOf("none", "she/her"), listOf("any", "he/him"), listOf("other", "they/them")),
            rows("none", "any", "other", "she/her", "he/him", "they/them"),
        )
    }

    @Test
    @Config(qualifiers = "de-w914dp-h411dp-land")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun held_sideways_the_pronouns_are_above_none_any_and_other() {
        show()

        assertEquals(
            listOf(listOf("sie/ihr", "er/ihm", "they/them"), listOf("keine", "alle", "andere")),
            rows("keine", "alle", "andere", "sie/ihr", "er/ihm", "they/them"),
        )
    }

    @Test
    fun a_stored_name_that_is_too_long_opens_shortened_and_can_be_saved() {
        show(UserProfile("Maximiliane-Victoria", null))

        rule.onNodeWithText("Maximiliane-Vic").assertExists()
        rule.onNodeWithText("Save").assertIsEnabled()
    }

    @Test
    fun the_pronouns_to_pick_are_in_regular_weight_and_smaller_than_button_text() {
        show()
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("they/them", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)

        val style = layouts.single().layoutInput.style
        assertEquals(FontWeight.Normal, style.fontWeight)
        assertEquals(13.sp, style.fontSize)
    }

    @Test
    @Config(qualifiers = "de-w891dp-h350dp-land")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun held_sideways_with_large_text_the_label_of_the_name_stays_on_one_line() {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                FairylightTheme { ProfileDialog(initial = UserProfile("Kim", null), onSave = {}, onDismiss = {}) }
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("Name oder Spitzname", useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)

        assertEquals(1, layouts.single().lineCount)
    }

    /** The room a Pixel 7 Pro held sideways has between its system bars: the dialog opens without the keyboard and shows the field, every choice and Save at once. */
    @Test
    @Config(qualifiers = "w891dp-h350dp-land-xxhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun held_sideways_it_opens_without_the_keyboard_and_shows_every_choice_and_save() {
        rule.setContent { FairylightTheme { ProfileDialog(initial = UserProfile("Kim", null), onSave = {}, onDismiss = {}) } }
        rule.waitForIdle()

        rule.onNode(hasSetTextAction() and isFocused()).assertDoesNotExist()
        val inDialog = hasAnyAncestor(isDialog())
        val room = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and inDialog).getUnclippedBoundsInRoot()
        val shown = listOf("Name or nickname", "none", "she/her", "he/him", "they/them", "any", "other")
        shown.forEach { label ->
            val node = rule.onNode(hasText(label) and inDialog).getUnclippedBoundsInRoot()
            assertTrue("$label: $node within $room", node.top >= room.top && node.bottom <= room.bottom)
        }
        val save = rule.onNodeWithText("Save").getUnclippedBoundsInRoot()
        assertTrue("Save: $save below $room", save.top >= room.bottom)
    }

    /** Lets the dialog's window know of a keyboard [height] pixels high. */
    private fun openKeyboard(height: Int) {
        val decor = ShadowDialog.getLatestDialog().window!!.decorView
        rule.runOnUiThread {
            decor.dispatchApplyWindowInsets(
                WindowInsets.Builder().setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, height)).setVisible(WindowInsets.Type.ime(), true).build(),
            )
        }
        rule.waitForIdle()
    }

    private fun assertBetween(label: String, top: Float, bottom: Float) {
        val bounds = rule.onNodeWithText(label).getBoundsInRoot()
        val whole = rule.onNodeWithText(label).getUnclippedBoundsInRoot()
        assertEquals("$label is cut", whole, bounds)
        assertTrue("$label at $bounds between $top and $bottom", bounds.top.value >= top && bounds.bottom.value <= bottom)
    }

    /** Android would otherwise move the whole window to show the field, and again with every key. */
    @Test
    @Config(qualifiers = "w360dp-h640dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun on_a_small_screen_the_field_for_own_pronouns_and_save_stay_above_the_keyboard() {
        show(UserProfile("Kim", "xe/xem"))

        openKeyboard(300)

        rule.onNodeWithText("Your pronouns").performScrollTo()
        assertBetween("Your pronouns", 0f, 340f)
        assertBetween("Save", 0f, 340f)
        rule.onNodeWithText("Your name").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun held_sideways_the_title_and_the_buttons_make_room_for_typing() {
        show(UserProfile("Kim", "xe/xem"))
        rule.onNodeWithText("Your pronouns").performClick()

        openKeyboard(290)

        rule.onNodeWithText("Your name").assertDoesNotExist()
        rule.onNodeWithText("Your pronouns").assertIsFocused().performScrollTo()
        assertBetween("Your pronouns", 0f, 121f)
        rule.onNodeWithText("Save").performScrollTo()
        assertBetween("Save", 0f, 121f)
        rule.onNodeWithText("Save").performClick()
        assertEquals(UserProfile("Kim", "xe/xem"), saved)
    }
}
