package fairylight.sunken.dev.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import fairylight.core.EventId
import fairylight.core.ZoneId
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.team.TeamProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SettingsRepository(private val dataStore: DataStore<Preferences>) {
    val setupDone: Flow<Boolean> = flag(SETUP_DONE)
    val tutorialDone: Flow<Boolean> = flag(TUTORIAL_DONE)
    val vendorStepConfirmed: Flow<Boolean> = flag(VENDOR_STEP_CONFIRMED)

    suspend fun setSetupDone(value: Boolean) = set(SETUP_DONE, value)
    suspend fun setTutorialDone(value: Boolean) = set(TUTORIAL_DONE, value)
    suspend fun setVendorStepConfirmed(value: Boolean) = set(VENDOR_STEP_CONFIRMED, value)

    /** Background service bookkeeping (lifetime and heartbeat gap detection). */
    val service: Flow<ServicePrefs> = dataStore.data.map {
        ServicePrefs(
            lastUseWall = it[LAST_USE] ?: 0L,
            switchedOffUntil = it[SWITCHED_OFF_UNTIL],
            lastHeartbeatWall = it[LAST_HEARTBEAT] ?: 0L,
            lastHeartbeatBoot = it[LAST_HEARTBEAT_BOOT] ?: -1,
            serviceExpected = it[SERVICE_EXPECTED] ?: false,
        )
    }

    suspend fun markUsed(nowWall: Long) = dataStore.edit {
        it[LAST_USE] = nowWall
        it.remove(SWITCHED_OFF_UNTIL)
    }

    suspend fun switchOffUntil(wall: Long) = dataStore.edit { it[SWITCHED_OFF_UNTIL] = wall }

    suspend fun heartbeat(nowWall: Long, boot: Int, expected: Boolean) = dataStore.edit {
        it[LAST_HEARTBEAT] = nowWall
        it[LAST_HEARTBEAT_BOOT] = boot
        it[SERVICE_EXPECTED] = expected
    }

    /** This team member's name and zone for [eventId]; null until set for this event. */
    fun teamProfile(eventId: EventId): Flow<TeamProfile?> = dataStore.data.map {
        val name = it[TEAM_NAME]
        val zone = it[TEAM_ZONE]
        if (it[TEAM_EVENT] == eventId.value && name != null && zone != null) TeamProfile(name, ZoneId(zone)) else null
    }

    suspend fun setTeamProfile(eventId: EventId, profile: TeamProfile) {
        val name = profile.name.trim()
        require(TeamProfile.validName(name)) { "Team names have 1 to ${TeamMessage.MAX_NAME_LENGTH} characters" }
        dataStore.edit {
            it[TEAM_EVENT] = eventId.value
            it[TEAM_NAME] = name
            it[TEAM_ZONE] = profile.zone.value
        }
    }

    suspend fun clearTeamProfile() {
        dataStore.edit {
            it.remove(TEAM_EVENT)
            it.remove(TEAM_NAME)
            it.remove(TEAM_ZONE)
        }
    }

    private fun flag(key: Preferences.Key<Boolean>): Flow<Boolean> = dataStore.data.map { it[key] ?: false }

    private suspend fun set(key: Preferences.Key<Boolean>, value: Boolean) {
        dataStore.edit { it[key] = value }
    }

    private companion object {
        val SETUP_DONE = booleanPreferencesKey("setup_done")
        val TUTORIAL_DONE = booleanPreferencesKey("tutorial_done")
        val VENDOR_STEP_CONFIRMED = booleanPreferencesKey("vendor_step_confirmed")
        val LAST_USE = longPreferencesKey("last_use_wall")
        val SWITCHED_OFF_UNTIL = longPreferencesKey("switched_off_until")
        val LAST_HEARTBEAT = longPreferencesKey("last_heartbeat_wall")
        val LAST_HEARTBEAT_BOOT = intPreferencesKey("last_heartbeat_boot")
        val SERVICE_EXPECTED = booleanPreferencesKey("service_expected")
        val TEAM_EVENT = intPreferencesKey("team_profile_event")
        val TEAM_NAME = stringPreferencesKey("team_profile_name")
        val TEAM_ZONE = intPreferencesKey("team_profile_zone")
    }
}

data class ServicePrefs(
    val lastUseWall: Long,
    val switchedOffUntil: Long?,
    val lastHeartbeatWall: Long,
    val lastHeartbeatBoot: Int,
    val serviceExpected: Boolean,
)
