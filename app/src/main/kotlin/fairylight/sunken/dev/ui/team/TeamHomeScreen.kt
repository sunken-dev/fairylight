package fairylight.sunken.dev.ui.team

import fairylight.sunken.dev.ui.common.AccountButton
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.activity.compose.BackHandler
import fairylight.sunken.dev.team.NoteTab
import fairylight.sunken.dev.OpenTarget
import fairylight.sunken.dev.OpenRequest
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.filled.Close
import fairylight.sunken.dev.ui.guest.PracticeTitle
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import fairylight.core.event.TeamCode
import fairylight.sunken.dev.R
import fairylight.sunken.dev.settings.DEFAULT_REACTIONS
import fairylight.sunken.dev.ui.common.AppTopBar
import fairylight.sunken.dev.ui.common.WarningBanner
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.ui.setup.SetupBanner
import fairylight.sunken.dev.ui.common.liveArea
import fairylight.sunken.dev.ui.setup.setupBannerText

private enum class TeamTab(val label: Int, val vector: ImageVector? = null, val drawable: Int? = null) {
    ALERTS(R.string.team_tab_alerts, Icons.Filled.Notifications),
    CHAT(R.string.team_tab_chat, drawable = R.drawable.ic_tab_chat),
    TEAM(R.string.team_tab_team, drawable = R.drawable.ic_group),
}

/** Team phone home: the tabs Alerts, Chat (when the event has it) and People, and the way to the profile. */
@Composable
fun TeamHomeScreen(
    team: TeamCode,
    deviceSecure: Boolean,
    onShowCodes: () -> Unit,
    onOpenSettings: () -> Unit,
    onSetScreenLock: () -> Unit,
    /** The name set on this phone, whose first letter leads to the profile. */
    myName: String? = null,
    ui: TeamUi = TeamUi.EMPTY,
    actions: TeamActions = TeamActions(),
    notificationsAllowed: Boolean = true,
    onOpenAppSettings: () -> Unit = {},
    /** Team practice: guide at the top, or beside the tab when wider than tall (give it a steady height, see TallestOf), close button, and the practice note at the bottom. */
    practice: Boolean = false,
    onClose: (() -> Unit)? = null,
    guide: (@Composable () -> Unit)? = null,
    /** A tapped notification asking for a tab (Alerts, Chat or Team); each new request switches to it. */
    open: OpenRequest? = null,
    /** The tab on screen while the app is in front, null otherwise; notifications skip and clear its news. */
    onVisibleTab: (NoteTab?) -> Unit = {},
    /** What the mesh still needs on this phone (setup guide); anything but READY is the first warning. */
    setupStep: SetupStep = SetupStep.READY,
    onFixSetup: () -> Unit = {},
    /** A message waiting for its undo window; offered for undo in a snackbar while it waits. */
    held: Held? = null,
    /** The phone's wall clock, read by the chat when it checks how long own messages can still be changed. */
    wallClock: () -> Long = SystemWallClock,
    /** This phone's last-used chat reactions, newest first. */
    recentReactions: List<String> = DEFAULT_REACTIONS,
    /** Whether the on-screen keyboard is open; the window's own state unless given (tests cannot open one). */
    keyboardOpen: Boolean = WindowInsets.isImeVisible,
) {
    var tab by rememberSaveable { mutableIntStateOf(TeamTab.ALERTS.ordinal) }
    LaunchedEffect(open) {
        when (open?.target) {
            OpenTarget.TEAM_ALERTS -> tab = TeamTab.ALERTS.ordinal
            OpenTarget.TEAM_CHAT -> tab = TeamTab.CHAT.ordinal
            OpenTarget.TEAM_STATUS -> tab = TeamTab.TEAM.ordinal
            else -> {}
        }
    }
    val visible = when (TeamTab.entries.getOrElse(tab) { TeamTab.ALERTS }) {
        TeamTab.ALERTS -> NoteTab.ALERTS
        TeamTab.CHAT -> NoteTab.CHAT
        TeamTab.TEAM -> NoteTab.TEAM
    }
    LifecycleResumeEffect(visible) {
        onVisibleTab(visible)
        onPauseOrDispose { onVisibleTab(null) }
    }
    var filter by rememberSaveable { mutableStateOf(FeedFilter.ALL) }
    var changingZone by rememberSaveable { mutableStateOf(false) }
    if (changingZone) {
        MyZoneDialog(team, ui.myZone, ui.nearZone, onSelect = { changingZone = false; actions.setMyZone(it) }, onDismiss = { changingZone = false })
    }
    val openAlerts = ui.alerts.count { it.open && !it.mine } + ui.missing.count { it.open }
    // What was on each tab when it was last open; anything beyond that gets a dot.
    val content = remember(ui.alerts, ui.sightings, ui.missing, ui.broadcasts, ui.statuses, ui.myMember) { TabContent.of(ui) }
    var seenAlerts by rememberSaveable { mutableStateOf(content.alerts.toTypedArray()) }
    var seenChat by rememberSaveable { mutableStateOf(content.chat.toTypedArray()) }
    var seenTeam by rememberSaveable { mutableStateOf(content.team.toTypedArray()) }
    val current = TeamTab.entries.getOrElse(tab) { TeamTab.ALERTS }
    LaunchedEffect(current, content) {
        when (current) {
            TeamTab.ALERTS -> seenAlerts = content.alerts.toTypedArray()
            TeamTab.CHAT -> seenChat = content.chat.toTypedArray()
            TeamTab.TEAM -> seenTeam = content.team.toTypedArray()
        }
    }
    val news = mapOf(
        TeamTab.ALERTS to (current != TeamTab.ALERTS && hasNews(content.alerts, seenAlerts.toSet())),
        TeamTab.CHAT to (current != TeamTab.CHAT && hasNews(content.chat, seenChat.toSet())),
        TeamTab.TEAM to (current != TeamTab.TEAM && hasNews(content.team, seenTeam.toSet())),
    )
    val newLabel = stringResource(R.string.tab_new)
    val openAlertsLabel = pluralStringResource(R.plurals.team_open_alerts, openAlerts, openAlerts)
    val shownTabs = remember(team.event.teamChat) { TeamTab.entries.filter { it != TeamTab.CHAT || team.event.teamChat } }
    // Badge and dot are drawn in the icon; TalkBack hears them as the tab's state ("2 open alerts", "new").
    val tabState = { entry: TeamTab ->
        val states = listOfNotNull(
            openAlertsLabel.takeIf { entry == TeamTab.ALERTS && openAlerts > 0 },
            newLabel.takeIf { news[entry] == true },
        )
        if (states.isEmpty()) Modifier else Modifier.semantics { stateDescription = states.joinToString(", ") }
    }
    val tabIcon: @Composable (TeamTab) -> Unit = { entry ->
        when {
            entry == TeamTab.ALERTS && openAlerts > 0 -> BadgedBox(badge = { Badge { BadgeCount(openAlerts) } }) { TabIcon(entry) }
            news[entry] == true -> BadgedBox(badge = { Badge(containerColor = MaterialTheme.colorScheme.primary) }) { TabIcon(entry) }
            else -> TabIcon(entry)
        }
    }
    // The tabs turn with a sideways swipe too, round and round: past the last comes the first again.
    // Many pages, so the loop has no end in practice; page modulo the tab count is the tab.
    val tabAt = { page: Int -> shownTabs[page.mod(shownTabs.size)] }
    val pages = rememberPagerState(initialPage = shownTabs.size * (LOOP_ROUNDS / 2) + shownTabs.indexOf(current).coerceAtLeast(0)) {
        shownTabs.size * LOOP_ROUNDS
    }
    // The page jumped to for a tapped tab or a notification: its settling says nothing new and must not undo a later request.
    var jumpedTo by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(pages, shownTabs) {
        // Only pages turned since: the first one is where the pager started, which a notification may already have changed.
        snapshotFlow { pages.settledPage }.drop(1).collect {
            if (it == jumpedTo) jumpedTo = null else tab = tabAt(it).ordinal
        }
    }
    // A tapped tab, a notification or a report asks for a tab: it shows at once, on the nearest page that has it.
    LaunchedEffect(current, shownTabs) {
        if (current !in shownTabs || tabAt(pages.settledPage) == current) return@LaunchedEffect
        val from = pages.currentPage
        val ahead = (shownTabs.indexOf(current) - from.mod(shownTabs.size)).mod(shownTabs.size)
        val target = if (ahead <= shownTabs.size / 2) from + ahead else from + ahead - shownTabs.size
        jumpedTo = target
        pages.scrollToPage(target)
    }
    // Typing belongs to the tab in front: a swipe that starts or another tab in front ends it, which closes the keyboard.
    val focusManager = LocalFocusManager.current
    LaunchedEffect(pages) { snapshotFlow { pages.isScrollInProgress }.filter { it }.collect { focusManager.clearFocus() } }
    val typedOn = remember { arrayOf(current) }
    LaunchedEffect(current) {
        if (current != typedOn[0]) focusManager.clearFocus()
        typedOn[0] = current
    }
    // Chat search: null while not searching; the position counts from the newest match.
    var chatQuery by rememberSaveable { mutableStateOf<String?>(null) }
    var chatPosition by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(current) { if (current != TeamTab.CHAT) chatQuery = null }
    val chatMatches = remember(ui.broadcasts, chatQuery) { chatMatches(ui.broadcasts, chatQuery.orEmpty()) }
    val matchPosition = chatPosition.coerceIn(0, maxOf(0, chatMatches.size - 1))
    val shownMatch = chatMatches.getOrNull(matchPosition)?.let { id -> ui.broadcasts.firstOrNull { it.id == id } }
    val you = stringResource(R.string.note_chat_me)
    BackHandler(enabled = chatQuery != null) { chatQuery = null }
    val snackbars = remember { SnackbarHostState() }
    // Short notices from the chat have a host of their own, so they show at once, also while the undo offer waits.
    val notices = remember { SnackbarHostState() }
    // Stable for the chat, so the clock tick and other changes of the home pass it by.
    val sayInChat: suspend (String) -> Unit = remember(notices) { { notices.showSnackbar(it) } }
    val scope = rememberCoroutineScope()
    // What was reported or sent from the People tab shows up under Alerts, which opens and says so.
    val showUnderAlerts = { notice: String ->
        tab = TeamTab.ALERTS.ordinal
        filter = FeedFilter.ALL
        scope.launch { notices.showSnackbar(notice) }
    }
    val missingReported = stringResource(R.string.team_missing_reported)
    val sentToGuests = stringResource(R.string.public_alert_sent)
    val heldText = held?.let { stringResource(if (it.kind == HeldKind.RESOLVED) R.string.team_held_resolved else R.string.team_held_found) }
    val undoLabel = stringResource(R.string.team_undo)
    // Shown as long as the message is held; the view model ends the wait, an undo ends it early.
    LaunchedEffect(held) {
        if (heldText != null && snackbars.showSnackbar(heldText, undoLabel, duration = SnackbarDuration.Indefinite) == SnackbarResult.ActionPerformed) {
            actions.undo()
        }
    }
    // Wider than tall, height is short: the tabs move to a rail at the side and the guide sits beside the tab.
    // The window decides, not the room left by the keyboard, so nothing moves while typing.
    val window = LocalWindowInfo.current.containerDpSize
    val sideways = window.width > window.height
    val guideBeside = guide != null && sideways
    // While typing in a short window (a phone held sideways) the messages keep the room: the app bar,
    // and in the chat its warnings and pins, step aside. The tabs stay, and so does the search bar being typed in.
    // Typed here: the chat's input or search has focus. A dialog's field brings up the keyboard too, and the
    // window behind it sees the keyboard as open (WindowInsets.isVisible: "regardless of whether it overlaps").
    var focusHere by remember { mutableStateOf(false) }
    val cramped = keyboardOpen && focusHere && window.height < CRAMPED_WINDOW_HEIGHT
    val title = if (practice) stringResource(R.string.settings_practice) else team.event.name
    Scaffold(
        modifier = Modifier.onFocusChanged { focusHere = it.hasFocus },
        containerColor = Color.Transparent,
        topBar = {
            Column {
                val query = chatQuery
                if (query != null && current == TeamTab.CHAT) {
                    ChatSearchBar(
                        title = title,
                        query = query,
                        onQuery = {
                            chatQuery = it
                            chatPosition = 0
                        },
                        position = matchPosition,
                        count = chatMatches.size,
                        onOlder = { chatPosition = matchPosition + 1 },
                        onNewer = { chatPosition = matchPosition - 1 },
                        onClose = { chatQuery = null },
                        currentSender = shownMatch?.let { if (ui.myMember != null && it.member == ui.myMember) you else it.from },
                        currentText = shownMatch?.text,
                    )
                } else if (cramped) {
                    Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
                } else AppTopBar(
                    title = title,
                    titleContent = {
                        if (practice) PracticeTitle() else TitleWithZone(title, ui.myZone?.value?.let(team.event.zones::getOrNull), onChangeZone = { changingZone = true }) {
                            EventTitle(team.event.name)
                        }
                    },
                    height = if (practice) TopAppBarDefaults.TopAppBarExpandedHeight else titleWithZoneHeight(),
                    navigationIcon = {
                        if (onClose != null) {
                            IconButton(onClick = onClose) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.practice_close))
                            }
                        }
                    },
                    actions = {
                        // The chat's menu and the filter share a place before the profile, which stays at the edge on every tab.
                        if (current == TeamTab.CHAT) {
                            ChatMenu(onSearch = {
                                chatQuery = ""
                                chatPosition = 0
                            })
                        } else if (current == TeamTab.ALERTS && (ui.hasListed || filter != FeedFilter.ALL)) {
                            FeedFilterMenu(filter, guests = team.event.publicAlerts, onChange = { filter = it })
                        } else {
                            // That place stays free otherwise, so the title has the same room and place on every tab.
                            Spacer(Modifier.width(48.dp))
                        }
                        if (!practice) {
                            AccountButton(myName, onOpenSettings, ui.busy, iconSize = titleWithZoneTextHeight())
                        }
                    },
                )
                if (guide != null && !guideBeside) Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { guide() }
            }
        },
        bottomBar = {
            if (!sideways) {
                NavigationBar(containerColor = Color.Transparent) {
                    shownTabs.forEach { entry ->
                        NavigationBarItem(
                            modifier = tabState(entry),
                            selected = tab == entry.ordinal,
                            onClick = { tab = entry.ordinal },
                            icon = { tabIcon(entry) },
                            label = { Text(stringResource(entry.label), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        // Warnings scroll with each tab's content, so however many there are and however large the
        // text, the calls and the team's buttons stay within reach. Most urgent first.
        // Each tab shows them also while there are none: they are one live region, which has to be
        // there before the first warning comes up. [gap] parts them from the tab's content.
        // Read here, not in [warnings], so the warnings stay the same while only the clock moves.
        val olderCodeSeen = ui.olderCodeSeen
        val anyWarning = setupBannerText(setupStep) != null || !notificationsAllowed || !deviceSecure || olderCodeSeen
        val warnings: @Composable (gap: Modifier) -> Unit = { gap ->
            Column(Modifier.fillMaxWidth().then(if (anyWarning) gap else Modifier).liveArea(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SetupBanner(setupStep, onFix = onFixSetup, inLiveArea = true)
                if (!notificationsAllowed) {
                    WarningBanner(
                        stringResource(R.string.team_notifications_off),
                        actionLabel = stringResource(R.string.setup_open_app_settings),
                        onAction = onOpenAppSettings,
                        inLiveArea = true,
                    )
                }
                if (!deviceSecure) {
                    WarningBanner(
                        stringResource(R.string.team_no_screen_lock),
                        actionLabel = stringResource(R.string.scan_set_screen_lock),
                        onAction = onSetScreenLock,
                        inLiveArea = true,
                    )
                }
                if (olderCodeSeen) {
                    WarningBanner(
                        stringResource(R.string.team_old_code),
                        actionLabel = stringResource(R.string.team_show_codes),
                        onAction = onShowCodes,
                        inLiveArea = true,
                    )
                }
            }
        }
        Row(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            if (sideways) {
                NavigationRail(containerColor = Color.Transparent) {
                    shownTabs.forEach { entry ->
                        NavigationRailItem(
                            modifier = tabState(entry),
                            selected = tab == entry.ordinal,
                            onClick = { tab = entry.ordinal },
                            icon = { tabIcon(entry) },
                            label = { Text(stringResource(entry.label), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                // Tabs with a bar of their own show the undo offer above it, and notices above that.
                val snackbar = @Composable {
                    Column {
                        SnackbarHost(notices)
                        SnackbarHost(snackbars)
                    }
                }
                val shown = ui.copy(held = held)
                HorizontalPager(pages, Modifier.fillMaxSize(), verticalAlignment = Alignment.Top) { page ->
                    val entry = tabAt(page)
                    // Only the tab in front hosts the snackbars, so a swipe never shows them twice.
                    val pageSnackbar = if (entry == current) snackbar else NoSnackbar
                    when (entry) {
                    TeamTab.ALERTS -> AlertsTab(team, shown, actions, filter, onFilter = { filter = it }, warnings, pageSnackbar)
                    TeamTab.CHAT -> ChatTab(
                        ui.broadcasts, ui.myMember, actions, warnings, pageSnackbar,
                        searchQuery = chatQuery?.takeIf { it.isNotBlank() },
                        currentMatch = chatMatches.getOrNull(matchPosition),
                        wallNow = wallClock,
                        say = sayInChat,
                        recentReactions = recentReactions,
                        pinned = ui.pinned,
                        cramped = cramped,
                    )
                    TeamTab.TEAM -> TeamToolsTab(
                        team, shown, actions, warnings,
                        onReportedMissing = { showUnderAlerts(missingReported) },
                        onSentToGuests = { showUnderAlerts(sentToGuests) },
                    )
                    }
                }
                if (current == TeamTab.TEAM) {
                    Box(Modifier.align(Alignment.BottomCenter)) { snackbar() }
                }
            }
            if (guideBeside) {
                Column(Modifier.weight(GUIDE_SHARE).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    guide?.invoke()
                }
            }
        }
    }
}

/** Rounds of tabs the pager holds; it starts in the middle, so it never reaches an end by swiping. */
private const val LOOP_ROUNDS = 1000

private val NoSnackbar: @Composable () -> Unit = {}

/** One instance for every call, so the chat sees the same clock each time and is skipped. */
private val SystemWallClock: () -> Long = { System.currentTimeMillis() }

/** Below this window height, typing leaves room only for the messages, the tabs and the input. */
private val CRAMPED_WINDOW_HEIGHT = 600.dp

/** The guide's width beside the tab, as a share of the tab's own. */
private const val GUIDE_SHARE = 0.6f

@Composable
private fun BadgeCount(count: Int) {
    // Grows with the font size only up to MAX_BADGE_FONT_SCALE, so it never covers the bell; TalkBack hears the count as the tab's state.
    val fontScale = LocalDensity.current.fontScale
    val shrink = minOf(fontScale, MAX_BADGE_FONT_SCALE) / fontScale
    val style = MaterialTheme.typography.labelSmall
    Text(count.toString(), style = style.copy(fontSize = style.fontSize * shrink, lineHeight = style.lineHeight * shrink))
}

private const val MAX_BADGE_FONT_SCALE = 1.3f

@Composable
private fun TabIcon(tab: TeamTab) {
    if (tab.vector != null) Icon(tab.vector, contentDescription = null) else Icon(painterResource(tab.drawable!!), contentDescription = null)
}
