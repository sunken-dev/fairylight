package fairylight.sunken.dev.ui.organizer

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.PredefinedAeadParameters
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.event.EventRepository
import fairylight.sunken.dev.event.EventStore
import fairylight.sunken.dev.ui.theme.FairylightTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import fairylight.sunken.dev.ui.common.controlsInLiveRegions

@RunWith(AndroidJUnit4::class)
class NewEventScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private fun newViewModel(zones: List<String> = listOf("Meeting point", "Bar"), now: Long = 0L, end: Long = 3_600_000L): NewEventViewModel {
        val aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config).getPrimitive(EventKeys.config, Aead::class.java)
        return NewEventViewModel(EventRepository(EventStore(null, aead)) { now }, wallClock = { now }, defaultZones = zones, defaultEnd = end)
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w360dp-h640dp")
    fun create_without_zones_shows_the_problem_at_the_zones() {
        val vm = newViewModel(zones = emptyList())
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }

        rule.onNodeWithText("Create event").performClick()

        rule.onNodeWithText("Add at least one zone.").assertIsDisplayed()
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w360dp-h640dp")
    fun create_with_an_end_in_the_past_shows_the_problem_at_the_end_and_scrolls_back_to_it() {
        val vm = newViewModel(now = 10 * 3_600_000L, end = 3_600_000L)
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }
        rule.onNodeWithText("New zone").performScrollTo()

        rule.onNodeWithText("Create event").performClick()

        rule.onNodeWithText("The end must be in the future.").assertIsDisplayed()
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w360dp-h640dp")
    fun create_without_a_name_marks_the_name() {
        val vm = newViewModel()
        vm.setName("")
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }

        rule.onNodeWithText("Create event").performClick()

        rule.onNodeWithText("Give the event a name.").assertIsDisplayed()
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w360dp-h640dp")
    fun create_without_a_screen_lock_says_so_next_to_the_button() {
        val vm = newViewModel()
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { false }, onCreated = {}, onBack = {}) } }

        rule.onNodeWithText("Create event").performClick()

        rule.onNodeWithText("Team mode needs a screen lock", substring = true).assertIsDisplayed()
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w360dp-h640dp")
    fun a_failed_create_moves_the_focus_to_the_missing_name() {
        val vm = newViewModel()
        vm.setName("")
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }

        rule.onNodeWithText("Create event").performClick()

        rule.onNode(isFocused()).assert(hasText("Event name"))
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w360dp-h640dp")
    fun a_failed_create_moves_the_focus_to_the_end_in_the_past_and_names_the_problem_there() {
        val vm = newViewModel(now = 10 * 3_600_000L, end = 3_600_000L)
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }

        rule.onNodeWithText("Create event").performClick()

        rule.onNode(isFocused()).assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, "The end must be in the future."))
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w360dp-h640dp")
    fun a_failed_create_moves_the_focus_to_the_zones_when_there_are_none() {
        val vm = newViewModel(zones = emptyList())
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }

        rule.onNodeWithText("Create event").performClick()

        rule.onNode(isFocused()).assert(hasText("New zone"))
    }

    @Test
    fun the_problem_next_to_the_button_is_announced_by_the_live_region_that_was_already_there() {
        val vm = newViewModel()
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { false }, onCreated = {}, onBack = {}) } }
        val regions = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).fetchSemanticsNodes().map { it.id }

        rule.onNodeWithText("Create event").performClick()

        val region = rule.onNode(fairylight.sunken.dev.ui.common.liveAreaSaying("Team mode needs a screen lock", substring = true)).fetchSemanticsNode()
        org.junit.Assert.assertTrue("${region.id} in $regions", region.id in regions)
    }

    @Test
    fun the_problem_next_to_the_button_is_announced_without_the_button() {
        val vm = newViewModel()
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { false }, onCreated = {}, onBack = {}) } }

        rule.onNodeWithText("Create event").performClick()

        org.junit.Assert.assertEquals(emptyList<String>(), rule.controlsInLiveRegions())
    }

    @Test
    fun the_only_selected_way_for_guests_to_tell_who_they_are_shows_as_selected_and_not_disabled() {
        val vm = newViewModel()
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }

        rule.onNodeWithText("Wristband number").performScrollTo()
            .assertIsSelected()
            .assertIsEnabled()
    }

    @Test
    fun switching_off_the_only_selected_way_keeps_it_and_says_one_stays_on() {
        val vm = newViewModel()
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }

        rule.onNodeWithText("Wristband number").performScrollTo().performClick()

        rule.onNodeWithText("Wristband number").assertIsSelected()
        rule.onNode(hasText("One of them stays on.", substring = true) and SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).assertExists()
    }

    private fun colorOf(text: String): androidx.compose.ui.graphics.Color {
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        rule.onNodeWithText(text, useUnmergedTree = true).performScrollTo()
            .fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single().layoutInput.style.color
    }

    @Test
    fun sections_stand_out_from_settings_and_hints_step_back() {
        var scheme: androidx.compose.material3.ColorScheme? = null
        rule.setContent {
            FairylightTheme {
                scheme = androidx.compose.material3.MaterialTheme.colorScheme
                NewEventScreen(newViewModel(), deviceSecure = { true }, onCreated = {}, onBack = {})
            }
        }

        org.junit.Assert.assertEquals(scheme!!.primary, colorOf("Event ends"))
        org.junit.Assert.assertEquals(scheme!!.primary, colorOf("Zones"))
        org.junit.Assert.assertEquals(scheme!!.onSurfaceVariant, colorOf("Otherwise a report gets the reporter's last zone."))
        org.junit.Assert.assertEquals(scheme!!.onSurfaceVariant, colorOf("Optional. Only the team can read it."))
    }

    @Test
    fun says_that_the_codes_last_beyond_the_party_end_and_why() {
        val aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config).getPrimitive(EventKeys.config, Aead::class.java)
        val vm = NewEventViewModel(EventRepository(EventStore(null, aead)) { 0L }, wallClock = { 0L }, defaultZones = listOf("Meeting point", "Bar", "Main room"), defaultEnd = 3_600_000L)
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }
        rule.onNodeWithText("keeps working 4 hours after the event ends", substring = true).performScrollTo()
    }

    @Test
    fun loud_alarms_switch_off_silent_ones() {
        val aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config).getPrimitive(EventKeys.config, Aead::class.java)
        val vm = NewEventViewModel(EventRepository(EventStore(null, aead)) { 0L }, wallClock = { 0L }, defaultZones = listOf("Meeting point", "Bar", "Main room"), defaultEnd = 3_600_000L)
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }
        rule.onNodeWithText("Silent alerts").performScrollTo().performClick()
        rule.onNodeWithText("Phones ring at full volume, even in silent mode.").performScrollTo()
        rule.onNodeWithText("Loud alerts").performScrollTo().performClick()
        org.junit.Assert.assertEquals(false, vm.state.value.silentAlarms)
        org.junit.Assert.assertEquals(true, vm.state.value.loudAlarms)
    }

    @Test
    fun missing_persons_are_a_switch_that_is_on_until_turned_off() {
        val aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config).getPrimitive(EventKeys.config, Aead::class.java)
        val vm = NewEventViewModel(EventRepository(EventStore(null, aead)) { 0L }, wallClock = { 0L }, defaultZones = listOf("Meeting point", "Bar", "Main room"), defaultEnd = 3_600_000L)
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }
        val row = hasText("Missing persons") and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Switch)
        rule.onNodeWithText("Team phones can report missing people.").performScrollTo()
        rule.onNode(row).assertIsOn().performClick()
        rule.onNode(row).assertIsOff()
        org.junit.Assert.assertEquals(false, vm.state.value.missingPersons)
    }

    @Test
    fun the_network_check_says_what_a_shorter_one_costs() {
        val aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config).getPrimitive(EventKeys.config, Aead::class.java)
        val vm = NewEventViewModel(EventRepository(EventStore(null, aead)) { 0L }, wallClock = { 0L }, defaultZones = listOf("Meeting point", "Bar", "Main room"), defaultEnd = 3_600_000L)
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }
        rule.onNodeWithText("Network report every 5 min").performScrollTo()
        rule.onNodeWithText("Shorter uses more battery. 5 min fits most.").performScrollTo()
        vm.setHeartbeatMinutes(2)
        rule.onNodeWithText("Network report every 2 min").performScrollTo()
        rule.onNode(androidx.compose.ui.test.hasContentDescription("Network report") and androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "every 2 min")).assertExists()
        vm.setHeartbeatMinutes(1)
        rule.onNodeWithText("Network report every minute").performScrollTo()
    }

    @Test
    fun the_zone_limits_it_names_are_the_ones_it_enforces() {
        val aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config).getPrimitive(EventKeys.config, Aead::class.java)
        val vm = NewEventViewModel(EventRepository(EventStore(null, aead)) { 0L }, wallClock = { 0L }, defaultZones = listOf("Meeting point", "Bar", "Main room"), defaultEnd = 3_600_000L)
        repeat(EventInfo.MAX_NEW_ZONES - vm.state.value.zones.size) { vm.addZone("Zone $it") }
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }

        rule.onNodeWithText("Zones: ${EventInfo.MAX_NEW_ZONES} / ${EventInfo.MAX_NEW_ZONES} · max. ${EventInfo.MAX_NEW_ZONE_LENGTH} characters").performScrollTo()
        rule.onNodeWithText("New zone").performTextInput("One more")
        rule.onNodeWithText("New zone").performImeAction()

        rule.onNodeWithText("At most ${EventInfo.MAX_NEW_ZONES} zones.").performScrollTo()
    }

    @Test
    fun the_name_limit_it_names_is_the_one_it_enforces() {
        val aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config).getPrimitive(EventKeys.config, Aead::class.java)
        val vm = NewEventViewModel(EventRepository(EventStore(null, aead)) { 0L }, wallClock = { 0L }, defaultZones = listOf("Meeting point", "Bar", "Main room"), defaultEnd = 3_600_000L)
        vm.setName("x".repeat(EventInfo.MAX_NAME_LENGTH + 1))
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }

        rule.onNodeWithText("Create event").performClick()

        rule.onNodeWithText("The name can have at most ${EventInfo.MAX_NAME_LENGTH} characters.").performScrollTo()
    }

    @Test
    fun what_guests_can_tell_the_team_is_optional_and_private() {
        val aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config).getPrimitive(EventKeys.config, Aead::class.java)
        val vm = NewEventViewModel(EventRepository(EventStore(null, aead)) { 0L }, wallClock = { 0L }, defaultZones = listOf("Bar"), defaultEnd = 3_600_000L)

        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }

        rule.onNodeWithText("Optional. Only the team can read it.").performScrollTo()
    }

    @Test
    fun the_zone_switch_says_which_zone_a_report_gets_otherwise() {
        val aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config).getPrimitive(EventKeys.config, Aead::class.java)
        val vm = NewEventViewModel(EventRepository(EventStore(null, aead)) { 0L }, wallClock = { 0L }, defaultZones = listOf("Bar"), defaultEnd = 3_600_000L)

        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }

        rule.onNodeWithText("Reporters can change the zone").performScrollTo()
        rule.onNodeWithText("Otherwise a report gets the reporter's last zone.").performScrollTo()
    }

    @Test
    fun the_help_point_is_one_choice_among_the_zones_or_none() {
        val vm = newViewModel(zones = listOf("Meeting point", "Bar"))
        vm.setHelpPoint("Bar")
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }
        rule.onNodeWithText("Guests are told to go here when the team cannot be reached or does not answer.", substring = true).performScrollTo()
        val helpPoint = { name: String -> hasText(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton) }

        rule.onNode(helpPoint("Bar")).performScrollTo().assertIsSelected()
        rule.onNode(helpPoint("None")).performScrollTo().performClick()

        org.junit.Assert.assertEquals(null, vm.state.value.helpPoint)
        rule.onNode(helpPoint("None")).assertIsSelected()
    }

    private fun openEndPicker(button: SemanticsMatcher, end: Long = 3_600_000L, now: Long = 0L) {
        val vm = newViewModel(end = end, now = now)
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }
        rule.onNode(button and hasClickAction()).performScrollTo().performClick()
    }

    private companion object {
        /** Thursday, January 29, 1970, 12:00 UTC: in the month's fifth week. */
        const val LATE_IN_JANUARY = 28 * 86_400_000L + 12 * 3_600_000L
        const val DECEMBER_1_2026 = 1_796_083_200_000L
        /** Monday, December 21, 2026, 12:00 UTC: in the month's fourth week. */
        const val DECEMBER_21_2026 = DECEMBER_1_2026 + 20 * 86_400_000L + 12 * 3_600_000L
    }

    private fun assertInside(inner: androidx.compose.ui.unit.DpRect, outer: androidx.compose.ui.unit.DpRect, what: String) {
        val slack = 0.5.dp
        assertTrue("$what: $inner inside $outer", inner.left >= outer.left - slack && inner.right <= outer.right + slack && inner.top >= outer.top - slack && inner.bottom <= outer.bottom + slack)
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w914dp-h411dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun held_sideways_the_end_date_opens_as_a_calendar_scrolled_to_the_chosen_day_above_the_buttons() {
        assertChosenDayOpensInViewAboveTheButtons()
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w914dp-h357dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun held_sideways_on_a_low_screen_the_chosen_day_still_opens_above_the_buttons() {
        assertChosenDayOpensInViewAboveTheButtons()
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w914dp-h411dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun held_sideways_a_month_that_fits_opens_unscrolled_with_its_name_and_weekdays() {
        openEndPicker(hasText("2026", substring = true), end = DECEMBER_21_2026, now = DECEMBER_1_2026)

        val calendar = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasAnyAncestor(isDialog()))
        val visible = calendar.getBoundsInRoot()
        val cancel = rule.onNodeWithText("Cancel").getBoundsInRoot()
        for (part in listOf(hasText("December 2026"), hasContentDescription("Monday"), hasText("December 21, 2026", substring = true) and hasClickAction())) {
            val node = rule.onNode(part and hasAnyAncestor(isDialog())).fetchSemanticsNode()
            val top = with(rule.density) { node.positionInRoot.y.toDp() }
            val bottom = top + with(rule.density) { node.size.height.toDp() }
            assertTrue("$part from $top to $bottom within $visible", top >= visible.top && bottom <= visible.bottom && bottom <= cancel.top)
        }
        rule.onNode(hasContentDescription("Switch to text input mode")).assertIsDisplayed()
    }

    private fun assertChosenDayOpensInViewAboveTheButtons() {
        openEndPicker(hasText("1970", substring = true), end = LATE_IN_JANUARY)

        val cancel = rule.onNodeWithText("Cancel").assertIsDisplayed().getBoundsInRoot()
        val chosen = rule.onNode(hasText("January 29, 1970", substring = true) and hasClickAction()).assertIsDisplayed().getBoundsInRoot()
        assertTrue("$chosen above $cancel", chosen.bottom <= cancel.top)
        rule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).assertDoesNotExist()
        rule.onNodeWithText("Select date").assertDoesNotExist()
        rule.onNode(hasContentDescription("Switch to text input mode")).assertExists()
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w914dp-h411dp-land")
    fun held_sideways_switching_to_typing_waits_for_a_tap_on_the_field() {
        openEndPicker(hasText("1970", substring = true))

        rule.onNode(hasContentDescription("Switch to text input mode")).performScrollTo().performClick()

        rule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).assertExists()
        rule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()) and isFocused()).assertDoesNotExist()
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w411dp-h914dp-port")
    fun upright_the_end_date_opens_as_a_calendar() {
        openEndPicker(hasText("1970", substring = true))

        rule.onNode(hasText("January 1, 1970", substring = true) and hasClickAction()).assertIsDisplayed()
        rule.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).assertDoesNotExist()
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w914dp-h411dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun held_sideways_the_last_week_of_the_month_scrolls_clear_of_the_date_buttons() {
        openEndPicker(hasText("1970", substring = true))

        val cancel = rule.onNodeWithText("Cancel").assertIsDisplayed().getBoundsInRoot()
        val calendar = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasAnyAncestor(isDialog()))
        assertTrue("the calendar ends above the buttons", calendar.getBoundsInRoot().bottom <= cancel.top)
        calendar.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 10_000f) }
        val lastDay = rule.onNode(hasText("January 31, 1970", substring = true) and hasClickAction()).assertIsDisplayed().getBoundsInRoot()
        assertTrue("$lastDay above $cancel", lastDay.bottom <= cancel.top)
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w914dp-h411dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun held_sideways_the_time_picker_shows_the_time_and_the_whole_clock() {
        openEndPicker(hasText(":", substring = true) and hasSetTextAction().not())

        val dialog = rule.onNode(isDialog()).getBoundsInRoot()
        rule.onNode(hasText("Event ends") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        for (part in listOf("Select hour", "Select minutes", "3 hours", "9 hours")) {
            assertInside(rule.onNode(hasContentDescription(part, substring = part.startsWith("Select"))).assertIsDisplayed().getBoundsInRoot(), dialog, part)
        }
        assertInside(rule.onNode(hasText("OK") and hasAnyAncestor(isDialog())).assertIsDisplayed().getBoundsInRoot(), dialog, "OK")
    }
}
