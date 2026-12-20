package fairylight.sunken.dev.ui.organizer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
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
        rule.onNodeWithText("Guest code via NFC").assertIsDisplayed()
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
        rule.onNodeWithText("Team code").performClick()

        rule.onNodeWithText("Share by NFC").performScrollTo().performClick()
        rule.onNodeWithText("Hold your phone only to the phone of someone you trust", substring = true).assertIsDisplayed()
        slideToTheEnd("Slide or hold to share")

        assertTrue(fairylight.sunken.dev.nfc.NfcInvite.offered!!.startsWith("FLT1:"))
        rule.onNodeWithText("Team code via NFC").assertIsDisplayed()
        rule.onNodeWithText("back to back", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Share by NFC").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Stop sharing by NFC").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)
        rule.onNodeWithText("Team code via NFC").assertDoesNotExist()
        rule.onNodeWithText("Share by NFC").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun the_guest_code_goes_by_nfc_at_once_until_stopped_and_again_on_request() {
        showWithNfc()
        rule.onNodeWithText("Guest code via NFC").assertIsDisplayed()
        rule.onNodeWithText("back to back", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Share by NFC").assertDoesNotExist()
        assertTrue(fairylight.sunken.dev.nfc.NfcInvite.offered!!.startsWith("https://fairylight.sunken.dev/e#"))

        rule.onNodeWithText("Stop").assertIsDisplayed().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Guest code via NFC").assertDoesNotExist()
        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)
        // Stopped stays stopped while the screen is open, also across the team tab.
        rule.onNodeWithText("Team code").performClick()
        rule.onNodeWithText("Guest code").performClick()
        rule.waitForIdle()
        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)

        rule.onNodeWithText("Share by NFC").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Guest code via NFC").assertIsDisplayed()
        rule.onNodeWithText("Share by NFC").assertDoesNotExist()
        assertTrue(fairylight.sunken.dev.nfc.NfcInvite.offered!!.startsWith("https://fairylight.sunken.dev/e#"))
    }

    private val saysStopped = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion) and androidx.compose.ui.test.hasContentDescription("Sharing by NFC stopped")

    /** For the next [millis], screen readers never hear that sharing stopped. */
    private fun assertNeverSaysStopped(millis: Long = 3_000) {
        repeat((millis / 100).toInt()) {
            rule.mainClock.advanceTimeBy(100)
            rule.onNode(saysStopped).assertDoesNotExist()
        }
    }

    @Test
    fun sharing_again_right_after_stop_is_never_followed_by_stopped() {
        showWithNfc()
        rule.mainClock.autoAdvance = false

        rule.onNodeWithText("Stop").performClick()
        rule.mainClock.advanceTimeBy(200)
        rule.onNodeWithText("Share by NFC").performClick()
        assertNeverSaysStopped()

        rule.onNodeWithText("Stop").performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNode(saysStopped).assertExists()
        rule.onNodeWithText("Share by NFC").performClick()
        rule.mainClock.advanceTimeBy(50)
        rule.onNode(saysStopped).assertDoesNotExist()
        assertNeverSaysStopped()
    }

    @Test
    fun the_other_tab_never_says_stopped() {
        showWithNfc()
        rule.mainClock.autoAdvance = false

        rule.onNodeWithText("Stop").performClick()
        rule.mainClock.advanceTimeBy(200)
        rule.onNodeWithText("Team code").performClick()
        assertNeverSaysStopped()

        rule.onNodeWithText("Guest code").performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Share by NFC").performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Stop").performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNode(saysStopped).assertExists()
        rule.onNodeWithText("Team code").performClick()
        rule.mainClock.advanceTimeBy(50)
        rule.onNode(saysStopped).assertDoesNotExist()
        assertNeverSaysStopped()
    }

    @Test
    fun stopping_is_said_to_screen_readers_and_leaves_no_stop_behind() {
        showWithNfc()
        rule.mainClock.autoAdvance = false

        rule.onNodeWithText("Stop").performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNode(saysStopped).assertExists()
        rule.mainClock.advanceTimeBy(2_500)
        rule.onNode(saysStopped).assertDoesNotExist()
    }

    /** Keyboard focus only: in touch mode, which TalkBack keeps, no focus moves to a button. */
    @Test
    fun focus_goes_to_the_control_that_takes_the_place_of_the_one_pressed() {
        val keyboard = object : androidx.compose.ui.input.InputModeManager {
            override val inputMode = androidx.compose.ui.input.InputMode.Keyboard
            override fun requestInputMode(inputMode: androidx.compose.ui.input.InputMode) = true
        }
        rule.setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides keyboard) {
                FairylightTheme { CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}, offerByNfc = true) }
            }
        }

        rule.onNodeWithText("Stop").performClick()
        rule.onNodeWithText("Share by NFC").assertIsFocused()
        rule.onNodeWithText("Share by NFC").performClick()
        rule.onNodeWithText("Stop").assertIsFocused()

        rule.onNodeWithText("Team code").performClick()
        rule.onNodeWithText("Share by NFC").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Slide or hold to share").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.onNodeWithText("Team code via NFC").assertIsDisplayed()
        rule.onNodeWithText("Stop").assertIsFocused()
        rule.onNodeWithText("Stop").performClick()
        rule.onNodeWithText("Share by NFC").assertIsFocused()
    }

    @Test
    fun stopping_the_guest_code_by_nfc_lasts_through_turning_the_phone() {
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(rule)
        restoration.setContent { FairylightTheme { CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}, offerByNfc = true) } }
        rule.onNodeWithText("Stop").performClick()

        restoration.emulateSavedInstanceStateRestore()

        rule.onNodeWithText("Guest code via NFC").assertDoesNotExist()
        rule.onNodeWithText("Share by NFC").assertIsDisplayed()
    }

    @Test
    fun the_nfc_popup_is_announced_politely_and_is_no_dialog() {
        showWithNfc()
        val live = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, androidx.compose.ui.semantics.LiveRegionMode.Polite)
        rule.onNode(androidx.compose.ui.test.hasText("Guest code via NFC") and live).assertIsDisplayed()
        rule.onNode(androidx.compose.ui.test.isDialog()).assertDoesNotExist()
        rule.onNodeWithContentDescription("Stop sharing by NFC").assertHasClickAction()

        rule.onNodeWithText("Stop").performClick()
        // The popup's live region stays while empty: screen readers announce a change of a node they know.
        rule.onNode(live and androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText("Share by NFC"))).assertExists()
        rule.onNodeWithText("Share by NFC").performClick()
        rule.onNode(androidx.compose.ui.test.hasText("Guest code via NFC") and live).assertIsDisplayed()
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
    fun with_nfc_off_the_popup_says_so_and_leads_to_the_nfc_settings() {
        var nfcOn by androidx.compose.runtime.mutableStateOf(false)
        rule.setContent {
            FairylightTheme { CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}, offerByNfc = true, nfcOn = nfcOn, onTurnOnNfc = { calls += "nfc settings" }) }
        }

        rule.onNodeWithText("NFC is off").assertIsDisplayed()
        rule.onNodeWithText("Guest code via NFC").assertDoesNotExist()
        val code = rule.onNodeWithContentDescription("Guest code for Kellerparty").getBoundsInRoot()
        rule.onNodeWithContentDescription("Turn on NFC").assertIsDisplayed().assert(androidx.compose.ui.test.hasText("Turn on")).performClick()
        assertEquals(listOf("nfc settings"), calls)

        nfcOn = true
        rule.onNodeWithText("Guest code via NFC").assertIsDisplayed()
        rule.onNodeWithText("NFC is off").assertDoesNotExist()
        assertEquals("nothing moves", code, rule.onNodeWithContentDescription("Guest code for Kellerparty").getBoundsInRoot())
    }

    @Test
    fun the_popup_follows_nfc_being_switched_on_and_off_while_the_screen_shows() {
        withNfc(on = false)
        showWholeScreen()

        rule.onNodeWithText("NFC is off").assertIsDisplayed()
        nfcTurns(on = true)
        rule.onNodeWithText("Guest code via NFC").assertIsDisplayed()
        nfcTurns(on = false)
        rule.onNodeWithText("NFC is off").assertIsDisplayed()

        rule.onNodeWithText("Turn on").performClick()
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

        rule.onNodeWithText("Turn on").performClick()

        assertEquals(android.provider.Settings.ACTION_NFC_SETTINGS, shadowApp.nextStartedActivity?.action)
    }

    /** The popup sits above "Go to event", over neither the code nor, once scrolled to the end, the last button. */
    private fun assertPopupClearOfTheCode(popupText: String, codeDescription: String, lastButton: String) {
        val topBar = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).getBoundsInRoot()
        val goToEvent = rule.onNodeWithText("Go to event").assertIsDisplayed().getBoundsInRoot()
        val popup = rule.onNodeWithText(popupText).assertIsDisplayed().getBoundsInRoot()
        val stop = rule.onNodeWithText("Stop").assertIsDisplayed().getBoundsInRoot()
        val code = rule.onNodeWithContentDescription(codeDescription).getBoundsInRoot()
        assertTrue("popup below the top bar: $popup, $topBar", popup.top >= topBar.bottom)
        assertTrue("popup above Go to event: $popup, $goToEvent", popup.bottom <= goToEvent.top + 0.5.dp)
        assertTrue("Stop inside the popup: $stop, $popup", stop.top >= popup.top && stop.bottom <= popup.bottom && stop.right <= popup.right)
        val apart = code.bottom <= popup.top || code.top >= popup.bottom || code.right <= popup.left || code.left >= popup.right
        assertTrue("popup clear of the code: $popup, $code", apart)

        rule.onNode(androidx.compose.ui.test.hasScrollAction() and androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText(lastButton)))
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        val last = rule.onNodeWithText(lastButton).assertIsDisplayed().getBoundsInRoot()
        assertTrue("$lastButton scrolls clear of the popup: $last, $popup", last.bottom <= popup.top)
    }

    private fun the_nfc_popup_never_covers_the_code(fontScale: Float) {
        withNfc()
        showWholeScreen(fontScale)

        // Showing and hiding the popup moves nothing: it has a place of its own, as tall as its tallest form.
        rule.onNodeWithText("Guest code via NFC").assertIsDisplayed()
        val guestCode = rule.onNodeWithContentDescription("Guest code for Kellerparty").getBoundsInRoot()
        rule.onNodeWithText("Stop").performClick()
        rule.onNodeWithText("Guest code via NFC").assertDoesNotExist()
        assertEquals(guestCode, rule.onNodeWithContentDescription("Guest code for Kellerparty").getBoundsInRoot())
        rule.onNodeWithText("Share by NFC").assertIsDisplayed().performClick()
        rule.onNodeWithText("Guest code via NFC").assertIsDisplayed()
        assertEquals(guestCode, rule.onNodeWithContentDescription("Guest code for Kellerparty").getBoundsInRoot())
        assertPopupClearOfTheCode("Guest code via NFC", "Guest code for Kellerparty", "Share")

        rule.onNodeWithText("Team code").performScrollTo().performClick()
        rule.onNodeWithText("Share by NFC").performScrollTo().performClick()
        slideToTheEnd("Slide or hold to share")
        assertPopupClearOfTheCode("Team code via NFC", "Team code for Kellerparty", "New team code version")
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_the_nfc_popup_never_covers_the_code() = the_nfc_popup_never_covers_the_code(1f)

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun upright_with_large_text_the_nfc_popup_never_covers_the_code() = the_nfc_popup_never_covers_the_code(1.5f)

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_the_nfc_popup_never_covers_the_code() = the_nfc_popup_never_covers_the_code(1f)

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_with_large_text_the_nfc_popup_never_covers_the_code() = the_nfc_popup_never_covers_the_code(1.5f)

    @Test
    fun leaving_the_team_tab_ends_sharing_the_team_code_by_nfc() {
        showWithNfc()
        rule.onNodeWithText("Team code").performClick()
        rule.onNodeWithText("Share by NFC").performScrollTo().performClick()
        slideToTheEnd("Slide or hold to share")

        rule.onNodeWithText("Guest code").performScrollTo().performClick()
        rule.waitForIdle()
        val offered = fairylight.sunken.dev.nfc.NfcInvite.offered
        rule.onNodeWithText("Team code").performScrollTo().performClick()
        rule.waitForIdle()

        assertTrue("the guest code instead: ${offered}", offered!!.startsWith("https://fairylight.sunken.dev/e#"))
        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)
        rule.onNodeWithText("Share by NFC").assertExists()
    }

    @Test
    fun entrance_tab_shows_code_and_share_without_warning() {
        show()
        rule.onNodeWithContentDescription("Guest code for Kellerparty").assertIsDisplayed()
        rule.onNodeWithText("Share").performScrollTo().performClick()
        rule.onNodeWithText("Anyone with the code acts as the team", substring = true).assertDoesNotExist()
        assertEquals(listOf("share"), calls)
    }

    @Test
    fun team_code_is_shared_only_after_reading_the_warning_and_sliding_to_the_end() {
        show()
        rule.onNodeWithText("Team code").performClick()
        rule.onNodeWithText("Share or print the team code").performScrollTo().performClick()
        rule.onNodeWithText("Anyone with this code acts as your awareness team", substring = true).assertIsDisplayed()
        val slider = rule.onNodeWithContentDescription("Slide or hold to share")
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
        rule.onNodeWithText("Team code").performClick()
        rule.onNodeWithText("Anyone with the code acts as the team", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Share").assertDoesNotExist()
        rule.onNodeWithText("Version 1", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("New team code version").performScrollTo().performClick()
        rule.onNodeWithText("lose all team messages", substring = true).assertIsDisplayed()
        val slider = rule.onNodeWithContentDescription("Slide or hold to make a new version")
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
        val target = rule.onNodeWithText(button).performScrollTo().assertIsDisplayed().getBoundsInRoot()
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
            listOf("Guest code", "Team code", "Share", "Guest code via NFC", "Stop").forEach { assertInFullBeside("Guest code for Kellerparty", it) }
        }
        rule.onNodeWithText("Team code").performScrollTo().performClick()
        assertWholeCodeFillsTheHeight("Team code for Kellerparty")
        rule.onNodeWithText("Anyone with the code acts as the team", substring = true).performScrollTo().assertIsDisplayed()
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
        rule.onNodeWithText("Team code").performClick()

        rule.onNodeWithText("Share by NFC").performScrollTo()
        val share = rule.onNodeWithText("Share or print the team code").getBoundsInRoot()
        val nfc = rule.onNodeWithText("Share by NFC").getBoundsInRoot()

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

    /** On a short phone below its system bars, the whole code shows between the tabs and the NFC popup, without scrolling. */
    private fun the_whole_code_shows_above_the_nfc_popup_on_a_short_phone(fontScale: Float) {
        withNfc()
        showWholeScreen(fontScale)
        withSystemBars()

        val topBar = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).getBoundsInRoot()
        val goToEvent = rule.onNodeWithText("Go to event").getBoundsInRoot()
        val root = rule.onRoot().getBoundsInRoot()
        assertTrue("the bars take their room: $topBar, $goToEvent, $root", topBar.bottom >= 64.dp + 24.dp - 0.5.dp && goToEvent.bottom <= root.bottom - 48.dp + 0.5.dp)
        val tabs = rule.onNodeWithText("Team code").getBoundsInRoot()
        val popup = rule.onNodeWithText("Guest code via NFC").assertIsDisplayed().getBoundsInRoot()
        val code = rule.onNodeWithContentDescription("Guest code for Kellerparty")
        val whole = code.getUnclippedBoundsInRoot()
        assertTrue("whole code $whole between the tabs $tabs and the popup $popup", whole.top >= tabs.bottom && whole.bottom <= popup.top)
        assertEquals("code not cut", whole.height.value, code.getBoundsInRoot().height.value, 0.5f)
        assertTrue("code at least ${QR_MIN_SIZE}: $whole", whole.height >= QR_MIN_SIZE - 0.5.dp)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun on_a_short_phone_the_whole_code_shows_above_the_nfc_popup() = the_whole_code_shows_above_the_nfc_popup_on_a_short_phone(1f)

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun on_a_short_phone_with_large_text_the_whole_code_shows_above_the_nfc_popup() = the_whole_code_shows_above_the_nfc_popup_on_a_short_phone(1.5f)

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun on_a_short_phone_with_very_large_text_the_whole_code_shows_above_the_nfc_popup() = the_whole_code_shows_above_the_nfc_popup_on_a_short_phone(2f)

    /** Where the tabs, the tab's [buttons] and the code are. */
    private fun placesOf(codeDescription: String, vararg buttons: String) =
        (listOf("Guest code", "Team code") + buttons).map { rule.onNodeWithText(it).getBoundsInRoot() } + rule.onNodeWithContentDescription(codeDescription).getBoundsInRoot()

    /** From the first frame on, starting and stopping NFC on either tab moves neither the tabs, the buttons nor the code. */
    private fun starting_and_stopping_nfc_moves_nothing(fontScale: Float) {
        withNfc()
        rule.mainClock.autoAdvance = false
        showWholeScreen(fontScale)
        val firstFrame = placesOf("Guest code for Kellerparty", "Share")
        rule.mainClock.advanceTimeBy(1_000)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()

        val guest = placesOf("Guest code for Kellerparty", "Share")
        assertEquals("after the first frame", firstFrame, guest)
        rule.onNodeWithText("Stop").performClick()
        assertEquals("stopped", guest, placesOf("Guest code for Kellerparty", "Share"))
        rule.onNodeWithText("Share by NFC").performClick()
        assertEquals("started again", guest, placesOf("Guest code for Kellerparty", "Share"))

        rule.onNodeWithText("Team code").performClick()
        rule.onNodeWithText("Share by NFC").performScrollTo()
        val team = placesOf("Team code for Kellerparty", "Share or print the team code", "New team code version")
        rule.onNodeWithText("Share by NFC").performClick()
        slideToTheEnd("Slide or hold to share")
        rule.onNodeWithText("Team code via NFC").assertIsDisplayed()
        assertEquals("sharing the team code", team, placesOf("Team code for Kellerparty", "Share or print the team code", "New team code version"))
        rule.onNodeWithText("Stop").performClick()
        assertEquals("stopped", team, placesOf("Team code for Kellerparty", "Share or print the team code", "New team code version"))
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
}
