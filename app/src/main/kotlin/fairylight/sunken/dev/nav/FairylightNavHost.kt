package fairylight.sunken.dev.nav

import fairylight.sunken.dev.OpenRequest
import fairylight.sunken.dev.OpenTarget
import androidx.compose.runtime.DisposableEffect
import androidx.core.net.toUri
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.content.Intent
import fairylight.sunken.dev.ui.settings.AlertSettingsScreen
import fairylight.sunken.dev.ui.settings.PickAlertSound
import androidx.activity.compose.rememberLauncherForActivityResult
import fairylight.sunken.dev.ui.practice.TourOffer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleResumeEffect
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
import fairylight.sunken.dev.profile.ProfileState
import fairylight.sunken.dev.ui.debug.DebugReader
import fairylight.sunken.dev.ui.debug.DebugScreen
import fairylight.sunken.dev.ui.debug.DebugViewModel
import fairylight.sunken.dev.ui.debug.TapCounter
import fairylight.sunken.dev.haptics.NoReplyHaptics
import fairylight.sunken.dev.event.event
import fairylight.core.team.allows
import fairylight.sunken.dev.service.MeshService
import fairylight.sunken.dev.ui.team.NetworkScreen
import fairylight.sunken.dev.haptics.VibratorReplyHaptics
import fairylight.sunken.dev.ui.guest.GuestHomeScreen
import fairylight.sunken.dev.ui.guest.GuestHomeViewModel
import fairylight.sunken.dev.ui.practice.PracticeScreen
import fairylight.sunken.dev.ui.practice.PracticeWristSealer
import fairylight.sunken.dev.ui.practice.TutorialViewModel
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.ui.organizer.CodesScreen
import fairylight.sunken.dev.ui.organizer.CodesViewModel
import fairylight.sunken.dev.ui.team.NetworkViewModel
import fairylight.sunken.dev.ui.organizer.NewEventScreen
import fairylight.sunken.dev.ui.organizer.NewEventViewModel
import fairylight.sunken.dev.ui.scan.ScanScreen
import fairylight.sunken.dev.ui.scan.ScanViewModel
import fairylight.sunken.dev.ui.settings.AttributionScreen
import fairylight.sunken.dev.ui.settings.HelpAndAppScreen
import fairylight.sunken.dev.ui.settings.LicenseScreen
import fairylight.sunken.dev.ui.settings.ThirdPartySoftware
import fairylight.sunken.dev.ui.settings.readLicense
import fairylight.sunken.dev.ui.settings.readThirdPartySoftware
import fairylight.sunken.dev.ui.settings.SettingsActions
import fairylight.sunken.dev.ui.settings.SettingsScreen
import fairylight.sunken.dev.ui.settings.SettingsViewModel
import fairylight.sunken.dev.ui.settings.ThisPhoneScreen
import fairylight.sunken.dev.ui.team.SeenNews
import fairylight.sunken.dev.ui.team.TeamHomeScreen
import fairylight.sunken.dev.ui.team.TeamActions
import fairylight.sunken.dev.ui.profile.ProfileDialog
import fairylight.sunken.dev.ui.team.TeamViewModel
import fairylight.sunken.dev.ui.team.AnchorScreen
import fairylight.sunken.dev.ui.team.BecomeBeaconActions
import fairylight.sunken.dev.ui.team.BecomeBeaconScreen
import fairylight.sunken.dev.ui.team.BecomeBeaconUi
import fairylight.sunken.dev.service.listenWithoutService
import fairylight.sunken.dev.setup.SetupStep
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import fairylight.sunken.dev.ui.team.BecomeBeaconViewModel
import fairylight.sunken.dev.ui.team.NetworkNotice
import fairylight.sunken.dev.ui.team.SetUpBeaconActions
import fairylight.sunken.dev.ui.team.SetUpBeaconScreen
import fairylight.sunken.dev.ui.team.SetUpBeaconViewModel
import fairylight.core.event.BeaconCode
import fairylight.sunken.dev.ui.team.FindScreen
import fairylight.sunken.dev.ui.team.FindViewModel
import fairylight.sunken.dev.team.TeamPracticeSession
import fairylight.sunken.dev.ui.practice.TeamTourGuide
import fairylight.sunken.dev.ui.team.undoWindowMillis
import fairylight.sunken.dev.ui.team.TeamPracticeHolder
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import fairylight.sunken.dev.settings.DEFAULT_REACTIONS

@Composable
fun FairylightNavHost(start: Route, container: AppContainer, incoming: String? = null, onIncomingHandled: () -> Unit = {}, opening: OpenRequest? = null) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val appContext = context.applicationContext
    val backStack = rememberNavBackStack(start)
    // A tapped notification or widget leads to its screen: the home of the phone's mode, for a
    // ringing alert the team's Alerts tab, to join an event the scanner. During first setup the setup flow stays in front.
    var teamTabRequest by remember { mutableStateOf<OpenRequest?>(null) }
    LaunchedEffect(opening) {
        val request = opening ?: return@LaunchedEffect
        if (backStack.openTarget(request.target)) teamTabRequest = request
    }
    // Codes waiting for their import screen; kept in memory only, never in the saved back stack.
    val pendingImports = remember { mutableMapOf<Long, String>() }
    LaunchedEffect(incoming) {
        if (incoming != null) {
            backStack.openImport(incoming, pendingImports, id = System.nanoTime())
            onIncomingHandled()
        }
    }
    // A beacon has no profile page and nothing that opens from it, also not in a back stack Android restored.
    LaunchedEffect(container) {
        container.events.mode.map { it is EventMode.Beacon }.distinctUntilChanged().filter { it }.collect {
            if (Route.Settings in backStack) backStack.replaceAll(Route.GuestHome)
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
                // On top of another screen (Settings, a warning's Fix) it leads back there; the first start begins here.
                val onBack: (() -> Unit)? = if (backStack.size > 1 && backStack.firstOrNull() != Route.Welcome) {
                    { backStack.removeLastOrNull() }
                } else {
                    null
                }
                SetupRoute(container.setupChecker, container.settings, onBack = onBack) {
                    if (container.events.mode.value.event != null) MeshService.start(appContext)
                    container.appScope.launch { container.settings.setSetupDone(true) }
                    if (backStack.firstOrNull() == Route.Welcome) {
                        // The guest tour is offered there, on the first start.
                        backStack.replaceAll(Route.GuestHome)
                    } else {
                        backStack.removeLastOrNull()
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
                        eventId = MutableStateFlow(session.eventId),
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
                    val finder = container.uwbFinder()
                    val alertId = fairylight.core.MessageId(key.alertId)
                    FindViewModel(
                        samples = container.radio.samples,
                        rssi = container.radio::rssi,
                        peer = alertOf()?.origin ?: fairylight.core.PeerId(0),
                        clock = container.clock,
                        openCallers = container.radio::openCallers,
                        currentPeer = { alertOf()?.origin ?: fairylight.core.PeerId(0) },
                        headings = fairylight.sunken.dev.find.SensorHeadingSource(appContext).headings,
                        uwb = { peer -> finder?.find(peer, alertId) ?: flowOf(null) },
                        callPhase = phaseOf(container, alertId),
                    )
                }
                val find by vm.ui.collectAsStateWithLifecycle()
                val session by container.team.collectAsStateWithLifecycle()
                val alerts = session?.inbox?.alerts?.collectAsStateWithLifecycle()?.value.orEmpty()
                val findMode by container.events.mode.collectAsStateWithLifecycle()
                val zone = alerts.firstOrNull { it.id.value == key.alertId }?.zone?.value?.let { z ->
                    (findMode as? EventMode.Team)?.team?.event?.zones?.getOrNull(z)
                }
                FindScreen(
                    find.trend, find.signal, zone,
                    onBack = { backStack.removeLastOrNull() },
                    guessing = find.guessing,
                    sweep = find.sweep,
                    sweepStale = find.sweepStale,
                    arrowDegrees = find.arrowDegrees,
                    calibrate = find.calibrate,
                    uwb = find.uwb,
                    holdUpright = find.holdUpright,
                    onFindDirection = vm::startSweep,
                )
            }
            entry<Route.TeamPractice> {
                val eventName = stringResource(R.string.team_tour_event_name)
                val zones = stringArrayResource(R.array.team_tour_zones).toList()
                val fallbackName = stringResource(R.string.team_fallback_name)
                val holder = viewModel { TeamPracticeHolder(TeamPracticeSession(
                    container.appScope, container.clock, eventName, zones, fallbackName,
                    reporterName = { (container.userProfileState.value as? ProfileState.Loaded)?.profile?.display },
                )) }
                val practiceVm = viewModel(key = "team-practice") {
                    TeamViewModel(
                        sessions = MutableStateFlow(holder.practice.session),
                        myZone = holder.zone,
                        onZoneUsed = { holder.zone.value = it },
                        clock = container.clock,
                        wallClock = System::currentTimeMillis,
                        undoMillis = undoWindowMillis(context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)),
                        onReactionUsed = { emoji -> container.appScope.launch { container.settings.useReaction(emoji) } },
                    )
                }
                val ui by practiceVm.ui.collectAsStateWithLifecycle()
                val recentReactions by container.settings.recentReactions.collectAsStateWithLifecycle(DEFAULT_REACTIONS)
                val practiceHeld by practiceVm.held.collectAsStateWithLifecycle()
                val step by holder.practice.step.collectAsStateWithLifecycle()
                TeamHomeScreen(
                    team = holder.practice.team,
                    deviceSecure = true,
                    ui = ui,
                    actions = TeamActions(
                        imComing = practiceVm::imComing,
                        resolve = practiceVm::resolve,
                        mute = practiceVm::mute,
                        report = practiceVm::report,
                        callTeam = practiceVm::callTeam,
                        setMyZone = { holder.zone.value = it },
                        broadcast = practiceVm::broadcast,
                        reply = practiceVm::reply,
                        editBroadcast = practiceVm::editBroadcast,
                        deleteBroadcast = practiceVm::deleteBroadcast,
                        react = practiceVm::react,
                        pin = practiceVm::pin,
                        reportMissing = practiceVm::reportMissing,
                        markFound = practiceVm::markFound,
                        undo = practiceVm::undo,
                    ),
                    held = practiceHeld,
                    recentReactions = recentReactions,
                    onShowCodes = {},
                    onOpenSettings = {},
                    onSetScreenLock = {},
                    practice = true,
                    onClose = { backStack.removeLastOrNull() },
                    guide = { TeamTourGuide(step, onEnd = { backStack.removeLastOrNull() }) },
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
                        saveWristNumber = container.settings::setWristNumber,
                        // Real replies are felt through the app-wide ReplyFeedback, also with the screen closed.
                        haptics = NoReplyHaptics,
                    )
                }
                val ui by vm.ui.collectAsStateWithLifecycle()
                val setup = rememberSetupStatus(container.setupChecker, container.settings)
                fairylight.sunken.dev.ui.setup.AskForOptionalRadiosOnce(container.setupChecker, container.settings)
                val home = viewModel {
                    fairylight.sunken.dev.ui.join.HomeViewModel(
                        mode = container.events.mode,
                        profile = container.userProfileState,
                        settings = container.settings,
                        leaveEvent = container::leaveEvent,
                        writes = container.appScope,
                    )
                }
                val homeUi by home.ui.collectAsStateWithLifecycle()
                val currentMode = homeUi.mode
                if (homeFor(currentMode) == Home.JOIN) {
                    JoinEventScreen(
                        onScan = { backStack.add(Route.Scan) },
                        onOpenSettings = { backStack.add(Route.Settings) },
                        myName = homeUi.profile?.name,
                    )
                } else if (currentMode is EventMode.Beacon) {
                    val setupOfBeacon = currentMode.beacon.setup
                    val phones by container.radio.peers.collectAsStateWithLifecycle()
                    AnchorScreen(
                        zone = setupOfBeacon.zoneName,
                        phonesInRange = phones.size,
                        charging = rememberCharging(),
                        onStop = home::stopBeacon,
                        beaconCode = BeaconCode.encode(setupOfBeacon.beacon),
                        banner = { SetupBanner(setup.step, onFix = { backStack.add(Route.Setup) }) },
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
                    val current = session
                    if (current != null) {
                        val teamVm = viewModel(key = "team") {
                            TeamViewModel(
                                sessions = container.team,
                                myZone = container.teamZone,
                                onZoneUsed = home::setMyZone,
                                clock = container.clock,
                                wallClock = System::currentTimeMillis,
                                publicAlerts = container.publicAlerts,
                                sends = container.appScope,
                                undoMillis = undoWindowMillis(context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)),
                                onReactionUsed = { emoji -> container.appScope.launch { container.settings.useReaction(emoji) } },
                            )
                        }
                        val ui by teamVm.ui.collectAsStateWithLifecycle()
                        val recentReactions by container.settings.recentReactions.collectAsStateWithLifecycle(DEFAULT_REACTIONS)
                        val held by teamVm.held.collectAsStateWithLifecycle()
                        val eventId = currentMode.team.event.eventId
                        val seen by produceState<SeenNews?>(null, eventId) {
                            value = SeenNews(container.settings.seenNews(eventId).first()) { container.appScope.launch { container.settings.setSeenNews(eventId, it) } }
                        }
                        TeamHomeScreen(
                            team = currentMode.team,
                            seen = seen,
                            deviceSecure = secure,
                            open = teamTabRequest,
                            onVisibleTab = { container.noteCenter.visibleTab = it },
                            ui = ui,
                            actions = TeamActions(
                                imComing = teamVm::imComing,
                                resolve = teamVm::resolve,
                                mute = teamVm::mute,
                                report = teamVm::report,
                                setMyZone = home::setMyZone,
                                broadcast = teamVm::broadcast,
                                reply = teamVm::reply,
                                editBroadcast = teamVm::editBroadcast,
                                deleteBroadcast = teamVm::deleteBroadcast,
                                react = teamVm::react,
                                pin = teamVm::pin,
                                reportMissing = teamVm::reportMissing,
                                markFound = teamVm::markFound,
                                sendPublicAlert = teamVm::sendPublicAlert,
                                withdrawPublicAlert = teamVm::withdrawPublicAlert,
                                find = { alert -> backStack.add(Route.FindPerson(alert.id.value)) },
                                callTeam = teamVm::callTeam,
                                undo = teamVm::undo,
                            ),
                            held = held,
                            recentReactions = recentReactions,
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
                            setupStep = setup.step,
                            onFixSetup = { backStack.add(Route.Setup) },
                            onShowCodes = { backStack.add(Route.Codes) },
                            onOpenSettings = { backStack.add(Route.Settings) },
                            myName = homeUi.profile?.name,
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
                    // A team member without a name is asked once; changing it later is on the Profile page.
                    if (homeUi.askName) {
                        ProfileDialog(initial = null, onSave = home::saveProfile, onDismiss = null)
                    }
                } else {
                    val publicAlerts by container.publicAlerts.collectAsStateWithLifecycle()
                    val beingFound by container.uwbResponder.beingFound.collectAsStateWithLifecycle()
                    GuestHomeScreen(
                        ui = ui,
                        practiceBanner = false,
                        eventName = currentMode.event?.name,
                        helpPoint = currentMode.event?.helpPointName,
                        myName = homeUi.profile?.display,
                        publicAlerts = publicAlerts,
                        onBulbTriggered = vm::onBulbTriggered,
                        onWristNumberSubmitted = vm::onWristNumberSubmitted,
                        onImOkay = vm::onImOkay,
                        onResolvedRead = vm::onResolvedRead,
                        beingFound = beingFound,
                        onOpenSettings = { backStack.add(Route.Settings) },
                        setupStep = setup.step,
                        onFixSetup = { backStack.add(Route.Setup) },
                    )
                }
                if (homeUi.offerGuestTour) {
                    TourOffer(
                        team = false,
                        onStart = {
                            home.guestTourAnswered()
                            backStack.add(Route.Practice)
                        },
                        onLater = home::guestTourAnswered,
                    )
                } else if (homeUi.offerTeamTour) {
                    TourOffer(
                        team = true,
                        onStart = {
                            home.teamTourAnswered()
                            backStack.add(Route.TeamPractice)
                        },
                        onLater = home::teamTourAnswered,
                    )
                }
            }
            entry<Route.Scan> {
                val vm = viewModel { scanViewModel(container, appContext) }
                ScanScreen(viewModel = vm, onDone = { backStack.removeLastOrNull() }, onBack = { backStack.removeLastOrNull() })
            }
            entry<Route.ImportCode> { key ->
                val vm = viewModel {
                    scanViewModel(container, appContext).also { vm ->
                        pendingImports.remove(key.id)?.let(vm::offer)
                    }
                }
                // Restored after Android ended the app: the code is gone, so there is nothing to show.
                if (!vm.hasCode) {
                    LaunchedEffect(Unit) { backStack.remove(key) }
                    return@entry
                }
                ScanScreen(viewModel = vm, onDone = { backStack.removeLastOrNull() }, onBack = { backStack.removeLastOrNull() }, importing = true)
            }
            entry<Route.NewEvent> {
                val nameTemplate = stringResource(R.string.organizer_default_name)
                val defaultZones = stringArrayResource(R.array.organizer_default_zones).toList()
                val defaultHelpPoint = stringResource(R.string.organizer_default_zone_bar)
                val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
                val defaultName = remember(nameTemplate, locale) {
                    NewEventViewModel.partyName(nameTemplate, System.currentTimeMillis(), java.time.ZoneId.systemDefault(), locale)
                }
                val last by container.lastEventChoices.collectAsStateWithLifecycle()
                val lastChoices = last ?: return@entry
                val vm = viewModel {
                    NewEventViewModel(
                        container.events,
                        wallClock = System::currentTimeMillis,
                        defaultZones = defaultZones,
                        preferredHelpPoint = defaultHelpPoint,
                        defaultName = defaultName,
                        draft = container.newEventDraft,
                        saved = createSavedStateHandle(),
                        last = lastChoices,
                        remember = { container.appScope.launch { container.settings.setLastEventChoices(it) } },
                    )
                }
                LaunchedEffect(vm, defaultZones, defaultHelpPoint, defaultName) { vm.useDefaults(defaultZones, defaultHelpPoint, defaultName) }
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
                val vm = viewModel { CodesViewModel(container.events.mode, container.events::newTeamVersion, container.appScope) }
                val team by vm.team.collectAsStateWithLifecycle()
                val shown = team
                if (shown == null) {
                    LaunchedEffect(Unit) { backStack.removeLastOrNull() }
                } else {
                    CodesScreen(
                        team = shown,
                        onNewVersion = vm::newVersion,
                        onBack = { backStack.removeLastOrNull() },
                        onGoToEvent = { backStack.replaceAll(Route.GuestHome) },
                    )
                }
            }
            entry<Route.SetUpBeacon> {
                val vm = viewModel { SetUpBeaconViewModel(container.events.mode, container.team, container.appScope) }
                val beaconUi by vm.ui.collectAsStateWithLifecycle()
                LaunchedEffect(vm) {
                    vm.running.collect { zone ->
                        android.widget.Toast.makeText(appContext, resources.getString(R.string.beacon_running, zone), android.widget.Toast.LENGTH_LONG).show()
                        backStack.remove(Route.SetUpBeacon)
                    }
                }
                val shown = beaconUi
                if (shown == null) {
                    LaunchedEffect(Unit) { backStack.remove(Route.SetUpBeacon) }
                } else {
                    SetUpBeaconScreen(
                        ui = shown,
                        actions = SetUpBeaconActions(pickZone = vm::pickZone, showCode = vm::showCode, scan = vm::scan, scanned = vm::onScanned),
                        onBack = { if (!vm.back()) backStack.remove(Route.SetUpBeacon) },
                    )
                }
            }
            entry<Route.BecomeBeacon> {
                val vm = viewModel { BecomeBeaconViewModel(container.events::becomeBeacon, container.realNode, container.wallClock, container.appScope) }
                val beaconUi by vm.ui.collectAsStateWithLifecycle()
                val setupStep = rememberSetupStatus(container.setupChecker, container.settings).step
                val deaf = setupStep in listOf(SetupStep.PERMISSIONS, SetupStep.LOCATION, SetupStep.BLUETOOTH)
                val waiting = beaconUi is BecomeBeaconUi.ShowCode && !deaf
                val lifecycle = LocalLifecycleOwner.current.lifecycle
                LaunchedEffect(waiting, lifecycle) {
                    if (waiting) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { listenWithoutService(container.serviceRunning, container.radio::start, container.radio::stop) }
                }
                BecomeBeaconScreen(
                    ui = beaconUi,
                    actions = BecomeBeaconActions(scanned = vm::onScanned, pickZone = vm::pickZone, confirmZone = vm::confirmZone, showCode = vm::showCode),
                    onBack = { if (!vm.back()) backStack.remove(Route.BecomeBeacon) },
                    banner = { if (deaf) SetupBanner(setupStep, onFix = { backStack.add(Route.Setup) }) },
                )
            }
            entry<Route.Network> {
                val vm = viewModel { NetworkViewModel(container.events.mode, container.team, wallClock = System::currentTimeMillis, becomeBeacon = container::becomeBeacon, writes = container.appScope) }
                val networkUi by vm.ui.collectAsStateWithLifecycle()
                LaunchedEffect(vm) {
                    vm.notices.collect { notice ->
                        val text = when (notice) {
                            NetworkNotice.ZONE_SENT -> R.string.beacon_assigned
                            NetworkNotice.NOT_SWITCHED -> R.string.settings_switch_failed
                        }
                        android.widget.Toast.makeText(appContext, text, android.widget.Toast.LENGTH_LONG).show()
                    }
                }
                val shown = networkUi
                if (shown == null) {
                    LaunchedEffect(Unit) { backStack.remove(Route.Network) }
                } else {
                    NetworkScreen(
                        shown.event, shown.devices, shown.wallNow,
                        onBack = { backStack.removeLastOrNull() },
                        onSetUpBeacon = { backStack.add(Route.SetUpBeacon) },
                        onUseAsBeacon = vm::serveAsBeacon,
                        onChangeZone = vm::changeZone,
                    )
                }
            }
            entry<Route.Debug> {
                val vm = viewModel {
                    val reader = DebugReader(appContext, container)
                    DebugViewModel(
                        radio = container.radio,
                        facts = reader::read,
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
                        ownEvent = { container.currentEventId.value },
                        readTeam = { body -> container.team.value?.readTeam(body) },
                        readWrist = { body -> container.team.value?.readWrist(body) },
                        wallClock = System::currentTimeMillis,
                        allowed = { message -> container.events.mode.value.event?.allows(message) != false },
                    )
                }
                val items by history.items.collectAsStateWithLifecycle()
                fairylight.sunken.dev.ui.history.EventHistoryScreen(items, zones = mode.event?.zones.orEmpty(), onBack = { backStack.removeLastOrNull() })
            }
            entry<Route.AlertSettings> {
                val vm = viewModel {
                    fairylight.sunken.dev.ui.settings.AlertSettingsViewModel(
                        settings = container.settings,
                        prefs = container.alertPrefs,
                        event = container.currentEvent,
                        soundName = { uri -> android.media.RingtoneManager.getRingtone(appContext, uri.toUri())?.getTitle(appContext) },
                        writes = container.appScope,
                    )
                }
                val alertUi by vm.ui.collectAsStateWithLifecycle()
                val prefs = alertUi.prefs
                val event = alertUi.event
                // Silent alarms override the rest; loud alarms and the app's sound can both apply.
                val ruleNote = if (event?.silentAlarms == true) {
                    stringResource(R.string.alert_rule_silent)
                } else {
                    listOfNotNull(
                        if (event?.loudAlarms == true) stringResource(R.string.alert_rule_loud) else null,
                        if (event?.defaultAlarmSound == true) stringResource(R.string.alert_rule_app_sound) else null,
                        if (event?.alwaysVibrate == true) stringResource(R.string.alert_rule_vibrate) else null,
                    ).joinToString(" ").ifEmpty { null }
                }
                val picker = rememberLauncherForActivityResult(PickAlertSound()) { picked ->
                    if (picked != null) vm.pickedSound(picked.value)
                }
                val preview = container.alarmPreview
                DisposableEffect(Unit) { onDispose { preview.stop() } }
                val previewPlaying by preview.playing.collectAsStateWithLifecycle()
                LaunchedEffect(prefs.sound) { if (prefs.sound == fairylight.sunken.dev.team.AlertSound.VIBRATE_ONLY) preview.stop() }
                // Do Not Disturb is changed in the quick settings or the phone's settings; both take the focus.
                val focused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
                val blocked = remember(focused) { fairylight.sunken.dev.team.alarmsBlocked(appContext.getSystemService(android.app.NotificationManager::class.java)) }
                AlertSettingsScreen(
                    prefs = prefs,
                    customSoundName = alertUi.customSoundName,
                    onRingWhenSilent = vm::setRingWhenSilent,
                    onAlwaysVibrate = vm::setAlwaysVibrate,
                    onAlertSound = vm::setAlertSound,
                    onUseAppSound = vm::useAppSound,
                    onUsePhoneSound = vm::usePhoneSound,
                    onPickSound = { picker.launch(prefs.soundUri) },
                    previewPlaying = previewPlaying,
                    previewProgress = preview::progress,
                    onPreviewAppSound = { if (previewPlaying) preview.stop() else preview.play() },
                    onPreviewEnded = preview::stop,
                    onBack = { backStack.removeLastOrNull() },
                    ruleNote = ruleNote,
                    alarmsBlocked = blocked,
                    onAllowAlarms = {
                        runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)) }
                    },
                    vibratesByEvent = event?.alwaysVibrate == true || event?.silentAlarms == true,
                )
            }
            entry<Route.ThisPhone> {
                val vm = settingsViewModel(container)
                val settingsUi by vm.ui.collectAsStateWithLifecycle()
                ThisPhoneScreen(
                    ui = settingsUi,
                    onBack = { backStack.removeLastOrNull() },
                    onAlertSettings = { backStack.add(Route.AlertSettings) },
                    onShareBattery = vm::setShareBattery,
                    onWifiRangeExtender = vm::setWifiRangeExtender,
                    onSetupGuide = { backStack.add(Route.Setup) },
                )
            }
            entry<Route.HelpAndApp> {
                val vm = settingsViewModel(container)
                val settingsUi by vm.ui.collectAsStateWithLifecycle()
                val taps = remember { TapCounter(now = container.clock::nowMillis) }
                val debugOpened = stringResource(R.string.debug_opened)
                val sharing = rememberCoroutineScope()
                HelpAndAppScreen(
                    event = settingsUi.event,
                    onBack = { backStack.removeLastOrNull() },
                    onGuestTour = { backStack.add(Route.Practice) },
                    onTeamTour = { backStack.add(Route.TeamPractice) },
                    onShareApp = {
                        sharing.launch {
                            val shared = fairylight.sunken.dev.ui.settings.shareApp(context, resources.getString(R.string.settings_share_app))
                            if (!shared) android.widget.Toast.makeText(appContext, R.string.settings_share_app_split, android.widget.Toast.LENGTH_LONG).show()
                        }
                    },
                    onEventHistory = { backStack.add(Route.EventHistory) },
                    onAboutTapped = {
                        // Hidden debug screen: seven taps on About, on every phone (plan-13 design, item 7).
                        if (taps.tap()) {
                            android.widget.Toast.makeText(appContext, debugOpened, android.widget.Toast.LENGTH_SHORT).show()
                            backStack.add(Route.Debug)
                        }
                    },
                    onAttribution = { backStack.add(Route.Attribution) },
                )
            }
            entry<Route.Attribution> {
                val software by produceState<ThirdPartySoftware?>(null) { value = withContext(Dispatchers.IO) { readThirdPartySoftware(resources) } }
                AttributionScreen(
                    software = software,
                    onBack = { backStack.removeLastOrNull() },
                    onLicense = { license ->
                        val url = license.url
                        if (license.textAsset != null) backStack.add(Route.LicenseText(license.id))
                        // A phone without a browser stays on the page.
                        else if (url != null) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
                    },
                )
            }
            entry<Route.LicenseText> { route ->
                val license = remember(route) { readLicense(resources, route.id) }
                if (license == null) {
                    LaunchedEffect(Unit) { backStack.remove(route) }
                } else {
                    LicenseScreen(license.first, license.second, onBack = { backStack.removeLastOrNull() })
                }
            }
            entry<Route.Settings> {
                val vm = settingsViewModel(container)
                val settingsUi by vm.ui.collectAsStateWithLifecycle()
                LaunchedEffect(vm) {
                    vm.messages.collect { message ->
                        when (message) {
                            fairylight.sunken.dev.ui.settings.SettingsMessage.SWITCHED -> backStack.replaceAll(Route.GuestHome)
                            fairylight.sunken.dev.ui.settings.SettingsMessage.SWITCH_FAILED ->
                                android.widget.Toast.makeText(appContext, R.string.settings_switch_failed, android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }
                var editingMe by rememberSaveable { mutableStateOf(false) }
                if (editingMe) {
                    ProfileDialog(
                        initial = settingsUi.profile,
                        onSave = {
                            editingMe = false
                            vm.saveProfile(it)
                        },
                        onDismiss = { editingMe = false },
                    )
                }
                SettingsScreen(
                    ui = settingsUi,
                    onBack = { backStack.removeLastOrNull() },
                    actions = SettingsActions(
                        editProfile = { editingMe = true },
                        switchToTeam = vm::switchToTeam,
                        setWristNumber = vm::setWristNumber,
                        showCodes = { backStack.add(Route.Codes) },
                        scan = { backStack.add(Route.Scan) },
                        switchToGuest = vm::switchToGuest,
                        openNetwork = { backStack.add(Route.Network) },
                        leaveEvent = vm::leaveEvent,
                        organize = { backStack.add(Route.NewEvent) },
                        becomeBeacon = { backStack.add(Route.BecomeBeacon) },
                        setBusy = vm::setBusy,
                        openThisPhone = { backStack.add(Route.ThisPhone) },
                        openHelpAndApp = { backStack.add(Route.HelpAndApp) },
                    ),
                )
            }
        },
    )
}

/** The settings of this phone, for each page that shows a part of them. */
@Composable
private fun settingsViewModel(container: AppContainer): SettingsViewModel = viewModel {
    SettingsViewModel(
        events = container.events,
        settings = container.settings,
        profile = container.userProfileState,
        shareBattery = container.shareBattery,
        wifiRangeExtender = container.wifiRangeExtender,
        wristNumber = container.savedWristNumber,
        session = container.team,
        switchToGuest = container::switchToGuest,
        leaveEvent = container::leaveEvent,
        writes = container.appScope,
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

/** The phase of the call [alertId] in this team phone's inbox; null while the inbox does not hold it. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private fun phaseOf(container: AppContainer, alertId: fairylight.core.MessageId) =
    container.team
        .flatMapLatest { session -> session?.inbox?.alerts ?: flowOf(emptyList()) }
        .map { alerts -> alerts.firstOrNull { it.id == alertId }?.phase }

private fun scanViewModel(container: AppContainer, appContext: android.content.Context) = ScanViewModel(
    container.events,
    deviceSecure = { isDeviceSecure(appContext) },
    saveWristNumber = container.settings::setWristNumber,
    leaveEvent = container::leaveEvent,
    writes = container.appScope,
)

/**
 * A tapped notification or widget leads to the home of the phone's mode, for [OpenTarget.SCAN]
 * with the code scanner over it; during the first setup the setup flow stays in front. False when
 * the back stack stayed as it was.
 */
internal fun MutableList<NavKey>.openTarget(target: OpenTarget): Boolean {
    if (firstOrNull() == Route.Welcome) return false
    clear()
    add(Route.GuestHome)
    if (target == OpenTarget.SCAN) add(Route.Scan)
    return true
}

/** A code from outside the app opens its import screen on top; the code itself waits in [pending], never in the saved back stack. */
internal fun MutableList<NavKey>.openImport(code: String, pending: MutableMap<Long, String>, id: Long) {
    pending[id] = code
    add(Route.ImportCode(id))
}

/** Clears the back stack and shows [route], e.g. when a flow finishes. */
fun NavBackStack<NavKey>.replaceAll(route: Route) {
    clear()
    add(route)
}

private fun isDeviceSecure(context: android.content.Context): Boolean =
    context.getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure
