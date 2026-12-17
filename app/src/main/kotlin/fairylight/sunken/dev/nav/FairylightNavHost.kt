package fairylight.sunken.dev.nav

import fairylight.sunken.dev.OpenRequest
import fairylight.sunken.dev.OpenTarget
import androidx.compose.runtime.DisposableEffect
import androidx.core.net.toUri
import fairylight.sunken.dev.ui.settings.AlertSettingsScreen
import fairylight.sunken.dev.ui.settings.PickAlertSound
import androidx.activity.compose.rememberLauncherForActivityResult
import fairylight.sunken.dev.settings.Tours
import fairylight.sunken.dev.ui.practice.TourOffer
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import fairylight.sunken.dev.AppContainer
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.debug.DebugScreen
import fairylight.sunken.dev.ui.codes.shareEntranceQr
import fairylight.sunken.dev.ui.debug.DebugViewModel
import fairylight.sunken.dev.ui.debug.TapCounter
import fairylight.sunken.dev.haptics.NoReplyHaptics
import fairylight.sunken.dev.event.event
import androidx.compose.ui.Modifier
import androidx.compose.foundation.verticalScroll
import fairylight.sunken.dev.service.MeshService
import fairylight.sunken.dev.ui.team.AssignBeaconScreen
import fairylight.sunken.dev.ui.common.TallestOf
import fairylight.sunken.dev.ui.common.everyWhileStarted
import fairylight.sunken.dev.ui.team.NetworkScreen
import androidx.compose.runtime.produceState
import fairylight.sunken.dev.haptics.VibratorReplyHaptics
import fairylight.sunken.dev.ui.guest.GuestHomeScreen
import fairylight.sunken.dev.ui.guest.GuestHomeViewModel
import fairylight.sunken.dev.ui.practice.PracticeScreen
import fairylight.sunken.dev.ui.practice.PracticeWristSealer
import fairylight.sunken.dev.ui.practice.TutorialStep
import fairylight.sunken.dev.ui.practice.TutorialViewModel
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.ui.organizer.CodesScreen
import fairylight.sunken.dev.ui.organizer.NewEventScreen
import fairylight.sunken.dev.ui.organizer.NewEventViewModel
import fairylight.sunken.dev.ui.scan.ScanScreen
import fairylight.sunken.dev.ui.scan.ScanViewModel
import fairylight.sunken.dev.ui.settings.EventSettingsState
import fairylight.sunken.dev.ui.settings.SettingsScreen
import fairylight.sunken.dev.ui.team.TeamHomeScreen
import fairylight.sunken.dev.ui.team.TeamActions
import fairylight.sunken.dev.ui.profile.ProfileDialog
import fairylight.sunken.dev.ui.team.TeamViewModel
import fairylight.sunken.dev.ui.team.AnchorScreen
import fairylight.sunken.dev.ui.team.FindScreen
import fairylight.sunken.dev.ui.team.FindViewModel
import fairylight.sunken.dev.ui.team.ZonePicker
import fairylight.sunken.dev.team.TeamPracticeSession
import fairylight.sunken.dev.team.TeamTutorialStep
import fairylight.sunken.dev.ui.practice.CoachMark
import fairylight.sunken.dev.ui.team.TeamPracticeHolder
import fairylight.sunken.dev.profile.ProfileState
import androidx.compose.runtime.saveable.rememberSaveable
import fairylight.sunken.dev.ui.setup.SetupBanner
import fairylight.sunken.dev.ui.setup.SetupRoute
import fairylight.sunken.dev.ui.setup.rememberSetupStatus
import fairylight.sunken.dev.ui.welcome.WelcomeScreen
import fairylight.sunken.dev.ui.common.NightBackdrop
import fairylight.sunken.dev.ui.join.Home
import fairylight.sunken.dev.ui.join.JoinEventScreen
import fairylight.sunken.dev.ui.join.homeFor
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun FairylightNavHost(start: Route, container: AppContainer, incoming: String? = null, onIncomingHandled: () -> Unit = {}, opening: OpenRequest? = null) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val appContext = context.applicationContext
    val backStack = rememberNavBackStack(start)
    // A tapped notification leads to its screen: the home of the phone's mode, for a ringing
    // alert the team's Alerts tab. During first setup the setup flow stays in front.
    var teamTabRequest by remember { mutableStateOf<OpenRequest?>(null) }
    LaunchedEffect(opening) {
        val request = opening ?: return@LaunchedEffect
        if (backStack.firstOrNull() == Route.Welcome) return@LaunchedEffect
        backStack.replaceAll(Route.GuestHome)
        teamTabRequest = request
    }
    // Codes waiting for their import screen; kept in memory only, never in the saved back stack.
    val pendingImports = remember { mutableMapOf<Long, String>() }
    LaunchedEffect(incoming) {
        if (incoming != null) {
            val request = Route.ImportCode(System.nanoTime())
            pendingImports[request.id] = incoming
            backStack.add(request)
            onIncomingHandled()
        }
    }
    val reducedMotion = LocalReducedMotion.current
    // Every screen paints its own opaque backdrop, so sliding screens never show through each other.
    val backdrop = remember { NavEntryDecorator<NavKey>(decorate = { entry -> NightBackdrop { entry.Content() } }) }
    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
            backdrop,
        ),
        transitionSpec = { forward(reducedMotion) },
        popTransitionSpec = { backward(reducedMotion) },
        predictivePopTransitionSpec = { _ -> backward(reducedMotion) },
        entryProvider = entryProvider {
            entry<Route.Welcome> {
                WelcomeScreen(onStart = { backStack.add(Route.Setup) })
            }
            entry<Route.Setup> {
                val scope = rememberCoroutineScope()
                SetupRoute(container.setupChecker, container.settings) {
                    if (container.events.mode.value.event != null) MeshService.start(appContext)
                    scope.launch {
                        container.settings.setSetupDone(true)
                        if (backStack.firstOrNull() == Route.Welcome) {
                            // The guest tour is offered there, on the first start.
                            backStack.replaceAll(Route.GuestHome)
                        } else {
                            backStack.removeLastOrNull()
                        }
                    }
                }
            }
            entry<Route.Practice> {
                val vm = viewModel {
                    val session = container.newPracticeSession()
                    GuestHomeViewModel(
                        node = session.guestNode,
                        tracker = session.tracker,
                        sealer = MutableStateFlow(PracticeWristSealer),
                        eventId = MutableStateFlow(null),
                        saved = null,
                        haptics = VibratorReplyHaptics(appContext),
                        closeables = listOf(session),
                    )
                }
                val ui by vm.ui.collectAsStateWithLifecycle()
                val tutorial = viewModel { TutorialViewModel() }
                val step by tutorial.step.collectAsStateWithLifecycle()
                LaunchedEffect(ui) { tutorial.settle(ui) }
                fun leave() {
                    if (backStack.size > 1) backStack.removeLastOrNull() else backStack.replaceAll(Route.GuestHome)
                }
                PracticeScreen(
                    ui = ui,
                    step = step,
                    onBulbTriggered = vm::onBulbTriggered,
                    onWristNumberSubmitted = vm::onWristNumberSubmitted,
                    onImOkay = vm::onImOkay,
                    onNext = tutorial::next,
                    onSkip = { leave() },
                    onFinish = { leave() },
                    onKeepPractising = tutorial::keepPractising,
                    onClose = { leave() },
                )
            }
            entry<Route.FindPerson> { key ->
                val alertOf = { container.team.value?.inbox?.alerts?.value?.firstOrNull { it.id.value == key.alertId } }
                val vm = viewModel {
                    FindViewModel(
                        samples = container.radio.samples,
                        rssi = container.radio::rssi,
                        peer = alertOf()?.origin ?: fairylight.core.PeerId(0),
                        clock = container.clock,
                        openCallers = container.radio::openCallers,
                        currentPeer = { alertOf()?.origin ?: fairylight.core.PeerId(0) },
                    )
                }
                val find by vm.ui.collectAsStateWithLifecycle()
                val session by container.team.collectAsStateWithLifecycle()
                val alerts = session?.inbox?.alerts?.collectAsStateWithLifecycle()?.value.orEmpty()
                val findMode by container.events.mode.collectAsStateWithLifecycle()
                val zone = alerts.firstOrNull { it.id.value == key.alertId }?.zone?.value?.let { z ->
                    (findMode as? EventMode.Team)?.team?.event?.zones?.getOrNull(z)
                }
                FindScreen(find.trend, find.signal, zone, onBack = { backStack.removeLastOrNull() }, guessing = find.guessing)
            }
            entry<Route.TeamPractice> {
                val eventName = stringResource(R.string.team_tour_event_name)
                val zones = stringArrayResource(R.array.team_tour_zones).toList()
                val fallbackName = stringResource(R.string.team_fallback_name)
                val holder = viewModel { TeamPracticeHolder(TeamPracticeSession(container.appScope, container.clock, eventName, zones, fallbackName)) }
                val practiceVm = viewModel(key = "team-practice") {
                    TeamViewModel(
                        sessions = MutableStateFlow(holder.practice.session),
                        myZone = holder.zone,
                        onZoneUsed = { holder.zone.value = it },
                        clock = container.clock,
                        wallClock = System::currentTimeMillis,
                    )
                }
                val ui by practiceVm.ui.collectAsStateWithLifecycle()
                val step by holder.practice.step.collectAsStateWithLifecycle()
                TeamHomeScreen(
                    team = holder.practice.team,
                    deviceSecure = true,
                    ui = ui,
                    actions = TeamActions(
                        imComing = practiceVm::imComing,
                        resolve = practiceVm::resolve,
                        report = practiceVm::report,
                        callTeam = practiceVm::callTeam,
                        setMyZone = { holder.zone.value = it },
                        broadcast = practiceVm::broadcast,
                        setBusy = practiceVm::setBusy,
                        reportMissing = practiceVm::reportMissing,
                        markFound = practiceVm::markFound,
                    ),
                    onShowCodes = {},
                    onOpenSettings = {},
                    onSetScreenLock = {},
                    practice = true,
                    onClose = { backStack.removeLastOrNull() },
                    guide = {
                        // Every step in the room of the longest one, so the screen never moves between steps.
                        TallestOf(TeamTutorialStep.entries.size, step.ordinal) { index ->
                            val shown = TeamTutorialStep.entries[index]
                            val done = shown == TeamTutorialStep.DONE
                            CoachMark(
                                title = if (done) stringResource(R.string.tutorial_done_title) else null,
                                text = stringResource(
                                    when (shown) {
                                        TeamTutorialStep.WAIT_FOR_ALERT -> R.string.team_tutorial_wait
                                        TeamTutorialStep.TAP_COMING -> R.string.team_tutorial_coming
                                        TeamTutorialStep.REPORT_SIGHTING -> R.string.team_tutorial_sighting
                                        TeamTutorialStep.DONE -> R.string.team_tutorial_done
                                    },
                                ),
                                primaryLabel = stringResource(if (done) R.string.tutorial_finish else R.string.tutorial_skip),
                                onPrimary = { backStack.removeLastOrNull() },
                            )
                        }
                    },
                )
            }
            entry<Route.GuestHome> {
                val vm = viewModel {
                    GuestHomeViewModel(
                        node = container.realNode,
                        tracker = container.realTracker,
                        sealer = container.wristSealer,
                        eventId = container.currentEventId,
                        saved = createSavedStateHandle(),
                        identity = container.guestIdentity,
                        zoneHint = container.radio::strongestAnchorZone,
                        caller = container.guestCaller,
                        // Real replies are felt through the app-wide ReplyFeedback, also with the screen closed.
                        haptics = NoReplyHaptics,
                    )
                }
                val ui by vm.ui.collectAsStateWithLifecycle()
                val setup = rememberSetupStatus(container.setupChecker, container.settings)
                val mode by container.events.mode.collectAsStateWithLifecycle()
                val currentMode = mode
                val guestTourAsked by remember { container.settings.guestTourAsked }.collectAsStateWithLifecycle(initialValue = null)
                val teamTourAsked by remember { container.settings.teamTourAsked }.collectAsStateWithLifecycle(initialValue = null)
                val tourScope = rememberCoroutineScope()
                // Each tour is offered once per tour version: on the first start (guest), on first
                // joining as team (team), and again after an update that raised the version.
                val offerTeamTour = currentMode is EventMode.Team && (teamTourAsked ?: Tours.TEAM) < Tours.TEAM
                val inGuestMode = (currentMode as? EventMode.Guest)?.keptTeam != null
                val offerGuestTour = currentMode !is EventMode.Team && !inGuestMode && (guestTourAsked ?: Tours.GUEST) < Tours.GUEST
                if (homeFor(currentMode) == Home.JOIN) {
                    JoinEventScreen(
                        onScan = { backStack.add(Route.Scan) },
                        onOpenSettings = { backStack.add(Route.Settings) },
                    )
                } else if (currentMode is EventMode.Team) {
                    var secure by remember { mutableStateOf(isDeviceSecure(appContext)) }
                    var notificationsOn by remember { mutableStateOf(androidx.core.app.NotificationManagerCompat.from(appContext).areNotificationsEnabled()) }
                    LifecycleResumeEffect(Unit) {
                        secure = isDeviceSecure(appContext)
                        notificationsOn = androidx.core.app.NotificationManagerCompat.from(appContext).areNotificationsEnabled()
                        onPauseOrDispose { }
                    }
                    val session by container.team.collectAsStateWithLifecycle()
                    val anchorZone by container.anchorZone.collectAsStateWithLifecycle()
                    val profileState by container.userProfileState.collectAsStateWithLifecycle()
                    val profile = (profileState as? ProfileState.Loaded)?.profile
                    val scope = rememberCoroutineScope()
                    val current = session
                    val anchoredAt = anchorZone
                    if (anchoredAt != null) {
                        // Collected only here: phones coming and going must not redraw the team home.
                        val anchorPeers by container.radio.peers.collectAsStateWithLifecycle()
                        AnchorScreen(
                            zone = currentMode.team.event.zones.getOrElse(anchoredAt.value) { "" },
                            phonesInRange = anchorPeers.size,
                            charging = rememberCharging(),
                            onStop = { scope.launch { container.settings.setAnchorZone(currentMode.team.event.eventId, null) } },
                            beaconCode = current?.let { fairylight.core.event.BeaconCode.encode(it.beaconId) },
                        )
                    } else if (current != null) {
                        val teamVm = viewModel(key = "team") {
                            TeamViewModel(
                                sessions = container.team,
                                myZone = container.teamZone,
                                onZoneUsed = { zone ->
                                    container.events.mode.value.event?.eventId?.let { id -> container.appScope.launch { container.settings.setTeamZone(id, zone) } }
                                },
                                clock = container.clock,
                                wallClock = System::currentTimeMillis,
                                publicAlerts = container.publicAlerts,
                            )
                        }
                        val ui by teamVm.ui.collectAsStateWithLifecycle()
                        TeamHomeScreen(
                            team = currentMode.team,
                            deviceSecure = secure,
                            open = teamTabRequest,
                            onVisibleTab = { container.noteCenter.visibleTab = it },
                            ui = ui,
                            actions = TeamActions(
                                imComing = teamVm::imComing,
                                resolve = teamVm::resolve,
                                report = teamVm::report,
                                setMyZone = { zone -> scope.launch { container.settings.setTeamZone(currentMode.team.event.eventId, zone) } },
                                broadcast = teamVm::broadcast,
                                setBusy = teamVm::setBusy,
                                reportMissing = teamVm::reportMissing,
                                markFound = teamVm::markFound,
                                sendPublicAlert = teamVm::sendPublicAlert,
                                withdrawPublicAlert = teamVm::withdrawPublicAlert,
                                assignBeacon = { backStack.add(Route.AssignBeacon) },
                                openNetwork = { backStack.add(Route.Network) },
                                find = { alert -> backStack.add(Route.FindPerson(alert.id.value)) },
                                callTeam = teamVm::callTeam,
                            ),
                            notificationsAllowed = notificationsOn,
                            onOpenAppSettings = {
                                try {
                                    appContext.startActivity(
                                        android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, appContext.packageName)
                                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                } catch (_: android.content.ActivityNotFoundException) {
                                }
                            },
                            onShowCodes = { backStack.add(Route.Codes) },
                            onOpenSettings = { backStack.add(Route.Settings) },
                            onSetScreenLock = {
                                try {
                                    appContext.startActivity(
                                        android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)
                                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                } catch (_: android.content.ActivityNotFoundException) {
                                }
                            },
                        )
                    }
                    // A team member without a name is asked once; changing it later is in Settings.
                    if (profileState is ProfileState.Loaded && profile == null) {
                        ProfileDialog(
                            initial = null,
                            onSave = { chosen -> scope.launch { container.settings.setUserProfile(chosen) } },
                            onDismiss = null,
                        )
                    }
                } else {
                    val me by container.userProfileState.collectAsStateWithLifecycle()
                    val publicAlerts by container.publicAlerts.collectAsStateWithLifecycle()
                    GuestHomeScreen(
                        ui = ui,
                        practiceBanner = false,
                        eventName = currentMode.event?.name,
                        myName = (me as? ProfileState.Loaded)?.profile?.display,
                        publicAlerts = publicAlerts,
                        onBulbTriggered = vm::onBulbTriggered,
                        onWristNumberSubmitted = vm::onWristNumberSubmitted,
                        onImOkay = vm::onImOkay,
                        onOpenSettings = { backStack.add(Route.Settings) },
                        banner = { SetupBanner(setup.step, onFix = { backStack.add(Route.Setup) }) },
                    )
                }
                if (offerGuestTour) {
                    TourOffer(
                        team = false,
                        onStart = {
                            tourScope.launch { container.settings.setGuestTourAsked(Tours.GUEST) }
                            backStack.add(Route.Practice)
                        },
                        onLater = { tourScope.launch { container.settings.setGuestTourAsked(Tours.GUEST) } },
                    )
                } else if (offerTeamTour && (container.userProfileState.collectAsStateWithLifecycle().value as? ProfileState.Loaded)?.profile != null) {
                    TourOffer(
                        team = true,
                        onStart = {
                            tourScope.launch { container.settings.setTeamTourAsked(Tours.TEAM) }
                            backStack.add(Route.TeamPractice)
                        },
                        onLater = { tourScope.launch { container.settings.setTeamTourAsked(Tours.TEAM) } },
                    )
                }
            }
            entry<Route.Scan> {
                val vm = viewModel { ScanViewModel(container.events, deviceSecure = { isDeviceSecure(appContext) }) }
                ScanScreen(viewModel = vm, onDone = { backStack.removeLastOrNull() }, onBack = { backStack.removeLastOrNull() }, onWristNumber = { number -> container.events.mode.value.event?.eventId?.let { id -> container.appScope.launch { container.settings.setWristNumber(id, number) } } })
            }
            entry<Route.ImportCode> { key ->
                val vm = viewModel {
                    ScanViewModel(container.events, deviceSecure = { isDeviceSecure(appContext) }).also { vm ->
                        pendingImports.remove(key.id)?.let(vm::onScanned)
                    }
                }
                // Restored after Android ended the app: the code is gone, so there is nothing to show.
                if (!vm.hasCode) {
                    LaunchedEffect(Unit) { backStack.remove(key) }
                    return@entry
                }
                ScanScreen(viewModel = vm, onDone = { backStack.removeLastOrNull() }, onBack = { backStack.removeLastOrNull() }, importing = true, onWristNumber = { number -> container.events.mode.value.event?.eventId?.let { id -> container.appScope.launch { container.settings.setWristNumber(id, number) } } })
            }
            entry<Route.NewEvent> {
                val nameTemplate = stringResource(R.string.organizer_default_name)
                val defaultZones = stringArrayResource(R.array.organizer_default_zones).toList()
                val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
                val vm = viewModel {
                    val now = System.currentTimeMillis()
                    NewEventViewModel(
                        container.events,
                        wallClock = System::currentTimeMillis,
                        defaultZones = defaultZones,
                        defaultName = NewEventViewModel.partyName(nameTemplate, now, java.time.ZoneId.systemDefault(), locale),
                        draft = container.newEventDraft,
                        saved = createSavedStateHandle(),
                    )
                }
                NewEventScreen(
                    viewModel = vm,
                    deviceSecure = { isDeviceSecure(appContext) },
                    onCreated = {
                        backStack.removeLastOrNull()
                        backStack.add(Route.Codes)
                    },
                    onBack = { backStack.removeLastOrNull() },
                )
            }
            entry<Route.Codes> {
                val mode by container.events.mode.collectAsStateWithLifecycle()
                val team = (mode as? EventMode.Team)?.team
                if (team == null) {
                    LaunchedEffect(Unit) { backStack.removeLastOrNull() }
                } else {
                    CodesScreen(
                        team = team,
                        onNewVersion = { container.appScope.launch { container.events.newTeamVersion() } },
                        onBack = { backStack.removeLastOrNull() },
                        onGoToEvent = { backStack.replaceAll(Route.GuestHome) },
                    )
                }
            }
            entry<Route.AssignBeacon> {
                val mode by container.events.mode.collectAsStateWithLifecycle()
                val session by container.team.collectAsStateWithLifecycle()
                val team = (mode as? EventMode.Team)?.team
                val current = session
                if (team == null || current == null) {
                    LaunchedEffect(Unit) { backStack.removeLastOrNull() }
                } else {
                    val devices by current.network.devices.collectAsStateWithLifecycle()
                    val sent = stringResource(R.string.beacon_assigned)
                    val assignScope = rememberCoroutineScope()
                    AssignBeaconScreen(
                        event = team.event,
                        devices = devices,
                        onAssign = { beacon, zone ->
                            assignScope.launch {
                                if (current.assignBeaconZone(beacon, zone)) {
                                    android.widget.Toast.makeText(appContext, sent, android.widget.Toast.LENGTH_SHORT).show()
                                    backStack.removeLastOrNull()
                                }
                            }
                        },
                        onBack = { backStack.removeLastOrNull() },
                    )
                }
            }
            entry<Route.Network> {
                val mode by container.events.mode.collectAsStateWithLifecycle()
                val session by container.team.collectAsStateWithLifecycle()
                val team = (mode as? EventMode.Team)?.team
                val current = session
                if (team == null || current == null) {
                    LaunchedEffect(Unit) { backStack.removeLastOrNull() }
                } else {
                    val devices by current.network.devices.collectAsStateWithLifecycle()
                    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
                    val now by produceState(System.currentTimeMillis(), lifecycle) {
                        lifecycle.everyWhileStarted(30_000) { value = System.currentTimeMillis() }
                    }
                    NetworkScreen(team.event, devices, now, onBack = { backStack.removeLastOrNull() })
                }
            }
            entry<Route.Debug> {
                val vm = viewModel {
                    DebugViewModel(
                        radio = container.radio,
                        stored = { container.realNode.storedCount },
                        digest = { container.realNode.digest.value },
                        messages = container::recentMessages,
                        clock = container.clock,
                    )
                }
                DebugScreen(viewModel = vm, techLog = container.techLog, onBack = { backStack.removeLastOrNull() })
            }
            entry<Route.EventHistory> {
                val mode by container.events.mode.collectAsStateWithLifecycle()
                val history = viewModel {
                    fairylight.sunken.dev.ui.history.HistoryViewModel(
                        held = container.realNode::held,
                        delivered = container.realNode.delivered,
                        keys = container.team,
                        readTeam = { body -> container.team.value?.readTeam(body) },
                        readWrist = { body -> container.team.value?.readWrist(body) },
                        wallClock = System::currentTimeMillis,
                    )
                }
                val items by history.items.collectAsStateWithLifecycle()
                fairylight.sunken.dev.ui.history.EventHistoryScreen(items, zones = mode.event?.zones.orEmpty(), onBack = { backStack.removeLastOrNull() })
            }
            entry<Route.AlertSettings> {
                val prefs by container.alertPrefs.collectAsStateWithLifecycle()
                val mode by container.events.mode.collectAsStateWithLifecycle()
                val scope = rememberCoroutineScope()
                val custom = prefs.soundUri?.takeUnless { it == fairylight.sunken.dev.team.AlertPrefs.PHONE_ALARM }
                val customName = remember(custom) {
                    custom?.let { uri -> runCatching { android.media.RingtoneManager.getRingtone(appContext, uri.toUri())?.getTitle(appContext) }.getOrNull() }
                }
                val event = mode.event
                // Silent alarms override the rest; loud alarms and the app's sound can both apply.
                val ruleNote = if (event?.silentAlarms == true) {
                    stringResource(R.string.alert_rule_silent)
                } else {
                    listOfNotNull(
                        if (event?.loudAlarms == true) stringResource(R.string.alert_rule_loud) else null,
                        if (event?.defaultAlarmSound == true) stringResource(R.string.alert_rule_app_sound) else null,
                    ).joinToString(" ").ifEmpty { null }
                }
                val picker = rememberLauncherForActivityResult(PickAlertSound()) { picked ->
                    if (picked != null) scope.launch { container.settings.setAlertSoundUri(picked.value) }
                }
                val preview = remember { fairylight.sunken.dev.team.AlarmPreview(appContext) }
                DisposableEffect(Unit) { onDispose { preview.stop() } }
                AlertSettingsScreen(
                    prefs = prefs,
                    customSoundName = customName,
                    onRingWhenSilent = { scope.launch { container.settings.setRingWhenSilent(it) } },
                    onAlertSound = { scope.launch { container.settings.setAlertSound(it) } },
                    onUseAppSound = { scope.launch { container.settings.setAlertSoundUri(null) } },
                    onUsePhoneSound = { scope.launch { container.settings.setAlertSoundUri(fairylight.sunken.dev.team.AlertPrefs.PHONE_ALARM) } },
                    onPickSound = { picker.launch(prefs.soundUri) },
                    onPreviewAppSound = { preview.play() },
                    onBack = { backStack.removeLastOrNull() },
                    ruleNote = ruleNote,
                )
            }
            entry<Route.Settings> {
                val mode by container.events.mode.collectAsStateWithLifecycle()
                val taps = remember { TapCounter(now = container.clock::nowMillis) }
                val debugOpened = stringResource(R.string.debug_opened)
                val me by container.userProfileState.collectAsStateWithLifecycle()
                var editingMe by rememberSaveable { mutableStateOf(false) }
                val settingsScope = rememberCoroutineScope()
                val shareBattery by container.shareBattery.collectAsStateWithLifecycle()
                val savedWrist by container.savedWristNumber.collectAsStateWithLifecycle()
                if (editingMe) {
                    ProfileDialog(
                        initial = (me as? ProfileState.Loaded)?.profile,
                        onSave = {
                            editingMe = false
                            settingsScope.launch { container.settings.setUserProfile(it) }
                        },
                        onDismiss = { editingMe = false },
                    )
                }
                var pickingAnchor by rememberSaveable { mutableStateOf(false) }
                val teamMode = mode as? EventMode.Team
                if (pickingAnchor && teamMode != null) {
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { pickingAnchor = false },
                        title = { androidx.compose.material3.Text(stringResource(R.string.anchor_pick_zone)) },
                        text = {
                            androidx.compose.foundation.layout.Column(
                                Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
                            ) {
                                androidx.compose.material3.Text(stringResource(R.string.anchor_explain))
                                ZonePicker(teamMode.team.event.zones, null, onSelect = { index ->
                                    pickingAnchor = false
                                    settingsScope.launch {
                                        container.settings.setAnchorZone(teamMode.team.event.eventId, fairylight.core.ZoneId(index))
                                    }
                                    backStack.removeLastOrNull()
                                })
                            }
                        },
                        confirmButton = {},
                        dismissButton = {
                            androidx.compose.material3.TextButton(onClick = { pickingAnchor = false }) {
                                androidx.compose.material3.Text(stringResource(R.string.bulb_confirm_cancel))
                            }
                        },
                    )
                }
                SettingsScreen(
                    onAlertSettings = { backStack.add(Route.AlertSettings) },
                    onEventHistory = { backStack.add(Route.EventHistory) },
                    onShareApp = {
                        settingsScope.launch {
                            val shared = fairylight.sunken.dev.ui.settings.shareApp(context, resources.getString(R.string.settings_share_app))
                            if (!shared) android.widget.Toast.makeText(appContext, R.string.settings_share_app_split, android.widget.Toast.LENGTH_LONG).show()
                        }
                    },
                    onUseAsAnchor = if (teamMode != null) ({ pickingAnchor = true }) else null,
                    shareBattery = if (mode is EventMode.Team) shareBattery else null,
                    onShareBattery = { share -> settingsScope.launch { container.settings.setShareBattery(share) } },
                    onSwitchToGuest = if (mode is EventMode.Team) {
                        {
                            settingsScope.launch {
                                if (!container.switchToGuest()) android.widget.Toast.makeText(appContext, R.string.settings_switch_failed, android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    } else {
                        null
                    },
                    onSwitchToTeam = if ((mode as? EventMode.Guest)?.keptTeam != null) {
                        {
                            settingsScope.launch {
                                if (!container.events.switchToTeam()) android.widget.Toast.makeText(appContext, R.string.settings_switch_failed, android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    } else {
                        null
                    },
                    profile = (me as? ProfileState.Loaded)?.profile?.display,
                    onEditProfile = { editingMe = true },
                    event = when (mode) {
                        EventMode.None -> EventSettingsState.NONE
                        is EventMode.Guest -> EventSettingsState.GUEST
                        is EventMode.Team -> EventSettingsState.TEAM
                    },
                    onBack = { backStack.removeLastOrNull() },
                    onGuestTour = { backStack.add(Route.Practice) },
                    onTeamTour = { backStack.add(Route.TeamPractice) },
                    onSetupGuide = { backStack.add(Route.Setup) },
                    onScan = { backStack.add(Route.Scan) },
                    onOrganize = { backStack.add(Route.NewEvent) },
                    onShowCodes = { backStack.add(Route.Codes) },
                    onLeaveEvent = { container.appScope.launch { container.leaveEvent() } },
                    wristIdentity = (mode as? EventMode.Guest)?.entrance?.event?.identity?.takeIf { it.allowsNumber },
                    wristNumber = savedWrist.orEmpty(),
                    onWristNumber = { number -> container.events.mode.value.event?.eventId?.let { id -> container.appScope.launch { container.settings.setWristNumber(id, number) } } },
                    onShareCode = { shareTonightsCode(context, resources, mode) },
                    onAboutTapped = {
                        // Hidden debug screen: seven taps on About, on every phone (plan-13 design, item 7).
                        if (taps.tap()) {
                            android.widget.Toast.makeText(appContext, debugOpened, android.widget.Toast.LENGTH_SHORT).show()
                            backStack.add(Route.Debug)
                        }
                    },
                )
            }
        },
    )
}

/** Whether the phone is charging, kept current while shown (anchors keep the screen on only then). */
@Composable
private fun rememberCharging(): Boolean {
    val context = LocalContext.current
    var charging by remember { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(context) {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, intent: android.content.Intent) {
                val status = intent.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
                charging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING || status == android.os.BatteryManager.BATTERY_STATUS_FULL
            }
        }
        // The battery broadcast is sticky: registering returns the current state right away.
        val current = androidx.core.content.ContextCompat.registerReceiver(
            context,
            receiver,
            android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED),
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        if (current != null) receiver.onReceive(context, current)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return charging
}

/** Shares tonight's entrance code (never the team code) as picture and link. */
private fun shareTonightsCode(context: android.content.Context, resources: android.content.res.Resources, mode: EventMode) {
    val entrance = when (mode) {
        is EventMode.Guest -> mode.entrance
        is EventMode.Team -> mode.entrance
        EventMode.None -> return
    }
    val link = fairylight.core.event.CodeFormat.encodeEntrance(entrance)
    shareEntranceQr(
        context,
        link,
        title = resources.getString(R.string.settings_share_code),
        message = resources.getString(R.string.share_code_message, entrance.event.name, link),
    )
}

/** Clears the back stack and shows [route], e.g. when a flow finishes. */
fun NavBackStack<NavKey>.replaceAll(route: Route) {
    clear()
    add(route)
}

private fun isDeviceSecure(context: android.content.Context): Boolean =
    context.getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure
