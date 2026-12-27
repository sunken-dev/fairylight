package fairylight.sunken.dev.a11y

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.core.MessageId
import fairylight.core.ShownPublicAlert
import fairylight.sunken.dev.OpenRequest
import fairylight.sunken.dev.OpenTarget
import fairylight.sunken.dev.profile.UserProfile
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.setup.VendorFamily
import fairylight.sunken.dev.setup.guideSteps
import fairylight.sunken.dev.ui.guest.GuestHomeScreen
import fairylight.sunken.dev.ui.guest.GuestUi
import fairylight.sunken.dev.ui.practice.PracticeScreen
import fairylight.sunken.dev.ui.practice.TutorialStep
import fairylight.sunken.dev.ui.settings.EventSettingsState
import fairylight.sunken.dev.ui.settings.HelpAndAppScreen
import fairylight.sunken.dev.ui.settings.MemberChoice
import fairylight.sunken.dev.ui.settings.SettingsActions
import fairylight.sunken.dev.ui.settings.SettingsUi
import fairylight.sunken.dev.ui.settings.SwitchSetting
import fairylight.sunken.dev.ui.settings.ThisPhoneScreen
import fairylight.sunken.dev.ui.settings.SettingsScreen
import fairylight.sunken.dev.ui.setup.SetupBanner
import fairylight.sunken.dev.ui.setup.SetupGuideContent
import fairylight.sunken.dev.ui.team.NetworkScreen
import fairylight.sunken.dev.ui.team.TeamHomeScreen
import fairylight.sunken.dev.ui.team.TeamUi
import fairylight.sunken.dev.ui.theme.FairylightTheme
import fairylight.sunken.dev.ui.welcome.WelcomeScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Every actionable element on every screen has a label and a touch target of at least
 * 48 dp (Material and WCAG 2.5.8 guidance). The screen is tall so every element is laid out.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h2400dp")
class AccessibilityChecksTest {
    @get:Rule
    val rule = createComposeRule()

    private val sent = GuestUi(GuestAlertState(phase = GuestPhase.SENT, alertId = MessageId(1), noPeersNearby = true, showFallback = true), false, canAddWristNumber = true)

    private fun check(content: @Composable () -> Unit) {
        rule.setContent { FairylightTheme(content) }
        val minPx = with(rule.density) { 48.dp.toPx() } - 0.5f
        val problems = mutableListOf<String>()
        fun visit(node: SemanticsNode) {
            val actionable = node.config.getOrNull(SemanticsActions.OnClick) != null
            if (actionable) {
                val label = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
                    ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString()
                    ?: node.children.firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.Text)?.joinToString() }
                val bounds = node.touchBoundsInRoot
                if (label.isNullOrBlank()) problems += "unlabelled clickable at $bounds"
                if (bounds.width < minPx || bounds.height < minPx) problems += "small target '$label' $bounds"
            }
            node.children.forEach(::visit)
        }
        visit(rule.onRoot(useUnmergedTree = false).fetchSemanticsNode())
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun welcome() = check { WelcomeScreen(onStart = {}) }

    @Test
    fun guest_home_with_open_alert() = check {
        GuestHomeScreen(sent, practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {},
            setupStep = SetupStep.BLUETOOTH)
    }

    @Test
    fun practice_with_guide() = check {
        PracticeScreen(sent, TutorialStep.WATCH_STATES, {}, {}, {}, {}, {}, {}, {})
    }

    @Test
    fun practice_done() = check {
        PracticeScreen(sent, TutorialStep.DONE, {}, {}, {}, {}, {}, {}, {})
    }

    @Test
    fun setup_vendor_step() = check {
        val steps = guideSteps(36, VendorFamily.XIAOMI)
        SetupGuideContent(steps, SetupStep.VENDOR, steps.takeWhile { it != SetupStep.VENDOR }.toSet(), false, VendorFamily.XIAOMI, {}, {}, {})
    }

    @Test
    fun settings() = check {
        val ui = SettingsUi(event = EventSettingsState.TEAM, info = team.event, profile = UserProfile("Kim", "they/them"), status = MemberChoice(busy = false), canSwitchToGuest = true)
        SettingsScreen(ui, onBack = {}, actions = SettingsActions())
    }

    @Test
    fun this_phone() = check {
        val ui = SettingsUi(event = EventSettingsState.TEAM, shareBattery = SwitchSetting(true), wifiRangeExtender = SwitchSetting(true))
        ThisPhoneScreen(ui, onBack = {}, onAlertSettings = {}, onShareBattery = {}, onWifiRangeExtender = {}, onSetupGuide = {})
    }

    @Test
    fun help_and_app() = check {
        HelpAndAppScreen(EventSettingsState.TEAM, onBack = {}, onGuestTour = {}, onTeamTour = {}, onShareApp = {}, onEventHistory = {}, onAboutTapped = {}, onAttribution = {})
    }

    private val team = fairylight.sunken.dev.crypto.EventKeys.newEvent(
        fairylight.core.event.EventInfo(fairylight.core.EventId(1), "Kellerparty", 0, 3_600_000, 1, listOf("Bar", "Garden")),
    )

    @Test
    fun scan_result_refused() = check {
        fairylight.sunken.dev.ui.scan.ScanResultContent(
            fairylight.sunken.dev.event.ScanOutcome.Refused(fairylight.sunken.dev.event.RefusalReason.NO_SCREEN_LOCK), {}, {}, {},
        )
    }

    @Test
    fun scan_result_joined() = check {
        fairylight.sunken.dev.ui.scan.ScanResultContent(
            fairylight.sunken.dev.event.ScanOutcome.Joined(fairylight.sunken.dev.event.EventMode.Team(team), clockWarning = true, conflict = true), {}, {}, {},
        )
    }

    @Test
    fun new_event() {
        val aead = com.google.crypto.tink.KeysetHandle.generateNew(
            com.google.crypto.tink.aead.PredefinedAeadParameters.AES256_GCM, fairylight.sunken.dev.crypto.EventKeys.config,
        ).getPrimitive(fairylight.sunken.dev.crypto.EventKeys.config, com.google.crypto.tink.Aead::class.java)
        val repo = fairylight.sunken.dev.event.EventRepository(fairylight.sunken.dev.event.EventStore(null, aead)) { 0L }
        val vm = fairylight.sunken.dev.ui.organizer.NewEventViewModel(repo, wallClock = { 0L }, defaultZones = listOf("Meeting point", "Bar", "Main room"), defaultEnd = 3_600_000L)
        check { fairylight.sunken.dev.ui.organizer.NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) }
    }

    @Test
    fun codes() = check { fairylight.sunken.dev.ui.organizer.CodesContent(team, {}, {}) }

    @Test
    fun team_home() = check { fairylight.sunken.dev.ui.team.TeamHomeScreen(team, deviceSecure = false, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) }

    @Test
    fun team_home_with_a_message_to_guests() = check {
        val ui = TeamUi.EMPTY.copy(publicAlerts = listOf(ShownPublicAlert(MessageId(1), 0, "Bar closes at 2")))
        TeamHomeScreen(team, deviceSecure = true, ui = ui, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
    }

    @Test
    fun team_home_people() {
        check { TeamHomeScreen(team, deviceSecure = true, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}, open = OpenRequest(OpenTarget.TEAM_STATUS, 1)) }
        rule.onNodeWithText("Missing person").assertIsDisplayed()
    }

    @Test
    fun beacons_and_network() = check {
        NetworkScreen(team.event, emptyList(), wallNow = 0, onBack = {}, onSetUpBeacon = {}, onUseAsBeacon = {}, onChangeZone = { _, _ -> })
    }

    @Test
    fun meter_card() = check { fairylight.sunken.dev.ui.debug.MeterCard(trend = fairylight.core.ble.Trend.WARMER, rssi = -60) }
}
