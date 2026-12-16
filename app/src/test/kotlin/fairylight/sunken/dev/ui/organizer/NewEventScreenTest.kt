package fairylight.sunken.dev.ui.organizer

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.PredefinedAeadParameters
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.event.EventRepository
import fairylight.sunken.dev.event.EventStore
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NewEventScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun says_that_the_codes_last_beyond_the_party_end_and_why() {
        val aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config).getPrimitive(EventKeys.config, Aead::class.java)
        val vm = NewEventViewModel(EventRepository(EventStore(null, aead)) { 0L }, wallClock = { 0L }, defaultEnd = 3_600_000L)
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }
        rule.onNodeWithText("keeps working 4 hours after the party ends", substring = true).performScrollTo()
    }

    @Test
    fun loud_alarms_switch_off_silent_ones() {
        val aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config).getPrimitive(EventKeys.config, Aead::class.java)
        val vm = NewEventViewModel(EventRepository(EventStore(null, aead)) { 0L }, wallClock = { 0L }, defaultEnd = 3_600_000L)
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }
        rule.onNodeWithText("Silent alarms").performScrollTo().performClick()
        rule.onNodeWithText("Phones ring at full volume, even in silent mode.").performScrollTo()
        rule.onNodeWithText("Loud alarms").performScrollTo().performClick()
        org.junit.Assert.assertEquals(false, vm.state.value.silentAlarms)
        org.junit.Assert.assertEquals(true, vm.state.value.loudAlarms)
    }

    @Test
    fun the_network_check_says_what_a_shorter_one_costs() {
        val aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config).getPrimitive(EventKeys.config, Aead::class.java)
        val vm = NewEventViewModel(EventRepository(EventStore(null, aead)) { 0L }, wallClock = { 0L }, defaultEnd = 3_600_000L)
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }
        rule.onNodeWithText("Network report every 5 min").performScrollTo()
        rule.onNodeWithText("Shorter uses more battery. 5 min fits most.").performScrollTo()
        vm.setHeartbeatMinutes(2)
        rule.onNodeWithText("Network report every 2 min").performScrollTo()
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Network report") and androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "every 2 min")).assertExists()
        vm.setHeartbeatMinutes(1)
        rule.onNodeWithText("Network report every minute").performScrollTo()
    }
}
