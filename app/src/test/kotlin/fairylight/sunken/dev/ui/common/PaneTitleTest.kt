package fairylight.sunken.dev.ui.common

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.PredefinedAeadParameters
import fairylight.core.EventId
import fairylight.core.GuestAlertState
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.event.EventRepository
import fairylight.sunken.dev.event.EventStore
import fairylight.sunken.dev.ui.guest.GuestHomeScreen
import fairylight.sunken.dev.ui.guest.GuestUi
import fairylight.sunken.dev.ui.organizer.NewEventScreen
import fairylight.sunken.dev.ui.organizer.NewEventViewModel
import fairylight.sunken.dev.ui.team.TeamHomeScreen
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Screen readers announce each screen by its title when it opens. */
@RunWith(AndroidJUnit4::class)
class PaneTitleTest {
    @get:Rule
    val rule = createComposeRule()

    private fun assertPaneTitle(title: String) {
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)).assertExists()
    }

    @Test
    fun the_guest_home_is_announced() {
        rule.setContent { FairylightTheme { GuestHomeScreen(GuestUi(GuestAlertState(), wristNumberSent = false, canAddWristNumber = true), practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {}) } }

        assertPaneTitle("Fairylight")
    }

    @Test
    fun the_team_home_is_announced() {
        val team = EventKeys.newEvent(EventInfo(EventId(1), "Party", 0, 3_600_000, 1, listOf("Bar")))
        rule.setContent { FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {}) } }

        assertPaneTitle("Party · Team")
    }

    @Test
    fun the_new_event_form_is_announced() {
        val aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config).getPrimitive(EventKeys.config, Aead::class.java)
        val vm = NewEventViewModel(EventRepository(EventStore(null, aead)) { 0L }, wallClock = { 0L }, defaultZones = listOf("Bar"), defaultEnd = 3_600_000L)
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }

        assertPaneTitle("New event")
    }
}
