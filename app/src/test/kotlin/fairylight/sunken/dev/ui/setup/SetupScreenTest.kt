package fairylight.sunken.dev.ui.setup

import android.graphics.Insets
import android.view.View
import android.view.WindowInsets
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.setup.guideSteps
import fairylight.sunken.dev.setup.VendorFamily
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class SetupScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    private val steps = guideSteps(36, VendorFamily.SAMSUNG)

    /** The guide on [current], with every step before it done unless [done] says otherwise. */
    private fun showStep(
        step: SetupStep,
        permanentlyDenied: Boolean = false,
        done: Set<SetupStep> = steps.takeWhile { it != step }.toSet(),
    ) {
        rule.setContent {
            FairylightTheme {
                SetupGuideContent(
                    steps = steps,
                    current = step,
                    done = done,
                    permissionsPermanentlyDenied = permanentlyDenied,
                    vendor = VendorFamily.SAMSUNG,
                    onPrimary = { calls += "primary" },
                    onOpenAppSettings = { calls += "appSettings" },
                    onOpenHelp = { calls += "help" },
                )
            }
        }
    }

    @Test
    fun opened_on_top_of_another_screen_it_has_a_back_arrow() {
        rule.setContent {
            FairylightTheme {
                SetupGuideContent(
                    steps = steps,
                    current = SetupStep.BLUETOOTH,
                    done = setOf(SetupStep.PERMISSIONS),
                    permissionsPermanentlyDenied = false,
                    vendor = VendorFamily.SAMSUNG,
                    onPrimary = {},
                    onOpenAppSettings = {},
                    onOpenHelp = {},
                    onBack = { calls += "back" },
                )
            }
        }

        rule.onNodeWithContentDescription("Back").performClick()

        assertEquals(listOf("back"), calls)
    }

    @Test
    fun permissions_step_asks_to_allow() {
        showStep(SetupStep.PERMISSIONS)
        rule.onNodeWithText("Allow").performClick()
        assertEquals(listOf("primary"), calls)
    }

    @Test
    fun permanently_denied_permissions_lead_to_app_settings() {
        showStep(SetupStep.PERMISSIONS, permanentlyDenied = true)
        rule.onNodeWithText("Open app settings").performClick()
        assertEquals(listOf("appSettings"), calls)
    }

    @Test
    fun bluetooth_step_has_one_action() {
        showStep(SetupStep.BLUETOOTH)
        rule.onNodeWithText("Turn on Bluetooth").performClick()
        assertEquals(listOf("primary"), calls)
    }

    @Test
    fun vendor_step_names_the_maker_setting() {
        showStep(SetupStep.VENDOR)
        rule.onNodeWithText("Samsung", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Still to do").assertIsDisplayed()
        rule.onNodeWithText("I changed it").performClick()
        assertEquals(listOf("primary"), calls)
    }

    @Test
    fun vendor_step_offers_the_app_settings_and_more_help() {
        showStep(SetupStep.VENDOR)
        rule.onNodeWithText("Open app settings").performScrollTo().performClick()
        rule.onNodeWithText("More help on dontkillmyapp.com").performScrollTo().performClick()
        assertEquals(listOf("appSettings", "help"), calls)
    }

    @Test
    fun the_pages_keep_their_size_when_swiping_away_from_the_makers_battery_setting() {
        showStep(SetupStep.VENDOR)
        val before = rule.onNodeWithTag(PAGES).getBoundsInRoot()

        swipeToEarlier()

        rule.onNodeWithText("Battery").assertIsDisplayed()
        rule.onNodeWithText("Open app settings").assertDoesNotExist()
        assertEquals(before, rule.onNodeWithTag(PAGES).getBoundsInRoot())
    }

    @Test
    fun ready_step_continues() {
        showStep(SetupStep.READY)
        rule.onNodeWithText("You're ready").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Continue").performClick()
        assertEquals(listOf("primary"), calls)
    }

    @Test
    fun opens_on_the_current_step_and_counts_only_the_steps_this_phone_shows() {
        showStep(SetupStep.BATTERY)
        rule.onNodeWithText("Battery").assertIsDisplayed()
        rule.onNodeWithText("Step 3 of 4").assertIsDisplayed()
        rule.onNodeWithText("Still to do").assertIsDisplayed()
    }

    @Test
    // A phone held sideways, less the status and navigation bars the test screen does not have.
    @org.robolectric.annotation.Config(qualifiers = "w891dp-h340dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts take their real room.
    fun held_sideways_each_step_shows_its_whole_text() {
        var current by mutableStateOf(steps.first())
        rule.setContent {
            FairylightTheme {
                SetupGuideContent(
                    steps = steps,
                    current = current,
                    done = steps.takeWhile { it != current }.toSet(),
                    permissionsPermanentlyDenied = false,
                    vendor = VendorFamily.SAMSUNG,
                    onPrimary = {},
                    onOpenAppSettings = {},
                    onOpenHelp = {},
                )
            }
        }
        val texts = mapOf(
            SetupStep.PERMISSIONS to R.string.setup_permissions_text,
            SetupStep.BLUETOOTH to R.string.setup_bluetooth_text,
            SetupStep.BATTERY to R.string.setup_battery_text,
            SetupStep.VENDOR to R.string.setup_vendor_text,
            SetupStep.READY to R.string.setup_ready_text,
        )
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

        val cutOff = steps.associateWith { step ->
            current = step
            rule.mainClock.advanceTimeBy(2_000)
            rule.waitForIdle()
            val pageBottom = rule.onNodeWithTag(PAGES).getBoundsInRoot().bottom
            val text = rule.onNode(hasText(context.getString(texts.getValue(step))) and isPlaced()).fetchSemanticsNode()
            with(rule.density) { (text.positionInRoot.y + text.size.height).toDp() } - pageBottom
        }.filterValues { it > 0.dp }

        assertEquals(emptyMap<SetupStep, androidx.compose.ui.unit.Dp>(), cutOff)
    }

    private fun isPlaced() = SemanticsMatcher("is placed") { it.layoutInfo.isPlaced }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-mdpi")
    fun held_sideways_the_step_count_keeps_clear_of_the_camera_like_the_title_bar() {
        lateinit var view: View
        rule.setContent {
            view = LocalView.current
            FairylightTheme {
                SetupGuideContent(steps, SetupStep.BLUETOOTH, emptySet(), false, VendorFamily.SAMSUNG, onPrimary = {}, onOpenAppSettings = {}, onOpenHelp = {}, onBack = {})
            }
        }
        val count = hasContentDescription("Step", substring = true)
        val before = rule.onNode(count).getBoundsInRoot().left
        val backBefore = rule.onNodeWithContentDescription("Back").getBoundsInRoot().left

        rule.runOnUiThread {
            view.rootView.dispatchApplyWindowInsets(WindowInsets.Builder().setInsets(WindowInsets.Type.displayCutout(), Insets.of(50, 0, 0, 0)).build())
        }
        rule.waitForIdle()

        assertEquals(50.dp, rule.onNodeWithContentDescription("Back").getBoundsInRoot().left - backBefore)
        assertEquals(50.dp, rule.onNode(count).getBoundsInRoot().left - before)
    }

    @Test
    fun once_ready_every_page_offers_continue() {
        showStep(SetupStep.READY)

        swipeToEarlier()

        rule.onNodeWithText("Go to step", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Continue").performClick()
        assertEquals(listOf("primary"), calls)
    }

    @Test
    fun you_are_ready_is_not_counted_as_a_step() {
        showStep(SetupStep.READY)
        rule.onNodeWithText("All steps done").assertIsDisplayed()

        swipeToEarlier()

        rule.onNodeWithText("Step 4 of 4").assertIsDisplayed()
    }

    @Test
    fun swiping_shows_earlier_steps_as_done_and_leads_back_to_the_current_one() {
        showStep(SetupStep.BATTERY)

        swipeToEarlier()

        rule.onNodeWithText("Bluetooth").assertIsDisplayed()
        rule.onNodeWithText("Step 2 of 4").assertIsDisplayed()
        rule.onNodeWithText("Done").assertIsDisplayed()
        rule.onNodeWithText("Turn on Bluetooth").assertDoesNotExist()
        rule.onNodeWithText("Go to step 3").performClick()
        rule.onNodeWithText("Battery").assertIsDisplayed()
        rule.onNodeWithText("Allow").performClick()
        assertEquals(listOf("primary"), calls)
    }

    @Test
    fun the_bottom_button_keeps_its_label_while_the_finger_is_still_down() {
        showStep(SetupStep.BATTERY)

        rule.onNodeWithTag(PAGES).performTouchInput {
            down(center)
            repeat(7) { moveBy(Offset(width / 10f, 0f)) }
        }
        rule.waitForIdle()

        rule.onNodeWithText("Allow").assertIsDisplayed()
        rule.onNodeWithText("Go to step 3").assertDoesNotExist()
        rule.onNodeWithTag(PAGES).performTouchInput { up() }
    }

    @Test
    fun later_steps_show_what_is_still_to_do_without_their_buttons() {
        showStep(SetupStep.PERMISSIONS, done = setOf(SetupStep.BLUETOOTH))

        swipeToLater()
        rule.onNodeWithText("Bluetooth").assertIsDisplayed()
        rule.onNodeWithText("Done").assertIsDisplayed()
        swipeToLater()
        rule.onNodeWithText("Battery").assertIsDisplayed()
        rule.onNodeWithText("Still to do").assertIsDisplayed()
        rule.onNodeWithText("Allow").assertDoesNotExist()
        rule.onNodeWithText("Go to step 1").assertIsDisplayed()
    }

    @Test
    fun the_ends_do_not_wrap_around_and_you_are_ready_shows_only_once_reached() {
        showStep(SetupStep.PERMISSIONS)
        swipeToEarlier()
        rule.onNodeWithText("Nearby devices").assertIsDisplayed()

        repeat(4) { swipeToLater() }
        rule.onNodeWithText("Your phone's battery setting").assertIsDisplayed()
        rule.onNodeWithText("You're ready").assertDoesNotExist()
    }

    @Test
    fun the_guide_follows_the_current_step_when_one_gets_done() {
        var current by mutableStateOf(SetupStep.BLUETOOTH)
        rule.setContent {
            FairylightTheme {
                SetupGuideContent(steps, current, steps.takeWhile { it != current }.toSet(), false, VendorFamily.SAMSUNG, {}, {}, {})
            }
        }
        swipeToEarlier()
        rule.onNodeWithText("Nearby devices").assertIsDisplayed()

        current = SetupStep.BATTERY

        rule.onNodeWithText("Battery").assertIsDisplayed()
        rule.onNodeWithText("Allow").assertIsDisplayed()
    }

    @Test
    fun screen_readers_turn_the_pages_from_the_step_count() {
        showStep(SetupStep.BLUETOOTH)

        customAction("Step 2 of 4", "Previous step")
        rule.onNodeWithText("Nearby devices").assertIsDisplayed()
        customAction("Step 1 of 4", "Next step")
        rule.onNodeWithText("Bluetooth").assertIsDisplayed()
    }

    @Test
    fun screen_readers_hear_the_step_they_turned_to() {
        showStep(SetupStep.BLUETOOTH)

        customAction("Step 2 of 4", "Previous step")

        rule.onNodeWithText("Step 1 of 4")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assert(hasContentDescription("Step 1 of 4, Nearby devices"))
    }

    @Test
    fun screen_readers_offer_no_page_past_either_end() {
        showStep(SetupStep.PERMISSIONS)
        rule.onNodeWithText("Step 1 of 4")
            .assert(SemanticsMatcher("only Next step") { node -> node.config[SemanticsActions.CustomActions].map { it.label } == listOf("Next step") })
    }

    private fun customAction(on: String, label: String) {
        val node = rule.onNodeWithText(on).fetchSemanticsNode()
        rule.runOnIdle { node.config[SemanticsActions.CustomActions].single { it.label == label }.action() }
        rule.waitForIdle()
    }

    private fun swipeToEarlier() {
        rule.onNodeWithTag(PAGES).performTouchInput { swipeRight() }
        rule.waitForIdle()
    }

    private fun swipeToLater() {
        rule.onNodeWithTag(PAGES).performTouchInput { swipeLeft() }
        rule.waitForIdle()
    }

    @Test
    fun banner_visible_when_gap_and_fix_navigates() {
        rule.setContent {
            FairylightTheme { SetupBanner(step = SetupStep.BLUETOOTH, onFix = { calls += "fix" }) }
        }
        rule.onNodeWithText("Bluetooth is off. Alerts are not passed on.").assertIsDisplayed()
        rule.onNodeWithText("Fix").performClick()
        assertEquals(listOf("fix"), calls)
    }

    @Test
    fun no_banner_when_ready() {
        rule.setContent {
            FairylightTheme { SetupBanner(step = SetupStep.READY, onFix = {}) }
        }
        rule.onNodeWithText("Fix").assertDoesNotExist()
    }

    @Test
    fun a_step_text_of_two_sentences_breaks_the_line_between_them() {
        val texts = listOf(
            R.string.setup_permissions_text, R.string.setup_permissions_denied, R.string.setup_location_text,
            R.string.setup_bluetooth_text, R.string.setup_battery_text, R.string.setup_vendor_text,
        )
        val base = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        for (locale in listOf(java.util.Locale.ENGLISH, java.util.Locale.GERMAN)) {
            val config = android.content.res.Configuration(base.resources.configuration).apply { setLocale(locale) }
            val context = base.createConfigurationContext(config)
            val unbroken = texts.map { context.getString(it) }.filter { Regex("[.!?] ").containsMatchIn(it) }
            assertEquals("$locale", emptyList<String>(), unbroken)
        }
    }

    @Test
    fun you_are_ready_says_enjoy_the_party_with_a_done_tick() {
        showStep(SetupStep.READY)
        rule.onNodeWithText("Enjoy the party.").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Done").assertIsDisplayed()
        rule.onNodeWithText("Keep Bluetooth on", substring = true).assertDoesNotExist()
    }
}
