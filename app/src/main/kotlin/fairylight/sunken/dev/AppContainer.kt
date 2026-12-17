package fairylight.sunken.dev

import kotlinx.coroutines.flow.combine
import fairylight.sunken.dev.team.TeamState
import fairylight.sunken.dev.team.NotePoster
import fairylight.sunken.dev.team.NoteCenter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import fairylight.sunken.dev.team.AlertPrefs
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.google.crypto.tink.Aead
import androidx.datastore.preferences.preferencesDataStore
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.event.GuestIdentity
import fairylight.core.GuestAlert
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.followNode
import fairylight.core.ReplyVerifier
import fairylight.core.practice.PracticeSession
import fairylight.sunken.dev.ble.BleRadio
import fairylight.sunken.dev.crypto.HpkeWristSealer
import fairylight.sunken.dev.crypto.TinkReplyVerifier
import fairylight.sunken.dev.crypto.WristNumberSealer
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.EventRepository
import fairylight.sunken.dev.event.EventStore
import fairylight.sunken.dev.event.event
import fairylight.sunken.dev.event.EventEndedNotifier
import fairylight.sunken.dev.guest.OpenAlertStore
import fairylight.sunken.dev.guest.ReplyFeedback
import fairylight.sunken.dev.guest.ReplyNotifier
import fairylight.sunken.dev.haptics.VibratorReplyHaptics
import fairylight.sunken.dev.guest.openAlertOf
import fairylight.sunken.dev.guest.restoreOpenAlert
import fairylight.sunken.dev.service.MeshService
import fairylight.sunken.dev.service.TechLog
import fairylight.sunken.dev.ui.debug.MessageRow
import fairylight.sunken.dev.settings.SettingsRepository
import fairylight.sunken.dev.settings.settingsCorruptionHandler
import fairylight.sunken.dev.setup.SetupChecker
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import fairylight.core.event.TeamCode
import fairylight.sunken.dev.team.TeamSession
import fairylight.sunken.dev.profile.ProfileState
import fairylight.core.ZoneId
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.CoroutineContext
import java.security.SecureRandom

private val Context.settingsDataStore by preferencesDataStore(name = "settings", corruptionHandler = settingsCorruptionHandler)

/** Process-wide objects, created once in [FairylightApp]. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AppContainer(
    context: Context,
    /** The key for data at rest; asked for on [io] after construction, as it may wait for the Android Keystore. */
    storageAead: () -> Aead?,
    onEventEnded: ((String) -> Unit)? = null,
    /** Runs the app's background work; a [kotlinx.coroutines.Job] in it becomes the parent of [appScope]. */
    scopeContext: CoroutineContext = Dispatchers.Default,
    /** Runs disk and Keystore work. */
    io: CoroutineDispatcher = Dispatchers.IO,
    val clock: MonotonicClock = MonotonicClock { SystemClock.elapsedRealtime() },
    wallClock: () -> Long = System::currentTimeMillis,
    settingsStore: DataStore<Preferences> = context.applicationContext.settingsDataStore,
) {
    private val announceEventEnded: (String) -> Unit = onEventEnded ?: EventEndedNotifier(context.applicationContext)::show
    val techLog = TechLog(File(context.noBackupFilesDir, "tech"), writer = io.limitedParallelism(1))

    /** A failure in one of the app's background jobs is logged; it never ends the app, which may be a guest's only way to call. */
    val appScope = CoroutineScope(
        scopeContext + SupervisorJob(scopeContext[kotlinx.coroutines.Job]) + CoroutineExceptionHandler { _, e ->
            Log.e(LOG_TAG, "uncaught", e)
            techLog.log("app", "uncaught ${e.javaClass.simpleName}")
        },
    )

    /** A leaving team phone's goodbye: the radio and the event's messages outlast the event by a moment. */
    val farewell = fairylight.sunken.dev.service.Farewell { clock.nowMillis() }
    val random = SecureRandom()

    val settings = SettingsRepository(settingsStore)
    val setupChecker = SetupChecker(context.applicationContext)

    private val selfId = PeerId(random.nextInt())

    val events = EventRepository(
        EventStore(File(context.filesDir, "event.bin"), lazy(storageAead)),
        io,
        wallClock,
    )

    /** Checks replies signed with tonight's event key; null without an event code. */
    @Volatile private var replyVerifier: ReplyVerifier? = null

    /** The phone's Bluetooth radio; idle until [startRadio] (setup done, permissions granted). */
    val radio: BleRadio = BleRadio(
        context = context.applicationContext,
        clock = clock,
        scope = appScope,
        log = {
            Log.i(LOG_TAG, it)
            techLog.log("radio", it)
        },
        ownEvent = { events.mode.value.event?.eventId },
        ownAlertOpen = { advertisesOpenCall(realTracker.state.value, clock.nowMillis()) },
        anchorZone = { anchorZone.value },
        replyVerifier = { replyVerifier },
    )

    val realNode = MeshNode(selfId, radio, MeshStore(clock), appScope, random).also(radio::attach)

    /** Without an event code replies cannot be verified and alerts stay "Sent". */
    val realTracker = GuestAlertTracker(clock, verifier = null).also { appScope.followNode(it, realNode) }

    /** The guest's call, shared by the firefly and the lock-screen tile so only one goes out at a time. */
    val guestCaller by lazy {
        fairylight.sunken.dev.guest.GuestCaller(
            realNode,
            realTracker,
            { currentEventId.value },
            radio::strongestAnchorZone,
            savedWristNumber = {
                val event = events.mode.value.event
                val number = event?.identity?.takeIf { it.allowsNumber }
                    ?.limit(settings.wristNumber(event.eventId).first().orEmpty())?.takeIf { it.isNotEmpty() }
                val sealer = wristSealer.value
                if (number != null && sealer != null) sealer to number else null
            },
        )
    }

    /** The guest's wristband number given ahead for tonight's event; null when none. */
    val savedWristNumber: StateFlow<String?> by lazy {
        currentEventId.flatMapLatest { id -> id?.let(settings::wristNumber) ?: flowOf(null) }.stateIn(appScope, SharingStarted.Eagerly, null)
    }

    val currentEventId: StateFlow<EventId?> =
        events.mode.map { it.event?.eventId }.stateIn(appScope, SharingStarted.Eagerly, events.mode.value.event?.eventId)

    val guestIdentity: StateFlow<GuestIdentity> =
        events.mode.map { it.event?.identity ?: GuestIdentity.WRIST_NUMBER }
            .stateIn(appScope, SharingStarted.Eagerly, events.mode.value.event?.identity ?: GuestIdentity.WRIST_NUMBER)

    val wristSealer: StateFlow<WristNumberSealer?> =
        events.mode.map(::sealerFor).stateIn(appScope, SharingStarted.Eagerly, sealerFor(events.mode.value))

    private val openAlerts = OpenAlertStore(File(context.filesDir, "open-alert"))
    private val sentCancels = fairylight.sunken.dev.guest.SentCancelStore(File(context.filesDir, "sent-cancels"))

    /** Name and pronouns from Settings; Loading until storage has been read. */
    val userProfileState: StateFlow<ProfileState> = settings.userProfile
        .map { ProfileState.Loaded(it) }
        .stateIn(appScope, SharingStarted.Eagerly, ProfileState.Loading)

    /** Null until the anchor setting has been read, then whether and where this phone is an anchor. */
    private val anchorSetting: StateFlow<AnchorSetting?> by lazy {
        events.mode
            .flatMapLatest { mode ->
                if (mode is EventMode.Team) settings.anchorZone(mode.team.event.eventId).map { AnchorSetting(it) } else flowOf(AnchorSetting(null))
            }
            .stateIn(appScope, SharingStarted.Eagerly, null)
    }

    /** Shows and removes team and guest notifications; the team home tells it which tab is on screen. */
    val noteCenter: NoteCenter by lazy {
        NoteCenter(NotePoster(context.applicationContext) { events.mode.value.event }, now = { clock.nowMillis() })
    }

    /** How alerts ring on this phone; read by the ringer each time it starts ringing. */
    val alertPrefs: StateFlow<AlertPrefs> by lazy {
        settings.alertPrefs.stateIn(appScope, SharingStarted.Eagerly, AlertPrefs())
    }

    /** Whether heartbeats carry this phone's battery level (Settings). */
    val shareBattery: StateFlow<Boolean> by lazy {
        settings.shareBattery.stateIn(appScope, SharingStarted.Eagerly, true)
    }

    /** The zone this phone serves as an anchor tonight; null when it is no anchor (or not known yet). */
    val anchorZone: StateFlow<ZoneId?> by lazy {
        anchorSetting.map { it?.zone }.stateIn(appScope, SharingStarted.Eagerly, null)
    }

    /** When this anchor's zone last changed at tonight's event (0 when it is no anchor). */
    private val anchorZoneChangedAt: StateFlow<Long> = events.mode
        .flatMapLatest { mode -> mode.event?.let { settings.anchorZoneChangedAt(it.eventId) } ?: flowOf(0L) }
        .stateIn(appScope, SharingStarted.Eagerly, 0L)

    /** This team member's last known zone at tonight's event. */
    val teamZone: StateFlow<ZoneId?> = events.mode
        .flatMapLatest { mode -> mode.event?.let { settings.teamZone(it.eventId) } ?: flowOf(null) }
        .stateIn(appScope, SharingStarted.Eagerly, null)

    /** Random per install, so this phone's team member id is stable for an event across restarts (unless it cannot be saved). */
    private val memberSalt: Long by lazy {
        val saltFile = File(context.noBackupFilesDir, "member-salt")
        saltFile.takeIf { it.isFile }?.readText()?.toLongOrNull()
            ?: random.nextLong().also { salt ->
                try {
                    saltFile.writeText(salt.toString())
                } catch (_: java.io.IOException) {
                }
            }
    }

    /** The organizer's unfinished "New event" form, kept while the app runs. */
    val newEventDraft = MutableStateFlow<fairylight.sunken.dev.ui.organizer.NewEventState?>(null)

    private val _publicAlerts = MutableStateFlow<List<fairylight.core.ShownPublicAlert>>(emptyList())

    @Volatile private var publicLog: fairylight.core.PublicAlertLog? = null

    /** Verified public alerts of tonight's event, newest first. */
    val publicAlerts: StateFlow<List<fairylight.core.ShownPublicAlert>> = _publicAlerts.asStateFlow()

    private val _team = MutableStateFlow<TeamSession?>(null)

    private val _ready = MutableStateFlow(false)

    /**
     * False while the stored event and the open call are read after the start. The splash screen,
     * the lock-screen call and the service wait for it; until then [events] has no event.
     */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    /** The team side of the mesh while this phone is a team phone; null otherwise. */
    val team: StateFlow<TeamSession?> = _team.asStateFlow()

    init {
        appScope.launch { start(context, io) }
        var previousEvent: EventId? = null
        var currentTeam: TeamCode? = null
        var forgetLater: kotlinx.coroutines.Job? = null
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            events.mode.collect { mode ->
                val teamCode = (mode as? EventMode.Team)?.team
                if (teamCode != currentTeam) {
                    val running = _team.value
                    if (teamCode != null && running != null && teamCode.event.eventId == currentTeam?.event?.eventId) {
                        // A new team code version of the same event: keep tonight's alerts and sightings.
                        running.adopt(teamCode)
                    } else {
                        running?.close()
                        _team.value = teamCode?.let {
                            TeamSession(
                                it,
                                realNode,
                                appScope,
                                clock,
                                reporterName = { (userProfileState.value as? ProfileState.Loaded)?.profile?.display },
                                fallbackName = { context.getString(R.string.team_fallback_name) },
                                profile = { (userProfileState.value as? ProfileState.Loaded)?.profile },
                                memberId = memberIdFor(memberSalt, it.event.eventId),
                                zoneForAlerts = { anchorZone.value ?: teamZone.value },
                                anchor = { anchorSetting.value?.let { it.zone != null } },
                                onOwnMessage = { env -> publicLog?.onDelivered(env) },
                                onResolved = radio::stopRelaying,
                                neighbours = { radio.peers.value.associateWith { peer -> radio.rssi(peer) ?: NO_SIGNAL_DBM } },
                                onBeaconZone = { zone, at -> appScope.launch { settings.setAnchorZone(it.event.eventId, zone, atWall = at) } },
                                beaconZoneSince = { anchorZoneChangedAt.value },
                                savedBusy = { settings.teamBusy(it.event.eventId).first() },
                                onBusy = { busy -> settings.setTeamBusy(it.event.eventId, busy) },
                                // Read from storage each time: the stored choice must count even for the first heartbeat after a start.
                                battery = { if (settings.shareBattery.first()) fairylight.sunken.dev.team.readBattery(context) else null },
                            )
                        }
                    }
                    currentTeam = teamCode
                }
                replyVerifier = verifierFor(mode)
                realTracker.useVerifier(replyVerifier)
                // An open alert belongs to its event: leaving, wiping or replacing the event ends it too.
                val currentEvent = mode.event?.eventId
                if (previousEvent != null && currentEvent != previousEvent) {
                    realTracker.reset()
                    // Everything of the event just left is wiped (spec: Data lifetime): received
                    // and relayed messages, stored settings of it and the technical log. The messages
                    // wait for a leaving team phone's goodbye, which is one of them.
                    forgetLater?.cancel()
                    val wait = farewell.remainingMillis()
                    forgetLater = if (wait == 0L) {
                        realNode.forgetAll()
                        null
                    } else {
                        appScope.launch {
                            delay(wait)
                            realNode.forgetAll()
                        }
                    }
                    techLog.clear()
                    appScope.launch { settings.clearEventData() }
                } else if (currentEvent != null && forgetLater?.isActive == true) {
                    // Another event joined during the goodbye: the old messages go before the new ones come.
                    forgetLater?.cancel()
                    forgetLater = null
                    realNode.forgetAll()
                }
                previousEvent = currentEvent
            }
        }
        // Notifications for team news and for messages to all guests (anchors stay quiet).
        appScope.launch {
            combine(team, anchorZone) { session, anchored -> session.takeIf { anchored == null } }
                .flatMapLatest { session ->
                    if (session == null) {
                        noteCenter.stopTeam()
                        flowOf(null)
                    } else {
                        noteCenter.startTeam(session.memberId, session::isOwn)
                        combine(session.inbox.alerts, session.sightings.entries, session.board.missing, session.board.broadcasts, session.board.statuses) { a, s, m, b, st ->
                            TeamState(a, s, m, b, st)
                        }
                    }
                }
                .collect { state -> state?.let(noteCenter::onTeamState) }
        }
        appScope.launch {
            events.mode.map { it is EventMode.Guest }.distinctUntilChanged()
                .flatMapLatest { guest ->
                    if (guest) {
                        noteCenter.startGuest()
                        publicAlerts
                    } else {
                        noteCenter.stopGuest()
                        flowOf(null)
                    }
                }
                .collect { alerts -> alerts?.let(noteCenter::onPublic) }
        }
        // Teammates see a new name or pronouns without waiting for the next status heartbeat.
        appScope.launch {
            userProfileState.filterIsInstance<ProfileState.Loaded>().map { it.profile }.distinctUntilChanged().collect {
                _team.value?.refreshStatus()
            }
        }
        val notifier = ReplyNotifier(context.applicationContext)
        ReplyFeedback(realTracker, VibratorReplyHaptics(context.applicationContext), notifier::show).start(appScope)
    }

    /**
     * Reads what the last run left (event, open call, taken-back calls) on [io], restores it and
     * then keeps it saved; [ready] turns true at the end.
     */
    private suspend fun start(context: Context, io: CoroutineDispatcher) {
        val boot = MeshService.bootCount(context)
        val (saved, cancels) = withContext(io) {
            events.load()
            val event = events.mode.value.event?.eventId
            openAlerts.load() to event?.let(sentCancels::load).orEmpty()
        }
        val currentEvent = events.mode.value.event?.eventId
        if (saved != null) {
            if (restoreOpenAlert(realTracker, saved, boot, currentEvent)) {
                // The mesh store lives in memory: offer the restored alert to nearby phones again.
                val alert = Envelope(saved.alertId, saved.eventId, realNode.self, hops = 0, ageMillis = 0, body = GuestAlert(zone = saved.zone))
                appScope.launch { realNode.resend(alert) }
            } else {
                withContext(io) { openAlerts.clear() }
            }
        }
        // Taken-back calls of tonight's event are offered again, like the open alert above.
        if (cancels.isNotEmpty()) {
            realTracker.restoreSentCancels(cancels)
            appScope.launch { cancels.forEach { realNode.send(it, eventId = currentEvent) } }
        }
        appScope.launch(io) {
            realTracker.state
                .map { it.sentCancels }
                .distinctUntilChanged()
                .collect { sent ->
                    val event = events.mode.value.event?.eventId
                    if (sent.isEmpty() || event == null) sentCancels.clear() else sentCancels.save(event, sent)
                }
        }
        appScope.launch(io) {
            realTracker.state
                .map { openAlertOf(it, boot, events.mode.value.event?.eventId) }
                .distinctUntilChanged()
                .collect { open -> if (open != null) openAlerts.save(open) else openAlerts.clear() }
        }
        // Event-scoped settings of an event that ended while the app was not running.
        if (currentEvent == null) appScope.launch { settings.clearTeamZone() }
        _ready.value = true
    }

    /** Suspends until [ready]. */
    suspend fun awaitReady() {
        ready.first { it }
    }

    /**
     * Leaves tonight's event on the user's request, at once. A team phone first queues the status
     * that tells its teammates it left; [farewell] keeps the radio on until it is out.
     */
    suspend fun leaveEvent() {
        _team.value?.let { session ->
            session.announceLeaving()
            farewell.start()
        }
        events.leave()
    }

    /**
     * Switches a team phone to guest mode: it stops ringing at once and keeps the team code. The
     * event stays, so the radio keeps relaying the status that tells the teammates. False when this
     * is no team phone or the choice could not be saved; the teammates then get the usual status again.
     */
    suspend fun switchToGuest(): Boolean {
        val session = _team.value
        session?.announceGuestMode()
        if (events.switchToGuest()) return true
        session?.refreshStatus()
        return false
    }

    /**
     * Leaves tonight's event once it has expired (an open alert delays this by at most an hour),
     * and tells the user; without an event the background mesh stops (ServiceLifetime).
     */
    suspend fun wipeIfExpired(): Boolean {
        awaitReady()
        val phase = realTracker.state.value.phase
        val name = events.mode.value.event?.name ?: return false
        if (!events.wipeIfExpired(somethingOpen = phase == GuestPhase.SENT || phase == GuestPhase.RECEIVED)) return false
        techLog.log("event", "ended and left automatically")
        announceEventEnded(name)
        return true
    }

    private val recent = ArrayDeque<Pair<Long, fairylight.core.Envelope>>()

    /** The last 50 messages heard, newest first, for the debug screen. */
    fun recentMessages(): List<MessageRow> = synchronized(recent) {
        val now = clock.nowMillis()
        recent.map { (at, env) ->
            MessageRow(env.body.javaClass.simpleName, (env.ageMillis + now - at) / 1_000, env.origin.value, env.hops)
        }
    }

    init {
        appScope.launch {
            realNode.delivered.collect { env ->
                synchronized(recent) {
                    recent.addFirst(clock.nowMillis() to env)
                    while (recent.size > 50) recent.removeLast()
                }
            }
        }
    }

    init {
        appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            events.mode.collectLatest { mode ->
                _publicAlerts.value = emptyList()
                publicLog = null
                val entrance = when (mode) {
                    is EventMode.Guest -> mode.entrance
                    is EventMode.Team -> mode.entrance
                    EventMode.None -> null
                } ?: return@collectLatest
                val verifier = fairylight.sunken.dev.crypto.TinkPublicAlertVerifier(entrance)
                val log = fairylight.core.PublicAlertLog(entrance.event.eventId, verifier::verify, verifier::verifyWithdrawal, allowed = entrance.event.publicAlerts)
                publicLog = log
                launch { log.alerts.collect { _publicAlerts.value = it } }
                launch(start = CoroutineStart.UNDISPATCHED) { realNode.delivered.collect(log::onDelivered) }
                // What this phone already holds (e.g. after switching between team and guest mode).
                realNode.held().forEach(log::onDelivered)
            }
        }
    }

    /** A fresh simulated world; the caller closes it. */
    fun newPracticeSession(): PracticeSession = PracticeSession(appScope, clock)
}

private const val LOG_TAG = "Fairylight"

private data class AnchorSetting(val zone: ZoneId?)

/**
 * The guest's phone advertises its call (faster, and findable with the meter) while nobody has
 * come yet, and for a while after "someone is coming" so the helper can still find it. The
 * guest never hears when the team resolves a call, so this window is what ends it.
 */
internal fun advertisesOpenCall(state: fairylight.core.GuestAlertState, now: Long): Boolean = when (state.phase) {
    GuestPhase.IDLE -> false
    GuestPhase.SENT, GuestPhase.RECEIVED -> true
    GuestPhase.COMING -> state.comingAtMillis.let { it == null || now - it < FINDABLE_AFTER_COMING_MILLIS }
}

private const val FINDABLE_AFTER_COMING_MILLIS = 15 * 60_000L
private const val NO_SIGNAL_DBM = -100

/** One-way: member ids of two events cannot be linked to the same phone. */
private fun memberIdFor(salt: Long, eventId: EventId): Long {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
        .digest(java.nio.ByteBuffer.allocate(12).putLong(salt).putInt(eventId.value).array())
    return java.nio.ByteBuffer.wrap(digest).getLong()
}

private fun verifierFor(mode: EventMode): ReplyVerifier? = when (mode) {
    EventMode.None -> null
    is EventMode.Guest -> TinkReplyVerifier(mode.entrance)
    is EventMode.Team -> TinkReplyVerifier(mode.entrance)
}

private fun sealerFor(mode: EventMode): WristNumberSealer? = when (mode) {
    EventMode.None -> null
    is EventMode.Guest -> HpkeWristSealer(mode.entrance)
    is EventMode.Team -> HpkeWristSealer(mode.entrance)
}
