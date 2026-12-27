package fairylight.sunken.dev.team

import fairylight.core.event.cleanFreeText
import fairylight.core.event.fitText
import fairylight.core.AlertReply
import fairylight.core.BeaconReport
import fairylight.core.BeaconSetupMessage
import fairylight.core.Envelope
import fairylight.core.GuestAlert
import fairylight.core.GuestCancel
import fairylight.core.MeshNode
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.PublicAlert
import fairylight.core.PublicAlertWithdrawal
import fairylight.core.ReplyKind
import fairylight.core.TeamPayload
import fairylight.core.WristNumber
import fairylight.core.PeerId
import fairylight.core.ZoneId
import fairylight.core.team.NetworkMap
import fairylight.core.event.Beacon
import fairylight.core.event.BeaconKeys
import fairylight.core.event.TeamCode
import fairylight.core.randomMessageId
import fairylight.core.team.SightingEntry
import fairylight.core.team.SightingLog
import fairylight.core.team.TeamAlertInbox
import fairylight.core.team.TeamAlertPhase
import fairylight.core.team.TeamBoard
import fairylight.core.team.TeamCodec
import fairylight.core.team.TeamMessage
import fairylight.core.team.TeamTime
import fairylight.core.team.allows
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.crypto.HpkeWristOpener
import fairylight.sunken.dev.crypto.TeamBeacons
import fairylight.sunken.dev.crypto.TinkPublicAlertSigner
import fairylight.sunken.dev.crypto.TinkReplySigner
import fairylight.sunken.dev.crypto.TinkReplyVerifier
import fairylight.sunken.dev.crypto.TinkTeamCipher
import fairylight.sunken.dev.profile.UserProfile
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import java.security.SecureRandom
import kotlin.random.Random
import kotlin.random.asKotlinRandom

/**
 * The team side of the mesh for one event: alerts with their replies, guest texts and
 * resolutions, sightings, broadcasts, status and missing persons, and public alerts out to
 * guests. The node never hands a phone its own messages back, so this phone's own actions are
 * applied locally right away. Team message times come from inside the encryption and are
 * only accepted when plausible (TeamTime).
 */
class TeamSession(
    team: TeamCode,
    private val node: MeshNode,
    parent: CoroutineScope,
    private val clock: MonotonicClock,
    /** This member as the team sees them, e.g. "Kim (they/them)"; null when not set yet. */
    private val reporterName: () -> String?,
    /** What this member goes by while [reporterName] has none, in the phone's language. */
    private val fallbackName: () -> String,
    private val random: Random = SecureRandom().asKotlinRandom(),
    /** Random per phone and event, so status from two members with the same name stays apart. */
    val memberId: Long = random.nextLong(),
    private val wallClock: () -> Long = System::currentTimeMillis,
    /** The zone this phone adds to alerts heard without one: the member's last zone. */
    private val zoneForAlerts: () -> ZoneId? = { null },
    /** Name and pronouns for the team list; without a profile the status carries [reporterName]. */
    private val profile: () -> UserProfile? = { null },
    /** The busy choice saved for this event, read before the first status goes out. */
    private val savedBusy: suspend () -> Boolean = { false },
    /** Saves a new busy choice, so a restart keeps it. */
    private val onBusy: suspend (Boolean) -> Unit = {},
    /** This phone's battery for its heartbeat; null when unknown or not shared (Settings). */
    private val battery: suspend () -> BatteryLevel? = { null },
    /** Keeps the CPU running for at most the given time or until closed, so a timer also ends on time with the screen off. */
    private val keepAwake: (timeoutMillis: Long) -> AutoCloseable = { AutoCloseable {} },
    /** Phones this one hears right now, with signal strength, for the network heartbeat. */
    private val neighbours: () -> Map<PeerId, Int> = { emptyMap() },
    /** Public alerts and withdrawals this phone sent; the node never hands them back, but the team list shows them too. */
    private val onOwnMessage: (Envelope) -> Unit = {},
    /** The team resolved a call, here or on another phone; nobody needs to hear it any more, also after a restart. */
    private val onResolved: (TeamMessage.AlertResolved) -> Unit = {},
    /** Resolutions of tonight's event kept from before a restart (ResolvedAlertStore). */
    resolvedBefore: List<TeamMessage.AlertResolved> = emptyList(),
    /** Every chat message applied here, its own and received ones: a broadcast or its edit, delete, reaction or pin. */
    private val onChat: (TeamMessage) -> Unit = {},
    /** Zone of the strongest beacon this phone hears right now; null while it hears none. */
    private val strongestBeaconZone: () -> ZoneId? = { null },
    /** Saves the zone of a beacon that came near as this member's own ([followBeacon]). */
    private val onNearZone: suspend (ZoneId) -> Unit = {},
    /** Chat messages of tonight's event kept from before a restart (TeamChatStore), shown again as they were. */
    chatBefore: List<TeamMessage> = emptyList(),
    /** Messages held since before a restart: teammates may have dealt with their alerts since, so these ring only [CATCH_UP_MILLIS] after the mesh runs. */
    private val fromBeforeRestart: Set<MessageId> = emptySet(),
    /** Returns once the mesh runs, so phones nearby can tell news. */
    private val awaitMesh: suspend () -> Unit = {},
    /** Earlier team codes of this event kept from before a restart (OlderTeamCodeStore). */
    olderCodes: List<OlderTeamCode> = emptyList(),
    /** The code [team] replaced while no session ran, as this phone was in guest mode. */
    replacedInGuestMode: TeamCode? = null,
    /** Keeps the earlier team codes whenever a newer one replaces the current one. */
    private val onOlderCodes: (List<OlderTeamCode>) -> Unit = {},
) : AutoCloseable {
    private val job = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + job)
    private val eventId = team.event.eventId

    /** Everything that depends on the team code version, swapped together so a message never mixes versions. */
    private class Keys(val team: TeamCode) {
        val cipher = TinkTeamCipher(team)
        val signer = TinkReplySigner(team)
        val publicSigner = TinkPublicAlertSigner(team)
        val opener = HpkeWristOpener(team)
        val beacons = TeamBeacons(team)
    }

    @Volatile private var keys = Keys(team)
    private val team: TeamCode get() = keys.team

    private class OlderKeys(val kept: OlderTeamCode) {
        val version = kept.code.event.version
        val cipher = TinkTeamCipher(kept.code)
    }

    /** Earlier team codes this phone held, oldest first: for messages taken in under them and to recognise phones still on them. */
    @Volatile private var older = olderCodes.filter { it.code.event.eventId == eventId }.map(::OlderKeys)

    val inbox = TeamAlertInbox(eventId, TinkReplyVerifier(EventKeys.entranceFor(team)), clock)
    val sightings = SightingLog(team.event.identity)
    val board = TeamBoard()
    val network = NetworkMap()

    /** The beacons that have reported, by id: their keys are what giving them another zone needs. */
    private val beaconKeys = java.util.concurrent.ConcurrentHashMap<Long, BeaconKeys>()

    private var lastSetupAt = 0L

    /** Reports, missing persons and chat messages this phone sent. */
    private val ownIds = java.util.Collections.synchronizedSet(HashSet<MessageId>())

    private val _silenced = MutableStateFlow<Set<MessageId>>(emptySet())

    /** Calls this phone no longer rings for, though the team may not know yet; the other phones ring on. */
    val silenced: StateFlow<Set<MessageId>> = _silenced.asStateFlow()

    /** Stops this phone ringing for [alertId] at once, e.g. on the tap that resolves it. */
    fun silence(alertId: MessageId) = _silenced.update { it + alertId }

    /** Lets this phone ring for [alertId] again if it still needs someone. */
    fun ringAgain(alertId: MessageId) = _silenced.update { it - alertId }

    private val _muted = MutableStateFlow<Map<MessageId, Long>>(emptyMap())

    /** Alerts muted on this phone for [MUTE_MILLIS] ([mute]), with when each mute ends on the monotonic clock. */
    val muted: StateFlow<Map<MessageId, Long>> = _muted.asStateFlow()

    /** Messages whose alerts wait for news from phones nearby before they ring. */
    private val catchingUp = MutableStateFlow(fromBeforeRestart)

    /** Alerts this phone does not ring for right now: [silenced], [muted] or [catchingUp]. */
    val quiet: Flow<Set<MessageId>> = combine(_silenced, _muted, catchingUp) { silenced, muted, waiting -> silenced + muted.keys + waiting }

    /**
     * Stops this phone ringing for [alertId] for [MUTE_MILLIS]; the other phones ring on. Afterwards
     * it rings again only if the alert still needs someone (open and nobody coming, see ringPlans).
     * The CPU is kept awake ([keepAwake]) while the mute lasts, so the minute also ends on time with
     * the screen off; the mute ends early once the alert no longer rings (someone is coming, resolved).
     */
    fun mute(alertId: MessageId) {
        var added = false
        _muted.update { muted ->
            added = alertId !in muted
            if (added) muted + (alertId to clock.nowMillis() + MUTE_MILLIS) else muted
        }
        if (!added) return
        val awake = keepAwake(MUTE_MILLIS + WAKE_MARGIN_MILLIS)
        scope.launch {
            try {
                withTimeoutOrNull(MUTE_MILLIS) {
                    inbox.alerts.first { alerts -> alerts.none { it.id == alertId && it.rings } }
                }
            } finally {
                awake.close()
                _muted.update { it - alertId }
            }
        }
    }

    private val _nearZone = MutableStateFlow<ZoneId?>(null)

    /** Zone of the beacon nearest to this member; null while none is heard. */
    val nearZone: StateFlow<ZoneId?> = _nearZone.asStateFlow()

    /** A near beacon's zone until it is saved as this member's own ([saveNearZone]). */
    @Volatile private var switchingTo: ZoneId? = null

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _olderCodeSeenAt = MutableStateFlow<Long?>(null)

    /** Wall time of the last message from a team phone still on an older team code version. */
    val olderCodeSeenAt: StateFlow<Long?> = _olderCodeSeenAt.asStateFlow()

    init {
        replacedInGuestMode?.let(::keepReplaced)
        // Before any message is read: a call this phone saw resolved before a restart may come back
        // (its guest may not have heard yet that it was resolved) and must not ring again.
        resolvedBefore.forEach(::apply)
        // Shown only: these were applied and kept before the restart, so nothing is sent or handed on again.
        board.onMessages(chatBefore)
        scope.launch(start = CoroutineStart.UNDISPATCHED) { node.delivered.collect(::onDelivered) }
        // Messages that arrived before this session existed (e.g. while the phone was a guest, or
        // before a rejoin) are never delivered again: read them once. Readers ignore repeats by id.
        scope.launch {
            node.held().forEach {
                onDelivered(it)
                if (node.isOwn(it.id)) recallOwn(it)
            }
        }
        if (fromBeforeRestart.isNotEmpty()) {
            scope.launch {
                awaitMesh()
                keepAwake(CATCH_UP_MILLIS + WAKE_MARGIN_MILLIS).use { delay(CATCH_UP_MILLIS) }
                catchingUp.value = emptySet()
            }
        }
        scope.launch {
            // Status is kept by every phone only when it changes; in between it is repeated rarely
            // and as a heartbeat, which stores drop after a while, so repeats never pile up.
            // Start from the saved choice, so this phone and its teammates never disagree after a restart.
            _busy.value = savedBusy()
            announceStatus()
            while (isActive) {
                delay(STATUS_HEARTBEAT_MILLIS)
                announceStatus(repeat = true)
            }
        }
        scope.launch {
            while (isActive) {
                followBeacon()
                delay(NEAR_ZONE_POLL_MILLIS)
            }
        }
        scope.launch {
            delay(random.nextLong(0, FIRST_HEARTBEAT_JITTER_MILLIS + 1))
            // The first report knows no neighbours yet; a second one soon after fills in the map.
            sendHeartbeat()
            delay(SECOND_HEARTBEAT_MILLIS)
            while (isActive) {
                sendHeartbeat()
                delay(keys.team.event.heartbeatMinutes * 60_000L + random.nextLong(0, HEARTBEAT_JITTER_MILLIS + 1))
            }
        }
    }

    /**
     * Makes the zone of a beacon newly heard as the strongest this member's own; one picked by hand
     * after that stays until the beacon changes.
     */
    private fun followBeacon() {
        val near = strongestBeaconZone()?.takeIf { it.value in team.event.zones.indices }
        val before = _nearZone.getAndUpdate { near }
        if (near == null || near == before) return
        switchingTo = near
        scope.launch { saveNearZone(near, instead = zoneForAlerts()) }
    }

    /** Saves [near] as the own zone until it shows [instead] of the old one, unless the beacon changes or another zone is picked first. */
    private suspend fun saveNearZone(near: ZoneId, instead: ZoneId?) {
        fun pending() = _nearZone.value == near && near != instead && zoneForAlerts() == instead
        try {
            while (pending()) {
                try {
                    onNearZone(near)
                } catch (_: IOException) {
                    // Storage may be full or busy: tried again below.
                }
                withTimeoutOrNull(NEAR_ZONE_POLL_MILLIS) { while (pending()) delay(SETTING_POLL_MILLIS) }
            }
        } finally {
            if (switchingTo == near) switchingTo = null
        }
    }

    /** Takes over a newer team code version of the same event; everything shown stays. */
    fun adopt(newer: TeamCode) {
        require(newer.event.eventId == eventId) { "A different event needs a new session" }
        keepReplaced(team)
        keys = Keys(newer)
    }

    private fun keepReplaced(code: TeamCode) {
        older = older + OlderKeys(OlderTeamCode.replaced(code, node.held()))
        onOlderCodes(older.map { it.kept })
    }

    suspend fun imComing(alertId: MessageId) {
        val alert = inbox.alerts.value.firstOrNull { it.id == alertId } ?: return
        if (!alert.open || alert.mine) return
        inbox.markComing(alertId)
        // A guest only trusts replies signed with the event key; teammates read the team message.
        if (alert.teammate != null) send(TeamMessage.Coming(alertId, wallClock(), plainName())) else reply(alertId, ReplyKind.COMING)
    }

    /** Asks the other team members to come to [zone]; rings on their phones. */
    suspend fun callTeam(zone: ZoneId): Boolean {
        if (zone.value !in team.event.zones.indices) return false
        val call = TeamMessage.TeamCall(MessageId(random.nextLong()), wallClock(), myName(), zone, memberId)
        if (!send(call)) return false
        inbox.onTeamCall(call, origin = node.self, hops = 0, ageMillis = 0, mine = true)
        return true
    }

    suspend fun resolve(alertId: MessageId) {
        val ofGuest = inbox.alerts.value.firstOrNull { it.id == alertId }?.teammate == null
        sendAndApply(TeamMessage.AlertResolved(alertId, wallClock(), plainName()))
        // The guest cannot read the team's message and may still need help: only they know.
        if (ofGuest) reply(alertId, ReplyKind.RESOLVED)
    }

    /** [who] in the event's guest identity, or null when unknown; false when the report is not valid. */
    suspend fun reportSighting(who: String?, zone: ZoneId, note: String? = null): Boolean {
        if (zone.value !in team.event.zones.indices) return false
        val cleaned = who?.let(team.event.identity::limit)?.takeIf { it.isNotEmpty() }
        val shortNote = note?.let { cleanFreeText(it, TeamMessage.MAX_SIGHTING_NOTE_LENGTH) }
            ?.let { fitText(it, TeamMessage.MAX_SIGHTING_NOTE_LENGTH, TeamMessage.MAX_SIGHTING_NOTE_BYTES).trimEnd() }?.takeIf { it.isNotEmpty() }
        return sendAndApply(TeamMessage.Sighting(MessageId(random.nextLong()), wallClock(), cleaned, zone, plainName(), shortNote))
    }

    /** A chat message to the team; [replyTo] names the message it answers. */
    suspend fun broadcast(text: String, replyTo: MessageId? = null): Boolean {
        val trimmed = text.trim().take(TeamMessage.MAX_BROADCAST_LENGTH)
        if (trimmed.isEmpty()) return false
        return sendAndApply(TeamMessage.Broadcast(MessageId(random.nextLong()), wallClock(), trimmed, myName(), memberId, replyTo))
    }

    /** Changes this phone's own chat message [id] for everyone; false once it is no longer allowed (ChatMessage.changeableBy). */
    suspend fun editBroadcast(id: MessageId, text: String): Boolean {
        val trimmed = text.trim().take(TeamMessage.MAX_BROADCAST_LENGTH)
        val at = wallClock()
        if (trimmed.isEmpty() || !ownChangeable(id, at)) return false
        return sendAndApply(TeamMessage.BroadcastEdit(id, at, trimmed, memberId))
    }

    /** Takes this phone's own chat message [id] back for everyone; the same rules as [editBroadcast]. */
    suspend fun deleteBroadcast(id: MessageId): Boolean {
        val at = wallClock()
        if (!ownChangeable(id, at)) return false
        return sendAndApply(TeamMessage.BroadcastDelete(id, at, memberId))
    }

    /**
     * This phone's reaction to the chat message [id], for every team phone; [emoji] null takes it
     * back. False for a message not on this phone, a deleted one, or more than an emoji's length.
     */
    suspend fun react(id: MessageId, emoji: String?): Boolean {
        if (emoji != null && (emoji.isBlank() || emoji.length > TeamMessage.MAX_REACTION_LENGTH)) return false
        val message = board.broadcasts.value.firstOrNull { it.id == id }
        if (message == null || message.deleted) return false
        return sendAndApply(TeamMessage.BroadcastReaction(id, wallClock(), memberId, myName(), emoji))
    }

    /**
     * Pins the chat message [id] for the whole team, or unpins it; false for a message not on this
     * phone or deleted. With [TeamBoard.MAX_PINNED] pinned already, the oldest pin is taken back first,
     * so it never comes back when a newer one is unpinned.
     */
    suspend fun pin(id: MessageId, pinned: Boolean): Boolean {
        val message = board.broadcasts.value.firstOrNull { it.id == id }
        if (message == null || message.deleted) return false
        val at = wallClock()
        val shown = board.pinned.value
        if (pinned && shown.none { it.id == id } && shown.size >= TeamBoard.MAX_PINNED) {
            sendAndApply(TeamMessage.BroadcastPin(shown.last().id, at, memberId, myName(), pinned = false))
        }
        return sendAndApply(TeamMessage.BroadcastPin(id, at, memberId, myName(), pinned))
    }

    private fun ownChangeable(id: MessageId, at: Long): Boolean =
        board.broadcasts.value.firstOrNull { it.id == id }?.changeableBy(memberId, at) == true

    /** Sends the status again, e.g. after the name or pronouns changed. */
    suspend fun refreshStatus() = announceStatus()

    suspend fun setBusy(busy: Boolean) {
        if (_busy.value == busy) return
        _busy.value = busy
        onBusy(busy)
        announceStatus()
    }

    /** Tells the teammates this member left the event; sent once, just before leaving. */
    suspend fun announceLeaving() = announceStatus(left = true)

    /** Tells the teammates this member switched to guest mode, so they stop listing them. */
    suspend fun announceGuestMode() = announceStatus(offDuty = true)

    /** False without sending anything while the event has missing persons switched off. */
    suspend fun reportMissing(who: String, note: String): Boolean {
        if (!team.event.missingPersons) return false
        // Free text: a name, a number or what the person looks like, whatever the event asks guests for.
        val cleaned = fairylight.core.event.GuestIdentity.NAME.limit(who).take(TeamMessage.MAX_WHO_LENGTH)
        if (cleaned.isEmpty()) return false
        return sendAndApply(TeamMessage.Missing(MessageId(random.nextLong()), wallClock(), cleaned, note.trim().take(TeamMessage.MAX_NOTE_LENGTH), plainName()))
    }

    suspend fun markFound(missingId: MessageId): Boolean = team.event.missingPersons && sendAndApply(TeamMessage.Found(missingId, wallClock(), plainName()))

    /** Sends a signed message to every guest phone of this event. */
    suspend fun sendPublicAlert(text: String): Boolean {
        if (!team.event.publicAlerts) return false
        val trimmed = fitText(text.trim(), PublicAlert.MAX_NEW_TEXT_LENGTH).trimEnd()
        if (trimmed.isEmpty()) return false
        val id = randomMessageId(SecureRandom())
        val at = wallClock()
        onOwnMessage(node.send(PublicAlert(at, trimmed, keys.publicSigner.sign(id, at, trimmed)), eventId, id))
        return true
    }

    /** Takes a public alert off every guest phone. */
    suspend fun withdrawPublicAlert(alertId: MessageId) {
        onOwnMessage(node.send(PublicAlertWithdrawal(alertId, keys.publicSigner.signWithdrawal(alertId)), eventId))
    }

    /** Tells the team phones which zone an alert came from, when it carried none. */
    suspend fun addAlertZone(alertId: MessageId, zone: ZoneId) {
        if (zone.value !in team.event.zones.indices) return
        sendAndApply(TeamMessage.AlertZone(alertId, wallClock(), zone))
    }

    /** Sets up the beacon whose code was scanned, or gives it another zone; it travels by radio and only that beacon can read it. */
    suspend fun setUpBeacon(beacon: BeaconKeys, zone: ZoneId): Boolean {
        if (zone.value !in team.event.zones.indices) return false
        node.send(keys.beacons.setupMessage(beacon, zone, nextSetupAt()), eventId)
        return true
    }

    /** Like [setUpBeacon] for a beacon on the network map; false when it has not reported to this phone. */
    suspend fun changeBeaconZone(beaconId: Long, zone: ZoneId): Boolean = beaconKeys[beaconId]?.let { setUpBeacon(it, zone) } ?: false

    /** A beacon with new keys, for the phone that scans its code; null for a zone the event does not have. */
    fun newBeacon(zone: ZoneId): Beacon? = if (zone.value in team.event.zones.indices) keys.beacons.newBeacon(zone, nextSetupAt()) else null

    /** Beacons only take a later setup, so two in the same millisecond still have an order. */
    @Synchronized
    private fun nextSetupAt(): Long = maxOf(wallClock(), lastSetupAt + 1).also { lastSetupAt = it }

    /** Whom this device hears among team phones and anchors; guests only as a count. */
    private suspend fun sendHeartbeat() {
        val heardNow = neighbours()
        val known = network.knownPeers()
        val heard = heardNow.filterKeys { it.value in known && it != node.self }
            .entries.sortedByDescending { it.value }.take(TeamMessage.MAX_HEARD)
            .map { TeamMessage.Heard(it.key.value, it.value) }
        val report = TeamMessage.Neighbors(
            member = memberId,
            atWall = wallClock(),
            peer = node.self.value,
            role = TeamMessage.DeviceRole.TEAM,
            // Team members' whereabouts are not part of the network map; only beacons report a zone.
            zone = null,
            name = plainName(),
            othersInRange = heardNow.keys.count { it.value !in known && it != node.self },
            heard = heard,
        ).let { report -> battery()?.let { report.copy(battery = it.percent, charging = it.charging) } ?: report }
        if (sendHeartbeat(report)) network.onReport(report)
    }

    /** Sends [message] in a heartbeat: short-lived, so stores drop it after a while. */
    private suspend fun sendHeartbeat(message: TeamMessage): Boolean {
        val plain = TeamCodec.encodeOrNull(message) ?: return false
        val current = keys
        node.send(fairylight.core.TeamHeartbeat(current.team.event.version, current.cipher.seal(plain)), eventId)
        return true
    }

    override fun close() = job.cancel()

    /** [repeat]: unchanged, only to show this member is still here. */
    private suspend fun announceStatus(left: Boolean = false, offDuty: Boolean = false, repeat: Boolean = false) {
        val me = storedProfile()
        val pronouns = me?.pronouns?.trim()?.take(TeamMessage.MAX_PRONOUNS_LENGTH)?.takeIf { it.isNotEmpty() }
        val status = TeamMessage.Status(memberId, wallClock(), me?.name?.trim() ?: myName(), _busy.value, pronouns, left = left, offDuty = offDuty)
        if (repeat) sendHeartbeat(status) else send(status)
    }

    private fun onDelivered(env: Envelope) {
        when (val body = env.body) {
            is GuestAlert -> {
                inbox.onDelivered(env)
                if (inbox.needsReceived(env.id)) confirmLater(env.id)
                // Where this phone is after a restart says nothing about an alert it heard before.
                if (body.zone == null && env.eventId == eventId && env.hops <= 1 && env.id !in fromBeforeRestart) addZoneLater(env.id)
            }
            is AlertReply, is GuestCancel -> inbox.onDelivered(env)
            is WristNumber -> if (env.eventId == eventId) {
                keys.opener.open(body.alertId, body.ciphertext)
                    ?.let(team.event.identity::limit)
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { inbox.onGuestText(body.alertId, it) }
            }
            is TeamPayload -> if (env.eventId == eventId) onTeamPayload(body, env)
            is fairylight.core.TeamHeartbeat -> if (env.eventId == eventId) onHeartbeat(body)
            is BeaconReport -> if (env.eventId == eventId) onBeaconReport(body)
            is PublicAlert, is PublicAlertWithdrawal, is BeaconSetupMessage -> Unit
        }
    }

    /** Heartbeats only ever carry network reports and repeated statuses, and only of this team code version. */
    private fun onHeartbeat(beat: fairylight.core.TeamHeartbeat) {
        val current = keys
        if (beat.keyVersion != current.team.event.version) return
        val message = current.cipher.open(beat.ciphertext)?.let(TeamCodec::decode) ?: return
        if (!TeamTime.plausible(message.atWall, current.team.event, wallClock())) return
        when (message) {
            is TeamMessage.Neighbors -> network.onReport(message)
            is TeamMessage.Status -> onStatus(message)
            else -> Unit
        }
    }

    /** A beacon speaks only of itself and of the alerts it hears; anything else it says does not count. */
    private fun onBeaconReport(report: BeaconReport) {
        val current = keys
        val (beacon, message) = current.beacons.open(report) ?: return
        if (!TeamTime.plausible(message.atWall, current.team.event, wallClock())) return
        when (message) {
            is TeamMessage.Neighbors -> if (report.shortLived && message.role == TeamMessage.DeviceRole.ANCHOR && message.member == beacon.id) {
                beaconKeys[beacon.id] = beacon
                network.onReport(withoutGuests(message))
            }
            is TeamMessage.AlertZone -> if (!report.shortLived && message.zone.value in current.team.event.zones.indices) inbox.onTeamMessage(message)
            else -> Unit
        }
    }

    /** Only phones known as the team's stay in a beacon's report; the others are guests and only counted. */
    private fun withoutGuests(report: TeamMessage.Neighbors): TeamMessage.Neighbors {
        val known = network.knownPeers() + node.self.value
        val (team, others) = report.heard.partition { it.peer in known }
        return report.copy(heard = team, othersInRange = report.othersInRange + others.size)
    }

    /** The list shows the others: a status this phone sent itself, still held from an earlier session, stays off it. */
    private fun onStatus(status: TeamMessage.Status) {
        if (status.member != memberId) board.onMessage(status)
    }

    private fun onTeamPayload(payload: TeamPayload, env: Envelope) {
        val current = keys
        val mine = current.team.event.version
        if (payload.keyVersion > mine) return
        val message = (if (payload.keyVersion == mine) current.cipher.open(payload.ciphertext)?.let(TeamCodec::decode) else null)
            ?: older.filter { it.kept.accepts(env) }.openWithOlder(payload.keyVersion, payload.ciphertext)
        if (message == null) {
            // The version is in clear and could be forged: only a message that really opens with
            // the older key proves that a team phone is still on that code.
            val onOlderCode = if (payload.keyVersion < mine) older.openWithOlder(payload.keyVersion, payload.ciphertext) else null
            if (onOlderCode != null && TeamTime.plausible(onOlderCode.atWall, current.team.event, wallClock())) _olderCodeSeenAt.value = wallClock()
            return
        }
        if (!TeamTime.plausible(message.atWall, current.team.event, wallClock())) return
        if (message is TeamMessage.TeamCall) {
            if (message.zone.value in current.team.event.zones.indices) inbox.onTeamCall(message, env.origin, env.hops, env.ageMillis, mine = message.member == memberId)
            return
        }
        apply(message)
    }

    private fun apply(message: TeamMessage) {
        if (!team.event.allows(message)) return
        when (message) {
            is TeamMessage.AlertResolved -> {
                inbox.onTeamMessage(message)
                onResolved(message)
            }
            is TeamMessage.AlertZone, is TeamMessage.Coming -> inbox.onTeamMessage(message)
            // Network reports only count as heartbeats (onHeartbeat); calls are handled with their envelope.
            is TeamMessage.TeamCall, is TeamMessage.Neighbors -> Unit
            is TeamMessage.Sighting -> if (message.zone.value in team.event.zones.indices) {
                val who = message.who?.let(team.event.identity::limit)?.takeIf { it.isNotEmpty() }
                val note = message.note?.let { cleanFreeText(it, TeamMessage.MAX_SIGHTING_NOTE_LENGTH) }?.takeIf { it.isNotEmpty() }
                sightings.add(SightingEntry(message.id, who, message.zone, message.reporter, message.atWall, note))
            }
            is TeamMessage.Broadcast, is TeamMessage.BroadcastEdit, is TeamMessage.BroadcastDelete, is TeamMessage.BroadcastReaction, is TeamMessage.BroadcastPin -> {
                board.onMessage(message)
                onChat(message)
            }
            is TeamMessage.Status -> onStatus(message)
            is TeamMessage.Missing, is TeamMessage.Found -> board.onMessage(message)
        }
    }

    /** Spec: the first team phone confirms. A random pause lets one phone go first; the others then see its reply. */
    private fun confirmLater(alertId: MessageId) {
        scope.launch {
            delay(random.nextLong(0, RECEIVED_JITTER_MILLIS + 1))
            if (inbox.needsReceived(alertId)) reply(alertId, ReplyKind.RECEIVED)
        }
    }

    /** Spec: the first beacon or team phone that hears an alert without zone adds one; the pause lets one go first. */
    private fun addZoneLater(alertId: MessageId) {
        scope.launch {
            delay(random.nextLong(0, ZONE_JITTER_MILLIS + 1))
            // With the screen off the CPU sleeps and the regular check may be long ago.
            followBeacon()
            val zone = switchingTo ?: zoneForAlerts() ?: return@launch
            val alert = inbox.alerts.value.firstOrNull { it.id == alertId } ?: return@launch
            if (alert.zone == null) addAlertZone(alertId, zone)
        }
    }

    private suspend fun reply(alertId: MessageId, kind: ReplyKind) {
        val sent = node.send(AlertReply(alertId, kind, keys.signer.sign(alertId, kind)), eventId)
        inbox.onDelivered(sent)
    }

    /** For the event history: the message of the team or a beacon in [body], if this phone's team code opens it. */
    fun readTeam(body: fairylight.core.Body): TeamMessage? {
        val current = keys
        if (body is BeaconReport) return current.beacons.open(body)?.second
        val (version, sealed) = when (body) {
            is TeamPayload -> body.keyVersion to body.ciphertext
            is fairylight.core.TeamHeartbeat -> body.keyVersion to body.ciphertext
            else -> return null
        }
        val message = if (version == current.team.event.version) current.cipher.open(sealed)?.let(TeamCodec::decode) else null
        return message ?: older.openWithOlder(version, sealed)
    }

    /** Two codes can have the same version, when two phones issued one at the same time. */
    private fun List<OlderKeys>.openWithOlder(version: Int, sealed: ByteArray): TeamMessage? =
        filter { it.version == version }.firstNotNullOfOrNull { it.cipher.open(sealed) }?.let(TeamCodec::decode)

    /** For the event history: the wrist number or name a guest added, if this team phone can open it. */
    fun readWrist(body: fairylight.core.WristNumber): String? = keys.opener.open(body.alertId, body.ciphertext)

    /** Whether this phone sent the report, missing person or chat message [id]. */
    fun isOwn(id: MessageId): Boolean = id in ownIds

    private fun rememberOwn(message: TeamMessage) {
        when (message) {
            is TeamMessage.Sighting -> ownIds += message.id
            is TeamMessage.Missing -> ownIds += message.id
            is TeamMessage.Broadcast -> ownIds += message.id
            else -> {}
        }
    }

    /** What only this phone knows about a message it sent in an earlier session: that it is its own, and that "coming" is this member. */
    private fun recallOwn(env: Envelope) {
        if (env.eventId != eventId) return
        val body = env.body
        if (body is AlertReply && body.kind == ReplyKind.COMING) inbox.markComing(body.alertId)
        val message = readTeam(body) ?: return
        if (message is TeamMessage.Coming) inbox.markComing(message.callId)
        rememberOwn(message)
    }

    private suspend fun sendAndApply(message: TeamMessage): Boolean {
        rememberOwn(message)
        if (!send(message)) return false
        apply(message)
        return true
    }

    private suspend fun send(message: TeamMessage): Boolean {
        val plain = TeamCodec.encodeOrNull(message) ?: return false
        val current = keys
        node.send(TeamPayload(current.team.event.version, current.cipher.seal(plain)), eventId)
        return true
    }

    /** Name without pronouns, for everything but the chat and backup calls (user decision 2026-12-15). */
    private fun plainName(): String = storedProfile()?.name?.trim() ?: myName()

    /** Any name this phone has stored counts, also one that breaks the rules for typing a new one. */
    private fun storedProfile(): UserProfile? = profile()?.takeIf { it.name.trim().length in 1..TeamMessage.MAX_NAME_LENGTH }

    /** Name with pronouns, as shown in the chat and when calling teammates for backup. */
    private fun myName(): String = reporterName()?.trim()?.takeIf { it.length in 1..TeamMessage.MAX_NAME_LENGTH } ?: fallbackName()

    companion object {
        /** How long alerts from before a restart wait for news from phones nearby before they ring. */
        const val CATCH_UP_MILLIS = 15_000L

        private const val RECEIVED_JITTER_MILLIS = 1_500L
        private const val ZONE_JITTER_MILLIS = 1_000L
        private const val SETTING_POLL_MILLIS = 200L

        /** How often a member's phone checks which beacon is nearest. */
        private const val NEAR_ZONE_POLL_MILLIS = 10_000L
        private const val STATUS_HEARTBEAT_MILLIS = 15 * 60_000L
        private const val HEARTBEAT_JITTER_MILLIS = 30_000L
        private const val FIRST_HEARTBEAT_JITTER_MILLIS = 10_000L
        private const val SECOND_HEARTBEAT_MILLIS = 90_000L
        private const val WAKE_MARGIN_MILLIS = 5_000L
    }
}
