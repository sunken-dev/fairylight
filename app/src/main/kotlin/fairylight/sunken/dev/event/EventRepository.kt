package fairylight.sunken.dev.event

import fairylight.core.event.CodeFormat
import fairylight.core.event.DecodedCode
import fairylight.core.event.EntranceCode
import fairylight.core.event.EventInfo
import fairylight.core.event.EventRules
import fairylight.core.event.InvalidReason
import fairylight.core.event.TeamCode
import fairylight.core.event.TeamCodeDecision
import fairylight.sunken.dev.crypto.EventKeys
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface EventMode {
    data object None : EventMode

    data class Guest(val entrance: EntranceCode) : EventMode

    data class Team(val team: TeamCode) : EventMode {
        val entrance: EntranceCode by lazy { EventKeys.entranceFor(team) }
    }
}

val EventMode.event: EventInfo?
    get() = when (this) {
        EventMode.None -> null
        is EventMode.Guest -> entrance.event
        is EventMode.Team -> team.event
    }

sealed interface ScanOutcome {
    data class Joined(val mode: EventMode, val clockWarning: Boolean, val conflict: Boolean = false) : ScanOutcome
    data class Refused(val reason: RefusalReason) : ScanOutcome
}

enum class RefusalReason { INVALID_CODE, UNSUPPORTED_VERSION, OLDER_TEAM_CODE, KEYS_CHANGED, OTHER_EVENT_ACTIVE, NO_SCREEN_LOCK, EXPIRED, NOT_SAVED }

/** The phone's role for tonight: no event, guest (entrance code) or team (team code). */
class EventRepository(private val store: EventStore, private val wallClock: () -> Long) {
    private val _mode = MutableStateFlow(load())
    val mode: StateFlow<EventMode> = _mode.asStateFlow()

    @Synchronized
    fun applyScanned(text: String, deviceSecure: Boolean): ScanOutcome = when (val decoded = CodeFormat.decode(text)) {
        is DecodedCode.Invalid -> ScanOutcome.Refused(
            if (decoded.reason == InvalidReason.UNSUPPORTED_VERSION) RefusalReason.UNSUPPORTED_VERSION else RefusalReason.INVALID_CODE,
        )
        is DecodedCode.Entrance ->
            if (EventKeys.isUsable(decoded.code)) applyEntrance(decoded.code) else ScanOutcome.Refused(RefusalReason.INVALID_CODE)
        is DecodedCode.Team ->
            if (EventKeys.isUsable(decoded.code)) applyTeam(decoded.code, deviceSecure) else ScanOutcome.Refused(RefusalReason.INVALID_CODE)
    }

    /** Creates a new event on this phone, which becomes a team phone for it; null when it could not be saved. */
    @Synchronized
    fun createEvent(info: EventInfo): TeamCode? = EventKeys.newEvent(info).takeIf { set(EventMode.Team(it)) }

    /** For a lost team phone: everyone else rescans the new version at the meeting point. */
    @Synchronized
    fun newTeamVersion(): TeamCode? {
        val current = _mode.value as? EventMode.Team ?: return null
        return EventKeys.nextTeamVersion(current.team).takeIf { set(EventMode.Team(it)) }
    }

    @Synchronized
    fun leave() {
        store.clear()
        _mode.value = EventMode.None
    }

    @Synchronized
    fun wipeIfExpired(somethingOpen: Boolean): Boolean {
        val event = _mode.value.event ?: return false
        if (!EventRules.shouldWipe(wallClock(), event, somethingOpen)) return false
        leave()
        return true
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
            EventMode.None -> null
        }
        if (known != null && !known.hasSameKeys(code)) return ScanOutcome.Refused(RefusalReason.KEYS_CHANGED)
        if (current !is EventMode.Team && !set(EventMode.Guest(code))) return ScanOutcome.Refused(RefusalReason.NOT_SAVED)
        return joined(code.event)
    }

    private fun applyTeam(code: TeamCode, deviceSecure: Boolean): ScanOutcome {
        if (expired(code.event)) return ScanOutcome.Refused(RefusalReason.EXPIRED)
        if (!deviceSecure) return ScanOutcome.Refused(RefusalReason.NO_SCREEN_LOCK)
        val current = _mode.value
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
            TeamCodeDecision.SAME -> joined(code.event)
            TeamCodeDecision.REJECT_OLDER -> ScanOutcome.Refused(RefusalReason.OLDER_TEAM_CODE)
            TeamCodeDecision.CONFLICT_KEEP_CURRENT -> joined(current.team.event, conflict = true)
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
            is EventMode.Guest -> store.write(CodeFormat.encodeEntrance(mode.entrance))
            is EventMode.Team -> store.write(CodeFormat.encodeTeam(mode.team))
        }
        if (stored) _mode.value = mode
        return stored
    }

    private fun load(): EventMode = when (val decoded = store.read()?.let(CodeFormat::decode)) {
        is DecodedCode.Entrance -> if (EventKeys.isUsable(decoded.code)) EventMode.Guest(decoded.code) else EventMode.None.also { store.clear() }
        is DecodedCode.Team -> if (EventKeys.isUsable(decoded.code)) EventMode.Team(decoded.code) else EventMode.None.also { store.clear() }
        is DecodedCode.Invalid -> EventMode.None.also { store.clear() }
        null -> EventMode.None
    }
}

/** Within one event the public keys never change; a code with other keys is not tonight's. */
private fun EntranceCode.hasSameKeys(other: EntranceCode): Boolean =
    verifyKey.contentEquals(other.verifyKey) && wristKey.contentEquals(other.wristKey)
