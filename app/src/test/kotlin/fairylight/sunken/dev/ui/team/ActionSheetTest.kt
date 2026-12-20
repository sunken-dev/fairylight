package fairylight.sunken.dev.ui.team

import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The full-screen sheets of the team home with the keyboard up in a short window. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1100dp-h485dp-land")
class ActionSheetTest {
    @get:Rule
    val rule = createComposeRule()

    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Kellerparty", 0, 3_600_000, 2, listOf("Bar", "Garden")))

    private fun showTeamHome(fontScale: Float) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FairylightTheme {
                    TeamHomeScreen(team = team, deviceSecure = true, ui = TeamUi.EMPTY, actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
                }
            }
        }
    }

    private fun tab(label: String) = rule.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    /**
     * Gives the topmost window (the sheet) a status bar, a navigation bar and a keyboard [keyboard] dp tall,
     * as a phone held sideways does; Robolectric draws none of them. The keyboard rises in steps, as it slides in.
     */
    private fun raiseKeyboard(keyboard: Int, statusBar: Int = 30, navigationBar: Int = 24) {
        listOf(0, keyboard / 4, keyboard / 2, keyboard * 3 / 4, keyboard).forEach { height ->
            rule.runOnIdle {
                val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
                @Suppress("UNCHECKED_CAST")
                val windows = global.javaClass.getDeclaredField("mViews").apply { isAccessible = true }.get(global) as List<View>
                val density = windows.last().resources.displayMetrics.density
                val insets = WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (statusBar * density).toInt(), 0, 0))
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (navigationBar * density).toInt()))
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (height * density).toInt()))
                    .setVisible(WindowInsetsCompat.Type.ime(), height > 0)
                    .build()
                ViewCompat.dispatchApplyWindowInsets(windows.last(), insets)
            }
            rule.waitForIdle()
        }
    }

    /** The focused field and its [label] lie in full between the sheet's title bar and its Send bar. */
    private fun assertFocusedFieldInFull(label: String) {
        val inSheet = hasAnyAncestor(isDialog())
        val room = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and inSheet).getBoundsInRoot()
        val field = rule.onNode(isFocused()).getUnclippedBoundsInRoot()
        val shownLabel = rule.onNode(hasText(label) and inSheet, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("label $shownLabel and field $field within $room", shownLabel.top >= room.top && field.top >= room.top && field.bottom <= room.bottom)
    }

    /** The keyboard of a phone held sideways (Pixel 7 Pro, 1100 x 485 dp): it leaves 221 dp above it. */
    private val sidewaysKeyboard = 264

    private fun missingPersonWithKeyboard(fontScale: Float) {
        showTeamHome(fontScale)
        tab("People").performClick()
        rule.onNodeWithText("Report a missing person").performScrollTo().performClick()
        rule.waitForIdle()
        raiseKeyboard(sidewaysKeyboard)
        assertFocusedFieldInFull("Who? Name, number or looks")
    }

    private fun reportSomeoneWithKeyboard(fontScale: Float) {
        showTeamHome(fontScale)
        rule.onNodeWithText("Report").performClick()
        rule.onNode(hasSetTextAction() and hasText("Wristband number")).performClick()
        rule.waitForIdle()
        raiseKeyboard(sidewaysKeyboard)
        assertFocusedFieldInFull("Wristband number")
    }

    @Test
    fun reporting_a_missing_person_with_the_keyboard_up_shows_the_field_and_its_label_in_full() = missingPersonWithKeyboard(0.85f)

    @Test
    fun the_second_field_tapped_with_the_keyboard_up_shows_in_full_too() {
        missingPersonWithKeyboard(0.85f)

        rule.onNode(androidx.compose.ui.test.hasSetTextAction() and hasText("Short note (optional)")).performClick()
        rule.waitForIdle()

        assertFocusedFieldInFull("Short note (optional)")
    }

    @Test
    fun reporting_a_missing_person_with_the_keyboard_up_and_large_text_shows_the_field_and_its_label_in_full() = missingPersonWithKeyboard(1.5f)

    @Test
    fun reporting_a_missing_person_with_the_keyboard_up_and_normal_text_shows_the_field_and_its_label_in_full() = missingPersonWithKeyboard(1f)

    @Test
    fun reporting_someone_with_the_keyboard_up_shows_the_field_and_its_label_in_full() = reportSomeoneWithKeyboard(0.85f)

    @Test
    fun reporting_someone_with_the_keyboard_up_and_normal_text_shows_the_field_and_its_label_in_full() = reportSomeoneWithKeyboard(1f)

    /** A Pixel 7 Pro held sideways: its keyboard leaves room for little more than the title bar and one field. */
    @Test
    @Config(qualifiers = "w914dp-h411dp-land-xxhdpi")
    fun reporting_someone_held_sideways_opens_no_keyboard_and_every_field_and_send_can_be_reached_with_it_up() {
        showTeamHome(1f)
        rule.onNodeWithText("Report").performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and isFocused()).assertDoesNotExist()

        rule.onNode(hasSetTextAction() and hasText("Wristband number")).performClick()
        raiseKeyboard(keyboard = 220, statusBar = 24, navigationBar = 16)

        val inSheet = hasAnyAncestor(isDialog())
        val room = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and inSheet).getBoundsInRoot()
        listOf(
            hasSetTextAction() and hasText("Wristband number"),
            hasText("Garden") and inSheet,
            hasSetTextAction() and hasText("Anything else? (optional)"),
            hasText("Send") and hasClickAction() and inSheet,
        ).forEach { matcher ->
            val node = rule.onNode(matcher).performScrollTo().getUnclippedBoundsInRoot()
            assertTrue("$node within $room", node.top >= room.top && node.bottom <= room.bottom)
        }
    }
}
