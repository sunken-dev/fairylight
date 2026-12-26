package fairylight.sunken.dev.ui.organizer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import fairylight.sunken.dev.ui.codes.QR_MIN_SIZE

@RunWith(AndroidJUnit4::class)
class CodesScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Kellerparty", 0, 3_600_000, 1, listOf("Bar")))
    private val calls = mutableListOf<String>()

    private fun show() {
        rule.setContent {
            FairylightTheme {
                CodesContent(team = team, onShareEntrance = { calls += "share" }, onNewVersion = { calls += "new" }, onShareTeam = { calls += "team:" + it.take(4) })
            }
        }
    }

    @Test
    fun the_code_on_screen_is_offered_by_nfc_only_while_shown() {
        var shown by androidx.compose.runtime.mutableStateOf(true)
        val owner = TestOwner()
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.lifecycle.compose.LocalLifecycleOwner provides owner) {
                FairylightTheme {
                    if (shown) CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}, offerByNfc = true)
                }
            }
        }
        nfcButton().assert(isOn)
        assertTrue(fairylight.sunken.dev.nfc.NfcInvite.offered!!.startsWith("https://fairylight.sunken.dev/e#"))
        // In the background (Home pressed, another app in front) nothing is offered.
        rule.runOnIdle { owner.registry.currentState = androidx.lifecycle.Lifecycle.State.STARTED }
        rule.waitForIdle()
        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)
        rule.runOnIdle { owner.registry.currentState = androidx.lifecycle.Lifecycle.State.RESUMED }
        rule.waitForIdle()
        // The team code is never offered just by being on screen.
        rule.onNodeWithText("Team code").performClick()
        rule.waitForIdle()
        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)
        rule.onNodeWithText("Guest code").performClick()
        rule.waitForIdle()
        shown = false
        rule.waitForIdle()
        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)
    }

    private fun showWithNfc() {
        rule.setContent { FairylightTheme { CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}, offerByNfc = true) } }
    }

    private fun nfcButton() = rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Switch))

    private val isOn = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "On") and
        SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, androidx.compose.ui.state.ToggleableState.On)
    private val isOff = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Off") and
        SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, androidx.compose.ui.state.ToggleableState.Off)

    private fun slideToTheEnd(label: String) {
        val slider = rule.onNodeWithContentDescription(label)
        slider.performTouchInput { swipe(centerLeft + Offset(40f, 0f), center, durationMillis = 400) }
        rule.waitForIdle()
        assertEquals("sliding halfway hands out nothing", null, fairylight.sunken.dev.nfc.NfcInvite.offered)
        slider.performTouchInput { swipe(centerLeft + Offset(40f, 0f), centerRight + Offset(40f, 0f), durationMillis = 400) }
        rule.waitForIdle()
    }

    @Test
    fun the_team_code_goes_by_nfc_only_after_the_warning_and_a_full_slide_until_stopped() {
        showWithNfc()
        showTeamCode()

        nfcButton().performScrollTo().performClick()
        rule.onNodeWithText("Hold your phone only to the phone of someone you trust", substring = true).assertIsDisplayed()
        slideToTheEnd("Slide to share")

        assertTrue(fairylight.sunken.dev.nfc.NfcInvite.offered!!.startsWith("FLT1:"))
        rule.onNodeWithText("back to back", substring = true).assertDoesNotExist()
        nfcButton().performScrollTo().assert(isOn).performClick()
        rule.waitForIdle()
        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)
        nfcButton().assert(isOff)
        rule.onNodeWithText("Slide to share").assertDoesNotExist()
    }

    @Test
    fun the_guest_code_goes_by_nfc_at_once_until_stopped_and_again_on_request() {
        showWithNfc()
        nfcButton().performScrollTo().assert(isOn)
        rule.onNodeWithText("back to back", substring = true).assertDoesNotExist()
        assertTrue(fairylight.sunken.dev.nfc.NfcInvite.offered!!.startsWith("https://fairylight.sunken.dev/e#"))

        nfcButton().performClick()
        rule.waitForIdle()
        nfcButton().assert(isOff)
        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)
        // Stopped stays stopped while the screen is open, also across the team tab.
        showTeamCode()
        rule.onNodeWithText("Guest code").performClick()
        rule.waitForIdle()
        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)
        nfcButton().performScrollTo().assert(isOff)

        nfcButton().performClick()
        rule.waitForIdle()
        nfcButton().assert(isOn)
        assertTrue(fairylight.sunken.dev.nfc.NfcInvite.offered!!.startsWith("https://fairylight.sunken.dev/e#"))
    }

    /** The button reads what it does now, keeping its size; in German and at double text size too. */
    private fun the_nfc_button_says_sharing_while_on_and_keeps_its_size(on: String, off: String) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                FairylightTheme { CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}, offerByNfc = true) }
            }
        }
        val sharing = nfcButton().performScrollTo().assert(androidx.compose.ui.test.hasText(on)).getBoundsInRoot()
        rule.onNodeWithText(off).assertDoesNotExist()

        tapNfc()
        nfcButton().assert(androidx.compose.ui.test.hasText(off))
        rule.onNodeWithText(on).assertDoesNotExist()
        assertEquals(sharing, nfcButton().getBoundsInRoot())
    }

    @Test
    fun the_nfc_button_says_sharing_while_on_and_keeps_its_size() = the_nfc_button_says_sharing_while_on_and_keeps_its_size("Sharing by NFC", "Share by NFC")

    @Test
    @Config(qualifiers = "de")
    fun in_german_the_nfc_button_says_sharing_while_on_and_keeps_its_size() = the_nfc_button_says_sharing_while_on_and_keeps_its_size("Wird per NFC geteilt", "Per NFC teilen")

    private fun clickLabel(label: String?) = SemanticsMatcher("click label $label") {
        it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsActions.OnClick) { null }?.label == label
    }

    @Test
    fun screen_readers_hear_that_the_team_codes_nfc_button_opens_the_warning() {
        showWithNfc()
        nfcButton().assert(clickLabel(null))

        tapTab("Team code")
        nfcButton().assert(clickLabel("Read the warning"))
        tapNfc()
        rule.onNodeWithText("Hold your phone only to the phone of someone you trust", substring = true).assertExists()
        rule.onNodeWithContentDescription("Slide to share").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)

        nfcButton().assert(isOn and clickLabel(null))
    }

    @Test
    fun there_is_no_nfc_bar_only_the_button_below_share() {
        showWithNfc()

        rule.onNodeWithText("Stop").assertDoesNotExist()
        nfcButton().performScrollTo()
        val share = rule.onNodeWithText("Share").getBoundsInRoot()
        val nfc = nfcButton().getBoundsInRoot()
        assertTrue("nfc directly below share: $share, $nfc", nfc.top >= share.bottom && nfc.top - share.bottom < 16.dp)
        assertEquals(share.left, nfc.left)
        assertEquals(share.right, nfc.right)
    }

    private fun tapNfc() {
        nfcButton().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    }

    private fun tapTab(label: String) {
        rule.onNodeWithText(label).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
    }

    /** Turns to the team code and taps its cover, as an organizer does to hold the code out. */
    private fun showTeamCode() {
        rule.onNodeWithText("Team code").performClick()
        rule.onNodeWithText("Tap to show the team code").performClick()
    }

    @Test
    fun sharing_again_right_after_stop_is_never_followed_by_off() {
        showWithNfc()

        tapNfc()
        tapNfc()
        nfcButton().assert(isOn)
        assertTrue(fairylight.sunken.dev.nfc.NfcInvite.offered!!.startsWith("https://fairylight.sunken.dev/e#"))
    }

    @Test
    fun the_other_tab_says_its_own_nfc_state() {
        showWithNfc()

        tapNfc()
        tapTab("Team code")
        nfcButton().assert(isOff)
        tapTab("Guest code")
        nfcButton().assert(isOff)

        tapNfc()
        nfcButton().assert(isOn)
        tapTab("Team code")
        nfcButton().assert(isOff)
    }

    @Test
    fun stopping_is_said_to_screen_readers_by_the_button_and_leaves_no_stop_behind() {
        showWithNfc()
        val live = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)
        val switch = SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Switch)

        nfcButton().assert(isOn and switch)
        tapNfc()
        nfcButton().assert(isOff and switch)
        rule.onNodeWithText("Stop").assertDoesNotExist()
        rule.onNode(live and androidx.compose.ui.test.hasContentDescription("Sharing by NFC stopped")).assertDoesNotExist()

        // Also after the team code's warning closes: the button says On, and Off once stopped.
        tapTab("Team code")
        nfcButton().assert(isOff)
        tapNfc()
        rule.onNodeWithContentDescription("Slide to share").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        nfcButton().assert(isOn)
        tapNfc()
        nfcButton().assert(isOff)
        rule.onNodeWithText("Stop").assertDoesNotExist()
    }

    /** Keyboard focus only: in touch mode, which TalkBack keeps, no focus moves to a button. */
    @Test
    fun after_the_team_codes_warning_focus_goes_back_to_the_nfc_button() {
        val keyboard = object : androidx.compose.ui.input.InputModeManager {
            override val inputMode = androidx.compose.ui.input.InputMode.Keyboard
            override fun requestInputMode(inputMode: androidx.compose.ui.input.InputMode) = true
        }
        rule.setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides keyboard) {
                FairylightTheme { CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}, offerByNfc = true) }
            }
        }

        showTeamCode()
        nfcButton().performScrollTo().performClick()
        rule.onNodeWithContentDescription("Slide to share").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        nfcButton().assert(isOn).assertIsFocused()
    }

    @Test
    fun stopping_the_guest_code_by_nfc_lasts_through_turning_the_phone() {
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(rule)
        restoration.setContent { FairylightTheme { CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}, offerByNfc = true) } }
        nfcButton().performScrollTo().performClick()

        restoration.emulateSavedInstanceStateRestore()

        nfcButton().assert(isOff)
        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)
    }

    @Test
    fun with_nfc_off_there_is_no_nfc_off_line_and_the_button_is_a_plain_one_asking_to_turn_nfc_on() {
        rule.setContent { FairylightTheme { CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}, offerByNfc = true, nfcOn = false) } }
        rule.onNodeWithText("NFC is off").assertDoesNotExist()
        nfcButton().assertDoesNotExist()
        val turnOn = rule.onNode(androidx.compose.ui.test.hasText("Turn on NFC"))
        turnOn.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Button))
        turnOn.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ToggleableState))
        rule.onNode(androidx.compose.ui.test.isDialog()).assertDoesNotExist()
    }

    private val app get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()

    /** A phone that can hand over codes by NFC, with NFC switched [on] or off. */
    private fun withNfc(on: Boolean = true) {
        org.robolectric.Shadows.shadowOf(app.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_NFC_HOST_CARD_EMULATION, true)
        org.robolectric.shadows.ShadowNfcAdapter.setNfcHardwareExists(true)
        org.robolectric.Shadows.shadowOf(android.nfc.NfcAdapter.getDefaultAdapter(app)).setEnabled(on)
    }

    /** NFC switched on or off in the system settings, as the NFC stack announces it. */
    private fun nfcTurns(on: Boolean) {
        org.robolectric.Shadows.shadowOf(android.nfc.NfcAdapter.getDefaultAdapter(app)).setEnabled(on)
        val state = if (on) android.nfc.NfcAdapter.STATE_ON else android.nfc.NfcAdapter.STATE_OFF
        rule.runOnIdle { app.sendBroadcast(android.content.Intent(android.nfc.NfcAdapter.ACTION_ADAPTER_STATE_CHANGED).putExtra(android.nfc.NfcAdapter.EXTRA_ADAPTER_STATE, state)) }
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        rule.waitForIdle()
    }

    @Test
    fun with_nfc_off_the_share_button_turns_into_turn_on_nfc_in_the_same_place_and_leads_to_the_nfc_settings() {
        var nfcOn by androidx.compose.runtime.mutableStateOf(true)
        rule.setContent {
            FairylightTheme { CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}, offerByNfc = true, nfcOn = nfcOn, onTurnOnNfc = { calls += "nfc settings" }) }
        }

        val code = rule.onNodeWithContentDescription("Guest code for Kellerparty").getBoundsInRoot()
        val sharing = nfcButton().assert(isOn).getUnclippedBoundsInRoot()
        val share = rule.onNodeWithText("Share").getUnclippedBoundsInRoot()

        nfcOn = false
        rule.onNodeWithText("Sharing by NFC").assertDoesNotExist()
        val turnOn = rule.onNodeWithText("Turn on NFC")
        assertEquals("same place and size", sharing, turnOn.getUnclippedBoundsInRoot())
        turnOn.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        assertEquals(listOf("nfc settings"), calls)

        nfcOn = true
        nfcButton().assert(isOn)
        rule.onNodeWithText("Turn on NFC").assertDoesNotExist()
        assertEquals("nothing moves", sharing, nfcButton().getUnclippedBoundsInRoot())
        assertEquals("nothing moves", share, rule.onNodeWithText("Share").getUnclippedBoundsInRoot())
        assertEquals("nothing moves", code, rule.onNodeWithContentDescription("Guest code for Kellerparty").getBoundsInRoot())
    }

    @Test
    fun switching_nfc_on_or_off_while_the_screen_shows_is_announced_politely_but_not_at_the_start() {
        var nfcOn by androidx.compose.runtime.mutableStateOf(true)
        rule.setContent { FairylightTheme { CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}, offerByNfc = true, nfcOn = nfcOn) } }
        val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, androidx.compose.ui.semantics.LiveRegionMode.Polite)
        rule.onNode(polite and androidx.compose.ui.test.hasContentDescription("NFC is off")).assertDoesNotExist()
        rule.onNode(polite and androidx.compose.ui.test.hasContentDescription("NFC is on")).assertDoesNotExist()

        nfcOn = false
        rule.onNode(polite and androidx.compose.ui.test.hasContentDescription("NFC is off")).assertExists()
        nfcOn = true
        rule.onNode(polite and androidx.compose.ui.test.hasContentDescription("NFC is on")).assertExists()
        nfcButton().assert(isOn)
    }

    @Test
    fun the_turn_on_nfc_button_follows_nfc_being_switched_on_and_off_while_the_screen_shows() {
        withNfc(on = false)
        showWholeScreen()

        rule.onNodeWithText("Turn on NFC").performScrollTo().assertIsDisplayed()
        nfcTurns(on = true)
        rule.onNodeWithText("Turn on NFC").assertDoesNotExist()
        nfcButton().assertExists()
        nfcTurns(on = false)
        rule.onNodeWithText("Turn on NFC").performScrollTo().assertIsDisplayed()

        rule.onNodeWithText("Turn on NFC").performClick()
        val opened = org.robolectric.Shadows.shadowOf(app as android.app.Application).nextStartedActivity
        assertEquals("the NFC panel over the app", android.provider.Settings.Panel.ACTION_NFC, opened?.action)
    }

    @Test
    fun turn_on_opens_the_nfc_panel_from_android_10_on_and_the_nfc_settings_before() {
        val settings = android.provider.Settings.ACTION_NFC_SETTINGS
        val wireless = android.provider.Settings.ACTION_WIRELESS_SETTINGS
        assertEquals(listOf(android.provider.Settings.Panel.ACTION_NFC, settings, wireless), nfcSwitches(29).map { it.action })
        assertEquals(listOf(settings, wireless), nfcSwitches(28).map { it.action })
    }

    @Test
    fun where_a_phone_has_no_nfc_panel_turn_on_opens_the_nfc_settings() {
        withNfc(on = false)
        val shadowApp = org.robolectric.Shadows.shadowOf(app as android.app.Application)
        shadowApp.checkActivities(true)
        val settingsApp = android.content.pm.ResolveInfo().apply {
            activityInfo = android.content.pm.ActivityInfo().apply {
                packageName = "com.android.settings"
                name = "com.android.settings.NfcSettings"
            }
        }
        org.robolectric.Shadows.shadowOf(app.packageManager).addResolveInfoForIntent(android.content.Intent(android.provider.Settings.ACTION_NFC_SETTINGS), settingsApp)
        showWholeScreen()

        rule.onNodeWithText("Turn on NFC").performScrollTo().performClick()

        assertEquals(android.provider.Settings.ACTION_NFC_SETTINGS, shadowApp.nextStartedActivity?.action)
    }

    /** [text], scrolled to, shows in full between the top bar and "Go to event" and over none of the code. */
    private fun assertClearOfTheCode(text: String, codeDescription: String) {
        val node = rule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        val shown = node.getBoundsInRoot()
        assertEquals("'$text' not cut", node.getUnclippedBoundsInRoot(), shown)
        val topBar = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).getBoundsInRoot()
        val goToEvent = rule.onNodeWithText("Go to event").assertIsDisplayed().getBoundsInRoot()
        val code = rule.onNodeWithContentDescription(codeDescription).getUnclippedBoundsInRoot()
        assertTrue("'$text' between the bars: $shown, $topBar, $goToEvent", shown.top >= topBar.bottom - 0.5.dp && shown.bottom <= goToEvent.top + 0.5.dp)
        val apart = code.bottom <= shown.top || code.top >= shown.bottom || code.right <= shown.left || code.left >= shown.right
        assertTrue("'$text' clear of the code: $shown, $code", apart)
    }

    private fun the_turn_on_nfc_button_never_covers_the_code(fontScale: Float) {
        withNfc(on = false)
        showWholeScreen(fontScale)

        assertClearOfTheCode("Turn on NFC", "Guest code for Kellerparty")

        showTeamCode()
        assertClearOfTheCode("Turn on NFC", "Team code for Kellerparty")
        assertClearOfTheCode("New team code version", "Team code for Kellerparty")
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_the_turn_on_nfc_button_never_covers_the_code() = the_turn_on_nfc_button_never_covers_the_code(1f)

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_with_large_text_the_turn_on_nfc_button_never_covers_the_code() = the_turn_on_nfc_button_never_covers_the_code(1.5f)

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_the_turn_on_nfc_button_never_covers_the_code() = the_turn_on_nfc_button_never_covers_the_code(1f)

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_with_large_text_the_turn_on_nfc_button_never_covers_the_code() = the_turn_on_nfc_button_never_covers_the_code(1.5f)

    @Test
    fun leaving_the_team_tab_ends_sharing_the_team_code_by_nfc() {
        showWithNfc()
        showTeamCode()
        nfcButton().performScrollTo().performClick()
        slideToTheEnd("Slide to share")

        rule.onNodeWithText("Guest code").performClick()
        rule.waitForIdle()
        val offered = fairylight.sunken.dev.nfc.NfcInvite.offered
        showTeamCode()
        rule.waitForIdle()

        assertTrue("the guest code instead: ${offered}", offered!!.startsWith("https://fairylight.sunken.dev/e#"))
        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)
        nfcButton().assertExists()
    }

    /** A sideways swipe by [dx] starting on the details below the code. */
    private fun swipe(dx: Float) {
        rule.onNode(details).performScrollTo().performTouchInput {
            swipe(center, center + Offset(dx, 0f), durationMillis = 200)
        }
        rule.waitForIdle()
    }

    /** "Expires …" on the guest code's page, "Version 1 · expires …" on the team code's. */
    private val details = hasText("expires", substring = true, ignoreCase = true)

    private val selected = SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)

    @Test
    fun swiping_left_shows_the_team_page_with_its_code_covered_and_swiping_right_the_guest_code_with_the_tabs_following() {
        show()

        swipe(-300f)
        rule.onNodeWithText("Team code").assert(selected)
        rule.onNodeWithContentDescription("Team code for Kellerparty").assertDoesNotExist()
        rule.onNodeWithText("Anyone with the code is on the team", substring = true).assertExists()
        rule.onNodeWithText("Tap to show the team code").assertIsDisplayed().performClick()
        rule.onNodeWithContentDescription("Team code for Kellerparty").assertIsDisplayed()
        swipe(-300f)
        rule.onNodeWithContentDescription("Team code for Kellerparty").assertExists()

        swipe(300f)
        rule.onNodeWithContentDescription("Guest code for Kellerparty").assertExists()
        rule.onNodeWithText("Guest code").assert(selected)
        swipe(300f)
        rule.onNodeWithContentDescription("Guest code for Kellerparty").assertExists()

        // Shown once is not shown for good: the next swipe covers it again.
        swipe(-300f)
        rule.onNodeWithContentDescription("Team code for Kellerparty").assertDoesNotExist()
        rule.onNodeWithText("Tap to show the team code").assertExists()
    }

    @Test
    fun a_tap_anywhere_on_the_cover_shows_the_team_code_and_screen_readers_hear_one_button() {
        show()
        swipe(-300f)

        val cover = rule.onNode(hasText("Tap to show the team code") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        val label = rule.onNodeWithText("Tap to show the team code", useUnmergedTree = true).getBoundsInRoot()
        // On the lock above the label.
        cover.performTouchInput { click(Offset(width / 2f, with(density) { label.top.toPx() } - top - 40.dp.toPx())) }

        rule.onNodeWithContentDescription("Team code for Kellerparty").assertIsDisplayed()
    }

    @Test
    fun tapping_the_team_code_tab_shows_the_code_covered_too() {
        show()
        tapTab("Team code")
        rule.onNodeWithText("Team code").assert(selected)
        rule.onNodeWithContentDescription("Team code for Kellerparty").assertDoesNotExist()
        rule.onNodeWithText("Tap to show the team code").performClick()
        rule.onNodeWithContentDescription("Team code for Kellerparty").assertIsDisplayed()

        tapTab("Guest code")
        tapTab("Team code")
        rule.onNodeWithContentDescription("Team code for Kellerparty").assertDoesNotExist()
        rule.onNodeWithText("Tap to show the team code").assertIsDisplayed()
    }

    @Test
    fun a_shown_team_code_is_covered_again_once_the_screen_is_left() {
        val owner = TestOwner()
        rule.setContent {
            CompositionLocalProvider(androidx.lifecycle.compose.LocalLifecycleOwner provides owner) {
                FairylightTheme { CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}) }
            }
        }
        tapTab("Team code")
        rule.onNodeWithText("Tap to show the team code").performClick()
        rule.onNodeWithContentDescription("Team code for Kellerparty").assertIsDisplayed()

        rule.runOnIdle { owner.registry.currentState = androidx.lifecycle.Lifecycle.State.CREATED }
        rule.runOnIdle { owner.registry.currentState = androidx.lifecycle.Lifecycle.State.RESUMED }

        rule.onNodeWithText("Team code").assert(selected)
        rule.onNodeWithContentDescription("Team code for Kellerparty").assertDoesNotExist()
        rule.onNodeWithText("Tap to show the team code").assertIsDisplayed()
    }

    @Test
    fun tapping_the_team_tab_and_dragging_back_before_it_settles_leaves_the_next_swipe_covered() {
        show()
        rule.mainClock.autoAdvance = false
        tapTab("Team code")
        rule.mainClock.advanceTimeBy(120)
        rule.onRoot().performTouchInput { swipe(center, center + Offset(250f, 0f), durationMillis = 800) }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("Guest code").assert(selected)

        swipe(-300f)
        rule.onNodeWithContentDescription("Team code for Kellerparty").assertDoesNotExist()
        rule.onNodeWithText("Tap to show the team code").assertExists()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun held_sideways_screen_readers_reach_the_tabs_first() {
        showWholeScreen()
        val first = SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, -1f) and
            androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText("Team code"))
        rule.onNode(first).assertExists()
    }

    @Test
    fun a_shown_team_code_stays_shown_through_turning_the_phone() {
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(rule)
        restoration.setContent { FairylightTheme { CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}) } }
        swipe(-300f)
        rule.onNodeWithText("Tap to show the team code").performClick()

        restoration.emulateSavedInstanceStateRestore()

        rule.onNodeWithContentDescription("Team code for Kellerparty").assertExists()
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun held_sideways_with_large_text_the_cover_shows_its_button_whole() {
        showWholeScreen(fontScale = 2f)
        swipe(-300f)

        val button = rule.onNodeWithText("Tap to show the team code").assertIsDisplayed()
        assertEquals("not cut", button.getUnclippedBoundsInRoot(), button.getBoundsInRoot())
    }

    @Test
    fun swiping_on_the_code_keeps_it() {
        show()
        rule.onNodeWithContentDescription("Guest code for Kellerparty").performTouchInput {
            swipe(center, center + Offset(-300f, 0f), durationMillis = 200)
        }
        rule.waitForIdle()

        rule.onNodeWithText("Guest code").assert(selected)
        rule.onNodeWithContentDescription("Guest code for Kellerparty").assertIsDisplayed()
    }

    @Test
    fun the_team_page_comes_in_under_the_finger_while_dragging() {
        show()
        rule.onNode(details).performTouchInput {
            down(center)
            moveBy(Offset(-40f, 0f))
            moveBy(Offset(-60f, 0f))
        }
        rule.waitForIdle()
        val guest = rule.onNodeWithContentDescription("Guest code for Kellerparty").getUnclippedBoundsInRoot()
        val team = rule.onNodeWithText("Tap to show the team code").getUnclippedBoundsInRoot()
        assertTrue("the guest code moves with the finger: $guest", guest.left < 0.dp)
        assertTrue("the covered team code follows on the right: $guest, $team", team.left > guest.right && team.left < rule.onRoot().getBoundsInRoot().right + 100.dp)

        rule.onRoot().performTouchInput {
            moveBy(Offset(100f, 0f), delayMillis = 200)
            up()
        }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Guest code for Kellerparty").assertExists()
        rule.onNodeWithText("Guest code").assert(selected)
    }

    @Test
    fun with_animations_off_a_tab_shows_its_page_at_once() {
        rule.setContent {
            FairylightTheme {
                CompositionLocalProvider(fairylight.sunken.dev.ui.theme.LocalReducedMotion provides true) {
                    CodesContent(team = team, onShareEntrance = {}, onNewVersion = {})
                }
            }
        }
        rule.mainClock.autoAdvance = false
        tapTab("Team code")
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()

        rule.onNodeWithText("Tap to show the team code").assertIsDisplayed()
        rule.onNodeWithContentDescription("Guest code for Kellerparty").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun dragging_up_scrolls_the_details_and_keeps_the_tab() {
        showWholeScreen(fontScale = 2f)
        val version = rule.onNode(details)
        val before = version.getUnclippedBoundsInRoot()

        version.performTouchInput { swipeUp(startY = bottom - 1f, endY = bottom - 300f, durationMillis = 300) }
        rule.waitForIdle()

        assertTrue("scrolled up: $before, ${version.getUnclippedBoundsInRoot()}", version.getUnclippedBoundsInRoot().top < before.top - 50.dp)
        rule.onNodeWithText("Guest code").assert(selected)
        rule.onNodeWithContentDescription("Team code for Kellerparty").assertDoesNotExist()
    }

    @Test
    fun a_short_sideways_drag_keeps_the_code() {
        show()
        swipe(-60f)
        rule.onNodeWithContentDescription("Guest code for Kellerparty").assertExists()
    }

    @Test
    fun in_right_to_left_languages_swiping_right_shows_the_team_code() {
        rule.setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
                FairylightTheme { CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}) }
            }
        }
        swipe(-300f)
        rule.onNodeWithContentDescription("Guest code for Kellerparty").assertExists()
        swipe(300f)
        rule.onNodeWithText("Team code").assert(selected)
        rule.onNodeWithText("Tap to show the team code").assertExists()
    }

    @Test
    fun swiping_away_from_the_team_code_ends_sharing_it_by_nfc() {
        showWithNfc()
        swipe(-300f)
        nfcButton().performScrollTo().performClick()
        slideToTheEnd("Slide to share")
        assertTrue(fairylight.sunken.dev.nfc.NfcInvite.offered!!.startsWith("FLT1:"))

        swipe(300f)
        swipe(-300f)

        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)
        nfcButton().assert(isOff)
    }

    @Test
    fun sliding_to_share_the_team_code_stays_on_the_team_code() {
        show()
        swipe(-300f)
        rule.onNodeWithText("Share or print the team code").performScrollTo().performClick()
        val slider = rule.onNodeWithContentDescription("Slide to share")
        slider.performTouchInput { swipe(centerLeft + Offset(40f, 0f), centerRight + Offset(40f, 0f), durationMillis = 400) }
        rule.waitForIdle()

        assertEquals(1, calls.size)
        rule.onNodeWithText("Team code").assert(selected)
    }

    @Test
    fun entrance_tab_shows_code_and_share_without_warning() {
        show()
        rule.onNodeWithContentDescription("Guest code for Kellerparty").assertIsDisplayed()
        rule.onNodeWithText("Share").performScrollTo().performClick()
        rule.onNodeWithText("Anyone with the code is on the team", substring = true).assertDoesNotExist()
        assertEquals(listOf("share"), calls)
    }

    @Test
    fun team_code_is_shared_only_after_reading_the_warning_and_sliding_to_the_end() {
        show()
        showTeamCode()
        rule.onNodeWithText("Share or print the team code").performScrollTo().performClick()
        rule.onNodeWithText("Anyone with this code acts as your awareness team", substring = true).assertIsDisplayed()
        val slider = rule.onNodeWithContentDescription("Slide to share")
        slider.performTouchInput { click(centerLeft + Offset(80f, 0f)) }
        slider.performTouchInput { swipe(centerLeft + Offset(40f, 0f), center, durationMillis = 400) }
        rule.waitForIdle()
        assertTrue("tapping or sliding halfway shares nothing", calls.isEmpty())
        slider.performTouchInput { swipe(centerLeft + Offset(40f, 0f), centerRight + Offset(40f, 0f), durationMillis = 400) }
        rule.waitForIdle()
        assertEquals(1, calls.size)
        assertTrue(calls.single().startsWith("team:"))
    }

    @Test
    fun go_to_event_is_always_offered() {
        rule.setContent {
            FairylightTheme { CodesScreen(team = team, onNewVersion = {}, onBack = { calls += "back" }, onGoToEvent = { calls += "event" }) }
        }
        rule.onNodeWithText("Go to event").assertIsDisplayed().performClick()
        assertEquals(listOf("event"), calls)
    }

    @Test
    fun a_new_version_needs_the_lock_out_warning_and_a_full_slide() {
        show()
        showTeamCode()
        rule.onNodeWithText("Anyone with the code is on the team", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Share").assertDoesNotExist()
        rule.onNodeWithText("Version 1", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("New team code version").performScrollTo().performClick()
        rule.onNodeWithText("lose all team messages", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Every teammate has to scan it: switch to guest mode, then tap Code.", substring = true).assertIsDisplayed()
        val slider = rule.onNodeWithContentDescription("Slide to make a new version")
        slider.performTouchInput { swipe(centerLeft + Offset(40f, 0f), center, durationMillis = 400) }
        rule.waitForIdle()
        assertTrue("sliding halfway creates nothing", calls.isEmpty())
        slider.performTouchInput { swipe(centerLeft + Offset(40f, 0f), centerRight + Offset(40f, 0f), durationMillis = 400) }
        rule.waitForIdle()
        assertEquals(listOf("new"), calls)
    }

    private fun showWholeScreen(fontScale: Float = 1f) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FairylightTheme { CodesScreen(team = team, onNewVersion = {}, onBack = {}) }
            }
        }
    }

    /** The code lies wholly between the top bar and the "Go to event" bar, without scrolling, and fills that height. */
    private fun assertWholeCodeFillsTheHeight(description: String) {
        val topBar = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).getBoundsInRoot()
        val goToEvent = rule.onNodeWithText("Go to event").assertIsDisplayed().getBoundsInRoot()
        val code = rule.onNodeWithContentDescription(description).getBoundsInRoot()
        assertTrue("code below the top bar: $code, $topBar", code.top >= topBar.bottom - 0.5.dp)
        assertTrue("code above Go to event: $code, $goToEvent", code.bottom <= goToEvent.top + 0.5.dp)
        assertEquals("square", code.width.value, code.height.value, 0.5f)
        assertTrue("code at least ${QR_MIN_SIZE}: $code", code.height >= QR_MIN_SIZE - 0.5.dp)
        // Only the screen's margins, the code's white border and the bar's own padding lie between them.
        assertTrue("code fills the room: $code, $topBar, $goToEvent", code.height >= goToEvent.top - topBar.bottom - 56.dp)
    }

    private fun assertBeside(description: String, button: String) {
        val code = rule.onNodeWithContentDescription(description).getBoundsInRoot()
        val node = rule.onNodeWithText(button)
        if (node.getBoundsInRoot().height < node.getUnclippedBoundsInRoot().height - 0.5.dp) node.performScrollTo()
        val target = node.assertIsDisplayed().getBoundsInRoot()
        assertTrue("$button right of the code: $code, $target", code.right <= target.left)
    }

    /** [text] is on screen in full between the top bar and "Go to event", once scrolled to if it scrolls, and right of the code. */
    private fun assertInFullBeside(description: String, text: String) {
        val node = rule.onNodeWithText(text)
        if (node.getBoundsInRoot().height < node.getUnclippedBoundsInRoot().height - 0.5.dp) node.performScrollTo()
        val shown = node.assertIsDisplayed().getBoundsInRoot()
        val whole = node.getUnclippedBoundsInRoot()
        val topBar = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).getBoundsInRoot()
        val goToEvent = rule.onNodeWithText("Go to event").getBoundsInRoot()
        val code = rule.onNodeWithContentDescription(description).getBoundsInRoot()
        assertEquals("'$text' not cut: $shown of $whole", whole.height.value, shown.height.value, 0.5f)
        assertTrue("'$text' between the bars: $whole, $topBar, $goToEvent", whole.top >= topBar.bottom - 0.5.dp && whole.bottom <= goToEvent.top + 0.5.dp)
        assertTrue("'$text' right of the code: $code, $whole", code.right <= whole.left)
    }

    private fun held_sideways_shows_the_whole_code_left_of_tabs_and_buttons(fontScale: Float, nfc: Boolean = false) {
        if (nfc) withNfc()
        showWholeScreen(fontScale)

        assertWholeCodeFillsTheHeight("Guest code for Kellerparty")
        assertBeside("Guest code for Kellerparty", "Team code")
        assertBeside("Guest code for Kellerparty", "Share")
        if (nfc) {
            listOf("Guest code", "Team code", "Share", "Sharing by NFC").forEach { assertInFullBeside("Guest code for Kellerparty", it) }
        }
        showTeamCode()
        assertWholeCodeFillsTheHeight("Team code for Kellerparty")
        rule.onNodeWithText("Anyone with the code is on the team", substring = true).performScrollTo().assertIsDisplayed()
        assertBeside("Team code for Kellerparty", "Share or print the team code")
        assertBeside("Team code for Kellerparty", "New team code version")
        if (nfc) {
            listOf("Team code", "Share or print the team code", "New team code version", "Share by NFC").forEach { assertInFullBeside("Team code for Kellerparty", it) }
        }
        assertWholeCodeFillsTheHeight("Team code for Kellerparty")
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun held_sideways_on_a_small_phone_with_nfc_the_tabs_buttons_and_nfc_are_in_reach() = held_sideways_shows_the_whole_code_left_of_tabs_and_buttons(1f, nfc = true)

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun held_sideways_on_a_small_phone_with_nfc_and_large_text_the_tabs_buttons_and_nfc_are_in_reach() = held_sideways_shows_the_whole_code_left_of_tabs_and_buttons(2f, nfc = true)

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun held_sideways_with_nfc_and_large_text_the_tabs_buttons_and_nfc_are_in_reach() = held_sideways_shows_the_whole_code_left_of_tabs_and_buttons(2f, nfc = true)

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun held_sideways_the_whole_code_sits_left_of_tabs_and_buttons() = held_sideways_shows_the_whole_code_left_of_tabs_and_buttons(1f)

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun held_sideways_on_a_small_phone_the_whole_code_sits_left_of_tabs_and_buttons() = held_sideways_shows_the_whole_code_left_of_tabs_and_buttons(1f)

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun held_sideways_with_large_text_the_whole_code_stays_on_screen_and_the_buttons_in_reach() = held_sideways_shows_the_whole_code_left_of_tabs_and_buttons(2f)

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun held_sideways_on_a_small_phone_with_large_text_the_whole_code_stays_on_screen() = held_sideways_shows_the_whole_code_left_of_tabs_and_buttons(2f)

    @Test
    fun the_team_codes_nfc_button_sits_directly_below_share_or_print_and_is_as_wide() {
        showWithNfc()
        showTeamCode()

        nfcButton().performScrollTo()
        val share = rule.onNodeWithText("Share or print the team code").getBoundsInRoot()
        val nfc = nfcButton().getBoundsInRoot()

        assertTrue("nfc directly below share: $share, $nfc", nfc.top >= share.bottom && nfc.top - share.bottom < 16.dp)
        assertEquals(share.left, nfc.left)
        assertEquals(share.right, nfc.right)
    }

    @Test
    fun upright_the_tabs_sit_above_the_code_and_the_share_button_below_it() {
        show()

        val tabs = rule.onNodeWithText("Team code").getBoundsInRoot()
        val code = rule.onNodeWithContentDescription("Guest code for Kellerparty").getBoundsInRoot()
        val share = rule.onNodeWithText("Share").performScrollTo().getBoundsInRoot()

        assertTrue("tabs above the code: $tabs, $code", tabs.bottom <= code.top)
        assertTrue("share below the code: $code, $share", code.bottom <= share.top)
    }

    /** Gives the window a status bar and a three-button navigation bar, as a phone has; Robolectric draws none. */
    private fun withSystemBars(statusBar: Int = 24, navigationBar: Int = 48) {
        rule.runOnIdle {
            val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
            @Suppress("UNCHECKED_CAST")
            val windows = global.javaClass.getDeclaredField("mViews").apply { isAccessible = true }.get(global) as List<android.view.View>
            val density = windows.last().resources.displayMetrics.density
            val insets = androidx.core.view.WindowInsetsCompat.Builder()
                .setInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars(), androidx.core.graphics.Insets.of(0, (statusBar * density).toInt(), 0, 0))
                .setInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars(), androidx.core.graphics.Insets.of(0, 0, 0, (navigationBar * density).toInt()))
                .build()
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(windows.last(), insets)
        }
        rule.waitForIdle()
    }

    /** On a short phone below its system bars, the whole code shows between the tabs and "Go to event", without scrolling. */
    private fun the_whole_code_shows_with_nfc_on_a_short_phone(fontScale: Float) {
        withNfc()
        showWholeScreen(fontScale)
        withSystemBars()

        val topBar = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).getBoundsInRoot()
        val goToEvent = rule.onNodeWithText("Go to event").getBoundsInRoot()
        val root = rule.onRoot().getBoundsInRoot()
        assertTrue("the bars take their room: $topBar, $goToEvent, $root", topBar.bottom >= 64.dp + 24.dp - 0.5.dp && goToEvent.bottom <= root.bottom - 48.dp + 0.5.dp)
        val tabs = rule.onNodeWithText("Team code").getBoundsInRoot()
        val code = rule.onNodeWithContentDescription("Guest code for Kellerparty")
        val whole = code.getUnclippedBoundsInRoot()
        assertTrue("whole code $whole between the tabs $tabs and Go to event $goToEvent", whole.top >= tabs.bottom && whole.bottom <= goToEvent.top)
        assertEquals("code not cut", whole.height.value, code.getBoundsInRoot().height.value, 0.5f)
        assertTrue("code at least ${QR_MIN_SIZE}: $whole", whole.height >= QR_MIN_SIZE - 0.5.dp)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun on_a_short_phone_the_whole_code_shows_with_nfc() = the_whole_code_shows_with_nfc_on_a_short_phone(1f)

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun on_a_short_phone_with_large_text_the_whole_code_shows_with_nfc() = the_whole_code_shows_with_nfc_on_a_short_phone(1.5f)

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun on_a_short_phone_with_very_large_text_the_whole_code_shows_with_nfc() = the_whole_code_shows_with_nfc_on_a_short_phone(2f)

    /** Where the tabs, the tab's [buttons] and the code are. */
    private fun placesOf(codeDescription: String, vararg buttons: String) =
        (listOf("Guest code", "Team code") + buttons).map { (if (it == "Share by NFC") nfcButton() else rule.onNodeWithText(it)).getBoundsInRoot() } + rule.onNodeWithContentDescription(codeDescription).getBoundsInRoot()

    /** From the first frame on, starting and stopping NFC on either tab moves neither the tabs, the buttons nor the code. */
    private fun starting_and_stopping_nfc_moves_nothing(fontScale: Float) {
        withNfc()
        rule.mainClock.autoAdvance = false
        showWholeScreen(fontScale)
        val firstFrame = placesOf("Guest code for Kellerparty", "Share", "Share by NFC")
        rule.mainClock.advanceTimeBy(1_000)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        val guest = placesOf("Guest code for Kellerparty", "Share", "Share by NFC")
        assertEquals("after the first frame", firstFrame, guest)
        nfcButton().performClick()
        assertEquals("stopped", guest, placesOf("Guest code for Kellerparty", "Share", "Share by NFC"))
        nfcButton().performClick()
        assertEquals("started again", guest, placesOf("Guest code for Kellerparty", "Share", "Share by NFC"))

        showTeamCode()
        nfcButton().performScrollTo()
        val teamButtons = arrayOf("Share or print the team code", "Share by NFC", "New team code version")
        val team = placesOf("Team code for Kellerparty", *teamButtons)
        nfcButton().performClick()
        slideToTheEnd("Slide to share")
        nfcButton().assert(isOn)
        assertEquals("sharing the team code", team, placesOf("Team code for Kellerparty", *teamButtons))
        nfcButton().performClick()
        assertEquals("stopped", team, placesOf("Team code for Kellerparty", *teamButtons))
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_starting_and_stopping_nfc_moves_nothing() = starting_and_stopping_nfc_moves_nothing(1f)

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_starting_and_stopping_nfc_moves_nothing() = starting_and_stopping_nfc_moves_nothing(1f)

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_with_large_text_starting_and_stopping_nfc_moves_nothing() = starting_and_stopping_nfc_moves_nothing(1.5f)

    private class TestOwner : androidx.lifecycle.LifecycleOwner {
        val registry = androidx.lifecycle.LifecycleRegistry.createUnsafe(this).apply { currentState = androidx.lifecycle.Lifecycle.State.RESUMED }
        override val lifecycle: androidx.lifecycle.Lifecycle get() = registry
    }

    @Test
    fun a_phone_without_nfc_hardware_shows_no_nfc_button_not_even_turn_on_nfc() {
        org.robolectric.Shadows.shadowOf(app.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_NFC_HOST_CARD_EMULATION, true)
        org.robolectric.shadows.ShadowNfcAdapter.setNfcHardwareExists(false)
        rule.setContent { FairylightTheme { CodesScreen(team = team, onNewVersion = {}, onBack = {}) } }

        rule.onNodeWithText("Turn on NFC").assertDoesNotExist()
        rule.onNodeWithText("Share by NFC").assertDoesNotExist()
        rule.onNodeWithText("Sharing by NFC").assertDoesNotExist()
    }

    @Test
    fun a_phone_with_nfc_hardware_switched_off_offers_turn_on_nfc() {
        withNfc(on = false)
        rule.setContent { FairylightTheme { CodesScreen(team = team, onNewVersion = {}, onBack = {}) } }

        rule.onNodeWithText("Turn on NFC").assertExists()
    }
}
