package fairylight.sunken.dev.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.first
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import fairylight.core.EventId
import fairylight.core.ZoneId
import fairylight.sunken.dev.profile.UserProfile
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun <T> withRepository(block: suspend (SettingsRepository) -> T): T {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val store = PreferenceDataStoreFactory.create(scope = scope) { tmp.root.resolve("settings.preferences_pb") }
        return try {
            runBlocking { block(SettingsRepository(store)) }
        } finally {
            // DataStore releases the file only once its scope has completed; the next test step opens it again.
            runBlocking { scope.coroutineContext.job.cancelAndJoin() }
        }
    }

    @Test
    fun user_profile_survives_restart() {
        withRepository { repo ->
            assertEquals(null, repo.userProfile.first())
            repo.setUserProfile(UserProfile("  Kim ", "she/her"))
        }
        withRepository { repo -> assertEquals(UserProfile("Kim", "she/her"), repo.userProfile.first()) }
    }

    @Test
    fun the_choices_of_the_last_event_survive_a_restart_and_leaving_the_event() {
        withRepository { repo ->
            assertEquals(emptyMap<String, Any>(), repo.lastEventChoices.first())
            repo.setLastEventChoices(mapOf("name" to "Kellerparty", "teamChat" to false, "heartbeatMinutes" to 2))
            repo.clearEventData()
        }
        withRepository { repo -> assertEquals(mapOf("name" to "Kellerparty", "teamChat" to false, "heartbeatMinutes" to 2), repo.lastEventChoices.first()) }
    }

    @Test
    fun the_choices_of_a_new_event_replace_all_of_the_one_before() {
        withRepository { repo ->
            repo.setLastEventChoices(mapOf("name" to "Kellerparty", "teamChat" to false))
            repo.setLastEventChoices(mapOf("teamChat" to true))
            assertEquals(mapOf("teamChat" to true), repo.lastEventChoices.first())
        }
    }

    @Test
    fun battery_sharing_is_on_by_default_and_can_be_switched_off() {
        withRepository { repo ->
            assertEquals(true, repo.shareBattery.first())
            repo.setShareBattery(false)
        }
        withRepository { repo -> assertEquals(false, repo.shareBattery.first()) }
    }

    @Test
    fun wifi_range_extender_is_on_by_default_and_can_be_switched_off() {
        withRepository { repo ->
            assertEquals(true, repo.wifiRangeExtender.first())
            repo.setWifiRangeExtender(false)
        }
        withRepository { repo -> assertEquals(false, repo.wifiRangeExtender.first()) }
    }

    @Test
    fun the_last_three_reactions_are_kept_newest_first_starting_with_the_defaults() {
        withRepository { repo ->
            assertEquals(listOf("👌", "❤️", "🦄"), repo.recentReactions.first())
            repo.useReaction("👍")
            repo.useReaction("❤️")
        }
        withRepository { repo -> assertEquals(listOf("❤️", "👍", "👌"), repo.recentReactions.first()) }
    }

    @Test
    fun the_wristband_number_is_kept_per_event_and_wiped_with_it() {
        withRepository { repo ->
            assertEquals(null, repo.wristNumber(EventId(1)).first())
            repo.setWristNumber(EventId(1), "17")
            assertEquals("17", repo.wristNumber(EventId(1)).first())
            assertEquals("another event's number", null, repo.wristNumber(EventId(2)).first())
            repo.setWristNumber(EventId(1), "")
            assertEquals(null, repo.wristNumber(EventId(1)).first())
            repo.setWristNumber(EventId(1), "18")
            repo.clearEventData()
            assertEquals(null, repo.wristNumber(EventId(1)).first())
            // Also the clean-up at start, when the event is already gone.
            repo.setWristNumber(EventId(1), "19")
            repo.clearTeamZone()
            assertEquals(null, repo.wristNumber(EventId(1)).first())
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun empty_names_are_refused() {
        withRepository { repo -> repo.setUserProfile(UserProfile(" ", null)) }
    }

    @Test
    fun names_stored_per_event_by_older_versions_are_removed_with_the_event() {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val store = PreferenceDataStoreFactory.create(scope = scope) { tmp.root.resolve("legacy.preferences_pb") }
        val oldName = androidx.datastore.preferences.core.stringPreferencesKey("team_profile_name")
        try {
            runBlocking {
                store.edit { it[oldName] = "Old name" }
                SettingsRepository(store).clearTeamZone()
                assertEquals(null, store.data.first()[oldName])
            }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun anchor_zone_remembers_when_it_was_last_changed() {
        withRepository { repo ->
            assertEquals(0L, repo.anchorZoneChangedAt(EventId(1)).first())
            repo.setAnchorZone(EventId(1), ZoneId(2), atWall = 500)
            assertEquals(500L, repo.anchorZoneChangedAt(EventId(1)).first())
            assertEquals(0L, repo.anchorZoneChangedAt(EventId(2)).first())
        }
    }

    @Test
    fun anchor_zone_is_kept_per_event_and_cleared_with_it() {
        withRepository { repo ->
            assertEquals(null, repo.anchorZone(EventId(1)).first())
            repo.setAnchorZone(EventId(1), ZoneId(2))
            assertEquals(ZoneId(2), repo.anchorZone(EventId(1)).first())
            assertEquals(null, repo.anchorZone(EventId(2)).first())
            repo.setAnchorZone(EventId(1), null)
            assertEquals(null, repo.anchorZone(EventId(1)).first())
            repo.setAnchorZone(EventId(1), ZoneId(3))
            repo.clearTeamZone()
            assertEquals(null, repo.anchorZone(EventId(1)).first())
        }
    }

    @Test
    fun last_zone_is_kept_per_event_and_cleared() {
        withRepository { repo ->
            assertEquals(null, repo.teamZone(EventId(1)).first())
            repo.setTeamZone(EventId(1), ZoneId(3))
            assertEquals(ZoneId(3), repo.teamZone(EventId(1)).first())
            assertEquals(null, repo.teamZone(EventId(2)).first())
            repo.clearTeamZone()
            assertEquals(null, repo.teamZone(EventId(1)).first())
        }
    }

    @Test
    fun flags_default_false() = withRepository { repo ->
        assertFalse(repo.setupDone.first())
        assertFalse(repo.vendorStepConfirmed.first())
        assertFalse(repo.uwbPermissionAsked.first())
        assertFalse(repo.wifiPermissionAsked.first())
    }

    @Test
    fun flags_persist_across_instances() {
        withRepository { repo ->
            repo.setSetupDone(true)
            repo.setVendorStepConfirmed(true)
            repo.setUwbPermissionAsked(true)
            repo.setWifiPermissionAsked(true)
        }
        withRepository { repo ->
            assertTrue(repo.setupDone.first())
            assertTrue(repo.vendorStepConfirmed.first())
            assertTrue(repo.uwbPermissionAsked.first())
            assertTrue(repo.wifiPermissionAsked.first())
        }
    }

    @Test
    fun alert_settings_default_to_ringing_at_alarm_volume_and_persist() {
        withRepository { repo ->
            assertEquals(fairylight.sunken.dev.team.AlertPrefs(), repo.alertPrefs.first())
            repo.setRingWhenSilent(false)
            repo.setAlwaysVibrate(true)
            repo.setAlertSound(fairylight.sunken.dev.team.AlertSound.VIBRATE_ONLY)
            repo.setAlertSoundUri("content://media/internal/audio/media/11")
        }
        withRepository { repo ->
            assertEquals(fairylight.sunken.dev.team.AlertPrefs(ringWhenSilent = false, sound = fairylight.sunken.dev.team.AlertSound.VIBRATE_ONLY, soundUri = "content://media/internal/audio/media/11", alwaysVibrate = true), repo.alertPrefs.first())
        }
    }

    @Test
    fun leaving_wipes_event_data_but_keeps_the_person_and_their_settings() {
        withRepository { repo ->
            repo.setUserProfile(UserProfile("Kim", "they/them"))
            repo.setAlertSound(fairylight.sunken.dev.team.AlertSound.FULL_VOLUME)
            repo.setTeamZone(EventId(1), ZoneId(2))
            repo.setAnchorZone(EventId(1), ZoneId(1))
            repo.setTeamBusy(EventId(1), true)
            repo.switchOffUntil(99)
            repo.clearEventData()
            assertEquals(null, repo.teamZone(EventId(1)).first())
            assertEquals(null, repo.anchorZone(EventId(1)).first())
            assertFalse(repo.teamBusy(EventId(1)).first())
            assertEquals(null, repo.service.first().switchedOffUntil)
            assertEquals(UserProfile("Kim", "they/them"), repo.userProfile.first())
            assertEquals(fairylight.sunken.dev.team.AlertSound.FULL_VOLUME, repo.alertPrefs.first().sound)
        }
    }

    @Test
    fun the_busy_choice_is_kept_per_event() {
        withRepository { repo ->
            assertFalse(repo.teamBusy(EventId(1)).first())
            repo.setTeamBusy(EventId(1), true)
        }
        withRepository { repo ->
            assertTrue(repo.teamBusy(EventId(1)).first())
            assertFalse("another event starts free", repo.teamBusy(EventId(2)).first())
        }
    }

    @Test
    fun the_news_seen_is_kept_per_event_and_forgotten_with_it() {
        withRepository { repo -> repo.setSeenNews(EventId(1), setOf("a1", "t3:42")) }
        withRepository { repo ->
            assertEquals(setOf("a1", "t3:42"), repo.seenNews(EventId(1)).first())
            assertEquals(emptySet<String>(), repo.seenNews(EventId(2)).first())
            repo.clearEventData()
            assertEquals(emptySet<String>(), repo.seenNews(EventId(1)).first())
        }
    }

    @Test
    fun tours_are_offered_until_asked_for_the_current_version() {
        withRepository { repo ->
            assertEquals(0, repo.guestTourAsked.first())
            assertEquals(0, repo.teamTourAsked.first())
            repo.setGuestTourAsked(Tours.GUEST)
            repo.setTeamTourAsked(Tours.TEAM)
        }
        withRepository { repo ->
            assertEquals(Tours.GUEST, repo.guestTourAsked.first())
            assertEquals(Tours.TEAM, repo.teamTourAsked.first())
        }
    }

    @Test
    fun a_damaged_settings_file_reads_as_the_defaults() {
        val file = tmp.root.resolve("damaged.preferences_pb").apply { writeBytes(byteArrayOf(-1, -1, -1, -1)) }
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val store = PreferenceDataStoreFactory.create(corruptionHandler = settingsCorruptionHandler, scope = scope) { file }
        try {
            val repo = SettingsRepository(store)

            val setupDone = runBlocking { repo.setupDone.first() }
            val shareBattery = runBlocking { repo.shareBattery.first() }

            assertFalse(setupDone)
            assertTrue(shareBattery)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun settings_that_cannot_be_read_fall_back_to_the_defaults() {
        val unreadable = object : androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> {
            override val data = kotlinx.coroutines.flow.flow<androidx.datastore.preferences.core.Preferences> { throw java.io.IOException("disk") }
            override suspend fun updateData(
                transform: suspend (t: androidx.datastore.preferences.core.Preferences) -> androidx.datastore.preferences.core.Preferences,
            ) = throw java.io.IOException("disk")
        }
        val repo = SettingsRepository(unreadable)

        var read: Triple<fairylight.sunken.dev.team.AlertPrefs, UserProfile?, ServicePrefs>? = null
        kotlinx.coroutines.test.runTest { read = Triple(repo.alertPrefs.first(), repo.userProfile.first(), repo.service.first()) }
        val (prefs, profile, service) = read!!

        assertEquals(fairylight.sunken.dev.team.AlertPrefs(), prefs)
        assertEquals(null, profile)
        assertEquals(null, service.switchedOffUntil)
    }

    @Test
    fun a_read_that_fails_once_is_retried_before_the_defaults_are_shown() = kotlinx.coroutines.test.runTest {
        val repo = SettingsRepository(storeFailingFirst(reads = 1, stored = shareBatteryOff))

        val shareBattery = repo.shareBattery.first()

        assertFalse(shareBattery)
    }

    @Test
    fun settings_shown_as_defaults_after_failed_reads_follow_the_stored_ones_once_reading_works() = kotlinx.coroutines.test.runTest {
        val repo = SettingsRepository(storeFailingFirst(reads = 10, stored = shareBatteryOff))
        val seen = mutableListOf<Boolean>()
        backgroundScope.launch { repo.shareBattery.collect { seen += it } }

        advanceTimeBy(10 * 60_000L)

        assertEquals(listOf(true, false), seen)
    }

    @Test
    fun phones_that_finished_the_old_practice_are_not_asked_again() {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val store = PreferenceDataStoreFactory.create(scope = scope) { tmp.root.resolve("old.preferences_pb") }
        try {
            runBlocking {
                store.edit { it[androidx.datastore.preferences.core.booleanPreferencesKey("tutorial_done")] = true }
                assertEquals(1, SettingsRepository(store).guestTourAsked.first())
            }
        } finally {
            scope.cancel()
        }
    }

    private val shareBatteryOff = androidx.datastore.preferences.core.mutablePreferencesOf(
        androidx.datastore.preferences.core.booleanPreferencesKey("share_battery") to false,
    )

    /** A store whose first [reads] reads fail with an IOException; later reads see [stored]. */
    private fun storeFailingFirst(reads: Int, stored: androidx.datastore.preferences.core.Preferences) =
        object : androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> {
            private var failuresLeft = reads
            override val data = kotlinx.coroutines.flow.flow {
                if (failuresLeft-- > 0) throw java.io.IOException("disk busy")
                emit(stored)
            }
            override suspend fun updateData(
                transform: suspend (t: androidx.datastore.preferences.core.Preferences) -> androidx.datastore.preferences.core.Preferences,
            ) = throw java.io.IOException("disk")
        }
}
