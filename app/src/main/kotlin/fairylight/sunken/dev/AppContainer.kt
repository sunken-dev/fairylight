package fairylight.sunken.dev

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import fairylight.sunken.dev.team.AlarmPreview
import fairylight.sunken.dev.team.TeamState
import fairylight.sunken.dev.team.NotePoster
import fairylight.sunken.dev.team.NoteCenter
import kotlinx.coroutines.flow.first
import fairylight.sunken.dev.team.AlertPrefs
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.google.crypto.tink.Aead
import androidx.datastore.preferences.preferencesDataStore
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.event.GuestIdentity
import fairylight.core.event.TeamCode
import fairylight.core.GuestAlert
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.CombinedRadio
import fairylight.core.aware.AwareLink
import fairylight.core.aware.AwarePort
import fairylight.sunken.dev.wifi.AndroidAwarePort
import fairylight.sunken.dev.wifi.WifiAwareRunner
import fairylight.core.PeerId
import fairylight.core.followNode
import fairylight.core.practice.PracticeSession
import fairylight.sunken.dev.ble.BleRadio
import fairylight.sunken.dev.crypto.HpkeWristSealer
import fairylight.sunken.dev.crypto.TinkReplySigner
import fairylight.sunken.dev.crypto.WristNumberSealer
import fairylight.sunken.dev.event.EventLifecycle
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.EventRepository
import fairylight.sunken.dev.event.EventStore
import fairylight.sunken.dev.event.MessageStore
import fairylight.sunken.dev.event.event
import fairylight.sunken.dev.event.EventEndedNotifier
import fairylight.sunken.dev.find.UwbFinder
import fairylight.sunken.dev.find.UwbResponder
import fairylight.sunken.dev.find.androidUwbPort
import fairylight.sunken.dev.find.findableCalls
import fairylight.sunken.dev.guest.OpenAlertStore
import fairylight.sunken.dev.guest.ReplyFeedback
import fairylight.sunken.dev.guest.ReplyNotifier
import fairylight.sunken.dev.haptics.VibratorReplyHaptics
import fairylight.sunken.dev.guest.openAlertOf
import fairylight.sunken.dev.guest.restoreOpenAlert
import fairylight.sunken.dev.service.MeshService
import fairylight.sunken.dev.service.Redaction
import fairylight.sunken.dev.service.TechLog
import fairylight.sunken.dev.ui.debug.MessageRow
import fairylight.sunken.dev.ui.debug.messageRowOf
import fairylight.sunken.dev.settings.SettingsRepository
import fairylight.sunken.dev.settings.settingsCorruptionHandler
import fairylight.sunken.dev.setup.SetupChecker
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import fairylight.sunken.dev.team.BeaconSession
import fairylight.sunken.dev.team.TeamSession
import fairylight.sunken.dev.profile.ProfileState
import fairylight.core.ZoneId
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext
import java.security.SecureRandom
import kotlin.random.asKotlinRandom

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
    /** Wall-clock epoch milliseconds, for event times. */
    val wallClock: () -> Long = System::currentTimeMillis,
    settingsStore: DataStore<Preferences> = context.applicationContext.settingsDataStore,
    /** Where the event, the open call, the taken-back and resolved calls, the team chat and all messages are kept. */
    filesDir: File = context.filesDir,
    /** The Wi-Fi Aware port of the mesh's second radio; null uses this phone's own ([AndroidAwarePort]). */
    wifiPort: AwarePort<*>? = null,
) {
    private val announceEventEnded: (String) -> Unit = onEventEnded ?: EventEndedNotifier(context.applicationContext)::show
    val techLog = TechLog(File(context.noBackupFilesDir, "tech"), exportDir = File(context.cacheDir, "logs"), writer = io.limitedParallelism(1))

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

    /** The key for data at rest, asked for once and shared by every store that encrypts. */
    private val storageKey = lazy(storageAead)

    private val eventFile = File(filesDir, "event.bin")

    val events = EventRepository(
        EventStore(eventFile, storageKey),
        io,
        wallClock,
    )

    /** What both radios tell nearby phones about this one: tonight's event, an open call, the anchor zone. */
    private val ownEvent: () -> EventId? = { events.mode.value.event?.eventId }
    private val ownAlertOpen: () -> Boolean = { advertisesOpenCall(realTracker.state.value, clock.nowMillis()) }
    private val ownAnchorZone: () -> ZoneId? = { (events.mode.value as? EventMode.Beacon)?.beacon?.setup?.zone }

    /** Logs a radio's line to logcat and to the technical log under [area], scrubbed once for both. */
    private fun radioLog(area: String): (String) -> Unit = { line ->
        val safe = Redaction.scrub(line)
        Log.i(LOG_TAG, safe)
        techLog.logScrubbed(area, safe)
    }

    /** The phone's Bluetooth radio; idle until [startRadio] (setup done, permissions granted). */
    val radio: BleRadio = BleRadio(
        context = context.applicationContext,
        clock = clock,
        scope = appScope,
        log = radioLog("radio"),
        ownEvent = ownEvent,
        ownAlertOpen = ownAlertOpen,
        anchorZone = ownAnchorZone,
        replyVerifier = { lifecycle.replyVerifier },
        answerUwb = { uwbResponder.answer(it) },
    )

    /** The Wi-Fi link and the runner that keeps it going while Wi-Fi Aware may be used. */
    private class Wifi<R>(val link: AwareLink<R>, val runner: WifiAwareRunner<R>)

    private fun <R> wifiOver(port: AwarePort<R>, context: Context): Wifi<R> {
        val link = AwareLink(
            clock = clock,
            scope = appScope,
            port = port,
            ownEvent = ownEvent,
            ownAlertOpen = ownAlertOpen,
            anchorZone = ownAnchorZone,
            log = radioLog("wifi"),
            random = random.asKotlinRandom(),
        )
        return Wifi(link, WifiAwareRunner(context.applicationContext, link, settings.wifiRangeExtender, appScope, log = radioLog("wifi")))
    }

    private val androidWifiPort: AndroidAwarePort? = if (wifiPort == null) AndroidAwarePort(context.applicationContext, radioLog("wifi")) else null

    private val wifi: Wifi<*> = wifiOver(wifiPort ?: checkNotNull(androidWifiPort), context)

    /** The live Wi-Fi Aware sessions of this phone's own port; null with a port given for tests. */
    fun wifiSessions(): fairylight.sunken.dev.wifi.AwareSessions? = androidWifiPort?.sessions

    /** The mesh's Wi-Fi radio, beside [radio]; idle until [wifiRunner] (or a test) starts it. */
    val wifiLink: AwareLink<*> get() = wifi.link

    /** Starts and stops [wifiLink] with the mesh, as the setting and the phone allow. */
    val wifiRunner: WifiAwareRunner<*> get() = wifi.runner

    /** The Wi-Fi range extender setting (Settings), null until it has been read; no flow at all on phones that cannot offer it. */
    val wifiRangeExtender: StateFlow<Boolean?>? by lazy {
        if (wifi.runner.supported) settings.wifiRangeExtender.map<Boolean, Boolean?> { it }.stateIn(appScope, SharingStarted.Eagerly, null) else null
    }

    val realNode = MeshNode(selfId, CombinedRadio(listOf(radio, wifi.link), appScope), MeshStore(clock), appScope, random)
        .also { node ->
            radio.attach(node)
            wifi.link.attach(node)
        }

    /** Without an event code replies cannot be verified and alerts stay "Sent". */
    val realTracker = GuestAlertTracker(clock, verifier = null).also { appScope.followNode(it, realNode) }

    /** The guest's call, shared by the firefly and the lock-screen tile so only one goes out at a time. */
    val guestCaller by lazy {
        fairylight.sunken.dev.guest.GuestCaller(
            realNode,
            realTracker,
            // A beacon never alerts: nobody carries it.
            { events.mode.value.takeUnless { it is EventMode.Beacon }?.event?.eventId },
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

    /** Tonight's event; null without one. */
    val currentEvent: StateFlow<fairylight.core.event.EventInfo?> =
        events.mode.map { it.event }.stateIn(appScope, SharingStarted.Eagerly, events.mode.value.event)

    val currentEventId: StateFlow<EventId?> =
        events.mode.map { it.event?.eventId }.stateIn(appScope, SharingStarted.Eagerly, events.mode.value.event?.eventId)

    val guestIdentity: StateFlow<GuestIdentity> =
        events.mode.map { it.event?.identity ?: GuestIdentity.WRIST_NUMBER }
            .stateIn(appScope, SharingStarted.Eagerly, events.mode.value.event?.identity ?: GuestIdentity.WRIST_NUMBER)

    val wristSealer: StateFlow<WristNumberSealer?> =
        events.mode.map(::sealerFor).stateIn(appScope, SharingStarted.Eagerly, sealerFor(events.mode.value))

    private val messages = MessageStore(File(filesDir, "messages"), storageKey, wallClock)

    /** Messages brought back at the start, until the first team session has taken them over. */
    private val restoredMessages = AtomicReference<Set<MessageId>>(emptySet())

    private val olderTeamCodes = fairylight.sunken.dev.team.OlderTeamCodeStore(File(filesDir, "older-team-codes"), storageKey)
    private val openAlerts = OpenAlertStore(File(filesDir, "open-alert"))
    private val resolvedAlerts = fairylight.sunken.dev.team.ResolvedAlertStore(File(filesDir, "resolved-alerts"))
    private val teamChat = fairylight.sunken.dev.team.TeamChatStore(File(filesDir, "team-chat"), storageKey, CoroutineScope(appScope.coroutineContext + io))
    private val sentCancels = fairylight.sunken.dev.guest.SentCancelStore(File(filesDir, "sent-cancels"))

    /** Name and pronouns from Settings; Loading until storage has been read. */
    val userProfileState: StateFlow<ProfileState> = settings.userProfile
        .map { ProfileState.Loaded(it) }
        .stateIn(appScope, SharingStarted.Eagerly, ProfileState.Loading)

    /** Shows and removes team and guest notifications; the team home tells it which tab is on screen. */
    val noteCenter: NoteCenter by lazy {
        NoteCenter(NotePoster(context.applicationContext) { events.mode.value.event }, now = { clock.nowMillis() })
    }

    /** The alert sound preview on the Alert sound page; stopped when an alert starts ringing. */
    val alarmPreview: AlarmPreview by lazy { AlarmPreview(context.applicationContext) }

    private val _serviceRunning = MutableStateFlow(false)

    /** Whether the background mesh service runs, for the debug screen; only [MeshService] sets it. */
    val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

    fun serviceRunning(running: Boolean) {
        _serviceRunning.value = running
    }

    private val _ringingState = MutableStateFlow(fairylight.sunken.dev.team.RingingState())

    /** How the ringer rings right now, for the debug screen; only the service's ringer sets it. */
    val ringingState: StateFlow<fairylight.sunken.dev.team.RingingState> = _ringingState.asStateFlow()

    fun ringingState(state: fairylight.sunken.dev.team.RingingState) {
        _ringingState.value = state
    }

    /** How alerts ring on this phone; read by the ringer each time it starts ringing. */
    val alertPrefs: StateFlow<AlertPrefs> by lazy {
        settings.alertPrefs.stateIn(appScope, SharingStarted.Eagerly, AlertPrefs())
    }

    /** Whether heartbeats carry this phone's battery level (Settings); null until it has been read. */
    val shareBattery: StateFlow<Boolean?> by lazy {
        settings.shareBattery.map<Boolean, Boolean?> { it }.stateIn(appScope, SharingStarted.Eagerly, null)
    }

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

    /** What the last event created on this phone was set to, see [SettingsRepository.lastEventChoices]; null until read. */
    val lastEventChoices: StateFlow<Map<String, Any>?> = settings.lastEventChoices.stateIn(appScope, SharingStarted.Eagerly, null)

    private val _publicAlerts = MutableStateFlow<List<fairylight.core.ShownPublicAlert>>(emptyList())

    @Volatile private var publicLog: fairylight.core.PublicAlertLog? = null

    /** Verified public alerts of tonight's event, newest first. */
    val publicAlerts: StateFlow<List<fairylight.core.ShownPublicAlert>> = _publicAlerts.asStateFlow()

    /** Why the event is being left, logged right after the tech log of that event is deleted. */
    @Volatile private var leaveReason: String? = null

    private val lifecycle = EventLifecycle(
        node = realNode,
        tracker = realTracker,
        farewell = farewell,
        scope = appScope,
        openSession = { code, replaced ->
            TeamSession(
                code,
                realNode,
                appScope,
                clock,
                reporterName = { (userProfileState.value as? ProfileState.Loaded)?.profile?.display },
                fallbackName = { context.getString(R.string.team_fallback_name) },
                profile = { (userProfileState.value as? ProfileState.Loaded)?.profile },
                memberId = memberIdFor(memberSalt, code.event.eventId),
                wallClock = wallClock,
                zoneForAlerts = { teamZone.value },
                onOwnMessage = { env -> publicLog?.onDelivered(env) },
                onResolved = { resolved ->
                    radio.stopRelaying(resolved.alertId)
                    resolvedAlerts.add(code.event.eventId, resolved)
                },
                resolvedBefore = resolvedAlerts.load(code.event.eventId),
                onChat = { teamChat.add(code.event.eventId, it) },
                chatBefore = teamChat.load(code.event.eventId),
                neighbours = ::phonesHeard,
                savedBusy = { settings.teamBusy(code.event.eventId).first() },
                onBusy = { busy -> settings.setTeamBusy(code.event.eventId, busy) },
                strongestBeaconZone = radio::strongestAnchorZone,
                onNearZone = { zone -> settings.setTeamZone(code.event.eventId, zone) },
                // Read from storage each time: the stored choice must count even for the first heartbeat after a start.
                battery = { sharedBattery(context) },
                keepAwake = { timeout -> fairylight.sunken.dev.team.keepAwake(context, timeout) },
                fromBeforeRestart = restoredMessages.getAndSet(emptySet()),
                awaitMesh = { serviceRunning.first { it } },
                olderCodes = olderTeamCodes.load(code.event.eventId),
                replacedInGuestMode = replaced,
                onOlderCodes = { if (!olderTeamCodes.save(it)) techLog.log("event", "older team code not kept") },
            )
        },
        openBeacon = { beacon ->
            BeaconSession(
                beacon,
                realNode,
                appScope,
                neighbours = ::phonesHeard,
                beaconsHeard = radio::beaconsHeard,
                battery = { sharedBattery(context) },
                wallClock = wallClock,
                // The new zone closes this very session, so it is saved outside of it.
                onSetup = { newer -> appScope.launch { if (!events.moveBeacon(newer)) techLog.log("event", "new zone not taken") } },
            )
        },
        onEventLeft = {
            // The technical log names messages and phones of the event, so it goes too.
            techLog.clear()
            resolvedAlerts.clear()
            teamChat.clear()
            messages.clear()
            olderTeamCodes.clear()
            leaveReason?.let { techLog.log("event", it) }
            leaveReason = null
            appScope.launch { settings.clearEventData() }
        },
    )

    private fun phonesHeard(): Map<PeerId, Int> = radio.peers.value.associateWith { peer -> radio.rssi(peer) ?: NO_SIGNAL_DBM }

    private suspend fun sharedBattery(context: Context) = if (settings.shareBattery.first()) fairylight.sunken.dev.team.readBattery(context) else null

    /** This phone's UWB; null on phones without it. */
    private val uwbPort = androidUwbPort(context.applicationContext, radioLog("uwb"))

    /** The guest phone's side of finding by UWB; [UwbResponder.beingFound] tells the guest a team phone is finding them. */
    val uwbResponder = UwbResponder(
        port = uwbPort,
        eventId = { events.mode.value.event?.eventId },
        verify = { signed, signature -> lifecycle.replyVerifier?.verifies(signed, signature) == true },
        ownOpenCalls = { findableCalls(realTracker.state.value, clock.nowMillis()) },
        scope = appScope,
    )

    private var uwbFinder: Pair<TeamCode, UwbFinder>? = null

    /**
     * The team phone's side of finding by UWB, signed with tonight's event key; null while this
     * phone is no team phone. Every Find screen of the event gets the same finder, so a screen
     * opened again knows its earlier sessions.
     */
    @Synchronized
    fun uwbFinder(): UwbFinder? {
        val team = (events.mode.value as? EventMode.Team)?.team ?: return null
        uwbFinder?.let { (code, finder) -> if (code == team) return finder }
        val signer = TinkReplySigner(team)
        return UwbFinder(uwbPort, radio::exchange, signer::sign, clock, random.asKotlinRandom()).also { uwbFinder = team to it }
    }

    /** The finder holds the event's signing key, so it goes as soon as this phone is no longer a team phone of that event. */
    @Synchronized
    private fun forgetUwbFinderUnless(team: TeamCode?) {
        if (uwbFinder?.first != team) uwbFinder = null
    }

    private val _ready = MutableStateFlow(false)

    /**
     * False while the stored event and the open call are read after the start. The splash screen,
     * the lock-screen call and the service wait for it; until then [events] has no event.
     */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    /** The team side of the mesh while this phone is a team phone; null otherwise. */
    val team: StateFlow<TeamSession?> = lifecycle.team

    init {
        appScope.launch { start(context, io) }
        appScope.launch(start = CoroutineStart.UNDISPATCHED) { events.mode.collectEach(failed("event lifecycle"), lifecycle::onMode) }
        appScope.launch { events.mode.collect { mode -> forgetUwbFinderUnless((mode as? EventMode.Team)?.team) } }
        // Notifications for team news and for messages to all guests (beacons stay quiet).
        appScope.launch {
            team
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
                team.value?.refreshStatus()
            }
        }
        val notifier = ReplyNotifier(context.applicationContext)
        ReplyFeedback(realTracker, VibratorReplyHaptics(context.applicationContext), notifier::show).start(appScope)
    }

    /**
     * Reads what the last run left (messages, event, open call, taken-back calls) on [io], restores it and
     * then keeps it saved; [ready] turns true at the end, also when that failed. What cannot be
     * read counts as nothing stored, so the splash screen, the tile and the lock-screen call never
     * wait forever.
     */
    private suspend fun start(context: Context, io: CoroutineDispatcher) {
        try {
            restoreAndKeepSaved(context, io)
        } finally {
            _ready.value = true
        }
    }

    private suspend fun restoreAndKeepSaved(context: Context, io: CoroutineDispatcher) {
        val boot = MeshService.bootCount(context)
        val (saved, cancels) = try {
            withContext(io) {
                // Before the event, whose sessions read the held messages as soon as they start.
                val kept = messages.load()
                kept?.let {
                    realNode.restore(it.messages)
                    restoredMessages.set(it.messages.mapTo(HashSet()) { message -> message.envelope.id })
                }
                events.load()
                val event = events.mode.value.event?.eventId
                if (event == null && !eventFile.exists()) olderTeamCodes.clear()
                if (kept != null && kept.event != event) {
                    realNode.forgetAll()
                    // An event file that is there but could not be read this time may be read at the next start.
                    if (event != null || !eventFile.exists()) messages.clear()
                }
                openAlerts.load() to event?.let(sentCancels::load).orEmpty()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(LOG_TAG, "start", e)
            techLog.log("app", "stored state unreadable ${e.javaClass.simpleName}")
            null to emptyList()
        }
        val currentEvent = events.mode.value.event?.eventId
        if (saved != null) {
            if (restoreOpenAlert(realTracker, saved, boot, currentEvent)) {
                // Sent again at once, so nearby phones need not sync first.
                val alert = realNode.held().firstOrNull { it.id == saved.alertId }
                    ?: Envelope(saved.alertId, saved.eventId, realNode.self, hops = 0, ageMillis = 0, body = GuestAlert(zone = saved.zone))
                if (saved.phase != GuestPhase.RESOLVED) appScope.launch { realNode.resend(alert) }
            } else {
                withContext(io) { openAlerts.clear() }
            }
        }
        // Taken-back calls of tonight's event are offered again, like the open alert above.
        if (cancels.isNotEmpty()) {
            realTracker.restoreSentCancels(cancels)
            val held = realNode.held().map { it.body }
            appScope.launch { cancels.filter { it !in held }.forEach { realNode.send(it, eventId = currentEvent) } }
        }
        appScope.launch(io) { keepMessagesSaved() }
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
    }

    /**
     * Saves the held messages whenever lasting ones came or went; short-lived reports are saved with
     * them but cause no write of their own, as they come all the time and are soon replaced.
     */
    private suspend fun keepMessagesSaved() {
        var saved: Pair<EventId, Set<MessageId>>? = null
        combine(currentEventId, realNode.digest) { event, _ -> event }.conflate().collect {
            var pause = MessageStore.WRITE_DELAY_MILLIS
            while (true) {
                delay(pause)
                val event = events.mode.value.event?.eventId
                if (event == null) {
                    // Leaving deletes the file; this catches a write that was under way meanwhile.
                    if (saved != null) messages.clear()
                    saved = null
                    break
                }
                val held = realNode.heldMessages()
                val lasting = event to held.filterNot { it.envelope.body.shortLived }.mapTo(HashSet()) { it.envelope.id }
                if (lasting == saved) break
                if (messages.save(event, held)) {
                    saved = lasting
                    break
                }
                pause = (pause * 2).coerceAtMost(MessageStore.MAX_RETRY_DELAY_MILLIS)
            }
        }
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
        team.value?.let { session ->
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
        val session = team.value
        session?.announceGuestMode()
        if (events.switchToGuest()) return true
        session?.refreshStatus()
        return false
    }

    /**
     * Turns this team phone into the beacon of [zone]: it leaves the team like [leaveEvent] and keeps no
     * team key. False when this is no team phone or it could not be saved; the teammates then get the
     * usual status again.
     */
    suspend fun becomeBeacon(zone: ZoneId): Boolean {
        val session = team.value ?: return false
        val beacon = session.newBeacon(zone) ?: return false
        session.announceLeaving()
        farewell.start()
        if (events.switchToBeacon(beacon)) return true
        session.refreshStatus()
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
        leaveReason = "ended and left automatically"
        if (!events.wipeIfExpired(somethingOpen = phase == GuestPhase.SENT || phase == GuestPhase.RECEIVED)) {
            leaveReason = null
            return false
        }
        announceEventEnded(name)
        return true
    }

    private val recent = ArrayDeque<Pair<Long, fairylight.core.Envelope>>()

    /** The last 50 messages heard, newest first, for the debug screen; team-only types only on a team phone. */
    fun recentMessages(): List<MessageRow> = synchronized(recent) {
        val now = clock.nowMillis()
        val teamPhone = team.value != null
        recent.map { (at, env) -> messageRowOf(env, (env.ageMillis + now - at) / 1_000, teamPhone) }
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
                    is EventMode.Beacon, EventMode.None -> null
                } ?: return@collectLatest
                val onFailure = failed("public alerts")
                val log = try {
                    val verifier = fairylight.sunken.dev.crypto.TinkPublicAlertVerifier(entrance)
                    fairylight.core.PublicAlertLog(entrance.event.eventId, verifier::verify, verifier::verifyWithdrawal, allowed = entrance.event.publicAlerts)
                } catch (e: Exception) {
                    // Public alerts stay off for this event; the next mode tries again.
                    onFailure(e)
                    return@collectLatest
                }
                publicLog = log
                launch { log.alerts.collect { _publicAlerts.value = it } }
                launch(start = CoroutineStart.UNDISPATCHED) { realNode.delivered.collectEach(onFailure, log::onDelivered) }
                // What this phone already holds (e.g. after switching between team and guest mode).
                realNode.held().asFlow().collectEach(onFailure, log::onDelivered)
            }
        }
    }

    /** Logs a failure of [what] that the app goes on after. */
    private fun failed(what: String): (Exception) -> Unit = { e ->
        Log.e(LOG_TAG, what, e)
        techLog.log("app", "$what failed ${e.javaClass.simpleName}")
    }

    /** A fresh simulated world; the caller closes it. */
    fun newPracticeSession(): PracticeSession = PracticeSession(appScope, clock)
}

private const val LOG_TAG = "Fairylight"

/**
 * The guest's phone advertises its call (faster, and findable with the meter) while nobody has
 * come yet, and for a while after "someone is coming" so the helper can still find it. That window
 * also ends it when the team's "resolved" never reaches this phone.
 */
internal fun advertisesOpenCall(state: fairylight.core.GuestAlertState, now: Long): Boolean = when (state.phase) {
    GuestPhase.IDLE, GuestPhase.RESOLVED -> false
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

private fun sealerFor(mode: EventMode): WristNumberSealer? = when (mode) {
    EventMode.None -> null
    is EventMode.Guest -> HpkeWristSealer(mode.entrance)
    is EventMode.Team -> HpkeWristSealer(mode.entrance)
    is EventMode.Beacon -> null
}
