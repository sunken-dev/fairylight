package fairylight.sunken.dev.ui.organizer

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.EventId
import fairylight.core.event.EventInfo
import fairylight.core.event.EventRules
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.event.EventRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

enum class NewEventError { NAME_MISSING, NAME_TOO_LONG, END_IN_PAST, TOO_LONG, TOO_FEW_ZONES, NO_SCREEN_LOCK, NOT_SAVED }

/** The organizer's rule how team phones ring: only vibrating, as each phone is set, or all at full volume. */
enum class AlertRing { SILENT, PERSONAL, LOUD }

enum class ZoneProblem { BLANK, DUPLICATE, TOO_LONG, TOO_MANY }

data class NewEventState(
    val name: String,
    val endMillis: Long,
    val zones: List<String>,
    val errors: Set<NewEventError>,
    val identity: GuestIdentity = GuestIdentity.WRIST_NUMBER,
    val reporterPicksZone: Boolean = true,
    /** Off by default: a message to every guest phone can cause panic, so the organizer opts in. */
    val publicAlerts: Boolean = false,
    val teamChat: Boolean = true,
    val missingPersons: Boolean = true,
    val silentAlarms: Boolean = false,
    /** Never together with [silentAlarms]; see [ring]. */
    val loudAlarms: Boolean = false,
    val defaultAlarmSound: Boolean = false,
    val heartbeatMinutes: Int = EventInfo.DEFAULT_HEARTBEAT_MINUTES,
    /** One of [zones], where guests are sent when nobody answers; null when the organizer picked none. */
    val helpPoint: String? = null,
    /** The organizer chose "none" on purpose, so adding a zone does not pick one for them. */
    val helpPointNone: Boolean = false,
) {
    val ring: AlertRing get() = if (silentAlarms) AlertRing.SILENT else if (loudAlarms) AlertRing.LOUD else AlertRing.PERSONAL
    val expiresAtMillis: Long get() = EventRules.defaultExpiry(endMillis)
}

/** The organizer's "New event" form (spec: Organizer). Creating it makes this phone a team phone. */
class NewEventViewModel(
    private val repository: EventRepository,
    private val wallClock: () -> Long,
    /** The zones a new event starts with, in the phone's language. */
    defaultZones: List<String>,
    /** The zone that becomes the help point while it is among the zones (the bar); otherwise the first zone does. */
    private var preferredHelpPoint: String? = null,
    defaultEnd: Long = nextFourAm(wallClock()),
    defaultName: String = partyName("Party on %1\$s", wallClock(), ZoneId.systemDefault(), java.util.Locale.getDefault()),
    /** Kept outside this screen, so leaving and coming back keeps what was entered until the event is created. */
    private val draft: MutableStateFlow<NewEventState?> = MutableStateFlow(null),
    /** Keeps what was entered when Android ends the app in the background, as the app-wide [draft] is gone then. */
    private val saved: SavedStateHandle? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(
        validate(draft.value ?: saved?.restoreDraft(::defaultHelpPoint) ?: NewEventState(defaultName, defaultEnd, defaultZones, emptySet(), helpPoint = defaultHelpPoint(defaultZones))),
    )
    val state: StateFlow<NewEventState> = _state.asStateFlow()
    private var defaultZones = defaultZones
    private var defaultName = defaultName
    private val _created = MutableStateFlow(false)

    /** True once the event is created and stored; the screen then moves on. */
    val created: StateFlow<Boolean> = _created.asStateFlow()
    private var creating = false

    fun setName(name: String) = change { it.copy(name = name) }

    /**
     * The defaults in the phone's language now, e.g. after the app language changed: the name and the
     * zones (with their help point) follow while they are still the defaults; what was changed stays.
     */
    fun useDefaults(zones: List<String>, helpPoint: String?, name: String) {
        val oldZones = defaultZones
        val oldName = defaultName
        val oldHelpPoint = defaultHelpPoint(oldZones)
        defaultZones = zones
        defaultName = name
        preferredHelpPoint = helpPoint
        change {
            val zonesUntouched = it.zones == oldZones
            it.copy(
                name = if (it.name == oldName) name else it.name,
                zones = if (zonesUntouched) zones else it.zones,
                helpPoint = if (zonesUntouched && !it.helpPointNone && it.helpPoint == oldHelpPoint) defaultHelpPoint(zones) else it.helpPoint,
            )
        }
    }

    fun setEnd(endMillis: Long) = change { it.copy(endMillis = endMillis) }

    fun setIdentity(identity: GuestIdentity) = change { it.copy(identity = identity) }

    fun setReporterPicksZone(picks: Boolean) = change { it.copy(reporterPicksZone = picks) }

    fun setPublicAlerts(allowed: Boolean) = change { it.copy(publicAlerts = allowed) }

    fun setTeamChat(on: Boolean) = change { it.copy(teamChat = on) }

    fun setMissingPersons(on: Boolean) = change { it.copy(missingPersons = on) }

    fun setRing(ring: AlertRing) = change { it.copy(silentAlarms = ring == AlertRing.SILENT, loudAlarms = ring == AlertRing.LOUD) }

    fun setDefaultAlarmSound(on: Boolean) = change { it.copy(defaultAlarmSound = on) }

    fun setHeartbeatMinutes(minutes: Int) = change {
        it.copy(heartbeatMinutes = minutes.coerceIn(EventInfo.HEARTBEAT_MINUTES.first, EventInfo.HEARTBEAT_MINUTES.last))
    }

    fun addZone(zone: String): ZoneProblem? {
        val name = zone.trim()
        val zones = _state.value.zones
        val problem = when {
            name.isEmpty() -> ZoneProblem.BLANK
            name.length > EventInfo.MAX_NEW_ZONE_LENGTH -> ZoneProblem.TOO_LONG
            zones.any { it.equals(name, ignoreCase = true) } -> ZoneProblem.DUPLICATE
            zones.size >= EventInfo.MAX_NEW_ZONES -> ZoneProblem.TOO_MANY
            else -> null
        }
        if (problem == null) change { it.copy(zones = it.zones + name, helpPoint = if (it.zones.isEmpty() && !it.helpPointNone) name else it.helpPoint) }
        return problem
    }

    /** Removing the help point makes the default one the help point again. */
    fun removeZone(zone: String) = change {
        val zones = it.zones - zone
        it.copy(zones = zones, helpPoint = if (it.helpPoint == zone) defaultHelpPoint(zones) else it.helpPoint)
    }

    /** [zone] is one of the zones, or null for none. */
    fun setHelpPoint(zone: String?) = change { if (zone == null || zone in it.zones) it.copy(helpPoint = zone, helpPointNone = zone == null) else it }

    private fun defaultHelpPoint(zones: List<String>): String? = zones.firstOrNull { it == preferredHelpPoint } ?: zones.firstOrNull()

    /** Creates the event in the background; then [created] turns true, otherwise the reasons are in [state]. */
    fun create(deviceSecure: Boolean) {
        if (creating || _created.value) return
        val current = validate(_state.value)
        if (current.errors.isNotEmpty()) {
            _state.value = current
            return
        }
        if (!deviceSecure) {
            _state.value = current.copy(errors = setOf(NewEventError.NO_SCREEN_LOCK))
            return
        }
        creating = true
        viewModelScope.launch {
            try {
                save(current)
            } finally {
                creating = false
            }
        }
    }

    private suspend fun save(current: NewEventState) {
        val created = repository.createEvent(
            EventInfo(
                eventId = EventId(random.nextInt()),
                name = current.name.trim(),
                createdAtMillis = wallClock(),
                expiresAtMillis = current.expiresAtMillis,
                version = 1,
                zones = current.zones,
                identity = current.identity,
                reporterPicksZone = current.reporterPicksZone,
                publicAlerts = current.publicAlerts,
                teamChat = current.teamChat,
                missingPersons = current.missingPersons,
                silentAlarms = current.silentAlarms,
                loudAlarms = current.loudAlarms && !current.silentAlarms,
                // With silent alarms there is no sound to fix.
                defaultAlarmSound = current.defaultAlarmSound && !current.silentAlarms,
                heartbeatMinutes = current.heartbeatMinutes,
                helpPoint = current.helpPoint?.let { current.zones.indexOf(it) }?.takeIf { it >= 0 }?.let { fairylight.core.ZoneId(it) },
            ),
        )
        if (created == null) {
            _state.value = current.copy(errors = setOf(NewEventError.NOT_SAVED))
        } else {
            draft.value = null
            _created.value = true
        }
    }

    private fun change(transform: (NewEventState) -> NewEventState) {
        _state.update { validate(transform(it)) }
        draft.value = _state.value
        saved?.saveDraft(_state.value)
    }

    private fun validate(state: NewEventState): NewEventState {
        val now = wallClock()
        val name = state.name.trim()
        val errors = buildSet {
            if (name.isEmpty()) add(NewEventError.NAME_MISSING)
            if (name.length > EventInfo.MAX_NAME_LENGTH) add(NewEventError.NAME_TOO_LONG)
            if (state.endMillis <= now) add(NewEventError.END_IN_PAST)
            if (state.expiresAtMillis - now > EventInfo.MAX_SPAN_MILLIS) add(NewEventError.TOO_LONG)
            if (state.zones.size < EventInfo.MIN_NEW_ZONES) add(NewEventError.TOO_FEW_ZONES)
        }
        return state.copy(errors = errors)
    }

    /** The end dates the picker offers: today up to a month ahead. */
    fun endDates(zone: ZoneId): ClosedRange<java.time.LocalDate> = firstEndDate(wallClock(), zone)..lastEndDate(wallClock(), zone)

    companion object {
        private val random = SecureRandom()
        /**
         * Each field of the draft is kept under its own key, as plain values only: a draft kept by
         * another app version then still loads, and a field it lacks gets its default.
         */
        private const val DRAFT = "draft."

        private fun SavedStateHandle.saveDraft(state: NewEventState) {
            set(DRAFT + "name", state.name)
            set(DRAFT + "endMillis", state.endMillis)
            set(DRAFT + "zones", ArrayList(state.zones))
            set(DRAFT + "identity", state.identity.name)
            set(DRAFT + "reporterPicksZone", state.reporterPicksZone)
            set(DRAFT + "publicAlerts", state.publicAlerts)
            set(DRAFT + "teamChat", state.teamChat)
            set(DRAFT + "missingPersons", state.missingPersons)
            set(DRAFT + "silentAlarms", state.silentAlarms)
            set(DRAFT + "loudAlarms", state.loudAlarms)
            set(DRAFT + "defaultAlarmSound", state.defaultAlarmSound)
            set(DRAFT + "heartbeatMinutes", state.heartbeatMinutes)
            set(DRAFT + "helpPoint", state.helpPoint)
            set(DRAFT + "helpPointNone", state.helpPointNone)
        }

        /** The draft kept by [saveDraft], or null when there is none; without a help point choice it gets [defaultHelpPoint]. */
        private fun SavedStateHandle.restoreDraft(defaultHelpPoint: (List<String>) -> String?): NewEventState? {
            val defaults = NewEventState(
                name = get<String>(DRAFT + "name") ?: return null,
                endMillis = get<Long>(DRAFT + "endMillis") ?: return null,
                zones = get<ArrayList<String>>(DRAFT + "zones") ?: return null,
                errors = emptySet(),
            )
            val helpPointNone = get<Boolean>(DRAFT + "helpPointNone") ?: defaults.helpPointNone
            return defaults.copy(
                identity = GuestIdentity.entries.firstOrNull { it.name == get<String>(DRAFT + "identity") } ?: defaults.identity,
                reporterPicksZone = get<Boolean>(DRAFT + "reporterPicksZone") ?: defaults.reporterPicksZone,
                publicAlerts = get<Boolean>(DRAFT + "publicAlerts") ?: defaults.publicAlerts,
                teamChat = get<Boolean>(DRAFT + "teamChat") ?: defaults.teamChat,
                missingPersons = get<Boolean>(DRAFT + "missingPersons") ?: defaults.missingPersons,
                silentAlarms = get<Boolean>(DRAFT + "silentAlarms") ?: defaults.silentAlarms,
                loudAlarms = get<Boolean>(DRAFT + "loudAlarms") ?: defaults.loudAlarms,
                defaultAlarmSound = get<Boolean>(DRAFT + "defaultAlarmSound") ?: defaults.defaultAlarmSound,
                heartbeatMinutes = get<Int>(DRAFT + "heartbeatMinutes") ?: defaults.heartbeatMinutes,
                helpPoint = get<String>(DRAFT + "helpPoint")?.takeIf { it in defaults.zones } ?: if (helpPointNone) null else defaultHelpPoint(defaults.zones),
                helpPointNone = helpPointNone,
            )
        }

        /** The earliest end date the picker offers: today. */
        fun firstEndDate(now: Long, zone: ZoneId): java.time.LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

        /** The latest end date the picker offers: a month from today (codes then last at most 32 days). */
        fun lastEndDate(now: Long, zone: ZoneId): java.time.LocalDate = firstEndDate(now, zone).plusMonths(1)

        /** The default event name: [template] (e.g. "Party on %1$s") with today's weekday in [locale]. */
        fun partyName(template: String, now: Long, zone: ZoneId, locale: java.util.Locale): String {
            val weekday = Instant.ofEpochMilli(now).atZone(zone).format(java.time.format.DateTimeFormatter.ofPattern("EEEE", locale))
            return String.format(locale, template, weekday).take(EventInfo.MAX_NAME_LENGTH)
        }

        /** Parties end in the early morning: default to the next 04:00 local time. */
        private fun nextFourAm(now: Long): Long {
            val zone = ZoneId.systemDefault()
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val candidate = today.atTime(LocalTime.of(4, 0)).atZone(zone).toInstant().toEpochMilli()
            return if (candidate > now) candidate else today.plusDays(1).atTime(LocalTime.of(4, 0)).atZone(zone).toInstant().toEpochMilli()
        }
    }
}
