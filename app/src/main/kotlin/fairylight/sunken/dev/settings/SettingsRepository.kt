package fairylight.sunken.dev.settings

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import fairylight.core.EventId
import fairylight.core.ZoneId
import fairylight.sunken.dev.profile.UserProfile
import fairylight.sunken.dev.team.AlertPrefs
import fairylight.sunken.dev.team.AlertSound
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.map
import java.io.IOException

/** A damaged settings file is replaced by the defaults instead of failing every read. */
val settingsCorruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }

/** The reactions offered before this phone has reacted with any. */
val DEFAULT_REACTIONS = listOf("👌", "❤️", "🦄")

class SettingsRepository(private val dataStore: DataStore<Preferences>) {
    /**
     * What is stored. A read that fails is tried again a few times; after that the defaults stand
     * in, so no reader crashes or waits for long, and reading goes on being tried, so the stored
     * settings come back once the file can be read again.
     */
    private val stored: Flow<Preferences> = dataStore.data.retryWhen { cause, attempt ->
        if (cause !is IOException) return@retryWhen false
        if (attempt < QUICK_RETRIES) {
            delay(QUICK_RETRY_MILLIS * (attempt + 1))
        } else {
            if (attempt == QUICK_RETRIES) emit(emptyPreferences())
            delay(SLOW_RETRY_MILLIS)
        }
        true
    }

    val setupDone: Flow<Boolean> = flag(SETUP_DONE)
    val vendorStepConfirmed: Flow<Boolean> = flag(VENDOR_STEP_CONFIRMED)
    val uwbPermissionAsked: Flow<Boolean> = flag(UWB_PERMISSION_ASKED)
    val wifiPermissionAsked: Flow<Boolean> = flag(WIFI_PERMISSION_ASKED)

    suspend fun setSetupDone(value: Boolean) = set(SETUP_DONE, value)
    suspend fun setVendorStepConfirmed(value: Boolean) = set(VENDOR_STEP_CONFIRMED, value)
    suspend fun setUwbPermissionAsked(value: Boolean) = set(UWB_PERMISSION_ASKED, value)
    suspend fun setWifiPermissionAsked(value: Boolean) = set(WIFI_PERMISSION_ASKED, value)

    /** Background service bookkeeping (lifetime and heartbeat gap detection). */
    val service: Flow<ServicePrefs> = stored.map {
        ServicePrefs(
            switchedOffUntil = it[SWITCHED_OFF_UNTIL],
            lastHeartbeatWall = it[LAST_HEARTBEAT] ?: 0L,
            lastHeartbeatBoot = it[LAST_HEARTBEAT_BOOT] ?: -1,
            serviceExpected = it[SERVICE_EXPECTED] ?: false,
        )
    }

    /** Opening the app undoes "Switch off until the event ends". */
    suspend fun clearSwitchOff() = dataStore.edit {
        it.remove(LAST_USE)
        it.remove(SWITCHED_OFF_UNTIL)
    }

    suspend fun switchOffUntil(wall: Long) = dataStore.edit { it[SWITCHED_OFF_UNTIL] = wall }

    suspend fun heartbeat(nowWall: Long, boot: Int, expected: Boolean) = dataStore.edit {
        it[LAST_HEARTBEAT] = nowWall
        it[LAST_HEARTBEAT_BOOT] = boot
        it[SERVICE_EXPECTED] = expected
    }

    /** The guest tour version this phone was last offered (0: never); see [Tours]. Phones that finished the earlier practice count as asked for version 1. */
    val guestTourAsked: Flow<Int> = stored.map { it[GUEST_TOUR_ASKED] ?: if (it[TUTORIAL_DONE] == true) 1 else 0 }

    /** The team tour version this phone was last offered (0: never); see [Tours]. */
    val teamTourAsked: Flow<Int> = stored.map { it[TEAM_TOUR_ASKED] ?: 0 }

    suspend fun setGuestTourAsked(version: Int) = dataStore.edit { it[GUEST_TOUR_ASKED] = version }

    suspend fun setTeamTourAsked(version: Int) = dataStore.edit { it[TEAM_TOUR_ASKED] = version }

    /** Whether this team member chose "busy" at [eventId]; another event starts free. */
    fun teamBusy(eventId: EventId): Flow<Boolean> = stored.map { it[TEAM_BUSY_EVENT] == eventId.value && it[TEAM_BUSY] == true }

    suspend fun setTeamBusy(eventId: EventId, busy: Boolean) = dataStore.edit {
        it[TEAM_BUSY_EVENT] = eventId.value
        it[TEAM_BUSY] = busy
    }

    /** What this team member has looked at on the tabs of the team home at [eventId] (SeenNews); nothing yet at another event. */
    fun seenNews(eventId: EventId): Flow<Set<String>> = stored.map { if (it[SEEN_NEWS_EVENT] == eventId.value) it[SEEN_NEWS].orEmpty() else emptySet() }

    suspend fun setSeenNews(eventId: EventId, seen: Set<String>) = dataStore.edit {
        it[SEEN_NEWS_EVENT] = eventId.value
        it[SEEN_NEWS] = seen
    }

    /** Whether this team phone's heartbeat tells the team its battery level (Settings); on unless switched off. */
    val shareBattery: Flow<Boolean> = stored.map { it[SHARE_BATTERY] ?: true }

    suspend fun setShareBattery(share: Boolean) = dataStore.edit { it[SHARE_BATTERY] = share }

    /** Whether the mesh also runs over Wi-Fi Aware (Settings); on unless switched off. */
    val wifiRangeExtender: Flow<Boolean> = stored.map { it[WIFI_RANGE_EXTENDER] ?: true }

    suspend fun setWifiRangeExtender(on: Boolean) = dataStore.edit { it[WIFI_RANGE_EXTENDER] = on }

    /** The emojis this phone reacted with last, newest first: [RECENT_REACTIONS] of them, the defaults until then. */
    val recentReactions: Flow<List<String>> = stored.map { recentOf(it) }

    suspend fun useReaction(emoji: String) = dataStore.edit {
        it[RECENT_REACTIONS_KEY] = (listOf(emoji) + recentOf(it).filter { used -> used != emoji }).take(RECENT_REACTIONS).joinToString(REACTION_SEPARATOR)
    }

    private fun recentOf(prefs: Preferences): List<String> =
        prefs[RECENT_REACTIONS_KEY]?.split(REACTION_SEPARATOR)?.filter { it.isNotEmpty() }?.takeIf { it.size == RECENT_REACTIONS } ?: DEFAULT_REACTIONS

    /** How alerts ring on this phone (Settings › Alerts). */
    val alertPrefs: Flow<AlertPrefs> = stored.map {
        AlertPrefs(
            ringWhenSilent = it[ALERT_RING_WHEN_SILENT] ?: true,
            sound = it[ALERT_SOUND]?.let { name -> AlertSound.entries.firstOrNull { sound -> sound.name == name } } ?: AlertSound.FULL_VOLUME,
            soundUri = it[ALERT_SOUND_URI],
            alwaysVibrate = it[ALERT_ALWAYS_VIBRATE] ?: false,
        )
    }

    suspend fun setRingWhenSilent(value: Boolean) = set(ALERT_RING_WHEN_SILENT, value)

    suspend fun setAlwaysVibrate(value: Boolean) = set(ALERT_ALWAYS_VIBRATE, value)

    suspend fun setAlertSound(sound: AlertSound) = dataStore.edit { it[ALERT_SOUND] = sound.name }

    /** [uri] null: back to the phone's default alarm sound. */
    suspend fun setAlertSoundUri(uri: String?) = dataStore.edit { if (uri != null) it[ALERT_SOUND_URI] = uri else it.remove(ALERT_SOUND_URI) }

    /** What the organizer chose for the last event created on this phone, by the names the "New event" guide gives them. */
    val lastEventChoices: Flow<Map<String, Any>> = stored.map { prefs ->
        prefs.asMap().entries.filter { it.key.name.startsWith(LAST_EVENT) }.associate { it.key.name.removePrefix(LAST_EVENT) to it.value }
    }

    /** Replaces all choices kept before; each is a text, a whole number or on/off. */
    suspend fun setLastEventChoices(choices: Map<String, Any>) = dataStore.edit { prefs ->
        prefs.asMap().keys.filter { it.name.startsWith(LAST_EVENT) }.forEach { prefs.remove(it) }
        choices.forEach { (name, value) ->
            when (value) {
                is String -> prefs[stringPreferencesKey(LAST_EVENT + name)] = value
                is Int -> prefs[intPreferencesKey(LAST_EVENT + name)] = value
                is Boolean -> prefs[booleanPreferencesKey(LAST_EVENT + name)] = value
                else -> error("Cannot store $name")
            }
        }
    }

    /** Name and pronouns from Settings; null until set. */
    val userProfile: Flow<UserProfile?> = stored.map { prefs ->
        prefs[USER_NAME]?.let { UserProfile(it, prefs[USER_PRONOUNS]) }
    }

    suspend fun setUserProfile(profile: UserProfile) {
        val name = profile.name.trim()
        require(UserProfile.validName(name)) { "Names have 1 to ${UserProfile.MAX_NAME_LENGTH} characters" }
        val pronouns = profile.pronouns?.trim()?.take(UserProfile.MAX_PRONOUNS_LENGTH)?.takeIf { it.isNotEmpty() }
        dataStore.edit {
            it[USER_NAME] = name
            if (pronouns != null) it[USER_PRONOUNS] = pronouns else it.remove(USER_PRONOUNS)
        }
    }

    /** This team member's last zone, picked, reported from or taken from a near beacon, for [eventId]; null when unknown. */
    fun teamZone(eventId: EventId): Flow<ZoneId?> = stored.map {
        if (it[TEAM_EVENT] == eventId.value) it[TEAM_ZONE]?.let(::ZoneId) else null
    }

    suspend fun setTeamZone(eventId: EventId, zone: ZoneId) {
        dataStore.edit {
            it[TEAM_EVENT] = eventId.value
            it[TEAM_ZONE] = zone.value
        }
    }

    /** The guest's wristband number saved for [eventId], sent with every call; null when none. */
    fun wristNumber(eventId: EventId): Flow<String?> = stored.map {
        if (it[WRIST_EVENT] == eventId.value) it[WRIST_NUMBER] else null
    }

    /** Saves the wristband number for [eventId]; an empty one removes it. */
    suspend fun setWristNumber(eventId: EventId, number: String) {
        dataStore.edit {
            if (number.isEmpty()) {
                it.remove(WRIST_EVENT)
                it.remove(WRIST_NUMBER)
            } else {
                it[WRIST_EVENT] = eventId.value
                it[WRIST_NUMBER] = number
            }
        }
    }

    /** Everything stored for the event just left: zone, anchor, busy choice, news seen, wristband number and switch-off. Name and alert settings stay. */
    suspend fun clearEventData() = dataStore.edit {
        listOf(TEAM_EVENT, TEAM_ZONE, ANCHOR_EVENT, ANCHOR_ZONE, TEAM_BUSY_EVENT, WRIST_EVENT, SEEN_NEWS_EVENT).forEach(it::remove)
        it.remove(WRIST_NUMBER)
        it.remove(ANCHOR_ZONE_AT)
        it.remove(TEAM_BUSY)
        it.remove(SEEN_NEWS)
        it.remove(SWITCHED_OFF_UNTIL)
        it.remove(LAST_USE)
    }

    suspend fun clearTeamZone() {
        dataStore.edit {
            it.remove(TEAM_EVENT)
            it.remove(TEAM_ZONE)
            it.remove(LEGACY_TEAM_NAME)
            it.remove(ANCHOR_EVENT)
            it.remove(ANCHOR_ZONE)
            it.remove(ANCHOR_ZONE_AT)
            it.remove(WRIST_EVENT)
            it.remove(WRIST_NUMBER)
        }
    }

    /** The zone this phone serves as an anchor for at [eventId]; null when it is no anchor. */
    fun anchorZone(eventId: EventId): Flow<ZoneId?> = stored.map {
        if (it[ANCHOR_EVENT] == eventId.value) it[ANCHOR_ZONE]?.let(::ZoneId) else null
    }

    /** Sender time of the anchor's current zone (picked here or assigned by its beacon code); 0 when none. */
    fun anchorZoneChangedAt(eventId: EventId): Flow<Long> = stored.map {
        if (it[ANCHOR_EVENT] == eventId.value) it[ANCHOR_ZONE_AT] ?: 0L else 0L
    }

    suspend fun setAnchorZone(eventId: EventId, zone: ZoneId?, atWall: Long = System.currentTimeMillis()) {
        dataStore.edit {
            if (zone == null) {
                it.remove(ANCHOR_EVENT)
                it.remove(ANCHOR_ZONE)
                it.remove(ANCHOR_ZONE_AT)
            } else {
                it[ANCHOR_EVENT] = eventId.value
                it[ANCHOR_ZONE] = zone.value
                it[ANCHOR_ZONE_AT] = atWall
            }
        }
    }

    private fun flag(key: Preferences.Key<Boolean>): Flow<Boolean> = stored.map { it[key] ?: false }

    private suspend fun set(key: Preferences.Key<Boolean>, value: Boolean) {
        dataStore.edit { it[key] = value }
    }

    private companion object {
        const val QUICK_RETRIES = 3L
        const val QUICK_RETRY_MILLIS = 100L
        const val SLOW_RETRY_MILLIS = 30_000L
        val SETUP_DONE = booleanPreferencesKey("setup_done")
        /** Set by earlier versions when the practice was finished; only read to skip the first tour offer. */
        val TUTORIAL_DONE = booleanPreferencesKey("tutorial_done")
        val GUEST_TOUR_ASKED = intPreferencesKey("guest_tour_asked")
        val TEAM_TOUR_ASKED = intPreferencesKey("team_tour_asked")
        val VENDOR_STEP_CONFIRMED = booleanPreferencesKey("vendor_step_confirmed")
        val UWB_PERMISSION_ASKED = booleanPreferencesKey("uwb_permission_asked")
        val WIFI_PERMISSION_ASKED = booleanPreferencesKey("wifi_permission_asked")
        val LAST_USE = longPreferencesKey("last_use_wall")
        val SWITCHED_OFF_UNTIL = longPreferencesKey("switched_off_until")
        val LAST_HEARTBEAT = longPreferencesKey("last_heartbeat_wall")
        val LAST_HEARTBEAT_BOOT = intPreferencesKey("last_heartbeat_boot")
        val SERVICE_EXPECTED = booleanPreferencesKey("service_expected")
        val TEAM_EVENT = intPreferencesKey("team_profile_event")
        val TEAM_ZONE = intPreferencesKey("team_profile_zone")
        val WRIST_EVENT = intPreferencesKey("guest_wrist_event")
        val WRIST_NUMBER = stringPreferencesKey("guest_wrist_number")
        /** Per-event name written by earlier versions; only removed, never read. */
        val LEGACY_TEAM_NAME = stringPreferencesKey("team_profile_name")
        val ANCHOR_EVENT = intPreferencesKey("anchor_event")
        val ANCHOR_ZONE = intPreferencesKey("anchor_zone")
        val ANCHOR_ZONE_AT = longPreferencesKey("anchor_zone_at")
        val USER_NAME = stringPreferencesKey("user_name")
        val USER_PRONOUNS = stringPreferencesKey("user_pronouns")
        val ALERT_RING_WHEN_SILENT = booleanPreferencesKey("alert_ring_when_silent")
        val ALERT_ALWAYS_VIBRATE = booleanPreferencesKey("alert_always_vibrate")
        val ALERT_SOUND = stringPreferencesKey("alert_sound")
        val ALERT_SOUND_URI = stringPreferencesKey("alert_sound_uri")
        val TEAM_BUSY_EVENT = intPreferencesKey("team_busy_event")
        val TEAM_BUSY = booleanPreferencesKey("team_busy")
        val SEEN_NEWS_EVENT = intPreferencesKey("seen_news_event")
        val SEEN_NEWS = stringSetPreferencesKey("seen_news")
        val SHARE_BATTERY = booleanPreferencesKey("share_battery")
        val WIFI_RANGE_EXTENDER = booleanPreferencesKey("wifi_range_extender")
        val RECENT_REACTIONS_KEY = stringPreferencesKey("recent_reactions")
        const val RECENT_REACTIONS = 3
        const val LAST_EVENT = "last_event."

        /** Never part of an emoji. */
        const val REACTION_SEPARATOR = "\n"
    }
}

/**
 * Tour versions. Raise one when an update changes that side of the app a lot: every phone is then
 * offered that tour once more.
 */
object Tours {
    const val GUEST = 1
    const val TEAM = 1
}

data class ServicePrefs(
    val switchedOffUntil: Long?,
    val lastHeartbeatWall: Long,
    val lastHeartbeatBoot: Int,
    val serviceExpected: Boolean,
)
