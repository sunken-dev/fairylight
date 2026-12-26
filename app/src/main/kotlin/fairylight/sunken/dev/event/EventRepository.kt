package fairylight.sunken.dev.event

import fairylight.core.event.Beacon as CoreBeacon
import fairylight.core.event.BeaconCode
import fairylight.core.event.CodeFormat
import fairylight.core.event.DecodedCode
import fairylight.core.event.EntranceCode
import fairylight.core.event.EventInfo
import fairylight.core.event.EventRules
import fairylight.core.event.InvalidReason
import fairylight.core.event.TeamCode
import fairylight.core.event.TeamCodeDecision
import fairylight.sunken.dev.crypto.BeaconKeyring
import fairylight.sunken.dev.crypto.EventKeys
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface EventMode {
    data object None : EventMode

    /** [keptTeam]: a team phone in guest mode keeps its team code to switch back without a scan. */
    data class Guest(val entrance: EntranceCode, val keptTeam: TeamCode? = null) : EventMode

    data class Team(val team: TeamCode) : EventMode {
        val entrance: EntranceCode by lazy { EventKeys.entranceFor(team) }
    }

    /** This phone only passes messages on and tells where it stands; it has no key of the team. */
    data class Beacon(val beacon: CoreBeacon) : EventMode
}

val EventMode.event: EventInfo?
    get() = when (this) {
        EventMode.None -> null
        is EventMode.Guest -> entrance.event
        is EventMode.Team -> team.event
        is EventMode.Beacon -> beacon.setup.event
    }

sealed interface ScanOutcome {
    data class Joined(val mode: EventMode, val clockWarning: Boolean, val conflict: Boolean = false) : ScanOutcome
    data class Refused(val reason: RefusalReason) : ScanOutcome
}

enum class RefusalReason { INVALID_CODE, UNSUPPORTED_VERSION, OLDER_TEAM_CODE, KEYS_CHANGED, OTHER_EVENT_ACTIVE, NO_SCREEN_LOCK, EXPIRED, NOT_SAVED, IS_BEACON }

/**
 * The phone's role for tonight: no event, guest (entrance code), team (team code) or beacon. The stored
 * event is read by [load] or before the first change; until then [mode] is [EventMode.None]. Every
 * change is stored first (encrypted) on [io], one at a time; callers may be on the main thread.
 */
class EventRepository(
    private val store: EventStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val wallClock: () -> Long,
) {
    private val _mode = MutableStateFlow<EventMode>(EventMode.None)
    val mode: StateFlow<EventMode> = _mode.asStateFlow()
    private val changing = Mutex()
    private var loaded = false

    /** Reads the stored event into [mode], once. */
    suspend fun load() = change { }

    suspend fun applyScanned(text: String, deviceSecure: Boolean): ScanOutcome = change { scanned(text, deviceSecure) }

    private fun scanned(text: String, deviceSecure: Boolean): ScanOutcome =
        if (_mode.value is EventMode.Beacon) ScanOutcome.Refused(RefusalReason.IS_BEACON) else joinWith(text, deviceSecure)

    private fun joinWith(text: String, deviceSecure: Boolean): ScanOutcome = when (val decoded = CodeFormat.decode(text)) {
        is DecodedCode.Invalid -> ScanOutcome.Refused(
            if (decoded.reason == InvalidReason.UNSUPPORTED_VERSION) RefusalReason.UNSUPPORTED_VERSION else RefusalReason.INVALID_CODE,
        )
        is DecodedCode.Entrance ->
            if (EventKeys.isUsable(decoded.code)) applyEntrance(decoded.code) else ScanOutcome.Refused(RefusalReason.INVALID_CODE)
        is DecodedCode.Team ->
            if (EventKeys.isUsable(decoded.code)) applyTeam(decoded.code, deviceSecure) else ScanOutcome.Refused(RefusalReason.INVALID_CODE)
    }

    /** Creates a new event on this phone, which becomes a team phone for it; null when it could not be saved. */
    suspend fun createEvent(info: EventInfo): TeamCode? = change { EventKeys.newEvent(info).takeIf { set(EventMode.Team(it)) } }

    /** For a lost team phone: everyone else rescans the new version at the meeting point. */
    suspend fun newTeamVersion(): TeamCode? = change {
        (_mode.value as? EventMode.Team)?.let { current -> EventKeys.nextTeamVersion(current.team).takeIf { set(EventMode.Team(it)) } }
    }

    /** A team phone acts as a guest phone for a while; false when this is no team phone or saving failed. */
    suspend fun switchToGuest(): Boolean = change {
        val current = _mode.value as? EventMode.Team
        current != null && set(EventMode.Guest(current.entrance, keptTeam = current.team))
    }

    /** Back to team mode with the kept team code; false when no team code is kept or saving failed. */
    suspend fun switchToTeam(): Boolean = change {
        val kept = (_mode.value as? EventMode.Guest)?.keptTeam
        kept != null && set(EventMode.Team(kept))
    }

    /** Makes this phone, which is in no event, the beacon the team set up. */
    suspend fun becomeBeacon(beacon: CoreBeacon): ScanOutcome = change {
        val refusal = when {
            !BeaconKeyring.isGenuine(beacon) -> RefusalReason.INVALID_CODE
            expired(beacon.setup.event) -> RefusalReason.EXPIRED
            _mode.value is EventMode.Beacon -> RefusalReason.IS_BEACON
            _mode.value != EventMode.None -> RefusalReason.OTHER_EVENT_ACTIVE
            else -> null
        }
        when {
            refusal != null -> ScanOutcome.Refused(refusal)
            set(EventMode.Beacon(beacon)) -> joined(beacon.setup.event)
            else -> ScanOutcome.Refused(RefusalReason.NOT_SAVED)
        }
    }

    /** A team phone turns into [beacon] of its own event, and its team code goes; false when it is no such team phone (any more) or saving failed. */
    suspend fun switchToBeacon(beacon: CoreBeacon): Boolean = change {
        val current = _mode.value as? EventMode.Team
        current != null &&
            current.team.event.eventId == beacon.setup.eventId &&
            current.entrance.verifyKey.contentEquals(beacon.setup.verifyKey) &&
            BeaconKeyring.isGenuine(beacon) &&
            set(EventMode.Beacon(beacon))
    }

    /** This beacon takes a newer setup of its event, i.e. another zone; false when it is no longer that beacon, for any other setup, or when saving failed. */
    suspend fun moveBeacon(newer: CoreBeacon): Boolean = change {
        val current = (_mode.value as? EventMode.Beacon)?.beacon
        current != null &&
            current.keys == newer.keys &&
            newer.setup.isOfSameEvent(current.setup) &&
            newer.setup.atWall > current.setup.atWall &&
            BeaconKeyring.isGenuine(newer) &&
            set(EventMode.Beacon(newer))
    }

    suspend fun leave() = change { clear() }

    suspend fun wipeIfExpired(somethingOpen: Boolean): Boolean = change {
        val event = _mode.value.event
        val wipe = event != null && EventRules.shouldWipe(wallClock(), event, somethingOpen)
        if (wipe) clear()
        wipe
    }

    private suspend fun <T> change(block: () -> T): T = withContext(io) {
        changing.withLock {
            if (!loaded) {
                _mode.value = stored()
                loaded = true
            }
            block()
        }
    }

    private fun clear() {
        store.clear()
        _mode.value = EventMode.None
    }

    private fun applyEntrance(code: EntranceCode): ScanOutcome {
        if (expired(code.event)) return ScanOutcome.Refused(RefusalReason.EXPIRED)
        val current = _mode.value
        val currentEvent = current.event
        if (currentEvent != null && currentEvent.eventId != code.event.eventId) {
            return ScanOutcome.Refused(RefusalReason.OTHER_EVENT_ACTIVE)
        }
        val known = when (current) {
            is EventMode.Guest -> current.entrance
            is EventMode.Team -> current.entrance
            is EventMode.Beacon, EventMode.None -> null
        }
        if (known != null && !known.hasSameKeys(code)) return ScanOutcome.Refused(RefusalReason.KEYS_CHANGED)
        val keepsMode = current is EventMode.Team || (current is EventMode.Guest && current.keptTeam != null)
        if (!keepsMode && !set(EventMode.Guest(code))) return ScanOutcome.Refused(RefusalReason.NOT_SAVED)
        return joined(code.event)
    }

    private fun applyTeam(code: TeamCode, deviceSecure: Boolean): ScanOutcome {
        if (expired(code.event)) return ScanOutcome.Refused(RefusalReason.EXPIRED)
        if (!deviceSecure) return ScanOutcome.Refused(RefusalReason.NO_SCREEN_LOCK)
        // Scanning the team code in guest mode switches back, judged against the kept team code.
        val current = (_mode.value as? EventMode.Guest)?.keptTeam?.let { EventMode.Team(it) } ?: _mode.value
        val currentEvent = current.event
        if (currentEvent != null && currentEvent.eventId != code.event.eventId) {
            return ScanOutcome.Refused(RefusalReason.OTHER_EVENT_ACTIVE)
        }
        if (current is EventMode.Guest && !current.entrance.hasSameKeys(EventKeys.entranceFor(code))) {
            return ScanOutcome.Refused(RefusalReason.KEYS_CHANGED)
        }
        if (current !is EventMode.Team) {
            return if (set(EventMode.Team(code))) joined(code.event) else ScanOutcome.Refused(RefusalReason.NOT_SAVED)
        }
        return when (EventRules.compareTeamCodes(current.team, code)) {
            TeamCodeDecision.ACCEPT_NEWER ->
                if (set(EventMode.Team(code))) joined(code.event) else ScanOutcome.Refused(RefusalReason.NOT_SAVED)
            TeamCodeDecision.SAME -> if (_mode.value == current || set(current)) joined(code.event) else ScanOutcome.Refused(RefusalReason.NOT_SAVED)
            TeamCodeDecision.REJECT_OLDER -> ScanOutcome.Refused(RefusalReason.OLDER_TEAM_CODE)
            TeamCodeDecision.CONFLICT_KEEP_CURRENT ->
                if (_mode.value == current || set(current)) joined(current.team.event, conflict = true) else ScanOutcome.Refused(RefusalReason.NOT_SAVED)
            TeamCodeDecision.CONFLICT_TAKE_SCANNED ->
                if (set(EventMode.Team(code))) joined(code.event, conflict = true) else ScanOutcome.Refused(RefusalReason.NOT_SAVED)
            TeamCodeDecision.OTHER_EVENT -> ScanOutcome.Refused(RefusalReason.OTHER_EVENT_ACTIVE)
            TeamCodeDecision.KEYS_CHANGED -> ScanOutcome.Refused(RefusalReason.KEYS_CHANGED)
        }
    }

    private fun joined(event: EventInfo, conflict: Boolean = false) =
        ScanOutcome.Joined(_mode.value, EventRules.clockLooksWrong(wallClock(), event), conflict)

    private fun expired(event: EventInfo) = wallClock() >= event.expiresAtMillis

    /** Stores first, then switches; when storing fails nothing changes. */
    private fun set(mode: EventMode): Boolean {
        val stored = when (mode) {
            EventMode.None -> true.also { store.clear() }
            is EventMode.Guest -> store.write(mode.keptTeam?.let { GUEST_MODE_MARK + CodeFormat.encodeTeam(it) } ?: CodeFormat.encodeEntrance(mode.entrance))
            is EventMode.Team -> store.write(CodeFormat.encodeTeam(mode.team))
            is EventMode.Beacon -> store.write(BeaconCode.encodeSecret(mode.beacon))
        }
        if (stored) _mode.value = mode
        return stored
    }

    private fun stored(): EventMode {
        val text = store.read()
        text?.let(BeaconCode::decodeSecret)?.takeIf(BeaconKeyring::isGenuine)?.let { return EventMode.Beacon(it) }
        val guestMode = text?.startsWith(GUEST_MODE_MARK) == true
        return when (val decoded = text?.removePrefix(GUEST_MODE_MARK)?.let(CodeFormat::decode)) {
            is DecodedCode.Entrance -> if (EventKeys.isUsable(decoded.code)) EventMode.Guest(decoded.code) else EventMode.None.also { store.clear() }
            is DecodedCode.Team -> when {
                !EventKeys.isUsable(decoded.code) -> EventMode.None.also { store.clear() }
                guestMode -> EventMode.Guest(EventKeys.entranceFor(decoded.code), keptTeam = decoded.code)
                else -> EventMode.Team(decoded.code)
            }
            is DecodedCode.Invalid -> EventMode.None.also { store.clear() }
            null -> EventMode.None
        }
    }

    private companion object {
        /** Stored before the team code while a team phone is in guest mode. */
        const val GUEST_MODE_MARK = "guest-mode:"
    }
}

/** Within one event the public keys never change; a code with other keys is not tonight's. */
private fun EntranceCode.hasSameKeys(other: EntranceCode): Boolean =
    verifyKey.contentEquals(other.verifyKey) && wristKey.contentEquals(other.wristKey)
