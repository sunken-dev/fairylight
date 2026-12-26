package fairylight.sunken.dev.ui.organizer

import fairylight.core.event.GuestIdentity
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.PredefinedAeadParameters
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.EventRepository
import fairylight.sunken.dev.event.EventStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NewEventViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val hour = 3_600_000L
    private val now = 1_765_000_000_000L
    private val aead: Aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config)
        .getPrimitive(EventKeys.config, Aead::class.java)
    private val repo = EventRepository(EventStore(null, aead), io = dispatcher) { now }
    private val zones = listOf("Meeting point", "Bar", "Main room")
    private val vm = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, defaultEnd = now + 6 * hour)

    private fun errors() = vm.state.value.errors

    /** Creating runs in the background, which the unconfined test dispatcher finishes at once. */
    private fun NewEventViewModel.createNow(deviceSecure: Boolean): Boolean {
        create(deviceSecure)
        return created.value
    }

    @Test
    fun defaults_are_valid_once_named() {
        vm.setName("")
        assertTrue(NewEventError.NAME_MISSING in errors())
        vm.setName("Kellerparty")
        assertEquals(emptySet<NewEventError>(), errors())
        assertEquals(listOf("Meeting point", "Bar", "Main room"), vm.state.value.zones)
        assertEquals(now + 10 * hour, vm.state.value.expiresAtMillis)
    }

    @Test
    fun untouched_defaults_follow_a_language_change_and_changed_ones_stay() {
        val vm = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, preferredHelpPoint = "Bar", defaultEnd = now + 6 * hour, defaultName = "Party on Sunday")

        vm.useDefaults(listOf("Treffpunkt", "Bar", "Hauptraum"), helpPoint = "Bar", name = "Party am Sonntag")

        assertEquals(listOf("Treffpunkt", "Bar", "Hauptraum"), vm.state.value.zones)
        assertEquals("Bar", vm.state.value.helpPoint)
        assertEquals("Party am Sonntag", vm.state.value.name)

        vm.setName("Sommernacht")
        vm.addZone("Garten")
        vm.useDefaults(zones, helpPoint = "Bar", name = "Party on Sunday")

        assertEquals("Sommernacht", vm.state.value.name)
        assertEquals(listOf("Treffpunkt", "Bar", "Hauptraum", "Garten"), vm.state.value.zones)
    }

    @Test
    fun the_default_zones_are_the_ones_given_in_the_phones_language() {
        val german = listOf("Treffpunkt", "Bar", "Hauptraum")

        val vm = NewEventViewModel(repo, wallClock = { now }, defaultZones = german, defaultEnd = now + 6 * hour)

        assertEquals(german, vm.state.value.zones)
    }

    @Test
    fun what_was_entered_survives_leaving_the_screen_until_the_event_is_created() {
        val draft = kotlinx.coroutines.flow.MutableStateFlow<NewEventState?>(null)
        val first = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, defaultEnd = now + 6 * hour, draft = draft)
        first.setName("Kellerparty")
        first.addZone("Garden")
        first.setPublicAlerts(true)
        val again = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, defaultEnd = now + 6 * hour, draft = draft)
        assertEquals("Kellerparty", again.state.value.name)
        assertTrue("Garden" in again.state.value.zones)
        assertEquals(true, again.state.value.publicAlerts)
        assertEquals(true, again.createNow(deviceSecure = true))
        assertEquals(null, draft.value)
        assertEquals(true, (repo.mode.value as EventMode.Team).team.event.publicAlerts)
    }

    @Test
    fun what_was_entered_survives_the_app_being_ended_in_the_background() {
        val saved = androidx.lifecycle.SavedStateHandle()
        val first = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, defaultEnd = now + 6 * hour, saved = saved)
        first.setName("Kellerparty")
        first.addZone("Garden")
        // What Android keeps of the screen when it ends the app, without the app-wide draft.
        val restored = androidx.lifecycle.SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) })

        val again = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, defaultEnd = now + 6 * hour, saved = restored)

        assertEquals("Kellerparty", again.state.value.name)
        assertTrue("Garden" in again.state.value.zones)
    }

    @Test
    fun every_choice_entered_survives_the_app_being_ended_in_the_background() {
        val saved = androidx.lifecycle.SavedStateHandle()
        val first = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, defaultEnd = now + 7 * hour, saved = saved)
        first.setName("Kellerparty")
        first.setIdentity(GuestIdentity.NAME)
        first.setReporterPicksZone(false)
        first.setPublicAlerts(true)
        first.setTeamChat(false)
        first.setMissingPersons(false)
        first.setRing(AlertRing.LOUD)
        first.setDefaultAlarmSound(true)
        first.setHeartbeatMinutes(2)
        first.setHelpPoint("Main room")

        val again = NewEventViewModel(repo, wallClock = { now }, defaultZones = listOf("Other"), defaultEnd = now, saved = saved)

        assertEquals(first.state.value, again.state.value)
    }

    @Test
    fun a_draft_without_the_newer_choices_loads_with_their_defaults() {
        val saved = androidx.lifecycle.SavedStateHandle(
            mapOf("draft.name" to "Kellerparty", "draft.endMillis" to now + 6 * hour, "draft.zones" to arrayListOf("Bar", "Garden"), "draft.teamChat" to false),
        )

        val restored = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, defaultEnd = now + 6 * hour, saved = saved).state.value

        assertEquals("Kellerparty", restored.name)
        assertEquals(false, restored.teamChat)
        assertEquals(true, restored.missingPersons)
        assertEquals(5, restored.heartbeatMinutes)
        assertEquals("Bar", restored.helpPoint)
        assertEquals(emptySet<NewEventError>(), restored.errors)
    }

    @Test
    fun a_new_event_starts_with_the_choices_of_the_last_one_created_on_this_phone() {
        var last = emptyMap<String, Any>()
        val first = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, defaultEnd = now + 6 * hour, remember = { last = it })
        first.setName("Kellerparty")
        first.addZone("Garden")
        first.removeZone("Bar")
        first.setIdentity(GuestIdentity.NAME)
        first.setReporterPicksZone(false)
        first.setPublicAlerts(true)
        first.setTeamChat(false)
        first.setMissingPersons(false)
        first.setRing(AlertRing.LOUD)
        first.setDefaultAlarmSound(true)
        first.setHeartbeatMinutes(2)
        first.setHelpPoint("Garden")
        assertEquals(true, first.createNow(deviceSecure = true))
        val week = 7 * 24 * hour

        val next = NewEventViewModel(repo, wallClock = { now + week }, defaultZones = zones, preferredHelpPoint = "Bar", last = last).state.value

        assertEquals("the same time of day a week later", first.state.value.copy(endMillis = now + 6 * hour + week), next)
    }

    @Test
    fun the_last_events_end_is_the_next_time_the_clock_shows_it() {
        var last = emptyMap<String, Any>()
        val first = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, defaultEnd = now + 30 * hour, remember = { last = it })
        first.createNow(deviceSecure = true)

        val next = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, last = last)

        assertEquals(now + 6 * hour, next.state.value.endMillis)
    }

    @Test
    fun an_untouched_name_and_untouched_zones_come_from_today_and_the_language_not_from_the_last_event() {
        var last = emptyMap<String, Any>()
        NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, preferredHelpPoint = "Bar", defaultName = "Party on Sunday", remember = { last = it }).createNow(deviceSecure = true)

        val next = NewEventViewModel(repo, wallClock = { now }, defaultZones = listOf("Bar", "Eingang", "Treffpunkt"), preferredHelpPoint = "Bar", defaultName = "Party am Montag", last = last).state.value

        assertEquals("Party am Montag", next.name)
        assertEquals(listOf("Bar", "Eingang", "Treffpunkt"), next.zones)
        assertEquals("Bar", next.helpPoint)
    }

    @Test
    fun choosing_no_help_point_is_kept_for_the_next_event() {
        var last = emptyMap<String, Any>()
        val first = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, remember = { last = it })
        first.setHelpPoint(null)
        first.createNow(deviceSecure = true)

        assertEquals(null, NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, last = last).state.value.helpPoint)
    }

    @Test
    fun an_unfinished_event_comes_before_the_last_one_created() {
        val draft = kotlinx.coroutines.flow.MutableStateFlow<NewEventState?>(null)
        NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, defaultEnd = now + 6 * hour, draft = draft).setName("Kellerparty")

        val again = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, defaultEnd = now + 6 * hour, draft = draft, last = mapOf("name" to "Sommernacht"))

        assertEquals("Kellerparty", again.state.value.name)
    }

    @Test
    fun an_event_that_was_not_created_is_not_remembered() {
        var remembered = false
        val vm = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, defaultEnd = now + 6 * hour, remember = { remembered = true })

        vm.create(deviceSecure = false)

        assertEquals(false, remembered)
    }

    @Test
    fun the_network_check_is_every_5_minutes_unless_chosen_between_1_and_10() {
        vm.setName("Party")
        assertEquals(5, vm.state.value.heartbeatMinutes)
        vm.setHeartbeatMinutes(0)
        assertEquals(1, vm.state.value.heartbeatMinutes)
        vm.setHeartbeatMinutes(11)
        assertEquals(10, vm.state.value.heartbeatMinutes)
        vm.setHeartbeatMinutes(2)
        vm.createNow(deviceSecure = true)
        assertEquals(2, (repo.mode.value as EventMode.Team).team.event.heartbeatMinutes)
    }

    @Test
    fun team_chat_is_on_by_default_and_can_be_switched_off() {
        vm.setName("Party")
        assertEquals(true, vm.state.value.teamChat)
        vm.setTeamChat(false)
        vm.createNow(deviceSecure = true)
        assertEquals(false, (repo.mode.value as EventMode.Team).team.event.teamChat)
    }

    @Test
    fun missing_persons_are_on_by_default_and_can_be_switched_off() {
        vm.setName("Party")
        assertEquals(true, vm.state.value.missingPersons)
        vm.setMissingPersons(false)
        vm.createNow(deviceSecure = true)
        assertEquals(false, (repo.mode.value as EventMode.Team).team.event.missingPersons)
    }

    @Test
    fun alarm_rules_are_off_by_default_and_silent_overrides_the_sound_rule() {
        vm.setName("Party")
        assertEquals(false, vm.state.value.silentAlarms)
        assertEquals(false, vm.state.value.defaultAlarmSound)
        vm.setDefaultAlarmSound(true)
        vm.setRing(AlertRing.SILENT)
        vm.createNow(deviceSecure = true)
        val event = (repo.mode.value as EventMode.Team).team.event
        assertEquals(true, event.silentAlarms)
        assertEquals("the sound rule means nothing when alarms are silent", false, event.defaultAlarmSound)
    }

    @Test
    fun loud_and_silent_alarms_exclude_each_other() {
        vm.setName("Party")
        assertEquals(false, vm.state.value.loudAlarms)
        vm.setRing(AlertRing.LOUD)
        vm.setRing(AlertRing.SILENT)
        assertEquals(false, vm.state.value.loudAlarms)
        assertEquals(true, vm.state.value.silentAlarms)
        vm.setRing(AlertRing.PERSONAL)
        assertEquals(false, vm.state.value.silentAlarms)
        vm.setRing(AlertRing.LOUD)
        assertEquals(AlertRing.LOUD, vm.state.value.ring)
        vm.createNow(deviceSecure = true)
        val event = (repo.mode.value as EventMode.Team).team.event
        assertEquals(true, event.loudAlarms)
        assertEquals(false, event.silentAlarms)
    }

    @Test
    fun the_end_can_be_picked_up_to_a_month_ahead() {
        val zone = java.time.ZoneId.of("Europe/Vienna")
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        assertEquals(today, NewEventViewModel.firstEndDate(now, zone))
        assertEquals(today.plusMonths(1), NewEventViewModel.lastEndDate(now, zone))
        vm.setName("Party")
        vm.setEnd(today.plusMonths(1).atTime(23, 59).atZone(zone).toInstant().toEpochMilli())
        assertTrue(NewEventError.TOO_LONG !in vm.state.value.errors)
    }

    @Test
    fun public_alerts_are_off_by_default() {
        vm.setName("Party")
        vm.createNow(deviceSecure = true)
        assertEquals(false, (repo.mode.value as EventMode.Team).team.event.publicAlerts)
    }

    @Test
    fun end_in_the_past_is_an_error() {
        vm.setName("P")
        vm.setEnd(now - 1)
        assertTrue(NewEventError.END_IN_PAST in errors())
    }

    @Test
    fun event_longer_than_32_days_is_still_an_error() {
        vm.setName("P")
        vm.setEnd(now + 32 * 24 * hour - 4 * hour)
        assertEquals(emptySet<NewEventError>(), errors())
        vm.setEnd(now + 32 * 24 * hour - 4 * hour + 1)
        assertTrue(NewEventError.TOO_LONG in errors())
    }

    @Test
    fun name_too_long_is_an_error() {
        vm.setName("x".repeat(61))
        assertTrue(NewEventError.NAME_TOO_LONG in errors())
    }

    @Test
    fun zones_reject_blank_duplicate_too_long_and_too_many() {
        assertEquals(ZoneProblem.BLANK, vm.addZone("  "))
        assertEquals(ZoneProblem.DUPLICATE, vm.addZone("bar"))
        assertEquals(ZoneProblem.TOO_LONG, vm.addZone("x".repeat(21)))
        assertEquals(null, vm.addZone("x".repeat(20)))
        repeat(16) { assertEquals(null, vm.addZone("Zone $it")) }
        assertEquals(20, vm.state.value.zones.size)
        assertEquals(ZoneProblem.TOO_MANY, vm.addZone("One more"))
    }

    @Test
    fun an_event_needs_at_least_two_zones() {
        vm.setName("P")
        vm.removeZone("Meeting point")
        assertEquals(emptySet<NewEventError>(), errors())
        vm.removeZone("Bar")
        assertEquals(setOf(NewEventError.TOO_FEW_ZONES), errors())
        vm.removeZone("Main room")
        assertEquals(setOf(NewEventError.TOO_FEW_ZONES), errors())
    }

    @Test
    fun create_makes_this_phone_team_with_the_given_zones() {
        vm.setName("Kellerparty")
        vm.addZone("Garden")
        val created = vm.createNow(deviceSecure = true)
        assertTrue(created)
        val mode = repo.mode.value as EventMode.Team
        assertEquals("Kellerparty", mode.team.event.name)
        assertEquals(listOf("Meeting point", "Bar", "Main room", "Garden"), mode.team.event.zones)
        assertEquals(now, mode.team.event.createdAtMillis)
    }

    @Test
    fun create_carries_how_guests_identify_themselves() {
        vm.setName("Party")
        assertEquals("wristband numbers are the default", GuestIdentity.WRIST_NUMBER, vm.state.value.identity)
        vm.setIdentity(GuestIdentity.NAME_OR_NUMBER)
        assertEquals(true, vm.createNow(deviceSecure = true))
        assertEquals(GuestIdentity.NAME_OR_NUMBER, (repo.mode.value as EventMode.Team).team.event.identity)
    }

    @Test
    fun default_name_is_today_and_reporters_choose_the_zone() {
        assertTrue(vm.state.value.name.isNotBlank())
        assertTrue(NewEventError.NAME_MISSING !in vm.state.value.errors)
        assertEquals(true, vm.state.value.reporterPicksZone)
        vm.setReporterPicksZone(false)
        assertEquals(true, vm.createNow(deviceSecure = true))
        assertEquals(false, (repo.mode.value as EventMode.Team).team.event.reporterPicksZone)
    }

    @Test
    fun default_name_is_the_party_of_the_weekday_in_the_phones_language() {
        // 2026-12-16 is a Wednesday.
        val wednesday = java.time.LocalDate.of(2026, 12, 16).atTime(20, 0).atZone(java.time.ZoneId.of("Europe/Vienna")).toInstant().toEpochMilli()
        val zone = java.time.ZoneId.of("Europe/Vienna")
        assertEquals("Party on Wednesday", NewEventViewModel.partyName("Party on %1\$s", wednesday, zone, java.util.Locale.ENGLISH))
        assertEquals("Party am Mittwoch", NewEventViewModel.partyName("Party am %1\$s", wednesday, zone, java.util.Locale.GERMAN))
    }

    @Test
    fun create_needs_a_screen_lock() {
        vm.setName("Kellerparty")
        assertEquals(false, vm.createNow(deviceSecure = false))
        assertTrue(NewEventError.NO_SCREEN_LOCK in errors())
        assertEquals(EventMode.None, repo.mode.value)
    }

    @Test
    fun a_second_tap_while_creating_creates_no_second_event() {
        val slow = kotlinx.coroutines.test.StandardTestDispatcher(dispatcher.scheduler)
        val repo = EventRepository(EventStore(null, aead), io = slow) { now }
        val vm = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, defaultEnd = now + 6 * hour)
        vm.setName("Party")
        vm.create(deviceSecure = true)

        vm.create(deviceSecure = true)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(true, vm.created.value)
        assertEquals(1, (repo.mode.value as EventMode.Team).team.event.version)
    }

    @Test
    fun create_with_errors_does_nothing() {
        vm.setName("")
        assertEquals(false, vm.createNow(deviceSecure = true))
        assertEquals(EventMode.None, repo.mode.value)
    }

    private fun withBar() = NewEventViewModel(repo, wallClock = { now }, defaultZones = zones, preferredHelpPoint = "Bar", defaultEnd = now + 6 * hour)

    @Test
    fun the_bar_is_the_help_point_unless_it_is_not_among_the_zones_then_the_first_zone_is() {
        val withoutBar = NewEventViewModel(repo, wallClock = { now }, defaultZones = listOf("Garden", "Stage"), preferredHelpPoint = "Bar", defaultEnd = now + 6 * hour)

        assertEquals("Bar", withBar().state.value.helpPoint)
        assertEquals("Garden", withoutBar.state.value.helpPoint)
    }

    @Test
    fun the_organizer_can_pick_another_zone_or_none_but_nothing_else() {
        val vm = withBar()

        vm.setHelpPoint("Main room")
        assertEquals("Main room", vm.state.value.helpPoint)
        vm.setHelpPoint("Somewhere")
        assertEquals("Main room", vm.state.value.helpPoint)
        vm.setHelpPoint(null)
        assertEquals(null, vm.state.value.helpPoint)
    }

    @Test
    fun removing_the_help_point_falls_back_to_the_default_and_removing_another_zone_keeps_it() {
        val vm = withBar()
        vm.setHelpPoint("Main room")

        vm.removeZone("Meeting point")
        assertEquals("Main room", vm.state.value.helpPoint)
        vm.removeZone("Main room")
        assertEquals("Bar", vm.state.value.helpPoint)
        vm.removeZone("Bar")
        assertEquals(null, vm.state.value.helpPoint)
        vm.addZone("Garden")
        assertEquals("Garden", vm.state.value.helpPoint)
    }

    @Test
    fun none_stays_none_while_zones_change() {
        val vm = withBar()
        vm.setHelpPoint(null)

        vm.addZone("Garden")
        vm.removeZone("Bar")

        assertEquals(null, vm.state.value.helpPoint)
    }

    @Test
    fun none_stays_none_even_when_the_last_zone_is_removed_and_another_added() {
        val vm = withBar()
        vm.setHelpPoint(null)

        vm.state.value.zones.forEach(vm::removeZone)
        vm.addZone("Garden")

        assertEquals(null, vm.state.value.helpPoint)
        vm.setHelpPoint("Garden")
        assertEquals("Garden", vm.state.value.helpPoint)
    }

    @Test
    fun the_event_names_its_help_point_by_zone() {
        val vm = withBar()
        vm.setName("Kellerparty")
        vm.removeZone("Meeting point")
        vm.setHelpPoint("Main room")

        assertEquals(true, vm.createNow(deviceSecure = true))

        val event = (repo.mode.value as EventMode.Team).team.event
        assertEquals("Main room", event.zones[event.helpPoint!!.value])
    }

    @Test
    fun an_event_without_a_help_point_has_none() {
        val vm = withBar()
        vm.setName("Kellerparty")
        vm.setHelpPoint(null)

        assertEquals(true, vm.createNow(deviceSecure = true))

        assertEquals(null, (repo.mode.value as EventMode.Team).team.event.helpPoint)
    }

    @Test
    fun always_vibrating_is_a_choice_of_its_own_and_fixed_for_silent_alarms() {
        vm.setName("Party")
        assertEquals(false, vm.state.value.vibratesAlways)
        vm.setRing(AlertRing.SILENT)
        assertEquals(true, vm.state.value.vibratesAlways)
        vm.setRing(AlertRing.LOUD)
        assertEquals(false, vm.state.value.vibratesAlways)
        vm.setAlwaysVibrate(true)
        vm.createNow(deviceSecure = true)
        assertEquals(true, (repo.mode.value as EventMode.Team).team.event.alwaysVibrate)
    }
}
